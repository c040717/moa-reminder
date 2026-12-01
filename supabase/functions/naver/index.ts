// 모아 네이버 로그인 함수 (Supabase Edge Function "naver", Verify JWT 끔)
//
// 카카오 함수(kakao)와 같은 방식: 네이버 로그인을 확인한 뒤 Firebase 커스텀 토큰을 만들어 준다.
//
//  - 앱:  POST { accessToken }                  (네이버 로그인 SDK로 받은 토큰)
//  - 웹:  POST { code, state, redirectUri }     (네이버 로그인 화면에서 돌아온 인가 코드)
//  → { token, name, email }
//
//  - 계정 연결: 위 값 + { link: <Firebase ID 토큰> }
//    지금 로그인한 모아 계정(구글·카카오·이메일)에 이 네이버 계정을 붙인다. → { linked: true }
//
// 값 (Supabase → Edge Functions → Secrets)
//  - NAVER_CLIENT_ID          네이버 개발자센터 Client ID (공개값이라 아래 기본값으로 둬도 됨)
//  - NAVER_CLIENT_SECRET      네이버 Client Secret (비밀값, 사용자가 직접 넣음)
//  - FIREBASE_SERVICE_ACCOUNT kakao 함수와 같은 값 (프로젝트 공통 Secrets라 이미 들어 있음)
//
// Firebase uid: 연결된 계정이 있으면 그 uid, 없으면 "naver:<네이버 회원 id>".
// 연결 정보는 Firestore naverLinks/{네이버 회원 id} = { uid } (규칙에 없는 경로라 이 함수만 읽고 씀).

import { createRemoteJWKSet, importPKCS8, jwtVerify, SignJWT } from "npm:jose@5.9.6";

const SITE = "https://team-reminder-95157.web.app";
const ORIGINS = [SITE, "https://team-reminder-95157.firebaseapp.com", "http://localhost:5173"];
// 웹 인가 코드는 이 주소로 돌아온 것만 받는다 (네이버 콘솔 Callback URL과 같아야 함)
const REDIRECTS = [`${SITE}/`, "https://team-reminder-95157.firebaseapp.com/", "http://localhost:5173/"];

class HttpError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

function cors(req: Request): Record<string, string> {
  const origin = req.headers.get("origin") ?? "";
  return {
    "Access-Control-Allow-Origin": ORIGINS.includes(origin) ? origin : ORIGINS[0],
    "Access-Control-Allow-Headers": "content-type, apikey, authorization, x-client-info",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Vary": "Origin",
  };
}

const env = (k: string) => Deno.env.get(k) ?? "";
// 네이버 앱 "모아" Client ID (공개값, 웹 로그인 주소에도 보임)
const NAVER_CLIENT_ID = () => env("NAVER_CLIENT_ID") || "bmDYX5XsyXPzlKI3ycdf";

/** 웹: 네이버 로그인 화면에서 받은 인가 코드를 액세스 토큰으로 바꾼다. (Client Secret이 필요해서 서버에서만) */
async function exchangeCode(code: string, state: string, redirectUri: string): Promise<string> {
  if (!REDIRECTS.includes(redirectUri)) throw new HttpError(400, "허용되지 않은 주소예요.");
  if (!NAVER_CLIENT_ID() || !env("NAVER_CLIENT_SECRET")) throw new Error("NAVER_CLIENT_ID/SECRET 값이 없어요");
  const form = new URLSearchParams({
    grant_type: "authorization_code", client_id: NAVER_CLIENT_ID(), client_secret: env("NAVER_CLIENT_SECRET"),
    code, state, redirect_uri: redirectUri,
  });
  const res = await fetch("https://nid.naver.com/oauth2.0/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded;charset=utf-8" }, body: form,
  });
  const j = await res.json().catch(() => ({}));
  if (!res.ok || !j.access_token) throw new HttpError(401, "네이버 로그인을 확인하지 못했어요. 다시 시도해 주세요.");
  return j.access_token;
}

/**
 * 이 토큰이 우리 네이버 앱에서 발급된 것인지 확인하고 회원 정보를 읽는다.
 * - 토큰 검증 API가 발급 앱(client_id)을 알려 주면 우리 Client ID와 비교한다.
 * - 네이버 회원 id는 애플리케이션마다 다르게 발급되므로, 다른 앱 토큰으로는 우리 회원 id를 얻을 수 없다.
 */
async function naverUser(accessToken: string) {
  const auth = { Authorization: `Bearer ${accessToken}` };
  const v = await fetch("https://openapi.naver.com/v1/nid/verify?info=true", { headers: auth }).catch(() => null);
  if (v) {
    const vj = await v.json().catch(() => ({}));
    if (v.status === 401 || (vj.resultcode && vj.resultcode !== "00")) {
      throw new HttpError(401, "네이버 로그인이 만료됐어요. 다시 시도해 주세요.");
    }
    const cid = vj.response?.client_id;
    if (cid && NAVER_CLIENT_ID() && cid !== NAVER_CLIENT_ID()) throw new HttpError(401, "모아에서 받은 네이버 로그인이 아니에요.");
  }
  const me = await fetch("https://openapi.naver.com/v1/nid/me", { headers: auth });
  const mj = await me.json().catch(() => ({}));
  if (!me.ok || mj.resultcode !== "00" || !mj.response?.id) throw new HttpError(401, "네이버 회원 정보를 읽지 못했어요.");
  const r = mj.response;
  return {
    id: String(r.id),
    name: String(r.nickname || r.name || "").slice(0, 20),
    email: r.email ? String(r.email) : "",
  };
}

// ───────────── Firebase (서비스 계정) — kakao 함수와 같은 코드 ─────────────

function serviceAccount() {
  const sa = JSON.parse(env("FIREBASE_SERVICE_ACCOUNT") || "{}");
  if (!sa.private_key || !sa.client_email || !sa.project_id) throw new Error("FIREBASE_SERVICE_ACCOUNT 비밀값이 없어요");
  return sa as { private_key: string; client_email: string; project_id: string };
}

async function firebaseToken(uid: string, claims: Record<string, unknown>): Promise<string> {
  const sa = serviceAccount();
  const key = await importPKCS8(sa.private_key, "RS256");
  const now = Math.floor(Date.now() / 1000);
  return await new SignJWT({ uid, claims })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(sa.client_email).setSubject(sa.client_email)
    .setAudience("https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit")
    .setIssuedAt(now).setExpirationTime(now + 3600)
    .sign(key);
}

const FIREBASE_KEYS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);
async function verifyIdToken(idToken: string): Promise<string> {
  const pid = serviceAccount().project_id;
  try {
    const { payload } = await jwtVerify(idToken, FIREBASE_KEYS, {
      issuer: `https://securetoken.google.com/${pid}`, audience: pid,
    });
    if (!payload.sub) throw new Error("no sub");
    return payload.sub;
  } catch {
    throw new HttpError(401, "로그인이 만료됐어요. 다시 로그인한 뒤 연결해 주세요.");
  }
}

let gToken = { value: "", exp: 0 };
async function googleAccessToken(): Promise<string> {
  if (gToken.value && Date.now() < gToken.exp - 60_000) return gToken.value;
  const sa = serviceAccount();
  const key = await importPKCS8(sa.private_key, "RS256");
  const now = Math.floor(Date.now() / 1000);
  const assertion = await new SignJWT({ scope: "https://www.googleapis.com/auth/datastore" })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(sa.client_email).setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt(now).setExpirationTime(now + 3600)
    .sign(key);
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
  });
  const j = await res.json().catch(() => ({}));
  if (!res.ok || !j.access_token) throw new Error("구글 액세스 토큰을 받지 못했어요");
  gToken = { value: j.access_token, exp: Date.now() + (j.expires_in ?? 3600) * 1000 };
  return gToken.value;
}

async function fsGet(path: string): Promise<Record<string, any> | null> {
  const pid = serviceAccount().project_id;
  const res = await fetch(
    `https://firestore.googleapis.com/v1/projects/${pid}/databases/(default)/documents/${path}`,
    { headers: { Authorization: `Bearer ${await googleAccessToken()}` } },
  );
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Firestore 읽기 실패 ${res.status}`);
  return (await res.json()).fields ?? {};
}
async function fsPatch(path: string, fields: Record<string, unknown>) {
  const pid = serviceAccount().project_id;
  const mask = Object.keys(fields).map((k) => `updateMask.fieldPaths=${encodeURIComponent(k)}`).join("&");
  const res = await fetch(
    `https://firestore.googleapis.com/v1/projects/${pid}/databases/(default)/documents/${path}?${mask}`,
    {
      method: "PATCH",
      headers: { Authorization: `Bearer ${await googleAccessToken()}`, "Content-Type": "application/json" },
      body: JSON.stringify({ fields }),
    },
  );
  if (!res.ok) throw new Error(`Firestore 쓰기 실패 ${res.status}`);
}

// ───────────── 계정 연결 ─────────────

async function linkedUid(naverId: string): Promise<string | null> {
  const f = await fsGet(`naverLinks/${encodeURIComponent(naverId)}`);
  return f?.uid?.stringValue ?? null;
}

/** 네이버만으로 따로 쓰던 모아 계정에 그룹이 있으면 true (연결하면 그 계정으로 못 들어가므로 막는다). */
async function naverOnlyAccountInUse(naverId: string): Promise<boolean> {
  const f = await fsGet(`users/${encodeURIComponent(`naver:${naverId}`)}`);
  if (!f) return false;
  const ids = f.teamIds?.arrayValue?.values ?? [];
  return !!f.teamId?.stringValue || ids.length > 0;
}

async function link(naverId: string, uid: string) {
  if (uid.startsWith("naver:")) throw new HttpError(400, "네이버로 들어온 계정이에요.");
  const now = await linkedUid(naverId);
  if (now === uid) return;
  if (now) throw new HttpError(409, "이 네이버 계정은 이미 다른 모아 계정에 연결돼 있어요.");
  if (await naverOnlyAccountInUse(naverId)) {
    throw new HttpError(409, "이 네이버 계정으로 쓰던 모아 계정이 따로 있어요. 네이버로 로그인한 뒤 다른 로그인을 연결해 주세요.");
  }
  await fsPatch(`naverLinks/${encodeURIComponent(naverId)}`, {
    uid: { stringValue: uid }, linkedAt: { timestampValue: new Date().toISOString() },
  });
  await fsPatch(`users/${encodeURIComponent(uid)}`, { naverLinked: { booleanValue: true } });
}

Deno.serve(async (req) => {
  const h = cors(req);
  if (req.method === "OPTIONS") return new Response("ok", { headers: h });
  try {
    if (req.method !== "POST") throw new HttpError(405, "지원하지 않는 요청이에요.");
    const body = await req.json().catch(() => ({}));
    const accessToken = typeof body.accessToken === "string" && body.accessToken
      ? body.accessToken
      : typeof body.code === "string" && body.code
      ? await exchangeCode(body.code, String(body.state ?? ""), String(body.redirectUri ?? ""))
      : "";
    if (!accessToken) throw new HttpError(400, "네이버 로그인 정보가 없어요.");
    const u = await naverUser(accessToken);

    if (typeof body.link === "string" && body.link) {
      await link(u.id, await verifyIdToken(body.link));
      return Response.json({ linked: true }, { headers: h });
    }

    const uid = (await linkedUid(u.id)) ?? `naver:${u.id}`;
    const token = await firebaseToken(uid, { provider: "naver" });
    return Response.json({ token, name: u.name, email: u.email, linked: !uid.startsWith("naver:") }, { headers: h });
  } catch (e) {
    const status = e instanceof HttpError ? e.status : 500;
    const message = e instanceof HttpError ? e.message : "네이버 로그인 중 문제가 생겼어요.";
    if (!(e instanceof HttpError)) console.error(e);
    return Response.json({ error: message }, { status, headers: h });
  }
});
