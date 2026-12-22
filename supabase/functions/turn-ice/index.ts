// Supabase Edge Function: turn-ice
// Verifies Firebase Auth ID tokens (RS256 via Google JWKS) and confirms the caller
// is an active participant in the requested 1-to-1 Wesal voice call in Cloud Firestore
// before returning STUN/TURN ICE server configuration from server-side Secrets.
//
// Metered TURN credentials MUST be stored strictly in Supabase Edge Function Secrets
// (either METERED_TURN_USERNAME + METERED_TURN_CREDENTIAL, or METERED_API_KEY +
// METERED_APP_DOMAIN for dynamic short-lived credentials) and are never hardcoded.

import { createRemoteJWKSet, jwtVerify } from "https://esm.sh/jose@5.9.6";

const EXPECTED_FIREBASE_PROJECT_ID = "wesal-ff549";
const EXPECTED_FIRESTORE_DATABASE_ID = "(default)";

const DEFAULT_STUN_ENDPOINTS = [
  "stun:stun.relay.metered.ca:80",
  "stun:stun.l.google.com:19302",
];

const DEFAULT_TURN_ENDPOINTS = [
  "turn:global.relay.metered.ca:80",
  "turn:global.relay.metered.ca:80?transport=tcp",
  "turn:global.relay.metered.ca:443",
  "turns:global.relay.metered.ca:443?transport=tcp",
];

const DEFAULT_ICE_TTL_SECONDS = 3600;
const UPSTREAM_FETCH_TIMEOUT_MS = 5000;

const FIREBASE_JWKS = createRemoteJWKSet(
  new URL(
    "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com",
  ),
);

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type, x-firebase-auth, x-idempotency-key",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function getRuntimeEnv(name: string): string {
  if (typeof Deno === "undefined") return "";
  return Deno.env.get(name)?.trim() ?? "";
}

export function validateEdgeRuntimeConfig(
  envProvider: (name: string) => string = getRuntimeEnv,
):
  | { ok: true; projectId: string; databaseId: string }
  | { ok: false; error: string } {
  const projectId = envProvider("FIREBASE_PROJECT_ID").trim();
  const databaseId = envProvider("FIRESTORE_DATABASE_ID").trim();
  if (!projectId) {
    return { ok: false, error: "Server misconfiguration: missing FIREBASE_PROJECT_ID secret" };
  }
  if (projectId !== EXPECTED_FIREBASE_PROJECT_ID) {
    return {
      ok: false,
      error: `Server misconfiguration: FIREBASE_PROJECT_ID is '${projectId}' (expected '${EXPECTED_FIREBASE_PROJECT_ID}')`,
    };
  }
  if (!databaseId) {
    return { ok: false, error: "Server misconfiguration: missing FIRESTORE_DATABASE_ID secret" };
  }
  if (databaseId !== EXPECTED_FIRESTORE_DATABASE_ID) {
    return {
      ok: false,
      error: `Server misconfiguration: FIRESTORE_DATABASE_ID is '${databaseId}' (expected '${EXPECTED_FIRESTORE_DATABASE_ID}')`,
    };
  }
  return { ok: true, projectId, databaseId };
}

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store, no-cache, must-revalidate",
      "Pragma": "no-cache",
      "X-Content-Type-Options": "nosniff",
    },
  });
}

export function isValidId(id: string): boolean {
  return /^[a-zA-Z0-9_-]{1,128}$/.test(id);
}

function isPlaceholderSecret(value: string): boolean {
  const normalized = value.trim().toUpperCase();
  if (!normalized) return true;
  return (
    normalized.includes("REPLACE_ME") ||
    normalized.includes("YOUR_") ||
    normalized.includes("PLACEHOLDER") ||
    normalized.endsWith("_DEFAULT_VALUE")
  );
}

export interface IceServerEntry {
  urls: string[];
  username?: string;
  credential?: string;
}

export interface FirestoreValue {
  stringValue?: string;
  booleanValue?: boolean;
  arrayValue?: { values?: FirestoreValue[] };
}

export interface FirestoreDocument {
  fields?: Record<string, FirestoreValue>;
}

function getString(
  fields: Record<string, FirestoreValue> | undefined,
  key: string,
): string {
  return fields?.[key]?.stringValue ?? "";
}

function getBoolean(
  fields: Record<string, FirestoreValue> | undefined,
  key: string,
  defaultValue = false,
): boolean {
  const v = fields?.[key]?.booleanValue;
  return typeof v === "boolean" ? v : defaultValue;
}

function getStringArray(
  fields: Record<string, FirestoreValue> | undefined,
  key: string,
): string[] {
  const values = fields?.[key]?.arrayValue?.values ?? [];
  return values.map((v) => v.stringValue ?? "").filter((v) => v.length > 0);
}

export interface TurnIceDeps {
  fetchDoc?: (
    docPath: string,
    firebaseIdToken: string,
  ) => Promise<{ status: number; doc: FirestoreDocument | null }>;
  getSecret?: (name: string) => string;
  fetchDynamicMetered?: (
    domain: string,
    apiKey: string,
  ) => Promise<IceServerEntry[] | null>;
}

async function verifyFirebaseToken(
  req: Request,
  projectId: string,
): Promise<{ uid: string; token: string } | null> {
  const xFirebase = req.headers.get("x-firebase-auth")?.trim();
  const authHeader = req.headers.get("authorization")?.trim();
  const raw = xFirebase || authHeader || "";
  const token = raw.toLowerCase().startsWith("bearer ")
    ? raw.slice(7).trim()
    : raw;
  if (!token) return null;

  try {
    const { payload } = await jwtVerify(token, FIREBASE_JWKS, {
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
      algorithms: ["RS256"],
    });
    const uid = typeof payload.sub === "string" ? payload.sub : "";
    if (!isValidId(uid)) return null;
    return { uid, token };
  } catch (_err) {
    return null;
  }
}

async function fetchFirestoreDocument(
  docPath: string,
  firebaseIdToken: string,
  projectId: string,
  databaseId: string,
): Promise<{ status: number; doc: FirestoreDocument | null }> {
  const url =
    `https://firestore.googleapis.com/v1/projects/${projectId}` +
    `/databases/${databaseId}/documents/${docPath}`;
  const resp = await fetch(url, {
    headers: {
      Authorization: `Bearer ${firebaseIdToken}`,
    },
    signal: AbortSignal.timeout(UPSTREAM_FETCH_TIMEOUT_MS),
  });
  if (!resp.ok) {
    return { status: resp.status, doc: null };
  }
  const doc = (await resp.json()) as FirestoreDocument;
  return { status: 200, doc };
}

async function fetchMeteredDynamicIceServers(
  domain: string,
  apiKey: string,
): Promise<IceServerEntry[] | null> {
  const cleanDomain = domain.trim().replace(/^https?:\/\//i, "").replace(/\/+$/, "");
  if (!/^[a-zA-Z0-9.-]+$/.test(cleanDomain)) {
    return null;
  }
  const endpoint =
    `https://${cleanDomain}/api/v1/turn/credentials?apiKey=${encodeURIComponent(apiKey)}`;
  try {
    const resp = await fetch(endpoint, {
      method: "GET",
      signal: AbortSignal.timeout(UPSTREAM_FETCH_TIMEOUT_MS),
    });
    if (!resp.ok) return null;
    const raw = await resp.json();
    if (!Array.isArray(raw)) return null;

    const parsed: IceServerEntry[] = [];
    for (const item of raw) {
      if (!item || typeof item !== "object") continue;
      const rawUrls = (item as Record<string, unknown>).urls;
      const urls = Array.isArray(rawUrls)
        ? rawUrls.filter((u): u is string => typeof u === "string" && u.trim().length > 0)
        : typeof rawUrls === "string" && rawUrls.trim().length > 0
        ? [rawUrls.trim()]
        : [];
      const safeUrls = urls.filter((u) =>
        /^(stuns?|turns?):/i.test(u.trim()),
      );
      if (safeUrls.length === 0) continue;

      const entry: IceServerEntry = { urls: safeUrls };
      const username = (item as Record<string, unknown>).username;
      const credential = (item as Record<string, unknown>).credential;
      if (typeof username === "string" && username.trim().length > 0) {
        entry.username = username.trim();
      }
      if (typeof credential === "string" && credential.trim().length > 0) {
        entry.credential = credential.trim();
      }
      parsed.push(entry);
    }
    return parsed.length > 0 ? parsed : null;
  } catch (_err) {
    return null;
  }
}

const ALLOWED_TURN_CALL_STATUSES = new Set([
  "INITIATING",
  "RINGING",
  "ACCEPTED",
  "CONNECTING",
  "ACTIVE",
]);

export async function authorizeCallParticipant(
  callId: string,
  uid: string,
  firebaseToken: string,
  deps: TurnIceDeps = {},
): Promise<{ ok: true } | { ok: false; status: number; message: string }> {
  if (!isValidId(callId)) {
    return { ok: false, status: 400, message: "Invalid callId" };
  }
  const fetchDoc =
    deps.fetchDoc ??
    ((docPath: string, token: string) => {
      const cfg = validateEdgeRuntimeConfig();
      if (!cfg.ok) {
        throw new Error(cfg.error);
      }
      return fetchFirestoreDocument(docPath, token, cfg.projectId, cfg.databaseId);
    });
  const callRes = await fetchDoc(`calls/${callId}`, firebaseToken);
  if (callRes.status !== 200 || !callRes.doc?.fields) {
    return { ok: false, status: 403, message: "Not authorized for this call" };
  }
  const fields = callRes.doc.fields;
  const participants = getStringArray(fields, "participantIds");
  const callerId = getString(fields, "callerId");
  const calleeId = getString(fields, "calleeId");
  const isParticipant =
    participants.includes(uid) || callerId === uid || calleeId === uid;
  if (!isParticipant) {
    return { ok: false, status: 403, message: "User is not a participant in this call" };
  }
  const isGroupCall = getBoolean(fields, "groupCall", false);
  if (isGroupCall) {
    return { ok: false, status: 403, message: "Group calls are not supported for TURN issuance" };
  }
  const status = getString(fields, "status");
  if (!ALLOWED_TURN_CALL_STATUSES.has(status)) {
    return { ok: false, status: 403, message: "Call is no longer active" };
  }
  return { ok: true };
}

export function buildStunFallbackIceServers(
  stunUrlOverride?: string,
): IceServerEntry[] {
  const stunUrls = stunUrlOverride
    ? stunUrlOverride
        .split(/[,\s;]+/)
        .map((s) => s.trim())
        .filter((s) => /^stuns?:/i.test(s))
    : [];
  const merged = Array.from(new Set([...stunUrls, ...DEFAULT_STUN_ENDPOINTS]));
  return merged.map((url) => ({ urls: [url] }));
}

export async function resolveIceServersFromSecrets(
  deps: TurnIceDeps = {},
): Promise<{
  configured: boolean;
  iceServers: IceServerEntry[];
  ttlSeconds: number;
  error?: string;
}> {
  const getSecret = deps.getSecret ?? getRuntimeEnv;
  const stunOverride = getSecret("METERED_STUN_URL");
  const stunEntries = buildStunFallbackIceServers(stunOverride);

  // Path 1: Preferred Metered Dynamic Ephemeral Credentials API (if configured)
  const meteredApiKey = getSecret("METERED_API_KEY");
  const meteredDomain = getSecret("METERED_APP_DOMAIN");
  if (!isPlaceholderSecret(meteredApiKey) && !isPlaceholderSecret(meteredDomain)) {
    const fetchDynamic = deps.fetchDynamicMetered ?? fetchMeteredDynamicIceServers;
    const dynamicEntries = await fetchDynamic(meteredDomain, meteredApiKey);
    if (dynamicEntries && dynamicEntries.length > 0) {
      const hasTurn = dynamicEntries.some((entry) =>
        entry.urls.some((u) => /^turns?:/i.test(u)),
      );
      if (hasTurn) {
        const requestedTtl = Number.parseInt(getSecret("METERED_ICE_TTL_SECONDS"), 10);
        const ttlSeconds = Number.isFinite(requestedTtl) && requestedTtl >= 60 && requestedTtl <= 86400
          ? requestedTtl
          : DEFAULT_ICE_TTL_SECONDS;
        return {
          configured: true,
          iceServers: [...stunEntries, ...dynamicEntries],
          ttlSeconds,
        };
      }
    }
  }

  // Path 2: Static/Rotated Metered TURN username + credential stored in Edge Function Secrets
  const username = getSecret("METERED_TURN_USERNAME");
  const credential = getSecret("METERED_TURN_CREDENTIAL");
  if (isPlaceholderSecret(username) || isPlaceholderSecret(credential)) {
    return {
      configured: false,
      iceServers: stunEntries,
      ttlSeconds: 0,
      error: "TURN relay secrets are not configured on the server",
    };
  }

  const rawTurnUrls = getSecret("METERED_TURN_URLS");
  const turnUrls = rawTurnUrls
    ? rawTurnUrls
        .split(/[,\s;]+/)
        .map((s) => s.trim())
        .filter((s) => /^turns?:/i.test(s))
    : DEFAULT_TURN_ENDPOINTS;

  const finalTurnUrls = turnUrls.length > 0 ? turnUrls : DEFAULT_TURN_ENDPOINTS;
  return {
    configured: true,
    iceServers: [
      ...stunEntries,
      {
        urls: finalTurnUrls,
        username,
        credential,
      },
    ],
    ttlSeconds: DEFAULT_ICE_TTL_SECONDS,
  };
}

if (typeof Deno !== "undefined" && typeof Deno.serve === "function") {
  Deno.serve(async (req: Request) => {
    if (req.method === "OPTIONS") {
      return new Response("ok", { headers: CORS_HEADERS });
    }
    if (req.method !== "POST") {
      return jsonResponse({ error: "Method not allowed" }, 405);
    }

    const configResult = validateEdgeRuntimeConfig();
    if (!configResult.ok) {
      return jsonResponse({ error: configResult.error }, 500);
    }

    const verified = await verifyFirebaseToken(req, configResult.projectId);
    if (!verified) {
      return jsonResponse({ error: "Invalid or expired Firebase ID token" }, 401);
    }

    let body: { callId?: unknown } = {};
    try {
      body = (await req.json()) as { callId?: unknown };
    } catch (_err) {
      return jsonResponse({ error: "Invalid JSON body" }, 400);
    }

    const callId = typeof body.callId === "string" ? body.callId.trim() : "";
    const authz = await authorizeCallParticipant(
      callId,
      verified.uid,
      verified.token,
    );
    if (!authz.ok) {
      return jsonResponse({ error: authz.message }, authz.status);
    }

    const resolved = await resolveIceServersFromSecrets();
    if (!resolved.configured) {
      return jsonResponse(
        {
          error: resolved.error ?? "TURN relay credentials unavailable",
          configured: false,
          ttlSeconds: 0,
          iceServers: resolved.iceServers,
        },
        503,
      );
    }

    return jsonResponse({
      configured: true,
      ttlSeconds: resolved.ttlSeconds,
      iceServers: resolved.iceServers,
    });
  });
}
