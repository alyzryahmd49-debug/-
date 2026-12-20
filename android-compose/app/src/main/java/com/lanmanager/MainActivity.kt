package com.lanmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import com.google.firebase.firestore.FirebaseFirestore
import com.lanmanager.data.LicenseManager
import com.lanmanager.data.LicenseStatus
import com.lanmanager.data.LocalStorage
import com.lanmanager.model.*
import com.lanmanager.network.LanScanner
import com.lanmanager.network.MikroTikApi
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.lanmanager.data.LicenseErrorType
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.lanmanager.data.StableIdentity
import com.lanmanager.ui.components.BrandLogoMark
import com.lanmanager.ui.components.LiveConnectionBadge
import com.lanmanager.ui.screens.*
import com.lanmanager.ui.theme.BrandTheme
import com.lanmanager.ui.theme.LanManagerTheme
import com.lanmanager.utils.MediaUtils
import com.lanmanager.utils.NotificationHelper
import com.lanmanager.utils.ShabakatiMessagingService
import kotlinx.coroutines.delay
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
    val db = remember { FirebaseFirestore.getInstance() }
    val deviceId = remember { LocalStorage.getDeviceId(context) }

    var session by remember { mutableStateOf<UserSession?>(null) }
    var selectedTab by remember { mutableStateOf(BottomTab.HOME) }
    var devices by remember { mutableStateOf(LocalStorage.loadDevices(context)) }
    var focusedDeviceId by remember { mutableStateOf(devices.firstOrNull()?.id ?: "") }
    var networkSettings by remember { mutableStateOf(LocalStorage.loadSettings(context)) }
    var approvalRequests by remember { mutableStateOf(LocalStorage.loadRequests(context)) }
    var alertsEnabled by remember { mutableStateOf(LocalStorage.areAlertsEnabled(context)) }
    var isScanning by remember { mutableStateOf(false) }
    var isSyncingMikroTik by remember { mutableStateOf(false) }

    var currentDisplayName by remember { mutableStateOf(session?.username ?: "") }
    var currentAvatarBase64 by remember { mutableStateOf<String?>(null) }
    var unreadCommunityCount by remember { mutableStateOf(LocalStorage.getUnreadCommunityCount(context)) }
    var currentAuthUid by remember { mutableStateOf(StableIdentity.getCurrentAuthUid()) }
    val androidDeviceId = remember { StableIdentity.getStableDeviceId(context) }

    // Create notification channel and request POST_NOTIFICATIONS on Android 13+
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        NotificationHelper.ensureChannel(context)
        StableIdentity.ensureFirebaseAuth { uid -> currentAuthUid = uid }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Live-listen to current user's stable profile (preserving legacy profile data if present) & sync FCM token
    DisposableEffect(session?.username, androidDeviceId, currentAuthUid) {
        val s = session
        if (s == null) {
            currentDisplayName = ""
            currentAvatarBase64 = null
            onDispose { }
        } else {
            val cachedName = LocalStorage.getDisplayName(context, s.username)
            currentDisplayName = cachedName ?: s.username
            val stableUserId = StableIdentity.getStableUserId(context, s.username)
            LocalStorage.saveActiveUserIdentity(context, s.username, stableUserId)
            StableIdentity.ensureAndMigrateProfile(
                db = db,
                context = context,
                username = s.username,
                authUid = currentAuthUid
            ) { dName, _, avatar ->
                if (dName.isNotBlank()) {
                    currentDisplayName = dName
                    LocalStorage.saveDisplayName(context, s.username, dName)
                }
                if (avatar != null) currentAvatarBase64 = avatar
            }
            ShabakatiMessagingService.syncCurrentToken(context, stableUserId)

            val reg = db.collection("users").document(stableUserId)
                .addSnapshotListener { doc, _ ->
                    if (doc != null && doc.exists()) {
                        val remoteName = doc.getString("displayName")?.takeIf { it.isNotBlank() }
                        if (remoteName != null) {
                            currentDisplayName = remoteName
                            LocalStorage.saveDisplayName(context, s.username, remoteName)
                        } else if (currentDisplayName.isBlank()) {
                            currentDisplayName = LocalStorage.getDisplayName(context, s.username) ?: s.username
                        }
                        currentAvatarBase64 = doc.getString("profileImageBase64")
                    } else if (currentDisplayName.isBlank()) {
                        currentDisplayName = LocalStorage.getDisplayName(context, s.username) ?: s.username
                    }
                }
            onDispose { reg.remove() }
        }
    }

    // Keep online/lastSeen presence updated while user is logged in (never overwrite displayName!)
    LaunchedEffect(session?.username, androidDeviceId, currentAuthUid) {
        val s = session ?: return@LaunchedEffect
        val stableUserId = StableIdentity.getStableUserId(context, s.username)
        while (true) {
            runCatching {
                val updates = hashMapOf<String, Any>(
                    "isOnline" to true,
                    "lastSeenAt" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                currentAuthUid?.let { updates["ownerUid"] = it }
                db.collection("users").document(stableUserId).set(updates, SetOptions.merge())
            }
            delay(60_000L)
        }
    }

    // Listen globally for incoming community messages & posts (deduplicated with FCM!)
    DisposableEffect(session?.username, deviceId, androidDeviceId, currentAuthUid) {
        val s = session
        if (s == null) {
            onDispose { }
        } else {
            val myStableId = StableIdentity.getStableUserId(context, s.username)
            val myLegacyUserId = StableIdentity.getLegacyUserId(context, s.username)
            val seenMsgIds = mutableSetOf<String>()
            val deliveryMarkedIds = mutableSetOf<String>()
            val seenPostIds = mutableSetOf<String>()
            var initialMsgLoad = true
            var initialPostLoad = true

            val msgReg = db.collection("community_messages")
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    val lastRead = LocalStorage.getLastReadChatAt(context)
                    var initialUnread = 0
                    snapshot.documents.forEach { doc ->
                        val createdAt = doc.getLong("createdAt") ?: 0L
                        val isSelf = StableIdentity.isOwnEntity(
                            entityAuthUid = doc.getString("senderAuthUid"),
                            entityStableUserId = doc.getString("senderUserId"),
                            entityLegacySenderId = doc.getString("senderId"),
                            entityAndroidId = doc.getString("senderAndroidId"),
                            myAuthUid = currentAuthUid,
                            myStableUserId = myStableId,
                            myLegacyUserId = myLegacyUserId,
                            myLegacyDeviceId = deviceId,
                            myAndroidId = androidDeviceId
                        )

                        // Mark incoming server-confirmed messages as delivered to this device
                        val myUid = currentAuthUid
                        if (!isSelf && !myUid.isNullOrBlank() && !doc.metadata.hasPendingWrites() && createdAt > 0L) {
                            val deliveredList = (doc.get("deliveredTo") as? List<*>)
                                ?.mapNotNull { it as? String }
                                .orEmpty()
                            if (myUid !in deliveredList && deliveryMarkedIds.add(doc.id)) {
                                db.collection("community_messages").document(doc.id)
                                    .update("deliveredTo", FieldValue.arrayUnion(myUid))
                                    .addOnFailureListener { deliveryMarkedIds.remove(doc.id) }
                            }
                        }

                        if (initialMsgLoad) {
                            seenMsgIds.add(doc.id)
                            if (createdAt > 0L && createdAt > lastRead && !isSelf) {
                                initialUnread++
                            }
                        } else if (seenMsgIds.add(doc.id) && createdAt > 0L && !isSelf) {
                            val senderName = doc.getString("senderName") ?: "رسالة جديدة"
                            val body = doc.getString("text")?.takeIf { it.isNotBlank() } ?: when (doc.getString("attachmentType")) {
                                "image" -> "📷 أرسل صورة"
                                "audio" -> "🎤 أرسل رسالة صوتية"
                                "file" -> "📎 أرسل ملفاً مرفقاً"
                                else -> "رسالة جديدة في مجتمع شبكتي"
                            }
                            if (selectedTab != BottomTab.CHAT) {
                                unreadCommunityCount = LocalStorage.incrementUnreadCommunityCount(context)
                            }
                            NotificationHelper.showCommunityNotification(
                                context = context,
                                title = "شبكتي · $senderName",
                                body = body,
                                notificationId = ("msg_${doc.id}").hashCode(),
                                dedupeId = "msg_${doc.id}"
                            )
                        }
                    }
                    if (initialMsgLoad) {
                        initialMsgLoad = false
                        if (selectedTab != BottomTab.CHAT && initialUnread > unreadCommunityCount) {
                            unreadCommunityCount = initialUnread
                            LocalStorage.setUnreadCommunityCount(context, initialUnread)
                        }
                    }
                }

            val postReg = db.collection("community_posts")
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    val lastReadPost = LocalStorage.getLastReadPostAt(context)
                    var initialUnreadPosts = 0
                    snapshot.documents.forEach { doc ->
                        val createdAt = doc.getLong("createdAt") ?: 0L
                        val isSelf = StableIdentity.isOwnEntity(
                            entityAuthUid = doc.getString("authorAuthUid"),
                            entityStableUserId = doc.getString("authorUserId"),
                            entityLegacySenderId = doc.getString("authorId"),
                            entityAndroidId = doc.getString("authorAndroidId"),
                            myAuthUid = currentAuthUid,
                            myStableUserId = myStableId,
                            myLegacyUserId = myLegacyUserId,
                            myLegacyDeviceId = deviceId,
                            myAndroidId = androidDeviceId
                        )

                        if (initialPostLoad) {
                            seenPostIds.add(doc.id)
                            if (createdAt > 0L && createdAt > lastReadPost && !isSelf) {
                                initialUnreadPosts++
                            }
                        } else if (seenPostIds.add(doc.id) && createdAt > 0L && !isSelf) {
                            val authorName = doc.getString("author") ?: "عضو الشبكة"
                            val body = doc.getString("text")?.takeIf { it.isNotBlank() } ?: "منشور جديد في مجتمع شبكتي"
                            if (selectedTab != BottomTab.CHAT) {
                                unreadCommunityCount = LocalStorage.incrementUnreadCommunityCount(context)
                            }
                            NotificationHelper.showCommunityNotification(
                                context = context,
                                title = "منشور جديد · $authorName",
                                body = body,
                                notificationId = ("post_${doc.id}").hashCode(),
                                dedupeId = "post_${doc.id}"
                            )
                        }
                    }
                    if (initialPostLoad) {
                        initialPostLoad = false
                        if (selectedTab != BottomTab.CHAT && initialUnreadPosts > 0 && unreadCommunityCount == 0) {
                            unreadCommunityCount = initialUnreadPosts
                            LocalStorage.setUnreadCommunityCount(context, initialUnreadPosts)
                        }
                    }
                }

            onDispose {
                msgReg.remove()
                postReg.remove()
            }
        }
    }

    val connectivityManager = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    var isNetworkOnline by remember {
        mutableStateOf(LicenseManager.hasInternetConnection(context))
    }

    DisposableEffect(connectivityManager) {
        val mainHandler = Handler(Looper.getMainLooper())
        val refreshNetworkState = {
            mainHandler.post {
                isNetworkOnline = LicenseManager.hasInternetConnection(context)
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { refreshNetworkState() }
            override fun onLost(network: Network) { refreshNetworkState() }
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                refreshNetworkState()
            }
            override fun onUnavailable() { refreshNetworkState() }
        }

        try { connectivityManager?.registerNetworkCallback(request, callback) } catch (_: Exception) {}
        refreshNetworkState()
        onDispose { try { connectivityManager?.unregisterNetworkCallback(callback) } catch (_: Exception) {} }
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
        if (!cfg.configured || cfg.routerIp.isBlank()) { selectedTab = BottomTab.SETTINGS; return }
        scope.launch {
            isSyncingMikroTik = true
            runCatching {
                val realDevices = MikroTikApi.fetchRealDevices(
                    ip = cfg.routerIp, port = cfg.port, user = cfg.username, pass = cfg.password
                )
                if (realDevices.isNotEmpty()) {
                    updateDevices(realDevices)
                    if (focusedDeviceId.isBlank() || !realDevices.any { it.id == focusedDeviceId }) {
                        focusedDeviceId = realDevices.first().id
                    }
                    subnetStatusText = "متصل بـ MikroTik (${cfg.routerIp}) · تم جلب ${realDevices.size} واجهات وأجهزة"
                }
            }.onFailure { subnetStatusText = "فشل الاتصال بـ MikroTik: ${it.message}" }
            isSyncingMikroTik = false
        }
    }

    suspend fun toggleInterface(interfaceName: String, enable: Boolean): Result<Unit> {
        val cfg = LocalStorage.loadMikroTikConfig(context)
        val res = MikroTikApi.toggleInterface(
            ip = cfg.routerIp, port = cfg.port, user = cfg.username, pass = cfg.password,
            interfaceName = interfaceName, enable = enable
        )
        if (res.isSuccess) {
            updateDevices(devices.map { dev ->
                if (dev.interfaceName == interfaceName || dev.name == interfaceName) {
                    dev.copy(status = if (enable) DeviceStatus.ONLINE else DeviceStatus.ABNORMAL)
                } else dev
            })
        }
        return res
    }

    var licenseStatus by remember { mutableStateOf(LicenseManager.checkLicenseStatus(context)) }
    var isCheckingLicense by remember {
        mutableStateOf(
            !licenseStatus.isLicensed &&
                !licenseStatus.isTrialActive &&
                licenseStatus.needsOnlineVerification
        )
    }

    val refreshLicense: () -> Unit = {
        isCheckingLicense = true
        LicenseManager.syncWithServer(context) { updated ->
            licenseStatus = updated
            isCheckingLicense = false
        }
    }

    LaunchedEffect(Unit) {
        refreshLicense()
    }

    var wasNetworkOnline by remember { mutableStateOf(isNetworkOnline) }
    LaunchedEffect(isNetworkOnline) {
        if (isNetworkOnline && !wasNetworkOnline) {
            LicenseManager.syncWithServer(context) { updated ->
                licenseStatus = updated
                isCheckingLicense = false
            }
        }
        wasNetworkOnline = isNetworkOnline
    }

    if (!licenseStatus.isLicensed && !licenseStatus.isTrialActive) {
        if (isCheckingLicense && licenseStatus.needsOnlineVerification) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "جارٍ التحقق من حالة الترخيص...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            Surface(color = MaterialTheme.colorScheme.background) {
                ActivationScreen(
                    needsOnlineVerification = licenseStatus.needsOnlineVerification,
                    statusMessage = licenseStatus.statusMessage,
                    errorType = licenseStatus.errorType,
                    isCheckingLicense = isCheckingLicense,
                    onRetryVerification = refreshLicense,
                    onActivatedSuccessfully = {
                        licenseStatus = LicenseManager.checkLicenseStatus(context)
                    }
                )
            }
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

        val sem = BrandTheme.colors
        val performLogout = {
            val sid = StableIdentity.getStableUserId(context, activeSession.username)
            ShabakatiMessagingService.removeCurrentUserToken(context, sid)
            LocalStorage.clearActiveUserIdentity(context)
            session = null
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            scrolledContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        navigationIcon = {
                            if (selectedTab == BottomTab.SETTINGS || selectedTab == BottomTab.PROFILE) {
                                IconButton(onClick = { selectedTab = BottomTab.HOME }) {
                                    Icon(
                                        Icons.Default.ArrowBack,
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
                                BrandLogoMark(size = 36.dp, cornerRadius = 11.dp)
                                Column {
                                    Text(
                                        "شـبـكـتـي",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Text(
                                        "إدارة ومراقبة الشبكة المحلية",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            if (!isNetworkOnline) {
                                LiveConnectionBadge(
                                    isOnline = false,
                                    offlineLabel = "غير متصل",
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }

                            val isAdm = activeSession.role == UserRole.ADMIN
                            val chipColor = if (isAdm) MaterialTheme.colorScheme.primary else sem.warning
                            val topBarAvatarBitmap = remember(currentAvatarBase64) {
                                MediaUtils.decodeBase64BitmapSafe(currentAvatarBase64)
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selectedTab == BottomTab.PROFILE) chipColor.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selectedTab == BottomTab.PROFILE) chipColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { selectedTab = BottomTab.PROFILE }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 4.dp, end = 9.dp, top = 3.dp, bottom = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(chipColor.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (topBarAvatarBitmap != null) {
                                            Image(
                                                bitmap = topBarAvatarBitmap.asImageBitmap(),
                                                contentDescription = currentDisplayName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = currentDisplayName.trim().take(1).uppercase().ifBlank { "م" },
                                                color = chipColor,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Text(
                                        currentDisplayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 78.dp)
                                    )
                                }
                            }

                            IconButton(onClick = { selectedTab = BottomTab.SETTINGS }) {
                                BadgedBox(badge = {
                                    if (isAdmin && pendingRequestsCount > 0) {
                                        Badge(containerColor = sem.danger, contentColor = Color.White) {
                                            Text("$pendingRequestsCount", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }) {
                                    Icon(
                                        Icons.Default.Settings,
                                        contentDescription = "الإعدادات",
                                        tint = if (selectedTab == BottomTab.SETTINGS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
                }
            },
            bottomBar = {
                val primaryTabs = listOf(BottomTab.HOME, BottomTab.DEVICES, BottomTab.MAP, BottomTab.AI, BottomTab.CHAT)
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = sem.navBarBorder, thickness = 1.dp)
                    Surface(
                        color = sem.navBarContainer,
                        shadowElevation = if (sem.isDark) 0.dp else 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NavigationBar(
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            modifier = Modifier.height(70.dp)
                        ) {
                            primaryTabs.forEach { tab ->
                                val isSelected = selectedTab == tab
                                NavigationBarItem(
                                    selected = isSelected,
                                    onClick = { selectedTab = tab },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = sem.navBarSelectedContent,
                                        selectedTextColor = sem.navBarSelectedContent,
                                        indicatorColor = sem.navBarIndicator,
                                        unselectedIconColor = sem.navBarUnselectedContent,
                                        unselectedTextColor = sem.navBarUnselectedContent
                                    ),
                                    icon = {
                                        BadgedBox(badge = {
                                            if (tab == BottomTab.DEVICES && devices.isNotEmpty()) {
                                                Badge(containerColor = sem.info, contentColor = Color.White) {
                                                    Text("${devices.size}", fontWeight = FontWeight.Bold, fontSize = 9.sp)
                                                }
                                            } else if (tab == BottomTab.CHAT && unreadCommunityCount > 0) {
                                                Badge(
                                                    containerColor = sem.danger,
                                                    contentColor = Color.White,
                                                    modifier = Modifier.height(15.dp)
                                                ) {
                                                    Text(
                                                        text = if (unreadCommunityCount > 99) "99+" else "$unreadCommunityCount",
                                                        fontSize = 8.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }) {
                                            Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(21.dp))
                                        }
                                    },
                                    label = {
                                        Text(
                                            tab.label,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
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
                            color = sem.warningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.HourglassTop,
                                            contentDescription = null,
                                            tint = sem.warning,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            "نسخة تجريبية: متبقي ${licenseStatus.remainingDays} يوم (${licenseStatus.remainingHours} ساعة)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = sem.onWarningContainer,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = { selectedTab = BottomTab.SETTINGS },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier.height(24.dp)
                                    ) {
                                        Text(
                                            "تفعيل الآن",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = sem.warning,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                HorizontalDivider(color = sem.warningBorder.copy(alpha = 0.6f), thickness = 1.dp)
                            }
                        }
                    }

                    if (selectedTab == BottomTab.MAP) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            MapScreen(
                                devices = devices, focusedDevice = focusedDevice, isAdmin = isAdmin,
                                isMikroTikConfigured = isMikroTikConfigured,
                                onSelectDevice = { focusedDeviceId = it.id },
                                onUpdateDeviceLocation = { deviceId, lat, lng ->
                                    updateDevices(devices.map { if (it.id == deviceId) it.copy(latitude = lat, longitude = lng) else it })
                                },
                                onNavigateSettings = { selectedTab = BottomTab.SETTINGS }
                            )
                        }
                    } else {
                        Crossfade(
                            targetState = selectedTab,
                            animationSpec = tween(durationMillis = 180),
                            label = "tab_transition",
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) { currentTab ->
                            when (currentTab) {
                                BottomTab.HOME -> DashboardScreen(
                                    devices = devices, username = currentDisplayName, subnetStatusText = subnetStatusText,
                                    isScanning = isScanning, isSyncingMikroTik = isSyncingMikroTik,
                                    isMikroTikConfigured = isMikroTikConfigured, isNetworkOnline = isNetworkOnline,
                                    networkSettings = networkSettings,
                                    onScanRealNetwork = {
                                        scope.launch {
                                            isScanning = true
                                            val info = LanScanner.detectLocalSubnet(context)
                                            val detected = LanScanner.scanRealLocalSubnet(context)
                                            if (info != null) {
                                                // حفظ بصمة الشبكة الحالية
                                                LocalStorage.saveNetworkFingerprint(context, "${info.subnetPrefix}_${info.gatewayIp ?: ""}")
                                                if (isAdmin && info.gatewayIp != null) {
                                                    updateSettings(networkSettings.copy(gatewayIp = info.gatewayIp, dnsPrimary = info.dnsIp ?: networkSettings.dnsPrimary))
                                                }
                                                val existingIps = devices.map { it.ipAddress }.toSet()
                                                val newOnes = detected.filter { it.ipAddress !in existingIps }
                                                val refreshed = devices.map { existing ->
                                                    val hit = detected.find { it.ipAddress == existing.ipAddress }
                                                    if (hit != null) existing.copy(status = DeviceStatus.ONLINE) else existing.copy(status = DeviceStatus.ABNORMAL)
                                                }
                                                updateDevices(newOnes + refreshed)
                                                subnetStatusText = "الشبكة ${info.subnetPrefix}.0/24 · تم رصد ${detected.size} أجهزة نشطة"
                                            } else { subnetStatusText = "يرجى الاتصال بشبكة Wi-Fi حقيقية للمسح" }
                                            isScanning = false
                                        }
                                    },
                                    onSyncMikroTik = { syncMikroTik() },
                                    onNavigateDevices = { _ -> selectedTab = BottomTab.DEVICES },
                                    onNavigateMap = { devId -> if (devId.isNotBlank()) focusedDeviceId = devId; selectedTab = BottomTab.MAP },
                                    onNavigateSettings = { selectedTab = BottomTab.SETTINGS }
                                )

                                BottomTab.DEVICES -> DevicesScreen(
                                    devices = devices, userRole = activeSession.role, isMikroTikConfigured = isMikroTikConfigured,
                                    isSyncing = isSyncingMikroTik || isScanning,
                                    onLocateDevice = { devId -> focusedDeviceId = devId; selectedTab = BottomTab.MAP },
                                    onAddOrRequestDevice = { newDevice ->
                                        if (isAdmin) updateDevices(listOf(newDevice) + devices)
                                        else updateRequests(listOf(ApprovalRequest(id = System.currentTimeMillis().toString(), summary = "طلب إضافة جهاز: ${newDevice.name} (${newDevice.ipAddress})", requestedBy = currentDisplayName, newDevice = newDevice)) + approvalRequests)
                                    },
                                    onEditOrRequestDevice = { updated ->
                                        if (isAdmin) updateDevices(devices.map { if (it.id == updated.id) updated else it })
                                        else updateRequests(listOf(ApprovalRequest(id = System.currentTimeMillis().toString(), summary = "طلب تعديل جهاز: ${updated.name} -> ${updated.ipAddress}", requestedBy = currentDisplayName, targetDeviceId = updated.id, updatedIp = updated.ipAddress)) + approvalRequests)
                                    },
                                    onDeleteDevice = { deviceId ->
                                        if (isAdmin) {
                                            val remaining = devices.filterNot { it.id == deviceId }
                                            updateDevices(remaining)
                                            if (focusedDeviceId == deviceId) focusedDeviceId = remaining.firstOrNull()?.id ?: ""
                                        }
                                    },
                                    onToggleInterface = { iface, enable -> toggleInterface(iface, enable) },
                                    onSyncMikroTik = {
                                        if (isMikroTikConfigured) syncMikroTik()
                                        else scope.launch {
                                            isScanning = true
                                            val info = LanScanner.detectLocalSubnet(context)
                                            val detected = LanScanner.scanRealLocalSubnet(context)
                                            if (info != null) {
                                                LocalStorage.saveNetworkFingerprint(context, "${info.subnetPrefix}_${info.gatewayIp ?: ""}")
                                                val existingIps = devices.map { it.ipAddress }.toSet()
                                                val newOnes = detected.filter { it.ipAddress !in existingIps }
                                                val refreshed = devices.map { existing ->
                                                    val hit = detected.find { it.ipAddress == existing.ipAddress }
                                                    if (hit != null) existing.copy(status = DeviceStatus.ONLINE) else existing.copy(status = DeviceStatus.ABNORMAL)
                                                }
                                                updateDevices(newOnes + refreshed)
                                            }
                                            isScanning = false
                                        }
                                    },
                                    onNavigateSettings = { selectedTab = BottomTab.SETTINGS },
                                    onClearDevices = {
                                        updateDevices(emptyList())
                                        focusedDeviceId = ""
                                    }
                                )

                                BottomTab.MAP -> Unit

                                BottomTab.AI -> AiAssistantScreen(
                                    devices = devices, networkSettings = networkSettings,
                                    isMikroTikConfigured = isMikroTikConfigured, username = currentDisplayName
                                )

                                BottomTab.CHAT -> ChatScreen(
                                    session = activeSession,
                                    initialDisplayName = currentDisplayName,
                                    onMarkCommunityRead = {
                                        unreadCommunityCount = 0
                                        LocalStorage.setUnreadCommunityCount(context, 0)
                                    }
                                )

                                BottomTab.PROFILE -> ProfileScreen(
                                    session = activeSession,
                                    devices = devices,
                                    initialDisplayName = currentDisplayName,
                                    onDisplayNameChanged = { newName ->
                                        currentDisplayName = newName
                                        LocalStorage.saveDisplayName(context, activeSession.username, newName)
                                    },
                                    onLogout = performLogout
                                )

                                BottomTab.SETTINGS -> SettingsScreen(
                                    session = activeSession, networkSettings = networkSettings, approvalRequests = approvalRequests,
                                    isDarkTheme = isDarkTheme, onToggleDarkTheme = onToggleDarkTheme,
                                    alertsEnabled = alertsEnabled,
                                    onToggleAlerts = { enabled -> alertsEnabled = enabled; LocalStorage.setAlertsEnabled(context, enabled) },
                                    onUpdateOrRequestNetworkSettings = { updated ->
                                        if (isAdmin) updateSettings(updated)
                                        else updateRequests(listOf(ApprovalRequest(id = System.currentTimeMillis().toString(), summary = "طلب تعديل إعدادات الشبكة (${updated.gatewayIp})", requestedBy = currentDisplayName, updatedSettings = updated)) + approvalRequests)
                                    },
                                    onApproveRequest = { reqId ->
                                        val req = approvalRequests.find { it.id == reqId }
                                        if (req != null && req.status == RequestStatus.PENDING && isAdmin) {
                                            req.newDevice?.let { updateDevices(listOf(it) + devices) }
                                            if (req.targetDeviceId != null && req.updatedIp != null) {
                                                updateDevices(devices.map { if (it.id == req.targetDeviceId) it.copy(ipAddress = req.updatedIp) else it })
                                            }
                                            req.updatedSettings?.let { updateSettings(it) }
                                            updateRequests(approvalRequests.map { if (it.id == reqId) it.copy(status = RequestStatus.APPROVED) else it })
                                        }
                                    },
                                    onRejectRequest = { reqId ->
                                        if (isAdmin) updateRequests(approvalRequests.map { if (it.id == reqId) it.copy(status = RequestStatus.REJECTED) else it })
                                    },
                                    onDevicesUpdated = { newDevices -> updateDevices(newDevices) },
                                    onLogout = performLogout,
                                    licenseStatus = licenseStatus,
                                    onRefreshLicense = { licenseStatus = LicenseManager.checkLicenseStatus(context) },
                                    displayName = currentDisplayName
                                )
                            }
                        }
                    }
                }
            }
        }
    }
} 
