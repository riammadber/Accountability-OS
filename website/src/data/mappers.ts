import {
  getLifePriorityMeta,
  ROUTINE_DAYS,
  todayLocalIso,
  type AccountabilityGroup,
  type DailyProgressLog,
  type DailyTask,
  type DailyTimeLog,
  type DeletionRequest,
  type DeletionRequestStatus,
  type DeletionTargetType,
  type FundDestination,
  type GoalHorizon,
  type GoalPriorityRank,
  type GoalRestoreRequest,
  type GroupInvitation,
  type GroupMember,
  type Habit,
  type HabitMeasurementMode,
  type HabitTier,
  type MemberRole,
  type MemberStatus,
  type MonthlyFundEntry,
  type RoutineDay,
  type SadaqahDisbursement,
  type ScheduleSlotType,
  type SmartGoal,
  type SubTeam,
  type UnlockableFeature,
  type UserProfile,
  type WeeklyScheduleSlot,
  type WeeklySubmission,
} from '../domain';

export interface CloudSnapshotData {
  unchanged: boolean;
  fingerprint: string | null;
  profile: UserProfile | null;
  group: AccountabilityGroup | null;
  hasPendingJoin: boolean;
  goals: SmartGoal[];
  archivedGoals: SmartGoal[];
  progressLogs: DailyProgressLog[];
  scheduleSlots: WeeklyScheduleSlot[];
  habits: Habit[];
  dailyTasks: DailyTask[];
  timeLogs: DailyTimeLog[];
  deletionRequests: DeletionRequest[];
  weeklySubmissions: WeeklySubmission[];
  fundEntries: MonthlyFundEntry[];
  sadaqahDisbursements: SadaqahDisbursement[];
  incomingInvitations: GroupInvitation[];
  sentInvitations: GroupInvitation[];
  incomingRestoreRequests: GoalRestoreRequest[];
  sentRestoreRequests: GoalRestoreRequest[];
  memberIncomes: Record<string, number>;
}

const VALID_ROUTINE_DAY_SET = new Set<string>(ROUTINE_DAYS.map((d) => d.key));
const SHORT_EN_TO_ROUTINE: Record<string, RoutineDay> = {
  SAT: 'SATURDAY',
  SUN: 'SUNDAY',
  MON: 'MONDAY',
  TUE: 'TUESDAY',
  WED: 'WEDNESDAY',
  THU: 'THURSDAY',
  FRI: 'FRIDAY',
};

export function isValidUuid(value: string | null | undefined): boolean {
  if (!value) return false;
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value.trim());
}

export function generateUuid(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

export function makeInitials(fullName: string): string {
  const parts = fullName.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'GF';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[1][0]}`.toUpperCase();
}

export function mapRemoteProfile(row: Record<string, unknown> | null, privateIncomeBdt = 30000): UserProfile | null {
  if (!row || !row.id) return null;
  const fullName = String(row.full_name ?? '').trim() || 'Member';
  return {
    id: String(row.id),
    fullName,
    email: String(row.email ?? ''),
    avatarInitials: String(row.avatar_initials ?? makeInitials(fullName)),
    preferredLanguage: String(row.preferred_language ?? 'bn').toLowerCase() === 'en' ? 'en' : 'bn',
    covenantAccepted: Boolean(row.covenant_accepted_at ?? true),
    privateMonthlyIncomeBdt: Math.max(0, Math.round(privateIncomeBdt)),
    isSuperAdmin: Boolean(row.is_super_admin),
    trialStartDateIso: (row.trial_start_date as string | null) ?? null,
    trialEndDateIso: (row.trial_end_date as string | null) ?? null,
    programStartDateIso: (row.program_start_date as string | null) ?? null,
  };
}

export function mapRemoteGoal(row: Record<string, unknown>): SmartGoal {
  const targetValue = Number(row.target_value ?? 0);
  const currentValue = Number(row.current_value ?? 0);
  const unit = String(row.unit ?? '%');
  return {
    id: String(row.id),
    userId: String(row.user_id),
    groupId: (row.group_id as string | null) ?? null,
    parentGoalId: (row.parent_goal_id as string | null) ?? null,
    horizon: String(row.horizon ?? 'WEEKLY') as GoalHorizon,
    lifePriority: getLifePriorityMeta(String(row.life_priority ?? 'SPIRITUAL')).key,
    priorityRank:
      String(row.priority_rank ?? 'PRIMARY_MUST_DO') === 'SECONDARY_IMPORTANT'
        ? 'SECONDARY_IMPORTANT'
        : 'PRIMARY_MUST_DO',
    periodLabel: String(row.period_label ?? ''),
    title: String(row.title ?? ''),
    measurableMetric: String(row.measurable_metric ?? `${targetValue} ${unit}`),
    targetValue: Number.isFinite(targetValue) ? targetValue : 0,
    currentValue: Number.isFinite(currentValue) ? currentValue : 0,
    unit,
    startDateIso: String(row.start_date ?? ''),
    dueDateIso: String(row.due_date ?? ''),
    whyImportant: String(row.reflection_why_important ?? ''),
    deletedAtIso: (row.deleted_at as string | null) ?? null,
    deletedByUserId: (row.deleted_by as string | null) ?? null,
    deleteReason: String(row.delete_reason ?? ''),
  };
}

export function toRemoteGoalPayload(goal: SmartGoal, includeArchiveCols = true): Record<string, unknown> {
  const base: Record<string, unknown> = {
    id: goal.id,
    user_id: goal.userId,
    group_id: isValidUuid(goal.groupId) ? goal.groupId : null,
    parent_goal_id: isValidUuid(goal.parentGoalId) ? goal.parentGoalId : null,
    horizon: goal.horizon,
    life_priority: goal.lifePriority,
    priority_rank: goal.priorityRank,
    period_label: goal.periodLabel,
    title: goal.title,
    reflection_why_important: goal.whyImportant,
    measurable_metric: goal.measurableMetric,
    target_value: goal.targetValue,
    current_value: goal.currentValue,
    unit: goal.unit,
    start_date: goal.startDateIso || todayLocalIso(),
    due_date: goal.dueDateIso || null,
  };
  if (includeArchiveCols) {
    base.deleted_at = goal.deletedAtIso || null;
    base.deleted_by = isValidUuid(goal.deletedByUserId) ? goal.deletedByUserId : null;
    base.delete_reason = goal.deleteReason || '';
  }
  return base;
}

export function mapRemoteHabit(row: Record<string, unknown>): Habit {
  const daysRaw = String(row.completed_days_csv ?? 'false,false,false,false,false,false,false')
    .split(',')
    .map((s) => s.trim().toLowerCase() === 'true');
  while (daysRaw.length < 7) daysRaw.push(false);

  const schedRaw = String(row.scheduled_days_csv ?? '')
    .split(',')
    .map((s) => s.trim().toUpperCase())
    .filter((s) => VALID_ROUTINE_DAY_SET.has(s)) as RoutineDay[];
  const targetDays = Number(row.target_days_per_week ?? 7);
  const scheduledDays =
    schedRaw.length > 0
      ? schedRaw
      : ROUTINE_DAYS.slice(0, Math.min(7, Math.max(1, targetDays))).map((d) => d.key);

  const completedDates = String(row.completed_dates_csv ?? '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);

  let dailyLoggedUnits: Record<string, number> = {};
  const rawUnits = row.daily_logged_units_json;
  if (typeof rawUnits === 'string' && rawUnits.trim()) {
    try {
      const parsed = JSON.parse(rawUnits) as Record<string, unknown>;
      for (const [k, v] of Object.entries(parsed)) {
        const n = Number(v);
        if (Number.isFinite(n)) dailyLoggedUnits[k] = n;
      }
    } catch {
      dailyLoggedUnits = {};
    }
  } else if (rawUnits && typeof rawUnits === 'object') {
    for (const [k, v] of Object.entries(rawUnits as Record<string, unknown>)) {
      const n = Number(v);
      if (Number.isFinite(n)) dailyLoggedUnits[k] = n;
    }
  }

  return {
    id: String(row.id),
    userId: String(row.user_id),
    groupId: (row.group_id as string | null) ?? null,
    lifePriority: getLifePriorityMeta(String(row.life_priority ?? 'SPIRITUAL')).key,
    tier: String(row.tier ?? 'FIRST_MUST_DO') as HabitTier,
    title: String(row.title ?? ''),
    targetDaysPerWeek: Number.isFinite(targetDays) ? targetDays : scheduledDays.length,
    completedDaysThisWeek: daysRaw.slice(0, 7),
    scheduledDays,
    completedDates,
    currentStreakDays: Number(row.current_streak_days ?? 0),
    measurementMode:
      String(row.measurement_mode ?? 'CHECKBOX').toUpperCase() === 'MEASURABLE'
        ? ('MEASURABLE' as HabitMeasurementMode)
        : ('CHECKBOX' as HabitMeasurementMode),
    dailyTargetValue: Number(row.daily_target_value ?? 1) > 0 ? Number(row.daily_target_value ?? 1) : 1,
    unit: String(row.unit ?? ''),
    dailyLoggedUnits,
  };
}

export function toRemoteHabitPayload(habit: Habit): Record<string, unknown> {
  return {
    id: habit.id,
    user_id: habit.userId,
    group_id: isValidUuid(habit.groupId) ? habit.groupId : null,
    life_priority: habit.lifePriority,
    tier: habit.tier,
    title: habit.title,
    target_days_per_week: habit.scheduledDays.length || habit.targetDaysPerWeek,
    completed_days_csv: habit.completedDaysThisWeek.slice(0, 7).join(','),
    scheduled_days_csv: habit.scheduledDays.join(','),
    completed_dates_csv: [...new Set(habit.completedDates)].sort().join(','),
    current_streak_days: habit.currentStreakDays,
    measurement_mode: habit.measurementMode,
    daily_target_value: habit.dailyTargetValue > 0 ? habit.dailyTargetValue : 1,
    unit: habit.unit,
    daily_logged_units_json: JSON.stringify(habit.dailyLoggedUnits),
  };
}

export function mapRemoteDailyTask(row: Record<string, unknown>, goalTitleMap: Map<string, string>): DailyTask {
  const wgId = String(row.weekly_goal_id ?? '');
  return {
    id: String(row.id),
    userId: String(row.user_id),
    groupId: (row.group_id as string | null) ?? null,
    weeklyGoalId: wgId,
    weeklyGoalTitle: goalTitleMap.get(wgId) ?? '',
    lifePriority: 'SPIRITUAL',
    priorityRank:
      String(row.priority_rank ?? 'PRIMARY_MUST_DO') === 'SECONDARY_IMPORTANT'
        ? 'SECONDARY_IMPORTANT'
        : 'PRIMARY_MUST_DO',
    scheduledDateIso: String(row.scheduled_date ?? todayLocalIso()),
    title: String(row.title ?? ''),
    isCompleted: Boolean(row.is_completed),
  };
}

export function mapRemoteProgressLog(row: Record<string, unknown>): DailyProgressLog {
  return {
    id: String(row.id),
    userId: String(row.user_id),
    groupId: (row.group_id as string | null) ?? null,
    scheduleSlotId: (row.schedule_slot_id as string | null) ?? null,
    weeklyGoalId: String(row.weekly_goal_id ?? ''),
    logDateIso: String(row.log_date ?? ''),
    makeupForDateIso: (row.makeup_for_date as string | null) ?? null,
    completedUnits: Number(row.completed_units ?? 0),
    note: String(row.note ?? ''),
  };
}

export function mapRemoteScheduleSlot(row: Record<string, unknown>): WeeklyScheduleSlot {
  const rawDays = Array.isArray(row.days_of_week) ? row.days_of_week : [];
  const days = rawDays
    .map((d) => {
      const u = String(d).trim().toUpperCase();
      return SHORT_EN_TO_ROUTINE[u] ?? (VALID_ROUTINE_DAY_SET.has(u) ? (u as RoutineDay) : null);
    })
    .filter(Boolean) as RoutineDay[];
  return {
    id: String(row.id),
    userId: String(row.user_id),
    groupId: (row.group_id as string | null) ?? null,
    weeklyGoalId: String(row.weekly_goal_id ?? ''),
    title: String(row.title ?? ''),
    slotType: String(row.slot_type ?? 'FIXED_TIME') as ScheduleSlotType,
    timeLabel: String(row.time_label ?? ''),
    daysOfWeek: days,
    priorityRank:
      String(row.priority_rank ?? 'PRIMARY_MUST_DO') === 'SECONDARY_IMPORTANT'
        ? 'SECONDARY_IMPORTANT'
        : 'PRIMARY_MUST_DO',
  };
}

export function mapRemoteTimeLog(row: Record<string, unknown>): DailyTimeLog {
  return {
    userId: String(row.user_id ?? ''),
    dateIso: String(row.date_iso ?? ''),
    plannedMinutes: Number(row.planned_minutes ?? 0),
    actualMinutes: Number(row.actual_minutes ?? 0),
    note: String(row.note ?? ''),
  };
}

export function mapRemoteDeletionRequest(row: Record<string, unknown>): DeletionRequest {
  return {
    id: String(row.id),
    groupId: String(row.group_id),
    requesterUserId: String(row.requester_user_id),
    requesterName: String(row.requester_name ?? ''),
    targetType: String(row.target_type ?? 'GOAL') as DeletionTargetType,
    targetId: String(row.target_id),
    targetTitle: String(row.target_title ?? ''),
    targetMeta: String(row.target_meta ?? ''),
    reason: String(row.reason ?? ''),
    status: String(row.status ?? 'PENDING') as DeletionRequestStatus,
    createdDateIso: String(row.created_date_iso ?? ''),
  };
}

export function mapRemoteMember(
  row: Record<string, unknown>,
  overrideMap: Map<string, Partial<Record<UnlockableFeature, boolean>>>,
  incomeMap: Record<string, number>
): GroupMember {
  const id = String(row.id);
  const userId = String(row.user_id);
  const fullName = String(row.full_name ?? '').trim() || 'Member';
  return {
    id,
    groupId: String(row.group_id),
    subTeamId: (row.sub_team_id as string | null) ?? null,
    userId,
    fullName,
    avatarInitials: String(row.avatar_initials ?? makeInitials(fullName)),
    role: String(row.role ?? 'MEMBER') as MemberRole,
    status: String(row.status ?? 'ACTIVE') as MemberStatus,
    currentMonthCompletionPercent: Number(row.monthly_completion_percent ?? 0),
    weeklyCompletionPercent: Number(row.weekly_completion_percent ?? 0),
    goalCompletionPercent: Number(row.goal_completion_percent ?? 0),
    habitCompletionPercent: Number(row.habit_completion_percent ?? 0),
    featureOverrides: overrideMap.get(id) ?? {},
    trialStartDateIso: (row.trial_start_date as string | null) ?? null,
    trialEndDateIso: (row.trial_end_date as string | null) ?? null,
    programStartDateIso: (row.program_start_date as string | null) ?? null,
    visibleMonthlyIncomeBdt: Object.prototype.hasOwnProperty.call(incomeMap, userId) ? incomeMap[userId] : null,
  };
}

export function mapRemoteSubTeam(row: Record<string, unknown>): SubTeam {
  return {
    id: String(row.id),
    groupId: String(row.group_id),
    name: String(row.name ?? 'Main Squad'),
    maxMembers: Number(row.max_members ?? 9999),
    currentCaptainUserId: (row.current_captain_user_id as string | null) ?? null,
    captainMonthKey: String(row.captain_month_key ?? ''),
  };
}

export function mapRemoteSubmission(
  row: Record<string, unknown>,
  membersById: Map<string, GroupMember>
): WeeklySubmission {
  const memberId = String(row.group_member_id);
  const member = membersById.get(memberId);
  return {
    id: String(row.id),
    groupId: String(row.group_id),
    subTeamId: (row.sub_team_id as string | null) ?? null,
    memberId,
    memberName: member?.fullName ?? 'Member',
    memberInitials: member?.avatarInitials ?? 'MB',
    weekLabel: String(row.week_label ?? ''),
    weeklyTarget: String(row.weekly_target ?? ''),
    completedSummary: String(row.completed_summary ?? ''),
    completionPercentage: Number(row.completion_percentage ?? 0),
    isTargetMet: Boolean(row.is_target_met),
    whyNotMet: String(row.why_not_met ?? ''),
    nextWeekImprovement: String(row.next_week_improvement ?? ''),
    encouragementsCount: Number(row.encouragements_count ?? 0),
    captainVerified: Boolean(row.captain_verified),
    submittedAtIso: (row.submitted_at as string | undefined) ?? undefined,
  };
}

export function mapRemoteFundEntry(row: Record<string, unknown>): MonthlyFundEntry {
  return {
    id: String(row.id),
    groupId: String(row.group_id),
    memberId: String(row.group_member_id),
    monthKey: String(row.month_key ?? ''),
    monthNumberInCycle: Number(row.month_number_in_cycle ?? 1),
    isOpeningDeposit: Boolean(row.is_opening_deposit),
    completionPercentage: Number(row.completion_percentage ?? 0),
    pledgeRatePercent: Number(row.pledge_rate_percent ?? 10),
    amountBdt: Math.round(Number(row.amount_bdt ?? 0)),
    destination: (String(row.destination ?? 'PERSONAL_FUND') === 'SADAQAH_FUND'
      ? 'SADAQAH_FUND'
      : 'PERSONAL_FUND') as FundDestination,
    paymentStatus: String(row.payment_status ?? 'PAID'),
  };
}

export function mapRemoteSadaqah(row: Record<string, unknown>): SadaqahDisbursement {
  return {
    id: String(row.id),
    groupId: String(row.group_id),
    monthKey: String(row.month_key ?? ''),
    totalSadaqahBdt: Math.round(Number(row.total_sadaqah_bdt ?? 0)),
    welfareProjectTitle: String(row.welfare_project_title ?? ''),
    receiptUrl: (row.receipt_url as string | null) ?? null,
    creditedAchieverMemberIds: Array.isArray(row.credited_achiever_member_ids)
      ? row.credited_achiever_member_ids.map(String)
      : [],
    publishedBy: String(row.published_by ?? ''),
    publishedAtIso: (row.published_at as string | undefined) ?? undefined,
  };
}

export function mapRemoteInvitation(row: Record<string, unknown>, isIncoming: boolean): GroupInvitation {
  return {
    id: String(row.id),
    groupId: String(row.group_id),
    groupName: String(row.group_name ?? ''),
    subTeamId: (row.sub_team_id as string | null) ?? null,
    invitedUserId: String(row.invited_user_id ?? ''),
    invitedEmail: String(row.invited_email ?? ''),
    invitedUserName: String(row.invited_user_name ?? ''),
    invitedByUserId: String(row.invited_by_user_id ?? ''),
    invitedByName: String(row.invited_by_name ?? ''),
    status: String(row.status ?? 'PENDING'),
    isIncoming,
  };
}

export function mapRemoteRestoreRequest(row: Record<string, unknown>, isIncoming: boolean): GoalRestoreRequest {
  return {
    id: String(row.id),
    groupId: String(row.group_id),
    goalId: String(row.goal_id),
    goalTitle: String(row.goal_title ?? ''),
    goalHorizon: String(row.goal_horizon ?? 'WEEKLY') as GoalHorizon,
    targetUserId: String(row.target_user_id ?? ''),
    requestedByUserId: String(row.requested_by_user_id ?? ''),
    requestedByName: String(row.requested_by_name ?? ''),
    reason: String(row.reason ?? ''),
    status: String(row.status ?? 'PENDING'),
    createdAtIso: String(row.created_at ?? ''),
    isIncoming,
  };
}

export function mapSnapshotEnvelope(raw: Record<string, unknown>): CloudSnapshotData {
  if (raw.unchanged === true) {
    return {
      unchanged: true,
      fingerprint: (raw.fingerprint as string | null) ?? null,
      profile: null,
      group: null,
      hasPendingJoin: false,
      goals: [],
      archivedGoals: [],
      progressLogs: [],
      scheduleSlots: [],
      habits: [],
      dailyTasks: [],
      timeLogs: [],
      deletionRequests: [],
      weeklySubmissions: [],
      fundEntries: [],
      sadaqahDisbursements: [],
      incomingInvitations: [],
      sentInvitations: [],
      incomingRestoreRequests: [],
      sentRestoreRequests: [],
      memberIncomes: {},
    };
  }

  const incomeMap: Record<string, number> = {};
  if (Array.isArray(raw.member_incomes)) {
    for (const item of raw.member_incomes as Record<string, unknown>[]) {
      if (item.user_id) {
        incomeMap[String(item.user_id)] = Math.round(Number(item.monthly_income_bdt ?? 0));
      }
    }
  }

  const privateFinance = raw.my_private_finance as Record<string, unknown> | null;
  const myIncome = privateFinance ? Number(privateFinance.monthly_income_bdt ?? 30000) : 30000;
  const profile = mapRemoteProfile((raw.profile as Record<string, unknown> | null) ?? null, myIncome);

  const overrideMap = new Map<string, Partial<Record<UnlockableFeature, boolean>>>();
  if (Array.isArray(raw.feature_overrides)) {
    for (const fo of raw.feature_overrides as Record<string, unknown>[]) {
      const mId = String(fo.group_member_id ?? '');
      const fKey = String(fo.feature_key ?? '') as UnlockableFeature;
      if (!mId || !fKey) continue;
      const existing = overrideMap.get(mId) ?? {};
      existing[fKey] = Boolean(fo.is_unlocked);
      overrideMap.set(mId, existing);
    }
  }

  const rawMembers = Array.isArray(raw.members) ? (raw.members as Record<string, unknown>[]) : [];
  const members = rawMembers.map((m) => mapRemoteMember(m, overrideMap, incomeMap));
  const membersById = new Map(members.map((m) => [m.id, m]));

  const rawGroup = raw.group as Record<string, unknown> | null;
  const group: AccountabilityGroup | null = rawGroup
    ? {
        id: String(rawGroup.id),
        name: String(rawGroup.name ?? ''),
        description: String(rawGroup.description ?? ''),
        inviteCode: String(rawGroup.invite_code ?? ''),
        managerUserId: String(rawGroup.manager_id ?? ''),
        currentCycleNumber: Number(rawGroup.current_cycle_number ?? 1),
        cycleStartMonth: String(rawGroup.cycle_start_month ?? ''),
        enabledFeatures: Array.isArray(rawGroup.enabled_features)
          ? (rawGroup.enabled_features.map(String) as UnlockableFeature[])
          : [],
        subTeams: Array.isArray(raw.sub_teams)
          ? (raw.sub_teams as Record<string, unknown>[]).map(mapRemoteSubTeam)
          : [],
        members,
      }
    : null;

  const allGoals = (Array.isArray(raw.my_goals) ? (raw.my_goals as Record<string, unknown>[]) : []).map(
    mapRemoteGoal
  );
  const goals = allGoals.filter((g) => !g.deletedAtIso);
  const archivedGoals = allGoals.filter((g) => Boolean(g.deletedAtIso));
  const goalTitleMap = new Map(allGoals.map((g) => [g.id, g.title]));

  return {
    unchanged: false,
    fingerprint: (raw.fingerprint as string | null) ?? null,
    profile,
    group,
    hasPendingJoin: Boolean(raw.has_pending_join),
    goals,
    archivedGoals,
    progressLogs: (Array.isArray(raw.my_progress_logs)
      ? (raw.my_progress_logs as Record<string, unknown>[])
      : []
    ).map(mapRemoteProgressLog),
    scheduleSlots: (Array.isArray(raw.my_schedule_slots)
      ? (raw.my_schedule_slots as Record<string, unknown>[])
      : []
    ).map(mapRemoteScheduleSlot),
    habits: (Array.isArray(raw.my_habits) ? (raw.my_habits as Record<string, unknown>[]) : []).map(
      mapRemoteHabit
    ),
    dailyTasks: (Array.isArray(raw.my_daily_tasks)
      ? (raw.my_daily_tasks as Record<string, unknown>[])
      : []
    ).map((t) => mapRemoteDailyTask(t, goalTitleMap)),
    timeLogs: (Array.isArray(raw.my_time_logs) ? (raw.my_time_logs as Record<string, unknown>[]) : []).map(
      mapRemoteTimeLog
    ),
    deletionRequests: (Array.isArray(raw.deletion_requests)
      ? (raw.deletion_requests as Record<string, unknown>[])
      : []
    ).map(mapRemoteDeletionRequest),
    weeklySubmissions: (Array.isArray(raw.weekly_submissions)
      ? (raw.weekly_submissions as Record<string, unknown>[])
      : []
    ).map((ws) => mapRemoteSubmission(ws, membersById)),
    fundEntries: (Array.isArray(raw.my_fund_entries)
      ? (raw.my_fund_entries as Record<string, unknown>[])
      : []
    ).map(mapRemoteFundEntry),
    sadaqahDisbursements: (Array.isArray(raw.sadaqah_disbursements)
      ? (raw.sadaqah_disbursements as Record<string, unknown>[])
      : []
    ).map(mapRemoteSadaqah),
    incomingInvitations: (Array.isArray(raw.incoming_invitations)
      ? (raw.incoming_invitations as Record<string, unknown>[])
      : []
    ).map((i) => mapRemoteInvitation(i, true)),
    sentInvitations: (Array.isArray(raw.sent_invitations)
      ? (raw.sent_invitations as Record<string, unknown>[])
      : []
    ).map((i) => mapRemoteInvitation(i, false)),
    incomingRestoreRequests: (Array.isArray(raw.incoming_restore_requests)
      ? (raw.incoming_restore_requests as Record<string, unknown>[])
      : []
    ).map((r) => mapRemoteRestoreRequest(r, true)),
    sentRestoreRequests: (Array.isArray(raw.sent_restore_requests)
      ? (raw.sent_restore_requests as Record<string, unknown>[])
      : []
    ).map((r) => mapRemoteRestoreRequest(r, false)),
    memberIncomes: incomeMap,
  };
}
