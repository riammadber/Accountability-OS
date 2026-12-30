import {
  compareIso,
  daysBetweenIso,
  monthStartIso,
  parseLocalDate,
  routineDayIndexFromIso,
  todayLocalIso,
  weekSaturdayIso,
  addDaysIso,
  yearMonthsBetween,
} from './dates';
import { formatGoalNumber } from './decimal';

export type AppLanguage = 'bn' | 'en';

export type LifePriority =
  | 'SPIRITUAL'
  | 'CAREER_PROFESSIONAL'
  | 'FINANCIAL'
  | 'ACADEMIC_JOB'
  | 'SELF_GROWTH'
  | 'HEALTH'
  | 'PERSONAL_GOALS';

export interface LifePriorityMeta {
  key: LifePriority;
  emoji: string;
  titleBn: string;
  titleEn: string;
  subFocus?: string;
}

export const LIFE_PRIORITIES: LifePriorityMeta[] = [
  { key: 'SPIRITUAL', emoji: '🕌', titleBn: 'আধ্যাত্মিকতা', titleEn: 'Spiritual' },
  { key: 'CAREER_PROFESSIONAL', emoji: '💼', titleBn: 'ক্যারিয়ার ও পেশা', titleEn: 'Career & Professional' },
  { key: 'FINANCIAL', emoji: '💰', titleBn: 'আর্থিক', titleEn: 'Financial' },
  { key: 'ACADEMIC_JOB', emoji: '🎓', titleBn: 'একাডেমিক / জব', titleEn: 'Academic / Job' },
  { key: 'SELF_GROWTH', emoji: '📈', titleBn: 'আত্ম-উন্নয়ন', titleEn: 'Self Growth' },
  { key: 'HEALTH', emoji: '💪', titleBn: 'স্বাস্থ্য', titleEn: 'Health' },
  {
    key: 'PERSONAL_GOALS',
    emoji: '🤲',
    titleBn: 'ব্যক্তিগত লক্ষ্য',
    titleEn: 'Personal Goals',
    subFocus: 'Personal Fulfilment, Relationship, Contribute to Ummah',
  },
];

export function getLifePriorityMeta(raw: string): LifePriorityMeta {
  const norm = raw.trim().toUpperCase();
  const mapped: LifePriority =
    norm === 'SPIRITUALITY' ? 'SPIRITUAL'
    : norm === 'FINANCE' ? 'FINANCIAL'
    : norm === 'ACADEMIC_SKILL_CAREER' ? 'ACADEMIC_JOB'
    : norm === 'PERSONAL_DEVELOPMENT' ? 'SELF_GROWTH'
    : norm === 'HEALTH_WELLBEING' ? 'HEALTH'
    : norm === 'RELATIONSHIP' ? 'PERSONAL_GOALS'
    : (LIFE_PRIORITIES.some((p) => p.key === norm) ? (norm as LifePriority) : 'SPIRITUAL');
  return LIFE_PRIORITIES.find((p) => p.key === mapped) ?? LIFE_PRIORITIES[0];
}

export type GoalHorizon = 'ONE_YEAR' | 'SIX_MONTH' | 'QUARTERLY' | 'MONTHLY' | 'WEEKLY';

export const GOAL_HORIZONS: { key: GoalHorizon; orderIndex: number; titleBn: string; titleEn: string }[] = [
  { key: 'ONE_YEAR', orderIndex: 0, titleBn: '১ বছর', titleEn: '1-Year' },
  { key: 'SIX_MONTH', orderIndex: 1, titleBn: '৬ মাস', titleEn: '6-Month' },
  { key: 'QUARTERLY', orderIndex: 2, titleBn: 'কোয়ার্টার', titleEn: 'Quarter' },
  { key: 'MONTHLY', orderIndex: 3, titleBn: 'মাসিক', titleEn: 'Month' },
  { key: 'WEEKLY', orderIndex: 4, titleBn: 'সাপ্তাহিক', titleEn: 'Week' },
];

export type GoalPriorityRank = 'PRIMARY_MUST_DO' | 'SECONDARY_IMPORTANT';

export const GOAL_PRIORITY_META: Record<
  GoalPriorityRank,
  { titleBn: string; titleEn: string; weightPercent: number }
> = {
  PRIMARY_MUST_DO: { titleBn: '১ম প্রাধান্য • Must Do', titleEn: '1st Priority • Must Do', weightPercent: 70 },
  SECONDARY_IMPORTANT: { titleBn: '২য় প্রাধান্য • Important', titleEn: '2nd Priority • Important', weightPercent: 30 },
};

export type GoalCreationScope = 'FULL_CASCADE' | 'QUARTERLY_ONLY' | 'MONTHLY_ONLY' | 'WEEKLY_ONLY';

export type HabitMeasurementMode = 'CHECKBOX' | 'MEASURABLE';

export type HabitTier = 'FIRST_MUST_DO' | 'SECOND_IMPORTANT' | 'THIRD_GOOD_TO_DO';

export const HABIT_TIERS: {
  key: HabitTier;
  maxRecommended: number;
  weightPercent: number;
  titleBn: string;
  titleEn: string;
  subtitleBn: string;
  subtitleEn: string;
}[] = [
  {
    key: 'FIRST_MUST_DO',
    maxRecommended: 3,
    weightPercent: 50,
    titleBn: '১ম প্রাধান্য — Must Do',
    titleEn: '1st Priority — Must Do',
    subtitleBn: '১–৩টি বাধ্যতামূলক অভ্যাস (৫০%)',
    subtitleEn: '1–3 mandatory habits (50%)',
  },
  {
    key: 'SECOND_IMPORTANT',
    maxRecommended: 3,
    weightPercent: 40,
    titleBn: '২য় প্রাধান্য — Important',
    titleEn: '2nd Priority — Important',
    subtitleBn: '১–৩টি গুরুত্বপূর্ণ অভ্যাস (৪০%)',
    subtitleEn: '1–3 important habits (40%)',
  },
  {
    key: 'THIRD_GOOD_TO_DO',
    maxRecommended: 3,
    weightPercent: 10,
    titleBn: '৩য় প্রাধান্য — Good to Do',
    titleEn: '3rd Priority — Good to Do',
    subtitleBn: '১–৩টি সহায়ক অভ্যাস (১০%)',
    subtitleEn: '1–3 good-to-do habits (10%)',
  },
];

export type MemberRole = 'MANAGER' | 'CAPTAIN' | 'MEMBER';
export type MemberStatus =
  | 'PENDING_APPROVAL'
  | 'ACTIVE'
  | 'REJECTED'
  | 'EXITED_VALID_REASON'
  | 'DROPPED_OUT_FORFEITED';

export type UnlockableFeature =
  | 'ADVANCED_6M_HIERARCHY'
  | 'FINANCIAL_VAULT_SADAQAH'
  | 'HABIT_3_TIER_TRACKER'
  | 'WEEKLY_REVIEW_GATE'
  | 'PEER_EVIDENCE_UPLOAD'
  | 'CUSTOM_GOAL_TEMPLATES'
  | 'SELF_EDIT_DELETE_GOALS_HABITS'
  | 'PEER_PROGRESS_VISIBILITY'
  | 'INCOME_VISIBILITY';

export interface UnlockableFeatureMeta {
  key: UnlockableFeature;
  titleBn: string;
  titleEn: string;
  descriptionBn: string;
  descriptionEn: string;
  defaultEnabled: boolean;
}

export const UNLOCKABLE_FEATURES: UnlockableFeatureMeta[] = [
  {
    key: 'ADVANCED_6M_HIERARCHY',
    titleBn: '৬-মাসের পূর্ণাঙ্গ Goal Hierarchy',
    titleEn: 'Advanced 6-Month Hierarchy',
    descriptionBn: '৬ মাস → কোয়ার্টার → মাস → সপ্তাহ ব্রেকডাউন প্ল্যানার',
    descriptionEn: 'Full 6M → Quarter → Month → Week cascade planner',
    defaultEnabled: true,
  },
  {
    key: 'FINANCIAL_VAULT_SADAQAH',
    titleBn: 'Personal Fund ও Sadaqah লেজার',
    titleEn: 'Financial Pledge & Sadaqah Vault',
    descriptionBn: '১০%/৫% মাসিক অঙ্গীকার এবং সাদাকা ফান্ড ট্র্যাকার',
    descriptionEn: '10%/5% monthly pledge & Sadaqah Jariyah ledger',
    defaultEnabled: true,
  },
  {
    key: 'HABIT_3_TIER_TRACKER',
    titleBn: '৩-স্তরের Habit Tracker',
    titleEn: '3-Tier Habit Tracker',
    descriptionBn: 'Must Do, Important ও Good to Do অভ্যাস ট্র্যাকিং',
    descriptionEn: 'Separate 3-priority habit consistency tracker',
    defaultEnabled: true,
  },
  {
    key: 'WEEKLY_REVIEW_GATE',
    titleBn: 'সাপ্তাহিক আপডেট গেট (৭-দিন লক)',
    titleEn: 'Weekly Review Gate (7-Day Lock)',
    descriptionBn: 'প্রতি ৭ দিন পর বাধ্যতামূলক সাপ্তাহিক সাবমিশন রিমাইন্ডার',
    descriptionEn: 'Mandatory 7-day structured weekly check-in gate',
    defaultEnabled: true,
  },
  {
    key: 'PEER_EVIDENCE_UPLOAD',
    titleBn: 'কাজের প্রমাণ / রিসিট আপলোড',
    titleEn: 'Peer Audit & Evidence Upload',
    descriptionBn: 'টাস্ক ও সাদাকা জমার ছবি বা রিসিট যুক্ত করার সুবিধা',
    descriptionEn: 'Attach task proof screenshots & charity receipts',
    defaultEnabled: false,
  },
  {
    key: 'CUSTOM_GOAL_TEMPLATES',
    titleBn: 'কাস্টম টেমপ্লেট ও রিপোর্ট এক্সপোর্ট',
    titleEn: 'Custom Templates & Report Export',
    descriptionBn: 'এক্সেল/শেয়ারেবল মাসিক সামারি রিপোর্ট তৈরি',
    descriptionEn: 'Generate shareable monthly summary reports',
    defaultEnabled: false,
  },
  {
    key: 'SELF_EDIT_DELETE_GOALS_HABITS',
    titleBn: 'নিজে গোল ও অভ্যাস এডিট/ডিলিট',
    titleEn: 'Self Edit & Delete Goals/Habits',
    descriptionBn: 'চালু থাকলে সদস্য নিজেই গোল/অভ্যাস এডিট ও ডিলিট করতে পারবে; বন্ধ থাকলে ম্যানেজারের অনুমোদন লাগবে',
    descriptionEn: 'When ON, members can edit & delete own goals/habits; when OFF, Manager approval is required',
    defaultEnabled: true,
  },
  {
    key: 'PEER_PROGRESS_VISIBILITY',
    titleBn: 'সবার গোল ও অভ্যাস দেখা (ম্যানেজার সহ)',
    titleEn: 'Shared Goals & Habits (Incl. Manager)',
    descriptionBn: 'চালু করলে সবাই (ম্যানেজার সহ) একে অপরের বর্তমান গোল ও অভ্যাস দেখতে পারবে এবং ম্যানেজার পূর্বের গোল (History) ও Undo অনুরোধ করতে পারবে। বন্ধ থাকলে কেউ কারোর গোল দেখতে পারবে না।',
    descriptionEn: "When ON, everyone (incl. Manager) sees active goals & habits, plus Managers can review deleted History & send Undo requests. When OFF, nobody sees anyone else's goals.",
    defaultEnabled: false,
  },
  {
    key: 'INCOME_VISIBILITY',
    titleBn: 'সবার মাসিক আয় দেখা (রিয়েল-টাইম)',
    titleEn: 'Shared Monthly Income (Real-Time)',
    descriptionBn: 'চালু করলে গ্রুপের সবাই (ম্যানেজার সহ) একে অপরের বর্তমান মাসিক আয় দেখতে পারবে। বন্ধ থাকলে কেউ কারোর আয় দেখতে পারবে না।',
    descriptionEn: "When ON, everyone in the group (incl. Manager) sees each other's current monthly income. When OFF, income is completely private.",
    defaultEnabled: false,
  },
];

export type FundDestination = 'PERSONAL_FUND' | 'SADAQAH_FUND';

export type RoutineDay =
  | 'SATURDAY'
  | 'SUNDAY'
  | 'MONDAY'
  | 'TUESDAY'
  | 'WEDNESDAY'
  | 'THURSDAY'
  | 'FRIDAY';

export interface RoutineDayMeta {
  key: RoutineDay;
  orderIndex: number;
  shortBn: string;
  shortEn: string;
  fullBn: string;
  fullEn: string;
  isoDayOfWeekValue: number;
}

export const ROUTINE_DAYS: RoutineDayMeta[] = [
  { key: 'SATURDAY', orderIndex: 0, shortBn: 'শনি', shortEn: 'Sat', fullBn: 'শনিবার', fullEn: 'Saturday', isoDayOfWeekValue: 6 },
  { key: 'SUNDAY', orderIndex: 1, shortBn: 'রবি', shortEn: 'Sun', fullBn: 'রবিবার', fullEn: 'Sunday', isoDayOfWeekValue: 7 },
  { key: 'MONDAY', orderIndex: 2, shortBn: 'সোম', shortEn: 'Mon', fullBn: 'সোমবার', fullEn: 'Monday', isoDayOfWeekValue: 1 },
  { key: 'TUESDAY', orderIndex: 3, shortBn: 'মঙ্গল', shortEn: 'Tue', fullBn: 'মঙ্গলবার', fullEn: 'Tuesday', isoDayOfWeekValue: 2 },
  { key: 'WEDNESDAY', orderIndex: 4, shortBn: 'বুধ', shortEn: 'Wed', fullBn: 'বুধবার', fullEn: 'Wednesday', isoDayOfWeekValue: 3 },
  { key: 'THURSDAY', orderIndex: 5, shortBn: 'বৃহঃ', shortEn: 'Thu', fullBn: 'বৃহস্পতিবার', fullEn: 'Thursday', isoDayOfWeekValue: 4 },
  { key: 'FRIDAY', orderIndex: 6, shortBn: 'শুক্র', shortEn: 'Fri', fullBn: 'শুক্রবার', fullEn: 'Friday', isoDayOfWeekValue: 5 },
];

export function routineDayFromIso(iso: string): RoutineDay {
  const idx = routineDayIndexFromIso(iso);
  return ROUTINE_DAYS[idx]?.key ?? 'SATURDAY';
}

export function getRoutineDayMeta(day: RoutineDay): RoutineDayMeta {
  return ROUTINE_DAYS.find((d) => d.key === day) ?? ROUTINE_DAYS[0];
}

export type ScheduleSlotType = 'FIXED_TIME' | 'ANYTIME_FLEXIBLE' | 'CONDITIONAL_OR_GAP';
export type DeletionTargetType = 'GOAL' | 'HABIT';
export type DeletionRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export const GOAL_UNIT_PRESETS: { unitBn: string; unitEn: string }[] = [
  { unitBn: 'টি', unitEn: 'Items' },
  { unitBn: 'ওয়াক্ত', unitEn: 'Waqt' },
  { unitBn: 'পৃষ্ঠা', unitEn: 'Pages' },
  { unitBn: 'মিনিট', unitEn: 'Minutes' },
  { unitBn: 'ঘণ্টা', unitEn: 'Hours' },
  { unitBn: 'ক্লাস/সেশন', unitEn: 'Sessions' },
  { unitBn: 'চ্যাপ্টার', unitEn: 'Chapters' },
  { unitBn: 'প্রবলেম', unitEn: 'Problems' },
  { unitBn: 'ফলোয়ার/সাবস্ক্রাইবার', unitEn: 'Followers' },
];

export interface UserProfile {
  id: string;
  fullName: string;
  email: string;
  avatarInitials: string;
  preferredLanguage: AppLanguage;
  covenantAccepted: boolean;
  privateMonthlyIncomeBdt: number;
  isSuperAdmin: boolean;
  trialStartDateIso?: string | null;
  trialEndDateIso?: string | null;
  programStartDateIso?: string | null;
}

export function isInTrialPeriod(profile: UserProfile | null, todayIso: string = todayLocalIso()): boolean {
  if (!profile?.trialStartDateIso || !profile?.trialEndDateIso) return false;
  if (!parseLocalDate(profile.trialStartDateIso) || !parseLocalDate(profile.trialEndDateIso)) return false;
  return compareIso(todayIso, profile.trialStartDateIso) >= 0 && compareIso(todayIso, profile.trialEndDateIso) <= 0;
}

export function personalCycleMonthIndex(profile: UserProfile | null, todayIso: string = todayLocalIso()): number {
  const ps = profile?.programStartDateIso;
  if (!ps || !parseLocalDate(ps)) {
    const p = parseLocalDate(todayIso);
    return p ? ((p.month - 1) % 6) + 1 : 1;
  }
  if (compareIso(todayIso, ps) < 0) return 1;
  const months = Math.max(0, yearMonthsBetween(ps, todayIso));
  return (months % 6) + 1;
}

export function effectiveScoringStartDate(
  profile: UserProfile | null,
  todayIso: string = todayLocalIso()
): string | null {
  if (!profile) return null;
  if (isInTrialPeriod(profile, todayIso)) return profile.trialStartDateIso ?? null;
  if (profile.programStartDateIso && compareIso(profile.programStartDateIso, todayIso) <= 0) {
    return profile.programStartDateIso;
  }
  return null;
}

export function scheduleBadgeLabel(
  profile: UserProfile | null,
  language: AppLanguage,
  todayIso: string = todayLocalIso()
): string {
  const isBn = language === 'bn';
  const ts = profile?.trialStartDateIso;
  const te = profile?.trialEndDateIso;
  if (ts && te && parseLocalDate(ts) && parseLocalDate(te) && compareIso(te, ts) >= 0) {
    const totalDays = Math.min(30, Math.max(1, daysBetweenIso(ts, te) + 1));
    if (compareIso(todayIso, ts) >= 0 && compareIso(todayIso, te) <= 0) {
      const left = Math.max(1, daysBetweenIso(todayIso, te) + 1);
      return isBn ? `ট্রায়াল (${left}/${totalDays} দিন)` : `Trial (${left}d/${totalDays}d)`;
    }
    if (compareIso(todayIso, ts) < 0) {
      const tp = parseLocalDate(ts)!;
      return isBn ? `ট্রায়াল: ${tp.day}/${tp.month} (${totalDays} দিন)` : `Trial ${tp.day}/${tp.month} (${totalDays}d)`;
    }
  }
  const ps = profile?.programStartDateIso;
  if (ps && parseLocalDate(ps)) {
    if (compareIso(todayIso, ps) < 0) {
      const pp = parseLocalDate(ps)!;
      return isBn ? `শুরু: ${pp.day}/${pp.month}` : `Starts ${pp.day}/${pp.month}`;
    }
    const mIdx = personalCycleMonthIndex(profile, todayIso);
    return isBn ? `মাস ${mIdx}/৬` : `Month ${mIdx}/6`;
  }
  return isBn ? 'ট্রায়াল সেট করুন' : 'Set Trial';
}

export interface SmartGoal {
  id: string;
  userId: string;
  groupId: string | null;
  parentGoalId: string | null;
  parentGoalTitle?: string | null;
  horizon: GoalHorizon;
  lifePriority: LifePriority;
  priorityRank: GoalPriorityRank;
  periodLabel: string;
  title: string;
  measurableMetric: string;
  targetValue: number;
  currentValue: number;
  unit: string;
  startDateIso: string;
  dueDateIso: string;
  whyImportant: string;
  deletedAtIso?: string | null;
  deletedByUserId?: string | null;
  deleteReason: string;
}

export function isGoalArchived(goal: SmartGoal): boolean {
  return Boolean(goal.deletedAtIso && goal.deletedAtIso.trim().length > 0);
}

export function goalExactPercent(goal: SmartGoal): number {
  if (goal.targetValue <= 0 || goal.currentValue <= 0) return 0;
  return Math.min(100, Math.max(0, (goal.currentValue * 100) / goal.targetValue));
}

export function goalProgressPercent(goal: SmartGoal): number {
  return Math.min(100, Math.max(0, Math.floor(goalExactPercent(goal) + 1e-9)));
}

export function formatGoalPercent(goal: SmartGoal): string {
  const exact = goalExactPercent(goal);
  if (exact <= 0) return '0%';
  if (exact >= 99.999) return '100%';
  if (exact < 1) return `${exact.toFixed(1)}%`;
  return `${Math.min(100, Math.floor(exact + 1e-9))}%`;
}

export interface DailyTask {
  id: string;
  userId: string;
  groupId: string | null;
  weeklyGoalId: string;
  weeklyGoalTitle: string;
  lifePriority: LifePriority;
  priorityRank: GoalPriorityRank;
  scheduledDateIso: string;
  title: string;
  isCompleted: boolean;
}

export interface Habit {
  id: string;
  userId: string;
  groupId: string | null;
  lifePriority: LifePriority;
  tier: HabitTier;
  title: string;
  targetDaysPerWeek: number;
  completedDaysThisWeek: boolean[]; // length 7, Sat..Fri
  scheduledDays: RoutineDay[];
  completedDates: string[];
  currentStreakDays: number;
  measurementMode: HabitMeasurementMode;
  dailyTargetValue: number;
  unit: string;
  dailyLoggedUnits: Record<string, number>;
}

export function isHabitMeasurable(habit: Habit): boolean {
  return habit.measurementMode === 'MEASURABLE' && habit.dailyTargetValue > 0;
}

export function habitEffectiveTargetDays(habit: Habit): number {
  return habit.scheduledDays.length > 0 ? habit.scheduledDays.length : habit.targetDaysPerWeek;
}

export function habitCompletedCountThisWeek(habit: Habit): number {
  if (habit.scheduledDays.length === 0) {
    return habit.completedDaysThisWeek.filter(Boolean).length;
  }
  return habit.scheduledDays.filter((day) => {
    const idx = getRoutineDayMeta(day).orderIndex;
    return Boolean(habit.completedDaysThisWeek[idx]);
  }).length;
}

export function habitIsCompletedOnDate(habit: Habit, dateIso: string, currentWeekStartIso?: string): boolean {
  if (isHabitMeasurable(habit) && Object.prototype.hasOwnProperty.call(habit.dailyLoggedUnits, dateIso)) {
    const logged = habit.dailyLoggedUnits[dateIso] ?? 0;
    return habit.dailyTargetValue > 0 && logged + 1e-9 >= habit.dailyTargetValue;
  }
  if (habit.completedDates.length > 0) {
    return habit.completedDates.includes(dateIso);
  }
  if (!parseLocalDate(dateIso)) return false;
  if (currentWeekStartIso) {
    const weekEnd = addDaysIso(currentWeekStartIso, 6);
    if (compareIso(dateIso, currentWeekStartIso) < 0 || compareIso(dateIso, weekEnd) > 0) {
      return false;
    }
  }
  const idx = routineDayIndexFromIso(dateIso);
  return Boolean(habit.completedDaysThisWeek[idx]);
}

export function habitLoggedUnitsOnDate(habit: Habit, dateIso: string, currentWeekStartIso?: string): number {
  if (Object.prototype.hasOwnProperty.call(habit.dailyLoggedUnits, dateIso)) {
    return Math.max(0, habit.dailyLoggedUnits[dateIso] ?? 0);
  }
  if (habitIsCompletedOnDate(habit, dateIso, currentWeekStartIso)) {
    return isHabitMeasurable(habit) ? habit.dailyTargetValue : 1;
  }
  return 0;
}

export function habitDailyScoreFraction(habit: Habit, dateIso: string, currentWeekStartIso?: string): number {
  if (!isHabitMeasurable(habit)) {
    return habitIsCompletedOnDate(habit, dateIso, currentWeekStartIso) ? 1 : 0;
  }
  const logged = habitLoggedUnitsOnDate(habit, dateIso, currentWeekStartIso);
  return habit.dailyTargetValue <= 0 ? 0 : Math.min(1, Math.max(0, logged / habit.dailyTargetValue));
}

export function habitDailyPercent(habit: Habit, dateIso: string, currentWeekStartIso?: string): number {
  return Math.min(100, Math.max(0, Math.round(habitDailyScoreFraction(habit, dateIso, currentWeekStartIso) * 100)));
}

export function habitElapsedScheduledDatesInWeek(
  habit: Habit,
  todayIso: string,
  effectiveStartDateIso?: string | null
): string[] {
  const daysSinceSat = routineDayIndexFromIso(todayIso);
  const weekSat = weekSaturdayIso(todayIso);
  const floorDate =
    effectiveStartDateIso &&
    compareIso(effectiveStartDateIso, weekSat) > 0 &&
    compareIso(effectiveStartDateIso, todayIso) <= 0
      ? effectiveStartDateIso
      : weekSat;
  const result: string[] = [];
  for (let offset = 0; offset <= daysSinceSat; offset++) {
    const d = addDaysIso(weekSat, offset);
    if (compareIso(d, floorDate) < 0) continue;
    const rd = routineDayFromIso(d);
    if (habit.scheduledDays.length === 0 || habit.scheduledDays.includes(rd)) {
      result.push(d);
    }
  }
  return result;
}

export function habitPaceScorePercent(
  habit: Habit,
  todayIso: string,
  effectiveStartDateIso?: string | null
): number {
  const weekSat = weekSaturdayIso(todayIso);
  const elapsed = habitElapsedScheduledDatesInWeek(habit, todayIso, effectiveStartDateIso);
  if (elapsed.length === 0) return 0;
  const sum = elapsed.reduce((acc, d) => acc + habitDailyScoreFraction(habit, d, weekSat), 0);
  return Math.min(100, Math.max(0, (sum * 100) / elapsed.length));
}

export function habitMonthlyProratedPercent(
  habit: Habit,
  todayIso: string,
  effectiveStartDateIso?: string | null
): number {
  const mFirst = monthStartIso(todayIso);
  const floorDate =
    effectiveStartDateIso &&
    compareIso(effectiveStartDateIso, mFirst) > 0 &&
    compareIso(effectiveStartDateIso, todayIso) <= 0
      ? effectiveStartDateIso
      : mFirst;
  const weekSat = weekSaturdayIso(todayIso);
  let cursor = floorDate;
  let scheduledCount = 0;
  let scoreSum = 0;
  while (compareIso(cursor, todayIso) <= 0) {
    const rd = routineDayFromIso(cursor);
    if (habit.scheduledDays.length === 0 || habit.scheduledDays.includes(rd)) {
      scheduledCount++;
      scoreSum += habitDailyScoreFraction(habit, cursor, weekSat);
    }
    cursor = addDaysIso(cursor, 1);
  }
  if (scheduledCount === 0) return 0;
  return Math.min(100, Math.max(0, (scoreSum * 100) / scheduledCount));
}

export function calculateHabitStreak(habit: Habit, todayIso: string = todayLocalIso()): number {
  const qualifying = new Set<string>(habit.completedDates);
  if (isHabitMeasurable(habit)) {
    for (const [dateIso, units] of Object.entries(habit.dailyLoggedUnits)) {
      if (habit.dailyTargetValue > 0 && units / habit.dailyTargetValue + 1e-9 >= 0.8) {
        qualifying.add(dateIso);
      }
    }
  }
  if (qualifying.size === 0) return 0;
  let streak = 0;
  for (let daysAgo = 0; daysAgo <= 365; daysAgo++) {
    const d = addDaysIso(todayIso, -daysAgo);
    const rd = routineDayFromIso(d);
    if (habit.scheduledDays.length > 0 && !habit.scheduledDays.includes(rd)) {
      continue;
    }
    if (qualifying.has(d)) {
      streak++;
    } else if (daysAgo === 0) {
      continue;
    } else {
      break;
    }
  }
  return streak;
}

export function formatHabitTargetLabel(habit: Habit, isBangla: boolean): string {
  if (!isHabitMeasurable(habit)) return '';
  const num = formatGoalNumber(habit.dailyTargetValue);
  const unit = habit.unit.trim() || (isBangla ? 'টি' : 'units');
  return isBangla ? `${num} ${unit}/দিন` : `${num} ${unit}/day`;
}

export interface GroupMember {
  id: string;
  groupId: string;
  subTeamId: string | null;
  userId: string;
  fullName: string;
  avatarInitials: string;
  role: MemberRole;
  status: MemberStatus;
  currentMonthCompletionPercent: number;
  weeklyCompletionPercent: number;
  goalCompletionPercent: number;
  habitCompletionPercent: number;
  featureOverrides: Partial<Record<UnlockableFeature, boolean>>;
  trialStartDateIso?: string | null;
  trialEndDateIso?: string | null;
  programStartDateIso?: string | null;
  visibleMonthlyIncomeBdt?: number | null;
}

export function memberCycleStatusLabel(
  member: GroupMember,
  isBangla: boolean,
  todayIso: string = todayLocalIso()
): string {
  const ts = member.trialStartDateIso;
  const te = member.trialEndDateIso;
  if (ts && te && parseLocalDate(ts) && parseLocalDate(te) && compareIso(todayIso, ts) >= 0 && compareIso(todayIso, te) <= 0) {
    const sp = parseLocalDate(ts)!;
    const ep = parseLocalDate(te)!;
    return isBangla ? `ট্রায়াল (${sp.day}–${ep.day})` : `Trial (${sp.day}–${ep.day})`;
  }
  const ps = member.programStartDateIso;
  if (ps && parseLocalDate(ps)) {
    if (compareIso(todayIso, ps) < 0) {
      const pp = parseLocalDate(ps)!;
      return isBangla ? `শুরু: ${pp.day}/${pp.month}` : `Starts ${pp.day}/${pp.month}`;
    }
    const mIdx = (Math.max(0, yearMonthsBetween(ps, todayIso)) % 6) + 1;
    return isBangla ? `মাস ${mIdx}/৬` : `Month ${mIdx}/6`;
  }
  return '';
}

export interface SubTeam {
  id: string;
  groupId: string;
  name: string;
  maxMembers: number;
  currentCaptainUserId: string | null;
  captainMonthKey: string;
}

export interface AccountabilityGroup {
  id: string;
  name: string;
  description: string;
  inviteCode: string;
  managerUserId: string;
  currentCycleNumber: number;
  cycleStartMonth: string;
  enabledFeatures: UnlockableFeature[];
  subTeams: SubTeam[];
  members: GroupMember[];
}

export function isUserGroupManager(
  group: AccountabilityGroup | null,
  userId: string | undefined,
  isSuperAdmin = false
): boolean {
  if (!group || !userId) return false;
  if (isSuperAdmin) return true;
  const row = group.members.find((m) => m.userId === userId);
  return row ? row.role === 'MANAGER' && row.status === 'ACTIVE' : group.managerUserId === userId;
}

export interface WeeklySubmission {
  id: string;
  groupId: string;
  subTeamId: string | null;
  memberId: string;
  memberName: string;
  memberInitials: string;
  weekLabel: string;
  weeklyTarget: string;
  completedSummary: string;
  completionPercentage: number;
  isTargetMet: boolean;
  whyNotMet: string;
  nextWeekImprovement: string;
  encouragementsCount: number;
  captainVerified: boolean;
  submittedAtIso?: string;
}

export interface MonthlyFundEntry {
  id: string;
  groupId: string;
  memberId: string;
  monthKey: string;
  monthNumberInCycle: number;
  isOpeningDeposit: boolean;
  completionPercentage: number;
  pledgeRatePercent: number;
  amountBdt: number;
  destination: FundDestination;
  paymentStatus: string;
}

export interface SadaqahDisbursement {
  id: string;
  groupId: string;
  monthKey: string;
  totalSadaqahBdt: number;
  welfareProjectTitle: string;
  receiptUrl?: string | null;
  creditedAchieverMemberIds: string[];
  publishedBy: string;
  publishedAtIso?: string;
}

export interface DeletionRequest {
  id: string;
  groupId: string;
  requesterUserId: string;
  requesterName: string;
  targetType: DeletionTargetType;
  targetId: string;
  targetTitle: string;
  targetMeta: string;
  reason: string;
  status: DeletionRequestStatus;
  createdDateIso: string;
}

export interface WeeklyScheduleSlot {
  id: string;
  userId: string;
  groupId: string | null;
  weeklyGoalId: string;
  title: string;
  slotType: ScheduleSlotType;
  timeLabel: string;
  daysOfWeek: RoutineDay[];
  priorityRank: GoalPriorityRank;
}

export interface DailyProgressLog {
  id: string;
  userId: string;
  groupId: string | null;
  scheduleSlotId: string | null;
  weeklyGoalId: string;
  logDateIso: string;
  makeupForDateIso: string | null;
  completedUnits: number;
  note: string;
}

export interface DailyTimeLog {
  userId: string;
  dateIso: string;
  plannedMinutes: number;
  actualMinutes: number;
  note: string;
}

export interface GoalRestoreRequest {
  id: string;
  groupId: string;
  goalId: string;
  goalTitle: string;
  goalHorizon: GoalHorizon;
  targetUserId: string;
  requestedByUserId: string;
  requestedByName: string;
  reason: string;
  status: string;
  createdAtIso: string;
  isIncoming: boolean;
}

export interface GroupInvitation {
  id: string;
  groupId: string;
  groupName: string;
  subTeamId: string | null;
  invitedUserId: string;
  invitedEmail: string;
  invitedUserName: string;
  invitedByUserId: string;
  invitedByName: string;
  status: string;
  isIncoming: boolean;
}

export interface GoalWeightedScoreSummary {
  primaryPercent: number;
  secondaryPercent: number;
  primaryCount: number;
  secondaryCount: number;
  weightedPercent: number;
}

export interface HabitWeightedScoreSummary {
  firstTierPercent: number;
  secondTierPercent: number;
  thirdTierPercent: number;
  firstCount: number;
  secondCount: number;
  thirdCount: number;
  weightedPercent: number;
}

export interface TimeTrackingSummary {
  dateIso: string;
  plannedMinutes: number;
  actualMinutes: number;
  completionPercent: number;
  note: string;
}

export interface GoalFlowProgressSummary {
  goalScore: GoalWeightedScoreSummary;
  habitScore: HabitWeightedScoreSummary;
  overallPercent: number;
  timeSummary: TimeTrackingSummary;
}

export interface FundCycleSummary {
  personalVaultBalanceBdt: number;
  forfeitedToSadaqahBdt: number;
  refundableSelfRewardBdt: number;
  isEligibleForFullRefund: boolean;
  entries: MonthlyFundEntry[];
}

export interface CascadeTargets {
  sixMonth: number;
  quarter: number;
  monthly: number;
  weekly: number;
}

export interface GoalQuotaStatus {
  primaryCascadeCount: number;
  secondaryCascadeCount: number;
  standaloneQuarterlyCount: number;
  standaloneWeeklyCount: number;
  standaloneMonthlyCount: number;
  totalActiveInitiatives: number;
  maxTotalInitiatives: number;
  maxPerPriorityCascade: number;
  maxStandaloneQuarterly: number;
  maxStandaloneWeekly: number;
  maxStandaloneMonthly: number;
}

export interface MemberInspectionSnapshot {
  member: GroupMember;
  goals: SmartGoal[];
  archivedGoals: SmartGoal[];
  habits: Habit[];
  progressLogs: DailyProgressLog[];
  monthlyReport: GoalFlowProgressSummary;
  canViewProgress: boolean;
  canViewHistory: boolean;
  canRequestUndo: boolean;
  pendingRestoreGoalIds: string[];
  visibleMonthlyIncomeBdt: number | null;
}

export interface AppReleaseInfo {
  id?: string;
  versionCode: number;
  versionName: string;
  changelogBn: string;
  changelogEn: string;
  downloadUrl: string;
  fileSizeMb?: number | null;
  isMandatory: boolean;
  minSupportedVersionCode: number;
}
