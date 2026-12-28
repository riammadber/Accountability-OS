-- ============================================================================
-- Accountability OS — Migration 005: Decimal Goal Progress Units (e.g. 1.5 hrs)
-- Upgrades daily_progress_logs.completed_units from integer to numeric(10, 2)
-- ============================================================================

alter table public.daily_progress_logs
    alter column completed_units type numeric(10, 2) using completed_units::numeric(10, 2);

alter table public.daily_progress_logs
    drop constraint if exists daily_progress_logs_completed_units_check;

alter table public.daily_progress_logs
    add constraint daily_progress_logs_completed_units_check check (completed_units > 0);
