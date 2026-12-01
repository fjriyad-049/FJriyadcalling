package com.example.data.remote

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class VoipVoiceEngine(
    private val context: Context,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var engineScope: CoroutineScope? = null
    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var webSocket: WebSocket? = null
    private var toneGenerator: ToneGenerator? = null

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerOn = MutableStateFlow(false)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _voiceBridgeConnected = MutableStateFlow(false)
    val voiceBridgeConnected: StateFlow<Boolean> = _voiceBridgeConnected.asStateFlow()

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startSession(
        webSocketBridgeUrl: String?,
        callerId: String,
        destinationNumber: String,
        gatewayToken: String?,
        onBridgeEvent: (String) -> Unit = {}
    ) {
        stopSession()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = scope

        _isMuted.value = false
        _isSpeakerOn.value = false
        _micLevel.value = 0f
        _voiceBridgeConnected.value = false

        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isSpeakerphoneOn = false
            audioManager.isMicrophoneMute = false
        }

        toneGenerator = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70) }.getOrNull()

        val wsUrl = webSocketBridgeUrl?.trim().orEmpty()
        if (wsUrl.startsWith("ws://") || wsUrl.startsWith("wss://")) {
            startWebSocketAudioBridge(
                wsUrl = wsUrl,
                callerId = callerId,
                destinationNumber = destinationNumber,
                gatewayToken = gatewayToken,
                onBridgeEvent = onBridgeEvent
            )
        }

        if (hasRecordAudioPermission()) {
            startMicrophoneCapture(scope)
        }
    }

    private fun startWebSocketAudioBridge(
        wsUrl: String,
        callerId: String,
        destinationNumber: String,
        gatewayToken: String?,
        onBridgeEvent: (String) -> Unit
    ) {
        val minPlayBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_BYTES * 2)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minPlayBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        track?.play()
        audioTrack = track

        val reqBuilder = Request.Builder().url(wsUrl)
        if (!gatewayToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $gatewayToken")
        }

        webSocket = okHttpClient.newWebSocket(
            reqBuilder.build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    _voiceBridgeConnected.value = true
                    val handshake = JSONObject().apply {
                        put("event", "start_call")
                        put("from", callerId)
                        put("to", destinationNumber)
                        put("sampleRate", SAMPLE_RATE)
                        put("encoding", "pcm16")
                    }
                    webSocket.send(handshake.toString())
                    onBridgeEvent("ভয়েস ব্রিজ সংযুক্ত")
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val data = bytes.toByteArray()
                    runCatching { audioTrack?.write(data, 0, data.size) }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    _voiceBridgeConnected.value = false
                    onBridgeEvent(t.localizedMessage ?: "ভয়েস স্ট্রিম বিচ্ছিন্ন হয়েছে")
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    _voiceBridgeConnected.value = false
                }
            }
        )
    }

    private fun startMicrophoneCapture(scope: CoroutineScope) {
        val minRecBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_BYTES * 2)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minRecBuf
            )
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        } ?: return

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            return
        }

        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }

        audioRecord = record
        runCatching { record.startRecording() }

        captureJob = scope.launch {
            val buffer = ByteArray(FRAME_BYTES)
            while (isActive) {
                val bytesRead = runCatching { record.read(buffer, 0, buffer.size) }.getOrDefault(-1)
                if (bytesRead > 0) {
                    if (_isMuted.value) {
                        _micLevel.value = 0f
                    } else {
                        _micLevel.value = computeNormalizedPeak(buffer, bytesRead)
                        webSocket?.send(buffer.toByteString(0, bytesRead))
                    }
                } else {
                    delay(30L)
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        runCatching { audioManager.isMicrophoneMute = muted }
        if (muted) _micLevel.value = 0f
    }

    fun setSpeaker(enabled: Boolean) {
        _isSpeakerOn.value = enabled
        runCatching { audioManager.isSpeakerphoneOn = enabled }
    }

    fun playDtmf(digit: Char) {
        val toneType = when (digit) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        runCatching { toneGenerator?.startTone(toneType, 140) }
        webSocket?.let { ws ->
            val payload = JSONObject().apply {
                put("event", "dtmf")
                put("digit", digit.toString())
            }
            ws.send(payload.toString())
        }
    }

    fun stopSession() {
        captureJob?.cancel()
        captureJob = null
        engineScope?.cancel()
        engineScope = null

        runCatching { echoCanceler?.release() }
        echoCanceler = null

        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null

        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null

        runCatching { webSocket?.close(1000, "Call ended") }
        webSocket = null

        runCatching { toneGenerator?.release() }
        toneGenerator = null

        runCatching {
            audioManager.isMicrophoneMute = false
            audioManager.isSpeakerphoneOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
        }

        _micLevel.value = 0f
        _isMuted.value = false
        _isSpeakerOn.value = false
        _voiceBridgeConnected.value = false
    }

    private fun computeNormalizedPeak(pcmBytes: ByteArray, length: Int): Float {
        var maxSample = 0
        var i = 0
        while (i + 1 < length) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = (high shl 8) or low
            val magnitude = abs(sample)
            if (magnitude > maxSample) maxSample = magnitude
            i += 2
        }
        return (maxSample / 12000f).coerceIn(0f, 1f)
    }

    private companion object {
        const val SAMPLE_RATE = 16000
        const val FRAME_BYTES = 640 // 20 ms of 16 kHz mono 16-bit PCM
    }
}
