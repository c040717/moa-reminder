// 대외활동 매일 점검: 앱·웹이 실제로 받는 목록을 밖에서 확인한다 (GitHub Actions가 매일 10시쯤 실행).
// 이상하면 실패로 끝나고, GitHub가 저장소 주인에게 실패 메일을 보낸다.
const URL_ = process.env.ACTS_URL || "https://hmsgclgjmbtwsuruqakt.supabase.co/functions/v1/acts";
const LIMIT_H = 27; // 매일 7시대 수집 → 다음 날 점검까지 27시간을 넘으면 하루를 건너뛴 것

export function problems(pool, now = Date.now()) {
  const out = [];
  const items = Array.isArray(pool?.items) ? pool.items : [];
  if (items.length < 300) out.push(`공고가 ${items.length}개뿐이에요 (보통 1,000개 안팎).`);
  const at = Date.parse(pool?.collectedAt || "");
  if (!at) out.push("마지막 수집 시각이 없어요.");
  else if (now - at > LIMIT_H * 3600e3) out.push(`마지막 수집이 ${Math.round((now - at) / 3600e3)}시간 전이에요.`);
  for (const p of pool?.collect?.problems || []) out.push(p);
  // 아침마다 사이트와 맞추는 일(수정 반영·내려간 공고 숨기기)이 돌았는지
  const sync = pool?.collect?.sync;
  if (!sync) out.push("공고를 사이트와 맞춘 기록이 없어요.");
  else {
    if (!sync.done && sync.runs >= 5) out.push("공고 맞추기를 끝까지 못 했어요.");
    if (sync.unread > 10) out.push(`맞추는 중에 못 읽은 공고·목록이 ${sync.unread}개예요.`);
  }
  // 새 공고가 나흘째 없으면 수집은 돌아도 게시가 막힌 것 (주말·연휴 사흘은 정상)
  const newest = items.reduce((m, x) => ((x.addedAt || "") > m ? x.addedAt : m), "");
  if (newest && now - Date.parse(`${newest}T00:00:00+09:00`) > 5 * 86400e3) out.push(`가장 새 공고가 ${newest}에 들어온 거예요.`);
  return out;
}

if (process.argv[1]?.endsWith("check-acts.mjs")) {
  let bad;
  try {
    const r = await fetch(URL_, { signal: AbortSignal.timeout(40_000) });
    bad = r.ok ? problems(await r.json()) : [`목록 주소가 ${r.status}로 답했어요.`];
  } catch (e) { bad = [`목록을 받지 못했어요: ${e.message}`]; }
  console.log(bad.length ? "대외활동 점검 이상\n- " + bad.join("\n- ") : "대외활동 점검 정상");
  process.exitCode = bad.length ? 1 : 0;
}
