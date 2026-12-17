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

async function dispatchFcmPush(uid, userData, payload) {
  const token = userData && typeof userData.fcmToken === "string" ? userData.fcmToken.trim() : "";
  if (!token) return;
  try {
    await admin.messaging().send({
      token,
      notification: {
        title: payload.title,
        body: payload.body,
      },
      data: payload.data || {},
      android: {
        priority: "high",
        notification: {
          channelId: payload.channelId || "wesal_messages",
        },
      },
    });
  } catch (err) {
    const code = err && err.code ? String(err.code) : "";
    if (
      code === "messaging/registration-token-not-registered" ||
      code === "messaging/invalid-registration-token"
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

    const title = String(
      (chat && chat.title) || message.senderName || "رسالة جديدة على وصال"
    ).slice(0, 80);
    let fallbackBody = "مرفق جديد";
    if (message.type === "AUDIO") fallbackBody = "🎤 رسالة صوتية";
    else if (message.type === "IMAGE") fallbackBody = "📷 صورة";
    else if (message.type === "VIDEO") fallbackBody = "🎬 فيديو";
    else if (message.type === "FILE") fallbackBody = `📎 ${message.fileName || "ملف"}`;
    else if (message.type === "POLL") fallbackBody = `📊 ${message.pollQuestion || "استطلاع"}`;
    else if (message.type === "LOCATION") fallbackBody = `📍 ${message.locationLabel || "موقع مشارَك"}`;
    const body = String(message.text || fallbackBody).slice(0, 240);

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
            title,
            body,
            chatId,
            messageId: event.params.messageId,
            peerId: message.senderId || "",
            read: false,
            createdAt: admin.firestore.FieldValue.serverTimestamp(),
          });

        await dispatchFcmPush(uid, userData, {
          title,
          body,
          channelId: "wesal_messages",
          data: {
            type: "MESSAGE",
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
    if (!call || call.status !== "RINGING" || !call.calleeId) return;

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

    const title = String(call.callerName || "مستخدم وصال").slice(0, 80);
    const label =
      call.callType === "VIDEO" ? "مكالمة فيديو واردة" : "مكالمة صوتية واردة";

    await db
      .collection("users")
      .doc(call.calleeId)
      .collection("notifications")
      .add({
        type: "CALL",
        title,
        body: label,
        peerId: call.callerId || "",
        read: false,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      });

    await dispatchFcmPush(call.calleeId, callee, {
      title,
      body: label,
      channelId: "wesal_calls",
      data: {
        type: "CALL",
        recipientUid: String(call.calleeId),
        callId: String(event.params.callId),
        peerId: String(call.callerId || ""),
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

    const title = String(req.fromName || "مستخدم وصال").slice(0, 80);
    const body = "أرسل لك طلب إضافة إلى جهات الاتصال";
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
      title,
      body,
      channelId: "wesal_messages",
      data: {
        type: "CONTACT_REQUEST",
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
  const expiredSnap = await db
    .collection("statuses")
    .where("active", "==", true)
    .where("expiresAt", "<=", now)
    .limit(200)
    .get();

  if (expiredSnap.empty) return;
  const batch = db.batch();
  await Promise.all(
    expiredSnap.docs.map(async (doc) => {
      const data = doc.data();
      if (data && typeof data.storagePath === "string" && data.storagePath.trim()) {
        await deleteExpiredStatusObject(data.storagePath);
      }
      batch.update(doc.ref, {
        active: false,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });
    })
  );
  await batch.commit();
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
