package com.lanmanager.data

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.security.MessageDigest

/**
 * Stable user identity tied to (username + hardware ANDROID_ID) and backed by Firebase Auth.
 * Keeps existing legacy user documents & messages intact while solving UUID loss after reinstall.
 *
 * Note on Android ID limits: ANDROID_ID stays consistent across uninstall/reinstall on the same
 * device & signing key, though a factory reset or different APK signing key produces a new ID.
 */
object StableIdentity {
    private const val TAG = "StableIdentity"

    fun getStableDeviceId(context: Context): String = LicenseManager.getDeviceId(context)

    fun getLegacyUserId(context: Context, username: String): String {
        return "${username}_${LocalStorage.getDeviceId(context)}"
    }

    fun getStableUserId(context: Context, username: String): String {
        val cleanUser = username.trim().lowercase()
        val androidId = getStableDeviceId(context)
        val raw = "${cleanUser}_$androidId"
        return "u_${sha256Hex(raw).take(24)}"
    }

    private fun sha256Hex(input: String): String {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            digest.joinToString("") { "%02x".format(it) }
        }.getOrElse { input.hashCode().toUInt().toString(16) }
    }

    fun getCurrentAuthUid(): String? = runCatching {
        FirebaseAuth.getInstance().currentUser?.uid
    }.getOrNull()

    /**
     * Silently ensures an authenticated Firebase Auth session exists so Firestore Security Rules
     * and Cloud Functions receive a verified `request.auth.uid`.
     */
    fun ensureFirebaseAuth(onReady: (String?) -> Unit = {}) {
        runCatching {
            val auth = FirebaseAuth.getInstance()
            val current = auth.currentUser
            if (current != null) {
                onReady(current.uid)
                return
            }
            auth.signInAnonymously()
                .addOnSuccessListener { res -> onReady(res.user?.uid) }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Anonymous auth failed (enable Anonymous sign-in in Firebase Console)", e)
                    onReady(null)
                }
        }.onFailure {
            onReady(null)
        }
    }

    /**
     * Checks whether a message or post belongs to the current user across both new stable IDs
     * and legacy pre-upgrade UUIDs so historical messages remain linked to their author.
     */
    fun isOwnEntity(
        entityAuthUid: String?,
        entityStableUserId: String?,
        entityLegacySenderId: String?,
        entityAndroidId: String?,
        myAuthUid: String?,
        myStableUserId: String,
        myLegacyUserId: String,
        myLegacyDeviceId: String,
        myAndroidId: String
    ): Boolean {
        if (!myAuthUid.isNullOrBlank() && !entityAuthUid.isNullOrBlank() && entityAuthUid == myAuthUid) {
            return true
        }
        if (!entityStableUserId.isNullOrBlank() && entityStableUserId == myStableUserId) {
            return true
        }
        if (!entityLegacySenderId.isNullOrBlank() &&
            (entityLegacySenderId == myStableUserId ||
                entityLegacySenderId == myLegacyUserId ||
                entityLegacySenderId == myLegacyDeviceId)
        ) {
            return true
        }
        if (!entityAndroidId.isNullOrBlank() &&
            entityAndroidId != "DEVICE_LAN_DEFAULT" &&
            entityAndroidId == myAndroidId
        ) {
            return true
        }
        return false
    }

    /**
     * Loads the user's profile from `users/{stableUserId}` or migrates their existing
     * `users/{legacyUserId}` profile once without deleting the legacy document or losing data.
     */
    fun ensureAndMigrateProfile(
        db: FirebaseFirestore,
        context: Context,
        username: String,
        authUid: String?,
        onLoaded: (displayName: String, bio: String, avatarBase64: String?) -> Unit = { _, _, _ -> }
    ) {
        val stableId = getStableUserId(context, username)
        val legacyId = getLegacyUserId(context, username)
        val androidId = getStableDeviceId(context)
        val localName = LocalStorage.getDisplayName(context, username)
        val localBio = LocalStorage.getUserBio(context, username)

        val stableRef = db.collection("users").document(stableId)
        stableRef.get()
            .addOnSuccessListener { stableDoc ->
                if (stableDoc != null && stableDoc.exists()) {
                    val remoteName = stableDoc.getString("displayName")?.takeIf { it.isNotBlank() }
                    val dName = remoteName ?: localName ?: username
                    val remoteBio = stableDoc.getString("bio")
                    val bio = remoteBio ?: localBio
                    val avatar = stableDoc.getString("profileImageBase64")
                    if (remoteName != null) {
                        LocalStorage.saveDisplayName(context, username, remoteName)
                    }
                    if (remoteBio != null) {
                        LocalStorage.saveUserBio(context, username, remoteBio)
                    }
                    val updates = hashMapOf<String, Any>(
                        "isOnline" to true,
                        "lastSeenAt" to System.currentTimeMillis(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (!authUid.isNullOrBlank()) updates["ownerUid"] = authUid
                    if (legacyId.isNotBlank()) updates["legacyUserIds"] = FieldValue.arrayUnion(legacyId)
                    runCatching { stableRef.set(updates, SetOptions.merge()) }
                    onLoaded(dName, bio, avatar)
                } else {
                    // Check if user already had a legacy profile before upgrade so we preserve it
                    db.collection("users").document(legacyId).get()
                        .addOnSuccessListener { legacyDoc ->
                            val dName = legacyDoc?.getString("displayName")?.takeIf { it.isNotBlank() }
                                ?: localName
                                ?: username
                            val bio = legacyDoc?.getString("bio") ?: localBio
                            val avatar = legacyDoc?.getString("profileImageBase64")
                            LocalStorage.saveDisplayName(context, username, dName)
                            LocalStorage.saveUserBio(context, username, bio)
                            val payload = hashMapOf<String, Any?>(
                                "displayName" to dName,
                                "bio" to bio,
                                "profileImageBase64" to avatar,
                                "isOnline" to true,
                                "lastSeenAt" to System.currentTimeMillis(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                                "legacyUserIds" to listOf(legacyId),
                                "deviceKey" to sha256Hex(androidId).take(20)
                            )
                            if (!authUid.isNullOrBlank()) payload["ownerUid"] = authUid
                            runCatching { stableRef.set(payload, SetOptions.merge()) }
                            onLoaded(dName, bio, avatar)
                        }
                        .addOnFailureListener {
                            onLoaded(localName ?: username, localBio, null)
                        }
                }
            }
            .addOnFailureListener {
                onLoaded(localName ?: username, localBio, null)
            }
    }
}
