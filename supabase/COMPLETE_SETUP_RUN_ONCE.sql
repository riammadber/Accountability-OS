-- ============================================================================
-- Accountability OS — ONE-CLICK COMPLETE SUPABASE SETUP SCRIPT
-- Paste this ENTIRE file into Supabase Dashboard -> SQL Editor -> Click "Run"
-- Safe & idempotent: creates all tables, columns, RLS privacy rules, and RPCs.
--
-- Bootstrap a Super Admin anytime in SQL Editor:
--   UPDATE public.profiles SET is_super_admin = true WHERE email = 'your@email.com';
-- ============================================================================

create extension if not exists "pgcrypto";

-- 1. User Profiles
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    full_name text not null,
    email text not null default '',
    avatar_initials text not null default 'AO',
    preferred_language text not null default 'bn' check (preferred_language in ('bn', 'en')),
    is_super_admin boolean not null default false,
    covenant_accepted_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table public.profiles add column if not exists email text not null default '';
alter table public.profiles add column if not exists is_super_admin boolean not null default false;
alter table public.profiles add column if not exists updated_at timestamptz not null default now();

-- 2. Private Monthly Income (ONLY owner can read/write)
create table if not exists public.member_private_finances (
    user_id uuid primary key references public.profiles(id) on delete cascade,
    monthly_income_bdt numeric(12, 2) not null check (monthly_income_bdt >= 0),
    updated_at timestamptz not null default now()
);

-- 3. Accountability Groups (Unlimited invites & Multi-Manager support)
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
        'WEEKLY_REVIEW_GATE',
        'SELF_EDIT_DELETE_GOALS_HABITS'
    ],
    created_at timestamptz not null default now()
);

-- 4. Sub-Teams / Squads
create table if not exists public.sub_teams (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    name text not null,
    max_members int not null default 9999 check (max_members >= 2),
    current_captain_user_id uuid references public.profiles(id),
    captain_month_key text not null,
    created_at timestamptz not null default now()
);

-- 5. Group Memberships (Includes Join Request status & public Weekly/Monthly %)
create table if not exists public.group_members (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    sub_team_id uuid references public.sub_teams(id) on delete set null,
    user_id uuid not null references public.profiles(id) on delete cascade,
    full_name text not null default '',
    avatar_initials text not null default 'AO',
    role text not null default 'MEMBER' check (role in ('MANAGER', 'CAPTAIN', 'MEMBER')),
    status text not null default 'ACTIVE' check (status in ('PENDING_APPROVAL', 'ACTIVE', 'REJECTED', 'EXITED_VALID_REASON', 'DROPPED_OUT_FORFEITED')),
    weekly_completion_percent int not null default 0 check (weekly_completion_percent between 0 and 100),
    monthly_completion_percent int not null default 0 check (monthly_completion_percent between 0 and 100),
    covenant_signed_at timestamptz not null default now(),
    joined_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (group_id, user_id)
);

alter table public.group_members add column if not exists full_name text not null default '';
alter table public.group_members add column if not exists avatar_initials text not null default 'AO';
alter table public.group_members add column if not exists weekly_completion_percent int not null default 0;
alter table public.group_members add column if not exists monthly_completion_percent int not null default 0;
alter table public.group_members add column if not exists updated_at timestamptz not null default now();

-- 6. Per-Member Feature Unlock Overrides
create table if not exists public.member_feature_overrides (
    id uuid primary key default gen_random_uuid(),
    group_member_id uuid not null references public.group_members(id) on delete cascade,
    feature_key text not null,
    is_unlocked boolean not null,
    updated_by uuid not null references public.profiles(id),
    updated_at timestamptz not null default now(),
    unique (group_member_id, feature_key)
);

-- 7. Hierarchical SMART Goals (Visible ONLY to Owner + Active Group Managers + Super Admin)
create table if not exists public.goals (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete set null,
    parent_goal_id uuid references public.goals(id) on delete cascade,
    horizon text not null check (horizon in ('ONE_YEAR', 'SIX_MONTH', 'QUARTERLY', 'MONTHLY', 'WEEKLY')),
    life_priority text not null check (life_priority in (
        'SPIRITUAL', 'CAREER_PROFESSIONAL', 'FINANCIAL', 'ACADEMIC_JOB', 'SELF_GROWTH', 'HEALTH', 'PERSONAL_GOALS'
    )),
    priority_rank text not null default 'PRIMARY_MUST_DO' check (priority_rank in ('PRIMARY_MUST_DO', 'SECONDARY_IMPORTANT')),
    period_label text not null,
    title text not null,
    reflection_current_state text not null default '',
    reflection_why_important text not null default '',
    measurable_metric text not null default '',
    target_value numeric(10, 2) not null default 100 check (target_value > 0),
    current_value numeric(10, 2) not null default 0 check (current_value >= 0),
    unit text not null default '%',
    start_date date not null default current_date,
    due_date date,
    created_at timestamptz not null default now()
);

alter table public.goals alter column group_id drop not null;

-- 8. Daily To-Dos (Strictly Private to Owner ONLY — NEVER Managers or Super Admin!)
create table if not exists public.daily_tasks (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete set null,
    weekly_goal_id uuid references public.goals(id) on delete set null,
    scheduled_date date not null,
    title text not null,
    priority_rank text not null default 'PRIMARY_MUST_DO' check (priority_rank in ('PRIMARY_MUST_DO', 'SECONDARY_IMPORTANT')),
    is_completed boolean not null default false,
    completed_at timestamptz,
    evidence_url text,
    created_at timestamptz not null default now()
);

alter table public.daily_tasks alter column group_id drop not null;

-- 9. 3-Tier Habits (Visible ONLY to Owner + Active Group Managers + Super Admin)
create table if not exists public.habits (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete set null,
    life_priority text not null check (life_priority in (
        'SPIRITUAL', 'CAREER_PROFESSIONAL', 'FINANCIAL', 'ACADEMIC_JOB', 'SELF_GROWTH', 'HEALTH', 'PERSONAL_GOALS'
    )),
    tier text not null check (tier in ('FIRST_MUST_DO', 'SECOND_IMPORTANT', 'THIRD_GOOD_TO_DO')),
    title text not null,
    target_days_per_week int not null default 7 check (target_days_per_week between 1 and 7),
    completed_days_csv text not null default 'false,false,false,false,false,false,false',
    scheduled_days_csv text not null default '',
    completed_dates_csv text not null default '',
    current_streak_days int not null default 0,
    is_active boolean not null default true,
    created_at timestamptz not null default now()
);

alter table public.habits alter column group_id drop not null;
alter table public.habits add column if not exists completed_days_csv text not null default 'false,false,false,false,false,false,false';
alter table public.habits add column if not exists scheduled_days_csv text not null default '';
alter table public.habits add column if not exists completed_dates_csv text not null default '';
alter table public.habits add column if not exists current_streak_days int not null default 0;

-- 10. Weekly Schedule Slots, Daily Progress Logs, Time Logs & Deletion Requests
create table if not exists public.weekly_schedule_slots (
    id uuid primary key,
    user_id uuid not null references public.profiles(id) on delete cascade,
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
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete set null,
    schedule_slot_id uuid references public.weekly_schedule_slots(id) on delete set null,
    weekly_goal_id uuid references public.goals(id) on delete cascade,
    log_date date not null,
    makeup_for_date date,
    completed_units numeric(10, 2) not null check (completed_units > 0),
    note text not null default '',
    created_at timestamptz not null default now()
);

create table if not exists public.daily_time_logs (
    user_id uuid not null references public.profiles(id) on delete cascade,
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
    requester_user_id uuid not null references public.profiles(id) on delete cascade,
    requester_name text not null,
    target_type text not null check (target_type in ('GOAL', 'HABIT')),
    target_id uuid not null,
    target_title text not null,
    target_meta text not null default '',
    reason text not null default '',
    status text not null default 'PENDING' check (status in ('PENDING', 'APPROVED', 'REJECTED')),
    created_date_iso date not null default current_date
);

-- 11. Weekly Submissions, Monthly Fund & Sadaqah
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
-- Helper Functions & Triggers
-- ============================================================================

create or replace function public.is_super_admin()
returns boolean language sql security definer set search_path = '' stable as $$
    select exists (select 1 from public.profiles where id = (select auth.uid()) and is_super_admin = true);
$$;

create or replace function public.is_group_member(target_group_id uuid)
returns boolean language sql security definer set search_path = '' stable as $$
    select public.is_super_admin() or exists (
        select 1 from public.group_members
        where group_id = target_group_id and user_id = (select auth.uid()) and status = 'ACTIVE'
    );
$$;

create or replace function public.is_group_manager(target_group_id uuid)
returns boolean language sql security definer set search_path = '' stable as $$
    select public.is_super_admin()
        or exists (select 1 from public.groups where id = target_group_id and manager_id = (select auth.uid()))
        or exists (
            select 1 from public.group_members
            where group_id = target_group_id and user_id = (select auth.uid()) and role = 'MANAGER' and status = 'ACTIVE'
        );
$$;

create or replace function public.guard_profile_privilege_escalation()
returns trigger language plpgsql security invoker set search_path = '' as $$
begin
    -- Allow privileged SQL Editor / service_role sessions to bootstrap initial Super Admin
    if current_user not in ('postgres', 'supabase_admin', 'service_role') then
        if tg_op = 'INSERT' and new.is_super_admin = true and not public.is_super_admin() then
            new.is_super_admin := false;
        elsif tg_op = 'UPDATE' and new.is_super_admin is distinct from old.is_super_admin and not public.is_super_admin() then
            raise exception 'Only a Super Admin can modify is_super_admin';
        end if;
    end if;
    new.updated_at := now();
    return new;
end;
$$;

drop trigger if exists trg_guard_profile_privilege on public.profiles;
create trigger trg_guard_profile_privilege
before insert or update on public.profiles
for each row execute function public.guard_profile_privilege_escalation();

create or replace function public.handle_new_auth_user()
returns trigger language plpgsql security definer set search_path = '' as $$
declare raw_name text;
begin
    raw_name := coalesce(new.raw_user_meta_data->>'full_name', split_part(coalesce(new.email, 'Member'), '@', 1));
    insert into public.profiles (id, full_name, email, avatar_initials, covenant_accepted_at)
    values (
        new.id, raw_name, coalesce(new.email, ''),
        upper(left(regexp_replace(raw_name, '\s+', '', 'g'), 2)), now()
    )
    on conflict (id) do update set email = excluded.email;
    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
after insert on auth.users
for each row execute function public.handle_new_auth_user();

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
alter table public.weekly_schedule_slots enable row level security;
alter table public.daily_progress_logs enable row level security;
alter table public.daily_time_logs enable row level security;
alter table public.deletion_requests enable row level security;
alter table public.weekly_submissions enable row level security;
alter table public.monthly_fund_entries enable row level security;
alter table public.sadaqah_disbursements enable row level security;

-- Profiles: Scoped visibility (no global PII/email enumeration!)
drop policy if exists "Authenticated users read profiles" on public.profiles;
drop policy if exists "Scoped profile visibility" on public.profiles;
create policy "Scoped profile visibility" on public.profiles for select to authenticated
    using (
        id = (select auth.uid())
        or public.is_super_admin()
        or exists (
            select 1 from public.group_members me
            join public.group_members peer on peer.group_id = me.group_id
            where me.user_id = (select auth.uid()) and me.status = 'ACTIVE'
              and peer.user_id = profiles.id
              and (peer.status = 'ACTIVE' or public.is_group_manager(me.group_id))
        )
    );

drop policy if exists "Owner updates own profile" on public.profiles;
drop policy if exists "Owner inserts own profile" on public.profiles;
drop policy if exists "Owner modifies own profile" on public.profiles;
create policy "Owner inserts own profile" on public.profiles for insert to authenticated
    with check ((select auth.uid()) = id or public.is_super_admin());
create policy "Owner modifies own profile" on public.profiles for update to authenticated
    using ((select auth.uid()) = id or public.is_super_admin())
    with check ((select auth.uid()) = id or public.is_super_admin());

-- Private Income: Strictly Owner ONLY!
drop policy if exists "Owner only private income" on public.member_private_finances;
create policy "Owner only private income" on public.member_private_finances for all
    using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

-- Groups: Active members & Managers only (prevents rejected/pending invite_code leaks)
drop policy if exists "Members view groups" on public.groups;
create policy "Members view groups" on public.groups for select
    using (public.is_group_member(id) or public.is_group_manager(id));

drop policy if exists "Managers manage groups" on public.groups;
create policy "Managers manage groups" on public.groups for update
    using (public.is_group_manager(id)) with check (public.is_group_manager(id));

-- Sub-teams
drop policy if exists "Members view sub_teams" on public.sub_teams;
create policy "Members view sub_teams" on public.sub_teams for select using (public.is_group_member(group_id));

drop policy if exists "Managers manage sub_teams" on public.sub_teams;
create policy "Managers manage sub_teams" on public.sub_teams for all
    using (public.is_group_manager(group_id)) with check (public.is_group_manager(group_id));

-- Group Roster: Peers see Weekly/Monthly %; Managers manage join requests & roster via RPCs
drop policy if exists "Members or self view group roster" on public.group_members;
create policy "Members or self view group roster" on public.group_members for select
    using (user_id = (select auth.uid()) or public.is_group_member(group_id) or public.is_group_manager(group_id));

drop policy if exists "Managers manage group roster" on public.group_members;

-- Feature Overrides
drop policy if exists "Members view feature overrides" on public.member_feature_overrides;
create policy "Members view feature overrides" on public.member_feature_overrides for select
    using (exists (select 1 from public.group_members gm where gm.id = group_member_id and public.is_group_member(gm.group_id)));

drop policy if exists "Managers manage feature overrides" on public.member_feature_overrides;
create policy "Managers manage feature overrides" on public.member_feature_overrides for all
    using (exists (select 1 from public.group_members gm where gm.id = group_member_id and public.is_group_manager(gm.group_id)))
    with check (
        updated_by = (select auth.uid())
        and exists (select 1 from public.group_members gm where gm.id = group_member_id and public.is_group_manager(gm.group_id))
    );

-- Goals: Owner SELECT/INSERT/UPDATE; Direct DELETE ONLY in Solo Mode (`group_id is null`)!
-- Grouped deletions MUST go through `resolve_item_deletion_request` or `manager_direct_delete_item`.
drop policy if exists "Owner manages own goals" on public.goals;
drop policy if exists "Owner reads own goals" on public.goals;
drop policy if exists "Owner inserts own goals" on public.goals;
drop policy if exists "Owner updates own goals" on public.goals;
drop policy if exists "Solo owner deletes ungrouped goals" on public.goals;

create policy "Owner reads own goals" on public.goals for select
    using ((select auth.uid()) = user_id);

create policy "Owner inserts own goals" on public.goals for insert
    with check ((select auth.uid()) = user_id and (group_id is null or public.is_group_member(group_id)));

create policy "Owner updates own goals" on public.goals for update
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id and (group_id is null or public.is_group_member(group_id)));

create policy "Solo owner deletes ungrouped goals" on public.goals for delete
    using ((select auth.uid()) = user_id and group_id is null);

drop policy if exists "Managers inspect member goals" on public.goals;
create policy "Managers inspect member goals" on public.goals for select
    using (
        public.is_super_admin() or (
            group_id is not null and public.is_group_manager(group_id)
            and exists (
                select 1 from public.group_members gm
                where gm.group_id = goals.group_id and gm.user_id = goals.user_id and gm.status = 'ACTIVE'
            )
        )
    );

-- Daily Progress Logs: Owner full access; Managers inspect ACTIVE members only; Peers BLOCKED
drop policy if exists "Owner manages daily progress logs" on public.daily_progress_logs;
create policy "Owner manages daily progress logs" on public.daily_progress_logs for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id and (group_id is null or public.is_group_member(group_id)));

drop policy if exists "Managers inspect member progress logs" on public.daily_progress_logs;
create policy "Managers inspect member progress logs" on public.daily_progress_logs for select
    using (
        public.is_super_admin() or (
            group_id is not null and public.is_group_manager(group_id)
            and exists (
                select 1 from public.group_members gm
                where gm.group_id = daily_progress_logs.group_id and gm.user_id = daily_progress_logs.user_id and gm.status = 'ACTIVE'
            )
        )
    );

-- Habits: Owner SELECT/INSERT/UPDATE; Direct DELETE ONLY in Solo Mode (`group_id is null`)!
drop policy if exists "Owner manages own habits" on public.habits;
drop policy if exists "Owner reads own habits" on public.habits;
drop policy if exists "Owner inserts own habits" on public.habits;
drop policy if exists "Owner updates own habits" on public.habits;
drop policy if exists "Solo owner deletes ungrouped habits" on public.habits;

create policy "Owner reads own habits" on public.habits for select
    using ((select auth.uid()) = user_id);

create policy "Owner inserts own habits" on public.habits for insert
    with check ((select auth.uid()) = user_id and (group_id is null or public.is_group_member(group_id)));

create policy "Owner updates own habits" on public.habits for update
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id and (group_id is null or public.is_group_member(group_id)));

create policy "Solo owner deletes ungrouped habits" on public.habits for delete
    using ((select auth.uid()) = user_id and group_id is null);

drop policy if exists "Managers inspect member habits" on public.habits;
create policy "Managers inspect member habits" on public.habits for select
    using (
        public.is_super_admin() or (
            group_id is not null and public.is_group_manager(group_id)
            and exists (
                select 1 from public.group_members gm
                where gm.group_id = habits.group_id and gm.user_id = habits.user_id and gm.status = 'ACTIVE'
            )
        )
    );

-- Daily To-Dos, Schedule Slots & Time Logs: Strictly private to Owner ONLY!
drop policy if exists "Owner strictly manages private daily tasks" on public.daily_tasks;
create policy "Owner strictly manages private daily tasks" on public.daily_tasks for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

drop policy if exists "Owner manages schedule slots" on public.weekly_schedule_slots;
create policy "Owner manages schedule slots" on public.weekly_schedule_slots for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

drop policy if exists "Owner manages daily time logs" on public.daily_time_logs;
create policy "Owner manages daily time logs" on public.daily_time_logs for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

-- Deletion Requests: Verified target ownership on INSERT; Managers & Super Admin view
drop policy if exists "Members view and request deletions in group" on public.deletion_requests;
create policy "Members view and request deletions in group" on public.deletion_requests for select
    using (requester_user_id = (select auth.uid()) or public.is_group_manager(group_id) or public.is_super_admin());

drop policy if exists "Member creates own pending deletion request" on public.deletion_requests;
create policy "Member creates own pending deletion request" on public.deletion_requests for insert to authenticated
    with check (
        (select auth.uid()) = requester_user_id
        and status = 'PENDING'
        and public.is_group_member(group_id)
        and (
            (target_type = 'GOAL' and exists (
                select 1 from public.goals g
                where g.id = target_id and g.user_id = (select auth.uid()) and g.group_id = deletion_requests.group_id
            ))
            or (target_type = 'HABIT' and exists (
                select 1 from public.habits h
                where h.id = target_id and h.user_id = (select auth.uid()) and h.group_id = deletion_requests.group_id
            ))
        )
    );

-- Weekly Submissions, Fund & Sadaqah
drop policy if exists "Group reads weekly submissions" on public.weekly_submissions;
create policy "Group reads weekly submissions" on public.weekly_submissions for select
    using (public.is_group_member(group_id));

drop policy if exists "Active member creates own unverified weekly submission" on public.weekly_submissions;
create policy "Active member creates own unverified weekly submission" on public.weekly_submissions for insert
    with check (
        captain_verified = false and encouragements_count = 0
        and exists (
            select 1 from public.group_members gm
            where gm.id = group_member_id and gm.group_id = weekly_submissions.group_id
              and gm.user_id = (select auth.uid()) and gm.status = 'ACTIVE'
        )
    );

drop policy if exists "Owner or manager reads individual fund entries" on public.monthly_fund_entries;
create policy "Owner or manager reads individual fund entries" on public.monthly_fund_entries for select
    using (
        public.is_super_admin()
        or exists (
            select 1 from public.group_members gm
            where gm.id = group_member_id and gm.user_id = (select auth.uid())
        )
        or (
            public.is_group_manager(group_id)
            and exists (
                select 1 from public.group_members gm
                where gm.id = group_member_id and gm.group_id = monthly_fund_entries.group_id
            )
        )
    );

drop policy if exists "Manager publishes monthly fund results" on public.monthly_fund_entries;
create policy "Manager publishes monthly fund results" on public.monthly_fund_entries for all
    using (public.is_group_manager(group_id))
    with check (
        public.is_group_manager(group_id)
        and exists (
            select 1 from public.group_members gm
            where gm.id = group_member_id and gm.group_id = monthly_fund_entries.group_id
        )
    );

drop policy if exists "Group reads sadaqah disbursements" on public.sadaqah_disbursements;
create policy "Group reads sadaqah disbursements" on public.sadaqah_disbursements for select
    using (public.is_group_member(group_id));

drop policy if exists "Manager publishes sadaqah disbursements" on public.sadaqah_disbursements;
create policy "Manager publishes sadaqah disbursements" on public.sadaqah_disbursements for all
    using (public.is_group_manager(group_id))
    with check (public.is_group_manager(group_id));

-- ============================================================================
-- Hardened SECURITY DEFINER RPCs
-- ============================================================================

create or replace function public.create_accountability_group(p_name text, p_description text default '')
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_group_id uuid := gen_random_uuid();
    v_team_id uuid := gen_random_uuid();
    v_member_id uuid := gen_random_uuid();
    v_code text;
    v_month_key text := to_char(now(), 'YYYY-MM');
    v_profile record;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if btrim(coalesce(p_name, '')) = '' then raise exception 'Group name is required'; end if;
    select full_name, avatar_initials into v_profile from public.profiles where id = v_uid;
    loop
        v_code := 'AOS-' || upper(encode(extensions.gen_random_bytes(4), 'hex'));
        exit when not exists (select 1 from public.groups where invite_code = v_code);
    end loop;
    insert into public.groups (id, name, description, invite_code, manager_id, cycle_start_month)
    values (v_group_id, btrim(p_name), coalesce(p_description, ''), v_code, v_uid, v_month_key);
    insert into public.sub_teams (id, group_id, name, max_members, current_captain_user_id, captain_month_key)
    values (v_team_id, v_group_id, 'Main Squad', 9999, v_uid, v_month_key);
    insert into public.group_members (id, group_id, sub_team_id, user_id, full_name, avatar_initials, role, status)
    values (
        v_member_id, v_group_id, v_team_id, v_uid,
        coalesce(v_profile.full_name, 'Manager'), coalesce(v_profile.avatar_initials, 'MG'),
        'MANAGER', 'ACTIVE'
    );
    return jsonb_build_object(
        'group_id', v_group_id,
        'invite_code', v_code,
        'sub_team_id', v_team_id,
        'member_id', v_member_id
    );
end;
$$;

create or replace function public.request_join_group_by_code(p_invite_code text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_code text := upper(btrim(coalesce(p_invite_code, '')));
    v_group record;
    v_team_id uuid;
    v_existing record;
    v_profile record;
    v_member_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select id, name, invite_code into v_group from public.groups where upper(invite_code) = v_clean_code limit 1;
    if v_group.id is null then raise exception 'Invalid group invite code'; end if;

    select id, status into v_existing from public.group_members where group_id = v_group.id and user_id = v_uid limit 1;
    if v_existing.id is not null then
        if v_existing.status = 'ACTIVE' then
            return jsonb_build_object('group_id', v_group.id, 'group_name', v_group.name, 'status', 'ACTIVE', 'member_id', v_existing.id);
        elsif v_existing.status in ('REJECTED', 'DROPPED_OUT_FORFEITED') then
            raise exception 'Join request was declined by the Group Manager';
        end if;
        update public.group_members
        set role = 'MEMBER', status = 'PENDING_APPROVAL', updated_at = now()
        where id = v_existing.id
        returning id into v_member_id;
    else
        select id into v_team_id from public.sub_teams where group_id = v_group.id order by created_at asc limit 1;
        select full_name, avatar_initials into v_profile from public.profiles where id = v_uid;
        v_member_id := gen_random_uuid();
        insert into public.group_members (id, group_id, sub_team_id, user_id, full_name, avatar_initials, role, status)
        values (
            v_member_id, v_group.id, v_team_id, v_uid,
            coalesce(v_profile.full_name, 'Member'), coalesce(v_profile.avatar_initials, 'MB'),
            'MEMBER', 'PENDING_APPROVAL'
        );
    end if;
    return jsonb_build_object('group_id', v_group.id, 'group_name', v_group.name, 'status', 'PENDING_APPROVAL', 'member_id', v_member_id);
end;
$$;

create or replace function public.resolve_group_join_request(p_member_id uuid, p_approve boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare v_target record;
begin
    if (select auth.uid()) is null then raise exception 'Authentication required'; end if;
    select id, group_id, status into v_target from public.group_members where id = p_member_id for update;
    if v_target.id is null or not public.is_group_manager(v_target.group_id) then
        raise exception 'Manager authorization required';
    end if;
    if v_target.status <> 'PENDING_APPROVAL' then
        raise exception 'Join request is no longer pending';
    end if;
    update public.group_members
    set role = 'MEMBER',
        status = case when p_approve then 'ACTIVE' else 'REJECTED' end,
        updated_at = now()
    where id = p_member_id;
end;
$$;

create or replace function public.set_member_manager_role(p_member_id uuid, p_make_manager boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_target record;
    v_active_managers int;
    v_next_manager_uid uuid;
begin
    if (select auth.uid()) is null then raise exception 'Authentication required'; end if;
    select id, group_id, user_id, role, status into v_target from public.group_members where id = p_member_id for update;
    if v_target.id is not null then
        perform 1 from public.groups where id = v_target.group_id for update;
    end if;
    if v_target.id is null or not public.is_group_manager(v_target.group_id) then
        raise exception 'Manager authorization required';
    end if;
    if p_make_manager and v_target.status <> 'ACTIVE' then
        raise exception 'Only active group members can be promoted to Co-Manager';
    end if;
    if not p_make_manager and v_target.role = 'MANAGER' then
        select count(*) into v_active_managers
        from public.group_members
        where group_id = v_target.group_id and role = 'MANAGER' and status = 'ACTIVE';
        if v_active_managers <= 1 and not public.is_super_admin() then
            raise exception 'Cannot demote the last active Manager';
        end if;
    end if;

    update public.group_members
    set role = case when p_make_manager then 'MANAGER' else 'MEMBER' end,
        updated_at = now()
    where id = p_member_id;

    -- Keep groups.manager_id synced if the primary manager was demoted
    if not p_make_manager then
        select user_id into v_next_manager_uid
        from public.group_members
        where group_id = v_target.group_id and role = 'MANAGER' and status = 'ACTIVE' and user_id <> v_target.user_id
        order by joined_at asc
        limit 1;

        if v_next_manager_uid is not null then
            update public.groups
            set manager_id = v_next_manager_uid
            where id = v_target.group_id and manager_id = v_target.user_id;
        end if;
    end if;
end;
$$;

create or replace function public.sync_my_progress_percentages(p_group_id uuid, p_weekly_pct int, p_monthly_pct int)
returns void language plpgsql security definer set search_path = '' as $$
begin
    if (select auth.uid()) is null then raise exception 'Authentication required'; end if;
    update public.group_members
    set weekly_completion_percent = least(100, greatest(0, p_weekly_pct)),
        monthly_completion_percent = least(100, greatest(0, p_monthly_pct)),
        updated_at = now()
    where group_id = p_group_id and user_id = (select auth.uid()) and status = 'ACTIVE';
end;
$$;

create or replace function public.resolve_item_deletion_request(p_request_id uuid, p_approve boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_req record;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select * into v_req from public.deletion_requests where id = p_request_id for update;
    if v_req.id is null or v_req.status <> 'PENDING' then
        raise exception 'Pending deletion request not found';
    end if;
    if not public.is_group_manager(v_req.group_id) then
        raise exception 'Manager authorization required';
    end if;
    if v_req.requester_user_id = v_uid and not public.is_super_admin() then
        raise exception 'Managers cannot approve their own Goal/Habit deletion request. Another Manager or Super Admin must approve.';
    end if;

    if p_approve then
        if v_req.target_type = 'GOAL' then
            delete from public.goals
            where id = v_req.target_id
              and user_id = v_req.requester_user_id
              and group_id = v_req.group_id
              and (user_id <> v_uid or public.is_super_admin());
        elsif v_req.target_type = 'HABIT' then
            delete from public.habits
            where id = v_req.target_id
              and user_id = v_req.requester_user_id
              and group_id = v_req.group_id
              and (user_id <> v_uid or public.is_super_admin());
        end if;
        update public.deletion_requests set status = 'APPROVED' where id = p_request_id;
    else
        update public.deletion_requests set status = 'REJECTED' where id = p_request_id;
    end if;
end;
$$;

create or replace function public.manager_direct_delete_item(p_target_type text, p_target_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_owner_id uuid;
    v_group_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if p_target_type = 'GOAL' then
        select user_id, group_id into v_owner_id, v_group_id from public.goals where id = p_target_id;
    elsif p_target_type = 'HABIT' then
        select user_id, group_id into v_owner_id, v_group_id from public.habits where id = p_target_id;
    else
        raise exception 'Unsupported target type';
    end if;

    if v_owner_id is null then return; end if;
    if not public.is_super_admin() then
        if v_group_id is null or not public.is_group_manager(v_group_id) then
            raise exception 'Manager authorization required';
        end if;
        if v_owner_id = v_uid then
            raise exception 'Managers cannot directly delete their own Goal or Habit. Submit a request for another Co-Manager.';
        end if;
    end if;

    if p_target_type = 'GOAL' then
        delete from public.goals where id = p_target_id;
    else
        delete from public.habits where id = p_target_id;
    end if;
    delete from public.deletion_requests where target_type = p_target_type and target_id = p_target_id;
end;
$$;

create or replace function public.encourage_weekly_submission(target_submission_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
    if (select auth.uid()) is null then raise exception 'Authentication required'; end if;
    update public.weekly_submissions ws set encouragements_count = ws.encouragements_count + 1
    where ws.id = target_submission_id and public.is_group_member(ws.group_id);
end;
$$;

create or replace function public.captain_verify_weekly_submission(target_submission_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
    if (select auth.uid()) is null then raise exception 'Authentication required'; end if;
    update public.weekly_submissions ws set captain_verified = not ws.captain_verified
    where ws.id = target_submission_id and (
        public.is_group_manager(ws.group_id)
        or (
            public.is_group_member(ws.group_id)
            and exists (
                select 1 from public.sub_teams st
                where st.id = ws.sub_team_id and st.current_captain_user_id = (select auth.uid())
            )
        )
    );
end;
$$;

-- Restrict RPC execute permissions strictly to authenticated users
revoke all on function public.create_accountability_group(text, text) from public, anon;
grant execute on function public.create_accountability_group(text, text) to authenticated;

revoke all on function public.request_join_group_by_code(text) from public, anon;
grant execute on function public.request_join_group_by_code(text) to authenticated;

revoke all on function public.resolve_group_join_request(uuid, boolean) from public, anon;
grant execute on function public.resolve_group_join_request(uuid, boolean) to authenticated;

revoke all on function public.set_member_manager_role(uuid, boolean) from public, anon;
grant execute on function public.set_member_manager_role(uuid, boolean) to authenticated;

revoke all on function public.sync_my_progress_percentages(uuid, int, int) from public, anon;
grant execute on function public.sync_my_progress_percentages(uuid, int, int) to authenticated;

revoke all on function public.resolve_item_deletion_request(uuid, boolean) from public, anon;
grant execute on function public.resolve_item_deletion_request(uuid, boolean) to authenticated;

revoke all on function public.manager_direct_delete_item(text, uuid) from public, anon;
grant execute on function public.manager_direct_delete_item(text, uuid) to authenticated;

revoke all on function public.encourage_weekly_submission(uuid) from public, anon;
grant execute on function public.encourage_weekly_submission(uuid) to authenticated;

revoke all on function public.captain_verify_weekly_submission(uuid) from public, anon;
grant execute on function public.captain_verify_weekly_submission(uuid) to authenticated;

create or replace function public.set_sub_team_captain(
    p_sub_team_id uuid,
    p_member_id uuid default null
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_team record;
    v_target record;
    v_month_key text := to_char(now(), 'YYYY-MM');
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select id, group_id into v_team from public.sub_teams where id = p_sub_team_id for update;
    if v_team.id is null or not public.is_group_manager(v_team.group_id) then
        raise exception 'Manager authorization required';
    end if;

    update public.group_members
    set role = 'MEMBER', updated_at = now()
    where sub_team_id = p_sub_team_id and role = 'CAPTAIN';

    if p_member_id is null then
        update public.sub_teams
        set current_captain_user_id = null, captain_month_key = v_month_key
        where id = p_sub_team_id;
        return;
    end if;

    select id, group_id, user_id, role, status
    into v_target
    from public.group_members
    where id = p_member_id and group_id = v_team.group_id
    for update;

    if v_target.id is null or v_target.status <> 'ACTIVE' then
        raise exception 'Active group member not found';
    end if;
    if v_target.role = 'MANAGER' then
        raise exception 'Managers already hold full verification rights; select a regular member as Captain';
    end if;

    update public.group_members
    set role = 'CAPTAIN', sub_team_id = p_sub_team_id, updated_at = now()
    where id = p_member_id;

    update public.sub_teams
    set current_captain_user_id = v_target.user_id, captain_month_key = v_month_key
    where id = p_sub_team_id;
end;
$$;

revoke all on function public.set_sub_team_captain(uuid, uuid) from public, anon;
grant execute on function public.set_sub_team_captain(uuid, uuid) to authenticated;

-- ============================================================================
-- Migration 011: Trial & 6M Schedule, Measurable Habits, Sync Fixes,
-- Remove Member, Self-Leave Group, Manager Step-Down & Unlocked Self-Delete
-- ============================================================================

alter table public.profiles add column if not exists trial_start_date date;
alter table public.profiles add column if not exists trial_end_date date;
alter table public.profiles add column if not exists program_start_date date;

alter table public.group_members add column if not exists trial_start_date date;
alter table public.group_members add column if not exists trial_end_date date;
alter table public.group_members add column if not exists program_start_date date;

alter table public.habits add column if not exists measurement_mode text not null default 'CHECKBOX';
alter table public.habits add column if not exists daily_target_value numeric(10, 2) not null default 1;
alter table public.habits add column if not exists unit text not null default '';
alter table public.habits add column if not exists daily_logged_units_json text not null default '{}';

-- Guard against direct group_id detach bypass via REST UPDATE
create or replace function public.guard_grouped_item_detach()
returns trigger language plpgsql security invoker set search_path = '' as $$
begin
    if current_user not in ('postgres', 'supabase_admin', 'service_role')
       and not public.is_super_admin()
       and old.group_id is not null
       and new.group_id is distinct from old.group_id then
        raise exception 'Cannot detach or move a grouped item directly';
    end if;
    return new;
end;
$$;

drop trigger if exists trg_guard_goals_group_detach on public.goals;
create trigger trg_guard_goals_group_detach
before update on public.goals
for each row execute function public.guard_grouped_item_detach();

drop trigger if exists trg_guard_habits_group_detach on public.habits;
create trigger trg_guard_habits_group_detach
before update on public.habits
for each row execute function public.guard_grouped_item_detach();

drop trigger if exists trg_guard_logs_group_detach on public.daily_progress_logs;
create trigger trg_guard_logs_group_detach
before update on public.daily_progress_logs
for each row execute function public.guard_grouped_item_detach();

create or replace function public.is_group_manager(target_group_id uuid)
returns boolean language sql security definer set search_path = '' stable as $$
    select public.is_super_admin()
        or exists (
            select 1 from public.group_members
            where group_id = target_group_id
              and user_id = (select auth.uid())
              and role = 'MANAGER'
              and status = 'ACTIVE'
        );
$$;

create or replace function public.request_join_group_by_code(p_invite_code text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_code text := upper(btrim(coalesce(p_invite_code, '')));
    v_group record;
    v_team_id uuid;
    v_existing record;
    v_profile record;
    v_member_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select id, name, invite_code into v_group from public.groups where upper(invite_code) = v_clean_code limit 1;
    if v_group.id is null then raise exception 'Invalid group invite code'; end if;

    select full_name, avatar_initials, trial_start_date, trial_end_date, program_start_date
    into v_profile
    from public.profiles where id = v_uid;

    select id, status into v_existing from public.group_members where group_id = v_group.id and user_id = v_uid limit 1;
    if v_existing.id is not null then
        if v_existing.status = 'ACTIVE' then
            return jsonb_build_object('group_id', v_group.id, 'group_name', v_group.name, 'status', 'ACTIVE', 'member_id', v_existing.id);
        elsif v_existing.status in ('REJECTED', 'DROPPED_OUT_FORFEITED') then
            raise exception 'Join request was declined by the Group Manager';
        end if;
        update public.group_members
        set role = 'MEMBER',
            status = 'PENDING_APPROVAL',
            full_name = coalesce(nullif(v_profile.full_name, ''), full_name),
            avatar_initials = coalesce(nullif(v_profile.avatar_initials, ''), avatar_initials),
            trial_start_date = v_profile.trial_start_date,
            trial_end_date = v_profile.trial_end_date,
            program_start_date = v_profile.program_start_date,
            updated_at = now()
        where id = v_existing.id
        returning id into v_member_id;
    else
        select id into v_team_id from public.sub_teams where group_id = v_group.id order by created_at asc limit 1;
        v_member_id := gen_random_uuid();
        insert into public.group_members (
            id, group_id, sub_team_id, user_id, full_name, avatar_initials, role, status,
            trial_start_date, trial_end_date, program_start_date
        )
        values (
            v_member_id, v_group.id, v_team_id, v_uid,
            coalesce(v_profile.full_name, 'Member'), coalesce(v_profile.avatar_initials, 'MB'),
            'MEMBER', 'PENDING_APPROVAL',
            v_profile.trial_start_date, v_profile.trial_end_date, v_profile.program_start_date
        );
    end if;
    return jsonb_build_object('group_id', v_group.id, 'group_name', v_group.name, 'status', 'PENDING_APPROVAL', 'member_id', v_member_id);
end;
$$;

create or replace function public.remove_group_member(p_member_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_target record;
    v_other_managers int;
    v_next_manager_uid uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select id, group_id, user_id, role, status into v_target
    from public.group_members where id = p_member_id for update;

    if v_target.id is null then return; end if;
    perform 1 from public.groups where id = v_target.group_id for update;
    if not public.is_group_manager(v_target.group_id) then
        raise exception 'Manager authorization required';
    end if;
    if v_target.user_id = v_uid then
        raise exception 'Use Leave Group to exit the group yourself';
    end if;
    if v_target.role = 'MANAGER' and v_target.status = 'ACTIVE' then
        select count(*) into v_other_managers
        from public.group_members
        where group_id = v_target.group_id and role = 'MANAGER' and status = 'ACTIVE' and id <> v_target.id;
        if v_other_managers <= 0 and not public.is_super_admin() then
            raise exception 'Cannot remove the last active Manager';
        end if;
    end if;

    update public.group_members
    set status = 'DROPPED_OUT_FORFEITED',
        role = 'MEMBER',
        updated_at = now()
    where id = p_member_id;

    update public.sub_teams
    set current_captain_user_id = null
    where group_id = v_target.group_id and current_captain_user_id = v_target.user_id;

    select user_id into v_next_manager_uid
    from public.group_members
    where group_id = v_target.group_id and role = 'MANAGER' and status = 'ACTIVE' and user_id <> v_target.user_id
    order by joined_at asc
    limit 1;
    if v_next_manager_uid is not null then
        update public.groups
        set manager_id = v_next_manager_uid
        where id = v_target.group_id and manager_id = v_target.user_id;
    end if;

    update public.goals set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    update public.habits set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    update public.daily_progress_logs set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    update public.weekly_schedule_slots set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    delete from public.member_feature_overrides where group_member_id = p_member_id;
    delete from public.deletion_requests where group_id = v_target.group_id and requester_user_id = v_target.user_id and status = 'PENDING';
end;
$$;

create or replace function public.leave_accountability_group(p_group_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_me record;
    v_other_active_members int;
    v_other_active_managers int;
    v_next_manager_uid uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    perform 1 from public.groups where id = p_group_id for update;
    select id, group_id, user_id, role, status into v_me
    from public.group_members
    where group_id = p_group_id and user_id = v_uid
    for update;

    if v_me.id is null or v_me.status <> 'ACTIVE' then return; end if;

    select count(*) into v_other_active_members
    from public.group_members
    where group_id = p_group_id and status = 'ACTIVE' and user_id <> v_uid;

    select count(*) into v_other_active_managers
    from public.group_members
    where group_id = p_group_id and status = 'ACTIVE' and role = 'MANAGER' and user_id <> v_uid;

    if v_me.role = 'MANAGER' and v_other_active_members > 0 and v_other_active_managers <= 0 then
        raise exception 'You are the only Manager. Promote another active member to Manager before leaving.';
    end if;

    update public.group_members
    set status = 'EXITED_VALID_REASON',
        role = 'MEMBER',
        updated_at = now()
    where id = v_me.id;

    update public.sub_teams
    set current_captain_user_id = null
    where group_id = p_group_id and current_captain_user_id = v_uid;

    if v_other_active_managers > 0 then
        select user_id into v_next_manager_uid
        from public.group_members
        where group_id = p_group_id and role = 'MANAGER' and status = 'ACTIVE' and user_id <> v_uid
        order by joined_at asc
        limit 1;
        if v_next_manager_uid is not null then
            update public.groups set manager_id = v_next_manager_uid
            where id = p_group_id and manager_id = v_uid;
        end if;
    end if;

    update public.goals set group_id = null where user_id = v_uid and group_id = p_group_id;
    update public.habits set group_id = null where user_id = v_uid and group_id = p_group_id;
    update public.daily_progress_logs set group_id = null where user_id = v_uid and group_id = p_group_id;
    update public.weekly_schedule_slots set group_id = null where user_id = v_uid and group_id = p_group_id;
    delete from public.member_feature_overrides where group_member_id = v_me.id;
    delete from public.deletion_requests where group_id = p_group_id and requester_user_id = v_uid and status = 'PENDING';
end;
$$;

create or replace function public.step_down_as_manager(p_group_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_me record;
    v_other_active_managers int;
    v_next_manager_uid uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    perform 1 from public.groups where id = p_group_id for update;
    select id, group_id, user_id, role, status into v_me
    from public.group_members
    where group_id = p_group_id and user_id = v_uid and status = 'ACTIVE'
    for update;

    if v_me.id is null or v_me.role <> 'MANAGER' then
        raise exception 'You are not currently an active Manager of this group';
    end if;

    select count(*) into v_other_active_managers
    from public.group_members
    where group_id = p_group_id and role = 'MANAGER' and status = 'ACTIVE' and user_id <> v_uid;

    if v_other_active_managers <= 0 and not public.is_super_admin() then
        raise exception 'At least one other active Manager is required before stepping down.';
    end if;

    update public.group_members
    set role = 'MEMBER', updated_at = now()
    where id = v_me.id;

    select user_id into v_next_manager_uid
    from public.group_members
    where group_id = p_group_id and role = 'MANAGER' and status = 'ACTIVE' and user_id <> v_uid
    order by joined_at asc
    limit 1;
    if v_next_manager_uid is not null then
        update public.groups set manager_id = v_next_manager_uid
        where id = p_group_id and manager_id = v_uid;
    end if;
end;
$$;

create or replace function public.update_group_enabled_features(
    p_group_id uuid,
    p_enabled_features text[]
)
returns void language plpgsql security definer set search_path = '' as $$
begin
    if (select auth.uid()) is null then raise exception 'Authentication required'; end if;
    if not public.is_group_manager(p_group_id) then
        raise exception 'Manager authorization required';
    end if;
    update public.groups
    set enabled_features = coalesce(p_enabled_features, array[]::text[])
    where id = p_group_id;
end;
$$;

create or replace function public.update_my_program_schedule(
    p_trial_start date default null,
    p_trial_end date default null,
    p_program_start date default null
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if p_trial_start is not null and p_trial_end is not null and p_trial_end < p_trial_start then
        raise exception 'Trial end date cannot be earlier than trial start date';
    end if;
    update public.profiles
    set trial_start_date = p_trial_start,
        trial_end_date = p_trial_end,
        program_start_date = p_program_start,
        updated_at = now()
    where id = v_uid;

    update public.group_members
    set trial_start_date = p_trial_start,
        trial_end_date = p_trial_end,
        program_start_date = p_program_start,
        updated_at = now()
    where user_id = v_uid and status in ('ACTIVE', 'PENDING_APPROVAL');
end;
$$;

create or replace function public.self_delete_unlocked_item(
    p_target_type text,
    p_target_id uuid
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_owner_id uuid;
    v_group_id uuid;
    v_member_id uuid;
    v_override boolean;
    v_group_enabled boolean;
    v_is_unlocked boolean := false;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;

    if p_target_type = 'GOAL' then
        select user_id, group_id into v_owner_id, v_group_id from public.goals where id = p_target_id;
    elsif p_target_type = 'HABIT' then
        select user_id, group_id into v_owner_id, v_group_id from public.habits where id = p_target_id;
    else
        raise exception 'Unsupported target type';
    end if;

    if v_owner_id is null then return; end if;
    if v_owner_id <> v_uid and not public.is_super_admin() then
        raise exception 'You can only self-delete your own Goal or Habit';
    end if;

    if v_group_id is null or public.is_super_admin() then
        v_is_unlocked := true;
    else
        select id into v_member_id
        from public.group_members
        where group_id = v_group_id and user_id = v_uid and status = 'ACTIVE'
        limit 1;

        if v_member_id is not null then
            select is_unlocked into v_override
            from public.member_feature_overrides
            where group_member_id = v_member_id and feature_key = 'SELF_EDIT_DELETE_GOALS_HABITS'
            limit 1;
        end if;

        select ('SELF_EDIT_DELETE_GOALS_HABITS' = any(enabled_features)) into v_group_enabled
        from public.groups where id = v_group_id;

        v_is_unlocked := coalesce(v_override, v_group_enabled, false);
    end if;

    if not v_is_unlocked then
        raise exception 'Self-delete is currently locked by Group Manager. Submit a deletion request instead.';
    end if;

    if p_target_type = 'GOAL' then
        delete from public.goals where id = p_target_id and user_id = v_owner_id;
    else
        delete from public.habits where id = p_target_id and user_id = v_owner_id;
    end if;
    delete from public.deletion_requests where target_type = p_target_type and target_id = p_target_id;
end;
$$;

revoke all on function public.remove_group_member(uuid) from public, anon;
grant execute on function public.remove_group_member(uuid) to authenticated;

revoke all on function public.leave_accountability_group(uuid) from public, anon;
grant execute on function public.leave_accountability_group(uuid) to authenticated;

revoke all on function public.step_down_as_manager(uuid) from public, anon;
grant execute on function public.step_down_as_manager(uuid) to authenticated;

revoke all on function public.update_group_enabled_features(uuid, text[]) from public, anon;
grant execute on function public.update_group_enabled_features(uuid, text[]) to authenticated;

revoke all on function public.update_my_program_schedule(date, date, date) from public, anon;
grant execute on function public.update_my_program_schedule(date, date, date) to authenticated;

revoke all on function public.self_delete_unlocked_item(text, uuid) from public, anon;
grant execute on function public.self_delete_unlocked_item(text, uuid) to authenticated;


-- ============================================================================
-- Performance Indexes (OPT-04) + Single-RPC Snapshot & Fingerprint (OPT-01, OPT-03)
-- ============================================================================

create index if not exists idx_group_members_user_status on public.group_members (user_id, status);
create index if not exists idx_group_members_group_status on public.group_members (group_id, status);
create index if not exists idx_group_members_group_role_status on public.group_members (group_id, role, status);
create index if not exists idx_sub_teams_group on public.sub_teams (group_id);
create index if not exists idx_member_feature_overrides_member on public.member_feature_overrides (group_member_id);
create index if not exists idx_goals_user_horizon on public.goals (user_id, horizon);
create index if not exists idx_goals_group_user on public.goals (group_id, user_id);
create index if not exists idx_goals_parent on public.goals (parent_goal_id);
create index if not exists idx_daily_progress_logs_user_date on public.daily_progress_logs (user_id, log_date);
create index if not exists idx_daily_progress_logs_goal on public.daily_progress_logs (weekly_goal_id);
create index if not exists idx_weekly_schedule_slots_user on public.weekly_schedule_slots (user_id);
create index if not exists idx_weekly_schedule_slots_goal on public.weekly_schedule_slots (weekly_goal_id);
create index if not exists idx_habits_user on public.habits (user_id);
create index if not exists idx_habits_group_user on public.habits (group_id, user_id);
create index if not exists idx_daily_tasks_user_date on public.daily_tasks (user_id, scheduled_date);
create index if not exists idx_daily_time_logs_user_date on public.daily_time_logs (user_id, date_iso);
create index if not exists idx_deletion_requests_group_status on public.deletion_requests (group_id, status);
create index if not exists idx_deletion_requests_target on public.deletion_requests (target_type, target_id);
create index if not exists idx_weekly_submissions_group on public.weekly_submissions (group_id);
create index if not exists idx_monthly_fund_entries_member_month on public.monthly_fund_entries (group_member_id, month_key);
create index if not exists idx_sadaqah_disbursements_group_month on public.sadaqah_disbursements (group_id, month_key);

create or replace function public.pull_cloud_snapshot(
    p_known_fingerprint text default null
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_active_group_id uuid;
    v_active_member_id uuid;
    v_has_pending_join boolean := false;
    v_is_super_admin boolean := false;
    v_payload jsonb;
    v_fingerprint text;
begin
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    select coalesce(is_super_admin, false) into v_is_super_admin
    from public.profiles where id = v_uid;

    select gm.group_id, gm.id into v_active_group_id, v_active_member_id
    from public.group_members gm
    where gm.user_id = v_uid and gm.status = 'ACTIVE'
    order by gm.joined_at asc
    limit 1;

    if v_active_group_id is null then
        select exists (
            select 1 from public.group_members gm
            where gm.user_id = v_uid and gm.status = 'PENDING_APPROVAL'
        ) into v_has_pending_join;
    end if;

    v_payload := jsonb_build_object(
        'profile', (select to_jsonb(p) from public.profiles p where p.id = v_uid limit 1),
        'group', case when v_active_group_id is not null then (
            select to_jsonb(g) from public.groups g where g.id = v_active_group_id limit 1
        ) else null end,
        'has_pending_join', v_has_pending_join,
        'sub_teams', case when v_active_group_id is not null then coalesce((
            select jsonb_agg(to_jsonb(st) order by st.id) from public.sub_teams st where st.group_id = v_active_group_id
        ), '[]'::jsonb) else '[]'::jsonb end,
        'members', case when v_active_group_id is not null then coalesce((
            select jsonb_agg(to_jsonb(m) order by m.id) from public.group_members m where m.group_id = v_active_group_id
        ), '[]'::jsonb) else '[]'::jsonb end,
        'feature_overrides', case when v_active_group_id is not null then coalesce((
            select jsonb_agg(to_jsonb(fo) order by fo.id)
            from public.member_feature_overrides fo
            where fo.group_member_id in (select m2.id from public.group_members m2 where m2.group_id = v_active_group_id)
        ), '[]'::jsonb) else '[]'::jsonb end,
        'my_goals', coalesce((select jsonb_agg(to_jsonb(gl) order by gl.id) from public.goals gl where gl.user_id = v_uid), '[]'::jsonb),
        'my_progress_logs', coalesce((select jsonb_agg(to_jsonb(pl) order by pl.id) from public.daily_progress_logs pl where pl.user_id = v_uid), '[]'::jsonb),
        'my_schedule_slots', coalesce((select jsonb_agg(to_jsonb(ss) order by ss.id) from public.weekly_schedule_slots ss where ss.user_id = v_uid), '[]'::jsonb),
        'my_habits', coalesce((select jsonb_agg(to_jsonb(hb) order by hb.id) from public.habits hb where hb.user_id = v_uid), '[]'::jsonb),
        'my_daily_tasks', coalesce((select jsonb_agg(to_jsonb(dt) order by dt.id) from public.daily_tasks dt where dt.user_id = v_uid), '[]'::jsonb),
        'my_time_logs', coalesce((select jsonb_agg(to_jsonb(tl) order by tl.date_iso) from public.daily_time_logs tl where tl.user_id = v_uid), '[]'::jsonb),
        'my_private_finance', (select to_jsonb(pf) from public.member_private_finances pf where pf.user_id = v_uid limit 1),
        'deletion_requests', case
            when v_is_super_admin then coalesce((select jsonb_agg(to_jsonb(dr) order by dr.id) from public.deletion_requests dr), '[]'::jsonb)
            when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(dr) order by dr.id) from public.deletion_requests dr where dr.group_id = v_active_group_id), '[]'::jsonb)
            else '[]'::jsonb end,
        'weekly_submissions', case when v_active_group_id is not null then coalesce((
            select jsonb_agg(to_jsonb(ws) order by ws.id) from public.weekly_submissions ws where ws.group_id = v_active_group_id
        ), '[]'::jsonb) else '[]'::jsonb end,
        'my_fund_entries', case when v_active_member_id is not null then coalesce((
            select jsonb_agg(to_jsonb(fe) order by fe.id) from public.monthly_fund_entries fe where fe.group_member_id = v_active_member_id
        ), '[]'::jsonb) else '[]'::jsonb end,
        'sadaqah_disbursements', case when v_active_group_id is not null then coalesce((
            select jsonb_agg(to_jsonb(sd) order by sd.id) from public.sadaqah_disbursements sd where sd.group_id = v_active_group_id
        ), '[]'::jsonb) else '[]'::jsonb end
    );

    v_fingerprint := md5(v_payload::text);
    if p_known_fingerprint is not null and p_known_fingerprint = v_fingerprint then
        return jsonb_build_object('unchanged', true, 'fingerprint', v_fingerprint);
    end if;

    return v_payload || jsonb_build_object('unchanged', false, 'fingerprint', v_fingerprint);
end;
$$;

revoke all on function public.pull_cloud_snapshot(text) from public, anon;
grant execute on function public.pull_cloud_snapshot(text) to authenticated;


-- ============================================================================
-- Migration 013: Add Member by Email + Group Invitations (Direct if Solo, Request if Grouped)
-- ============================================================================

create index if not exists idx_profiles_lower_email on public.profiles (lower(email));

create table if not exists public.group_invitations (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    group_name text not null,
    sub_team_id uuid references public.sub_teams(id) on delete set null,
    invited_user_id uuid not null references public.profiles(id) on delete cascade,
    invited_email text not null,
    invited_user_name text not null default '',
    invited_by_user_id uuid not null references public.profiles(id) on delete cascade,
    invited_by_name text not null default '',
    status text not null default 'PENDING'
        check (status in ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    responded_at timestamptz,
    unique (group_id, invited_user_id)
);

create index if not exists idx_group_invitations_invited_status on public.group_invitations (invited_user_id, status);
create index if not exists idx_group_invitations_group_status on public.group_invitations (group_id, status);

alter table public.group_invitations enable row level security;

drop policy if exists "Invitee or group manager reads group invitations" on public.group_invitations;
create policy "Invitee or group manager reads group invitations"
    on public.group_invitations for select
    using (
        invited_user_id = (select auth.uid())
        or public.is_group_manager(group_id)
        or public.is_super_admin()
    );

create or replace function public.invite_or_add_member_by_email(
    p_group_id uuid,
    p_email text,
    p_sub_team_id uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_email text := lower(trim(coalesce(p_email, '')));
    v_group_name text;
    v_inviter_name text;
    v_target_uid uuid;
    v_target_name text;
    v_target_initials text;
    v_target_email text;
    v_trial_start date;
    v_trial_end date;
    v_program_start date;
    v_resolved_sub_team_id uuid;
    v_other_active_group_id uuid;
    v_same_group_status text;
    v_invitation_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if not public.is_group_manager(p_group_id) then raise exception 'Manager authorization required'; end if;
    if v_clean_email = '' or position('@' in v_clean_email) = 0 then raise exception 'Invalid email address'; end if;

    select name into v_group_name from public.groups where id = p_group_id for update;
    if v_group_name is null then raise exception 'Group not found'; end if;

    select coalesce(nullif(trim(full_name), ''), 'Manager') into v_inviter_name
    from public.profiles where id = v_uid;

    select p.id, p.full_name, p.avatar_initials, p.email,
           p.trial_start_date, p.trial_end_date, p.program_start_date
    into v_target_uid, v_target_name, v_target_initials, v_target_email,
         v_trial_start, v_trial_end, v_program_start
    from public.profiles p
    where lower(trim(p.email)) = v_clean_email
    limit 1;

    if v_target_uid is null then
        select u.id, coalesce(nullif(trim(p.full_name), ''), split_part(u.email, '@', 1), 'Member'),
               coalesce(nullif(trim(p.avatar_initials), ''), 'AO'), u.email,
               p.trial_start_date, p.trial_end_date, p.program_start_date
        into v_target_uid, v_target_name, v_target_initials, v_target_email,
             v_trial_start, v_trial_end, v_program_start
        from auth.users u
        left join public.profiles p on p.id = u.id
        where lower(trim(coalesce(u.email, ''))) = v_clean_email
        limit 1;

        if v_target_uid is not null then
            insert into public.profiles (id, full_name, email, avatar_initials)
            values (v_target_uid, v_target_name, lower(trim(v_target_email)), v_target_initials)
            on conflict (id) do update
                set email = case when coalesce(public.profiles.email, '') = '' then excluded.email else public.profiles.email end;
        end if;
    end if;

    if v_target_uid is null then
        return jsonb_build_object('outcome', 'USER_NOT_FOUND', 'email', v_clean_email);
    end if;

    v_target_name := coalesce(nullif(trim(v_target_name), ''), split_part(v_clean_email, '@', 1), 'Member');
    v_target_initials := coalesce(nullif(trim(v_target_initials), ''), upper(left(v_target_name, 2)));

    if p_sub_team_id is not null then
        select id into v_resolved_sub_team_id from public.sub_teams where id = p_sub_team_id and group_id = p_group_id limit 1;
    end if;
    if v_resolved_sub_team_id is null then
        select id into v_resolved_sub_team_id from public.sub_teams where group_id = p_group_id order by created_at asc limit 1;
    end if;

    select status into v_same_group_status from public.group_members where group_id = p_group_id and user_id = v_target_uid limit 1;
    if v_same_group_status = 'ACTIVE' then
        return jsonb_build_object('outcome', 'ALREADY_IN_THIS_GROUP', 'member_name', v_target_name, 'email', v_clean_email);
    end if;

    select group_id into v_other_active_group_id
    from public.group_members
    where user_id = v_target_uid and status = 'ACTIVE' and group_id <> p_group_id
    limit 1;

    if v_other_active_group_id is not null then
        insert into public.group_invitations (
            group_id, group_name, sub_team_id, invited_user_id, invited_email, invited_user_name,
            invited_by_user_id, invited_by_name, status, created_at, updated_at, responded_at
        )
        values (
            p_group_id, v_group_name, v_resolved_sub_team_id, v_target_uid, v_clean_email, v_target_name,
            v_uid, v_inviter_name, 'PENDING', now(), now(), null
        )
        on conflict (group_id, invited_user_id) do update
            set group_name = excluded.group_name, sub_team_id = excluded.sub_team_id,
                invited_email = excluded.invited_email, invited_user_name = excluded.invited_user_name,
                invited_by_user_id = excluded.invited_by_user_id, invited_by_name = excluded.invited_by_name,
                status = 'PENDING', updated_at = now(), responded_at = null
        returning id into v_invitation_id;

        return jsonb_build_object('outcome', 'INVITATION_SENT', 'invitation_id', v_invitation_id, 'member_name', v_target_name, 'email', v_clean_email);
    end if;

    insert into public.group_members (
        group_id, sub_team_id, user_id, full_name, avatar_initials,
        role, status, trial_start_date, trial_end_date, program_start_date, joined_at, updated_at
    )
    values (
        p_group_id, v_resolved_sub_team_id, v_target_uid, v_target_name, v_target_initials,
        'MEMBER', 'ACTIVE', v_trial_start, v_trial_end, v_program_start, now(), now()
    )
    on conflict (group_id, user_id) do update
        set sub_team_id = excluded.sub_team_id, full_name = excluded.full_name, avatar_initials = excluded.avatar_initials,
            role = 'MEMBER', status = 'ACTIVE', trial_start_date = excluded.trial_start_date,
            trial_end_date = excluded.trial_end_date, program_start_date = excluded.program_start_date, updated_at = now();

    update public.goals set group_id = p_group_id where user_id = v_target_uid and group_id is null;
    update public.habits set group_id = p_group_id where user_id = v_target_uid and group_id is null;
    update public.daily_progress_logs set group_id = p_group_id where user_id = v_target_uid and group_id is null;
    update public.weekly_schedule_slots set group_id = p_group_id where user_id = v_target_uid and group_id is null;

    update public.group_invitations
    set status = 'ACCEPTED', updated_at = now(), responded_at = now()
    where group_id = p_group_id and invited_user_id = v_target_uid and status = 'PENDING';

    return jsonb_build_object('outcome', 'ADDED_DIRECTLY', 'member_name', v_target_name, 'email', v_clean_email);
end;
$$;

create or replace function public.respond_to_group_invitation(
    p_invitation_id uuid,
    p_accept boolean
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_inv record;
    v_old_group_id uuid;
    v_old_role text;
    v_other_managers int := 0;
    v_other_members int := 0;
    v_user_name text;
    v_user_initials text;
    v_trial_start date;
    v_trial_end date;
    v_program_start date;
    v_resolved_sub_team_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select * into v_inv from public.group_invitations where id = p_invitation_id for update;
    if v_inv is null then raise exception 'Invitation not found'; end if;
    if v_inv.invited_user_id <> v_uid then raise exception 'You can only respond to your own group invitation'; end if;
    if v_inv.status <> 'PENDING' then return jsonb_build_object('outcome', v_inv.status, 'group_name', v_inv.group_name); end if;

    if not p_accept then
        update public.group_invitations set status = 'DECLINED', updated_at = now(), responded_at = now() where id = p_invitation_id;
        return jsonb_build_object('outcome', 'DECLINED', 'group_name', v_inv.group_name);
    end if;

    select gm.group_id, gm.role into v_old_group_id, v_old_role
    from public.group_members gm
    where gm.user_id = v_uid and gm.status = 'ACTIVE' and gm.group_id <> v_inv.group_id
    limit 1;

    if v_old_group_id is not null then
        perform 1 from public.groups where id = v_old_group_id for update;
        if v_old_role = 'MANAGER' then
            select count(*) into v_other_managers from public.group_members
            where group_id = v_old_group_id and user_id <> v_uid and status = 'ACTIVE' and role = 'MANAGER';
            select count(*) into v_other_members from public.group_members
            where group_id = v_old_group_id and user_id <> v_uid and status = 'ACTIVE';
            if v_other_managers = 0 and v_other_members > 0 then
                raise exception 'You are the only Manager of your current group. Promote another active member before switching groups.';
            end if;
        end if;
        update public.sub_teams set current_captain_user_id = null where group_id = v_old_group_id and current_captain_user_id = v_uid;
        update public.group_members set status = 'EXITED_VALID_REASON', role = 'MEMBER', updated_at = now()
        where group_id = v_old_group_id and user_id = v_uid;
        delete from public.deletion_requests where group_id = v_old_group_id and requester_user_id = v_uid and status = 'PENDING';
    end if;

    select coalesce(nullif(trim(full_name), ''), 'Member'), coalesce(nullif(trim(avatar_initials), ''), 'AO'),
           trial_start_date, trial_end_date, program_start_date
    into v_user_name, v_user_initials, v_trial_start, v_trial_end, v_program_start
    from public.profiles where id = v_uid;

    if v_inv.sub_team_id is not null then
        select id into v_resolved_sub_team_id from public.sub_teams where id = v_inv.sub_team_id and group_id = v_inv.group_id limit 1;
    end if;
    if v_resolved_sub_team_id is null then
        select id into v_resolved_sub_team_id from public.sub_teams where group_id = v_inv.group_id order by created_at asc limit 1;
    end if;

    insert into public.group_members (
        group_id, sub_team_id, user_id, full_name, avatar_initials,
        role, status, trial_start_date, trial_end_date, program_start_date, joined_at, updated_at
    )
    values (
        v_inv.group_id, v_resolved_sub_team_id, v_uid, v_user_name, v_user_initials,
        'MEMBER', 'ACTIVE', v_trial_start, v_trial_end, v_program_start, now(), now()
    )
    on conflict (group_id, user_id) do update
        set sub_team_id = excluded.sub_team_id, full_name = excluded.full_name, avatar_initials = excluded.avatar_initials,
            role = 'MEMBER', status = 'ACTIVE', trial_start_date = excluded.trial_start_date,
            trial_end_date = excluded.trial_end_date, program_start_date = excluded.program_start_date, updated_at = now();

    update public.goals set group_id = v_inv.group_id where user_id = v_uid;
    update public.habits set group_id = v_inv.group_id where user_id = v_uid;
    update public.daily_progress_logs set group_id = v_inv.group_id where user_id = v_uid;
    update public.weekly_schedule_slots set group_id = v_inv.group_id where user_id = v_uid;

    update public.group_invitations set status = 'ACCEPTED', updated_at = now(), responded_at = now() where id = p_invitation_id;

    return jsonb_build_object('outcome', 'ACCEPTED', 'group_id', v_inv.group_id, 'group_name', v_inv.group_name);
end;
$$;

create or replace function public.cancel_group_invitation(p_invitation_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid());
    v_group_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select group_id into v_group_id from public.group_invitations where id = p_invitation_id;
    if v_group_id is null then return; end if;
    if not public.is_group_manager(v_group_id) then raise exception 'Manager authorization required'; end if;
    update public.group_invitations set status = 'CANCELLED', updated_at = now(), responded_at = now()
    where id = p_invitation_id and status = 'PENDING';
end;
$$;

create or replace function public.pull_cloud_snapshot(
    p_known_fingerprint text default null
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_active_group_id uuid;
    v_active_member_id uuid;
    v_has_pending_join boolean := false;
    v_is_super_admin boolean := false;
    v_is_manager boolean := false;
    v_payload jsonb;
    v_fingerprint text;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select coalesce(is_super_admin, false) into v_is_super_admin from public.profiles where id = v_uid;
    select gm.group_id, gm.id into v_active_group_id, v_active_member_id
    from public.group_members gm where gm.user_id = v_uid and gm.status = 'ACTIVE' order by gm.joined_at asc limit 1;

    if v_active_group_id is null then
        select exists (
            select 1 from public.group_members gm where gm.user_id = v_uid and gm.status = 'PENDING_APPROVAL'
        ) into v_has_pending_join;
    else
        v_is_manager := public.is_group_manager(v_active_group_id);
    end if;

    v_payload := jsonb_build_object(
        'profile', (select to_jsonb(p) from public.profiles p where p.id = v_uid limit 1),
        'group', case when v_active_group_id is not null then (select to_jsonb(g) from public.groups g where g.id = v_active_group_id limit 1) else null end,
        'has_pending_join', v_has_pending_join,
        'sub_teams', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(st) order by st.id) from public.sub_teams st where st.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'members', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(m) order by m.id) from public.group_members m where m.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'feature_overrides', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(fo) order by fo.id) from public.member_feature_overrides fo where fo.group_member_id in (select m2.id from public.group_members m2 where m2.group_id = v_active_group_id)), '[]'::jsonb) else '[]'::jsonb end,
        'my_goals', coalesce((select jsonb_agg(to_jsonb(gl) order by gl.id) from public.goals gl where gl.user_id = v_uid), '[]'::jsonb),
        'my_progress_logs', coalesce((select jsonb_agg(to_jsonb(pl) order by pl.id) from public.daily_progress_logs pl where pl.user_id = v_uid), '[]'::jsonb),
        'my_schedule_slots', coalesce((select jsonb_agg(to_jsonb(ss) order by ss.id) from public.weekly_schedule_slots ss where ss.user_id = v_uid), '[]'::jsonb),
        'my_habits', coalesce((select jsonb_agg(to_jsonb(hb) order by hb.id) from public.habits hb where hb.user_id = v_uid), '[]'::jsonb),
        'my_daily_tasks', coalesce((select jsonb_agg(to_jsonb(dt) order by dt.id) from public.daily_tasks dt where dt.user_id = v_uid), '[]'::jsonb),
        'my_time_logs', coalesce((select jsonb_agg(to_jsonb(tl) order by tl.date_iso) from public.daily_time_logs tl where tl.user_id = v_uid), '[]'::jsonb),
        'my_private_finance', (select to_jsonb(pf) from public.member_private_finances pf where pf.user_id = v_uid limit 1),
        'deletion_requests', case
            when v_is_super_admin then coalesce((select jsonb_agg(to_jsonb(dr) order by dr.id) from public.deletion_requests dr), '[]'::jsonb)
            when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(dr) order by dr.id) from public.deletion_requests dr where dr.group_id = v_active_group_id), '[]'::jsonb)
            else '[]'::jsonb end,
        'weekly_submissions', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(ws) order by ws.id) from public.weekly_submissions ws where ws.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'my_fund_entries', case when v_active_member_id is not null then coalesce((select jsonb_agg(to_jsonb(fe) order by fe.id) from public.monthly_fund_entries fe where fe.group_member_id = v_active_member_id), '[]'::jsonb) else '[]'::jsonb end,
        'sadaqah_disbursements', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(sd) order by sd.id) from public.sadaqah_disbursements sd where sd.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'incoming_invitations', coalesce((select jsonb_agg(to_jsonb(gi) order by gi.created_at desc, gi.id) from public.group_invitations gi where gi.invited_user_id = v_uid and gi.status = 'PENDING'), '[]'::jsonb),
        'sent_invitations', case when v_active_group_id is not null and v_is_manager then coalesce((select jsonb_agg(to_jsonb(gi) order by gi.created_at desc, gi.id) from public.group_invitations gi where gi.group_id = v_active_group_id and gi.status = 'PENDING'), '[]'::jsonb) else '[]'::jsonb end
    );

    v_fingerprint := md5(v_payload::text);
    if p_known_fingerprint is not null and p_known_fingerprint = v_fingerprint then
        return jsonb_build_object('unchanged', true, 'fingerprint', v_fingerprint);
    end if;
    return v_payload || jsonb_build_object('unchanged', false, 'fingerprint', v_fingerprint);
end;
$$;

revoke all on function public.invite_or_add_member_by_email(uuid, text, uuid) from public, anon;
grant execute on function public.invite_or_add_member_by_email(uuid, text, uuid) to authenticated;

revoke all on function public.respond_to_group_invitation(uuid, boolean) from public, anon;
grant execute on function public.respond_to_group_invitation(uuid, boolean) to authenticated;

revoke all on function public.cancel_group_invitation(uuid) from public, anon;
grant execute on function public.cancel_group_invitation(uuid) to authenticated;

revoke all on function public.pull_cloud_snapshot(text) from public, anon;
grant execute on function public.pull_cloud_snapshot(text) to authenticated;


-- ============================================================================
-- Migration 014: GoalFlow In-App Self-Update System (app_releases)
-- ============================================================================
create table if not exists public.app_releases (
    id uuid primary key default gen_random_uuid(),
    version_code integer not null unique check (version_code >= 1),
    version_name text not null,
    changelog_bn text not null default '',
    changelog_en text not null default '',
    download_url text not null check (download_url ~* '^https://'),
    file_size_mb double precision,
    sha256_checksum text,
    is_mandatory boolean not null default false,
    min_supported_version_code integer not null default 1,
    is_active boolean not null default true,
    published_by uuid references auth.users(id) on delete set null,
    created_at timestamptz not null default now()
);

create index if not exists idx_app_releases_active_version
    on public.app_releases (is_active, version_code desc);

alter table public.app_releases enable row level security;

drop policy if exists "app_releases_select_active" on public.app_releases;
create policy "app_releases_select_active"
    on public.app_releases
    for select
    to anon, authenticated
    using (is_active = true or public.is_super_admin());

drop policy if exists "app_releases_super_admin_insert" on public.app_releases;
create policy "app_releases_super_admin_insert"
    on public.app_releases
    for insert
    to authenticated
    with check (public.is_super_admin());

drop policy if exists "app_releases_super_admin_update" on public.app_releases;
create policy "app_releases_super_admin_update"
    on public.app_releases
    for update
    to authenticated
    using (public.is_super_admin())
    with check (public.is_super_admin());

drop policy if exists "app_releases_super_admin_delete" on public.app_releases;
create policy "app_releases_super_admin_delete"
    on public.app_releases
    for delete
    to authenticated
    using (public.is_super_admin());

grant select on public.app_releases to anon, authenticated;
grant insert, update, delete on public.app_releases to authenticated;


-- ============================================================================
-- Migration 015: Member Progress Visibility (Goal%/Habit% + Peer Lock/Unlock RLS)
-- ============================================================================
alter table public.group_members
    add column if not exists goal_completion_percent integer not null default 0,
    add column if not exists habit_completion_percent integer not null default 0;

drop function if exists public.sync_my_progress_percentages(uuid, int, int);

create or replace function public.sync_my_progress_percentages(
    p_group_id uuid,
    p_weekly_pct int,
    p_monthly_pct int,
    p_goal_pct int default null,
    p_habit_pct int default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if (select auth.uid()) is null then
        raise exception 'Authentication required';
    end if;

    update public.group_members
    set weekly_completion_percent = least(100, greatest(0, p_weekly_pct)),
        monthly_completion_percent = least(100, greatest(0, p_monthly_pct)),
        goal_completion_percent = case
            when p_goal_pct is not null then least(100, greatest(0, p_goal_pct))
            else goal_completion_percent
        end,
        habit_completion_percent = case
            when p_habit_pct is not null then least(100, greatest(0, p_habit_pct))
            else habit_completion_percent
        end,
        updated_at = now()
    where group_id = p_group_id
      and user_id = (select auth.uid())
      and status = 'ACTIVE';
end;
$$;

revoke all on function public.sync_my_progress_percentages(uuid, int, int, int, int) from public, anon;
grant execute on function public.sync_my_progress_percentages(uuid, int, int, int, int) to authenticated;

create or replace function public.can_inspect_member_progress(p_target_user_id uuid)
returns boolean
language plpgsql
security definer
stable
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
begin
    if v_uid is null or p_target_user_id is null then
        return false;
    end if;

    if v_uid = p_target_user_id or public.is_super_admin() then
        return true;
    end if;

    return exists (
        select 1
        from public.group_members viewer
        join public.group_members target
            on target.group_id = viewer.group_id
        join public.groups g
            on g.id = viewer.group_id
        left join public.member_feature_overrides fo
            on fo.group_member_id = viewer.id
           and fo.feature_key = 'PEER_PROGRESS_VISIBILITY'
        where viewer.user_id = v_uid
          and viewer.status = 'ACTIVE'
          and target.user_id = p_target_user_id
          and target.status = 'ACTIVE'
          and (
              viewer.role = 'MANAGER'
              or coalesce(
                  fo.is_unlocked,
                  'PEER_PROGRESS_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))
              )
          )
    );
end;
$$;

revoke all on function public.can_inspect_member_progress(uuid) from public, anon;
grant execute on function public.can_inspect_member_progress(uuid) to authenticated;

drop policy if exists "Managers inspect member goals" on public.goals;
drop policy if exists "Authorized members inspect member goals" on public.goals;
create policy "Authorized members inspect member goals"
    on public.goals
    for select
    using (public.can_inspect_member_progress(user_id));

drop policy if exists "Managers inspect member progress logs" on public.daily_progress_logs;
drop policy if exists "Authorized members inspect member progress logs" on public.daily_progress_logs;
create policy "Authorized members inspect member progress logs"
    on public.daily_progress_logs
    for select
    using (public.can_inspect_member_progress(user_id));

drop policy if exists "Managers inspect member habits" on public.habits;
drop policy if exists "Authorized members inspect member habits" on public.habits;
create policy "Authorized members inspect member habits"
    on public.habits
    for select
    using (public.can_inspect_member_progress(user_id));


-- ============================================================================
-- Migration 016: Goal History (Soft-Delete), Manager Undo Requests,
-- Symmetric Goal/Habit & Real-Time Income Visibility, and Delete Bug Fixes
-- ============================================================================
alter table public.goals
    add column if not exists deleted_at timestamptz,
    add column if not exists deleted_by uuid references public.profiles(id) on delete set null,
    add column if not exists delete_reason text not null default '';

create index if not exists idx_goals_user_deleted on public.goals (user_id, deleted_at);

update public.groups
set enabled_features = array_append(enabled_features, 'SELF_EDIT_DELETE_GOALS_HABITS')
where not ('SELF_EDIT_DELETE_GOALS_HABITS' = any(coalesce(enabled_features, array[]::text[])))
  and array_length(enabled_features, 1) = 4
  and enabled_features @> array[
      'ADVANCED_6M_HIERARCHY',
      'FINANCIAL_VAULT_SADAQAH',
      'HABIT_3_TIER_TRACKER',
      'WEEKLY_REVIEW_GATE'
  ];

create table if not exists public.goal_restore_requests (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.groups(id) on delete cascade,
    goal_id uuid not null references public.goals(id) on delete cascade,
    goal_title text not null,
    goal_horizon text not null default 'WEEKLY',
    target_user_id uuid not null references public.profiles(id) on delete cascade,
    requested_by_user_id uuid not null references public.profiles(id) on delete cascade,
    requested_by_name text not null default '',
    reason text not null default '',
    status text not null default 'PENDING'
        check (status in ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    created_at timestamptz not null default now(),
    responded_at timestamptz
);

create index if not exists idx_goal_restore_target_status on public.goal_restore_requests (target_user_id, status);
create index if not exists idx_goal_restore_group_status on public.goal_restore_requests (group_id, status);
create unique index if not exists uq_goal_restore_pending on public.goal_restore_requests (group_id, goal_id) where status = 'PENDING';
alter table public.goal_restore_requests enable row level security;

drop policy if exists "Goal restore participants read requests" on public.goal_restore_requests;
create policy "Goal restore participants read requests" on public.goal_restore_requests for select to authenticated
    using ((select auth.uid()) = target_user_id or (select auth.uid()) = requested_by_user_id or public.is_group_manager(group_id));
grant select on public.goal_restore_requests to authenticated;

create or replace function public.can_inspect_member_progress(p_target_user_id uuid)
returns boolean language plpgsql security definer stable set search_path = '' as $$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null or p_target_user_id is null then return false; end if;
    if v_uid = p_target_user_id then return true; end if;
    return exists (
        select 1
        from public.group_members viewer
        join public.group_members target on target.group_id = viewer.group_id
        join public.groups g on g.id = viewer.group_id
        left join public.member_feature_overrides fo
            on fo.group_member_id = viewer.id and fo.feature_key = 'PEER_PROGRESS_VISIBILITY'
        where viewer.user_id = v_uid and viewer.status = 'ACTIVE'
          and target.user_id = p_target_user_id and target.status = 'ACTIVE'
          and coalesce(fo.is_unlocked, 'PEER_PROGRESS_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))) = true
    );
end;
$$;

create or replace function public.can_inspect_member_goal_history(p_target_user_id uuid)
returns boolean language plpgsql security definer stable set search_path = '' as $$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null or p_target_user_id is null then return false; end if;
    if v_uid = p_target_user_id then return true; end if;
    return exists (
        select 1
        from public.group_members viewer
        join public.group_members target on target.group_id = viewer.group_id
        join public.groups g on g.id = viewer.group_id
        left join public.member_feature_overrides fo
            on fo.group_member_id = viewer.id and fo.feature_key = 'PEER_PROGRESS_VISIBILITY'
        where viewer.user_id = v_uid and viewer.status = 'ACTIVE' and viewer.role = 'MANAGER'
          and target.user_id = p_target_user_id and target.status = 'ACTIVE'
          and coalesce(fo.is_unlocked, 'PEER_PROGRESS_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))) = true
    );
end;
$$;

create or replace function public.can_view_member_income(p_target_user_id uuid)
returns boolean language plpgsql security definer stable set search_path = '' as $$
declare v_uid uuid := (select auth.uid());
begin
    if v_uid is null or p_target_user_id is null then return false; end if;
    if v_uid = p_target_user_id then return true; end if;
    return exists (
        select 1
        from public.group_members viewer
        join public.group_members target on target.group_id = viewer.group_id
        join public.groups g on g.id = viewer.group_id
        left join public.member_feature_overrides fo
            on fo.group_member_id = viewer.id and fo.feature_key = 'INCOME_VISIBILITY'
        where viewer.user_id = v_uid and viewer.status = 'ACTIVE'
          and target.user_id = p_target_user_id and target.status = 'ACTIVE'
          and coalesce(fo.is_unlocked, 'INCOME_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))) = true
    );
end;
$$;

revoke all on function public.can_inspect_member_progress(uuid) from public, anon;
grant execute on function public.can_inspect_member_progress(uuid) to authenticated;
revoke all on function public.can_inspect_member_goal_history(uuid) from public, anon;
grant execute on function public.can_inspect_member_goal_history(uuid) to authenticated;
revoke all on function public.can_view_member_income(uuid) from public, anon;
grant execute on function public.can_view_member_income(uuid) to authenticated;

drop policy if exists "Owner reads own goals" on public.goals;
drop policy if exists "Managers inspect member goals" on public.goals;
drop policy if exists "Authorized members inspect member goals" on public.goals;
create policy "Authorized members inspect member goals" on public.goals for select
    using ((deleted_at is null and public.can_inspect_member_progress(user_id)) or (deleted_at is not null and public.can_inspect_member_goal_history(user_id)));

drop policy if exists "Owner only private income" on public.member_private_finances;
drop policy if exists "Authorized members view real-time income" on public.member_private_finances;
drop policy if exists "Owner inserts own income" on public.member_private_finances;
drop policy if exists "Owner updates own income" on public.member_private_finances;
drop policy if exists "Owner deletes own income" on public.member_private_finances;
create policy "Authorized members view real-time income" on public.member_private_finances for select using (public.can_view_member_income(user_id));
create policy "Owner inserts own income" on public.member_private_finances for insert with check ((select auth.uid()) = user_id);
create policy "Owner updates own income" on public.member_private_finances for update using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Owner deletes own income" on public.member_private_finances for delete using ((select auth.uid()) = user_id);

create or replace function public.archive_goal_tree_internal(p_goal_id uuid, p_owner_id uuid, p_actor_id uuid, p_reason text default '')
returns void language plpgsql security definer set search_path = '' as $$
begin
    with recursive goal_tree as (
        select id from public.goals where id = p_goal_id and user_id = p_owner_id
        union all
        select c.id from public.goals c join goal_tree t on c.parent_goal_id = t.id where c.user_id = p_owner_id
    )
    update public.goals
    set deleted_at = coalesce(deleted_at, now()),
        deleted_by = coalesce(deleted_by, p_actor_id),
        delete_reason = case when btrim(coalesce(p_reason, '')) <> '' then btrim(p_reason) else delete_reason end
    where id in (select id from goal_tree) and user_id = p_owner_id;
end;
$$;
revoke all on function public.archive_goal_tree_internal(uuid, uuid, uuid, text) from public, anon, authenticated;

create or replace function public.self_delete_unlocked_item(p_target_type text, p_target_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid()); v_owner_id uuid; v_group_id uuid;
    v_member_id uuid; v_override boolean; v_group_enabled boolean; v_is_unlocked boolean := false;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if p_target_type = 'GOAL' then
        select user_id, group_id into v_owner_id, v_group_id from public.goals where id = p_target_id;
    elsif p_target_type = 'HABIT' then
        select user_id, group_id into v_owner_id, v_group_id from public.habits where id = p_target_id;
    else raise exception 'Unsupported target type'; end if;
    if v_owner_id is null then return; end if;
    if v_owner_id <> v_uid and not public.is_super_admin() then raise exception 'You can only self-delete your own Goal or Habit'; end if;
    if v_group_id is null or public.is_super_admin() then v_is_unlocked := true;
    else
        select id into v_member_id from public.group_members where group_id = v_group_id and user_id = v_uid and status = 'ACTIVE' limit 1;
        if v_member_id is not null then
            select is_unlocked into v_override from public.member_feature_overrides
            where group_member_id = v_member_id and feature_key = 'SELF_EDIT_DELETE_GOALS_HABITS' limit 1;
        end if;
        select ('SELF_EDIT_DELETE_GOALS_HABITS' = any(coalesce(enabled_features, array[]::text[]))) into v_group_enabled from public.groups where id = v_group_id;
        v_is_unlocked := coalesce(v_override, v_group_enabled, false);
    end if;
    if not v_is_unlocked then raise exception 'Self-delete is currently locked by Group Manager. Submit a deletion request instead.'; end if;
    if p_target_type = 'GOAL' then perform public.archive_goal_tree_internal(p_target_id, v_owner_id, v_uid, 'User deleted');
    else delete from public.habits where id = p_target_id and user_id = v_owner_id; end if;
    delete from public.deletion_requests where target_type = p_target_type and target_id = p_target_id;
end;
$$;

create or replace function public.resolve_item_deletion_request(p_request_id uuid, p_approve boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_req record;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select * into v_req from public.deletion_requests where id = p_request_id for update;
    if v_req.id is null or v_req.status <> 'PENDING' then raise exception 'Pending deletion request not found'; end if;
    if not public.is_group_manager(v_req.group_id) then raise exception 'Manager authorization required'; end if;
    if v_req.requester_user_id = v_uid and not public.is_super_admin() then
        raise exception 'Managers cannot approve their own Goal/Habit deletion request. Another Manager or Super Admin must approve.';
    end if;
    if p_approve then
        if v_req.target_type = 'GOAL' then
            if exists (select 1 from public.group_members gm where gm.group_id = v_req.group_id and gm.user_id = v_req.requester_user_id and gm.status = 'ACTIVE') then
                perform public.archive_goal_tree_internal(v_req.target_id, v_req.requester_user_id, v_uid, coalesce(nullif(btrim(v_req.reason), ''), 'Approved deletion'));
            end if;
        elsif v_req.target_type = 'HABIT' then
            delete from public.habits where id = v_req.target_id and user_id = v_req.requester_user_id and (group_id = v_req.group_id or group_id is null) and (user_id <> v_uid or public.is_super_admin());
        end if;
        update public.deletion_requests set status = 'APPROVED' where id = p_request_id;
    else
        update public.deletion_requests set status = 'REJECTED' where id = p_request_id;
    end if;
end;
$$;

create or replace function public.manager_direct_delete_item(p_target_type text, p_target_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_owner_id uuid; v_group_id uuid; v_is_authorized_manager boolean := false;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if p_target_type = 'GOAL' then select user_id, group_id into v_owner_id, v_group_id from public.goals where id = p_target_id;
    elsif p_target_type = 'HABIT' then select user_id, group_id into v_owner_id, v_group_id from public.habits where id = p_target_id;
    else raise exception 'Unsupported target type'; end if;
    if v_owner_id is null then return; end if;
    if not public.is_super_admin() then
        select exists (
            select 1 from public.group_members mgr join public.group_members target on target.group_id = mgr.group_id
            where mgr.user_id = v_uid and mgr.role = 'MANAGER' and mgr.status = 'ACTIVE'
              and target.user_id = v_owner_id and target.status = 'ACTIVE'
              and (v_group_id is null or mgr.group_id = v_group_id)
        ) into v_is_authorized_manager;
        if not v_is_authorized_manager then raise exception 'Manager authorization required'; end if;
        if v_owner_id = v_uid then raise exception 'Managers cannot directly delete their own Goal or Habit. Submit a request for another Co-Manager.'; end if;
    end if;
    if p_target_type = 'GOAL' then perform public.archive_goal_tree_internal(p_target_id, v_owner_id, v_uid, 'Manager archived');
    else delete from public.habits where id = p_target_id; end if;
    delete from public.deletion_requests where target_type = p_target_type and target_id = p_target_id;
end;
$$;

create or replace function public.request_goal_restore(p_group_id uuid, p_goal_id uuid, p_reason text default '')
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid()); v_goal record; v_root_id uuid; v_root record;
    v_cur_deleted timestamptz; v_cur_parent uuid; v_manager_name text; v_req_id uuid; v_hops int := 0;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if not exists (
        select 1 from public.group_members mgr join public.groups g on g.id = mgr.group_id
        left join public.member_feature_overrides fo on fo.group_member_id = mgr.id and fo.feature_key = 'PEER_PROGRESS_VISIBILITY'
        where mgr.group_id = p_group_id and mgr.user_id = v_uid and mgr.role = 'MANAGER' and mgr.status = 'ACTIVE'
          and coalesce(fo.is_unlocked, 'PEER_PROGRESS_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))) = true
    ) then raise exception 'Manager authorization required and goal visibility must be ON'; end if;
    select id, user_id, title, horizon, parent_goal_id, deleted_at into v_goal from public.goals where id = p_goal_id;
    if v_goal.id is null or v_goal.deleted_at is null then raise exception 'Archived goal not found'; end if;
    if v_goal.user_id = v_uid then raise exception 'Use your own restore controls instead'; end if;
    if not exists (select 1 from public.group_members where group_id = p_group_id and user_id = v_goal.user_id and status = 'ACTIVE') then
        raise exception 'Target member is not active in this group';
    end if;
    v_root_id := v_goal.id;
    v_cur_parent := v_goal.parent_goal_id;
    while v_cur_parent is not null and v_hops < 10 loop
        select parent_goal_id, deleted_at into v_cur_parent, v_cur_deleted from public.goals where id = (select parent_goal_id from public.goals where id = v_root_id);
        exit when v_cur_deleted is null;
        select parent_goal_id into v_root_id from public.goals where id = v_root_id;
        v_hops := v_hops + 1;
    end loop;
    select id, user_id, title, horizon into v_root from public.goals where id = v_root_id;
    select coalesce(nullif(btrim(full_name), ''), 'Manager') into v_manager_name from public.profiles where id = v_uid;
    select id into v_req_id from public.goal_restore_requests where group_id = p_group_id and goal_id = v_root.id and status = 'PENDING' limit 1;
    if v_req_id is null then
        insert into public.goal_restore_requests (group_id, goal_id, goal_title, goal_horizon, target_user_id, requested_by_user_id, requested_by_name, reason, status, created_at)
        values (p_group_id, v_root.id, v_root.title, v_root.horizon, v_root.user_id, v_uid, v_manager_name, btrim(coalesce(p_reason, '')), 'PENDING', now())
        returning id into v_req_id;
    end if;
    return jsonb_build_object('id', v_req_id, 'goal_id', v_root.id, 'goal_title', v_root.title, 'status', 'PENDING');
end;
$$;

create or replace function public.respond_to_goal_restore_request(p_request_id uuid, p_accept boolean)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_req record;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select * into v_req from public.goal_restore_requests where id = p_request_id for update;
    if v_req.id is null or v_req.status <> 'PENDING' then raise exception 'Pending restore request not found'; end if;
    if v_req.target_user_id <> v_uid then raise exception 'Only the goal owner can accept or decline this restore request'; end if;
    if p_accept then
        with recursive restore_tree as (
            select id from public.goals where id = v_req.goal_id and user_id = v_uid
            union all
            select c.id from public.goals c join restore_tree t on c.parent_goal_id = t.id where c.user_id = v_uid
        )
        update public.goals set deleted_at = null, deleted_by = null, delete_reason = '' where id in (select id from restore_tree) and user_id = v_uid;
        update public.goal_restore_requests set status = 'ACCEPTED', responded_at = now() where id = p_request_id;
        return jsonb_build_object('outcome', 'ACCEPTED', 'goal_id', v_req.goal_id, 'goal_title', v_req.goal_title);
    else
        update public.goal_restore_requests set status = 'DECLINED', responded_at = now() where id = p_request_id;
        return jsonb_build_object('outcome', 'DECLINED', 'goal_id', v_req.goal_id, 'goal_title', v_req.goal_title);
    end if;
end;
$$;

create or replace function public.cancel_goal_restore_request(p_request_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_group_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select group_id into v_group_id from public.goal_restore_requests where id = p_request_id;
    if v_group_id is null then return; end if;
    if not public.is_group_manager(v_group_id) then raise exception 'Manager authorization required'; end if;
    update public.goal_restore_requests set status = 'CANCELLED', responded_at = now() where id = p_request_id and status = 'PENDING';
end;
$$;

revoke all on function public.self_delete_unlocked_item(text, uuid) from public, anon;
grant execute on function public.self_delete_unlocked_item(text, uuid) to authenticated;
revoke all on function public.resolve_item_deletion_request(uuid, boolean) from public, anon;
grant execute on function public.resolve_item_deletion_request(uuid, boolean) to authenticated;
revoke all on function public.manager_direct_delete_item(text, uuid) from public, anon;
grant execute on function public.manager_direct_delete_item(text, uuid) to authenticated;
revoke all on function public.request_goal_restore(uuid, uuid, text) from public, anon;
grant execute on function public.request_goal_restore(uuid, uuid, text) to authenticated;
revoke all on function public.respond_to_goal_restore_request(uuid, boolean) from public, anon;
grant execute on function public.respond_to_goal_restore_request(uuid, boolean) to authenticated;
revoke all on function public.cancel_goal_restore_request(uuid) from public, anon;
grant execute on function public.cancel_goal_restore_request(uuid) to authenticated;

create or replace function public.pull_cloud_snapshot(p_known_fingerprint text default null)
returns jsonb language plpgsql security invoker set search_path = '' as $$
declare
    v_uid uuid := (select auth.uid()); v_active_group_id uuid; v_active_member_id uuid;
    v_has_pending_join boolean := false; v_is_super_admin boolean := false; v_is_manager boolean := false;
    v_payload jsonb; v_fingerprint text;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select coalesce(is_super_admin, false) into v_is_super_admin from public.profiles where id = v_uid;
    select gm.group_id, gm.id into v_active_group_id, v_active_member_id from public.group_members gm where gm.user_id = v_uid and gm.status = 'ACTIVE' order by gm.joined_at asc limit 1;
    if v_active_group_id is null then
        select exists (select 1 from public.group_members gm where gm.user_id = v_uid and gm.status = 'PENDING_APPROVAL') into v_has_pending_join;
    else
        v_is_manager := public.is_group_manager(v_active_group_id);
    end if;

    v_payload := jsonb_build_object(
        'profile', (select to_jsonb(p) from public.profiles p where p.id = v_uid limit 1),
        'group', case when v_active_group_id is not null then (select to_jsonb(g) from public.groups g where g.id = v_active_group_id limit 1) else null end,
        'has_pending_join', v_has_pending_join,
        'sub_teams', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(st) order by st.id) from public.sub_teams st where st.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'members', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(m) order by m.id) from public.group_members m where m.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'feature_overrides', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(fo) order by fo.id) from public.member_feature_overrides fo where fo.group_member_id in (select m2.id from public.group_members m2 where m2.group_id = v_active_group_id)), '[]'::jsonb) else '[]'::jsonb end,
        'my_goals', coalesce((select jsonb_agg(to_jsonb(gl) order by gl.id) from public.goals gl where gl.user_id = v_uid), '[]'::jsonb),
        'my_progress_logs', coalesce((select jsonb_agg(to_jsonb(pl) order by pl.id) from public.daily_progress_logs pl where pl.user_id = v_uid), '[]'::jsonb),
        'my_schedule_slots', coalesce((select jsonb_agg(to_jsonb(ss) order by ss.id) from public.weekly_schedule_slots ss where ss.user_id = v_uid), '[]'::jsonb),
        'my_habits', coalesce((select jsonb_agg(to_jsonb(hb) order by hb.id) from public.habits hb where hb.user_id = v_uid), '[]'::jsonb),
        'my_daily_tasks', coalesce((select jsonb_agg(to_jsonb(dt) order by dt.id) from public.daily_tasks dt where dt.user_id = v_uid), '[]'::jsonb),
        'my_time_logs', coalesce((select jsonb_agg(to_jsonb(tl) order by tl.date_iso) from public.daily_time_logs tl where tl.user_id = v_uid), '[]'::jsonb),
        'my_private_finance', (select to_jsonb(pf) from public.member_private_finances pf where pf.user_id = v_uid limit 1),
        'member_incomes', case when v_active_group_id is not null then coalesce((
            select jsonb_agg(jsonb_build_object('user_id', pf.user_id, 'monthly_income_bdt', pf.monthly_income_bdt) order by pf.user_id)
            from public.member_private_finances pf join public.group_members gm2 on gm2.user_id = pf.user_id
            where gm2.group_id = v_active_group_id and gm2.status = 'ACTIVE' and public.can_view_member_income(pf.user_id)
        ), '[]'::jsonb) else '[]'::jsonb end,
        'deletion_requests', case when v_is_super_admin then coalesce((select jsonb_agg(to_jsonb(dr) order by dr.id) from public.deletion_requests dr), '[]'::jsonb) when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(dr) order by dr.id) from public.deletion_requests dr where dr.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'weekly_submissions', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(ws) order by ws.id) from public.weekly_submissions ws where ws.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'my_fund_entries', case when v_active_member_id is not null then coalesce((select jsonb_agg(to_jsonb(fe) order by fe.id) from public.monthly_fund_entries fe where fe.group_member_id = v_active_member_id), '[]'::jsonb) else '[]'::jsonb end,
        'sadaqah_disbursements', case when v_active_group_id is not null then coalesce((select jsonb_agg(to_jsonb(sd) order by sd.id) from public.sadaqah_disbursements sd where sd.group_id = v_active_group_id), '[]'::jsonb) else '[]'::jsonb end,
        'incoming_invitations', coalesce((select jsonb_agg(to_jsonb(gi) order by gi.created_at desc, gi.id) from public.group_invitations gi where gi.invited_user_id = v_uid and gi.status = 'PENDING'), '[]'::jsonb),
        'sent_invitations', case when v_active_group_id is not null and v_is_manager then coalesce((select jsonb_agg(to_jsonb(gi) order by gi.created_at desc, gi.id) from public.group_invitations gi where gi.group_id = v_active_group_id and gi.status = 'PENDING'), '[]'::jsonb) else '[]'::jsonb end,
        'incoming_restore_requests', coalesce((select jsonb_agg(to_jsonb(rr) order by rr.created_at desc, rr.id) from public.goal_restore_requests rr where rr.target_user_id = v_uid and rr.status = 'PENDING'), '[]'::jsonb),
        'sent_restore_requests', case when v_active_group_id is not null and v_is_manager then coalesce((select jsonb_agg(to_jsonb(rr) order by rr.created_at desc, rr.id) from public.goal_restore_requests rr where rr.group_id = v_active_group_id and rr.status = 'PENDING'), '[]'::jsonb) else '[]'::jsonb end
    );
    v_fingerprint := md5(v_payload::text);
    if p_known_fingerprint is not null and p_known_fingerprint = v_fingerprint then return jsonb_build_object('unchanged', true, 'fingerprint', v_fingerprint); end if;
    return v_payload || jsonb_build_object('unchanged', false, 'fingerprint', v_fingerprint);
end;
$$;
revoke all on function public.pull_cloud_snapshot(text) from public, anon;
grant execute on function public.pull_cloud_snapshot(text) to authenticated;
