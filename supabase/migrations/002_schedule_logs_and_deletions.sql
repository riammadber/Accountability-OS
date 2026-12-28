-- Migration 002: Add missing schedule slots, daily progress logs, daily time logs, and deletion requests tables
-- Ensures live SupabaseSyncService targets exist with matching columns and RLS policies.

create table if not exists public.weekly_schedule_slots (
    id uuid primary key,
    user_id uuid not null,
    group_id uuid references public.groups(id) on delete set null,
    weekly_goal_id uuid references public.goals(id) on delete cascade,
    title text not null,
    slot_type text not null default 'FIXED_TIME',
    time_label text not null default '',
    days_of_week text[] not null default '{}',
    priority_rank text not null default 'PRIMARY_MUST_DO',
    created_at timestamptz not null default now()
);

create table if not exists public.daily_progress_logs (
    id uuid primary key,
    user_id uuid not null,
    group_id uuid references public.groups(id) on delete set null,
    schedule_slot_id uuid references public.weekly_schedule_slots(id) on delete set null,
    weekly_goal_id uuid references public.goals(id) on delete cascade,
    log_date date not null,
    makeup_for_date date,
    completed_units double precision not null check (completed_units > 0),
    note text not null default '',
    created_at timestamptz not null default now()
);

create table if not exists public.daily_time_logs (
    user_id uuid not null,
    date_iso date not null,
    planned_minutes integer not null check (planned_minutes between 1 and 1440),
    actual_minutes integer not null check (actual_minutes between 0 and 1440),
    note text not null default '',
    updated_at timestamptz not null default now(),
    primary key (user_id, date_iso)
);

create table if not exists public.deletion_requests (
    id uuid primary key,
    group_id uuid not null references public.groups(id) on delete cascade,
    requester_user_id uuid not null,
    requester_name text not null,
    target_type text not null check (target_type in ('GOAL', 'HABIT')),
    target_id uuid not null,
    target_title text not null,
    target_meta text not null default '',
    reason text not null default '',
    status text not null default 'PENDING' check (status in ('PENDING', 'APPROVED', 'REJECTED')),
    created_date_iso date not null default current_date
);

alter table public.weekly_schedule_slots enable row level security;
alter table public.daily_progress_logs enable row level security;
alter table public.daily_time_logs enable row level security;
alter table public.deletion_requests enable row level security;

create policy "Owner manages schedule slots"
    on public.weekly_schedule_slots for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Owner manages daily progress logs"
    on public.daily_progress_logs for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Owner manages daily time logs"
    on public.daily_time_logs for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Members view and request deletions in group"
    on public.deletion_requests for select
    using (public.is_group_member(group_id));

create policy "Member creates own pending deletion request"
    on public.deletion_requests for insert
    with check (
        (select auth.uid()) = requester_user_id
        and status = 'PENDING'
        and public.is_group_member(group_id)
    );

create policy "Manager resolves deletion requests"
    on public.deletion_requests for update
    using (public.is_group_manager(group_id))
    with check (public.is_group_manager(group_id));
