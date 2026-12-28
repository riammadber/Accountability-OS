package com.accountabilityos.app.data.repository

import com.accountabilityos.app.data.remote.*
import com.accountabilityos.domain.model.*
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

/**
 * Pure, immutable hydration helpers that restore derived display metadata
 * (`parentGoalTitle`, `weeklyGoalTitle`, `scheduleSlotTitle`, `unitLabel`, `lifePriority`,
 * `monthDisplayLabel`, `creditedAchieverNames`) when mapping normalized Supabase DTOs
 * back into rich local domain models.
 */
internal object CloudSnapshotHydrator {

    fun hydrateGoals(
        remoteGoals: List<RemoteGoalDto>,
        existingLocalGoalsById: Map<String, SmartGoal>
    ): List<SmartGoal> {
        val rawMapped = remoteGoals.map { it.toDomainGoal() }
        val titleById = HashMap<String, String>(existingLocalGoalsById.size + rawMapped.size)
        existingLocalGoalsById.forEach { (id, g) -> titleById[id] = g.title }
        rawMapped.forEach { g -> titleById[g.id] = g.title }

        return rawMapped.map { goal ->
            val resolvedParentTitle = goal.parentGoalId?.let { pid ->
                titleById[pid] ?: existingLocalGoalsById[goal.id]?.parentGoalTitle
            }
            goal.copy(parentGoalTitle = resolvedParentTitle)
        }
    }

    fun hydrateScheduleSlot(
        remote: RemoteScheduleSlotDto,
        goalsById: Map<String, SmartGoal>,
        existingLocalSlot: WeeklyScheduleSlot?
    ): WeeklyScheduleSlot {
        val base = remote.toDomainSlot()
        val linkedGoal = goalsById[remote.weeklyGoalId]
        val resolvedTitle = when {
            linkedGoal != null && linkedGoal.periodLabel.isNotBlank() ->
                "${linkedGoal.periodLabel}: ${linkedGoal.title}"
            linkedGoal != null -> linkedGoal.title
            !existingLocalSlot?.weeklyGoalTitle.isNullOrBlank() -> existingLocalSlot.weeklyGoalTitle
            else -> ""
        }
        return base.copy(weeklyGoalTitle = resolvedTitle)
    }

    fun hydrateProgressLog(
        remote: RemoteDailyProgressLogDto,
        goalsById: Map<String, SmartGoal>,
        slotsById: Map<String, WeeklyScheduleSlot>,
        existingLocalLog: DailyProgressLog?
    ): DailyProgressLog {
        val linkedGoal = goalsById[remote.weeklyGoalId]
        val linkedSlot = remote.scheduleSlotId?.let { slotsById[it] }

        val resolvedSlotTitle = when {
            linkedSlot != null && linkedSlot.timeLabel.isNotBlank() ->
                "${linkedSlot.title} (${linkedSlot.timeLabel})"
            linkedSlot != null -> linkedSlot.title
            !existingLocalLog?.scheduleSlotTitle.isNullOrBlank() -> existingLocalLog.scheduleSlotTitle
            !linkedGoal?.periodLabel.isNullOrBlank() -> linkedGoal.periodLabel
            else -> ""
        }

        val resolvedUnit = linkedGoal?.unit?.takeIf { it.isNotBlank() }
            ?: existingLocalLog?.unitLabel?.takeIf { it.isNotBlank() }
            ?: ""

        return DailyProgressLog(
            id = remote.id,
            userId = remote.userId,
            groupId = remote.groupId,
            scheduleSlotId = remote.scheduleSlotId,
            scheduleSlotTitle = resolvedSlotTitle,
            weeklyGoalId = remote.weeklyGoalId,
            logDateIso = remote.logDate,
            makeupForDateIso = remote.makeupForDate,
            completedUnits = remote.completedUnits,
            unitLabel = resolvedUnit,
            note = remote.note,
            isDefaultSeed = false
        )
    }

    fun hydrateDailyTask(
        remote: RemoteDailyTaskDto,
        goalsById: Map<String, SmartGoal>,
        existingLocalTask: DailyTask?
    ): DailyTask {
        val linkedGoal = remote.weeklyGoalId?.takeIf { it.isNotBlank() }?.let { goalsById[it] }
        val resolvedGoalTitle = linkedGoal?.title
            ?: existingLocalTask?.weeklyGoalTitle?.takeIf { it.isNotBlank() }
            ?: ""
        val resolvedPriority = linkedGoal?.lifePriority
            ?: existingLocalTask?.lifePriority
            ?: LifePriority.SELF_GROWTH

        return DailyTask(
            id = remote.id,
            userId = remote.userId,
            groupId = remote.groupId,
            weeklyGoalId = remote.weeklyGoalId.orEmpty(),
            weeklyGoalTitle = resolvedGoalTitle,
            lifePriority = resolvedPriority,
            priorityRank = runCatching { GoalPriorityRank.valueOf(remote.priorityRank) }
                .getOrDefault(GoalPriorityRank.PRIMARY_MUST_DO),
            scheduledDateIso = remote.scheduledDate,
            title = remote.title,
            isCompleted = remote.isCompleted,
            evidenceNote = existingLocalTask?.evidenceNote,
            isDefaultSeed = false
        )
    }

    fun hydrateFundEntry(
        remote: RemoteMonthlyFundEntryDto,
        existingLocalEntry: MonthlyFundEntry?
    ): MonthlyFundEntry {
        val label = existingLocalEntry?.monthDisplayLabel?.takeIf { it.isNotBlank() }
            ?: formatMonthKeyLabel(remote.monthKey, remote.monthNumberInCycle, remote.isOpeningDeposit)
        return MonthlyFundEntry(
            id = remote.id,
            groupId = remote.groupId,
            memberId = remote.groupMemberId,
            monthKey = remote.monthKey,
            monthDisplayLabel = label,
            monthNumberInCycle = remote.monthNumberInCycle.coerceIn(1, 6),
            isOpeningDeposit = remote.isOpeningDeposit,
            completionPercentage = remote.completionPercentage.coerceIn(0, 100),
            pledgeRatePercent = remote.pledgeRatePercent,
            amountBdt = kotlin.math.round(remote.amountBdt).toLong().coerceAtLeast(0L),
            destination = runCatching { FundDestination.valueOf(remote.destination) }
                .getOrDefault(FundDestination.PERSONAL_FUND),
            isCurrentActiveMonth = false,
            isDefaultSeed = false
        )
    }

    fun hydrateSadaqahDisbursement(
        remote: RemoteSadaqahDisbursementDto,
        membersById: Map<String, RemoteGroupMemberDto>,
        existingLocal: SadaqahDisbursement?
    ): SadaqahDisbursement {
        val achieverNames = remote.creditedAchieverMemberIds.mapNotNull { memberId ->
            membersById[memberId]?.fullName?.substringBefore("(")?.trim()?.takeIf { it.isNotBlank() }
        }.ifEmpty { existingLocal?.creditedAchieverNames.orEmpty() }

        val label = existingLocal?.monthDisplayLabel?.takeIf { it.isNotBlank() }
            ?: formatMonthKeyLabel(remote.monthKey)

        return SadaqahDisbursement(
            id = remote.id,
            groupId = remote.groupId,
            monthKey = remote.monthKey,
            monthDisplayLabel = label,
            totalSadaqahBdt = kotlin.math.round(remote.totalSadaqahBdt).toLong().coerceAtLeast(0L),
            welfareProjectTitle = remote.welfareProjectTitle,
            isReceiptVerified = !remote.receiptUrl.isNullOrBlank() || (existingLocal?.isReceiptVerified == true),
            creditedAchieverNames = achieverNames,
            creditedAchieverMemberIds = remote.creditedAchieverMemberIds,
            isDefaultSeed = false
        )
    }

    fun deterministicFundEntryId(memberId: String, monthKey: String): String =
        UUID.nameUUIDFromBytes("accountability_os:fund_entry:$memberId:$monthKey".toByteArray()).toString()

    fun deterministicSadaqahId(groupId: String, monthKey: String): String =
        UUID.nameUUIDFromBytes("accountability_os:sadaqah:$groupId:$monthKey".toByteArray()).toString()

    fun formatMonthKeyLabel(
        monthKey: String,
        monthNumberInCycle: Int? = null,
        isOpeningDeposit: Boolean = false
    ): String {
        val prettyMonth = runCatching {
            val ym = YearMonth.parse(monthKey)
            val mName = ym.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
            "$mName ${ym.year}"
        }.getOrDefault(monthKey.ifBlank { "Monthly" })

        return when {
            isOpeningDeposit -> "মাস ১ • $prettyMonth (১০% শুরু জমা)"
            monthNumberInCycle != null -> "মাস $monthNumberInCycle • $prettyMonth"
            else -> "$prettyMonth ফলাফল"
        }
    }
}
