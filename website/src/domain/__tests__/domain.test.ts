import { describe, expect, it } from 'vitest';
import {
  buildGoalSevenDayInputSlots,
  calculateMonthlyFundEntry,
  computeCascadeDates,
  computeRolledUpGoals,
  computeTrialEndDateIso,
  evaluateGoalFlowProgress,
  evaluateGoalQuota,
  evaluateMonthlyMemberReport,
  isFeatureUnlocked,
  validateGoalLogDateWindow,
  validateTrialDurationDays,
  validateWeeklyGoalDayAllocation,
  type AccountabilityGroup,
  type DailyProgressLog,
  type GroupMember,
  type Habit,
  type SmartGoal,
} from '../index';

function makeGoal(overrides: Partial<SmartGoal> & { id: string; horizon: SmartGoal['horizon'] }): SmartGoal {
  return {
    userId: 'u1',
    groupId: 'g1',
    parentGoalId: null,
    lifePriority: 'SPIRITUAL',
    priorityRank: 'PRIMARY_MUST_DO',
    periodLabel: 'Week 1',
    title: 'Test Goal',
    measurableMetric: '10 pages',
    targetValue: 10,
    currentValue: 0,
    unit: 'pages',
    startDateIso: '2026-12-01',
    dueDateIso: '2026-12-07',
    whyImportant: '',
    deleteReason: '',
    ...overrides,
  };
}

function makeHabit(overrides: Partial<Habit> & { id: string; tier: Habit['tier'] }): Habit {
  return {
    userId: 'u1',
    groupId: 'g1',
    lifePriority: 'SPIRITUAL',
    title: 'Test Habit',
    targetDaysPerWeek: 7,
    completedDaysThisWeek: [false, false, false, false, false, false, false],
    scheduledDays: ['SATURDAY', 'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
    completedDates: [],
    currentStreakDays: 0,
    measurementMode: 'CHECKBOX',
    dailyTargetValue: 1,
    unit: '',
    dailyLoggedUnits: {},
    ...overrides,
  };
}

describe('GoalFlow Domain Engine parity tests', () => {
  it('computes exact inclusive rolling cascade dates from start date', () => {
    const dates = computeCascadeDates('2026-12-01');
    expect(dates.monthlyDueDateIso).toBe('2026-12-31');
    expect(dates.quarterlyDueDateIso).toBe('2027-02-28');
    expect(dates.sixMonthDueDateIso).toBe('2027-05-31');

    const mid = computeCascadeDates('2026-12-12');
    expect(mid.monthlyDueDateIso).toBe('2027-01-11');
    expect(mid.quarterlyDueDateIso).toBe('2027-03-11');
    expect(mid.sixMonthDueDateIso).toBe('2027-06-11');
  });

  it('always builds 7 rolling goal input days ending today with zero future dates', () => {
    const slots = buildGoalSevenDayInputSlots('2026-12-30');
    expect(slots).toHaveLength(7);
    expect(slots[0].dateIso).toBe('2026-12-24');
    expect(slots[6].dateIso).toBe('2026-12-30');
    expect(slots[6].isToday).toBe(true);
    expect(slots[5].isBufferDay).toBe(true);
    expect(slots[6].isBufferDay).toBe(true);

    expect(validateGoalLogDateWindow('2026-12-24', '2026-12-30').ok).toBe(true);
    expect(validateGoalLogDateWindow('2026-12-30', '2026-12-30').ok).toBe(true);
    expect(validateGoalLogDateWindow('2026-12-31', '2026-12-30').ok).toBe(false);
    expect(validateGoalLogDateWindow('2026-12-23', '2026-12-30').ok).toBe(false);
  });

  it('enforces decimal weekly goal cap with relax message', () => {
    const okRes = validateWeeklyGoalDayAllocation(5.0, 2.7, 2.3, 'hrs', false);
    expect(okRes.ok).toBe(true);
    if (okRes.ok) expect(okRes.reachedFullGoal).toBe(true);

    const overRes = validateWeeklyGoalDayAllocation(5.0, 4.0, 1.5, 'hrs', false);
    expect(overRes.ok).toBe(false);
    if (!overRes.ok) expect(overRes.message).toContain("You've done your goal! Have a relax");
  });

  it('validates custom trial period (1..30 days inclusive) including Bangla digits', () => {
    expect(computeTrialEndDateIso('2026-12-12', 1)).toBe('2026-12-12');
    expect(computeTrialEndDateIso('2026-12-12', 7)).toBe('2026-12-18');
    expect(validateTrialDurationDays('১৪', true).days).toBe(14);
    expect(validateTrialDurationDays('31', true).days).toBeNull();
    expect(validateTrialDurationDays('0', false).days).toBeNull();
  });

  it('scores overall progress as Goal 70% + Habit 30% without missing-pillar inflation', () => {
    const goals = [
      makeGoal({ id: 'g1', horizon: 'WEEKLY', priorityRank: 'PRIMARY_MUST_DO', targetValue: 10, currentValue: 10 }),
    ];
    const habits = [
      makeHabit({ id: 'h1', tier: 'FIRST_MUST_DO', completedDates: ['2026-12-12', '2026-12-13'] }),
    ];
    const summary = evaluateGoalFlowProgress(goals, habits, null, '2026-12-13', '2026-12-12', false);
    expect(summary.goalScore.weightedPercent).toBe(100);
    expect(summary.habitScore.weightedPercent).toBe(100);
    expect(summary.overallPercent).toBe(100);

    // Missing habits completely -> Goal 100% caps overall at 70%
    const goalsOnly = evaluateGoalFlowProgress(goals, [], null, '2026-12-13', null, false);
    expect(goalsOnly.overallPercent).toBe(70);

    // Secondary goal alone without Primary cannot reach 100%
    const p2Only = evaluateGoalFlowProgress(
      [makeGoal({ id: 'g2', horizon: 'WEEKLY', priorityRank: 'SECONDARY_IMPORTANT', targetValue: 10, currentValue: 10 })],
      [],
      null,
      '2026-12-13',
      null,
      false
    );
    expect(p2Only.goalScore.weightedPercent).toBe(30);
  });

  it('resets calendar-month profile report cleanly on the 1st of a new month', () => {
    const goals: SmartGoal[] = [
      makeGoal({
        id: 'w-dec',
        horizon: 'WEEKLY',
        startDateIso: '2026-12-08',
        dueDateIso: '2026-12-14',
        targetValue: 10,
      }),
    ];
    const logs: DailyProgressLog[] = [
      {
        id: 'l1',
        userId: 'u1',
        groupId: 'g1',
        scheduleSlotId: null,
        weeklyGoalId: 'w-dec',
        logDateIso: '2026-12-10',
        makeupForDateIso: null,
        completedUnits: 10,
        note: '',
      },
    ];
    const decReport = evaluateMonthlyMemberReport(goals, logs, [], '2026-12-20');
    expect(decReport.goalScore.weightedPercent).toBe(100);

    const janReport = evaluateMonthlyMemberReport(goals, logs, [], '2027-01-01');
    expect(janReport.goalScore.weightedPercent).toBe(0);
    expect(janReport.overallPercent).toBe(0);
  });

  it('rolls up weekly logs + end-of-month buffer logs into monthly parent goal', () => {
    const m = makeGoal({
      id: 'm1',
      horizon: 'MONTHLY',
      targetValue: 40,
      startDateIso: '2026-12-01',
      dueDateIso: '2026-12-31',
    });
    const w1 = makeGoal({
      id: 'w1',
      horizon: 'WEEKLY',
      parentGoalId: 'm1',
      targetValue: 10,
      startDateIso: '2026-12-01',
      dueDateIso: '2026-12-07',
    });
    const logs: DailyProgressLog[] = [
      { id: 'l1', userId: 'u1', groupId: 'g1', scheduleSlotId: null, weeklyGoalId: 'w1', logDateIso: '2026-12-02', makeupForDateIso: null, completedUnits: 8, note: '' },
      { id: 'l2', userId: 'u1', groupId: 'g1', scheduleSlotId: null, weeklyGoalId: 'm1', logDateIso: '2026-12-29', makeupForDateIso: null, completedUnits: 4, note: 'Buffer' },
    ];
    const rolled = computeRolledUpGoals([m, w1], logs, '2026-12-29');
    expect(rolled.find((g) => g.id === 'm1')?.currentValue).toBe(12);
    expect(rolled.find((g) => g.id === 'w1')?.currentValue).toBe(8);
  });

  it('enforces strict symmetric visibility for Managers too', () => {
    const group: AccountabilityGroup = {
      id: 'g1',
      name: 'Team',
      description: '',
      inviteCode: 'AOS-1234',
      managerUserId: 'mgr',
      currentCycleNumber: 1,
      cycleStartMonth: '2026-12',
      enabledFeatures: ['SELF_EDIT_DELETE_GOALS_HABITS'],
      subTeams: [],
      members: [],
    };
    const manager: GroupMember = {
      id: 'm1',
      groupId: 'g1',
      subTeamId: null,
      userId: 'mgr',
      fullName: 'Manager',
      avatarInitials: 'MG',
      role: 'MANAGER',
      status: 'ACTIVE',
      currentMonthCompletionPercent: 90,
      weeklyCompletionPercent: 90,
      goalCompletionPercent: 90,
      habitCompletionPercent: 90,
      featureOverrides: {},
    };
    expect(isFeatureUnlocked('PEER_PROGRESS_VISIBILITY', group, manager)).toBe(false);
    expect(isFeatureUnlocked('INCOME_VISIBILITY', group, manager)).toBe(false);
    expect(isFeatureUnlocked('SELF_EDIT_DELETE_GOALS_HABITS', group, manager)).toBe(true);
    expect(isFeatureUnlocked('ADVANCED_6M_HIERARCHY', group, manager)).toBe(true);
  });

  it('calculates monthly fund settlement (Month 1 = 10% Personal, >=80% = 5% Personal, <80% = 10% Sadaqah)', () => {
    expect(calculateMonthlyFundEntry('g1', 'm1', '2026-12', 1, 30000, 40)).toMatchObject({
      pledgeRatePercent: 10,
      destination: 'PERSONAL_FUND',
      amountBdt: 3000,
    });
    expect(calculateMonthlyFundEntry('g1', 'm1', '2027-01', 2, 30000, 85)).toMatchObject({
      pledgeRatePercent: 5,
      destination: 'PERSONAL_FUND',
      amountBdt: 1500,
    });
    expect(calculateMonthlyFundEntry('g1', 'm1', '2027-02', 3, 30000, 75)).toMatchObject({
      pledgeRatePercent: 10,
      destination: 'SADAQAH_FUND',
      amountBdt: 3000,
    });
  });

  it('excludes archived goals from quota counts', () => {
    const goals: SmartGoal[] = [
      makeGoal({ id: 'w1', horizon: 'WEEKLY', parentGoalId: 'm1', deletedAtIso: '2026-12-10T00:00:00Z' }),
      makeGoal({ id: 'w2', horizon: 'WEEKLY', parentGoalId: 'm2' }),
    ];
    const quota = evaluateGoalQuota(goals);
    expect(quota.primaryCascadeCount).toBe(1);
    expect(quota.totalActiveInitiatives).toBe(1);
  });
});
