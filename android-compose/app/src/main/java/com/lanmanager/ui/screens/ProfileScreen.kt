package com.lanmanager.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.lanmanager.data.LocalStorage
import com.lanmanager.data.StableIdentity
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import com.lanmanager.model.UserRole
import com.lanmanager.model.UserSession
import com.lanmanager.utils.MediaUtils

@Composable
fun ProfileScreen(
    session: UserSession,
    devices: List<NetworkDevice>,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { FirebaseFirestore.getInstance() }
    val userId = remember(session.username) { StableIdentity.getStableUserId(context, session.username) }
    var authUid by remember { mutableStateOf(StableIdentity.getCurrentAuthUid()) }
    val isAdmin = session.role == UserRole.ADMIN

    var displayName by remember { mutableStateOf(session.username) }
    var userBio by remember { mutableStateOf("") }
    var profileImageBase64 by remember { mutableStateOf<String?>(null) }
    var myPostsCount by remember { mutableStateOf(0) }
    var showEditProfileDialog by remember { mutableStateOf(false) }

    LaunchedEffect(userId) {
        StableIdentity.ensureFirebaseAuth { uid ->
            authUid = uid
            StableIdentity.ensureAndMigrateProfile(
                db = db,
                context = context,
                username = session.username,
                authUid = uid
            ) { dName, bio, avatar ->
                displayName = dName
                userBio = bio
                profileImageBase64 = avatar
            }
        }
    }

    LaunchedEffect(displayName) {
        db.collection("community_posts")
            .whereEqualTo("author", displayName)
            .addSnapshotListener { snapshot, _ ->
                myPostsCount = snapshot?.size() ?: 0
            }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val base64 = MediaUtils.compressImageUriToBase64(context, uri, maxDimension = 360, initialQuality = 60)
            if (base64 != null) {
                profileImageBase64 = base64
                val payload = hashMapOf<String, Any?>(
                    "displayName" to displayName,
                    "bio" to userBio,
                    "profileImageBase64" to base64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                authUid?.let { payload["ownerUid"] = it }
                db.collection("users").document(userId)
                    .set(payload, SetOptions.merge())
                    .addOnFailureListener { e -> Log.e("Profile", "Image save failed", e) }
            }
        }
    }

    val onlineCount = devices.count { it.status == DeviceStatus.ONLINE }
    val totalCount = devices.size
    val networkActivity = if (totalCount > 0) (onlineCount * 100 / totalCount) else 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF1E1B4B), Color(0xFF3B82F6), Color(0xFF06B6D4))
                            )
                        )
                ) {
                    Text(
                        text = "LAN MANAGER PRO",
                        color = Color.White.copy(alpha = 0.2f),
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 6.dp)
                    )
                }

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
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                val avatarBitmap = remember(profileImageBase64) {
                                    MediaUtils.decodeBase64BitmapSafe(profileImageBase64)
                                }
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap.asImageBitmap(),
                                        contentDescription = "Profile Image",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Text(
                                        text = displayName.take(2).uppercase(),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )
                                }
                            }

                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = displayName,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium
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

                    OutlinedButton(
                        onClick = { imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(36.dp)
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تغيير الصورة الشخصية", fontSize = 12.sp)
                    }

                    if (userBio.isNotEmpty()) {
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
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        ProfileStatItem(number = "$myPostsCount", label = "ملاحظات")
                        ProfileStatItem(number = "${devices.size}", label = "أجهزة مسجلة")
                        ProfileStatItem(number = "$onlineCount", label = "أجهزة متصلة")
                        ProfileStatItem(number = "$networkActivity%", label = "نشاط الشبكة")
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onLogout,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth().height(42.dp)
        ) {
            Icon(Icons.Default.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("تسجيل الخروج من الحساب", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        }
    }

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
                        if (tempName.isNotBlank()) {
                            displayName = tempName
                            userBio = tempBio
                            val payload = hashMapOf<String, Any?>(
                                "displayName" to tempName,
                                "bio" to tempBio,
                                "profileImageBase64" to profileImageBase64,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            authUid?.let { payload["ownerUid"] = it }
                            db.collection("users").document(userId)
                                .set(payload, SetOptions.merge())
                        }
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
