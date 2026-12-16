package com.lanmanager.data

import android.content.Context
import android.provider.Settings
import java.util.UUID

data class LicenseStatus(
    val isLicensed: Boolean,
    val isTrialActive: Boolean,
    val remainingDays: Long = 0,
    val remainingHours: Long = 0,
    val isTampered: Boolean = false,
    val licensedPhone: String? = null,
    val deviceId: String
)

object LicenseManager {
    private const val PREFS_NAME = "lan_manager_license_prefs"
    private const val KEY_FIRST_RUN = "license_first_run_ms"
    private const val KEY_LAST_VERIFIED = "license_last_verified_ms"
    private const val KEY_IS_ACTIVATED = "license_is_activated"
    private const val KEY_PHONE = "license_phone"
    private const val KEY_DEVICE_ID = "license_device_id"
    private const val KEY_FALLBACK_DEVICE_UUID = "license_fallback_uuid"

    // 3 Days Trial Period in Milliseconds (3 * 24 * 60 * 60 * 1000)
    const val TRIAL_DURATION_MS: Long = 3L * 24L * 60L * 60L * 1000L

    /**
     * Gets unique device hardware identifier for anti-piracy binding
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
     * Algorithm requested by user:
     * الكود الصحيح = (رقم الهاتف × 3) + 1234
     */
    fun calculateExpectedCode(phoneNumber: String): String? {
        val digits = phoneNumber.filter { it.isDigit() }
        if (digits.isBlank()) return null
        val num = digits.toLongOrNull() ?: return null
        val calculated = (num * 3L) + 1234L
        return calculated.toString()
    }

    /**
     * Checks current licensing and trial state
     */
    fun checkLicenseStatus(context: Context): LicenseStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentDeviceId = getDeviceId(context)
        val isActivated = prefs.getBoolean(KEY_IS_ACTIVATED, false)
        val storedPhone = prefs.getString(KEY_PHONE, null)
        val storedDeviceId = prefs.getString(KEY_DEVICE_ID, null)

        // 1. Anti-Piracy verification if activated
        if (isActivated) {
            // Check if application data was copied to another phone
            val isBoundToCurrentDevice = storedDeviceId == currentDeviceId
            if (!isBoundToCurrentDevice) {
                // Device ID mismatch - Anti-piracy triggered!
                return LicenseStatus(
                    isLicensed = false,
                    isTrialActive = false,
                    isTampered = true,
                    licensedPhone = storedPhone,
                    deviceId = currentDeviceId
                )
            }
            return LicenseStatus(
                isLicensed = true,
                isTrialActive = false,
                licensedPhone = storedPhone,
                deviceId = currentDeviceId
            )
        }

        // 2. Trial Period check (3 Days)
        val currentTime = System.currentTimeMillis()
        var firstRunTime = prefs.getLong(KEY_FIRST_RUN, 0L)
        val lastVerifiedTime = prefs.getLong(KEY_LAST_VERIFIED, 0L)

        if (firstRunTime == 0L) {
            firstRunTime = currentTime
            prefs.edit()
                .putLong(KEY_FIRST_RUN, firstRunTime)
                .putLong(KEY_LAST_VERIFIED, currentTime)
                .apply()
        }

        // Anti-clock-tampering: check if user changed system clock backward
        var isTampered = false
        if (currentTime < lastVerifiedTime - 60_000L) {
            // Clock was set back by more than 1 minute to cheat the trial
            isTampered = true
        } else {
            prefs.edit().putLong(KEY_LAST_VERIFIED, currentTime).apply()
        }

        if (isTampered) {
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = false,
                isTampered = true,
                deviceId = currentDeviceId
            )
        }

        val elapsed = currentTime - firstRunTime
        if (elapsed < TRIAL_DURATION_MS) {
            val remainingMs = TRIAL_DURATION_MS - elapsed
            val remainingHours = remainingMs / (1000L * 60L * 60L)
            val remainingDays = (remainingHours / 24L) + 1L
            return LicenseStatus(
                isLicensed = false,
                isTrialActive = true,
                remainingDays = remainingDays,
                remainingHours = remainingHours,
                deviceId = currentDeviceId
            )
        }

        // Trial has expired
        return LicenseStatus(
            isLicensed = false,
            isTrialActive = false,
            remainingDays = 0,
            remainingHours = 0,
            deviceId = currentDeviceId
        )
    }

    /**
     * Activates the app using phone number and algorithm: (Phone * 3) + 1234
     */
    fun activateLicense(context: Context, phoneNumber: String, inputCode: String): Result<Unit> {
        val cleanPhone = phoneNumber.filter { it.isDigit() }
        val cleanCode = inputCode.trim()

        if (cleanPhone.length < 6) {
            return Result.failure(Exception("يرجى إدخال رقم هاتف صحيح"))
        }

        val expectedCode = calculateExpectedCode(cleanPhone)
            ?: return Result.failure(Exception("رقم الهاتف غير صالح للحساب"))

        if (cleanCode != expectedCode) {
            return Result.failure(Exception("كود غير صحيح"))
        }

        val currentDeviceId = getDeviceId(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_IS_ACTIVATED, true)
            .putString(KEY_PHONE, cleanPhone)
            .putString(KEY_DEVICE_ID, currentDeviceId)
            .apply()

        return Result.success(Unit)
    }

    /**
     * Resets license (for administrative testing or renewal)
     */
    fun resetLicense(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_IS_ACTIVATED)
            .remove(KEY_PHONE)
            .remove(KEY_DEVICE_ID)
            .apply()
    }
}
