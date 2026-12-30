import { addDaysIso, compareIso, isValidIsoDate, monthEndIso, monthStartIso, todayLocalIso } from './dates';
import { roundTo1, roundTo2 } from './decimal';
import { calendarBucketKey } from './timeline';
import {
  AccountabilityGroup,
  DailyProgressLog,
  DailyTimeLog,
  FundCycleSummary,
  FundDestination,
  GOAL_PRIORITY_META,
  GoalFlowProgressSummary,
  GoalWeightedScoreSummary,
  GroupMember,
  Habit,
  habitElapsedScheduledDatesInWeek,
  habitMonthlyProratedPercent,
  habitPaceScorePercent,
  HabitWeightedScoreSummary,
  isGoalArchived,
  MemberStatus,
  MonthlyFundEntry,
  routineDayFromIso,
  SmartGoal,
  TimeTrackingSummary,
  UnlockableFeature,
} from './types';

function averageGoalPercent(goals: SmartGoal[]): number {
  if (goals.length === 0) return 0;
  const sum = goals.reduce((acc, g) => {
    if (g.targetValue <= 0) return acc;
    return acc + Math.min(100, Math.max(0, (g.currentValue * 100) / g.targetValue));
  }, 0);
  return sum / goals.length;
}

export function evaluateGoalScore(goals: SmartGoal[]): GoalWeightedScoreSummary {
  const primary = goals.filter((g) => g.priorityRank === 'PRIMARY_MUST_DO');
  const secondary = goals.filter((g) => g.priorityRank === 'SECONDARY_IMPORTANT');
  const p1Avg = averageGoalPercent(primary);
  const p2Avg = averageGoalPercent(secondary);

  const activeWeightSum =
    primary.length === 0 && secondary.length === 0
      ? 0
      : primary.length === 0
      ? 100
      : GOAL_PRIORITY_META.PRIMARY_MUST_DO.weightPercent +
        (secondary.length > 0 ? GOAL_PRIORITY_META.SECONDARY_IMPORTANT.weightPercent : 0);

  const weighted =
    activeWeightSum === 0
      ? 0
      : roundTo1(
          ((primary.length > 0 ? p1Avg * 70 : 0) + (secondary.length > 0 ? p2Avg * 30 : 0)) / activeWeightSum
        );

  return {
    primaryPercent: roundTo1(p1Avg),
    secondaryPercent: roundTo1(p2Avg),
    primaryCount: primary.length,
    secondaryCount: secondary.length,
    weightedPercent: Math.min(100, Math.max(0, weighted)),
  };
}

function activeHabitsForEvaluation(
  habits: Habit[],
  todayIso: string | null,
  effectiveStartDateIso: string | null,
  useMonthlyProratedWindow: boolean
): Habit[] {
  if (!todayIso) return habits;
  if (useMonthlyProratedWindow) {
    const mFirst = monthStartIso(todayIso);
    const floor =
      effectiveStartDateIso &&
      compareIso(effectiveStartDateIso, mFirst) > 0 &&
      compareIso(effectiveStartDateIso, todayIso) <= 0
        ? effectiveStartDateIso
        : mFirst;
    return habits.filter((h) => {
      let c = floor;
      while (compareIso(c, todayIso) <= 0) {
        const rd = routineDayFromIso(c);
        if (h.scheduledDays.length === 0 || h.scheduledDays.includes(rd)) return true;
        c = addDaysIso(c, 1);
      }
      return false;
    });
  }
  return habits.filter((h) => habitElapsedScheduledDatesInWeek(h, todayIso, effectiveStartDateIso).length > 0);
}

function averageHabitPercent(
  habits: Habit[],
  todayIso: string | null,
  effectiveStartDateIso: string | null,
  useMonthlyProratedWindow: boolean
): number {
  if (habits.length === 0) return 0;
  const sum = habits.reduce((acc, h) => {
    if (!todayIso) {
      return acc + habitPaceScorePercent(h, todayLocalIso(), effectiveStartDateIso);
    }
    if (useMonthlyProratedWindow) {
      return acc + habitMonthlyProratedPercent(h, todayIso, effectiveStartDateIso);
    }
    return acc + habitPaceScorePercent(h, todayIso, effectiveStartDateIso);
  }, 0);
  return sum / habits.length;
}

export function evaluateHabitScore(
  habits: Habit[],
  todayIso: string | null = todayLocalIso(),
  effectiveStartDateIso: string | null = null,
  useMonthlyProratedWindow = false
): HabitWeightedScoreSummary {
  const firstTier = habits.filter((h) => h.tier === 'FIRST_MUST_DO');
  const secondTier = habits.filter((h) => h.tier === 'SECOND_IMPORTANT');
  const thirdTier = habits.filter((h) => h.tier === 'THIRD_GOOD_TO_DO');

  const activeFirst = activeHabitsForEvaluation(firstTier, todayIso, effectiveStartDateIso, useMonthlyProratedWindow);
  const activeSecond = activeHabitsForEvaluation(secondTier, todayIso, effectiveStartDateIso, useMonthlyProratedWindow);
  const activeThird = activeHabitsForEvaluation(thirdTier, todayIso, effectiveStartDateIso, useMonthlyProratedWindow);

  const t1Avg = averageHabitPercent(activeFirst, todayIso, effectiveStartDateIso, useMonthlyProratedWindow);
  const t2Avg = averageHabitPercent(activeSecond, todayIso, effectiveStartDateIso, useMonthlyProratedWindow);
  const t3Avg = averageHabitPercent(activeThird, todayIso, effectiveStartDateIso, useMonthlyProratedWindow);

  const activeWeightSum =
    activeFirst.length === 0 && activeSecond.length === 0 && activeThird.length === 0
      ? 0
      : firstTier.length === 0
      ? 100
      : (activeFirst.length > 0 ? 50 : 0) +
        (activeSecond.length > 0 ? 40 : 0) +
        (activeThird.length > 0 ? 10 : 0);

  const weighted =
    activeWeightSum === 0
      ? 0
      : roundTo1(
          ((activeFirst.length > 0 ? t1Avg * 50 : 0) +
            (activeSecond.length > 0 ? t2Avg * 40 : 0) +
            (activeThird.length > 0 ? t3Avg * 10 : 0)) /
            activeWeightSum
        );

  return {
    firstTierPercent: roundTo1(t1Avg),
    secondTierPercent: roundTo1(t2Avg),
    thirdTierPercent: roundTo1(t3Avg),
    firstCount: firstTier.length,
    secondCount: secondTier.length,
    thirdCount: thirdTier.length,
    weightedPercent: Math.min(100, Math.max(0, weighted)),
  };
}

export function evaluateTimeSummary(todayTimeLog: DailyTimeLog | null): TimeTrackingSummary {
  if (!todayTimeLog || todayTimeLog.plannedMinutes <= 0) {
    return {
      dateIso: todayTimeLog?.dateIso ?? '',
      plannedMinutes: Math.max(0, todayTimeLog?.plannedMinutes ?? 0),
      actualMinutes: Math.max(0, todayTimeLog?.actualMinutes ?? 0),
      completionPercent: 0,
      note: todayTimeLog?.note ?? '',
    };
  }
  const pct = roundTo1((Math.max(0, todayTimeLog.actualMinutes) * 100) / todayTimeLog.plannedMinutes);
  return {
    dateIso: todayTimeLog.dateIso,
    plannedMinutes: todayTimeLog.plannedMinutes,
    actualMinutes: Math.max(0, todayTimeLog.actualMinutes),
    completionPercent: Math.min(999, Math.max(0, pct)),
    note: todayTimeLog.note,
  };
}

export function evaluateGoalFlowProgress(
  weeklyOrActiveGoals: SmartGoal[],
  habits: Habit[],
  todayTimeLog: DailyTimeLog | null,
  todayIso: string | null = todayLocalIso(),
  effectiveStartDateIso: string | null = null,
  useMonthlyProratedWindow = false
): GoalFlowProgressSummary {
  const goalScore = evaluateGoalScore(weeklyOrActiveGoals);
  const habitScore = evaluateHabitScore(habits, todayIso, effectiveStartDateIso, useMonthlyProratedWindow);
  const timeSummary = evaluateTimeSummary(todayTimeLog);

  const hasGoals = weeklyOrActiveGoals.length > 0;
  const hasAnyHabits = habits.length > 0;
  const hasActiveHabits =
    activeHabitsForEvaluation(habits, todayIso, effectiveStartDateIso, useMonthlyProratedWindow).length > 0;

  let overall = 0;
  if (hasGoals && hasActiveHabits) {
    overall = roundTo1(goalScore.weightedPercent * 0.7 + habitScore.weightedPercent * 0.3);
  } else if (hasGoals && hasAnyHabits) {
    overall = goalScore.weightedPercent;
  } else if (hasGoals) {
    overall = roundTo1(goalScore.weightedPercent * 0.7);
  } else if (hasActiveHabits) {
    overall = roundTo1(habitScore.weightedPercent * 0.3);
  }

  return {
    goalScore,
    habitScore,
    overallPercent: Math.min(100, Math.max(0, overall)),
    timeSummary,
  };
}

/**
 * Strict Calendar-Month Member Report (100% scale: Goal 70% + Habit 30%).
 * Every initiative overlapping [1st .. endOfMonth] is scored strictly using logs inside that month.
 * Resets fresh on the 1st of every new calendar month.
 */
export function evaluateMonthlyMemberReport(
  allGoals: SmartGoal[],
  progressLogs: DailyProgressLog[],
  habits: Habit[],
  todayIso: string = todayLocalIso(),
  effectiveStartDateIso: string | null = null
): GoalFlowProgressSummary {
  const mFirst = monthStartIso(todayIso);
  const mLast = monthEndIso(todayIso);

  const activeGoals = allGoals.filter((g) => !isGoalArchived(g));
  const parentIdsWithChildren = new Set(activeGoals.map((g) => g.parentGoalId).filter(Boolean) as string[]);

  const logsInMonthByGoalId = new Map<string, DailyProgressLog[]>();
  for (const log of progressLogs) {
    const raw = log.makeupForDateIso || log.logDateIso;
    if (!isValidIsoDate(raw)) continue;
    if (compareIso(raw, mFirst) >= 0 && compareIso(raw, mLast) <= 0) {
      const arr = logsInMonthByGoalId.get(log.weeklyGoalId) ?? [];
      arr.push(log);
      logsInMonthByGoalId.set(log.weeklyGoalId, arr);
    }
  }

  function overlapsMonth(g: SmartGoal): boolean {
    const hasStart = isValidIsoDate(g.startDateIso);
    const hasDue = isValidIsoDate(g.dueDateIso);
    if (!hasStart && !hasDue) return true;
    if (hasStart && compareIso(g.startDateIso, mLast) > 0) return false;
    if (hasDue && compareIso(g.dueDateIso, mFirst) < 0) return false;
    return true;
  }

  function collectDescendantWeeklies(rootId: string): SmartGoal[] {
    const res: SmartGoal[] = [];
    const visited = new Set<string>();
    function walk(id: string) {
      for (const child of activeGoals) {
        if (child.parentGoalId === id && !visited.has(child.id)) {
          visited.add(child.id);
          if (child.horizon === 'WEEKLY') res.push(child);
          walk(child.id);
        }
      }
    }
    walk(rootId);
    return res;
  }

  function sumCappedLogs(goal: SmartGoal, logs: DailyProgressLog[]): number {
    if (logs.length === 0) return 0;
    const byBucket = new Map<string, number>();
    for (const l of logs) {
      const d = l.makeupForDateIso || l.logDateIso;
      const key = calendarBucketKey(isValidIsoDate(d) ? d : mFirst);
      byBucket.set(key, (byBucket.get(key) ?? 0) + l.completedUnits);
    }
    let total = 0;
    for (const s of byBucket.values()) {
      total += Math.min(goal.targetValue, Math.max(0, roundTo2(s)));
    }
    return total;
  }

  const scopedGoals: SmartGoal[] = [];

  const activeMonthlies = activeGoals.filter((g) => g.horizon === 'MONTHLY' && overlapsMonth(g));
  const activeMonthlyIds = new Set(activeMonthlies.map((m) => m.id));

  for (const mGoal of activeMonthlies) {
    const descWeeklies = collectDescendantWeeklies(mGoal.id);
    const weekliesSum = descWeeklies.reduce(
      (acc, wg) => acc + sumCappedLogs(wg, logsInMonthByGoalId.get(wg.id) ?? []),
      0
    );
    const directSum = (logsInMonthByGoalId.get(mGoal.id) ?? []).reduce((a, l) => a + l.completedUnits, 0);
    const monthUnits = Math.min(mGoal.targetValue, Math.max(0, roundTo2(weekliesSum + directSum)));
    scopedGoals.push({ ...mGoal, currentValue: monthUnits });
  }

  for (const wGoal of activeGoals) {
    if (
      wGoal.horizon === 'WEEKLY' &&
      (wGoal.parentGoalId === null || !activeMonthlyIds.has(wGoal.parentGoalId)) &&
      overlapsMonth(wGoal)
    ) {
      const wUnits = Math.min(
        wGoal.targetValue,
        Math.max(0, sumCappedLogs(wGoal, logsInMonthByGoalId.get(wGoal.id) ?? []))
      );
      scopedGoals.push({ ...wGoal, currentValue: wUnits });
    }
  }

  for (const qGoal of activeGoals) {
    if (qGoal.horizon === 'QUARTERLY' && !parentIdsWithChildren.has(qGoal.id) && overlapsMonth(qGoal)) {
      const monthlyShare = roundTo2(Math.max(0.01, qGoal.targetValue / 3));
      const qSum = (logsInMonthByGoalId.get(qGoal.id) ?? []).reduce((a, l) => a + l.completedUnits, 0);
      scopedGoals.push({
        ...qGoal,
        targetValue: monthlyShare,
        currentValue: Math.min(monthlyShare, Math.max(0, roundTo2(qSum))),
      });
    }
  }

  return evaluateGoalFlowProgress(scopedGoals, habits, null, todayIso, effectiveStartDateIso, true);
}

export function calculateMonthlyFundEntry(
  groupId: string,
  memberId: string,
  monthKey: string,
  monthNumberInCycle: number,
  monthlyIncomeBdt: number,
  completionPercentage: number
): MonthlyFundEntry {
  const clamped = Math.min(100, Math.max(0, Math.round(completionPercentage)));
  const safeIncome = Math.max(0, monthlyIncomeBdt);
  const isOpening = monthNumberInCycle === 1;
  const rate = isOpening ? 10 : clamped >= 80 ? 5 : 10;
  const dest: FundDestination = isOpening || clamped >= 80 ? 'PERSONAL_FUND' : 'SADAQAH_FUND';
  return {
    id: `entry_${memberId}_${monthKey}`,
    groupId,
    memberId,
    monthKey,
    monthNumberInCycle,
    isOpeningDeposit: isOpening,
    completionPercentage: clamped,
    pledgeRatePercent: rate,
    amountBdt: Math.floor((safeIncome * rate) / 100),
    destination: dest,
    paymentStatus: 'PAID',
  };
}

export function summarizeSixMonthFundCycle(
  entries: MonthlyFundEntry[],
  memberStatus: MemberStatus
): FundCycleSummary {
  const personalSum = entries
    .filter((e) => e.destination === 'PERSONAL_FUND')
    .reduce((a, e) => a + e.amountBdt, 0);
  const sadaqahSum = entries
    .filter((e) => e.destination === 'SADAQAH_FUND')
    .reduce((a, e) => a + e.amountBdt, 0);

  if (memberStatus === 'DROPPED_OUT_FORFEITED') {
    return {
      personalVaultBalanceBdt: 0,
      forfeitedToSadaqahBdt: sadaqahSum + personalSum,
      refundableSelfRewardBdt: 0,
      isEligibleForFullRefund: false,
      entries,
    };
  }
  return {
    personalVaultBalanceBdt: personalSum,
    forfeitedToSadaqahBdt: sadaqahSum,
    refundableSelfRewardBdt: personalSum,
    isEligibleForFullRefund: entries.length >= 6 && memberStatus === 'ACTIVE',
    entries,
  };
}

/**
 * Strict Symmetric Feature Access matching PostgreSQL Migration 016:
 * - SELF_EDIT_DELETE_GOALS_HABITS, PEER_PROGRESS_VISIBILITY, and INCOME_VISIBILITY
 *   apply identically to EVERYONE in a group (including Managers & Super Admin).
 */
export function isFeatureUnlocked(
  feature: UnlockableFeature,
  group: AccountabilityGroup | null,
  member: GroupMember | null
): boolean {
  if (!group) return true; // Solo mode
  if (!member) return group.enabledFeatures.includes(feature);
  const strictGroupWide =
    feature === 'SELF_EDIT_DELETE_GOALS_HABITS' ||
    feature === 'PEER_PROGRESS_VISIBILITY' ||
    feature === 'INCOME_VISIBILITY';

  if (strictGroupWide) {
    const override = member.featureOverrides[feature];
    return override !== undefined ? override : group.enabledFeatures.includes(feature);
  }
  if (member.role === 'MANAGER' || group.managerUserId === member.userId) {
    return true;
  }
  const override = member.featureOverrides[feature];
  return override !== undefined ? override : group.enabledFeatures.includes(feature);
}
