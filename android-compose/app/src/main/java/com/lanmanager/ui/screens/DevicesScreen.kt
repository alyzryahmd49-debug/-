package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lanmanager.model.*
import com.lanmanager.network.LanScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

// ==========================================
// دوال مساعدة (تم نقلها إلى أعلى الملف)
// ==========================================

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
    DeviceCategory.ENDPOINT -> Color(0xFF4B5563)
}

// ==========================================
// الشاشة الرئيسية
// ==========================================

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
    onNavigateSettings: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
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
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(visible = feedbackMessage != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = feedbackMessage ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    IconButton(onClick = { feedbackMessage = null }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        if (!isMikroTikConfigured && devices.isEmpty()) {
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(15.dp))
                    Text(
                        text = "تكوين إعدادات راوتر MikroTik لجلب الأجهزة الحقيقية",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF92400E),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onNavigateSettings,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("الإعدادات", color = Color(0xFFD97706), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "أجهزة الشبكة (${filteredDevices.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isAdmin) "صلاحيات كاملة للتحكم والتعديل" else "وضع الفني (يتطلب موافقة المدير)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = {
                        feedbackMessage = "جارٍ فحص وتحديث قائمة الأجهزة بالشبكة..."
                        onSyncMikroTik()
                    },
                    enabled = !isSyncing,
                    modifier = Modifier.size(38.dp)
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
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isAdmin) "إضافة" else "طلب إضافة", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("بحث بالاسم، IP، أو MAC...", style = MaterialTheme.typography.bodySmall) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "مسح", modifier = Modifier.size(14.dp))
                    }
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedCategory == null && selectedStatus == null,
                onClick = {
                    selectedCategory = null
                    selectedStatus = null
                },
                label = { Text("الكل", style = MaterialTheme.typography.labelSmall) }
            )
            FilterChip(
                selected = selectedStatus == DeviceStatus.ONLINE,
                onClick = { selectedStatus = if (selectedStatus == DeviceStatus.ONLINE) null else DeviceStatus.ONLINE },
                label = { Text("متصلة (${devices.count { it.status == DeviceStatus.ONLINE }})", style = MaterialTheme.typography.labelSmall) },
                leadingIcon = {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF10B981)))
                }
            )
            FilterChip(
                selected = selectedStatus == DeviceStatus.ABNORMAL,
                onClick = { selectedStatus = if (selectedStatus == DeviceStatus.ABNORMAL) null else DeviceStatus.ABNORMAL },
                label = { Text("غير مستقرة (${devices.count { it.status == DeviceStatus.ABNORMAL }})", style = MaterialTheme.typography.labelSmall) },
                leadingIcon = {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFEF4444)))
                }
            )
            DeviceCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                    label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) }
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DevicesOther,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    Text(
                        text = if (devices.isEmpty()) "لم يتم العثور على أجهزة بعد" else "لا توجد نتائج مطابقة للبحث",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (devices.isEmpty() && isMikroTikConfigured) {
                        Button(onClick = onSyncMikroTik, shape = RoundedCornerShape(12.dp)) {
                            Text("مزامنة وجلب الأجهزة من الراوتر")
                        }
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                            feedbackMessage = "تم ${if (enable) "تشغيل" else "إيقاف"} الواجهة $iface بنجاح"
                                        } else {
                                            feedbackMessage = "تعذر تنفيذ الأمر: ${res.exceptionOrNull()?.message}"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = listState.canScrollBackward,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "أعلى القائمة",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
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
                feedbackMessage = if (isAdmin) "تم تحديث الجهاز بنجاح" else "تم إرسال طلب التعديل إلى مدير النظام"
            }
        )
    }

    deletingDevice?.let { dev ->
        AlertDialog(
            onDismissRequest = { deletingDevice = null },
            title = { Text("تأكيد حذف الجهاز") },
            text = { Text("هل أنت متأكد من حذف الجهاز '${dev.name}' (${dev.ipAddress}) نهائياً؟") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDevice(dev.id)
                        deletingDevice = null
                        feedbackMessage = "تم حذف الجهاز بنجاح"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDevice = null }) {
                    Text("إلغاء")
                }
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
    val isOnline = device.status == DeviceStatus.ONLINE
    val statusColor = if (isOnline) Color(0xFF10B981) else Color(0xFFEF4444)
    val isMikroTikIface = device.interfaceName != null || device.role.contains("واجهة", ignoreCase = true)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = getCategoryColor(device.category).copy(alpha = 0.12f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = getCategoryIcon(device.category),
                            contentDescription = null,
                            tint = getCategoryColor(device.category),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = device.name,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = device.vendor,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = "${device.role} · ${device.location}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = if (isOnline) "متصل" else "غير متصل",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "IP: ${device.ipAddress}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "MAC: ${device.macAddress}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (pingResult != null) {
                    val (alive, latency) = pingResult
                    Text(
                        text = if (alive) "${latency ?: 1} ms" else "انقطاع",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (alive) Color(0xFF10B981) else Color(0xFFEF4444)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilledTonalButton(
                        onClick = onPing,
                        enabled = !isPinging,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        if (isPinging) {
                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
                        } else {
                            Icon(Icons.Default.NetworkPing, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ping", style = MaterialTheme.typography.labelSmall)
                    }

                    OutlinedButton(
                        onClick = onLocate,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("الخريطة", style = MaterialTheme.typography.labelSmall)
                    }
                }

                if (isAdmin && isMikroTikIface) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isOnline) "إيقاف" else "تشغيل",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Switch(
                            checked = isOnline,
                            onCheckedChange = { onToggleInterface(it) },
                            modifier = Modifier.height(28.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onDetailsClick, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Info, contentDescription = "تفاصيل وفحص المنافذ", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "تعديل", modifier = Modifier.size(18.dp))
                    }
                    if (isAdmin) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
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
    var isScanningPorts by remember { mutableStateOf(false) }
    var openPorts by remember { mutableStateOf<List<Int>?>(null) }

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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(getCategoryIcon(device.category), contentDescription = null, tint = getCategoryColor(device.category))
                Text(device.name, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("نوع الجهاز: ${device.category.label}", style = MaterialTheme.typography.bodyMedium)
                Text("الدور: ${device.role}", style = MaterialTheme.typography.bodyMedium)
                Text("الشركة المصنعة: ${device.vendor}", style = MaterialTheme.typography.bodyMedium)
                Text("عنوان IP: ${device.ipAddress}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Text("عنوان MAC: ${device.macAddress}", fontFamily = FontFamily.Monospace)
                Text("الموقع: ${device.location}", style = MaterialTheme.typography.bodyMedium)
                Text("الإحداثيات: ${device.latitude}, ${device.longitude}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("فحص المنافذ النشطة (Port Scan):", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { checkCommonPorts() }, enabled = !isScanningPorts) {
                        Text(if (isScanningPorts) "جارٍ الفحص..." else "فحص المنافذ")
                    }
                }

                openPorts?.let { ports ->
                    if (ports.isEmpty()) {
                        Text("لا توجد منافذ قياسية مفتوحة (مغلقة أو مفلترة)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFDC2626))
                    } else {
                        Text("المنافذ المفتوحة: ${ports.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF059669), fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onLocateOnMap) {
                Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("عرض على الخريطة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق")
            }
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
        title = { Text(title, fontWeight = FontWeight.Bold) },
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
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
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
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("عنوان IP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = mac,
                    onValueChange = { mac = it },
                    label = { Text("عنوان MAC") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("الموقع الجغرافي / الغرفة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latStr,
                        onValueChange = { latStr = it },
                        label = { Text("خط العرض (Lat)") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lngStr,
                        onValueChange = { lngStr = it },
                        label = { Text("خط الطول (Lng)") },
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
                enabled = name.isNotBlank() && ip.isNotBlank()
            ) {
                Text(if (isAdmin) "حفظ" else "إرسال الطلب")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
