-- ============================================================================
-- Migration 009: Hardened Multi-Manager, Role-Based Privacy, Offline Sync & RPCs
-- Self-contained & idempotent upgrade over 001..008 or standalone execution.
-- ============================================================================

create extension if not exists "pgcrypto";

alter table public.profiles add column if not exists email text not null default '';
alter table public.profiles add column if not exists is_super_admin boolean not null default false;
alter table public.profiles add column if not exists updated_at timestamptz not null default now();

alter table public.group_members add column if not exists full_name text not null default '';
alter table public.group_members add column if not exists avatar_initials text not null default 'AO';
alter table public.group_members add column if not exists weekly_completion_percent int not null default 0;
alter table public.group_members add column if not exists monthly_completion_percent int not null default 0;
alter table public.group_members add column if not exists updated_at timestamptz not null default now();

alter table public.group_members drop constraint if exists group_members_status_check;
alter table public.group_members add constraint group_members_status_check
    check (status in ('PENDING_APPROVAL', 'ACTIVE', 'REJECTED', 'EXITED_VALID_REASON', 'DROPPED_OUT_FORFEITED'));

alter table public.goals alter column group_id drop not null;
alter table public.daily_tasks alter column group_id drop not null;
alter table public.habits alter column group_id drop not null;

alter table public.habits add column if not exists completed_days_csv text not null default 'false,false,false,false,false,false,false';
alter table public.habits add column if not exists scheduled_days_csv text not null default '';
alter table public.habits add column if not exists completed_dates_csv text not null default '';
alter table public.habits add column if not exists current_streak_days int not null default 0;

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
returns trigger language plpgsql security definer set search_path = '' as $$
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

drop trigger if exists trg_guard_profile_privilege on public.profiles;
create trigger trg_guard_profile_privilege
before insert or update on public.profiles
for each row execute function public.guard_profile_privilege_escalation();

alter table public.weekly_schedule_slots enable row level security;
alter table public.daily_progress_logs enable row level security;
alter table public.daily_time_logs enable row level security;
alter table public.deletion_requests enable row level security;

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

drop policy if exists "Members view groups" on public.groups;
create policy "Members view groups" on public.groups for select
    using (public.is_group_member(id) or public.is_group_manager(id));

drop policy if exists "Managers manage groups" on public.groups;
create policy "Managers manage groups" on public.groups for update
    using (public.is_group_manager(id)) with check (public.is_group_manager(id));

drop policy if exists "Members or self view group roster" on public.group_members;
create policy "Members or self view group roster" on public.group_members for select
    using (user_id = (select auth.uid()) or public.is_group_member(group_id) or public.is_group_manager(group_id));

drop policy if exists "Managers manage group roster" on public.group_members;

drop policy if exists "Owner manages own goals" on public.goals;
drop policy if exists "Owner reads own goals" on public.goals;
drop policy if exists "Owner inserts own goals" on public.goals;
drop policy if exists "Owner updates own goals" on public.goals;
drop policy if exists "Solo owner deletes ungrouped goals" on public.goals;

create policy "Owner reads own goals" on public.goals for select using ((select auth.uid()) = user_id);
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

drop policy if exists "Owner manages own habits" on public.habits;
drop policy if exists "Owner reads own habits" on public.habits;
drop policy if exists "Owner inserts own habits" on public.habits;
drop policy if exists "Owner updates own habits" on public.habits;
drop policy if exists "Solo owner deletes ungrouped habits" on public.habits;

create policy "Owner reads own habits" on public.habits for select using ((select auth.uid()) = user_id);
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

drop policy if exists "Members view and request deletions in group" on public.deletion_requests;
create policy "Members view and request deletions in group" on public.deletion_requests for select
    using (requester_user_id = (select auth.uid()) or public.is_group_manager(group_id) or public.is_super_admin());

drop policy if exists "Member creates own pending deletion request" on public.deletion_requests;
create policy "Member creates own pending deletion request" on public.deletion_requests for insert
    with check (
        (select auth.uid()) = requester_user_id
        and status = 'PENDING'
        and public.is_group_member(group_id)
        and (
            (target_type = 'GOAL' and exists (select 1 from public.goals g where g.id = target_id and g.user_id = (select auth.uid())))
            or (target_type = 'HABIT' and exists (select 1 from public.habits h where h.id = target_id and h.user_id = (select auth.uid())))
        )
    );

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
    values (v_member_id, v_group_id, v_team_id, v_uid, coalesce(v_profile.full_name, 'Manager'), coalesce(v_profile.avatar_initials, 'MG'), 'MANAGER', 'ACTIVE');
    return jsonb_build_object('group_id', v_group_id, 'invite_code', v_code, 'sub_team_id', v_team_id, 'member_id', v_member_id);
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
        update public.group_members set role = 'MEMBER', status = 'PENDING_APPROVAL', updated_at = now() where id = v_existing.id returning id into v_member_id;
    else
        select id into v_team_id from public.sub_teams where group_id = v_group.id order by created_at asc limit 1;
        select full_name, avatar_initials into v_profile from public.profiles where id = v_uid;
        v_member_id := gen_random_uuid();
        insert into public.group_members (id, group_id, sub_team_id, user_id, full_name, avatar_initials, role, status)
        values (v_member_id, v_group.id, v_team_id, v_uid, coalesce(v_profile.full_name, 'Member'), coalesce(v_profile.avatar_initials, 'MB'), 'MEMBER', 'PENDING_APPROVAL');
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
    if v_target.id is null or not public.is_group_manager(v_target.group_id) then raise exception 'Manager authorization required'; end if;
    if v_target.status <> 'PENDING_APPROVAL' then raise exception 'Join request is no longer pending'; end if;
    update public.group_members set role = 'MEMBER', status = case when p_approve then 'ACTIVE' else 'REJECTED' end, updated_at = now() where id = p_member_id;
end;
$$;

create or replace function public.set_member_manager_role(p_member_id uuid, p_make_manager boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare v_target record; v_active_managers int; v_next_manager_uid uuid;
begin
    if (select auth.uid()) is null then raise exception 'Authentication required'; end if;
    select id, group_id, user_id, role, status into v_target from public.group_members where id = p_member_id for update;
    if v_target.id is null or not public.is_group_manager(v_target.group_id) then raise exception 'Manager authorization required'; end if;
    if p_make_manager and v_target.status <> 'ACTIVE' then raise exception 'Only active group members can be promoted to Co-Manager'; end if;
    if not p_make_manager and v_target.role = 'MANAGER' then
        select count(*) into v_active_managers from public.group_members where group_id = v_target.group_id and role = 'MANAGER' and status = 'ACTIVE';
        if v_active_managers <= 1 and not public.is_super_admin() then raise exception 'Cannot demote the last active Manager'; end if;
    end if;
    update public.group_members set role = case when p_make_manager then 'MANAGER' else 'MEMBER' end, updated_at = now() where id = p_member_id;
    if not p_make_manager then
        select user_id into v_next_manager_uid from public.group_members
        where group_id = v_target.group_id and role = 'MANAGER' and status = 'ACTIVE' and user_id <> v_target.user_id
        order by joined_at asc limit 1;
        if v_next_manager_uid is not null then
            update public.groups set manager_id = v_next_manager_uid where id = v_target.group_id and manager_id = v_target.user_id;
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
            delete from public.goals where id = v_req.target_id and user_id = v_req.requester_user_id and (user_id <> v_uid or public.is_super_admin());
        elsif v_req.target_type = 'HABIT' then
            delete from public.habits where id = v_req.target_id and user_id = v_req.requester_user_id and (user_id <> v_uid or public.is_super_admin());
        end if;
        update public.deletion_requests set status = 'APPROVED' where id = p_request_id;
    else
        update public.deletion_requests set status = 'REJECTED' where id = p_request_id;
    end if;
end;
$$;

create or replace function public.manager_direct_delete_item(p_target_type text, p_target_id uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := (select auth.uid()); v_owner_id uuid; v_group_id uuid;
begin
    if v_uid is null then raise exception 'Authentication required'; end if;
    if p_target_type = 'GOAL' then select user_id, group_id into v_owner_id, v_group_id from public.goals where id = p_target_id;
    elsif p_target_type = 'HABIT' then select user_id, group_id into v_owner_id, v_group_id from public.habits where id = p_target_id;
    else raise exception 'Unsupported target type'; end if;
    if v_owner_id is null then return; end if;
    if not public.is_super_admin() then
        if v_group_id is null or not public.is_group_manager(v_group_id) then raise exception 'Manager authorization required'; end if;
        if v_owner_id = v_uid then raise exception 'Managers cannot directly delete their own Goal or Habit.'; end if;
    end if;
    if p_target_type = 'GOAL' then delete from public.goals where id = p_target_id;
    else delete from public.habits where id = p_target_id; end if;
    delete from public.deletion_requests where target_type = p_target_type and target_id = p_target_id;
end;
$$;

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
