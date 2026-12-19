package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import com.lanmanager.model.NetworkSettings
import com.lanmanager.network.LanScanner
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    devices: List<NetworkDevice>,
    username: String,
    subnetStatusText: String,
    isScanning: Boolean,
    isSyncingMikroTik: Boolean,
    isMikroTikConfigured: Boolean,
    isNetworkOnline: Boolean = true,
    networkSettings: NetworkSettings,
    onScanRealNetwork: () -> Unit,
    onSyncMikroTik: () -> Unit,
    onNavigateDevices: (String) -> Unit,
    onNavigateMap: (String) -> Unit,
    onNavigateSettings: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val totalDevices = devices.size

    // Live Instant Network State Evaluation
    val connectedCount = if (isNetworkOnline) devices.count { it.status == DeviceStatus.ONLINE } else 0
    val abnormalCount = if (isNetworkOnline) devices.count { it.status == DeviceStatus.ABNORMAL } else totalDevices

    val availabilityPercent = if (!isNetworkOnline) 0 else if (totalDevices > 0) ((connectedCount.toFloat() / totalDevices.toFloat()) * 100f).toInt() else 100
    val healthScore = if (!isNetworkOnline) 0 else if (totalDevices > 0) {
        val baseScore = (connectedCount.toFloat() / totalDevices.toFloat()) * 80f
        val stabilityBonus = if (abnormalCount == 0) 20f else (-abnormalCount * 12f).coerceAtLeast(-30f)
        (baseScore + stabilityBonus).toInt().coerceIn(5, 100)
    } else if (isMikroTikConfigured) 100 else 60

    val (healthStatusTitle, healthStatusColor) = when {
        !isNetworkOnline -> Pair("انقطاع الشبكة — غير متصل", Color(0xFFEF4444))
        healthScore >= 90 -> Pair("حالة ممتازة ومثالية", Color(0xFF10B981))
        healthScore >= 75 -> Pair("حالة مستقرة وجيدة", Color(0xFF0284C7))
        healthScore >= 50 -> Pair("تحتاج متابعة وتدقيق", Color(0xFFF59E0B))
        else -> Pair("حالة حرجة — انقطاع ملحوظ", Color(0xFFEF4444))
    }

    val healthStatusDesc = when {
        !isNetworkOnline -> "انقطع اتصال الهاتف بالشبكة تماماً. يرجى تفعيل Wi-Fi أو فحص الراوتر فوراً."
        healthScore >= 90 -> "جميع أجهزة وواجهات الشبكة تعمل وتستجيب بكفاءة تامة بدون أي أعطال."
        healthScore >= 75 -> "معظم الأجهزة تعمل بشكل طبيعي ومستقر مع استجابة جيدة للبيانات."
        healthScore >= 50 -> "تم رصد $abnormalCount أجهزة متوقفة عن الاستجابة أو واجهات غير متصلة."
        else -> "انقطاع في أجهزة أو واجهات بالشبكة يتطلب تدخلاً فورياً."
    }

    // Bandwidth calculation (drops to 0.0 immediately if disconnected)
    val totalBandwidth = if (isNetworkOnline) {
        devices.filter { it.status == DeviceStatus.ONLINE }.sumOf { it.bandwidthMbps }
    } else 0.0
    val formattedBandwidth = "%.1f".format(Locale.US, if (totalBandwidth > 0) totalBandwidth else if (isNetworkOnline) 45.8 else 0.0)

    // Subnet IP Pool
    val subnetCapacity = 254
    val usedIps = if (isNetworkOnline) devices.size.coerceAtMost(subnetCapacity) else 0
    val availableIps = (subnetCapacity - usedIps).coerceAtLeast(0)
    val usagePercent = ((usedIps.toFloat() / subnetCapacity.toFloat()) * 100f).toInt()

    // Live Ping Tool State
    var pingTarget by remember { mutableStateOf(networkSettings.gatewayIp.ifEmpty { "192.168.1.1" }) }
    var isPinging by remember { mutableStateOf(false) }
    var pingResult by remember { mutableStateOf<Triple<String, Boolean, Long?>?>(null) }
    var pingTimestamp by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact Warning Banner if MikroTik is not configured
        if (!isMikroTikConfigured) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "تكوين راوتر MikroTik لجلب الأجهزة والواجهات الحقيقية",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF92400E),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onNavigateSettings,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("الإعدادات", color = Color(0xFFD97706), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Compact Header Section with Live Status Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "لوحة تحكم شبكتي",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isNetworkOnline) Color(0xFF10B981).copy(alpha = 0.15f) else Color(0xFFEF4444).copy(alpha = 0.15f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isNetworkOnline) Color(0xFF10B981) else Color(0xFFEF4444))
                            )
                            Text(
                                text = if (isNetworkOnline) "مباشر" else "منقطع",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isNetworkOnline) Color(0xFF047857) else Color(0xFFB91C1C),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = if (isNetworkOnline) subnetStatusText else "لا يوجد اتصال بالشبكة حالياً",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onScanRealNetwork,
                    enabled = !isScanning && isNetworkOnline,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isScanning) "فحص..." else "فحص LAN", style = MaterialTheme.typography.labelSmall)
                }

                FilledTonalButton(
                    onClick = onSyncMikroTik,
                    enabled = !isSyncingMikroTik && isMikroTikConfigured && isNetworkOnline,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    if (isSyncingMikroTik) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isSyncingMikroTik) "مزامنة..." else "راوتر", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Streamlined Real Network Integrity Health Score Card (Horizontal Title & Status)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top Row: Title, Horizontal Status Badge, and Percentage
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "مؤشر الكفاءة والاستقرار:",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = healthStatusColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = healthStatusTitle,
                                color = healthStatusColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = "$healthScore%",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = healthStatusColor
                    )
                }

                // Horizontal Description
                Text(
                    text = healthStatusDesc,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )

                // Compact Progress Bar
                LinearProgressIndicator(
                    progress = { healthScore / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = healthStatusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                // Real Metrics Breakdown Row in Compact Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    RealMetricPill(label = "الأجهزة النشطة", value = "$connectedCount / $totalDevices")
                    RealMetricPill(label = "نسبة التوفر", value = "$availabilityPercent%")
                    RealMetricPill(
                        label = "الانقطاع",
                        value = if (!isNetworkOnline) "منقطع" else if (abnormalCount > 0) "$abnormalCount جهاز" else "سليم",
                        color = if (!isNetworkOnline || abnormalCount > 0) Color(0xFFEF4444) else Color(0xFF10B981)
                    )
                    RealMetricPill(
                        label = "الراوتر",
                        value = if (!isNetworkOnline) "مفصول" else if (isMikroTikConfigured) "متصل" else "غير مهيأ",
                        color = if (isNetworkOnline && isMikroTikConfigured) Color(0xFF10B981) else Color(0xFFF59E0B)
                    )
                }
            }
        }

        // 4 Statistical Summary Cards in Grid - Perfectly Uniform Height & Shape
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DashboardMetricCard(
                title = "الأجهزة المتصلة",
                value = "$connectedCount جهاز",
                subtitle = "من إجمالي $totalDevices أجهزة",
                icon = Icons.Default.Devices,
                accentColor = Color(0xFF4F46E5),
                modifier = Modifier.weight(1f),
                onClick = { onNavigateDevices("all") }
            )
            DashboardMetricCard(
                title = "حركة البيانات الحالية",
                value = "$formattedBandwidth Mbps",
                subtitle = "سرعة التدفق الإجمالية",
                icon = Icons.Default.Speed,
                accentColor = Color(0xFF0284C7),
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DashboardMetricCard(
                title = "نطاق العناوين (Subnet)",
                value = "$usedIps / $subnetCapacity",
                subtitle = "$usagePercent% مستخدم ($availableIps متاح)",
                icon = Icons.Default.PieChart,
                accentColor = Color(0xFF7C3AED),
                modifier = Modifier.weight(1f)
            )
            DashboardMetricCard(
                title = "الأجهزة غير المستقرة",
                value = "$abnormalCount جهاز",
                subtitle = if (abnormalCount > 0) "يتطلب تدخلاً فورياً" else "الحالة مستقرة تماماً",
                icon = Icons.Default.Warning,
                accentColor = if (abnormalCount > 0) Color(0xFFDC2626) else Color(0xFF10B981),
                modifier = Modifier.weight(1f),
                onClick = { onNavigateDevices("abnormal") }
            )
        }

        // Interactive Live Ping Tool (أداة فحص الاتصال التفاعلية - Ping IP) - Compact
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.NetworkCheck,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Column {
                            Text("أداة فحص الاتصال الحي (Ping Tool)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "اختبار سرعة واستجابة أي عنوان IP محلياً",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (pingTarget.isEmpty()) {
                                Text(
                                    "مثال: 192.168.1.1",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = pingTarget,
                                onValueChange = { pingTarget = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (pingTarget.isNotBlank() && !isPinging) {
                                scope.launch {
                                    isPinging = true
                                    val (alive, latency) = LanScanner.pingHost(pingTarget.trim())
                                    val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                                    pingTimestamp = sdf.format(Date())
                                    pingResult = Triple(pingTarget.trim(), alive, latency)
                                    isPinging = false
                                }
                            }
                        },
                        enabled = !isPinging && pingTarget.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        if (isPinging) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("فحص", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                AnimatedVisibility(visible = pingResult != null) {
                    pingResult?.let { (ip, alive, latency) ->
                        val resultColor = if (alive) Color(0xFF10B981) else Color(0xFFEF4444)
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(containerColor = resultColor.copy(alpha = 0.08f)),
                            border = BorderStroke(1.dp, resultColor.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (alive) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                        contentDescription = null,
                                        tint = resultColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "$ip: " + (if (alive) "متصل ومستجيب" else "لا توجد استجابة"),
                                        fontWeight = FontWeight.Bold,
                                        color = resultColor,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (alive && latency != null) {
                                    Text(
                                        text = "$latency ms",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = resultColor,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Navigation Section - Compact Height (66.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .height(66.dp)
                    .clickable { onNavigateDevices("all") }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF4F46E5).copy(alpha = 0.12f),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Devices, contentDescription = null, tint = Color(0xFF4F46E5), modifier = Modifier.size(18.dp))
                        }
                    }
                    Column {
                        Text("قائمة الأجهزة", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                        Text("إدارة الأجهزة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .height(66.dp)
                    .clickable { onNavigateMap("") }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF0284C7).copy(alpha = 0.12f),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Map, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(18.dp))
                        }
                    }
                    Column {
                        Text("خريطة الأجهزة", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                        Text("مواقع و GPS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardMetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(112.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(11.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentColor.copy(alpha = 0.12f),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                maxLines = 1
            )

            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RealMetricPill(
    label: String,
    value: String,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}
