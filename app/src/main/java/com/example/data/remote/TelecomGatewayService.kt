package com.example.data.remote

import com.example.BuildConfig
import com.example.data.model.GatewayProvider
import com.example.data.model.ProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface GatewayResult {
    data class Success(val sid: String, val status: String) : GatewayResult
    data class LaunchDeviceDialer(val destinationNumber: String) : GatewayResult
    data class LaunchDeviceSms(val destinationNumber: String, val messageBody: String) : GatewayResult
    data class NotConfigured(val guidance: String) : GatewayResult
    data class Failure(val message: String) : GatewayResult
}

class TelecomGatewayService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val customGatewayToken: String
        get() = BuildConfig.CUSTOM_GATEWAY_TOKEN.trim().takeIf { it != "MY_CUSTOM_GATEWAY_TOKEN" }.orEmpty()

    private val plivoAuthId: String
        get() = BuildConfig.PLIVO_AUTH_ID.trim().takeIf { it != "MY_PLIVO_AUTH_ID" }.orEmpty()

    private val plivoAuthToken: String
        get() = BuildConfig.PLIVO_AUTH_TOKEN.trim().takeIf { it != "MY_PLIVO_AUTH_TOKEN" }.orEmpty()

    private val telnyxApiKey: String
        get() = BuildConfig.TELNYX_API_KEY.trim().takeIf { it != "MY_TELNYX_API_KEY" }.orEmpty()

    private val twilioSid: String
        get() = BuildConfig.TWILIO_ACCOUNT_SID.trim().takeIf { it != "MY_TWILIO_ACCOUNT_SID" }.orEmpty()

    private val twilioToken: String
        get() = BuildConfig.TWILIO_AUTH_TOKEN.trim().takeIf { it != "MY_TWILIO_AUTH_TOKEN" }.orEmpty()

    fun customTokenOrNull(): String? = customGatewayToken.takeIf { it.isNotBlank() }

    fun isConfigured(config: ProviderConfig): Boolean {
        return when (GatewayProvider.fromRaw(config.gatewayProvider)) {
            GatewayProvider.DEVICE_CARRIER -> true
            GatewayProvider.SANDBOX_PREVIEW -> true
            GatewayProvider.CUSTOM_WEBHOOK ->
                isValidHttpUrl(config.customWebhookUrl) || isValidWebSocketUrl(config.customWebhookUrl)
            GatewayProvider.PLIVO -> plivoAuthId.isNotBlank() && plivoAuthToken.isNotBlank()
            GatewayProvider.TELNYX -> telnyxApiKey.isNotBlank() && config.telnyxConnectionId.isNotBlank()
            GatewayProvider.TWILIO -> twilioSid.isNotBlank() && twilioToken.isNotBlank()
        }
    }

    fun getMissingConfigGuidance(config: ProviderConfig): String {
        return when (GatewayProvider.fromRaw(config.gatewayProvider)) {
            GatewayProvider.DEVICE_CARRIER ->
                "ফোনের সিম ডায়ালার মোড চালু — এতে আপনার নিজের সিম কার্ডের ব্যালেন্স ও নাম্বার ব্যবহৃত হবে।"
            GatewayProvider.SANDBOX_PREVIEW ->
                "ইন-অ্যাপ ভয়েস টেস্ট মোড সক্রিয় — সিম ব্যালেন্স ছাড়াই Viber Out স্টাইলের কল স্ক্রিন, মাইক ও মিনিট সিস্টেম পরীক্ষা করুন। বাস্তব অফলাইন ফোনে কথা বলতে প্রভাইডার সেটিংসে VoIP/SIP বা WebSocket সার্ভার যুক্ত করুন।"
            GatewayProvider.CUSTOM_WEBHOOK ->
                "নিজস্ব VoIP/SIP/WebSocket সার্ভার চালু করতে প্রভাইডার > সেটিংস ট্যাবে https:// বা wss:// Gateway URL দিন।"
            GatewayProvider.PLIVO ->
                "Plivo চালু করতে AI Studio Secrets প্যানেলে PLIVO_AUTH_ID ও PLIVO_AUTH_TOKEN সেট করুন।"
            GatewayProvider.TELNYX ->
                "Telnyx চালু করতে প্রভাইডার > সেটিংসে Connection ID দিন এবং Secrets প্যানেলে TELNYX_API_KEY সেট করুন।"
            GatewayProvider.TWILIO ->
                "Twilio চালু করতে AI Studio Secrets প্যানেলে TWILIO_ACCOUNT_SID ও TWILIO_AUTH_TOKEN সেট করুন।"
        }
    }

    suspend fun placeOutgoingCall(
        config: ProviderConfig,
        fromNumber: String,
        toNumber: String
    ): GatewayResult = withContext(Dispatchers.IO) {
        if (!isConfigured(config)) {
            return@withContext GatewayResult.NotConfigured(getMissingConfigGuidance(config))
        }
        val cleanFrom = fromNumber.trim()
        val cleanTo = toNumber.trim()

        when (GatewayProvider.fromRaw(config.gatewayProvider)) {
            GatewayProvider.DEVICE_CARRIER -> {
                GatewayResult.LaunchDeviceDialer(cleanTo)
            }

            GatewayProvider.SANDBOX_PREVIEW -> {
                GatewayResult.Success(
                    sid = "SBX-${System.currentTimeMillis()}",
                    status = "SANDBOX_TEST"
                )
            }

            GatewayProvider.CUSTOM_WEBHOOK -> {
                val targetUrl = config.customWebhookUrl.trim()
                if (isValidWebSocketUrl(targetUrl)) {
                    GatewayResult.Success(
                        sid = "WS-${System.currentTimeMillis()}",
                        status = "VOIP_WS_READY"
                    )
                } else {
                    val payload = JSONObject().apply {
                        put("type", "CALL")
                        put("from", cleanFrom)
                        put("to", cleanTo)
                        put("outgoingOnly", true)
                    }
                    val builder = Request.Builder()
                        .url(targetUrl)
                        .post(payload.toString().toRequestBody(jsonMediaType))
                    if (customGatewayToken.isNotBlank()) {
                        builder.header("Authorization", "Bearer $customGatewayToken")
                    }
                    executeRequest(builder.build(), sidKeys = listOf("callId", "id", "sid", "uuid"))
                }
            }

            GatewayProvider.PLIVO -> {
                val answerUrl = config.voiceBridgeUrl.trim().takeIf { isValidHttpUrl(it) }
                    ?: "https://s3.amazonaws.com/static.plivo.com/answer.xml"
                val payload = JSONObject().apply {
                    put("from", cleanFrom.removePrefix("+"))
                    put("to", cleanTo.removePrefix("+"))
                    put("answer_url", answerUrl)
                    put("answer_method", "GET")
                }
                val request = Request.Builder()
                    .url("https://api.plivo.com/v1/Account/$plivoAuthId/Call/")
                    .header("Authorization", Credentials.basic(plivoAuthId, plivoAuthToken))
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                executeRequest(request, sidKeys = listOf("request_uuid", "api_id"))
            }

            GatewayProvider.TELNYX -> {
                val payload = JSONObject().apply {
                    put("connection_id", config.telnyxConnectionId.trim())
                    put("from", cleanFrom)
                    put("to", cleanTo)
                }
                val request = Request.Builder()
                    .url("https://api.telnyx.com/v2/calls")
                    .header("Authorization", "Bearer $telnyxApiKey")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                executeRequest(request, sidKeys = listOf("call_control_id", "call_session_id", "id"))
            }

            GatewayProvider.TWILIO -> {
                val bodyBuilder = FormBody.Builder()
                    .add("To", cleanTo)
                    .add("From", cleanFrom)
                val bridgeUrl = config.voiceBridgeUrl.trim()
                if (isValidHttpUrl(bridgeUrl)) {
                    bodyBuilder.add("Url", bridgeUrl)
                } else {
                    bodyBuilder.add(
                        "Twiml",
                        "<Response><Say voice=\"alice\">Connecting your FJRiyad Calling outgoing call.</Say><Pause length=\"30\"/></Response>"
                    )
                }
                val request = Request.Builder()
                    .url("https://api.twilio.com/2010-04-01/Accounts/$twilioSid/Calls.json")
                    .header("Authorization", Credentials.basic(twilioSid, twilioToken))
                    .post(bodyBuilder.build())
                    .build()
                executeRequest(request, sidKeys = listOf("sid"))
            }
        }
    }

    suspend fun sendOutgoingSms(
        config: ProviderConfig,
        fromNumber: String,
        toNumber: String,
        messageBody: String
    ): GatewayResult = withContext(Dispatchers.IO) {
        if (!isConfigured(config)) {
            return@withContext GatewayResult.NotConfigured(getMissingConfigGuidance(config))
        }
        val cleanFrom = fromNumber.trim()
        val cleanTo = toNumber.trim()
        val cleanMsg = messageBody.trim()

        when (GatewayProvider.fromRaw(config.gatewayProvider)) {
            GatewayProvider.DEVICE_CARRIER -> {
                GatewayResult.LaunchDeviceSms(cleanTo, cleanMsg)
            }

            GatewayProvider.SANDBOX_PREVIEW -> {
                GatewayResult.Success(
                    sid = "SBX-SMS-${System.currentTimeMillis()}",
                    status = "SANDBOX_TEST"
                )
            }

            GatewayProvider.CUSTOM_WEBHOOK -> {
                val targetUrl = config.customWebhookUrl.trim()
                if (!isValidHttpUrl(targetUrl)) {
                    GatewayResult.Failure("SMS পাঠাতে HTTPS Gateway URL প্রয়োজন (wss:// শুধু ভয়েস অডিও স্ট্রিমের জন্য)।")
                } else {
                    val payload = JSONObject().apply {
                        put("type", "SMS")
                        put("from", cleanFrom)
                        put("to", cleanTo)
                        put("message", cleanMsg)
                        put("outgoingOnly", true)
                    }
                    val builder = Request.Builder()
                        .url(targetUrl)
                        .post(payload.toString().toRequestBody(jsonMediaType))
                    if (customGatewayToken.isNotBlank()) {
                        builder.header("Authorization", "Bearer $customGatewayToken")
                    }
                    executeRequest(builder.build(), sidKeys = listOf("messageId", "id", "sid", "uuid"))
                }
            }

            GatewayProvider.PLIVO -> {
                val payload = JSONObject().apply {
                    put("src", cleanFrom.removePrefix("+"))
                    put("dst", cleanTo.removePrefix("+"))
                    put("text", cleanMsg)
                }
                val request = Request.Builder()
                    .url("https://api.plivo.com/v1/Account/$plivoAuthId/Message/")
                    .header("Authorization", Credentials.basic(plivoAuthId, plivoAuthToken))
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                executeRequest(request, sidKeys = listOf("message_uuid", "api_id"))
            }

            GatewayProvider.TELNYX -> {
                val payload = JSONObject().apply {
                    put("from", cleanFrom)
                    put("to", cleanTo)
                    put("text", cleanMsg)
                }
                val request = Request.Builder()
                    .url("https://api.telnyx.com/v2/messages")
                    .header("Authorization", "Bearer $telnyxApiKey")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                executeRequest(request, sidKeys = listOf("id"))
            }

            GatewayProvider.TWILIO -> {
                val body = FormBody.Builder()
                    .add("To", cleanTo)
                    .add("From", cleanFrom)
                    .add("Body", cleanMsg)
                    .build()
                val request = Request.Builder()
                    .url("https://api.twilio.com/2010-04-01/Accounts/$twilioSid/Messages.json")
                    .header("Authorization", Credentials.basic(twilioSid, twilioToken))
                    .post(body)
                    .build()
                executeRequest(request, sidKeys = listOf("sid"))
            }
        }
    }

    private fun isValidHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }

    fun isValidWebSocketUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("wss://") || trimmed.startsWith("ws://")
    }

    private fun executeRequest(request: Request, sidKeys: List<String>): GatewayResult {
        return try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                if (response.isSuccessful) {
                    val dataObj = json?.optJSONObject("data") ?: json
                    val resolvedSid = sidKeys.firstNotNullOfOrNull { key ->
                        val v = dataObj?.opt(key)
                        when (v) {
                            is JSONArray -> v.optString(0).takeIf { it.isNotBlank() }
                            is String -> v.takeIf { it.isNotBlank() }
                            else -> null
                        }
                    } ?: "GW-${System.currentTimeMillis()}"
                    val status = dataObj?.optString("status").orEmpty()
                        .uppercase().ifBlank { "QUEUED" }
                    GatewayResult.Success(sid = resolvedSid, status = status)
                } else {
                    val errorMsg = json?.optString("message").orEmpty()
                        .ifBlank { json?.optString("error").orEmpty() }
                        .ifBlank { "Gateway HTTP ${response.code}" }
                    GatewayResult.Failure(errorMsg)
                }
            }
        } catch (e: Exception) {
            GatewayResult.Failure(e.localizedMessage ?: "Network error contacting VoIP gateway")
        }
    }
}
