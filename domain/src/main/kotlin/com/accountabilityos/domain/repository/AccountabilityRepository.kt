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
    fun isLiveSupabaseConfigured(): Boolean

    suspend fun setLanguage(language: AppLanguage)
    suspend fun acceptCovenantAndSignIn(fullName: String, email: String, monthlyIncomeBdt: Long)
    suspend fun updatePrivateMonthlyIncome(monthlyIncomeBdt: Long): Result<Unit>
    suspend fun resetFundLedgerToFreshCycle(): Result<Unit>

    // Goals, Weekly Schedule & Daily Progress Auto-Rollup (No manual goal % mutation!)
    suspend fun createSmartGoal(goal: SmartGoal): Result<Unit>
    suspend fun createGoalCascade(goals: List<SmartGoal>): Result<Unit>
    suspend fun deleteDefaultGoal(goalId: String): Result<Unit>
    suspend fun createScheduleSlot(slot: WeeklyScheduleSlot): Result<Unit>
    suspend fun deleteDefaultScheduleSlot(slotId: String): Result<Unit>
    suspend fun logDailySlotProgress(log: DailyProgressLog, todayIso: String): Result<Unit>
    suspend fun deleteDefaultProgressLog(logId: String): Result<Unit>
    suspend fun createDailyTask(task: DailyTask): Result<Unit>
    suspend fun toggleDailyTask(taskId: String): Result<Unit>
    suspend fun deleteDefaultDailyTask(taskId: String): Result<Unit>

    // 3-Tier Habits
    suspend fun createHabit(habit: Habit): Result<Unit>
    suspend fun toggleHabitDay(habitId: String, dayIndex: Int): Result<Unit>
    suspend fun deleteDefaultHabit(habitId: String): Result<Unit>
    suspend fun clearAllDefaultSeedItems(): Result<Unit>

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
    suspend fun removeGroupMember(memberId: String): Result<Unit>
    suspend fun rotateSubTeamCaptain(subTeamId: String, nextMonthKey: String): Result<Unit>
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
}
