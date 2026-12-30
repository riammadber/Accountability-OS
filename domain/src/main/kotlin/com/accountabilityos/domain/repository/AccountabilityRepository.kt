package com.accountabilityos.domain.repository

import com.accountabilityos.domain.model.*
import kotlinx.coroutines.flow.Flow

interface AccountabilityRepository {
    fun observeCurrentUser(): Flow<UserProfile>
    fun observeActiveGroup(): Flow<AccountabilityGroup>
    fun observeGoals(): Flow<List<SmartGoal>>
    fun observeScheduleSlots(): Flow<List<WeeklyScheduleSlot>>
    fun observeDailyProgressLogs(): Flow<List<DailyProgressLog>>
    fun observeDailyTasks(): Flow<List<DailyTask>>
    fun observeHabits(): Flow<List<Habit>>
    fun observeWeeklySubmissions(): Flow<List<WeeklySubmission>>
    fun observeFundEntries(): Flow<List<MonthlyFundEntry>>
    fun observeSadaqahDisbursements(): Flow<List<SadaqahDisbursement>>
    fun observeTimeLogs(): Flow<List<DailyTimeLog>>
    fun observeDeletionRequests(): Flow<List<DeletionRequest>>
    fun observeIncomingGroupInvitations(): Flow<List<GroupInvitation>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeSentGroupInvitations(): Flow<List<GroupInvitation>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeArchivedGoals(): Flow<List<SmartGoal>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeIncomingGoalRestoreRequests(): Flow<List<GoalRestoreRequest>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeSentGoalRestoreRequests(): Flow<List<GoalRestoreRequest>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observePendingOutboxCount(): Flow<Int> = kotlinx.coroutines.flow.flowOf(0)
    fun isLiveSupabaseConfigured(): Boolean

    suspend fun setLanguage(language: AppLanguage)
    suspend fun acceptCovenantAndSignIn(fullName: String, email: String, monthlyIncomeBdt: Long)
    suspend fun enterOfflineOrSoloMode(
        fullName: String,
        email: String,
        groupInviteCode: String = "",
        monthlyIncomeBdt: Long = 30_000L
    ): Result<Unit> = Result.success(Unit)

    // Supabase Auth: Email Link Sign-Up + Deep Link Auto-Verify, Password Login & Reset
    fun observePendingPasswordRecovery(): Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)
    fun observeAuthDeepLinkError(): Flow<AuthDeepLinkErrorEvent?> = kotlinx.coroutines.flow.flowOf(null)
    fun reportAuthDeepLinkError(errorCode: String, description: String, isExpiredOrInvalid: Boolean, isRecovery: Boolean) {}
    fun clearAuthDeepLinkError() {}
    suspend fun signUpWithEmailPassword(
        fullName: String,
        email: String,
        password: String,
        groupInviteCode: String = ""
    ): Result<Boolean> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun resendSignUpVerificationEmail(email: String): Result<Unit> =
        Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun completeAuthFromDeepLink(
        userId: String,
        email: String,
        isRecovery: Boolean
    ): Result<Unit> = Result.success(Unit)
    suspend fun sendPasswordResetLink(email: String): Result<Unit> =
        Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun updatePasswordAfterRecovery(newPassword: String): Result<Unit> =
        Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun sendSignUpOtp(fullName: String, email: String): Result<Unit> =
        Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun verifySignUpOtpAndSetPassword(
        fullName: String,
        email: String,
        otpCode: String,
        newPassword: String,
        groupInviteCode: String = ""
    ): Result<Unit> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun signInWithEmailPassword(
        email: String,
        password: String,
        groupInviteCode: String = ""
    ): Result<Unit> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun sendPasswordResetOtp(email: String): Result<Unit> =
        Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun verifyPasswordResetOtpAndUpdatePassword(
        email: String,
        otpCode: String,
        newPassword: String
    ): Result<Unit> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun signOutAccount(): Result<Unit> = Result.success(Unit)

    // Offline-First Cloud Sync + Group Join/Create + Multi-Manager & Super Admin Controls
    suspend fun syncWithCloud(): Result<Int> = Result.success(0)
    suspend fun createNewAccountabilityGroup(
        groupName: String,
        description: String = ""
    ): Result<String> = Result.success("AOS-NEW")
    suspend fun requestJoinGroupByCode(inviteCode: String): Result<String> =
        Result.success("PENDING_APPROVAL")
    suspend fun resolveGroupJoinRequest(memberId: String, approve: Boolean): Result<Unit> =
        Result.success(Unit)
    suspend fun setMemberManagerRole(memberId: String, makeManager: Boolean): Result<Unit> =
        Result.success(Unit)
    suspend fun fetchMemberGoalsAndHabitsForManager(
        member: GroupMember
    ): Result<MemberInspectionSnapshot> = Result.success(MemberInspectionSnapshot(member))
    suspend fun requestGoalRestore(
        goalId: String,
        targetUserId: String,
        reason: String = ""
    ): Result<Unit> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun respondToGoalRestoreRequest(
        requestId: String,
        accept: Boolean
    ): Result<Unit> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun cancelGoalRestoreRequest(
        requestId: String
    ): Result<Unit> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun fetchAllGroupsForSuperAdmin(): Result<List<AccountabilityGroup>> =
        Result.success(emptyList())
    suspend fun updatePrivateMonthlyIncome(monthlyIncomeBdt: Long): Result<Unit>
    suspend fun updateProgramSchedule(
        trialStartDateIso: String?,
        trialEndDateIso: String?,
        programStartDateIso: String?
    ): Result<Unit> = Result.success(Unit)
    suspend fun resetFundLedgerToFreshCycle(): Result<Unit>

    // Goals, Weekly Schedule & Daily Progress Auto-Rollup (No manual goal % mutation!)
    suspend fun createSmartGoal(goal: SmartGoal): Result<Unit>
    suspend fun createGoalCascade(goals: List<SmartGoal>): Result<Unit>
    suspend fun createNextWeekGoal(goal: SmartGoal): Result<Unit>
    suspend fun editGoal(
        goalId: String,
        title: String,
        targetValue: Double,
        unit: String,
        priorityRank: GoalPriorityRank
    ): Result<Unit> = Result.success(Unit)
    suspend fun selfDeleteGoal(goalId: String): Result<Unit> = Result.success(Unit)
    suspend fun deleteDefaultGoal(goalId: String): Result<Unit>
    suspend fun createScheduleSlot(slot: WeeklyScheduleSlot): Result<Unit>
    suspend fun deleteDefaultScheduleSlot(slotId: String): Result<Unit>
    suspend fun logDailySlotProgress(log: DailyProgressLog, todayIso: String): Result<Unit>
    suspend fun updateWeeklyGoalDayProgress(
        weeklyGoalId: String,
        dateIso: String,
        newTotalUnitsForDay: Double,
        unitLabel: String,
        note: String,
        todayIso: String
    ): Result<Boolean>
    suspend fun deleteDefaultProgressLog(logId: String): Result<Unit>
    suspend fun createDailyTask(task: DailyTask): Result<Unit>
    suspend fun toggleDailyTask(taskId: String): Result<Unit>
    suspend fun deleteDailyTask(taskId: String): Result<Unit>
    suspend fun deleteDefaultDailyTask(taskId: String): Result<Unit>
    suspend fun upsertDailyTimeLog(log: DailyTimeLog): Result<Unit>

    // 3-Tier Habits (Simple Checkbox + Goal-Style Measurable Partial Marking)
    suspend fun createHabit(habit: Habit): Result<Unit>
    suspend fun editHabit(habit: Habit): Result<Unit> = Result.success(Unit)
    suspend fun toggleHabitDay(habitId: String, dayIndex: Int): Result<Unit>
    suspend fun toggleHabitDate(habitId: String, targetDateIso: String): Result<Unit>
    suspend fun logHabitUnits(habitId: String, targetDateIso: String, units: Double): Result<Unit> = Result.success(Unit)
    suspend fun selfDeleteHabit(habitId: String): Result<Unit> = Result.success(Unit)
    suspend fun deleteDefaultHabit(habitId: String): Result<Unit>
    suspend fun clearAllDefaultSeedItems(): Result<Unit>

    // Deletion Requests (User requests delete for Goal/Habit -> Manager/Group Admin approves)
    suspend fun requestItemDeletion(
        targetType: DeletionTargetType,
        targetId: String,
        reason: String = ""
    ): Result<Unit>
    suspend fun approveDeletionRequest(requestId: String): Result<Unit>
    suspend fun rejectDeletionRequest(requestId: String): Result<Unit>
    suspend fun managerDirectDeleteGoal(goalId: String): Result<Unit>
    suspend fun managerDirectDeleteHabit(habitId: String): Result<Unit>

    // Group & Squad Accountability
    suspend fun shareTodayUpdateWithTeam(note: String): Result<Unit>
    suspend fun submitWeeklyReview(submission: WeeklySubmission): Result<Unit>
    suspend fun encourageSubmission(submissionId: String): Result<Unit>
    suspend fun verifySubmissionAsCaptain(submissionId: String): Result<Unit>

    // Manager Console & Feature Unlock Controls
    suspend fun addGroupMember(
        fullName: String,
        subTeamId: String?,
        role: MemberRole = MemberRole.MEMBER
    ): Result<Unit>
    suspend fun inviteOrAddMemberByEmail(
        email: String,
        subTeamId: String? = null
    ): Result<EmailMemberInviteResult> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun respondToGroupInvitation(
        invitationId: String,
        accept: Boolean
    ): Result<String> = Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun cancelGroupInvitation(invitationId: String): Result<Unit> =
        Result.failure(IllegalStateException("Supabase not configured"))
    suspend fun removeGroupMember(memberId: String): Result<Unit>
    suspend fun leaveCurrentGroup(): Result<Unit> = Result.success(Unit)
    suspend fun stepDownAsManager(): Result<Unit> = Result.success(Unit)
    suspend fun rotateSubTeamCaptain(subTeamId: String, nextMonthKey: String): Result<Unit>
    suspend fun setSubTeamCaptain(subTeamId: String, memberId: String?, monthKey: String): Result<Unit> =
        Result.success(Unit)
    suspend fun toggleGroupFeature(feature: UnlockableFeature, enabled: Boolean): Result<Unit>
    suspend fun setMemberFeatureOverride(
        memberId: String,
        feature: UnlockableFeature,
        unlocked: Boolean?
    ): Result<Unit>
    suspend fun publishMonthlyResults(
        monthKey: String,
        monthDisplayLabel: String,
        welfareProjectTitle: String
    ): Result<Unit>

    // In-App Self-Update (Google Drive / HTTPS APK)
    suspend fun fetchLatestAppRelease(): Result<AppReleaseInfo?> = Result.success(null)
    suspend fun publishAppRelease(release: AppReleaseInfo): Result<Unit> =
        Result.failure(IllegalStateException("Supabase not configured"))
}
