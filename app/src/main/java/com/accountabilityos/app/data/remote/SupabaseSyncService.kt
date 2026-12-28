package com.accountabilityos.app.data.remote

import com.accountabilityos.app.BuildConfig
import com.accountabilityos.domain.model.DailyProgressLog
import com.accountabilityos.domain.model.DailyTask
import com.accountabilityos.domain.model.UnlockableFeature
import com.accountabilityos.domain.model.WeeklyScheduleSlot
import com.accountabilityos.domain.model.WeeklySubmission
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RemoteDailyTaskDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String?,
    @SerialName("weekly_goal_id") val weeklyGoalId: String,
    @SerialName("scheduled_date") val scheduledDate: String,
    val title: String,
    @SerialName("priority_rank") val priorityRank: String,
    @SerialName("is_completed") val isCompleted: Boolean
)

@Serializable
data class RemoteWeeklySubmissionDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("sub_team_id") val subTeamId: String?,
    @SerialName("group_member_id") val groupMemberId: String,
    @SerialName("week_label") val weekLabel: String,
    @SerialName("weekly_target") val weeklyTarget: String,
    @SerialName("completed_summary") val completedSummary: String,
    @SerialName("completion_percentage") val completionPercentage: Int,
    @SerialName("is_target_met") val isTargetMet: Boolean,
    @SerialName("why_not_met") val whyNotMet: String,
    @SerialName("next_week_improvement") val nextWeekImprovement: String
)

@Serializable
data class RemoteFeatureOverrideDto(
    @SerialName("group_member_id") val groupMemberId: String,
    @SerialName("feature_key") val featureKey: String,
    @SerialName("is_unlocked") val isUnlocked: Boolean,
    @SerialName("updated_by") val updatedBy: String
)

@Serializable
data class RemoteScheduleSlotDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String?,
    @SerialName("weekly_goal_id") val weeklyGoalId: String,
    val title: String,
    @SerialName("slot_type") val slotType: String,
    @SerialName("time_label") val timeLabel: String,
    @SerialName("days_of_week") val daysOfWeek: List<String>,
    @SerialName("priority_rank") val priorityRank: String
)

@Serializable
data class RemoteDailyProgressLogDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String?,
    @SerialName("schedule_slot_id") val scheduleSlotId: String?,
    @SerialName("weekly_goal_id") val weeklyGoalId: String,
    @SerialName("log_date") val logDate: String,
    @SerialName("makeup_for_date") val makeupForDate: String?,
    @SerialName("completed_units") val completedUnits: Int,
    val note: String
)

class SupabaseSyncService {

    val isConfigured: Boolean =
        BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    val client: SupabaseClient? by lazy {
        if (!isConfigured) {
            null
        } else {
            createSupabaseClient(
                supabaseUrl = BuildConfig.SUPABASE_URL,
                supabaseKey = BuildConfig.SUPABASE_ANON_KEY
            ) {
                install(Auth)
                install(Postgrest)
                install(Realtime)
                install(Storage)
            }
        }
    }

    private inline fun <T> suspendSafeCatching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }

    suspend fun syncDailyTask(task: DailyTask): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("daily_tasks").upsert(
            RemoteDailyTaskDto(
                id = task.id,
                userId = task.userId,
                groupId = task.groupId,
                weeklyGoalId = task.weeklyGoalId,
                scheduledDate = task.scheduledDateIso,
                title = task.title,
                priorityRank = task.priorityRank.name,
                isCompleted = task.isCompleted
            )
        )
    }

    suspend fun syncWeeklySubmission(submission: WeeklySubmission): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            activeClient.from("weekly_submissions").upsert(
                RemoteWeeklySubmissionDto(
                    id = submission.id,
                    groupId = submission.groupId,
                    subTeamId = submission.subTeamId,
                    groupMemberId = submission.memberId,
                    weekLabel = submission.weekLabel,
                    weeklyTarget = submission.weeklyTarget,
                    completedSummary = submission.completedSummary,
                    completionPercentage = submission.completionPercentage,
                    isTargetMet = submission.isTargetMet,
                    whyNotMet = submission.whyNotMet,
                    nextWeekImprovement = submission.nextWeekImprovement
                )
            )
        }

    suspend fun syncMemberFeatureOverride(
        memberId: String,
        feature: UnlockableFeature,
        unlocked: Boolean?,
        managerUserId: String
    ): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (unlocked == null) {
            activeClient.from("member_feature_overrides").delete {
                filter {
                    eq("group_member_id", memberId)
                    eq("feature_key", feature.name)
                }
            }
        } else {
            activeClient.from("member_feature_overrides").upsert(
                RemoteFeatureOverrideDto(
                    groupMemberId = memberId,
                    featureKey = feature.name,
                    isUnlocked = unlocked,
                    updatedBy = managerUserId
                )
            ) {
                onConflict = "group_member_id,feature_key"
            }
        }
    }

    suspend fun syncScheduleSlot(slot: WeeklyScheduleSlot): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("weekly_schedule_slots").upsert(
            RemoteScheduleSlotDto(
                id = slot.id,
                userId = slot.userId,
                groupId = slot.groupId,
                weeklyGoalId = slot.weeklyGoalId,
                title = slot.title,
                slotType = slot.slotType.name,
                timeLabel = slot.timeLabel,
                daysOfWeek = slot.daysOfWeek.sortedBy { it.orderIndex }.map { it.shortEn.uppercase() },
                priorityRank = slot.priorityRank.name
            )
        )
    }

    suspend fun syncDailyProgressLog(log: DailyProgressLog): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("daily_progress_logs").upsert(
            RemoteDailyProgressLogDto(
                id = log.id,
                userId = log.userId,
                groupId = log.groupId,
                scheduleSlotId = log.scheduleSlotId,
                weeklyGoalId = log.weeklyGoalId,
                logDate = log.logDateIso,
                makeupForDate = log.makeupForDateIso,
                completedUnits = log.completedUnits,
                note = log.note
            )
        )
    }
}
