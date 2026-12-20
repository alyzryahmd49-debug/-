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
    private const val KEY_PHONE = "license_phone"
    private const val KEY_DEVICE_ID = "license_device_id"
    private const val KEY_SERVER_VERIFIED = "license_server_verified"
    private const val KEY_PERMIT_PAYLOAD = "license_permit_payload"
    private const val KEY_PERMIT_SIGNATURE = "license_permit_signature"
    private const val KEY_FALLBACK_DEVICE_UUID = "license_fallback_uuid"
    private const val COLLECTION_TRIALS = "device_trials"
    private const val FUNCTIONS_REGION = "us-central1"
    private const val CLOCK_ROLLBACK_TOLERANCE_MS = 60_000L
    private const val CALLABLE_TIMEOUT_SECONDS = 20L
    private const val SYNC_GUARD_TIMEOUT_MS = 28_000L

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
     * Resolves trusted time for trial evaluation with monotonic uptime & reboot rollback defense.
     *
     * Note: `KEY_HIGH_WATERMARK_MS` is updated strictly from server time or monotonic
     * `lastServerNow + (elapsedRealtime - lastElapsed)` — never from raw user-editable clock —
     * so moving the clock forward/backward cannot poison or reset the trial window.
     */
    private fun resolveTrustedNowForTrial(
        prefs: SharedPreferences,
        anchorServerNowMs: Long
    ): TrustedTimeResult {
        val lastServerNow = maxOf(prefs.getLong(KEY_LAST_SERVER_NOW, 0L), anchorServerNowMs)
        val highWatermark = maxOf(prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L), lastServerNow)
        val lastElapsed = prefs.getLong(KEY_LAST_ELAPSED_RT, 0L)
        val currentElapsed = SystemClock.elapsedRealtime()
        val systemNow = System.currentTimeMillis()

        // Same boot session: immune to phone clock changes while offline
        if (lastServerNow > 0L && lastElapsed > 0L && currentElapsed >= lastElapsed) {
            val monotonicEstimate = lastServerNow + (currentElapsed - lastElapsed)
            val trustedNow = maxOf(monotonicEstimate, highWatermark)
            if (trustedNow > prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L)) {
                prefs.edit().putLong(KEY_HIGH_WATERMARK_MS, trustedNow).apply()
            }
            return TrustedTimeResult.Valid(trustedNow)
        }

        // Device rebooted since last server contact: reject significant backwards clock jumps
        if (highWatermark > 0L && systemNow < highWatermark - CLOCK_ROLLBACK_TOLERANCE_MS) {
            return TrustedTimeResult.Tampered(
                "تم رصد تعديل في ساعة الجهاز، يرجى الاتصال بالإنترنت للتحقق من الفترة التجريبية"
            )
        }

        return TrustedTimeResult.Valid(maxOf(systemNow, highWatermark))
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
                    "تعذر التحقق: تسجيل الدخول المجهول (Anonymous Auth) غير مفعّل في إعدادات Firebase Authentication. يرجى تفعيله من Firebase Console ثم إعادة المحاولة."

            code == "AUTH_TIMEOUT" ->
                LicenseErrorType.TIMEOUT to
                    "انتهت مهلة الاتصال بخدمة المصادقة في Firebase رغم توفر الشبكة. تحقق من سرعة الاتصال أو VPN ثم أعد المحاولة."

            code.contains("NETWORK", ignoreCase = true) || authResult.exception is FirebaseNetworkException ->
                LicenseErrorType.SERVER_UNAVAILABLE to
                    "تعذر الوصول إلى خدمة المصادقة في Firebase رغم اتصال الهاتف بالشبكة. تحقق من عدم حجب خدمات Google أو جرّب إيقاف VPN مؤقتاً."

            code.contains("API_KEY", ignoreCase = true) ||
                code.contains("INVALID_API_KEY", ignoreCase = true) ||
                code.contains("APP_NOT_AUTHORIZED", ignoreCase = true) ->
                LicenseErrorType.AUTH_ERROR to
                    "تعذر التحقق من إعدادات مشروع Firebase (${code}). راجع ملف google-services.json في المشروع."

            else ->
                LicenseErrorType.AUTH_ERROR to
                    "فشل التحقق من جلسة المصادقة في Firebase Auth (${code.ifBlank { "UNKNOWN" }}). تأكد من إعدادات Firebase ثم أعد المحاولة."
        }
    }

    private fun classifyFunctionsFailure(
        context: Context,
        error: Throwable?
    ): Pair<LicenseErrorType, String> {
        val isNetworkUp = hasInternetConnection(context)

        if (!isNetworkUp) {
            return LicenseErrorType.OFFLINE to
                "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة ثم الضغط على إعادة التحقق."
        }

        if (error is FirebaseFunctionsException) {
            val code = error.code
            val detail = error.message?.takeIf { it.isNotBlank() && it.length <= 120 }
            val detailSuffix = if (detail != null) " — $detail" else ""

            return when (code) {
                FirebaseFunctionsException.Code.NOT_FOUND ->
                    LicenseErrorType.FUNCTION_NOT_FOUND to
                        "خدمة التحقق من الترخيص (checkOrInitTrial) غير منشورة أو غير متاحة في المنطقة $FUNCTIONS_REGION. يرجى نشر دوال Firebase."

                FirebaseFunctionsException.Code.UNAUTHENTICATED ->
                    LicenseErrorType.AUTH_ERROR to
                        "رفض خادم Firebase طلب التحقق لعدم اكتمال المصادقة (UNAUTHENTICATED)$detailSuffix."

                FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                    LicenseErrorType.SERVER_ERROR to
                        "تم رفض الصلاحية أثناء التحقق عبر الخادم (PERMISSION_DENIED)$detailSuffix."

                FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                    LicenseErrorType.TIMEOUT to
                        "انتهت مهلة الاستجابة من دالة التحقق في Firebase. تحقق من جودة الشبكة ثم أعد المحاولة."

                FirebaseFunctionsException.Code.UNAVAILABLE ->
                    LicenseErrorType.SERVER_UNAVAILABLE to
                        "تعذر الوصول إلى خادم التحقق في Firebase (UNAVAILABLE) رغم اتصال الهاتف بالشبكة. قد يكون هناك حجب/VPN أو توقف مؤقت في الخدمة."

                FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
                    LicenseErrorType.SERVER_ERROR to
                        "تعذر تشغيل دالة التحقق بسبب إعدادات الخادم (FAILED_PRECONDITION)$detailSuffix."

                FirebaseFunctionsException.Code.INVALID_ARGUMENT ->
                    LicenseErrorType.DEVICE_ID_ERROR to
                        "معرّف الجهاز المرسل للتحقق غير صالح (INVALID_ARGUMENT)$detailSuffix."

                else ->
                    LicenseErrorType.SERVER_ERROR to
                        "حدث خطأ في خادم التحقق في Firebase (${code.name})$detailSuffix."
            }
        }

        if (error is FirebaseNetworkException) {
            return LicenseErrorType.SERVER_UNAVAILABLE to
                "تعذر الاتصال بخوادم Firebase رغم اتصال الهاتف بالشبكة. تحقق من الشبكة أو VPN ثم أعد المحاولة."
        }

        val errName = error?.javaClass?.simpleName ?: "UNKNOWN"
        val errMsg = error?.localizedMessage?.takeIf { it.isNotBlank() && it.length <= 120 }
        val suffix = if (errMsg != null) " — $errMsg" else ""
        return LicenseErrorType.SERVER_ERROR to
            "تعذر إكمال التحقق من الترخيص عبر Firebase ($errName)$suffix."
    }

    /**
     * Checks trial and license status directly from the trusted server (Cloud Function `checkOrInitTrial`).
     * Preserves any existing `device_trials/{deviceId}` documents already in Firestore.
     * Distinguishes offline state from Firebase Auth, missing Cloud Functions, timeouts, and server errors.
     */
    fun syncWithServer(context: Context, onUpdated: (LicenseStatus) -> Unit = {}) {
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
                Log.e(TAG, "syncWithServer timed out after ${SYNC_GUARD_TIMEOUT_MS}ms")
                if (!hasInternetConnection(appCtx)) {
                    setSyncError(
                        LicenseErrorType.OFFLINE,
                        "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة ثم الضغط على إعادة التحقق."
                    )
                } else {
                    setSyncError(
                        LicenseErrorType.TIMEOUT,
                        "انتهت مهلة التحقق من خادم Firebase. تحقق من جودة الشبكة أو حالة دوال الخادم ثم أعد المحاولة."
                    )
                }
                finish()
            }
        }
        mainHandler.postDelayed(guardTimeout, SYNC_GUARD_TIMEOUT_MS)

        val finishClean: () -> Unit = {
            mainHandler.removeCallbacks(guardTimeout)
            finish()
        }

        val deviceId = getDeviceId(appCtx)
        if (deviceId == "DEVICE_LAN_DEFAULT") {
            Log.e(TAG, "Unable to derive a stable deviceId")
            setSyncError(
                LicenseErrorType.DEVICE_ID_ERROR,
                "تعذر قراءة معرّف الجهاز للتحقق من الترخيص. أعد تشغيل التطبيق أو امنحه صلاحيات التخزين اللازمة."
            )
            finishClean()
            return
        }

        if (!hasInternetConnection(appCtx)) {
            Log.i(TAG, "Device has no active internet capability during license sync")
            setSyncError(
                LicenseErrorType.OFFLINE,
                "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة ثم الضغط على إعادة التحقق."
            )
            finishClean()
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
        onDone: () -> Unit
    ) {
        StableIdentity.ensureFirebaseAuthDetailed(forceRefresh = forceAuthRefresh) { authResult ->
            if (!authResult.isSuccess) {
                val (errType, errMsg) = classifyAuthFailure(appCtx, authResult)
                Log.e(TAG, "License sync stopped at auth step [$errType]: ${authResult.errorCode} / ${authResult.errorMessage}")
                setSyncError(errType, errMsg)
                onDone()
                return@ensureFirebaseAuthDetailed
            }

            val uid = authResult.uid.orEmpty()
            Log.i(
                TAG,
                "Calling checkOrInitTrial [region=$FUNCTIONS_REGION, device=${deviceId.take(6)}..., uid=${uid.take(6)}..., retry=$hasRetriedAuth]"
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
                            onDone()
                        } else {
                            Log.e(TAG, "checkOrInitTrial returned non-map payload")
                            setSyncError(
                                LicenseErrorType.SERVER_ERROR,
                                "أعاد خادم التحقق استجابة غير متوقعة. يرجى إعادة المحاولة."
                            )
                            readTrialReadOnlyFallback(appCtx, deviceId, preserveExistingError = true, onDone = onDone)
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "checkOrInitTrial failed: ${e::class.java.simpleName} - ${e.message}", e)
                        if (e is FirebaseFunctionsException &&
                            e.code == FirebaseFunctionsException.Code.UNAUTHENTICATED &&
                            !hasRetriedAuth
                        ) {
                            Log.w(TAG, "Retrying checkOrInitTrial once after refreshing anonymous Firebase token")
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
                        // Read-only fallback may restore an existing server record if allowed,
                        // but MUST NEVER overwrite the real checkOrInitTrial error message if it fails.
                        readTrialReadOnlyFallback(appCtx, deviceId, preserveExistingError = true, onDone = onDone)
                    }
            }.onFailure { e ->
                Log.e(TAG, "checkOrInitTrial invocation threw synchronously", e)
                val (errType, errMsg) = classifyFunctionsFailure(appCtx, e)
                setSyncError(errType, errMsg)
                readTrialReadOnlyFallback(appCtx, deviceId, preserveExistingError = true, onDone = onDone)
            }
        }
    }

    /**
     * Read-only compatibility fallback when Cloud Functions are temporarily unreachable.
     * Never writes to `device_trials`, never grants a new trial when no server record exists,
     * and preserves the primary Cloud Function diagnostic error if the fallback cannot read a doc.
     */
    private fun readTrialReadOnlyFallback(
        appCtx: Context,
        deviceId: String,
        preserveExistingError: Boolean,
        onDone: () -> Unit
    ) {
        if (isPublicKeyConfigured()) {
            // Strict cryptographic mode: unsigned Firestore reads cannot replace a signed permit.
            onDone()
            return
        }

        runCatching {
            FirebaseFirestore.getInstance()
                .collection(COLLECTION_TRIALS)
                .document(deviceId)
                .get()
                .addOnSuccessListener { doc ->
                    if (doc != null && doc.exists()) {
                        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        val serverFirstRun = doc.getLong("firstRunMs")
                            ?: doc.getTimestamp("firstRunAt")?.toDate()?.time
                            ?: 0L
                        val serverTrialEnds = doc.getLong("trialEndsMs")
                            ?: if (serverFirstRun > 0L) serverFirstRun + TRIAL_DURATION_MS else 0L
                        val serverActivated = doc.getBoolean("isActivated") ?: false
                        val serverPhone = doc.getString("licensedPhone")
                        val serverDeviceId = doc.getString("deviceId") ?: deviceId
                        val serverLastSeen = doc.getLong("lastSeenMs")
                            ?: doc.getTimestamp("lastSeenAt")?.toDate()?.time
                            ?: 0L

                        if (serverDeviceId == deviceId && serverFirstRun > 0L) {
                            val localFirst = prefs.getLong(KEY_FIRST_RUN, 0L)
                            val effectiveFirst = if (localFirst > 0L) minOf(localFirst, serverFirstRun) else serverFirstRun
                            val effectiveTrialEnds = if (serverTrialEnds > 0L) {
                                minOf(serverTrialEnds, effectiveFirst + TRIAL_DURATION_MS)
                            } else {
                                effectiveFirst + TRIAL_DURATION_MS
                            }
                            val anchorNow = maxOf(serverLastSeen, effectiveFirst)

                            val editor = prefs.edit()
                                .putBoolean(KEY_SERVER_VERIFIED, true)
                                .putString(KEY_DEVICE_ID, deviceId)
                                .putLong(KEY_FIRST_RUN, effectiveFirst)
                                .putLong(KEY_TRIAL_ENDS_MS, effectiveTrialEnds)
                                .putLong(KEY_LAST_SERVER_NOW, anchorNow)
                                .putLong(KEY_HIGH_WATERMARK_MS, maxOf(prefs.getLong(KEY_HIGH_WATERMARK_MS, 0L), anchorNow))
                                .putLong(KEY_LAST_ELAPSED_RT, SystemClock.elapsedRealtime())
                                .putLong(KEY_LAST_VERIFIED, anchorNow)

                            if (serverActivated && !serverPhone.isNullOrBlank()) {
                                editor.putBoolean(KEY_IS_ACTIVATED, true)
                                    .putString(KEY_PHONE, serverPhone)
                            }
                            editor.apply()
                            Log.i(TAG, "Recovered existing device_trials record via read-only Firestore fallback")
                            clearSyncError()
                        }
                    } else {
                        Log.w(TAG, "Read-only fallback found no existing device_trials record for device")
                    }
                    onDone()
                }
                .addOnFailureListener { fsErr ->
                    val code = (fsErr as? FirebaseFirestoreException)?.code?.name ?: fsErr::class.java.simpleName
                    Log.w(TAG, "Read-only Firestore fallback failed [code=$code]: ${fsErr.message}")
                    if (!preserveExistingError && lastSyncNotice == null) {
                        setSyncError(
                            LicenseErrorType.SERVER_ERROR,
                            "تعذر قراءة سجل الترخيص من Firestore ($code)."
                        )
                    }
                    onDone()
                }
        }.onFailure { err ->
            Log.w(TAG, "Read-only Firestore fallback threw synchronously", err)
            onDone()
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
        val firstRunMs = (data["firstRunMs"] as? Number)?.toLong() ?: 0L
        val serverNowMs = (data["serverNowMs"] as? Number)?.toLong() ?: 0L
        val trialEndsMs = (data["trialEndsMs"] as? Number)?.toLong()
            ?: if (firstRunMs > 0L) firstRunMs + TRIAL_DURATION_MS else 0L
        val licensedPhone = (data["licensedPhone"] as? String)?.takeIf { it.isNotBlank() }
        val permitPayload = (data["permitPayload"] as? String)?.takeIf { it.isNotBlank() }
        val permitSignature = (data["permitSignature"] as? String)?.takeIf { it.isNotBlank() }

        if (serverNowMs <= 0L || firstRunMs <= 0L || trialEndsMs <= 0L) {
            setSyncError(
                LicenseErrorType.SERVER_ERROR,
                "استجابة غير مكتملة من خادم الترخيص، يرجى إعادة المحاولة."
            )
            return false
        }

        if (isPublicKeyConfigured()) {
            if (permitPayload == null || permitSignature == null) {
                setSyncError(
                    LicenseErrorType.SIGNATURE_ERROR,
                    "الخادم لم يُرجع تصريحاً موقعاً، تأكد من ضبط LICENSE_SIGNING_PRIVATE_KEY على دوال Firebase."
                )
                return false
            }
            val parsed = parsePermitPayload(permitPayload)
            val matchesResponse = parsed != null &&
                parsed.deviceId == deviceId &&
                parsed.isLicensed == isActivated &&
                parsed.firstRunMs == firstRunMs &&
                parsed.trialEndsMs == trialEndsMs &&
                parsed.serverNowMs == serverNowMs &&
                parsed.licensedPhone == licensedPhone

            if (!matchesResponse || !verifySignature(permitPayload, permitSignature)) {
                setSyncError(
                    LicenseErrorType.SIGNATURE_ERROR,
                    "فشل التحقق من التوقيع الرقمي لتصريح الترخيص. تأكد من تطابق المفتاح العام والخاص."
                )
                return false
            }
        }

        val editor = prefs.edit()
            .putBoolean(KEY_SERVER_VERIFIED, true)
            .putLong(KEY_LAST_SERVER_NOW, serverNowMs)
            .putLong(KEY_HIGH_WATERMARK_MS, serverNowMs)
            .putLong(KEY_LAST_ELAPSED_RT, SystemClock.elapsedRealtime())
            .putLong(KEY_LAST_VERIFIED, serverNowMs)
            .putLong(KEY_FIRST_RUN, firstRunMs)
            .putLong(KEY_TRIAL_ENDS_MS, trialEndsMs)
            .putBoolean(KEY_IS_ACTIVATED, isActivated)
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
     * Checks licensing/trial state locally using fail-closed rules:
     * - Never grants a new 3-day trial without prior server verification.
     * - When `PUBLIC_KEY_B64` is configured, verifies the signed offline permit using ECDSA P-256.
     * - Detects device clock rollbacks across reboots during trial periods.
     */
    fun checkLicenseStatus(context: Context): LicenseStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentDeviceId = getDeviceId(context)
        val networkUp = hasInternetConnection(context)

        // Strict cryptographic offline permit mode
        if (isPublicKeyConfigured()) {
            val permit = parseAndVerifyLocalPermit(prefs, currentDeviceId)
            if (permit == null) {
                val hasStoredPermit = !prefs.getString(KEY_PERMIT_PAYLOAD, null).isNullOrBlank() ||
                    !prefs.getString(KEY_PERMIT_SIGNATURE, null).isNullOrBlank()
                val errType = when {
                    lastSyncErrorType != LicenseErrorType.NONE -> lastSyncErrorType
                    hasStoredPermit -> LicenseErrorType.SIGNATURE_ERROR
                    !networkUp -> LicenseErrorType.OFFLINE
                    else -> LicenseErrorType.NEEDS_FIRST_SYNC
                }
                return LicenseStatus(
                    isLicensed = false,
                    isTrialActive = false,
                    isTampered = hasStoredPermit,
                    deviceId = currentDeviceId,
                    isServerVerified = false,
                    statusMessage = lastSyncNotice ?: when {
                        hasStoredPermit ->
                            "فشل التحقق من توقيع التصريح المحلي، يرجى إعادة التحقق من الخادم."
                        !networkUp ->
                            "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة للتحقق من سجل الجهاز."
                        else ->
                            "بانتظار التحقق من خادم الترخيص في Firebase لهذا الجهاز."
                    },
                    needsOnlineVerification = true,
                    errorType = errType
                )
            }

            if (permit.isLicensed) {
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

            return when (val timeCheck = resolveTrustedNowForTrial(prefs, permit.serverNowMs)) {
                is TrustedTimeResult.Tampered -> LicenseStatus(
                    isLicensed = false,
                    isTrialActive = false,
                    isTampered = true,
                    deviceId = currentDeviceId,
                    isServerVerified = true,
                    statusMessage = timeCheck.message,
                    needsOnlineVerification = true,
                    errorType = LicenseErrorType.CLOCK_TAMPERED
                )
                is TrustedTimeResult.Valid -> buildTrialStatus(
                    trustedNow = timeCheck.nowMs,
                    trialEndsMs = permit.trialEndsMs,
                    currentDeviceId = currentDeviceId,
                    isServerVerified = true
                )
            }
        }

        // Transition mode before PUBLIC_KEY_B64 is pasted: still strictly fail-closed on fresh install/reinstall!
        val isServerVerified = prefs.getBoolean(KEY_SERVER_VERIFIED, false)
        val storedDeviceId = prefs.getString(KEY_DEVICE_ID, null)
        val isActivated = prefs.getBoolean(KEY_IS_ACTIVATED, false)
        val storedPhone = prefs.getString(KEY_PHONE, null)
        val firstRunTime = prefs.getLong(KEY_FIRST_RUN, 0L)
        val storedTrialEnds = prefs.getLong(KEY_TRIAL_ENDS_MS, 0L)

        if (!isServerVerified || storedDeviceId != currentDeviceId) {
            val deviceMismatch = !storedDeviceId.isNullOrBlank() && storedDeviceId != currentDeviceId
            val errType = when {
                lastSyncErrorType != LicenseErrorType.NONE -> lastSyncErrorType
                deviceMismatch -> LicenseErrorType.DEVICE_ID_ERROR
                !networkUp -> LicenseErrorType.OFFLINE
                else -> LicenseErrorType.NEEDS_FIRST_SYNC
            }
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = false,
                isTampered = deviceMismatch,
                deviceId = currentDeviceId,
                isServerVerified = false,
                statusMessage = lastSyncNotice ?: when {
                    deviceMismatch ->
                        "تم رصد عدم تطابق معرّف الجهاز، يرجى إعادة التحقق من الخادم."
                    !networkUp ->
                        "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة للتحقق من سجل الجهاز."
                    else ->
                        "بانتظار التحقق من خادم الترخيص في Firebase لهذا الجهاز."
                },
                needsOnlineVerification = true,
                errorType = errType
            )
        }

        if (isActivated) {
            return LicenseStatus(
                isLicensed = true,
                isTrialActive = false,
                licensedPhone = storedPhone,
                deviceId = currentDeviceId,
                isServerVerified = true,
                needsOnlineVerification = false,
                errorType = LicenseErrorType.NONE
            )
        }

        if (firstRunTime <= 0L) {
            val errType = when {
                lastSyncErrorType != LicenseErrorType.NONE -> lastSyncErrorType
                !networkUp -> LicenseErrorType.OFFLINE
                else -> LicenseErrorType.NEEDS_FIRST_SYNC
            }
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = false,
                deviceId = currentDeviceId,
                isServerVerified = false,
                statusMessage = lastSyncNotice ?: if (!networkUp) {
                    "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة للتحقق من سجل الجهاز."
                } else {
                    "بانتظار التحقق من خادم الترخيص في Firebase لهذا الجهاز."
                },
                needsOnlineVerification = true,
                errorType = errType
            )
        }

        val effectiveTrialEnds = if (storedTrialEnds > 0L) storedTrialEnds else firstRunTime + TRIAL_DURATION_MS
        return when (val timeCheck = resolveTrustedNowForTrial(prefs, prefs.getLong(KEY_LAST_SERVER_NOW, 0L))) {
            is TrustedTimeResult.Tampered -> LicenseStatus(
                isLicensed = false,
                isTrialActive = false,
                isTampered = true,
                deviceId = currentDeviceId,
                isServerVerified = true,
                statusMessage = timeCheck.message,
                needsOnlineVerification = true,
                errorType = LicenseErrorType.CLOCK_TAMPERED
            )
            is TrustedTimeResult.Valid -> buildTrialStatus(
                trustedNow = timeCheck.nowMs,
                trialEndsMs = effectiveTrialEnds,
                currentDeviceId = currentDeviceId,
                isServerVerified = true
            )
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
