import { compareIso, daysBetweenIso, isValidIsoDate, todayLocalIso } from './dates';
import { formatGoalNumber, fromScaled100, roundTo2, toScaled100 } from './decimal';
import {
  activeHorizonWindow,
  ActiveWeekTimeline,
  calendarBucketKey,
  computeActiveWeekTimeline,
  isDateWithinGoalPeriod,
  isFutureGoal,
  suggestNextWeekTarget,
} from './timeline';
import { DailyProgressLog, GoalHorizon, GoalPriorityRank, SmartGoal } from './types';

function effectiveLogDate(log: DailyProgressLog): string | null {
  const raw = log.makeupForDateIso || log.logDateIso;
  return isValidIsoDate(raw) ? raw : null;
}

function sumLogsCappedPerWeekBucket(weeklyGoal: SmartGoal, logs: DailyProgressLog[]): number {
  if (logs.length === 0) return 0;
  if (!weeklyGoal.startDateIso || !isValidIsoDate(weeklyGoal.startDateIso)) {
    return Math.min(weeklyGoal.targetValue, Math.max(0, roundTo2(logs.reduce((a, l) => a + l.completedUnits, 0))));
  }
  const byBucket = new Map<string, number>();
  for (const log of logs) {
    const d = effectiveLogDate(log) ?? weeklyGoal.startDateIso;
    const key = calendarBucketKey(d);
    byBucket.set(key, (byBucket.get(key) ?? 0) + log.completedUnits);
  }
  let total = 0;
  for (const sum of byBucket.values()) {
    total += Math.min(weeklyGoal.targetValue, Math.max(0, roundTo2(sum)));
  }
  return roundTo2(total);
}

export function computeRolledUpGoals(
  goals: SmartGoal[],
  progressLogs: DailyProgressLog[],
  todayIso: string = todayLocalIso()
): SmartGoal[] {
  if (goals.length === 0) return [];

  const logsByGoalId = new Map<string, DailyProgressLog[]>();
  for (const log of progressLogs) {
    const arr = logsByGoalId.get(log.weeklyGoalId) ?? [];
    arr.push(log);
    logsByGoalId.set(log.weeklyGoalId, arr);
  }

  const childrenByParentId = new Map<string, SmartGoal[]>();
  for (const g of goals) {
    if (g.parentGoalId) {
      const arr = childrenByParentId.get(g.parentGoalId) ?? [];
      arr.push(g);
      childrenByParentId.set(g.parentGoalId, arr);
    }
  }

  const updatedById = new Map<string, SmartGoal>();

  for (const g of goals) {
    if (g.horizon === 'WEEKLY') {
      const logsForGoal = logsByGoalId.get(g.id) ?? [];
      let loggedSum = 0;
      if (g.startDateIso && isValidIsoDate(g.startDateIso)) {
        const siblingWeeklies = g.parentGoalId
          ? (childrenByParentId.get(g.parentGoalId) ?? []).filter((c) => c.horizon === 'WEEKLY')
          : [];
        const hasOwnWeekBounds =
          isValidIsoDate(g.startDateIso) &&
          isValidIsoDate(g.dueDateIso) &&
          daysBetweenIso(g.startDateIso, g.dueDateIso) >= 0 &&
          daysBetweenIso(g.startDateIso, g.dueDateIso) <= 7;

        const activeWeek = computeActiveWeekTimeline(g.startDateIso, todayIso, g.periodLabel);
        const hasLogsInActiveWeek = logsForGoal.some((l) => {
          const d = effectiveLogDate(l);
          return d !== null && compareIso(d, activeWeek.weekStartIso) >= 0 && compareIso(d, activeWeek.weekEndIso) <= 0;
        });

        const ws =
          hasOwnWeekBounds && (siblingWeeklies.length > 1 || !hasLogsInActiveWeek)
            ? g.startDateIso
            : activeWeek.weekStartIso;
        const we =
          hasOwnWeekBounds && (siblingWeeklies.length > 1 || !hasLogsInActiveWeek)
            ? g.dueDateIso
            : activeWeek.weekEndIso;

        loggedSum = logsForGoal
          .filter((l) => {
            const d = effectiveLogDate(l);
            return d === null || (compareIso(d, ws) >= 0 && compareIso(d, we) <= 0);
          })
          .reduce((a, l) => a + l.completedUnits, 0);
      } else {
        loggedSum = logsForGoal.reduce((a, l) => a + l.completedUnits, 0);
      }
      updatedById.set(g.id, {
        ...g,
        currentValue: Math.min(g.targetValue, Math.max(0, roundTo2(loggedSum))),
      });
    } else {
      updatedById.set(g.id, { ...g, currentValue: 0 });
    }
  }

  function collectDescendantWeeklies(goalId: string): SmartGoal[] {
    const out: SmartGoal[] = [];
    for (const c of childrenByParentId.get(goalId) ?? []) {
      if (c.horizon === 'WEEKLY') out.push(c);
      else out.push(...collectDescendantWeeklies(c.id));
    }
    return out;
  }

  function collectDescendantMonthlies(goalId: string): SmartGoal[] {
    const out: SmartGoal[] = [];
    for (const c of childrenByParentId.get(goalId) ?? []) {
      if (c.horizon === 'MONTHLY') out.push(c);
      else out.push(...collectDescendantMonthlies(c.id));
    }
    return out;
  }

  const parentHorizonsBottomUp: GoalHorizon[] = ['MONTHLY', 'QUARTERLY', 'SIX_MONTH', 'ONE_YEAR'];

  for (const horizon of parentHorizonsBottomUp) {
    for (const parent of goals.filter((g) => g.horizon === horizon)) {
      const children = Array.from(updatedById.values()).filter((c) => c.parentGoalId === parent.id);
      const sameAdditiveUnit =
        children.length > 0 &&
        parent.unit !== '%' &&
        children.every((c) => c.unit.toLowerCase() === parent.unit.toLowerCase());
      const childrenTargetScaled = toScaled100(children.reduce((a, c) => a + c.targetValue, 0));
      const parentTargetScaled = toScaled100(parent.targetValue);

      let rolledValue = 0;
      if (children.length === 0) {
        if (horizon === 'MONTHLY' || horizon === 'QUARTERLY') {
          const monthsCycle = horizon === 'QUARTERLY' ? 3 : 1;
          const window = activeHorizonWindow(parent.startDateIso, monthsCycle, todayIso);
          const directSum = (logsByGoalId.get(parent.id) ?? [])
            .filter((l) => {
              if (!window) return true;
              const d = effectiveLogDate(l);
              return d === null || (compareIso(d, window[0]) >= 0 && compareIso(d, window[1]) <= 0);
            })
            .reduce((a, l) => a + l.completedUnits, 0);
          rolledValue = Math.min(parent.targetValue, Math.max(0, roundTo2(directSum)));
        }
      } else if (sameAdditiveUnit || childrenTargetScaled === parentTargetScaled) {
        const descendantWeeklies = collectDescendantWeeklies(parent.id);
        if (descendantWeeklies.length > 0) {
          const monthsInHorizon =
            horizon === 'MONTHLY' ? 1 : horizon === 'QUARTERLY' ? 3 : horizon === 'SIX_MONTH' ? 6 : 12;
          const window = activeHorizonWindow(parent.startDateIso, monthsInHorizon, todayIso);
          const weeklySum = descendantWeeklies.reduce((acc, wg) => {
            const filtered = (logsByGoalId.get(wg.id) ?? []).filter((l) => {
              if (!window) return true;
              const d = effectiveLogDate(l);
              return d === null || (compareIso(d, window[0]) >= 0 && compareIso(d, window[1]) <= 0);
            });
            return acc + sumLogsCappedPerWeekBucket(wg, filtered);
          }, 0);
          const monthlyIdsForBuffer =
            horizon === 'MONTHLY' ? [parent.id] : collectDescendantMonthlies(parent.id).map((m) => m.id);
          const bufferSum = monthlyIdsForBuffer.reduce((acc, mId) => {
            const mLogs = (logsByGoalId.get(mId) ?? []).filter((l) => {
              if (!window) return true;
              const d = effectiveLogDate(l);
              return d === null || (compareIso(d, window[0]) >= 0 && compareIso(d, window[1]) <= 0);
            });
            return acc + mLogs.reduce((a, l) => a + l.completedUnits, 0);
          }, 0);
          rolledValue = Math.min(parent.targetValue, Math.max(0, roundTo2(weeklySum + bufferSum)));
        } else {
          rolledValue = Math.min(
            parent.targetValue,
            Math.max(0, roundTo2(children.reduce((a, c) => a + c.currentValue, 0)))
          );
        }
      } else if (parent.unit === '%' && isValidIsoDate(parent.startDateIso)) {
        const descendantWeeklies = collectDescendantWeeklies(parent.id);
        if (descendantWeeklies.length > 0) {
          const monthsInHorizon =
            horizon === 'MONTHLY' ? 1 : horizon === 'QUARTERLY' ? 3 : horizon === 'SIX_MONTH' ? 6 : 12;
          const weeksInHorizon = Math.max(1, monthsInHorizon * 4);
          const window = activeHorizonWindow(parent.startDateIso, monthsInHorizon, todayIso);
          const weeklyCumulative = descendantWeeklies.reduce((acc, wg) => {
            const filtered = (logsByGoalId.get(wg.id) ?? []).filter((l) => {
              if (!window) return true;
              const d = effectiveLogDate(l);
              return d === null || (compareIso(d, window[0]) >= 0 && compareIso(d, window[1]) <= 0);
            });
            return acc + sumLogsCappedPerWeekBucket(wg, filtered);
          }, 0);
          const monthlyIdsForBuffer =
            horizon === 'MONTHLY' ? [parent.id] : collectDescendantMonthlies(parent.id).map((m) => m.id);
          const bufferCumulative = monthlyIdsForBuffer.reduce((acc, mId) => {
            const mLogs = (logsByGoalId.get(mId) ?? []).filter((l) => {
              if (!window) return true;
              const d = effectiveLogDate(l);
              return d === null || (compareIso(d, window[0]) >= 0 && compareIso(d, window[1]) <= 0);
            });
            return acc + mLogs.reduce((a, l) => a + l.completedUnits, 0);
          }, 0);
          const cumulative = weeklyCumulative + bufferCumulative;
          const maxWeeklyTarget = Math.max(...descendantWeeklies.map((w) => w.targetValue));
          const scaled = parent.targetValue > maxWeeklyTarget ? cumulative : cumulative / weeksInHorizon;
          rolledValue = Math.min(parent.targetValue, Math.max(0, roundTo2(scaled)));
        } else {
          const avgPct =
            children.reduce((acc, c) => acc + (c.targetValue <= 0 ? 0 : Math.min(100, (c.currentValue * 100) / c.targetValue)), 0) /
            children.length;
          rolledValue = Math.min(parent.targetValue, Math.max(0, roundTo2((avgPct * parent.targetValue) / 100)));
        }
      } else {
        const avgPct =
          children.reduce((acc, c) => acc + (c.targetValue <= 0 ? 0 : Math.min(100, (c.currentValue * 100) / c.targetValue)), 0) /
          children.length;
        rolledValue = Math.min(parent.targetValue, Math.max(0, roundTo2((avgPct * parent.targetValue) / 100)));
      }
      updatedById.set(parent.id, { ...parent, currentValue: rolledValue });
    }
  }

  return goals.map((orig) => updatedById.get(orig.id) ?? orig);
}

export function validateWeeklyGoalDayAllocation(
  weeklyTarget: number,
  otherDaysTotalInWeek: number,
  newDayUnits: number,
  unitLabel: string,
  isBangla = true
): { ok: true; reachedFullGoal: boolean } | { ok: false; message: string } {
  const targetScaled = toScaled100(weeklyTarget);
  const otherScaled = Math.max(0, toScaled100(otherDaysTotalInWeek));
  const newScaled = toScaled100(newDayUnits);

  if (targetScaled <= 0) {
    return { ok: false, message: isBangla ? 'সাপ্তাহিক লক্ষ্য সঠিক নয়' : 'Invalid weekly target' };
  }
  if (newScaled < 0) {
    return { ok: false, message: isBangla ? 'সংখ্যা ০ বা তার বেশি হতে হবে' : 'Value must be 0 or greater' };
  }
  const remainingScaled = Math.max(0, targetScaled - otherScaled);
  const fmtTarget = formatGoalNumber(weeklyTarget);

  if (newScaled > 0 && remainingScaled === 0) {
    return {
      ok: false,
      message: isBangla
        ? `🎉 You've done your goal! Have a relax ☕ — এই সপ্তাহের লক্ষ্য (${fmtTarget} ${unitLabel}) ইতিমধ্যে পূর্ণ হয়ে গেছে!`
        : `🎉 You've done your goal! Have a relax ☕ — weekly target (${fmtTarget} ${unitLabel}) is already complete!`,
    };
  }
  if (newScaled > remainingScaled) {
    const fmtRem = formatGoalNumber(fromScaled100(remainingScaled));
    return {
      ok: false,
      message: isBangla
        ? `🎯 You've done your goal! Have a relax ☕ — সাপ্তাহিক লক্ষ্য ${fmtTarget}-এর বেশি ইনপুট দেওয়া যাবে না (সর্বোচ্চ বাকি: ${fmtRem} ${unitLabel})।`
        : `🎯 You've done your goal! Have a relax ☕ — cannot exceed ${fmtTarget} ${unitLabel} (remaining: ${fmtRem} ${unitLabel}).`,
    };
  }
  return { ok: true, reachedFullGoal: newScaled > 0 && otherScaled + newScaled === targetScaled };
}

export interface NextWeekGoalPrompt {
  monthlyGoal: SmartGoal;
  previousWeeklyGoal: SmartGoal | null;
  timeline: ActiveWeekTimeline;
  monthlyCompletedSoFar: number;
  remainingMonthlyTarget: number;
  remainingWeeksInMonth: number;
  suggestedWeeklyTarget: number;
}

export interface BufferCatchUpItem {
  monthlyGoal: SmartGoal;
  timeline: ActiveWeekTimeline;
  monthlyCompletedSoFar: number;
  remainingMonthlyTarget: number;
  isMonthlyGoalComplete: boolean;
}

export interface ActiveWeeklyPlanResolution {
  isBufferPeriod: boolean;
  currentCalendarTimeline: ActiveWeekTimeline;
  activeWeeklyGoals: SmartGoal[];
  pendingNextWeekPrompts: NextWeekGoalPrompt[];
  activeBufferItems: BufferCatchUpItem[];
  standaloneMonthlyGoals: SmartGoal[];
  scoringGoalsForGoalFlow: SmartGoal[];
  upcomingWeeklyGoals: SmartGoal[];
}

export function resolveActiveWeeklyPlan(
  goals: SmartGoal[],
  todayIso: string = todayLocalIso()
): ActiveWeeklyPlanResolution {
  const currentTimeline = computeActiveWeekTimeline(todayIso, todayIso);
  const monthlyGoals = goals.filter((g) => g.horizon === 'MONTHLY');
  const monthlyById = new Map(monthlyGoals.map((m) => [m.id, m]));
  const weeklyGoals = goals.filter((g) => g.horizon === 'WEEKLY');

  const weekliesByMonthlyId = new Map<string, SmartGoal[]>();
  for (const w of weeklyGoals) {
    if (w.parentGoalId && monthlyById.has(w.parentGoalId)) {
      const arr = weekliesByMonthlyId.get(w.parentGoalId) ?? [];
      arr.push(w);
      weekliesByMonthlyId.set(w.parentGoalId, arr);
    }
  }

  const parentIdsWithChildren = new Set(goals.map((g) => g.parentGoalId).filter(Boolean) as string[]);
  const standaloneQuarterlies = goals.filter(
    (q) =>
      q.horizon === 'QUARTERLY' &&
      !parentIdsWithChildren.has(q.id) &&
      (!q.startDateIso || !q.dueDateIso || isDateWithinGoalPeriod(q.startDateIso, q.dueDateIso, todayIso))
  );

  const cascadeMonthlies = monthlyGoals.filter((m) => m.parentGoalId !== null || weekliesByMonthlyId.has(m.id));
  const startedStandaloneMonthlies = [
    ...monthlyGoals.filter(
      (m) => m.parentGoalId === null && !weekliesByMonthlyId.has(m.id) && !isFutureGoal(m.startDateIso, todayIso)
    ),
    ...standaloneQuarterlies,
  ];
  const orphanOrStandaloneWeeklies = weeklyGoals.filter(
    (w) => w.parentGoalId === null || !monthlyById.has(w.parentGoalId)
  );

  const upcomingWeeklyGoals: SmartGoal[] = [];

  if (currentTimeline.isBufferPeriod) {
    const startedCascadeMonthlies = cascadeMonthlies.filter((m) => !isFutureGoal(m.startDateIso, todayIso));
    for (const m of cascadeMonthlies) {
      for (const w of weekliesByMonthlyId.get(m.id) ?? []) {
        if (isFutureGoal(w.startDateIso, todayIso)) upcomingWeeklyGoals.push(w);
      }
    }
    const bufferItems: BufferCatchUpItem[] = [...startedCascadeMonthlies, ...startedStandaloneMonthlies].map((m) => {
      const mTimeline = computeActiveWeekTimeline(m.startDateIso || todayIso, todayIso);
      const remaining = roundTo2(Math.max(0, m.targetValue - m.currentValue));
      const done = m.targetValue > 0 && toScaled100(m.currentValue) >= toScaled100(m.targetValue);
      return {
        monthlyGoal: m,
        timeline: mTimeline,
        monthlyCompletedSoFar: m.currentValue,
        remainingMonthlyTarget: remaining,
        isMonthlyGoalComplete: done,
      };
    });
    const activeStandaloneWeeklies = orphanOrStandaloneWeeklies.filter((w) => {
      if (isFutureGoal(w.startDateIso, todayIso)) {
        upcomingWeeklyGoals.push(w);
        return false;
      }
      return !w.startDateIso || !w.dueDateIso || isDateWithinGoalPeriod(w.startDateIso, w.dueDateIso, todayIso);
    });
    return {
      isBufferPeriod: true,
      currentCalendarTimeline: currentTimeline,
      activeWeeklyGoals: activeStandaloneWeeklies,
      pendingNextWeekPrompts: [],
      activeBufferItems: bufferItems,
      standaloneMonthlyGoals: startedStandaloneMonthlies,
      scoringGoalsForGoalFlow: [...bufferItems.map((b) => b.monthlyGoal), ...activeStandaloneWeeklies],
      upcomingWeeklyGoals: upcomingWeeklyGoals.sort((a, b) => compareIso(a.startDateIso, b.startDateIso)),
    };
  }

  const activeWeeklies: SmartGoal[] = [];
  const prompts: NextWeekGoalPrompt[] = [];

  for (const m of cascadeMonthlies) {
    const children = weekliesByMonthlyId.get(m.id) ?? [];
    const futureChildren = children.filter((c) => isFutureGoal(c.startDateIso, todayIso));
    upcomingWeeklyGoals.push(...futureChildren);
    if (isFutureGoal(m.startDateIso, todayIso)) continue;

    const coveringToday = children.filter(
      (w) => !w.startDateIso || !w.dueDateIso || isDateWithinGoalPeriod(w.startDateIso, w.dueDateIso, todayIso)
    );
    if (coveringToday.length > 0) {
      activeWeeklies.push(...coveringToday);
    } else if (futureChildren.length === 0) {
      const mTimeline = computeActiveWeekTimeline(m.startDateIso || todayIso, todayIso);
      const remaining = roundTo2(Math.max(0, m.targetValue - m.currentValue));
      const remainingWeeks = Math.min(4, Math.max(1, 5 - Math.min(4, Math.max(1, mTimeline.weekInMonth))));
      const suggested = suggestNextWeekTarget(m.targetValue, m.currentValue, mTimeline.weekInMonth);
      const prev = [...children].sort((a, b) => compareIso(b.dueDateIso || b.startDateIso, a.dueDateIso || a.startDateIso))[0] ?? null;
      prompts.push({
        monthlyGoal: m,
        previousWeeklyGoal: prev,
        timeline: mTimeline,
        monthlyCompletedSoFar: m.currentValue,
        remainingMonthlyTarget: remaining,
        remainingWeeksInMonth: remainingWeeks,
        suggestedWeeklyTarget: suggested,
      });
    }
  }

  for (const w of orphanOrStandaloneWeeklies) {
    if (isFutureGoal(w.startDateIso, todayIso)) {
      upcomingWeeklyGoals.push(w);
    } else if (!w.startDateIso || !w.dueDateIso || isDateWithinGoalPeriod(w.startDateIso, w.dueDateIso, todayIso)) {
      activeWeeklies.push(w);
    }
  }

  return {
    isBufferPeriod: false,
    currentCalendarTimeline: currentTimeline,
    activeWeeklyGoals: activeWeeklies,
    pendingNextWeekPrompts: prompts,
    activeBufferItems: [],
    standaloneMonthlyGoals: startedStandaloneMonthlies,
    scoringGoalsForGoalFlow: [...activeWeeklies, ...startedStandaloneMonthlies],
    upcomingWeeklyGoals: upcomingWeeklyGoals.sort((a, b) => compareIso(a.startDateIso, b.startDateIso)),
  };
}

export function propagateCascadeGoalEdit(
  allGoals: SmartGoal[],
  editedGoalId: string,
  newTitle: string,
  newTargetValue: number,
  newUnit: string,
  newPriorityRank: GoalPriorityRank
): SmartGoal[] {
  const byId = new Map(allGoals.map((g) => [g.id, g]));
  const target = byId.get(editedGoalId);
  if (!target) return [];

  let rootId = target.id;
  const seenUp = new Set<string>();
  while (!seenUp.has(rootId)) {
    seenUp.add(rootId);
    const pid = byId.get(rootId)?.parentGoalId;
    if (!pid || !byId.has(pid)) break;
    rootId = pid;
  }

  const cascadeIds: string[] = [];
  const seenDown = new Set<string>();
  function collectDown(id: string) {
    if (seenDown.has(id)) return;
    seenDown.add(id);
    cascadeIds.push(id);
    for (const g of allGoals) {
      if (g.parentGoalId === id) collectDown(g.id);
    }
  }
  collectDown(rootId);

  const parentGoal = target.parentGoalId ? byId.get(target.parentGoalId) : undefined;
  const hasCustomWeeklySubtitle =
    target.horizon === 'WEEKLY' &&
    parentGoal !== undefined &&
    target.title.toLowerCase() !== parentGoal.title.toLowerCase();
  const propagateTitleToChain = !hasCustomWeeklySubtitle;

  const updatedTitleById = new Map<string, string>();
  for (const id of cascadeIds) {
    const g = byId.get(id)!;
    updatedTitleById.set(id, id === editedGoalId || propagateTitleToChain ? newTitle : g.title);
  }

  return cascadeIds.map((id) => {
    const g = byId.get(id)!;
    const resolvedTarget = id === editedGoalId ? newTargetValue : g.targetValue;
    const resolvedTitle = updatedTitleById.get(id)!;
    const resolvedParentTitle = g.parentGoalId
      ? updatedTitleById.get(g.parentGoalId) ?? g.parentGoalTitle
      : g.parentGoalTitle;
    return {
      ...g,
      title: resolvedTitle,
      parentGoalTitle: resolvedParentTitle,
      targetValue: resolvedTarget,
      unit: newUnit,
      priorityRank: newPriorityRank,
      measurableMetric: `${formatGoalNumber(resolvedTarget)} ${newUnit}`,
    };
  });
}
