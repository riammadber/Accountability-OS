-- ============================================================================
-- Accountability OS — Supabase PostgreSQL Schema, Constraints, RLS & RPCs
-- Run this script directly in the Supabase Dashboard -> SQL Editor
-- ============================================================================

create extension if not exists "pgcrypto";

-- 1. User Profiles
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    full_name text not null,
    avatar_initials text not null default 'AO',
    preferred_language text not null default 'bn' check (preferred_language in ('bn', 'en')),
    covenant_accepted_at timestamptz,
    created_at timestamptz not null default now()
);

-- 2. Strictly Private Member Income (Protected by RLS: ONLY owner can read/write)
create table if not exists public.member_private_finances (
    user_id uuid primary key references public.profiles(id) on delete cascade,
    monthly_income_bdt numeric(12, 2) not null check (monthly_income_bdt >= 0),
    updated_at timestamptz not null default now()
);

-- 3. Accountability Groups (Managed by 1 Group Manager, holds multiple 4-5 member Sub-Teams)
create table if not exists public.groups (
    id uuid primary key default gen_random_uuid(),
    name text not null,
    description text not null default '',
    invite_code text not null unique,
    manager_id uuid not null references public.profiles(id),
    current_cycle_number int not null default 1 check (current_cycle_number >= 1),
    cycle_start_month text not null,
    enabled_features text[] not null default array[
        'ADVANCED_6M_HIERARCHY',
        'FINANCIAL_VAULT_SADAQAH',
        'HABIT_3_TIER_TRACKER',
        'WEEKLY_REVIEW_GATE'
    ],
    created_at timestamptz not null default now()
);

-- 4. Sub-Teams / Squads (4-5 Accountability Partners + Monthly Rotating Captain)
create table if not exists public.sub_teams (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    name text not null,
    max_members int not null default 5 check (max_members between 2 and 8),
    current_captain_user_id uuid references public.profiles(id),
    captain_month_key text not null,
    created_at timestamptz not null default now()
);

-- 5. Group Memberships
create table if not exists public.group_members (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    sub_team_id uuid references public.sub_teams(id) on delete set null,
    user_id uuid not null references public.profiles(id) on delete cascade,
    role text not null default 'MEMBER' check (role in ('MANAGER', 'CAPTAIN', 'MEMBER')),
    status text not null default 'ACTIVE' check (status in ('ACTIVE', 'EXITED_VALID_REASON', 'DROPPED_OUT_FORFEITED')),
    covenant_signed_at timestamptz not null default now(),
    joined_at timestamptz not null default now(),
    unique (group_id, user_id)
);

-- 6. Per-Member Feature Unlock Overrides (Manager can unlock/lock features per member)
create table if not exists public.member_feature_overrides (
    id uuid primary key default gen_random_uuid(),
    group_member_id uuid not null references public.group_members(id) on delete cascade,
    feature_key text not null,
    is_unlocked boolean not null,
    updated_by uuid not null references public.profiles(id),
    updated_at timestamptz not null default now(),
    unique (group_member_id, feature_key)
);

-- 7. Hierarchical SMART Goals (6M -> Quarter -> Month -> Week)
create table if not exists public.goals (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete cascade,
    parent_goal_id uuid references public.goals(id) on delete cascade,
    horizon text not null check (horizon in ('ONE_YEAR', 'SIX_MONTH', 'QUARTERLY', 'MONTHLY', 'WEEKLY')),
    life_priority text not null check (life_priority in (
        'SPIRITUAL',
        'CAREER_PROFESSIONAL',
        'FINANCIAL',
        'ACADEMIC_JOB',
        'SELF_GROWTH',
        'HEALTH',
        'PERSONAL_GOALS'
    )),
    priority_rank text not null default 'PRIMARY_MUST_DO' check (priority_rank in (
        'PRIMARY_MUST_DO',
        'SECONDARY_IMPORTANT'
    )),
    period_label text not null,
    title text not null,
    reflection_current_state text not null default '',
    reflection_why_important text not null default '',
    measurable_metric text not null default '',
    target_value numeric(10, 2) not null default 100 check (target_value > 0),
    current_value numeric(10, 2) not null default 0 check (current_value >= 0),
    unit text not null default '%',
    due_date date,
    created_at timestamptz not null default now()
);

-- 8. Daily Linked To-Dos (Strictly linked to a Weekly Goal — never random tasks)
create table if not exists public.daily_tasks (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete cascade,
    weekly_goal_id uuid not null references public.goals(id) on delete cascade,
    scheduled_date date not null,
    title text not null,
    priority_rank text not null default 'PRIMARY_MUST_DO' check (priority_rank in (
        'PRIMARY_MUST_DO',
        'SECONDARY_IMPORTANT'
    )),
    is_completed boolean not null default false,
    completed_at timestamptz,
    evidence_url text,
    created_at timestamptz not null default now()
);

-- 9. 3-Tier Habits (Kept separate from Goals per specification)
create table if not exists public.habits (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete cascade,
    life_priority text not null check (life_priority in (
        'SPIRITUAL',
        'CAREER_PROFESSIONAL',
        'FINANCIAL',
        'ACADEMIC_JOB',
        'SELF_GROWTH',
        'HEALTH',
        'PERSONAL_GOALS'
    )),
    tier text not null check (tier in (
        'FIRST_MUST_DO',
        'SECOND_IMPORTANT',
        'THIRD_GOOD_TO_DO'
    )),
    title text not null,
    target_days_per_week int not null default 7 check (target_days_per_week between 1 and 7),
    is_active boolean not null default true,
    created_at timestamptz not null default now()
);

-- 10. Daily Habit Check-in Logs
create table if not exists public.habit_logs (
    id uuid primary key default gen_random_uuid(),
    habit_id uuid not null references public.habits(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    log_date date not null,
    is_completed boolean not null default true,
    created_at timestamptz not null default now(),
    unique (habit_id, log_date)
);

-- 11. Weekly Review Submissions
create table if not exists public.weekly_submissions (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    sub_team_id uuid references public.sub_teams(id) on delete set null,
    group_member_id uuid not null references public.group_members(id) on delete cascade,
    week_label text not null,
    weekly_target text not null,
    completed_summary text not null,
    completion_percentage int not null check (completion_percentage between 0 and 100),
    is_target_met boolean not null,
    why_not_met text not null default '',
    next_week_improvement text not null,
    encouragements_count int not null default 0 check (encouragements_count >= 0),
    captain_verified boolean not null default false,
    submitted_at timestamptz not null default now()
);

-- 12. Monthly Fund Ledger (Strictly private to member + Manager to protect monthly income)
create table if not exists public.monthly_fund_entries (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    group_member_id uuid not null references public.group_members(id) on delete cascade,
    month_key text not null,
    month_number_in_cycle int not null check (month_number_in_cycle between 1 and 6),
    is_opening_deposit boolean not null default false,
    completion_percentage int not null check (completion_percentage between 0 and 100),
    pledge_rate_percent int not null check (pledge_rate_percent in (5, 10)),
    amount_bdt numeric(12, 2) not null check (amount_bdt >= 0),
    destination text not null check (destination in ('PERSONAL_FUND', 'SADAQAH_FUND')),
    payment_status text not null default 'PAID' check (payment_status in ('PENDING', 'PAID', 'REFUNDED_SELF_REWARD')),
    published_at timestamptz not null default now(),
    unique (group_member_id, month_key)
);

-- 13. Monthly Group Sadaqah Pool & >=80% Achiever Attribution (Shared with Group)
create table if not exists public.sadaqah_disbursements (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    month_key text not null,
    total_sadaqah_bdt numeric(12, 2) not null check (total_sadaqah_bdt >= 0),
    welfare_project_title text not null,
    receipt_url text,
    credited_achiever_member_ids uuid[] not null default '{}',
    published_by uuid not null references public.profiles(id),
    published_at timestamptz not null default now(),
    unique (group_id, month_key)
);

-- ============================================================================
-- Hardened Helper Functions & RPCs (Locked search_path)
-- ============================================================================

create or replace function public.is_group_member(target_group_id uuid)
returns boolean
language sql
security definer
set search_path = ''
stable
as $$
    select exists (
        select 1 from public.group_members
        where group_id = target_group_id
          and user_id = (select auth.uid())
          and status = 'ACTIVE'
    );
$$;

create or replace function public.is_group_manager(target_group_id uuid)
returns boolean
language sql
security definer
set search_path = ''
stable
as $$
    select exists (
        select 1 from public.groups
        where id = target_group_id
          and manager_id = (select auth.uid())
    );
$$;

create or replace function public.encourage_weekly_submission(target_submission_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    update public.weekly_submissions ws
    set encouragements_count = ws.encouragements_count + 1
    where ws.id = target_submission_id
      and public.is_group_member(ws.group_id);
end;
$$;

create or replace function public.captain_verify_weekly_submission(target_submission_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    update public.weekly_submissions ws
    set captain_verified = not ws.captain_verified
    where ws.id = target_submission_id
      and (
          public.is_group_manager(ws.group_id)
          or exists (
              select 1 from public.sub_teams st
              where st.id = ws.sub_team_id
                and st.current_captain_user_id = (select auth.uid())
          )
      );
end;
$$;

-- ============================================================================
-- Row Level Security (RLS)
-- ============================================================================

alter table public.profiles enable row level security;
alter table public.member_private_finances enable row level security;
alter table public.groups enable row level security;
alter table public.sub_teams enable row level security;
alter table public.group_members enable row level security;
alter table public.member_feature_overrides enable row level security;
alter table public.goals enable row level security;
alter table public.daily_tasks enable row level security;
alter table public.habits enable row level security;
alter table public.habit_logs enable row level security;
alter table public.weekly_submissions enable row level security;
alter table public.monthly_fund_entries enable row level security;
alter table public.sadaqah_disbursements enable row level security;

create policy "Owner only private income"
    on public.member_private_finances for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Authenticated users read profiles"
    on public.profiles for select
    to authenticated using (true);

create policy "Owner updates own profile"
    on public.profiles for all
    using ((select auth.uid()) = id)
    with check ((select auth.uid()) = id);

create policy "Members view groups"
    on public.groups for select
    using (public.is_group_member(id) or manager_id = (select auth.uid()));

create policy "Managers manage groups"
    on public.groups for all
    using (manager_id = (select auth.uid()))
    with check (manager_id = (select auth.uid()));

create policy "Members view sub_teams"
    on public.sub_teams for select
    using (public.is_group_member(group_id));

create policy "Managers manage sub_teams"
    on public.sub_teams for all
    using (public.is_group_manager(group_id))
    with check (public.is_group_manager(group_id));

create policy "Members view group roster"
    on public.group_members for select
    using (public.is_group_member(group_id));

create policy "Managers manage group roster"
    on public.group_members for all
    using (public.is_group_manager(group_id))
    with check (public.is_group_manager(group_id));

create policy "Members view feature overrides"
    on public.member_feature_overrides for select
    using (
        exists (
            select 1 from public.group_members gm
            where gm.id = group_member_id
              and public.is_group_member(gm.group_id)
        )
    );

create policy "Managers manage feature overrides"
    on public.member_feature_overrides for all
    using (
        exists (
            select 1 from public.group_members gm
            where gm.id = group_member_id
              and public.is_group_manager(gm.group_id)
        )
    );

create policy "Owner manages goals"
    on public.goals for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Owner manages daily tasks"
    on public.daily_tasks for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Group members read tasks for accountability"
    on public.daily_tasks for select
    using (group_id is not null and public.is_group_member(group_id));

create policy "Owner manages habits"
    on public.habits for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Owner manages habit logs"
    on public.habit_logs for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Group reads weekly submissions"
    on public.weekly_submissions for select
    using (public.is_group_member(group_id));

create policy "Active member creates own unverified weekly submission"
    on public.weekly_submissions for insert
    with check (
        captain_verified = false
        and encouragements_count = 0
        and exists (
            select 1 from public.group_members gm
            where gm.id = group_member_id
              and gm.group_id = weekly_submissions.group_id
              and gm.user_id = (select auth.uid())
              and gm.status = 'ACTIVE'
        )
    );

-- Strictly protect individual fund entries so peers cannot deduce private monthly income
create policy "Owner or manager reads individual fund entries"
    on public.monthly_fund_entries for select
    using (
        public.is_group_manager(group_id)
        or exists (
            select 1 from public.group_members gm
            where gm.id = group_member_id
              and gm.user_id = (select auth.uid())
        )
    );

create policy "Manager publishes monthly fund results"
    on public.monthly_fund_entries for all
    using (public.is_group_manager(group_id))
    with check (public.is_group_manager(group_id));

-- Group-level Sadaqah pool & credited >=80% achievers are transparent to the whole group
create policy "Group reads sadaqah disbursements"
    on public.sadaqah_disbursements for select
    using (public.is_group_member(group_id));

create policy "Manager publishes sadaqah disbursements"
    on public.sadaqah_disbursements for all
    using (public.is_group_manager(group_id))
    with check (public.is_group_manager(group_id));
