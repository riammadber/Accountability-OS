-- ============================================================================
-- Migration 013: Add Member by Email (Direct Add if Solo, Invitation Request
--                if Already in Another Group) + Respond & Cancel RPCs
-- Safe & idempotent — paste into Supabase SQL Editor and click Run.
-- ============================================================================

-- 1. Case-insensitive email index on profiles for fast member lookup
create index if not exists idx_profiles_lower_email
    on public.profiles (lower(email));

-- 2. Group Invitations table (used when an invited user is already in another group)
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

create index if not exists idx_group_invitations_invited_status
    on public.group_invitations (invited_user_id, status);

create index if not exists idx_group_invitations_group_status
    on public.group_invitations (group_id, status);

alter table public.group_invitations enable row level security;

drop policy if exists "Invitee or group manager reads group invitations" on public.group_invitations;
create policy "Invitee or group manager reads group invitations"
    on public.group_invitations for select
    using (
        invited_user_id = (select auth.uid())
        or public.is_group_manager(group_id)
        or public.is_super_admin()
    );

-- Note: No direct client INSERT/UPDATE/DELETE policies on group_invitations;
-- all writes go strictly through the hardened SECURITY DEFINER RPCs below.

-- 3. RPC: Manager adds/invites an existing app user by email
--    - If user is NOT in any active group -> directly adds them as ACTIVE member!
--    - If user IS ALREADY in another active group -> creates a PENDING invitation request!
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
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    if not public.is_group_manager(p_group_id) then
        raise exception 'Manager authorization required';
    end if;

    if v_clean_email = '' or position('@' in v_clean_email) = 0 then
        raise exception 'Invalid email address';
    end if;

    select name into v_group_name
    from public.groups
    where id = p_group_id
    for update;

    if v_group_name is null then
        raise exception 'Group not found';
    end if;

    select coalesce(nullif(trim(full_name), ''), 'Manager')
    into v_inviter_name
    from public.profiles
    where id = v_uid;

    -- Find user by email in public.profiles (fallback to auth.users if profiles.email was blank)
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
        return jsonb_build_object(
            'outcome', 'USER_NOT_FOUND',
            'email', v_clean_email
        );
    end if;

    v_target_name := coalesce(nullif(trim(v_target_name), ''), split_part(v_clean_email, '@', 1), 'Member');
    v_target_initials := coalesce(nullif(trim(v_target_initials), ''), upper(left(v_target_name, 2)));

    -- Resolve valid sub_team_id belonging to p_group_id
    if p_sub_team_id is not null then
        select id into v_resolved_sub_team_id
        from public.sub_teams
        where id = p_sub_team_id and group_id = p_group_id
        limit 1;
    end if;
    if v_resolved_sub_team_id is null then
        select id into v_resolved_sub_team_id
        from public.sub_teams
        where group_id = p_group_id
        order by created_at asc
        limit 1;
    end if;

    -- Check if already ACTIVE in THIS group
    select status into v_same_group_status
    from public.group_members
    where group_id = p_group_id and user_id = v_target_uid
    limit 1;

    if v_same_group_status = 'ACTIVE' then
        return jsonb_build_object(
            'outcome', 'ALREADY_IN_THIS_GROUP',
            'member_name', v_target_name,
            'email', v_clean_email
        );
    end if;

    -- Check if user is ALREADY ACTIVE in ANY OTHER group
    select group_id into v_other_active_group_id
    from public.group_members
    where user_id = v_target_uid
      and status = 'ACTIVE'
      and group_id <> p_group_id
    limit 1;

    if v_other_active_group_id is not null then
        -- Already in another group -> send a PENDING invitation request (do NOT force-move!)
        insert into public.group_invitations (
            group_id, group_name, sub_team_id,
            invited_user_id, invited_email, invited_user_name,
            invited_by_user_id, invited_by_name,
            status, created_at, updated_at, responded_at
        )
        values (
            p_group_id, v_group_name, v_resolved_sub_team_id,
            v_target_uid, v_clean_email, v_target_name,
            v_uid, v_inviter_name,
            'PENDING', now(), now(), null
        )
        on conflict (group_id, invited_user_id) do update
            set group_name = excluded.group_name,
                sub_team_id = excluded.sub_team_id,
                invited_email = excluded.invited_email,
                invited_user_name = excluded.invited_user_name,
                invited_by_user_id = excluded.invited_by_user_id,
                invited_by_name = excluded.invited_by_name,
                status = 'PENDING',
                updated_at = now(),
                responded_at = null
        returning id into v_invitation_id;

        return jsonb_build_object(
            'outcome', 'INVITATION_SENT',
            'invitation_id', v_invitation_id,
            'member_name', v_target_name,
            'email', v_clean_email
        );
    end if;

    -- User is NOT in any active group -> add DIRECTLY as ACTIVE member!
    insert into public.group_members (
        group_id, sub_team_id, user_id, full_name, avatar_initials,
        role, status, trial_start_date, trial_end_date, program_start_date,
        joined_at, updated_at
    )
    values (
        p_group_id, v_resolved_sub_team_id, v_target_uid, v_target_name, v_target_initials,
        'MEMBER', 'ACTIVE', v_trial_start, v_trial_end, v_program_start,
        now(), now()
    )
    on conflict (group_id, user_id) do update
        set sub_team_id = excluded.sub_team_id,
            full_name = excluded.full_name,
            avatar_initials = excluded.avatar_initials,
            role = 'MEMBER',
            status = 'ACTIVE',
            trial_start_date = excluded.trial_start_date,
            trial_end_date = excluded.trial_end_date,
            program_start_date = excluded.program_start_date,
            updated_at = now();

    -- Attach user's ungrouped personal goals/habits/logs/slots to this new group
    update public.goals set group_id = p_group_id where user_id = v_target_uid and group_id is null;
    update public.habits set group_id = p_group_id where user_id = v_target_uid and group_id is null;
    update public.daily_progress_logs set group_id = p_group_id where user_id = v_target_uid and group_id is null;
    update public.weekly_schedule_slots set group_id = p_group_id where user_id = v_target_uid and group_id is null;

    -- Mark any prior invitation from this group as ACCEPTED
    update public.group_invitations
    set status = 'ACCEPTED', updated_at = now(), responded_at = now()
    where group_id = p_group_id and invited_user_id = v_target_uid and status = 'PENDING';

    return jsonb_build_object(
        'outcome', 'ADDED_DIRECTLY',
        'member_name', v_target_name,
        'email', v_clean_email
    );
end;
$$;

-- 4. RPC: Invited user accepts or declines a pending group invitation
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
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    select * into v_inv
    from public.group_invitations
    where id = p_invitation_id
    for update;

    if v_inv is null then
        raise exception 'Invitation not found';
    end if;

    if v_inv.invited_user_id <> v_uid then
        raise exception 'You can only respond to your own group invitation';
    end if;

    if v_inv.status <> 'PENDING' then
        return jsonb_build_object('outcome', v_inv.status, 'group_name', v_inv.group_name);
    end if;

    if not p_accept then
        update public.group_invitations
        set status = 'DECLINED', updated_at = now(), responded_at = now()
        where id = p_invitation_id;

        return jsonb_build_object('outcome', 'DECLINED', 'group_name', v_inv.group_name);
    end if;

    -- Accepting invitation: safely check if user is leaving an existing active group
    select gm.group_id, gm.role
    into v_old_group_id, v_old_role
    from public.group_members gm
    where gm.user_id = v_uid
      and gm.status = 'ACTIVE'
      and gm.group_id <> v_inv.group_id
    limit 1;

    if v_old_group_id is not null then
        perform 1 from public.groups where id = v_old_group_id for update;

        if v_old_role = 'MANAGER' then
            select count(*) into v_other_managers
            from public.group_members
            where group_id = v_old_group_id
              and user_id <> v_uid
              and status = 'ACTIVE'
              and role = 'MANAGER';

            select count(*) into v_other_members
            from public.group_members
            where group_id = v_old_group_id
              and user_id <> v_uid
              and status = 'ACTIVE';

            if v_other_managers = 0 and v_other_members > 0 then
                raise exception 'You are the only Manager of your current group. Promote another active member before switching groups.';
            end if;
        end if;

        update public.sub_teams
        set current_captain_user_id = null
        where group_id = v_old_group_id and current_captain_user_id = v_uid;

        update public.group_members
        set status = 'EXITED_VALID_REASON',
            role = 'MEMBER',
            updated_at = now()
        where group_id = v_old_group_id and user_id = v_uid;

        delete from public.deletion_requests
        where group_id = v_old_group_id and requester_user_id = v_uid and status = 'PENDING';
    end if;

    -- Fetch user's profile info
    select coalesce(nullif(trim(full_name), ''), 'Member'),
           coalesce(nullif(trim(avatar_initials), ''), 'AO'),
           trial_start_date, trial_end_date, program_start_date
    into v_user_name, v_user_initials, v_trial_start, v_trial_end, v_program_start
    from public.profiles
    where id = v_uid;

    -- Resolve target sub_team_id
    if v_inv.sub_team_id is not null then
        select id into v_resolved_sub_team_id
        from public.sub_teams
        where id = v_inv.sub_team_id and group_id = v_inv.group_id
        limit 1;
    end if;
    if v_resolved_sub_team_id is null then
        select id into v_resolved_sub_team_id
        from public.sub_teams
        where group_id = v_inv.group_id
        order by created_at asc
        limit 1;
    end if;

    -- Activate membership in the new group
    insert into public.group_members (
        group_id, sub_team_id, user_id, full_name, avatar_initials,
        role, status, trial_start_date, trial_end_date, program_start_date,
        joined_at, updated_at
    )
    values (
        v_inv.group_id, v_resolved_sub_team_id, v_uid, v_user_name, v_user_initials,
        'MEMBER', 'ACTIVE', v_trial_start, v_trial_end, v_program_start,
        now(), now()
    )
    on conflict (group_id, user_id) do update
        set sub_team_id = excluded.sub_team_id,
            full_name = excluded.full_name,
            avatar_initials = excluded.avatar_initials,
            role = 'MEMBER',
            status = 'ACTIVE',
            trial_start_date = excluded.trial_start_date,
            trial_end_date = excluded.trial_end_date,
            program_start_date = excluded.program_start_date,
            updated_at = now();

    -- Move user's personal goals/habits/logs/slots to the new group
    update public.goals set group_id = v_inv.group_id where user_id = v_uid;
    update public.habits set group_id = v_inv.group_id where user_id = v_uid;
    update public.daily_progress_logs set group_id = v_inv.group_id where user_id = v_uid;
    update public.weekly_schedule_slots set group_id = v_inv.group_id where user_id = v_uid;

    update public.group_invitations
    set status = 'ACCEPTED', updated_at = now(), responded_at = now()
    where id = p_invitation_id;

    return jsonb_build_object(
        'outcome', 'ACCEPTED',
        'group_id', v_inv.group_id,
        'group_name', v_inv.group_name
    );
end;
$$;

-- 5. RPC: Group Manager cancels a pending outgoing invitation
create or replace function public.cancel_group_invitation(
    p_invitation_id uuid
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_group_id uuid;
begin
    if v_uid is null then
        raise exception 'Authentication required';
    end if;

    select group_id into v_group_id
    from public.group_invitations
    where id = p_invitation_id;

    if v_group_id is null then return; end if;

    if not public.is_group_manager(v_group_id) then
        raise exception 'Manager authorization required';
    end if;

    update public.group_invitations
    set status = 'CANCELLED', updated_at = now(), responded_at = now()
    where id = p_invitation_id and status = 'PENDING';
end;
$$;

-- 6. Upgrade pull_cloud_snapshot (SECURITY INVOKER) to also include incoming & sent invitations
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
        ), '[]'::jsonb) else '[]'::jsonb end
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
