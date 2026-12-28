-- ============================================================================
-- Accountability OS — Migration 007: Specific Scheduled Days per Habit
-- Stores comma-separated RoutineDay names (e.g. SATURDAY,MONDAY,WEDNESDAY)
-- ============================================================================

alter table public.habits
    add column if not exists scheduled_days_csv text not null default '';
