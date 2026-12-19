package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lanmanager.data.LocalStorage
import com.lanmanager.model.*
import com.lanmanager.network.LanScanner
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.CompactInputBox
import com.lanmanager.ui.components.CompactWarningBanner
import com.lanmanager.ui.components.DetailInfoRow
import com.lanmanager.ui.components.FeedbackBanner
import com.lanmanager.ui.components.LiveConnectionBadge
import com.lanmanager.ui.components.TintedIconTile
import com.lanmanager.ui.theme.BrandTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

private fun getCategoryIcon(cat: DeviceCategory): ImageVector = when (cat) {
    DeviceCategory.ROUTER -> Icons.Default.Router
    DeviceCategory.AP -> Icons.Default.CellTower
    DeviceCategory.SWITCH -> Icons.Default.Hub
    DeviceCategory.SERVER -> Icons.Default.Dns
    DeviceCategory.ENDPOINT -> Icons.Default.Computer
}

private fun getCategoryColor(cat: DeviceCategory): Color = when (cat) {
    DeviceCategory.ROUTER -> Color(0xFF4F46E5)
    DeviceCategory.AP -> Color(0xFF7C3AED)
    DeviceCategory.SWITCH -> Color(0xFF0D9488)
    DeviceCategory.SERVER -> Color(0xFFEA580C)
    DeviceCategory.ENDPOINT -> Color(0xFF475569)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    devices: List<NetworkDevice>,
    userRole: UserRole,
    isMikroTikConfigured: Boolean,
    isSyncing: Boolean = false,
    onLocateDevice: (String) -> Unit,
    onAddOrRequestDevice: (NetworkDevice) -> Unit,
    onEditOrRequestDevice: (NetworkDevice) -> Unit,
    onDeleteDevice: (String) -> Unit,
    onToggleInterface: (suspend (String, Boolean) -> Result<Unit>)? = null,
    onSyncMikroTik: () -> Unit = {},
    onNavigateSettings: () -> Unit = {},
    onClearDevices: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sem = BrandTheme.colors
    val isAdmin = userRole == UserRole.ADMIN

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<DeviceCategory?>(null) }
    var selectedStatus by remember { mutableStateOf<DeviceStatus?>(null) }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingDevice by remember { mutableStateOf<NetworkDevice?>(null) }
    var deletingDevice by remember { mutableStateOf<NetworkDevice?>(null) }
    var inspectingDevice by remember { mutableStateOf<NetworkDevice?>(null) }

    var pingStates by remember { mutableStateOf<Map<String, Pair<Boolean, Long?>>>(emptyMap()) }
    var pingingDeviceId by remember { mutableStateOf<String?>(null) }

    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackTone by remember { mutableStateOf("info") }

    // فحص الشبكة تلقائياً عند فتح الشاشة (لمقارنة بصمة الشبكة)
    LaunchedEffect(Unit) {
        val savedFingerprint = LocalStorage.getNetworkFingerprint(context)
        val info = LanScanner.detectLocalSubnet(context)
        if (info != null) {
            val currentFingerprint = "${info.subnetPrefix}_${info.gatewayIp ?: ""}"
            if (savedFingerprint.isNotBlank() && savedFingerprint != currentFingerprint) {
                LocalStorage.saveNetworkFingerprint(context, currentFingerprint)
                onClearDevices()
                feedbackTone = "info"
                feedbackMessage = "تم اكتشاف شبكة جديدة: ${info.subnetPrefix}.0/24 · جارٍ الفحص..."
                onSyncMikroTik()
            } else if (savedFingerprint.isBlank()) {
                LocalStorage.saveNetworkFingerprint(context, currentFingerprint)
            }
        }
    }

    val filteredDevices = devices.filter { device ->
        val matchesQuery = searchQuery.isBlank() ||
                device.name.contains(searchQuery, ignoreCase = true) ||
                device.ipAddress.contains(searchQuery, ignoreCase = true) ||
                device.macAddress.contains(searchQuery, ignoreCase = true) ||
                device.vendor.contains(searchQuery, ignoreCase = true)

        val matchesCategory = selectedCategory == null || device.category == selectedCategory
        val matchesStatus = selectedStatus == null || device.status == selectedStatus

        matchesQuery && matchesCategory && matchesStatus
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AnimatedVisibility(visible = feedbackMessage != null) {
            feedbackMessage?.let { msg ->
                FeedbackBanner(
                    message = msg,
                    tone = feedbackTone,
                    onDismiss = { feedbackMessage = null }
                )
            }
        }

        if (!isMikroTikConfigured && devices.isEmpty()) {
            CompactWarningBanner(
                message = "تكوين إعدادات راوتر MikroTik لجلب الأجهزة الحقيقية",
                actionLabel = "الإعدادات",
                onAction = onNavigateSettings
            )
        }

        // Clean Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "أجهزة الشبكة (${filteredDevices.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isAdmin) "صلاحيات كاملة للتحكم وإدارة الواجهات" else "وضع الفني · التعديلات تتطلب موافقة المسؤول",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = {
                        feedbackTone = "info"
                        feedbackMessage = "جارٍ فحص وتحديث قائمة الأجهزة بالشبكة..."
                        onSyncMikroTik()
                    },
                    enabled = !isSyncing,
                    modifier = Modifier.size(40.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "مزامنة وتحديث الأجهزة",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        if (isAdmin) "إضافة" else "طلب إضافة",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Non-clipping Search Bar
        CompactInputBox(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "بحث بالاسم، عنوان IP، MAC، أو الشركة...",
            leadingIcon = Icons.Default.Search,
            height = 44.dp,
            modifier = Modifier.fillMaxWidth(),
            trailing = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "مسح", modifier = Modifier.size(16.dp))
                    }
                }
            } else null
        )

        // Filter Chips Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedCategory == null && selectedStatus == null,
                onClick = { selectedCategory = null; selectedStatus = null },
                label = { Text("الكل (${devices.size})", style = MaterialTheme.typography.labelSmall) },
                shape = RoundedCornerShape(10.dp)
            )
            FilterChip(
                selected = selectedStatus == DeviceStatus.ONLINE,
                onClick = {
                    selectedStatus = if (selectedStatus == DeviceStatus.ONLINE) null else DeviceStatus.ONLINE
                },
                label = {
                    Text(
                        "متصلة (${devices.count { it.status == DeviceStatus.ONLINE }})",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(sem.success)
                    )
                },
                shape = RoundedCornerShape(10.dp)
            )
            FilterChip(
                selected = selectedStatus == DeviceStatus.ABNORMAL,
                onClick = {
                    selectedStatus = if (selectedStatus == DeviceStatus.ABNORMAL) null else DeviceStatus.ABNORMAL
                },
                label = {
                    Text(
                        "غير مستقرة (${devices.count { it.status == DeviceStatus.ABNORMAL }})",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(sem.danger)
                    )
                },
                shape = RoundedCornerShape(10.dp)
            )
            DeviceCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                    label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }

        if (filteredDevices.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Default.DevicesOther,
                        tint = MaterialTheme.colorScheme.primary,
                        size = 64.dp,
                        iconSize = 30.dp,
                        cornerRadius = 18.dp
                    )
                    Text(
                        text = if (devices.isEmpty()) "لم يتم العثور على أجهزة بعد" else "لا توجد نتائج مطابقة للبحث",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (devices.isEmpty()) "قم بمزامنة الراوتر أو فحص الشبكة المحلية لاكتشاف الأجهزة المتصلة." else "جرّب تعديل كلمات البحث أو إزالة الفلاتر.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (devices.isEmpty() && isMikroTikConfigured) {
                        Button(
                            onClick = onSyncMikroTik,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("مزامنة وجلب الأجهزة من الراوتر")
                        }
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredDevices, key = { it.id }) { device ->
                    DeviceCard(
                        device = device,
                        isAdmin = isAdmin,
                        pingResult = pingStates[device.id],
                        isPinging = pingingDeviceId == device.id,
                        onPing = {
                            scope.launch {
                                pingingDeviceId = device.id
                                val (alive, latency) = LanScanner.pingHost(device.ipAddress)
                                pingStates = pingStates + (device.id to Pair(alive, latency))
                                pingingDeviceId = null
                            }
                        },
                        onLocate = { onLocateDevice(device.id) },
                        onEdit = { editingDevice = device },
                        onDelete = { deletingDevice = device },
                        onCardClick = { onLocateDevice(device.id) },
                        onDetailsClick = { inspectingDevice = device },
                        onToggleInterface = { enable ->
                            val iface = device.interfaceName ?: device.name
                            if (onToggleInterface != null) {
                                scope.launch {
                                    val res = onToggleInterface(iface, enable)
                                    if (res.isSuccess) {
                                        feedbackTone = "success"
                                        feedbackMessage = "تم ${if (enable) "تشغيل" else "إيقاف"} الواجهة $iface بنجاح"
                                    } else {
                                        feedbackTone = "error"
                                        feedbackMessage = "تعذر تنفيذ الأمر: ${res.exceptionOrNull()?.message}"
                                    }
                                }
                            }
                        }
                    )
                }
                item { Spacer(modifier = Modifier.height(4.dp)) }
            }
        }
    }

    inspectingDevice?.let { dev ->
        DeviceDetailsDialog(
            device = dev,
            onDismiss = { inspectingDevice = null },
            onLocateOnMap = {
                inspectingDevice = null
                onLocateDevice(dev.id)
            }
        )
    }
    if (showAddDialog) {
        DeviceFormDialog(
            title = if (isAdmin) "إضافة جهاز شبكة جديد" else "طلب إضافة جهاز جديد",
            initialDevice = null,
            isAdmin = isAdmin,
            onDismiss = { showAddDialog = false },
            onSave = { newDev ->
                onAddOrRequestDevice(newDev)
                showAddDialog = false
                feedbackTone = "success"
                feedbackMessage = if (isAdmin) "تمت إضافة الجهاز بنجاح" else "تم إرسال طلب الإضافة إلى مدير النظام"
            }
        )
    }
    editingDevice?.let { dev ->
        DeviceFormDialog(
            title = if (isAdmin) "تعديل بيانات الجهاز" else "طلب تعديل الجهاز",
            initialDevice = dev,
            isAdmin = isAdmin,
            onDismiss = { editingDevice = null },
            onSave = { updatedDev ->
                onEditOrRequestDevice(updatedDev)
                editingDevice = null
                feedbackTone = "success"
                feedbackMessage = if (isAdmin) "تم تحديث الجهاز بنجاح" else "تم إرسال طلب التعديل إلى مدير النظام"
            }
        )
    }
    deletingDevice?.let { dev ->
        AlertDialog(
            onDismissRequest = { deletingDevice = null },
            icon = {
                Icon(
                    Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("تأكيد حذف الجهاز", fontWeight = FontWeight.Bold) },
            text = { Text("هل أنت متأكد من حذف الجهاز '${dev.name}' (${dev.ipAddress}) نهائياً؟") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDevice(dev.id)
                        deletingDevice = null
                        feedbackTone = "info"
                        feedbackMessage = "تم حذف الجهاز بنجاح"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDevice = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun DeviceCard(
    device: NetworkDevice,
    isAdmin: Boolean,
    pingResult: Pair<Boolean, Long?>?,
    isPinging: Boolean,
    onPing: () -> Unit,
    onLocate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCardClick: () -> Unit,
    onDetailsClick: () -> Unit,
    onToggleInterface: (Boolean) -> Unit
) {
    val sem = BrandTheme.colors
    val isOnline = device.status == DeviceStatus.ONLINE
    val catColor = getCategoryColor(device.category)
    val isMikroTikIface = device.interfaceName != null || device.role.contains("واجهة", ignoreCase = true)

    AppCard(
        cornerRadius = 18.dp,
        onClick = onCardClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Row: Category Icon + Title/Meta + Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TintedIconTile(
                    icon = getCategoryIcon(device.category),
                    tint = catColor,
                    size = 40.dp,
                    iconSize = 20.dp,
                    cornerRadius = 12.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.name,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${device.vendor} · ${device.role} · ${device.location}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LiveConnectionBadge(
                    isOnline = isOnline,
                    onlineLabel = "متصل",
                    offlineLabel = "غير متصل"
                )
            }

            // Network Address Strip
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "IP ${device.ipAddress}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = device.macAddress,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (pingResult != null) {
                        val (alive, latency) = pingResult
                        val pingColor = if (alive) sem.success else sem.danger
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = pingColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (alive) "${latency ?: 1} ms" else "انقطاع",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = pingColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onPing,
                        enabled = !isPinging,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        if (isPinging) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.5.dp)
                        } else {
                            Icon(Icons.Default.NetworkPing, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ping", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onLocate,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("الخريطة", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }

                if (isAdmin && isMikroTikIface) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            if (isOnline) "إيقاف" else "تشغيل",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = isOnline,
                            onCheckedChange = { onToggleInterface(it) },
                            modifier = Modifier.height(28.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onDetailsClick, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = "تفاصيل وفحص المنافذ",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "تعديل",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (isAdmin) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "حذف",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceDetailsDialog(
    device: NetworkDevice,
    onDismiss: () -> Unit,
    onLocateOnMap: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = BrandTheme.colors
    var isScanningPorts by remember { mutableStateOf(false) }
    var openPorts by remember { mutableStateOf<List<Int>?>(null) }

    fun portLabel(port: Int): String = when (port) {
        80 -> "80 · HTTP"
        443 -> "443 · HTTPS"
        8728 -> "8728 · API"
        22 -> "22 · SSH"
        53 -> "53 · DNS"
        else -> port.toString()
    }

    fun checkCommonPorts() {
        scope.launch {
            isScanningPorts = true
            val ports = listOf(80, 443, 8728, 22, 53)
            val found = withContext(Dispatchers.IO) {
                ports.filter { port ->
                    runCatching {
                        Socket().use { s ->
                            s.connect(InetSocketAddress(device.ipAddress, port), 250)
                            true
                        }
                    }.getOrDefault(false)
                }
            }
            openPorts = found
            isScanningPorts = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TintedIconTile(
                    icon = getCategoryIcon(device.category),
                    tint = getCategoryColor(device.category),
                    size = 36.dp,
                    iconSize = 19.dp
                )
                Column {
                    Text(device.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(device.category.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                DetailInfoRow("الدور الوظيفي", device.role)
                DetailInfoRow("الشركة المصنعة", device.vendor)
                DetailInfoRow("عنوان IP", device.ipAddress, monospace = true, valueColor = MaterialTheme.colorScheme.primary)
                DetailInfoRow("عنوان MAC", device.macAddress, monospace = true)
                DetailInfoRow("الموقع", device.location)
                DetailInfoRow("الإحداثيات", "${device.latitude}, ${device.longitude}", monospace = true)

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "فحص المنافذ النشطة",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                    FilledTonalButton(
                        onClick = { checkCommonPorts() },
                        enabled = !isScanningPorts,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        if (isScanningPorts) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.5.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(if (isScanningPorts) "جارٍ الفحص..." else "بدء الفحص", style = MaterialTheme.typography.labelSmall)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                openPorts?.let { ports ->
                    if (ports.isEmpty()) {
                        FeedbackBanner(
                            message = "لا توجد منافذ قياسية مفتوحة (مغلقة أو مفلترة)",
                            tone = "warning"
                        )
                    } else {
                        FeedbackBanner(
                            message = "المنافذ المفتوحة: ${ports.joinToString(" ، ") { portLabel(it) }}",
                            tone = "success"
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onLocateOnMap, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("عرض على الخريطة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceFormDialog(
    title: String,
    initialDevice: NetworkDevice?,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onSave: (NetworkDevice) -> Unit
) {
    var name by remember { mutableStateOf(initialDevice?.name ?: "") }
    var role by remember { mutableStateOf(initialDevice?.role ?: "جهاز شبكة") }
    var ip by remember { mutableStateOf(initialDevice?.ipAddress ?: "192.168.1.") }
    var mac by remember { mutableStateOf(initialDevice?.macAddress ?: "00:1A:2B:3C:4D:01") }
    var location by remember { mutableStateOf(initialDevice?.location ?: "المكتب الرئيسي") }
    var category by remember { mutableStateOf(initialDevice?.category ?: DeviceCategory.ENDPOINT) }
    var latStr by remember { mutableStateOf(initialDevice?.latitude?.toString() ?: "31.9539") }
    var lngStr by remember { mutableStateOf(initialDevice?.longitude?.toString() ?: "35.9106") }
    var categoryExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم الجهاز") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = it }
                ) {
                    OutlinedTextField(
                        value = category.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("نوع الجهاز") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        DeviceCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.label) },
                                onClick = {
                                    category = cat
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it },
                    label = { Text("الدور الوظيفي") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("عنوان IP") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = mac,
                    onValueChange = { mac = it },
                    label = { Text("عنوان MAC") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("الموقع الجغرافي / الغرفة") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = latStr,
                        onValueChange = { latStr = it },
                        label = { Text("Lat") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lngStr,
                        onValueChange = { lngStr = it },
                        label = { Text("Lng") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && ip.isNotBlank()) {
                        val parsedLat = latStr.toDoubleOrNull() ?: 31.9539
                        val parsedLng = lngStr.toDoubleOrNull() ?: 35.9106
                        val newDevice = NetworkDevice(
                            id = initialDevice?.id ?: "dev-${System.currentTimeMillis()}",
                            name = name.trim(),
                            role = role.trim(),
                            ipAddress = ip.trim(),
                            macAddress = mac.trim(),
                            location = location.trim(),
                            status = initialDevice?.status ?: DeviceStatus.ONLINE,
                            latitude = parsedLat,
                            longitude = parsedLng,
                            category = category,
                            vendor = LanScanner.getMacVendor(mac.trim()),
                            bandwidthMbps = initialDevice?.bandwidthMbps ?: 10.0,
                            interfaceName = initialDevice?.interfaceName
                        )
                        onSave(newDevice)
                    }
                },
                enabled = name.isNotBlank() && ip.isNotBlank(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (isAdmin) "حفظ" else "إرسال الطلب")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
