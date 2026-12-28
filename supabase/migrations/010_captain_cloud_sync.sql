-- ============================================================================
-- Migration 010: Direct Captain Selection / Removal with Cloud Sync RPC
-- Paste this in Supabase SQL Editor and click "Run" (idempotent).
-- ============================================================================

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

    -- Clear existing Captain role in this sub-team (never touch MANAGER rows)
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
