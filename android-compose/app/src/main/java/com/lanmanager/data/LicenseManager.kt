package com.lanmanager.data

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.util.Log
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class LicenseErrorType {
    NONE,
    NEEDS_FIRST_SYNC,
    OFFLINE,
    AUTH_ERROR,
    FUNCTION_NOT_FOUND,
    SERVER_UNAVAILABLE,
    TIMEOUT,
    SERVER_ERROR,
    SIGNATURE_ERROR,
    CLOCK_TAMPERED,
    DEVICE_ID_ERROR
}

data class LicenseStatus(
    val isLicensed: Boolean,
    val isTrialActive: Boolean,
    val remainingDays: Long = 0,
    val remainingHours: Long = 0,
    val isTampered: Boolean = false,
    val licensedPhone: String? = null,
    val deviceId: String,
    val isServerVerified: Boolean = false,
    val statusMessage: String? = null,
    val needsOnlineVerification: Boolean = false,
    val errorType: LicenseErrorType = LicenseErrorType.NONE
)

/**
 * Server-authoritative licensing & trial manager with signed offline permit verification.
 *
 * Security notes:
 * - No activation formula and NO private signing key live inside this APK.
 * - Trial start (`firstRunMs`), `trialEndsMs`, and activation validation are performed ONLY by
 *   Firebase Cloud Functions using server time, and `device_trials/{deviceId}` is locked against
 *   direct client writes in `firestore.rules`.
 * - Fresh installs, reinstalls, and cleared app data FAIL CLOSED: they never start a new 3-day
 *   trial locally and require online verification with Firebase first.
 * - Once verified online, the server issues an ECDSA P-256 signed offline permit that this client
 *   verifies locally using ONLY the embedded public key (`PUBLIC_KEY_B64`).
 * - Note on Android ID limits: `ANDROID_ID` persists across uninstall/reinstall on the same device
 *   and signing key, but a factory reset or different APK signing key produces a new identifier.
 */
object LicenseManager {
    private const val TAG = "LicenseManager"
    private const val PREFS_NAME = "lan_manager_license_prefs"
    private const val KEY_FIRST_RUN = "license_first_run_ms"
    private const val KEY_TRIAL_ENDS_MS = "license_trial_ends_ms"
    private const val KEY_LAST_SERVER_NOW = "license_last_server_now_ms"
    private const val KEY_LAST_ELAPSED_RT = "license_last_elapsed_realtime_ms"
    private const val KEY_HIGH_WATERMARK_MS = "license_high_watermark_ms"
    private const val KEY_LAST_VERIFIED = "license_last_verified_ms"
    private const val KEY_IS_ACTIVATED = "license_is_activated"
    private const val KEY_TRIAL_EXPIRED = "license_trial_expired"
    private const val KEY_PHONE = "license_phone"
    private const val KEY_DEVICE_ID = "license_device_id"
    private const val KEY_SERVER_VERIFIED = "license_server_verified"
    private const val KEY_PERMIT_PAYLOAD = "license_permit_payload"
    private const val KEY_PERMIT_SIGNATURE = "license_permit_signature"
    private const val KEY_FALLBACK_DEVICE_UUID = "license_fallback_uuid"
    private const val COLLECTION_TRIALS = "device_trials"
    private const val FUNCTIONS_REGION = "us-central1"
    private const val CLOCK_ROLLBACK_TOLERANCE_MS = 120_000L
    private const val CALLABLE_TIMEOUT_SECONDS = 20L
    private const val SYNC_GUARD_TIMEOUT_MS = 28_000L
    private const val BACKGROUND_RETRY_DELAY_MS = 8_000L

    // 3 Days Trial Period in Milliseconds (3 * 24 * 60 * 60 * 1000)
    const val TRIAL_DURATION_MS: Long = 3L * 24L * 60L * 60L * 1000L

    /**
     * ECDSA P-256 (X.509 / SPKI DER, Base64) PUBLIC key ONLY.
     * The matching PRIVATE key must live ONLY in Firebase Cloud Functions env var
     * `LICENSE_SIGNING_PRIVATE_KEY` and must NEVER be placed inside this repository or APK.
     */
    const val PUBLIC_KEY_B64: String = "REPLACE_WITH_YOUR_ECDSA_P256_PUBLIC_KEY_BASE64"

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastSyncNotice: String? = null

    @Volatile
    private var lastSyncErrorType: LicenseErrorType = LicenseErrorType.NONE

    private data class VerifiedPermit(
        val deviceId: String,
        val isLicensed: Boolean,
        val firstRunMs: Long,
        val trialEndsMs: Long,
        val serverNowMs: Long,
        val licensedPhone: String?
    )

    private sealed class TrustedTimeResult {
        data class Valid(val nowMs: Long) : TrustedTimeResult()
        data class Tampered(val message: String) : TrustedTimeResult()
    }

    private fun isPublicKeyConfigured(): Boolean {
        return PUBLIC_KEY_B64.isNotBlank() && !PUBLIC_KEY_B64.startsWith("REPLACE_WITH_")
    }

    /**
     * Canonical permit string shared byte-for-byte with `firebase/functions/index.js`.
     */
    internal fun buildCanonicalPermit(
        deviceId: String,
        isLicensed: Boolean,
        firstRunMs: Long,
        trialEndsMs: Long,
        serverNowMs: Long,
        licensedPhone: String?
    ): String {
        return listOf(
            "v1",
            deviceId,
            if (isLicensed) "1" else "0",
            firstRunMs.toString(),
            trialEndsMs.toString(),
            serverNowMs.toString(),
            licensedPhone.orEmpty()
        ).joinToString("|")
    }

    /**
     * Verifies a server-issued ECDSA P-256 signature (`SHA256withECDSA`, ASN.1 DER Base64)
     * strictly using the embedded public key.
     */
    private fun verifySignature(payload: String, signatureB64: String): Boolean {
        if (!isPublicKeyConfigured()) return false
        return runCatching {
            val pubBytes = Base64.decode(PUBLIC_KEY_B64.trim(), Base64.DEFAULT)
            val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(pubBytes))
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update(payload.toByteArray(Charsets.UTF_8))
            val sigBytes = Base64.decode(signatureB64.trim(), Base64.DEFAULT)
            verifier.verify(sigBytes)
        }.getOrDefault(false)
    }

    private fun parsePermitPayload(payload: String): VerifiedPermit? {
        val parts = payload.split("|")
        if (parts.size != 7 || parts[0] != "v1") return null
        val deviceId = parts[1].takeIf { it.isNotBlank() } ?: return null
        val isLicensed = when (parts[2]) {
            "1" -> true
            "0" -> false
            else -> return null
        }
        val firstRunMs = parts[3].toLongOrNull() ?: return null
        val trialEndsMs = parts[4].toLongOrNull() ?: return null
        val serverNowMs = parts[5].toLongOrNull() ?: return null
        val licensedPhone = parts[6].ifBlank { null }
        if (firstRunMs <= 0L || trialEndsMs <= 0L || serverNowMs <= 0L) return null
        return VerifiedPermit(
            deviceId = deviceId,
            isLicensed = isLicensed,
            firstRunMs = firstRunMs,
            trialEndsMs = trialEndsMs,
            serverNowMs = serverNowMs,
            licensedPhone = licensedPhone
        )
    }

    private fun parseAndVerifyLocalPermit(
        prefs: SharedPreferences,
        currentDeviceId: String
    ): VerifiedPermit? {
        val payload = prefs.getString(KEY_PERMIT_PAYLOAD, null)?.takeIf { it.isNotBlank() } ?: return null
        val signature = prefs.getString(KEY_PERMIT_SIGNATURE, null)?.takeIf { it.isNotBlank() } ?: return null
        if (!verifySignature(payload, signature)) return null
        val permit = parsePermitPayload(payload) ?: return null
        if (permit.deviceId != currentDeviceId) return null
        return permit
    }

    /**
     * Checks whether any active network interface (Wi-Fi, Cellular, Ethernet, or VPN)
     * advertises internet capability, avoiding false negatives caused by single-network callbacks.
     */
    fun hasInternetConnection(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false

            val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (activeCaps != null && activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return true
            }

            // Fallback across all available networks (helps on VPN or dual-network devices)
            @Suppress("DEPRECATION")
            cm.allNetworks.any { network ->
                val caps = cm.getNetworkCapabilities(network)
                caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            }
        }.getOrDefault(false)
    }

    /**
     * Gets hardware identifier bound to this app signing key (survives uninstall/reinstall on same device).
     */
    fun getDeviceId(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.onFailure { err ->
            Log.w(TAG, "Failed reading ANDROID_ID, falling back to persisted UUID", err)
        }.getOrNull()

        if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
            return androidId
        }

        return runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            var uuid = prefs.getString(KEY_FALLBACK_DEVICE_UUID, null)
            if (uuid.isNullOrBlank()) {
                uuid = UUID.randomUUID().toString()
                prefs.edit().putString(KEY_FALLBACK_DEVICE_UUID, uuid).apply()
            }
            uuid
        }.getOrDefault("DEVICE_LAN_DEFAULT")
    }

    /**
     * Evaluates phone local time against saved `firstRunMs`, `highWatermark`, and same-boot monotonic uptime.
     * Uses phone date/time for the 3-day trial as requested, while catching backwards clock changes.
     */
    private fun resolvePhoneTimeForTrial(
        prefs: SharedPreferences,
        firstRunMs: Long,
        fallbackAnchorMs: Long
    ): TrustedTimeResult {
        val phoneNow = System.currentTimeMillis()
        val currentElapsed = SystemClock.elapsedRealtime()
        val lastElapsed = prefs.getLong(KEY_LAST_ELAPSED_RT, 0L)
        val storedHighWatermark = maxOf(prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L), firstRunMs, fallbackAnchorMs)

        // Reject rolling the phone date/time significantly backwards before trial start or highest seen time
        if (firstRunMs > 0L && phoneNow < firstRunMs - CLOCK_ROLLBACK_TOLERANCE_MS) {
            return TrustedTimeResult.Tampered(
                "تم رصد تغيير في تاريخ أو وقت الهاتف. يرجى ضبط الوقت الصحيح أو إدخال كود التنشيط."
            )
        }
        if (storedHighWatermark > 0L && phoneNow < storedHighWatermark - CLOCK_ROLLBACK_TOLERANCE_MS) {
            return TrustedTimeResult.Tampered(
                "تم رصد تغيير في تاريخ أو وقت الهاتف. يرجى ضبط الوقت الصحيح أو إدخال كود التنشيط."
            )
        }

        // Same boot session: prevent minor rollback from increasing remaining time
        var effectiveNow = maxOf(phoneNow, storedHighWatermark)
        if (storedHighWatermark > 0L && lastElapsed > 0L && currentElapsed >= lastElapsed) {
            val monotonicEstimate = storedHighWatermark + (currentElapsed - lastElapsed)
            effectiveNow = maxOf(effectiveNow, monotonicEstimate)
        }

        // Persist forward watermark and monotonic anchor (never moves backwards)
        if (effectiveNow > prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L) || lastElapsed == 0L || currentElapsed < lastElapsed) {
            prefs.edit()
                .putLong(KEY_HIGH_WATERMARK_MS, maxOf(effectiveNow, prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L)))
                .putLong(KEY_LAST_ELAPSED_RT, currentElapsed)
                .apply()
        }

        return TrustedTimeResult.Valid(effectiveNow)
    }

    private fun buildTrialStatus(
        trustedNow: Long,
        trialEndsMs: Long,
        currentDeviceId: String,
        isServerVerified: Boolean
    ): LicenseStatus {
        val remainingMs = trialEndsMs - trustedNow
        if (remainingMs > 0L) {
            val remainingHours = remainingMs / (1000L * 60L * 60L)
            val remainingDays = ((remainingHours / 24L) + 1L).coerceIn(1L, 3L)
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = true,
                remainingDays = remainingDays,
                remainingHours = remainingHours,
                deviceId = currentDeviceId,
                isServerVerified = isServerVerified,
                needsOnlineVerification = false
            )
        }

        return LicenseStatus(
            isLicensed = false,
            isTrialActive = false,
            remainingDays = 0,
            remainingHours = 0,
            deviceId = currentDeviceId,
            isServerVerified = isServerVerified,
            statusMessage = "انتهت الفترة التجريبية لهذا الجهاز (3 أيام). أدخل كود التنشيط للمتابعة.",
            needsOnlineVerification = false
        )
    }

    private fun setSyncError(errorType: LicenseErrorType, message: String) {
        lastSyncErrorType = errorType
        lastSyncNotice = message
    }

    private fun clearSyncError() {
        lastSyncErrorType = LicenseErrorType.NONE
        lastSyncNotice = null
    }

    private fun classifyAuthFailure(
        context: Context,
        authResult: AuthCheckResult
    ): Pair<LicenseErrorType, String> {
        val code = authResult.errorCode.orEmpty()
        val isNetworkUp = hasInternetConnection(context)

        if (!isNetworkUp) {
            return LicenseErrorType.OFFLINE to
                "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة ثم الضغط على إعادة التحقق."
        }

        return when {
            code.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ||
                code.contains("ADMIN_RESTRICTED_OPERATION", ignoreCase = true) ->
                LicenseErrorType.AUTH_ERROR to
                    "تعذر إتمام التفعيل مؤقتاً. يرجى المحاولة لاحقاً أو التواصل مع الدعم."

            code == "AUTH_TIMEOUT" ->
                LicenseErrorType.TIMEOUT to
                    "استغرق التحقق وقتاً أطول من المعتاد. يرجى المحاولة مرة أخرى."

            code.contains("NETWORK", ignoreCase = true) || authResult.exception is FirebaseNetworkException ->
                LicenseErrorType.SERVER_UNAVAILABLE to
                    "تعذر الاتصال بخدمة التفعيل حالياً. تأكد من جودة الإنترنت وحاول مرة أخرى."

            else ->
                LicenseErrorType.AUTH_ERROR to
                    "تعذر التحقق من الترخيص حالياً. يرجى المحاولة مرة أخرى."
        }
    }

    private fun classifyFunctionsFailure(
        context: Context,
        error: Throwable?
    ): Pair<LicenseErrorType, String> {
        val isNetworkUp = hasInternetConnection(context)

        if (!isNetworkUp) {
            return LicenseErrorType.OFFLINE to
                "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة لتفعيل الترخيص."
        }

        if (error is FirebaseFunctionsException) {
            return when (error.code) {
                FirebaseFunctionsException.Code.NOT_FOUND ->
                    LicenseErrorType.FUNCTION_NOT_FOUND to
                        "خدمة التفعيل غير متاحة حالياً. يرجى المحاولة لاحقاً أو التواصل مع الدعم."

                FirebaseFunctionsException.Code.UNAUTHENTICATED ->
                    LicenseErrorType.AUTH_ERROR to
                        "تعذر إتمام التحقق حالياً. يرجى المحاولة مرة أخرى."

                FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                    LicenseErrorType.TIMEOUT to
                        "استغرق الاتصال بخادم التفعيل وقتاً أطول من المعتاد. يرجى إعادة المحاولة."

                FirebaseFunctionsException.Code.UNAVAILABLE ->
                    LicenseErrorType.SERVER_UNAVAILABLE to
                        "تعذر الوصول إلى خادم التفعيل حالياً. تأكد من جودة الإنترنت وحاول مرة أخرى."

                else ->
                    LicenseErrorType.SERVER_ERROR to
                        "تعذر إكمال عملية التفعيل حالياً. يرجى المحاولة مرة أخرى."
            }
        }

        if (error is FirebaseNetworkException) {
            return LicenseErrorType.SERVER_UNAVAILABLE to
                "تعذر الاتصال بخادم التفعيل حالياً. تأكد من جودة الإنترنت وحاول مرة أخرى."
        }

        return LicenseErrorType.SERVER_ERROR to
            "تعذر إكمال عملية التفعيل حالياً. يرجى المحاولة مرة أخرى."
    }

    /**
     * Silently syncs the device trial/license record with Firebase in the background.
     * - Never blocks first launch or displays technical Firebase errors to new users.
     * - Restores previous `firstRunMs` / license status after reinstall so expired trials stay expired
     *   and active trials continue only their remaining duration.
     * - Automatically schedules one silent background retry on transient failure while online.
     */
    fun syncWithServer(
        context: Context,
        allowBackgroundRetry: Boolean = true,
        onUpdated: (LicenseStatus) -> Unit = {}
    ) {
        val appCtx = context.applicationContext
        val delivered = AtomicBoolean(false)

        val finish: () -> Unit = {
            if (delivered.compareAndSet(false, true)) {
                mainHandler.post {
                    onUpdated(checkLicenseStatus(appCtx))
                }
            }
        }

        val guardTimeout = Runnable {
            if (!delivered.get()) {
                Log.w(TAG, "Background license sync timed out after ${SYNC_GUARD_TIMEOUT_MS}ms")
                finish()
            }
        }
        mainHandler.postDelayed(guardTimeout, SYNC_GUARD_TIMEOUT_MS)

        val finishClean: (Boolean) -> Unit = { shouldRetry ->
            mainHandler.removeCallbacks(guardTimeout)
            finish()
            if (shouldRetry && allowBackgroundRetry && hasInternetConnection(appCtx)) {
                mainHandler.postDelayed({
                    if (hasInternetConnection(appCtx)) {
                        Log.i(TAG, "Running silent background retry for license sync")
                        syncWithServer(appCtx, allowBackgroundRetry = false, onUpdated = onUpdated)
                    }
                }, BACKGROUND_RETRY_DELAY_MS)
            }
        }

        val deviceId = getDeviceId(appCtx)
        if (deviceId == "DEVICE_LAN_DEFAULT") {
            Log.w(TAG, "Skipping background sync: unable to derive stable deviceId")
            finishClean(false)
            return
        }

        if (!hasInternetConnection(appCtx)) {
            Log.i(TAG, "Offline during background license sync; keeping local trial/license state")
            finishClean(false)
            return
        }

        attemptServerSync(
            appCtx = appCtx,
            deviceId = deviceId,
            forceAuthRefresh = false,
            hasRetriedAuth = false,
            onDone = finishClean
        )
    }

    private fun attemptServerSync(
        appCtx: Context,
        deviceId: String,
        forceAuthRefresh: Boolean,
        hasRetriedAuth: Boolean,
        onDone: (Boolean) -> Unit
    ) {
        StableIdentity.ensureFirebaseAuthDetailed(forceRefresh = forceAuthRefresh) { authResult ->
            if (!authResult.isSuccess) {
                val (errType, errMsg) = classifyAuthFailure(appCtx, authResult)
                Log.w(TAG, "Background auth step failed [$errType]: ${authResult.errorCode} / ${authResult.errorMessage}")
                setSyncError(errType, errMsg)
                val transient = errType == LicenseErrorType.TIMEOUT || errType == LicenseErrorType.SERVER_UNAVAILABLE
                onDone(transient)
                return@ensureFirebaseAuthDetailed
            }

            val uid = authResult.uid.orEmpty()
            Log.i(
                TAG,
                "Background checkOrInitTrial [region=$FUNCTIONS_REGION, device=${deviceId.take(6)}..., uid=${uid.take(6)}..., retry=$hasRetriedAuth]"
            )

            runCatching {
                val functions = FirebaseFunctions.getInstance(FUNCTIONS_REGION)
                val payload = hashMapOf("deviceId" to deviceId)
                functions.getHttpsCallable("checkOrInitTrial")
                    .withTimeout(CALLABLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .call(payload)
                    .addOnSuccessListener { result ->
                        val data = result.getData() as? Map<*, *>
                        if (data != null) {
                            Log.i(TAG, "checkOrInitTrial succeeded (isLicensed=${data["isLicensed"]}, isTrialActive=${data["isTrialActive"]})")
                            applyServerStatus(appCtx, deviceId, data)
                            onDone(false)
                        } else {
                            Log.w(TAG, "checkOrInitTrial returned non-map payload")
                            readTrialReadOnlyFallback(appCtx, deviceId) { recovered ->
                                onDone(!recovered)
                            }
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "Background checkOrInitTrial failed: ${e::class.java.simpleName} - ${e.message}")
                        if (e is FirebaseFunctionsException &&
                            e.code == FirebaseFunctionsException.Code.UNAUTHENTICATED &&
                            !hasRetriedAuth
                        ) {
                            Log.i(TAG, "Retrying checkOrInitTrial once after refreshing anonymous Firebase token")
                            attemptServerSync(
                                appCtx = appCtx,
                                deviceId = deviceId,
                                forceAuthRefresh = true,
                                hasRetriedAuth = true,
                                onDone = onDone
                            )
                            return@addOnFailureListener
                        }

                        val (errType, errMsg) = classifyFunctionsFailure(appCtx, e)
                        setSyncError(errType, errMsg)
                        val transient = errType == LicenseErrorType.TIMEOUT || errType == LicenseErrorType.SERVER_UNAVAILABLE
                        readTrialReadOnlyFallback(appCtx, deviceId) { recovered ->
                            onDone(transient && !recovered)
                        }
                    }
            }.onFailure { e ->
                Log.w(TAG, "checkOrInitTrial invocation threw synchronously: ${e.message}")
                readTrialReadOnlyFallback(appCtx, deviceId) { recovered ->
                    onDone(!recovered)
                }
            }
        }
    }

    /**
     * Read-only compatibility fallback when Cloud Functions are temporarily unreachable.
     * Never writes to `device_trials` and never extends a previously started trial.
     */
    private fun readTrialReadOnlyFallback(
        appCtx: Context,
        deviceId: String,
        onDone: (Boolean) -> Unit
    ) {
        if (isPublicKeyConfigured()) {
            onDone(false)
            return
        }

        runCatching {
            FirebaseFirestore.getInstance()
                .collection(COLLECTION_TRIALS)
                .document(deviceId)
                .get()
                .addOnSuccessListener { doc ->
                    var recovered = false
                    if (doc != null && doc.exists()) {
                        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        val serverFirstRun = doc.getLong("firstRunMs")
                            ?: doc.getTimestamp("firstRunAt")?.toDate()?.time
                            ?: 0L
                        val serverActivated = doc.getBoolean("isActivated") ?: false
                        val serverPhone = doc.getString("licensedPhone")
                        val serverDeviceId = doc.getString("deviceId") ?: deviceId
                        val serverLastSeen = doc.getLong("lastSeenMs")
                            ?: doc.getTimestamp("lastSeenAt")?.toDate()?.time
                            ?: 0L

                        if (serverDeviceId == deviceId && serverFirstRun > 0L) {
                            val localFirst = prefs.getLong(KEY_FIRST_RUN, 0L)
                            val effectiveFirst = if (localFirst > 0L) minOf(localFirst, serverFirstRun) else serverFirstRun
                            val effectiveTrialEnds = effectiveFirst + TRIAL_DURATION_MS
                            val phoneNow = System.currentTimeMillis()
                            val isExpired = !serverActivated && (phoneNow >= effectiveTrialEnds || serverLastSeen >= effectiveTrialEnds)

                            val editor = prefs.edit()
                                .putBoolean(KEY_SERVER_VERIFIED, true)
                                .putString(KEY_DEVICE_ID, deviceId)
                                .putLong(KEY_FIRST_RUN, effectiveFirst)
                                .putLong(KEY_TRIAL_ENDS_MS, effectiveTrialEnds)
                                .putLong(KEY_HIGH_WATERMARK_MS, maxOf(prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L), serverLastSeen, effectiveFirst))
                                .putLong(KEY_LAST_ELAPSED_RT, SystemClock.elapsedRealtime())
                                .putLong(KEY_LAST_VERIFIED, maxOf(serverLastSeen, effectiveFirst))

                            if (serverActivated && !serverPhone.isNullOrBlank()) {
                                editor.putBoolean(KEY_IS_ACTIVATED, true)
                                    .putBoolean(KEY_TRIAL_EXPIRED, false)
                                    .putString(KEY_PHONE, serverPhone)
                            } else if (isExpired) {
                                editor.putBoolean(KEY_TRIAL_EXPIRED, true)
                            }
                            editor.apply()
                            Log.i(TAG, "Recovered existing device_trials record via read-only Firestore fallback (expired=$isExpired)")
                            clearSyncError()
                            recovered = true
                        }
                    } else {
                        Log.i(TAG, "Read-only fallback found no existing device_trials record")
                    }
                    onDone(recovered)
                }
                .addOnFailureListener { fsErr ->
                    val code = (fsErr as? FirebaseFirestoreException)?.code?.name ?: fsErr::class.java.simpleName
                    Log.w(TAG, "Read-only Firestore fallback failed [code=$code]: ${fsErr.message}")
                    onDone(false)
                }
        }.onFailure { err ->
            Log.w(TAG, "Read-only Firestore fallback threw synchronously: ${err.message}")
            onDone(false)
        }
    }

    /**
     * Stores a verified server license/trial response locally.
     * When `PUBLIC_KEY_B64` is configured, requires a valid server ECDSA signature matching all fields.
     * Returns `true` if the server state was accepted and stored, `false` otherwise.
     */
    private fun applyServerStatus(appCtx: Context, deviceId: String, data: Map<*, *>): Boolean {
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isActivated = (data["isLicensed"] as? Boolean) ?: false
        val serverFirstRunMs = (data["firstRunMs"] as? Number)?.toLong() ?: 0L
        val serverNowMs = (data["serverNowMs"] as? Number)?.toLong() ?: 0L
        val serverTrialEndsMs = (data["trialEndsMs"] as? Number)?.toLong()
            ?: if (serverFirstRunMs > 0L) serverFirstRunMs + TRIAL_DURATION_MS else 0L
        val licensedPhone = (data["licensedPhone"] as? String)?.takeIf { it.isNotBlank() }
        val permitPayload = (data["permitPayload"] as? String)?.takeIf { it.isNotBlank() }
        val permitSignature = (data["permitSignature"] as? String)?.takeIf { it.isNotBlank() }

        if (serverNowMs <= 0L || serverFirstRunMs <= 0L || serverTrialEndsMs <= 0L) {
            Log.w(TAG, "Incomplete server status response")
            return false
        }

        if (isPublicKeyConfigured()) {
            if (permitPayload == null || permitSignature == null) {
                Log.w(TAG, "Missing permit signature while PUBLIC_KEY_B64 is configured")
                setSyncError(
                    LicenseErrorType.SIGNATURE_ERROR,
                    "تعذر التحقق من توقيع الترخيص حالياً. يرجى المحاولة لاحقاً."
                )
                return false
            }
            val parsed = parsePermitPayload(permitPayload)
            val matchesResponse = parsed != null &&
                parsed.deviceId == deviceId &&
                parsed.isLicensed == isActivated &&
                parsed.firstRunMs == serverFirstRunMs &&
                parsed.trialEndsMs == serverTrialEndsMs &&
                parsed.serverNowMs == serverNowMs &&
                parsed.licensedPhone == licensedPhone

            if (!matchesResponse || !verifySignature(permitPayload, permitSignature)) {
                Log.w(TAG, "Digital signature verification failed for server permit")
                setSyncError(
                    LicenseErrorType.SIGNATURE_ERROR,
                    "تعذر التحقق من توقيع الترخيص حالياً. يرجى المحاولة لاحقاً."
                )
                return false
            }
        }

        // Always keep the earliest recorded trial start time so reinstalling NEVER resets a trial!
        val localFirstRunMs = prefs.getLong(KEY_FIRST_RUN, 0L)
        val effectiveFirstRunMs = if (localFirstRunMs > 0L) minOf(localFirstRunMs, serverFirstRunMs) else serverFirstRunMs
        val effectiveTrialEndsMs = minOf(serverTrialEndsMs, effectiveFirstRunMs + TRIAL_DURATION_MS)
        val phoneNow = System.currentTimeMillis()
        val isExpiredOnServer = !isActivated && (serverNowMs >= effectiveTrialEndsMs || phoneNow >= effectiveTrialEndsMs)

        val editor = prefs.edit()
            .putBoolean(KEY_SERVER_VERIFIED, true)
            .putLong(KEY_LAST_SERVER_NOW, serverNowMs)
            .putLong(KEY_HIGH_WATERMARK_MS, maxOf(prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L), effectiveFirstRunMs, serverNowMs))
            .putLong(KEY_LAST_ELAPSED_RT, SystemClock.elapsedRealtime())
            .putLong(KEY_LAST_VERIFIED, serverNowMs)
            .putLong(KEY_FIRST_RUN, effectiveFirstRunMs)
            .putLong(KEY_TRIAL_ENDS_MS, effectiveTrialEndsMs)
            .putBoolean(KEY_IS_ACTIVATED, isActivated)
            .putBoolean(KEY_TRIAL_EXPIRED, isExpiredOnServer)
            .putString(KEY_DEVICE_ID, deviceId)

        if (licensedPhone != null) {
            editor.putString(KEY_PHONE, licensedPhone)
        } else if (!isActivated) {
            editor.remove(KEY_PHONE)
        }

        if (permitPayload != null && permitSignature != null) {
            editor.putString(KEY_PERMIT_PAYLOAD, permitPayload)
                .putString(KEY_PERMIT_SIGNATURE, permitSignature)
        } else {
            editor.remove(KEY_PERMIT_PAYLOAD)
                .remove(KEY_PERMIT_SIGNATURE)
        }

        editor.apply()
        clearSyncError()
        return true
    }

    /**
     * Checks licensing/trial state using the phone's local date & time:
     * - First install starts a 3-day trial immediately (never shows activation screen or Firebase errors).
     * - Background `syncWithServer` restores any previous record from Firebase on reinstall:
     *   expired trials lock immediately, active trials continue only their remaining time.
     * - Detects backwards clock tampering via saved `firstRunMs`, `highWatermark`, and `KEY_TRIAL_EXPIRED`.
     */
    fun checkLicenseStatus(context: Context): LicenseStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentDeviceId = getDeviceId(context)
        val isServerVerified = prefs.getBoolean(KEY_SERVER_VERIFIED, false)

        // 1) Check verified signed permit if public key is configured and permit exists
        if (isPublicKeyConfigured()) {
            val permit = parseAndVerifyLocalPermit(prefs, currentDeviceId)
            if (permit != null && permit.isLicensed) {
                return LicenseStatus(
                    isLicensed = true,
                    isTrialActive = false,
                    licensedPhone = permit.licensedPhone,
                    deviceId = currentDeviceId,
                    isServerVerified = true,
                    needsOnlineVerification = false,
                    errorType = LicenseErrorType.NONE
                )
            }
            val hasStoredPermit = !prefs.getString(KEY_PERMIT_PAYLOAD, null).isNullOrBlank() ||
                !prefs.getString(KEY_PERMIT_SIGNATURE, null).isNullOrBlank()
            if (hasStoredPermit && permit == null) {
                return LicenseStatus(
                    isLicensed = false,
                    isTrialActive = false,
                    isTampered = true,
                    deviceId = currentDeviceId,
                    isServerVerified = false,
                    statusMessage = "انتهت صلاحية بيانات الترخيص المحلية. يرجى إدخال كود التنشيط أو المحاولة لاحقاً.",
                    needsOnlineVerification = false,
                    errorType = LicenseErrorType.SIGNATURE_ERROR
                )
            }
        }

        // 2) Permanently licensed device check
        val isActivated = prefs.getBoolean(KEY_IS_ACTIVATED, false)
        val storedPhone = prefs.getString(KEY_PHONE, null)
        val storedDeviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (isActivated && (storedDeviceId.isNullOrBlank() || storedDeviceId == currentDeviceId)) {
            return LicenseStatus(
                isLicensed = true,
                isTrialActive = false,
                licensedPhone = storedPhone,
                deviceId = currentDeviceId,
                isServerVerified = isServerVerified,
                needsOnlineVerification = false,
                errorType = LicenseErrorType.NONE
            )
        }

        // 3) If trial was already confirmed expired (locally or restored from Firebase), stay locked
        if (prefs.getBoolean(KEY_TRIAL_EXPIRED, false)) {
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = false,
                remainingDays = 0,
                remainingHours = 0,
                deviceId = currentDeviceId,
                isServerVerified = isServerVerified,
                statusMessage = "انتهت الفترة التجريبية لهذا الجهاز (3 أيام). أدخل كود التنشيط للمتابعة.",
                needsOnlineVerification = false,
                errorType = LicenseErrorType.NONE
            )
        }

        // 4) First launch on this install: record start time from phone clock and enter app immediately!
        val firstRunTime = prefs.getLong(KEY_FIRST_RUN, 0L)
        if (firstRunTime <= 0L) {
            val startNow = System.currentTimeMillis()
            val trialEnds = startNow + TRIAL_DURATION_MS
            prefs.edit()
                .putLong(KEY_FIRST_RUN, startNow)
                .putLong(KEY_TRIAL_ENDS_MS, trialEnds)
                .putLong(KEY_HIGH_WATERMARK_MS, startNow)
                .putLong(KEY_LAST_ELAPSED_RT, SystemClock.elapsedRealtime())
                .putString(KEY_DEVICE_ID, currentDeviceId)
                .putBoolean(KEY_TRIAL_EXPIRED, false)
                .apply()

            return LicenseStatus(
                isLicensed = false,
                isTrialActive = true,
                remainingDays = 3L,
                remainingHours = 72L,
                deviceId = currentDeviceId,
                isServerVerified = false,
                needsOnlineVerification = false,
                errorType = LicenseErrorType.NONE
            )
        }

        // 5) Ongoing trial: evaluate against phone clock with rollback/tamper guard
        val effectiveTrialEnds = prefs.getLong(KEY_TRIAL_ENDS_MS, 0L).let {
            if (it > 0L) minOf(it, firstRunTime + TRIAL_DURATION_MS) else firstRunTime + TRIAL_DURATION_MS
        }
        val anchorMs = prefs.getLong(KEY_LAST_SERVER_NOW, 0L)

        return when (val timeCheck = resolvePhoneTimeForTrial(prefs, firstRunTime, anchorMs)) {
            is TrustedTimeResult.Tampered -> LicenseStatus(
                isLicensed = false,
                isTrialActive = false,
                isTampered = true,
                deviceId = currentDeviceId,
                isServerVerified = isServerVerified,
                statusMessage = timeCheck.message,
                needsOnlineVerification = false,
                errorType = LicenseErrorType.CLOCK_TAMPERED
            )
            is TrustedTimeResult.Valid -> {
                val status = buildTrialStatus(
                    trustedNow = timeCheck.nowMs,
                    trialEndsMs = effectiveTrialEnds,
                    currentDeviceId = currentDeviceId,
                    isServerVerified = isServerVerified
                )
                if (!status.isTrialActive && !status.isLicensed) {
                    prefs.edit().putBoolean(KEY_TRIAL_EXPIRED, true).apply()
                }
                status
            }
        }
    }

    /**
     * Sends phone number, activation code, and hardware deviceId to the trusted server
     * (Cloud Function `activateLicense`). No formula is checked inside the client APK.
     */
    fun activateLicenseRemote(
        context: Context,
        phoneNumber: String,
        inputCode: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        val appCtx = context.applicationContext
        val cleanPhone = phoneNumber.filter { it.isDigit() }
        val cleanCode = inputCode.trim()

        if (cleanPhone.length < 6) {
            onResult(Result.failure(Exception("يرجى إدخال رقم هاتف صحيح")))
            return
        }
        if (cleanCode.isBlank()) {
            onResult(Result.failure(Exception("يرجى إدخال كود التنشيط")))
            return
        }

        if (!hasInternetConnection(appCtx)) {
            onResult(Result.failure(Exception("لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة لتفعيل الترخيص.")))
            return
        }

        val deviceId = getDeviceId(appCtx)
        if (deviceId == "DEVICE_LAN_DEFAULT") {
            onResult(Result.failure(Exception("تعذر قراءة معرّف الجهاز.")))
            return
        }

        StableIdentity.ensureFirebaseAuthDetailed { authResult ->
            if (!authResult.isSuccess) {
                val (_, errMsg) = classifyAuthFailure(appCtx, authResult)
                onResult(Result.failure(Exception(errMsg)))
                return@ensureFirebaseAuthDetailed
            }

            runCatching {
                val payload = hashMapOf(
                    "deviceId" to deviceId,
                    "phoneNumber" to cleanPhone,
                    "activationCode" to cleanCode
                )
                FirebaseFunctions.getInstance(FUNCTIONS_REGION)
                    .getHttpsCallable("activateLicense")
                    .withTimeout(CALLABLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .call(payload)
                    .addOnSuccessListener { result ->
                        val data = result.getData() as? Map<*, *>
                        val ok = (data?.get("success") as? Boolean) ?: false
                        if (ok) {
                            val accepted = applyServerStatus(
                                appCtx,
                                deviceId,
                                mapOf(
                                    "isLicensed" to true,
                                    "licensedPhone" to ((data?.get("licensedPhone") as? String) ?: cleanPhone),
                                    "serverNowMs" to ((data?.get("serverNowMs") as? Number)?.toLong() ?: 0L),
                                    "firstRunMs" to ((data?.get("firstRunMs") as? Number)?.toLong() ?: 0L),
                                    "trialEndsMs" to ((data?.get("trialEndsMs") as? Number)?.toLong() ?: 0L),
                                    "permitPayload" to data?.get("permitPayload"),
                                    "permitSignature" to data?.get("permitSignature")
                                )
                            )
                            if (accepted) {
                                onResult(Result.success(Unit))
                            } else {
                                onResult(
                                    Result.failure(
                                        Exception(lastSyncNotice ?: "تعذر حفظ تصريح الترخيص الموقع من الخادم")
                                    )
                                )
                            }
                        } else {
                            val msg = (data?.get("message") as? String) ?: "كود التنشيط غير صحيح"
                            onResult(Result.failure(Exception(msg)))
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "activateLicense failed: ${e::class.java.simpleName} - ${e.message}", e)
                        val (_, msg) = classifyFunctionsFailure(appCtx, e)
                        onResult(Result.failure(Exception(msg)))
                    }
            }.onFailure { e ->
                Log.e(TAG, "activateLicense threw synchronously", e)
                val (_, msg) = classifyFunctionsFailure(appCtx, e)
                onResult(Result.failure(Exception(msg)))
            }
        }
    }

    /**
     * Clears only the local activation cache (cannot extend or renew the server-side trial).
     */
    fun clearLocalActivationCache(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_IS_ACTIVATED)
            .remove(KEY_PHONE)
            .remove(KEY_DEVICE_ID)
            .remove(KEY_SERVER_VERIFIED)
            .remove(KEY_PERMIT_PAYLOAD)
            .remove(KEY_PERMIT_SIGNATURE)
            .apply()
    }
}
