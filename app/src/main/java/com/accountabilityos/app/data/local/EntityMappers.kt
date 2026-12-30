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
    horizon = runCatching { GoalHorizon.valueOf(horizon) }.getOrDefault(GoalHorizon.WEEKLY),
    lifePriority = LifePriority.fromStored(lifePriority),
    priorityRank = runCatching { GoalPriorityRank.valueOf(priorityRank) }.getOrDefault(GoalPriorityRank.PRIMARY_MUST_DO),
    periodLabel = periodLabel,
    title = title,
    measurableMetric = measurableMetric,
    targetValue = targetValue,
    currentValue = currentValue,
    unit = unit,
    startDateIso = startDateIso,
    dueDateIso = dueDateIso,
    reflection = GoalReflection(whyImportant = whyImportant),
    isDefaultSeed = isDefaultSeed,
    deletedAtIso = deletedAtIso,
    deletedByUserId = deletedByUserId,
    deleteReason = deleteReason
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
    startDateIso = startDateIso,
    dueDateIso = dueDateIso,
    whyImportant = reflection.whyImportant,
    isDefaultSeed = isDefaultSeed,
    deletedAtIso = deletedAtIso,
    deletedByUserId = deletedByUserId,
    deleteReason = deleteReason
)

internal fun DailyTaskEntity.toDomain() = DailyTask(
    id = id,
    userId = userId,
    groupId = groupId,
    weeklyGoalId = weeklyGoalId,
    weeklyGoalTitle = weeklyGoalTitle,
    lifePriority = LifePriority.fromStored(lifePriority),
    priorityRank = runCatching { GoalPriorityRank.valueOf(priorityRank) }.getOrDefault(GoalPriorityRank.PRIMARY_MUST_DO),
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

private fun parseRoutineDaysCsv(
    csv: String,
    fallback: Set<RoutineDay>
): Set<RoutineDay> = csv.split(",")
    .mapNotNull { raw ->
        RoutineDay.entries.firstOrNull { it.name == raw.trim() }
    }
    .toSet()
    .ifEmpty { fallback }

private fun Set<RoutineDay>.toRoutineDaysCsv(): String =
    sortedBy { it.orderIndex }.joinToString(",") { it.name }

internal fun HabitEntity.toDomain(): Habit {
    val legacyWeekFlags = completedDaysCsv.split(",")
        .map { it.trim().equals("true", ignoreCase = true) }
        .let { list ->
            if (list.size == 7) list else List(7) { idx -> list.getOrElse(idx) { false } }
        }
    val fallbackDays = RoutineDay.entries.take(targetDaysPerWeek.coerceIn(1, 7)).toSet()
    val parsedScheduled = parseRoutineDaysCsv(scheduledDaysCsv, fallbackDays)
    val parsedDates = completedDatesCsv.split(",")
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toSet()
    val parsedMode = runCatching { HabitMeasurementMode.valueOf(measurementMode) }
        .getOrDefault(HabitMeasurementMode.CHECKBOX)
    val parsedUnitsMap: Map<String, Double> = runCatching {
        mapperJson.decodeFromString<Map<String, Double>>(dailyLoggedUnitsJson)
    }.getOrDefault(emptyMap())
    val safeTarget = if (dailyTargetValue > 0.0) dailyTargetValue else 1.0
    val effectiveWeekFlags = if (parsedMode == HabitMeasurementMode.MEASURABLE && parsedUnitsMap.isNotEmpty()) {
        val today = java.time.LocalDate.now()
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSat = today.minusDays(daysSinceSat.toLong())
        (0..6).map { offset ->
            val iso = weekSat.plusDays(offset.toLong()).toString()
            (parsedUnitsMap[iso] ?: 0.0) + 1e-9 >= safeTarget || iso in parsedDates
        }
    } else if (parsedDates.isNotEmpty()) {
        val today = java.time.LocalDate.now()
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSat = today.minusDays(daysSinceSat.toLong())
        (0..6).map { offset -> weekSat.plusDays(offset.toLong()).toString() in parsedDates }
    } else {
        legacyWeekFlags
    }
    return Habit(
        id = id,
        userId = userId,
        groupId = groupId,
        lifePriority = LifePriority.fromStored(lifePriority),
        tier = runCatching { HabitTier.valueOf(tier) }.getOrDefault(HabitTier.FIRST_MUST_DO),
        title = title,
        targetDaysPerWeek = parsedScheduled.size,
        completedDaysThisWeek = effectiveWeekFlags,
        scheduledDays = parsedScheduled,
        completedDates = parsedDates,
        currentStreakDays = currentStreakDays,
        isDefaultSeed = isDefaultSeed,
        measurementMode = parsedMode,
        dailyTargetValue = safeTarget,
        unit = unit,
        dailyLoggedUnits = parsedUnitsMap
    )
}

internal fun Habit.toEntity() = HabitEntity(
    id = id,
    userId = userId,
    groupId = groupId,
    lifePriority = lifePriority.name,
    tier = tier.name,
    title = title,
    targetDaysPerWeek = effectiveTargetDaysPerWeek,
    completedDaysCsv = completedDaysThisWeek.joinToString(","),
    scheduledDaysCsv = scheduledDays.toRoutineDaysCsv(),
    completedDatesCsv = completedDates.sorted().joinToString(","),
    currentStreakDays = currentStreakDays,
    isDefaultSeed = isDefaultSeed,
    measurementMode = measurementMode.name,
    dailyTargetValue = if (dailyTargetValue > 0.0) dailyTargetValue else 1.0,
    unit = unit,
    dailyLoggedUnitsJson = mapperJson.encodeToString(dailyLoggedUnits)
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
        role = runCatching { MemberRole.valueOf(role) }.getOrDefault(MemberRole.MEMBER),
        status = runCatching { MemberStatus.valueOf(status) }.getOrDefault(MemberStatus.ACTIVE),
        currentMonthCompletionPercent = currentMonthCompletionPercent,
        weeklyCompletionPercent = weeklyCompletionPercent,
        goalCompletionPercent = goalCompletionPercent,
        habitCompletionPercent = habitCompletionPercent,
        todayTasksCompleted = todayTasksCompleted,
        todayTasksTotal = todayTasksTotal,
        featureOverrides = typedMap,
        trialStartDateIso = trialStartDateIso,
        trialEndDateIso = trialEndDateIso,
        programStartDateIso = programStartDateIso,
        visibleMonthlyIncomeBdt = visibleMonthlyIncomeBdt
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
        weeklyCompletionPercent = weeklyCompletionPercent,
        goalCompletionPercent = goalCompletionPercent,
        habitCompletionPercent = habitCompletionPercent,
        todayTasksCompleted = todayTasksCompleted,
        todayTasksTotal = todayTasksTotal,
        featureOverridesJson = mapperJson.encodeToString(stringMap),
        trialStartDateIso = trialStartDateIso,
        trialEndDateIso = trialEndDateIso,
        programStartDateIso = programStartDateIso,
        visibleMonthlyIncomeBdt = visibleMonthlyIncomeBdt
    )
}

internal fun GoalRestoreRequestEntity.toDomain() = GoalRestoreRequest(
    id = id,
    groupId = groupId,
    goalId = goalId,
    goalTitle = goalTitle,
    goalHorizon = runCatching { GoalHorizon.valueOf(goalHorizon) }.getOrDefault(GoalHorizon.WEEKLY),
    targetUserId = targetUserId,
    requestedByUserId = requestedByUserId,
    requestedByName = requestedByName,
    reason = reason,
    status = status,
    createdAtIso = createdAtIso,
    isIncoming = isIncoming
)

internal fun GoalRestoreRequest.toEntity() = GoalRestoreRequestEntity(
    id = id,
    groupId = groupId,
    goalId = goalId,
    goalTitle = goalTitle,
    goalHorizon = goalHorizon.name,
    targetUserId = targetUserId,
    requestedByUserId = requestedByUserId,
    requestedByName = requestedByName,
    reason = reason,
    status = status,
    createdAtIso = createdAtIso,
    isIncoming = isIncoming
)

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
    destination = runCatching { FundDestination.valueOf(destination) }.getOrDefault(FundDestination.PERSONAL_FUND),
    isCurrentActiveMonth = isCurrentActiveMonth,
    isDefaultSeed = isDefaultSeed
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
    isCurrentActiveMonth = isCurrentActiveMonth,
    isDefaultSeed = isDefaultSeed
)

internal fun SadaqahDisbursementEntity.toDomain() = SadaqahDisbursement(
    id = id,
    groupId = groupId,
    monthDisplayLabel = monthDisplayLabel,
    totalSadaqahBdt = totalSadaqahBdt,
    welfareProjectTitle = welfareProjectTitle,
    isReceiptVerified = isReceiptVerified,
    creditedAchieverNames = creditedAchieversCsv.split(",").filter { it.isNotBlank() },
    isDefaultSeed = isDefaultSeed,
    monthKey = monthKey,
    creditedAchieverMemberIds = creditedAchieverMemberIdsCsv.split(",").filter { it.isNotBlank() }
)

internal fun SadaqahDisbursement.toEntity() = SadaqahDisbursementEntity(
    id = id,
    groupId = groupId,
    monthDisplayLabel = monthDisplayLabel,
    totalSadaqahBdt = totalSadaqahBdt,
    welfareProjectTitle = welfareProjectTitle,
    isReceiptVerified = isReceiptVerified,
    creditedAchieversCsv = creditedAchieverNames.joinToString(","),
    isDefaultSeed = isDefaultSeed,
    monthKey = monthKey,
    creditedAchieverMemberIdsCsv = creditedAchieverMemberIds.joinToString(",")
)

internal fun DeletionRequestEntity.toDomain() = DeletionRequest(
    id = id,
    groupId = groupId,
    requesterUserId = requesterUserId,
    requesterName = requesterName,
    targetType = runCatching { DeletionTargetType.valueOf(targetType) }.getOrDefault(DeletionTargetType.GOAL),
    targetId = targetId,
    targetTitle = targetTitle,
    targetMeta = targetMeta,
    reason = reason,
    status = runCatching { DeletionRequestStatus.valueOf(status) }.getOrDefault(DeletionRequestStatus.PENDING),
    createdDateIso = createdDateIso
)

internal fun DeletionRequest.toEntity() = DeletionRequestEntity(
    id = id,
    groupId = groupId,
    requesterUserId = requesterUserId,
    requesterName = requesterName,
    targetType = targetType.name,
    targetId = targetId,
    targetTitle = targetTitle,
    targetMeta = targetMeta,
    reason = reason,
    status = status.name,
    createdDateIso = createdDateIso
)

internal fun WeeklyScheduleSlotEntity.toDomain(): WeeklyScheduleSlot {
    val parsedDays = parseRoutineDaysCsv(daysOfWeekCsv, setOf(RoutineDay.SATURDAY))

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
        priorityRank = runCatching { GoalPriorityRank.valueOf(priorityRank) }.getOrDefault(GoalPriorityRank.PRIMARY_MUST_DO),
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
    daysOfWeekCsv = daysOfWeek.toRoutineDaysCsv(),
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

internal fun DailyTimeLogEntity.toDomain() = DailyTimeLog(
    dateIso = dateIso,
    plannedMinutes = plannedMinutes,
    actualMinutes = actualMinutes,
    note = note,
    isDefaultSeed = isDefaultSeed,
    userId = userId
)

internal fun DailyTimeLog.toEntity() = DailyTimeLogEntity(
    userId = userId,
    dateIso = dateIso,
    plannedMinutes = plannedMinutes,
    actualMinutes = actualMinutes,
    note = note,
    isDefaultSeed = isDefaultSeed
)

internal fun GroupInvitationEntity.toDomain() = GroupInvitation(
    id = id,
    groupId = groupId,
    groupName = groupName,
    subTeamId = subTeamId,
    invitedUserId = invitedUserId,
    invitedEmail = invitedEmail,
    invitedUserName = invitedUserName,
    invitedByUserId = invitedByUserId,
    invitedByName = invitedByName,
    status = status,
    isIncoming = isIncoming
)

internal fun GroupInvitation.toEntity() = GroupInvitationEntity(
    id = id,
    groupId = groupId,
    groupName = groupName,
    subTeamId = subTeamId,
    invitedUserId = invitedUserId,
    invitedEmail = invitedEmail,
    invitedUserName = invitedUserName,
    invitedByUserId = invitedByUserId,
    invitedByName = invitedByName,
    status = status,
    isIncoming = isIncoming
)
