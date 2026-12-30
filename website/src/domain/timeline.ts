import {
  addDaysIso,
  addMonthsIso,
  compareIso,
  daysBetweenIso,
  daysInMonth,
  formatLocalDate,
  isoDayOfWeek,
  monthEndIso,
  parseLocalDate,
  todayLocalIso,
  wholeMonthsBetween,
  yearMonthKey,
  yearMonthsBetween,
} from './dates';
import { roundTo2, toScaled100, toBanglaDigits, toEnglishDigits } from './decimal';

export const BUFFER_WEEK_INDEX = 5;
export const MIN_TRIAL_DAYS = 1;
export const MAX_TRIAL_DAYS = 30;

const BANGLA_MONTHS = [
  'জানুয়ারি', 'ফেব্রুয়ারি', 'মার্চ', 'এপ্রিল', 'মে', 'জুন',
  'জুলাই', 'আগস্ট', 'সেপ্টেম্বর', 'অক্টোবর', 'নভেম্বর', 'ডিসেম্বর',
];

const ENGLISH_SHORT_MONTHS = [
  'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
  'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
];

export interface GoalCascadeDates {
  startDateIso: string;
  weeklyStartDateIso: string;
  weeklyDueDateIso: string;
  monthlyDueDateIso: string;
  quarterlyDueDateIso: string;
  sixMonthDueDateIso: string;
  initialWeekPeriodLabelBn: string;
  initialWeekPeriodLabelEn: string;
  isStartingInBuffer: boolean;
}

export interface WeekDaySlot {
  dayNumberInWeek: number;
  dateIso: string;
  shortDayBn: string;
  fullDayBn: string;
  shortDayEn: string;
  dayOfMonthBn: string;
  dayOfMonthEn: string;
  isToday: boolean;
  isBufferDay: boolean;
}

export interface ActiveWeekTimeline {
  startDateIso: string;
  overallWeekNumber: number;
  monthCycleNumber: number;
  weekInMonth: number; // 1..4 or 5 for buffer
  dayInWeek: number;
  daysRemainingInclusive: number;
  weekStartIso: string;
  weekEndIso: string;
  weekTitleBn: string;
  weekTitleEn: string;
  compactHeaderBn: string;
  compactHeaderEn: string;
  days: WeekDaySlot[];
  isBufferPeriod: boolean;
  bufferDaysCount: number;
  calendarMonthKey: string;
  monthNameBn: string;
  monthNameEn: string;
}

function mapWeekdayNames(isoDow: number): [string, string, string] {
  switch (isoDow) {
    case 6: return ['শ', 'শনিবার', 'Sat'];
    case 7: return ['র', 'রবিবার', 'Sun'];
    case 1: return ['সো', 'সোমবার', 'Mon'];
    case 2: return ['ম', 'মঙ্গলবার', 'Tue'];
    case 3: return ['বু', 'বুধবার', 'Wed'];
    case 4: return ['বৃ', 'বৃহস্পতিবার', 'Thu'];
    case 5: return ['শু', 'শুক্রবার', 'Fri'];
    default: return ['শ', 'শনিবার', 'Sat'];
  }
}

export function formatBanglaOrdinal(n: number): string {
  switch (n) {
    case 1: return '১ম';
    case 2: return '২য়';
    case 3: return '৩য়';
    case 4: return '৪র্থ';
    case 5: return '৫ম';
    case 6: return '৬ষ্ঠ';
    case 7: return '৭ম';
    case 8: return '৮ম';
    case 9: return '৯ম';
    case 10: return '১০ম';
    default: return `${toBanglaDigits(n)}তম`;
  }
}

export function formatBanglaOrdinalWeek(weekNumber: number): string {
  return `${formatBanglaOrdinal(weekNumber)} সপ্তাহ`;
}

function exactInclusiveMonthsEnd(startIso: string, months: number): string {
  const candidate = addDaysIso(addMonthsIso(startIso, months), -1);
  return compareIso(candidate, startIso) < 0 ? startIso : candidate;
}

export function computeActiveWeekTimeline(
  startDateIso: string,
  todayIso: string = todayLocalIso(),
  fallbackPeriodLabel = ''
): ActiveWeekTimeline {
  const todayP = parseLocalDate(todayIso) ?? parseLocalDate(todayLocalIso())!;
  const safeTodayIso = formatLocalDate(todayP.year, todayP.month, todayP.day);
  let effectiveStart = startDateIso && parseLocalDate(startDateIso) ? startDateIso : '';
  if (!effectiveStart) {
    const match = /(\d+)/.exec(fallbackPeriodLabel);
    const fbWeek = match ? Number(match[1]) : null;
    if (fbWeek && fbWeek > 1 && fbWeek <= 52) {
      effectiveStart = formatLocalDate(todayP.year, todayP.month, Math.min(28, (fbWeek - 1) * 7 + 1));
    } else {
      effectiveStart = formatLocalDate(todayP.year, todayP.month, 1);
    }
  }

  const monthsElapsed = Math.max(0, yearMonthsBetween(effectiveStart, safeTodayIso));
  const monthCycle = monthsElapsed + 1;
  const monthNameBn = BANGLA_MONTHS[todayP.month - 1];
  const monthNameEn = ENGLISH_SHORT_MONTHS[todayP.month - 1];
  const calendarMonthKey = yearMonthKey(safeTodayIso);

  if (todayP.day >= 29) {
    const bufferStart = formatLocalDate(todayP.year, todayP.month, 29);
    const bufferEnd = monthEndIso(safeTodayIso);
    const endDay = daysInMonth(todayP.year, todayP.month);
    const bufferLen = Math.min(3, Math.max(1, endDay - 29 + 1));
    const dayInBuffer = Math.min(bufferLen, Math.max(1, todayP.day - 29 + 1));
    const daysRemaining = Math.min(bufferLen, Math.max(1, bufferLen - dayInBuffer + 1));
    const slots: WeekDaySlot[] = [];
    for (let offset = 0; offset < bufferLen; offset++) {
      const dateIso = addDaysIso(bufferStart, offset);
      const dp = parseLocalDate(dateIso)!;
      const [shortBn, fullBn, shortEn] = mapWeekdayNames(isoDayOfWeek(dateIso));
      slots.push({
        dayNumberInWeek: offset + 1,
        dateIso,
        shortDayBn: shortBn,
        fullDayBn: fullBn,
        shortDayEn: shortEn,
        dayOfMonthBn: toBanglaDigits(dp.day),
        dayOfMonthEn: String(dp.day),
        isToday: dateIso === safeTodayIso,
        isBufferDay: true,
      });
    }
    return {
      startDateIso: effectiveStart,
      overallWeekNumber: monthCycle * 4,
      monthCycleNumber: monthCycle,
      weekInMonth: BUFFER_WEEK_INDEX,
      dayInWeek: dayInBuffer,
      daysRemainingInclusive: daysRemaining,
      weekStartIso: bufferStart,
      weekEndIso: bufferEnd,
      weekTitleBn: `মাসের বাকি ${toBanglaDigits(bufferLen)} দিন (বাফার)`,
      weekTitleEn: `Buffer (${bufferLen}d Catch-up)`,
      compactHeaderBn: `${formatBanglaOrdinal(monthCycle)} মাস • বাকি ${toBanglaDigits(bufferLen)} দিন (বাফার) • দিন ${toBanglaDigits(dayInBuffer)}/${toBanglaDigits(bufferLen)}`,
      compactHeaderEn: `M${monthCycle} • Buffer ${bufferLen}d — Day ${dayInBuffer}/${bufferLen}`,
      days: slots,
      isBufferPeriod: true,
      bufferDaysCount: bufferLen,
      calendarMonthKey,
      monthNameBn,
      monthNameEn,
    };
  }

  const weekInMonth = Math.floor((todayP.day - 1) / 7) + 1;
  const weekStartDay = (weekInMonth - 1) * 7 + 1;
  const weekEndDay = weekInMonth * 7;
  const weekStart = formatLocalDate(todayP.year, todayP.month, weekStartDay);
  const weekEnd = formatLocalDate(todayP.year, todayP.month, weekEndDay);
  const dayInWeek = Math.min(7, Math.max(1, todayP.day - weekStartDay + 1));
  const daysRemaining = Math.min(7, Math.max(1, 7 - dayInWeek + 1));

  const slots: WeekDaySlot[] = [];
  for (let offset = 0; offset < 7; offset++) {
    const dateIso = addDaysIso(weekStart, offset);
    const dp = parseLocalDate(dateIso)!;
    const [shortBn, fullBn, shortEn] = mapWeekdayNames(isoDayOfWeek(dateIso));
    slots.push({
      dayNumberInWeek: offset + 1,
      dateIso,
      shortDayBn: shortBn,
      fullDayBn: fullBn,
      shortDayEn: shortEn,
      dayOfMonthBn: toBanglaDigits(dp.day),
      dayOfMonthEn: String(dp.day),
      isToday: dateIso === safeTodayIso,
      isBufferDay: false,
    });
  }

  const weekTitleBn = formatBanglaOrdinalWeek(weekInMonth);
  const weekTitleEn = `Week ${weekInMonth}`;
  return {
    startDateIso: effectiveStart,
    overallWeekNumber: (monthCycle - 1) * 4 + weekInMonth,
    monthCycleNumber: monthCycle,
    weekInMonth,
    dayInWeek,
    daysRemainingInclusive: daysRemaining,
    weekStartIso: weekStart,
    weekEndIso: weekEnd,
    weekTitleBn,
    weekTitleEn,
    compactHeaderBn: `${formatBanglaOrdinal(monthCycle)} মাস • ${weekTitleBn} • দিন ${toBanglaDigits(dayInWeek)}/৭`,
    compactHeaderEn: `M${monthCycle} • W${weekInMonth} — Day ${dayInWeek}/7`,
    days: slots,
    isBufferPeriod: false,
    bufferDaysCount: 0,
    calendarMonthKey,
    monthNameBn,
    monthNameEn,
  };
}

export function formatPeriodRangeLabel(timeline: ActiveWeekTimeline, isBangla: boolean): string {
  const startDay = parseLocalDate(timeline.weekStartIso)?.day ?? 1;
  const endDay = parseLocalDate(timeline.weekEndIso)?.day ?? 7;
  if (timeline.isBufferPeriod) {
    return isBangla
      ? `মাসের বাকি ${toBanglaDigits(timeline.bufferDaysCount)} দিন (${toBanglaDigits(startDay)}–${toBanglaDigits(endDay)} ${timeline.monthNameBn})`
      : `Buffer ${timeline.bufferDaysCount}d (${startDay}–${endDay} ${timeline.monthNameEn})`;
  }
  return isBangla
    ? `${timeline.weekTitleBn} (${toBanglaDigits(startDay)}–${toBanglaDigits(endDay)} ${timeline.monthNameBn})`
    : `${timeline.weekTitleEn} (${startDay}–${endDay} ${timeline.monthNameEn})`;
}

export function computeCascadeDates(startDateIso: string = todayLocalIso()): GoalCascadeDates {
  const safeStart = parseLocalDate(startDateIso) ? startDateIso : todayLocalIso();
  const timeline = computeActiveWeekTimeline(safeStart, safeStart);
  return {
    startDateIso: safeStart,
    weeklyStartDateIso: timeline.weekStartIso,
    weeklyDueDateIso: timeline.weekEndIso,
    monthlyDueDateIso: exactInclusiveMonthsEnd(safeStart, 1),
    quarterlyDueDateIso: exactInclusiveMonthsEnd(safeStart, 3),
    sixMonthDueDateIso: exactInclusiveMonthsEnd(safeStart, 6),
    initialWeekPeriodLabelBn: formatPeriodRangeLabel(timeline, true),
    initialWeekPeriodLabelEn: formatPeriodRangeLabel(timeline, false),
    isStartingInBuffer: timeline.isBufferPeriod,
  };
}

export function activeHorizonWindow(
  startDateIso: string,
  monthsPerCycle: number,
  todayIso: string
): [string, string] | null {
  if (!startDateIso || monthsPerCycle <= 0 || !parseLocalDate(startDateIso)) return null;
  const safeToday = parseLocalDate(todayIso) ? todayIso : todayLocalIso();
  if (compareIso(safeToday, startDateIso) < 0) {
    return [startDateIso, exactInclusiveMonthsEnd(startDateIso, monthsPerCycle)];
  }
  let cycleIndex = Math.max(0, Math.floor(wholeMonthsBetween(startDateIso, safeToday) / monthsPerCycle));
  while (compareIso(safeToday, addMonthsIso(startDateIso, (cycleIndex + 1) * monthsPerCycle)) >= 0) {
    cycleIndex++;
  }
  while (cycleIndex > 0 && compareIso(safeToday, addMonthsIso(startDateIso, cycleIndex * monthsPerCycle)) < 0) {
    cycleIndex--;
  }
  const cycleStart = addMonthsIso(startDateIso, cycleIndex * monthsPerCycle);
  const rawEnd = addDaysIso(addMonthsIso(startDateIso, (cycleIndex + 1) * monthsPerCycle), -1);
  const safeEnd = compareIso(rawEnd, cycleStart) < 0 ? cycleStart : rawEnd;

  let effectiveStart = cycleStart;
  if (cycleIndex === 0) {
    const startWeek = computeActiveWeekTimeline(startDateIso, startDateIso);
    if (compareIso(startWeek.weekStartIso, cycleStart) < 0) {
      effectiveStart = startWeek.weekStartIso;
    }
  }
  return [effectiveStart, safeEnd];
}

export function suggestNextWeekTarget(
  monthlyTarget: number,
  monthlyCompletedSoFar: number,
  weekInMonth: number
): number {
  if (monthlyTarget <= 0) return 1;
  const clampedWeek = Math.min(4, Math.max(1, weekInMonth));
  const remainingWeeks = Math.min(4, Math.max(1, 5 - clampedWeek));
  const remainingMonthly = Math.max(0, monthlyTarget - Math.max(0, monthlyCompletedSoFar));
  if (toScaled100(remainingMonthly) > 0) {
    return Math.max(0.01, roundTo2(remainingMonthly / remainingWeeks));
  }
  return Math.max(0.01, roundTo2(monthlyTarget / 4));
}

export function calendarBucketKey(dateIso: string): string {
  const p = parseLocalDate(dateIso);
  if (!p) return `${yearMonthKey(todayLocalIso())}_W1`;
  const ym = `${p.year}-${String(p.month).padStart(2, '0')}`;
  if (p.day >= 29) return `${ym}_BUFFER`;
  const week = Math.floor((p.day - 1) / 7) + 1;
  return `${ym}_W${week}`;
}

export function isDateWithinGoalPeriod(goalStartIso: string, goalDueIso: string, dateIso: string): boolean {
  if (!parseLocalDate(goalStartIso) || !parseLocalDate(goalDueIso) || !parseLocalDate(dateIso)) {
    return false;
  }
  return compareIso(dateIso, goalStartIso) >= 0 && compareIso(dateIso, goalDueIso) <= 0;
}

/**
 * Always returns a 7-day rolling input bar ending on `todayIso`:
 * [today - 6 days .. yesterday, today] — total 7 days, ZERO future dates.
 */
export function buildGoalSevenDayInputSlots(todayIso: string = todayLocalIso()): WeekDaySlot[] {
  const safeToday = parseLocalDate(todayIso) ? todayIso : todayLocalIso();
  const slots: WeekDaySlot[] = [];
  for (let i = 0; i < 7; i++) {
    const daysAgo = 6 - i;
    const dateIso = addDaysIso(safeToday, -daysAgo);
    const p = parseLocalDate(dateIso)!;
    const [shortBn, fullBn, shortEn] = mapWeekdayNames(isoDayOfWeek(dateIso));
    slots.push({
      dayNumberInWeek: i + 1,
      dateIso,
      shortDayBn: shortBn,
      fullDayBn: fullBn,
      shortDayEn: shortEn,
      dayOfMonthBn: toBanglaDigits(p.day),
      dayOfMonthEn: String(p.day),
      isToday: dateIso === safeToday,
      isBufferDay: p.day >= 29,
    });
  }
  return slots;
}

/**
 * Allows [today - 6 .. today] (7 days inclusive); strictly blocks future & >6 days ago.
 */
export function validateGoalLogDateWindow(
  targetDateIso: string,
  todayIso: string = todayLocalIso()
): { ok: true } | { ok: false; messageBn: string; messageEn: string } {
  if (!parseLocalDate(targetDateIso)) {
    return {
      ok: false,
      messageBn: 'সঠিক তারিখ দিন (YYYY-MM-DD)',
      messageEn: 'Please provide a valid date (YYYY-MM-DD)',
    };
  }
  if (compareIso(targetDateIso, todayIso) > 0) {
    return {
      ok: false,
      messageBn: '⏳ সামনের (ভবিষ্যতের) তারিখে গোলের ইনপুট দেওয়া যাবে না।',
      messageEn: '⏳ Cannot log progress for a future date.',
    };
  }
  const daysAgo = daysBetweenIso(targetDateIso, todayIso);
  if (daysAgo > 6) {
    return {
      ok: false,
      messageBn: '🔒 গোলের ক্ষেত্রে আজকে সহ পিছনের সর্বোচ্চ ৬ দিন (মোট ৭ দিন) ইনপুট বা সংশোধন করা যাবে।',
      messageEn: '🔒 Goals can only be logged or edited within the last 7 days (today + past 6 days).',
    };
  }
  return { ok: true };
}

export function isFutureGoal(goalStartIso: string, todayIso: string = todayLocalIso()): boolean {
  if (!goalStartIso || !parseLocalDate(goalStartIso)) return false;
  return compareIso(goalStartIso, todayIso) > 0;
}

export function computeTrialEndDateIso(trialStartIso: string, durationDays: number): string {
  const safeStart = parseLocalDate(trialStartIso) ? trialStartIso : todayLocalIso();
  const clamped = Math.min(MAX_TRIAL_DAYS, Math.max(MIN_TRIAL_DAYS, Math.floor(durationDays)));
  return addDaysIso(safeStart, clamped - 1);
}

export function computeTrialDurationDays(
  trialStartIso: string | null | undefined,
  trialEndIso: string | null | undefined
): number | null {
  if (!trialStartIso || !trialEndIso || !parseLocalDate(trialStartIso) || !parseLocalDate(trialEndIso)) {
    return null;
  }
  if (compareIso(trialEndIso, trialStartIso) < 0) return null;
  return Math.min(MAX_TRIAL_DAYS, Math.max(MIN_TRIAL_DAYS, daysBetweenIso(trialStartIso, trialEndIso) + 1));
}

export function validateTrialDurationDays(
  rawInput: string,
  isBangla: boolean
): { days: number | null; error: string | null } {
  const cleaned = toEnglishDigits(rawInput).trim();
  if (!/^\d+$/.test(cleaned)) {
    return {
      days: null,
      error: isBangla
        ? 'ট্রায়ালের মেয়াদ ১ থেকে ৩০ দিনের মধ্যে দিন (যেমন: ৭, ১৪ বা ৩০)।'
        : 'Enter a trial duration between 1 and 30 days (e.g. 7, 14, or 30).',
    };
  }
  const days = Number(cleaned);
  if (days < MIN_TRIAL_DAYS || days > MAX_TRIAL_DAYS) {
    return {
      days: null,
      error: isBangla
        ? 'ট্রায়ালের মেয়াদ ১ থেকে ৩০ দিনের মধ্যে দিন (যেমন: ৭, ১৪ বা ৩০)।'
        : 'Enter a trial duration between 1 and 30 days (e.g. 7, 14, or 30).',
    };
  }
  return { days, error: null };
}

export function formatDateLabel(dateIso: string, isBangla: boolean, includeYear = false): string {
  const p = parseLocalDate(dateIso);
  if (!p) return dateIso;
  if (isBangla) {
    const d = toBanglaDigits(p.day);
    const m = BANGLA_MONTHS[p.month - 1];
    return includeYear ? `${d} ${m} ${toBanglaDigits(p.year)}` : `${d} ${m}`;
  }
  const m = ENGLISH_SHORT_MONTHS[p.month - 1];
  return includeYear ? `${p.day} ${m} ${p.year}` : `${p.day} ${m}`;
}

export function formatMonthYearLabel(dateIso: string, isBangla: boolean): string {
  const p = parseLocalDate(dateIso);
  if (!p) return dateIso;
  return isBangla
    ? `${BANGLA_MONTHS[p.month - 1]} ${toBanglaDigits(p.year)}`
    : `${ENGLISH_SHORT_MONTHS[p.month - 1]} ${p.year}`;
}
