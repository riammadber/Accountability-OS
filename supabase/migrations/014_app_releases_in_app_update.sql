-- ============================================================================
-- Migration 014: GoalFlow In-App Self-Update System (app_releases)
-- ============================================================================
-- Stores published Android APK releases hosted on Google Drive (or any HTTPS URL).
-- Read allowed for anon & authenticated (active releases only) so users can see
-- available updates even on the Login screen.
-- Writes (INSERT / UPDATE / DELETE) are strictly restricted to Super Admins.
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
