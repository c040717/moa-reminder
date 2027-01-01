-- 모아 AI 비서 연결(mcp 함수). 함수가 서버 키로만 읽고 쓴다.
-- Supabase 대시보드 → SQL Editor에서 한 번 실행.
-- 토큰·키·인가 코드는 원문을 저장하지 않고 SHA-256 해시만 둔다.
create table if not exists public.moa_ai_links (
  id uuid primary key default gen_random_uuid(),
  uid text not null,
  kind text not null check (kind in ('oauth', 'key')),  -- oauth: 클로드 등 로그인 연결, key: 피클 등에 넣는 개인 키
  name text not null,
  client_id text,
  token_hash text not null unique,
  token_expires_at timestamptz,                         -- 개인 키는 null (끊을 때까지)
  refresh_hash text unique,
  prev_refresh_hash text,
  refreshed_at timestamptz,
  created_at timestamptz not null default now(),
  last_used_at timestamptz
);
create index if not exists moa_ai_links_uid on public.moa_ai_links (uid);
create index if not exists moa_ai_links_prev on public.moa_ai_links (prev_refresh_hash);
create table if not exists public.moa_ai_codes (
  code_hash text primary key,
  uid text not null,
  client_id text not null,
  name text not null,
  redirect_uri text not null,
  challenge text not null,
  expires_at timestamptz not null
);
alter table public.moa_ai_links enable row level security; -- 정책 없음: 공개 키로는 읽기·쓰기 불가
alter table public.moa_ai_codes enable row level security;
revoke all on public.moa_ai_links, public.moa_ai_codes from anon, authenticated;
grant select, insert, update, delete on public.moa_ai_links, public.moa_ai_codes to service_role;

-- 2.19: 연결마다 "일정 등록·삭제 허용" (기본 꺼짐 = 읽기만). 이미 만든 표에도 다시 실행해도 된다.
alter table public.moa_ai_links add column if not exists can_write boolean not null default false;
alter table public.moa_ai_codes add column if not exists can_write boolean not null default false;
