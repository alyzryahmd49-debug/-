package com.lanmanager.ui.screens

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.lanmanager.data.LocalStorage
import com.lanmanager.data.StableIdentity
import com.lanmanager.model.UserRole
import com.lanmanager.model.UserSession
import com.lanmanager.ui.theme.BrandTheme
import com.lanmanager.utils.MediaUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TWO_HOURS_MS = 2L * 60L * 60L * 1000L

data class CommunityMessage(
    val id: String = "",
    val senderName: String = "",
    val senderRole: String = "",
    val text: String = "",
    val channel: String = "general",
    val timestamp: String = SimpleDateFormat("HH:mm", Locale.US).format(Date()),
    val createdAt: Long = 0L,
    val createdAtServerMs: Long = 0L,
    val isEdited: Boolean = false,
    val editedAt: Long = 0L,
    val isAlert: Boolean = false,
    val senderId: String = "",
    val senderUserId: String = "",
    val senderAuthUid: String = "",
    val senderAndroidId: String = "",
    val senderAvatarBase64: String? = null,
    val replyToId: String? = null,
    val replyToSender: String? = null,
    val replyToText: String? = null,
    val attachmentType: String? = null, // "image" | "audio" | "file"
    val attachmentName: String? = null,
    val attachmentBase64: String? = null,
    val audioDurationSec: Int = 0,
    val hasPendingWrites: Boolean = false,
    val deliveredTo: List<String> = emptyList(),
    val readBy: List<String> = emptyList()
) {
    /**
     * Authoritative chronological timestamp preferring Firestore server UTC time
     * so devices with skewed clocks always interleave messages in true send order.
     */
    val effectiveTimestampMs: Long
        get() = if (createdAtServerMs > 0L) createdAtServerMs else createdAt
}

private enum class MessageDeliveryStatus {
    NOT_SENT,   // Pending server write or failed (no checkmark)
    SENT,       // Confirmed by Firestore server (1 checkmark)
    DELIVERED,  // Reached recipient device (2 gray/white checkmarks)
    READ        // Opened/read by recipient (2 blue checkmarks)
}

data class NetworkCommunityPost(
    val id: String = "",
    val author: String = "",
    val authorId: String = "",
    val authorUserId: String = "",
    val authorAuthUid: String = "",
    val authorAndroidId: String = "",
    val authorAvatarBase64: String? = null,
    val role: String = "",
    val text: String = "",
    val tag: String = "ملاحظة صيانة",
    val timestamp: String = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date()),
    val createdAt: Long = 0L,
    val likesCount: Int = 0,
    val isVerified: Boolean = false,
    val attachmentType: String? = null,
    val attachmentName: String? = null,
    val attachmentBase64: String? = null,
    val audioDurationSec: Int = 0
)

private data class PublicUserProfile(
    val userId: String = "",
    val displayName: String = "",
    val profileImageBase64: String? = null,
    val lastSeenAt: Long = 0L,
    val isOnline: Boolean = false,
    val typingInChannel: String = "",
    val typingAt: Long = 0L
)

private data class PendingAttachment(
    val type: String, // "image" | "audio" | "file"
    val name: String,
    val base64: String,
    val durationSec: Int = 0
)

private fun saveBase64AttachmentToDownloads(
    context: Context,
    fileName: String,
    base64: String
): Result<String> {
    return runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        if (bytes.isEmpty()) throw Exception("المرفق فارغ")
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_").ifBlank { "attachment" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Shabakati")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("تعذر إنشاء الملف")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "تم حفظ الملف في التنزيلات/Shabakati/$safeName"
        } else {
            val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Shabakati")
            if (!outDir.exists()) outDir.mkdirs()
            val outFile = File(outDir, safeName)
            FileOutputStream(outFile).use { it.write(bytes) }
            "تم حفظ الملف: ${outFile.name}"
        }
    }
}

private fun docToCommunityMessage(
    id: String,
    map: Map<String, Any>?,
    hasPendingWrites: Boolean = false,
    createdAtServerMs: Long = 0L
): CommunityMessage? {
    if (map == null) return null
    return runCatching {
        CommunityMessage(
            id = id,
            senderName = (map["senderName"] as? String).orEmpty(),
            senderRole = (map["senderRole"] as? String).orEmpty(),
            text = (map["text"] as? String).orEmpty(),
            channel = (map["channel"] as? String) ?: "general",
            timestamp = (map["timestamp"] as? String).orEmpty(),
            createdAt = (map["createdAt"] as? Number)?.toLong() ?: 0L,
            createdAtServerMs = createdAtServerMs,
            isEdited = (map["isEdited"] as? Boolean) ?: false,
            editedAt = (map["editedAt"] as? Number)?.toLong() ?: 0L,
            isAlert = (map["isAlert"] as? Boolean) ?: false,
            senderId = (map["senderId"] as? String).orEmpty(),
            senderUserId = (map["senderUserId"] as? String).orEmpty(),
            senderAuthUid = (map["senderAuthUid"] as? String).orEmpty(),
            senderAndroidId = (map["senderAndroidId"] as? String).orEmpty(),
            senderAvatarBase64 = map["senderAvatarBase64"] as? String,
            replyToId = map["replyToId"] as? String,
            replyToSender = map["replyToSender"] as? String,
            replyToText = map["replyToText"] as? String,
            attachmentType = map["attachmentType"] as? String,
            attachmentName = map["attachmentName"] as? String,
            attachmentBase64 = map["attachmentBase64"] as? String,
            audioDurationSec = (map["audioDurationSec"] as? Number)?.toInt() ?: 0,
            hasPendingWrites = hasPendingWrites,
            deliveredTo = (map["deliveredTo"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
            readBy = (map["readBy"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        )
    }.getOrNull()
}

private fun docToCommunityPost(id: String, map: Map<String, Any>?): NetworkCommunityPost? {
    if (map == null) return null
    return runCatching {
        NetworkCommunityPost(
            id = id,
            author = (map["author"] as? String).orEmpty(),
            authorId = (map["authorId"] as? String).orEmpty(),
            authorUserId = (map["authorUserId"] as? String).orEmpty(),
            authorAuthUid = (map["authorAuthUid"] as? String).orEmpty(),
            authorAndroidId = (map["authorAndroidId"] as? String).orEmpty(),
            authorAvatarBase64 = map["authorAvatarBase64"] as? String,
            role = (map["role"] as? String).orEmpty(),
            text = (map["text"] as? String).orEmpty(),
            tag = (map["tag"] as? String) ?: "ملاحظة صيانة",
            timestamp = (map["timestamp"] as? String).orEmpty(),
            createdAt = (map["createdAt"] as? Number)?.toLong() ?: 0L,
            likesCount = (map["likesCount"] as? Number)?.toInt() ?: 0,
            isVerified = (map["isVerified"] as? Boolean) ?: false,
            attachmentType = map["attachmentType"] as? String,
            attachmentName = map["attachmentName"] as? String,
            attachmentBase64 = map["attachmentBase64"] as? String,
            audioDurationSec = (map["audioDurationSec"] as? Number)?.toInt() ?: 0
        )
    }.getOrNull()
}

@Composable
fun ChatScreen(
    session: UserSession,
    initialDisplayName: String = "",
    onMarkCommunityRead: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val chatListState = rememberLazyListState()
    val postsListState = rememberLazyListState()
    val db = remember { FirebaseFirestore.getInstance() }
    val deviceId = remember { LocalStorage.getDeviceId(context) }
    val androidDeviceId = remember { StableIdentity.getStableDeviceId(context) }
    val userId = remember(session.username) { StableIdentity.getStableUserId(context, session.username) }
    val legacyUserId = remember(session.username) { StableIdentity.getLegacyUserId(context, session.username) }
    var currentAuthUid by remember { mutableStateOf(StableIdentity.getCurrentAuthUid()) }
    LaunchedEffect(Unit) {
        StableIdentity.ensureFirebaseAuth { uid -> currentAuthUid = uid }
    }

    var currentDisplayName by remember(session.username) {
        mutableStateOf(
            initialDisplayName.ifBlank {
                LocalStorage.getDisplayName(context, session.username) ?: session.username
            }
        )
    }
    var currentAvatarBase64 by remember { mutableStateOf<String?>(null) }

    // Cache of public user profiles (displayName, avatar, online, lastSeen, typing)
    val usersMap = remember { mutableStateMapOf<String, PublicUserProfile>() }

    var activeTab by remember { mutableStateOf(0) } // 0 = Chat, 1 = Posts
    var selectedChannel by remember { mutableStateOf("general") }
    var inputMessage by remember { mutableStateOf("") }
    var replyingToMessage by remember { mutableStateOf<CommunityMessage?>(null) }
    var pendingChatAttachment by remember { mutableStateOf<PendingAttachment?>(null) }
    var showChatAttachMenu by remember { mutableStateOf(false) }

    var newPostContent by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf("ملاحظة صيانة") }
    var showAddPostForm by remember { mutableStateOf(false) }
    var pendingPostAttachment by remember { mutableStateOf<PendingAttachment?>(null) }
    var showPostAttachMenu by remember { mutableStateOf(false) }

    // Dialog states
    var selectedOwnMessage by remember { mutableStateOf<CommunityMessage?>(null) }
    var editingMessage by remember { mutableStateOf<CommunityMessage?>(null) }
    var editingText by remember { mutableStateOf("") }
    var deletingMessage by remember { mutableStateOf<CommunityMessage?>(null) }
    var deletingPost by remember { mutableStateOf<NetworkCommunityPost?>(null) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    var viewingUserProfile by remember { mutableStateOf<PublicUserProfile?>(null) }
    var previewImageBase64 by remember { mutableStateOf<String?>(null) }
    var noticeBanner by remember { mutableStateOf<String?>(null) }
    var isSending by remember { mutableStateOf(false) }

    // Track local-only clear state per channel (server cutoff + exact cleared message IDs)
    var clearedAtMs by remember(selectedChannel) {
        mutableStateOf(LocalStorage.getChatClearedAt(context, selectedChannel))
    }
    var clearedMessageIds by remember(selectedChannel) {
        mutableStateOf(LocalStorage.getChatClearedIds(context, selectedChannel))
    }

    // Voice recording state
    var recordingTarget by remember { mutableStateOf<String?>(null) } // "chat" | "post" | null
    var recordingSeconds by remember { mutableStateOf(0) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }

    // Voice playback state
    var playingAudioId by remember { mutableStateOf<String?>(null) }
    var activeMediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    // Clear unread badge on open
    LaunchedEffect(activeTab, selectedChannel) {
        onMarkCommunityRead()
        val now = System.currentTimeMillis()
        LocalStorage.saveLastReadChatAt(context, now)
        if (activeTab == 1) LocalStorage.saveLastReadPostAt(context, now)
    }

    // Auto-dismiss transient notice banner
    LaunchedEffect(noticeBanner) {
        if (noticeBanner != null) {
            delay(3200)
            noticeBanner = null
        }
    }

    // Load current user profile + subscribe to public profiles for avatars/presence/typing
    DisposableEffect(userId) {
        val reg = db.collection("users").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            runCatching {
                snapshot.documents.forEach { doc ->
                    val profile = PublicUserProfile(
                        userId = doc.id,
                        displayName = doc.getString("displayName") ?: doc.id.substringBefore("_"),
                        profileImageBase64 = doc.getString("profileImageBase64"),
                        lastSeenAt = doc.getLong("lastSeenAt") ?: 0L,
                        isOnline = doc.getBoolean("isOnline") ?: false,
                        typingInChannel = doc.getString("typingInChannel").orEmpty(),
                        typingAt = doc.getLong("typingAt") ?: 0L
                    )
                    usersMap[doc.id] = profile
                    if (doc.id == userId) {
                        val remoteName = doc.getString("displayName")?.takeIf { it.isNotBlank() }
                        if (remoteName != null) {
                            currentDisplayName = remoteName
                            LocalStorage.saveDisplayName(context, session.username, remoteName)
                        }
                        currentAvatarBase64 = doc.getString("profileImageBase64")
                    }
                }
            }
        }
        onDispose { reg.remove() }
    }

    // Mark current user online while in chat screen & refresh heartbeat (never overwrite displayName!)
    LaunchedEffect(userId, currentAuthUid) {
        while (true) {
            runCatching {
                val updates = hashMapOf<String, Any>(
                    "isOnline" to true,
                    "lastSeenAt" to System.currentTimeMillis(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                currentAuthUid?.let { updates["ownerUid"] = it }
                db.collection("users").document(userId).set(updates, SetOptions.merge())
            }
            delay(45_000L)
        }
    }

    // Typing indicator writer (debounced)
    LaunchedEffect(inputMessage, selectedChannel, activeTab, currentAuthUid) {
        val clearTypingPayload = hashMapOf<String, Any>(
            "typingInChannel" to "",
            "typingAt" to 0L
        )
        currentAuthUid?.let { clearTypingPayload["ownerUid"] = it }
        if (activeTab == 0 && inputMessage.isNotBlank()) {
            runCatching {
                val typingPayload = hashMapOf<String, Any>(
                    "typingInChannel" to selectedChannel,
                    "typingAt" to System.currentTimeMillis()
                )
                currentAuthUid?.let { typingPayload["ownerUid"] = it }
                db.collection("users").document(userId).set(typingPayload, SetOptions.merge())
            }
            delay(2_600L)
            runCatching {
                db.collection("users").document(userId).set(clearTypingPayload, SetOptions.merge())
            }
        } else {
            runCatching {
                db.collection("users").document(userId).set(clearTypingPayload, SetOptions.merge())
            }
        }
    }

    // Recording timer
    LaunchedEffect(recordingTarget) {
        if (recordingTarget != null) {
            recordingSeconds = 0
            while (recordingTarget != null && recordingSeconds < 60) {
                delay(1000L)
                recordingSeconds += 1
            }
        }
    }

    // Cleanup media players/recorders on leaving screen
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                activeMediaPlayer?.stop()
                activeMediaPlayer?.release()
                activeMediaPlayer = null
            }
            runCatching {
                mediaRecorder?.stop()
                mediaRecorder?.release()
                mediaRecorder = null
            }
            runCatching {
                val clearPayload = hashMapOf<String, Any>(
                    "typingInChannel" to "",
                    "typingAt" to 0L
                )
                StableIdentity.getCurrentAuthUid()?.let { clearPayload["ownerUid"] = it }
                db.collection("users").document(userId).set(clearPayload, SetOptions.merge())
            }
        }
    }

    fun stopAudioPlayback() {
        runCatching {
            activeMediaPlayer?.stop()
            activeMediaPlayer?.release()
        }
        activeMediaPlayer = null
        playingAudioId = null
    }

    fun togglePlayAudio(itemId: String, base64: String) {
        if (playingAudioId == itemId) {
            stopAudioPlayback()
            return
        }
        stopAudioPlayback()
        runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            if (bytes.isEmpty()) throw Exception("تسجيل صوتي فارغ")
            val tempFile = File(context.cacheDir, "play_${itemId.hashCode()}.m4a")
            FileOutputStream(tempFile).use { it.write(bytes) }
            val mp = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
                setOnCompletionListener {
                    playingAudioId = null
                    runCatching { release() }
                    activeMediaPlayer = null
                }
                setOnErrorListener { _, _, _ ->
                    playingAudioId = null
                    runCatching { release() }
                    activeMediaPlayer = null
                    noticeBanner = "تعذر تشغيل المقطع الصوتي"
                    true
                }
                start()
            }
            activeMediaPlayer = mp
            playingAudioId = itemId
        }.onFailure {
            noticeBanner = "تعذر تشغيل المقطع الصوتي"
        }
    }

    fun startVoiceRecording(target: String) {
        runCatching {
            stopAudioPlayback()
            val outFile = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(32_000)
                setAudioSamplingRate(16_000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            recordingFile = outFile
            recordingTarget = target
        }.onFailure {
            noticeBanner = "تعذر بدء التسجيل الصوتي، تأكد من إذن الميكروفون"
            recordingTarget = null
        }
    }

    fun cancelVoiceRecording() {
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        runCatching { recordingFile?.delete() }
        recordingFile = null
        recordingTarget = null
        recordingSeconds = 0
    }

    fun finishVoiceRecording() {
        val target = recordingTarget
        val file = recordingFile
        val duration = recordingSeconds.coerceAtLeast(1)
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        recordingTarget = null
        recordingSeconds = 0

        if (file == null || !file.exists()) {
            noticeBanner = "لم يتم حفظ التسجيل الصوتي"
            return
        }

        val bytes = runCatching { file.readBytes() }.getOrNull()
        runCatching { file.delete() }
        recordingFile = null

        if (bytes == null || bytes.isEmpty()) {
            noticeBanner = "التسجيل الصوتي فارغ"
            return
        }
        val b64 = MediaUtils.encodeFileBytesToBase64(bytes)
        if (b64 == null) {
            noticeBanner = "التسجيل طويل جداً، يرجى إرسال مقطع أقصر"
            return
        }
        val attachment = PendingAttachment(
            type = "audio",
            name = "رسالة صوتية (${MediaUtils.formatDuration(duration)})",
            base64 = b64,
            durationSec = duration
        )
        if (target == "post") pendingPostAttachment = attachment
        else pendingChatAttachment = attachment
    }

    // Activity Result Launchers for permissions, images, and files
    var pendingRecordTarget by remember { mutableStateOf("chat") }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecording(pendingRecordTarget)
        else noticeBanner = "يرجى منح إذن الميكروفون لتسجيل الرسائل الصوتية"
    }

    fun requestOrStartRecording(target: String) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startVoiceRecording(target)
        } else {
            pendingRecordTarget = target
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val chatImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val b64 = MediaUtils.compressImageUriToBase64(context, uri, maxDimension = 720, initialQuality = 55)
            if (b64 != null) {
                pendingChatAttachment = PendingAttachment("image", "صورة مرفقة", b64)
            } else {
                noticeBanner = "تعذر ضغط أو قراءة الصورة"
            }
        }
    }

    val chatFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            MediaUtils.readSmallFileToBase64(context, uri)
                .onSuccess { (name, b64) -> pendingChatAttachment = PendingAttachment("file", name, b64) }
                .onFailure { noticeBanner = it.message ?: "تعذر إرفاق الملف" }
        }
    }

    val postImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val b64 = MediaUtils.compressImageUriToBase64(context, uri, maxDimension = 720, initialQuality = 55)
            if (b64 != null) {
                pendingPostAttachment = PendingAttachment("image", "صورة مرفقة", b64)
            } else {
                noticeBanner = "تعذر ضغط أو قراءة الصورة"
            }
        }
    }

    val postFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            MediaUtils.readSmallFileToBase64(context, uri)
                .onSuccess { (name, b64) -> pendingPostAttachment = PendingAttachment("file", name, b64) }
                .onFailure { noticeBanner = it.message ?: "تعذر إرفاق الملف" }
        }
    }

    val channels = listOf(
        Triple("general", "العامة", Icons.Default.Groups),
        Triple("maintenance", "الصيانة", Icons.Default.Build),
        Triple("alerts", "التنبيهات", Icons.Default.NotificationsActive)
    )

    val postTags = listOf("ملاحظة صيانة", "إصلاح عطل", "ترقية شبكة", "تنبيه ميداني", "تقرير راوتر")

    val messages = remember { mutableStateListOf<CommunityMessage>() }
    val communityPosts = remember { mutableStateListOf<NetworkCommunityPost>() }
    val failedMessageIds = remember { mutableStateMapOf<String, Boolean>() }
    val readReceiptSentIds = remember { mutableSetOf<String>() }
    val deliveredReceiptSentIds = remember { mutableSetOf<String>() }

    // Subscribe to selected channel messages (MetadataChanges.INCLUDE gives real server ACK transition!)
    DisposableEffect(selectedChannel) {
        messages.clear()
        val reg = db.collection("community_messages")
            .whereEqualTo("channel", selectedChannel)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e("Firestore", "Messages listen failed", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val parsed = snapshot.documents.mapNotNull { doc ->
                        val serverTimestampMs = runCatching {
                            doc.getTimestamp(
                                "createdAtServer",
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.toDate()?.time
                        }.getOrNull() ?: 0L
                        val msg = docToCommunityMessage(
                            id = doc.id,
                            map = doc.data,
                            hasPendingWrites = doc.metadata.hasPendingWrites(),
                            createdAtServerMs = serverTimestampMs
                        )
                        // Clean out old legacy test messages that had no createdAt timestamp
                        if (msg != null && msg.effectiveTimestampMs <= 0L) {
                            // Best-effort one-time cleanup of own legacy test docs only
                            val isLegacyOwn = StableIdentity.isOwnEntity(
                                entityAuthUid = msg.senderAuthUid,
                                entityStableUserId = msg.senderUserId,
                                entityLegacySenderId = msg.senderId,
                                entityAndroidId = msg.senderAndroidId,
                                myAuthUid = currentAuthUid,
                                myStableUserId = userId,
                                myLegacyUserId = legacyUserId,
                                myLegacyDeviceId = deviceId,
                                myAndroidId = androidDeviceId
                            )
                            if (isLegacyOwn && !LocalStorage.isLegacyChatCleaned(context)) {
                                runCatching { db.collection("community_messages").document(doc.id).delete() }
                            }
                            null
                        } else {
                            msg
                        }
                    }.sortedWith(
                        compareBy<CommunityMessage> { it.effectiveTimestampMs }
                            .thenBy { it.createdAt }
                            .thenBy { it.id }
                    )
                    if (!LocalStorage.isLegacyChatCleaned(context)) {
                        LocalStorage.setLegacyChatCleaned(context, true)
                    }

                    messages.clear()
                    messages.addAll(parsed)
                    if (activeTab == 0) {
                        LocalStorage.saveLastReadChatAt(context, System.currentTimeMillis())
                    }
                }
            }
        onDispose { reg.remove() }
    }

    // Subscribe to community posts (sort client-side by createdAt descending)
    DisposableEffect(Unit) {
        val reg = db.collection("community_posts")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("Firestore", "Posts listen failed", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val parsed = snapshot.documents.mapNotNull { doc ->
                        val post = docToCommunityPost(doc.id, doc.data)
                        if (post != null && post.createdAt <= 0L) null else post
                    }.sortedByDescending { it.createdAt }
                    communityPosts.clear()
                    communityPosts.addAll(parsed)
                }
            }
        onDispose { reg.remove() }
    }

    // Apply local-only clear filter (immune to phone clock skew; never hides new or pending messages)
      val activeChannelMessages = messages.filter { msg ->
          val nowLocal = System.currentTimeMillis()
          val isRecentNew = msg.createdAt > 0L && (nowLocal - msg.createdAt) < 120_000L
          when {
              msg.hasPendingWrites -> true
              isRecentNew -> true
              msg.id in clearedMessageIds -> false
              clearedAtMs > 0L && msg.createdAtServerMs > 0L -> msg.createdAtServerMs > clearedAtMs
              else -> true
         }
      }

    // Safe auto-scroll to latest message on open, channel switch, or new message (NEVER passes negative index!)
    LaunchedEffect(activeChannelMessages.size, activeChannelMessages.lastOrNull()?.id, selectedChannel, activeTab) {
        if (activeTab == 0 && activeChannelMessages.isNotEmpty()) {
            runCatching {
                chatListState.animateScrollToItem(activeChannelMessages.lastIndex)
            }
        }
    }

    // Mark visible incoming messages as delivered & read in Firebase (real receipts)
    LaunchedEffect(activeChannelMessages.toList(), activeTab, selectedChannel, currentAuthUid) {
        val myUid = currentAuthUid
        if (myUid.isNullOrBlank()) return@LaunchedEffect
        activeChannelMessages.forEach { msg ->
            if (msg.hasPendingWrites || msg.id.isBlank()) return@forEach
            val isSelf = StableIdentity.isOwnEntity(
                entityAuthUid = msg.senderAuthUid,
                entityStableUserId = msg.senderUserId,
                entityLegacySenderId = msg.senderId,
                entityAndroidId = msg.senderAndroidId,
                myAuthUid = myUid,
                myStableUserId = userId,
                myLegacyUserId = legacyUserId,
                myLegacyDeviceId = deviceId,
                myAndroidId = androidDeviceId
            )
            if (isSelf) return@forEach

            val needDelivered = myUid !in msg.deliveredTo
            val needRead = activeTab == 0 && myUid !in msg.readBy
            if (needRead && readReceiptSentIds.add(msg.id)) {
                deliveredReceiptSentIds.add(msg.id)
                db.collection("community_messages").document(msg.id)
                    .update(
                        mapOf(
                            "deliveredTo" to FieldValue.arrayUnion(myUid),
                            "readBy" to FieldValue.arrayUnion(myUid)
                        )
                    )
                    .addOnFailureListener {
                        readReceiptSentIds.remove(msg.id)
                        deliveredReceiptSentIds.remove(msg.id)
                    }
            } else if (needDelivered && deliveredReceiptSentIds.add(msg.id)) {
                db.collection("community_messages").document(msg.id)
                    .update("deliveredTo", FieldValue.arrayUnion(myUid))
                    .addOnFailureListener {
                        deliveredReceiptSentIds.remove(msg.id)
                    }
            }
        }
    }

    // Active typing indicator for other users in current channel
    val nowMs = System.currentTimeMillis()
    val typingUser = usersMap.values.firstOrNull { profile ->
        profile.userId != userId &&
                profile.typingInChannel == selectedChannel &&
                profile.typingAt > 0L &&
                nowMs - profile.typingAt < 5_000L
    }

    fun sendChatMessage() {
        val txt = inputMessage.trim()
        val att = pendingChatAttachment
        if ((txt.isBlank() && att == null) || isSending) return

        isSending = true
        val now = System.currentTimeMillis()
        val timeText = SimpleDateFormat("hh:mm a", Locale.US).format(Date(now))
        val payload = hashMapOf<String, Any?>(
            "senderName" to currentDisplayName,
            "senderRole" to if (session.role == UserRole.ADMIN) "مدير" else "فني",
            "text" to txt,
            "channel" to selectedChannel,
            "timestamp" to timeText,
            "createdAt" to now,
            "createdAtServer" to FieldValue.serverTimestamp(),
            "isEdited" to false,
            "editedAt" to 0L,
            "isAlert" to (selectedChannel == "alerts"),
            "senderId" to userId,
            "senderUserId" to userId,
            "senderAuthUid" to currentAuthUid.orEmpty(),
            "senderAndroidId" to androidDeviceId,
            "senderAvatarBase64" to currentAvatarBase64,
            "replyToId" to replyingToMessage?.id,
            "replyToSender" to replyingToMessage?.senderName,
            "replyToText" to replyingToMessage?.let { r ->
                when {
                    r.text.isNotBlank() -> r.text.take(90)
                    r.attachmentType == "image" -> "📷 صورة"
                    r.attachmentType == "audio" -> "🎤 رسالة صوتية"
                    r.attachmentType == "file" -> "📎 ${r.attachmentName ?: "ملف"}"
                    else -> ""
                }
            },
            "attachmentType" to att?.type,
            "attachmentName" to att?.name,
            "attachmentBase64" to att?.base64,
            "audioDurationSec" to (att?.durationSec ?: 0),
            "deliveredTo" to emptyList<String>(),
            "readBy" to emptyList<String>()
        )

        inputMessage = ""
        pendingChatAttachment = null
        replyingToMessage = null

        val msgRef = db.collection("community_messages").document()
        runCatching {
            msgRef.set(payload)
                .addOnSuccessListener {
                    isSending = false
                    failedMessageIds.remove(msgRef.id)
                    LocalStorage.saveLastReadChatAt(context, System.currentTimeMillis())
                }
                .addOnFailureListener { e ->
                    isSending = false
                    failedMessageIds[msgRef.id] = true
                    Log.e("Firestore", "Send failed", e)
                    noticeBanner = "تعذر إرسال الرسالة، تحقق من الاتصال بالإنترنت"
                }
        }.onFailure {
            isSending = false
            failedMessageIds[msgRef.id] = true
            noticeBanner = "حدث خطأ أثناء الإرسال"
        }
    }

    fun publishPost() {
        val txt = newPostContent.trim()
        val att = pendingPostAttachment
        if ((txt.isBlank() && att == null) || isSending) return
        isSending = true
        val now = System.currentTimeMillis()
        val formattedTime = SimpleDateFormat("yyyy/MM/dd hh:mm a", Locale.US).format(Date(now))
        val payload = hashMapOf<String, Any?>(
            "author" to currentDisplayName,
            "authorId" to userId,
            "authorUserId" to userId,
            "authorAuthUid" to currentAuthUid.orEmpty(),
            "authorAndroidId" to androidDeviceId,
            "authorAvatarBase64" to currentAvatarBase64,
            "role" to if (session.role == UserRole.ADMIN) "مدير الشبكة" else "فني ميداني",
            "text" to txt,
            "tag" to selectedTag,
            "timestamp" to formattedTime,
            "createdAt" to now,
            "createdAtServer" to FieldValue.serverTimestamp(),
            "likesCount" to 0,
            "isVerified" to (session.role == UserRole.ADMIN),
            "attachmentType" to att?.type,
            "attachmentName" to att?.name,
            "attachmentBase64" to att?.base64,
            "audioDurationSec" to (att?.durationSec ?: 0)
        )

        newPostContent = ""
        pendingPostAttachment = null
        showAddPostForm = false

        runCatching {
            db.collection("community_posts")
                .add(payload)
                .addOnSuccessListener {
                    isSending = false
                    scope.launch {
                        if (communityPosts.isNotEmpty()) {
                            runCatching { postsListState.animateScrollToItem(0) }
                        }
                    }
                }
                .addOnFailureListener {
                    isSending = false
                    noticeBanner = "تعذر نشر الملاحظة، تحقق من الاتصال"
                }
        }.onFailure {
            isSending = false
            noticeBanner = "حدث خطأ أثناء النشر"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Ultra-compact top segmented tabs
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (activeTab == 0) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { activeTab = 0 }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Forum,
                            contentDescription = null,
                            tint = if (activeTab == 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "المحادثات والقنوات",
                            fontWeight = if (activeTab == 0) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp,
                            color = if (activeTab == 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (activeTab == 1) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { activeTab = 1 }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Campaign,
                            contentDescription = null,
                            tint = if (activeTab == 1) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "المنشورات (${communityPosts.size})",
                            fontWeight = if (activeTab == 1) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp,
                            color = if (activeTab == 1) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Transient feedback notice banner
        AnimatedVisibility(visible = noticeBanner != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = noticeBanner.orEmpty(),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (activeTab == 0) {
            // Compact channel selector + live indicator + local clear button in ONE slim bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    channels.forEach { (id, label, icon) ->
                        val isSelected = selectedChannel == id
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedChannel = id
                                    replyingToMessage = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    label,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Live dot badge
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BrandTheme.colors.successContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(BrandTheme.colors.success)
                        )
                        Text("مباشر", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = BrandTheme.colors.onSuccessContainer)
                    }
                }

                // Local-only clear chat button
                IconButton(
                    onClick = { showClearChatDialog = true },
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f))
                ) {
                    Icon(
                        Icons.Default.DeleteSweep,
                        contentDescription = "مسح الدردشة عندي فقط",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // Messages feed (maximised vertical area!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            ) {
                if (activeChannelMessages.isEmpty()) {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4F46E5).copy(alpha = 0.1f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Forum,
                                contentDescription = null,
                                tint = Color(0xFF4F46E5),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Text(
                            "لا توجد رسائل في هذه القناة بعد",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "ابدأ المحادثة الآن مع فريق شبكتي",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                } else {
                    LazyColumn(
                        state = chatListState,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        itemsIndexed(
                            items = activeChannelMessages,
                            key = { idx, msg -> msg.id.ifBlank { "msg_$idx" } }
                        ) { index, msg ->
                            val prevMsg = activeChannelMessages.getOrNull(index - 1)
                            val dayHeader = MediaUtils.formatDayHeader(msg.effectiveTimestampMs)
                            val prevDayHeader = prevMsg?.let { MediaUtils.formatDayHeader(it.effectiveTimestampMs) }
                            val showDayDivider = dayHeader.isNotBlank() && dayHeader != prevDayHeader

                            val isSelf = StableIdentity.isOwnEntity(
                                entityAuthUid = msg.senderAuthUid,
                                entityStableUserId = msg.senderUserId,
                                entityLegacySenderId = msg.senderId,
                                entityAndroidId = msg.senderAndroidId,
                                myAuthUid = currentAuthUid,
                                myStableUserId = userId,
                                myLegacyUserId = legacyUserId,
                                myLegacyDeviceId = deviceId,
                                myAndroidId = androidDeviceId
                            )
                            val senderProfile = usersMap[msg.senderUserId]
                                ?: PublicUserProfile(
                                    userId = msg.senderUserId,
                                    displayName = msg.senderName.ifBlank { "مستخدم" },
                                    profileImageBase64 = msg.senderAvatarBase64
                                )
                            val avatarB64 = senderProfile.profileImageBase64 ?: msg.senderAvatarBase64
                            val isUserOnline = senderProfile.isOnline &&
                                    (System.currentTimeMillis() - senderProfile.lastSeenAt < 120_000L)

                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (showDayDivider) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Text(
                                                text = dayHeader,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                val senderUid = msg.senderAuthUid.ifBlank { currentAuthUid.orEmpty() }
                                val hasOtherRead = msg.readBy.any { it.isNotBlank() && it != senderUid && it != currentAuthUid }
                                val hasOtherDelivered = msg.deliveredTo.any { it.isNotBlank() && it != senderUid && it != currentAuthUid }
                                val deliveryStatus = when {
                                    failedMessageIds[msg.id] == true || msg.hasPendingWrites -> MessageDeliveryStatus.NOT_SENT
                                    hasOtherRead -> MessageDeliveryStatus.READ
                                    hasOtherDelivered -> MessageDeliveryStatus.DELIVERED
                                    else -> MessageDeliveryStatus.SENT
                                }

                                SwipeableMessageBubbleRow(
                                    msg = msg,
                                    isSelf = isSelf,
                                    deliveryStatus = deliveryStatus,
                                    avatarBase64 = avatarB64,
                                    isSenderOnline = isUserOnline,
                                    isPlayingAudio = playingAudioId == msg.id,
                                    onSwipeReply = { replyingToMessage = msg },
                                    onAvatarClick = {
                                        if (!isSelf) {
                                            viewingUserProfile = senderProfile
                                        }
                                    },
                                    onBubbleClick = {
                                        if (isSelf) {
                                            selectedOwnMessage = msg
                                        }
                                    },
                                    onImageClick = { b64 -> previewImageBase64 = b64 },
                                    onToggleAudio = { b64 -> togglePlayAudio(msg.id, b64) },
                                    onSaveFile = { name, b64 ->
                                        saveBase64AttachmentToDownloads(context, name, b64)
                                            .onSuccess { noticeBanner = it }
                                            .onFailure { noticeBanner = it.message ?: "تعذر حفظ الملف" }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Typing indicator pill
            AnimatedVisibility(visible = typingUser != null) {
                typingUser?.let { typer ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(BrandTheme.colors.success)
                        )
                        Text(
                            text = "${typer.displayName} يكتب الآن...",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandTheme.colors.success
                        )
                    }
                }
            }

            // Reply preview banner above composer
            AnimatedVisibility(visible = replyingToMessage != null) {
                replyingToMessage?.let { rep ->
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "الرد على: ${rep.senderName}",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val snippet = when {
                                    rep.text.isNotBlank() -> rep.text
                                    rep.attachmentType == "image" -> "📷 صورة مرفقة"
                                    rep.attachmentType == "audio" -> "🎤 رسالة صوتية"
                                    rep.attachmentType == "file" -> "📎 ${rep.attachmentName ?: "ملف"}"
                                    else -> ""
                                }
                                Text(
                                    snippet,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { replyingToMessage = null },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "إلغاء الرد", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            // Pending attachment preview above composer
            AnimatedVisibility(visible = pendingChatAttachment != null) {
                pendingChatAttachment?.let { att ->
                    PendingAttachmentChip(
                        attachment = att,
                        onRemove = { pendingChatAttachment = null }
                    )
                }
            }

            // Live voice recording bar OR normal composer bar
            if (recordingTarget == "chat") {
                RecordingBar(
                    seconds = recordingSeconds,
                    onCancel = { cancelVoiceRecording() },
                    onStopAndSave = { finishVoiceRecording() }
                )
            } else {
                // Sleek compact composer row with non-clipping BasicTextField + tiny Attach/Mic + Send
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box {
                        IconButton(
                            onClick = { showChatAttachMenu = true },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        ) {
                            Icon(
                                Icons.Default.AttachFile,
                                contentDescription = "إرفاق صورة أو ملف",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showChatAttachMenu,
                            onDismissRequest = { showChatAttachMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("إرفاق صورة", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFF0284C7)) },
                                onClick = {
                                    showChatAttachMenu = false
                                    chatImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("إرفاق ملف (حتى 400KB)", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFF7C3AED)) },
                                onClick = {
                                    showChatAttachMenu = false
                                    chatFilePicker.launch(arrayOf("*/*"))
                                }
                            )
                        }
                    }

                    // Non-clipping custom input pill
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp, max = 96.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (inputMessage.isEmpty()) {
                                Text(
                                    "اكتب رسالة...",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )
                            }
                            BasicTextField(
                                value = inputMessage,
                                onValueChange = { inputMessage = it },
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(Color(0xFF4F46E5)),
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    val canSend = inputMessage.isNotBlank() || pendingChatAttachment != null
                    if (canSend) {
                        IconButton(
                            onClick = { sendChatMessage() },
                            enabled = !isSending,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(Color(0xFF4F46E5), Color(0xFF06B6D4)))
                                )
                        ) {
                            Icon(
                                Icons.Default.Send,
                                contentDescription = "إرسال",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { requestOrStartRecording("chat") },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4F46E5).copy(alpha = 0.14f))
                        ) {
                            Icon(
                                Icons.Default.Mic,
                                contentDescription = "تسجيل رسالة صوتية",
                                tint = Color(0xFF4F46E5),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        } else {
            // ================= COMMUNITY POSTS TAB =================
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "المنشورات والملاحظات الميدانية (${communityPosts.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        )
                        Button(
                            onClick = { showAddPostForm = !showAddPostForm },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(
                                if (showAddPostForm) Icons.Default.Close else Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(if (showAddPostForm) "إلغاء" else "نشر", fontSize = 10.5.sp)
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
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                postTags.forEach { tag ->
                                    val isSelected = selectedTag == tag
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isSelected) Color(0xFF4F46E5) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { selectedTag = tag }
                                    ) {
                                        Text(
                                            tag,
                                            fontSize = 10.sp,
                                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp, max = 110.dp)
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                    if (newPostContent.isEmpty()) {
                                        Text(
                                            "اكتب تفاصيل الملاحظة الميدانية...",
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                        )
                                    }
                                    BasicTextField(
                                        value = newPostContent,
                                        onValueChange = { newPostContent = it },
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(Color(0xFF4F46E5)),
                                        maxLines = 4,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            pendingPostAttachment?.let { att ->
                                PendingAttachmentChip(
                                    attachment = att,
                                    onRemove = { pendingPostAttachment = null }
                                )
                            }

                            if (recordingTarget == "post") {
                                RecordingBar(
                                    seconds = recordingSeconds,
                                    onCancel = { cancelVoiceRecording() },
                                    onStopAndSave = { finishVoiceRecording() }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    FilledTonalIconButton(
                                        onClick = { showPostAttachMenu = true },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.AttachFile, contentDescription = "إرفاق", modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = showPostAttachMenu,
                                        onDismissRequest = { showPostAttachMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("إرفاق صورة", fontSize = 12.sp) },
                                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                            onClick = {
                                                showPostAttachMenu = false
                                                postImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("إرفاق ملف (حتى 400KB)", fontSize = 12.sp) },
                                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                            onClick = {
                                                showPostAttachMenu = false
                                                postFilePicker.launch(arrayOf("*/*"))
                                            }
                                        )
                                    }
                                }
                                FilledTonalIconButton(
                                    onClick = { requestOrStartRecording("post") },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = "تسجيل صوتي", modifier = Modifier.size(16.dp))
                                }

                                Button(
                                    onClick = { publishPost() },
                                    enabled = (newPostContent.isNotBlank() || pendingPostAttachment != null) && !isSending,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f).height(34.dp)
                                ) {
                                    Text("نشر الملاحظة", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = postsListState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                itemsIndexed(
                    items = communityPosts,
                    key = { idx, p -> p.id.ifBlank { "post_$idx" } }
                ) { _, post ->
                    val isMyPost = StableIdentity.isOwnEntity(
                        entityAuthUid = post.authorAuthUid,
                        entityStableUserId = post.authorUserId,
                        entityLegacySenderId = post.authorId,
                        entityAndroidId = post.authorAndroidId,
                        myAuthUid = currentAuthUid,
                        myStableUserId = userId,
                        myLegacyUserId = legacyUserId,
                        myLegacyDeviceId = deviceId,
                        myAndroidId = androidDeviceId
                    ) || (post.authorUserId.isBlank() && post.authorId.isBlank() &&
                            post.author.trim().equals(currentDisplayName.trim(), ignoreCase = true))

                    val authorProfile = usersMap[post.authorUserId]
                        ?: PublicUserProfile(
                            userId = post.authorUserId,
                            displayName = post.author.ifBlank { "مستخدم" },
                            profileImageBase64 = post.authorAvatarBase64
                        )
                    val authorAvatar = authorProfile.profileImageBase64 ?: post.authorAvatarBase64
                    val authorOnline = authorProfile.isOnline &&
                            (System.currentTimeMillis() - authorProfile.lastSeenAt < 120_000L)

                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isMyPost) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isMyPost) Color(0xFF4F46E5).copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                        ),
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
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.clickable(enabled = !isMyPost) {
                                        viewingUserProfile = authorProfile
                                    }
                                ) {
                                    CircularAvatarBadge(
                                        name = post.author,
                                        base64 = authorAvatar,
                                        size = 28.dp,
                                        showOnlineDot = !isMyPost && authorOnline
                                    )
                                    Column {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                if (isMyPost) "أنت" else post.author,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.5.sp
                                            )
                                            if (post.isVerified) {
                                                Icon(
                                                    Icons.Default.Verified,
                                                    contentDescription = null,
                                                    tint = Color(0xFF0284C7),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            post.role,
                                            fontSize = 9.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (isMyPost) {
                                        IconButton(
                                            onClick = { deletingPost = post },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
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
                                            post.tag,
                                            color = Color(0xFF4F46E5),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.5.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            if (post.text.isNotBlank()) {
                                Text(
                                    post.text,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (!post.attachmentType.isNullOrBlank() && !post.attachmentBase64.isNullOrBlank()) {
                                AttachmentPreviewContent(
                                    type = post.attachmentType,
                                    name = post.attachmentName.orEmpty(),
                                    base64 = post.attachmentBase64,
                                    audioDurationSec = post.audioDurationSec,
                                    isSelfBubble = false,
                                    isPlaying = playingAudioId == "post_${post.id}",
                                    onImageClick = { previewImageBase64 = post.attachmentBase64 },
                                    onToggleAudio = { togglePlayAudio("post_${post.id}", post.attachmentBase64) },
                                    onSaveFile = {
                                        saveBase64AttachmentToDownloads(context, post.attachmentName ?: "file", post.attachmentBase64)
                                            .onSuccess { noticeBanner = it }
                                            .onFailure { noticeBanner = it.message ?: "تعذر حفظ الملف" }
                                    }
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    MediaUtils.formatMessageDateTime(post.createdAt, post.timestamp),
                                    fontSize = 9.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            runCatching {
                                                db.collection("community_posts").document(post.id)
                                                    .update("likesCount", post.likesCount + 1)
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ThumbUp,
                                            contentDescription = "تأكيد",
                                            tint = Color(0xFF4F46E5),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Text(
                                        "${post.likesCount} تأكيد",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ================= DIALOGS =================

    // Own Message Action Sheet (Edit within 2 hours, Reply, Copy, Delete)
    selectedOwnMessage?.let { msg ->
        val canEdit = msg.createdAt > 0L && (System.currentTimeMillis() - msg.createdAt <= TWO_HOURS_MS)
        AlertDialog(
            onDismissRequest = { selectedOwnMessage = null },
            title = { Text("خيارات الرسالة", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (msg.text.isNotBlank()) {
                        FilledTonalButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(msg.text))
                                selectedOwnMessage = null
                                noticeBanner = "تم نسخ نص الرسالة"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("نسخ النص", fontSize = 12.sp)
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            replyingToMessage = msg
                            selectedOwnMessage = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("الرد على هذه الرسالة", fontSize = 12.sp)
                    }

                    if (canEdit) {
                        Button(
                            onClick = {
                                editingText = msg.text
                                editingMessage = msg
                                selectedOwnMessage = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تعديل الرسالة (متاح خلال ساعتين)", fontSize = 12.sp)
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.LockClock, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "انتهت مهلة التعديل (يسمح بالتعديل خلال ساعتين فقط من الإرسال)",
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            deletingMessage = msg
                            selectedOwnMessage = null
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حذف الرسالة للجميع", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedOwnMessage = null }) { Text("إغلاق") }
            }
        )
    }

    // Edit Message Dialog (double-enforces 2-hour window)
    editingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("تعديل الرسالة", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    label = { Text("نص الرسالة") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val withinWindow = msg.createdAt > 0L && (System.currentTimeMillis() - msg.createdAt <= TWO_HOURS_MS)
                    val newText = editingText.trim()
                    if (!withinWindow) {
                        noticeBanner = "انتهت مهلة تعديل الرسالة (ساعتان بعد الإرسال)"
                    } else if (newText.isNotBlank() && msg.id.isNotBlank()) {
                        runCatching {
                            db.collection("community_messages").document(msg.id)
                                .update(
                                    mapOf(
                                        "text" to newText,
                                        "isEdited" to true,
                                        "editedAt" to System.currentTimeMillis()
                                    )
                                )
                        }
                    }
                    editingMessage = null
                }) { Text("حفظ التعديل") }
            },
            dismissButton = { TextButton(onClick = { editingMessage = null }) { Text("إلغاء") } }
        )
    }

    // Delete single message dialog
    deletingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { deletingMessage = null },
            title = { Text("حذف الرسالة", fontWeight = FontWeight.Bold) },
            text = { Text("هل أنت متأكد من حذف هذه الرسالة؟") },
            confirmButton = {
                Button(
                    onClick = {
                        if (msg.id.isNotBlank()) {
                            runCatching { db.collection("community_messages").document(msg.id).delete() }
                        }
                        deletingMessage = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deletingMessage = null }) { Text("إلغاء") } }
        )
    }

    // Local-only Clear Chat confirmation dialog
    if (showClearChatDialog) {
        AlertDialog(
            onDismissRequest = { showClearChatDialog = false },
            title = { Text("مسح الدردشة عندي فقط", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "سيتم مسح جميع رسائل هذه القناة من هاتفك أنت فقط، ولن يتم حذفها من هواتف المستخدمين الآخرين.",
                    fontSize = 12.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idsToClear = messages.map { it.id }.filter { it.isNotBlank() }.toSet()
                        val mergedIds = clearedMessageIds + idsToClear
                        val serverCutoff = maxOf(
                            clearedAtMs,
                            messages
                                .filter { !it.hasPendingWrites && it.createdAtServerMs > 0L }
                                .maxOfOrNull { it.createdAtServerMs } ?: 0L
                        )
                        LocalStorage.saveChatClearedIds(context, selectedChannel, mergedIds)
                        LocalStorage.saveChatClearedAt(context, selectedChannel, serverCutoff)
                        clearedMessageIds = mergedIds
                        clearedAtMs = serverCutoff
                        showClearChatDialog = false
                        noticeBanner = "تم مسح الدردشة من جهازك فقط"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("مسح من جهازي") }
            },
            dismissButton = {
                TextButton(onClick = { showClearChatDialog = false }) { Text("إلغاء") }
            }
        )
    }

    // Delete community post dialog
    deletingPost?.let { post ->
        AlertDialog(
            onDismissRequest = { deletingPost = null },
            title = { Text("حذف المنشور", fontWeight = FontWeight.Bold) },
            text = { Text("هل أنت متأكد من حذف هذا المنشور؟") },
            confirmButton = {
                Button(
                    onClick = {
                        if (post.id.isNotBlank()) {
                            runCatching { db.collection("community_posts").document(post.id).delete() }
                        }
                        deletingPost = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deletingPost = null }) { Text("إلغاء") } }
        )
    }

    // Privacy-safe minimal user profile viewer (ONLY name, avatar, online/lastSeen!)
    viewingUserProfile?.let { profile ->
        val onlineNow = profile.isOnline && (System.currentTimeMillis() - profile.lastSeenAt < 120_000L)
        AlertDialog(
            onDismissRequest = { viewingUserProfile = null },
            title = null,
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularAvatarBadge(
                        name = profile.displayName,
                        base64 = profile.profileImageBase64,
                        size = 76.dp,
                        showOnlineDot = onlineNow
                    )
                    Text(
                        text = profile.displayName.ifBlank { "مستخدم" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (onlineNow) BrandTheme.colors.successContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (onlineNow) BrandTheme.colors.success else Color(0xFF94A3B8))
                            )
                            Text(
                                text = MediaUtils.formatLastSeen(profile.lastSeenAt, profile.isOnline),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (onlineNow) BrandTheme.colors.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingUserProfile = null }) { Text("إغلاق") }
            }
        )
    }

    // Full-screen image preview dialog
    previewImageBase64?.let { b64 ->
        val bmp = remember(b64) { MediaUtils.decodeBase64BitmapSafe(b64) }
        Dialog(onDismissRequest = { previewImageBase64 = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.padding(8.dp)) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "عرض الصورة",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)
                        )
                    }
                    IconButton(
                        onClick = { previewImageBase64 = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularAvatarBadge(
    name: String,
    base64: String?,
    size: Dp,
    showOnlineDot: Boolean = false
) {
    val bmp = remember(base64) { MediaUtils.decodeBase64BitmapSafe(base64) }
    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(listOf(Color(0xFF4F46E5).copy(alpha = 0.85f), Color(0xFF06B6D4).copy(alpha = 0.85f)))
                )
                .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    text = name.trim().take(1).uppercase().ifBlank { "م" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.42f).sp
                )
            }
        }
        if (showOnlineDot) {
            Box(
                modifier = Modifier
                    .size((size.value * 0.28f).coerceAtLeast(8f).dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(Color(0xFF10B981))
                    .border(1.2.dp, Color.White, CircleShape)
            )
        }
    }
}

@Composable
private fun SwipeableMessageBubbleRow(
    msg: CommunityMessage,
    isSelf: Boolean,
    deliveryStatus: MessageDeliveryStatus,
    avatarBase64: String?,
    isSenderOnline: Boolean,
    isPlayingAudio: Boolean,
    onSwipeReply: () -> Unit,
    onAvatarClick: () -> Unit,
    onBubbleClick: () -> Unit,
    onImageClick: (String) -> Unit,
    onToggleAudio: (String) -> Unit,
    onSaveFile: (String, String) -> Unit
) {
    var dragOffset by remember(msg.id) { mutableStateOf(0f) }
    val triggerThreshold = 95f

    Box(modifier = Modifier.fillMaxWidth()) {
        // Reply icon revealed when user swipes horizontally
        if (abs(dragOffset) > 12f) {
            Box(
                modifier = Modifier
                    .align(if (isSelf) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 10.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF4F46E5).copy(alpha = (abs(dragOffset) / triggerThreshold).coerceIn(0.2f, 1f))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Reply, contentDescription = "رد", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(dragOffset.roundToInt(), 0) }
                .pointerInput(msg.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (abs(dragOffset) >= triggerThreshold) {
                                onSwipeReply()
                            }
                            dragOffset = 0f
                        },
                        onDragCancel = { dragOffset = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (dragOffset + dragAmount).coerceIn(-120f, 120f)
                            dragOffset = next
                        }
                    )
                },
            horizontalArrangement = if (isSelf) Arrangement.Start else Arrangement.End,
            verticalAlignment = Alignment.Bottom
        ) {
            // Note: app is RTL, so Arrangement.Start = RIGHT side (current user), Arrangement.End = LEFT side (others)!
            if (isSelf) {
                CircularAvatarBadge(
                    name = msg.senderName,
                    base64 = avatarBase64,
                    size = 24.dp,
                    showOnlineDot = false
                )
                Spacer(modifier = Modifier.width(5.dp))
            }

            Surface(
                shape = RoundedCornerShape(
                    topStart = 13.dp,
                    topEnd = 13.dp,
                    bottomStart = if (isSelf) 13.dp else 3.dp,
                    bottomEnd = if (isSelf) 3.dp else 13.dp
                ),
                color = if (isSelf) Color(0xFF4F46E5) else MaterialTheme.colorScheme.surface,
                border = if (!isSelf) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                shadowElevation = if (isSelf) 2.dp else 1.dp,
                modifier = Modifier
                    .widthIn(max = 268.dp)
                    .clickable(onClick = onBubbleClick)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Sender name + role header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isSelf) "أنت" else msg.senderName.ifBlank { "مستخدم" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                            color = if (isSelf) Color.White.copy(alpha = 0.95f) else Color(0xFF4F46E5),
                            modifier = if (!isSelf) Modifier.clickable(onClick = onAvatarClick) else Modifier
                        )
                        if (msg.senderRole.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (isSelf) Color.White.copy(alpha = 0.18f) else Color(0xFF4F46E5).copy(alpha = 0.1f)
                            ) {
                                Text(
                                    text = msg.senderRole,
                                    fontSize = 8.5.sp,
                                    color = if (isSelf) Color.White else Color(0xFF4F46E5),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.5.dp)
                                )
                            }
                        }
                    }

                    // Quoted reply strip inside bubble
                    if (!msg.replyToSender.isNullOrBlank() && !msg.replyToText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelf) Color.White.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.5.dp)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (isSelf) Color(0xFF38BDF8) else Color(0xFF4F46E5))
                                )
                                Column {
                                    Text(
                                        msg.replyToSender,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelf) Color(0xFFE0F2FE) else Color(0xFF4F46E5),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        msg.replyToText,
                                        fontSize = 9.5.sp,
                                        color = if (isSelf) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Attachment content (image / voice / file)
                    if (!msg.attachmentType.isNullOrBlank() && !msg.attachmentBase64.isNullOrBlank()) {
                        AttachmentPreviewContent(
                            type = msg.attachmentType,
                            name = msg.attachmentName.orEmpty(),
                            base64 = msg.attachmentBase64,
                            audioDurationSec = msg.audioDurationSec,
                            isSelfBubble = isSelf,
                            isPlaying = isPlayingAudio,
                            onImageClick = { onImageClick(msg.attachmentBase64) },
                            onToggleAudio = { onToggleAudio(msg.attachmentBase64) },
                            onSaveFile = { onSaveFile(msg.attachmentName ?: "file", msg.attachmentBase64) }
                        )
                    }

                    // Message body text
                    if (msg.text.isNotBlank()) {
                        Text(
                            text = msg.text,
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            color = if (isSelf) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Timestamp + Edited badge + Reply shortcut button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = MediaUtils.formatMessageDateTime(msg.effectiveTimestampMs, msg.timestamp),
                                fontSize = 8.5.sp,
                                color = if (isSelf) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (msg.isEdited) {
                                Text(
                                    text = "· معدّلة",
                                    fontSize = 8.5.sp,
                                    color = if (isSelf) Color(0xFFBAE6FD) else Color(0xFF4F46E5)
                                )
                            }
                            if (isSelf) {
                                when (deliveryStatus) {
                                    MessageDeliveryStatus.NOT_SENT -> { /* لم تُرسل بعد: بدون علامة صح */ }
                                    MessageDeliveryStatus.SENT -> Icon(
                                        Icons.Default.Done,
                                        contentDescription = "تم الإرسال",
                                        tint = Color.White.copy(alpha = 0.78f),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    MessageDeliveryStatus.DELIVERED -> Icon(
                                        Icons.Default.DoneAll,
                                        contentDescription = "تم الاستلام",
                                        tint = Color.White.copy(alpha = 0.78f),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    MessageDeliveryStatus.READ -> Icon(
                                        Icons.Default.DoneAll,
                                        contentDescription = "تمت القراءة",
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                        }

                        if (!isSelf) {
                            Icon(
                                Icons.Default.Reply,
                                contentDescription = "رد على الرسالة",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable(onClick = onSwipeReply)
                            )
                        }
                    }
                }
            }

            if (!isSelf) {
                Spacer(modifier = Modifier.width(5.dp))
                Box(modifier = Modifier.clickable(onClick = onAvatarClick)) {
                    CircularAvatarBadge(
                        name = msg.senderName,
                        base64 = avatarBase64,
                        size = 24.dp,
                        showOnlineDot = isSenderOnline
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachmentPreviewContent(
    type: String,
    name: String,
    base64: String,
    audioDurationSec: Int,
    isSelfBubble: Boolean,
    isPlaying: Boolean,
    onImageClick: () -> Unit,
    onToggleAudio: () -> Unit,
    onSaveFile: () -> Unit
) {
    when (type) {
        "image" -> {
            val bmp = remember(base64) { MediaUtils.decodeBase64BitmapSafe(base64) }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "صورة مرفقة",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 110.dp, max = 190.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(onClick = onImageClick)
                )
            }
        }
        "audio" -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelfBubble) Color.White.copy(alpha = 0.16f) else Color(0xFF4F46E5).copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onToggleAudio,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (isSelfBubble) Color.White else Color(0xFF4F46E5))
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "إيقاف" else "تشغيل",
                            tint = if (isSelfBubble) Color(0xFF4F46E5) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isPlaying) "جارٍ التشغيل..." else "رسالة صوتية",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelfBubble) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            MediaUtils.formatDuration(audioDurationSec),
                            fontSize = 9.sp,
                            color = if (isSelfBubble) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (isSelfBubble) Color(0xFFBAE6FD) else Color(0xFF4F46E5),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        "file" -> {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = if (isSelfBubble) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSaveFile)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.Description,
                        contentDescription = null,
                        tint = if (isSelfBubble) Color(0xFFBAE6FD) else Color(0xFF7C3AED),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = name.ifBlank { "ملف مرفق" },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelfBubble) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "حفظ الملف",
                        tint = if (isSelfBubble) Color.White else Color(0xFF4F46E5),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingAttachmentChip(
    attachment: PendingAttachment,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = Color(0xFF0284C7).copy(alpha = 0.1f),
        border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val icon = when (attachment.type) {
                "image" -> Icons.Default.Image
                "audio" -> Icons.Default.Mic
                else -> Icons.Default.Description
            }
            Icon(icon, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(15.dp))
            Text(
                text = attachment.name,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0369A1),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRemove, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Default.Close, contentDescription = "إزالة المرفق", modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun RecordingBar(
    seconds: Int,
    onCancel: () -> Unit,
    onStopAndSave: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFFEF4444).copy(alpha = 0.12f),
        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444))
                )
                Text(
                    "جارٍ التسجيل... ${MediaUtils.formatDuration(seconds)}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFB91C1C)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("إلغاء", fontSize = 11.sp, color = Color(0xFFEF4444))
                }
                Button(
                    onClick = onStopAndSave,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("إيقاف وحفظ", fontSize = 10.5.sp)
                }
            }
        }
    }
}
