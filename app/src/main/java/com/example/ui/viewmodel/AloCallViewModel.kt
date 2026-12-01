package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ActiveCallSession
import com.example.data.model.CallLog
import com.example.data.model.CallLogType
import com.example.data.model.CallPhase
import com.example.data.model.CallerNumber
import com.example.data.model.GatewayProvider
import com.example.data.model.MinuteOffer
import com.example.data.model.ProviderConfig
import com.example.data.model.RechargeRequest
import com.example.data.model.RechargeVoucher
import com.example.data.model.UiState
import com.example.data.model.UserAccount
import com.example.data.remote.GatewayResult
import com.example.data.remote.InternetStatus
import com.example.data.remote.NetworkMonitor
import com.example.data.remote.TelecomGatewayService
import com.example.data.remote.VoipVoiceEngine
import com.example.data.repository.TelecomRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class AloCallViewModel(
    private val repository: TelecomRepository,
    private val gatewayService: TelecomGatewayService,
    private val networkMonitor: NetworkMonitor,
    private val voipVoiceEngine: VoipVoiceEngine,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String
) : ViewModel() {

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _isCustomerPreview = MutableStateFlow(false)
    val isCustomerPreview: StateFlow<Boolean> = _isCustomerPreview.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastUsedCallerId = MutableStateFlow<String?>(null)
    private val _selectedCallerIndex = MutableStateFlow(0)

    private val _activeCallSession = MutableStateFlow<ActiveCallSession?>(null)
    val activeCallSession: StateFlow<ActiveCallSession?> = _activeCallSession.asStateFlow()

    private var activeCallTimerJob: Job? = null

    val internetStatus: StateFlow<InternetStatus> = networkMonitor.status
    val micLevel: StateFlow<Float> = voipVoiceEngine.micLevel
    val isMuted: StateFlow<Boolean> = voipVoiceEngine.isMuted
    val isSpeakerOn: StateFlow<Boolean> = voipVoiceEngine.isSpeakerOn
    val isLiveVoiceBridge: StateFlow<Boolean> = voipVoiceEngine.voiceBridgeConnected

    sealed interface DeviceAction {
        data class Dial(val phoneNumber: String) : DeviceAction
        data class Sms(val phoneNumber: String, val messageBody: String) : DeviceAction
    }

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 10)
    val events = _events.asSharedFlow()

    private val _deviceActions = MutableSharedFlow<DeviceAction>(extraBufferCapacity = 5)
    val deviceActions = _deviceActions.asSharedFlow()

    fun hasRecordAudioPermission(): Boolean = voipVoiceEngine.hasRecordAudioPermission()

    fun isGatewayConfiguredFor(config: ProviderConfig): Boolean =
        gatewayService.isConfigured(config)

    fun gatewayGuidanceFor(config: ProviderConfig): String =
        gatewayService.getMissingConfigGuidance(config)

    val userAccount: StateFlow<UiState<UserAccount?>> =
        repository.observeUserAccount(currentUserId)
            .toUiState("প্রোফাইল লোড করা যায়নি")

    val providerConfig: StateFlow<UiState<ProviderConfig>> =
        repository.observeProviderConfig()
            .toUiState("প্রভাইডার সেটিংস লোড করা যায়নি")

    val minuteOffers: StateFlow<UiState<List<MinuteOffer>>> =
        repository.observeMinuteOffers()
            .toUiState("অফার লোড করা যায়নি")

    val callerNumbers: StateFlow<UiState<List<CallerNumber>>> =
        repository.observeCallerNumbers()
            .toUiState("নাম্বার পুল লোড করা যায়নি")

    val callLogs: StateFlow<UiState<List<CallLog>>> =
        repository.observeCallLogs(currentUserId)
            .toUiState("কল হিস্ট্রি লোড করা যায়নি")

    val rechargeRequests: StateFlow<UiState<List<RechargeRequest>>> =
        _isAdmin.flatMapLatest { admin ->
            repository.observeRechargeRequests(currentUserId, admin)
        }.toUiState("রিচার্জ তালিকা লোড করা যায়নি")

    val vouchers: StateFlow<UiState<List<RechargeVoucher>>> =
        _isAdmin.flatMapLatest { admin ->
            if (admin) repository.observeVouchers() else flowOf(emptyList())
        }.toUiState("ভাউচার লোড করা যায়নি")

    val adminUsers: StateFlow<UiState<List<UserAccount>>> =
        _isAdmin.flatMapLatest { admin ->
            if (admin) repository.observeAllUsersForAdmin() else flowOf(emptyList())
        }.toUiState("ইউজার তালিকা লোড করা যায়নি")

    val nextRotatedCallerNumber: StateFlow<CallerNumber?> = combine(
        callerNumbers,
        providerConfig,
        _lastUsedCallerId,
        _selectedCallerIndex
    ) { numbersState, configState, lastUsed, manualIndex ->
        val activePool = (numbersState as? UiState.Success)?.data?.filter { it.active }.orEmpty()
        if (activePool.isEmpty()) return@combine null
        val rotate = (configState as? UiState.Success)?.data?.rotateCallerId ?: true
        if (rotate) {
            val candidates = activePool.filter { it.phoneNumber != lastUsed }
            if (candidates.isNotEmpty()) {
                candidates[manualIndex % candidates.size]
            } else {
                activePool[manualIndex % activePool.size]
            }
        } else {
            activePool[manualIndex % activePool.size]
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    init {
        viewModelScope.launch {
            val admin = repository.checkIsAdmin(currentUserId, userEmail)
            _isAdmin.value = admin
            repository.ensureUserAndProviderInitialized(
                userId = currentUserId,
                displayName = userDisplayName,
                email = userEmail,
                isAdmin = admin
            )
        }
    }

    fun toggleCustomerPreview() {
        _isCustomerPreview.value = !_isCustomerPreview.value
    }

    fun cycleNextCallerNumber() {
        _selectedCallerIndex.value = _selectedCallerIndex.value + 1
    }

    fun toggleMute() {
        voipVoiceEngine.setMuted(!voipVoiceEngine.isMuted.value)
    }

    fun toggleSpeaker() {
        voipVoiceEngine.setSpeaker(!voipVoiceEngine.isSpeakerOn.value)
    }

    fun pressDtmf(digit: Char) {
        voipVoiceEngine.playDtmf(digit)
    }

    fun placeOutgoingCall(destination: String) {
        if (_activeCallSession.value != null) return

        val account = (userAccount.value as? UiState.Success)?.data
        if (account == null) {
            emitMessage("অ্যাকাউন্ট তথ্য লোড হচ্ছে, একটু অপেক্ষা করুন।")
            return
        }
        val cleanDest = normalizePhoneNumber(destination)
        if (cleanDest.length < 7) {
            emitMessage("কান্ট্রি কোডসহ সঠিক নাম্বার দিন (যেমন +88017... বা +1...)।")
            return
        }
        val config = (providerConfig.value as? UiState.Success)?.data ?: ProviderConfig()
        val gateway = GatewayProvider.fromRaw(config.gatewayProvider)
        val caller = nextRotatedCallerNumber.value

        if (gateway != GatewayProvider.DEVICE_CARRIER) {
            if (!networkMonitor.refresh().isOnline) {
                emitMessage("ইন্টারনেট সংযোগ নেই! কল দিতে Wi-Fi বা মোবাইল ডেটা চালু করুন।")
                return
            }
            if (account.minutesBalance <= 0L) {
                emitMessage("আপনার অ্যাপ মিনিট ০ (সিম ব্যালেন্স লাগবে না)। 'অফার ও রিচার্জ' থেকে মিনিট নিন।")
                return
            }
            if (gateway != GatewayProvider.SANDBOX_PREVIEW && caller == null) {
                emitMessage("কোনো ভার্চুয়াল কলার-আইডি নাম্বার সক্রিয় নেই। প্রভাইডার সেটিংসে নাম্বার যুক্ত করুন।")
                return
            }
        }

        val callerLabel = caller?.phoneNumber
            ?: if (gateway == GatewayProvider.DEVICE_CARRIER) "Device SIM" else "FJRiyad-VoIP"

        viewModelScope.launch {
            _isBusy.value = true
            when (val res = gatewayService.placeOutgoingCall(config, callerLabel, cleanDest)) {
                is GatewayResult.NotConfigured -> {
                    emitMessage(res.guidance)
                }
                is GatewayResult.Failure -> {
                    emitMessage("কল ব্যর্থ হয়েছে: ${res.message}")
                }
                is GatewayResult.LaunchDeviceDialer -> {
                    _deviceActions.tryEmit(DeviceAction.Dial(res.destinationNumber))
                    repository.recordOutgoingActivity(
                        userId = currentUserId,
                        account = account,
                        type = CallLogType.CALL,
                        destinationNumber = cleanDest,
                        callerNumber = null,
                        fallbackCallerLabel = "Device SIM",
                        messageBody = null,
                        gatewaySid = "SIM-DIAL",
                        minutesCost = 0L,
                        smsCost = 0L,
                        status = "DEVICE_SIM"
                    )
                    emitMessage("ফোনের সিম ডায়ালার খোলা হচ্ছে ($cleanDest)")
                }
                is GatewayResult.LaunchDeviceSms -> Unit
                is GatewayResult.Success -> {
                    _lastUsedCallerId.value = callerLabel
                    _selectedCallerIndex.value += 1

                    val wsBridgeUrl = when {
                        gatewayService.isValidWebSocketUrl(config.customWebhookUrl) -> config.customWebhookUrl.trim()
                        gatewayService.isValidWebSocketUrl(config.voiceBridgeUrl) -> config.voiceBridgeUrl.trim()
                        else -> null
                    }

                    val session = ActiveCallSession(
                        destinationNumber = cleanDest,
                        callerNumber = caller,
                        callerLabel = callerLabel,
                        gatewayProvider = gateway,
                        gatewaySid = res.sid,
                        gatewayStatus = res.status,
                        webSocketBridgeUrl = wsBridgeUrl,
                        phase = CallPhase.RINGING,
                        elapsedSeconds = 0L,
                        isLiveAudioBridge = wsBridgeUrl != null
                    )
                    _activeCallSession.value = session

                    voipVoiceEngine.startSession(
                        webSocketBridgeUrl = wsBridgeUrl,
                        callerId = callerLabel,
                        destinationNumber = cleanDest,
                        gatewayToken = gatewayService.customTokenOrNull(),
                        onBridgeEvent = { msg -> emitMessage(msg) }
                    )

                    activeCallTimerJob?.cancel()
                    activeCallTimerJob = viewModelScope.launch {
                        delay(1500L)
                        _activeCallSession.update { cur ->
                            cur?.copy(phase = CallPhase.CONNECTED)
                        }
                        while (isActive && _activeCallSession.value != null) {
                            delay(1000L)
                            _activeCallSession.update { cur ->
                                cur?.copy(elapsedSeconds = cur.elapsedSeconds + 1L)
                            }
                        }
                    }
                }
            }
            _isBusy.value = false
        }
    }

    fun endActiveCall() {
        val session = _activeCallSession.value ?: return
        activeCallTimerJob?.cancel()
        activeCallTimerJob = null
        voipVoiceEngine.stopSession()
        _activeCallSession.value = null

        val account = (userAccount.value as? UiState.Success)?.data ?: return
        val usedMinutes = if (session.phase == CallPhase.CONNECTED) {
            ((session.elapsedSeconds + 59L) / 60L)
                .coerceAtLeast(1L)
                .coerceAtMost(account.minutesBalance.coerceAtLeast(0L))
        } else {
            0L
        }
        val finalStatus = if (session.phase == CallPhase.CONNECTED) {
            "${session.gatewayStatus} (${session.elapsedSeconds}s)"
        } else {
            "CANCELLED"
        }

        viewModelScope.launch {
            val saved = repository.recordOutgoingActivity(
                userId = currentUserId,
                account = account,
                type = CallLogType.CALL,
                destinationNumber = session.destinationNumber,
                callerNumber = session.callerNumber,
                fallbackCallerLabel = session.callerLabel,
                messageBody = null,
                gatewaySid = session.gatewaySid,
                minutesCost = usedMinutes,
                smsCost = 0L,
                status = finalStatus
            )
            if (saved.isSuccess) {
                emitMessage(
                    if (usedMinutes > 0L) "কল শেষ হয়েছে (${session.elapsedSeconds} সেকেন্ড • -$usedMinutes মিনিট)"
                    else "কল কাটা হয়েছে"
                )
            } else {
                emitMessage("কল লগ সংরক্ষণ করতে সমস্যা হয়েছে।")
            }
        }
    }

    fun sendOutgoingSms(destination: String, message: String) {
        val account = (userAccount.value as? UiState.Success)?.data
        if (account == null) {
            emitMessage("অ্যাকাউন্ট তথ্য লোড হচ্ছে, একটু অপেক্ষা করুন।")
            return
        }
        val cleanDest = normalizePhoneNumber(destination)
        if (cleanDest.length < 7) {
            emitMessage("কান্ট্রি কোডসহ সঠিক নাম্বার দিন।")
            return
        }
        val cleanMsg = message.trim()
        if (cleanMsg.isEmpty()) {
            emitMessage("মেসেজ লিখুন।")
            return
        }
        val config = (providerConfig.value as? UiState.Success)?.data ?: ProviderConfig()
        val gateway = GatewayProvider.fromRaw(config.gatewayProvider)
        val caller = nextRotatedCallerNumber.value

        if (gateway != GatewayProvider.DEVICE_CARRIER) {
            if (!networkMonitor.refresh().isOnline) {
                emitMessage("ইন্টারনেট সংযোগ নেই! SMS পাঠাতে Wi-Fi বা মোবাইল ডেটা চালু করুন।")
                return
            }
            if (account.smsBalance <= 0L && account.minutesBalance <= 0L) {
                emitMessage("আপনার SMS বা মিনিট ব্যালেন্স নেই। 'অফার ও রিচার্জ' থেকে নিন।")
                return
            }
            if (gateway != GatewayProvider.SANDBOX_PREVIEW && caller == null) {
                emitMessage("কোনো ভার্চুয়াল কলার-আইডি নাম্বার সক্রিয় নেই।")
                return
            }
        }

        val callerLabel = caller?.phoneNumber
            ?: if (gateway == GatewayProvider.DEVICE_CARRIER) "Device SIM" else "FJRiyad-VoIP"

        viewModelScope.launch {
            _isBusy.value = true
            when (val res = gatewayService.sendOutgoingSms(config, callerLabel, cleanDest, cleanMsg)) {
                is GatewayResult.NotConfigured -> {
                    emitMessage(res.guidance)
                }
                is GatewayResult.Failure -> {
                    emitMessage("SMS ব্যর্থ হয়েছে: ${res.message}")
                }
                is GatewayResult.LaunchDeviceSms -> {
                    _deviceActions.tryEmit(DeviceAction.Sms(res.destinationNumber, res.messageBody))
                    repository.recordOutgoingActivity(
                        userId = currentUserId,
                        account = account,
                        type = CallLogType.SMS,
                        destinationNumber = cleanDest,
                        callerNumber = null,
                        fallbackCallerLabel = "Device SIM",
                        messageBody = cleanMsg,
                        gatewaySid = "SIM-SMS",
                        minutesCost = 0L,
                        smsCost = 0L,
                        status = "DEVICE_SIM"
                    )
                    emitMessage("ফোনের SMS অ্যাপ খোলা হচ্ছে ($cleanDest)")
                }
                is GatewayResult.LaunchDeviceDialer -> Unit
                is GatewayResult.Success -> {
                    _lastUsedCallerId.value = callerLabel
                    _selectedCallerIndex.value += 1
                    val useSmsBal = account.smsBalance > 0L
                    val saved = repository.recordOutgoingActivity(
                        userId = currentUserId,
                        account = account,
                        type = CallLogType.SMS,
                        destinationNumber = cleanDest,
                        callerNumber = caller,
                        fallbackCallerLabel = callerLabel,
                        messageBody = cleanMsg,
                        gatewaySid = res.sid,
                        minutesCost = if (useSmsBal) 0L else 1L,
                        smsCost = if (useSmsBal) 1L else 0L,
                        status = res.status
                    )
                    if (saved.isSuccess) {
                        val suffix = if (gateway == GatewayProvider.SANDBOX_PREVIEW) " [টেস্ট মোড]" else ""
                        emitMessage("SMS পাঠানো হয়েছে ($callerLabel থেকে)$suffix")
                    } else {
                        emitMessage("SMS লগ সংরক্ষণ করতে সমস্যা হয়েছে।")
                    }
                }
            }
            _isBusy.value = false
        }
    }

    fun submitRecharge(offer: MinuteOffer, paymentMethod: String, trxId: String, onDone: () -> Unit) {
        val account = (userAccount.value as? UiState.Success)?.data
        if (account == null) {
            emitMessage("অ্যাকাউন্ট লোড হয়নি।")
            return
        }
        val autoApprove = (providerConfig.value as? UiState.Success)?.data?.autoApproveRecharge ?: false
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.submitRechargeOrder(account, offer, paymentMethod, trxId, autoApprove)
            _isBusy.value = false
            result.onSuccess { instant ->
                if (instant) {
                    emitMessage("অটো-রিচার্জ সফল! +${offer.minutes} মিনিট ও +${offer.smsCount} SMS যোগ হয়েছে।")
                } else {
                    emitMessage("রিচার্জ অনুরোধ জমা হয়েছে। প্রভাইডার অনুমোদন করলে ব্যালেন্স যোগ হবে।")
                }
                onDone()
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "রিচার্জ জমা দেওয়া যায়নি।")
            }
        }
    }

    fun redeemVoucher(code: String, onDone: () -> Unit) {
        val account = (userAccount.value as? UiState.Success)?.data
        if (account == null) {
            emitMessage("অ্যাকাউন্ট লোড হয়নি।")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.redeemVoucherPin(account, code)
            _isBusy.value = false
            result.onSuccess { voucher ->
                emitMessage("পিন সফল! +${voucher.minutes} মিনিট ও +${voucher.smsCount} SMS অটো ক্রেডিট হয়েছে।")
                onDone()
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "পিন রিচার্জ ব্যর্থ হয়েছে।")
            }
        }
    }

    // --- Provider Admin Actions ---

    fun saveOffer(offer: MinuteOffer, onDone: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveMinuteOffer(offer)
                .onSuccess {
                    emitMessage("মিনিট অফার সংরক্ষিত হয়েছে।")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "অফার সেভ করা যায়নি।") }
            _isBusy.value = false
        }
    }

    fun toggleOffer(offerId: String, active: Boolean) {
        viewModelScope.launch {
            repository.toggleOfferActive(offerId, active)
                .onFailure { emitMessage("অফার স্ট্যাটাস পরিবর্তন করা যায়নি।") }
        }
    }

    fun deleteOffer(offerId: String) {
        viewModelScope.launch {
            repository.deleteMinuteOffer(offerId)
                .onSuccess { emitMessage("অফার মুছে ফেলা হয়েছে।") }
                .onFailure { emitMessage("অফার মোছা যায়নি।") }
        }
    }

    fun addCallerNumber(phone: String, label: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addCallerNumber(phone, label)
                .onSuccess {
                    emitMessage("নতুন কলার-আইডি নাম্বার যুক্ত হয়েছে।")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "নাম্বার যোগ করা যায়নি।") }
            _isBusy.value = false
        }
    }

    fun toggleCallerNumber(numberId: String, active: Boolean) {
        viewModelScope.launch {
            repository.toggleCallerNumberActive(numberId, active)
                .onFailure { emitMessage("নাম্বার স্ট্যাটাস আপডেট করা যায়নি।") }
        }
    }

    fun deleteCallerNumber(numberId: String) {
        viewModelScope.launch {
            repository.deleteCallerNumber(numberId)
                .onSuccess { emitMessage("নাম্বার মুছে ফেলা হয়েছে।") }
                .onFailure { emitMessage("নাম্বার মোছা যায়নি।") }
        }
    }

    fun createVoucher(customCode: String, minutes: Long, smsCount: Long, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.createRechargeVoucher(customCode, minutes, smsCount)
                .onSuccess { code ->
                    emitMessage("ভাউচার পিন তৈরি হয়েছে: $code")
                    onCreated(code)
                }
                .onFailure { emitMessage(it.localizedMessage ?: "ভাউচার তৈরি করা যায়নি।") }
            _isBusy.value = false
        }
    }

    fun approveRequest(request: RechargeRequest) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.approveRechargeRequest(request)
                .onSuccess { emitMessage("${request.userName} কে +${request.minutes} মিনিট অনুমোদন করা হয়েছে।") }
                .onFailure { emitMessage("অনুমোদন করতে সমস্যা হয়েছে।") }
            _isBusy.value = false
        }
    }

    fun rejectRequest(requestId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.rejectRechargeRequest(requestId)
                .onSuccess { emitMessage("অনুরোধ বাতিল করা হয়েছে।") }
                .onFailure { emitMessage("বাতিল করতে সমস্যা হয়েছে।") }
            _isBusy.value = false
        }
    }

    fun creditUser(userId: String, minutes: Long, sms: Long, onDone: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.creditUserDirectly(userId, minutes, sms)
                .onSuccess {
                    emitMessage("ইউজারের ব্যালেন্স আপডেট হয়েছে।")
                    onDone()
                }
                .onFailure { emitMessage("ব্যালেন্স যোগ করা যায়নি।") }
            _isBusy.value = false
        }
    }

    fun saveProviderConfig(config: ProviderConfig) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveProviderConfig(config)
                .onSuccess { emitMessage("প্রভাইডার সেটিংস সেভ হয়েছে।") }
                .onFailure { emitMessage(it.localizedMessage ?: "সেটিংস সেভ করা যায়নি।") }
            _isBusy.value = false
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeCallTimerJob?.cancel()
        voipVoiceEngine.stopSession()
        networkMonitor.release()
    }

    private fun normalizePhoneNumber(input: String): String {
        val cleaned = input.trim().filter { it.isDigit() || it == '+' }
        return if (cleaned.startsWith("01") && cleaned.length == 11) {
            "+88$cleaned"
        } else if (cleaned.startsWith("880") && !cleaned.startsWith("+")) {
            "+$cleaned"
        } else {
            cleaned
        }
    }

    private fun emitMessage(message: String) {
        _events.tryEmit(message)
    }

    private fun <T> Flow<T>.toUiState(fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Stream error", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private companion object {
        const val TAG = "FJRiyadVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
