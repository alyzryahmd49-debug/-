package com.lanmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.data.LicenseManager
import com.lanmanager.data.LicenseStatus
import com.lanmanager.data.LocalStorage
import com.lanmanager.model.*
import com.lanmanager.network.LanScanner
import com.lanmanager.network.MikroTikApi
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import com.lanmanager.ui.screens.*
import com.lanmanager.ui.theme.LanManagerTheme
import kotlinx.coroutines.launch

enum class BottomTab(val label: String, val icon: ImageVector) {
    HOME("الرئيسية", Icons.Default.Home),
    DEVICES("الأجهزة", Icons.Default.Devices),
    MAP("الخريطة", Icons.Default.Map),
    AI("المساعد الذكي", Icons.Default.Psychology),
    CHAT("المجتمع", Icons.Default.Diversity3),
    SETTINGS("الإعدادات", Icons.Default.Settings),
    PROFILE("حسابي", Icons.Default.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val context = LocalContext.current
            var isDarkTheme by remember { mutableStateOf(LocalStorage.isDarkMode(context)) }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                LanManagerTheme(darkTheme = isDarkTheme) {
                    LanManagerApp(
                        isDarkTheme = isDarkTheme,
                        onToggleDarkTheme = { enabled ->
                            isDarkTheme = enabled
                            LocalStorage.setDarkMode(context, enabled)
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanManagerApp(
    isDarkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var session by remember { mutableStateOf<UserSession?>(null) }
    var selectedTab by remember { mutableStateOf(BottomTab.HOME) }
    var devices by remember { mutableStateOf(LocalStorage.loadDevices(context)) }
    var focusedDeviceId by remember { mutableStateOf(devices.firstOrNull()?.id ?: "") }
    var networkSettings by remember { mutableStateOf(LocalStorage.loadSettings(context)) }
    var approvalRequests by remember { mutableStateOf(LocalStorage.loadRequests(context)) }
    var alertsEnabled by remember { mutableStateOf(LocalStorage.areAlertsEnabled(context)) }
    var isScanning by remember { mutableStateOf(false) }
    var isSyncingMikroTik by remember { mutableStateOf(false) }

    // Live Instant Network Connectivity Detection
    val connectivityManager = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    var isNetworkOnline by remember {
        val activeNet = connectivityManager?.activeNetwork
        val caps = connectivityManager?.getNetworkCapabilities(activeNet)
        mutableStateOf(caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
    }

    DisposableEffect(connectivityManager) {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                isNetworkOnline = true
            }

            override fun onLost(network: Network) {
                isNetworkOnline = false
            }

            override fun onUnavailable() {
                isNetworkOnline = false
            }
        }

        try {
            connectivityManager?.registerNetworkCallback(request, callback)
        } catch (_: Exception) {}

        onDispose {
            try {
                connectivityManager?.unregisterNetworkCallback(callback)
            } catch (_: Exception) {}
        }
    }

    val mikrotikConfig = remember(selectedTab, devices.size) {
        LocalStorage.loadMikroTikConfig(context)
    }
    val isMikroTikConfigured = mikrotikConfig.configured && mikrotikConfig.routerIp.isNotBlank()

    var subnetStatusText by remember {
        mutableStateOf(
            if (isMikroTikConfigured) "متصل براوتر MikroTik (${mikrotikConfig.routerIp})"
            else "الرجاء تكوين إعدادات الراوتر أولاً"
        )
    }

    fun updateDevices(newList: List<NetworkDevice>) {
        devices = newList
        LocalStorage.saveDevices(context, newList)
    }

    fun updateSettings(newSettings: NetworkSettings) {
        networkSettings = newSettings
        LocalStorage.saveSettings(context, newSettings)
    }

    fun updateRequests(newRequests: List<ApprovalRequest>) {
        approvalRequests = newRequests
        LocalStorage.saveRequests(context, newRequests)
    }

    fun syncMikroTik() {
        val cfg = LocalStorage.loadMikroTikConfig(context)
        if (!cfg.configured || cfg.routerIp.isBlank()) {
            selectedTab = BottomTab.SETTINGS
            return
        }
        scope.launch {
            isSyncingMikroTik = true
            runCatching {
                val realDevices = MikroTikApi.fetchRealDevices(
                    ip = cfg.routerIp,
                    port = cfg.port,
                    user = cfg.username,
                    pass = cfg.password
                )
                if (realDevices.isNotEmpty()) {
                    updateDevices(realDevices)
                    if (focusedDeviceId.isBlank() || !realDevices.any { it.id == focusedDeviceId }) {
                        focusedDeviceId = realDevices.first().id
                    }
                    subnetStatusText = "متصل بـ MikroTik (${cfg.routerIp}) · تم جلب ${realDevices.size} واجهات وأجهزة"
                }
            }.onFailure {
                subnetStatusText = "فشل الاتصال بـ MikroTik: ${it.message}"
            }
            isSyncingMikroTik = false
        }
    }

    suspend fun toggleInterface(interfaceName: String, enable: Boolean): Result<Unit> {
        val cfg = LocalStorage.loadMikroTikConfig(context)
        val res = MikroTikApi.toggleInterface(
            ip = cfg.routerIp,
            port = cfg.port,
            user = cfg.username,
            pass = cfg.password,
            interfaceName = interfaceName,
            enable = enable
        )
        if (res.isSuccess) {
            val updated = devices.map { dev ->
                if (dev.interfaceName == interfaceName || dev.name == interfaceName) {
                    dev.copy(status = if (enable) DeviceStatus.ONLINE else DeviceStatus.ABNORMAL)
                } else dev
            }
            updateDevices(updated)
        }
        return res
    }

    var licenseStatus by remember { mutableStateOf(LicenseManager.checkLicenseStatus(context)) }

    if (!licenseStatus.isLicensed && !licenseStatus.isTrialActive) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ActivationScreen(onActivatedSuccessfully = {
                licenseStatus = LicenseManager.checkLicenseStatus(context)
            })
        }
    } else if (session == null) {
        Surface(color = MaterialTheme.colorScheme.background) {
            LoginScreen(onLoginSuccess = { userSession ->
                session = userSession
                selectedTab = BottomTab.HOME
            })
        }
    } else {
        val activeSession = session!!
        val isAdmin = activeSession.role == UserRole.ADMIN
        val focusedDevice = devices.find { it.id == focusedDeviceId } ?: devices.firstOrNull()
        val pendingRequestsCount = approvalRequests.count { it.status == RequestStatus.PENDING }

        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        if (selectedTab == BottomTab.SETTINGS || selectedTab == BottomTab.PROFILE) {
                            IconButton(onClick = { selectedTab = BottomTab.HOME }) {
                                Icon(
                                    imageVector = Icons.Default.ArrowBack,
                                    contentDescription = "الرجوع للرئيسية",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF4F46E5), Color(0xFF06B6D4))
                                        )
                                    )
                                    .padding(2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.app_icon),
                                    contentDescription = "شـبـكـتـي",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                            Column {
                                Text(
                                    text = "شـبـكـتـي",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "إدارة ومراقبة الشبكة المحلية",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        if (!isNetworkOnline) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFEF4444).copy(alpha = 0.15f),
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFEF4444))
                                    )
                                    Text(
                                        text = "غير متصل",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFEF4444),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        val isAdm = activeSession.role == UserRole.ADMIN
                        val chipColor = if (isAdm) Color(0xFF4F46E5) else Color(0xFFD97706)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedTab == BottomTab.PROFILE) chipColor.copy(alpha = 0.22f) else chipColor.copy(alpha = 0.12f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedTab = BottomTab.PROFILE }
                                .padding(end = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isAdm) Icons.Default.Shield else Icons.Default.Engineering,
                                    contentDescription = null,
                                    tint = chipColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = activeSession.username,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chipColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        IconButton(
                            onClick = { selectedTab = BottomTab.SETTINGS }
                        ) {
                            BadgedBox(
                                badge = {
                                    if (isAdmin && pendingRequestsCount > 0) {
                                        Badge(
                                            containerColor = Color(0xFFEF4444),
                                            contentColor = Color.White
                                        ) {
                                            Text("$pendingRequestsCount", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "الإعدادات",
                                    tint = if (selectedTab == BottomTab.SETTINGS) Color(0xFF4F46E5) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                val primaryTabs = listOf(
                    BottomTab.HOME,
                    BottomTab.DEVICES,
                    BottomTab.MAP,
                    BottomTab.AI,
                    BottomTab.CHAT
                )

                Surface(
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    color = if (isDarkTheme) Color(0xFF0F172A) else Color(0xFF1E1B4B),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    NavigationBar(
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp,
                        modifier = Modifier.height(72.dp)
                    ) {
                        primaryTabs.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { selectedTab = tab },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.White,
                                    selectedTextColor = Color(0xFF38BDF8),
                                    indicatorColor = Color(0xFF4F46E5),
                                    unselectedIconColor = Color(0xFF94A3B8),
                                    unselectedTextColor = Color(0xFF64748B)
                                ),
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (tab == BottomTab.DEVICES && devices.isNotEmpty()) {
                                                Badge(
                                                    containerColor = Color(0xFF0284C7),
                                                    contentColor = Color.White
                                                ) {
                                                    Text("${devices.size}", fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.label,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (licenseStatus.isTrialActive) {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.HourglassTop,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "نسخة تجريبية: متبقي ${licenseStatus.remainingDays} يوم (${licenseStatus.remainingHours} ساعة)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFB45309),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp
                                    )
                                }
                                TextButton(
                                    onClick = { selectedTab = BottomTab.SETTINGS },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("تفعيل الآن", fontSize = 10.5.sp, color = Color(0xFFD97706), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedTab) {
                            BottomTab.HOME -> DashboardScreen(
                                devices = devices,
                                username = activeSession.username,
                                subnetStatusText = subnetStatusText,
                                isScanning = isScanning,
                                isSyncingMikroTik = isSyncingMikroTik,
                                isMikroTikConfigured = isMikroTikConfigured,
                                isNetworkOnline = isNetworkOnline,
                                networkSettings = networkSettings,
                                onScanRealNetwork = {
                                    scope.launch {
                                        isScanning = true
                                        val info = LanScanner.detectLocalSubnet(context)
                                        val detected = LanScanner.scanRealLocalSubnet(context)
                                        if (info != null) {
                                            if (isAdmin && info.gatewayIp != null) {
                                                updateSettings(
                                                    networkSettings.copy(
                                                        gatewayIp = info.gatewayIp,
                                                        dnsPrimary = info.dnsIp ?: networkSettings.dnsPrimary
                                                    )
                                                )
                                            }
                                            val existingIps = devices.map { it.ipAddress }.toSet()
                                            val newOnes = detected.filter { it.ipAddress !in existingIps }
                                            val refreshed = devices.map { existing ->
                                                val hit = detected.find { it.ipAddress == existing.ipAddress }
                                                if (hit != null) existing.copy(status = DeviceStatus.ONLINE) else existing
                                            }
                                            updateDevices(newOnes + refreshed)
                                            subnetStatusText = "الشبكة ${info.subnetPrefix}.0/24 · تم رصد ${detected.size} أجهزة نشطة"
                                        } else {
                                            subnetStatusText = "يرجى الاتصال بشبكة Wi-Fi حقيقية للمسح"
                                        }
                                        isScanning = false
                                    }
                                },
                                onSyncMikroTik = { syncMikroTik() },
                                onNavigateDevices = { _ -> selectedTab = BottomTab.DEVICES },
                                onNavigateMap = { devId ->
                                    if (devId.isNotBlank()) focusedDeviceId = devId
                                    selectedTab = BottomTab.MAP
                                },
                                onNavigateSettings = { selectedTab = BottomTab.SETTINGS }
                            )

                            BottomTab.DEVICES -> DevicesScreen(
                                devices = devices,
                                userRole = activeSession.role,
                                isMikroTikConfigured = isMikroTikConfigured,
                                isSyncing = isSyncingMikroTik || isScanning,
                                onLocateDevice = { devId ->
                                    focusedDeviceId = devId
                                    selectedTab = BottomTab.MAP
                                },
                                onAddOrRequestDevice = { newDevice ->
                                    if (isAdmin) {
                                        updateDevices(listOf(newDevice) + devices)
                                    } else {
                                        updateRequests(
                                            listOf(
                                                ApprovalRequest(
                                                    id = System.currentTimeMillis().toString(),
                                                    summary = "طلب إضافة جهاز: ${newDevice.name} (${newDevice.ipAddress})",
                                                    requestedBy = activeSession.username,
                                                    newDevice = newDevice
                                                )
                                            ) + approvalRequests
                                        )
                                    }
                                },
                                onEditOrRequestDevice = { updated ->
                                    if (isAdmin) {
                                        updateDevices(devices.map { if (it.id == updated.id) updated else it })
                                    } else {
                                        updateRequests(
                                            listOf(
                                                ApprovalRequest(
                                                    id = System.currentTimeMillis().toString(),
                                                    summary = "طلب تعديل جهاز: ${updated.name} -> ${updated.ipAddress}",
                                                    requestedBy = activeSession.username,
                                                    targetDeviceId = updated.id,
                                                    updatedIp = updated.ipAddress
                                                )
                                            ) + approvalRequests
                                        )
                                    }
                                },
                                onDeleteDevice = { deviceId ->
                                    if (isAdmin) {
                                        val remaining = devices.filterNot { it.id == deviceId }
                                        updateDevices(remaining)
                                        if (focusedDeviceId == deviceId) {
                                            focusedDeviceId = remaining.firstOrNull()?.id ?: ""
                                        }
                                    }
                                },
                                onToggleInterface = { iface, enable ->
                                    toggleInterface(iface, enable)
                                },
                                onSyncMikroTik = {
                                    if (isMikroTikConfigured) {
                                        syncMikroTik()
                                    } else {
                                        scope.launch {
                                            isScanning = true
                                            val detected = LanScanner.scanRealLocalSubnet(context)
                                            if (detected.isNotEmpty()) {
                                                val existingIps = devices.map { it.ipAddress }.toSet()
                                                val newOnes = detected.filter { it.ipAddress !in existingIps }
                                                val refreshed = devices.map { existing ->
                                                    val hit = detected.find { it.ipAddress == existing.ipAddress }
                                                    if (hit != null) existing.copy(status = DeviceStatus.ONLINE) else existing
                                                }
                                                updateDevices(newOnes + refreshed)
                                            }
                                            isScanning = false
                                        }
                                    }
                                },
                                onNavigateSettings = { selectedTab = BottomTab.SETTINGS }
                            )

                            BottomTab.MAP -> MapScreen(
                                devices = devices,
                                focusedDevice = focusedDevice,
                                isAdmin = isAdmin,
                                isMikroTikConfigured = isMikroTikConfigured,
                                onSelectDevice = { focusedDeviceId = it.id },
                                onUpdateDeviceLocation = { deviceId, lat, lng ->
                                    updateDevices(
                                        devices.map {
                                            if (it.id == deviceId) it.copy(latitude = lat, longitude = lng) else it
                                        }
                                    )
                                },
                                onNavigateSettings = { selectedTab = BottomTab.SETTINGS }
                            )

                            BottomTab.AI -> AiAssistantScreen(
                                devices = devices,
                                networkSettings = networkSettings,
                                isMikroTikConfigured = isMikroTikConfigured,
                                username = activeSession.username
                            )

                            BottomTab.CHAT -> ChatScreen(
                                session = activeSession
                            )

                            BottomTab.PROFILE -> ProfileScreen(
                                session = activeSession,
                                devices = devices,  // <-- تم إضافة هذا السطر
                                onLogout = { session = null }
                            )

                            BottomTab.SETTINGS -> SettingsScreen(
                                session = activeSession,
                                networkSettings = networkSettings,
                                approvalRequests = approvalRequests,
                                isDarkTheme = isDarkTheme,
                                onToggleDarkTheme = onToggleDarkTheme,
                                alertsEnabled = alertsEnabled,
                                onToggleAlerts = { enabled ->
                                    alertsEnabled = enabled
                                    LocalStorage.setAlertsEnabled(context, enabled)
                                },
                                onUpdateOrRequestNetworkSettings = { updated ->
                                    if (isAdmin) {
                                        updateSettings(updated)
                                    } else {
                                        updateRequests(
                                            listOf(
                                                ApprovalRequest(
                                                    id = System.currentTimeMillis().toString(),
                                                    summary = "طلب تعديل إعدادات الشبكة (${updated.gatewayIp})",
                                                    requestedBy = activeSession.username,
                                                    updatedSettings = updated
                                                )
                                            ) + approvalRequests
                                        )
                                    }
                                },
                                onApproveRequest = { reqId ->
                                    val req = approvalRequests.find { it.id == reqId }
                                    if (req != null && req.status == RequestStatus.PENDING && isAdmin) {
                                        req.newDevice?.let { updateDevices(listOf(it) + devices) }
                                        if (req.targetDeviceId != null && req.updatedIp != null) {
                                            updateDevices(
                                                devices.map {
                                                    if (it.id == req.targetDeviceId) it.copy(ipAddress = req.updatedIp) else it
                                                }
                                            )
                                        }
                                        req.updatedSettings?.let { updateSettings(it) }
                                        updateRequests(
                                            approvalRequests.map {
                                                if (it.id == reqId) it.copy(status = RequestStatus.APPROVED) else it
                                            }
                                        )
                                    }
                                },
                                onRejectRequest = { reqId ->
                                    if (isAdmin) {
                                        updateRequests(
                                            approvalRequests.map {
                                                if (it.id == reqId) it.copy(status = RequestStatus.REJECTED) else it
                                            }
                                        )
                                    }
                                },
                                onDevicesUpdated = { newDevices ->
                                    updateDevices(newDevices)
                                },
                                onLogout = { session = null },
                                licenseStatus = licenseStatus,
                                onRefreshLicense = {
                                    licenseStatus = LicenseManager.checkLicenseStatus(context)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
} 
