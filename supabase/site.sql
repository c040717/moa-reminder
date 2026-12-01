-- 모아 다운로드 사이트 집계용 테이블. Supabase 대시보드 → SQL Editor에서 Run.
-- RLS 켜고 정책 없음 → 브라우저(공개 키)로는 접근 불가, "site" 함수(서버)만 읽고 쓴다.

create table if not exists moa_site_events (
  id bigserial primary key,
  at timestamptz not null default now(),
  kind text not null check (kind in ('visit', 'download')),
  page text not null default '',
  visitor text not null default 'anon',   -- 브라우저가 만든 무작위 ID (IP·이름 아님)
  platform text not null default 'other', -- android / ios / pc / other
  ref text not null default ''            -- 들어온 곳의 도메인만
);
create index if not exists moa_site_events_at on moa_site_events (at);
create index if not exists moa_site_events_visitor on moa_site_events (visitor, page, at);
alter table moa_site_events enable row level security;
grant select, insert on moa_site_events to service_role;
grant usage, select on sequence moa_site_events_id_seq to service_role;

-- 통계를 볼 수 있는 계정(Firebase UID, 쉼표로 구분). 리더 계정으로 시작
insert into moa_config (key, value) values ('site_admins', 'JICpAvTs9mRJyCkGPzTclModYG62')
  on conflict (key) do nothing;
-- APK 주소 (새 버전을 올리면 여기만 바꿔도 된다)
-- (Firebase 무료 요금제는 APK를 못 올려서 Supabase Storage team-files/releases/ 에 둔다)
insert into moa_config (key, value) values ('apk_url', 'https://hmsgclgjmbtwsuruqakt.supabase.co/storage/v1/object/public/team-files/releases/moa-1.9.apk')
  on conflict (key) do update set value = excluded.value;
