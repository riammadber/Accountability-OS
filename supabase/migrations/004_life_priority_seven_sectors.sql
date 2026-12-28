-- ============================================================================
-- Accountability OS — Migration 004: Update Life Priority to 7 Core Sectors
-- 1. Spiritual  2. Career & Professional  3. Financial  4. Academic / Job
-- 5. Self Growth  6. Health  7. Personal Goals
-- ============================================================================

update public.goals
set life_priority = case life_priority
    when 'SPIRITUALITY' then 'SPIRITUAL'
    when 'FINANCE' then 'FINANCIAL'
    when 'HEALTH_WELLBEING' then 'HEALTH'
    when 'ACADEMIC_SKILL_CAREER' then 'ACADEMIC_JOB'
    when 'PERSONAL_DEVELOPMENT' then 'SELF_GROWTH'
    when 'RELATIONSHIP' then 'PERSONAL_GOALS'
    else life_priority
end;

update public.habits
set life_priority = case life_priority
    when 'SPIRITUALITY' then 'SPIRITUAL'
    when 'FINANCE' then 'FINANCIAL'
    when 'HEALTH_WELLBEING' then 'HEALTH'
    when 'ACADEMIC_SKILL_CAREER' then 'ACADEMIC_JOB'
    when 'PERSONAL_DEVELOPMENT' then 'SELF_GROWTH'
    when 'RELATIONSHIP' then 'PERSONAL_GOALS'
    else life_priority
end;

alter table public.goals drop constraint if exists goals_life_priority_check;
alter table public.goals
    add constraint goals_life_priority_check check (life_priority in (
        'SPIRITUAL',
        'CAREER_PROFESSIONAL',
        'FINANCIAL',
        'ACADEMIC_JOB',
        'SELF_GROWTH',
        'HEALTH',
        'PERSONAL_GOALS'
    ));

alter table public.habits drop constraint if exists habits_life_priority_check;
alter table public.habits
    add constraint habits_life_priority_check check (life_priority in (
        'SPIRITUAL',
        'CAREER_PROFESSIONAL',
        'FINANCIAL',
        'ACADEMIC_JOB',
        'SELF_GROWTH',
        'HEALTH',
        'PERSONAL_GOALS'
    ));
