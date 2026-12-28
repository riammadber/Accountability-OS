-- ============================================================================
-- Migration 015: Member Progress Visibility (Goal% / Habit% + Peer Lock/Unlock RLS)
-- Safe & idempotent: can be run multiple times without error.
-- Privacy guarantee:
--   - public.member_private_finances, public.monthly_fund_entries,
--     public.daily_tasks, public.weekly_schedule_slots, and public.daily_time_logs
--     remain 100% private to the owner at all times.
--   - Peer inspection is strictly SELECT (read-only) and only allowed when
--     PEER_PROGRESS_VISIBILITY is unlocked for the viewer.
-- ============================================================================

-- 1. Add Goal % and Habit % columns to public.group_members
alter table public.group_members
    add column if not exists goal_completion_percent integer not null default 0,
    add column if not exists habit_completion_percent integer not null default 0;

-- 2. Upgrade sync_my_progress_percentages RPC (backward compatible: old 3-arg callers work via defaults)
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

-- 3. Helper: can the current authenticated user inspect target user's goals, logs, and habits?
--    Allowed for:
--      a) Self (auth.uid() = p_target_user_id)
--      b) Super Admin (public.is_super_admin())
--      c) Active Manager sharing an active group with target user (including target's solo-created items)
--      d) Active Peer sharing an active group with target user WHEN PEER_PROGRESS_VISIBILITY is unlocked
--         for the viewer (member_feature_overrides overrides groups.enabled_features)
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

-- 4. Update SELECT inspection policies on goals, daily_progress_logs, and habits ONLY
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
