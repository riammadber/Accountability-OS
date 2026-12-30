import {
  computeRolledUpGoals,
  evaluateMonthlyMemberReport,
  isFeatureUnlocked,
  isGoalArchived,
  todayLocalIso,
  type AccountabilityGroup,
  type AppLanguage,
  type AppReleaseInfo,
  type DailyProgressLog,
  type DailyTask,
  type DailyTimeLog,
  type DeletionRequest,
  type GroupMember,
  type Habit,
  type MemberInspectionSnapshot,
  type MonthlyFundEntry,
  type SadaqahDisbursement,
  type SmartGoal,
  type UnlockableFeature,
  type WeeklyScheduleSlot,
  type WeeklySubmission,
} from '../domain';
import {
  isValidUuid,
  makeInitials,
  mapRemoteGoal,
  mapRemoteHabit,
  mapRemoteProgressLog,
  mapSnapshotEnvelope,
  toRemoteGoalPayload,
  toRemoteHabitPayload,
  type CloudSnapshotData,
} from './mappers';
import { supabase } from './supabaseClient';

function requireClient() {
  if (!supabase) throw new Error('Supabase is not configured. Check VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY.');
  return supabase;
}

function isMissingArchiveColsError(err: unknown): boolean {
  const msg = String((err as { message?: string })?.message ?? err ?? '').toLowerCase();
  return (
    msg.includes('pgrst204') ||
    msg.includes('deleted_at') ||
    msg.includes('deleted_by') ||
    msg.includes('delete_reason') ||
    (msg.includes('column') && msg.includes('does not exist'))
  );
}

// ============================================================================
// Auth
// ============================================================================

export async function signUpWithEmailPassword(
  fullName: string,
  email: string,
  password: string
): Promise<{ sessionActive: boolean }> {
  const client = requireClient();
  const cleanName = fullName.trim().slice(0, 100);
  const cleanEmail = email.trim().toLowerCase();
  if (cleanName.length < 2) throw new Error('অনুগ্রহ করে পূর্ণ নাম লিখুন।');
  if (password.length < 6) throw new Error('পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।');

  const redirectTo = `${window.location.origin}/auth-callback`;
  const { data, error } = await client.auth.signUp({
    email: cleanEmail,
    password,
    options: {
      emailRedirectTo: redirectTo,
      data: { full_name: cleanName },
    },
  });
  if (error) throw error;

  if (data.session?.user) {
    await upsertProfile(data.session.user.id, cleanName, cleanEmail);
    return { sessionActive: true };
  }
  return { sessionActive: false };
}

export async function resendSignUpVerification(email: string): Promise<void> {
  const client = requireClient();
  const cleanEmail = email.trim().toLowerCase();
  const { error } = await client.auth.resend({
    type: 'signup',
    email: cleanEmail,
    options: { emailRedirectTo: `${window.location.origin}/auth-callback` },
  });
  if (error) throw error;
}

export async function signInWithPassword(email: string, password: string): Promise<string> {
  const client = requireClient();
  const { data, error } = await client.auth.signInWithPassword({
    email: email.trim().toLowerCase(),
    password,
  });
  if (error) throw error;
  if (!data.user) throw new Error('Login failed');
  return data.user.id;
}

export async function sendPasswordReset(email: string): Promise<void> {
  const client = requireClient();
  const { error } = await client.auth.resetPasswordForEmail(email.trim().toLowerCase(), {
    redirectTo: `${window.location.origin}/reset-password`,
  });
  if (error) throw error;
}

export async function updatePasswordForSession(newPassword: string): Promise<void> {
  const client = requireClient();
  if (newPassword.length < 6) throw new Error('পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।');
  const { error } = await client.auth.updateUser({ password: newPassword });
  if (error) throw error;
}

export async function signOutCloud(): Promise<void> {
  if (!supabase) return;
  await supabase.auth.signOut();
}

export async function upsertProfile(userId: string, fullName: string, email: string): Promise<void> {
  const client = requireClient();
  const cleanName = fullName.trim() || email.split('@')[0] || 'Member';
  const { error } = await client.from('profiles').upsert({
    id: userId,
    full_name: cleanName,
    email: email.trim().toLowerCase(),
    avatar_initials: makeInitials(cleanName),
  });
  if (error) throw error;
}

export async function updateProfileLanguage(userId: string, lang: AppLanguage): Promise<void> {
  if (!supabase || !isValidUuid(userId)) return;
  await supabase.from('profiles').update({ preferred_language: lang }).eq('id', userId);
}

// ============================================================================
// Snapshot Pull (1-RPC fast path + fallback)
// ============================================================================

export async function pullCloudSnapshot(
  userId: string,
  knownFingerprint: string | null = null
): Promise<CloudSnapshotData> {
  const client = requireClient();
  const { data, error } = await client.rpc('pull_cloud_snapshot', {
    p_known_fingerprint: knownFingerprint || null,
  });

  if (!error && data && typeof data === 'object') {
    return mapSnapshotEnvelope(data as Record<string, unknown>);
  }

  // Fallback parallel queries if Migration 012+ RPC isn't available yet
  const [profileRes, membershipsRes, goalsRes, logsRes, slotsRes, habitsRes, tasksRes, timeRes, finRes] =
    await Promise.all([
      client.from('profiles').select('*').eq('id', userId).maybeSingle(),
      client.from('group_members').select('*').eq('user_id', userId),
      client.from('goals').select('*').eq('user_id', userId),
      client.from('daily_progress_logs').select('*').eq('user_id', userId),
      client.from('weekly_schedule_slots').select('*').eq('user_id', userId),
      client.from('habits').select('*').eq('user_id', userId),
      client.from('daily_tasks').select('*').eq('user_id', userId),
      client.from('daily_time_logs').select('*').eq('user_id', userId),
      client.from('member_private_finances').select('*').eq('user_id', userId).maybeSingle(),
    ]);

  const myMemberships = (membershipsRes.data ?? []) as Record<string, unknown>[];
  const activeMembership = myMemberships.find((m) => m.status === 'ACTIVE');
  const activeGroupId = activeMembership ? String(activeMembership.group_id) : null;
  const activeMemberId = activeMembership ? String(activeMembership.id) : null;
  const hasPendingJoin = !activeMembership && myMemberships.some((m) => m.status === 'PENDING_APPROVAL');

  let group: Record<string, unknown> | null = null;
  let subTeams: Record<string, unknown>[] = [];
  let members: Record<string, unknown>[] = [];
  let overrides: Record<string, unknown>[] = [];
  let deletions: Record<string, unknown>[] = [];
  let submissions: Record<string, unknown>[] = [];
  let fundEntries: Record<string, unknown>[] = [];
  let sadaqah: Record<string, unknown>[] = [];

  if (activeGroupId) {
    const [gR, stR, mR, oR, dR, sR, fR, sqR] = await Promise.all([
      client.from('groups').select('*').eq('id', activeGroupId).maybeSingle(),
      client.from('sub_teams').select('*').eq('group_id', activeGroupId),
      client.from('group_members').select('*').eq('group_id', activeGroupId),
      client.from('member_feature_overrides').select('*'),
      client.from('deletion_requests').select('*').eq('group_id', activeGroupId),
      client.from('weekly_submissions').select('*').eq('group_id', activeGroupId),
      activeMemberId
        ? client.from('monthly_fund_entries').select('*').eq('group_member_id', activeMemberId)
        : Promise.resolve({ data: [] }),
      client.from('sadaqah_disbursements').select('*').eq('group_id', activeGroupId),
    ]);
    group = (gR.data as Record<string, unknown> | null) ?? null;
    subTeams = (stR.data ?? []) as Record<string, unknown>[];
    members = (mR.data ?? []) as Record<string, unknown>[];
    overrides = (oR.data ?? []) as Record<string, unknown>[];
    deletions = (dR.data ?? []) as Record<string, unknown>[];
    submissions = (sR.data ?? []) as Record<string, unknown>[];
    fundEntries = (fR.data ?? []) as Record<string, unknown>[];
    sadaqah = (sqR.data ?? []) as Record<string, unknown>[];
  }

  return mapSnapshotEnvelope({
    unchanged: false,
    fingerprint: null,
    profile: profileRes.data,
    group,
    has_pending_join: hasPendingJoin,
    sub_teams: subTeams,
    members,
    feature_overrides: overrides,
    my_goals: goalsRes.data ?? [],
    my_progress_logs: logsRes.data ?? [],
    my_schedule_slots: slotsRes.data ?? [],
    my_habits: habitsRes.data ?? [],
    my_daily_tasks: tasksRes.data ?? [],
    my_time_logs: timeRes.data ?? [],
    my_private_finance: finRes.data,
    deletion_requests: deletions,
    weekly_submissions: submissions,
    my_fund_entries: fundEntries,
    sadaqah_disbursements: sadaqah,
    incoming_invitations: [],
    sent_invitations: [],
    incoming_restore_requests: [],
    sent_restore_requests: [],
    member_incomes: [],
  });
}

// ============================================================================
// Entity Upserts & Deletes
// ============================================================================

export async function upsertGoals(goals: SmartGoal[]): Promise<void> {
  if (!supabase || goals.length === 0) return;
  const { error } = await supabase.from('goals').upsert(goals.map((g) => toRemoteGoalPayload(g, true)));
  if (error) {
    if (isMissingArchiveColsError(error)) {
      const fb = await supabase.from('goals').upsert(goals.map((g) => toRemoteGoalPayload(g, false)));
      if (fb.error) throw fb.error;
    } else {
      throw error;
    }
  }
}

export async function upsertHabit(habit: Habit): Promise<void> {
  if (!supabase) return;
  const { error } = await supabase.from('habits').upsert(toRemoteHabitPayload(habit));
  if (error) throw error;
}

export async function upsertDailyTask(task: DailyTask): Promise<void> {
  if (!supabase) return;
  const { error } = await supabase.from('daily_tasks').upsert({
    id: task.id,
    user_id: task.userId,
    group_id: isValidUuid(task.groupId) ? task.groupId : null,
    weekly_goal_id: isValidUuid(task.weeklyGoalId) ? task.weeklyGoalId : null,
    scheduled_date: task.scheduledDateIso,
    title: task.title,
    priority_rank: task.priorityRank,
    is_completed: task.isCompleted,
  });
  if (error) throw error;
}

export async function deleteDailyTask(taskId: string): Promise<void> {
  if (!supabase || !isValidUuid(taskId)) return;
  const { error } = await supabase.from('daily_tasks').delete().eq('id', taskId);
  if (error) throw error;
}

export async function upsertDailyTimeLog(log: DailyTimeLog): Promise<void> {
  if (!supabase) return;
  const { error } = await supabase.from('daily_time_logs').upsert({
    user_id: log.userId,
    date_iso: log.dateIso,
    planned_minutes: log.plannedMinutes,
    actual_minutes: log.actualMinutes,
    note: log.note,
  });
  if (error) throw error;
}

export async function upsertPrivateIncome(userId: string, incomeBdt: number): Promise<void> {
  if (!supabase) return;
  const { error } = await supabase.from('member_private_finances').upsert({
    user_id: userId,
    monthly_income_bdt: Math.max(0, incomeBdt),
  });
  if (error) throw error;
}

export async function upsertScheduleSlot(slot: WeeklyScheduleSlot): Promise<void> {
  if (!supabase) return;
  const dayShorts: Record<string, string> = {
    SATURDAY: 'SAT',
    SUNDAY: 'SUN',
    MONDAY: 'MON',
    TUESDAY: 'TUE',
    WEDNESDAY: 'WED',
    THURSDAY: 'THU',
    FRIDAY: 'FRI',
  };
  const { error } = await supabase.from('weekly_schedule_slots').upsert({
    id: slot.id,
    user_id: slot.userId,
    group_id: isValidUuid(slot.groupId) ? slot.groupId : null,
    weekly_goal_id: isValidUuid(slot.weeklyGoalId) ? slot.weeklyGoalId : null,
    title: slot.title,
    slot_type: slot.slotType,
    time_label: slot.timeLabel,
    days_of_week: slot.daysOfWeek.map((d) => dayShorts[d] ?? 'SAT'),
    priority_rank: slot.priorityRank,
  });
  if (error) throw error;
}

export async function deleteScheduleSlot(slotId: string): Promise<void> {
  if (!supabase || !isValidUuid(slotId)) return;
  const { error } = await supabase.from('weekly_schedule_slots').delete().eq('id', slotId);
  if (error) throw error;
}

export async function upsertProgressLogs(logs: DailyProgressLog[]): Promise<void> {
  if (!supabase || logs.length === 0) return;
  const { error } = await supabase.from('daily_progress_logs').upsert(
    logs.map((l) => ({
      id: l.id,
      user_id: l.userId,
      group_id: isValidUuid(l.groupId) ? l.groupId : null,
      schedule_slot_id: isValidUuid(l.scheduleSlotId) ? l.scheduleSlotId : null,
      weekly_goal_id: l.weeklyGoalId,
      log_date: l.logDateIso,
      makeup_for_date: l.makeupForDateIso,
      completed_units: l.completedUnits,
      note: l.note,
    }))
  );
  if (error) throw error;
}

export async function deleteProgressLogsForGoalDate(weeklyGoalId: string, dateIso: string): Promise<void> {
  if (!supabase || !isValidUuid(weeklyGoalId)) return;
  await supabase.from('daily_progress_logs').delete().eq('weekly_goal_id', weeklyGoalId).eq('log_date', dateIso);
  await supabase.from('daily_progress_logs').delete().eq('weekly_goal_id', weeklyGoalId).eq('makeup_for_date', dateIso);
}

export async function upsertDeletionRequest(req: DeletionRequest): Promise<void> {
  if (!supabase || !isValidUuid(req.groupId)) return;
  const { error } = await supabase.from('deletion_requests').upsert({
    id: req.id,
    group_id: req.groupId,
    requester_user_id: req.requesterUserId,
    requester_name: req.requesterName,
    target_type: req.targetType,
    target_id: req.targetId,
    target_title: req.targetTitle,
    target_meta: req.targetMeta,
    reason: req.reason,
    status: req.status,
    created_date_iso: req.createdDateIso || todayLocalIso(),
  });
  if (error) throw error;
}

export async function upsertWeeklySubmission(sub: WeeklySubmission): Promise<void> {
  if (!supabase || !isValidUuid(sub.groupId) || !isValidUuid(sub.memberId)) return;
  const { error } = await supabase.from('weekly_submissions').upsert({
    id: sub.id,
    group_id: sub.groupId,
    sub_team_id: isValidUuid(sub.subTeamId) ? sub.subTeamId : null,
    group_member_id: sub.memberId,
    week_label: sub.weekLabel,
    weekly_target: sub.weeklyTarget,
    completed_summary: sub.completedSummary,
    completion_percentage: sub.completionPercentage,
    is_target_met: sub.isTargetMet,
    why_not_met: sub.whyNotMet,
    next_week_improvement: sub.nextWeekImprovement,
  });
  if (error) throw error;
}

export async function upsertMonthlyFundEntry(entry: MonthlyFundEntry): Promise<void> {
  if (!supabase || !isValidUuid(entry.groupId) || !isValidUuid(entry.memberId)) return;
  const { error } = await supabase.from('monthly_fund_entries').upsert(
    {
      id: isValidUuid(entry.id) ? entry.id : undefined,
      group_id: entry.groupId,
      group_member_id: entry.memberId,
      month_key: entry.monthKey,
      month_number_in_cycle: Math.min(6, Math.max(1, entry.monthNumberInCycle)),
      is_opening_deposit: entry.isOpeningDeposit,
      completion_percentage: Math.min(100, Math.max(0, entry.completionPercentage)),
      pledge_rate_percent: entry.pledgeRatePercent === 5 ? 5 : 10,
      amount_bdt: Math.max(0, entry.amountBdt),
      destination: entry.destination,
      payment_status: entry.paymentStatus || 'PAID',
    },
    { onConflict: 'group_member_id,month_key' }
  );
  if (error) throw error;
}

export async function upsertSadaqahDisbursement(
  d: SadaqahDisbursement,
  publishedByUserId: string
): Promise<void> {
  if (!supabase || !isValidUuid(d.groupId) || !isValidUuid(publishedByUserId)) return;
  const { error } = await supabase.from('sadaqah_disbursements').upsert(
    {
      id: isValidUuid(d.id) ? d.id : undefined,
      group_id: d.groupId,
      month_key: d.monthKey,
      total_sadaqah_bdt: Math.max(0, d.totalSadaqahBdt),
      welfare_project_title: d.welfareProjectTitle,
      receipt_url: d.receiptUrl || null,
      credited_achiever_member_ids: d.creditedAchieverMemberIds.filter(isValidUuid),
      published_by: publishedByUserId,
    },
    { onConflict: 'group_id,month_key' }
  );
  if (error) throw error;
}

export async function syncMemberFeatureOverride(
  memberId: string,
  feature: UnlockableFeature,
  unlocked: boolean | null,
  managerUserId: string
): Promise<void> {
  if (!supabase || !isValidUuid(memberId) || !isValidUuid(managerUserId)) return;
  if (unlocked === null) {
    await supabase
      .from('member_feature_overrides')
      .delete()
      .eq('group_member_id', memberId)
      .eq('feature_key', feature);
    return;
  }
  const { error } = await supabase.from('member_feature_overrides').upsert(
    {
      group_member_id: memberId,
      feature_key: feature,
      is_unlocked: unlocked,
      updated_by: managerUserId,
    },
    { onConflict: 'group_member_id,feature_key' }
  );
  if (error) throw error;
}

// ============================================================================
// Hardened SECURITY DEFINER RPCs
// ============================================================================

export async function createAccountabilityGroup(name: string, description: string) {
  const client = requireClient();
  const { data, error } = await client.rpc('create_accountability_group', {
    p_name: name.trim(),
    p_description: description.trim(),
  });
  if (error) throw error;
  return data as { group_id: string; invite_code: string };
}

export async function requestJoinGroupByCode(inviteCode: string) {
  const client = requireClient();
  const { data, error } = await client.rpc('request_join_group_by_code', {
    p_invite_code: inviteCode.trim().toUpperCase(),
  });
  if (error) throw error;
  return data as { group_id: string; group_name: string; status: string };
}

export async function resolveGroupJoinRequest(memberId: string, approve: boolean) {
  const client = requireClient();
  const { error } = await client.rpc('resolve_group_join_request', {
    p_member_id: memberId,
    p_approve: approve,
  });
  if (error) throw error;
}

export async function inviteOrAddMemberByEmail(groupId: string, email: string, subTeamId: string | null) {
  const client = requireClient();
  const { data, error } = await client.rpc('invite_or_add_member_by_email', {
    p_group_id: groupId,
    p_email: email.trim().toLowerCase(),
    p_sub_team_id: isValidUuid(subTeamId) ? subTeamId : null,
  });
  if (error) throw error;
  return data as { outcome: string; member_name?: string; email?: string };
}

export async function respondToGroupInvitation(invitationId: string, accept: boolean) {
  const client = requireClient();
  const { data, error } = await client.rpc('respond_to_group_invitation', {
    p_invitation_id: invitationId,
    p_accept: accept,
  });
  if (error) throw error;
  return data as { outcome: string; group_name?: string };
}

export async function cancelGroupInvitation(invitationId: string) {
  const client = requireClient();
  const { error } = await client.rpc('cancel_group_invitation', { p_invitation_id: invitationId });
  if (error) throw error;
}

export async function removeGroupMember(memberId: string) {
  const client = requireClient();
  const { error } = await client.rpc('remove_group_member', { p_member_id: memberId });
  if (error) throw error;
}

export async function leaveAccountabilityGroup(groupId: string) {
  const client = requireClient();
  const { error } = await client.rpc('leave_accountability_group', { p_group_id: groupId });
  if (error) throw error;
}

export async function stepDownAsManager(groupId: string) {
  const client = requireClient();
  const { error } = await client.rpc('step_down_as_manager', { p_group_id: groupId });
  if (error) throw error;
}

export async function setMemberManagerRole(memberId: string, makeManager: boolean) {
  const client = requireClient();
  const { error } = await client.rpc('set_member_manager_role', {
    p_member_id: memberId,
    p_make_manager: makeManager,
  });
  if (error) throw error;
}

export async function setSubTeamCaptain(subTeamId: string, memberId: string | null) {
  const client = requireClient();
  const { error } = await client.rpc('set_sub_team_captain', {
    p_sub_team_id: subTeamId,
    p_member_id: isValidUuid(memberId) ? memberId : null,
  });
  if (error) throw error;
}

export async function updateGroupEnabledFeatures(groupId: string, enabledFeatures: UnlockableFeature[]) {
  const client = requireClient();
  const { error } = await client.rpc('update_group_enabled_features', {
    p_group_id: groupId,
    p_enabled_features: [...new Set(enabledFeatures)].sort(),
  });
  if (error) throw error;
}

export async function updateMyProgramSchedule(
  trialStartIso: string | null,
  trialEndIso: string | null,
  programStartIso: string | null
) {
  const client = requireClient();
  const { error } = await client.rpc('update_my_program_schedule', {
    p_trial_start: trialStartIso || null,
    p_trial_end: trialEndIso || null,
    p_program_start: programStartIso || null,
  });
  if (error) throw error;
}

export async function syncMyProgressPercentages(
  groupId: string,
  weeklyPct: number,
  monthlyPct: number,
  goalPct: number,
  habitPct: number
) {
  if (!supabase || !isValidUuid(groupId)) return;
  const w = Math.min(100, Math.max(0, Math.round(weeklyPct)));
  const m = Math.min(100, Math.max(0, Math.round(monthlyPct)));
  const g = Math.min(100, Math.max(0, Math.round(goalPct)));
  const h = Math.min(100, Math.max(0, Math.round(habitPct)));
  const { error } = await supabase.rpc('sync_my_progress_percentages', {
    p_group_id: groupId,
    p_weekly_pct: w,
    p_monthly_pct: m,
    p_goal_pct: g,
    p_habit_pct: h,
  });
  if (error) {
    const msg = error.message.toLowerCase();
    if (msg.includes('pgrst202') || msg.includes('could not find the function')) {
      await supabase.rpc('sync_my_progress_percentages', {
        p_group_id: groupId,
        p_weekly_pct: w,
        p_monthly_pct: m,
      });
    }
  }
}

export async function selfDeleteUnlockedItem(targetType: 'GOAL' | 'HABIT', targetId: string) {
  const client = requireClient();
  const { error } = await client.rpc('self_delete_unlocked_item', {
    p_target_type: targetType,
    p_target_id: targetId,
  });
  if (error) throw error;
}

export async function resolveItemDeletionRequest(requestId: string, approve: boolean) {
  const client = requireClient();
  const { error } = await client.rpc('resolve_item_deletion_request', {
    p_request_id: requestId,
    p_approve: approve,
  });
  if (error) throw error;
}

export async function managerDirectDeleteItem(targetType: 'GOAL' | 'HABIT', targetId: string) {
  const client = requireClient();
  const { error } = await client.rpc('manager_direct_delete_item', {
    p_target_type: targetType,
    p_target_id: targetId,
  });
  if (error) throw error;
}

export async function requestGoalRestore(groupId: string, goalId: string, reason: string) {
  const client = requireClient();
  const { error } = await client.rpc('request_goal_restore', {
    p_group_id: groupId,
    p_goal_id: goalId,
    p_reason: reason.trim(),
  });
  if (error) throw error;
}

export async function respondToGoalRestoreRequest(requestId: string, accept: boolean) {
  const client = requireClient();
  const { data, error } = await client.rpc('respond_to_goal_restore_request', {
    p_request_id: requestId,
    p_accept: accept,
  });
  if (error) throw error;
  return data as { outcome: string; goal_title?: string };
}

export async function cancelGoalRestoreRequest(requestId: string) {
  const client = requireClient();
  const { error } = await client.rpc('cancel_goal_restore_request', { p_request_id: requestId });
  if (error) throw error;
}

export async function encourageWeeklySubmission(submissionId: string) {
  const client = requireClient();
  const { error } = await client.rpc('encourage_weekly_submission', {
    target_submission_id: submissionId,
  });
  if (error) throw error;
}

export async function captainVerifyWeeklySubmission(submissionId: string) {
  const client = requireClient();
  const { error } = await client.rpc('captain_verify_weekly_submission', {
    target_submission_id: submissionId,
  });
  if (error) throw error;
}

// ============================================================================
// Member Inspection (Strict Symmetric Visibility) & Super Admin
// ============================================================================

export async function inspectMemberProgress(
  member: GroupMember,
  group: AccountabilityGroup,
  viewerUserId: string,
  isViewerActiveManager: boolean,
  sentRestoreRequests: { goalId: string; targetUserId: string; status: string }[],
  memberIncomesMap: Record<string, number>
): Promise<MemberInspectionSnapshot> {
  const client = requireClient();
  const viewerMember = group.members.find((m) => m.userId === viewerUserId) ?? null;
  const isSelf = member.userId === viewerUserId;
  const canViewProgress = isSelf || isFeatureUnlocked('PEER_PROGRESS_VISIBILITY', group, viewerMember);
  const canViewHistory = isSelf || (isViewerActiveManager && canViewProgress);
  const canViewIncome = isSelf || isFeatureUnlocked('INCOME_VISIBILITY', group, viewerMember);

  const todayIso = todayLocalIso();
  const emptyReport = evaluateMonthlyMemberReport([], [], [], todayIso);

  if (!canViewProgress) {
    return {
      member,
      goals: [],
      archivedGoals: [],
      habits: [],
      progressLogs: [],
      monthlyReport: emptyReport,
      canViewProgress: false,
      canViewHistory: false,
      canRequestUndo: false,
      pendingRestoreGoalIds: [],
      visibleMonthlyIncomeBdt: canViewIncome ? memberIncomesMap[member.userId] ?? member.visibleMonthlyIncomeBdt ?? null : null,
    };
  }

  const [goalsRes, habitsRes, logsRes, incRes] = await Promise.all([
    client.from('goals').select('*').eq('user_id', member.userId),
    client.from('habits').select('*').eq('user_id', member.userId),
    client.from('daily_progress_logs').select('*').eq('user_id', member.userId),
    canViewIncome
      ? client.from('member_private_finances').select('monthly_income_bdt').eq('user_id', member.userId).maybeSingle()
      : Promise.resolve({ data: null }),
  ]);

  const rawGoals = ((goalsRes.data ?? []) as Record<string, unknown>[]).map(mapRemoteGoal);
  const logs = ((logsRes.data ?? []) as Record<string, unknown>[]).map(mapRemoteProgressLog);
  const habits = ((habitsRes.data ?? []) as Record<string, unknown>[]).map(mapRemoteHabit);

  const activeGoals = computeRolledUpGoals(
    rawGoals.filter((g) => !isGoalArchived(g)),
    logs,
    todayIso
  );
  const archivedGoals = rawGoals.filter((g) => isGoalArchived(g));
  const effStart = member.trialStartDateIso || member.programStartDateIso || null;
  const monthlyReport = evaluateMonthlyMemberReport(activeGoals, logs, habits, todayIso, effStart);
  const pendingRestoreGoalIds = sentRestoreRequests
    .filter((r) => r.targetUserId === member.userId && r.status === 'PENDING')
    .map((r) => r.goalId);

  const visibleIncome = canViewIncome
    ? incRes.data
      ? Math.round(Number((incRes.data as Record<string, unknown>).monthly_income_bdt ?? 0))
      : memberIncomesMap[member.userId] ?? member.visibleMonthlyIncomeBdt ?? null
    : null;

  return {
    member,
    goals: activeGoals,
    archivedGoals: canViewHistory ? archivedGoals : [],
    habits,
    progressLogs: logs,
    monthlyReport,
    canViewProgress: true,
    canViewHistory,
    canRequestUndo: isViewerActiveManager && !isSelf && canViewHistory,
    pendingRestoreGoalIds,
    visibleMonthlyIncomeBdt: visibleIncome,
  };
}

export async function fetchAllGroupsForSuperAdmin(): Promise<
  { group: Record<string, unknown>; members: Record<string, unknown>[] }[]
> {
  const client = requireClient();
  const [gRes, mRes] = await Promise.all([
    client.from('groups').select('*'),
    client.from('group_members').select('*'),
  ]);
  const byGroup = new Map<string, Record<string, unknown>[]>();
  for (const m of (mRes.data ?? []) as Record<string, unknown>[]) {
    const gid = String(m.group_id);
    const arr = byGroup.get(gid) ?? [];
    arr.push(m);
    byGroup.set(gid, arr);
  }
  return ((gRes.data ?? []) as Record<string, unknown>[]).map((g) => ({
    group: g,
    members: byGroup.get(String(g.id)) ?? [],
  }));
}

export async function publishAppRelease(release: AppReleaseInfo, publisherId: string): Promise<void> {
  const client = requireClient();
  const { error } = await client.from('app_releases').upsert(
    {
      version_code: release.versionCode,
      version_name: release.versionName.trim(),
      changelog_bn: release.changelogBn.trim(),
      changelog_en: release.changelogEn.trim(),
      download_url: release.downloadUrl.trim(),
      file_size_mb: release.fileSizeMb && release.fileSizeMb > 0 ? release.fileSizeMb : null,
      is_mandatory: release.isMandatory,
      min_supported_version_code: Math.max(1, release.minSupportedVersionCode),
      is_active: true,
      published_by: isValidUuid(publisherId) ? publisherId : null,
    },
    { onConflict: 'version_code' }
  );
  if (error) throw error;
}
