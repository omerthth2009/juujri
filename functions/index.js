/**
 * Wesal (وصال) Cloud Functions for Firebase (2nd Gen)
 *
 * Production server-side handlers for:
 *  - Scheduled story expiration cleanup (marks expired stories inactive)
 *  - Push notification delivery (Firestore notification feed + FCM push) on new messages & incoming calls
 *  - Account deletion cleanup across user directory & unique username mapping
 *
 * Note: Named Firestore Enterprise database matches R.string.firestore_database_id.
 */
const { onDocumentCreated, onDocumentDeleted } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");

admin.initializeApp();

const DATABASE_ID =
  process.env.WESAL_FIRESTORE_DB || "(default)";
const db = getFirestore(DATABASE_ID);

function normalizeLang(raw) {
  return typeof raw === "string" && raw.trim().toLowerCase().startsWith("ar")
    ? "ar"
    : "en";
}

function localizedStrings(lang) {
  if (lang === "ar") {
    return {
      appName: "وصال",
      defaultUser: "مستخدم وصال",
      newMessage: "رسالة جديدة على وصال",
      attachmentGeneric: "مرفق جديد",
      audio: "رسالة صوتية",
      image: "صورة",
      video: "فيديو",
      file: (name) => (name ? `ملف: ${name}` : "ملف"),
      poll: (q) => (q ? `استطلاع: ${q}` : "استطلاع"),
      location: (label) => (label ? `موقع: ${label}` : "موقع مشارَك"),
      incomingVoiceCall: "مكالمة صوتية واردة",
      incomingVideoCall: "مكالمة فيديو واردة",
      incomingGroupVoiceCall: "مكالمة صوتية جماعية واردة",
      incomingGroupVideoCall: "مكالمة فيديو جماعية واردة",
      contactRequest: "أرسل لك طلب إضافة إلى جهات الاتصال",
    };
  }
  return {
    appName: "Wesal",
    defaultUser: "Wesal user",
    newMessage: "New message on Wesal",
    attachmentGeneric: "New attachment",
    audio: "Voice message",
    image: "Photo",
    video: "Video",
    file: (name) => (name ? `File: ${name}` : "File"),
    poll: (q) => (q ? `Poll: ${q}` : "Poll"),
    location: (label) => (label ? `Location: ${label}` : "Shared location"),
    incomingVoiceCall: "Incoming voice call",
    incomingVideoCall: "Incoming video call",
    incomingGroupVoiceCall: "Incoming group voice call",
    incomingGroupVideoCall: "Incoming group video call",
    contactRequest: "Sent you a contact request",
  };
}

function resolveMessageFallbackBody(message, lang) {
  const s = localizedStrings(lang);
  if (message.type === "AUDIO") return s.audio;
  if (message.type === "IMAGE") return s.image;
  if (message.type === "VIDEO") return s.video;
  if (message.type === "FILE") return s.file(message.fileName);
  if (message.type === "POLL") return s.poll(message.pollQuestion);
  if (message.type === "LOCATION") return s.location(message.locationLabel);
  return s.attachmentGeneric;
}

async function collectActiveDeviceTargets(uid, userData) {
  const seenTokens = new Set();
  const targets = [];

  try {
    const sessionsSnap = await db
      .collection("users")
      .doc(uid)
      .collection("sessions")
      .get();
    for (const doc of sessionsSnap.docs) {
      const sData = doc.data() || {};
      if (sData.revoked === true) continue;
      const token =
        typeof sData.fcmToken === "string" ? sData.fcmToken.trim() : "";
      if (!token || seenTokens.has(token)) continue;
      seenTokens.add(token);
      targets.push({
        token,
        lang: normalizeLang(sData.language),
        sessionRef: doc.ref,
        isLegacy: false,
      });
    }
  } catch (_) {
    // Gracefully fall back to legacy single-token field.
  }

  const legacyToken =
    userData && typeof userData.fcmToken === "string"
      ? userData.fcmToken.trim()
      : "";
  if (legacyToken && !seenTokens.has(legacyToken)) {
    seenTokens.add(legacyToken);
    targets.push({
      token: legacyToken,
      lang: normalizeLang(userData && userData.language),
      sessionRef: null,
      isLegacy: true,
    });
  }

  return targets;
}

async function dispatchFcmPush(uid, userData, payload) {
  const targets = await collectActiveDeviceTargets(uid, userData);
  if (targets.length === 0) return;

  const rawData = payload.data || {};
  const androidConfig = {
    priority: "high",
  };
  if (typeof payload.ttlMs === "number" && payload.ttlMs > 0) {
    androidConfig.ttl = payload.ttlMs;
  }

  const sentAtMs = String(Date.now());
  await Promise.all(
    targets.map(async (target) => {
      const s = localizedStrings(target.lang);
      const stringData = {};
      for (const [k, v] of Object.entries(rawData)) {
        if (v !== undefined && v !== null) {
          stringData[k] = String(v);
        }
      }
      const resolvedTitle =
        typeof payload.titleForLang === "function"
          ? payload.titleForLang(target.lang)
          : payload.title || s.appName;
      const resolvedBody =
        typeof payload.bodyForLang === "function"
          ? payload.bodyForLang(target.lang)
          : payload.body || "";

      stringData.title = String(resolvedTitle);
      stringData.body = String(resolvedBody);
      stringData.channelId = String(payload.channelId || "wesal_messages");
      stringData.visibility = String(payload.visibility || "PRIVATE");
      stringData.sentAtMs = sentAtMs;

      try {
        // Data-only FCM message guarantees WesalMessagingService handles recipientUid isolation,
        // lock-screen visibility, CallStyle UI, localization, and messageId deduplication without OS duplicates.
        await admin.messaging().send({
          token: target.token,
          data: stringData,
          android: androidConfig,
        });
      } catch (err) {
        const code = err && err.code ? String(err.code) : "";
        if (
          code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token"
        ) {
          if (target.sessionRef) {
            await target.sessionRef
              .update({ fcmToken: admin.firestore.FieldValue.delete() })
              .catch(() => {});
          }
          // Only delete legacy users/{uid}.fcmToken when it matches the failing token.
          if (
            userData &&
            typeof userData.fcmToken === "string" &&
            userData.fcmToken.trim() === target.token
          ) {
            await db
              .collection("users")
              .doc(uid)
              .update({
                fcmToken: admin.firestore.FieldValue.delete(),
                updatedAt: admin.firestore.FieldValue.serverTimestamp(),
              })
              .catch(() => {});
          }
        }
      }
    })
  );
}

exports.notifyOnNewMessage = onDocumentCreated(
  {
    document: "chats/{chatId}/messages/{messageId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const message = snap.data();
    if (!message || message.deleted) return;

    const chatId = event.params.chatId;
    const chatDoc = await db.collection("chats").doc(chatId).get();
    const chat = chatDoc.exists ? chatDoc.data() : null;
    const recipients = (message.participantIds || []).filter(
      (uid) => uid && uid !== message.senderId
    );
    if (recipients.length === 0) return;

    const enStrings = localizedStrings("en");
    const defaultTitle = String(
      (chat && chat.title) || message.senderName || enStrings.newMessage
    ).slice(0, 80);
    const defaultBody = String(
      message.text || resolveMessageFallbackBody(message, "en")
    ).slice(0, 240);

    await Promise.all(
      recipients.map(async (uid) => {
        const userSnap = await db.collection("users").doc(uid).get();
        const userData = userSnap.data() || {};
        if (
          Array.isArray(userData.blockedUserIds) &&
          userData.blockedUserIds.includes(message.senderId)
        ) {
          return;
        }
        if (
          Array.isArray(userData.mutedChatIds) &&
          userData.mutedChatIds.includes(chatId)
        ) {
          return;
        }
        await db
          .collection("users")
          .doc(uid)
          .collection("notifications")
          .add({
            type: "MESSAGE",
            title: defaultTitle,
            body: defaultBody,
            chatId,
            messageId: event.params.messageId,
            peerId: message.senderId || "",
            read: false,
            createdAt: admin.firestore.FieldValue.serverTimestamp(),
          });

        await dispatchFcmPush(uid, userData, {
          titleForLang: (lang) =>
            String(
              (chat && chat.title) ||
                message.senderName ||
                localizedStrings(lang).newMessage
            ).slice(0, 80),
          bodyForLang: (lang) =>
            String(
              message.text || resolveMessageFallbackBody(message, lang)
            ).slice(0, 240),
          channelId: "wesal_messages",
          visibility: "PRIVATE",
          data: {
            type: chat && chat.type === "GROUP" ? "GROUP_MESSAGE" : "MESSAGE",
            messageType: String(message.type || "TEXT"),
            isGroup: String(Boolean(chat && chat.type === "GROUP")),
            senderName: String(message.senderName || ""),
            chatTitle: String((chat && chat.title) || ""),
            fileName: String(message.fileName || ""),
            pollQuestion: String(message.pollQuestion || ""),
            locationLabel: String(message.locationLabel || ""),
            recipientUid: String(uid),
            chatId: String(chatId),
            messageId: String(event.params.messageId),
            peerId: String(message.senderId || ""),
          },
        });
      })
    );
  }
);

exports.notifyOnIncomingCall = onDocumentCreated(
  {
    document: "calls/{callId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const call = snap.data();
    if (!call || call.status !== "RINGING") return;

    const callLabelForLang = (lang) => {
      const s = localizedStrings(lang);
      if (call.groupCall) {
        return call.callType === "VIDEO"
          ? s.incomingGroupVideoCall
          : s.incomingGroupVoiceCall;
      }
      return call.callType === "VIDEO"
        ? s.incomingVideoCall
        : s.incomingVoiceCall;
    };
    const title = String(call.callerName || localizedStrings("en").defaultUser).slice(0, 80);
    const label = callLabelForLang("en");

    if (call.groupCall) {
      const recipients = Array.from(
        new Set(Array.isArray(call.participantIds) ? call.participantIds : [])
      )
        .filter((uid) => typeof uid === "string" && uid && uid !== call.callerId)
        .slice(0, 31);
      if (recipients.length === 0) return;

      await Promise.all(
        recipients.map(async (uid) => {
          const userSnap = await db.collection("users").doc(uid).get();
          const userData = userSnap.data() || {};
          if (
            Array.isArray(userData.blockedUserIds) &&
            userData.blockedUserIds.includes(call.callerId)
          ) {
            return;
          }
          await db
            .collection("users")
            .doc(uid)
            .collection("notifications")
            .add({
              type: "CALL",
              title,
              body: label,
              callId: String(event.params.callId),
              peerId: call.callerId || "",
              read: false,
              createdAt: admin.firestore.FieldValue.serverTimestamp(),
            });

          await dispatchFcmPush(uid, userData, {
            titleForLang: (lang) =>
              String(call.callerName || localizedStrings(lang).defaultUser).slice(0, 80),
            bodyForLang: callLabelForLang,
            channelId: "wesal_calls",
            visibility: "PUBLIC",
            ttlMs: 60000,
            data: {
              type: "CALL",
              senderName: String(call.callerName || ""),
              recipientUid: String(uid),
              callId: String(event.params.callId),
              peerId: String(call.callerId || ""),
              callType: String(call.callType || "AUDIO"),
              isVideo: String(call.callType === "VIDEO"),
              groupCall: "true",
            },
          });
        })
      );
      return;
    }

    if (!call.calleeId) return;

    const calleeSnap = await db.collection("users").doc(call.calleeId).get();
    const callee = calleeSnap.data() || {};
    if (
      Array.isArray(callee.blockedUserIds) &&
      callee.blockedUserIds.includes(call.callerId)
    ) {
      await snap.ref.update({
        status: "DECLINED",
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });
      return;
    }

    await db
      .collection("users")
      .doc(call.calleeId)
      .collection("notifications")
      .add({
        type: "CALL",
        title,
        body: label,
        callId: String(event.params.callId),
        peerId: call.callerId || "",
        read: false,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      });

    await dispatchFcmPush(call.calleeId, callee, {
      titleForLang: (lang) =>
        String(call.callerName || localizedStrings(lang).defaultUser).slice(0, 80),
      bodyForLang: callLabelForLang,
      channelId: "wesal_calls",
      visibility: "PUBLIC",
      ttlMs: 60000,
      data: {
        type: "CALL",
        senderName: String(call.callerName || ""),
        recipientUid: String(call.calleeId),
        callId: String(event.params.callId),
        peerId: String(call.callerId || ""),
        callType: String(call.callType || "AUDIO"),
        isVideo: String(call.callType === "VIDEO"),
        groupCall: "false",
      },
    });
  }
);

exports.notifyOnContactRequest = onDocumentCreated(
  {
    document: "contact_requests/{pairId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const req = snap.data();
    if (!req || req.status !== "PENDING" || !req.toUid) return;

    const toSnap = await db.collection("users").doc(req.toUid).get();
    const toData = toSnap.data() || {};
    if (
      Array.isArray(toData.blockedUserIds) &&
      toData.blockedUserIds.includes(req.fromUid)
    ) {
      return;
    }

    const title = String(req.fromName || localizedStrings("en").defaultUser).slice(0, 80);
    const body = localizedStrings("en").contactRequest;
    await db
      .collection("users")
      .doc(req.toUid)
      .collection("notifications")
      .add({
        type: "SYSTEM",
        title,
        body,
        peerId: req.fromUid || "",
        read: false,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      });

    await dispatchFcmPush(req.toUid, toData, {
      titleForLang: (lang) =>
        String(req.fromName || localizedStrings(lang).defaultUser).slice(0, 80),
      bodyForLang: (lang) => localizedStrings(lang).contactRequest,
      channelId: "wesal_messages",
      data: {
        type: "CONTACT_REQUEST",
        senderName: String(req.fromName || ""),
        recipientUid: String(req.toUid),
        peerId: String(req.fromUid || ""),
      },
    });
  }
);

async function deleteExpiredStatusObject(storagePath) {
  const cleanPath = String(storagePath || "").trim().replace(/^\/+/, "");
  if (!cleanPath) return;

  const supabaseUrl = (process.env.SUPABASE_URL || "").trim().replace(/\/+$/, "");
  const supabaseServiceKey = (process.env.SUPABASE_SERVICE_ROLE_KEY || "").trim();
  if (cleanPath.startsWith("statuses/")) {
    if (supabaseUrl && supabaseServiceKey) {
      const encodedPath = cleanPath
        .split("/")
        .map((segment) => encodeURIComponent(segment))
        .join("/");
      await fetch(`${supabaseUrl}/storage/v1/object/wesal-statuses/${encodedPath}`, {
        method: "DELETE",
        headers: {
          apikey: supabaseServiceKey,
          Authorization: `Bearer ${supabaseServiceKey}`,
        },
      }).catch(() => {});
    }
    return;
  }

  const bucket = admin.storage().bucket();
  await bucket.file(cleanPath).delete().catch(() => {});
}

exports.expireOldStories = onSchedule("every 30 minutes", async () => {
  const now = admin.firestore.Timestamp.now();
  const maxBatches = 10;
  for (let round = 0; round < maxBatches; round++) {
    // Query active && expiresAt <= now without filtering archived == false in Firestore
    // so legacy stories missing the `archived` field still match and expire safely.
    const expiredSnap = await db
      .collection("statuses")
      .where("active", "==", true)
      .where("expiresAt", "<=", now)
      .limit(200)
      .get();

    if (expiredSnap.empty) break;
    const batch = db.batch();
    await Promise.all(
      expiredSnap.docs.map(async (doc) => {
        const data = doc.data() || {};
        const isArchived = data.archived === true;
        if (!isArchived && typeof data.storagePath === "string" && data.storagePath.trim()) {
          await deleteExpiredStatusObject(data.storagePath);
        }
        const updatePayload = {
          active: false,
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        };
        if (data.archived === undefined) {
          updatePayload.archived = false;
        }
        batch.update(doc.ref, updatePayload);
      })
    );
    await batch.commit();
    if (expiredSnap.size < 200) break;
  }
});

exports.cleanupOnUserDeleted = onDocumentDeleted(
  {
    document: "users/{userId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const userId = event.params.userId;
    const deletedUser = event.data && event.data.data ? event.data.data() : null;
    await db.collection("directory").doc(userId).delete().catch(() => {});

    const normalized =
      deletedUser && typeof deletedUser.normalizedUsername === "string"
        ? deletedUser.normalizedUsername
        : deletedUser && typeof deletedUser.username === "string"
        ? deletedUser.username.toLowerCase()
        : "";
    if (normalized) {
      const mappingRef = db.collection("usernames").doc(normalized);
      const mappingSnap = await mappingRef.get().catch(() => null);
      if (mappingSnap && mappingSnap.exists && mappingSnap.data().uid === userId) {
        await mappingRef.delete().catch(() => {});
      }
    }
  }
);
