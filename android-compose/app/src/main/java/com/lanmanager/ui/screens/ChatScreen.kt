package com.lanmanager.ui.screens

import android.util.Log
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
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.lanmanager.model.UserRole
import com.lanmanager.model.UserSession
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CommunityMessage(
    val id: String = "",
    val senderName: String = "",
    val senderRole: String = "",
    val text: String = "",
    val channel: String = "general",
    val timestamp: String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()),
    val isAlert: Boolean = false
)

data class NetworkCommunityPost(
    val id: String = "",
    val author: String = "",
    val role: String = "",
    val text: String = "",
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
    val db = remember { FirebaseFirestore.getInstance() }

    var activeTab by remember { mutableStateOf(0) }
    var selectedChannel by remember { mutableStateOf("general") }
    var inputMessage by remember { mutableStateOf("") }

    var newPostContent by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf("ملاحظة صيانة") }
    var showAddPostForm by remember { mutableStateOf(false) }

    var editingMessage by remember { mutableStateOf<CommunityMessage?>(null) }
    var editingText by remember { mutableStateOf("") }
    var deletingMessage by remember { mutableStateOf<CommunityMessage?>(null) }
    var deletingPost by remember { mutableStateOf<NetworkCommunityPost?>(null) }

    val channels = listOf(
        Pair("general", "قناة شبكتي العامة (الرئيسية)"),
        Pair("maintenance", "فريق الصيانة الميدانية"),
        Pair("alerts", "تنبيهات وأعطال الشبكة")
    )

    val postTags = listOf("ملاحظة صيانة", "إصلاح عطل", "ترقية شبكة", "تنبيه ميداني", "تقرير راوتر")

    val messages = remember { mutableStateListOf<CommunityMessage>() }
    val communityPosts = remember { mutableStateListOf<NetworkCommunityPost>() }

    LaunchedEffect(selectedChannel) {
        messages.clear()
        db.collection("community_messages")
            .whereEqualTo("channel", selectedChannel)
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("Firestore", "Listen failed", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val newMessages = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(CommunityMessage::class.java)?.copy(id = doc.id)
                    }
                    messages.clear()
                    messages.addAll(newMessages)
                }
            }
    }

    LaunchedEffect(Unit) {
        db.collection("community_posts")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("Firestore", "Listen failed", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val newPosts = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(NetworkCommunityPost::class.java)?.copy(id = doc.id)
                    }
                    communityPosts.clear()
                    communityPosts.addAll(newPosts)
                }
            }
    }

    val activeChannelMessages = messages.filter { it.channel == selectedChannel }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (activeTab == 0) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { activeTab = 0 }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 7.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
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

                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (activeTab == 1) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { activeTab = 1 }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 7.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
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

            LazyColumn(
                state = chatListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(activeChannelMessages, key = { it.id }) { msg ->
                    val isSelf = msg.senderName.trim().equals(session.username.trim(), ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isSelf) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        if (isSelf) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        editingMessage = msg
                                        editingText = msg.text
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "تعديل",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { deletingMessage = msg },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "حذف",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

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
                            modifier = Modifier.widthIn(max = 280.dp)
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
                                            text = if (isSelf) "أنت" else msg.senderName,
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
                        .height(56.dp)
                )

                IconButton(
                    onClick = {
                        val txt = inputMessage.trim()
                        if (txt.isNotBlank()) {
                            val newMessage = CommunityMessage(
                                senderName = session.username,
                                senderRole = if (session.role == UserRole.ADMIN) "مدير" else "فني",
                                text = txt,
                                channel = selectedChannel
                            )
                            db.collection("community_messages").add(newMessage)
                            inputMessage = ""
                            scope.launch {
                                chatListState.animateScrollToItem(messages.size - 1)
                            }
                        }
                    },
                    enabled = inputMessage.isNotBlank(),
                    modifier = Modifier
                        .size(56.dp)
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
                                        val newPost = NetworkCommunityPost(
                                            author = session.username,
                                            role = if (session.role == UserRole.ADMIN) "مدير الشبكة" else "فني ميداني",
                                            text = txt,
                                            tag = selectedTag
                                        )
                                        db.collection("community_posts").add(newPost)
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

            LazyColumn(
                state = postsListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(communityPosts, key = { it.id }) { post ->
                    val isMyPost = post.author.trim().equals(session.username.trim(), ignoreCase = true)
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isMyPost) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, if (isMyPost) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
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
                                            Text(if (isMyPost) "أنت" else post.author, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, fontSize = 11.5.sp)
                                            if (post.isVerified) {
                                                Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(13.dp))
                                            }
                                        }
                                        Text(post.role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (isMyPost) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = "منشورك",
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 9.5.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingPost = post },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "حذف المنشور",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(14.dp)
                                            )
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
                                        onClick = {
                                            val updatedPost = post.copy(likesCount = post.likesCount + 1)
                                            db.collection("community_posts").document(post.id).set(updatedPost)
                                        },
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

    // نافذة تعديل الرسالة
    editingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("تعديل الرسالة", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    label = { Text("نص الرسالة") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val newText = editingText.trim()
                    if (newText.isNotBlank() && msg.id.isNotBlank()) {
                        try {
                            db.collection("community_messages").document(msg.id).update("text", newText)
                        } catch (e: Exception) {
                            Log.e("Firestore", "Update failed", e)
                        }
                    }
                    editingMessage = null
                }) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("إلغاء") }
            }
        )
    }

    // تأكيد حذف الرسالة
    deletingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { deletingMessage = null },
            title = { Text("حذف الرسالة", fontWeight = FontWeight.Bold) },
            text = { Text("هل أنت متأكد من حذف هذه الرسالة؟") },
            confirmButton = {
                Button(
                    onClick = {
                        if (msg.id.isNotBlank()) {
                            try {
                                db.collection("community_messages").document(msg.id).delete()
                            } catch (e: Exception) {
                                Log.e("Firestore", "Delete failed", e)
                            }
                        }
                        deletingMessage = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingMessage = null }) { Text("إلغاء") }
            }
        )
    }

    // تأكيد حذف المنشور
    deletingPost?.let { post ->
        AlertDialog(
            onDismissRequest = { deletingPost = null },
            title = { Text("حذف المنشور", fontWeight = FontWeight.Bold) },
            text = { Text("هل أنت متأكد من حذف هذا المنشور؟") },
            confirmButton = {
                Button(
                    onClick = {
                        if (post.id.isNotBlank()) {
                            try {
                                db.collection("community_posts").document(post.id).delete()
                            } catch (e: Exception) {
                                Log.e("Firestore", "Delete failed", e)
                            }
                        }
                        deletingPost = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPost = null }) { Text("إلغاء") }
            }
        )
    }
} 
