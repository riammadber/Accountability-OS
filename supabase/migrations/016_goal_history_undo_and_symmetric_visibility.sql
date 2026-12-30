-- ============================================================================
-- Migration 016: Goal History (Soft-Delete/Archive), Manager Undo Requests,
-- Symmetric Goal/Habit & Real-Time Income Visibility, and Delete Bug Fixes
-- Safe & idempotent: can be run multiple times without error.
--
-- Privacy rules (strictly enforced at PostgreSQL RLS level):
--   1. PEER_PROGRESS_VISIBILITY OFF -> NOBODY (incl. Manager & Super Admin)
--      can read another member's Active goals, History goals, logs, or habits.
--   2. PEER_PROGRESS_VISIBILITY ON  -> Everyone in the group sees Active goals
--      & habits (Read-Only), and Active Managers also see deleted History &
--      can send Undo (restore) requests (requiring Member acceptance).
--   3. INCOME_VISIBILITY OFF -> NOBODY (incl. Manager & Super Admin) sees
--      another member's monthly income.
--   4. INCOME_VISIBILITY ON  -> Everyone in the group sees current real-time
--      monthly income ONLY (NO income history table).
--   5. daily_tasks (To-Do), monthly_fund_entries, weekly_schedule_slots, and
--      daily_time_logs remain 100% private to the owner at all times.
-- ============================================================================

-- 1. Soft-delete / archive columns on public.goals
alter table public.goals
    add column if not exists deleted_at timestamptz,
    add column if not exists deleted_by uuid references public.profiles(id) on delete set null,
    add column if not exists delete_reason text not null default '';

create index if not exists idx_goals_user_deleted
    on public.goals (user_id, deleted_at);

-- Backfill SELF_EDIT_DELETE_GOALS_HABITS on legacy groups created with only the original 4 default features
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

-- 2. Goal Restore (Undo) Requests table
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

create index if not exists idx_goal_restore_target_status
    on public.goal_restore_requests (target_user_id, status);
create index if not exists idx_goal_restore_group_status
    on public.goal_restore_requests (group_id, status);
create unique index if not exists uq_goal_restore_pending
    on public.goal_restore_requests (group_id, goal_id)
    where status = 'PENDING';

alter table public.goal_restore_requests enable row level security;

drop policy if exists "Goal restore participants read requests" on public.goal_restore_requests;
create policy "Goal restore participants read requests"
    on public.goal_restore_requests
    for select
    to authenticated
    using (
        (select auth.uid()) = target_user_id
        or (select auth.uid()) = requested_by_user_id
        or public.is_group_manager(group_id)
    );

grant select on public.goal_restore_requests to authenticated;

-- 3. Strict Symmetric Visibility Functions (NO Manager or Super Admin bypass when OFF!)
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

    if v_uid = p_target_user_id then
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
          and coalesce(
              fo.is_unlocked,
              'PEER_PROGRESS_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))
          ) = true
    );
end;
$$;

create or replace function public.can_inspect_member_goal_history(p_target_user_id uuid)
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

    if v_uid = p_target_user_id then
        return true;
    end if;

    -- History is visible ONLY to an Active Manager of a shared group AND ONLY when PEER_PROGRESS_VISIBILITY is ON!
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
          and viewer.role = 'MANAGER'
          and target.user_id = p_target_user_id
          and target.status = 'ACTIVE'
          and coalesce(
              fo.is_unlocked,
              'PEER_PROGRESS_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))
          ) = true
    );
end;
$$;

create or replace function public.can_view_member_income(p_target_user_id uuid)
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

    if v_uid = p_target_user_id then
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
           and fo.feature_key = 'INCOME_VISIBILITY'
        where viewer.user_id = v_uid
          and viewer.status = 'ACTIVE'
          and target.user_id = p_target_user_id
          and target.status = 'ACTIVE'
          and coalesce(
              fo.is_unlocked,
              'INCOME_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))
          ) = true
    );
end;
$$;

revoke all on function public.can_inspect_member_progress(uuid) from public, anon;
grant execute on function public.can_inspect_member_progress(uuid) to authenticated;

revoke all on function public.can_inspect_member_goal_history(uuid) from public, anon;
grant execute on function public.can_inspect_member_goal_history(uuid) to authenticated;

revoke all on function public.can_view_member_income(uuid) from public, anon;
grant execute on function public.can_view_member_income(uuid) to authenticated;

-- 4. Update RLS Policies on goals, daily_progress_logs, habits, and member_private_finances
drop policy if exists "Owner reads own goals" on public.goals;
drop policy if exists "Managers inspect member goals" on public.goals;
drop policy if exists "Authorized members inspect member goals" on public.goals;
create policy "Authorized members inspect member goals"
    on public.goals
    for select
    using (
        (deleted_at is null and public.can_inspect_member_progress(user_id))
        or (deleted_at is not null and public.can_inspect_member_goal_history(user_id))
    );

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

drop policy if exists "Owner only private income" on public.member_private_finances;
drop policy if exists "Authorized members view real-time income" on public.member_private_finances;
drop policy if exists "Owner inserts own income" on public.member_private_finances;
drop policy if exists "Owner updates own income" on public.member_private_finances;
drop policy if exists "Owner deletes own income" on public.member_private_finances;

create policy "Authorized members view real-time income"
    on public.member_private_finances
    for select
    using (public.can_view_member_income(user_id));

create policy "Owner inserts own income"
    on public.member_private_finances
    for insert
    with check ((select auth.uid()) = user_id);

create policy "Owner updates own income"
    on public.member_private_finances
    for update
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Owner deletes own income"
    on public.member_private_finances
    for delete
    using ((select auth.uid()) = user_id);

-- 5. Recursive Soft-Delete (Archive) helper + Fixed Delete RPCs (supports group_id IS NULL trial/solo goals!)
create or replace function public.archive_goal_tree_internal(
    p_goal_id uuid,
    p_owner_id uuid,
    p_actor_id uuid,
    p_reason text default ''
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    with recursive goal_tree as (
        select id from public.goals
        where id = p_goal_id and user_id = p_owner_id
        union all
        select c.id
        from public.goals c
        join goal_tree t on c.parent_goal_id = t.id
        where c.user_id = p_owner_id
    )
    update public.goals
    set deleted_at = coalesce(deleted_at, now()),
        deleted_by = coalesce(deleted_by, p_actor_id),
        delete_reason = case
            when btrim(coalesce(p_reason, '')) <> '' then btrim(p_reason)
            else delete_reason
        end
    where id in (select id from goal_tree)
      and user_id = p_owner_id;
end;
$$;

revoke all on function public.archive_goal_tree_internal(uuid, uuid, uuid, text) from public, anon, authenticated;

create or replace function public.self_delete_unlocked_item(
    p_target_type text,
    p_target_id uuid
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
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

        select ('SELF_EDIT_DELETE_GOALS_HABITS' = any(coalesce(enabled_features, array[]::text[])))
        into v_group_enabled
        from public.groups where id = v_group_id;

        v_is_unlocked := coalesce(v_override, v_group_enabled, false);
    end if;

    if not v_is_unlocked then
        raise exception 'Self-delete is currently locked by Group Manager. Submit a deletion request instead.';
    end if;

    if p_target_type = 'GOAL' then
        perform public.archive_goal_tree_internal(p_target_id, v_owner_id, v_uid, 'User deleted');
    else
        delete from public.habits where id = p_target_id and user_id = v_owner_id;
    end if;
    delete from public.deletion_requests where target_type = p_target_type and target_id = p_target_id;
end;
$$;

create or replace function public.resolve_item_deletion_request(p_request_id uuid, p_approve boolean)
returns void
language plpgsql
security definer
set search_path = ''
as $$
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
            if exists (
                select 1 from public.group_members gm
                where gm.group_id = v_req.group_id
                  and gm.user_id = v_req.requester_user_id
                  and gm.status = 'ACTIVE'
            ) then
                perform public.archive_goal_tree_internal(
                    v_req.target_id,
                    v_req.requester_user_id,
                    v_uid,
                    coalesce(nullif(btrim(v_req.reason), ''), 'Approved deletion')
                );
            end if;
        elsif v_req.target_type = 'HABIT' then
            delete from public.habits
            where id = v_req.target_id
              and user_id = v_req.requester_user_id
              and (group_id = v_req.group_id or group_id is null)
              and (user_id <> v_uid or public.is_super_admin());
        end if;
        update public.deletion_requests set status = 'APPROVED' where id = p_request_id;
    else
        update public.deletion_requests set status = 'REJECTED' where id = p_request_id;
    end if;
end;
$$;

create or replace function public.manager_direct_delete_item(p_target_type text, p_target_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_owner_id uuid;
    v_group_id uuid;
    v_is_authorized_manager boolean := false;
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
        select exists (
            select 1
            from public.group_members mgr
            join public.group_members target
                on target.group_id = mgr.group_id
            where mgr.user_id = v_uid
              and mgr.role = 'MANAGER'
              and mgr.status = 'ACTIVE'
              and target.user_id = v_owner_id
              and target.status = 'ACTIVE'
              and (v_group_id is null or mgr.group_id = v_group_id)
        ) into v_is_authorized_manager;

        if not v_is_authorized_manager then
            raise exception 'Manager authorization required';
        end if;
        if v_owner_id = v_uid then
            raise exception 'Managers cannot directly delete their own Goal or Habit. Submit a request for another Co-Manager.';
        end if;
    end if;

    if p_target_type = 'GOAL' then
        perform public.archive_goal_tree_internal(p_target_id, v_owner_id, v_uid, 'Manager archived');
    else
        delete from public.habits where id = p_target_id;
    end if;
    delete from public.deletion_requests where target_type = p_target_type and target_id = p_target_id;
end;
$$;

-- 6. Goal Restore (Undo) Request RPCs
create or replace function public.request_goal_restore(
    p_group_id uuid,
    p_goal_id uuid,
    p_reason text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_goal record;
    v_root_id uuid;
    v_root record;
    v_cur_parent uuid;
    v_cur_deleted timestamptz;
    v_manager_name text;
    v_req_id uuid;
    v_hops int := 0;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;

    -- Must be active Manager of p_group_id AND PEER_PROGRESS_VISIBILITY must be ON for caller
    if not exists (
        select 1
        from public.group_members mgr
        join public.groups g on g.id = mgr.group_id
        left join public.member_feature_overrides fo
            on fo.group_member_id = mgr.id and fo.feature_key = 'PEER_PROGRESS_VISIBILITY'
        where mgr.group_id = p_group_id
          and mgr.user_id = v_uid
          and mgr.role = 'MANAGER'
          and mgr.status = 'ACTIVE'
          and coalesce(
              fo.is_unlocked,
              'PEER_PROGRESS_VISIBILITY' = any(coalesce(g.enabled_features, array[]::text[]))
          ) = true
    ) then
        raise exception 'Manager authorization required and goal visibility must be ON';
    end if;

    select id, user_id, title, horizon, parent_goal_id, deleted_at
    into v_goal
    from public.goals
    where id = p_goal_id;

    if v_goal.id is null or v_goal.deleted_at is null then
        raise exception 'Archived goal not found';
    end if;
    if v_goal.user_id = v_uid then
        raise exception 'Use your own restore controls instead';
    end if;
    if not exists (
        select 1 from public.group_members
        where group_id = p_group_id and user_id = v_goal.user_id and status = 'ACTIVE'
    ) then
        raise exception 'Target member is not active in this group';
    end if;

    -- Walk up to highest archived ancestor so restoring brings back the entire goal cascade cleanly
    v_root_id := v_goal.id;
    v_cur_parent := v_goal.parent_goal_id;
    while v_cur_parent is not null and v_hops < 10 loop
        select parent_goal_id, deleted_at into v_cur_parent, v_cur_deleted
        from public.goals
        where id = (select parent_goal_id from public.goals where id = v_root_id);
        exit when v_cur_deleted is null;
        select parent_goal_id into v_root_id from public.goals where id = v_root_id;
        v_hops := v_hops + 1;
    end loop;

    select id, user_id, title, horizon into v_root from public.goals where id = v_root_id;
    select coalesce(nullif(btrim(full_name), ''), 'Manager') into v_manager_name
    from public.profiles where id = v_uid;

    select id into v_req_id
    from public.goal_restore_requests
    where group_id = p_group_id and goal_id = v_root.id and status = 'PENDING'
    limit 1;

    if v_req_id is null then
        insert into public.goal_restore_requests (
            group_id, goal_id, goal_title, goal_horizon,
            target_user_id, requested_by_user_id, requested_by_name,
            reason, status, created_at
        )
        values (
            p_group_id, v_root.id, v_root.title, v_root.horizon,
            v_root.user_id, v_uid, v_manager_name,
            btrim(coalesce(p_reason, '')), 'PENDING', now()
        )
        returning id into v_req_id;
    end if;

    return jsonb_build_object(
        'id', v_req_id,
        'goal_id', v_root.id,
        'goal_title', v_root.title,
        'status', 'PENDING'
    );
end;
$$;

create or replace function public.respond_to_goal_restore_request(
    p_request_id uuid,
    p_accept boolean
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_req record;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;

    select * into v_req
    from public.goal_restore_requests
    where id = p_request_id
    for update;

    if v_req.id is null or v_req.status <> 'PENDING' then
        raise exception 'Pending restore request not found';
    end if;
    if v_req.target_user_id <> v_uid then
        raise exception 'Only the goal owner can accept or decline this restore request';
    end if;

    if p_accept then
        -- Restore root goal + all archived descendants regardless of 6-goal quota (approved Option ক)
        with recursive restore_tree as (
            select id from public.goals
            where id = v_req.goal_id and user_id = v_uid
            union all
            select c.id
            from public.goals c
            join restore_tree t on c.parent_goal_id = t.id
            where c.user_id = v_uid
        )
        update public.goals
        set deleted_at = null,
            deleted_by = null,
            delete_reason = ''
        where id in (select id from restore_tree)
          and user_id = v_uid;

        update public.goal_restore_requests
        set status = 'ACCEPTED', responded_at = now()
        where id = p_request_id;

        return jsonb_build_object('outcome', 'ACCEPTED', 'goal_id', v_req.goal_id, 'goal_title', v_req.goal_title);
    else
        update public.goal_restore_requests
        set status = 'DECLINED', responded_at = now()
        where id = p_request_id;

        return jsonb_build_object('outcome', 'DECLINED', 'goal_id', v_req.goal_id, 'goal_title', v_req.goal_title);
    end if;
end;
$$;

create or replace function public.cancel_goal_restore_request(p_request_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_group_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    select group_id into v_group_id from public.goal_restore_requests where id = p_request_id;
    if v_group_id is null then return; end if;
    if not public.is_group_manager(v_group_id) then
        raise exception 'Manager authorization required';
    end if;
    update public.goal_restore_requests
    set status = 'CANCELLED', responded_at = now()
    where id = p_request_id and status = 'PENDING';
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

-- 7. Upgrade pull_cloud_snapshot to include real-time member_incomes (ONLY when INCOME_VISIBILITY ON)
--    and pending goal_restore_requests (incoming for member, sent for manager)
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
    else
        v_is_manager := public.is_group_manager(v_active_group_id);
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
        'member_incomes', case when v_active_group_id is not null then coalesce((
            select jsonb_agg(jsonb_build_object('user_id', pf.user_id, 'monthly_income_bdt', pf.monthly_income_bdt) order by pf.user_id)
            from public.member_private_finances pf
            join public.group_members gm2 on gm2.user_id = pf.user_id
            where gm2.group_id = v_active_group_id
              and gm2.status = 'ACTIVE'
              and public.can_view_member_income(pf.user_id)
        ), '[]'::jsonb) else '[]'::jsonb end,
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
        ), '[]'::jsonb) else '[]'::jsonb end,
        'incoming_invitations', coalesce((
            select jsonb_agg(to_jsonb(gi) order by gi.created_at desc, gi.id)
            from public.group_invitations gi
            where gi.invited_user_id = v_uid and gi.status = 'PENDING'
        ), '[]'::jsonb),
        'sent_invitations', case when v_active_group_id is not null and v_is_manager then coalesce((
            select jsonb_agg(to_jsonb(gi) order by gi.created_at desc, gi.id)
            from public.group_invitations gi
            where gi.group_id = v_active_group_id and gi.status = 'PENDING'
        ), '[]'::jsonb) else '[]'::jsonb end,
        'incoming_restore_requests', coalesce((
            select jsonb_agg(to_jsonb(rr) order by rr.created_at desc, rr.id)
            from public.goal_restore_requests rr
            where rr.target_user_id = v_uid and rr.status = 'PENDING'
        ), '[]'::jsonb),
        'sent_restore_requests', case when v_active_group_id is not null and v_is_manager then coalesce((
            select jsonb_agg(to_jsonb(rr) order by rr.created_at desc, rr.id)
            from public.goal_restore_requests rr
            where rr.group_id = v_active_group_id and rr.status = 'PENDING'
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
