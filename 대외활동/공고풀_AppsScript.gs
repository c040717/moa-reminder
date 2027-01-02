/**
 * 모아 대외활동 공고 풀 — 앱·웹이 읽어 가는 "목록 내보내기" (읽기 전용)
 *
 * 붙이는 곳: '모아 공고 풀' 구글 시트 → 확장 프로그램 → Apps Script
 * 배포: 배포 → 새 배포 → 유형 "웹 앱" → 실행: 나 / 액세스 권한: 모든 사용자 → 배포
 *       → 나오는 "웹 앱 URL"(https://script.google.com/macros/s/…/exec)을 모아에 넣는다
 *
 * 시트 탭 이름: '공고 풀', 1행 머리글
 *   A 공고명 | B 기관 | C 분야 | D 마감일 | E 링크 | F 지원 방법 | G 활동 기간 | H 대상 | I 게시 | J 추가일
 *   - C 분야: 아래 FIELDS 이름 중 하나 이상, 쉼표로 구분 (예: "마케팅·콘텐츠, 기자단")
 *   - D 마감일: YYYY-MM-DD (날짜 칸이어도 됨). '상시'면 상시 모집, '확인 필요'면 앱에 안 보임
 *   - I 게시: 'N'이면 숨김 (검수 전이거나 잘못된 공고). 비어 있거나 'Y'면 보임
 *   - J 추가일: YYYY-MM-DD. 앱에서 "새 공고" 표시에 씀 (비우면 오늘로 봄)
 *
 * 이 코드는 시트를 읽기만 한다. 메일·캘린더·시트 쓰기·AI 호출 없음.
 * 개인 열(맞는 경험, 근거 파일 등)은 이 시트에 넣지 말 것 — 누구나 볼 수 있는 목록이다.
 */
const POOL = {
  // 시트에 붙인 스크립트면 비워 둬도 된다. 따로 만든 스크립트(script.google.com)면 시트 주소의 /d/ 뒤 ID
  SHEET_ID: '1IrSeeQn3BjBJtw3NMKFq_pJfzUNz6JV_ERambWnLuEE',
  SHEET_NAME: '공고 풀',
  TIMEZONE: 'Asia/Seoul',
  CACHE_SECONDS: 600, // 10분 동안 같은 결과를 돌려준다 (시트를 고치면 최대 10분 뒤 반영)
  // 앱의 관심 분야 칩과 같은 이름. 새 분야를 만들면 앱에도 같이 추가해야 한다
  FIELDS: ['마케팅·콘텐츠', '금융·경제', '해커톤·개발', '디자인', '기자단·에디터', '공모전', '인턴', '봉사·사회공헌', '기타 활동'],
};

/** 앱·웹이 부르는 주소. ?nocache=1 이면 캐시 없이 바로 읽는다(시트 고친 직후 확인용). */
function doGet(e) {
  const noCache = e && e.parameter && e.parameter.nocache === '1';
  const cache = CacheService.getScriptCache();
  let json = noCache ? null : cache.get('pool');
  if (!json) {
    const h = readHealth_(); // 마지막 수집 기록: acts 함수·알림·매일 점검(GitHub Actions)이 본다
    json = JSON.stringify({ updatedAt: new Date().toISOString(), collectedAt: h.at || '', collect: h, items: readPool_() });
    // 캐시 한 칸은 100KB까지. 넘으면 캐시 없이 돌려준다
    if (json.length < 100000) cache.put('pool', json, POOL.CACHE_SECONDS);
  }
  return ContentService.createTextOutput(json).setMimeType(ContentService.MimeType.JSON);
}

/** 처음 한 번: '공고 풀' 탭 1행에 머리글을 쓰고 고정한다 (이미 있으면 덮어씀, 2행 아래는 그대로). */
function setupSheet() {
  const ss = book_();
  const sheet = ss.getSheetByName(POOL.SHEET_NAME) || ss.insertSheet(POOL.SHEET_NAME);
  const head = ['공고명', '기관', '분야', '마감일', '링크', '지원 방법', '활동 기간', '대상', '게시', '추가일', '확인 메모', '조회수', '스크랩수', '지역', '기관 유형', '인턴 종류', '확인일'];
  sheet.getRange(1, 1, 1, head.length).setValues([head]).setFontWeight('bold');
  sheet.setFrozenRows(1);
  // 마감일·추가일은 글자 그대로 두어 날짜 자동 변환을 막는다 (YYYY-MM-DD)
  sheet.getRange('D:D').setNumberFormat('@');
  sheet.getRange('J:J').setNumberFormat('@');
  sheet.getRange('Q:Q').setNumberFormat('@');
  Logger.log('머리글을 넣었어요.');
}

/**
 * 관리자용: 원문과 대조를 마친 뒤 실행. 지금 'N'인 줄을 전부 'Y'(게시)로 바꾼다.
 * 대조하지 않은 줄이 섞여 있으면 실행하지 말고 시트에서 그 줄만 직접 고칠 것.
 */
function publishChecked() {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  const last = sheet.getLastRow();
  if (last < 2) return;
  const range = sheet.getRange(2, 9, last - 1, 1);
  const vals = range.getValues();
  let n = 0;
  vals.forEach((r) => { if (String(r[0]).trim().toUpperCase() === 'N') { r[0] = 'Y'; n++; } });
  range.setValues(vals);
  CacheService.getScriptCache().remove('pool'); // 앱에 바로 보이게 캐시 비움
  Logger.log(`게시로 바꾼 줄: ${n}개`);
}

/** 관리자용: 대조를 마친 줄 번호만 'Y'로. 편집기에서 publishRows([17, 19, 20]) 처럼 부르는 함수를 잠깐 만들어 실행. */
function publishRows(rows) {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  rows.forEach((r) => { if (r >= 2) sheet.getRange(r, 9).setValue('Y'); });
  CacheService.getScriptCache().remove('pool');
  Logger.log(`게시로 바꾼 줄: ${rows.join(', ')}`);
}

// ───────────── 자동 대조 (AI 없음, 구글 무료 한도) ─────────────
// 게시가 'N'인 줄마다 공고 링크를 열어, 시트의 마감일이 그 페이지에 그대로 적혀 있으면 'Y'로 게시한다.
// 상시 모집이면 페이지에 '상시'가 있는지 본다. 확인 못 한 줄은 'N' 그대로 두고 K열 '확인 메모'에 이유를 남긴다.
// (자바스크립트로만 내용을 그리는 채용 페이지, 신청 폼 링크, 마감일이 이미지에만 있는 공고는 사람이 확인)

/** 지금 바로 한 번 대조. 편집기에서 실행하거나 매일 8시 트리거가 부른다. */
function autoVerify() { return morningCheck_(); }

/** 게시 'N'인 줄을 원문과 대조한다. */
function verifyRows_() {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  const last = sheet.getLastRow();
  if (last < 2) return;
  if (!String(sheet.getRange(1, 11).getValue()).trim()) sheet.getRange(1, 11).setValue('확인 메모').setFontWeight('bold');
  const rows = sheet.getRange(2, 1, last - 1, 11).getValues();
  const today = Utilities.formatDate(new Date(), POOL.TIMEZONE, 'yyyy-MM-dd');
  let ok = 0, fail = 0, blocked = 0;
  const started = Date.now();
  rows.forEach((r, i) => {
    if (Date.now() - started > 3.5 * 60 * 1000) return; // 수집까지 합쳐 6분 제한. 남은 줄은 8시 대조 때
    if (blocked >= 5) return; // 사이트가 연달아 거절하면 멈춘다 (더 두드리면 오래 막힌다)
    const row = i + 2;
    if (!String(r[0] || '').trim()) return;
    if (String(r[8] || '').trim().toUpperCase() !== 'N') return; // 이미 게시했거나 다른 표시
    const note = (msg) => sheet.getRange(row, 11).setValue(`${today} ${msg}`);
    const link = String(r[4] || '').trim();
    const always = String(r[3] || '').trim() === '상시';
    const d = normDate_(r[3]);
    if (!/^https?:\/\//.test(link)) { note('자동 확인 실패: 링크 없음'); fail++; return; }
    if (!d && !always) { note('자동 확인 실패: 마감일이 날짜가 아님'); fail++; return; }
    if (d && d < today) { if (!/마감 지남/.test(String(r[10] || ''))) note('마감 지남'); return; }
    Utilities.sleep(700); // 쉬지 않고 읽으면 링커리어가 500 오류로 막는다
    const html = fetchText_(link);
    if (!html) { blocked++; note('자동 확인 실패: 페이지를 열 수 없음(다음에 다시 시도)'); fail++; return; }
    blocked = 0;
    const info = linkareerInfo_(html, link); // 어차피 연 페이지라 지역·기관 유형도 같이 적어 둔다
    if (info) { // 상세 페이지에는 조회수가 없다. 지역부터 적고, 목록에서 읽은 조회수는 건드리지 않는다
      sheet.getRange(row, 14, 1, 3).setValues([[info.regions, info.orgType, info.intern]]);
    }
    const found = always ? SSGSAG.ROLLING.test(html)
      : datePatterns_(d).some((p) => html.indexOf(p) >= 0) || linkareerClose_(html, link) === d;
    if (found) {
      sheet.getRange(row, 9).setValue('Y');
      note(always ? '자동 확인: 페이지에 상시 모집 있음 → 게시' : '자동 확인: 페이지에 같은 마감일 있음 → 게시');
      ok++;
    } else {
      note('자동 확인 실패: 페이지에서 마감일을 못 찾음(사람 확인 필요)');
      fail++;
    }
  });
  CacheService.getScriptCache().remove('pool');
  Logger.log(`자동 대조: 게시 ${ok}건, 확인 필요 ${fail}건`);
  return { ok, fail, blocked: blocked >= 5 };
}

/** 링커리어 공고 페이지의 정리된 데이터에 적힌 마감일 (화면에 날짜가 글자로 없는 공고가 있다). 없으면 ''. */
function linkareerClose_(html, link) {
  const id = (String(link).match(/linkareer\.com\/activity\/(\d+)/) || [])[1];
  const m = id && html.match(/<script id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/);
  if (!m) return '';
  const a = activitiesIn_(m[1])[id];
  return a && a.close ? Utilities.formatDate(new Date(a.close), POOL.TIMEZONE, 'yyyy-MM-dd') : '';
}

/** 링커리어 공고 페이지의 지역·기관 유형·인턴 종류. 링커리어가 아니면 null. */
function linkareerInfo_(html, link) {
  const id = (String(link).match(/linkareer\.com\/activity\/(\d+)/) || [])[1];
  const m = id && html.match(/<script id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/);
  return (m && activitiesIn_(m[1])[id]) || null;
}

/** 매일 아침 8시: 못 끝낸 대조를 마저 하고, 공고를 지금 사이트와 맞춘다. (트리거는 그대로 autoVerify) */
function morningCheck_() {
  const started = Date.now();
  const result = verifyRows_();
  try { syncSites_(started + 5 * 60 * 1000); } catch (e) { // 실패해도 공고는 그대로. 기록에 남겨 매일 점검이 알린다
    const h = readHealth_();
    h.problems = (h.problems || []).concat('공고 맞추기 실패 ' + String(e).slice(0, 150));
    saveHealth_(h);
  }
  return result;
}

// ───────────── 매일 맞추기: 수정된 공고 반영 + 사라진 공고 숨기기 (2027-01-02부터) ─────────────
// 1) 링커리어·슥삭 목록을 끝까지 읽어, 이미 있는 공고의 제목·기관·마감일·조회수를 지금 값으로 고친다.
// 2) 목록에 없는 공고만 하나씩 열어 본다. 지워졌거나 사이트가 내렸으면 '게시' 칸을 '내려감'으로 바꿔 숨기고,
//    마감일이 앞당겨졌으면 그 날짜로 고친다(지난 날짜면 앱에서 저절로 빠진다). 다시 올라오면 되살린다.
// 한 번에 6분까지만 돌 수 있어, 남으면 1분 뒤에 이어서 도는 트리거(continueSync)를 스스로 만든다.

const SYNC = {
  GONE: '내려감',
  MAX_RUNS: 5,          // 하루에 이어서 도는 최대 횟수
  LISTS: [['lk', 0], ['lk', 1], ['lk', 2], ['ss', 0], ['ss', 1], ['ss', 2]],
};

function todayStr_() { return Utilities.formatDate(new Date(), POOL.TIMEZONE, 'yyyy-MM-dd'); }

/** 오늘 어디까지 맞췄는지. 날이 바뀌면 처음부터. */
function syncState_() {
  let s = {};
  try { s = JSON.parse(PropertiesService.getScriptProperties().getProperty('syncState') || '{}'); } catch (e) { /* 처음 */ }
  return s.day === todayStr_() ? s : { day: todayStr_(), list: 0, page: 1, runs: 0, done: false, updated: 0, closed: 0, gone: 0, back: 0, unread: 0 };
}

/** until(밀리초)까지 맞춘다. 남으면 이어서 돌게 예약하고, 끝나면 기록을 남긴다. */
function syncSites_(until) {
  const lock = LockService.getScriptLock();
  if (!lock.tryLock(1000)) return null; // 이미 다른 실행이 맞추는 중
  try {
    const s = syncState_();
    if (s.done || s.runs >= SYNC.MAX_RUNS) { clearContinue_(); return s; }
    s.runs++;
    if (s.list < SYNC.LISTS.length) applySeen_(readLists_(s, until - 20000), s); // 20초는 시트에 쓰는 시간
    if (s.list >= SYNC.LISTS.length) s.done = checkMissing_(s, until - 20000);
    PropertiesService.getScriptProperties().setProperty('syncState', JSON.stringify(s));
    CacheService.getScriptCache().remove('pool');
    clearContinue_();
    if (!s.done && s.runs < SYNC.MAX_RUNS) ScriptApp.newTrigger('continueSync').timeBased().after(60 * 1000).create();
    const h = readHealth_();
    h.sync = s;
    saveHealth_(h);
    Logger.log('맞추기: ' + JSON.stringify(s));
    return s;
  } finally { lock.releaseLock(); }
}

/** 이어서 맞추기 (스스로 만든 1회용 트리거가 부른다). 편집기에서 직접 실행해도 된다. */
function continueSync() { syncSites_(Date.now() + 5 * 60 * 1000); }

/** 처음부터 다시 맞추기. 편집기에서 실행. */
function syncNow() {
  PropertiesService.getScriptProperties().deleteProperty('syncState');
  continueSync();
}

function clearContinue_() {
  ScriptApp.getProjectTriggers().filter((t) => t.getHandlerFunction() === 'continueSync').forEach((t) => ScriptApp.deleteTrigger(t));
}

/** 목록을 멈춘 자리부터 읽는다. { 공고 열쇠: 지금 값 } */
function readLists_(s, until) {
  const got = {};
  let fails = 0;
  while (Date.now() < until && s.list < SYNC.LISTS.length) {
    const [site, n] = SYNC.LISTS[s.list];
    let count = null, last = false;
    if (site === 'lk') {
      const items = linkareerList_(`https://linkareer.com/list/${LINKAREER.LISTS[n][0]}` + (s.page > 1 ? `?page=${s.page}` : ''));
      if (items) {
        count = items.length;
        items.forEach((a) => { got['lk' + a.id] = fromLinkareer_(a); });
        last = count < 10 || s.page >= 90; // 마지막 쪽을 넘으면 비어 있다
      }
    } else {
      const data = ssgsagList_(SSGSAG.LISTS[n][0], s.page);
      if (data) {
        count = data.items.length;
        data.items.forEach((a) => { got['ss' + a.posterIdx] = fromSsgsag_(a); });
        last = !count || s.page * 10 >= data.total || s.page >= 60;
      }
    }
    if (count === null) { // 막혔으면 쉬었다 같은 쪽을 다시. 계속 막히면 그 목록은 건너뛴다
      if (++fails % 3 === 0) { s.list++; s.page = 1; s.unread++; }
      Utilities.sleep(5000);
      continue;
    }
    fails = 0;
    if (last) { s.list++; s.page = 1; } else s.page++;
    Utilities.sleep(900);
  }
  return got;
}

function fromLinkareer_(a) {
  return {
    title: a.title.slice(0, 120), org: String(a.org || '').slice(0, 60),
    end: a.close ? Utilities.formatDate(new Date(a.close), POOL.TIMEZONE, 'yyyy-MM-dd') : '',
    views: a.views, scraps: a.scraps, region: a.regions,
  };
}

function fromSsgsag_(a) {
  const org = ssgsagOrg_(a);
  const end = String(a.posterEndDate || '').slice(0, 10);
  return {
    title: ssgsagTitle_(a.posterName, org).slice(0, 120), org: org.slice(0, 60),
    end: /^\d{4}-\d{2}-\d{2}$/.test(end) ? end : '', rolling: SSGSAG.ROLLING.test(String(a.period || '')),
    views: Number(a.detailShowNum) || 0, scraps: Number(a.saveNum) || 0, region: String(a.regionName || '').trim().slice(0, 40),
  };
}

/** 링크 → 공고 열쇠. 링커리어·슥삭이 아니면 ''. */
function siteKey_(link) {
  const m = String(link).match(/linkareer\.com\/activity\/(\d+)|ssgsag\.kr\/posters\/(\d+)/);
  return m ? (m[1] ? 'lk' + m[1] : 'ss' + m[2]) : '';
}

/** 시트에 쓸 글자. 맨 앞 작은따옴표나 등호는 시트가 먹거나 수식으로 읽으므로 막는다. */
function cell_(v) { return /^[=+']/.test(String(v)) ? "'" + v : v; }
const sameText_ = (a, b) => String(a).replace(/\s+/g, ' ').trim() === String(b).replace(/\s+/g, ' ').trim();

/** 한 줄을 지금 값으로 고친다 (바뀐 칸만). 바뀐 내용을 글로 돌려주고, 없으면 ''. */
function updateRow_(sheet, row, r, now, today) {
  const changes = [];
  if (now.title && !sameText_(r[0], now.title) && !sameText_("'" + r[0], now.title)) { // 시트가 맨 앞 따옴표를 먹은 것은 바뀐 게 아니다
    sheet.getRange(row, 1).setValue(cell_(now.title));
    changes.push('제목');
  }
  if (now.org && !sameText_(r[1], now.org)) { sheet.getRange(row, 2).setValue(cell_(now.org)); changes.push('기관'); }
  if (now.end) {
    const always = String(r[3]).trim() === '상시';
    const old = always ? '상시' : normDate_(r[3]) || '';
    // 상시 공고는 사이트에 먼 날짜가 적혀 있다. 그 날짜가 지났거나(마감) 상시 표시가 사라졌을 때만 바꾼다
    const keep = always && now.end >= today && (now.rolling || daysBetween_(today, now.end) > 60);
    if (!keep && old !== now.end) { sheet.getRange(row, 4).setValue(now.end); changes.push(`마감 ${old || '없음'} → ${now.end}`); }
  }
  if (changes.length) sheet.getRange(row, 11).setValue(`${today} 수정 반영: ${changes.join(', ')}`);
  return changes.join(', ');
}

/** 목록에서 본 공고를 시트에 반영한다. */
function applySeen_(got, s) {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  const last = sheet.getLastRow();
  if (last < 2) return;
  const today = todayStr_();
  const rows = sheet.getRange(2, 1, last - 1, 17).getValues();
  const stats = rows.map((r) => [r[11], r[12], r[13]]);
  const seen = rows.map((r) => [normDate_(r[16]) || '']);
  let hit = 0;
  rows.forEach((r, i) => {
    const now = got[siteKey_(r[4])];
    if (!now) return;
    hit++;
    stats[i] = [now.views || r[11], now.scraps || r[12], now.region || r[13]];
    seen[i] = [today];
    if (updateRow_(sheet, i + 2, r, now, today)) s.updated++;
    if (String(r[8]).trim() === SYNC.GONE) { sheet.getRange(i + 2, 9).setValue('Y'); s.back++; }
  });
  relink_(sheet, rows, seen, got, today, s);
  if (!hit && !s.back) return;
  sheet.getRange(2, 12, stats.length, 3).setValues(stats);
  sheet.getRange(2, 17, seen.length, 1).setValues(seen);
}

/** 지워진 공고와 제목이 똑같은 공고가 새 주소로 있으면 링크를 그쪽으로 바꾼다 (같은 공고를 다시 올린 경우). */
function relink_(sheet, rows, seen, got, today, s) {
  const have = new Set(rows.map((r) => siteKey_(r[4])));
  const byTitle = {};
  Object.keys(got).forEach((k) => { if (!have.has(k) && (!got[k].end || got[k].end >= today)) byTitle[k.slice(0, 2) + normTitle_(got[k].title)] = k; });
  let tries = 0;
  rows.forEach((r, i) => {
    const key = siteKey_(r[4]);
    const other = key && byTitle[key.slice(0, 2) + normTitle_(r[0])];
    const status = String(r[8]).trim();
    // 오늘 이미 본 공고는 넘어가되, 숨긴 공고는 같은 날 다시 돌려도 새 주소를 찾아본다
    if (!other || got[key] || (seen[i][0] === today && status !== SYNC.GONE) || status.toUpperCase() === 'N') return;
    if ((normDate_(r[3]) || '9999') < today) return; // 이미 마감된 옛 공고까지 확인하면 아래 횟수를 다 써 버린다
    if (++tries > 15) return;
    Utilities.sleep(800);
    if ((lookUp_(key, r[4]) || {}).state !== 'gone') return; // 아직 살아 있는 공고면 그대로
    const link = (key.slice(0, 2) === 'lk' ? 'https://linkareer.com/activity/' : 'https://www.ssgsag.kr/posters/') + other.slice(2);
    sheet.getRange(i + 2, 5).setValue(link);
    updateRow_(sheet, i + 2, r, got[other], today);
    sheet.getRange(i + 2, 9).setValue('Y');
    sheet.getRange(i + 2, 11).setValue(`${today} 다시 올라온 공고로 링크 바꿈`);
    delete byTitle[key.slice(0, 2) + normTitle_(r[0])];
    seen[i] = [today];
    s.back++;
  });
}

/** 오늘 목록에서 못 본 공고를 하나씩 열어 본다. 다 봤으면 true. */
function checkMissing_(s, until) {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  const last = sheet.getLastRow();
  if (last < 2) return true;
  const today = todayStr_();
  const rows = sheet.getRange(2, 1, last - 1, 17).getValues();
  const alive = {}; // 오늘 목록에서 본 공고: 사이트가 멀쩡한지 확인하는 기준
  const todo = [];
  rows.forEach((r, i) => {
    const key = siteKey_(r[4]), status = String(r[8]).trim();
    if (!key || status.toUpperCase() === 'N') return;
    if (normDate_(r[16]) === today) { if (status !== SYNC.GONE && !alive[key.slice(0, 2)]) alive[key.slice(0, 2)] = { key, link: r[4] }; return; }
    const d = normDate_(r[3]);
    if (d && d < today) return; // 이미 지난 공고
    todo.push({ r, row: i + 2, key });
  });
  // 살아 있는 공고까지 안 열리면 사이트가 이상한 것이다. 그럴 때는 아무것도 숨기지 않는다
  const siteOk = {};
  ['lk', 'ss'].forEach((site) => { siteOk[site] = !!alive[site] && (lookUp_(alive[site].key, alive[site].link) || {}).state === 'open'; });
  if (todo.some((t) => !siteOk[t.key.slice(0, 2)])) s.unread++;
  let fails = 0;
  for (const t of todo) {
    if (!siteOk[t.key.slice(0, 2)]) continue;
    if (Date.now() > until) return false;
    Utilities.sleep(800);
    const now = lookUp_(t.key, t.r[4]);
    if (!now) { s.unread++; if (++fails >= 5) return true; Utilities.sleep(4000); continue; } // 못 읽은 공고는 그대로 두고 내일 다시
    fails = 0;
    const hidden = String(t.r[8]).trim() === SYNC.GONE;
    if (now.state === 'gone') {
      if (!hidden) { sheet.getRange(t.row, 9).setValue(SYNC.GONE); sheet.getRange(t.row, 11).setValue(`${today} 사이트에서 내려감 → 숨김`); s.gone++; }
    } else {
      if (updateRow_(sheet, t.row, t.r, now, today)) { s.updated++; if (now.end && now.end < today) s.closed++; }
      if (hidden) { sheet.getRange(t.row, 9).setValue('Y'); s.back++; }
    }
    sheet.getRange(t.row, 17).setValue(today);
  }
  return true;
}

/** 공고 하나를 열어 본다. { state: 'open'|'gone', … }, 못 읽었으면 null. */
function lookUp_(key, link) {
  let res;
  try {
    res = UrlFetchApp.fetch(String(link).trim(), {
      muteHttpExceptions: true, followRedirects: false,
      headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)' },
    });
  } catch (e) { return null; }
  const code = res.getResponseCode();
  if (code === 404 || code === 410) return { state: 'gone' };
  if (code >= 300 && code < 400) { // 지워진 링커리어 공고는 첫 화면으로 넘긴다
    const h = res.getHeaders();
    const to = String(h.Location || h.location || '');
    return /^(https?:\/\/(www\.)?linkareer\.com)?\/?$/.test(to) && to ? { state: 'gone' } : null;
  }
  if (code !== 200) return null;
  const html = res.getContentText('UTF-8');
  if (key.slice(0, 2) === 'lk') {
    const a = linkareerInfo_(html, link);
    if (!a) return null;
    if (a.status === 'REJECTED') return { state: 'gone' }; // 페이지는 열리지만 링커리어가 목록에서 내린 공고
    return Object.assign({ state: 'open' }, fromLinkareer_(a));
  }
  // 슥삭: 화면에 적힌 '마감 2026.12.24'를 읽는다 (제목·기관은 목록에서만 맞춘다)
  const text = html.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>/g, '').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ');
  const m = text.match(/마감 (\d{4})\.(\d{2})\.(\d{2}) \(/);
  return m ? { state: 'open', end: `${m[1]}-${m[2]}-${m[3]}`, rolling: SSGSAG.ROLLING.test(text) } : null;
}

/** 매일 아침 8시에 autoVerify가 돌게 한다 (여러 번 눌러도 하나만 남음). */
function installAutoVerifyTrigger() {
  ScriptApp.getProjectTriggers()
    .filter((t) => t.getHandlerFunction() === 'autoVerify')
    .forEach((t) => ScriptApp.deleteTrigger(t));
  ScriptApp.newTrigger('autoVerify').timeBased().everyDays(1).atHour(8).inTimezone(POOL.TIMEZONE).create();
  Logger.log('매일 오전 8시 자동 대조를 설치했어요.');
}

function fetchText_(url) {
  try {
    const res = UrlFetchApp.fetch(url, {
      muteHttpExceptions: true, followRedirects: true,
      headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)' },
    });
    if (res.getResponseCode() >= 400) return '';
    return res.getContentText('UTF-8');
  } catch (e) {
    return '';
  }
}

/** 2026-12-13 → 페이지에 흔히 적히는 모양들 (연도가 들어간 것만 — 다른 날짜와 헷갈리지 않게) */
function datePatterns_(d) {
  const [y, m, day] = d.split('-');
  const mi = String(Number(m)), di = String(Number(day));
  return [
    `${y}-${m}-${day}`, `${y}.${m}.${day}`, `${y}. ${m}. ${day}`, `${y}/${m}/${day}`,
    `${y.slice(2)}.${m}.${day}`, `${y}.${mi}.${di}`, `${y}년 ${mi}월 ${di}일`, `${y}년 ${m}월 ${day}일`,
  ];
}

// ───────────── 자동 수집 (링커리어 목록, AI 없음) ─────────────
// 매일 링커리어 대외활동·공모전·인턴 목록 앞쪽 페이지를 읽어 새 공고를 '공고 풀' 맨 아래에 게시 'N'으로 추가하고,
// 바로 autoVerify로 원문 마감일을 확인해 'Y'로 게시한다. (목록 페이지 안의 정리된 데이터 __NEXT_DATA__만 읽음)
// robots.txt: 링커리어는 /list, /activity 수집 허용. 하루 9페이지 + 새 공고 상세만 천천히 읽는다.
// 가져오는 것: 제목·기관·마감일·링크(원문으로 연결). 분야는 목록 종류 + 제목 키워드로 나눈다.

const LINKAREER = {
  LISTS: [['activity', '대외활동'], ['contest', '공모전'], ['intern', '인턴']],
  PAGES: 3,          // 목록마다 앞쪽 몇 페이지 (한 페이지 약 20개, 최신순)
  MAX_NEW: 150,      // 한 번에 추가하는 최대 개수 (보통 하루 60~100개. 넘치면 기록에 남는다)
  EDUCATION: 6,      // activityTypeID 6 = 대외활동 목록에 섞여 나오는 교육 광고
  // 교육과정·국비 광고 같은 건 대외활동 공고로 보지 않는다
  SKIP: /국비|내배카드|부트캠프|평생교육원|무료 라이브|교육과정|실무과정|취득과정|교육생|수강생|아카데미|부트캠프 수강|강의 수강/,
  RULES: [
    ['인턴', /인턴|intern/i],
    ['기자단·에디터', /기자단|기자|에디터|editor|리포터|블로그/i],
    ['봉사·사회공헌', /봉사|멘토|사회공헌|볼런티어|자원활동|나눔|sdgs|환경 캠페인|드림클래스/i],
    ['금융·경제', /금융|은행|증권|보험|경제|투자|재무|핀테크|카드사|자산|회계/i],
    ['해커톤·개발', /해커톤|개발|코딩|프로그래밍|소프트웨어|\bsw\b|\bit\b|데이터|\bai\b|인공지능|엔지니어|engineer|developer|드론|로봇/i],
    ['디자인', /디자인|design|일러스트|\bux\b|\bui\b|그래픽|캐릭터|포스터|웹툰|작화|사진/i],
    ['마케팅·콘텐츠', /서포터즈|홍보|\bsns\b|마케팅|콘텐츠|크리에이터|인플루언서|브랜드|숏폼|영상|유튜브|틱톡|광고|\bpr\b|앰배서더|알리미/i],
  ],
};

/** 매일 아침: 링커리어·슥삭에서 새 공고 수집 → 바로 자동 대조(게시). 트리거가 부른다. */
function dailyActivities() {
  const run = (f) => { try { return f(); } catch (e) { return { error: String(e).slice(0, 200) }; } }; // 한쪽이 실패해도 나머지는 돈다
  const health = { at: new Date().toISOString(), linkareer: run(collectLinkareer), ssgsag: run(collectSsgsag) };
  health.problems = healthProblems_(health);
  saveHealth_(health); // 대조 중에 시간 제한으로 끊겨도 수집 기록은 남게 먼저 한 번
  health.verify = run(verifyRows_);
  if (health.verify && health.verify.error) health.problems.push('대조 실패 ' + health.verify.error);
  if (health.verify && health.verify.blocked) health.problems.push('공고 페이지가 연달아 막혀 게시를 멈춤');
  saveHealth_(health);
  // 실패로 끝내야 구글이 "스크립트 실패" 메일을 보낸다. 공고 추가·게시는 위에서 이미 끝난 뒤다
  if (health.problems.length) throw new Error('대외활동 수집 이상: ' + health.problems.join(' / '));
}

/** 수집 결과에서 이상한 점을 글로. 없으면 빈 배열. (조용히 비거나 버려지는 일을 잡는다) */
function healthProblems_(h) {
  const out = [];
  [['링커리어', h.linkareer], ['슥삭', h.ssgsag]].forEach(([name, r]) => {
    if (!r || r.error) { out.push(`${name}: 수집 실패 ${(r && r.error) || ''}`); return; }
    if (r.failed) out.push(`${name}: 못 읽은 목록 ${r.failed}개`);
    if (!r.seen) out.push(`${name}: 읽은 공고 0개(사이트 구조가 바뀌었을 수 있음)`);
    else if (r.dropped / r.seen > 0.2) out.push(`${name}: 공고 ${r.seen}개 중 ${r.dropped}개를 이유 없이 버림`);
    if (r.capped) out.push(`${name}: 하루 최대 개수를 넘겨 ${r.capped}개를 못 넣음`);
  });
  return out;
}

function saveHealth_(h) {
  PropertiesService.getScriptProperties().setProperty('collectHealth', JSON.stringify(h));
  CacheService.getScriptCache().remove('pool');
}

function readHealth_() {
  try { return JSON.parse(PropertiesService.getScriptProperties().getProperty('collectHealth') || '{}'); } catch (e) { return {}; }
}

/** 지금 보이는 공고의 제목들. 지난 공고·내려간 공고는 빼서, 새 주소로 다시 올라오면 새 공고로 받는다. */
function knownTitles_(sheet, last, today) {
  if (last < 2) return new Set();
  return new Set(sheet.getRange(2, 1, last - 1, 9).getValues()
    .filter((r) => String(r[8]).trim() !== SYNC.GONE && !((normDate_(r[3]) || '9999') < today)).map((r) => normTitle_(r[0])));
}

/** 링커리어 목록에서 새 공고를 시트에 추가 (게시 N). */
function collectLinkareer() {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  const today = Utilities.formatDate(new Date(), POOL.TIMEZONE, 'yyyy-MM-dd');
  const last = sheet.getLastRow();
  const known = new Set(last >= 2 ? sheet.getRange(2, 5, last - 1, 1).getValues().map((r) => normLink_(r[0])) : []);
  const knownTitles = knownTitles_(sheet, last, today);
  const rows = [];
  // seen 읽은 공고, edu 교육 광고라 뺀 것, dropped 마감일이 없어 못 넣은 것, capped 최대 개수를 넘겨 못 넣은 것
  let seen = 0, edu = 0, dropped = 0, capped = 0, failedPages = 0;
  for (const [path, kind] of LINKAREER.LISTS) {
    for (let page = 1; page <= LINKAREER.PAGES; page++) {
      const url = `https://linkareer.com/list/${path}` + (page > 1 ? `?page=${page}` : '');
      let items = linkareerList_(url);
      if (!items || !items.length) { Utilities.sleep(5000); items = linkareerList_(url); } // 한 번 더
      if (!items || !items.length) { failedPages++; continue; }
      items.forEach((a) => {
        seen++;
        const link = `https://linkareer.com/activity/${a.id}`;
        if (known.has(normLink_(link)) || knownTitles.has(normTitle_(a.title))) return;
        if (a.type === LINKAREER.EDUCATION) { edu++; return; }
        if (!a.close) { dropped++; return; }
        const deadline = Utilities.formatDate(new Date(a.close), POOL.TIMEZONE, 'yyyy-MM-dd');
        if (deadline < today) return;
        if (LINKAREER.SKIP.test(a.title)) { edu++; return; }
        if (rows.length >= LINKAREER.MAX_NEW) { capped++; return; }
        const fields = fieldsFor_(kind, a.title);
        rows.push([cell_(a.title.slice(0, 120)), cell_(String(a.org || '').slice(0, 60)), fields.join(', '), deadline, link,
          '', '', '', 'N', today, `${today} 자동 수집(링커리어 ${kind})`, a.views, a.scraps, a.regions, a.orgType, a.intern]);
        known.add(normLink_(link)); knownTitles.add(normTitle_(a.title));
      });
      Utilities.sleep(1500); // 사이트에 부담 주지 않게 천천히
    }
  }
  if (rows.length) sheet.getRange(sheet.getLastRow() + 1, 1, rows.length, 16).setValues(rows);
  const result = { seen, added: rows.length, edu, dropped, capped, failed: failedPages };
  Logger.log('링커리어 수집: ' + JSON.stringify(result));
  return result;
}

/** 목록 페이지의 __NEXT_DATA__에서 공고(Activity)만 꺼낸다. 실패하면 null. */
function linkareerList_(url) {
  const html = fetchText_(url);
  const m = html && html.match(/<script id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/);
  if (!m) return null;
  const out = activitiesIn_(m[1]);
  return Object.keys(out).map((k) => out[k]);
}

/** __NEXT_DATA__ 글자 → { 공고 번호: 공고 } */
function activitiesIn_(json) {
  let data;
  try { data = JSON.parse(json); } catch (e) { return {}; }
  const out = {}, internNames = {};
  const names = (list) => (Array.isArray(list) ? list : []).map((x) => (x && (x.name || x.__ref)) || '').filter(String);
  const walk = (o) => {
    if (Array.isArray(o)) { o.forEach(walk); return; }
    if (!o || typeof o !== 'object') return;
    if (o.__typename === 'Activity' && o.title && o.id) {
      // 같은 공고가 추천 목록에도 짧게 또 나온다. 이미 읽은 값을 빈 값으로 덮지 않는다
      const p = out[o.id] || {};
      out[o.id] = {
        id: String(o.id), title: String(o.title).trim(), org: o.organizationName || p.org || '', close: o.recruitCloseAt || p.close || null,
        type: o.activityTypeID || p.type, status: o.status || p.status || '', views: Number(o.viewCount) || p.views || 0, scraps: Number(o.scrapCount) || p.scraps || 0,
        regions: names(o.regions).join(', ') || p.regions || '', orgType: o.organizationType || p.orgType || '',
        internRefs: names(o.distinctInternTypes).length ? names(o.distinctInternTypes) : p.internRefs || [],
      };
    }
    if (o.__typename === 'ActivityInternType' && o.id && o.name) internNames['ActivityInternType:' + o.id] = String(o.name);
    Object.keys(o).forEach((k) => walk(o[k]));
  };
  walk(data);
  Object.keys(out).forEach((k) => { out[k].intern = out[k].internRefs.map((r) => internNames[r] || (/:/.test(r) ? '' : r)).filter(String).join(', '); });
  return out;
}

// ───────────── 자동 수집 (슥삭, 2026-12-23부터) ─────────────
// 슥삭(ssgsag.kr) 공개 목록 API(/api/posters, 최신순 10개씩)에서 공모전·대외활동·인턴만 읽는다.
// robots.txt: 모든 경로 허용. 하루 분류마다 앞쪽 5페이지 + 페이지 사이 1초 쉼. 교육·동아리는 넣지 않는다.
// 링커리어와 같은 공고는 제목(괄호·대괄호 뺀 글자)이 같으면 건너뛴다. 링크는 슥삭 공고 페이지(마감일이 적혀 있어 자동 대조됨).

const SSGSAG = {
  LISTS: [[4, '인턴'], [0, '공모전'], [1, '대외활동']], // 슥삭 분류 번호 → 목록 종류
  PAGES: 5,
  MAX_NEW: 80,
  ROLLING: /채용\s*시\s*마감|상시|수시|rolling/i,
};

function daysBetween_(a, b) {
  return (new Date(b + 'T00:00:00Z') - new Date(a + 'T00:00:00Z')) / 86400000;
}

/** 슥삭 목록에서 새 공고를 시트에 추가 (게시 N). pages를 주면 그만큼 더 깊이 (처음 한 번 채울 때). */
function collectSsgsag(pages) {
  const maxPages = pages || SSGSAG.PAGES;
  const maxNew = pages ? 400 : SSGSAG.MAX_NEW;
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  const today = Utilities.formatDate(new Date(), POOL.TIMEZONE, 'yyyy-MM-dd');
  const last = sheet.getLastRow();
  const known = new Set(last >= 2 ? sheet.getRange(2, 5, last - 1, 1).getValues().map((r) => normLink_(r[0])) : []);
  const knownTitles = knownTitles_(sheet, last, today);
  const rows = [];
  let seen = 0, edu = 0, dropped = 0, capped = 0, failedPages = 0;
  for (const [cat, kind] of SSGSAG.LISTS) {
    for (let page = 1; page <= maxPages; page++) {
      let data = ssgsagList_(cat, page);
      if (!data) { Utilities.sleep(5000); data = ssgsagList_(cat, page); } // 한 번 더
      if (!data) { failedPages++; break; }
      data.items.forEach((a) => {
        seen++;
        const link = `https://www.ssgsag.kr/posters/${a.posterIdx}`;
        const org = ssgsagOrg_(a);
        const title = ssgsagTitle_(a.posterName, org);
        if (!title) { dropped++; return; }
        if (known.has(normLink_(link)) || knownTitles.has(normTitle_(title))) return;
        let end = String(a.posterEndDate || '').slice(0, 10);
        if (!/^\d{4}-\d{2}-\d{2}$/.test(end)) { dropped++; return; }
        if (end < today) return;
        // "채용 시 마감" 공고는 마감일 칸에 1년 뒤 날짜가 들어 있다 → 상시로
        if (SSGSAG.ROLLING.test(String(a.period || '')) && daysBetween_(today, end) > 180) end = '상시';
        if (LINKAREER.SKIP.test(title)) { edu++; return; }
        if (rows.length >= maxNew) { capped++; return; }
        const fields = fieldsFor_(kind, `${org} ${title}`); // 기관 이름도 분야 힌트로 (예: 회계법인 → 금융·경제)
        rows.push([cell_(title.slice(0, 120)), cell_(org.slice(0, 60)), fields.join(', '), end, link,
          '', '', '', 'N', today, `${today} 자동 수집(슥삭 ${kind})`,
          Number(a.detailShowNum) || 0, Number(a.saveNum) || 0, String(a.regionName || '').trim().slice(0, 40), '', '']);
        known.add(normLink_(link)); knownTitles.add(normTitle_(title));
      });
      if (page * 10 >= data.total) break;
      Utilities.sleep(1000); // 사이트에 부담 주지 않게 천천히
    }
  }
  if (rows.length) sheet.getRange(sheet.getLastRow() + 1, 1, rows.length, 16).setValues(rows);
  const result = { seen, added: rows.length, edu, dropped, capped, failed: failedPages };
  Logger.log('슥삭 수집: ' + JSON.stringify(result));
  return result;
}

/** 처음 한 번: 슥삭에 지금 올라와 있는 공고를 깊이 읽어 채운 뒤 바로 대조. 편집기에서 실행. */
function backfillSsgsag() {
  collectSsgsag(30);
  verifyRows_();
}

/** 한 번: 그동안 버려진 대외활동을 깊이(목록마다 8페이지) 읽어 채운다. 편집기에서 실행. 남은 대조는 8시 트리거가 이어서 한다. */
function backfillMissed() {
  LINKAREER.PAGES = 8;
  SSGSAG.PAGES = 12;
  dailyActivities();
}

/** 슥삭 목록 API 한 페이지. 실패하면 null. */
function ssgsagList_(cat, page) {
  const text = fetchText_(`https://www.ssgsag.kr/api/posters?category=${cat}&page=${page}`);
  if (!text) return null;
  try {
    const d = JSON.parse(text);
    if (!Array.isArray(d.data)) return null;
    return { items: d.data, total: Number(d.totalCount) || 0 };
  } catch (e) { return null; }
}

/** 슥삭 기관 이름. 비어 있으면 제목 맨 앞 [기관] 표시에서. */
function ssgsagOrg_(a) {
  return String(a.companyName || (String(a.posterName).match(/^\[([^\]]+)\]/) || [])[1] || '').trim();
}

/** 슥삭 제목 정리: 맨 앞 [기관] 표시를 뺀다. */
function ssgsagTitle_(name, org) {
  let t = String(name || '').replace(/\s+/g, ' ').trim();
  // 맨 앞 [기관] 표시는 뺀다 (기관은 따로 보여 주므로). 예: "[주식회사 컬리] 브랜드 …" → "브랜드 …"
  const m = t.match(/^\[([^\]]+)\]\s*/);
  if (m && org && (m[1].indexOf(org) >= 0 || org.indexOf(m[1]) >= 0)) {
    t = t.slice(m[0].length);
    if (t.indexOf(m[0].trim()) === 0) t = t.slice(m[0].trim().length).trim(); // "[중앙일보] [중앙일보] …"
  }
  return t;
}

/** 목록 종류 + 제목 키워드 → 앱 분야 (여러 개 가능). */
function fieldsFor_(kind, title) {
  const set = [];
  if (kind === '인턴') set.push('인턴');
  if (kind === '공모전') set.push('공모전');
  LINKAREER.RULES.forEach(([field, re]) => { if (re.test(title) && set.indexOf(field) < 0) set.push(field); });
  // 제목으로 분야를 모르면 버리지 않고 '기타 활동'으로. (2027-01-02까지는 버려서 대외활동의 40%가 빠졌다)
  return set.length ? set.slice(0, 3) : ['기타 활동'];
}

function normTitle_(t) {
  return String(t || '').toLowerCase().replace(/\[[^\]]*\]|\([^)]*\)/g, ' ').replace(/[^0-9a-z가-힣]/g, '');
}

/** 매일 아침 7시에 dailyActivities (수집 + 게시). 예전 autoCollect 트리거는 지운다. */
function installDailyTrigger() {
  ScriptApp.getProjectTriggers()
    .filter((t) => ['dailyActivities', 'autoCollect'].indexOf(t.getHandlerFunction()) >= 0)
    .forEach((t) => ScriptApp.deleteTrigger(t));
  ScriptApp.newTrigger('dailyActivities').timeBased().everyDays(1).atHour(7).inTimezone(POOL.TIMEZONE).create();
  Logger.log('매일 오전 7시 링커리어 수집 + 자동 게시를 설치했어요.');
}

/** 한 번만: 추가일(J)이 비어 있는 줄을 2026-12-01로 채운다 (지금 있는 공고는 모두 그날 들어옴). 12/1 실행 결과 0줄. */
function fillAddedAt() {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  const last = sheet.getLastRow();
  if (last < 2) return;
  const range = sheet.getRange(2, 10, last - 1, 1);
  const vals = range.getValues();
  const titles = sheet.getRange(2, 1, last - 1, 1).getValues();
  let n = 0;
  vals.forEach((r, i) => { if (String(titles[i][0]).trim() && !String(r[0]).trim()) { r[0] = '2026-12-01'; n++; } });
  range.setValues(vals);
  CacheService.getScriptCache().remove('pool');
  Logger.log('추가일 채운 줄: ' + n + '개');
}

function normLink_(u) {
  // 쿼리(?str_no=… 등)는 공고 번호인 사이트가 있어 지우지 않는다
  return String(u || '').trim().replace(/^https?:\/\/(www\.)?/, '').replace(/#.*$/, '').replace(/\/$/, '').toLowerCase();
}

/** 시험용(시트를 바꾸지 않음): 게시된 줄 몇 개를 자동 대조 방식으로 읽어 보기 */
function testAutoVerifyRead() {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  [2, 7, 23, 37, 39].forEach((row) => {
    const r = sheet.getRange(row, 1, 1, 5).getValues()[0];
    const d = normDate_(r[3]); const always = String(r[3]).trim() === '상시';
    const html = fetchText_(String(r[4]).trim());
    const found = !html ? '페이지 못 엶' : (always ? html.indexOf('상시') >= 0 : datePatterns_(d).some((p) => html.indexOf(p) >= 0)) ? '마감일 찾음' : '마감일 못 찾음';
    Logger.log(`${row}행 ${found} (${html.length}자) ${r[0]}`);
  });
}

/** 편집기에서 실행해 결과를 로그로 확인하는 테스트 함수 */
function testPool() {
  const items = readPool_();
  Logger.log(`보이는 공고 ${items.length}건`);
  items.slice(0, 5).forEach((it) => Logger.log(JSON.stringify(it)));
}

// ───────────── 같은 공고 합치기 ─────────────
// 링커리어와 슥삭에 같이 올라왔거나, 한 사이트에 두 번 올라온 공고를 하나만 보낸다. 시트의 줄은 그대로 둔다.
// 한 회사가 비슷한 이름의 다른 자리(예: 일본 마케팅 / 미국 마케팅)를 함께 뽑는 일이 많아, 확실한 것만 합친다.

const DUP_NOISE = /채용\s*(연계|전환)형?|정규직|전환형?|체험형?|인턴\s*(사원|십)?|internship|intern|어시스턴트|assistant|대학생|참가자|신입|상시|수시|추가|모집|채용|공고|안내|아르바이트|단기|\d+\s*개월/g;

/** 기관 이름의 알맹이: (주)·주식회사·괄호 뺀 글자 */
function orgCore_(org) {
  return String(org || '').toLowerCase().replace(/주식회사|유한회사|재단법인|사단법인|\(주\)|\(재\)|\(사\)|㈜/g, '').replace(/\([^)]*\)/g, '').replace(/[^0-9a-z가-힣]/g, '');
}

/** 제목의 알맹이: 기관 이름·흔한 말·기한 표시를 뺀 글자 */
function titleCore_(title, org) {
  let t = String(title).toLowerCase().replace(/\(\s*~[^)]*\)/g, ' ').replace(DUP_NOISE, ' ')
    .replace(/마케터/g, '마케팅').replace(/디자이너/g, '디자인');
  t = t.replace(/[^0-9a-z가-힣]/g, '');
  const o = orgCore_(org);
  return o.length >= 2 ? t.split(o).join('') : t;
}

/** 두 글자씩 끊어 본 비슷한 정도 (0~1) */
function similar_(a, b) {
  const count = {};
  for (let i = 0; i < a.length - 1; i++) { const g = a.slice(i, i + 2); count[g] = (count[g] || 0) + 1; }
  let same = 0;
  for (let i = 0; i < b.length - 1; i++) { const g = b.slice(i, i + 2); if (count[g] > 0) { count[g]--; same++; } }
  return a.length + b.length > 2 ? (2 * same) / (a.length + b.length - 2) : 0;
}

function sameActivity_(a, b) {
  const ta = titleCore_(a.title, a.org), tb = titleCore_(b.title, b.org);
  const nums = (t) => (t.match(/\d+/g) || []).filter((n) => !/^20\d\d$/.test(n)).join(','); // 기수가 다르면 다른 공고. 연도는 한쪽만 적기도 한다
  if (ta.length < 2 || tb.length < 2) return false;
  if (ta === tb) return true;
  // 이름이 조금 다르면: 다른 사이트에 있고 마감일이 같을 때만
  const cross = siteKey_(a.link).slice(0, 2) !== siteKey_(b.link).slice(0, 2);
  return cross && !a.always && !b.always && a.deadline === b.deadline && nums(ta) === nums(tb) && similar_(ta, tb) >= 0.65;
}

/** 같은 공고를 하나로. 조회수가 많은 쪽(보통 링커리어)을 남긴다. */
function mergeSame_(items) {
  const byOrg = {}, drop = new Set();
  items.forEach((x) => { const k = orgCore_(x.org); if (k) (byOrg[k] = byOrg[k] || []).push(x); });
  Object.keys(byOrg).forEach((k) => {
    const list = byOrg[k].sort((a, b) => b.views - a.views);
    list.forEach((a, i) => {
      if (drop.has(a)) return;
      for (let j = i + 1; j < list.length; j++) if (!drop.has(list[j]) && sameActivity_(a, list[j])) drop.add(list[j]);
    });
  });
  // 기관 이름을 다르게 적은 경우: 제목이 길고 똑같고, 다른 사이트에 있고, 마감일도 같을 때만
  const byTitle = {};
  items.forEach((x) => {
    const t = titleCore_(x.title, '');
    if (drop.has(x) || x.always || t.length < 10) return;
    const k = `${t}|${x.deadline}`, a = byTitle[k];
    if (!a) { byTitle[k] = x; return; }
    if (siteKey_(a.link).slice(0, 2) === siteKey_(x.link).slice(0, 2)) return;
    const [keep, lose] = a.views >= x.views ? [a, x] : [x, a];
    drop.add(lose); byTitle[k] = keep;
  });
  return items.filter((x) => !drop.has(x));
}

// ───────────── 인턴의 관심 분야 ─────────────
// 앱은 '인턴'을 분야로 고르지 않는다(2.21부터). 마케팅·콘텐츠를 고르면 마케팅 인턴이 보이게, 인턴마다 직무 분야를 붙인다.
const INTERN_RULES = [
  ['금융·경제', /회계|재무|자금|세무|금융|투자|증권|은행|보험|경제|핀테크|finance|financial|account(ing|ant)|audit|controlling|securit|m&a|\bcpa\b/i],
  ['해커톤·개발', /(?<!사업\s*|상품\s*|제품\s*|교육\s*|인재\s*)개발|engineer|developer|software|scientist|데이터|\bdata\b|프로그래|소프트웨어|클라우드|computing|머신러닝|인공지능|\bqa\b|\bsw\b|\bios\b|로봇/i],
  ['디자인', /디자인|디자이너|design|\bux\b|\bui\b|\bvmd\b|아트|그래픽|일러스트|모델링|웹툰/i],
  ['마케팅·콘텐츠', /마케터|마케팅|market(ing|er)|콘텐츠|컨텐츠|content|브랜드|브랜딩|brand|인플루언서|influencer|\bcrm\b|그로스|growth|홍보|\bpr\b|\bsns\b|social|미디어|media|광고|영상|숏폼|유튜브|크리에이(티브|터)|creative/i],
];
const FINANCE_ORG = /은행|증권|보험|캐피탈|카드|자산운용|투자|회계법인|금융|손해|생명$/;

/** 인턴이면 '인턴' 뒤에 직무 분야를 붙인다. 모르면 '기타 활동'. 인턴이 아니면 그대로. */
function withJobField_(fields, title, org) {
  if (fields.indexOf('인턴') < 0) return fields;
  const set = fields.slice();
  INTERN_RULES.forEach(([f, re]) => { if (re.test(title) && set.indexOf(f) < 0) set.push(f); });
  if (set.length === 1 && FINANCE_ORG.test(org)) set.push('금융·경제');
  if (set.length === 1) set.push('기타 활동');
  return set;
}

function readPool_() {
  const sheet = book_().getSheetByName(POOL.SHEET_NAME);
  if (!sheet) throw new Error(`'${POOL.SHEET_NAME}' 탭을 찾을 수 없어요.`);
  const last = sheet.getLastRow();
  if (last < 2) return [];
  const rows = sheet.getRange(2, 1, last - 1, 16).getValues();
  const today = Utilities.formatDate(new Date(), POOL.TIMEZONE, 'yyyy-MM-dd');
  const out = [];
  rows.forEach((r, i) => {
    const title = String(r[0] || '').trim();
    if (!title) return;
    if (['N', SYNC.GONE].includes(String(r[8] || '').trim().toUpperCase())) return; // 숨김, 사이트에서 내려감
    const deadline = normDate_(r[3]);
    const always = String(r[3] || '').trim() === '상시';
    if (!deadline && !always) return;          // '확인 필요' 등은 앱에 안 보냄
    if (deadline && deadline < today) return;  // 지난 공고
    const link = String(r[4] || '').trim();
    if (!/^https?:\/\//.test(link)) return;    // 링크 없는 공고는 내보내지 않음
    const fields = String(r[2] || '').split(/[,\/]/).map((s) => s.trim()).filter((s) => POOL.FIELDS.includes(s));
    out.push({
      id: `r${i + 2}-${hash_(title + link)}`, // 줄 번호 + 내용으로 만든 고정 번호
      title: title.slice(0, 120),
      org: String(r[1] || '').trim().slice(0, 60),
      fields: fields.length ? withJobField_(fields, title, String(r[1] || '')) : ['공모전'],
      deadline: deadline || '',               // 상시면 빈 값
      always: always,
      link: link,
      apply: String(r[5] || '').trim().slice(0, 200),
      period: String(r[6] || '').trim().slice(0, 80),
      target: String(r[7] || '').trim().slice(0, 80),
      addedAt: normDate_(r[9]) || '', // 비어 있으면 '' (오늘로 채우면 매일 "새 공고" 알림이 가므로)
      views: Number(r[11]) || 0,
      scraps: Number(r[12]) || 0,
      region: String(r[13] || '').trim().slice(0, 60),
      orgType: String(r[14] || '').trim().slice(0, 30), // 링커리어에 적힌 유형. acts 함수가 AI 분류와 합친다
      intern: internKind_(title, r[15]),
    });
  });
  const list = mergeSame_(out);
  // 마감이 가까운 순, 상시는 맨 뒤
  list.sort((a, b) => (a.always - b.always) || a.deadline.localeCompare(b.deadline));
  return list;
}

/** 인턴 종류: 링커리어에 적힌 값 + 제목. '체험형', '채용연계형', 둘 다, 또는 ''. */
function internKind_(title, raw) {
  const s = `${raw || ''} ${title}`;
  return [/체험/.test(s) && /인턴/.test(s) ? '체험형' : '', /채용\s*연계|채용형|채용\s*전제|전환형|(정규직|채용)\s*전환/.test(s) ? '채용연계형' : ''].filter(String).join(', ');
}

function book_() {
  return POOL.SHEET_ID ? SpreadsheetApp.openById(POOL.SHEET_ID) : SpreadsheetApp.getActiveSpreadsheet();
}

function normDate_(v) {
  if (v instanceof Date && !isNaN(v.getTime())) return Utilities.formatDate(v, POOL.TIMEZONE, 'yyyy-MM-dd');
  const m = String(v || '').trim().match(/^(\d{4})[-./](\d{1,2})[-./](\d{1,2})$/);
  return m ? `${m[1]}-${m[2].padStart(2, '0')}-${m[3].padStart(2, '0')}` : null;
}

function hash_(s) {
  const bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.MD5, s, Utilities.Charset.UTF_8);
  return bytes.slice(0, 4).map((b) => ((b + 256) % 256).toString(16).padStart(2, '0')).join('');
}
