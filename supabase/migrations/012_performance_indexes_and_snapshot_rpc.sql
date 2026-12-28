-- ============================================================================
-- Migration 012: Performance Indexes (OPT-04) + Single-RPC Snapshot & Delta
--                Fingerprint (OPT-01, OPT-03)
-- Safe & idempotent — paste into Supabase SQL Editor and click Run.
-- ============================================================================

-- 1. PostgreSQL B-tree Indexes on Foreign Keys & RLS Filter Columns (OPT-04)
create index if not exists idx_group_members_user_status
    on public.group_members (user_id, status);

create index if not exists idx_group_members_group_status
    on public.group_members (group_id, status);

create index if not exists idx_group_members_group_role_status
    on public.group_members (group_id, role, status);

create index if not exists idx_sub_teams_group
    on public.sub_teams (group_id);

create index if not exists idx_member_feature_overrides_member
    on public.member_feature_overrides (group_member_id);

create index if not exists idx_goals_user_horizon
    on public.goals (user_id, horizon);

create index if not exists idx_goals_group_user
    on public.goals (group_id, user_id);

create index if not exists idx_goals_parent
    on public.goals (parent_goal_id);

create index if not exists idx_daily_progress_logs_user_date
    on public.daily_progress_logs (user_id, log_date);

create index if not exists idx_daily_progress_logs_goal
    on public.daily_progress_logs (weekly_goal_id);

create index if not exists idx_weekly_schedule_slots_user
    on public.weekly_schedule_slots (user_id);

create index if not exists idx_weekly_schedule_slots_goal
    on public.weekly_schedule_slots (weekly_goal_id);

create index if not exists idx_habits_user
    on public.habits (user_id);

create index if not exists idx_habits_group_user
    on public.habits (group_id, user_id);

create index if not exists idx_daily_tasks_user_date
    on public.daily_tasks (user_id, scheduled_date);

create index if not exists idx_daily_time_logs_user_date
    on public.daily_time_logs (user_id, date_iso);

create index if not exists idx_deletion_requests_group_status
    on public.deletion_requests (group_id, status);

create index if not exists idx_deletion_requests_target
    on public.deletion_requests (target_type, target_id);

create index if not exists idx_weekly_submissions_group
    on public.weekly_submissions (group_id);

create index if not exists idx_monthly_fund_entries_member_month
    on public.monthly_fund_entries (group_member_id, month_key);

create index if not exists idx_sadaqah_disbursements_group_month
    on public.sadaqah_disbursements (group_id, month_key);

-- 2. Single-RPC Snapshot Pull with Deletion-Safe Fingerprint Skip (OPT-01 & OPT-03)
--    CRITICAL SECURITY: Uses SECURITY INVOKER so PostgreSQL enforces 100% of
--    Row-Level Security (RLS) policies on every table automatically!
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

    select coalesce(is_super_admin, false)
    into v_is_super_admin
    from public.profiles
    where id = v_uid;

    select gm.group_id, gm.id
    into v_active_group_id, v_active_member_id
    from public.group_members gm
    where gm.user_id = v_uid
      and gm.status = 'ACTIVE'
    order by gm.joined_at asc
    limit 1;

    if v_active_group_id is null then
        select exists (
            select 1
            from public.group_members gm
            where gm.user_id = v_uid
              and gm.status = 'PENDING_APPROVAL'
        )
        into v_has_pending_join;
    end if;

    v_payload := jsonb_build_object(
        'profile', (
            select to_jsonb(p)
            from public.profiles p
            where p.id = v_uid
            limit 1
        ),
        'group', case
            when v_active_group_id is not null then (
                select to_jsonb(g)
                from public.groups g
                where g.id = v_active_group_id
                limit 1
            )
            else null
        end,
        'has_pending_join', v_has_pending_join,
        'sub_teams', case
            when v_active_group_id is not null then coalesce((
                select jsonb_agg(to_jsonb(st) order by st.id)
                from public.sub_teams st
                where st.group_id = v_active_group_id
            ), '[]'::jsonb)
            else '[]'::jsonb
        end,
        'members', case
            when v_active_group_id is not null then coalesce((
                select jsonb_agg(to_jsonb(m) order by m.id)
                from public.group_members m
                where m.group_id = v_active_group_id
            ), '[]'::jsonb)
            else '[]'::jsonb
        end,
        'feature_overrides', case
            when v_active_group_id is not null then coalesce((
                select jsonb_agg(to_jsonb(fo) order by fo.id)
                from public.member_feature_overrides fo
                where fo.group_member_id in (
                    select m2.id from public.group_members m2 where m2.group_id = v_active_group_id
                )
            ), '[]'::jsonb)
            else '[]'::jsonb
        end,
        'my_goals', coalesce((
            select jsonb_agg(to_jsonb(gl) order by gl.id)
            from public.goals gl
            where gl.user_id = v_uid
        ), '[]'::jsonb),
        'my_progress_logs', coalesce((
            select jsonb_agg(to_jsonb(pl) order by pl.id)
            from public.daily_progress_logs pl
            where pl.user_id = v_uid
        ), '[]'::jsonb),
        'my_schedule_slots', coalesce((
            select jsonb_agg(to_jsonb(ss) order by ss.id)
            from public.weekly_schedule_slots ss
            where ss.user_id = v_uid
        ), '[]'::jsonb),
        'my_habits', coalesce((
            select jsonb_agg(to_jsonb(hb) order by hb.id)
            from public.habits hb
            where hb.user_id = v_uid
        ), '[]'::jsonb),
        'my_daily_tasks', coalesce((
            select jsonb_agg(to_jsonb(dt) order by dt.id)
            from public.daily_tasks dt
            where dt.user_id = v_uid
        ), '[]'::jsonb),
        'my_time_logs', coalesce((
            select jsonb_agg(to_jsonb(tl) order by tl.date_iso)
            from public.daily_time_logs tl
            where tl.user_id = v_uid
        ), '[]'::jsonb),
        'my_private_finance', (
            select to_jsonb(pf)
            from public.member_private_finances pf
            where pf.user_id = v_uid
            limit 1
        ),
        'deletion_requests', case
            when v_is_super_admin then coalesce((
                select jsonb_agg(to_jsonb(dr) order by dr.id)
                from public.deletion_requests dr
            ), '[]'::jsonb)
            when v_active_group_id is not null then coalesce((
                select jsonb_agg(to_jsonb(dr) order by dr.id)
                from public.deletion_requests dr
                where dr.group_id = v_active_group_id
            ), '[]'::jsonb)
            else '[]'::jsonb
        end,
        'weekly_submissions', case
            when v_active_group_id is not null then coalesce((
                select jsonb_agg(to_jsonb(ws) order by ws.id)
                from public.weekly_submissions ws
                where ws.group_id = v_active_group_id
            ), '[]'::jsonb)
            else '[]'::jsonb
        end,
        'my_fund_entries', case
            when v_active_member_id is not null then coalesce((
                select jsonb_agg(to_jsonb(fe) order by fe.id)
                from public.monthly_fund_entries fe
                where fe.group_member_id = v_active_member_id
            ), '[]'::jsonb)
            else '[]'::jsonb
        end,
        'sadaqah_disbursements', case
            when v_active_group_id is not null then coalesce((
                select jsonb_agg(to_jsonb(sd) order by sd.id)
                from public.sadaqah_disbursements sd
                where sd.group_id = v_active_group_id
            ), '[]'::jsonb)
            else '[]'::jsonb
        end
    );

    v_fingerprint := md5(v_payload::text);

    if p_known_fingerprint is not null and p_known_fingerprint = v_fingerprint then
        return jsonb_build_object(
            'unchanged', true,
            'fingerprint', v_fingerprint
        );
    end if;

    return v_payload || jsonb_build_object(
        'unchanged', false,
        'fingerprint', v_fingerprint
    );
end;
$$;

revoke all on function public.pull_cloud_snapshot(text) from public, anon;
grant execute on function public.pull_cloud_snapshot(text) to authenticated;
