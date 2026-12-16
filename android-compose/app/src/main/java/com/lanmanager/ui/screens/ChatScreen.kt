package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.model.UserRole
import com.lanmanager.model.UserSession
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CommunityMessage(
    val id: String = System.currentTimeMillis().toString(),
    val senderName: String,
    val senderRole: String,
    val text: String,
    val channel: String = "general",
    val timestamp: String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()),
    val isAlert: Boolean = false
)

data class NetworkCommunityPost(
    val id: String = System.currentTimeMillis().toString(),
    val author: String,
    val role: String,
    val text: String,
    val tag: String = "ملاحظة صيانة",
    val timestamp: String = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date()),
    var likesCount: Int = 2,
    var isVerified: Boolean = false
)

@Composable
fun ChatScreen(
    session: UserSession
) {
    val scope = rememberCoroutineScope()
    val chatListState = rememberLazyListState()
    val postsListState = rememberLazyListState()

    var activeTab by remember { mutableStateOf(0) } // 0: Chat Channels, 1: Posts & Field Notes
    var selectedChannel by remember { mutableStateOf("general") }
    var inputMessage by remember { mutableStateOf("") }

    // New Post State
    var newPostContent by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf("ملاحظة صيانة") }
    var showAddPostForm by remember { mutableStateOf(false) }

    val channels = listOf(
        Pair("general", "قناة شبكتي العامة (الرئيسية)"),
        Pair("maintenance", "فريق الصيانة الميدانية"),
        Pair("alerts", "تنبيهات وأعطال الشبكة")
    )

    val postTags = listOf("ملاحظة صيانة", "إصلاح عطل", "ترقية شبكة", "تنبيه ميداني", "تقرير راوتر")

    // Seeded community chat messages
    val messages = remember {
        mutableStateListOf(
            CommunityMessage(
                id = "1",
                senderName = "مسؤول النظام (admin)",
                senderRole = "مدير الشبكة",
                text = "مرحباً بكم في مجتمع شبكتي! هنا يمكن لجميع الفنيين ومسؤولي الشبكات تبادل التنبيهات وحلول الأعطال وملاحظات الصيانة.",
                channel = "general",
                timestamp = "09:30"
            ),
            CommunityMessage(
                id = "2",
                senderName = "مهندس أحمد (tech01)",
                senderRole = "فني شبكات",
                text = "تم فحص واجهات السويتش الرئيسي في الطابق الثاني وجميع خطوط الـ Fiber تعمل بحالة ممتازة.",
                channel = "general",
                timestamp = "09:45"
            ),
            CommunityMessage(
                id = "3",
                senderName = "مراقب الأنظمة الآلي",
                senderRole = "نظام المراقبة",
                text = "تنبيه: تم تسجيل دخول جهاز راوتر MikroTik بنجاح واستقرار فحص الـ Ping.",
                channel = "alerts",
                timestamp = "10:00",
                isAlert = true
            ),
            CommunityMessage(
                id = "4",
                senderName = "فني الدعم (tech02)",
                senderRole = "فني صيانة",
                text = "يرجى من فنيي الصيانة مراجعة قناع الشبكة (Subnet) الجديدة قبل إجراء أي مسح إضافي.",
                channel = "maintenance",
                timestamp = "10:15"
            )
        )
    }

    // Seeded field posts and maintenance notes
    val communityPosts = remember {
        mutableStateListOf(
            NetworkCommunityPost(
                id = "p1",
                author = "المهندس راضي العيزري",
                role = "مسؤول هندسة الشبكات",
                text = "تم ضبط إعدادات جدار الحماية (Firewall) وخاصية DHCP Snooping على سويتش التوزيع الرئيسي لمنع هجمات الـ Rogue DHCP تماماً.",
                tag = "ترقية شبكة",
                timestamp = "اليوم 09:15",
                likesCount = 9,
                isVerified = true
            ),
            NetworkCommunityPost(
                id = "p2",
                author = "فني الصيانة (tech01)",
                role = "فني ميداني",
                text = "ملاحظة ميدانية: تم استبدال رأس كابل الشبكة Cat6 الخاص بكاميرا البوابة الخارجية وجدول الـ Ping مستقر الآن 1ms دون فقدان حزم.",
                tag = "ملاحظة صيانة",
                timestamp = "اليوم 08:40",
                likesCount = 5,
                isVerified = true
            ),
            NetworkCommunityPost(
                id = "p3",
                author = "مسؤول المراقبة",
                role = "مراقب الأنظمة",
                text = "يرجى العلم بأنه سيتم إجراء إعادة تمهيد سريعة لواجهة ether2 بعد منتصف الليل لمدة دقيقة واحدة لفحص جودة الكابل.",
                tag = "تنبيه ميداني",
                timestamp = "أمس 18:20",
                likesCount = 4,
                isVerified = false
            )
        )
    }

    val activeChannelMessages = messages.filter { it.channel == selectedChannel }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Dual Segmented Tabs: 1. Chat Channels | 2. Field Notes & Posts
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Tab 0: Chat
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (activeTab == 0) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { activeTab = 0 }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forum,
                            contentDescription = null,
                            tint = if (activeTab == 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "محادثات وقنوات المجتمع",
                            fontWeight = if (activeTab == 0) FontWeight.Bold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (activeTab == 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Tab 1: Posts & Notes
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (activeTab == 1) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { activeTab = 1 }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Campaign,
                            contentDescription = null,
                            tint = if (activeTab == 1) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "منشورات وملاحظات الصيانة",
                            fontWeight = if (activeTab == 1) FontWeight.Bold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (activeTab == 1) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (activeTab == 0) {
            // ================== TAB 0: CHAT CHANNELS ==================
            // Multi-Network Community Banner
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF10B981)))
                        Text(
                            text = "تواصل مجتمع الشبكات الموحد (Subnets Interconnect)",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "مباشر",
                            color = Color(0xFF047857),
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Channels Selector Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                channels.forEach { (id, name) ->
                    val isSelected = selectedChannel == id
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedChannel = id },
                        label = {
                            Text(
                                text = name,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        leadingIcon = {
                            if (id == "general") {
                                Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(15.dp))
                            } else if (id == "maintenance") {
                                Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(15.dp))
                            } else {
                                Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(15.dp))
                            }
                        },
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            }

            // Messages Feed
            LazyColumn(
                state = chatListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(activeChannelMessages) { msg ->
                    val isSelf = msg.senderName.contains(session.username, ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isSelf) Arrangement.End else Arrangement.Start
                    ) {
                        Card(
                            shape = RoundedCornerShape(
                                topStart = 12.dp,
                                topEnd = 12.dp,
                                bottomStart = if (isSelf) 12.dp else 2.dp,
                                bottomEnd = if (isSelf) 2.dp else 12.dp
                            ),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                            ),
                            border = if (!isSelf) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                            modifier = Modifier.widthIn(max = 300.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = msg.senderName,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelf) Color.White.copy(alpha = 0.95f) else MaterialTheme.colorScheme.primary,
                                            fontSize = 11.sp
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = if (isSelf) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                text = msg.senderRole,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isSelf) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 9.5.sp,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = msg.timestamp,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelf) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp
                                    )
                                }

                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    ),
                                    color = if (isSelf) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Quick Alert Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val quickTexts = listOf(
                    "⚠️ تنبيه صيانة",
                    "✅ تم حل المشكلة",
                    "📶 جودة الإشارة ممتازة",
                    "🔄 جارٍ إعادة تشغيل الراوتر"
                )
                quickTexts.forEach { text ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.clickable { inputMessage = text }
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.5.sp,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Send Input Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = inputMessage,
                    onValueChange = { inputMessage = it },
                    placeholder = { Text("اكتب رسالة إلى $selectedChannel...", fontSize = 11.5.sp) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                )

                IconButton(
                    onClick = {
                        val txt = inputMessage.trim()
                        if (txt.isNotBlank()) {
                            messages.add(
                                CommunityMessage(
                                    senderName = session.username,
                                    senderRole = if (session.role == UserRole.ADMIN) "مدير" else "فني",
                                    text = txt,
                                    channel = selectedChannel
                                )
                            )
                            inputMessage = ""
                            scope.launch {
                                chatListState.animateScrollToItem(messages.size - 1)
                            }
                        }
                    },
                    enabled = inputMessage.isNotBlank(),
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (inputMessage.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.Default.Send,
                        contentDescription = "إرسال",
                        tint = if (inputMessage.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            // ================== TAB 1: FIELD NOTES & MAINTENANCE POSTS ==================
            // Action to create new note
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "سجل الملاحظات والمنشورات الميدانية (${communityPosts.size})",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Button(
                            onClick = { showAddPostForm = !showAddPostForm },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(
                                imageVector = if (showAddPostForm) Icons.Default.Close else Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (showAddPostForm) "إلغاء" else "إضافة ملاحظة", fontSize = 11.sp)
                        }
                    }

                    AnimatedVisibility(visible = showAddPostForm) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Tag selector
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                postTags.forEach { tag ->
                                    val isSelected = selectedTag == tag
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedTag = tag },
                                        label = { Text(tag, fontSize = 10.5.sp) },
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = newPostContent,
                                onValueChange = { newPostContent = it },
                                placeholder = { Text("اكتب تفاصيل الملاحظة الميدانية، فحص الكابلات، أو صيانة الراوتر...", fontSize = 11.5.sp) },
                                maxLines = 3,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    val txt = newPostContent.trim()
                                    if (txt.isNotBlank()) {
                                        communityPosts.add(
                                            0,
                                            NetworkCommunityPost(
                                                author = session.username,
                                                role = if (session.role == UserRole.ADMIN) "مدير الشبكة" else "فني ميداني",
                                                text = txt,
                                                tag = selectedTag
                                            )
                                        )
                                        newPostContent = ""
                                        showAddPostForm = false
                                        scope.launch { postsListState.animateScrollToItem(0) }
                                    }
                                },
                                enabled = newPostContent.isNotBlank(),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().height(36.dp)
                            ) {
                                Text("نشر الملاحظة للفريق الميداني", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Posts & Field Notes LazyColumn
            LazyColumn(
                state = postsListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(communityPosts) { post ->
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
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = post.author.take(1),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(post.author, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, fontSize = 11.5.sp)
                                            if (post.isVerified) {
                                                Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(13.dp))
                                            }
                                        }
                                        Text(post.role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF4F46E5).copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = post.tag,
                                        color = Color(0xFF4F46E5),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Text(
                                text = post.text,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.5.sp
                                )
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(post.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = { post.likesCount++ },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ThumbUp,
                                            contentDescription = "تأكيد",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Text(
                                        text = "${post.likesCount} تأكيد",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
