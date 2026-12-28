-- ============================================================================
-- Migration 011: Full Sync Reliability, Trial & Rolling 6M Schedule,
-- Measurable Habits, Manager Lock Toggle, Remove Member, Self-Leave & Step-Down
-- Safe & idempotent: can be run multiple times in Supabase SQL Editor.
-- ============================================================================

-- 1. Ensure updated_at + Trial Period & Official 6-Month Program Start Date columns exist
alter table public.profiles add column if not exists updated_at timestamptz not null default now();
alter table public.profiles add column if not exists trial_start_date date;
alter table public.profiles add column if not exists trial_end_date date;
alter table public.profiles add column if not exists program_start_date date;

alter table public.group_members add column if not exists updated_at timestamptz not null default now();
alter table public.group_members add column if not exists trial_start_date date;
alter table public.group_members add column if not exists trial_end_date date;
alter table public.group_members add column if not exists program_start_date date;

-- 2. Measurable Habit columns (Goal-style measurement & partial daily marking)
alter table public.habits add column if not exists measurement_mode text not null default 'CHECKBOX';
alter table public.habits add column if not exists daily_target_value numeric(10, 2) not null default 1;
alter table public.habits add column if not exists unit text not null default '';
alter table public.habits add column if not exists daily_logged_units_json text not null default '{}';

-- 3. Security hardening: guard_profile_privilege_escalation MUST be SECURITY INVOKER so
--    current_user accurately reflects `authenticated` (not function owner `postgres`)!
create or replace function public.guard_profile_privilege_escalation()
returns trigger language plpgsql security invoker set search_path = '' as $$
begin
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

-- Prevent self-DELETE cascade wipe on profiles (allow INSERT & UPDATE only)
drop policy if exists "Owner updates own profile" on public.profiles;
drop policy if exists "Owner inserts own profile" on public.profiles;
drop policy if exists "Owner modifies own profile" on public.profiles;
create policy "Owner inserts own profile" on public.profiles for insert to authenticated
    with check ((select auth.uid()) = id or public.is_super_admin());
create policy "Owner modifies own profile" on public.profiles for update to authenticated
    using ((select auth.uid()) = id or public.is_super_admin())
    with check ((select auth.uid()) = id or public.is_super_admin());

-- Prevent bypassing SELF_EDIT_DELETE_GOALS_HABITS lock by nulling/changing group_id via direct REST UPDATE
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

-- Enforce group_id binding on deletion_requests INSERT + resolve_item_deletion_request (prevent cross-group delete)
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

-- Keep is_group_manager strictly synced with ACTIVE group_members role (no stale groups.manager_id backdoor)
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

-- 4. Update request_join_group_by_code so voluntary leavers (EXITED_VALID_REASON) can re-request join cleanly
--    and member rows carry schedule dates from profiles.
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

-- 5. Hardened Manager Kick/Remove Member RPC (syncs removal to Supabase & detaches user cleanly!)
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
    -- Acquire group-level lock to prevent concurrent last-manager race conditions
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

    -- Clear captain slot if removed member was captain
    update public.sub_teams
    set current_captain_user_id = null
    where group_id = v_target.group_id and current_captain_user_id = v_target.user_id;

    -- Transfer groups.manager_id if removed co-manager held primary manager_id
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

    -- Detach removed member's personal items from the group so they return safely to Solo Mode
    update public.goals set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    update public.habits set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    update public.daily_progress_logs set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    update public.weekly_schedule_slots set group_id = null where user_id = v_target.user_id and group_id = v_target.group_id;
    delete from public.member_feature_overrides where group_member_id = p_member_id;
    delete from public.deletion_requests where group_id = v_target.group_id and requester_user_id = v_target.user_id and status = 'PENDING';
end;
$$;

-- 6. Self-Leave Group RPC (Any member or Manager can leave voluntarily with sole-manager protection)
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

    if v_me.id is null or v_me.status <> 'ACTIVE' then
        return;
    end if;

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

    -- Detach leaving user's personal items from the group so they keep all data in Solo Mode
    update public.goals set group_id = null where user_id = v_uid and group_id = p_group_id;
    update public.habits set group_id = null where user_id = v_uid and group_id = p_group_id;
    update public.daily_progress_logs set group_id = null where user_id = v_uid and group_id = p_group_id;
    update public.weekly_schedule_slots set group_id = null where user_id = v_uid and group_id = p_group_id;
    delete from public.member_feature_overrides where group_member_id = v_me.id;
    delete from public.deletion_requests where group_id = p_group_id and requester_user_id = v_uid and status = 'PENDING';
end;
$$;

-- 7. Manager Voluntary Step-Down RPC (Steps down from MANAGER to MEMBER if another active Manager exists)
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

-- 8. Sync Group-Wide Enabled Features RPC (Fixes toggleGroupFeature cloud sync!)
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

-- 9. Sync Personal Trial Period & Official 6-Month Start Date RPC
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

-- 10. Server-Enforced Unlocked Self-Delete RPC (checks SELF_EDIT_DELETE_GOALS_HABITS lock!)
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

-- Restrict execute permissions strictly to authenticated users
revoke all on function public.request_join_group_by_code(text) from public, anon;
grant execute on function public.request_join_group_by_code(text) to authenticated;

revoke all on function public.resolve_item_deletion_request(uuid, boolean) from public, anon;
grant execute on function public.resolve_item_deletion_request(uuid, boolean) to authenticated;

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
