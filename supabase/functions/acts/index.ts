// 모아 대외활동 목록 캐시 함수 (Supabase Edge Function "acts")
//
// 대외활동 공고 풀은 Apps Script 웹 앱이 만든다(매일 아침 수집·대조). 예전에는 앱·웹이 탭을 열 때마다
// Apps Script를 직접 불러서, 사람이 몰리면 느려지거나 Apps Script 동시 실행 한도에 걸릴 수 있었다.
// 이제 앱·웹은 이 함수를 부르고, 이 함수는 저장해 둔 사본을 바로 돌려준다.
// 사본이 3시간보다 오래됐을 때만 Apps Script에서 새로 받아 DB(moa_acts_cache)에 저장한다.
// Apps Script가 응답하지 않으면 마지막 사본을 그대로 준다.
//
// 요청: GET (인증 없음, 공개 공고 목록)  응답: Apps Script와 같은 { updatedAt, items: [...] }

import { createClient } from "npm:@supabase/supabase-js@2.45.4";

// 공고 풀 Apps Script 웹 앱 (공개 읽기 전용 — web/config.js와 같은 주소)
const SOURCE = "https://script.google.com/macros/s/AKfycbwIL1_a5U0pL1Q9yl7x5aosZ0wmIIuT3P5MW_7rXsiB6Hc7unj5RFpud2_n7tkEDne1tg/exec";
const FRESH_MS = 3 * 60 * 60 * 1000;
const RETRY_MS = 5 * 60 * 1000;

/** 사본이 아직 쓸 만한지. 3시간이 안 됐어도 오늘 아침 수집(7시대, 8시대에 한 번 더 확인) 전에 받은 사본이면 새로 받는다.
 *  (그러지 않으면 9시 "새 공고" 알림이 어제 목록을 보고 그날 알림을 건너뛴다) */
function isFresh(at: number, now: number): boolean {
  if (now - at >= FRESH_MS) return false;
  const DAY = 86400_000, KST = 9 * 3600_000;
  const midnight = Math.floor((now + KST) / DAY) * DAY - KST;
  return ![8.25, 9.25].some((h) => { const t = midnight + h * 3600_000; return now >= t && at < t; });
}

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

// 같은 서버 안에서는 메모리 사본을 먼저 쓴다
let mem: { body: string; at: number } | null = null;
// 원본이 안 될 때 모든 사람이 매번 기다리지 않게, 실패하면 5분 동안은 사본을 바로 준다
let failedAt = 0;

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Allow-Headers": "apikey, authorization, x-client-info, content-type",
  "Content-Type": "application/json; charset=utf-8",
  // 브라우저·중간 캐시도 10분은 다시 묻지 않게
  "Cache-Control": "public, max-age=600",
};

async function fromSource(): Promise<string | null> {
  try {
    const r = await fetch(SOURCE, { redirect: "follow", signal: AbortSignal.timeout(12_000) });
    if (!r.ok) return null;
    const text = await r.text();
    const j = JSON.parse(text);
    if (!j || !Array.isArray(j.items) || !j.items.length) return null; // 모양이 이상하거나 비었으면 저장하지 않는다
    return text;
  } catch {
    return null;
  }
}

async function load(): Promise<string | null> {
  const now = Date.now();
  if (mem && (isFresh(mem.at, now) || now - failedAt < RETRY_MS)) return mem.body;
  const { data } = await db.from("moa_acts_cache").select("body, fetched_at").eq("id", 1).maybeSingle();
  const saved = data?.body ? { body: String(data.body), at: Date.parse(String(data.fetched_at)) } : null;
  if (saved && (isFresh(saved.at, now) || now - failedAt < RETRY_MS)) { mem = saved; return saved.body; }
  const fresh = await fromSource();
  if (fresh) {
    mem = { body: fresh, at: now };
    await db.from("moa_acts_cache").upsert({ id: 1, body: fresh, fetched_at: new Date(now).toISOString() });
    return fresh;
  }
  failedAt = now;
  if (saved) mem = saved;
  return saved?.body ?? mem?.body ?? null; // 원본이 안 되면 마지막 사본
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers });
  if (req.method !== "GET") return new Response(JSON.stringify({ error: "GET만 받아요." }), { status: 405, headers });
  try {
    const body = await load();
    if (!body) return new Response(JSON.stringify({ error: "공고를 불러오지 못했어요." }), { status: 502, headers: { ...headers, "Cache-Control": "no-store" } });
    return new Response(body, { headers });
  } catch (e) {
    console.error(e);
    return new Response(JSON.stringify({ error: "공고를 불러오지 못했어요." }), { status: 500, headers: { ...headers, "Cache-Control": "no-store" } });
  }
});
