package com.accountabilityos.domain.usecase

import com.accountabilityos.domain.model.*
import kotlin.math.ceil

class CalculateMonthlyFundSettlementUseCase {

    fun calculateMonthlyEntry(
        groupId: String,
        memberId: String,
        monthKey: String,
        monthDisplayLabel: String,
        monthNumberInCycle: Int,
        monthlyIncomeBdt: Long,
        completionPercentage: Int
    ): MonthlyFundEntry {
        val clampedCompletion = completionPercentage.coerceIn(0, 100)
        val safeIncome = monthlyIncomeBdt.coerceAtLeast(0L)
        val isOpening = monthNumberInCycle == 1

        val (ratePercent, destination) = when {
            isOpening -> 10 to FundDestination.PERSONAL_FUND
            clampedCompletion >= 80 -> 5 to FundDestination.PERSONAL_FUND
            else -> 10 to FundDestination.SADAQAH_FUND
        }

        val amount = (safeIncome * ratePercent) / 100L

        return MonthlyFundEntry(
            id = "entry_${memberId}_$monthKey",
            groupId = groupId,
            memberId = memberId,
            monthKey = monthKey,
            monthDisplayLabel = monthDisplayLabel,
            monthNumberInCycle = monthNumberInCycle,
            isOpeningDeposit = isOpening,
            completionPercentage = clampedCompletion,
            pledgeRatePercent = ratePercent,
            amountBdt = amount,
            destination = destination
        )
    }

    fun summarizeSixMonthCycle(
        entries: List<MonthlyFundEntry>,
        memberStatus: MemberStatus
    ): FundCycleSummary {
        val personalSum = entries
            .filter { it.destination == FundDestination.PERSONAL_FUND }
            .sumOf { it.amountBdt }
        val sadaqahSum = entries
            .filter { it.destination == FundDestination.SADAQAH_FUND }
            .sumOf { it.amountBdt }

        if (memberStatus == MemberStatus.DROPPED_OUT_FORFEITED) {
            return FundCycleSummary(
                personalVaultBalanceBdt = 0L,
                forfeitedToSadaqahBdt = sadaqahSum + personalSum,
                refundableSelfRewardBdt = 0L,
                isEligibleForFullRefund = false,
                entries = entries
            )
        }

        val completedSixMonths = entries.size >= 6 && memberStatus == MemberStatus.ACTIVE
        return FundCycleSummary(
            personalVaultBalanceBdt = personalSum,
            forfeitedToSadaqahBdt = sadaqahSum,
            refundableSelfRewardBdt = personalSum,
            isEligibleForFullRefund = completedSixMonths,
            entries = entries
        )
    }

    fun selectSadaqahCreditedAchievers(
        members: List<GroupMember>
    ): List<GroupMember> = members.filter {
        it.status == MemberStatus.ACTIVE && it.currentMonthCompletionPercent >= 80
    }

    fun rebindEntriesToIncome(
        entries: List<MonthlyFundEntry>,
        monthlyIncomeBdt: Long
    ): List<MonthlyFundEntry> {
        val safeIncome = monthlyIncomeBdt.coerceAtLeast(0L)
        return entries.map { entry ->
            entry.copy(amountBdt = (safeIncome * entry.pledgeRatePercent) / 100L)
        }
    }
}

class EvaluateCompletionScoreUseCase {
    operator fun invoke(tasks: List<DailyTask>): MonthlyScoreSummary {
        if (tasks.isEmpty()) {
            return MonthlyScoreSummary(
                completedTasks = 0,
                totalTasks = 0,
                completionPercentage = 0,
                isPersonalFundSafe = false,
                tasksNeededFor80Percent = 0
            )
        }
        val completed = tasks.count { it.isCompleted }
        val total = tasks.size
        val pct = (completed * 100) / total
        val requiredFor80 = ceil(total * 0.80).toInt()
        val needed = (requiredFor80 - completed).coerceAtLeast(0)

        return MonthlyScoreSummary(
            completedTasks = completed,
            totalTasks = total,
            completionPercentage = pct,
            isPersonalFundSafe = pct >= 80,
            tasksNeededFor80Percent = needed
        )
    }
}

class EvaluateFeatureAccessUseCase {
    fun isFeatureUnlocked(
        feature: UnlockableFeature,
        group: AccountabilityGroup,
        member: GroupMember
    ): Boolean {
        if (member.role == MemberRole.MANAGER || group.managerUserId == member.userId) {
            return true
        }
        return member.featureOverrides[feature] ?: (feature in group.enabledFeatures)
    }

    fun unlockedFeaturesFor(
        group: AccountabilityGroup,
        member: GroupMember
    ): Set<UnlockableFeature> =
        UnlockableFeature.entries.filterTo( linkedSetOf() ) { feature ->
            isFeatureUnlocked(feature, group, member)
        }
}

class ValidateGoalAndHabitRulesUseCase {

    fun validateNewGoal(
        title: String,
        measurableMetric: String,
        targetValue: Int,
        horizon: GoalHorizon,
        priorityRank: GoalPriorityRank,
        existingMonthlyGoalsForPeriod: List<SmartGoal>
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("SMART গোলের স্পষ্ট শিরোনাম লিখুন"))
        }
        if (measurableMetric.isBlank() || targetValue <= 0) {
            return Result.failure(IllegalArgumentException("পরিমাপযোগ্য (Measurable) লক্ষ্য নির্ধারণ করুন"))
        }
        if (horizon == GoalHorizon.MONTHLY) {
            if (existingMonthlyGoalsForPeriod.size >= 2) {
                return Result.failure(
                    IllegalStateException("প্রতি মাসে সর্বোচ্চ ২টি গোল (Must Do ও Important) নির্ধারণ করা যাবে")
                )
            }
            if (existingMonthlyGoalsForPeriod.any { it.priorityRank == priorityRank }) {
                return Result.failure(
                    IllegalStateException("এই মাসে ইতিমধ্যেই একটি ${priorityRank.titleBn} রয়েছে")
                )
            }
        }
        return Result.success(Unit)
    }

    fun validateNewDailyTask(
        title: String,
        weeklyGoalId: String
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("টাস্কের নাম লিখুন"))
        }
        if (weeklyGoalId.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Daily To-Do এলোমেলো হতে পারবে না — অবশ্যই Weekly Goal-এর সাথে যুক্ত হতে হবে")
            )
        }
        return Result.success(Unit)
    }

    fun validateNewHabit(
        title: String,
        tier: HabitTier,
        targetDaysPerWeek: Int,
        existingHabitsInTier: List<Habit>
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("অভ্যাসের নাম লিখুন"))
        }
        if (targetDaysPerWeek !in 1..7) {
            return Result.failure(IllegalArgumentException("সপ্তাহে ১ থেকে ৭ দিনের লক্ষ্য দিন"))
        }
        val cap = tier.maxRecommended
        if (cap != null && existingHabitsInTier.size >= cap) {
            return Result.failure(
                IllegalStateException("${tier.titleBn} স্তরে সর্বোচ্চ ${cap}টি অভ্যাস রাখা যাবে")
            )
        }
        return Result.success(Unit)
    }

    fun validateGoalCascade(
        title: String,
        sixMonthTarget: Int,
        quarterTarget: Int,
        monthlyTarget: Int,
        weeklyTarget: Int
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("গোলের নাম লিখুন"))
        }
        if (sixMonthTarget <= 0 || quarterTarget <= 0 || monthlyTarget <= 0 || weeklyTarget <= 0) {
            return Result.failure(
                IllegalArgumentException("৬ মাস, কোয়ার্টার, মাসিক এবং সাপ্তাহিক — চারটি লক্ষ্যই ০-এর বেশি হতে হবে")
            )
        }
        return Result.success(Unit)
    }

    fun validateDefaultItemDeletion(isDefaultSeed: Boolean): Result<Unit> =
        if (isDefaultSeed) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException("শুধুমাত্র বাই-ডিফল্ট আইটেম ডিলিট করা যাবে; নিজস্ব সেট করা আইটেম নয়")
            )
        }
}

class RotateMonthlyCaptainUseCase {
    operator fun invoke(
        subTeam: SubTeam,
        teamMembers: List<GroupMember>,
        nextMonthKey: String
    ): Result<SubTeam> {
        val activeMembers = teamMembers.filter { it.status == MemberStatus.ACTIVE }
        if (activeMembers.isEmpty()) {
            return Result.failure(IllegalStateException("টিমে কোনো সক্রিয় সদস্য নেই"))
        }
        val currentIdx = activeMembers.indexOfFirst { it.id == subTeam.currentCaptainMemberId }
        val nextIdx = if (currentIdx < 0) 0 else (currentIdx + 1) % activeMembers.size
        val nextCaptain = activeMembers[nextIdx]

        return Result.success(
            subTeam.copy(
                currentCaptainMemberId = nextCaptain.id,
                captainMonthKey = nextMonthKey
            )
        )
    }
}

class CalculateGoalHierarchyRollupUseCase {

    fun computeRolledUpGoals(
        goals: List<SmartGoal>,
        progressLogs: List<DailyProgressLog>
    ): List<SmartGoal> {
        if (goals.isEmpty()) return emptyList()

        val sumsByWeeklyGoalId: Map<String, Int> = progressLogs
            .groupBy { it.weeklyGoalId }
            .mapValues { (_, logs) -> logs.sumOf { it.completedUnits } }

        val updatedById = LinkedHashMap<String, SmartGoal>(goals.size)
        goals.forEach { g ->
            if (g.horizon == GoalHorizon.WEEKLY) {
                val loggedSum = sumsByWeeklyGoalId[g.id] ?: 0
                updatedById[g.id] = g.copy(currentValue = loggedSum.coerceIn(0, g.targetValue))
            } else {
                updatedById[g.id] = g.copy(currentValue = 0)
            }
        }

        // Walk strictly bottom-up: MONTHLY (3) -> QUARTERLY (2) -> SIX_MONTH (1) -> ONE_YEAR (0)
        val parentHorizonsBottomUp = listOf(
            GoalHorizon.MONTHLY,
            GoalHorizon.QUARTERLY,
            GoalHorizon.SIX_MONTH,
            GoalHorizon.ONE_YEAR
        )

        parentHorizonsBottomUp.forEach { horizon ->
            goals.filter { it.horizon == horizon }.forEach { parent ->
                val children = updatedById.values.filter { it.parentGoalId == parent.id }
                val sameAdditiveUnit = children.isNotEmpty() &&
                    parent.unit != "%" &&
                    children.all { it.unit.equals(parent.unit, ignoreCase = true) }

                val rolledValue = if (children.isEmpty()) {
                    0
                } else if (sameAdditiveUnit || children.sumOf { it.targetValue } == parent.targetValue) {
                    children.sumOf { it.currentValue }.coerceIn(0, parent.targetValue)
                } else {
                    val avgPct = children.sumOf { it.progressPercent } / children.size
                    ((avgPct.toLong() * parent.targetValue.toLong()) / 100L).toInt()
                        .coerceIn(0, parent.targetValue)
                }
                updatedById[parent.id] = parent.copy(currentValue = rolledValue)
            }
        }

        return goals.map { original -> updatedById[original.id] ?: original }
    }

    fun validateDailyProgressLog(
        completedUnits: Int,
        logDateIso: String,
        todayIso: String
    ): Result<Unit> {
        if (completedUnits <= 0) {
            return Result.failure(IllegalArgumentException("সম্পন্ন কাজের পরিমাণ কমপক্ষে ১ হতে হবে"))
        }
        val logDate = runCatching { java.time.LocalDate.parse(logDateIso) }.getOrElse {
            return Result.failure(IllegalArgumentException("সঠিক তারিখ দিন (YYYY-MM-DD)"))
        }
        val today = runCatching { java.time.LocalDate.parse(todayIso) }.getOrElse {
            return Result.failure(IllegalArgumentException("আজকের তারিখ সঠিক নয়"))
        }

        if (logDate.isAfter(today)) {
            return Result.failure(IllegalStateException("ভবিষ্যতের তারিখে অগ্রিম আপডেট দেওয়া যাবে না"))
        }
        val daysBetween = java.time.temporal.ChronoUnit.DAYS.between(logDate, today)
        if (daysBetween > 2) {
            return Result.failure(
                IllegalStateException("৪৮ ঘণ্টার বেশি পুরনো তারিখে আপডেট লক হয়ে গেছে (অ্যান্টি-চিটিং সুরক্ষা)")
            )
        }
        return Result.success(Unit)
    }
}
