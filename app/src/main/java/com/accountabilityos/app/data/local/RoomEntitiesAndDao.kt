package com.accountabilityos.app.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "goals",
    indices = [
        Index(value = ["userId"], name = "idx_goals_userId"),
        Index(value = ["parentGoalId"], name = "idx_goals_parentGoalId"),
        Index(value = ["horizon"], name = "idx_goals_horizon")
    ]
)
data class GoalEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val groupId: String?,
    val parentGoalId: String?,
    val parentGoalTitle: String?,
    val horizon: String,
    val lifePriority: String,
    val priorityRank: String,
    val periodLabel: String,
    val title: String,
    val measurableMetric: String,
    val targetValue: Double,
    val currentValue: Double,
    val unit: String,
    val startDateIso: String = "",
    val dueDateIso: String,
    val whyImportant: String,
    val isDefaultSeed: Boolean = false,
    val deletedAtIso: String? = null,
    val deletedByUserId: String? = null,
    @ColumnInfo(defaultValue = "")
    val deleteReason: String = ""
)

@Entity(
    tableName = "daily_tasks",
    indices = [
        Index(value = ["scheduledDateIso"], name = "idx_daily_tasks_scheduledDateIso"),
        Index(value = ["userId", "scheduledDateIso"], name = "idx_daily_tasks_user_date"),
        Index(value = ["weeklyGoalId"], name = "idx_daily_tasks_weeklyGoalId")
    ]
)
data class DailyTaskEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val groupId: String?,
    val weeklyGoalId: String,
    val weeklyGoalTitle: String,
    val lifePriority: String,
    val priorityRank: String,
    val scheduledDateIso: String,
    val title: String,
    val isCompleted: Boolean,
    val evidenceNote: String?,
    val isDefaultSeed: Boolean = false
)

@Entity(
    tableName = "habits",
    indices = [
        Index(value = ["userId"], name = "idx_habits_userId")
    ]
)
data class HabitEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val groupId: String?,
    val lifePriority: String,
    val tier: String,
    val title: String,
    val targetDaysPerWeek: Int,
    val completedDaysCsv: String, // 7 booleans: Sat..Fri
    @ColumnInfo(defaultValue = "")
    val scheduledDaysCsv: String = "",
    @ColumnInfo(defaultValue = "")
    val completedDatesCsv: String = "",
    val currentStreakDays: Int,
    val isDefaultSeed: Boolean = false,
    @ColumnInfo(defaultValue = "CHECKBOX")
    val measurementMode: String = "CHECKBOX",
    @ColumnInfo(defaultValue = "1.0")
    val dailyTargetValue: Double = 1.0,
    @ColumnInfo(defaultValue = "")
    val unit: String = "",
    @ColumnInfo(defaultValue = "{}")
    val dailyLoggedUnitsJson: String = "{}"
)

@Entity(
    tableName = "group_members",
    indices = [
        Index(value = ["groupId", "status"], name = "idx_group_members_group_status"),
        Index(value = ["userId"], name = "idx_group_members_userId")
    ]
)
data class GroupMemberEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val subTeamId: String?,
    val userId: String,
    val fullName: String,
    val avatarInitials: String,
    val role: String,
    val status: String,
    val currentMonthCompletionPercent: Int,
    @ColumnInfo(defaultValue = "0")
    val weeklyCompletionPercent: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val goalCompletionPercent: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val habitCompletionPercent: Int = 0,
    val todayTasksCompleted: Int,
    val todayTasksTotal: Int,
    val featureOverridesJson: String,
    val trialStartDateIso: String? = null,
    val trialEndDateIso: String? = null,
    val programStartDateIso: String? = null,
    val visibleMonthlyIncomeBdt: Long? = null
)

@Entity(
    tableName = "weekly_submissions",
    indices = [
        Index(value = ["groupId"], name = "idx_weekly_submissions_groupId")
    ]
)
data class WeeklySubmissionEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val subTeamId: String?,
    val memberId: String,
    val memberName: String,
    val memberInitials: String,
    val weekLabel: String,
    val weeklyTarget: String,
    val completedSummary: String,
    val completionPercentage: Int,
    val isTargetMet: Boolean,
    val whyNotMet: String,
    val nextWeekImprovement: String,
    val encouragementsCount: Int,
    val captainVerified: Boolean,
    val submittedTimeLabel: String
)

@Entity(
    tableName = "fund_entries",
    indices = [
        Index(value = ["monthKey"], name = "idx_fund_entries_monthKey")
    ]
)
data class FundEntryEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val memberId: String,
    val monthKey: String,
    val monthDisplayLabel: String,
    val monthNumberInCycle: Int,
    val isOpeningDeposit: Boolean,
    val completionPercentage: Int,
    val pledgeRatePercent: Int,
    val amountBdt: Long,
    val destination: String,
    val isCurrentActiveMonth: Boolean,
    @ColumnInfo(defaultValue = "0")
    val isDefaultSeed: Boolean = false
)

@Entity(
    tableName = "sadaqah_disbursements",
    indices = [
        Index(value = ["groupId"], name = "idx_sadaqah_groupId")
    ]
)
data class SadaqahDisbursementEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val monthDisplayLabel: String,
    val totalSadaqahBdt: Long,
    val welfareProjectTitle: String,
    val isReceiptVerified: Boolean,
    val creditedAchieversCsv: String,
    @ColumnInfo(defaultValue = "0")
    val isDefaultSeed: Boolean = false,
    @ColumnInfo(defaultValue = "")
    val monthKey: String = "",
    @ColumnInfo(defaultValue = "")
    val creditedAchieverMemberIdsCsv: String = ""
)

@Entity(
    tableName = "deletion_requests",
    indices = [
        Index(value = ["groupId", "status"], name = "idx_deletion_requests_group_status"),
        Index(value = ["targetType", "targetId"], name = "idx_deletion_requests_target")
    ]
)
data class DeletionRequestEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val requesterUserId: String,
    val requesterName: String,
    val targetType: String,
    val targetId: String,
    val targetTitle: String,
    val targetMeta: String,
    val reason: String,
    val status: String,
    val createdDateIso: String
)

@Entity(
    tableName = "weekly_schedule_slots",
    indices = [
        Index(value = ["weeklyGoalId"], name = "idx_slots_weeklyGoalId"),
        Index(value = ["userId"], name = "idx_slots_userId")
    ]
)
data class WeeklyScheduleSlotEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val groupId: String?,
    val weeklyGoalId: String,
    val weeklyGoalTitle: String,
    val title: String,
    val slotType: String,
    val timeLabel: String,
    val daysOfWeekCsv: String,
    val priorityRank: String,
    val isDefaultSeed: Boolean = false
)

@Entity(
    tableName = "daily_progress_logs",
    indices = [
        Index(value = ["weeklyGoalId", "logDateIso"], name = "idx_logs_goal_date"),
        Index(value = ["userId", "logDateIso"], name = "idx_logs_user_date")
    ]
)
data class DailyProgressLogEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val groupId: String?,
    val scheduleSlotId: String?,
    val scheduleSlotTitle: String,
    val weeklyGoalId: String,
    val logDateIso: String,
    val makeupForDateIso: String?,
    val completedUnits: Double,
    val unitLabel: String,
    val note: String,
    val isDefaultSeed: Boolean = false
)

@Entity(
    tableName = "daily_time_logs",
    primaryKeys = ["userId", "dateIso"]
)
data class DailyTimeLogEntity(
    val userId: String,
    val dateIso: String,
    val plannedMinutes: Int,
    val actualMinutes: Int,
    val note: String,
    val isDefaultSeed: Boolean = false
)

@Entity(tableName = "sync_outbox")
data class SyncOutboxEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val payloadJson: String = "",
    val createdAtEpochMs: Long
)

@Entity(
    tableName = "group_invitations",
    indices = [
        Index(value = ["isIncoming"], name = "idx_group_invitations_incoming"),
        Index(value = ["groupId"], name = "idx_group_invitations_groupId")
    ]
)
data class GroupInvitationEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val groupName: String,
    val subTeamId: String?,
    val invitedUserId: String,
    val invitedEmail: String,
    val invitedUserName: String,
    val invitedByUserId: String,
    val invitedByName: String,
    val status: String,
    val isIncoming: Boolean
)

@Entity(
    tableName = "goal_restore_requests",
    indices = [
        Index(value = ["isIncoming"], name = "idx_goal_restore_incoming"),
        Index(value = ["groupId"], name = "idx_goal_restore_groupId"),
        Index(value = ["goalId"], name = "idx_goal_restore_goalId")
    ]
)
data class GoalRestoreRequestEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val goalId: String,
    val goalTitle: String,
    val goalHorizon: String,
    val targetUserId: String,
    val requestedByUserId: String,
    val requestedByName: String,
    val reason: String,
    val status: String,
    val createdAtIso: String,
    val isIncoming: Boolean
)

@Dao
interface AccountabilityDao {
    @Query("SELECT COUNT(*) FROM goals")
    suspend fun countGoals(): Int

    @Query("SELECT * FROM goals WHERE deletedAtIso IS NULL OR deletedAtIso = ''")
    fun observeGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals WHERE deletedAtIso IS NOT NULL AND deletedAtIso != '' ORDER BY deletedAtIso DESC")
    fun observeArchivedGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals")
    suspend fun getAllGoalsRaw(): List<GoalEntity>

    @Upsert
    suspend fun upsertGoals(items: List<GoalEntity>)

    @Upsert
    suspend fun upsertGoal(item: GoalEntity)

    @Query("SELECT * FROM goals WHERE id = :id LIMIT 1")
    suspend fun getGoalById(id: String): GoalEntity?

    @Query("DELETE FROM goals WHERE id = :id AND isDefaultSeed = 1")
    suspend fun deleteDefaultGoalById(id: String): Int

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun deleteGoalById(id: String): Int

    @Query("SELECT * FROM goals WHERE parentGoalId = :parentId AND isDefaultSeed = 1")
    suspend fun getDefaultChildGoals(parentId: String): List<GoalEntity>

    @Query("SELECT * FROM goals WHERE parentGoalId = :parentId")
    suspend fun getChildGoals(parentId: String): List<GoalEntity>

    @Query("DELETE FROM goals WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultGoals()

    @Query("SELECT * FROM daily_tasks")
    fun observeDailyTasks(): Flow<List<DailyTaskEntity>>

    @Query("SELECT * FROM daily_tasks WHERE id = :id LIMIT 1")
    suspend fun getDailyTaskById(id: String): DailyTaskEntity?

    @Upsert
    suspend fun upsertDailyTasks(items: List<DailyTaskEntity>)

    @Upsert
    suspend fun upsertDailyTask(item: DailyTaskEntity)

    @Query("DELETE FROM daily_tasks WHERE id = :id AND isDefaultSeed = 1")
    suspend fun deleteDefaultDailyTaskById(id: String): Int

    @Query("DELETE FROM daily_tasks WHERE id = :id")
    suspend fun deleteDailyTaskById(id: String): Int

    @Query("DELETE FROM daily_tasks WHERE weeklyGoalId = :weeklyGoalId AND isDefaultSeed = 1")
    suspend fun deleteDefaultTasksForWeeklyGoal(weeklyGoalId: String)

    @Query("DELETE FROM daily_tasks WHERE weeklyGoalId = :weeklyGoalId")
    suspend fun deleteTasksForWeeklyGoal(weeklyGoalId: String)

    @Query("DELETE FROM daily_tasks WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultDailyTasks()

    @Query("SELECT * FROM habits")
    fun observeHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE id = :id LIMIT 1")
    suspend fun getHabitById(id: String): HabitEntity?

    @Upsert
    suspend fun upsertHabits(items: List<HabitEntity>)

    @Upsert
    suspend fun upsertHabit(item: HabitEntity)

    @Query("DELETE FROM habits WHERE id = :id AND isDefaultSeed = 1")
    suspend fun deleteDefaultHabitById(id: String): Int

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun deleteHabitById(id: String): Int

    @Query("DELETE FROM habits WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultHabits()

    @Query("SELECT * FROM group_members WHERE status = 'ACTIVE'")
    fun observeActiveMembers(): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members WHERE status IN ('ACTIVE', 'PENDING_APPROVAL')")
    fun observeVisibleGroupMembers(): Flow<List<GroupMemberEntity>>

    @Query("DELETE FROM group_members WHERE groupId = :groupId")
    suspend fun deleteMembersByGroupId(groupId: String)

    @Query("DELETE FROM group_members")
    suspend fun deleteAllMembers()

    @Query("SELECT * FROM group_members WHERE id = :id LIMIT 1")
    suspend fun getMemberById(id: String): GroupMemberEntity?

    @Upsert
    suspend fun upsertMembers(items: List<GroupMemberEntity>)

    @Upsert
    suspend fun upsertMember(item: GroupMemberEntity)

    @Query("DELETE FROM group_members WHERE id = :id")
    suspend fun deleteMemberById(id: String)

    @Query("SELECT * FROM weekly_submissions ORDER BY rowid DESC")
    fun observeWeeklySubmissions(): Flow<List<WeeklySubmissionEntity>>

    @Query("SELECT * FROM weekly_submissions WHERE id = :id LIMIT 1")
    suspend fun getSubmissionById(id: String): WeeklySubmissionEntity?

    @Upsert
    suspend fun upsertSubmissions(items: List<WeeklySubmissionEntity>)

    @Upsert
    suspend fun upsertSubmission(item: WeeklySubmissionEntity)

    @Query("UPDATE weekly_submissions SET encouragementsCount = encouragementsCount + 1 WHERE id = :id")
    suspend fun incrementSubmissionEncouragement(id: String)

    @Query("SELECT * FROM fund_entries ORDER BY monthNumberInCycle ASC")
    fun observeFundEntries(): Flow<List<FundEntryEntity>>

    @Query("SELECT * FROM fund_entries WHERE id = :id LIMIT 1")
    suspend fun getFundEntryById(id: String): FundEntryEntity?

    @Upsert
    suspend fun upsertFundEntries(items: List<FundEntryEntity>)

    @Query("DELETE FROM fund_entries WHERE id = :id")
    suspend fun deleteFundEntryById(id: String)

    @Query("DELETE FROM fund_entries")
    suspend fun deleteAllFundEntries()

    @Query("DELETE FROM fund_entries WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultFundEntries()

    @Query("SELECT * FROM sadaqah_disbursements")
    fun observeSadaqahDisbursements(): Flow<List<SadaqahDisbursementEntity>>

    @Query("SELECT * FROM sadaqah_disbursements WHERE id = :id LIMIT 1")
    suspend fun getSadaqahDisbursementById(id: String): SadaqahDisbursementEntity?

    @Upsert
    suspend fun upsertSadaqahDisbursements(items: List<SadaqahDisbursementEntity>)

    @Query("DELETE FROM sadaqah_disbursements WHERE id = :id")
    suspend fun deleteSadaqahDisbursementById(id: String)

    @Query("DELETE FROM sadaqah_disbursements")
    suspend fun deleteAllSadaqahDisbursements()

    @Query("DELETE FROM sadaqah_disbursements WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultSadaqahDisbursements()

    // Weekly Schedule Slots & Daily Progress Logs
    @Query("SELECT COUNT(*) FROM weekly_schedule_slots")
    suspend fun countScheduleSlots(): Int

    @Query("SELECT * FROM weekly_schedule_slots")
    fun observeScheduleSlots(): Flow<List<WeeklyScheduleSlotEntity>>

    @Query("SELECT * FROM weekly_schedule_slots WHERE id = :id LIMIT 1")
    suspend fun getScheduleSlotById(id: String): WeeklyScheduleSlotEntity?

    @Upsert
    suspend fun upsertScheduleSlots(items: List<WeeklyScheduleSlotEntity>)

    @Upsert
    suspend fun upsertScheduleSlot(item: WeeklyScheduleSlotEntity)

    @Query("DELETE FROM weekly_schedule_slots WHERE id = :id AND isDefaultSeed = 1")
    suspend fun deleteDefaultScheduleSlotById(id: String): Int

    @Query("DELETE FROM weekly_schedule_slots WHERE weeklyGoalId = :weeklyGoalId")
    suspend fun deleteScheduleSlotsForGoal(weeklyGoalId: String)

    @Query("DELETE FROM weekly_schedule_slots WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultScheduleSlots()

    @Query("SELECT * FROM daily_progress_logs ORDER BY logDateIso DESC, rowid DESC")
    fun observeDailyProgressLogs(): Flow<List<DailyProgressLogEntity>>

    @Query("SELECT * FROM daily_progress_logs WHERE id = :id LIMIT 1")
    suspend fun getProgressLogById(id: String): DailyProgressLogEntity?

    @Upsert
    suspend fun upsertProgressLogs(items: List<DailyProgressLogEntity>)

    @Upsert
    suspend fun upsertProgressLog(item: DailyProgressLogEntity)

    @Query("DELETE FROM daily_progress_logs WHERE id = :id AND isDefaultSeed = 1")
    suspend fun deleteDefaultProgressLogById(id: String): Int

    @Query("DELETE FROM daily_progress_logs WHERE weeklyGoalId = :weeklyGoalId")
    suspend fun deleteProgressLogsForGoal(weeklyGoalId: String)

    @Query("DELETE FROM daily_progress_logs WHERE weeklyGoalId = :weeklyGoalId AND COALESCE(makeupForDateIso, logDateIso) = :dateIso")
    suspend fun deleteDirectGoalLogsForDate(weeklyGoalId: String, dateIso: String)

    @Query("DELETE FROM daily_progress_logs WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultProgressLogs()

    @Query("SELECT * FROM daily_time_logs ORDER BY dateIso DESC")
    fun observeTimeLogs(): Flow<List<DailyTimeLogEntity>>

    @Upsert
    suspend fun upsertTimeLog(item: DailyTimeLogEntity)

    @Query("DELETE FROM daily_time_logs WHERE userId = :userId AND dateIso = :dateIso")
    suspend fun deleteTimeLog(userId: String, dateIso: String)

    // Deletion Requests (Manager / Group Admin Approval Dashboard)
    @Query("SELECT * FROM deletion_requests ORDER BY rowid DESC")
    fun observeDeletionRequests(): Flow<List<DeletionRequestEntity>>

    @Query("SELECT * FROM deletion_requests WHERE id = :id LIMIT 1")
    suspend fun getDeletionRequestById(id: String): DeletionRequestEntity?

    @Query("SELECT * FROM deletion_requests WHERE targetType = :targetType AND targetId = :targetId AND status = 'PENDING' LIMIT 1")
    suspend fun getPendingDeletionRequest(targetType: String, targetId: String): DeletionRequestEntity?

    @Upsert
    suspend fun upsertDeletionRequest(item: DeletionRequestEntity)

    @Query("DELETE FROM deletion_requests WHERE targetType = :targetType AND targetId = :targetId")
    suspend fun deleteDeletionRequestsForTarget(targetType: String, targetId: String)

    @Upsert
    suspend fun upsertDeletionRequests(items: List<DeletionRequestEntity>)

    @Query("DELETE FROM weekly_submissions")
    suspend fun deleteAllSubmissions()

    @Query("DELETE FROM deletion_requests")
    suspend fun deleteAllDeletionRequests()

    @Query("UPDATE goals SET groupId = NULL WHERE userId = :userId")
    suspend fun clearGroupIdOnGoals(userId: String)

    @Query("UPDATE habits SET groupId = NULL WHERE userId = :userId")
    suspend fun clearGroupIdOnHabits(userId: String)

    @Query("UPDATE daily_progress_logs SET groupId = NULL WHERE userId = :userId")
    suspend fun clearGroupIdOnProgressLogs(userId: String)

    @Query("UPDATE weekly_schedule_slots SET groupId = NULL WHERE userId = :userId")
    suspend fun clearGroupIdOnScheduleSlots(userId: String)

    @Query("DELETE FROM weekly_schedule_slots WHERE id = :id")
    suspend fun deleteScheduleSlotById(id: String)

    @Query("DELETE FROM daily_progress_logs WHERE id = :id")
    suspend fun deleteProgressLogById(id: String)

    // Offline-First Sync Outbox Queue
    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun observeOutboxCount(): Flow<Int>

    @Query("SELECT * FROM sync_outbox ORDER BY createdAtEpochMs ASC")
    suspend fun getPendingOutboxItems(): List<SyncOutboxEntity>

    @Upsert
    suspend fun upsertOutboxItem(item: SyncOutboxEntity)

    @Query("DELETE FROM sync_outbox WHERE id = :id")
    suspend fun deleteOutboxItemById(id: String)

    @Query("DELETE FROM sync_outbox")
    suspend fun clearOutbox()

    // Group Invitations (Email Member Invite Requests)
    @Query("SELECT * FROM group_invitations WHERE isIncoming = 1 AND status = 'PENDING'")
    fun observeIncomingGroupInvitations(): Flow<List<GroupInvitationEntity>>

    @Query("SELECT * FROM group_invitations WHERE isIncoming = 0 AND status = 'PENDING'")
    fun observeSentGroupInvitations(): Flow<List<GroupInvitationEntity>>

    @Upsert
    suspend fun upsertGroupInvitations(items: List<GroupInvitationEntity>)

    @Query("DELETE FROM group_invitations")
    suspend fun deleteAllGroupInvitations()

    @Query("DELETE FROM group_invitations WHERE id = :id")
    suspend fun deleteGroupInvitationById(id: String)

    // Goal Restore (Undo) Requests
    @Query("SELECT * FROM goal_restore_requests WHERE isIncoming = 1 AND status = 'PENDING'")
    fun observeIncomingGoalRestoreRequests(): Flow<List<GoalRestoreRequestEntity>>

    @Query("SELECT * FROM goal_restore_requests WHERE isIncoming = 0 AND status = 'PENDING'")
    fun observeSentGoalRestoreRequests(): Flow<List<GoalRestoreRequestEntity>>

    @Upsert
    suspend fun upsertGoalRestoreRequests(items: List<GoalRestoreRequestEntity>)

    @Query("DELETE FROM goal_restore_requests")
    suspend fun deleteAllGoalRestoreRequests()

    @Query("DELETE FROM goal_restore_requests WHERE id = :id")
    suspend fun deleteGoalRestoreRequestById(id: String)
}

@Database(
    entities = [
        GoalEntity::class,
        DailyTaskEntity::class,
        HabitEntity::class,
        GroupMemberEntity::class,
        WeeklySubmissionEntity::class,
        FundEntryEntity::class,
        SadaqahDisbursementEntity::class,
        WeeklyScheduleSlotEntity::class,
        DailyProgressLogEntity::class,
        DailyTimeLogEntity::class,
        DeletionRequestEntity::class,
        SyncOutboxEntity::class,
        GroupInvitationEntity::class,
        GoalRestoreRequestEntity::class
    ],
    version = 19,
    exportSchema = true
)
abstract class AccountabilityDatabase : RoomDatabase() {
    abstract fun accountabilityDao(): AccountabilityDao
}
