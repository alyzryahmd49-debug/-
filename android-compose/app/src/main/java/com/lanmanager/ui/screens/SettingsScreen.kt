package com.lanmanager.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.data.LicenseManager
import com.lanmanager.data.LicenseStatus
import com.lanmanager.data.LocalStorage
import com.lanmanager.model.*
import com.lanmanager.network.MikroTikApi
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
    onRefreshLicense: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isAdmin = session.role == UserRole.ADMIN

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "الإعدادات وإدارة الشبكة",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // 1. User & Role Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
                Column {
                    Text(
                        text = session.username,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isAdmin) "مسؤول الشبكة · صلاحيات كاملة" else "عامل الشبكة · يتطلب موافقة مسؤول النظام",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2. MikroTik Connection Settings Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Router, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "إعدادات الاتصال بالشبكة (MikroTik RouterOS)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedTextField(
                    value = routerIp,
                    onValueChange = { routerIp = it },
                    label = { Text("عنوان IP الراوتر") },
                    placeholder = { Text("192.168.88.1") },
                    leadingIcon = { Icon(Icons.Default.Lan, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = routerPort,
                    onValueChange = { routerPort = it },
                    label = { Text("المنفذ (Port)") },
                    placeholder = { Text("8728") },
                    leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = routerUsername,
                    onValueChange = { routerUsername = it },
                    label = { Text("اسم المستخدم (Username)") },
                    placeholder = { Text("admin") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = routerPassword,
                    onValueChange = { routerPassword = it },
                    label = { Text("كلمة المرور (Password)") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isTestingConnection) "جارٍ الفحص..." else "اختبار الاتصال")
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isSavingRouter) "جارٍ الحفظ..." else "حفظ الإعدادات")
                    }
                }

                if (testResultMsg != null) {
                    Text(
                        text = testResultMsg ?: "",
                        color = if (testResultSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (routerSaveMsg != null) {
                    Text(
                        text = routerSaveMsg ?: "",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 3. Dark Mode & Preferences Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Dark Mode Switch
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
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "المظهر الداكن (Dark Mode)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "التبديل بين وضع الإضاءة الفاتح والداكن وحفظ الحالة تلقائياً",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Switch(
                        checked = isDarkTheme,
                        onCheckedChange = { onToggleDarkTheme(it) }
                    )
                }

                HorizontalDivider()

                // Notifications & Alerts Switch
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
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "تنبيهات انقطاع أجهزة الراوتر",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "إشعار فوري عند انقطاع الاتصال بأي واجهة أو عميل",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Switch(
                        checked = alertsEnabled,
                        onCheckedChange = { onToggleAlerts(it) }
                    )
                }
            }
        }

        // 4. Change Password Card (Admin / User)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "تغيير كلمة المرور الخاصة بالتطبيق",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = if (isAdmin) "تغيير كلمة مرور حسابك، أو تعيين كلمة مرور جديدة لحساب عامل الشبكة" else "تغيير كلمة المرور الخاصة بحسابك",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isAdmin) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = targetAccount == "admin",
                            onClick = { targetAccount = "admin" },
                            label = { Text("حساب المدير (admin)") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = targetAccount == "tech01",
                            onClick = { targetAccount = "tech01" },
                            label = { Text("حساب العامل (tech01)") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = oldPassword,
                    onValueChange = { oldPassword = it },
                    label = { Text("كلمة المرور الحالية") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("كلمة المرور الجديدة (4 خانات على الأقل)") },
                    leadingIcon = { Icon(Icons.Default.LockReset, contentDescription = null) },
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("تأكيد كلمة المرور الجديدة") },
                    leadingIcon = { Icon(Icons.Default.Check, contentDescription = null) },
                    visualTransformation = if (showNewPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تحديث كلمة المرور")
                }

                if (passFeedbackMsg != null) {
                    Text(
                        text = passFeedbackMsg ?: "",
                        color = if (passFeedbackSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 5. Local Network Settings Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lan, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("إعدادات الشبكة المحلية (LAN)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                OutlinedTextField(
                    value = networkName,
                    onValueChange = { networkName = it },
                    label = { Text("اسم الشبكة") },
                    leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gatewayIp,
                    onValueChange = { gatewayIp = it },
                    label = { Text("عنوان البوابة (Gateway)") },
                    leadingIcon = { Icon(Icons.Default.Router, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subnetMask,
                    onValueChange = { subnetMask = it },
                    label = { Text("قناع الشبكة (Subnet Mask)") },
                    leadingIcon = { Icon(Icons.Default.AltRoute, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dnsPrimary,
                    onValueChange = { dnsPrimary = it },
                    label = { Text("خادم DNS") },
                    leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onUpdateOrRequestNetworkSettings(
                            NetworkSettings(networkName, gatewayIp, subnetMask, dnsPrimary)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(if (isAdmin) "حفظ إعدادات الشبكة" else "إرسال طلب تعديل للموافقة", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 6. Approval Requests Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("طلبات الموافقة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (approvalRequests.isEmpty()) {
                    Text("لا توجد طلبات معلقة حالياً", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    approvalRequests.forEach { req ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(req.summary, fontWeight = FontWeight.SemiBold)
                            Text("بواسطة: ${req.requestedBy} · الحالة: ${req.status}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (isAdmin && req.status == RequestStatus.PENDING) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onApproveRequest(req.id) }, shape = RoundedCornerShape(8.dp)) { Text("موافقة") }
                                    OutlinedButton(onClick = { onRejectRequest(req.id) }, shape = RoundedCornerShape(8.dp)) { Text("رفض") }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }

        // 6.5 License & Activation Management Card (نظام الترخيص وحماية التطبيق)
        val currentLic = licenseStatus ?: LicenseManager.checkLicenseStatus(context)
        var licPhone by remember { mutableStateOf(currentLic.licensedPhone ?: "") }
        var licCode by remember { mutableStateOf("") }
        var licFeedbackMsg by remember { mutableStateOf<String?>(null) }
        var licFeedbackSuccess by remember { mutableStateOf(false) }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("نظام الحماية والترخيص", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    if (currentLic.isLicensed) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF10B981).copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "نسخة مرخصة ومفعلة",
                                color = Color(0xFF047857),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else if (currentLic.isTrialActive) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFF59E0B).copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "فترة تجريبية: متبقي ${currentLic.remainingDays} يوم",
                                color = Color(0xFFB45309),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "منتهية الصلاحية",
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "معرف الجهاز (Hardware ID): ${currentLic.deviceId}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (currentLic.isLicensed && currentLic.licensedPhone != null) {
                            Text(
                                text = "رقم الهاتف المرخص: ${currentLic.licensedPhone}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "للحصول على كود التنشيط الرجاء التواصل مع المهندس راضي العيزري على الرقم 771180895",
                            fontSize = 8.5.sp,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (isAdmin) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (currentLic.isLicensed) "تحديث كود التفعيل أو رقم الهاتف:" else "إدخال كود التفعيل لتنشيط التطبيق:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedTextField(
                            value = licPhone,
                            onValueChange = { licPhone = it.filter { ch -> ch.isDigit() } },
                            label = { Text("رقم الهاتف (Phone Number)") },
                            placeholder = { Text("مثال: 771180895") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = licCode,
                            onValueChange = { licCode = it.trim() },
                            label = { Text("كود التنشيط (Activation Code)") },
                            placeholder = { Text("أدخل الكود الحسابي") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        licFeedbackMsg?.let { msg ->
                            Text(
                                text = msg,
                                color = if (licFeedbackSuccess) Color(0xFF047857) else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    licFeedbackMsg = "جارٍ التحقق عبر الخادم..."
                                    licFeedbackSuccess = false
                                    LicenseManager.activateLicenseRemote(context, licPhone, licCode) { res ->
                                        if (res.isSuccess) {
                                            licFeedbackMsg = "تم تنشيط الترخيص بنجاح!"
                                            licFeedbackSuccess = true
                                            onRefreshLicense()
                                        } else {
                                            licFeedbackMsg = res.exceptionOrNull()?.message ?: "كود غير صحيح"
                                            licFeedbackSuccess = false
                                        }
                                    }
                                },
                                enabled = licPhone.isNotBlank() && licCode.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("تفعيل الترخيص")
                            }

                            if (currentLic.isLicensed) {
                                OutlinedButton(
                                    onClick = {
                                        LicenseManager.clearLocalActivationCache(context)
                                        licFeedbackMsg = "تم تحديث حالة الترخيص من الخادم"
                                        licFeedbackSuccess = false
                                        LicenseManager.syncWithServer(context) {
                                            onRefreshLicense()
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("إعادة التحقق")
                                }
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
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Default.ExitToApp, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("تسجيل الخروج", fontWeight = FontWeight.SemiBold)
        }
    }
}
