// Supabase Edge Function: media-gate
// Verifies Firebase Auth ID tokens (RS256 via Google JWKS) and enforces Cloud Firestore
// conversation participant / status audience authorization before minting short-lived
// Supabase Storage signed upload/download URLs or deleting objects.
//
// Deployed on Supabase Free plan; SUPABASE_SERVICE_ROLE_KEY remains strictly server-side.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import { createRemoteJWKSet, jwtVerify } from "https://esm.sh/jose@5.9.6";

const EXPECTED_FIREBASE_PROJECT_ID = "wesal-ff549";
const EXPECTED_FIRESTORE_DATABASE_ID = "(default)";

function getRuntimeEnv(name: string): string {
  if (typeof Deno === "undefined") return "";
  return Deno.env.get(name)?.trim() ?? "";
}

export function validateEdgeRuntimeConfig(
  envProvider: (name: string) => string = getRuntimeEnv,
):
  | { ok: true; firebaseProjectId: string; firestoreDatabaseId: string }
  | { ok: false; error: string } {
  const firebaseProjectId = envProvider("FIREBASE_PROJECT_ID").trim();
  const firestoreDatabaseId = envProvider("FIRESTORE_DATABASE_ID").trim();
  if (!firebaseProjectId) {
    return { ok: false, error: "Server misconfiguration: missing FIREBASE_PROJECT_ID secret" };
  }
  if (firebaseProjectId !== EXPECTED_FIREBASE_PROJECT_ID) {
    return {
      ok: false,
      error: `Server misconfiguration: FIREBASE_PROJECT_ID is '${firebaseProjectId}' (expected '${EXPECTED_FIREBASE_PROJECT_ID}')`,
    };
  }
  if (!firestoreDatabaseId) {
    return { ok: false, error: "Server misconfiguration: missing FIRESTORE_DATABASE_ID secret" };
  }
  if (firestoreDatabaseId !== EXPECTED_FIRESTORE_DATABASE_ID) {
    return {
      ok: false,
      error: `Server misconfiguration: FIRESTORE_DATABASE_ID is '${firestoreDatabaseId}' (expected '${EXPECTED_FIRESTORE_DATABASE_ID}')`,
    };
  }
  return { ok: true, firebaseProjectId, firestoreDatabaseId };
}

const FIREBASE_JWKS = createRemoteJWKSet(
  new URL(
    "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com",
  ),
);

const MAX_VOICE_BYTES = 10 * 1024 * 1024;
const MAX_VOICE_DURATION_MS = 120_000;
const MAX_CHAT_MEDIA_BYTES = 30 * 1024 * 1024;
const MAX_AVATAR_BYTES = 5 * 1024 * 1024;
const SIGNED_DOWNLOAD_TTL_SECONDS = 3600; // 1 hour

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type, x-firebase-auth",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

type GateAction = "sign-upload" | "sign-download" | "delete";

interface GateRequest {
  action?: GateAction;
  storagePath?: string;
  contentType?: string;
  fileSizeBytes?: number;
  durationMs?: number;
  chatId?: string;
  messageId?: string;
}

type PathTarget =
  | { kind: "voice"; bucket: "wesal-voice"; chatId: string; messageId: string }
  | { kind: "chat_media"; bucket: "wesal-chat-media"; chatId: string; messageId: string }
  | { kind: "chat_file"; bucket: "wesal-chat-media"; chatId: string; ownerUid: string; fileName: string }
  | { kind: "status"; bucket: "wesal-statuses"; ownerUid: string; statusId: string }
  | { kind: "avatar"; bucket: "wesal-avatars"; ownerUid: string };

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
    },
  });
}

export function isValidId(id: string): boolean {
  return /^[a-zA-Z0-9_-]{1,128}$/.test(id);
}

const SAFE_STORAGE_FILENAME_REGEX = /^[a-zA-Z0-9._-]{1,128}$/;

const ALLOWED_VOICE_MIME_TYPES = new Set([
  "audio/mp4",
  "audio/m4a",
  "audio/x-m4a",
  "audio/aac",
  "audio/mpeg",
  "audio/ogg",
  "audio/webm",
  "audio/wav",
  "audio/3gpp",
]);

const ALLOWED_AVATAR_EXTENSIONS = new Set([
  "jpg",
  "jpeg",
  "png",
  "webp",
  "heic",
  "heif",
]);

const ALLOWED_AVATAR_MIME_TYPES = new Set([
  "image/jpeg",
  "image/jpg",
  "image/png",
  "image/webp",
  "image/heic",
  "image/heif",
]);

const ALLOWED_STATUS_IMAGE_EXTENSIONS = ALLOWED_AVATAR_EXTENSIONS;
const ALLOWED_STATUS_VIDEO_EXTENSIONS = new Set([
  "mp4",
  "mov",
  "m4v",
  "3gp",
  "mkv",
  "webm",
]);

const ALLOWED_CHAT_IMAGE_MIME_TYPES = new Set([
  "image/jpeg",
  "image/jpg",
  "image/png",
  "image/webp",
  "image/heic",
  "image/heif",
  "image/gif",
]);

const ALLOWED_CHAT_VIDEO_MIME_TYPES = new Set([
  "video/mp4",
  "video/x-m4v",
  "video/quicktime",
  "video/3gpp",
  "video/webm",
  "video/x-matroska",
  "video/mpeg",
]);

const BLOCKED_EXECUTABLE_OR_ACTIVE_WEB_MIMES = new Set([
  "image/svg+xml",
  "text/html",
  "application/xhtml+xml",
  "text/javascript",
  "application/javascript",
  "application/x-javascript",
  "application/x-msdownload",
  "application/x-dosexec",
  "application/vnd.microsoft.portable-executable",
  "application/x-executable",
  "application/x-sh",
  "application/vnd.android.package-archive",
]);

function normalizeMimeBase(rawContentType: string | undefined): string {
  return (rawContentType ?? "").split(";")[0].trim().toLowerCase();
}

function isSafeStorageFileName(fileName: string): boolean {
  return SAFE_STORAGE_FILENAME_REGEX.test(fileName) && !fileName.startsWith(".") && !fileName.endsWith(".");
}

export function parseStoragePath(rawPath: string): { cleanPath: string; target: PathTarget } | null {
  const clean = rawPath.trim().replace(/^\/+/, "");
  if (!clean || clean.length > 300 || clean.includes("..") || clean.includes("\\") || clean.includes("?") || clean.includes("#")) {
    return null;
  }
  const parts = clean.split("/");
  if (parts.some((p) => !p || p === "." || p === "..")) {
    return null;
  }

  // voice_messages/{chatId}/{messageId}.m4a
  if (parts.length === 3 && parts[0] === "voice_messages" && isValidId(parts[1]) && parts[2].endsWith(".m4a")) {
    const messageId = parts[2].slice(0, -4);
    if (!isValidId(messageId)) return null;
    return {
      cleanPath: clean,
      target: { kind: "voice", bucket: "wesal-voice", chatId: parts[1], messageId },
    };
  }

  // chat_media/{chatId}/{messageId}/{fileName}
  if (
    parts.length === 4 &&
    parts[0] === "chat_media" &&
    isValidId(parts[1]) &&
    isValidId(parts[2]) &&
    isSafeStorageFileName(parts[3])
  ) {
    return {
      cleanPath: clean,
      target: { kind: "chat_media", bucket: "wesal-chat-media", chatId: parts[1], messageId: parts[2] },
    };
  }

  // chats/{chatId}/{ownerUid}/{fileName}
  if (
    parts.length === 4 &&
    parts[0] === "chats" &&
    isValidId(parts[1]) &&
    isValidId(parts[2]) &&
    isSafeStorageFileName(parts[3])
  ) {
    return {
      cleanPath: clean,
      target: {
        kind: "chat_file",
        bucket: "wesal-chat-media",
        chatId: parts[1],
        ownerUid: parts[2],
        fileName: parts[3],
      },
    };
  }

  // statuses/{ownerUid}/items/{statusId}.{ext}
  if (parts.length === 4 && parts[0] === "statuses" && isValidId(parts[1]) && parts[2] === "items") {
    const dotIdx = parts[3].lastIndexOf(".");
    if (dotIdx <= 0) return null;
    const statusId = parts[3].slice(0, dotIdx);
    const ext = parts[3].slice(dotIdx + 1).toLowerCase();
    if (
      !isValidId(statusId) ||
      (!ALLOWED_STATUS_IMAGE_EXTENSIONS.has(ext) && !ALLOWED_STATUS_VIDEO_EXTENSIONS.has(ext))
    ) {
      return null;
    }
    return {
      cleanPath: clean,
      target: { kind: "status", bucket: "wesal-statuses", ownerUid: parts[1], statusId },
    };
  }

  // avatars/{ownerUid}/{fileName}
  if (parts.length === 3 && parts[0] === "avatars" && isValidId(parts[1]) && isSafeStorageFileName(parts[2])) {
    const dotIdx = parts[2].lastIndexOf(".");
    if (dotIdx <= 0) return null;
    const ext = parts[2].slice(dotIdx + 1).toLowerCase();
    if (!ALLOWED_AVATAR_EXTENSIONS.has(ext)) {
      return null;
    }
    return {
      cleanPath: clean,
      target: { kind: "avatar", bucket: "wesal-avatars", ownerUid: parts[1] },
    };
  }

  return null;
}

async function verifyFirebaseToken(
  req: Request,
  firebaseProjectId: string,
): Promise<{ uid: string; token: string } | null> {
  const xFirebase = req.headers.get("x-firebase-auth")?.trim();
  const authHeader = req.headers.get("authorization")?.trim();
  const raw = xFirebase || authHeader || "";
  const token = raw.toLowerCase().startsWith("bearer ") ? raw.slice(7).trim() : raw;
  if (!token) return null;

  try {
    const { payload } = await jwtVerify(token, FIREBASE_JWKS, {
      issuer: `https://securetoken.google.com/${firebaseProjectId}`,
      audience: firebaseProjectId,
      algorithms: ["RS256"],
    });
    const uid = typeof payload.sub === "string" ? payload.sub : "";
    if (!isValidId(uid)) return null;
    return { uid, token };
  } catch (_err) {
    return null;
  }
}

export interface FirestoreDocument {
  fields?: Record<string, FirestoreValue>;
}

export interface FirestoreValue {
  stringValue?: string;
  booleanValue?: boolean;
  integerValue?: string;
  doubleValue?: number;
  timestampValue?: string;
  arrayValue?: { values?: FirestoreValue[] };
  mapValue?: { fields?: Record<string, FirestoreValue> };
}

function getStringArray(fields: Record<string, FirestoreValue> | undefined, key: string): string[] {
  const values = fields?.[key]?.arrayValue?.values ?? [];
  return values.map((v) => v.stringValue ?? "").filter((v) => v.length > 0);
}

function getString(fields: Record<string, FirestoreValue> | undefined, key: string): string {
  return fields?.[key]?.stringValue ?? "";
}

function getBoolean(fields: Record<string, FirestoreValue> | undefined, key: string, defaultVal = false): boolean {
  const v = fields?.[key]?.booleanValue;
  return typeof v === "boolean" ? v : defaultVal;
}

export function getTimestampMillis(fields: Record<string, FirestoreValue> | undefined, key: string): number | null {
  const val = fields?.[key];
  if (!val) return null;
  if (typeof val.timestampValue === "string" && val.timestampValue.length > 0) {
    const parsed = Date.parse(val.timestampValue);
    return Number.isFinite(parsed) ? parsed : null;
  }
  if (val.integerValue !== undefined) {
    const num = Number(val.integerValue);
    return Number.isFinite(num) ? num : null;
  }
  return null;
}

export interface AuthorizeDeps {
  fetchDoc?: (
    docPath: string,
    firebaseIdToken: string,
  ) => Promise<{ status: number; doc: FirestoreDocument | null }>;
  nowMs?: () => number;
}

async function fetchFirestoreDocument(
  docPath: string,
  firebaseIdToken: string,
  firebaseProjectId: string,
  firestoreDatabaseId: string,
): Promise<{ status: number; doc: FirestoreDocument | null }> {
  const url =
    `https://firestore.googleapis.com/v1/projects/${firebaseProjectId}` +
    `/databases/${firestoreDatabaseId}/documents/${docPath}`;
  const resp = await fetch(url, {
    headers: {
      Authorization: `Bearer ${firebaseIdToken}`,
    },
  });
  if (!resp.ok) {
    return { status: resp.status, doc: null };
  }
  const doc = (await resp.json()) as FirestoreDocument;
  return { status: 200, doc };
}

export async function authorizeRequest(
  action: GateAction,
  target: PathTarget,
  cleanPath: string,
  uid: string,
  firebaseToken: string,
  reqBody: GateRequest,
  deps: AuthorizeDeps = {},
): Promise<{ ok: true } | { ok: false; status: number; message: string }> {
  const fetchDoc =
    deps.fetchDoc ??
    ((docPath: string, token: string) => {
      const cfg = validateEdgeRuntimeConfig();
      if (!cfg.ok) {
        throw new Error(cfg.error);
      }
      return fetchFirestoreDocument(
        docPath,
        token,
        cfg.firebaseProjectId,
        cfg.firestoreDatabaseId,
      );
    });
  const nowMs = deps.nowMs ?? (() => Date.now());
  const sizeBytes = Number(reqBody.fileSizeBytes ?? 0);
  const contentType = normalizeMimeBase(reqBody.contentType);

  if (target.kind === "voice" || target.kind === "chat_media" || target.kind === "chat_file") {
    const chatRes = await fetchDoc(`chats/${target.chatId}`, firebaseToken);
    const fields = chatRes.doc?.fields;
    const chatType = getString(fields, "type");
    const isPublicChannel = chatType === "CHANNEL" && getBoolean(fields, "publicChannel", false);
    const participantIds = getStringArray(fields, "participantIds");
    const hasOriginAccess =
      chatRes.status === 200 &&
      !!fields &&
      (participantIds.includes(uid) || (action === "sign-download" && isPublicChannel));

    if (!hasOriginAccess) {
      // Allow zero-trust forwarded media downloads when the caller presents a destination
      // chatId + messageId they can read in Firestore whose message literally points to cleanPath.
      const fwdChatId = (reqBody.chatId ?? "").trim();
      const fwdMessageId = (reqBody.messageId ?? "").trim();
      if (
        action === "sign-download" &&
        isValidId(fwdChatId) &&
        isValidId(fwdMessageId) &&
        fwdChatId !== target.chatId
      ) {
        const destChatRes = await fetchDoc(`chats/${fwdChatId}`, firebaseToken);
        const destFields = destChatRes.doc?.fields;
        const destType = getString(destFields, "type");
        const destPublic = destType === "CHANNEL" && getBoolean(destFields, "publicChannel", false);
        const destParticipants = getStringArray(destFields, "participantIds");
        const canReadDestChat =
          destChatRes.status === 200 &&
          !!destFields &&
          (destParticipants.includes(uid) || destPublic);
        if (canReadDestChat) {
          const destMsgRes = await fetchDoc(
            `chats/${fwdChatId}/messages/${fwdMessageId}`,
            firebaseToken,
          );
          const msgFields = destMsgRes.doc?.fields;
          const isDeleted = getBoolean(msgFields, "deleted", false);
          const fwdExpiresAtMs = getTimestampMillis(msgFields, "expiresAt");
          const isExpired = fwdExpiresAtMs !== null && fwdExpiresAtMs <= nowMs();
          const msgStoragePath = getString(msgFields, "storagePath");
          const msgThumbStoragePath = getString(msgFields, "thumbnailStoragePath");
          if (
            destMsgRes.status === 200 &&
            !!msgFields &&
            !isDeleted &&
            !isExpired &&
            (msgStoragePath === cleanPath || msgThumbStoragePath === cleanPath)
          ) {
            return { ok: true };
          }
        }
      }
      return { ok: false, status: 403, message: "Caller is not a conversation participant" };
    }

    if (!fields) {
      return { ok: false, status: 403, message: "Not authorized to access this conversation" };
    }

    function resolveChatFileCandidateIds(fileName: string, bodyMessageId: string): string[] {
      if (bodyMessageId) {
        return isValidId(bodyMessageId) && fileName.startsWith(`${bodyMessageId}_`)
          ? [bodyMessageId]
          : [];
      }
      const parts = fileName.split("_");
      if (parts.length < 2) return [];
      const maxParts = Math.min(parts.length - 1, 4);
      const lengths: number[] = [];
      if (fileName.startsWith("out_") || fileName.startsWith("msg_")) {
        for (let k = 2; k <= maxParts; k++) lengths.push(k);
        lengths.push(1);
      } else {
        for (let k = 1; k <= maxParts; k++) lengths.push(k);
      }
      const seen = new Set<string>();
      const out: string[] = [];
      for (const k of lengths) {
        const candidate = parts.slice(0, k).join("_");
        if (isValidId(candidate) && !seen.has(candidate)) {
          seen.add(candidate);
          out.push(candidate);
        }
      }
      return out;
    }

    if (action === "sign-upload") {
      const adminIds = getStringArray(fields, "adminIds");
      if (chatType === "CHANNEL" && !adminIds.includes(uid)) {
        return { ok: false, status: 403, message: "Only channel admins can post media" };
      }
      if (chatType === "GROUP") {
        const permFields = fields.memberPermissions?.mapValue?.fields;
        const canMembersSend = getBoolean(permFields, "sendMessages", true);
        if (!canMembersSend && !adminIds.includes(uid)) {
          return { ok: false, status: 403, message: "Only admins can send media in this group" };
        }
      }

      if (target.kind === "chat_file" && target.ownerUid !== uid) {
        return { ok: false, status: 403, message: "Cannot upload into another user's folder" };
      }

      const bodyChatId = (reqBody.chatId ?? "").trim();
      if (bodyChatId && bodyChatId !== target.chatId) {
        return { ok: false, status: 403, message: "chatId does not match target storagePath" };
      }
      const bodyMessageId = (reqBody.messageId ?? "").trim();
      if (
        bodyMessageId &&
        (target.kind === "voice" || target.kind === "chat_media") &&
        bodyMessageId !== target.messageId
      ) {
        return { ok: false, status: 403, message: "messageId does not match target storagePath" };
      }
      if (
        bodyMessageId &&
        target.kind === "chat_file" &&
        (!isValidId(bodyMessageId) || !target.fileName.startsWith(`${bodyMessageId}_`))
      ) {
        return { ok: false, status: 403, message: "messageId does not match chat_file storagePath prefix" };
      }

      const candidateMessageIds =
        target.kind === "voice" || target.kind === "chat_media"
          ? (isValidId(target.messageId) ? [target.messageId] : [])
          : resolveChatFileCandidateIds(target.fileName, bodyMessageId);

      if (candidateMessageIds.length === 0) {
        return { ok: false, status: 403, message: "messageId is required for media upload" };
      }

      // Verify the caller owns either the committed message (senderId === uid)
      // or an uncommitted pending/retry outbox item targeting this exact chat & messageId
      // before minting an upsert-enabled signed upload URL.
      let authorizedUpload = false;
      let explicitDenyMessage: string | null = null;
      for (const targetMessageId of candidateMessageIds) {
        const msgRes = await fetchDoc(
          `chats/${target.chatId}/messages/${targetMessageId}`,
          firebaseToken,
        );
        if (msgRes.status === 200 && msgRes.doc?.fields) {
          const msgFields = msgRes.doc.fields;
          const msgSenderId = getString(msgFields, "senderId");
          const msgChatId = getString(msgFields, "chatId");
          const msgIdField = getString(msgFields, "messageId");
          const isDeleted = getBoolean(msgFields, "deleted", false);
          if (
            msgSenderId !== uid ||
            isDeleted ||
            (msgChatId && msgChatId !== target.chatId) ||
            (msgIdField && msgIdField !== targetMessageId)
          ) {
            explicitDenyMessage = "Cannot overwrite or upload media for another sender's message";
            break;
          }
          authorizedUpload = true;
          break;
        }
        if (msgRes.status === 404) {
          const outboxRes = await fetchDoc(
            `users/${uid}/outboxMessages/${targetMessageId}`,
            firebaseToken,
          );
          if (outboxRes.status === 200 && outboxRes.doc?.fields) {
            const outboxFields = outboxRes.doc.fields;
            const outboxChatId = getString(outboxFields, "chatId");
            const outboxStatus = getString(outboxFields, "status");
            const outboxType = getString(outboxFields, "type");
            if (outboxChatId !== target.chatId || outboxStatus === "CANCELLED") {
              explicitDenyMessage = "Outbox item does not authorize upload for this chat";
              break;
            }
            if (target.kind === "voice" && outboxType && outboxType !== "AUDIO") {
              explicitDenyMessage = "Outbox item type does not permit voice upload";
              break;
            }
            if (
              target.kind === "chat_media" &&
              outboxType &&
              outboxType !== "IMAGE" &&
              outboxType !== "VIDEO"
            ) {
              explicitDenyMessage = "Outbox item type does not permit chat media upload";
              break;
            }
            if (target.kind === "chat_file" && outboxType && outboxType !== "FILE") {
              explicitDenyMessage = "Outbox item type does not permit document upload";
              break;
            }
            authorizedUpload = true;
            break;
          }
        } else {
          explicitDenyMessage = "Unable to verify target message ownership";
          break;
        }
      }
      if (explicitDenyMessage) {
        return { ok: false, status: 403, message: explicitDenyMessage };
      }
      if (!authorizedUpload) {
        return { ok: false, status: 403, message: "Pending outbox upload not found for caller" };
      }

      if (target.kind === "voice") {
        if (!Number.isFinite(sizeBytes) || sizeBytes <= 0 || sizeBytes > MAX_VOICE_BYTES) {
          return { ok: false, status: 400, message: "Voice note exceeds 10 MB limit" };
        }
        if (!ALLOWED_VOICE_MIME_TYPES.has(contentType)) {
          return { ok: false, status: 400, message: "Invalid audio MIME type" };
        }
        if (reqBody.durationMs !== undefined && Number(reqBody.durationMs) > MAX_VOICE_DURATION_MS) {
          return { ok: false, status: 400, message: "Voice note exceeds 2-minute limit" };
        }
      } else {
        if (!Number.isFinite(sizeBytes) || sizeBytes <= 0 || sizeBytes > MAX_CHAT_MEDIA_BYTES) {
          return { ok: false, status: 400, message: "Media exceeds 30 MB limit" };
        }
        if (!contentType) {
          return { ok: false, status: 400, message: "Missing contentType for upload" };
        }
        if (BLOCKED_EXECUTABLE_OR_ACTIVE_WEB_MIMES.has(contentType)) {
          return { ok: false, status: 415, message: "Blocked unsafe MIME type" };
        }
        if (
          target.kind === "chat_media" &&
          !ALLOWED_CHAT_IMAGE_MIME_TYPES.has(contentType) &&
          !ALLOWED_CHAT_VIDEO_MIME_TYPES.has(contentType)
        ) {
          return { ok: false, status: 415, message: "Unsupported chat media MIME type" };
        }
      }
      return { ok: true };
    }

    if (action === "delete") {
      if (target.kind === "chat_file") {
        return target.ownerUid === uid
          ? { ok: true }
          : { ok: false, status: 403, message: "Only the uploader can delete this file" };
      }
      const msgRes = await fetchDoc(
        `chats/${target.chatId}/messages/${target.messageId}`,
        firebaseToken,
      );
      if (msgRes.status === 404) {
        // Pre-commit outbox upload cancelled before message creation; verify outbox item belongs to caller
        const outboxRes = await fetchDoc(
          `users/${uid}/outboxMessages/${target.messageId}`,
          firebaseToken,
        );
        if (outboxRes.status === 200) {
          return { ok: true };
        }
        return { ok: false, status: 403, message: "Only the sender can delete uncommitted media" };
      }
      const senderId = getString(msgRes.doc?.fields, "senderId");
      if (senderId !== uid) {
        return { ok: false, status: 403, message: "Only the message sender can delete this media" };
      }
      return { ok: true };
    }

    // action === "sign-download" for origin chat media:
    // Enforce committed message state (!deleted, !expired, matching storagePath) or sender pre-commit outbox.
    const bodyChatId = (reqBody.chatId ?? "").trim();
    if (bodyChatId && bodyChatId !== target.chatId) {
      return { ok: false, status: 403, message: "chatId does not match target storagePath" };
    }
    const bodyMessageId = (reqBody.messageId ?? "").trim();
    if (
      bodyMessageId &&
      (target.kind === "voice" || target.kind === "chat_media") &&
      bodyMessageId !== target.messageId
    ) {
      return { ok: false, status: 403, message: "messageId does not match target storagePath" };
    }
    if (
      bodyMessageId &&
      target.kind === "chat_file" &&
      (!isValidId(bodyMessageId) || !target.fileName.startsWith(`${bodyMessageId}_`))
    ) {
      return { ok: false, status: 403, message: "messageId does not match chat_file storagePath prefix" };
    }

    const candidateMessageIds =
      target.kind === "voice" || target.kind === "chat_media"
        ? (isValidId(target.messageId) ? [target.messageId] : [])
        : resolveChatFileCandidateIds(target.fileName, bodyMessageId);

    if (candidateMessageIds.length === 0) {
      return { ok: false, status: 403, message: "messageId is required for media download" };
    }

    for (const targetMessageId of candidateMessageIds) {
      const msgRes = await fetchDoc(
        `chats/${target.chatId}/messages/${targetMessageId}`,
        firebaseToken,
      );
      if (msgRes.status === 200 && msgRes.doc?.fields) {
        const msgFields = msgRes.doc.fields;
        if (getBoolean(msgFields, "deleted", false)) {
          return { ok: false, status: 403, message: "Media is no longer available (message deleted)" };
        }
        const expiresAtMs = getTimestampMillis(msgFields, "expiresAt");
        if (expiresAtMs !== null && expiresAtMs <= nowMs()) {
          return { ok: false, status: 403, message: "Media has expired" };
        }
        const msgStoragePath = getString(msgFields, "storagePath");
        const msgThumbStoragePath = getString(msgFields, "thumbnailStoragePath");
        if (
          (msgStoragePath || msgThumbStoragePath) &&
          msgStoragePath !== cleanPath &&
          msgThumbStoragePath !== cleanPath
        ) {
          return { ok: false, status: 403, message: "Storage path does not match target message" };
        }
        return { ok: true };
      }

      if (msgRes.status === 404) {
        const outboxRes = await fetchDoc(
          `users/${uid}/outboxMessages/${targetMessageId}`,
          firebaseToken,
        );
        if (outboxRes.status === 200 && outboxRes.doc?.fields) {
          const outboxFields = outboxRes.doc.fields;
          const outboxChatId = getString(outboxFields, "chatId");
          const outboxStatus = getString(outboxFields, "status");
          if (outboxChatId === target.chatId && outboxStatus !== "CANCELLED") {
            return { ok: true };
          }
        }
      } else {
        return { ok: false, status: 403, message: "Unable to verify target message access" };
      }
    }

    return { ok: false, status: 403, message: "Target message not found or deleted" };
  }

  if (target.kind === "status") {
    if (action === "sign-upload" || action === "delete") {
      if (target.ownerUid !== uid) {
        return { ok: false, status: 403, message: "Cannot modify another user's status media" };
      }
      if (action === "sign-upload") {
        if (!Number.isFinite(sizeBytes) || sizeBytes <= 0 || sizeBytes > MAX_CHAT_MEDIA_BYTES) {
          return { ok: false, status: 400, message: "Status media exceeds 30 MB limit" };
        }
        const statusExt = cleanPath.slice(cleanPath.lastIndexOf(".") + 1).toLowerCase();
        const expectsImage = ALLOWED_STATUS_IMAGE_EXTENSIONS.has(statusExt);
        const expectsVideo = ALLOWED_STATUS_VIDEO_EXTENSIONS.has(statusExt);
        const isAllowedImageMime = ALLOWED_AVATAR_MIME_TYPES.has(contentType);
        const isAllowedVideoMime = ALLOWED_CHAT_VIDEO_MIME_TYPES.has(contentType);
        if (
          !contentType ||
          BLOCKED_EXECUTABLE_OR_ACTIVE_WEB_MIMES.has(contentType) ||
          (expectsImage && !isAllowedImageMime) ||
          (expectsVideo && !isAllowedVideoMime) ||
          (!expectsImage && !expectsVideo)
        ) {
          return { ok: false, status: 415, message: "Unsupported or mismatched status media MIME type" };
        }
      }
      return { ok: true };
    }

    // sign-download for status: owner OR authorized non-expired viewer verified via Firestore rules
    if (target.ownerUid === uid) {
      return { ok: true };
    }
    const statusRes = await fetchDoc(`statuses/${target.statusId}`, firebaseToken);
    if (statusRes.status !== 200 || !statusRes.doc?.fields) {
      return { ok: false, status: 403, message: "Not authorized to view this status" };
    }
    const sFields = statusRes.doc.fields;
    const authorId = getString(sFields, "authorId");
    if (authorId === uid) {
      return { ok: true };
    }
    const isActive = getBoolean(sFields, "active", false);
    const isArchived = getBoolean(sFields, "archived", false);
    const expiresAtMs = getTimestampMillis(sFields, "expiresAt");
    const currentServerMs = nowMs();
    const privacyMode = getString(sFields, "privacyMode");
    const audienceUids = getStringArray(sFields, "audienceUids");
    const allowedViewerIds = getStringArray(sFields, "allowedViewerIds");
    const excluded = getStringArray(sFields, "excludedViewerIds");
    const allowedByMode =
      privacyMode === "EVERYONE" ||
      audienceUids.includes(uid) ||
      (audienceUids.length === 0 && privacyMode === "EXCLUDE") ||
      (privacyMode === "CUSTOM" && allowedViewerIds.includes(uid));
    if (
      !isActive ||
      isArchived ||
      expiresAtMs === null ||
      expiresAtMs <= currentServerMs ||
      excluded.includes(uid) ||
      !allowedByMode
    ) {
      return { ok: false, status: 403, message: "Status is unavailable or expired" };
    }
    return { ok: true };
  }

  // Avatar
  if (action === "sign-upload" || action === "delete") {
    if (target.ownerUid !== uid) {
      return { ok: false, status: 403, message: "Cannot modify another user's avatar" };
    }
    if (action === "sign-upload") {
      if (!Number.isFinite(sizeBytes) || sizeBytes <= 0 || sizeBytes > MAX_AVATAR_BYTES) {
        return { ok: false, status: 400, message: "Avatar exceeds 5 MB limit" };
      }
      if (!ALLOWED_AVATAR_MIME_TYPES.has(contentType)) {
        return { ok: false, status: 415, message: "Avatar must be a safe static image" };
      }
    }
    return { ok: true };
  }

  // sign-download for avatar: owner always allowed; other users must respect directory/{ownerUid}.showPhoto
  if (target.ownerUid === uid) {
    return { ok: true };
  }
  const dirRes = await fetchDoc(`directory/${target.ownerUid}`, firebaseToken);
  if (dirRes.status !== 200 || !dirRes.doc?.fields) {
    return { ok: false, status: 403, message: "Unable to verify avatar visibility" };
  }
  const showPhoto = getBoolean(dirRes.doc.fields, "showPhoto", true);
  if (!showPhoto) {
    return { ok: false, status: 403, message: "Profile photo is hidden by user privacy settings" };
  }
  return { ok: true };
}

if (typeof Deno !== "undefined" && typeof Deno.serve === "function") {
  Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: CORS_HEADERS });
  }
  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) {
    return jsonResponse({ error: "Server Supabase configuration missing" }, 500);
  }
  const configResult = validateEdgeRuntimeConfig();
  if (!configResult.ok) {
    return jsonResponse({ error: configResult.error }, 500);
  }

  const verified = await verifyFirebaseToken(req, configResult.firebaseProjectId);
  if (!verified) {
    return jsonResponse({ error: "Invalid or expired Firebase ID token" }, 401);
  }

  let body: GateRequest;
  try {
    body = (await req.json()) as GateRequest;
  } catch (_err) {
    return jsonResponse({ error: "Invalid JSON body" }, 400);
  }

  const action = body.action;
  if (action !== "sign-upload" && action !== "sign-download" && action !== "delete") {
    return jsonResponse({ error: "Unsupported action" }, 400);
  }

  const parsed = parseStoragePath(body.storagePath ?? "");
  if (!parsed) {
    return jsonResponse({ error: "Invalid storagePath format" }, 400);
  }

  const authz = await authorizeRequest(
    action,
    parsed.target,
    parsed.cleanPath,
    verified.uid,
    verified.token,
    body,
  );
  if (!authz.ok) {
    return jsonResponse({ error: authz.message }, authz.status);
  }

  const supabaseAdmin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const bucket = parsed.target.bucket;

  const privateAvatarsMode =
    (Deno.env.get("MEDIA_GATE_PRIVATE_AVATARS") ?? "").trim().toLowerCase() === "true";

  if (action === "sign-upload") {
    const { data, error } = await supabaseAdmin.storage
      .from(bucket)
      .createSignedUploadUrl(parsed.cleanPath, { upsert: true });

    if (error || !data?.signedUrl) {
      const msg = error?.message ?? "Failed to mint signed upload URL";
      const status = msg.toLowerCase().includes("bucket") && msg.toLowerCase().includes("not found") ? 400 : 500;
      return jsonResponse({ error: msg }, status);
    }

    let publicUrl: string | null = null;
    if (bucket === "wesal-avatars" && !privateAvatarsMode) {
      publicUrl = supabaseAdmin.storage
        .from(bucket)
        .getPublicUrl(parsed.cleanPath).data.publicUrl;
    }

    return jsonResponse({
      signedUrl: data.signedUrl,
      token: data.token,
      path: data.path ?? parsed.cleanPath,
      bucket,
      publicUrl,
    });
  }

  if (action === "sign-download") {
    if (bucket === "wesal-avatars" && !privateAvatarsMode) {
      const publicUrl = supabaseAdmin.storage
        .from(bucket)
        .getPublicUrl(parsed.cleanPath).data.publicUrl;
      return jsonResponse({
        signedUrl: publicUrl,
        path: parsed.cleanPath,
        bucket,
        expiresInSeconds: 0,
      });
    }

    const { data, error } = await supabaseAdmin.storage
      .from(bucket)
      .createSignedUrl(parsed.cleanPath, SIGNED_DOWNLOAD_TTL_SECONDS);

    if (error || !data?.signedUrl) {
      const status = error?.message?.toLowerCase().includes("not found") ? 404 : 500;
      return jsonResponse(
        { error: error?.message ?? "Failed to mint signed download URL" },
        status,
      );
    }

    return jsonResponse({
      signedUrl: data.signedUrl,
      path: parsed.cleanPath,
      bucket,
      expiresInSeconds: SIGNED_DOWNLOAD_TTL_SECONDS,
    });
  }

  // delete
  const { error } = await supabaseAdmin.storage
    .from(bucket)
    .remove([parsed.cleanPath]);
  if (error) {
    return jsonResponse({ error: error.message }, 500);
  }
  return jsonResponse({ deleted: true, path: parsed.cleanPath, bucket });
  });
}
