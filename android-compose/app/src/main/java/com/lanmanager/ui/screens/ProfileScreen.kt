package com.lanmanager.ui.screens

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.DetailInfoRow
import com.lanmanager.ui.components.LiveConnectionBadge
import com.lanmanager.ui.theme.BrandTheme
import com.lanmanager.utils.MediaUtils

@Composable
fun ProfileScreen(
    session: UserSession,
    devices: List<NetworkDevice>,
    onLogout: () -> Unit,
    initialDisplayName: String = "",
    onDisplayNameChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val db = remember { FirebaseFirestore.getInstance() }
    val sem = BrandTheme.colors
    val userId = remember(session.username) { StableIdentity.getStableUserId(context, session.username) }
    var authUid by remember { mutableStateOf(StableIdentity.getCurrentAuthUid()) }
    val isAdmin = session.role == UserRole.ADMIN

    var displayName by remember(session.username) {
        mutableStateOf(
            initialDisplayName.ifBlank {
                LocalStorage.getDisplayName(context, session.username) ?: session.username
            }
        )
    }
    var userBio by remember(session.username) {
        mutableStateOf(LocalStorage.getUserBio(context, session.username))
    }
    var hasLocalProfileEdit by remember(session.username) { mutableStateOf(false) }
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
                if (!hasLocalProfileEdit && dName.isNotBlank()) {
                    displayName = dName
                    onDisplayNameChanged(dName)
                }
                if (!hasLocalProfileEdit) {
                    userBio = bio
                }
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
    val avatarBitmap = remember(profileImageBase64) {
        MediaUtils.decodeBase64BitmapSafe(profileImageBase64)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Executive Profile Header Card
        AppCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Gradient Cover with subtle abstract geometric rings (no ghost watermark text)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(sem.heroStart, sem.heroMid, sem.heroEnd)
                            )
                        )
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.08f),
                            radius = size.height * 0.95f,
                            center = Offset(size.width * 0.14f, size.height * 0.1f)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.06f),
                            radius = size.height * 0.7f,
                            center = Offset(size.width * 0.88f, size.height * 0.95f)
                        )
                    }
                    LiveConnectionBadge(
                        isOnline = true,
                        onlineLabel = "نشط الآن",
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Overlapping Circular Avatar with Camera Shortcut Badge
                    Box(
                        modifier = Modifier
                            .offset(y = (-36).dp)
                            .size(84.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .border(4.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .clickable {
                                    imagePickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarBitmap != null) {
                                Image(
                                    bitmap = avatarBitmap.asImageBitmap(),
                                    contentDescription = "الصورة الشخصية",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text(
                                    text = displayName.trim().take(2).uppercase().ifBlank { "م" },
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 26.sp
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .size(28.dp)
                                .align(Alignment.BottomEnd)
                                .clickable {
                                    imagePickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.PhotoCamera,
                                    contentDescription = "تغيير الصورة",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.offset(y = (-24).dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = displayName,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isAdmin) "مسؤول الشبكة · صلاحيات كاملة" else "فني معتمد · متابعة وصيانة الأجهزة",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (userBio.isNotBlank()) {
                            Text(
                                text = userBio,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 4.dp, start = 8.dp, end = 8.dp)
                            )
                        }
                    }

                    // Action Buttons Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = (-10).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showEditProfileDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تعديل الملف", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                imagePickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تغيير الصورة", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    // Stats Strip with clean vertical hairlines
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProfileStatItem(number = "$myPostsCount", label = "ملاحظات")
                        ProfileStatDivider()
                        ProfileStatItem(number = "${devices.size}", label = "مسجلة")
                        ProfileStatDivider()
                        ProfileStatItem(number = "$onlineCount", label = "متصلة")
                        ProfileStatDivider()
                        ProfileStatItem(number = "$networkActivity%", label = "النشاط")
                    }
                }
            }
        }

        // Account Details Card
        AppCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "معلومات الحساب",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                DetailInfoRow("اسم المستخدم", session.username, monospace = true)
                DetailInfoRow("الصلاحية", if (isAdmin) "مسؤول النظام" else "عامل شبكة")
                DetailInfoRow("معرف الحساب", userId.take(14) + "…", monospace = true)
            }
        }

        // Logout Button
        OutlinedButton(
            onClick = onLogout,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("تسجيل الخروج من الحساب", fontWeight = FontWeight.Bold)
        }
    }

    if (showEditProfileDialog) {
        var tempName by remember { mutableStateOf(displayName) }
        var tempBio by remember { mutableStateOf(userBio) }

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = {
                Text(
                    "تعديل الملف الشخصي",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = tempName,
                        onValueChange = { tempName = it },
                        label = { Text("الاسم الشخصي / المعرف") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tempBio,
                        onValueChange = { tempBio = it },
                        label = { Text("الوصف التعريفي (Bio)") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(10.dp),
                    onClick = {
                        val cleanName = tempName.trim()
                        val cleanBio = tempBio.trim()
                        if (cleanName.isNotBlank()) {
                            hasLocalProfileEdit = true
                            displayName = cleanName
                            userBio = cleanBio
                            LocalStorage.saveDisplayName(context, session.username, cleanName)
                            LocalStorage.saveUserBio(context, session.username, cleanBio)
                            onDisplayNameChanged(cleanName)
                            StableIdentity.ensureFirebaseAuth { uid ->
                                if (!uid.isNullOrBlank()) authUid = uid
                                val payload = hashMapOf<String, Any?>(
                                    "displayName" to cleanName,
                                    "bio" to cleanBio,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                                (uid ?: authUid)?.let { payload["ownerUid"] = it }
                                db.collection("users").document(userId)
                                    .set(payload, SetOptions.merge())
                                    .addOnFailureListener { e ->
                                        Log.e("Profile", "Name/bio save failed", e)
                                    }
                            }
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
        Text(
            text = number,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfileStatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}
