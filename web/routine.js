// 고정 일정(알바·수업처럼 정해진 시간에 반복하는 일정)의 날짜 계산. 화면·서버와 무관한 순수 함수만 둔다.
// 앱 Routine.kt와 같은 규칙이다. 한쪽을 고치면 다른 쪽도 고칠 것.
//
// { title, place, memo, repeat: "day"|"week"|"week2"|"month", days: [0(일)~6(토)], from: "2027-01-04", until: ""|"…",
//   start: "18:00", end: "22:00", skips: ["2027-01-11"], friendHide }
// 끝나는 시간이 시작보다 이르면 다음 날 끝나는 일정이다 (예: 22:00~02:00). 시작한 날에만 보인다.

export const REPEATS = [["day", "매일"], ["week", "매주"], ["week2", "격주"], ["month", "매달"]];
const WD = ["일", "월", "화", "수", "목", "금", "토"];
const DATE = /^\d{4}-\d{2}-\d{2}$/, TIME = /^([01]\d|2[0-3]):[0-5]\d$/;

/** "2027-01-04" → 1970-01-01부터 센 날 수 (시간대와 무관) */
const num = (s) => { const [y, m, d] = s.split("-").map(Number); return Date.UTC(y, m - 1, d) / 86400000; };
const weekday = (n) => (((n + 4) % 7) + 7) % 7;       // 1970-01-01은 목요일
const weekNo = (n) => Math.floor((n + 3) / 7);        // 월요일에 시작하는 주

/** 이 날(YYYY-MM-DD)에 있는 일정인지 */
export function occurs(r, day) {
  if (day < r.from || (r.until && day > r.until) || r.skips.includes(day)) return false;
  const n = num(day);
  if (r.repeat === "day") return true;
  if (r.repeat === "month") {
    // 31일처럼 없는 날이 있는 달은 그 달 마지막 날
    const [y, m, d] = day.split("-").map(Number);
    return d === Math.min(Number(r.from.slice(8)), new Date(Date.UTC(y, m, 0)).getUTCDate());
  }
  if (!r.days.includes(weekday(n))) return false;
  return r.repeat === "week" || (weekNo(n) - weekNo(num(r.from))) % 2 === 0;
}

/** 그날의 고정 일정, 시작 시간 순 */
export const routinesOn = (list, day) => list.filter((r) => occurs(r, day)).sort((a, b) => a.start.localeCompare(b.start) || a.end.localeCompare(b.end));

/** 끝나는 시간이 다음 날인지 */
export const overnight = (r) => r.end < r.start;

/** "매주 월·수", "격주 토", "매달 15일" */
export function repeatLabel(r) {
  if (r.repeat === "day") return "매일";
  if (r.repeat === "month") return `매달 ${Number(r.from.slice(8))}일`;
  const days = [1, 2, 3, 4, 5, 6, 0].filter((d) => r.days.includes(d));
  const key = days.join("");
  return `${r.repeat === "week2" ? "격주" : "매주"} ${key === "1234560" ? "모든 요일" : key === "12345" ? "평일" : key === "60" ? "주말" : days.map((d) => WD[d]).join("·")}`;
}

const text = (v, n) => (typeof v === "string" ? v.slice(0, n) : "");
/** 저장소나 친구에게서 온 값을 확인한다. 형식이 틀리면 null (친구가 이상한 값을 올려도 화면이 깨지지 않게) */
export function toRoutine(x, id = "") {
  if (!x || typeof x !== "object" || !text(x.title, 80)) return null;
  if (!TIME.test(x.start) || !TIME.test(x.end) || !DATE.test(x.from)) return null;
  if (!REPEATS.some(([k]) => k === x.repeat)) return null;
  return {
    id, title: text(x.title, 80), place: text(x.place, 80), memo: text(x.memo, 1000), repeat: x.repeat,
    days: [...new Set((Array.isArray(x.days) ? x.days : []).filter((d) => Number.isInteger(d) && d >= 0 && d <= 6))],
    from: x.from, until: DATE.test(x.until) ? x.until : "", start: x.start, end: x.end,
    skips: (Array.isArray(x.skips) ? x.skips : []).filter((d) => DATE.test(d)), friendHide: x.friendHide === true,
  };
}

/** 저장하기 전 확인. 문제가 있으면 사용자에게 보여 줄 말, 없으면 "" */
export function routineError(r) {
  if (!r.title.trim()) return "제목을 적어 주세요.";
  if (!DATE.test(r.from)) return "시작하는 날을 골라 주세요.";
  if ((r.repeat === "week" || r.repeat === "week2") && !r.days.length) return "반복할 요일을 골라 주세요.";
  if (r.start === r.end) return "시작 시간과 끝나는 시간이 같아요.";
  if (r.until && r.until < r.from) return "끝나는 날이 시작하는 날보다 빨라요.";
  return "";
}
