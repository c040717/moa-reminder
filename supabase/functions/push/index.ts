// 모아 푸시 함수 (Supabase Edge Function "push")
//
// 아이폰·PC 브라우저(홈 화면에 추가한 웹앱)에 "웹 푸시" 알림을 보낸다.
//  - 새 팀 공지, 새 채팅: 보내는 쪽(웹·안드로이드 앱)이 notify를 부르면 그룹원에게 바로
//  - 마감 하루 전·1시간 전: 일정을 저장할 때 schedule로 예약 → 5분마다 tick이 보냄
//    (대외활동 일정은 3일 전에도)
//  - 관심 분야 새 공고: 매일 오전 9시 이후 첫 tick이 공고 풀에서 오늘 올라온 공고를 보고,
//    관심 분야(interests로 저장)가 맞는 사람에게 하루 한 번 보냄
//
// 인증: 헤더 x-moa-token = Firebase ID 토큰. 그룹 소속·멤버 목록은 그 토큰으로 Firestore를 읽어 확인한다
//       (Firestore 접근 규칙이 그대로 적용되므로 서버용 비밀 키가 필요 없다).
// 푸시용 VAPID 키는 처음 실행될 때 이 함수가 스스로 만들어 DB(moa_config)에 보관한다.
//
// 요청 POST { action, ... }
//   vapid                         → { publicKey }
//   subscribe   { subscription }  → 이 브라우저 구독 저장
//   unsubscribe { endpoint }
//   notify      { teamId, kind: "notice"|"chat", title, body }
//   schedule    { teamId, taskId, title, dueAt, shared }
//   cancel      { teamId, taskId }          (삭제·휴지통)
//   done        { teamId, taskId, done }    (내 완료 체크 → 내 마감 알림 끄기/켜기)
//   interests   { fields }                 (대외활동 관심 분야)
//   tick                                   (예약 실행용, 인증 없음: 이미 예약된 것만 보냄 + 하루 한 번 새 공고)

import { createRemoteJWKSet, jwtVerify } from "npm:jose@5.9.6";
import webpush from "npm:web-push@3.6.7";
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const PROJECT = "team-reminder-95157";
const FS = `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents`;
const ORIGINS = [
  "https://team-reminder-95157.web.app",
  "https://team-reminder-95157.firebaseapp.com",
  "http://localhost:5173",
];
// 대외활동 공고 풀 (Apps Script 웹 앱, 공개 읽기 전용 — web/config.js와 같은 주소)
const ACTS_URL = "https://script.google.com/macros/s/AKfycbwIL1_a5U0pL1Q9yl7x5aosZ0wmIIuT3P5MW_7rXsiB6Hc7unj5RFpud2_n7tkEDne1tg/exec";
const ACT_FIELDS = ["마케팅·콘텐츠", "금융·경제", "해커톤·개발", "디자인", "기자단·에디터", "공모전", "인턴", "봉사·사회공헌", "기타 활동", "인턴 제외", "인턴만"];
/** 이 사람이 고른 관심 분야(f)에 맞는 공고인지. "인턴 제외"·"인턴만"은 분야가 아니라 조건이다 (앱 2.21부터). */
const wantsAct = (f: string[], itemFields: string[]) => {
  const intern = itemFields.includes("인턴"), only = f.includes("인턴만");
  if ((intern && f.includes("인턴 제외")) || (!intern && only)) return false;
  const mine = f.filter((x) => x !== "인턴 제외" && x !== "인턴만");
  return mine.length ? itemFields.some((x) => mine.includes(x)) : only;
};
const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);
// 서버 키: 예전 프로젝트는 SUPABASE_SERVICE_ROLE_KEY, 새 키 체계는 SUPABASE_SECRET_KEYS(JSON)에 들어 있다
function serverKey(): string {
  const legacy = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  try {
    const keys = JSON.parse(Deno.env.get("SUPABASE_SECRET_KEYS") ?? "{}");
    const k = keys.default ?? Object.values(keys)[0];
    if (typeof k === "string" && k) return k;
  } catch { /* 새 키 없음 */ }
  return legacy ?? "";
}
const db = createClient(Deno.env.get("SUPABASE_URL")!, serverKey(), {
  auth: { persistSession: false },
});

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

// ───── Firestore (사용자 본인 토큰으로 읽기) ─────
// 그룹 소속은 teams/{id}/members/{uid} 문서로 확인한다 (접근 규칙과 같은 기준).
// 회원 정보(users)는 본인만 읽을 수 있어서, 그룹원 목록도 members 하위 문서에서 읽는다.

type Member = { uid: string; shown: boolean };

const okId = (s: unknown) => typeof s === "string" && /^[A-Za-z0-9_-]{1,64}$/.test(s);

/** 이 그룹의 멤버 전체 (요청한 사람이 멤버여야 읽힌다). shown=false면 그 그룹을 내 리마인더에서 뺀 사람. */
async function members(teamId: string, idToken: string): Promise<Member[]> {
  const out: Member[] = [];
  let pageToken = "";
  for (let i = 0; i < 10; i++) {
    const r = await fetch(`${FS}/teams/${teamId}/members?pageSize=300${pageToken ? `&pageToken=${pageToken}` : ""}`, {
      headers: { Authorization: `Bearer ${idToken}` },
    });
    if (!r.ok) break;
    const j = await r.json();
    for (const d of j.documents ?? []) out.push({ uid: String(d.name).split("/").pop()!, shown: d.fields?.shown?.booleanValue !== false });
    pageToken = j.nextPageToken ?? "";
    if (!pageToken) break;
  }
  return out;
}

async function requireMember(uid: string, idToken: string, teamId: string) {
  if (!okId(teamId)) throw new HttpError(400, "그룹이 없어요.");
  const r = await fetch(`${FS}/teams/${teamId}/members/${uid}`, { headers: { Authorization: `Bearer ${idToken}` } });
  if (!r.ok) throw new HttpError(403, "이 그룹에 속해 있지 않아요.");
}
// ───── 웹 푸시 ─────

async function vapid(): Promise<{ publicKey: string; privateKey: string }> {
  const read = async () => {
    const { data, error } = await db.from("moa_config").select("key,value").in("key", ["vapid_public", "vapid_private"]);
    if (error) throw new HttpError(500, `알림 저장소를 읽지 못했어요 (${error.code ?? error.message}).`);
    const m = new Map((data ?? []).map((r: any) => [r.key, r.value]));
    return m.get("vapid_public") && m.get("vapid_private") ? { publicKey: m.get("vapid_public")!, privateKey: m.get("vapid_private")! } : null;
  };
  let keys = await read();
  if (!keys) {
    const k = webpush.generateVAPIDKeys();
    const { error } = await db.from("moa_config").upsert(
      [{ key: "vapid_public", value: k.publicKey }, { key: "vapid_private", value: k.privateKey }],
      { onConflict: "key", ignoreDuplicates: true },
    );
    if (error) throw new HttpError(500, `알림 키를 저장하지 못했어요 (${error.code ?? error.message}).`);
    keys = await read();
  }
  if (!keys) throw new HttpError(500, "알림 키를 만들지 못했어요.");
  return keys;
}

const clip = (s: unknown, n: number) => String(s ?? "").slice(0, n);

async function sendTo(uids: string[], payload: Record<string, unknown>) {
  if (!uids.length) return 0;
  const keys = await vapid();
  webpush.setVapidDetails("https://team-reminder-95157.web.app", keys.publicKey, keys.privateKey);
  const { data: subs } = await db.from("moa_push_subs").select("endpoint,p256dh,auth").in("uid", uids);
  let sent = 0;
  await Promise.all((subs ?? []).map(async (s: any) => {
    try {
      await webpush.sendNotification({ endpoint: s.endpoint, keys: { p256dh: s.p256dh, auth: s.auth } }, JSON.stringify(payload), { TTL: 3600 });
      sent++;
    } catch (e: any) {
      // 구독이 없어졌으면(앱 삭제·권한 해제) 지운다
      if (e?.statusCode === 404 || e?.statusCode === 410) await db.from("moa_push_subs").delete().eq("endpoint", s.endpoint);
    }
  }));
  return sent;
}

const kst = (ms: number) => new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul", month: "long", day: "numeric", weekday: "short", hour: "2-digit", minute: "2-digit", hour12: false,
}).format(new Date(ms));

// ───── 동작 ─────

async function handle(req: Request, body: any): Promise<unknown> {
  const action = body?.action;

  if (action === "tick") return await tick();

  if (action === "vapid") return { publicKey: (await vapid()).publicKey };

  const { uid, idToken } = await verify(req);

  switch (action) {
    case "subscribe": {
      const s = body.subscription;
      if (!s?.endpoint || !s?.keys?.p256dh || !s?.keys?.auth) throw new HttpError(400, "구독 정보가 없어요.");
      if (!/^https:\/\//.test(s.endpoint)) throw new HttpError(400, "구독 주소가 이상해요.");
      await db.from("moa_push_subs").upsert({ endpoint: s.endpoint, uid, p256dh: s.keys.p256dh, auth: s.keys.auth }, { onConflict: "endpoint" });
      return { ok: true };
    }
    case "unsubscribe": {
      await db.from("moa_push_subs").delete().eq("endpoint", String(body.endpoint ?? "")).eq("uid", uid);
      return { ok: true };
    }
    case "notify": {
      await requireMember(uid, idToken, body.teamId);
      const kind = body.kind === "chat" ? "chat" : "notice";
      const all = await members(body.teamId, idToken);
      const to = all.filter((u) => u.uid !== uid && (kind === "chat" || u.shown)).map((u) => u.uid);
      const sent = await sendTo(to, {
        title: clip(body.title, 80), body: clip(body.body, 200),
        tab: kind === "chat" ? "chat" : "list", tag: `${kind}-${body.teamId}`,
      });
      return { sent };
    }
    case "schedule": {
      await requireMember(uid, idToken, body.teamId);
      const taskId = clip(body.taskId, 100), dueAt = Number(body.dueAt);
      if (!taskId || !Number.isFinite(dueAt)) throw new HttpError(400, "일정 정보가 없어요.");
      await db.from("moa_reminders").delete().eq("team_id", body.teamId).eq("task_id", taskId).eq("sent", false);
      const recipients = body.shared
        ? (await members(body.teamId, idToken)).filter((u) => u.shown).map((u) => u.uid)
        : [uid];
      if (!recipients.includes(uid) && !body.shared) recipients.push(uid);
      const title = clip(body.title, 80);
      const now = Date.now();
      const verb = body.category === "meeting" ? "시작" : "마감";
      const rows = [
        // 대외활동은 지원서 준비할 시간이 필요해서 3일 전에도
        ...(body.category === "activity" ? [{ kind: "3day", at: dueAt - 72 * 3600e3, head: `3일 뒤 ${verb}이에요` }] : []),
        { kind: "day", at: dueAt - 24 * 3600e3, head: `내일 ${verb}이에요` },
        { kind: "hour", at: dueAt - 3600e3, head: `1시간 뒤 ${verb}이에요` },
      ].filter((x) => x.at > now).map((x) => ({
        team_id: body.teamId, task_id: taskId, kind: x.kind, fire_at: new Date(x.at).toISOString(),
        title: x.head, body: `${title} · ${kst(dueAt)}`, recipients,
      }));
      if (rows.length) await db.from("moa_reminders").insert(rows);
      return { scheduled: rows.length };
    }
    case "cancel": {
      await requireMember(uid, idToken, body.teamId);
      await db.from("moa_reminders").delete().eq("team_id", body.teamId).eq("task_id", clip(body.taskId, 100)).eq("sent", false);
      return { ok: true };
    }
    case "done": {
      await requireMember(uid, idToken, body.teamId);
      const key = { team_id: body.teamId, task_id: clip(body.taskId, 100), uid };
      if (body.done) await db.from("moa_reminder_skip").upsert(key, { onConflict: "team_id,task_id,uid" });
      else await db.from("moa_reminder_skip").delete().match(key);
      return { ok: true };
    }
    case "interests": {
      const fields = (Array.isArray(body.fields) ? body.fields : []).filter((f: unknown) => ACT_FIELDS.includes(String(f)));
      if (fields.length) await db.from("moa_interests").upsert({ uid, fields, updated_at: new Date().toISOString() }, { onConflict: "uid" });
      else await db.from("moa_interests").delete().eq("uid", uid);
      return { ok: true };
    }
  }
  throw new HttpError(400, "알 수 없는 요청이에요.");
}

const BEFORE: Record<string, number> = { "3day": 72 * 3600e3, day: 24 * 3600e3, hour: 3600e3 };

/** 남은 시간을 말로: 50분 뒤, 1시간 뒤, 5시간 뒤, 내일, 3일 뒤 (앱과 같은 규칙). */
function leftText(ms: number): string {
  const min = Math.ceil(ms / 60e3), hours = Math.round(ms / 3600e3);
  if (min < 55) return `${min}분 뒤`;
  if (hours < 20) return `${hours}시간 뒤`;
  if (hours < 36) return "내일";
  return `${Math.round(ms / 86400e3)}일 뒤`;
}

/** 시각이 된 마감 알림을 보낸다 (완료 체크한 사람은 빼고). 너무 오래 밀린 건 보내지 않는다. */
async function tick() {
  const now = new Date();
  const { data: due } = await db.from("moa_reminders").select("*")
    .eq("sent", false).lte("fire_at", now.toISOString()).gte("fire_at", new Date(now.getTime() - 2 * 3600e3).toISOString()).limit(200);
  let sent = 0;
  for (const r of due ?? []) {
    await db.from("moa_reminders").update({ sent: true }).eq("id", r.id);
    // 늦게 보내게 됐으면 실제로 남은 시간으로 고쳐 쓰고, 이미 지났으면 보내지 않는다
    const dueAt = new Date(r.fire_at).getTime() + (BEFORE[r.kind] ?? 3600e3);
    const left = dueAt - now.getTime();
    if (left <= 0) continue;
    const title = String(r.title).replace(/^(3일 뒤|내일|1시간 뒤)/, leftText(left));
    const { data: skip } = await db.from("moa_reminder_skip").select("uid").eq("team_id", r.team_id).eq("task_id", r.task_id);
    const skipped = new Set((skip ?? []).map((s: any) => s.uid));
    sent += await sendTo((r.recipients ?? []).filter((u: string) => !skipped.has(u)), {
      title, body: r.body, tab: "list", tag: `due-${r.task_id}-${r.kind}`,
    });
  }
  // 정리: 지난 알림, 오래 밀려 못 보낸 알림
  await db.from("moa_reminders").delete().lt("fire_at", new Date(now.getTime() - 7 * 86400e3).toISOString());
  await db.from("moa_reminders").update({ sent: true }).eq("sent", false).lt("fire_at", new Date(now.getTime() - 2 * 3600e3).toISOString());
  const acts = await newActs().catch((e) => { console.error("acts", e); return { error: true }; });
  return { due: due?.length ?? 0, sent, acts };
}

/**
 * 관심 분야 새 공고: 한국 시간 오전 9시 이후 하루 한 번.
 * 공고 풀에서 오늘 추가된 공고(addedAt = 오늘)를 골라, 웹 알림을 켠 사람 중 관심 분야가 맞는 사람에게 보낸다.
 * (공고는 매일 7시에 모이고 8시에 한 번 더 확인된다. 안드로이드 앱은 폰에서 같은 방식으로 직접 확인한다)
 */
async function newActs() {
  const kstNow = new Date(Date.now() + 9 * 3600e3);
  if (kstNow.getUTCHours() < 9) return { skipped: "before9" };
  const today = kstNow.toISOString().slice(0, 10);
  const { data: last } = await db.from("moa_config").select("value").eq("key", "acts_day").maybeSingle();
  if (last?.value === today) return { skipped: "done" };

  const r = await fetch(ACTS_URL, { redirect: "follow" });
  if (!r.ok) throw new Error(`acts ${r.status}`);
  const pool = await r.json();
  const items: any[] = pool?.items ?? [];
  // 오늘 수집이 아직이면 조금 뒤에 다시 (정오까지). 어제 목록을 보고 오늘 몫을 끝내지 않게
  const collected = Date.parse(pool?.collectedAt ?? "");
  const collectedDay = collected ? new Date(collected + 9 * 3600e3).toISOString().slice(0, 10) : today;
  if (collectedDay !== today && kstNow.getUTCHours() < 12) return { skipped: "notCollected" };
  // 오늘 몫은 이걸로 끝 (공고가 없어도). 실패하면 위에서 throw → 다음 tick에서 다시
  await db.from("moa_config").upsert({ key: "acts_day", value: today }, { onConflict: "key" });
  const fresh = items.filter((it) => it?.addedAt === today && typeof it.title === "string");
  if (!fresh.length) return { fresh: 0 };

  // 웹 알림을 켠 사람만 (구독이 있는 uid)
  const { data: subs } = await db.from("moa_push_subs").select("uid");
  const uids = [...new Set((subs ?? []).map((s: any) => s.uid))];
  if (!uids.length) return { fresh: fresh.length, sent: 0 };
  const { data: people } = await db.from("moa_interests").select("uid,fields").in("uid", uids);
  let sent = 0;
  for (const p of people ?? []) {
    const mine = fresh.filter((it) => wantsAct(p.fields ?? [], it.fields ?? []));
    if (!mine.length) continue;
    sent += await sendTo([p.uid], {
      title: `관심 분야 새 공고 ${mine.length}건`,
      body: clip(mine.length === 1 ? mine[0].title : `${mine[0].title} 외 ${mine.length - 1}건`, 200),
      tab: "acts", tag: `acts-${today}`,
    });
  }
  return { fresh: fresh.length, sent };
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
    const message = e instanceof HttpError ? e.message : "문제가 생겼어요. 잠시 뒤 다시 시도해 주세요.";
    if (!(e instanceof HttpError)) console.error(e);
    return Response.json({ error: message }, { status, headers: h });
  }
});
