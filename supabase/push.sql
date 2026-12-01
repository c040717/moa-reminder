-- 모아 웹 푸시용 테이블과 5분마다 실행 예약.
-- Supabase 대시보드 → SQL Editor에 붙여 넣고 Run.
-- 모든 테이블은 RLS를 켜고 정책을 두지 않는다 → 브라우저(공개 키)로는 읽기·쓰기 불가, "push" 함수(서버)만 접근.

create table if not exists moa_config (
  key text primary key,
  value text not null
);

create table if not exists moa_push_subs (
  endpoint text primary key,
  uid text not null,
  p256dh text not null,
  auth text not null,
  created_at timestamptz not null default now()
);
create index if not exists moa_push_subs_uid on moa_push_subs (uid);

create table if not exists moa_reminders (
  id bigserial primary key,
  team_id text not null,
  task_id text not null,
  kind text not null,
  fire_at timestamptz not null,
  title text not null,
  body text not null,
  recipients text[] not null default '{}',
  sent boolean not null default false
);
create index if not exists moa_reminders_due on moa_reminders (fire_at) where not sent;
create index if not exists moa_reminders_task on moa_reminders (team_id, task_id);

create table if not exists moa_reminder_skip (
  team_id text not null,
  task_id text not null,
  uid text not null,
  primary key (team_id, task_id, uid)
);

-- 대외활동 관심 분야 ("관심 분야 새 공고" 웹 알림용). 앱·웹이 push 함수의 interests로 맞춰 둔다
create table if not exists moa_interests (
  uid text primary key,
  fields text[] not null default '{}',
  updated_at timestamptz not null default now()
);
alter table moa_interests enable row level security;
grant select, insert, update, delete on moa_interests to service_role;

alter table moa_config enable row level security;
alter table moa_push_subs enable row level security;
alter table moa_reminders enable row level security;
alter table moa_reminder_skip enable row level security;

-- 새 프로젝트는 새 테이블 권한을 자동으로 주지 않으므로 서버 역할(service_role)에만 명시적으로 준다
grant select, insert, update, delete on moa_config, moa_push_subs, moa_reminders, moa_reminder_skip to service_role;
grant usage, select on sequence moa_reminders_id_seq to service_role;

-- 5분마다 push 함수의 tick 실행 (마감 알림 보내기)
create extension if not exists pg_cron;
create extension if not exists pg_net;
select cron.unschedule('moa-push-tick') where exists (select 1 from cron.job where jobname = 'moa-push-tick');
select cron.schedule(
  'moa-push-tick',
  '*/5 * * * *',
  $$ select net.http_post(
       url := 'https://hmsgclgjmbtwsuruqakt.supabase.co/functions/v1/push',
       headers := '{"Content-Type": "application/json"}'::jsonb,
       body := '{"action": "tick"}'::jsonb
     ) $$
);
