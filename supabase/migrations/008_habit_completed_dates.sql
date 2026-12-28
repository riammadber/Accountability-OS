-- ============================================================================
-- Accountability OS — Migration 008: Habit Date Check-in History (CSV ISO)
-- Stores exact ISO dates (YYYY-MM-DD) for 12:00 AM next-day lock enforcement
-- ============================================================================

alter table public.habits
    add column if not exists completed_dates_csv text not null default '';
