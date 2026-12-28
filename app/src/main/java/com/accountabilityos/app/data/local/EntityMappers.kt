package com.accountabilityos.app.data.local

import com.accountabilityos.domain.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val mapperJson = Json { ignoreUnknownKeys = true }

internal fun GoalEntity.toDomain() = SmartGoal(
    id = id,
    userId = userId,
    groupId = groupId,
    parentGoalId = parentGoalId,
    parentGoalTitle = parentGoalTitle,
    horizon = GoalHorizon.valueOf(horizon),
    lifePriority = LifePriority.valueOf(lifePriority),
    priorityRank = GoalPriorityRank.valueOf(priorityRank),
    periodLabel = periodLabel,
    title = title,
    measurableMetric = measurableMetric,
    targetValue = targetValue,
    currentValue = currentValue,
    unit = unit,
    dueDateIso = dueDateIso,
    reflection = GoalReflection(whyImportant = whyImportant),
    isDefaultSeed = isDefaultSeed
)

internal fun SmartGoal.toEntity() = GoalEntity(
    id = id,
    userId = userId,
    groupId = groupId,
    parentGoalId = parentGoalId,
    parentGoalTitle = parentGoalTitle,
    horizon = horizon.name,
    lifePriority = lifePriority.name,
    priorityRank = priorityRank.name,
    periodLabel = periodLabel,
    title = title,
    measurableMetric = measurableMetric,
    targetValue = targetValue,
    currentValue = currentValue,
    unit = unit,
    dueDateIso = dueDateIso,
    whyImportant = reflection.whyImportant,
    isDefaultSeed = isDefaultSeed
)

internal fun DailyTaskEntity.toDomain() = DailyTask(
    id = id,
    userId = userId,
    groupId = groupId,
    weeklyGoalId = weeklyGoalId,
    weeklyGoalTitle = weeklyGoalTitle,
    lifePriority = LifePriority.valueOf(lifePriority),
    priorityRank = GoalPriorityRank.valueOf(priorityRank),
    scheduledDateIso = scheduledDateIso,
    title = title,
    isCompleted = isCompleted,
    evidenceNote = evidenceNote,
    isDefaultSeed = isDefaultSeed
)

internal fun DailyTask.toEntity() = DailyTaskEntity(
    id = id,
    userId = userId,
    groupId = groupId,
    weeklyGoalId = weeklyGoalId,
    weeklyGoalTitle = weeklyGoalTitle,
    lifePriority = lifePriority.name,
    priorityRank = priorityRank.name,
    scheduledDateIso = scheduledDateIso,
    title = title,
    isCompleted = isCompleted,
    evidenceNote = evidenceNote,
    isDefaultSeed = isDefaultSeed
)

internal fun HabitEntity.toDomain(): Habit {
    val parsed = completedDaysCsv.split(",")
        .map { it.trim().equals("true", ignoreCase = true) }
        .let { list ->
            if (list.size == 7) list else List(7) { idx -> list.getOrElse(idx) { false } }
        }
    return Habit(
        id = id,
        userId = userId,
        groupId = groupId,
        lifePriority = LifePriority.valueOf(lifePriority),
        tier = HabitTier.valueOf(tier),
        title = title,
        targetDaysPerWeek = targetDaysPerWeek,
        completedDaysThisWeek = parsed,
        currentStreakDays = currentStreakDays,
        isDefaultSeed = isDefaultSeed
    )
}

internal fun Habit.toEntity() = HabitEntity(
    id = id,
    userId = userId,
    groupId = groupId,
    lifePriority = lifePriority.name,
    tier = tier.name,
    title = title,
    targetDaysPerWeek = targetDaysPerWeek,
    completedDaysCsv = completedDaysThisWeek.joinToString(","),
    currentStreakDays = currentStreakDays,
    isDefaultSeed = isDefaultSeed
)

internal fun GroupMemberEntity.toDomain(): GroupMember {
    val rawMap: Map<String, Boolean> = runCatching {
        mapperJson.decodeFromString<Map<String, Boolean>>(featureOverridesJson)
    }.getOrDefault(emptyMap())
    val typedMap = rawMap.mapNotNull { (k, v) ->
        UnlockableFeature.entries.firstOrNull { it.name == k }?.let { it to v }
    }.toMap()

    return GroupMember(
        id = id,
        groupId = groupId,
        subTeamId = subTeamId,
        userId = userId,
        fullName = fullName,
        avatarInitials = avatarInitials,
        role = MemberRole.valueOf(role),
        status = MemberStatus.valueOf(status),
        currentMonthCompletionPercent = currentMonthCompletionPercent,
        todayTasksCompleted = todayTasksCompleted,
        todayTasksTotal = todayTasksTotal,
        featureOverrides = typedMap
    )
}

internal fun GroupMember.toEntity(): GroupMemberEntity {
    val stringMap = featureOverrides.mapKeys { it.key.name }
    return GroupMemberEntity(
        id = id,
        groupId = groupId,
        subTeamId = subTeamId,
        userId = userId,
        fullName = fullName,
        avatarInitials = avatarInitials,
        role = role.name,
        status = status.name,
        currentMonthCompletionPercent = currentMonthCompletionPercent,
        todayTasksCompleted = todayTasksCompleted,
        todayTasksTotal = todayTasksTotal,
        featureOverridesJson = mapperJson.encodeToString(stringMap)
    )
}

internal fun WeeklySubmissionEntity.toDomain() = WeeklySubmission(
    id = id,
    groupId = groupId,
    subTeamId = subTeamId,
    memberId = memberId,
    memberName = memberName,
    memberInitials = memberInitials,
    weekLabel = weekLabel,
    weeklyTarget = weeklyTarget,
    completedSummary = completedSummary,
    completionPercentage = completionPercentage,
    isTargetMet = isTargetMet,
    whyNotMet = whyNotMet,
    nextWeekImprovement = nextWeekImprovement,
    encouragementsCount = encouragementsCount,
    captainVerified = captainVerified,
    submittedTimeLabel = submittedTimeLabel
)

internal fun WeeklySubmission.toEntity() = WeeklySubmissionEntity(
    id = id,
    groupId = groupId,
    subTeamId = subTeamId,
    memberId = memberId,
    memberName = memberName,
    memberInitials = memberInitials,
    weekLabel = weekLabel,
    weeklyTarget = weeklyTarget,
    completedSummary = completedSummary,
    completionPercentage = completionPercentage,
    isTargetMet = isTargetMet,
    whyNotMet = whyNotMet,
    nextWeekImprovement = nextWeekImprovement,
    encouragementsCount = encouragementsCount,
    captainVerified = captainVerified,
    submittedTimeLabel = submittedTimeLabel
)

internal fun FundEntryEntity.toDomain() = MonthlyFundEntry(
    id = id,
    groupId = groupId,
    memberId = memberId,
    monthKey = monthKey,
    monthDisplayLabel = monthDisplayLabel,
    monthNumberInCycle = monthNumberInCycle,
    isOpeningDeposit = isOpeningDeposit,
    completionPercentage = completionPercentage,
    pledgeRatePercent = pledgeRatePercent,
    amountBdt = amountBdt,
    destination = FundDestination.valueOf(destination),
    isCurrentActiveMonth = isCurrentActiveMonth
)

internal fun MonthlyFundEntry.toEntity() = FundEntryEntity(
    id = id,
    groupId = groupId,
    memberId = memberId,
    monthKey = monthKey,
    monthDisplayLabel = monthDisplayLabel,
    monthNumberInCycle = monthNumberInCycle,
    isOpeningDeposit = isOpeningDeposit,
    completionPercentage = completionPercentage,
    pledgeRatePercent = pledgeRatePercent,
    amountBdt = amountBdt,
    destination = destination.name,
    isCurrentActiveMonth = isCurrentActiveMonth
)

internal fun SadaqahDisbursementEntity.toDomain() = SadaqahDisbursement(
    id = id,
    groupId = groupId,
    monthDisplayLabel = monthDisplayLabel,
    totalSadaqahBdt = totalSadaqahBdt,
    welfareProjectTitle = welfareProjectTitle,
    isReceiptVerified = isReceiptVerified,
    creditedAchieverNames = creditedAchieversCsv.split(",").filter { it.isNotBlank() }
)

internal fun SadaqahDisbursement.toEntity() = SadaqahDisbursementEntity(
    id = id,
    groupId = groupId,
    monthDisplayLabel = monthDisplayLabel,
    totalSadaqahBdt = totalSadaqahBdt,
    welfareProjectTitle = welfareProjectTitle,
    isReceiptVerified = isReceiptVerified,
    creditedAchieversCsv = creditedAchieverNames.joinToString(",")
)

internal fun WeeklyScheduleSlotEntity.toDomain(): WeeklyScheduleSlot {
    val parsedDays = daysOfWeekCsv.split(",")
        .mapNotNull { raw ->
            RoutineDay.entries.firstOrNull { it.name == raw.trim() }
        }
        .toSet()
        .ifEmpty { setOf(RoutineDay.SATURDAY) }

    return WeeklyScheduleSlot(
        id = id,
        userId = userId,
        groupId = groupId,
        weeklyGoalId = weeklyGoalId,
        weeklyGoalTitle = weeklyGoalTitle,
        title = title,
        slotType = runCatching { ScheduleSlotType.valueOf(slotType) }
            .getOrDefault(ScheduleSlotType.FIXED_TIME),
        timeLabel = timeLabel,
        daysOfWeek = parsedDays,
        priorityRank = GoalPriorityRank.valueOf(priorityRank),
        isDefaultSeed = isDefaultSeed
    )
}

internal fun WeeklyScheduleSlot.toEntity() = WeeklyScheduleSlotEntity(
    id = id,
    userId = userId,
    groupId = groupId,
    weeklyGoalId = weeklyGoalId,
    weeklyGoalTitle = weeklyGoalTitle,
    title = title,
    slotType = slotType.name,
    timeLabel = timeLabel,
    daysOfWeekCsv = daysOfWeek.sortedBy { it.orderIndex }.joinToString(",") { it.name },
    priorityRank = priorityRank.name,
    isDefaultSeed = isDefaultSeed
)

internal fun DailyProgressLogEntity.toDomain() = DailyProgressLog(
    id = id,
    userId = userId,
    groupId = groupId,
    scheduleSlotId = scheduleSlotId,
    scheduleSlotTitle = scheduleSlotTitle,
    weeklyGoalId = weeklyGoalId,
    logDateIso = logDateIso,
    makeupForDateIso = makeupForDateIso,
    completedUnits = completedUnits,
    unitLabel = unitLabel,
    note = note,
    isDefaultSeed = isDefaultSeed
)

internal fun DailyProgressLog.toEntity() = DailyProgressLogEntity(
    id = id,
    userId = userId,
    groupId = groupId,
    scheduleSlotId = scheduleSlotId,
    scheduleSlotTitle = scheduleSlotTitle,
    weeklyGoalId = weeklyGoalId,
    logDateIso = logDateIso,
    makeupForDateIso = makeupForDateIso,
    completedUnits = completedUnits,
    unitLabel = unitLabel,
    note = note,
    isDefaultSeed = isDefaultSeed
)
