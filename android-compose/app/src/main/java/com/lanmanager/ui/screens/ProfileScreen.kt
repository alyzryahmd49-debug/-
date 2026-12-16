package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.model.UserRole
import com.lanmanager.model.UserSession

data class CoverBannerTheme(
    val id: String,
    val name: String,
    val colors: List<Color>
)

val AvailableCoverThemes = listOf(
    CoverBannerTheme("cyber_blue", "أزرق سيبراني", listOf(Color(0xFF1E1B4B), Color(0xFF3B82F6), Color(0xFF06B6D4))),
    CoverBannerTheme("network_emerald", "أخضر شبكي", listOf(Color(0xFF064E3B), Color(0xFF059669), Color(0xFF10B981))),
    CoverBannerTheme("midnight_violet", "ليلي فايبر", listOf(Color(0xFF311042), Color(0xFF7C3AED), Color(0xFFC084FC))),
    CoverBannerTheme("sunset_amber", "طاقة الروابط", listOf(Color(0xFF7C2D12), Color(0xFFD97706), Color(0xFFF59E0B))),
    CoverBannerTheme("dark_stealth", "ألياف داكنة", listOf(Color(0xFF0F172A), Color(0xFF334155), Color(0xFF475569)))
)

@Composable
fun ProfileScreen(
    session: UserSession,
    onLogout: () -> Unit
) {
    val isAdmin = session.role == UserRole.ADMIN

    var displayName by remember { mutableStateOf(session.username) }
    var userBio by remember {
        mutableStateOf(
            if (isAdmin) "مسؤول الشبكة المحلية وهندسة راوترات MikroTik وحماية جدار الحماية (Firewall)."
            else "فني صيانة ميدانية ومراقبة استقرار خطوط الفايبر وأجهزة السويتش."
        )
    }

    var selectedCoverId by remember { mutableStateOf("cyber_blue") }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showCoverPicker by remember { mutableStateOf(false) }

    // Settings switches
    var showOnlineStatus by remember { mutableStateOf(true) }
    var allowDirectMessages by remember { mutableStateOf(true) }
    var enableGpsSharing by remember { mutableStateOf(true) }

    val activeCover = AvailableCoverThemes.find { it.id == selectedCoverId } ?: AvailableCoverThemes.first()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Profile Header Card with Customizable Cover Banner
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                // Background Cover Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .background(Brush.horizontalGradient(activeCover.colors))
                ) {
                    // Button to change Cover Theme
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clickable { showCoverPicker = !showCoverPicker }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Palette, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text("تغيير الغلاف", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Network Grid Dots Accent
                    Text(
                        text = "LAN MANAGER PRO",
                        color = Color.White.copy(alpha = 0.2f),
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 6.dp)
                    )
                }

                // Cover Themes Row (When Picker is active)
                AnimatedVisibility(visible = showCoverPicker) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("اختر ثيم الغلاف الخلفي:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AvailableCoverThemes.forEach { theme ->
                                val isSelected = selectedCoverId == theme.id
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                                    modifier = Modifier
                                        .width(95.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            selectedCoverId = theme.id
                                            showCoverPicker = false
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Brush.horizontalGradient(theme.colors)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = theme.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Avatar and User Info Section
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(activeCover.colors)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = displayName.take(2).uppercase(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp
                                )
                            }

                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = displayName,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF10B981))
                                    )
                                }
                                Text(
                                    text = if (isAdmin) "مسؤول الشبكة · صلاحيات كاملة" else "فني معتمد · صيانة الأجهزة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        // Edit Profile Button
                        Button(
                            onClick = { showEditProfileDialog = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تعديل", fontSize = 10.5.sp)
                        }
                    }

                    // User Bio / Description
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = userBio,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Stats row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        ProfileStatItem(number = "142", label = "متابع")
                        ProfileStatItem(number = "38", label = "يتابع")
                        ProfileStatItem(number = "12", label = "ملاحظات")
                        ProfileStatItem(number = "100%", label = "نشاط الشبكة")
                    }
                }
            }
        }

        // 2. Compact Updates & Developments Widget (آخر التحديثات والتطورات)
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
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
                        Icon(
                            imageVector = Icons.Default.Campaign,
                            contentDescription = null,
                            tint = Color(0xFF4F46E5),
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "آخر التحديثات والتطورات في النظام",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = "إصدار 2.6",
                            color = Color(0xFF047857),
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = "• مساعد AI ذكي متكامل مع استشارات وأوامر MikroTik ودعم م. راضي العيزري.\n" +
                           "• دمج قنوات محادثات المجتمع وسجل ملاحظات الصيانة الميدانية في شاشة واحدة.\n" +
                           "• تخصيص غلاف الملف الشخصي وتعديل الاسم والوصف المهني.\n" +
                           "• شريط تنقل فائق الاستجابة مع دعم تتبع GPS وأمان متكامل للشبكات.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3. Privacy & Account Controls
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("الخصوصية وإعدادات الحساب", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("إظهار حالة الاتصال للجميع", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp)
                        Text("السماح للمستخدمين بمعرفة وقت اتصالك بالشبكة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)
                    }
                    Switch(checked = showOnlineStatus, onCheckedChange = { showOnlineStatus = it }, modifier = Modifier.height(26.dp))
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("السماح بالمحادثات المباشرة", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp)
                        Text("استقبال رسائل وتنبيهات من فنيي الشبكة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)
                    }
                    Switch(checked = allowDirectMessages, onCheckedChange = { allowDirectMessages = it }, modifier = Modifier.height(26.dp))
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("مشاركة إحداثيات GPS المحدثة", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp)
                        Text("مزامنة مواقع الأجهزة على الخريطة الجغرافية", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)
                    }
                    Switch(checked = enableGpsSharing, onCheckedChange = { enableGpsSharing = it }, modifier = Modifier.height(26.dp))
                }
            }
        }

        // 4. Logout Button
        OutlinedButton(
            onClick = onLogout,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
        ) {
            Icon(Icons.Default.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("تسجيل الخروج من الحساب", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        }
    }

    // Edit Profile Modal Dialog
    if (showEditProfileDialog) {
        var tempName by remember { mutableStateOf(displayName) }
        var tempBio by remember { mutableStateOf(userBio) }

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = { Text("تعديل الملف الشخصي", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = tempName,
                        onValueChange = { tempName = it },
                        label = { Text("الاسم الشخصي / المعرف") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tempBio,
                        onValueChange = { tempBio = it },
                        label = { Text("الوصف التعريفي (Bio)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (tempName.isNotBlank()) displayName = tempName
                        userBio = tempBio
                        showEditProfileDialog = false
                    }
                ) {
                    Text("حفظ التغييرات")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun ProfileStatItem(number: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = number, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
    }
}
