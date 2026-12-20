package com.lanmanager.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.security.MessageDigest

/**
 * Result of ensuring a Firebase Auth session (Anonymous sign-in) is ready.
 */
data class AuthCheckResult(
    val uid: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val exception: Exception? = null
) {
    val isSuccess: Boolean get() = !uid.isNullOrBlank()
}

/**
 * Stable user identity tied to (username + hardware ANDROID_ID) and backed by Firebase Auth.
 * Keeps existing legacy user documents & messages intact while solving UUID loss after reinstall.
 *
 * Note on Android ID limits: ANDROID_ID stays consistent across uninstall/reinstall on the same
 * device & signing key, though a factory reset or different APK signing key produces a new ID.
 */
object StableIdentity {
    private const val TAG = "StableIdentity"
    private const val AUTH_TIMEOUT_MS = 18_000L

    private val authLock = Any()
    private var authInFlight = false
    private val pendingAuthCallbacks = mutableListOf<(AuthCheckResult) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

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

    private fun dispatchAuthResult(result: AuthCheckResult) {
        val callbacks: List<(AuthCheckResult) -> Unit>
        synchronized(authLock) {
            authInFlight = false
            callbacks = pendingAuthCallbacks.toList()
            pendingAuthCallbacks.clear()
        }
        mainHandler.post {
            callbacks.forEach { cb ->
                runCatching { cb(result) }
            }
        }
    }

    /**
     * Silently ensures an authenticated Firebase Auth session exists and reports exact failure details.
     * Coalesces concurrent calls so app startup never launches duplicate `signInAnonymously()` requests.
     */
    fun ensureFirebaseAuthDetailed(
        forceRefresh: Boolean = false,
        onReady: (AuthCheckResult) -> Unit
    ) {
        val auth = runCatching { FirebaseAuth.getInstance() }.getOrElse { err ->
            val ex = err as? Exception ?: Exception(err.message ?: "FirebaseAuth init failed")
            Log.e(TAG, "Failed to obtain FirebaseAuth instance", ex)
            mainHandler.post {
                onReady(
                    AuthCheckResult(
                        errorCode = "AUTH_INIT_FAILED",
                        errorMessage = ex.localizedMessage ?: ex.message,
                        exception = ex
                    )
                )
            }
            return
        }

        val current = auth.currentUser
        if (current != null && !forceRefresh) {
            mainHandler.post { onReady(AuthCheckResult(uid = current.uid)) }
            return
        }

        if (current != null && forceRefresh) {
            current.getIdToken(true)
                .addOnSuccessListener {
                    mainHandler.post { onReady(AuthCheckResult(uid = current.uid)) }
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "Cached anonymous token refresh failed; signing in again", err)
                    runCatching { auth.signOut() }
                    startAnonymousSignIn(auth, onReady)
                }
            return
        }

        startAnonymousSignIn(auth, onReady)
    }

    private fun startAnonymousSignIn(
        auth: FirebaseAuth,
        onReady: (AuthCheckResult) -> Unit
    ) {
        var shouldStart = false
        synchronized(authLock) {
            pendingAuthCallbacks.add(onReady)
            if (!authInFlight) {
                authInFlight = true
                shouldStart = true
            }
        }
        if (!shouldStart) return

        val timeoutRunnable = Runnable {
            synchronized(authLock) {
                if (!authInFlight) return@Runnable
            }
            Log.e(TAG, "Anonymous Firebase Auth timed out after ${AUTH_TIMEOUT_MS}ms")
            dispatchAuthResult(
                AuthCheckResult(
                    errorCode = "AUTH_TIMEOUT",
                    errorMessage = "انتهت مهلة مصادقة Firebase Auth"
                )
            )
        }
        mainHandler.postDelayed(timeoutRunnable, AUTH_TIMEOUT_MS)

        runCatching {
            auth.signInAnonymously()
                .addOnSuccessListener { res ->
                    mainHandler.removeCallbacks(timeoutRunnable)
                    val uid = res.user?.uid
                    if (!uid.isNullOrBlank()) {
                        Log.i(TAG, "Anonymous Firebase Auth succeeded (uid length=${uid.length})")
                        dispatchAuthResult(AuthCheckResult(uid = uid))
                    } else {
                        Log.e(TAG, "Anonymous Firebase Auth returned null user/uid")
                        dispatchAuthResult(
                            AuthCheckResult(
                                errorCode = "AUTH_NULL_USER",
                                errorMessage = "أعاد Firebase Auth جلسة فارغة"
                            )
                        )
                    }
                }
                .addOnFailureListener { e ->
                    mainHandler.removeCallbacks(timeoutRunnable)
                    val authCode = (e as? FirebaseAuthException)?.errorCode
                        ?: e::class.java.simpleName
                    Log.e(TAG, "Anonymous auth failed [code=$authCode]: ${e.message}", e)
                    dispatchAuthResult(
                        AuthCheckResult(
                            errorCode = authCode,
                            errorMessage = e.localizedMessage ?: e.message,
                            exception = e
                        )
                    )
                }
        }.onFailure { err ->
            mainHandler.removeCallbacks(timeoutRunnable)
            val ex = err as? Exception ?: Exception(err.message ?: "signInAnonymously threw")
            Log.e(TAG, "Anonymous auth threw synchronously", ex)
            dispatchAuthResult(
                AuthCheckResult(
                    errorCode = ex::class.java.simpleName,
                    errorMessage = ex.localizedMessage ?: ex.message,
                    exception = ex
                )
            )
        }
    }

    /**
     * Backwards-compatible wrapper that delivers only the Firebase Auth UID (or null on failure).
     */
    fun ensureFirebaseAuth(onReady: (String?) -> Unit = {}) {
        ensureFirebaseAuthDetailed { result ->
            onReady(result.uid)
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
