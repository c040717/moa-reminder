// 모아 카카오 로그인 함수 (Supabase Edge Function "kakao", Verify JWT 끔)
//
// 카카오는 Firebase가 바로 지원하지 않아서, 이 함수가 카카오 로그인을 확인한 뒤
// Firebase 커스텀 토큰을 만들어 준다. 앱·웹은 그 토큰으로 signInWithCustomToken 한다.
//
//  - 앱:  POST { accessToken }              (카카오 SDK로 받은 토큰)
//  - 웹:  POST { code, redirectUri }        (카카오 로그인 화면에서 돌아온 인가 코드)
//  → { token, name, email }
//
//  - 계정 연결: 위 값 + { link: <Firebase ID 토큰> }
//    구글·이메일로 쓰던 모아 계정에 이 카카오 계정을 붙인다. 그 뒤로는 카카오로 로그인해도
//    같은 계정(uid)으로 들어온다. → { linked: true }
//
// 공개값 (코드에 둠): 카카오 앱 ID 1671862, REST API 키(웹 로그인 주소에도 그대로 보이는 값)
// 비밀값 (Supabase → Edge Functions → Secrets, 사용자가 직접 넣음)
//  - FIREBASE_SERVICE_ACCOUNT Firebase 서비스 계정 JSON 전체 (커스텀 토큰 서명, 연결 정보 저장)
//  - KAKAO_CLIENT_SECRET      카카오 로그인 클라이언트 시크릿 (콘솔에서 켜져 있으면 필수)
//
// 카카오 계정의 Firebase uid: 연결된 계정이 있으면 그 uid, 없으면 "kakao:<카카오 회원번호>".
// 연결 정보는 Firestore kakaoLinks/{카카오 회원번호} = { uid } 에 둔다.
// (규칙에 없는 경로라 앱·웹에서는 읽거나 쓸 수 없고, 이 함수만 서비스 계정으로 다룬다)

import { createRemoteJWKSet, importPKCS8, jwtVerify, SignJWT } from "npm:jose@5.9.6";

const SITE = "https://team-reminder-95157.web.app";
const ORIGINS = [SITE, "https://team-reminder-95157.firebaseapp.com", "http://localhost:5173"];
// 웹 인가 코드는 이 주소로 돌아온 것만 받는다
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
// 카카오 앱 "모아" (developers.kakao.com 앱 ID). 다른 앱에서 받은 토큰으로 들어오는 것을 막는다
const KAKAO_APP_ID = env("KAKAO_APP_ID") || "1671862";
const KAKAO_REST_KEY = env("KAKAO_REST_KEY") || "e4d0a6ff1b156ee1ea31e811fb6940cb";

/** 웹: 카카오 로그인 화면에서 받은 인가 코드를 액세스 토큰으로 바꾼다. */
async function exchangeCode(code: string, redirectUri: string): Promise<string> {
  if (!REDIRECTS.includes(redirectUri)) throw new HttpError(400, "허용되지 않은 주소예요.");
  const form = new URLSearchParams({
    grant_type: "authorization_code", client_id: KAKAO_REST_KEY, redirect_uri: redirectUri, code,
  });
  if (env("KAKAO_CLIENT_SECRET")) form.set("client_secret", env("KAKAO_CLIENT_SECRET"));
  const res = await fetch("https://kauth.kakao.com/oauth/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded;charset=utf-8" }, body: form,
  });
  const j = await res.json().catch(() => ({}));
  if (!res.ok || !j.access_token) throw new HttpError(401, "카카오 로그인을 확인하지 못했어요. 다시 시도해 주세요.");
  return j.access_token;
}

/** 이 토큰이 우리 카카오 앱에서 발급된 것인지 확인하고, 회원 정보를 읽는다. */
async function kakaoUser(accessToken: string) {
  const auth = { Authorization: `Bearer ${accessToken}` };
  const info = await fetch("https://kapi.kakao.com/v1/user/access_token_info", { headers: auth });
  const ij = await info.json().catch(() => ({}));
  if (!info.ok || !ij.id) throw new HttpError(401, "카카오 로그인이 만료됐어요. 다시 시도해 주세요.");
  if (String(ij.app_id) !== KAKAO_APP_ID) throw new HttpError(401, "모아에서 받은 카카오 로그인이 아니에요.");
  const me = await fetch("https://kapi.kakao.com/v2/user/me", { headers: auth });
  const mj = await me.json().catch(() => ({}));
  if (!me.ok || !mj.id) throw new HttpError(401, "카카오 회원 정보를 읽지 못했어요.");
  const acc = mj.kakao_account ?? {};
  return {
    id: String(mj.id),
    name: String(acc.profile?.nickname ?? mj.properties?.nickname ?? "").slice(0, 20),
    // 이메일은 사용자가 동의하고, 카카오가 확인한 이메일일 때만 쓴다
    email: acc.email && acc.is_email_valid && acc.is_email_verified ? String(acc.email) : "",
  };
}

// ───────────── Firebase (서비스 계정) ─────────────

function serviceAccount() {
  const sa = JSON.parse(env("FIREBASE_SERVICE_ACCOUNT") || "{}");
  if (!sa.private_key || !sa.client_email || !sa.project_id) throw new Error("FIREBASE_SERVICE_ACCOUNT 비밀값이 없어요");
  return sa as { private_key: string; client_email: string; project_id: string };
}

/** Firebase 커스텀 토큰 (서비스 계정 키로 서명, 1시간). */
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

/** 앱·웹이 보낸 Firebase ID 토큰을 확인하고 uid를 돌려준다 (계정 연결 때 "지금 로그인한 사람"). */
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

/** Firestore REST용 액세스 토큰 (서비스 계정, 1시간 동안 재사용). */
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

/** Firestore 문서 읽기/쓰기 (없으면 null). path 예: "kakaoLinks/123" */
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
  // updateMask: 적은 필드만 바꾸고 나머지(이름·그룹 등)는 그대로 둔다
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

/** 이 카카오 계정이 연결된 모아 uid (없으면 null). */
async function linkedUid(kakaoId: string): Promise<string | null> {
  const f = await fsGet(`kakaoLinks/${kakaoId}`);
  return f?.uid?.stringValue ?? null;
}

/** 카카오만으로 따로 쓰던 모아 계정에 그룹이 있으면 true (연결하면 그 계정으로 못 들어가게 되므로 막는다). */
async function kakaoOnlyAccountInUse(kakaoId: string): Promise<boolean> {
  const f = await fsGet(`users/${encodeURIComponent(`kakao:${kakaoId}`)}`);
  if (!f) return false;
  const ids = f.teamIds?.arrayValue?.values ?? [];
  return !!f.teamId?.stringValue || ids.length > 0;
}

async function link(kakaoId: string, uid: string) {
  if (uid.startsWith("kakao:")) throw new HttpError(400, "카카오로 들어온 계정이에요. 구글 연결을 눌러 주세요.");
  const now = await linkedUid(kakaoId);
  if (now === uid) return; // 이미 연결됨
  if (now) throw new HttpError(409, "이 카카오 계정은 이미 다른 모아 계정에 연결돼 있어요.");
  if (await kakaoOnlyAccountInUse(kakaoId)) {
    throw new HttpError(409, "이 카카오 계정으로 쓰던 모아 계정이 따로 있어요. 카카오로 로그인한 뒤 '구글 연결'을 눌러 주세요.");
  }
  await fsPatch(`kakaoLinks/${kakaoId}`, { uid: { stringValue: uid }, linkedAt: { timestampValue: new Date().toISOString() } });
  // 화면에 "카카오 연결됨"을 보여 주는 표시
  await fsPatch(`users/${encodeURIComponent(uid)}`, { kakaoLinked: { booleanValue: true } });
}

Deno.serve(async (req) => {
  const h = cors(req);
  if (req.method === "OPTIONS") return new Response("ok", { headers: h });
  try {
    if (req.method !== "POST") throw new HttpError(405, "지원하지 않는 요청이에요.");
    const body = await req.json().catch(() => ({}));
    const accessToken = typeof body.accessToken === "string" && body.accessToken
      ? body.accessToken
      : typeof body.code === "string" && body.code ? await exchangeCode(body.code, String(body.redirectUri ?? "")) : "";
    if (!accessToken) throw new HttpError(400, "카카오 로그인 정보가 없어요.");
    const u = await kakaoUser(accessToken);

    // 계정 연결: 지금 로그인한 모아 계정(ID 토큰으로 확인)에 이 카카오 계정을 붙인다
    if (typeof body.link === "string" && body.link) {
      await link(u.id, await verifyIdToken(body.link));
      return Response.json({ linked: true }, { headers: h });
    }

    const uid = (await linkedUid(u.id)) ?? `kakao:${u.id}`;
    const token = await firebaseToken(uid, { provider: "kakao" });
    return Response.json({ token, name: u.name, email: u.email, linked: !uid.startsWith("kakao:") }, { headers: h });
  } catch (e) {
    const status = e instanceof HttpError ? e.status : 500;
    const message = e instanceof HttpError ? e.message : "카카오 로그인 중 문제가 생겼어요.";
    if (!(e instanceof HttpError)) console.error(e);
    return Response.json({ error: message }, { status, headers: h });
  }
});
