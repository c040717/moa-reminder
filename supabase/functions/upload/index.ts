// 모아 업로드 함수 (Supabase Edge Function "upload")
//
// 채팅 첨부파일 올리기. 예전에는 앱·웹이 공개 키로 저장소(team-files)에 바로 올려서,
// 공개 키만 알면 누구나 파일을 올릴 수 있었다. 이제는 이 함수가
//   1) Firebase 로그인 토큰(x-moa-token)을 확인하고
//   2) 그 사람이 그 그룹 멤버인지 Firestore에서 확인한 뒤
//   3) 그 그룹 폴더의 새 파일 한 개만 올릴 수 있는 1회용 주소(서명된 업로드 URL)를 준다.
// 저장소의 익명 업로드 정책은 지워서, 이 주소 없이는 아무도 올릴 수 없다.
//
// 요청 POST { teamId, ext }  → { uploadUrl, publicUrl }
//   앱·웹은 uploadUrl에 파일을 PUT으로 보낸 뒤, publicUrl을 채팅 메시지에 담는다.

import { createRemoteJWKSet, jwtVerify } from "npm:jose@5.9.6";
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const PROJECT = "team-reminder-95157";
const FS = `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents`;
const BUCKET = "team-files";
const ORIGINS = [
  "https://team-reminder-95157.web.app",
  "https://team-reminder-95157.firebaseapp.com",
  "http://localhost:5173",
];
const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);
function serverKey(): string {
  const legacy = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  try {
    const keys = JSON.parse(Deno.env.get("SUPABASE_SECRET_KEYS") ?? "{}");
    const k = keys.default ?? Object.values(keys)[0];
    if (typeof k === "string" && k) return k;
  } catch { /* 새 키 없음 */ }
  return legacy ?? "";
}
const SUPABASE_URL = Deno.env.get("SUPABASE_URL")!;
const db = createClient(SUPABASE_URL, serverKey(), { auth: { persistSession: false } });

class HttpError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

function cors(req: Request): Record<string, string> {
  const origin = req.headers.get("origin") ?? "";
  return {
    "Access-Control-Allow-Origin": ORIGINS.includes(origin) ? origin : ORIGINS[0],
    "Access-Control-Allow-Headers": "content-type, x-moa-token, apikey, authorization, x-client-info",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Vary": "Origin",
  };
}

const okId = (s: unknown): s is string => typeof s === "string" && /^[A-Za-z0-9_-]{1,64}$/.test(s);

async function verify(req: Request): Promise<{ uid: string; idToken: string }> {
  const idToken = req.headers.get("x-moa-token");
  if (!idToken) throw new HttpError(401, "다시 로그인해 주세요.");
  try {
    const { payload } = await jwtVerify(idToken, JWKS, { issuer: `https://securetoken.google.com/${PROJECT}`, audience: PROJECT });
    if (!payload.sub) throw new Error("no sub");
    return { uid: payload.sub, idToken };
  } catch {
    throw new HttpError(401, "다시 로그인해 주세요.");
  }
}

// 멤버 문서는 Firestore 규칙상 그 그룹 멤버만 읽을 수 있다 → 읽히면 멤버
async function requireMember(uid: string, idToken: string, teamId: string) {
  if (!okId(teamId)) throw new HttpError(400, "그룹이 없어요.");
  const r = await fetch(`${FS}/teams/${teamId}/members/${uid}`, { headers: { Authorization: `Bearer ${idToken}` } });
  if (!r.ok) throw new HttpError(403, "이 그룹에 속해 있지 않아요.");
}

async function handle(req: Request, body: any) {
  const { uid, idToken } = await verify(req);
  await requireMember(uid, idToken, body.teamId);
  const ext = typeof body.ext === "string" ? body.ext.replace(/[^A-Za-z0-9]/g, "").slice(0, 8) : "";
  const path = `${body.teamId}/${crypto.randomUUID()}${ext ? "." + ext : ""}`;
  const { data, error } = await db.storage.from(BUCKET).createSignedUploadUrl(path);
  if (error || !data) throw new Error(`signed url: ${error?.message}`);
  return {
    uploadUrl: data.signedUrl,
    publicUrl: `${SUPABASE_URL}/storage/v1/object/public/${BUCKET}/${path}`,
  };
}

Deno.serve(async (req) => {
  const h = cors(req);
  if (req.method === "OPTIONS") return new Response("ok", { headers: h });
  try {
    if (req.method !== "POST") throw new HttpError(405, "POST만 받아요.");
    const body = await req.json().catch(() => ({}));
    return Response.json(await handle(req, body), { headers: h });
  } catch (e) {
    const status = e instanceof HttpError ? e.status : 500;
    const message = e instanceof HttpError ? e.message : "파일을 올릴 준비를 못 했어요. 잠시 뒤 다시 시도해 주세요.";
    if (!(e instanceof HttpError)) console.error(e);
    return Response.json({ error: message }, { status, headers: h });
  }
});
