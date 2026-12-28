-- ============================================================================
-- Accountability OS — Migration 006: Daily Time Tracking (Planned vs Actual)
-- Stores planned vs actual minutes worked per date to compute Time Tracking %
-- ============================================================================

create table if not exists public.daily_time_logs (
    user_id uuid not null references public.profiles(id) on delete cascade,
    log_date date not null default current_date,
    planned_minutes int not null check (planned_minutes > 0),
    actual_minutes int not null check (actual_minutes >= 0),
    note text not null default '',
    updated_at timestamptz not null default now(),
    primary key (user_id, log_date)
);

alter table public.daily_time_logs enable row level security;

create policy "Owner manages daily time logs"
    on public.daily_time_logs for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);
