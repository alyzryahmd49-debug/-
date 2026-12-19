package com.lanmanager.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import java.util.UUID

data class LicenseStatus(
    val isLicensed: Boolean,
    val isTrialActive: Boolean,
    val remainingDays: Long = 0,
    val remainingHours: Long = 0,
    val isTampered: Boolean = false,
    val licensedPhone: String? = null,
    val deviceId: String,
    val isServerVerified: Boolean = false,
    val statusMessage: String? = null
)

/**
 * Server-authoritative licensing & trial manager.
 *
 * Security notes:
 * - No activation formula or secret code generation logic lives inside this APK.
 * - Trial start (`firstRunMs`) and activation validation are performed by Firebase Cloud Functions
 *   using server time (`Date.now()` / `FieldValue.serverTimestamp()`), and `device_trials/{deviceId}`
 *   is locked against direct client writes in `firestore.rules`.
 * - Note on Android ID limits: `ANDROID_ID` persists across uninstall/reinstall on the same device
 *   and signing key, but a factory reset or different APK signing key produces a new identifier.
 */
object LicenseManager {
    private const val PREFS_NAME = "lan_manager_license_prefs"
    private const val KEY_FIRST_RUN = "license_first_run_ms"
    private const val KEY_LAST_SERVER_NOW = "license_last_server_now_ms"
    private const val KEY_LAST_ELAPSED_RT = "license_last_elapsed_realtime_ms"
    private const val KEY_LAST_VERIFIED = "license_last_verified_ms"
    private const val KEY_IS_ACTIVATED = "license_is_activated"
    private const val KEY_PHONE = "license_phone"
    private const val KEY_DEVICE_ID = "license_device_id"
    private const val KEY_SERVER_VERIFIED = "license_server_verified"
    private const val KEY_FALLBACK_DEVICE_UUID = "license_fallback_uuid"
    private const val COLLECTION_TRIALS = "device_trials"
    private const val FUNCTIONS_REGION = "us-central1"

    // 3 Days Trial Period in Milliseconds (3 * 24 * 60 * 60 * 1000)
    const val TRIAL_DURATION_MS: Long = 3L * 24L * 60L * 60L * 1000L

    /**
     * Gets hardware identifier bound to this app signing key (survives uninstall/reinstall on same device).
     */
    fun getDeviceId(context: Context): String {
        return runCatching {
            val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
                androidId
            } else {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                var uuid = prefs.getString(KEY_FALLBACK_DEVICE_UUID, null)
                if (uuid.isNullOrBlank()) {
                    uuid = UUID.randomUUID().toString()
                    prefs.edit().putString(KEY_FALLBACK_DEVICE_UUID, uuid).apply()
                }
                uuid
            }
        }.getOrDefault("DEVICE_LAN_DEFAULT")
    }

    /**
     * Estimates current trusted time using last verified server timestamp + monotonic uptime
     * when offline, falling back to system clock only as a bounded estimate.
     */
    private fun estimateTrustedNowMs(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastServerNow = prefs.getLong(KEY_LAST_SERVER_NOW, 0L)
        val lastElapsed = prefs.getLong(KEY_LAST_ELAPSED_RT, 0L)
        val currentElapsed = SystemClock.elapsedRealtime()
        val systemNow = System.currentTimeMillis()

        if (lastServerNow > 0L && lastElapsed > 0L && currentElapsed >= lastElapsed) {
            val monotonicEstimate = lastServerNow + (currentElapsed - lastElapsed)
            return maxOf(monotonicEstimate, lastServerNow)
        }
        return systemNow
    }

    /**
     * Checks trial and license status directly from the trusted server (Cloud Function `checkOrInitTrial`).
     * Preserves any existing `device_trials/{deviceId}` documents already in Firestore.
     */
    fun syncWithServer(context: Context, onUpdated: (LicenseStatus) -> Unit = {}) {
        val appCtx = context.applicationContext
        val deviceId = getDeviceId(appCtx)
        if (deviceId == "DEVICE_LAN_DEFAULT") {
            onUpdated(checkLicenseStatus(appCtx))
            return
        }

        StableIdentity.ensureFirebaseAuth { _ ->
            runCatching {
                val functions = FirebaseFunctions.getInstance(FUNCTIONS_REGION)
                val payload = hashMapOf(
                    "deviceId" to deviceId
                )
                functions.getHttpsCallable("checkOrInitTrial")
                    .call(payload)
                    .addOnSuccessListener { result ->
                        val data = result.getData() as? Map<*, *>
                        if (data != null) {
                            applyServerStatus(appCtx, deviceId, data)
                            onUpdated(checkLicenseStatus(appCtx))
                        } else {
                            readTrialReadOnlyFallback(appCtx, deviceId, onUpdated)
                        }
                    }
                    .addOnFailureListener {
                        // Cloud Function may not be deployed yet or device is offline:
                        // fall back strictly to read-only check (never overwrites server trial state!)
                        readTrialReadOnlyFallback(appCtx, deviceId, onUpdated)
                    }
            }.onFailure {
                readTrialReadOnlyFallback(appCtx, deviceId, onUpdated)
            }
        }
    }

    /**
     * Read-only compatibility fallback if Cloud Functions are temporarily unreachable or not deployed yet.
     * Never writes to `device_trials` from the client.
     */
    private fun readTrialReadOnlyFallback(
        appCtx: Context,
        deviceId: String,
        onUpdated: (LicenseStatus) -> Unit
    ) {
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
                            ?: prefs.getLong(KEY_FIRST_RUN, 0L)
                        val serverActivated = doc.getBoolean("isActivated") ?: false
                        val serverPhone = doc.getString("licensedPhone")
                        val serverDeviceId = doc.getString("deviceId") ?: deviceId

                        val editor = prefs.edit()
                        if (serverFirstRun > 0L) {
                            val localFirst = prefs.getLong(KEY_FIRST_RUN, 0L)
                            val effective = if (localFirst > 0L) minOf(localFirst, serverFirstRun) else serverFirstRun
                            editor.putLong(KEY_FIRST_RUN, effective)
                        }
                        if (serverActivated && serverDeviceId == deviceId && !serverPhone.isNullOrBlank()) {
                            editor.putBoolean(KEY_IS_ACTIVATED, true)
                                .putString(KEY_PHONE, serverPhone)
                                .putString(KEY_DEVICE_ID, deviceId)
                        }
                        editor.apply()
                    }
                    onUpdated(checkLicenseStatus(appCtx))
                }
                .addOnFailureListener {
                    onUpdated(checkLicenseStatus(appCtx))
                }
        }.onFailure {
            onUpdated(checkLicenseStatus(appCtx))
        }
    }

    private fun applyServerStatus(appCtx: Context, deviceId: String, data: Map<*, *>) {
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isActivated = (data["isLicensed"] as? Boolean) ?: false
        val firstRunMs = (data["firstRunMs"] as? Number)?.toLong() ?: 0L
        val serverNowMs = (data["serverNowMs"] as? Number)?.toLong() ?: System.currentTimeMillis()
        val licensedPhone = data["licensedPhone"] as? String

        val editor = prefs.edit()
            .putBoolean(KEY_SERVER_VERIFIED, true)
            .putLong(KEY_LAST_SERVER_NOW, serverNowMs)
            .putLong(KEY_LAST_ELAPSED_RT, SystemClock.elapsedRealtime())
            .putLong(KEY_LAST_VERIFIED, serverNowMs)
            .putBoolean(KEY_IS_ACTIVATED, isActivated)
            .putString(KEY_DEVICE_ID, deviceId)

        if (firstRunMs > 0L) {
            editor.putLong(KEY_FIRST_RUN, firstRunMs)
        }
        if (!licensedPhone.isNullOrBlank()) {
            editor.putString(KEY_PHONE, licensedPhone)
        } else if (!isActivated) {
            editor.remove(KEY_PHONE)
        }
        editor.apply()
    }

    /**
     * Checks cached licensing/trial state locally using last server-verified timestamp + monotonic uptime.
     * Note: Fresh trial authorization is always confirmed online by `syncWithServer`.
     */
    fun checkLicenseStatus(context: Context): LicenseStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentDeviceId = getDeviceId(context)
        val isActivated = prefs.getBoolean(KEY_IS_ACTIVATED, false)
        val storedPhone = prefs.getString(KEY_PHONE, null)
        val storedDeviceId = prefs.getString(KEY_DEVICE_ID, null)
        val isServerVerified = prefs.getBoolean(KEY_SERVER_VERIFIED, false)

        if (isActivated) {
            val isBoundToCurrentDevice = storedDeviceId == currentDeviceId
            if (!isBoundToCurrentDevice) {
                return LicenseStatus(
                    isLicensed = false,
                    isTrialActive = false,
                    isTampered = true,
                    licensedPhone = storedPhone,
                    deviceId = currentDeviceId,
                    isServerVerified = isServerVerified,
                    statusMessage = "تم رصد عدم تطابق معرف الجهاز"
                )
            }
            return LicenseStatus(
                isLicensed = true,
                isTrialActive = false,
                licensedPhone = storedPhone,
                deviceId = currentDeviceId,
                isServerVerified = isServerVerified
            )
        }

        val trustedNow = estimateTrustedNowMs(context)
        val firstRunTime = prefs.getLong(KEY_FIRST_RUN, 0L)
        val lastVerifiedTime = prefs.getLong(KEY_LAST_VERIFIED, 0L)

        // Clock rollback detection when server time has not yet updated
        if (lastVerifiedTime > 0L && System.currentTimeMillis() < lastVerifiedTime - 60_000L && !isServerVerified) {
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = false,
                isTampered = true,
                deviceId = currentDeviceId,
                isServerVerified = false,
                statusMessage = "تم رصد تعديل في ساعة الجهاز، يرجى الاتصال بالإنترنت للتحقق"
            )
        }

        // First install before server contact: do NOT permanently grant offline unlimited trial
        if (firstRunTime == 0L) {
            val initNow = System.currentTimeMillis()
            prefs.edit()
                .putLong(KEY_FIRST_RUN, initNow)
                .putLong(KEY_LAST_VERIFIED, initNow)
                .apply()
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = true,
                remainingDays = 3L,
                remainingHours = 72L,
                deviceId = currentDeviceId,
                isServerVerified = false,
                statusMessage = "بانتظار التحقق من الخادم"
            )
        }

        val elapsed = trustedNow - firstRunTime
        if (elapsed < TRIAL_DURATION_MS) {
            val remainingMs = (TRIAL_DURATION_MS - elapsed).coerceAtLeast(0L)
            val remainingHours = remainingMs / (1000L * 60L * 60L)
            val remainingDays = (remainingHours / 24L) + 1L
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = true,
                remainingDays = remainingDays.coerceIn(1L, 3L),
                remainingHours = remainingHours,
                deviceId = currentDeviceId,
                isServerVerified = isServerVerified
            )
        }

        return LicenseStatus(
            isLicensed = false,
            isTrialActive = false,
            remainingDays = 0,
            remainingHours = 0,
            deviceId = currentDeviceId,
            isServerVerified = isServerVerified
        )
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

        val deviceId = getDeviceId(appCtx)
        StableIdentity.ensureFirebaseAuth { _ ->
            runCatching {
                val payload = hashMapOf(
                    "deviceId" to deviceId,
                    "phoneNumber" to cleanPhone,
                    "activationCode" to cleanCode
                )
                FirebaseFunctions.getInstance(FUNCTIONS_REGION)
                    .getHttpsCallable("activateLicense")
                    .call(payload)
                    .addOnSuccessListener { result ->
                        val data = result.getData() as? Map<*, *>
                        val ok = (data?.get("success") as? Boolean) ?: false
                        if (ok) {
                            applyServerStatus(
                                appCtx,
                                deviceId,
                                mapOf(
                                    "isLicensed" to true,
                                    "licensedPhone" to cleanPhone,
                                    "serverNowMs" to ((data?.get("serverNowMs") as? Number)?.toLong()
                                        ?: System.currentTimeMillis()),
                                    "firstRunMs" to ((data?.get("firstRunMs") as? Number)?.toLong() ?: 0L)
                                )
                            )
                            onResult(Result.success(Unit))
                        } else {
                            val msg = (data?.get("message") as? String) ?: "كود التنشيط غير صحيح"
                            onResult(Result.failure(Exception(msg)))
                        }
                    }
                    .addOnFailureListener { e ->
                        val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "تعذر التحقق من الكود عبر الخادم، تأكد من الاتصال بالإنترنت ونشر دوال Firebase"
                        onResult(Result.failure(Exception(msg)))
                    }
            }.onFailure { e ->
                onResult(Result.failure(e))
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
            .apply()
    }
}
