// 모아 다운로드 사이트 집계 함수 (Supabase Edge Function "site")
//
//  - visit    POST { action: "visit", visitor, page, ref }   → 방문 기록 (같은 사람·같은 페이지는 30분에 한 번만)
//  - download GET  ?action=download&v=<visitor>&p=android     → 다운로드 기록 후 APK 주소로 이동(302)
//  - stats    POST { action: "stats" } + x-moa-token          → 통계 (moa_config.site_admins 에 있는 계정만)
//
// 개인 식별 정보는 저장하지 않는다: IP를 남기지 않고, 방문자는 브라우저가 만든 무작위 ID로만 구분한다.

import { createRemoteJWKSet, jwtVerify } from "npm:jose@5.9.6";
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const PROJECT = "team-reminder-95157";
const SITE = "https://team-reminder-95157.web.app";
// APK는 Firebase 무료 요금제가 실행 파일을 막아서 Supabase Storage(공개 버킷)에 둔다
const APK_FALLBACK = "https://hmsgclgjmbtwsuruqakt.supabase.co/storage/v1/object/public/team-files/releases/moa-1.9.apk";
const ORIGINS = [SITE, "https://team-reminder-95157.firebaseapp.com", "http://localhost:5173"];
const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

function serverKey(): string {
  try {
    const keys = JSON.parse(Deno.env.get("SUPABASE_SECRET_KEYS") ?? "{}");
    const k = keys.default ?? Object.values(keys)[0];
    if (typeof k === "string" && k) return k;
  } catch { /* 새 키 없음 */ }
  return Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
}
const db = createClient(Deno.env.get("SUPABASE_URL")!, serverKey(), { auth: { persistSession: false } });

class HttpError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

function cors(req: Request): Record<string, string> {
  const origin = req.headers.get("origin") ?? "";
  return {
    "Access-Control-Allow-Origin": ORIGINS.includes(origin) ? origin : ORIGINS[0],
    "Access-Control-Allow-Headers": "content-type, x-moa-token, apikey, authorization, x-client-info",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Vary": "Origin",
  };
}

const clip = (s: unknown, n: number) => String(s ?? "").replace(/[\u0000-\u001f]/g, "").slice(0, n);
const visitorOf = (v: unknown) => (/^[a-z0-9-]{8,40}$/i.test(String(v ?? "")) ? String(v) : "anon");

/** 접속 기기 종류만 대략 (어떤 기기인지 특정하지 않음). */
function platformOf(ua: string): string {
  if (/iPhone|iPad|iPod/i.test(ua)) return "ios";
  if (/Android/i.test(ua)) return "android";
  if (/Windows|Macintosh|Linux|CrOS/i.test(ua)) return "pc";
  return "other";
}

async function config(key: string): Promise<string> {
  const { data } = await db.from("moa_config").select("value").eq("key", key).maybeSingle();
  return data?.value ?? "";
}

async function visit(req: Request, body: any) {
  const visitor = visitorOf(body.visitor);
  const page = clip(body.page, 40) || "download";
  // 같은 방문자가 30분 안에 같은 페이지를 다시 열면 세지 않는다
  const since = new Date(Date.now() - 30 * 60e3).toISOString();
  const { data: recent } = await db.from("moa_site_events").select("id").eq("kind", "visit")
    .eq("visitor", visitor).eq("page", page).gte("at", since).limit(1);
  if (visitor !== "anon" && recent?.length) return { counted: false };
  let ref = "";
  try { ref = body.ref ? new URL(String(body.ref)).hostname : ""; } catch { /* 주소가 아니면 비움 */ }
  const { error } = await db.from("moa_site_events").insert({
    kind: "visit", page, visitor, platform: platformOf(req.headers.get("user-agent") ?? ""), ref: clip(ref, 80),
  });
  if (error) throw new HttpError(500, "기록하지 못했어요.");
  return { counted: true };
}

async function download(req: Request, url: URL) {
  const p = url.searchParams.get("p") === "android" ? "android" : "android";
  await db.from("moa_site_events").insert({
    kind: "download", page: p, visitor: visitorOf(url.searchParams.get("v")),
    platform: platformOf(req.headers.get("user-agent") ?? ""), ref: "",
  });
  const apk = (await config("apk_url")) || APK_FALLBACK;
  return new Response(null, { status: 302, headers: { Location: apk, "Cache-Control": "no-store" } });
}

async function stats(req: Request) {
  const t = req.headers.get("x-moa-token");
  if (!t) throw new HttpError(401, "로그인이 필요해요.");
  let uid = "";
  try {
    const { payload } = await jwtVerify(t, JWKS, { issuer: `https://securetoken.google.com/${PROJECT}`, audience: PROJECT });
    uid = payload.sub ?? "";
  } catch {
    throw new HttpError(401, "다시 로그인해 주세요.");
  }
  const admins = (await config("site_admins")).split(",").map((s) => s.trim()).filter(Boolean);
  if (!admins.includes(uid)) throw new HttpError(403, "통계를 볼 권한이 없는 계정이에요.");

  const since = new Date(Date.now() - 90 * 86400e3).toISOString();
  const rows: any[] = [];
  for (let from = 0; from < 50000; from += 1000) {
    const { data, error } = await db.from("moa_site_events").select("at,kind,page,visitor,platform,ref")
      .gte("at", since).order("at").range(from, from + 999);
    if (error) throw new HttpError(500, "통계를 읽지 못했어요.");
    rows.push(...(data ?? []));
    if (!data || data.length < 1000) break;
  }
  const { count: allVisits } = await db.from("moa_site_events").select("id", { count: "exact", head: true }).eq("kind", "visit");
  const { count: allDownloads } = await db.from("moa_site_events").select("id", { count: "exact", head: true }).eq("kind", "download");

  const kstDay = (iso: string) => new Date(new Date(iso).getTime() + 9 * 3600e3).toISOString().slice(0, 10);
  const days: Record<string, { visits: number; visitors: Set<string>; downloads: number; downloaders: Set<string> }> = {};
  const platforms: Record<string, number> = {};
  const refs: Record<string, number> = {};
  const visitors = new Set<string>(), downloaders = new Set<string>();
  for (const r of rows) {
    const d = (days[kstDay(r.at)] ??= { visits: 0, visitors: new Set(), downloads: 0, downloaders: new Set() });
    if (r.kind === "visit") {
      d.visits++; d.visitors.add(r.visitor); visitors.add(r.visitor);
      platforms[r.platform] = (platforms[r.platform] ?? 0) + 1;
      if (r.ref) refs[r.ref] = (refs[r.ref] ?? 0) + 1;
    } else {
      d.downloads++; d.downloaders.add(r.visitor); downloaders.add(r.visitor);
    }
  }
  return {
    total: { visits: allVisits ?? 0, downloads: allDownloads ?? 0 },
    last90: { visits: rows.filter((r) => r.kind === "visit").length, visitors: visitors.size, downloads: rows.filter((r) => r.kind === "download").length, downloaders: downloaders.size },
    days: Object.entries(days).sort(([a], [b]) => a.localeCompare(b)).map(([day, d]) => ({
      day, visits: d.visits, visitors: d.visitors.size, downloads: d.downloads, downloaders: d.downloaders.size,
    })),
    platforms, refs,
  };
}

Deno.serve(async (req) => {
  const h = cors(req);
  if (req.method === "OPTIONS") return new Response("ok", { headers: h });
  const url = new URL(req.url);
  try {
    if (req.method === "GET" && url.searchParams.get("action") === "download") return await download(req, url);
    if (req.method !== "POST") throw new HttpError(405, "지원하지 않는 요청이에요.");
    const body = await req.json().catch(() => ({}));
    if (body.action === "visit") return Response.json(await visit(req, body), { headers: h });
    if (body.action === "stats") return Response.json(await stats(req), { headers: h });
    throw new HttpError(400, "알 수 없는 요청이에요.");
  } catch (e) {
    const status = e instanceof HttpError ? e.status : 500;
    const message = e instanceof HttpError ? e.message : "문제가 생겼어요.";
    if (!(e instanceof HttpError)) console.error(e);
    // 다운로드 중 문제가 생겨도 파일은 받게 한다
    if (req.method === "GET" && url.searchParams.get("action") === "download") {
      return new Response(null, { status: 302, headers: { Location: APK_FALLBACK } });
    }
    return Response.json({ error: message }, { status, headers: h });
  }
});
