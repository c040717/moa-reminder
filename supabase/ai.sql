-- 모아 AI 함수(ai)의 하루 사용 횟수. 함수가 서버 키로만 읽고 쓴다.
-- Supabase 대시보드 → SQL Editor에서 한 번 실행.
create table if not exists public.moa_ai_usage (
  uid text not null,
  day date not null,
  n integer not null default 0,
  primary key (uid, day)
);
alter table public.moa_ai_usage enable row level security; -- 정책 없음: 공개 키로는 읽기·쓰기 불가
grant select, insert, update on public.moa_ai_usage to service_role;
