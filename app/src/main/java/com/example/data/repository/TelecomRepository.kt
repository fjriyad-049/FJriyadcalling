package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CallLog
import com.example.data.model.CallLogType
import com.example.data.model.CallerNumber
import com.example.data.model.MinuteOffer
import com.example.data.model.ProviderConfig
import com.example.data.model.RechargeRequest
import com.example.data.model.RechargeStatus
import com.example.data.model.RechargeVoucher
import com.example.data.model.UserAccount
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class TelecomRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val BOOTSTRAPPED_ADMIN_EMAIL = "farhan049049@gmail.com"
        private val ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun newDocId(): String = UUID.randomUUID().toString().replace("-", "")

    suspend fun checkIsAdmin(userId: String, email: String?): Boolean {
        if (userId.isBlank()) return false
        val currentEmail = email ?: auth.currentUser?.email
        val isVerified = auth.currentUser?.isEmailVerified == true
        if (currentEmail.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true) && isVerified) {
            return true
        }
        return try {
            val snap = db.collection("admins").document(userId).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "admins/$userId")
            false
        }
    }

    suspend fun ensureUserAndProviderInitialized(
        userId: String,
        displayName: String,
        email: String,
        isAdmin: Boolean
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val userRef = db.collection("users").document(uid)
            val existingUser = userRef.get().await()
            val safeName = displayName.trim().ifBlank { "FJRiyad User" }.take(80)
            val safeEmail = email.trim().take(120)

            if (!existingUser.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "role" to "CUSTOMER",
                    "minutesBalance" to 0L,
                    "smsBalance" to 0L,
                    "totalCalls" to 0L,
                    "totalSms" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                userRef.set(payload).await()
            }

            if (isAdmin) {
                val configRef = db.collection("app_config").document("provider")
                val configSnap = configRef.get().await()
                if (!configSnap.exists()) {
                    val defaultConfig = mapOf(
                        "providerName" to "FJRiyad Calling",
                        "supportPhone" to "",
                        "bkashNumber" to "",
                        "nagadNumber" to "",
                        "autoApproveRecharge" to true,
                        "rotateCallerId" to true,
                        "gatewayProvider" to "SANDBOX_PREVIEW",
                        "customWebhookUrl" to "",
                        "telnyxConnectionId" to "",
                        "voiceBridgeUrl" to "",
                        "shareMessage" to "FJRiyad Calling দিয়ে ইন্টারনেটের মাধ্যমে যেকোনো অফলাইন নাম্বারে কথা বলুন ও SMS করুন — সিম রিচার্জ ছাড়াই!",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    configRef.set(defaultConfig).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId")
            Result.failure(e)
        }
    }

    fun observeUserAccount(userId: String): Flow<UserAccount?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeProviderConfig(): Flow<ProviderConfig> = flow {
        val uid = requireUserId()
        val path = "app_config/provider"
        emitAll(
            db.collection("app_config").document("provider")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(ProviderConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: ProviderConfig()
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeMinuteOffers(): Flow<List<MinuteOffer>> = flow {
        val uid = requireUserId()
        val path = "minute_offers"
        emitAll(
            db.collection("minute_offers")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(MinuteOffer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy<MinuteOffer> { it.sortOrder }.thenByDescending { it.createdAt?.seconds ?: 0L })
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeCallerNumbers(): Flow<List<CallerNumber>> = flow {
        val uid = requireUserId()
        val path = "caller_numbers"
        emitAll(
            db.collection("caller_numbers")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CallerNumber::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.usageCount }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeCallLogs(userId: String): Flow<List<CallLog>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session mismatch" }
        val path = "users/$uid/call_logs"
        emitAll(
            db.collection("users").document(uid).collection("call_logs")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CallLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeRechargeRequests(userId: String, isAdmin: Boolean): Flow<List<RechargeRequest>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session mismatch" }
        val path = "recharge_requests"
        val query = if (isAdmin) {
            db.collection("recharge_requests")
        } else {
            db.collection("recharge_requests").whereEqualTo("userId", uid)
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RechargeRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeVouchers(): Flow<List<RechargeVoucher>> = flow {
        val uid = requireUserId()
        val path = "recharge_vouchers"
        emitAll(
            db.collection("recharge_vouchers")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RechargeVoucher::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeAllUsersForAdmin(): Flow<List<UserAccount>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun recordOutgoingActivity(
        userId: String,
        account: UserAccount,
        type: CallLogType,
        destinationNumber: String,
        callerNumber: CallerNumber?,
        fallbackCallerLabel: String,
        messageBody: String?,
        gatewaySid: String,
        minutesCost: Long,
        smsCost: Long,
        status: String
    ): Result<Unit> {
        val logId = newDocId()
        val path = "users/$userId/call_logs/$logId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Session mismatch" }
            val cleanDest = destinationNumber.trim().take(30)
            require(cleanDest.length >= 5) { "Valid destination number required" }
            val cleanCaller = (callerNumber?.phoneNumber ?: fallbackCallerLabel).trim().take(30)
            require(cleanCaller.length >= 4) { "Valid caller ID required" }

            val batch = db.batch()
            val logRef = db.collection("users").document(uid).collection("call_logs").document(logId)
            val logPayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "type" to type.name,
                "destinationNumber" to cleanDest,
                "callerIdUsed" to cleanCaller,
                "gatewaySid" to gatewaySid.take(80),
                "minutesUsed" to minutesCost.coerceAtLeast(0L),
                "status" to status.take(40).ifBlank { "QUEUED" },
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!messageBody.isNullOrBlank()) {
                logPayload["messageBody"] = messageBody.trim().take(500)
            }
            batch.set(logRef, logPayload)

            val newMin = (account.minutesBalance - minutesCost).coerceAtLeast(0L)
            val newSms = (account.smsBalance - smsCost).coerceAtLeast(0L)
            val newCalls = if (type == CallLogType.CALL) account.totalCalls + 1L else account.totalCalls
            val newTotalSms = if (type == CallLogType.SMS) account.totalSms + 1L else account.totalSms
            val userRef = db.collection("users").document(uid)
            batch.update(
                userRef,
                mapOf(
                    "minutesBalance" to newMin,
                    "smsBalance" to newSms,
                    "totalCalls" to newCalls,
                    "totalSms" to newTotalSms,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            if (callerNumber != null && callerNumber.id.isNotBlank() && ID_REGEX.matches(callerNumber.id)) {
                val numRef = db.collection("caller_numbers").document(callerNumber.id)
                batch.update(
                    numRef,
                    mapOf(
                        "usageCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun submitRechargeOrder(
        account: UserAccount,
        offer: MinuteOffer,
        paymentMethod: String,
        trxId: String,
        autoApprove: Boolean
    ): Result<Boolean> {
        val reqId = newDocId()
        val path = "recharge_requests/$reqId"
        return try {
            val uid = requireUserId()
            check(uid == account.userId) { "Session mismatch" }
            val cleanTrx = trxId.trim().take(64)
            require(cleanTrx.length >= 4) { "ট্রানজেকশন আইডি কমপক্ষে ৪ অক্ষরের হতে হবে।" }
            require(offer.id.isNotBlank() && ID_REGEX.matches(offer.id)) { "অবৈধ অফার আইডি।" }
            val cleanMethod = paymentMethod.trim().take(40).ifBlank { "bKash" }

            val status = if (autoApprove) RechargeStatus.APPROVED.name else RechargeStatus.PENDING.name
            val reqPayload = mapOf(
                "userId" to uid,
                "userName" to account.displayName.take(80),
                "userEmail" to account.email.take(120),
                "offerId" to offer.id,
                "offerTitle" to offer.title.take(80),
                "minutes" to offer.minutes,
                "smsCount" to offer.smsCount,
                "amountBdt" to offer.priceBdt,
                "paymentMethod" to cleanMethod,
                "trxId" to cleanTrx,
                "status" to status,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            if (autoApprove) {
                val batch = db.batch()
                batch.set(db.collection("recharge_requests").document(reqId), reqPayload)
                batch.update(
                    db.collection("users").document(uid),
                    mapOf(
                        "minutesBalance" to (account.minutesBalance + offer.minutes),
                        "smsBalance" to (account.smsBalance + offer.smsCount),
                        "lastRechargeId" to reqId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
                Result.success(true)
            } else {
                db.collection("recharge_requests").document(reqId).set(reqPayload).await()
                Result.success(false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun redeemVoucherPin(
        account: UserAccount,
        rawCode: String
    ): Result<RechargeVoucher> {
        val code = rawCode.trim().uppercase()
        val path = "recharge_vouchers/$code"
        return try {
            val uid = requireUserId()
            check(uid == account.userId) { "Session mismatch" }
            require(code.isNotBlank() && code.length <= 64 && ID_REGEX.matches(code)) {
                "সঠিক ভাউচার পিন কোড দিন (যেমন: ALO-4821)।"
            }

            val voucherRef = db.collection("recharge_vouchers").document(code)
            val snap = voucherRef.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("এই পিন কোডটি পাওয়া যায়নি।"))
            }
            val voucher = snap.toObject(RechargeVoucher::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("ভাউচার ডেটা পড়া যায়নি।"))
            if (voucher.redeemed) {
                return Result.failure(IllegalStateException("এই পিন কোডটি আগেই ব্যবহার করা হয়েছে।"))
            }

            val batch = db.batch()
            batch.update(
                voucherRef,
                mapOf(
                    "redeemed" to true,
                    "redeemedBy" to uid,
                    "redeemedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "minutesBalance" to (account.minutesBalance + voucher.minutes),
                    "smsBalance" to (account.smsBalance + voucher.smsCount),
                    "lastVoucherCode" to code,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(voucher)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- PROVIDER ADMIN OPERATIONS ---

    suspend fun saveMinuteOffer(offer: MinuteOffer): Result<Unit> {
        val isNew = offer.id.isBlank()
        val docId = if (isNew) newDocId() else offer.id
        val path = "minute_offers/$docId"
        return try {
            requireUserId()
            val title = offer.title.trim().take(60)
            require(title.length >= 2) { "অফারের নাম কমপক্ষে ২ অক্ষরের হতে হবে।" }
            require(offer.minutes in 1L..100000L) { "মিনিট ১ থেকে ১,০০,০০০ এর মধ্যে হতে হবে।" }
            require(offer.smsCount in 0L..100000L) { "SMS সংখ্যা ০ থেকে ১,০০,০০০ এর মধ্যে হতে হবে।" }
            require(offer.priceBdt in 0L..1000000L) { "মূল্য সঠিক নয়।" }
            require(offer.validityDays in 1L..3650L) { "মেয়াদ কমপক্ষে ১ দিন হতে হবে।" }

            val docRef = db.collection("minute_offers").document(docId)
            val baseMap = mutableMapOf<String, Any>(
                "title" to title,
                "minutes" to offer.minutes,
                "smsCount" to offer.smsCount,
                "priceBdt" to offer.priceBdt,
                "validityDays" to offer.validityDays,
                "sortOrder" to offer.sortOrder.coerceIn(0L, 10000L),
                "active" to offer.active,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (offer.description.isNotBlank()) {
                baseMap["description"] = offer.description.trim().take(240)
            }
            if (offer.badgeText.isNotBlank()) {
                baseMap["badgeText"] = offer.badgeText.trim().take(24)
            }

            if (isNew) {
                baseMap["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(baseMap).await()
            } else {
                // Ensure optional cleared fields don't remain stale while preserving createdAt
                baseMap["description"] = offer.description.trim().take(240)
                baseMap["badgeText"] = offer.badgeText.trim().take(24)
                docRef.update(baseMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleOfferActive(offerId: String, active: Boolean): Result<Unit> {
        val path = "minute_offers/$offerId"
        return try {
            requireUserId()
            require(offerId.isNotBlank())
            db.collection("minute_offers").document(offerId)
                .update(mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMinuteOffer(offerId: String): Result<Unit> {
        val path = "minute_offers/$offerId"
        return try {
            requireUserId()
            require(offerId.isNotBlank())
            db.collection("minute_offers").document(offerId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addCallerNumber(phoneNumber: String, countryLabel: String): Result<Unit> {
        val docId = newDocId()
        val path = "caller_numbers/$docId"
        return try {
            requireUserId()
            val cleanPhone = phoneNumber.trim().take(24)
            val cleanLabel = countryLabel.trim().take(40)
            require(cleanPhone.length >= 7) { "সঠিক ভার্চুয়াল নাম্বার দিন (যেমন +14155550101)।" }
            require(cleanLabel.isNotEmpty()) { "দেশ বা গেটওয়ে লেবেল দিন।" }

            db.collection("caller_numbers").document(docId).set(
                mapOf(
                    "phoneNumber" to cleanPhone,
                    "countryLabel" to cleanLabel,
                    "active" to true,
                    "usageCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleCallerNumberActive(numberId: String, active: Boolean): Result<Unit> {
        val path = "caller_numbers/$numberId"
        return try {
            requireUserId()
            db.collection("caller_numbers").document(numberId)
                .update(mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCallerNumber(numberId: String): Result<Unit> {
        val path = "caller_numbers/$numberId"
        return try {
            requireUserId()
            db.collection("caller_numbers").document(numberId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createRechargeVoucher(customCode: String, minutes: Long, smsCount: Long): Result<String> {
        val code = customCode.trim().uppercase().ifBlank {
            "ALO-${(1000..9999).random()}-${('A'..'Z').random()}${('0'..'9').random()}"
        }
        val path = "recharge_vouchers/$code"
        return try {
            requireUserId()
            require(ID_REGEX.matches(code) && code.length <= 64) {
                "ভাউচার কোডে শুধু অক্ষর, সংখ্যা বা '-' ব্যবহার করুন।"
            }
            require(minutes in 1L..100000L) { "মিনিট ১ থেকে ১,০০,০০০ এর মধ্যে হতে হবে।" }
            require(smsCount in 0L..100000L) { "SMS সংখ্যা ০ থেকে ১,০০,০০০ এর মধ্যে হতে হবে।" }

            db.collection("recharge_vouchers").document(code).set(
                mapOf(
                    "code" to code,
                    "minutes" to minutes,
                    "smsCount" to smsCount,
                    "redeemed" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun approveRechargeRequest(request: RechargeRequest): Result<Unit> {
        val path = "recharge_requests/${request.id}"
        return try {
            requireUserId()
            require(request.id.isNotBlank())
            val reqRef = db.collection("recharge_requests").document(request.id)
            val userRef = db.collection("users").document(request.userId)
            val batch = db.batch()
            batch.update(
                reqRef,
                mapOf(
                    "status" to RechargeStatus.APPROVED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "minutesBalance" to FieldValue.increment(request.minutes),
                    "smsBalance" to FieldValue.increment(request.smsCount),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun rejectRechargeRequest(requestId: String): Result<Unit> {
        val path = "recharge_requests/$requestId"
        return try {
            requireUserId()
            db.collection("recharge_requests").document(requestId)
                .update(
                    mapOf(
                        "status" to RechargeStatus.REJECTED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun creditUserDirectly(userId: String, addMinutes: Long, addSms: Long): Result<Unit> {
        val path = "users/$userId"
        return try {
            requireUserId()
            require(userId.isNotBlank())
            db.collection("users").document(userId)
                .update(
                    mapOf(
                        "minutesBalance" to FieldValue.increment(addMinutes),
                        "smsBalance" to FieldValue.increment(addSms),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveProviderConfig(config: ProviderConfig): Result<Unit> {
        val path = "app_config/provider"
        return try {
            requireUserId()
            val cleanName = config.providerName.trim().take(60).ifBlank { "FJRiyad Calling" }
            db.collection("app_config").document("provider").set(
                mapOf(
                    "providerName" to cleanName,
                    "supportPhone" to config.supportPhone.trim().take(30),
                    "bkashNumber" to config.bkashNumber.trim().take(30),
                    "nagadNumber" to config.nagadNumber.trim().take(30),
                    "autoApproveRecharge" to config.autoApproveRecharge,
                    "rotateCallerId" to config.rotateCallerId,
                    "gatewayProvider" to config.gatewayProvider,
                    "customWebhookUrl" to config.customWebhookUrl.trim().take(300),
                    "telnyxConnectionId" to config.telnyxConnectionId.trim().take(100),
                    "voiceBridgeUrl" to config.voiceBridgeUrl.trim().take(300),
                    "shareMessage" to config.shareMessage.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun logStreamError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
