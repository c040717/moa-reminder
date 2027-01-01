-- 대외활동 기관 유형 표 (acts 함수가 AI로 한 번 분류해 저장). 함수가 서버 키로만 읽고 쓴다.
-- Supabase 대시보드 → SQL Editor에서 한 번 실행.
create table if not exists public.moa_org_types (
  org text primary key,
  kind text not null default '',          -- 대기업 등. 모르면 빈 글자
  local boolean not null default false,   -- 수도권 밖 지자체·지역 기관
  at timestamptz not null default now()
);
-- 분류가 겹쳐 돌지 않게 하는 잠금 겸 하루 사용량 (한 줄)
create table if not exists public.moa_org_run (
  id integer primary key,
  next_at timestamptz not null default now(),
  day date not null default current_date,
  n integer not null default 0
);
insert into public.moa_org_run (id) values (1) on conflict do nothing;
alter table public.moa_org_types enable row level security; -- 정책 없음: 공개 키로는 읽기·쓰기 불가
alter table public.moa_org_run enable row level security;
grant select, insert, update, delete on public.moa_org_types to service_role;
grant select, insert, update on public.moa_org_run to service_role;
