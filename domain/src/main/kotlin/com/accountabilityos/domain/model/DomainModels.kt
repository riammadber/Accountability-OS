package com.accountabilityos.domain.model

data class UserProfile(
    val id: String,
    val fullName: String,
    val email: String,
    val avatarInitials: String,
    val preferredLanguage: AppLanguage = AppLanguage.BANGLA,
    val covenantAccepted: Boolean = false,
    val privateMonthlyIncomeBdt: Long = 30_000L,
    val isSuperAdmin: Boolean = false,
    val isCloudAuthenticated: Boolean = false,
    val pendingGroupInviteCode: String = "",
    val trialStartDateIso: String? = null,
    val trialEndDateIso: String? = null,
    val programStartDateIso: String? = null,
    val visibleMonthlyIncomeBdt: Long? = null
) {
    fun isInTrialPeriod(today: java.time.LocalDate = java.time.LocalDate.now()): Boolean {
        val ts = trialStartDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return false
        val te = trialEndDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return false
        return !today.isBefore(ts) && !today.isAfter(te)
    }

    fun personalCycleMonthIndex(today: java.time.LocalDate = java.time.LocalDate.now()): Int {
        val ps = programStartDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            ?: return ((today.monthValue - 1) % 6) + 1
        if (today.isBefore(ps)) return 1
        val monthsBetween = java.time.temporal.ChronoUnit.MONTHS.between(
            java.time.YearMonth.from(ps),
            java.time.YearMonth.from(today)
        ).toInt().coerceAtLeast(0)
        return (monthsBetween % 6) + 1
    }

    fun effectiveScoringStartDate(today: java.time.LocalDate = java.time.LocalDate.now()): java.time.LocalDate? {
        if (isInTrialPeriod(today)) {
            return trialStartDateIso?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        }
        val ps = programStartDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        if (ps != null && !ps.isAfter(today)) {
            return ps
        }
        return null
    }

    fun effectiveMonthStartDate(today: java.time.LocalDate = java.time.LocalDate.now()): java.time.LocalDate {
        val monthFirst = today.withDayOfMonth(1)
        val start = effectiveScoringStartDate(today) ?: return monthFirst
        return if (start.isAfter(monthFirst) && !start.isAfter(today)) start else monthFirst
    }

    fun scheduleBadgeLabel(today: java.time.LocalDate = java.time.LocalDate.now()): String {
        val isBn = preferredLanguage == AppLanguage.BANGLA
        val ts = trialStartDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        val te = trialEndDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        if (ts != null && te != null && !te.isBefore(ts)) {
            val days = (java.time.temporal.ChronoUnit.DAYS.between(ts, te).toInt() + 1).coerceIn(1, 30)
            if (!today.isBefore(ts) && !today.isAfter(te)) {
                val daysLeft = (java.time.temporal.ChronoUnit.DAYS.between(today, te).toInt() + 1).coerceAtLeast(1)
                return if (isBn) "ট্রায়াল ($daysLeft/$days দিন)" else "Trial (${daysLeft}d/${days}d)"
            }
            if (today.isBefore(ts)) {
                return if (isBn) "ট্রায়াল: ${ts.dayOfMonth}/${ts.monthValue} ($days দিন)" else "Trial ${ts.dayOfMonth}/${ts.monthValue} (${days}d)"
            }
        }
        val ps = programStartDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        if (ps != null) {
            if (today.isBefore(ps)) {
                return if (isBn) "শুরু: ${ps.dayOfMonth}/${ps.monthValue}" else "Starts ${ps.dayOfMonth}/${ps.monthValue}"
            }
            val mIdx = personalCycleMonthIndex(today)
            return if (isBn) "মাস $mIdx/৬" else "Month $mIdx/6"
        }
        return if (isBn) "ট্রায়াল সেট করুন" else "Set Trial"
    }
}

data class GoalReflection(
    val currentVsFutureState: String = "",
    val whyImportant: String = "",
    val expectedChange: String = "",
    val isTrulyNecessary: Boolean = true,
    val isAchievableInTimeframe: Boolean = true
)

data class SmartGoal(
    val id: String,
    val userId: String,
    val groupId: String?,
    val parentGoalId: String?,
    val parentGoalTitle: String? = null,
    val horizon: GoalHorizon,
    val lifePriority: LifePriority,
    val priorityRank: GoalPriorityRank,
    val periodLabel: String,
    val title: String,
    val measurableMetric: String,
    val targetValue: Double,
    val currentValue: Double,
    val unit: String = "%",
    val startDateIso: String = "",
    val dueDateIso: String = "",
    val reflection: GoalReflection = GoalReflection(),
    val isDefaultSeed: Boolean = false,
    val deletedAtIso: String? = null,
    val deletedByUserId: String? = null,
    val deleteReason: String = ""
) {
    val isArchived: Boolean
        get() = !deletedAtIso.isNullOrBlank()

    val exactProgressPercent: Double
        get() = if (targetValue <= 0.0 || currentValue <= 0.0) 0.0
        else ((currentValue * 100.0) / targetValue).coerceIn(0.0, 100.0)

    val isOnTarget: Boolean
        get() = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo1(exactProgressPercent) >= 80.0

    val progressPercent: Int
        get() = if (targetValue <= 0.0 || currentValue <= 0.0) 0
        else (((currentValue * 100.0) / targetValue) + 1e-9).toInt().coerceIn(0, 100)

    val formattedProgressPercent: String
        get() {
            if (targetValue <= 0.0 || currentValue <= 0.0) return "0%"
            val exact = (currentValue * 100.0) / targetValue
            return when {
                exact >= 99.999 -> "100%"
                exact < 1.0 -> String.format(java.util.Locale.US, "%.1f%%", exact)
                else -> "${(exact + 1e-9).toInt().coerceIn(0, 100)}%"
            }
        }
}

data class DailyTask(
    val id: String,
    val userId: String,
    val groupId: String?,
    val weeklyGoalId: String,
    val weeklyGoalTitle: String,
    val lifePriority: LifePriority,
    val priorityRank: GoalPriorityRank,
    val scheduledDateIso: String,
    val title: String,
    val isCompleted: Boolean = false,
    val evidenceNote: String? = null,
    val isDefaultSeed: Boolean = false
)

data class Habit(
    val id: String,
    val userId: String,
    val groupId: String?,
    val lifePriority: LifePriority,
    val tier: HabitTier,
    val title: String,
    val targetDaysPerWeek: Int,
    val completedDaysThisWeek: List<Boolean>, // 7 days: Sat..Fri (RoutineDay orderIndex 0..6)
    val scheduledDays: Set<RoutineDay> = if (targetDaysPerWeek <= 0) {
        emptySet()
    } else {
        RoutineDay.entries.take(targetDaysPerWeek.coerceIn(1, 7)).toSet()
    },
    val completedDates: Set<String> = emptySet(),
    val currentStreakDays: Int = 0,
    val isDefaultSeed: Boolean = false,
    val measurementMode: HabitMeasurementMode = HabitMeasurementMode.CHECKBOX,
    val dailyTargetValue: Double = 1.0,
    val unit: String = "",
    val dailyLoggedUnits: Map<String, Double> = emptyMap()
) {
    val isMeasurable: Boolean
        get() = measurementMode == HabitMeasurementMode.MEASURABLE && dailyTargetValue > 0.0

    val effectiveTargetDaysPerWeek: Int
        get() = if (scheduledDays.isNotEmpty()) scheduledDays.size else targetDaysPerWeek

    val completedCountThisWeek: Int
        get() = if (scheduledDays.isEmpty()) {
            completedDaysThisWeek.count { it }
        } else {
            scheduledDays.count { day -> completedDaysThisWeek.getOrElse(day.orderIndex) { false } }
        }

    val weeklyConsistencyPercent: Int
        get() = if (effectiveTargetDaysPerWeek <= 0) 0
        else ((completedCountThisWeek * 100) / effectiveTargetDaysPerWeek).coerceIn(0, 100)

    fun loggedUnitsOnDate(dateIso: String, currentWeekStartIso: String? = null): Double {
        dailyLoggedUnits[dateIso]?.let { return it.coerceAtLeast(0.0) }
        return if (isCompletedOnDate(dateIso, currentWeekStartIso)) {
            if (isMeasurable) dailyTargetValue else 1.0
        } else {
            0.0
        }
    }

    fun dailyScoreFraction(dateIso: String, currentWeekStartIso: String? = null): Double {
        if (!isMeasurable) {
            return if (isCompletedOnDate(dateIso, currentWeekStartIso)) 1.0 else 0.0
        }
        val logged = loggedUnitsOnDate(dateIso, currentWeekStartIso)
        return if (dailyTargetValue <= 0.0) 0.0 else (logged / dailyTargetValue).coerceIn(0.0, 1.0)
    }

    fun dailyPercent(dateIso: String, currentWeekStartIso: String? = null): Int =
        kotlin.math.round(dailyScoreFraction(dateIso, currentWeekStartIso) * 100.0).toInt().coerceIn(0, 100)

    fun isStreakQualifyingDate(dateIso: String, currentWeekStartIso: String? = null): Boolean =
        if (isMeasurable) {
            dailyScoreFraction(dateIso, currentWeekStartIso) + 1e-9 >= 0.80
        } else {
            isCompletedOnDate(dateIso, currentWeekStartIso)
        }

    fun elapsedScheduledDatesInWeek(
        today: java.time.LocalDate,
        effectiveStartDate: java.time.LocalDate? = null
    ): List<java.time.LocalDate> {
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSat = today.minusDays(daysSinceSat.toLong())
        val floorDate = if (effectiveStartDate != null && effectiveStartDate.isAfter(weekSat) && !effectiveStartDate.isAfter(today)) {
            effectiveStartDate
        } else {
            weekSat
        }
        return (0..daysSinceSat).mapNotNull { offset ->
            val d = weekSat.plusDays(offset.toLong())
            if (d.isBefore(floorDate)) return@mapNotNull null
            val rd = RoutineDay.fromIsoDayOfWeek(d.dayOfWeek.value)
            if (scheduledDays.isEmpty() || rd in scheduledDays) d else null
        }
    }

    fun elapsedScheduledDaysCount(
        today: java.time.LocalDate,
        effectiveStartDate: java.time.LocalDate? = null
    ): Int {
        if (effectiveStartDate != null) {
            return elapsedScheduledDatesInWeek(today, effectiveStartDate).size
        }
        if (scheduledDays.isEmpty()) return effectiveTargetDaysPerWeek
        val todayIdx = (today.dayOfWeek.value + 1) % 7
        return scheduledDays.count { it.orderIndex <= todayIdx }
    }

    fun completedElapsedScheduledCount(today: java.time.LocalDate): Int {
        if (scheduledDays.isEmpty()) return completedCountThisWeek
        val todayIdx = (today.dayOfWeek.value + 1) % 7
        return scheduledDays.count { day ->
            day.orderIndex <= todayIdx && completedDaysThisWeek.getOrElse(day.orderIndex) { false }
        }
    }

    fun paceScorePercent(
        today: java.time.LocalDate,
        effectiveStartDate: java.time.LocalDate? = null
    ): Double {
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSat = today.minusDays(daysSinceSat.toLong())
        val weekSatIso = weekSat.toString()
        val elapsedDates = elapsedScheduledDatesInWeek(today, effectiveStartDate)
        if (elapsedDates.isEmpty()) return 0.0
        val scoreSum = elapsedDates.sumOf { d ->
            dailyScoreFraction(d.toString(), weekSatIso)
        }
        return ((scoreSum * 100.0) / elapsedDates.size.toDouble()).coerceIn(0.0, 100.0)
    }

    fun monthlyProratedPercent(
        today: java.time.LocalDate,
        effectiveStartDate: java.time.LocalDate? = null
    ): Double {
        val monthFirst = today.withDayOfMonth(1)
        val floorDate = if (effectiveStartDate != null && effectiveStartDate.isAfter(monthFirst) && !effectiveStartDate.isAfter(today)) {
            effectiveStartDate
        } else {
            monthFirst
        }
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSatIso = today.minusDays(daysSinceSat.toLong()).toString()
        var cursor = floorDate
        var scheduledCount = 0
        var scoreSum = 0.0
        while (!cursor.isAfter(today)) {
            val rd = RoutineDay.fromIsoDayOfWeek(cursor.dayOfWeek.value)
            if (scheduledDays.isEmpty() || rd in scheduledDays) {
                scheduledCount++
                scoreSum += dailyScoreFraction(cursor.toString(), weekSatIso)
            }
            cursor = cursor.plusDays(1)
        }
        if (scheduledCount == 0) return 0.0
        return ((scoreSum * 100.0) / scheduledCount.toDouble()).coerceIn(0.0, 100.0)
    }

    fun paceConsistencyPercent(
        today: java.time.LocalDate,
        effectiveStartDate: java.time.LocalDate? = null
    ): Int {
        val elapsed = elapsedScheduledDatesInWeek(today, effectiveStartDate)
        if (elapsed.isEmpty()) return 100
        return kotlin.math.round(paceScorePercent(today, effectiveStartDate)).toInt().coerceIn(0, 100)
    }

    fun isCompletedOnDate(dateIso: String, currentWeekStartIso: String? = null): Boolean {
        if (isMeasurable && dailyLoggedUnits.containsKey(dateIso)) {
            val logged = dailyLoggedUnits[dateIso] ?: 0.0
            return dailyTargetValue > 0.0 && logged + 1e-9 >= dailyTargetValue
        }
        if (completedDates.isNotEmpty()) {
            return dateIso in completedDates
        }
        val date = runCatching { java.time.LocalDate.parse(dateIso) }.getOrNull() ?: return false
        if (currentWeekStartIso != null) {
            val ws = runCatching { java.time.LocalDate.parse(currentWeekStartIso) }.getOrNull()
            if (ws != null && (date.isBefore(ws) || date.isAfter(ws.plusDays(6)))) {
                return false
            }
        }
        val dayIdx = RoutineDay.fromIsoDayOfWeek(date.dayOfWeek.value).orderIndex
        return completedDaysThisWeek.getOrElse(dayIdx) { false }
    }

    fun formattedTargetLabel(isBangla: Boolean): String {
        if (!isMeasurable) return ""
        val num = com.accountabilityos.domain.usecase.DecimalInputHelper.formatGoalNumber(dailyTargetValue)
        val u = unit.ifBlank { if (isBangla) "টি" else "units" }
        return if (isBangla) "$num $u/দিন" else "$num $u/day"
    }

    fun formattedScheduledDays(isBangla: Boolean): String {
        val active = scheduledDays
        if (active.isEmpty()) {
            return if (isBangla) "${effectiveTargetDaysPerWeek} দিন" else "${effectiveTargetDaysPerWeek}d"
        }
        if (active.size == RoutineDay.entries.size) {
            return if (isBangla) "প্রতিদিন (৭ দিন)" else "Every day (7d)"
        }
        val names = active
            .sortedBy { it.orderIndex }
            .joinToString(", ") { if (isBangla) it.shortBn else it.shortEn }
        return if (isBangla) "$names (${active.size} দিন)" else "$names (${active.size}d)"
    }
}

data class GroupMember(
    val id: String,
    val groupId: String,
    val subTeamId: String?,
    val userId: String,
    val fullName: String,
    val avatarInitials: String,
    val role: MemberRole,
    val status: MemberStatus = MemberStatus.ACTIVE,
    val currentMonthCompletionPercent: Int = 0,
    val weeklyCompletionPercent: Int = 0,
    val goalCompletionPercent: Int = 0,
    val habitCompletionPercent: Int = 0,
    val todayTasksCompleted: Int = 0,
    val todayTasksTotal: Int = 0,
    val featureOverrides: Map<UnlockableFeature, Boolean> = emptyMap(),
    val trialStartDateIso: String? = null,
    val trialEndDateIso: String? = null,
    val programStartDateIso: String? = null,
    val visibleMonthlyIncomeBdt: Long? = null
) {
    fun cycleStatusLabel(
        today: java.time.LocalDate = java.time.LocalDate.now(),
        isBangla: Boolean = true
    ): String {
        val ts = trialStartDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        val te = trialEndDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        if (ts != null && te != null && !today.isBefore(ts) && !today.isAfter(te)) {
            return if (isBangla) "ট্রায়াল (${ts.dayOfMonth}–${te.dayOfMonth})" else "Trial (${ts.dayOfMonth}–${te.dayOfMonth})"
        }
        val ps = programStartDateIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        if (ps != null) {
            if (today.isBefore(ps)) {
                return if (isBangla) "শুরু: ${ps.dayOfMonth}/${ps.monthValue}" else "Starts ${ps.dayOfMonth}/${ps.monthValue}"
            }
            val monthsBetween = java.time.temporal.ChronoUnit.MONTHS.between(
                java.time.YearMonth.from(ps),
                java.time.YearMonth.from(today)
            ).toInt().coerceAtLeast(0)
            val mIdx = (monthsBetween % 6) + 1
            return if (isBangla) "মাস $mIdx/৬" else "Month $mIdx/6"
        }
        return ""
    }
}

data class SubTeam(
    val id: String,
    val groupId: String,
    val name: String,
    val maxMembers: Int = 9999,
    val currentCaptainMemberId: String?,
    val captainMonthKey: String
)

data class AccountabilityGroup(
    val id: String,
    val name: String,
    val description: String,
    val inviteCode: String,
    val managerUserId: String,
    val isSoloMode: Boolean = false,
    val currentCycleNumber: Int = 1,
    val cycleLabel: String = "Cycle 1 (Jan–Jun)",
    val currentMonthIndexInCycle: Int = 3,
    val currentDayOfMonth: Int = 18,
    val totalDaysInMonth: Int = 30,
    val enabledFeatures: Set<UnlockableFeature> = UnlockableFeature.entries
        .filter { it.defaultEnabled }
        .toSet(),
    val subTeams: List<SubTeam> = emptyList(),
    val members: List<GroupMember> = emptyList()
) {
    val activeMembers: List<GroupMember>
        get() = members.filter { it.status == MemberStatus.ACTIVE }

    val pendingJoinRequests: List<GroupMember>
        get() = members.filter { it.status == MemberStatus.PENDING_APPROVAL }

    fun isUserManager(userId: String, isSuperAdmin: Boolean = false): Boolean {
        if (isSuperAdmin) return true
        if (isSoloMode) return false
        val memberRow = members.firstOrNull { it.userId == userId }
        return if (memberRow != null) {
            memberRow.role == MemberRole.MANAGER && memberRow.status == MemberStatus.ACTIVE
        } else {
            managerUserId == userId
        }
    }
}

data class WeeklySubmission(
    val id: String,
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
    val whyNotMet: String = "",
    val nextWeekImprovement: String,
    val encouragementsCount: Int = 0,
    val captainVerified: Boolean = false,
    val submittedTimeLabel: String = "এইমাত্র"
)

data class MonthlyFundEntry(
    val id: String,
    val groupId: String,
    val memberId: String,
    val monthKey: String,
    val monthDisplayLabel: String,
    val monthNumberInCycle: Int, // 1..6
    val isOpeningDeposit: Boolean,
    val completionPercentage: Int,
    val pledgeRatePercent: Int, // 10 or 5
    val amountBdt: Long,
    val destination: FundDestination,
    val isCurrentActiveMonth: Boolean = false,
    val isDefaultSeed: Boolean = false
)

data class SadaqahDisbursement(
    val id: String,
    val groupId: String,
    val monthDisplayLabel: String,
    val totalSadaqahBdt: Long,
    val welfareProjectTitle: String,
    val isReceiptVerified: Boolean,
    val creditedAchieverNames: List<String>,
    val isDefaultSeed: Boolean = false,
    val monthKey: String = "",
    val creditedAchieverMemberIds: List<String> = emptyList()
)

data class DeletionRequest(
    val id: String,
    val groupId: String,
    val requesterUserId: String,
    val requesterName: String,
    val targetType: DeletionTargetType,
    val targetId: String,
    val targetTitle: String,
    val targetMeta: String = "",
    val reason: String = "",
    val status: DeletionRequestStatus = DeletionRequestStatus.PENDING,
    val createdDateIso: String = ""
)

data class MonthlyScoreSummary(
    val completedTasks: Int,
    val totalTasks: Int,
    val completionPercentage: Int,
    val isPersonalFundSafe: Boolean,
    val tasksNeededFor80Percent: Int
)

data class FundCycleSummary(
    val personalVaultBalanceBdt: Long,
    val forfeitedToSadaqahBdt: Long,
    val refundableSelfRewardBdt: Long,
    val isEligibleForFullRefund: Boolean,
    val entries: List<MonthlyFundEntry>
)

data class WeeklyScheduleSlot(
    val id: String,
    val userId: String,
    val groupId: String?,
    val weeklyGoalId: String,
    val weeklyGoalTitle: String,
    val title: String,
    val slotType: ScheduleSlotType,
    val timeLabel: String,
    val daysOfWeek: Set<RoutineDay>,
    val priorityRank: GoalPriorityRank,
    val isDefaultSeed: Boolean = false
)

data class DailyProgressLog(
    val id: String,
    val userId: String,
    val groupId: String?,
    val scheduleSlotId: String?,
    val scheduleSlotTitle: String,
    val weeklyGoalId: String,
    val logDateIso: String,
    val makeupForDateIso: String? = null,
    val completedUnits: Double,
    val unitLabel: String = "চ্যাপ্টার",
    val note: String = "",
    val isDefaultSeed: Boolean = false
)

data class DailyTimeLog(
    val dateIso: String,
    val plannedMinutes: Int,
    val actualMinutes: Int,
    val note: String = "",
    val isDefaultSeed: Boolean = false,
    val userId: String = ""
)

data class GoalWeightedScoreSummary(
    val primaryPercent: Double = 0.0,
    val secondaryPercent: Double = 0.0,
    val primaryCount: Int = 0,
    val secondaryCount: Int = 0,
    val weightedPercent: Double = 0.0
) {
    val isOnTarget: Boolean get() = weightedPercent >= 80.0
}

data class HabitWeightedScoreSummary(
    val firstTierPercent: Double = 0.0,
    val secondTierPercent: Double = 0.0,
    val thirdTierPercent: Double = 0.0,
    val firstCount: Int = 0,
    val secondCount: Int = 0,
    val thirdCount: Int = 0,
    val weightedPercent: Double = 0.0
) {
    val isOnTarget: Boolean get() = weightedPercent >= 80.0
}

data class TimeTrackingSummary(
    val dateIso: String = "",
    val plannedMinutes: Int = 0,
    val actualMinutes: Int = 0,
    val completionPercent: Double = 0.0,
    val note: String = ""
) {
    val hasPlan: Boolean get() = plannedMinutes > 0
    val isOnTarget: Boolean get() = plannedMinutes > 0 && completionPercent >= 80.0
}

data class GoalFlowProgressSummary(
    val goalScore: GoalWeightedScoreSummary = GoalWeightedScoreSummary(),
    val habitScore: HabitWeightedScoreSummary = HabitWeightedScoreSummary(),
    val overallPercent: Double = 0.0,
    val timeSummary: TimeTrackingSummary = TimeTrackingSummary()
) {
    val isOverallOnTarget: Boolean get() = overallPercent >= 80.0
}

data class CascadeTargets(
    val sixMonth: Double,
    val quarter: Double,
    val monthly: Double,
    val weekly: Double
)

data class GoalQuotaStatus(
    val primaryCascadeCount: Int = 0,
    val secondaryCascadeCount: Int = 0,
    val standaloneQuarterlyCount: Int = 0,
    val standaloneWeeklyCount: Int = 0,
    val standaloneMonthlyCount: Int = 0,
    val totalActiveInitiatives: Int = 0,
    val maxTotalInitiatives: Int = 6,
    val maxPerPriorityCascade: Int = 3,
    val maxStandaloneQuarterly: Int = 2,
    val maxStandaloneWeekly: Int = 1,
    val maxStandaloneMonthly: Int = 1
) {
    val remainingTotalSlots: Int
        get() = (maxTotalInitiatives - totalActiveInitiatives).coerceAtLeast(0)

    val canCreateQuarterlyOnly: Boolean
        get() = standaloneQuarterlyCount < maxStandaloneQuarterly && remainingTotalSlots > 0

    val canCreateWeeklyOnly: Boolean
        get() = standaloneWeeklyCount < maxStandaloneWeekly && remainingTotalSlots > 0

    val canCreateMonthlyOnly: Boolean
        get() = standaloneMonthlyCount < maxStandaloneMonthly && remainingTotalSlots > 0

    fun canCreateCascadeIn(rank: GoalPriorityRank): Boolean {
        if (remainingTotalSlots <= 0) return false
        return when (rank) {
            GoalPriorityRank.PRIMARY_MUST_DO -> primaryCascadeCount < maxPerPriorityCascade
            GoalPriorityRank.SECONDARY_IMPORTANT -> secondaryCascadeCount < maxPerPriorityCascade
        }
    }
}

data class SyncStatusSummary(
    val isCloudConfigured: Boolean = false,
    val isSyncingNow: Boolean = false,
    val pendingOutboxCount: Int = 0,
    val lastSyncedLabel: String = ""
)

data class GoalRestoreRequest(
    val id: String,
    val groupId: String,
    val goalId: String,
    val goalTitle: String,
    val goalHorizon: GoalHorizon = GoalHorizon.WEEKLY,
    val targetUserId: String,
    val requestedByUserId: String,
    val requestedByName: String = "",
    val reason: String = "",
    val status: String = "PENDING",
    val createdAtIso: String = "",
    val isIncoming: Boolean = true
)

data class MemberInspectionSnapshot(
    val member: GroupMember,
    val goals: List<SmartGoal> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val isReadOnly: Boolean = false,
    val progressLogs: List<DailyProgressLog> = emptyList(),
    val archivedGoals: List<SmartGoal> = emptyList(),
    val canViewHistory: Boolean = false,
    val canRequestUndo: Boolean = false,
    val pendingRestoreGoalIds: Set<String> = emptySet(),
    val visibleMonthlyIncomeBdt: Long? = null
)

data class AuthDeepLinkErrorEvent(
    val errorCode: String,
    val description: String = "",
    val isExpiredOrInvalid: Boolean = true,
    val isRecovery: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class EmailMemberInviteOutcome {
    ADDED_DIRECTLY,
    INVITATION_SENT,
    ALREADY_IN_THIS_GROUP,
    USER_NOT_FOUND
}

data class EmailMemberInviteResult(
    val outcome: EmailMemberInviteOutcome,
    val memberName: String = "",
    val email: String = ""
)

data class GroupInvitation(
    val id: String,
    val groupId: String,
    val groupName: String,
    val subTeamId: String? = null,
    val invitedUserId: String,
    val invitedEmail: String,
    val invitedUserName: String = "",
    val invitedByUserId: String,
    val invitedByName: String = "",
    val status: String = "PENDING",
    val isIncoming: Boolean = true
)

data class AppReleaseInfo(
    val id: String = "",
    val versionCode: Int,
    val versionName: String,
    val changelogBn: String = "",
    val changelogEn: String = "",
    val downloadUrl: String,
    val fileSizeMb: Double? = null,
    val sha256Checksum: String? = null,
    val isMandatory: Boolean = false,
    val minSupportedVersionCode: Int = 1,
    val publishedAtIso: String = ""
) {
    fun localizedChangelog(isBangla: Boolean): String = when {
        isBangla && changelogBn.isNotBlank() -> changelogBn.trim()
        !isBangla && changelogEn.isNotBlank() -> changelogEn.trim()
        changelogBn.isNotBlank() -> changelogBn.trim()
        else -> changelogEn.trim()
    }

    fun isUpdateRequiredFor(installedVersionCode: Int): Boolean =
        isMandatory || installedVersionCode < minSupportedVersionCode
}
