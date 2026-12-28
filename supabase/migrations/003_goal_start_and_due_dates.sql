-- ============================================================================
-- Accountability OS — Migration 003: Automatic Goal Start & Horizon Completion Dates
-- Stores start_date and due_date internally for 6M, Quarter, Month & Weekly cascades
-- ============================================================================

alter table public.goals
    add column if not exists start_date date not null default current_date;
