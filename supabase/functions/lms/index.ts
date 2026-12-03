// 모아 LMS 중계 함수 (Supabase Edge Function "lms")
//
// 브라우저(아이폰 Safari 웹앱)는 학교 LMS에 직접 요청할 수 없어서 이 함수가 대신 가져온다.
//  - 고려대 LMS(https://mylms.korea.ac.kr) 말고는 어디에도 연결하지 않는다.
//  - 모아에 로그인한 사람만 쓸 수 있다 (Firebase 로그인 토큰 확인).
//  - 웹: 처음 연결할 때 { token, save: true }로 보내면, 토큰이 맞을 때만 서버 키로 암호화해 계정별로 보관한다.
//    그 뒤에는 { }만 보내면 보관한 토큰으로 가져온다. 브라우저에는 토큰을 남기지 않는다
//    (웹 화면에 악성 스크립트가 끼어들어도 LMS 토큰을 읽어 갈 수 없게).
//  - 안드로이드 앱: 토큰을 폰에 암호화 저장하고 매번 { token }으로 보낸다 (서버에 보관 안 함).
//  - { forget: true }: 보관한 토큰을 지운다 (연결 해제·로그아웃·탈퇴).
//
// 요청: POST { token?, save?, forget? }  헤더 x-moa-token: <Firebase ID 토큰>
// 응답: { items: [{ id, title, course, dueAt, done, kind: "assignment" | "lecture" }] }

import { createRemoteJWKSet, jwtVerify } from "npm:jose@5.9.6";
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

// ───── 보관 토큰 암호화 (AES-GCM, 키는 서버 비밀 키에서 만든다 — 브라우저·DB만으로는 풀 수 없음) ─────
function serverKey(): string {
  const legacy = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  try {
    const keys = JSON.parse(Deno.env.get("SUPABASE_SECRET_KEYS") ?? "{}");
    const k = keys.default ?? Object.values(keys)[0];
    if (typeof k === "string" && k) return k;
  } catch { /* 새 키 없음 */ }
  return legacy ?? "";
}
const db = createClient(Deno.env.get("SUPABASE_URL")!, serverKey(), { auth: { persistSession: false } });
let aesKey: CryptoKey | null = null;
async function key(): Promise<CryptoKey> {
  if (aesKey) return aesKey;
  const base = await crypto.subtle.importKey("raw", new TextEncoder().encode(serverKey()), "HKDF", false, ["deriveKey"]);
  aesKey = await crypto.subtle.deriveKey(
    { name: "HKDF", hash: "SHA-256", salt: new TextEncoder().encode("moa-lms-token-v1"), info: new Uint8Array() },
    base, { name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"],
  );
  return aesKey;
}
const b64 = (u: Uint8Array) => btoa(String.fromCharCode(...u));
const unb64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
async function saveToken(uid: string, token: string) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv, additionalData: new TextEncoder().encode(uid) }, await key(), new TextEncoder().encode(token)));
  const { error } = await db.from("moa_lms_tokens").upsert({ uid, token_enc: `${b64(iv)}.${b64(ct)}`, updated_at: new Date().toISOString() });
  if (error) throw new Error(`save: ${error.message}`);
}
async function loadToken(uid: string): Promise<string | null> {
  const { data } = await db.from("moa_lms_tokens").select("token_enc").eq("uid", uid).maybeSingle();
  if (!data?.token_enc) return null;
  try {
    const [iv, ct] = String(data.token_enc).split(".");
    const pt = await crypto.subtle.decrypt({ name: "AES-GCM", iv: unb64(iv), additionalData: new TextEncoder().encode(uid) }, await key(), unb64(ct));
    return new TextDecoder().decode(pt);
  } catch { return null; }
}
const forgetToken = (uid: string) => db.from("moa_lms_tokens").delete().eq("uid", uid);

const PROJECT = "team-reminder-95157";
const HOST = "https://mylms.korea.ac.kr";
const ORIGINS = [
  "https://team-reminder-95157.web.app",
  "https://team-reminder-95157.firebaseapp.com",
  "http://localhost:5173",
];
const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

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

async function firebaseUid(req: Request): Promise<string> {
  const t = req.headers.get("x-moa-token");
  if (!t) throw new HttpError(401, "다시 로그인해 주세요.");
  try {
    const { payload } = await jwtVerify(t, JWKS, { issuer: `https://securetoken.google.com/${PROJECT}`, audience: PROJECT });
    if (!payload.sub) throw new Error("no sub");
    return payload.sub;
  } catch {
    throw new HttpError(401, "다시 로그인해 주세요.");
  }
}

/** 학교 LMS 주소인지 확인 (다른 곳으로는 절대 요청하지 않는다). */
function onHost(url: string): string {
  const u = new URL(url, HOST);
  if (u.origin !== HOST) throw new HttpError(400, "허용되지 않은 주소예요.");
  return u.href;
}

async function api(token: string, path: string): Promise<Response> {
  const r = await fetch(onHost(path), { headers: { Authorization: `Bearer ${token}`, Accept: "application/json" } });
  if (r.status === 401) throw new HttpError(401, "LMS 토큰이 맞지 않아요. LMS에서 새 토큰을 만들어 다시 넣어 주세요.");
  if (!r.ok) throw new HttpError(502, `LMS가 응답하지 않아요. (${r.status})`);
  return r;
}

/** 쿠키를 모으며 리다이렉트를 직접 따라가는 요청 (LearningX 연결용). */
async function cookieRequest(url: string, cookies: Map<string, string>, form?: string): Promise<{ status: number; text: string }> {
  let target = onHost(url);
  let method = form ? "POST" : "GET";
  let body: string | undefined = form;
  for (let i = 0; i < 6; i++) {
    const headers: Record<string, string> = { Accept: "text/html,application/xhtml+xml,*/*" };
    if (cookies.size) headers.Cookie = [...cookies].map(([k, v]) => `${k}=${v}`).join("; ");
    if (body) headers["Content-Type"] = "application/x-www-form-urlencoded";
    const r = await fetch(target, { method, body, headers, redirect: "manual" });
    for (const c of r.headers.getSetCookie()) {
      const kv = c.split(";")[0];
      const eq = kv.indexOf("=");
      if (eq > 0) cookies.set(kv.slice(0, eq).trim(), kv.slice(eq + 1).trim());
    }
    const loc = r.headers.get("location");
    if (r.status >= 300 && r.status < 400 && loc) {
      await r.body?.cancel();
      target = onHost(new URL(loc, target).href);
      method = "GET";
      body = undefined;
      continue;
    }
    return { status: r.status, text: await r.text() };
  }
  throw new HttpError(502, "LMS 연결이 너무 여러 번 넘어갔어요.");
}

/** "262R (세종-학부)빅데이터개론(영강)(INTRODUCTION TO BIGDATA(English))-01분반" → "빅데이터개론(영강)" */
function courseName(raw: string): string {
  let s = raw.trim();
  s = s.replace(/^(\[[^\]]*\]\s*)+/, "");
  s = s.replace(/^\d{3}[A-Z]?\s*\([^)]*\)\s*/, "");
  s = s.replace(/\s*-\s*\d+\s*분반\s*$/, "");
  if (s.endsWith(")")) {
    let depth = 0;
    for (let i = s.length - 1; i >= 0; i--) {
      if (s[i] === ")") depth++;
      else if (s[i] === "(" && --depth === 0) {
        const inner = s.slice(i + 1, -1);
        if (/^[A-Z]/.test(inner) && !/[가-힣]/.test(inner) && i > 0) s = s.slice(0, i).trim();
        break;
      }
    }
  }
  return s || raw.trim();
}

const time = (v: unknown): number | null => {
  if (typeof v !== "string" || !v) return null;
  const t = Date.parse(v);
  return Number.isNaN(t) ? null : t;
};

function nextLink(h: string | null): string | null {
  if (!h) return null;
  for (const part of h.split(",")) {
    if (part.includes('rel="next"')) return part.slice(part.indexOf("<") + 1, part.indexOf(">")) || null;
  }
  return null;
}

type Item = { id: string; title: string; course: string; dueAt: number; done: boolean; kind: "assignment" | "lecture" };

async function courses(token: string): Promise<Map<number, string>> {
  const arr = await (await api(token, "/api/v1/courses?enrollment_state=active&per_page=100")).json();
  const m = new Map<number, string>();
  for (const c of arr) m.set(c.id, courseName(String(c.name ?? "")));
  return m;
}

async function planner(token: string, cs: Map<number, string>): Promise<Item[]> {
  const start = new Date(); start.setUTCHours(0, 0, 0, 0);
  let url: string | null = `/api/v1/planner/items?start_date=${start.toISOString()}&per_page=100`;
  const out: Item[] = [];
  for (let page = 0; url && page < 10; page++) {
    const r = await api(token, url);
    for (const o of await r.json()) {
      const type = o.plannable_type;
      if (!["assignment", "quiz", "discussion_topic"].includes(type)) continue;
      const due = time(o.plannable_date);
      if (due == null) continue;
      out.push({
        id: `lms-${type}-${o.plannable_id}`,
        title: String(o.plannable?.title ?? "").trim() || "(제목 없음)",
        course: cs.get(o.course_id) ?? (o.context_name ? courseName(String(o.context_name)) : ""),
        dueAt: due,
        done: o.submissions && typeof o.submissions === "object" ? o.submissions.submitted === true : false,
        kind: "assignment",
      });
    }
    url = nextLink(r.headers.get("link"));
  }
  return out;
}

const unescape = (s: string) => s.replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&");

/** LMS의 정식 외부 도구 실행으로 LearningX 연결을 열어 임시 키(xn_api_token)를 받는다. */
async function learningxKey(token: string, ids: number[]): Promise<string | null> {
  for (const cid of ids) {
    const mods = await (await api(token, `/api/v1/courses/${cid}/modules?include[]=items&per_page=50`)).json().catch(() => []);
    let launch: string | null = null;
    for (const m of mods) {
      for (const it of m.items ?? []) {
        if (it.type === "ExternalTool" && String(it.external_url ?? "").includes("/learningx/") && it.url) { launch = it.url; break; }
      }
      if (launch) break;
    }
    if (!launch) continue;
    const url = (await (await api(token, launch)).json()).url;
    if (!url) continue;
    const cookies = new Map<string, string>();
    const page = await cookieRequest(url, cookies);
    const fm = page.text.match(/<form[^>]*action="([^"]*\/learningx\/[^"]*)"[^>]*>([\s\S]*?)<\/form>/);
    if (!fm) continue;
    const form = [...fm[2].matchAll(/<input[^>]*name="([^"]+)"[^>]*value="([^"]*)"/g)]
      .map((m) => `${encodeURIComponent(unescape(m[1]))}=${encodeURIComponent(unescape(m[2]))}`).join("&");
    await cookieRequest(unescape(fm[1]), cookies, form);
    const key = cookies.get("xn_api_token");
    if (key) return key;
  }
  return null;
}

/** 강의 영상(LearningX 출석 항목): 이미 열렸고 마감이 오늘 이후인 것. */
async function videos(token: string, cs: Map<number, string>): Promise<Item[]> {
  const key = await learningxKey(token, [...cs.keys()]);
  if (!key) return [];
  const now = Date.now();
  const today = new Date(); today.setUTCHours(0, 0, 0, 0);
  const out: Item[] = [];
  await Promise.all([...cs].map(async ([cid, name]) => {
    const r = await fetch(onHost(`/learningx/api/v1/courses/${cid}/modules?include_detail=true`), {
      headers: { Authorization: `Bearer ${key}`, Accept: "application/json" },
    });
    if (!r.ok) return;
    const mods = await r.json().catch(() => []);
    for (const m of mods) {
      for (const it of m.module_items ?? []) {
        if (it.content_type !== "attendance_item") continue;
        const cd = it.content_data ?? {};
        const due = time(cd.due_at);
        if (due == null || due < today.getTime()) continue;
        const unlock = time(cd.unlock_at);
        if (unlock != null && unlock > now) continue;
        out.push({
          id: `lms-video-${it.content_id}`,
          title: String(cd.title || it.title || "").trim() || "(제목 없음)",
          course: name, dueAt: due, done: it.completed === true, kind: "lecture",
        });
      }
    }
  }));
  return out;
}

Deno.serve(async (req) => {
  const h = cors(req);
  if (req.method === "OPTIONS") return new Response("ok", { headers: h });
  try {
    if (req.method !== "POST") throw new HttpError(405, "POST만 받아요.");
    const uid = await firebaseUid(req);
    const body = await req.json().catch(() => ({}));
    if (body.forget === true) { await forgetToken(uid); return Response.json({ ok: true }, { headers: h }); }
    let t: string;
    const given = typeof body.token === "string" ? body.token.trim() : "";
    if (given) {
      if (given.length < 20) throw new HttpError(400, "LMS 토큰을 넣어 주세요.");
      t = given;
    } else {
      const saved = await loadToken(uid);
      if (!saved) throw new HttpError(409, "LMS를 다시 연결해 주세요.");
      t = saved;
    }
    let cs: Map<number, string>;
    try {
      cs = await courses(t);
    } catch (e) {
      // 보관한 토큰이 만료·취소됐으면 지워서 다시 연결하게 한다
      if (!given && e instanceof HttpError && e.status === 401) { await forgetToken(uid); throw new HttpError(409, "LMS 토큰이 만료됐어요. 다시 연결해 주세요."); }
      throw e;
    }
    // 처음 연결(웹): 토큰이 맞는 것을 확인한 뒤에만 암호화해 보관
    if (given && body.save === true) await saveToken(uid, t);
    const items = await planner(t, cs);
    let videoError: string | null = null;
    try {
      items.push(...await videos(t, cs));
    } catch (_e) {
      videoError = "강의 영상은 이번에 가져오지 못했어요.";
    }
    return Response.json({ items, videoError }, { headers: h });
  } catch (e) {
    const status = e instanceof HttpError ? e.status : 500;
    const message = e instanceof HttpError ? e.message : "문제가 생겼어요. 잠시 뒤 다시 시도해 주세요.";
    return Response.json({ error: message }, { status, headers: h });
  }
});
