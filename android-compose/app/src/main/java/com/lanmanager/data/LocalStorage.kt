package com.lanmanager.data

import android.content.Context
import com.lanmanager.model.*
import org.json.JSONArray
import org.json.JSONObject

object LocalStorage {
    private const val PREFS_NAME = "lan_manager_prefs"
    private const val KEY_DEVICES = "devices_json"
    private const val KEY_SETTINGS = "settings_json"
    private const val KEY_REQUESTS = "requests_json"
    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_MIKROTIK = "mikrotik_json"
    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_ALERTS_ENABLED = "alerts_enabled"
    private const val PREF_PREFIX_PASS = "user_pass_"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_NETWORK_FINGERPRINT = "network_fingerprint"

    fun loadDevices(context: Context): List<NetworkDevice> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_DEVICES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                val catStr = obj.optString("category", "ENDPOINT")
                val cat = runCatching { DeviceCategory.valueOf(catStr) }.getOrDefault(DeviceCategory.ENDPOINT)
                NetworkDevice(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    role = obj.optString("role", "واجهة راوتر"),
                    ipAddress = obj.getString("ipAddress"),
                    macAddress = obj.getString("macAddress"),
                    location = obj.optString("location", "شبكة MikroTik"),
                    status = if (obj.optString("status") == "ONLINE") DeviceStatus.ONLINE else DeviceStatus.ABNORMAL,
                    latitude = obj.optDouble("latitude", 31.9539),
                    longitude = obj.optDouble("longitude", 35.9106),
                    category = cat,
                    vendor = obj.optString("vendor", "جهاز شبكة محلي"),
                    bandwidthMbps = obj.optDouble("bandwidthMbps", 12.5),
                    interfaceName = obj.optString("interfaceName").takeIf { it.isNotBlank() }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveDevices(context: Context, devices: List<NetworkDevice>) {
        val arr = JSONArray()
        devices.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("role", d.role)
                    put("ipAddress", d.ipAddress)
                    put("macAddress", d.macAddress)
                    put("location", d.location)
                    put("status", d.status.name)
                    put("latitude", d.latitude)
                    put("longitude", d.longitude)
                    put("category", d.category.name)
                    put("vendor", d.vendor)
                    put("bandwidthMbps", d.bandwidthMbps)
                    d.interfaceName?.let { put("interfaceName", it) }
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DEVICES, arr.toString())
            .apply()
    }

    fun loadSettings(context: Context): NetworkSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return NetworkSettings()
        return runCatching {
            val obj = JSONObject(raw)
            NetworkSettings(
                networkName = obj.optString("networkName", "LAN-Main-Office"),
                gatewayIp = obj.optString("gatewayIp", "192.168.1.1"),
                subnetMask = obj.optString("subnetMask", "255.255.255.0"),
                dnsPrimary = obj.optString("dnsPrimary", "8.8.8.8")
            )
        }.getOrDefault(NetworkSettings())
    }

    fun saveSettings(context: Context, settings: NetworkSettings) {
        val obj = JSONObject().apply {
            put("networkName", settings.networkName)
            put("gatewayIp", settings.gatewayIp)
            put("subnetMask", settings.subnetMask)
            put("dnsPrimary", settings.dnsPrimary)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SETTINGS, obj.toString())
            .apply()
    }

    fun loadRequests(context: Context): List<ApprovalRequest> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_REQUESTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                val newDevObj = obj.optJSONObject("newDevice")
                val newDev = newDevObj?.let {
                    NetworkDevice(
                        id = it.getString("id"),
                        name = it.getString("name"),
                        role = it.optString("role", "جهاز شبكي"),
                        ipAddress = it.getString("ipAddress"),
                        macAddress = it.getString("macAddress"),
                        location = it.optString("location", "الشبكة المحلية"),
                        status = if (it.optString("status") == "ONLINE") DeviceStatus.ONLINE else DeviceStatus.ABNORMAL,
                        latitude = it.optDouble("latitude", 31.9539),
                        longitude = it.optDouble("longitude", 35.9106)
                    )
                }
                val settingsObj = obj.optJSONObject("updatedSettings")
                val updatedSettings = settingsObj?.let {
                    NetworkSettings(
                        networkName = it.optString("networkName", "LAN-Main-Office"),
                        gatewayIp = it.optString("gatewayIp", "192.168.1.1"),
                        subnetMask = it.optString("subnetMask", "255.255.255.0"),
                        dnsPrimary = it.optString("dnsPrimary", "8.8.8.8")
                    )
                }
                ApprovalRequest(
                    id = obj.getString("id"),
                    summary = obj.getString("summary"),
                    requestedBy = obj.getString("requestedBy"),
                    status = RequestStatus.valueOf(obj.optString("status", "PENDING")),
                    newDevice = newDev,
                    targetDeviceId = obj.optString("targetDeviceId").takeIf { it.isNotEmpty() },
                    updatedIp = obj.optString("updatedIp").takeIf { it.isNotEmpty() },
                    updatedSettings = updatedSettings
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveRequests(context: Context, requests: List<ApprovalRequest>) {
        val arr = JSONArray()
        requests.forEach { req ->
            arr.put(
                JSONObject().apply {
                    put("id", req.id)
                    put("summary", req.summary)
                    put("requestedBy", req.requestedBy)
                    put("status", req.status.name)
                    req.targetDeviceId?.let { put("targetDeviceId", it) }
                    req.updatedIp?.let { put("updatedIp", it) }
                    req.newDevice?.let { d ->
                        put("newDevice", JSONObject().apply {
                            put("id", d.id)
                            put("name", d.name)
                            put("role", d.role)
                            put("ipAddress", d.ipAddress)
                            put("macAddress", d.macAddress)
                            put("location", d.location)
                            put("status", d.status.name)
                            put("latitude", d.latitude)
                            put("longitude", d.longitude)
                        })
                    }
                    req.updatedSettings?.let { s ->
                        put("updatedSettings", JSONObject().apply {
                            put("networkName", s.networkName)
                            put("gatewayIp", s.gatewayIp)
                            put("subnetMask", s.subnetMask)
                            put("dnsPrimary", s.dnsPrimary)
                        })
                    }
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REQUESTS, arr.toString())
            .apply()
    }

    fun loadServerUrl(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SERVER_URL, "") ?: ""

    fun saveServerUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SERVER_URL, url.trim())
            .apply()
    }

    fun loadMikroTikConfig(context: Context): MikroTikConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MIKROTIK, null) ?: return MikroTikConfig()
        return runCatching {
            val obj = JSONObject(raw)
            MikroTikConfig(
                routerIp = obj.optString("routerIp", ""),
                port = obj.optInt("port", 8728),
                username = obj.optString("username", "admin"),
                password = obj.optString("password", ""),
                configured = obj.optBoolean("configured", false),
                lastConnected = obj.optString("lastConnected").takeIf { it.isNotEmpty() }
            )
        }.getOrDefault(MikroTikConfig())
    }

    fun saveMikroTikConfig(context: Context, config: MikroTikConfig) {
        val obj = JSONObject().apply {
            put("routerIp", config.routerIp)
            put("port", config.port)
            put("username", config.username)
            put("password", config.password)
            put("configured", config.configured)
            config.lastConnected?.let { put("lastConnected", it) }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MIKROTIK, obj.toString())
            .apply()
    }

    fun isDarkMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_MODE, false)

    fun setDarkMode(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DARK_MODE, enabled)
            .apply()
    }

    fun areAlertsEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ALERTS_ENABLED, true)

    fun setAlertsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALERTS_ENABLED, enabled)
            .apply()
    }

    fun getPassword(context: Context, username: String): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(PREF_PREFIX_PASS + username.lowercase().trim(), null) ?: "123456"
    }

    fun verifyPassword(context: Context, username: String, inputPass: String): Boolean {
        val actual = getPassword(context, username)
        return actual == inputPass
    }

    fun setPassword(context: Context, username: String, newPass: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_PREFIX_PASS + username.lowercase().trim(), newPass)
            .apply()
    }

    fun getDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId == null) {
            deviceId = java.util.UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }
        return deviceId
    }

    // ==========================================
    // بصمة الشبكة الحالية (لتمييز الشبكات)
    // ==========================================
    fun saveNetworkFingerprint(context: Context, fingerprint: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NETWORK_FINGERPRINT, fingerprint)
            .apply()
    }

    fun getNetworkFingerprint(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_NETWORK_FINGERPRINT, "") ?: ""
    }
} 
