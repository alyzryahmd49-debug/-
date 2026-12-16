package com.lanmanager.model

enum class DeviceStatus {
    ONLINE,
    ABNORMAL
}

enum class DeviceCategory(val label: String) {
    ROUTER("راوتر (Router)"),
    AP("نقطة وصول (AP)"),
    SWITCH("موزع (Switch)"),
    SERVER("خادم (Server)"),
    ENDPOINT("جهاز طرفي (Client)")
}

enum class UserRole {
    ADMIN,
    TECHNICIAN
}

enum class RequestStatus {
    PENDING,
    APPROVED,
    REJECTED
}

data class UserSession(
    val username: String,
    val role: UserRole
)

data class NetworkActivity(
    val id: String,
    val title: String,
    val description: String,
    val timestamp: String,
    val isAlert: Boolean = false
)

data class NetworkDevice(
    val id: String,
    val name: String,
    val role: String,
    val ipAddress: String,
    val macAddress: String,
    val location: String,
    val status: DeviceStatus,
    val latitude: Double,
    val longitude: Double,
    val category: DeviceCategory = DeviceCategory.ENDPOINT,
    val vendor: String = "جهاز شبكة محلي",
    val bandwidthMbps: Double = 12.5,
    val interfaceName: String? = null
)

data class NetworkSettings(
    val networkName: String = "LAN-Main-Office",
    val gatewayIp: String = "192.168.1.1",
    val subnetMask: String = "255.255.255.0",
    val dnsPrimary: String = "8.8.8.8"
)

data class ApprovalRequest(
    val id: String,
    val summary: String,
    val requestedBy: String,
    val status: RequestStatus = RequestStatus.PENDING,
    val newDevice: NetworkDevice? = null,
    val targetDeviceId: String? = null,
    val updatedIp: String? = null,
    val updatedSettings: NetworkSettings? = null
)

data class MikroTikConfig(
    val routerIp: String = "",
    val port: Int = 8728,
    val username: String = "admin",
    val password: String = "",
    val configured: Boolean = false,
    val lastConnected: String? = null
)

object MockNetworkRepository {
    // Zero mock devices — devices must be discovered from real MikroTik RouterOS
    val devices: List<NetworkDevice> = emptyList()
}
