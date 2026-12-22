import test from "node:test";
import assert from "node:assert/strict";
import { registerHooks } from "node:module";

// Stub Deno ESM URL imports when importing media-gate/index.ts under Node 22 test runner.
registerHooks({
  resolve(specifier, context, nextResolve) {
    if (specifier.startsWith("https://esm.sh/")) {
      return { shortCircuit: true, url: `stub:${specifier}` };
    }
    return nextResolve(specifier, context);
  },
  load(url, context, nextLoad) {
    if (url.startsWith("stub:https://esm.sh/")) {
      return {
        shortCircuit: true,
        format: "module",
        source:
          "export const createClient = () => ({});" +
          "export const createRemoteJWKSet = () => () => ({});" +
          "export const jwtVerify = async () => ({ payload: {} });",
      };
    }
    return nextLoad(url, context);
  },
});

const { authorizeRequest, parseStoragePath, validateEdgeRuntimeConfig } = await import("./index.ts");

function makeFetchDoc(docsMap) {
  return async (docPath) => {
    const doc = docsMap[docPath];
    if (!doc) return { status: 404, doc: null };
    return { status: 200, doc };
  };
}

function docFields(obj) {
  const fields = {};
  for (const [k, v] of Object.entries(obj)) {
    if (typeof v === "string") fields[k] = { stringValue: v };
    else if (typeof v === "boolean") fields[k] = { booleanValue: v };
    else if (Array.isArray(v)) fields[k] = { arrayValue: { values: v.map((s) => ({ stringValue: s })) } };
    else if (v && typeof v === "object" && "timestampValue" in v) fields[k] = { timestampValue: v.timestampValue };
    else if (v && typeof v === "object" && "mapValue" in v) fields[k] = { mapValue: { fields: docFields(v.mapValue) } };
  }
  return fields;
}

const FIXED_NOW_MS = Date.parse("2026-12-07T12:00:00.000Z");

test("A.1 positive: allows sender pending outbox upload & committed sender retry for voice and chat_media", async () => {
  const docs = {
    "chats/chat_ab": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_a", "uid_b"], adminIds: ["uid_a", "uid_b"] }),
    },
    "users/uid_a/outboxMessages/msg_voice_pending": {
      fields: docFields({ chatId: "chat_ab", type: "AUDIO", status: "SENDING" }),
    },
    "users/uid_a/outboxMessages/msg_img_pending": {
      fields: docFields({ chatId: "chat_ab", type: "IMAGE", status: "FAILED" }),
    },
    "chats/chat_ab/messages/msg_committed_a": {
      fields: docFields({ chatId: "chat_ab", messageId: "msg_committed_a", senderId: "uid_a", deleted: false }),
    },
  };
  const deps = { fetchDoc: makeFetchDoc(docs), nowMs: () => FIXED_NOW_MS };

  const voicePending = parseStoragePath("voice_messages/chat_ab/msg_voice_pending.m4a");
  assert.ok(voicePending);
  const resVoicePending = await authorizeRequest(
    "sign-upload",
    voicePending.target,
    voicePending.cleanPath,
    "uid_a",
    "tok_a",
    {
      action: "sign-upload",
      storagePath: voicePending.cleanPath,
      contentType: "audio/mp4",
      fileSizeBytes: 2048,
      durationMs: 4000,
      chatId: "chat_ab",
      messageId: "msg_voice_pending",
    },
    deps,
  );
  assert.deepEqual(resVoicePending, { ok: true });

  const imgRetry = parseStoragePath("chat_media/chat_ab/msg_img_pending/photo.jpg");
  assert.ok(imgRetry);
  const resImgRetry = await authorizeRequest(
    "sign-upload",
    imgRetry.target,
    imgRetry.cleanPath,
    "uid_a",
    "tok_a",
    {
      action: "sign-upload",
      storagePath: imgRetry.cleanPath,
      contentType: "image/jpeg",
      fileSizeBytes: 65536,
      chatId: "chat_ab",
      messageId: "msg_img_pending",
    },
    deps,
  );
  assert.deepEqual(resImgRetry, { ok: true });

  const committedRetry = parseStoragePath("chat_media/chat_ab/msg_committed_a/video.mp4");
  assert.ok(committedRetry);
  const resCommitted = await authorizeRequest(
    "sign-upload",
    committedRetry.target,
    committedRetry.cleanPath,
    "uid_a",
    "tok_a",
    {
      action: "sign-upload",
      storagePath: committedRetry.cleanPath,
      contentType: "video/mp4",
      fileSizeBytes: 128000,
      chatId: "chat_ab",
      messageId: "msg_committed_a",
    },
    deps,
  );
  assert.deepEqual(resCommitted, { ok: true });
});

test("A.1 negative: blocks another participant from overwriting existing media or spoofing outbox/chat/messageId", async () => {
  const docs = {
    "chats/chat_ab": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_a", "uid_b"], adminIds: ["uid_a", "uid_b"] }),
    },
    "chats/chat_other": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_a", "uid_b"] }),
    },
    "chats/chat_ab/messages/msg_owned_by_a": {
      fields: docFields({ chatId: "chat_ab", messageId: "msg_owned_by_a", senderId: "uid_a", deleted: false }),
    },
    // Attacker B even creates a shadow outbox doc with the same messageId in B's outbox:
    "users/uid_b/outboxMessages/msg_owned_by_a": {
      fields: docFields({ chatId: "chat_ab", type: "AUDIO", status: "QUEUED" }),
    },
    // Caller A has an outbox doc for chat_other, NOT chat_ab:
    "users/uid_a/outboxMessages/msg_wrong_chat": {
      fields: docFields({ chatId: "chat_other", type: "IMAGE", status: "QUEUED" }),
    },
    // Cancelled outbox doc:
    "users/uid_a/outboxMessages/msg_cancelled": {
      fields: docFields({ chatId: "chat_ab", type: "AUDIO", status: "CANCELLED" }),
    },
    // Wrong-type outbox doc (TEXT trying to upload chat_media):
    "users/uid_a/outboxMessages/msg_text_only": {
      fields: docFields({ chatId: "chat_ab", type: "TEXT", status: "QUEUED" }),
    },
  };
  const deps = { fetchDoc: makeFetchDoc(docs), nowMs: () => FIXED_NOW_MS };

  // 1. Participant B tries to overwrite A's committed voice note
  const voiceTarget = parseStoragePath("voice_messages/chat_ab/msg_owned_by_a.m4a");
  const r1 = await authorizeRequest(
    "sign-upload",
    voiceTarget.target,
    voiceTarget.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-upload", storagePath: voiceTarget.cleanPath, contentType: "audio/mp4", fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(r1.ok, false);
  assert.equal(r1.status, 403);

  // 2. Participant B tries to upload new chat_media with no message and no outbox item
  const noOutboxTarget = parseStoragePath("chat_media/chat_ab/msg_no_outbox/photo.jpg");
  const r2 = await authorizeRequest(
    "sign-upload",
    noOutboxTarget.target,
    noOutboxTarget.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-upload", storagePath: noOutboxTarget.cleanPath, contentType: "image/jpeg", fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(r2.ok, false);
  assert.equal(r2.status, 403);

  // 3. Outbox belongs to chat_other, caller tries uploading into chat_ab
  const crossChatTarget = parseStoragePath("chat_media/chat_ab/msg_wrong_chat/pic.jpg");
  const r3 = await authorizeRequest(
    "sign-upload",
    crossChatTarget.target,
    crossChatTarget.cleanPath,
    "uid_a",
    "tok_a",
    { action: "sign-upload", storagePath: crossChatTarget.cleanPath, contentType: "image/jpeg", fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(r3.ok, false);
  assert.equal(r3.status, 403);

  // 4. Mismatched body chatId vs storagePath chatId
  const r4 = await authorizeRequest(
    "sign-upload",
    voiceTarget.target,
    voiceTarget.cleanPath,
    "uid_a",
    "tok_a",
    {
      action: "sign-upload",
      storagePath: voiceTarget.cleanPath,
      contentType: "audio/mp4",
      fileSizeBytes: 1024,
      chatId: "chat_other",
      messageId: "msg_owned_by_a",
    },
    deps,
  );
  assert.equal(r4.ok, false);
  assert.equal(r4.status, 403);

  // 5. Cancelled outbox cannot upload
  const cancelledTarget = parseStoragePath("voice_messages/chat_ab/msg_cancelled.m4a");
  const r5 = await authorizeRequest(
    "sign-upload",
    cancelledTarget.target,
    cancelledTarget.cleanPath,
    "uid_a",
    "tok_a",
    { action: "sign-upload", storagePath: cancelledTarget.cleanPath, contentType: "audio/mp4", fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(r5.ok, false);
  assert.equal(r5.status, 403);

  // 6. TEXT outbox cannot authorize chat_media upload
  const textTarget = parseStoragePath("chat_media/chat_ab/msg_text_only/pic.jpg");
  const r6 = await authorizeRequest(
    "sign-upload",
    textTarget.target,
    textTarget.cleanPath,
    "uid_a",
    "tok_a",
    { action: "sign-upload", storagePath: textTarget.cleanPath, contentType: "image/jpeg", fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(r6.ok, false);
  assert.equal(r6.status, 403);
});

test("A.2 positive & negative: status sign-download enforces active, non-archived, and expiresAt > server time", async () => {
  const futureTs = new Date(FIXED_NOW_MS + 60_000).toISOString();
  const pastTs = new Date(FIXED_NOW_MS - 1_000).toISOString();
  const docs = {
    "statuses/st_valid": {
      fields: docFields({
        authorId: "uid_a",
        active: true,
        archived: false,
        privacyMode: "CONTACTS",
        audienceUids: ["uid_a", "uid_b"],
        expiresAt: { timestampValue: futureTs },
      }),
    },
    "statuses/st_expired": {
      fields: docFields({
        authorId: "uid_a",
        active: true,
        archived: false,
        privacyMode: "EVERYONE",
        audienceUids: ["uid_a", "uid_b"],
        expiresAt: { timestampValue: pastTs },
      }),
    },
    "statuses/st_archived": {
      fields: docFields({
        authorId: "uid_a",
        active: true,
        archived: true,
        privacyMode: "CONTACTS",
        audienceUids: ["uid_a", "uid_b"],
        expiresAt: { timestampValue: futureTs },
      }),
    },
    "statuses/st_inactive": {
      fields: docFields({
        authorId: "uid_a",
        active: false,
        archived: false,
        privacyMode: "CONTACTS",
        audienceUids: ["uid_a", "uid_b"],
        expiresAt: { timestampValue: futureTs },
      }),
    },
    "statuses/st_no_expiry": {
      fields: docFields({
        authorId: "uid_a",
        active: true,
        archived: false,
        privacyMode: "CONTACTS",
        audienceUids: ["uid_a", "uid_b"],
      }),
    },
  };
  const deps = { fetchDoc: makeFetchDoc(docs), nowMs: () => FIXED_NOW_MS };

  // Positive: Authorized viewer B accesses active, non-archived, non-expired status
  const validPath = parseStoragePath("statuses/uid_a/items/st_valid.jpg");
  const okViewer = await authorizeRequest(
    "sign-download",
    validPath.target,
    validPath.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: validPath.cleanPath },
    deps,
  );
  assert.deepEqual(okViewer, { ok: true });

  // Negative: Expired status rejected for viewer B even when active=true & archived=false
  const expiredPath = parseStoragePath("statuses/uid_a/items/st_expired.jpg");
  const resExpired = await authorizeRequest(
    "sign-download",
    expiredPath.target,
    expiredPath.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: expiredPath.cleanPath },
    deps,
  );
  assert.equal(resExpired.ok, false);
  assert.equal(resExpired.status, 403);

  // Negative: Archived status rejected for viewer B
  const archivedPath = parseStoragePath("statuses/uid_a/items/st_archived.jpg");
  const resArchived = await authorizeRequest(
    "sign-download",
    archivedPath.target,
    archivedPath.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: archivedPath.cleanPath },
    deps,
  );
  assert.equal(resArchived.ok, false);
  assert.equal(resArchived.status, 403);

  // Negative: Inactive status rejected for viewer B
  const inactivePath = parseStoragePath("statuses/uid_a/items/st_inactive.jpg");
  const resInactive = await authorizeRequest(
    "sign-download",
    inactivePath.target,
    inactivePath.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: inactivePath.cleanPath },
    deps,
  );
  assert.equal(resInactive.ok, false);
  assert.equal(resInactive.status, 403);

  // Negative: Missing expiresAt fails closed
  const noExpiryPath = parseStoragePath("statuses/uid_a/items/st_no_expiry.jpg");
  const resNoExpiry = await authorizeRequest(
    "sign-download",
    noExpiryPath.target,
    noExpiryPath.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: noExpiryPath.cleanPath },
    deps,
  );
  assert.equal(resNoExpiry.ok, false);
  assert.equal(resNoExpiry.status, 403);

  // Negative: Non-audience Eve rejected on active valid status
  const resEve = await authorizeRequest(
    "sign-download",
    validPath.target,
    validPath.cleanPath,
    "uid_eve",
    "tok_eve",
    { action: "sign-download", storagePath: validPath.cleanPath },
    deps,
  );
  assert.equal(resEve.ok, false);
  assert.equal(resEve.status, 403);

  // Positive: Author A retains archive access & pre-commit upload finalizing access
  const okAuthorArchived = await authorizeRequest(
    "sign-download",
    archivedPath.target,
    archivedPath.cleanPath,
    "uid_a",
    "tok_a",
    { action: "sign-download", storagePath: archivedPath.cleanPath },
    deps,
  );
  assert.deepEqual(okAuthorArchived, { ok: true });
});

test("A.3 runtime config: validateEdgeRuntimeConfig fails closed when required secrets are missing or mismatched", () => {
  const missing = validateEdgeRuntimeConfig(() => "");
  assert.equal(missing.ok, false);

  const wrongProject = validateEdgeRuntimeConfig((k) =>
    k === "FIREBASE_PROJECT_ID" ? "other-proj" : "(default)",
  );
  assert.equal(wrongProject.ok, false);

  const missingDb = validateEdgeRuntimeConfig((k) =>
    k === "FIREBASE_PROJECT_ID" ? "wesal-ff549" : "",
  );
  assert.equal(missingDb.ok, false);

  const valid = validateEdgeRuntimeConfig((k) =>
    k === "FIREBASE_PROJECT_ID" ? "wesal-ff549" : "(default)",
  );
  assert.deepEqual(valid, {
    ok: true,
    firebaseProjectId: "wesal-ff549",
    firestoreDatabaseId: "(default)",
  });
});

test("A.4 chat_file and forwarded media: enforces FILE message/outbox ownership, forwarded download ACL, and avatar ACL", async () => {
  const docs = {
    "chats/chat_ab": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_a", "uid_b"], adminIds: ["uid_a", "uid_b"] }),
    },
    "chats/chat_bc": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_b", "uid_c"], adminIds: ["uid_b", "uid_c"] }),
    },
    "users/uid_a/outboxMessages/msg_file_1": {
      fields: docFields({ chatId: "chat_ab", type: "FILE", status: "SENDING" }),
    },
    "users/uid_a/outboxMessages/msg_text_wrong": {
      fields: docFields({ chatId: "chat_ab", type: "TEXT", status: "SENDING" }),
    },
    "chats/chat_bc/messages/msg_fwd_1": {
      fields: docFields({
        chatId: "chat_bc",
        messageId: "msg_fwd_1",
        senderId: "uid_b",
        deleted: false,
        storagePath: "chat_media/chat_ab/msg_img_1/pic.jpg",
        thumbnailStoragePath: "chat_media/chat_ab/msg_img_1/thumb_pic.jpg",
      }),
    },
  };
  const deps = { fetchDoc: makeFetchDoc(docs), nowMs: () => FIXED_NOW_MS };

  const okFile = parseStoragePath("chats/chat_ab/uid_a/msg_file_1_contract.pdf");
  assert.ok(okFile);
  assert.deepEqual(
    await authorizeRequest(
      "sign-upload",
      okFile.target,
      okFile.cleanPath,
      "uid_a",
      "tok_a",
      {
        action: "sign-upload",
        storagePath: okFile.cleanPath,
        contentType: "application/pdf",
        fileSizeBytes: 10240,
        chatId: "chat_ab",
        messageId: "msg_file_1",
      },
      deps,
    ),
    { ok: true },
  );

  // Wrong outbox type or missing outbox blocked for chat_file
  const badTypeFile = parseStoragePath("chats/chat_ab/uid_a/msg_text_wrong_note.pdf");
  const rBadType = await authorizeRequest(
    "sign-upload",
    badTypeFile.target,
    badTypeFile.cleanPath,
    "uid_a",
    "tok_a",
    {
      action: "sign-upload",
      storagePath: badTypeFile.cleanPath,
      contentType: "application/pdf",
      fileSizeBytes: 1024,
      chatId: "chat_ab",
      messageId: "msg_text_wrong",
    },
    deps,
  );
  assert.equal(rBadType.ok, false);
  assert.equal(rBadType.status, 403);

  const missingFile = parseStoragePath("chats/chat_ab/uid_b/arbitrary.pdf");
  const rMissing = await authorizeRequest(
    "sign-upload",
    missingFile.target,
    missingFile.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-upload", storagePath: missingFile.cleanPath, contentType: "application/pdf", fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(rMissing.ok, false);
  assert.equal(rMissing.status, 403);

  // Forwarded thumbnail & media sign-download succeeds for uid_c in destination chat_bc, fails for uid_eve
  const fwdThumb = parseStoragePath("chat_media/chat_ab/msg_img_1/thumb_pic.jpg");
  assert.deepEqual(
    await authorizeRequest(
      "sign-download",
      fwdThumb.target,
      fwdThumb.cleanPath,
      "uid_c",
      "tok_c",
      { action: "sign-download", storagePath: fwdThumb.cleanPath, chatId: "chat_bc", messageId: "msg_fwd_1" },
      deps,
    ),
    { ok: true },
  );

  const eveFwd = await authorizeRequest(
    "sign-download",
    fwdThumb.target,
    fwdThumb.cleanPath,
    "uid_eve",
    "tok_e",
    { action: "sign-download", storagePath: fwdThumb.cleanPath, chatId: "chat_bc", messageId: "msg_fwd_1" },
    deps,
  );
  assert.equal(eveFwd.ok, false);
  assert.equal(eveFwd.status, 403);

  // Avatar owner upload/delete allowed; other user or oversized/non-image rejected
  const avatarA = parseStoragePath("avatars/uid_a/avatar_1.jpg");
  assert.deepEqual(
    await authorizeRequest(
      "sign-upload",
      avatarA.target,
      avatarA.cleanPath,
      "uid_a",
      "tok_a",
      { action: "sign-upload", storagePath: avatarA.cleanPath, contentType: "image/jpeg", fileSizeBytes: 50000 },
      deps,
    ),
    { ok: true },
  );
  const avatarSpoof = await authorizeRequest(
    "delete",
    avatarA.target,
    avatarA.cleanPath,
    "uid_b",
    "tok_b",
    { action: "delete", storagePath: avatarA.cleanPath },
    deps,
  );
  assert.equal(avatarSpoof.ok, false);
  assert.equal(avatarSpoof.status, 403);
});

test("A.5 origin sign-download: blocks deleted, expired, missing, and path-mismatched chat media while allowing active, outbox, and non-expired", async () => {
  const futureTs = new Date(FIXED_NOW_MS + 60_000).toISOString();
  const pastTs = new Date(FIXED_NOW_MS - 1_000).toISOString();
  const docs = {
    "chats/chat_ab": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_a", "uid_b"], adminIds: ["uid_a", "uid_b"] }),
    },
    "chats/chat_bc": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_b", "uid_c"], adminIds: ["uid_b", "uid_c"] }),
    },
    "chats/chat_ab/messages/msg_active_voice": {
      fields: docFields({
        chatId: "chat_ab",
        messageId: "msg_active_voice",
        senderId: "uid_a",
        deleted: false,
        storagePath: "voice_messages/chat_ab/msg_active_voice.m4a",
        expiresAt: { timestampValue: futureTs },
      }),
    },
    "chats/chat_ab/messages/msg_deleted_img": {
      fields: docFields({
        chatId: "chat_ab",
        messageId: "msg_deleted_img",
        senderId: "uid_a",
        deleted: true,
        storagePath: "",
      }),
    },
    "chats/chat_ab/messages/msg_expired_img": {
      fields: docFields({
        chatId: "chat_ab",
        messageId: "msg_expired_img",
        senderId: "uid_a",
        deleted: false,
        storagePath: "chat_media/chat_ab/msg_expired_img/photo.jpg",
        expiresAt: { timestampValue: pastTs },
      }),
    },
    "chats/chat_ab/messages/msg_file_active": {
      fields: docFields({
        chatId: "chat_ab",
        messageId: "msg_file_active",
        senderId: "uid_a",
        deleted: false,
        storagePath: "chats/chat_ab/uid_a/msg_file_active_doc.pdf",
      }),
    },
    "users/uid_a/outboxMessages/msg_outbox_img": {
      fields: docFields({
        chatId: "chat_ab",
        type: "IMAGE",
        status: "SENDING",
      }),
    },
    "chats/chat_bc/messages/msg_fwd_expired": {
      fields: docFields({
        chatId: "chat_bc",
        messageId: "msg_fwd_expired",
        senderId: "uid_b",
        deleted: false,
        storagePath: "chat_media/chat_ab/msg_active_voice/pic.jpg",
        expiresAt: { timestampValue: pastTs },
      }),
    },
  };
  const deps = { fetchDoc: makeFetchDoc(docs), nowMs: () => FIXED_NOW_MS };

  // 1. Active voice note allowed for participant
  const voiceActive = parseStoragePath("voice_messages/chat_ab/msg_active_voice.m4a");
  assert.deepEqual(
    await authorizeRequest(
      "sign-download",
      voiceActive.target,
      voiceActive.cleanPath,
      "uid_b",
      "tok_b",
      { action: "sign-download", storagePath: voiceActive.cleanPath },
      deps,
    ),
    { ok: true },
  );

  // 2. Deleted message media blocked with 403
  const imgDeleted = parseStoragePath("chat_media/chat_ab/msg_deleted_img/photo.jpg");
  const rDeleted = await authorizeRequest(
    "sign-download",
    imgDeleted.target,
    imgDeleted.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: imgDeleted.cleanPath },
    deps,
  );
  assert.equal(rDeleted.ok, false);
  assert.equal(rDeleted.status, 403);

  // 3. Disappearing expired message media blocked with 403
  const imgExpired = parseStoragePath("chat_media/chat_ab/msg_expired_img/photo.jpg");
  const rExpired = await authorizeRequest(
    "sign-download",
    imgExpired.target,
    imgExpired.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: imgExpired.cleanPath },
    deps,
  );
  assert.equal(rExpired.ok, false);
  assert.equal(rExpired.status, 403);

  // 4. Path mismatch using active messageId blocked with 403
  const mismatchFile = parseStoragePath("chats/chat_ab/uid_a/other_file.pdf");
  const rMismatch = await authorizeRequest(
    "sign-download",
    mismatchFile.target,
    mismatchFile.cleanPath,
    "uid_b",
    "tok_b",
    {
      action: "sign-download",
      storagePath: mismatchFile.cleanPath,
      chatId: "chat_ab",
      messageId: "msg_file_active",
    },
    deps,
  );
  assert.equal(rMismatch.ok, false);
  assert.equal(rMismatch.status, 403);

  // 5. Matching chat_file allowed even without body messageId (inferred prefix)
  const validFile = parseStoragePath("chats/chat_ab/uid_a/msg_file_active_doc.pdf");
  assert.deepEqual(
    await authorizeRequest(
      "sign-download",
      validFile.target,
      validFile.cleanPath,
      "uid_b",
      "tok_b",
      { action: "sign-download", storagePath: validFile.cleanPath },
      deps,
    ),
    { ok: true },
  );

  // 6. Sender pre-commit outbox finalizing allowed for sender, denied for peer
  const outboxImg = parseStoragePath("chat_media/chat_ab/msg_outbox_img/photo.jpg");
  assert.deepEqual(
    await authorizeRequest(
      "sign-download",
      outboxImg.target,
      outboxImg.cleanPath,
      "uid_a",
      "tok_a",
      { action: "sign-download", storagePath: outboxImg.cleanPath },
      deps,
    ),
    { ok: true },
  );
  const rOutboxPeer = await authorizeRequest(
    "sign-download",
    outboxImg.target,
    outboxImg.cleanPath,
    "uid_b",
    "tok_b",
    { action: "sign-download", storagePath: outboxImg.cleanPath },
    deps,
  );
  assert.equal(rOutboxPeer.ok, false);
  assert.equal(rOutboxPeer.status, 403);

  // 7. Forwarded expired message blocked for destination participant
  const fwdExpired = parseStoragePath("chat_media/chat_ab/msg_active_voice/pic.jpg");
  const rFwdExpired = await authorizeRequest(
    "sign-download",
    fwdExpired.target,
    fwdExpired.cleanPath,
    "uid_c",
    "tok_c",
    { action: "sign-download", storagePath: fwdExpired.cleanPath, chatId: "chat_bc", messageId: "msg_fwd_expired" },
    deps,
  );
  assert.equal(rFwdExpired.ok, false);
  assert.equal(rFwdExpired.status, 403);
});

test("A.6 C-09 security hardening: enforces strict MIME allowlists, required contentType, and safe filenames", async () => {
  const docs = {
    "chats/chat_ab": {
      fields: docFields({ type: "DIRECT", participantIds: ["uid_a", "uid_b"], adminIds: ["uid_a", "uid_b"] }),
    },
    "users/uid_a/outboxMessages/msg_img_c09": {
      fields: docFields({ chatId: "chat_ab", type: "IMAGE", status: "SENDING" }),
    },
    "users/uid_a/outboxMessages/msg_file_c09": {
      fields: docFields({ chatId: "chat_ab", type: "FILE", status: "SENDING" }),
    },
    "users/uid_a/outboxMessages/msg_voice_c09": {
      fields: docFields({ chatId: "chat_ab", type: "AUDIO", status: "SENDING" }),
    },
  };
  const deps = { fetchDoc: makeFetchDoc(docs), nowMs: () => FIXED_NOW_MS };

  // 1. SVG path or image/svg+xml MIME blocked for avatars & chat_media
  assert.equal(parseStoragePath("avatars/uid_a/evil.svg"), null);
  assert.equal(parseStoragePath("chat_media/chat_ab/msg_img_c09/.hidden"), null);

  const avatarJpg = parseStoragePath("avatars/uid_a/pic.jpg");
  const rAvatarSvg = await authorizeRequest(
    "sign-upload",
    avatarJpg.target,
    avatarJpg.cleanPath,
    "uid_a",
    "tok_a",
    { action: "sign-upload", storagePath: avatarJpg.cleanPath, contentType: "image/svg+xml", fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(rAvatarSvg.ok, false);
  assert.equal(rAvatarSvg.status, 415);

  const rAvatarMissingMime = await authorizeRequest(
    "sign-upload",
    avatarJpg.target,
    avatarJpg.cleanPath,
    "uid_a",
    "tok_a",
    { action: "sign-upload", storagePath: avatarJpg.cleanPath, fileSizeBytes: 1024 },
    deps,
  );
  assert.equal(rAvatarMissingMime.ok, false);
  assert.equal(rAvatarMissingMime.status, 415);

  // 2. Voice missing contentType rejected
  const voicePath = parseStoragePath("voice_messages/chat_ab/msg_voice_c09.m4a");
  const rVoiceMissing = await authorizeRequest(
    "sign-upload",
    voicePath.target,
    voicePath.cleanPath,
    "uid_a",
    "tok_a",
    { action: "sign-upload", storagePath: voicePath.cleanPath, fileSizeBytes: 2048 },
    deps,
  );
  assert.equal(rVoiceMissing.ok, false);
  assert.equal(rVoiceMissing.status, 400);

  // 3. chat_file rejects active web / script / executable / APK MIME types
  const apkFile = parseStoragePath("chats/chat_ab/uid_a/msg_file_c09_app.apk");
  const rApk = await authorizeRequest(
    "sign-upload",
    apkFile.target,
    apkFile.cleanPath,
    "uid_a",
    "tok_a",
    {
      action: "sign-upload",
      storagePath: apkFile.cleanPath,
      contentType: "application/vnd.android.package-archive",
      fileSizeBytes: 4096,
      chatId: "chat_ab",
      messageId: "msg_file_c09",
    },
    deps,
  );
  assert.equal(rApk.ok, false);
  assert.equal(rApk.status, 415);

  // 4. Status image extension cannot spoof video MIME type
  const statusImg = parseStoragePath("statuses/uid_a/items/st_c09.jpg");
  const rStatusMismatch = await authorizeRequest(
    "sign-upload",
    statusImg.target,
    statusImg.cleanPath,
    "uid_a",
    "tok_a",
    {
      action: "sign-upload",
      storagePath: statusImg.cleanPath,
      contentType: "video/mp4",
      fileSizeBytes: 4096,
    },
    deps,
  );
  assert.equal(rStatusMismatch.ok, false);
  assert.equal(rStatusMismatch.status, 415);
});

test("A.7 C-06 avatar privacy: avatar sign-download enforces directory showPhoto and allows owner", async () => {
  const docs = {
    "directory/uid_public": {
      fields: docFields({ uid: "uid_public", showPhoto: true }),
    },
    "directory/uid_hidden": {
      fields: docFields({ uid: "uid_hidden", showPhoto: false }),
    },
  };
  const deps = { fetchDoc: makeFetchDoc(docs), nowMs: () => FIXED_NOW_MS };

  const publicAvatar = parseStoragePath("avatars/uid_public/avatar_1.jpg");
  assert.deepEqual(
    await authorizeRequest(
      "sign-download",
      publicAvatar.target,
      publicAvatar.cleanPath,
      "uid_viewer",
      "tok_viewer",
      { action: "sign-download", storagePath: publicAvatar.cleanPath },
      deps,
    ),
    { ok: true },
  );

  const hiddenAvatar = parseStoragePath("avatars/uid_hidden/avatar_2.jpg");
  const blockedViewer = await authorizeRequest(
    "sign-download",
    hiddenAvatar.target,
    hiddenAvatar.cleanPath,
    "uid_viewer",
    "tok_viewer",
    { action: "sign-download", storagePath: hiddenAvatar.cleanPath },
    deps,
  );
  assert.equal(blockedViewer.ok, false);
  assert.equal(blockedViewer.status, 403);

  // Owner always allowed even when showPhoto=false
  assert.deepEqual(
    await authorizeRequest(
      "sign-download",
      hiddenAvatar.target,
      hiddenAvatar.cleanPath,
      "uid_hidden",
      "tok_hidden",
      { action: "sign-download", storagePath: hiddenAvatar.cleanPath },
      deps,
    ),
    { ok: true },
  );

  // Missing directory doc fails closed
  const missingAvatar = parseStoragePath("avatars/uid_missing/avatar_3.jpg");
  const blockedMissing = await authorizeRequest(
    "sign-download",
    missingAvatar.target,
    missingAvatar.cleanPath,
    "uid_viewer",
    "tok_viewer",
    { action: "sign-download", storagePath: missingAvatar.cleanPath },
    deps,
  );
  assert.equal(blockedMissing.ok, false);
  assert.equal(blockedMissing.status, 403);
});


