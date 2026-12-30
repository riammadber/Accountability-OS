package com.accountabilityos.domain.usecase

import com.accountabilityos.domain.model.*

class EvaluateGoalFlowProgressUseCase {

    fun evaluateGoalScore(goals: List<SmartGoal>): GoalWeightedScoreSummary {
        val primaryGoals = goals.filter { it.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO }
        val secondaryGoals = goals.filter { it.priorityRank == GoalPriorityRank.SECONDARY_IMPORTANT }

        val p1Avg = averageGoalPercent(primaryGoals)
        val p2Avg = averageGoalPercent(secondaryGoals)

        val activeWeightSum = when {
            primaryGoals.isEmpty() && secondaryGoals.isEmpty() -> 0
            // Never let Secondary alone normalize to 100% when 1st Priority Must-Do is completely missing
            primaryGoals.isEmpty() -> 100
            else -> GoalPriorityRank.PRIMARY_MUST_DO.weightPercent +
                (if (secondaryGoals.isNotEmpty()) GoalPriorityRank.SECONDARY_IMPORTANT.weightPercent else 0)
        }

        val weighted = if (activeWeightSum == 0) {
            0.0
        } else {
            val raw = (if (primaryGoals.isNotEmpty()) p1Avg * GoalPriorityRank.PRIMARY_MUST_DO.weightPercent else 0.0) +
                (if (secondaryGoals.isNotEmpty()) p2Avg * GoalPriorityRank.SECONDARY_IMPORTANT.weightPercent else 0.0)
            DecimalInputHelper.roundTo1(raw / activeWeightSum.toDouble())
        }

        return GoalWeightedScoreSummary(
            primaryPercent = DecimalInputHelper.roundTo1(p1Avg),
            secondaryPercent = DecimalInputHelper.roundTo1(p2Avg),
            primaryCount = primaryGoals.size,
            secondaryCount = secondaryGoals.size,
            weightedPercent = weighted.coerceIn(0.0, 100.0)
        )
    }

    fun evaluateHabitScore(
        habits: List<Habit>,
        today: java.time.LocalDate? = null,
        effectiveStartDate: java.time.LocalDate? = null,
        useMonthlyProratedWindow: Boolean = false
    ): HabitWeightedScoreSummary {
        val firstTier = habits.filter { it.tier == HabitTier.FIRST_MUST_DO }
        val secondTier = habits.filter { it.tier == HabitTier.SECOND_IMPORTANT }
        val thirdTier = habits.filter { it.tier == HabitTier.THIRD_GOOD_TO_DO }

        val activeFirst = activeHabitsForEvaluation(firstTier, today, effectiveStartDate, useMonthlyProratedWindow)
        val activeSecond = activeHabitsForEvaluation(secondTier, today, effectiveStartDate, useMonthlyProratedWindow)
        val activeThird = activeHabitsForEvaluation(thirdTier, today, effectiveStartDate, useMonthlyProratedWindow)

        val t1Avg = averageHabitPercent(activeFirst, today, effectiveStartDate, useMonthlyProratedWindow)
        val t2Avg = averageHabitPercent(activeSecond, today, effectiveStartDate, useMonthlyProratedWindow)
        val t3Avg = averageHabitPercent(activeThird, today, effectiveStartDate, useMonthlyProratedWindow)

        val activeWeightSum = when {
            activeFirst.isEmpty() && activeSecond.isEmpty() && activeThird.isEmpty() -> 0
            // Never let P2/P3 alone normalize to 100% when 1st Priority Must-Do habits are not defined at all
            firstTier.isEmpty() -> 100
            else ->
                (if (activeFirst.isNotEmpty()) HabitTier.FIRST_MUST_DO.weightPercent else 0) +
                    (if (activeSecond.isNotEmpty()) HabitTier.SECOND_IMPORTANT.weightPercent else 0) +
                    (if (activeThird.isNotEmpty()) HabitTier.THIRD_GOOD_TO_DO.weightPercent else 0)
        }

        val weighted = if (activeWeightSum == 0) {
            0.0
        } else {
            val raw = (if (activeFirst.isNotEmpty()) t1Avg * HabitTier.FIRST_MUST_DO.weightPercent else 0.0) +
                (if (activeSecond.isNotEmpty()) t2Avg * HabitTier.SECOND_IMPORTANT.weightPercent else 0.0) +
                (if (activeThird.isNotEmpty()) t3Avg * HabitTier.THIRD_GOOD_TO_DO.weightPercent else 0.0)
            DecimalInputHelper.roundTo1(raw / activeWeightSum.toDouble())
        }

        return HabitWeightedScoreSummary(
            firstTierPercent = DecimalInputHelper.roundTo1(t1Avg),
            secondTierPercent = DecimalInputHelper.roundTo1(t2Avg),
            thirdTierPercent = DecimalInputHelper.roundTo1(t3Avg),
            firstCount = firstTier.size,
            secondCount = secondTier.size,
            thirdCount = thirdTier.size,
            weightedPercent = weighted.coerceIn(0.0, 100.0)
        )
    }

    fun evaluateTime(todayTimeLog: DailyTimeLog?): TimeTrackingSummary {
        if (todayTimeLog == null || todayTimeLog.plannedMinutes <= 0) {
            return TimeTrackingSummary(
                dateIso = todayTimeLog?.dateIso.orEmpty(),
                plannedMinutes = todayTimeLog?.plannedMinutes?.coerceAtLeast(0) ?: 0,
                actualMinutes = todayTimeLog?.actualMinutes?.coerceAtLeast(0) ?: 0,
                completionPercent = 0.0,
                note = todayTimeLog?.note.orEmpty()
            )
        }
        val pct = DecimalInputHelper.roundTo1(
            (todayTimeLog.actualMinutes.coerceAtLeast(0).toDouble() * 100.0) /
                todayTimeLog.plannedMinutes.toDouble()
        )
        return TimeTrackingSummary(
            dateIso = todayTimeLog.dateIso,
            plannedMinutes = todayTimeLog.plannedMinutes,
            actualMinutes = todayTimeLog.actualMinutes.coerceAtLeast(0),
            completionPercent = pct.coerceIn(0.0, 999.0),
            note = todayTimeLog.note
        )
    }

    fun evaluate(
        weeklyOrActiveGoals: List<SmartGoal>,
        habits: List<Habit>,
        todayTimeLog: DailyTimeLog?,
        today: java.time.LocalDate? = null,
        effectiveStartDate: java.time.LocalDate? = null,
        useMonthlyProratedWindow: Boolean = false
    ): GoalFlowProgressSummary {
        val goalSummary = evaluateGoalScore(weeklyOrActiveGoals)
        val habitSummary = evaluateHabitScore(
            habits = habits,
            today = today,
            effectiveStartDate = effectiveStartDate,
            useMonthlyProratedWindow = useMonthlyProratedWindow
        )
        val timeSummary = evaluateTime(todayTimeLog)

        val hasGoals = weeklyOrActiveGoals.isNotEmpty()
        val hasAnyHabitsDefined = habits.isNotEmpty()
        val hasActiveHabitsToday = activeHabitsForEvaluation(
            habits = habits,
            today = today,
            effectiveStartDate = effectiveStartDate,
            useMonthlyProratedWindow = useMonthlyProratedWindow
        ).isNotEmpty()

        val overall = when {
            hasGoals && hasActiveHabitsToday -> DecimalInputHelper.roundTo1(
                goalSummary.weightedPercent * 0.70 + habitSummary.weightedPercent * 0.30
            )
            // If habits ARE defined, just none scheduled yet today, score fairly on goals alone
            hasGoals && hasAnyHabitsDefined -> goalSummary.weightedPercent
            // Missing an entire pillar (0 Goals or 0 Habits defined) cannot normalize past its own weight!
            hasGoals -> DecimalInputHelper.roundTo1(goalSummary.weightedPercent * 0.70)
            hasActiveHabitsToday -> DecimalInputHelper.roundTo1(habitSummary.weightedPercent * 0.30)
            else -> 0.0
        }.coerceIn(0.0, 100.0)

        return GoalFlowProgressSummary(
            goalScore = goalSummary,
            habitScore = habitSummary,
            overallPercent = overall,
            timeSummary = timeSummary
        )
    }

    /** Returns active Weekly goals plus any standalone Monthly-Only or Quarterly-Only goals (avoiding double counting). */
    fun activeGoalsForFlow(allGoals: List<SmartGoal>): List<SmartGoal> {
        val weeklyGoals = allGoals.filter { it.horizon == GoalHorizon.WEEKLY }
        val parentIds = allGoals.mapNotNull { it.parentGoalId }.toSet()
        val standaloneMonthlies = allGoals.filter {
            it.horizon == GoalHorizon.MONTHLY &&
                it.parentGoalId == null &&
                it.id !in parentIds
        }
        val standaloneQuarterlies = allGoals.filter {
            it.horizon == GoalHorizon.QUARTERLY &&
                it.parentGoalId == null &&
                it.id !in parentIds
        }
        return (weeklyGoals + standaloneMonthlies + standaloneQuarterlies).ifEmpty {
            allGoals.filter { it.horizon == GoalHorizon.MONTHLY }
        }
    }

    /** Returns habits scheduled for [day] (or already checked off on [day]), ordered 1st -> 2nd -> 3rd tier. */
    fun habitsScheduledForDay(habits: List<Habit>, day: RoutineDay): List<Habit> =
        habits
            .filter { habit ->
                day in habit.scheduledDays ||
                    habit.completedDaysThisWeek.getOrElse(day.orderIndex) { false }
            }
            .sortedBy { it.tier.ordinal }

    /** Returns active Weekly goals ordered by priority rank (1st Priority before 2nd Priority). */
    fun weeklyGoalsByPriority(goals: List<SmartGoal>): List<SmartGoal> =
        goals
            .filter { it.horizon == GoalHorizon.WEEKLY }
            .sortedBy { it.priorityRank.ordinal }

    private fun averageGoalPercent(goals: List<SmartGoal>): Double {
        if (goals.isEmpty()) return 0.0
        return goals.sumOf { g ->
            if (g.targetValue <= 0.0) 0.0
            else ((g.currentValue * 100.0) / g.targetValue).coerceIn(0.0, 100.0)
        } / goals.size.toDouble()
    }

    private fun activeHabitsForEvaluation(
        habits: List<Habit>,
        today: java.time.LocalDate?,
        effectiveStartDate: java.time.LocalDate? = null,
        useMonthlyProratedWindow: Boolean = false
    ): List<Habit> = if (today == null) {
        habits
    } else if (useMonthlyProratedWindow) {
        habits.filter { h ->
            val monthFirst = today.withDayOfMonth(1)
            val floor = if (effectiveStartDate != null && effectiveStartDate.isAfter(monthFirst) && !effectiveStartDate.isAfter(today)) {
                effectiveStartDate
            } else monthFirst
            var c = floor
            var found = false
            while (!c.isAfter(today)) {
                val rd = RoutineDay.fromIsoDayOfWeek(c.dayOfWeek.value)
                if (h.scheduledDays.isEmpty() || rd in h.scheduledDays) {
                    found = true
                    break
                }
                c = c.plusDays(1)
            }
            found
        }
    } else {
        habits.filter { it.elapsedScheduledDaysCount(today, effectiveStartDate) > 0 }
    }

    private fun averageHabitPercent(
        habits: List<Habit>,
        today: java.time.LocalDate?,
        effectiveStartDate: java.time.LocalDate? = null,
        useMonthlyProratedWindow: Boolean = false
    ): Double {
        if (habits.isEmpty()) return 0.0
        return habits.sumOf { h ->
            if (today == null) {
                val target = h.effectiveTargetDaysPerWeek
                if (target <= 0) 0.0
                else if (h.isMeasurable && h.dailyLoggedUnits.isNotEmpty()) {
                    val refDate = java.time.LocalDate.now()
                    val daysSinceSat = (refDate.dayOfWeek.value + 1) % 7
                    val weekSat = refDate.minusDays(daysSinceSat.toLong())
                    val weekDates = (0..6).map { weekSat.plusDays(it.toLong()).toString() }.toSet()
                    val relevantUnits = h.dailyLoggedUnits.filterKeys { it in weekDates }.values
                        .ifEmpty { h.dailyLoggedUnits.values.take(target) }
                    val fractionSum = relevantUnits.sumOf { logged ->
                        if (h.dailyTargetValue <= 0.0) 0.0
                        else (logged / h.dailyTargetValue).coerceIn(0.0, 1.0)
                    }
                    ((fractionSum * 100.0) / target.toDouble()).coerceIn(0.0, 100.0)
                } else {
                    ((h.completedCountThisWeek.toDouble() * 100.0) / target.toDouble())
                        .coerceIn(0.0, 100.0)
                }
            } else if (useMonthlyProratedWindow) {
                h.monthlyProratedPercent(today, effectiveStartDate)
            } else if (h.isMeasurable || effectiveStartDate != null) {
                h.paceScorePercent(today, effectiveStartDate)
            } else {
                val elapsed = h.elapsedScheduledDaysCount(today)
                if (elapsed <= 0) 0.0
                else ((h.completedElapsedScheduledCount(today).toDouble() * 100.0) / elapsed.toDouble())
                    .coerceIn(0.0, 100.0)
            }
        } / habits.size.toDouble()
    }
}

/**
 * Strict Calendar-Month Member Report (100% scale: Goal 70% + Habit 30%).
 * - Every initiative active within the current calendar month (1st..last day of [today]'s month)
 *   — whether part of a 6-month/3-month/1-month cascade OR a standalone 1-week goal — is scored
 *   strictly using logs inside that calendar month.
 * - On the 1st of the next month (e.g., Dec 31 -> Jan 1), previous month's standalone weekly goals
 *   and logs drop out completely so every new month starts fresh at 0%.
 */
class EvaluateMonthlyMemberReportUseCase(
    private val flowUseCase: EvaluateGoalFlowProgressUseCase = EvaluateGoalFlowProgressUseCase(),
    private val timelineCalculator: GoalTimelineCalculator = GoalTimelineCalculator()
) {
    fun evaluate(
        allGoals: List<SmartGoal>,
        progressLogs: List<DailyProgressLog>,
        habits: List<Habit>,
        today: java.time.LocalDate = java.time.LocalDate.now(),
        effectiveStartDate: java.time.LocalDate? = null
    ): GoalFlowProgressSummary {
        val monthFirst = today.withDayOfMonth(1)
        val monthLast = java.time.YearMonth.from(today).atEndOfMonth()

        val activeGoals = allGoals.filter { !it.isArchived }
        val activeById = activeGoals.associateBy { it.id }
        val parentIdsWithActiveChildren = activeGoals.mapNotNull { it.parentGoalId }.toSet()
        val logsInMonthByGoalId = progressLogs
            .filter { log ->
                val d = parseIso(log.makeupForDateIso ?: log.logDateIso)
                d != null && !d.isBefore(monthFirst) && !d.isAfter(monthLast)
            }
            .groupBy { it.weeklyGoalId }

        fun overlapsCurrentMonth(goal: SmartGoal): Boolean {
            val start = parseIso(goal.startDateIso)
            val due = parseIso(goal.dueDateIso)
            if (start == null && due == null) return true
            if (start != null && start.isAfter(monthLast)) return false
            if (due != null && due.isBefore(monthFirst)) return false
            return true
        }

        fun collectDescendantWeeklyGoals(rootId: String): List<SmartGoal> {
            val result = mutableListOf<SmartGoal>()
            val visited = HashSet<String>()
            fun walk(id: String) {
                activeGoals.filter { it.parentGoalId == id }.forEach { child ->
                    if (visited.add(child.id)) {
                        if (child.horizon == GoalHorizon.WEEKLY) result.add(child)
                        walk(child.id)
                    }
                }
            }
            walk(rootId)
            return result
        }

        fun sumCappedLogsForGoal(goal: SmartGoal, logs: List<DailyProgressLog>): Double {
            if (logs.isEmpty()) return 0.0
            return logs.groupBy { log ->
                val d = parseIso(log.makeupForDateIso ?: log.logDateIso) ?: monthFirst
                timelineCalculator.calendarBucketKey(d)
            }.values.sumOf { bucketLogs ->
                DecimalInputHelper.roundTo2(bucketLogs.sumOf { it.completedUnits })
                    .coerceIn(0.0, goal.targetValue)
            }
        }

        val monthlyScopedGoals = mutableListOf<SmartGoal>()

        // 1. MONTHLY goals (from 6M/3M/1M cascades or standalone monthly) overlapping this calendar month
        val activeMonthlies = activeGoals.filter { it.horizon == GoalHorizon.MONTHLY && overlapsCurrentMonth(it) }
        val activeMonthlyIds = activeMonthlies.map { it.id }.toSet()
        activeMonthlies.forEach { mGoal ->
            val descendantWeeklies = collectDescendantWeeklyGoals(mGoal.id)
            val weekliesSum = descendantWeeklies.sumOf { wg ->
                sumCappedLogsForGoal(wg, logsInMonthByGoalId[wg.id].orEmpty())
            }
            val directMonthLogsSum = logsInMonthByGoalId[mGoal.id].orEmpty().sumOf { it.completedUnits }
            val monthUnits = DecimalInputHelper.roundTo2(weekliesSum + directMonthLogsSum)
                .coerceIn(0.0, mGoal.targetValue)
            monthlyScopedGoals.add(mGoal.copy(currentValue = monthUnits))
        }

        // 2. Standalone WEEKLY goals overlapping this calendar month (NOT already rolled up into an active Monthly)
        activeGoals
            .filter { g ->
                g.horizon == GoalHorizon.WEEKLY &&
                    (g.parentGoalId == null || g.parentGoalId !in activeMonthlyIds) &&
                    overlapsCurrentMonth(g)
            }
            .forEach { wGoal ->
                val weekUnits = sumCappedLogsForGoal(wGoal, logsInMonthByGoalId[wGoal.id].orEmpty())
                    .coerceIn(0.0, wGoal.targetValue)
                monthlyScopedGoals.add(wGoal.copy(currentValue = weekUnits))
            }

        // 3. Standalone QUARTERLY goals (no children) overlapping this calendar month
        activeGoals
            .filter { g ->
                g.horizon == GoalHorizon.QUARTERLY &&
                    g.id !in parentIdsWithActiveChildren &&
                    overlapsCurrentMonth(g)
            }
            .forEach { qGoal ->
                val monthlyTargetShare = DecimalInputHelper.roundTo2((qGoal.targetValue / 3.0).coerceAtLeast(0.01))
                val qLogsSum = logsInMonthByGoalId[qGoal.id].orEmpty().sumOf { it.completedUnits }
                val capped = DecimalInputHelper.roundTo2(qLogsSum).coerceIn(0.0, monthlyTargetShare)
                monthlyScopedGoals.add(qGoal.copy(targetValue = monthlyTargetShare, currentValue = capped))
            }

        return flowUseCase.evaluate(
            weeklyOrActiveGoals = monthlyScopedGoals,
            habits = habits,
            todayTimeLog = null,
            today = today,
            effectiveStartDate = effectiveStartDate,
            useMonthlyProratedWindow = true
        )
    }

    private fun parseIso(raw: String?): java.time.LocalDate? =
        raw?.takeIf { it.isNotBlank() }?.let { runCatching { java.time.LocalDate.parse(it.trim()) }.getOrNull() }
}
