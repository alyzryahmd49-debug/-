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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.data.LicenseManager
import com.lanmanager.data.LicenseStatus
import com.lanmanager.data.LocalStorage
import com.lanmanager.model.*
import com.lanmanager.network.MikroTikApi
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.CardSectionHeader
import com.lanmanager.ui.components.FeedbackBanner
import com.lanmanager.ui.components.GradientPrimaryButton
import com.lanmanager.ui.components.TintedIconTile
import com.lanmanager.ui.theme.BrandTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    session: UserSession,
    networkSettings: NetworkSettings,
    approvalRequests: List<ApprovalRequest>,
    isDarkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    alertsEnabled: Boolean,
    onToggleAlerts: (Boolean) -> Unit,
    onUpdateOrRequestNetworkSettings: (NetworkSettings) -> Unit,
    onApproveRequest: (String) -> Unit,
    onRejectRequest: (String) -> Unit,
    onDevicesUpdated: (List<NetworkDevice>) -> Unit,
    onLogout: () -> Unit,
    licenseStatus: LicenseStatus? = null,
    onRefreshLicense: () -> Unit = {},
    displayName: String = session.username
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val sem = BrandTheme.colors
    val isAdmin = session.role == UserRole.ADMIN
    val fieldShape = RoundedCornerShape(12.dp)

    // MikroTik RouterOS Connection State
    var mikrotikConfig by remember { mutableStateOf(LocalStorage.loadMikroTikConfig(context)) }
    var routerIp by remember { mutableStateOf(mikrotikConfig.routerIp.ifEmpty { "192.168.88.1" }) }
    var routerPort by remember { mutableStateOf(mikrotikConfig.port.toString()) }
    var routerUsername by remember { mutableStateOf(mikrotikConfig.username.ifEmpty { "admin" }) }
    var routerPassword by remember { mutableStateOf(mikrotikConfig.password) }
    var showRouterPass by remember { mutableStateOf(false) }

    var isTestingConnection by remember { mutableStateOf(false) }
    var testResultMsg by remember { mutableStateOf<String?>(null) }
    var testResultSuccess by remember { mutableStateOf(false) }

    var isSavingRouter by remember { mutableStateOf(false) }
    var routerSaveMsg by remember { mutableStateOf<String?>(null) }

    // Change Password State
    var targetAccount by remember { mutableStateOf(if (session.username.lowercase() == "admin") "admin" else "tech01") }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showOldPass by remember { mutableStateOf(false) }
    var showNewPass by remember { mutableStateOf(false) }
    var passFeedbackMsg by remember { mutableStateOf<String?>(null) }
    var passFeedbackSuccess by remember { mutableStateOf(false) }

    // Network Form State
    var networkName by remember(networkSettings) { mutableStateOf(networkSettings.networkName) }
    var gatewayIp by remember(networkSettings) { mutableStateOf(networkSettings.gatewayIp) }
    var subnetMask by remember(networkSettings) { mutableStateOf(networkSettings.subnetMask) }
    var dnsPrimary by remember(networkSettings) { mutableStateOf(networkSettings.dnsPrimary) }

    // License State
    val currentLic = licenseStatus ?: LicenseManager.checkLicenseStatus(context)
    var licPhone by remember { mutableStateOf(currentLic.licensedPhone ?: "") }
    var licCode by remember { mutableStateOf("") }
    var licFeedbackMsg by remember { mutableStateOf<String?>(null) }
    var licFeedbackSuccess by remember { mutableStateOf(false) }
    var isActivatingLicense by remember { mutableStateOf(false) }
    var copiedHardwareId by remember { mutableStateOf(false) }
    var copiedSupportPhone by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Screen Title Row
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "الإعدادات وإدارة الشبكة",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "تحكم في الاتصال بالراوتر، المظهر، الحماية، وصلاحيات الفريق",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 1. User & Role Summary Card
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(BrandTheme.GradientStart, BrandTheme.GradientEnd)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val shownName = displayName.ifBlank { session.username }
                    Text(
                        text = shownName.trim().take(2).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = displayName.ifBlank { session.username },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isAdmin) "مسؤول الشبكة · صلاحيات كاملة" else "عامل الشبكة · يتطلب موافقة المسؤول",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Compact License Quick Status Pill
                val (badgeBg, badgeFg, badgeText) = when {
                    currentLic.isLicensed -> Triple(sem.successContainer, sem.onSuccessContainer, "مرخص")
                    currentLic.isTrialActive -> Triple(sem.warningContainer, sem.onWarningContainer, "${currentLic.remainingDays} يوم")
                    else -> Triple(sem.dangerContainer, sem.onDangerContainer, "منتهي")
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                    border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.2f))
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // 2. MikroTik RouterOS Connection Settings Card
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CardSectionHeader(
                    title = "الاتصال بالراوتر (MikroTik RouterOS)",
                    subtitle = if (mikrotikConfig.configured) "مهيأ على ${mikrotikConfig.routerIp}:${mikrotikConfig.port}" else "أدخل بيانات API للمزامنة المباشرة",
                    icon = Icons.Default.Router,
                    tint = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = routerIp,
                        onValueChange = { routerIp = it },
                        label = { Text("عنوان IP") },
                        placeholder = { Text("192.168.88.1") },
                        leadingIcon = { Icon(Icons.Default.Lan, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier.weight(1.7f)
                    )

                    OutlinedTextField(
                        value = routerPort,
                        onValueChange = { routerPort = it.filter { ch -> ch.isDigit() } },
                        label = { Text("المنفذ") },
                        placeholder = { Text("8728") },
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier.weight(0.9f)
                    )
                }

                OutlinedTextField(
                    value = routerUsername,
                    onValueChange = { routerUsername = it },
                    label = { Text("اسم المستخدم (Username)") },
                    placeholder = { Text("admin") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = routerPassword,
                    onValueChange = { routerPassword = it },
                    label = { Text("كلمة المرور (Password)") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        IconButton(onClick = { showRouterPass = !showRouterPass }) {
                            Icon(
                                if (showRouterPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    visualTransformation = if (showRouterPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val ip = routerIp.trim()
                            val port = routerPort.trim().toIntOrNull() ?: 8728
                            val user = routerUsername.trim()
                            if (ip.isBlank() || user.isBlank()) {
                                testResultMsg = "يرجى إدخال عنوان IP الراوتر واسم المستخدم"
                                testResultSuccess = false
                                return@OutlinedButton
                            }
                            isTestingConnection = true
                            testResultMsg = null
                            scope.launch {
                                val res = MikroTikApi.testConnection(ip, port, user, routerPassword)
                                isTestingConnection = false
                                res.onSuccess { msg ->
                                    testResultSuccess = true
                                    testResultMsg = msg
                                }.onFailure { err ->
                                    testResultSuccess = false
                                    testResultMsg = err.message ?: "فشل الاتصال بالراوتر"
                                }
                            }
                        },
                        enabled = !isTestingConnection,
                        shape = fieldShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        if (isTestingConnection) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            if (isTestingConnection) "جارٍ الفحص..." else "اختبار الاتصال",
                            maxLines = 1,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = {
                            val ip = routerIp.trim()
                            val port = routerPort.trim().toIntOrNull() ?: 8728
                            val user = routerUsername.trim()
                            if (ip.isBlank() || user.isBlank()) {
                                testResultMsg = "يرجى ملء حقلي IP واسم المستخدم لحفظ الإعدادات"
                                testResultSuccess = false
                                return@Button
                            }
                            isSavingRouter = true
                            routerSaveMsg = null
                            val cfg = MikroTikConfig(
                                routerIp = ip,
                                port = port,
                                username = user,
                                password = routerPassword,
                                configured = true,
                                lastConnected = System.currentTimeMillis().toString()
                            )
                            LocalStorage.saveMikroTikConfig(context, cfg)
                            mikrotikConfig = cfg

                            scope.launch {
                                val fetched = runCatching {
                                    MikroTikApi.fetchRealDevices(ip, port, user, routerPassword)
                                }.getOrDefault(emptyList())

                                isSavingRouter = false
                                if (fetched.isNotEmpty()) {
                                    LocalStorage.saveDevices(context, fetched)
                                    onDevicesUpdated(fetched)
                                    routerSaveMsg = "تم حفظ الإعدادات بنجاح وجلب ${fetched.size} أجهزة وواجهات من MikroTik!"
                                } else {
                                    routerSaveMsg = "تم حفظ الإعدادات محلياً بنجاح."
                                }
                            }
                        },
                        enabled = !isSavingRouter && isAdmin,
                        shape = fieldShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Text(
                            if (isSavingRouter) "جارٍ الحفظ..." else "حفظ الإعدادات",
                            maxLines = 1,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                AnimatedVisibility(visible = testResultMsg != null) {
                    testResultMsg?.let { msg ->
                        FeedbackBanner(
                            message = msg,
                            tone = if (testResultSuccess) "success" else "error",
                            onDismiss = { testResultMsg = null }
                        )
                    }
                }

                AnimatedVisibility(visible = routerSaveMsg != null) {
                    routerSaveMsg?.let { msg ->
                        FeedbackBanner(
                            message = msg,
                            tone = "success",
                            onDismiss = { routerSaveMsg = null }
                        )
                    }
                }
            }
        }

        // 3. Appearance (Dark Mode) & Alerts Card
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CardSectionHeader(
                    title = "المظهر والتنبيهات",
                    subtitle = "تخصيص تجربة الاستخدام وحفظها تلقائياً",
                    icon = Icons.Default.Palette,
                    tint = sem.accentPurple
                )

                // Dark Mode Switch Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        TintedIconTile(
                            icon = if (isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                            tint = if (isDarkTheme) sem.info else sem.warning
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "المظهر الداكن (Dark Mode)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "التبديل بين الوضع الفاتح والداكن وحفظ الحالة تلقائياً",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = isDarkTheme,
                        onCheckedChange = { onToggleDarkTheme(it) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Notifications & Alerts Switch Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        TintedIconTile(
                            icon = Icons.Default.Notifications,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "تنبيهات انقطاع أجهزة الراوتر",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "إشعار فوري عند انقطاع الاتصال بأي واجهة أو عميل",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = alertsEnabled,
                        onCheckedChange = { onToggleAlerts(it) }
                    )
                }
            }
        }

        // 4. Change Password Card (Admin / User)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CardSectionHeader(
                    title = "تغيير كلمة المرور",
                    subtitle = if (isAdmin) "إدارة كلمة مرور المدير أو حساب عامل الشبكة" else "تحديث كلمة المرور الخاصة بحسابك",
                    icon = Icons.Default.Key,
                    tint = sem.warning
                )

                if (isAdmin) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("admin" to "حساب المدير (admin)", "tech01" to "حساب العامل (tech01)").forEach { (id, label) ->
                                val selected = targetAccount == id
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable { targetAccount = id }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = oldPassword,
                    onValueChange = { oldPassword = it },
                    label = { Text("كلمة المرور الحالية") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        IconButton(onClick = { showOldPass = !showOldPass }) {
                            Icon(
                                if (showOldPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    visualTransformation = if (showOldPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("كلمة المرور الجديدة (4 خانات على الأقل)") },
                    leadingIcon = { Icon(Icons.Default.LockReset, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        IconButton(onClick = { showNewPass = !showNewPass }) {
                            Icon(
                                if (showNewPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    visualTransformation = if (showNewPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("تأكيد كلمة المرور الجديدة") },
                    leadingIcon = { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    visualTransformation = if (showNewPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        val currentActualPass = LocalStorage.getPassword(context, targetAccount)
                        if (oldPassword.trim() != currentActualPass) {
                            passFeedbackMsg = "كلمة المرور الحالية غير صحيحة"
                            passFeedbackSuccess = false
                            return@Button
                        }
                        if (newPassword.trim().length < 4) {
                            passFeedbackMsg = "كلمة المرور الجديدة يجب ألا تقل عن 4 أحرف أو أرقام"
                            passFeedbackSuccess = false
                            return@Button
                        }
                        if (newPassword.trim() != confirmPassword.trim()) {
                            passFeedbackMsg = "كلمة المرور الجديدة غير متطابقة مع التأكيد"
                            passFeedbackSuccess = false
                            return@Button
                        }

                        // Save new password persistently via SharedPreferences
                        LocalStorage.setPassword(context, targetAccount, newPassword.trim())
                        passFeedbackMsg = "تم تحديث كلمة مرور ($targetAccount) بنجاح محلياً في الهاتف!"
                        passFeedbackSuccess = true
                        oldPassword = ""
                        newPassword = ""
                        confirmPassword = ""
                    },
                    shape = fieldShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text("تحديث كلمة المرور", fontWeight = FontWeight.SemiBold)
                }

                AnimatedVisibility(visible = passFeedbackMsg != null) {
                    passFeedbackMsg?.let { msg ->
                        FeedbackBanner(
                            message = msg,
                            tone = if (passFeedbackSuccess) "success" else "error",
                            onDismiss = { passFeedbackMsg = null }
                        )
                    }
                }
            }
        }

        // 5. Local Network Settings Card
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CardSectionHeader(
                    title = "إعدادات الشبكة المحلية (LAN)",
                    subtitle = "تحديد اسم الشبكة والبوابة وقناع الشبكة",
                    icon = Icons.Default.Lan,
                    tint = sem.info
                )

                OutlinedTextField(
                    value = networkName,
                    onValueChange = { networkName = it },
                    label = { Text("اسم الشبكة") },
                    leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gatewayIp,
                    onValueChange = { gatewayIp = it },
                    label = { Text("عنوان البوابة (Gateway)") },
                    leadingIcon = { Icon(Icons.Default.Router, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = subnetMask,
                        onValueChange = { subnetMask = it },
                        label = { Text("قناع الشبكة") },
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = dnsPrimary,
                        onValueChange = { dnsPrimary = it },
                        label = { Text("خادم DNS") },
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        onUpdateOrRequestNetworkSettings(
                            NetworkSettings(networkName, gatewayIp, subnetMask, dnsPrimary)
                        )
                    },
                    shape = fieldShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        if (isAdmin) "حفظ إعدادات الشبكة" else "إرسال طلب تعديل للموافقة",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 6. Approval Requests Card
        val pendingCount = approvalRequests.count { it.status == RequestStatus.PENDING }
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CardSectionHeader(
                    title = "طلبات الموافقة",
                    subtitle = if (pendingCount > 0) "يوجد $pendingCount طلب بانتظار المراجعة" else "لا توجد طلبات معلقة حالياً",
                    icon = Icons.Default.FactCheck,
                    tint = if (pendingCount > 0) sem.warning else sem.success,
                    trailing = if (pendingCount > 0) {
                        {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = sem.warningContainer,
                                border = BorderStroke(1.dp, sem.warningBorder)
                            ) {
                                Text(
                                    text = "$pendingCount معلق",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = sem.onWarningContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    } else null
                )

                if (approvalRequests.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = sem.success,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "كل الطلبات مكتملة ولا توجد طلبات معلقة حالياً",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    approvalRequests.forEachIndexed { index, req ->
                        val (stBg, stFg, stLabel) = when (req.status) {
                            RequestStatus.PENDING -> Triple(sem.warningContainer, sem.onWarningContainer, "قيد الانتظار")
                            RequestStatus.APPROVED -> Triple(sem.successContainer, sem.onSuccessContainer, "تمت الموافقة")
                            RequestStatus.REJECTED -> Triple(sem.dangerContainer, sem.onDangerContainer, "مرفوض")
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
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
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = req.summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = stBg
                                    ) {
                                        Text(
                                            text = stLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = stFg,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "بواسطة: ${req.requestedBy}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (isAdmin && req.status == RequestStatus.PENDING) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onApproveRequest(req.id) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                        ) {
                                            Text("موافقة", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { onRejectRequest(req.id) },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = sem.danger),
                                            border = BorderStroke(1.dp, sem.danger.copy(alpha = 0.4f)),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                        ) {
                                            Text("رفض", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                        if (index < approvalRequests.lastIndex) {
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                    }
                }
            }
        }

        // 6.5 License & Activation Management Card (نظام الترخيص وحماية التطبيق)
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val (licBg, licFg, licBorder, licLabel) = when {
                    currentLic.isLicensed -> Quad(sem.successContainer, sem.onSuccessContainer, sem.success, "نسخة مرخصة")
                    currentLic.isTrialActive -> Quad(sem.warningContainer, sem.onWarningContainer, sem.warning, "متبقي ${currentLic.remainingDays} يوم")
                    else -> Quad(sem.dangerContainer, sem.onDangerContainer, sem.danger, "منتهية")
                }

                CardSectionHeader(
                    title = "نظام الحماية والترخيص",
                    subtitle = if (currentLic.isLicensed) "النسخة مفعلة ومرتبطة بهذا الجهاز" else "تحقق من حالة التجربة أو أدخل كود التفعيل",
                    icon = Icons.Default.VerifiedUser,
                    tint = licBorder,
                    trailing = {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = licBg,
                            border = BorderStroke(1.dp, licBorder.copy(alpha = 0.28f))
                        ) {
                            Text(
                                text = licLabel,
                                color = licFg,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                )

                // Hardware ID & Licensed Info Box
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "معرف الجهاز (Hardware ID)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = currentLic.deviceId,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (copiedHardwareId) sem.successContainer else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (copiedHardwareId) sem.success.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(currentLic.deviceId))
                                        copiedHardwareId = true
                                        scope.launch {
                                            delay(1800)
                                            copiedHardwareId = false
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (copiedHardwareId) Icons.Default.Check else Icons.Default.ContentCopy,
                                        contentDescription = "نسخ معرف الجهاز",
                                        tint = if (copiedHardwareId) sem.success else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (copiedHardwareId) "تم" else "نسخ",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (copiedHardwareId) sem.success else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        if (currentLic.isLicensed && currentLic.licensedPhone != null) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "رقم الهاتف المرخص",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = currentLic.licensedPhone,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // Exact Support Contact Banner (Readable + One-tap Copy)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (sem.isDark) 0.55f else 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString("771180895"))
                            copiedSupportPhone = true
                            scope.launch {
                                delay(1800)
                                copiedSupportPhone = false
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TintedIconTile(
                            icon = Icons.Default.SupportAgent,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 34.dp,
                            iconSize = 18.dp
                        )
                        Text(
                            text = "للحصول على كود التنشيط الرجاء التواصل مع المهندس راضي العيزري على الرقم 771180895",
                            style = MaterialTheme.typography.labelSmall,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (copiedSupportPhone) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = "نسخ الرقم",
                            tint = if (copiedSupportPhone) sem.success else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (isAdmin) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (currentLic.isLicensed) "تحديث كود التفعيل أو رقم الهاتف:" else "إدخال كود التفعيل لتنشيط التطبيق:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        OutlinedTextField(
                            value = licPhone,
                            onValueChange = { licPhone = it.filter { ch -> ch.isDigit() } },
                            label = { Text("رقم الهاتف (Phone Number)") },
                            placeholder = { Text("مثال: 771180895") },
                            leadingIcon = { Icon(Icons.Default.Smartphone, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            singleLine = true,
                            shape = fieldShape,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = licCode,
                            onValueChange = { licCode = it.trim() },
                            label = { Text("كود التنشيط (Activation Code)") },
                            placeholder = { Text("أدخل الكود الحسابي") },
                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            singleLine = true,
                            shape = fieldShape,
                            modifier = Modifier.fillMaxWidth()
                        )

                        AnimatedVisibility(visible = licFeedbackMsg != null) {
                            licFeedbackMsg?.let { msg ->
                                FeedbackBanner(
                                    message = msg,
                                    tone = when {
                                        isActivatingLicense -> "info"
                                        licFeedbackSuccess -> "success"
                                        else -> "error"
                                    },
                                    onDismiss = if (!isActivatingLicense) ({ licFeedbackMsg = null }) else null
                                )
                            }
                        }

                        GradientPrimaryButton(
                            text = if (isActivatingLicense) "جارٍ التحقق عبر الخادم..." else "تفعيل الترخيص",
                            enabled = licPhone.isNotBlank() && licCode.isNotBlank(),
                            isLoading = isActivatingLicense,
                            icon = Icons.Default.VerifiedUser,
                            height = 46.dp,
                            onClick = {
                                isActivatingLicense = true
                                licFeedbackMsg = "جارٍ التحقق عبر الخادم..."
                                licFeedbackSuccess = false
                                LicenseManager.activateLicenseRemote(context, licPhone, licCode) { res ->
                                    isActivatingLicense = false
                                    if (res.isSuccess) {
                                        licFeedbackMsg = "تم تنشيط الترخيص بنجاح!"
                                        licFeedbackSuccess = true
                                        onRefreshLicense()
                                    } else {
                                        licFeedbackMsg = res.exceptionOrNull()?.message ?: "كود غير صحيح"
                                        licFeedbackSuccess = false
                                    }
                                }
                            }
                        )

                        if (currentLic.isLicensed) {
                            OutlinedButton(
                                onClick = {
                                    LicenseManager.clearLocalActivationCache(context)
                                    licFeedbackMsg = "تم تحديث حالة الترخيص من الخادم"
                                    licFeedbackSuccess = true
                                    LicenseManager.syncWithServer(context) {
                                        onRefreshLicense()
                                    }
                                },
                                shape = fieldShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إعادة التحقق من الخادم", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // 7. Logout Button
        OutlinedButton(
            onClick = onLogout,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = sem.danger,
                containerColor = sem.dangerContainer.copy(alpha = if (sem.isDark) 0.4f else 0.55f)
            ),
            border = BorderStroke(1.dp, sem.danger.copy(alpha = 0.3f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Default.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("تسجيل الخروج", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
