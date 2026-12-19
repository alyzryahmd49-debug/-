package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import com.lanmanager.model.NetworkSettings
import com.lanmanager.network.LanScanner
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.CardSectionHeader
import com.lanmanager.ui.components.CompactInputBox
import com.lanmanager.ui.components.CompactWarningBanner
import com.lanmanager.ui.components.HealthGaugeRing
import com.lanmanager.ui.components.TintedIconTile
import com.lanmanager.ui.theme.BrandTheme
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
    val sem = BrandTheme.colors
    val totalDevices = devices.size

    // Live Instant Network State Evaluation
    val connectedCount = if (isNetworkOnline) devices.count { it.status == DeviceStatus.ONLINE } else 0
    val abnormalCount = if (isNetworkOnline) devices.count { it.status == DeviceStatus.ABNORMAL } else totalDevices

    val availabilityPercent = if (!isNetworkOnline) 0
    else if (totalDevices > 0) ((connectedCount.toFloat() / totalDevices.toFloat()) * 100f).toInt()
    else 100

    val healthScore = if (!isNetworkOnline) 0 else if (totalDevices > 0) {
        val baseScore = (connectedCount.toFloat() / totalDevices.toFloat()) * 80f
        val stabilityBonus = if (abnormalCount == 0) 20f else (-abnormalCount * 12f).coerceAtLeast(-30f)
        (baseScore + stabilityBonus).toInt().coerceIn(5, 100)
    } else if (isMikroTikConfigured) 100 else 60

    val (healthStatusTitle, heroAccentColor) = when {
        !isNetworkOnline -> Pair("انقطاع الشبكة — غير متصل", Color(0xFFF87171))
        healthScore >= 90 -> Pair("حالة ممتازة ومثالية", Color(0xFF34D399))
        healthScore >= 75 -> Pair("حالة مستقرة وجيدة", Color(0xFF38BDF8))
        healthScore >= 50 -> Pair("تحتاج متابعة وتدقيق", Color(0xFFFBBF24))
        else -> Pair("حالة حرجة — انقطاع ملحوظ", Color(0xFFF87171))
    }

    val healthStatusDesc = when {
        !isNetworkOnline -> "انقطع اتصال الهاتف بالشبكة. يرجى تفعيل Wi-Fi أو فحص الراوتر."
        healthScore >= 90 -> "جميع أجهزة وواجهات الشبكة تستجيب بكفاءة دون أعطال."
        healthScore >= 75 -> "معظم الأجهزة تعمل باستقرار مع استجابة جيدة للبيانات."
        healthScore >= 50 -> "تم رصد $abnormalCount أجهزة متوقفة عن الاستجابة."
        else -> "انقطاع في أجهزة أو واجهات الشبكة يتطلب تدخلاً فورياً."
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Compact Warning Banner if MikroTik is not configured (theme-aware)
        if (!isMikroTikConfigured) {
            CompactWarningBanner(
                message = "تكوين راوتر MikroTik لجلب الأجهزة والواجهات الحقيقية",
                actionLabel = "الإعدادات",
                onAction = onNavigateSettings
            )
        }

        // HERO NETWORK COMMAND CARD
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color.Transparent,
            shadowElevation = if (sem.isDark) 0.dp else 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        listOf(sem.heroStart, sem.heroMid, sem.heroEnd)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Top Row: Greeting + live indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (username.isNotBlank()) "مرحباً، $username" else "لوحة تحكم شبكتي",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isNetworkOnline) subnetStatusText else "لا يوجد اتصال بالشبكة حالياً",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = heroAccentColor.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, heroAccentColor.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(heroAccentColor)
                            )
                            Text(
                                text = if (isNetworkOnline) "مباشر" else "منقطع",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Middle Row: Animated Health Ring + Status Summary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HealthGaugeRing(
                        score = healthScore,
                        accentColor = heroAccentColor,
                        size = 76.dp,
                        strokeWidth = 7.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "مؤشر الكفاءة والاستقرار",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                        Text(
                            text = healthStatusTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = heroAccentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = healthStatusDesc,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 16.sp
                        )
                    }
                }

                // Action Buttons Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (!isScanning && isNetworkOnline) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isScanning && isNetworkOnline, onClick = onScanRealNetwork)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = sem.heroStart
                                )
                            } else {
                                Icon(
                                    Icons.Default.Radar,
                                    contentDescription = null,
                                    tint = sem.heroStart,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isScanning) "جارٍ الفحص..." else "فحص الشبكة LAN",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = sem.heroStart,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = if (!isSyncingMikroTik && isMikroTikConfigured && isNetworkOnline) 0.18f else 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                enabled = !isSyncingMikroTik && isMikroTikConfigured && isNetworkOnline,
                                onClick = onSyncMikroTik
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isSyncingMikroTik) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(
                                    Icons.Default.Sync,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = if (isMikroTikConfigured && isNetworkOnline) 1f else 0.55f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isSyncingMikroTik) "مزامنة..." else "مزامنة الراوتر",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = if (isMikroTikConfigured && isNetworkOnline) 1f else 0.55f),
                                maxLines = 1
                            )
                        }
                    }
                }

                // Bottom Hairline Stats Strip inside Hero Card
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroStatColumn("النشطة", "$connectedCount/$totalDevices", Color.White)
                    HeroStatDivider()
                    HeroStatColumn("التوفر", "$availabilityPercent%", Color.White)
                    HeroStatDivider()
                    HeroStatColumn(
                        label = "الانقطاع",
                        value = if (!isNetworkOnline) "منقطع" else if (abnormalCount > 0) "$abnormalCount" else "سليم",
                        color = if (!isNetworkOnline || abnormalCount > 0) Color(0xFFFCA5A5) else Color(0xFF6EE7B7)
                    )
                    HeroStatDivider()
                    HeroStatColumn(
                        label = "الراوتر",
                        value = if (!isNetworkOnline) "مفصول" else if (isMikroTikConfigured) "متصل" else "غير مهيأ",
                        color = if (isNetworkOnline && isMikroTikConfigured) Color(0xFF6EE7B7) else Color(0xFFFCD34D)
                    )
                }
            }
        }

        // 2x2 Statistical Summary Cards Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DashboardMetricCard(
                title = "الأجهزة المتصلة",
                value = "$connectedCount",
                unit = "جهاز",
                subtitle = "من إجمالي $totalDevices أجهزة",
                icon = Icons.Default.Devices,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
                onClick = { onNavigateDevices("all") }
            )
            DashboardMetricCard(
                title = "حركة البيانات",
                value = formattedBandwidth,
                unit = "Mbps",
                subtitle = "معدل التدفق الحالي",
                icon = Icons.Default.Speed,
                accentColor = sem.info,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DashboardMetricCard(
                title = "نطاق Subnet",
                value = "$usedIps/$subnetCapacity",
                unit = "",
                subtitle = "$usagePercent% مستخدم · $availableIps متاح",
                icon = Icons.Default.PieChart,
                accentColor = sem.accentPurple,
                progress = usedIps.toFloat() / subnetCapacity.toFloat(),
                modifier = Modifier.weight(1f)
            )
            DashboardMetricCard(
                title = "غير مستقرة",
                value = "$abnormalCount",
                unit = "جهاز",
                subtitle = if (abnormalCount > 0) "يتطلب متابعة فورية" else "جميع الأجهزة مستقرة",
                icon = Icons.Default.Warning,
                accentColor = if (abnormalCount > 0) sem.danger else sem.success,
                modifier = Modifier.weight(1f),
                onClick = { onNavigateDevices("abnormal") }
            )
        }

        // Interactive Live Ping Tool Card
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CardSectionHeader(
                    title = "أداة فحص الاتصال الحي (Ping)",
                    subtitle = "اختبار استجابة وزمن وصول أي عنوان IP محلياً",
                    icon = Icons.Default.NetworkCheck,
                    tint = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactInputBox(
                        value = pingTarget,
                        onValueChange = { pingTarget = it },
                        placeholder = "مثال: 192.168.1.1",
                        monospace = true,
                        leadingIcon = Icons.Default.Dns,
                        height = 44.dp,
                        modifier = Modifier.weight(1f)
                    )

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
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        if (isPinging) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("فحص", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                AnimatedVisibility(visible = pingResult != null) {
                    pingResult?.let { (ip, alive, latency) ->
                        val resultColor = when {
                            !alive -> sem.danger
                            latency != null && latency > 150 -> sem.warning
                            else -> sem.success
                        }
                        val resultBg = when {
                            !alive -> sem.dangerContainer
                            latency != null && latency > 150 -> sem.warningContainer
                            else -> sem.successContainer
                        }
                        val resultFg = when {
                            !alive -> sem.onDangerContainer
                            latency != null && latency > 150 -> sem.onWarningContainer
                            else -> sem.onSuccessContainer
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = resultBg,
                            border = BorderStroke(1.dp, resultColor.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (alive) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                        contentDescription = null,
                                        tint = resultColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = if (alive) "$ip · متصل ومستجيب" else "$ip · لا توجد استجابة",
                                            fontWeight = FontWeight.Bold,
                                            color = resultFg,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (pingTimestamp.isNotBlank()) {
                                            Text(
                                                text = "آخر فحص الساعة $pingTimestamp",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = resultFg.copy(alpha = 0.78f),
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                                if (alive && latency != null) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = resultColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = "$latency ms",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = resultFg,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Navigation Shortcuts
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickNavCard(
                title = "قائمة الأجهزة",
                subtitle = "إدارة وفحص المنافذ",
                icon = Icons.Default.Devices,
                tint = MaterialTheme.colorScheme.primary,
                onClick = { onNavigateDevices("all") },
                modifier = Modifier.weight(1f)
            )
            QuickNavCard(
                title = "خريطة الأجهزة",
                subtitle = "مواقع GPS والتتبع",
                icon = Icons.Default.Map,
                tint = sem.info,
                onClick = { onNavigateMap("") },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun HeroStatColumn(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.70f),
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun HeroStatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(24.dp)
            .background(Color.White.copy(alpha = 0.16f))
    )
}

@Composable
private fun DashboardMetricCard(
    title: String,
    value: String,
    unit: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    progress: Float? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    AppCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        modifier = modifier.height(116.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TintedIconTile(
                    icon = icon,
                    tint = accentColor,
                    size = 30.dp,
                    iconSize = 16.dp,
                    cornerRadius = 9.dp
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                if (unit.isNotBlank()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = accentColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickNavCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(
        cornerRadius = 16.dp,
        onClick = onClick,
        modifier = modifier.height(68.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TintedIconTile(
                icon = icon,
                tint = tint,
                size = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 11.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Default.ChevronLeft,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
