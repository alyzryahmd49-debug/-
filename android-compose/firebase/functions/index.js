const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentCreated, onDocumentUpdated } = require("firebase-functions/v2/firestore");
const admin = require("firebase-admin");
const crypto = require("crypto");

admin.initializeApp();
const db = admin.firestore();
const messaging = admin.messaging();

const TRIAL_DURATION_MS = 3 * 24 * 60 * 60 * 1000; // 3 days
const NOTIFICATION_CHANNEL_ID = "lanmanager_community_channel";

function sanitizeDeviceId(raw) {
  if (typeof raw !== "string") return "";
  const cleaned = raw.trim().replace(/[^a-zA-Z0-9_-]/g, "");
  return cleaned.length >= 6 && cleaned.length <= 128 ? cleaned : "";
}

/**
 * Canonical permit string shared byte-for-byte with Android `LicenseManager.buildCanonicalPermit`.
 */
function buildCanonicalPermit({
  deviceId,
  isLicensed,
  firstRunMs,
  trialEndsMs,
  serverNowMs,
  licensedPhone,
}) {
  return [
    "v1",
    String(deviceId || ""),
    isLicensed ? "1" : "0",
    String(Math.floor(Number(firstRunMs) || 0)),
    String(Math.floor(Number(trialEndsMs) || 0)),
    String(Math.floor(Number(serverNowMs) || 0)),
    String(licensedPhone || ""),
  ].join("|");
}

/**
 * Signs an offline usage permit using an ECDSA P-256 private key stored ONLY in server env/secret
 * `LICENSE_SIGNING_PRIVATE_KEY` (PEM format, supports escaped `\n`).
 * Returns DER-encoded Base64 signature compatible with Java `SHA256withECDSA`.
 */
function signOfflinePermit(permitFields) {
  const rawKey = process.env.LICENSE_SIGNING_PRIVATE_KEY || "";
  const privateKeyPem = rawKey.trim().replace(/\\n/g, "\n");
  if (!privateKeyPem) {
    return { permitPayload: null, permitSignature: null };
  }

  try {
    const permitPayload = buildCanonicalPermit(permitFields);
    const signer = crypto.createSign("SHA256");
    signer.update(permitPayload, "utf8");
    signer.end();
    const permitSignature = signer.sign(privateKeyPem, "base64");
    return { permitPayload, permitSignature };
  } catch (err) {
    console.error("Failed to sign offline permit:", err && err.message ? err.message : err);
    return { permitPayload: null, permitSignature: null };
  }
}

function resolveEarliestFirstRunMs(data, fallbackMs) {
  const candidates = [];
  if (typeof data.firstRunMs === "number" && data.firstRunMs > 0) {
    candidates.push(Math.floor(data.firstRunMs));
  }
  if (data.firstRunAt && typeof data.firstRunAt.toMillis === "function") {
    const tsMs = data.firstRunAt.toMillis();
    if (tsMs > 0) candidates.push(Math.floor(tsMs));
  }
  return candidates.length > 0 ? Math.min(...candidates) : fallbackMs;
}

/**
 * 1) Server-authoritative 3-day one-time trial check & init (uses server clock ONLY).
 *    Preserves any existing `device_trials/{deviceId}` documents already in Firestore.
 *    Issues a digitally signed offline permit when `LICENSE_SIGNING_PRIVATE_KEY` is configured.
 */
exports.checkOrInitTrial = onCall({ region: "us-central1" }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "يجب تسجيل الدخول للتحقق من الترخيص");
  }

  const deviceId = sanitizeDeviceId(request.data?.deviceId);
  if (!deviceId) {
    throw new HttpsError("invalid-argument", "معرف الجهاز غير صالح");
  }

  const serverNowMs = Date.now();
  const docRef = db.collection("device_trials").doc(deviceId);

  const result = await db.runTransaction(async (tx) => {
    const snap = await tx.get(docRef);

    if (!snap.exists) {
      const trialEndsMs = serverNowMs + TRIAL_DURATION_MS;
      tx.set(docRef, {
        deviceId,
        authUid: request.auth.uid,
        firstRunMs: serverNowMs,
        trialEndsMs,
        firstRunAt: admin.firestore.FieldValue.serverTimestamp(),
        lastSeenMs: serverNowMs,
        lastSeenAt: admin.firestore.FieldValue.serverTimestamp(),
        isActivated: false,
        licensedPhone: null,
      });

      const signed = signOfflinePermit({
        deviceId,
        isLicensed: false,
        firstRunMs: serverNowMs,
        trialEndsMs,
        serverNowMs,
        licensedPhone: null,
      });

      return {
        isLicensed: false,
        isTrialActive: true,
        remainingDays: 3,
        remainingHours: 72,
        firstRunMs: serverNowMs,
        trialEndsMs,
        serverNowMs,
        licensedPhone: null,
        permitPayload: signed.permitPayload,
        permitSignature: signed.permitSignature,
      };
    }

    const data = snap.data() || {};
    const existingFirstRun = resolveEarliestFirstRunMs(data, serverNowMs);
    const trialEndsMs = existingFirstRun + TRIAL_DURATION_MS;

    // Never overwrite firstRunMs with a newer timestamp!
    tx.set(
      docRef,
      {
        deviceId,
        authUid: request.auth.uid,
        firstRunMs: existingFirstRun,
        trialEndsMs,
        lastSeenMs: serverNowMs,
        lastSeenAt: admin.firestore.FieldValue.serverTimestamp(),
      },
      { merge: true }
    );

    if (data.isActivated === true && (!data.deviceId || data.deviceId === deviceId)) {
      const licensedPhone = data.licensedPhone || null;
      const signed = signOfflinePermit({
        deviceId,
        isLicensed: true,
        firstRunMs: existingFirstRun,
        trialEndsMs,
        serverNowMs,
        licensedPhone,
      });

      return {
        isLicensed: true,
        isTrialActive: false,
        remainingDays: 0,
        remainingHours: 0,
        firstRunMs: existingFirstRun,
        trialEndsMs,
        serverNowMs,
        licensedPhone,
        permitPayload: signed.permitPayload,
        permitSignature: signed.permitSignature,
      };
    }

    const elapsed = Math.max(0, serverNowMs - existingFirstRun);
    if (elapsed < TRIAL_DURATION_MS) {
      const remainingMs = TRIAL_DURATION_MS - elapsed;
      const remainingHours = Math.floor(remainingMs / (1000 * 60 * 60));
      const remainingDays = Math.min(3, Math.floor(remainingHours / 24) + 1);
      const signed = signOfflinePermit({
        deviceId,
        isLicensed: false,
        firstRunMs: existingFirstRun,
        trialEndsMs,
        serverNowMs,
        licensedPhone: null,
      });

      return {
        isLicensed: false,
        isTrialActive: true,
        remainingDays,
        remainingHours,
        firstRunMs: existingFirstRun,
        trialEndsMs,
        serverNowMs,
        licensedPhone: null,
        permitPayload: signed.permitPayload,
        permitSignature: signed.permitSignature,
      };
    }

    const signed = signOfflinePermit({
      deviceId,
      isLicensed: false,
      firstRunMs: existingFirstRun,
      trialEndsMs,
      serverNowMs,
      licensedPhone: null,
    });

    return {
      isLicensed: false,
      isTrialActive: false,
      remainingDays: 0,
      remainingHours: 0,
      firstRunMs: existingFirstRun,
      trialEndsMs,
      serverNowMs,
      licensedPhone: null,
      permitPayload: signed.permitPayload,
      permitSignature: signed.permitSignature,
    };
  });

  return result;
});

/**
 * 2) Server-authoritative license activation.
 *    Supports:
 *      A) Pre-issued codes in Firestore `license_codes/{code}` (single-use or bound to phone/device).
 *      B) Server-only formula via environment variables `LICENSE_MULT` & `LICENSE_OFFSET`
 *         (NEVER shipped inside the Android APK!).
 */
exports.activateLicense = onCall({ region: "us-central1" }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "يجب تسجيل الدخول لتفعيل الترخيص");
  }

  const deviceId = sanitizeDeviceId(request.data?.deviceId);
  const cleanPhone = String(request.data?.phoneNumber || "").replace(/\D/g, "");
  const cleanCode = String(request.data?.activationCode || "").trim();

  if (!deviceId) {
    throw new HttpsError("invalid-argument", "معرف الجهاز غير صالح");
  }
  if (cleanPhone.length < 6) {
    return { success: false, message: "يرجى إدخال رقم هاتف صحيح" };
  }
  if (!cleanCode) {
    return { success: false, message: "يرجى إدخال كود التنشيط" };
  }

  const serverNowMs = Date.now();
  let isValid = false;
  let codeDocRef = null;

  // Check A: Firestore `license_codes/{cleanCode}`
  const candidateRef = db.collection("license_codes").doc(cleanCode);
  const candidateSnap = await candidateRef.get();
  if (candidateSnap.exists) {
    const c = candidateSnap.data() || {};
    const phoneMatches = !c.phoneNumber || String(c.phoneNumber).replace(/\D/g, "") === cleanPhone;
    const deviceMatches = !c.boundDeviceId || c.boundDeviceId === deviceId;
    if (c.used !== true && phoneMatches && deviceMatches) {
      isValid = true;
      codeDocRef = candidateRef;
    }
  }

  // Check B: Server-side secret env formula (keeps customer activation UX identical without exposing formula in APK)
  if (!isValid) {
    const mult = Number(process.env.LICENSE_MULT);
    const offset = Number(process.env.LICENSE_OFFSET);
    if (Number.isFinite(mult) && Number.isFinite(offset) && mult > 0) {
      const phoneNum = Number(cleanPhone);
      if (Number.isSafeInteger(phoneNum)) {
        const expected = String(phoneNum * mult + offset);
        if (cleanCode === expected) {
          isValid = true;
        }
      }
    }
  }

  if (!isValid) {
    return { success: false, message: "كود التنشيط غير صحيح" };
  }

  const trialRef = db.collection("device_trials").doc(deviceId);
  let firstRunMs = serverNowMs;
  let trialEndsMs = serverNowMs + TRIAL_DURATION_MS;

  await db.runTransaction(async (tx) => {
    const snap = await tx.get(trialRef);
    const existing = snap.exists ? snap.data() || {} : {};
    firstRunMs = resolveEarliestFirstRunMs(existing, serverNowMs);
    trialEndsMs = firstRunMs + TRIAL_DURATION_MS;

    tx.set(
      trialRef,
      {
        deviceId,
        authUid: request.auth.uid,
        isActivated: true,
        licensedPhone: cleanPhone,
        activatedAt: admin.firestore.FieldValue.serverTimestamp(),
        firstRunMs,
        trialEndsMs,
        lastSeenMs: serverNowMs,
        lastSeenAt: admin.firestore.FieldValue.serverTimestamp(),
      },
      { merge: true }
    );

    if (codeDocRef) {
      tx.set(
        codeDocRef,
        {
          used: true,
          usedByDeviceId: deviceId,
          usedByPhone: cleanPhone,
          usedAt: admin.firestore.FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
    }
  });

  const signed = signOfflinePermit({
    deviceId,
    isLicensed: true,
    firstRunMs,
    trialEndsMs,
    serverNowMs,
    licensedPhone: cleanPhone,
  });

  return {
    success: true,
    isLicensed: true,
    licensedPhone: cleanPhone,
    firstRunMs,
    trialEndsMs,
    serverNowMs,
    permitPayload: signed.permitPayload,
    permitSignature: signed.permitSignature,
  };
});

/**
 * Helper to deliver FCM push to registered tokens, excluding the sender, and pruning dead tokens.
 */
async function sendPushToTokens({ tokens, title, body, data }) {
  if (!tokens.length) return;

  const chunks = [];
  for (let i = 0; i < tokens.length; i += 450) {
    chunks.push(tokens.slice(i, i + 450));
  }

  for (const batch of chunks) {
    const message = {
      tokens: batch.map((t) => t.token),
      notification: { title, body },
      data: Object.fromEntries(
        Object.entries(data || {}).map(([k, v]) => [k, String(v ?? "")])
      ),
      android: {
        priority: "high",
        notification: {
          channelId: NOTIFICATION_CHANNEL_ID,
          sound: "default",
          defaultVibrateTimings: true,
          icon: "ic_stat_notification",
          color: "#4F46E5",
        },
      },
    };

    const res = await messaging.sendEachForMulticast(message);
    const cleanup = [];
    res.responses.forEach((resp, idx) => {
      if (!resp.success) {
        const code = resp.error?.code || "";
        if (
          code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token"
        ) {
          cleanup.push(db.collection("user_tokens").doc(batch[idx].docId).delete());
        }
      }
    });
    if (cleanup.length) {
      await Promise.allSettled(cleanup);
    }
  }
}

/**
 * 3) Real FCM push on every new community message (works when app is backgrounded or killed!).
 */
exports.onCommunityMessageCreated = onDocumentCreated(
  "community_messages/{msgId}",
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const msg = snap.data() || {};
    const msgId = event.params.msgId;

    const senderUserId = String(msg.senderUserId || "");
    const senderAuthUid = String(msg.senderAuthUid || "");
    const senderAndroidId = String(msg.senderAndroidId || "");
    const senderName = String(msg.senderName || "عضو شبكتي");

    const text = String(msg.text || "").trim();
    let body = text.slice(0, 140);
    if (!body) {
      if (msg.attachmentType === "image") body = "📷 أرسل صورة";
      else if (msg.attachmentType === "audio") body = "🎤 أرسل رسالة صوتية";
      else if (msg.attachmentType === "file") body = `📎 أرسل ملفاً: ${msg.attachmentName || ""}`;
      else body = "رسالة جديدة في مجتمع شبكتي";
    }

    const tokensSnap = await db.collection("user_tokens").get();
    const recipients = [];
    tokensSnap.forEach((doc) => {
      const d = doc.data() || {};
      if (!d.token) return;
      const isSelf =
        (senderUserId && doc.id === senderUserId) ||
        (senderAuthUid && d.authUid === senderAuthUid) ||
        (senderAndroidId && d.androidId === senderAndroidId);
      if (!isSelf) {
        recipients.push({ docId: doc.id, token: d.token });
      }
    });

    await sendPushToTokens({
      tokens: recipients,
      title: `شبكتي · ${senderName}`,
      body,
      data: {
        type: "chat_message",
        messageId: msgId,
        dedupeId: `msg_${msgId}`,
        channel: msg.channel || "general",
        senderUserId,
        senderAuthUid,
        senderAndroidId,
        title: `شبكتي · ${senderName}`,
        body,
      },
    });
  }
);

/**
 * 4) Real FCM push on every new community post.
 */
exports.onCommunityPostCreated = onDocumentCreated(
  "community_posts/{postId}",
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const post = snap.data() || {};
    const postId = event.params.postId;

    const senderUserId = String(post.authorUserId || "");
    const senderAuthUid = String(post.authorAuthUid || "");
    const senderAndroidId = String(post.authorAndroidId || "");
    const authorName = String(post.author || "عضو شبكتي");

    const body =
      String(post.text || "").trim().slice(0, 140) ||
      (post.attachmentType === "image"
        ? "📷 نشر صورة جديدة"
        : post.attachmentType === "audio"
          ? "🎤 نشر تسجيلاً صوتياً"
          : "منشور جديد في مجتمع شبكتي");

    const tokensSnap = await db.collection("user_tokens").get();
    const recipients = [];
    tokensSnap.forEach((doc) => {
      const d = doc.data() || {};
      if (!d.token) return;
      const isSelf =
        (senderUserId && doc.id === senderUserId) ||
        (senderAuthUid && d.authUid === senderAuthUid) ||
        (senderAndroidId && d.androidId === senderAndroidId);
      if (!isSelf) {
        recipients.push({ docId: doc.id, token: d.token });
      }
    });

    await sendPushToTokens({
      tokens: recipients,
      title: `منشور جديد · ${authorName}`,
      body,
      data: {
        type: "community_post",
        postId,
        dedupeId: `post_${postId}`,
        senderUserId,
        senderAuthUid,
        senderAndroidId,
        title: `منشور جديد · ${authorName}`,
        body,
      },
    });
  }
);

/**
 * 5) Real FCM push to the post author when someone interacts/confirms their post.
 */
exports.onCommunityPostInteraction = onDocumentUpdated(
  "community_posts/{postId}",
  async (event) => {
    const before = event.data?.before?.data() || {};
    const after = event.data?.after?.data() || {};
    const prevLikes = Number(before.likesCount || 0);
    const nextLikes = Number(after.likesCount || 0);
    if (nextLikes <= prevLikes) return;

    const postId = event.params.postId;
    const authorUserId = String(after.authorUserId || "");
    if (!authorUserId) return;

    const tokenSnap = await db.collection("user_tokens").doc(authorUserId).get();
    if (!tokenSnap.exists || !tokenSnap.data()?.token) return;

    const snippet = String(after.text || "").trim().slice(0, 60);
    const title = "تفاعل جديد على منشورك";
    const body = snippet
      ? `تم تأكيد منشورك: "${snippet}" (${nextLikes} تأكيد)`
      : `حصل منشورك على تأكيد جديد (${nextLikes})`;

    await sendPushToTokens({
      tokens: [{ docId: authorUserId, token: tokenSnap.data().token }],
      title,
      body,
      data: {
        type: "post_like",
        postId,
        dedupeId: `like_${postId}_${nextLikes}`,
        title,
        body,
      },
    });
  }
);
