import { compareIso, isBeforeNextDayMidnight, isValidIsoDate } from './dates';
import { roundTo2 } from './decimal';
import {
  CascadeTargets,
  DeletionRequest,
  GoalCreationScope,
  GoalHorizon,
  GoalPriorityRank,
  GoalQuotaStatus,
  Habit,
  HabitMeasurementMode,
  HABIT_TIERS,
  HabitTier,
  isGoalArchived,
  routineDayFromIso,
  RoutineDay,
  SmartGoal,
} from './types';

export function resolveCascadeTargets(
  sixMonthInput: number | null,
  quarterInput: number | null,
  monthlyInput: number | null,
  weeklyInput: number | null
): CascadeTargets | null {
  if (!weeklyInput || weeklyInput <= 0) return null;
  const w = weeklyInput;
  const m = monthlyInput && monthlyInput > 0 ? monthlyInput : roundTo2(w * 4);
  const q = quarterInput && quarterInput > 0 ? quarterInput : roundTo2(m * 3);
  const s6 = sixMonthInput && sixMonthInput > 0 ? sixMonthInput : roundTo2(q * 2);
  return { sixMonth: roundTo2(s6), quarter: roundTo2(q), monthly: roundTo2(m), weekly: roundTo2(w) };
}

export function computeProportionalTargets(anchorHorizon: GoalHorizon, anchorValue: number): CascadeTargets | null {
  if (!anchorValue || anchorValue <= 0) return null;
  switch (anchorHorizon) {
    case 'WEEKLY':
      return {
        sixMonth: roundTo2(anchorValue * 24),
        quarter: roundTo2(anchorValue * 12),
        monthly: roundTo2(anchorValue * 4),
        weekly: roundTo2(anchorValue),
      };
    case 'MONTHLY':
      return {
        sixMonth: roundTo2(anchorValue * 6),
        quarter: roundTo2(anchorValue * 3),
        monthly: roundTo2(anchorValue),
        weekly: roundTo2(anchorValue / 4),
      };
    case 'QUARTERLY':
      return {
        sixMonth: roundTo2(anchorValue * 2),
        quarter: roundTo2(anchorValue),
        monthly: roundTo2(anchorValue / 3),
        weekly: roundTo2(anchorValue / 12),
      };
    case 'SIX_MONTH':
    case 'ONE_YEAR':
      return {
        sixMonth: roundTo2(anchorValue),
        quarter: roundTo2(anchorValue / 2),
        monthly: roundTo2(anchorValue / 6),
        weekly: roundTo2(anchorValue / 24),
      };
  }
}

export function evaluateGoalQuota(existingGoals: SmartGoal[]): GoalQuotaStatus {
  const activeGoals = existingGoals.filter((g) => !isGoalArchived(g));
  const parentIds = new Set(activeGoals.map((g) => g.parentGoalId).filter(Boolean) as string[]);

  const cascadeWeeklies = activeGoals.filter((g) => g.horizon === 'WEEKLY' && g.parentGoalId !== null);
  const seenParents = new Set<string>();
  const uniqueCascades: SmartGoal[] = [];
  for (const w of cascadeWeeklies) {
    if (w.parentGoalId && !seenParents.has(w.parentGoalId)) {
      seenParents.add(w.parentGoalId);
      uniqueCascades.push(w);
    }
  }

  const standaloneQuarterlies = activeGoals.filter(
    (g) => g.horizon === 'QUARTERLY' && g.parentGoalId === null && !parentIds.has(g.id)
  );
  const standaloneWeeklies = activeGoals.filter((g) => g.horizon === 'WEEKLY' && g.parentGoalId === null);
  const standaloneMonthlies = activeGoals.filter(
    (g) => g.horizon === 'MONTHLY' && g.parentGoalId === null && !parentIds.has(g.id)
  );

  const p1 = uniqueCascades.filter((g) => g.priorityRank === 'PRIMARY_MUST_DO').length;
  const p2 = uniqueCascades.filter((g) => g.priorityRank === 'SECONDARY_IMPORTANT').length;
  const qo = standaloneQuarterlies.length;
  const wo = standaloneWeeklies.length;
  const mo = standaloneMonthlies.length;

  return {
    primaryCascadeCount: p1,
    secondaryCascadeCount: p2,
    standaloneQuarterlyCount: qo,
    standaloneWeeklyCount: wo,
    standaloneMonthlyCount: mo,
    totalActiveInitiatives: p1 + p2 + qo + wo + mo,
    maxTotalInitiatives: 6,
    maxPerPriorityCascade: 3,
    maxStandaloneQuarterly: 2,
    maxStandaloneWeekly: 1,
    maxStandaloneMonthly: 1,
  };
}

export function canCreateCascadeIn(quota: GoalQuotaStatus, rank: GoalPriorityRank): boolean {
  if (quota.totalActiveInitiatives >= quota.maxTotalInitiatives) return false;
  return rank === 'PRIMARY_MUST_DO'
    ? quota.primaryCascadeCount < quota.maxPerPriorityCascade
    : quota.secondaryCascadeCount < quota.maxPerPriorityCascade;
}

export function validateGoalDialogInput(params: {
  title: string;
  isCustomUnit: boolean;
  customUnitText: string;
  scope: GoalCreationScope;
  parsedSixMonth: number | null;
  parsedQuarter: number | null;
  parsedMonthly: number | null;
  parsedWeekly: number | null;
  priorityRank: GoalPriorityRank | null;
  quotaStatus: GoalQuotaStatus;
  isBangla: boolean;
  isEditing?: boolean;
}): string | null {
  const {
    title,
    isCustomUnit,
    customUnitText,
    scope,
    parsedSixMonth,
    parsedQuarter,
    parsedMonthly,
    parsedWeekly,
    priorityRank,
    quotaStatus,
    isBangla,
    isEditing = false,
  } = params;

  if (!priorityRank) {
    return isBangla
      ? 'অনুগ্রহ করে প্রথমে ১ম প্রাধান্য অথবা ২য় প্রাধান্য নির্বাচন করুন।'
      : 'Please select 1st Priority or 2nd Priority first.';
  }
  if (!title.trim()) {
    return isBangla ? 'অনুগ্রহ করে গোলের নাম লিখুন।' : 'Please enter the Goal title.';
  }
  if (isCustomUnit && !customUnitText.trim()) {
    return isBangla ? 'কাস্টম এককের নাম লিখুন অথবা তালিকা থেকে বেছে নিন।' : 'Please enter a custom unit or pick a preset.';
  }
  const remaining = quotaStatus.maxTotalInitiatives - quotaStatus.totalActiveInitiatives;
  if (!isEditing && remaining <= 0) {
    return isBangla
      ? 'মোট ৬টি গোলের কোটা পূর্ণ হয়ে গেছে — নতুন গোল সেট করতে হলে আগের কোনো গোল কমান।'
      : 'Maximum 6 total goals reached.';
  }

  if (scope === 'FULL_CASCADE') {
    if (!parsedWeekly || parsedWeekly <= 0) {
      return isBangla
        ? 'অনুগ্রহ করে অন্তত সাপ্তাহিক লক্ষ্য সংখ্যা লিখুন (বাকি ৩টি স্তর স্বয়ংক্রিয়ভাবে হিসাব হবে)।'
        : 'Please enter a valid Weekly target number.';
    }
    const resolved = resolveCascadeTargets(parsedSixMonth, parsedQuarter, parsedMonthly, parsedWeekly);
    if (
      resolved &&
      (resolved.monthly < resolved.weekly ||
        resolved.quarter < resolved.monthly ||
        resolved.sixMonth < resolved.quarter)
    ) {
      return isBangla
        ? 'লক্ষ্যের ক্রম সঠিক নয়: সাপ্তাহিক ≤ মাসিক ≤ কোয়ার্টার ≤ ৬ মাস হতে হবে।'
        : 'Target hierarchy must be non-decreasing: Weekly ≤ Monthly ≤ Quarter ≤ 6-Month.';
    }
    if (!isEditing && !canCreateCascadeIn(quotaStatus, priorityRank)) {
      return isBangla
        ? 'এই প্রাধান্য স্তরে আর নতুন ৪-স্তরের গোল নেওয়া যাচ্ছে না (প্রতি স্তরে সর্বোচ্চ ৩টি)।'
        : 'Quota reached for this priority tier (max 3 per tier, 6 total).';
    }
  } else if (scope === 'QUARTERLY_ONLY') {
    if (!isEditing && quotaStatus.standaloneQuarterlyCount >= quotaStatus.maxStandaloneQuarterly) {
      return isBangla ? 'শুধু কোয়ার্টার গোল সর্বোচ্চ ২টি সেট করা যাবে।' : 'Maximum 2 Quarterly-Only goals allowed.';
    }
    if (!parsedQuarter || parsedQuarter <= 0) {
      return isBangla ? 'অনুগ্রহ করে ৩ মাসের (কোয়ার্টার) লক্ষ্য সংখ্যা লিখুন।' : 'Please enter the Quarterly target.';
    }
  } else if (scope === 'MONTHLY_ONLY') {
    if (!isEditing && quotaStatus.standaloneMonthlyCount >= quotaStatus.maxStandaloneMonthly) {
      return isBangla ? 'শুধু মাসিক গোল সর্বোচ্চ ১টি সেট করা যাবে।' : 'Maximum 1 Monthly-Only goal allowed.';
    }
    if (!parsedMonthly || parsedMonthly <= 0) {
      return isBangla ? 'অনুগ্রহ করে মাসিক লক্ষ্য সংখ্যা লিখুন।' : 'Please enter the Monthly target.';
    }
  } else if (scope === 'WEEKLY_ONLY') {
    if (!isEditing && quotaStatus.standaloneWeeklyCount >= quotaStatus.maxStandaloneWeekly) {
      return isBangla ? 'শুধু সাপ্তাহিক গোল সর্বোচ্চ ১টি সেট করা যাবে।' : 'Maximum 1 Weekly-Only goal allowed.';
    }
    if (!parsedWeekly || parsedWeekly <= 0) {
      return isBangla ? 'অনুগ্রহ করে সাপ্তাহিক লক্ষ্য সংখ্যা লিখুন।' : 'Please enter the Weekly target.';
    }
  }
  return null;
}

export function validateHabitDialogInput(params: {
  title: string;
  tier: HabitTier;
  tierCount: number;
  selectedDays: RoutineDay[];
  measurementMode: HabitMeasurementMode;
  parsedDailyTarget: number | null;
  isCustomUnit: boolean;
  customUnitText: string;
  isBangla: boolean;
  isEditingExisting?: boolean;
}): string | null {
  const {
    title,
    tier,
    tierCount,
    selectedDays,
    measurementMode,
    parsedDailyTarget,
    isCustomUnit,
    customUnitText,
    isBangla,
    isEditingExisting = false,
  } = params;
  if (!title.trim()) {
    return isBangla ? 'অনুগ্রহ করে অভ্যাসের নাম লিখুন।' : 'Please enter the Habit name.';
  }
  const tierMeta = HABIT_TIERS.find((t) => t.key === tier)!;
  if (!isEditingExisting && tierCount >= tierMeta.maxRecommended) {
    return isBangla
      ? `${tierMeta.titleBn} স্তরে সর্বোচ্চ ${tierMeta.maxRecommended}টি অভ্যাস রাখা যাবে।`
      : `${tierMeta.titleEn} allows at most ${tierMeta.maxRecommended} habits.`;
  }
  if (selectedDays.length === 0) {
    return isBangla ? 'সপ্তাহের অন্তত ১টি বার নির্বাচন করুন।' : 'Select at least 1 weekday.';
  }
  if (measurementMode === 'MEASURABLE') {
    if (!parsedDailyTarget || parsedDailyTarget <= 0) {
      return isBangla ? 'দৈনিক লক্ষ্য সংখ্যা ০-এর বেশি দিন।' : 'Daily target must be greater than 0.';
    }
    if (isCustomUnit && !customUnitText.trim()) {
      return isBangla ? 'কাস্টম এককের নাম লিখুন অথবা তালিকা থেকে বেছে নিন।' : 'Enter a custom unit name.';
    }
  }
  return null;
}

export function validateHabitDateToggle(
  habit: Habit,
  targetDateIso: string,
  now: Date = new Date(),
  isBangla = true
): { ok: true } | { ok: false; message: string } {
  if (!isValidIsoDate(targetDateIso)) {
    return { ok: false, message: isBangla ? 'সঠিক তারিখ পাওয়া যায়নি' : 'Invalid date' };
  }
  if (!isBeforeNextDayMidnight(targetDateIso, now)) {
    return {
      ok: false,
      message: isBangla
        ? `🔒 ${targetDateIso}-এর আপডেটের সময়সীমা (পরবর্তী দিন রাত ১২:০০টা) শেষ হয়ে গেছে`
        : `🔒 Edit deadline (12:00 AM next night) for ${targetDateIso} has expired.`,
    };
  }
  const rd = routineDayFromIso(targetDateIso);
  const alreadyChecked = habit.completedDates.includes(targetDateIso);
  if (habit.scheduledDays.length > 0 && !habit.scheduledDays.includes(rd) && !alreadyChecked) {
    return {
      ok: false,
      message: isBangla
        ? 'এই অভ্যাসটি এই বারে নির্ধারিত নয় (শুধুমাত্র নির্ধারিত বারে টিক দেওয়া যাবে)'
        : 'This habit is not scheduled on this day.',
    };
  }
  return { ok: true };
}

export function validateTimeTrackingInput(params: {
  plannedTotalMin: number;
  enteredWorkedMin: number;
  hasExistingActual: boolean;
  isAddSessionMode: boolean;
  plannedMinsPart: number;
  workedMinsPart: number;
  resultingActualMin: number;
  isBangla: boolean;
}): string | null {
  const {
    plannedTotalMin,
    enteredWorkedMin,
    hasExistingActual,
    isAddSessionMode,
    plannedMinsPart,
    workedMinsPart,
    resultingActualMin,
    isBangla,
  } = params;
  if (plannedMinsPart < 0 || plannedMinsPart > 59 || workedMinsPart < 0 || workedMinsPart > 59) {
    return isBangla ? 'মিনিটের ঘরে ০ থেকে ৫৯-এর মধ্যে সংখ্যা লিখুন।' : 'Minutes must be between 0 and 59.';
  }
  if (plannedTotalMin <= 0) {
    return isBangla ? 'পরিকল্পিত সময় ০-এর বেশি দিন।' : 'Planned time must be greater than 0.';
  }
  if (plannedTotalMin > 1440) {
    return isBangla ? '১ দিনে পরিকল্পিত সময় সর্বোচ্চ ২৪ ঘণ্টা।' : 'Planned time cannot exceed 24 hours.';
  }
  if (hasExistingActual && isAddSessionMode && enteredWorkedMin <= 0) {
    return isBangla ? 'যোগ করার জন্য কাজের সময় লিখুন।' : 'Enter worked time to add.';
  }
  if (resultingActualMin > 1440) {
    return isBangla ? '১ দিনে মোট কাজের সময় ২৪ ঘণ্টার বেশি হতে পারবে না।' : 'Total worked time cannot exceed 24 hours.';
  }
  return null;
}

export function validatePeerManagerDeletionApproval(
  request: DeletionRequest,
  approverUserId: string,
  isApproverGroupManager: boolean,
  isApproverSuperAdmin: boolean,
  isBangla: boolean
): string | null {
  if (!isApproverGroupManager && !isApproverSuperAdmin) {
    return isBangla
      ? 'শুধুমাত্র গ্রুপ ম্যানেজার বা সুপার অ্যাডমিন ডিলিট আবেদন অনুমোদন করতে পারবেন।'
      : 'Only Group Managers or Super Admins can approve deletion requests.';
  }
  if (request.requesterUserId === approverUserId && !isApproverSuperAdmin) {
    return isBangla
      ? 'ম্যানেজার নিজের ডিলিট আবেদন নিজে অনুমোদন করতে পারবেন না। অন্য ম্যানেজারের অনুমোদন প্রয়োজন।'
      : 'Managers cannot approve their own deletion request. Another Manager must approve.';
  }
  return null;
}

export function isValidEmail(email: string): boolean {
  const clean = email.trim();
  if (!clean || clean.includes(' ')) return false;
  const at = clean.indexOf('@');
  if (at <= 0) return false;
  const domain = clean.slice(at + 1);
  return domain.includes('.') && domain.slice(domain.lastIndexOf('.') + 1).length >= 2;
}

export function isDateNotFuture(dateIso: string, todayIso: string): boolean {
  return compareIso(dateIso, todayIso) <= 0;
}
