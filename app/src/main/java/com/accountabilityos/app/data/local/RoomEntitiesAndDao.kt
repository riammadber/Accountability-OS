package com.accountabilityos.app.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "goals")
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
    val targetValue: Int,
    val currentValue: Int,
    val unit: String,
    val dueDateIso: String,
    val whyImportant: String,
    val isDefaultSeed: Boolean = false
)

@Entity(tableName = "daily_tasks")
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

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val groupId: String?,
    val lifePriority: String,
    val tier: String,
    val title: String,
    val targetDaysPerWeek: Int,
    val completedDaysCsv: String, // 7 booleans e.g. "true,true,false,..."
    val currentStreakDays: Int,
    val isDefaultSeed: Boolean = false
)

@Entity(tableName = "group_members")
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
    val todayTasksCompleted: Int,
    val todayTasksTotal: Int,
    val featureOverridesJson: String
)

@Entity(tableName = "weekly_submissions")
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

@Entity(tableName = "fund_entries")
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
    val isCurrentActiveMonth: Boolean
)

@Entity(tableName = "sadaqah_disbursements")
data class SadaqahDisbursementEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val monthDisplayLabel: String,
    val totalSadaqahBdt: Long,
    val welfareProjectTitle: String,
    val isReceiptVerified: Boolean,
    val creditedAchieversCsv: String
)

@Entity(tableName = "weekly_schedule_slots")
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

@Entity(tableName = "daily_progress_logs")
data class DailyProgressLogEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val groupId: String?,
    val scheduleSlotId: String?,
    val scheduleSlotTitle: String,
    val weeklyGoalId: String,
    val logDateIso: String,
    val makeupForDateIso: String?,
    val completedUnits: Int,
    val unitLabel: String,
    val note: String,
    val isDefaultSeed: Boolean = false
)

@Dao
interface AccountabilityDao {
    @Query("SELECT COUNT(*) FROM goals")
    suspend fun countGoals(): Int

    @Query("SELECT * FROM goals")
    fun observeGoals(): Flow<List<GoalEntity>>

    @Upsert
    suspend fun upsertGoals(items: List<GoalEntity>)

    @Upsert
    suspend fun upsertGoal(item: GoalEntity)

    @Query("SELECT * FROM goals WHERE id = :id LIMIT 1")
    suspend fun getGoalById(id: String): GoalEntity?

    @Query("DELETE FROM goals WHERE id = :id AND isDefaultSeed = 1")
    suspend fun deleteDefaultGoalById(id: String): Int

    @Query("SELECT * FROM goals WHERE parentGoalId = :parentId AND isDefaultSeed = 1")
    suspend fun getDefaultChildGoals(parentId: String): List<GoalEntity>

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

    @Query("DELETE FROM daily_tasks WHERE weeklyGoalId = :weeklyGoalId AND isDefaultSeed = 1")
    suspend fun deleteDefaultTasksForWeeklyGoal(weeklyGoalId: String)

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

    @Query("DELETE FROM habits WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultHabits()

    @Query("SELECT * FROM group_members WHERE status = 'ACTIVE'")
    fun observeActiveMembers(): Flow<List<GroupMemberEntity>>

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

    @Query("SELECT * FROM fund_entries ORDER BY monthNumberInCycle ASC")
    fun observeFundEntries(): Flow<List<FundEntryEntity>>

    @Upsert
    suspend fun upsertFundEntries(items: List<FundEntryEntity>)

    @Query("DELETE FROM fund_entries")
    suspend fun deleteAllFundEntries()

    @Query("SELECT * FROM sadaqah_disbursements")
    fun observeSadaqahDisbursements(): Flow<List<SadaqahDisbursementEntity>>

    @Upsert
    suspend fun upsertSadaqahDisbursements(items: List<SadaqahDisbursementEntity>)

    @Query("DELETE FROM sadaqah_disbursements")
    suspend fun deleteAllSadaqahDisbursements()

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

    @Query("DELETE FROM daily_progress_logs WHERE isDefaultSeed = 1")
    suspend fun deleteAllDefaultProgressLogs()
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
        DailyProgressLogEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class AccountabilityDatabase : RoomDatabase() {
    abstract fun accountabilityDao(): AccountabilityDao
}
