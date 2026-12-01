package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class CallLogType {
    CALL,
    SMS;

    companion object {
        fun fromRaw(raw: String?): CallLogType =
            entries.firstOrNull { it.name == raw } ?: CALL
    }
}

enum class RechargeStatus {
    PENDING,
    APPROVED,
    REJECTED;

    companion object {
        fun fromRaw(raw: String?): RechargeStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class CallPhase {
    RINGING,
    CONNECTED
}

data class ActiveCallSession(
    val destinationNumber: String,
    val callerNumber: CallerNumber?,
    val callerLabel: String,
    val gatewayProvider: GatewayProvider,
    val gatewaySid: String,
    val gatewayStatus: String,
    val webSocketBridgeUrl: String? = null,
    val phase: CallPhase = CallPhase.RINGING,
    val elapsedSeconds: Long = 0L,
    val isLiveAudioBridge: Boolean = false
)

enum class GatewayProvider(val label: String) {
    SANDBOX_PREVIEW("ইন-অ্যাপ ভয়েস টেস্ট (অ্যাকাউন্ট ছাড়া)"),
    CUSTOM_WEBHOOK("নিজস্ব VoIP / SIP / WebSocket সার্ভার"),
    PLIVO("Plivo Voice & SMS"),
    TELNYX("Telnyx SIP / SMS"),
    TWILIO("Twilio API"),
    DEVICE_CARRIER("ফোনের সিম ডায়ালার (সিম ব্যালেন্স)");

    companion object {
        fun fromRaw(raw: String?): GatewayProvider =
            entries.firstOrNull { it.name == raw } ?: SANDBOX_PREVIEW
    }
}

@Keep
@IgnoreExtraProperties
data class ProviderConfig(
    @DocumentId val id: String = "provider",
    val providerName: String = "FJRiyad Calling",
    val supportPhone: String = "",
    val bkashNumber: String = "",
    val nagadNumber: String = "",
    val autoApproveRecharge: Boolean = true,
    val rotateCallerId: Boolean = true,
    val gatewayProvider: String = GatewayProvider.SANDBOX_PREVIEW.name,
    val customWebhookUrl: String = "",
    val telnyxConnectionId: String = "",
    val voiceBridgeUrl: String = "",
    val shareMessage: String = "FJRiyad Calling দিয়ে ইন্টারনেটের মাধ্যমে যেকোনো অফলাইন নাম্বারে কথা বলুন ও SMS করুন — সিম রিচার্জ ছাড়াই!",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallerNumber(
    @DocumentId val id: String = "",
    val phoneNumber: String = "",
    val countryLabel: String = "",
    val active: Boolean = true,
    val usageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MinuteOffer(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val minutes: Long = 0L,
    val smsCount: Long = 0L,
    val priceBdt: Long = 0L,
    val validityDays: Long = 30L,
    val badgeText: String = "",
    val sortOrder: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val role: String = "CUSTOMER",
    val minutesBalance: Long = 0L,
    val smsBalance: Long = 0L,
    val totalCalls: Long = 0L,
    val totalSms: Long = 0L,
    val lastRechargeId: String = "",
    val lastVoucherCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RechargeVoucher(
    @DocumentId val id: String = "",
    val code: String = "",
    val minutes: Long = 0L,
    val smsCount: Long = 0L,
    val redeemed: Boolean = false,
    val redeemedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val redeemedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RechargeRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val offerId: String = "",
    val offerTitle: String = "",
    val minutes: Long = 0L,
    val smsCount: Long = 0L,
    val amountBdt: Long = 0L,
    val paymentMethod: String = "bKash",
    val trxId: String = "",
    val status: String = RechargeStatus.PENDING.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = CallLogType.CALL.name,
    val destinationNumber: String = "",
    val callerIdUsed: String = "",
    val messageBody: String = "",
    val gatewaySid: String = "",
    val minutesUsed: Long = 0L,
    val status: String = "QUEUED",
    @ServerTimestamp val createdAt: Timestamp? = null
)
