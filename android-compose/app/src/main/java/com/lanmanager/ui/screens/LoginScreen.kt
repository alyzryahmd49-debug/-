package com.lanmanager.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.data.LocalStorage
import com.lanmanager.model.UserRole
import com.lanmanager.model.UserSession
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.BrandLogoMark
import com.lanmanager.ui.components.FeedbackBanner
import com.lanmanager.ui.components.GradientPrimaryButton
import com.lanmanager.ui.theme.BrandTheme

@Composable
fun LoginScreen(
    onLoginSuccess: (UserSession) -> Unit
) {
    val context = LocalContext.current
    val sem = BrandTheme.colors

    var username by remember { mutableStateOf("admin") }
    var password by remember { mutableStateOf("123456") }
    var selectedRole by remember { mutableStateOf(UserRole.ADMIN) }
    var showPassword by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showError by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Subtle ambient architectural gradient wash at top
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BrandTheme.GradientStart.copy(alpha = if (sem.isDark) 0.24f else 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.08f),
                    radius = size.width * 0.78f
                ),
                center = Offset(size.width * 0.85f, size.height * 0.08f),
                radius = size.width * 0.78f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BrandTheme.GradientEnd.copy(alpha = if (sem.isDark) 0.18f else 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.12f, size.height * 0.92f),
                    radius = size.width * 0.7f
                ),
                center = Offset(size.width * 0.12f, size.height * 0.92f),
                radius = size.width * 0.7f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Hero Brand Header
            BrandLogoMark(size = 76.dp, cornerRadius = 22.dp)

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "شـبـكـتـي",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "منصة إدارة ومراقبة الشبكة المحلية والأجهزة",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Elevated Sign-in Card
            AppCard(
                cornerRadius = 24.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Role Selector Segmented Control
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "اختر نوع الصلاحية",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val isAdminSelected = selectedRole == UserRole.ADMIN
                            RoleSegmentButton(
                                label = "مسؤول الشبكة",
                                icon = Icons.Default.Shield,
                                selected = isAdminSelected,
                                onClick = {
                                    selectedRole = UserRole.ADMIN
                                    if (username == "tech01") username = "admin"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            RoleSegmentButton(
                                label = "عامل الشبكة",
                                icon = Icons.Default.Build,
                                selected = !isAdminSelected,
                                onClick = {
                                    selectedRole = UserRole.TECHNICIAN
                                    if (username == "admin") username = "tech01"
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(
                            text = if (selectedRole == UserRole.ADMIN)
                                "صلاحيات كاملة لإدارة الأجهزة وإعدادات الشبكة والتحكم بالراوتر."
                            else
                                "صلاحيات متابعة ومراقبة — التعديلات ترسل كمقترحات لموافقة المسؤول.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Username Field
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "اسم المستخدم",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = {
                                username = it
                                showError = false
                                errorMessage = null
                            },
                            isError = showError,
                            placeholder = {
                                Text(if (selectedRole == UserRole.ADMIN) "مثال: admin" else "مثال: tech01")
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Password Field
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "كلمة المرور",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                showError = false
                                errorMessage = null
                            },
                            isError = showError,
                            placeholder = { Text("أدخل كلمة المرور") },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showPassword) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Error Message
                    if (showError && errorMessage != null) {
                        FeedbackBanner(
                            message = errorMessage ?: "",
                            tone = "error"
                        )
                    }

                    // Primary Submit Button
                    GradientPrimaryButton(
                        text = "تسجيل الدخول",
                        icon = Icons.Default.Login,
                        height = 52.dp,
                        onClick = {
                            val u = username.trim()
                            val p = password.trim()
                            if (u.isBlank() || p.isBlank()) {
                                errorMessage = "يرجى إدخال اسم المستخدم وكلمة المرور"
                                showError = true
                            } else if (!LocalStorage.verifyPassword(context, u, p)) {
                                errorMessage = "كلمة المرور غير صحيحة. القيمة الافتراضية: 123456"
                                showError = true
                            } else {
                                showError = false
                                errorMessage = null
                                onLoginSuccess(UserSession(u, selectedRole))
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "شبكتي · إدارة آمنة للشبكات المحلية وأجهزة MikroTik",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun RoleSegmentButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) else null
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
