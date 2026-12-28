-- ============================================================================
-- Accountability OS — Migration 002: Weekly Schedule & Tamper-Proof Auto-Rollup
-- Enforces strictly bottom-up progress: Daily Logs -> Weekly -> Monthly -> 6M
-- ============================================================================

-- 1. Weekly Routine / Schedule Slots (Saturday to Friday)
create table if not exists public.weekly_schedule_slots (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete cascade,
    weekly_goal_id uuid not null references public.goals(id) on delete cascade,
    title text not null, -- e.g. 'Coaching', 'Tuition - A'
    slot_type text not null default 'FIXED_TIME' check (slot_type in (
        'FIXED_TIME',
        'ANYTIME_FLEXIBLE',
        'CONDITIONAL_OR_GAP'
    )),
    time_label text not null, -- e.g. '8:00 AM - 9:00 AM', 'Anytime (11-12 PM)'
    days_of_week text[] not null, -- Array of: SAT, SUN, MON, TUE, WED, THU, FRI
    priority_rank text not null default 'PRIMARY_MUST_DO' check (priority_rank in (
        'PRIMARY_MUST_DO',
        'SECONDARY_IMPORTANT'
    )),
    created_at timestamptz not null default now()
);

-- 2. Daily Execution Progress Logs (ONLY editable source of goal progress)
create table if not exists public.daily_progress_logs (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    group_id uuid references public.groups(id) on delete cascade,
    schedule_slot_id uuid references public.weekly_schedule_slots(id) on delete set null,
    weekly_goal_id uuid not null references public.goals(id) on delete cascade,
    log_date date not null default current_date,
    makeup_for_date date,
    completed_units numeric(10, 2) not null check (completed_units > 0),
    note text not null default '',
    created_at timestamptz not null default now()
);

-- 3. Trigger: Automatically recompute Weekly -> Monthly -> Quarterly -> 6M progress
-- Direct manual tampering with goals.current_value is overwritten by daily_progress_logs sum
create or replace function public.recompute_goal_hierarchy_rollup()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_weekly_id uuid;
    v_parent_id uuid;
    v_sum numeric(10, 2);
begin
    v_weekly_id := coalesce(new.weekly_goal_id, old.weekly_goal_id);

    -- Update Weekly Goal current_value from sum of daily_progress_logs
    select coalesce(sum(completed_units), 0)
      into v_sum
      from public.daily_progress_logs
     where weekly_goal_id = v_weekly_id;

    update public.goals
       set current_value = least(target_value, v_sum)
     where id = v_weekly_id
    returning parent_goal_id into v_parent_id;

    -- Walk up parent chain (Monthly -> Quarterly -> 6-Month -> 1-Year)
    while v_parent_id is not null loop
        select coalesce(round(avg((current_value / nullif(target_value, 0)) * 100), 2), 0)
          into v_sum
          from public.goals
         where parent_goal_id = v_parent_id;

        update public.goals
           set current_value = least(target_value, round((v_sum / 100.0) * target_value, 2))
         where id = v_parent_id
        returning parent_goal_id into v_parent_id;
    end loop;

    return coalesce(new, old);
end;
$$;

drop trigger if exists trg_recompute_goal_rollup on public.daily_progress_logs;
create trigger trg_recompute_goal_rollup
after insert or update or delete on public.daily_progress_logs
for each row execute function public.recompute_goal_hierarchy_rollup();

-- 4. Row Level Security (RLS)
alter table public.weekly_schedule_slots enable row level security;
alter table public.daily_progress_logs enable row level security;

-- Owner manages own schedule; group members (especially Captain & Manager) can view for accountability
create policy "Owner manages schedule slots"
    on public.weekly_schedule_slots for all
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Group views schedule slots"
    on public.weekly_schedule_slots for select
    using (group_id is not null and public.is_group_member(group_id));

-- Daily Progress Logs: Owner can insert within 48h window; immutable after 48h anti-cheat window!
create policy "Owner inserts recent daily progress logs"
    on public.daily_progress_logs for insert
    with check (
        (select auth.uid()) = user_id
        and log_date >= (current_date - interval '2 days')
        and log_date <= current_date
    );

create policy "Group views daily progress logs"
    on public.daily_progress_logs for select
    using (
        (select auth.uid()) = user_id
        or (group_id is not null and public.is_group_member(group_id))
    );
