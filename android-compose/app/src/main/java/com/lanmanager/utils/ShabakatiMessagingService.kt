package com.lanmanager.utils

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.lanmanager.data.LocalStorage
import com.lanmanager.data.StableIdentity

/**
 * Receives real Firebase Cloud Messaging (FCM) push notifications even when the app is
 * in the background or completely closed by the OS.
 */
class ShabakatiMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Refreshed FCM token")
        LocalStorage.savePendingFcmToken(applicationContext, token)
        val stableUserId = LocalStorage.getActiveStableUserId(applicationContext)
        if (!stableUserId.isNullOrBlank()) {
            uploadTokenToFirestore(applicationContext, stableUserId, token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val ctx = applicationContext

        val myStableId = LocalStorage.getActiveStableUserId(ctx)
        val myAndroidId = StableIdentity.getStableDeviceId(ctx)
        val myAuthUid = StableIdentity.getCurrentAuthUid()

        val senderUserId = data["senderUserId"].orEmpty()
        val senderAndroidId = data["senderAndroidId"].orEmpty()
        val senderAuthUid = data["senderAuthUid"].orEmpty()

        // Never notify the user about their own message, post, or interaction
        val isSelf = (!myStableId.isNullOrBlank() && senderUserId == myStableId) ||
            (senderAndroidId.isNotBlank() && senderAndroidId == myAndroidId) ||
            (!myAuthUid.isNullOrBlank() && senderAuthUid.isNotBlank() && senderAuthUid == myAuthUid)
        if (isSelf) return

        val dedupeId = data["dedupeId"]
            ?: data["messageId"]
            ?: data["postId"]
            ?: remoteMessage.messageId

        val title = remoteMessage.notification?.title
            ?: data["title"]
            ?: "شبكتي"
        val body = remoteMessage.notification?.body
            ?: data["body"]
            ?: "لديك تحديث جديد في مجتمع شبكتي"

        // Persist unread count so bottom-nav badge reflects background pushes immediately on open
        if (dedupeId.isNullOrBlank() || LocalStorage.markNotificationShown(ctx, dedupeId)) {
            LocalStorage.incrementUnreadCommunityCount(ctx)
            NotificationHelper.showCommunityNotification(
                context = ctx,
                title = title,
                body = body,
                notificationId = (dedupeId ?: System.currentTimeMillis().toString()).hashCode(),
                dedupeId = null // already marked above
            )
        }
    }

    companion object {
        private const val TAG = "ShabakatiFCM"
        private const val COLLECTION_TOKENS = "user_tokens"

        fun syncCurrentToken(context: Context, stableUserId: String) {
            runCatching {
                val appCtx = context.applicationContext
                val pending = LocalStorage.getPendingFcmToken(appCtx)
                if (!pending.isNullOrBlank()) {
                    uploadTokenToFirestore(appCtx, stableUserId, pending)
                }
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        if (!token.isNullOrBlank()) {
                            LocalStorage.savePendingFcmToken(appCtx, token)
                            uploadTokenToFirestore(appCtx, stableUserId, token)
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "FCM token fetch failed", e)
                    }
            }
        }

        fun removeCurrentUserToken(context: Context, stableUserId: String) {
            runCatching {
                FirebaseFirestore.getInstance()
                    .collection(COLLECTION_TOKENS)
                    .document(stableUserId)
                    .delete()
            }
        }

        private fun uploadTokenToFirestore(context: Context, stableUserId: String, token: String) {
            runCatching {
                val authUid = StableIdentity.getCurrentAuthUid()
                val androidId = StableIdentity.getStableDeviceId(context)
                val payload = hashMapOf<String, Any>(
                    "stableUserId" to stableUserId,
                    "token" to token,
                    "androidId" to androidId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!authUid.isNullOrBlank()) {
                    payload["authUid"] = authUid
                }
                FirebaseFirestore.getInstance()
                    .collection(COLLECTION_TOKENS)
                    .document(stableUserId)
                    .set(payload, SetOptions.merge())
                    .addOnFailureListener { e ->
                        Log.w(TAG, "FCM token save failed", e)
                    }
            }
        }
    }
}
