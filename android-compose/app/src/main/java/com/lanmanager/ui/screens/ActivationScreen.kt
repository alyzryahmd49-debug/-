package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.data.LicenseErrorType
import com.lanmanager.data.LicenseManager
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.FeedbackBanner
import com.lanmanager.ui.components.GradientPrimaryButton
import com.lanmanager.ui.components.TintedIconTile
import com.lanmanager.ui.theme.BrandTheme

@Composable
fun ActivationScreen(
    onActivatedSuccessfully: () -> Unit,
    needsOnlineVerification: Boolean = false,
    statusMessage: String? = null,
    errorType: LicenseErrorType = LicenseErrorType.NONE,
    isCheckingLicense: Boolean = false,
    onRetryVerification: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val sem = BrandTheme.colors
    val deviceId = remember { LicenseManager.getDeviceId(context) }

    var phoneNumber by remember { mutableStateOf("") }
    var activationCode by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Subtle ambient architectural gradient wash
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BrandTheme.GradientStart.copy(alpha = if (sem.isDark) 0.24f else 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.18f, size.height * 0.10f),
                    radius = size.width * 0.72f
                ),
                center = Offset(size.width * 0.18f, size.height * 0.10f),
                radius = size.width * 0.72f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BrandTheme.GradientEnd.copy(alpha = if (sem.isDark) 0.18f else 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.90f),
                    radius = size.width * 0.65f
                ),
                center = Offset(size.width * 0.85f, size.height * 0.90f),
                radius = size.width * 0.65f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Security Emblem
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(BrandTheme.GradientStart, BrandTheme.GradientMid, BrandTheme.GradientEnd)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = when {
                    !needsOnlineVerification -> "تفعيل ترخيص شبكتي"
                    errorType == LicenseErrorType.OFFLINE -> "الاتصال بالإنترنت مطلوب"
                    errorType == LicenseErrorType.NEEDS_FIRST_SYNC -> "التحقق من الجهاز مطلوب"
                    else -> "تعذر التحقق من الترخيص"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = when {
                    !needsOnlineVerification ->
                        "انتهت الفترة التجريبية (3 أيام). أدخل رقم الهاتف المسجل وكود التنشيط لتفعيل النسخة الكاملة واستئناف إدارة الشبكة."
                    errorType == LicenseErrorType.OFFLINE ->
                        "لا يوجد اتصال بالإنترنت حالياً. يرجى الاتصال بالشبكة للتحقق من سجل هذا الجهاز واستعادة حالة الترخيص أو الفترة التجريبية."
                    errorType == LicenseErrorType.NEEDS_FIRST_SYNC ->
                        "اضغط على زر إعادة التحقق أدناه للاتصال بخادم Firebase وتسجيل أو استعادة حالة هذا الجهاز."
                    errorType == LicenseErrorType.CLOCK_TAMPERED ->
                        "تم رصد تغيير في ساعة الجهاز. يرجى ضبط الوقت وإعادة التحقق عبر الإنترنت."
                    errorType == LicenseErrorType.TIMEOUT ->
                        "استغرق الاتصال بخادم Firebase وقتاً أطول من المعتاد. يرجى إعادة المحاولة."
                    else ->
                        "الهاتف متصل بالشبكة لكن تعذر إكمال التحقق مع خادم Firebase. راجع السبب الموضح أدناه ثم أعد المحاولة."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 380.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Main Activation Card
            AppCard(
                cornerRadius = 22.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Device Hardware ID Box
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TintedIconTile(
                                icon = Icons.Default.Smartphone,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 34.dp,
                                iconSize = 17.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "معرف هذا الهاتف (Hardware ID)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = deviceId,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(deviceId))
                                    copiedFeedback = "device"
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = if (copiedFeedback == "device") Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = "نسخ معرف الجهاز",
                                    tint = if (copiedFeedback == "device") sem.success else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Phone Number Input
                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = {
                            phoneNumber = it.filter { ch -> ch.isDigit() }
                            errorMessage = null
                        },
                        label = { Text("رقم الهاتف المسجل") },
                        placeholder = { Text("مثال: 771180895") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Phone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Activation Code Input
                    OutlinedTextField(
                        value = activationCode,
                        onValueChange = {
                            activationCode = it.trim()
                            errorMessage = null
                        },
                        label = { Text("كود التنشيط") },
                        placeholder = { Text("أدخل كود التفعيل") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    AnimatedVisibility(visible = !statusMessage.isNullOrBlank() && errorMessage == null && successMessage == null) {
                        statusMessage?.let { msg ->
                            val bannerTone = when (errorType) {
                                LicenseErrorType.AUTH_ERROR,
                                LicenseErrorType.FUNCTION_NOT_FOUND,
                                LicenseErrorType.SERVER_ERROR,
                                LicenseErrorType.SERVER_UNAVAILABLE,
                                LicenseErrorType.SIGNATURE_ERROR,
                                LicenseErrorType.CLOCK_TAMPERED,
                                LicenseErrorType.DEVICE_ID_ERROR -> "error"
                                LicenseErrorType.OFFLINE,
                                LicenseErrorType.TIMEOUT,
                                LicenseErrorType.NEEDS_FIRST_SYNC -> "warning"
                                LicenseErrorType.NONE -> if (needsOnlineVerification) "warning" else "info"
                            }
                            FeedbackBanner(
                                message = msg,
                                tone = bannerTone
                            )
                        }
                    }

                    AnimatedVisibility(visible = errorMessage != null) {
                        errorMessage?.let { err ->
                            FeedbackBanner(message = err, tone = "error")
                        }
                    }

                    AnimatedVisibility(visible = successMessage != null) {
                        successMessage?.let { ok ->
                            FeedbackBanner(message = ok, tone = "success")
                        }
                    }

                    GradientPrimaryButton(
                        text = if (isSubmitting) "جارٍ التحقق عبر الخادم..." else "تنشيط التطبيق الآن",
                        icon = Icons.Default.Key,
                        isLoading = isSubmitting,
                        enabled = phoneNumber.isNotBlank() && activationCode.isNotBlank() && !isSubmitting,
                        height = 50.dp,
                        onClick = {
                            isSubmitting = true
                            errorMessage = null
                            LicenseManager.activateLicenseRemote(
                                context = context,
                                phoneNumber = phoneNumber,
                                inputCode = activationCode
                            ) { res ->
                                if (res.isSuccess) {
                                    successMessage = "تم تفعيل الترخيص بنجاح! جارٍ فتح التطبيق..."
                                    onActivatedSuccessfully()
                                } else {
                                    errorMessage = res.exceptionOrNull()?.message ?: "كود غير صحيح"
                                }
                                isSubmitting = false
                            }
                        }
                    )

                    OutlinedButton(
                        onClick = onRetryVerification,
                        enabled = !isCheckingLicense && !isSubmitting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        if (isCheckingLicense) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isCheckingLicense) "جارٍ التحقق..." else "إعادة التحقق عبر الإنترنت",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Contact Engineer Card
            AppCard(
                cornerRadius = 18.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TintedIconTile(
                        icon = Icons.Default.SupportAgent,
                        tint = sem.info,
                        size = 42.dp,
                        iconSize = 22.dp,
                        cornerRadius = 12.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "لشراء كود الترخيص الرسمي",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "تواصل مع المهندس راضي العيزري عبر الاتصال أو واتساب",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "771180895",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString("771180895"))
                            copiedFeedback = "phone"
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (copiedFeedback == "phone") Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = "نسخ الرقم",
                            tint = if (copiedFeedback == "phone") sem.success else sem.info,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}
