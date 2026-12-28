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
            if (entry.isCurrentActiveMonth || entry.isDefaultSeed) {
                entry.copy(amountBdt = (safeIncome * entry.pledgeRatePercent) / 100L)
            } else {
                entry
            }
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
        if (group.isSoloMode) return true
        // SELF_EDIT_DELETE_GOALS_HABITS applies to EVERYONE in a group (including Managers!)
        // so locking it enforces Peer/Manager deletion approval across the entire group.
        if (feature == UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS) {
            return member.featureOverrides[feature] ?: (feature in group.enabledFeatures)
        }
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
        targetValue: Double,
        horizon: GoalHorizon,
        priorityRank: GoalPriorityRank,
        existingMonthlyGoalsForPeriod: List<SmartGoal>
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("SMART গোলের স্পষ্ট শিরোনাম লিখুন"))
        }
        if (measurableMetric.isBlank() || targetValue <= 0.0) {
            return Result.failure(IllegalArgumentException("পরিমাপযোগ্য (Measurable) লক্ষ্য নির্ধারণ করুন"))
        }
        if (horizon == GoalHorizon.MONTHLY) {
            val countInTier = existingMonthlyGoalsForPeriod.count { it.priorityRank == priorityRank }
            if (countInTier >= 3) {
                return Result.failure(
                    IllegalStateException("${priorityRank.titleBn} স্তরে সর্বোচ্চ ৩টি গোল নির্ধারণ করা যাবে")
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
        scheduledDays: Set<RoutineDay>,
        existingHabitsInTier: List<Habit>
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("অভ্যাসের নাম লিখুন"))
        }
        if (scheduledDays.isEmpty()) {
            return Result.failure(IllegalArgumentException("সপ্তাহের অন্তত ১টি বার নির্বাচন করুন"))
        }
        val cap = tier.maxRecommended
        if (existingHabitsInTier.size >= cap) {
            return Result.failure(
                IllegalStateException("${tier.titleBn} স্তরে সর্বোচ্চ ${cap}টি অভ্যাস রাখা যাবে (১–৩টি অনুমোদিত)")
            )
        }
        return Result.success(Unit)
    }

    fun validateGoalCascade(
        title: String,
        sixMonthTarget: Double,
        quarterTarget: Double,
        monthlyTarget: Double,
        weeklyTarget: Double
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("গোলের নাম লিখুন"))
        }
        if (sixMonthTarget <= 0.0 || quarterTarget <= 0.0 || monthlyTarget <= 0.0 || weeklyTarget <= 0.0) {
            return Result.failure(
                IllegalArgumentException("৬ মাস, কোয়ার্টার, মাসিক এবং সাপ্তাহিক — চারটি লক্ষ্যই ০-এর বেশি হতে হবে")
            )
        }
        return Result.success(Unit)
    }

    /**
     * Resolves 4-level cascade numbers from user inputs.
     * When upper fields (monthly, quarter, 6-month) are left empty/null, they auto-multiply
     * bottom-up: monthly = weekly × 4, quarter = monthly × 3, sixMonth = quarter × 2.
     */
    fun resolveCascadeTargets(
        sixMonthInput: Double?,
        quarterInput: Double?,
        monthlyInput: Double?,
        weeklyInput: Double?
    ): CascadeTargets? {
        val w = weeklyInput?.takeIf { it > 0.0 } ?: return null
        val m = monthlyInput?.takeIf { it > 0.0 } ?: DecimalInputHelper.roundTo2(w * 4.0)
        val q = quarterInput?.takeIf { it > 0.0 } ?: DecimalInputHelper.roundTo2(m * 3.0)
        val s6 = sixMonthInput?.takeIf { it > 0.0 } ?: DecimalInputHelper.roundTo2(q * 2.0)
        return CascadeTargets(
            sixMonth = DecimalInputHelper.roundTo2(s6),
            quarter = DecimalInputHelper.roundTo2(q),
            monthly = DecimalInputHelper.roundTo2(m),
            weekly = DecimalInputHelper.roundTo2(w)
        )
    }

    /**
     * Computes exact proportional targets across all 4 horizons anchored at [anchorHorizon] = [anchorValue].
     * Weekly = 1x, Monthly = 4x, Quarter = 12x, 6-Month = 24x.
     */
    fun computeProportionalTargets(
        anchorHorizon: GoalHorizon,
        anchorValue: Double
    ): CascadeTargets? {
        if (anchorValue <= 0.0) return null
        return when (anchorHorizon) {
            GoalHorizon.WEEKLY -> CascadeTargets(
                sixMonth = DecimalInputHelper.roundTo2(anchorValue * 24.0),
                quarter = DecimalInputHelper.roundTo2(anchorValue * 12.0),
                monthly = DecimalInputHelper.roundTo2(anchorValue * 4.0),
                weekly = DecimalInputHelper.roundTo2(anchorValue)
            )
            GoalHorizon.MONTHLY -> CascadeTargets(
                sixMonth = DecimalInputHelper.roundTo2(anchorValue * 6.0),
                quarter = DecimalInputHelper.roundTo2(anchorValue * 3.0),
                monthly = DecimalInputHelper.roundTo2(anchorValue),
                weekly = DecimalInputHelper.roundTo2(anchorValue / 4.0)
            )
            GoalHorizon.QUARTERLY -> CascadeTargets(
                sixMonth = DecimalInputHelper.roundTo2(anchorValue * 2.0),
                quarter = DecimalInputHelper.roundTo2(anchorValue),
                monthly = DecimalInputHelper.roundTo2(anchorValue / 3.0),
                weekly = DecimalInputHelper.roundTo2(anchorValue / 12.0)
            )
            GoalHorizon.SIX_MONTH, GoalHorizon.ONE_YEAR -> CascadeTargets(
                sixMonth = DecimalInputHelper.roundTo2(anchorValue),
                quarter = DecimalInputHelper.roundTo2(anchorValue / 2.0),
                monthly = DecimalInputHelper.roundTo2(anchorValue / 6.0),
                weekly = DecimalInputHelper.roundTo2(anchorValue / 24.0)
            )
        }
    }

    fun evaluateGoalQuota(existingGoals: List<SmartGoal>): GoalQuotaStatus {
        val userGoals = existingGoals.filter { !it.isDefaultSeed }
        val parentIdsWithChildren = userGoals.mapNotNull { it.parentGoalId }.toSet()

        // Multiple progressive weekly goals (Week 1, Week 2, Week 3, Week 4) under the same
        // Monthly parent belong to ONE cascade initiative, not separate quota slots.
        val cascadeWeeklies = userGoals.filter {
            it.horizon == GoalHorizon.WEEKLY && it.parentGoalId != null
        }
        val uniqueCascadeInitiatives = cascadeWeeklies.distinctBy { it.parentGoalId }

        val standaloneQuarterlies = userGoals.filter {
            it.horizon == GoalHorizon.QUARTERLY &&
                it.parentGoalId == null &&
                it.id !in parentIdsWithChildren
        }
        val standaloneWeeklies = userGoals.filter {
            it.horizon == GoalHorizon.WEEKLY && it.parentGoalId == null
        }
        val standaloneMonthlies = userGoals.filter {
            it.horizon == GoalHorizon.MONTHLY &&
                it.parentGoalId == null &&
                it.id !in parentIdsWithChildren
        }
        val p1Count = uniqueCascadeInitiatives.count { it.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO }
        val p2Count = uniqueCascadeInitiatives.count { it.priorityRank == GoalPriorityRank.SECONDARY_IMPORTANT }
        val qoCount = standaloneQuarterlies.size
        val woCount = standaloneWeeklies.size
        val moCount = standaloneMonthlies.size
        return GoalQuotaStatus(
            primaryCascadeCount = p1Count,
            secondaryCascadeCount = p2Count,
            standaloneQuarterlyCount = qoCount,
            standaloneWeeklyCount = woCount,
            standaloneMonthlyCount = moCount,
            totalActiveInitiatives = p1Count + p2Count + qoCount + woCount + moCount
        )
    }

    fun validateGoalCreationWithQuota(
        title: String,
        scope: GoalCreationScope,
        priorityRank: GoalPriorityRank,
        existingGoals: List<SmartGoal>,
        relaxedLock: Boolean = false
    ): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("গোলের নাম লিখুন"))
        }
        if (relaxedLock) return Result.success(Unit)
        val quota = evaluateGoalQuota(existingGoals)
        if (quota.remainingTotalSlots <= 0) {
            return Result.failure(
                IllegalStateException("সর্বোচ্চ ৬টি গোলের কোটা পূর্ণ হয়ে গেছে (মোট ৬টি গোল অনুমোদিত)।")
            )
        }
        return when (scope) {
            GoalCreationScope.QUARTERLY_ONLY -> if (!quota.canCreateQuarterlyOnly) {
                Result.failure(IllegalStateException("শুধু কোয়ার্টার গোল সর্বোচ্চ ২টি সেট করা যাবে।"))
            } else {
                Result.success(Unit)
            }
            GoalCreationScope.WEEKLY_ONLY -> if (!quota.canCreateWeeklyOnly) {
                Result.failure(IllegalStateException("শুধু সাপ্তাহিক গোল সর্বোচ্চ ১টি সেট করা যাবে।"))
            } else {
                Result.success(Unit)
            }
            GoalCreationScope.MONTHLY_ONLY -> if (!quota.canCreateMonthlyOnly) {
                Result.failure(IllegalStateException("শুধু মাসিক গোল সর্বোচ্চ ১টি সেট করা যাবে।"))
            } else {
                Result.success(Unit)
            }
            GoalCreationScope.FULL_CASCADE -> if (!quota.canCreateCascadeIn(priorityRank)) {
                Result.failure(
                    IllegalStateException(
                        "${priorityRank.titleBn} স্তরে আর নতুন গোল সেট করা যাবে না (প্রতি প্রাধান্যে সর্বোচ্চ ৩টি এবং মোট ৬টি কোটা)।"
                    )
                )
            } else {
                Result.success(Unit)
            }
        }
    }

    fun validateGoalCascadeWithLimit(
        title: String,
        sixMonthTarget: Double,
        quarterTarget: Double,
        monthlyTarget: Double,
        weeklyTarget: Double,
        priorityRank: GoalPriorityRank,
        existingWeeklyGoals: List<SmartGoal>
    ): Result<Unit> {
        val baseCheck = validateGoalCascade(
            title = title,
            sixMonthTarget = sixMonthTarget,
            quarterTarget = quarterTarget,
            monthlyTarget = monthlyTarget,
            weeklyTarget = weeklyTarget
        )
        if (baseCheck.isFailure) return baseCheck

        return validateGoalCreationWithQuota(
            title = title,
            scope = GoalCreationScope.FULL_CASCADE,
            priorityRank = priorityRank,
            existingGoals = existingWeeklyGoals
        )
    }

    fun validateDefaultItemDeletion(isDefaultSeed: Boolean): Result<Unit> =
        if (isDefaultSeed) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException("শুধুমাত্র বাই-ডিফল্ট আইটেম ডিলিট করা যাবে; নিজস্ব সেট করা আইটেম নয়")
            )
        }

    fun validateDirectUserDeletion(
        targetType: DeletionTargetType,
        isDefaultSeed: Boolean,
        isManager: Boolean,
        ownerUserId: String = "",
        actorUserId: String = "",
        isSuperAdmin: Boolean = false
    ): Result<Unit> {
        if (isDefaultSeed || isSuperAdmin) {
            return Result.success(Unit)
        }
        // Even a Manager cannot directly delete their OWN Goal/Habit — must request another Manager!
        if (isManager && ownerUserId.isNotBlank() && actorUserId.isNotBlank() && ownerUserId == actorUserId) {
            return Result.failure(
                IllegalStateException(
                    "ম্যানেজার নিজের ${targetType.titleBn} সরাসরি ডিলিট করতে পারবেন না — অন্য ম্যানেজারের অনুমোদনের জন্য আবেদন করুন।"
                )
            )
        }
        return if (isManager) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException(
                    "ইউজারের তৈরি ${targetType.titleBn} সরাসরি ডিলিট করা যাবে না — ম্যানেজারের অনুমতির জন্য আবেদন করুন"
                )
            )
        }
    }

    /**
     * Enforces Peer-Manager Deletion Rule:
     * - Regular member's deletion request -> ANY active Manager of the group (or Super Admin) can approve.
     * - Manager's OWN deletion request -> ONLY ANOTHER Manager (`requesterUserId != approverUserId`)
     *   or Super Admin can approve!
     */
    fun validatePeerManagerDeletionApproval(
        request: DeletionRequest,
        approverUserId: String,
        isApproverGroupManager: Boolean,
        isApproverSuperAdmin: Boolean = false
    ): Result<Unit> {
        if (!isApproverGroupManager && !isApproverSuperAdmin) {
            return Result.failure(
                IllegalStateException("শুধুমাত্র গ্রুপ ম্যানেজার বা সুপার অ্যাডমিন ডিলিট আবেদন অনুমোদন করতে পারবেন")
            )
        }
        if (request.requesterUserId == approverUserId && !isApproverSuperAdmin) {
            return Result.failure(
                IllegalStateException(
                    "ম্যানেজার নিজের গোল বা অভ্যাস ডিলিটের আবেদন নিজে অনুমোদন করতে পারবেন না। গ্রুপের অন্য ম্যানেজার বা সুপার অ্যাডমিনের অনুমোদন প্রয়োজন।"
                )
            )
        }
        return Result.success(Unit)
    }

    fun validateHabitDateToggle(
        habit: Habit,
        targetDateIso: String,
        now: java.time.LocalDateTime = java.time.LocalDateTime.now()
    ): Result<Unit> {
        val deadlineCheck = validateUpdateDeadline(targetDateIso, now)
        if (deadlineCheck.isFailure) return deadlineCheck
        val targetDate = java.time.LocalDate.parse(targetDateIso)
        val routineDay = RoutineDay.fromIsoDayOfWeek(targetDate.dayOfWeek.value)
        val alreadyChecked = targetDateIso in habit.completedDates
        if (habit.scheduledDays.isNotEmpty() && routineDay !in habit.scheduledDays && !alreadyChecked) {
            return Result.failure(
                IllegalStateException(
                    "এই অভ্যাসটি ${routineDay.fullBn}-এ নির্ধারিত নয় (শুধুমাত্র নির্ধারিত বারে টিক দেওয়া যাবে)"
                )
            )
        }
        return Result.success(Unit)
    }

    fun calculateHabitStreak(
        habit: Habit,
        today: java.time.LocalDate = java.time.LocalDate.now()
    ): Int {
        val qualifyingDates = if (habit.isMeasurable) {
            val fromUnits = habit.dailyLoggedUnits.entries
                .filter { (_, units) ->
                    habit.dailyTargetValue > 0.0 && (units / habit.dailyTargetValue) + 1e-9 >= 0.80
                }
                .map { it.key }
                .toSet()
            fromUnits + habit.completedDates
        } else {
            habit.completedDates
        }
        return calculateHabitStreak(habit.scheduledDays, qualifyingDates, today)
    }

    fun calculateHabitStreak(
        scheduledDays: Set<RoutineDay>,
        completedDates: Set<String>,
        today: java.time.LocalDate = java.time.LocalDate.now()
    ): Int {
        if (completedDates.isEmpty()) return 0
        var streak = 0
        for (daysAgo in 0..365) {
            val d = today.minusDays(daysAgo.toLong())
            val routineDay = RoutineDay.fromIsoDayOfWeek(d.dayOfWeek.value)
            if (scheduledDays.isNotEmpty() && routineDay !in scheduledDays) {
                continue
            }
            val iso = d.toString()
            if (iso in completedDates) {
                streak++
            } else if (daysAgo == 0) {
                // Today is still in progress; don't break an active streak before midnight
                continue
            } else {
                break
            }
        }
        return streak
    }

    /**
     * Today's To-Do & Habit updates remain open on the target day and until 12:00 AM midnight
     * ending the very next calendar day (e.g. Nov 3 stays editable before Nov 5 00:00:00).
     */
    fun isWithinNextDayMidnightDeadline(
        targetDateIso: String,
        now: java.time.LocalDateTime = java.time.LocalDateTime.now()
    ): Boolean {
        val targetDate = runCatching { java.time.LocalDate.parse(targetDateIso) }.getOrNull() ?: return false
        if (targetDate.isAfter(now.toLocalDate())) return false
        val cutoff = targetDate.plusDays(2).atStartOfDay()
        return now.isBefore(cutoff)
    }

    fun remainingDurationUntilMidnightDeadline(
        targetDateIso: String,
        now: java.time.LocalDateTime = java.time.LocalDateTime.now()
    ): java.time.Duration? {
        if (!isWithinNextDayMidnightDeadline(targetDateIso, now)) return null
        val targetDate = java.time.LocalDate.parse(targetDateIso)
        return java.time.Duration.between(now, targetDate.plusDays(2).atStartOfDay())
    }

    fun validateUpdateDeadline(
        targetDateIso: String,
        now: java.time.LocalDateTime = java.time.LocalDateTime.now()
    ): Result<Unit> {
        val targetDate = runCatching { java.time.LocalDate.parse(targetDateIso) }.getOrElse {
            return Result.failure(IllegalArgumentException("সঠিক তারিখ পাওয়া যায়নি"))
        }
        if (targetDate.isAfter(now.toLocalDate())) {
            return Result.failure(IllegalStateException("⏳ ভবিষ্যতের তারিখে অগ্রিম আপডেট দেওয়া যাবে না"))
        }
        val cutoff = targetDate.plusDays(2).atStartOfDay()
        if (!now.isBefore(cutoff)) {
            return Result.failure(
                IllegalStateException(
                    "🔒 $targetDateIso-এর আপডেটের সময়সীমা (পরবর্তী দিন রাত ১২:০০টা) শেষ হয়ে গেছে"
                )
            )
        }
        return Result.success(Unit)
    }

    fun weekDateForHabitIndex(
        dayIndex: Int,
        today: java.time.LocalDate = java.time.LocalDate.now()
    ): java.time.LocalDate {
        val daysSinceSaturday = (today.dayOfWeek.value + 1) % 7
        val weekSaturday = today.minusDays(daysSinceSaturday.toLong())
        return weekSaturday.plusDays(dayIndex.coerceIn(0, 6).toLong())
    }

    fun validateGoalDialogInput(
        title: String,
        isCustomUnit: Boolean,
        customUnitText: String,
        scope: GoalCreationScope,
        parsedSixMonth: Double?,
        parsedQuarter: Double?,
        parsedMonthly: Double?,
        parsedWeekly: Double?,
        priorityRank: GoalPriorityRank?,
        quotaStatus: GoalQuotaStatus,
        isBangla: Boolean,
        relaxedLock: Boolean = false
    ): String? {
        if (priorityRank == null) {
            return if (isBangla) {
                "অনুগ্রহ করে প্রথমে ১ম প্রাধান্য (সোনালি) অথবা ২য় প্রাধান্য (সিলভার) নির্বাচন করুন।"
            } else {
                "Please select 1st Priority (Gold) or 2nd Priority (Silver) first."
            }
        }
        if (title.isBlank()) {
            return if (isBangla) "অনুগ্রহ করে গোলের নাম লিখুন।" else "Please enter the Goal title."
        }
        if (isCustomUnit && customUnitText.isBlank()) {
            return if (isBangla) {
                "আপনি 'কাস্টম' একক সিলেক্ট করেছেন — অনুগ্রহ করে কাস্টম এককের নাম লিখুন (যেমন: মিনিট, সূরা, মাইল) অথবা অন্য একটি একক বেছে নিন।"
            } else {
                "Custom unit is selected — please type a custom unit name or choose one of the presets."
            }
        }
        if (!relaxedLock && quotaStatus.remainingTotalSlots <= 0) {
            return if (isBangla) {
                "মোট ৬টি গোলের কোটা পূর্ণ হয়ে গেছে — নতুন গোল সেট করতে হলে আগের কোনো গোল কমান।"
            } else {
                "Maximum 6 total goals reached."
            }
        }
        when (scope) {
            GoalCreationScope.FULL_CASCADE -> {
                if (parsedWeekly == null || parsedWeekly <= 0.0) {
                    return if (isBangla) {
                        "অনুগ্রহ করে অন্তত সাপ্তাহিক লক্ষ্য সংখ্যা লিখুন (বাকি ৩টি স্তর স্বয়ংক্রিয়ভাবে হিসাব হবে)।"
                    } else {
                        "Please enter a valid Weekly target number (upper levels auto-calculate on Save)."
                    }
                }
                val resolved = resolveCascadeTargets(parsedSixMonth, parsedQuarter, parsedMonthly, parsedWeekly)
                if (resolved != null && (
                        resolved.monthly < resolved.weekly ||
                            resolved.quarter < resolved.monthly ||
                            resolved.sixMonth < resolved.quarter
                        )
                ) {
                    return if (isBangla) {
                        "লক্ষ্যের ক্রম সঠিক নয়: সাপ্তাহিক ≤ মাসিক ≤ কোয়ার্টার ≤ ৬ মাস হতে হবে।"
                    } else {
                        "Target hierarchy must be non-decreasing: Weekly ≤ Monthly ≤ Quarter ≤ 6-Month."
                    }
                }
                if (!relaxedLock && !quotaStatus.canCreateCascadeIn(priorityRank)) {
                    return if (isBangla) {
                        "${priorityRank.titleBn} স্তরে আর নতুন ৪-স্তরের গোল নেওয়া যাচ্ছে না (প্রতি স্তরে সর্বোচ্চ ৩টি এবং মোট ৬টি সীমা)।"
                    } else {
                        "Quota reached for ${priorityRank.titleEn} (max 3 per tier, 6 total)."
                    }
                }
            }
            GoalCreationScope.QUARTERLY_ONLY -> {
                if (!relaxedLock && !quotaStatus.canCreateQuarterlyOnly) {
                    return if (isBangla) {
                        "শুধু কোয়ার্টার গোল সর্বোচ্চ ২টি সেট করা যাবে।"
                    } else {
                        "Maximum 2 Quarterly-Only goals allowed."
                    }
                }
                if (parsedQuarter == null || parsedQuarter <= 0.0) {
                    return if (isBangla) "অনুগ্রহ করে ৩ মাসের (কোয়ার্টার) লক্ষ্য সংখ্যা লিখুন।" else "Please enter the 3-Month (Quarterly) target number."
                }
                if (parsedMonthly != null && parsedMonthly > parsedQuarter) {
                    return if (isBangla) "মাসিক লক্ষ্য কোয়ার্টার লক্ষ্যের চেয়ে বড় হতে পারবে না।" else "Monthly target cannot exceed Quarterly target."
                }
                if (parsedWeekly != null && parsedMonthly != null && parsedWeekly > parsedMonthly) {
                    return if (isBangla) "সাপ্তাহিক লক্ষ্য মাসিক লক্ষ্যের চেয়ে বড় হতে পারবে না।" else "Weekly target cannot exceed Monthly target."
                }
            }
            GoalCreationScope.WEEKLY_ONLY -> {
                if (!relaxedLock && !quotaStatus.canCreateWeeklyOnly) {
                    return if (isBangla) {
                        "শুধু সাপ্তাহিক গোল সর্বোচ্চ ১টি সেট করা যাবে।"
                    } else {
                        "Maximum 1 Weekly-Only goal allowed."
                    }
                }
                if (parsedWeekly == null || parsedWeekly <= 0.0) {
                    return if (isBangla) "অনুগ্রহ করে সাপ্তাহিক লক্ষ্য সংখ্যা লিখুন।" else "Please enter the Weekly target number."
                }
            }
            GoalCreationScope.MONTHLY_ONLY -> {
                if (!relaxedLock && !quotaStatus.canCreateMonthlyOnly) {
                    return if (isBangla) {
                        "শুধু মাসিক গোল সর্বোচ্চ ১টি সেট করা যাবে।"
                    } else {
                        "Maximum 1 Monthly-Only goal allowed."
                    }
                }
                if (parsedMonthly == null || parsedMonthly <= 0.0) {
                    return if (isBangla) "অনুগ্রহ করে মাসিক লক্ষ্য সংখ্যা লিখুন।" else "Please enter the Monthly target number."
                }
            }
        }
        return null
    }

    fun validateHabitDialogInput(
        title: String,
        tier: HabitTier,
        tierCount: Int,
        selectedDays: Set<RoutineDay>,
        isBangla: Boolean,
        measurementMode: HabitMeasurementMode = HabitMeasurementMode.CHECKBOX,
        parsedDailyTarget: Double? = 1.0,
        isCustomUnit: Boolean = false,
        customUnitText: String = "",
        isEditingExisting: Boolean = false
    ): String? {
        if (title.isBlank()) {
            return if (isBangla) "অনুগ্রহ করে অভ্যাসের নাম লিখুন।" else "Please enter the Habit name."
        }
        if (!isEditingExisting && tierCount >= tier.maxRecommended) {
            return if (isBangla) {
                "${tier.titleBn} স্তরে সর্বোচ্চ ${tier.maxRecommended}টি অভ্যাস পূর্ণ হয়ে গেছে — অন্য প্রাধান্য স্তর সিলেক্ট করুন।"
            } else {
                "${tier.titleEn} has reached max ${tier.maxRecommended} habits — choose another priority tier."
            }
        }
        if (selectedDays.isEmpty()) {
            return if (isBangla) {
                "অভ্যাসটি কোন কোন বারে করতে চান তা উপরের ৭টি বার থেকে সিলেক্ট করুন (অন্তত ১টি) অথবা 'প্রতিদিন (৭)' চাপুন।"
            } else {
                "Select at least 1 weekday from the 7 day chips or tap Every Day."
            }
        }
        if (measurementMode == HabitMeasurementMode.MEASURABLE) {
            if (parsedDailyTarget == null || parsedDailyTarget <= 0.0) {
                return if (isBangla) {
                    "সংখ্যাভিত্তিক অভ্যাসের জন্য দৈনিক লক্ষ্য সংখ্যা ০-এর বেশি দিন (যেমন: ৫, ১০, ৩০)।"
                } else {
                    "Enter a valid daily target greater than 0 (e.g. 5, 10, 30)."
                }
            }
            if (isCustomUnit && customUnitText.isBlank()) {
                return if (isBangla) {
                    "কাস্টম এককের নাম লিখুন (যেমন: ওয়াক্ত, পৃষ্ঠা, মিনিট) অথবা তালিকা থেকে বেছে নিন।"
                } else {
                    "Type a custom unit name (e.g., Waqt, Pages, Minutes) or select a preset."
                }
            }
        }
        return null
    }

    fun validateDailyTodoInput(
        title: String,
        isDateLocked: Boolean,
        isBangla: Boolean
    ): String? {
        if (isDateLocked) {
            return if (isBangla) {
                "🔒 এই তারিখের আপডেটের সময়সীমা (পরবর্তী দিন রাত ১২:০০টা) শেষ হয়ে গেছে।"
            } else {
                "🔒 Deadline (12:00 AM next night) for this date has expired."
            }
        }
        if (title.isBlank()) {
            return if (isBangla) "অনুগ্রহ করে To-Do কাজের নাম লিখুন।" else "Please enter the To-Do task title."
        }
        return null
    }

    fun validateTimeTrackingInput(
        plannedTotalMin: Int,
        enteredWorkedMin: Int,
        hasExistingActual: Boolean,
        isAddSessionMode: Boolean,
        isBangla: Boolean,
        plannedMinsPart: Int = 0,
        workedMinsPart: Int = 0,
        resultingActualMin: Int = enteredWorkedMin
    ): String? {
        if (plannedMinsPart !in 0..59 || workedMinsPart !in 0..59) {
            return if (isBangla) {
                "মিনিটের ঘরে ০ থেকে ৫৯-এর মধ্যে সংখ্যা লিখুন।"
            } else {
                "Minutes must be between 0 and 59."
            }
        }
        if (plannedTotalMin <= 0) {
            return if (isBangla) {
                "অনুগ্রহ করে পরিকল্পিত সময় (ঘণ্টা বা মিনিট) ০-এর বেশি দিন।"
            } else {
                "Please enter planned time (hours or minutes) greater than 0."
            }
        }
        if (plannedTotalMin > 1_440) {
            return if (isBangla) {
                "১ দিনে পরিকল্পিত সময় সর্বোচ্চ ২৪ ঘণ্টা (১,৪৪০ মিনিট) দেওয়া যাবে।"
            } else {
                "Planned time cannot exceed 24 hours (1,440 minutes) in a day."
            }
        }
        if (hasExistingActual && isAddSessionMode && enteredWorkedMin <= 0) {
            return if (isBangla) {
                "যোগ করার জন্য কাজের ঘণ্টা বা মিনিট লিখুন অথবা 'মোট সময় সেট' ট্যাবে যান।"
            } else {
                "Enter worked hours/minutes to add, or switch to 'Set Total'."
            }
        }
        if (resultingActualMin > 1_440) {
            return if (isBangla) {
                "১ দিনে মোট কাজের সময় ২৪ ঘণ্টার (১,৪৪০ মিনিট) বেশি হতে পারবে না।"
            } else {
                "Total worked time cannot exceed 24 hours (1,440 minutes) in a day."
            }
        }
        return null
    }

    fun validateOnboardingInput(
        fullName: String,
        email: String,
        incomeText: String,
        agreed: Boolean,
        isBangla: Boolean
    ): String? {
        if (fullName.isBlank()) {
            return if (isBangla) "অনুগ্রহ করে আপনার পূর্ণ নাম লিখুন।" else "Please enter your full name."
        }
        val cleanEmail = email.trim()
        val emailValid = cleanEmail.isNotBlank() &&
            !cleanEmail.contains(' ') &&
            cleanEmail.indexOf('@') > 0 &&
            cleanEmail.substringAfter('@').contains('.') &&
            cleanEmail.substringAfterLast('.').length >= 2
        if (!emailValid) {
            return if (isBangla) {
                "অনুগ্রহ করে সঠিক ইমেইল ঠিকানা লিখুন (উদা: name@example.com)।"
            } else {
                "Please enter a valid email address (e.g. name@example.com)."
            }
        }
        if ((incomeText.toLongOrNull() ?: 0L) <= 0L) {
            return if (isBangla) "অনুগ্রহ করে আপনার মাসিক আয় (৳) সঠিকভাবে লিখুন।" else "Please enter a valid monthly income."
        }
        if (!agreed) {
            return if (isBangla) {
                "সামনে এগোতে নিচের অঙ্গীকারনামার সম্মতি চেকবক্সে টিক দিন।"
            } else {
                "Please check the covenant agreement box before continuing."
            }
        }
        return null
    }

    fun isValidEmailFormat(email: String): Boolean {
        val cleanEmail = email.trim()
        return cleanEmail.isNotBlank() &&
            !cleanEmail.contains(' ') &&
            cleanEmail.indexOf('@') > 0 &&
            cleanEmail.substringAfter('@').contains('.') &&
            cleanEmail.substringAfterLast('.').length >= 2
    }

    fun validateSignUpOtpRequestInput(
        fullName: String,
        email: String,
        isBangla: Boolean
    ): String? {
        if (fullName.trim().length < 2) {
            return if (isBangla) "অনুগ্রহ করে আপনার পূর্ণ নাম লিখুন।" else "Please enter your full name."
        }
        if (!isValidEmailFormat(email)) {
            return if (isBangla) "অনুগ্রহ করে সঠিক ইমেইল ঠিকানা লিখুন।" else "Please enter a valid email address."
        }
        return null
    }

    fun validateOtpAndPasswordInput(
        otpCode: String,
        password: String,
        isBangla: Boolean
    ): String? {
        val cleanOtp = otpCode.trim()
        if (cleanOtp.length < 6 || !cleanOtp.all { it.isDigit() }) {
            return if (isBangla) "ইমেইলে পাঠানো ৬-সংখ্যার সঠিক OTP কোড লিখুন।" else "Please enter the valid 6-digit OTP code."
        }
        if (password.length < 6) {
            return if (isBangla) "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।" else "Password must be at least 6 characters."
        }
        return null
    }

    fun validatePasswordLoginInput(
        email: String,
        password: String,
        isBangla: Boolean
    ): String? {
        if (!isValidEmailFormat(email)) {
            return if (isBangla) "অনুগ্রহ করে সঠিক ইমেইল ঠিকানা লিখুন।" else "Please enter a valid email address."
        }
        if (password.isBlank()) {
            return if (isBangla) "অনুগ্রহ করে পাসওয়ার্ড লিখুন।" else "Please enter your password."
        }
        return null
    }

    fun validateWeeklyReviewInput(
        target: String,
        completed: String,
        isBangla: Boolean
    ): String? {
        if (target.isBlank()) {
            return if (isBangla) "অনুগ্রহ করে এই সপ্তাহের 'Weekly Target' লিখুন।" else "Please enter your Weekly Target."
        }
        if (completed.isBlank()) {
            return if (isBangla) "কতটুকু Complete হয়েছে তা লিখুন।" else "Please describe what was completed."
        }
        return null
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

class CalculateGoalHierarchyRollupUseCase(
    private val timelineCalculator: GoalTimelineCalculator = GoalTimelineCalculator()
) {

    fun computeRolledUpGoals(
        goals: List<SmartGoal>,
        progressLogs: List<DailyProgressLog>,
        todayIso: String = java.time.LocalDate.now().toString()
    ): List<SmartGoal> {
        if (goals.isEmpty()) return emptyList()

        val logsByGoalId: Map<String, List<DailyProgressLog>> =
            progressLogs.groupBy { it.weeklyGoalId }

        val childrenByParentId = goals.filter { it.parentGoalId != null }.groupBy { it.parentGoalId!! }

        val updatedById = LinkedHashMap<String, SmartGoal>(goals.size)
        goals.forEach { g ->
            if (g.horizon == GoalHorizon.WEEKLY) {
                val logsForGoal = logsByGoalId[g.id].orEmpty()
                val loggedSum = if (g.startDateIso.isNotBlank()) {
                    val siblingWeeklies = g.parentGoalId?.let { childrenByParentId[it] }
                        ?.filter { it.horizon == GoalHorizon.WEEKLY }
                        .orEmpty()
                    val explicitStart = runCatching { java.time.LocalDate.parse(g.startDateIso) }.getOrNull()
                    val explicitDue = g.dueDateIso.takeIf { it.isNotBlank() }
                        ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                    val hasOwnWeekBounds = explicitStart != null &&
                        explicitDue != null &&
                        java.time.temporal.ChronoUnit.DAYS.between(explicitStart, explicitDue) in 0L..7L

                    val activeWeek = timelineCalculator.computeActiveWeekTimeline(
                        startDateIso = g.startDateIso,
                        todayIso = todayIso,
                        fallbackPeriodLabel = g.periodLabel
                    )
                    val activeWs = java.time.LocalDate.parse(activeWeek.weekStartIso)
                    val activeWe = java.time.LocalDate.parse(activeWeek.weekEndIso)

                    val hasLogsInActiveCalendarWeek = logsForGoal.any { log ->
                        val d = effectiveLogDate(log)
                        d != null && !d.isBefore(activeWs) && !d.isAfter(activeWe)
                    }

                    val (ws, we) = if (hasOwnWeekBounds && (siblingWeeklies.size > 1 || !hasLogsInActiveCalendarWeek)) {
                        explicitStart to explicitDue
                    } else {
                        activeWs to activeWe
                    }

                    logsForGoal.filter { log ->
                        val d = effectiveLogDate(log)
                        d == null || (!d.isBefore(ws) && !d.isAfter(we))
                    }.sumOf { it.completedUnits }
                } else {
                    logsForGoal.sumOf { it.completedUnits }
                }
                updatedById[g.id] = g.copy(
                    currentValue = DecimalInputHelper.roundTo2(loggedSum).coerceIn(0.0, g.targetValue)
                )
            } else {
                updatedById[g.id] = g.copy(currentValue = 0.0)
            }
        }

        fun collectDescendantWeeklyGoals(goalId: String): List<SmartGoal> {
            val direct = childrenByParentId[goalId].orEmpty()
            val result = ArrayList<SmartGoal>()
            direct.forEach { child ->
                if (child.horizon == GoalHorizon.WEEKLY) {
                    result.add(child)
                } else {
                    result.addAll(collectDescendantWeeklyGoals(child.id))
                }
            }
            return result
        }

        fun collectDescendantMonthlyGoals(goalId: String): List<SmartGoal> {
            val direct = childrenByParentId[goalId].orEmpty()
            val result = ArrayList<SmartGoal>()
            direct.forEach { child ->
                if (child.horizon == GoalHorizon.MONTHLY) {
                    result.add(child)
                } else {
                    result.addAll(collectDescendantMonthlyGoals(child.id))
                }
            }
            return result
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

                val childrenTargetScaled = DecimalInputHelper.toScaled100(children.sumOf { it.targetValue })
                val parentTargetScaled = DecimalInputHelper.toScaled100(parent.targetValue)

                val rolledValue = if (children.isEmpty()) {
                    if (horizon == GoalHorizon.MONTHLY || horizon == GoalHorizon.QUARTERLY) {
                        val monthsCycle = if (horizon == GoalHorizon.QUARTERLY) 3 else 1
                        val window = timelineCalculator.activeHorizonWindow(
                            startDateIso = parent.startDateIso,
                            monthsPerCycle = monthsCycle,
                            todayIso = todayIso
                        )
                        val directSum = logsByGoalId[parent.id].orEmpty().filter { log ->
                            if (window == null) true
                            else {
                                val d = effectiveLogDate(log)
                                d == null || (!d.isBefore(window.first) && !d.isAfter(window.second))
                            }
                        }.sumOf { it.completedUnits }
                        DecimalInputHelper.roundTo2(directSum).coerceIn(0.0, parent.targetValue)
                    } else {
                        0.0
                    }
                } else if (sameAdditiveUnit || childrenTargetScaled == parentTargetScaled) {
                    val descendantWeeklies = collectDescendantWeeklyGoals(parent.id)
                    if (descendantWeeklies.isNotEmpty()) {
                        val monthsInHorizon = when (horizon) {
                            GoalHorizon.MONTHLY -> 1
                            GoalHorizon.QUARTERLY -> 3
                            GoalHorizon.SIX_MONTH -> 6
                            GoalHorizon.ONE_YEAR -> 12
                            GoalHorizon.WEEKLY -> 0
                        }
                        val window = timelineCalculator.activeHorizonWindow(
                            startDateIso = parent.startDateIso,
                            monthsPerCycle = monthsInHorizon,
                            todayIso = todayIso
                        )
                        val weeklyUnitsSum = descendantWeeklies.sumOf { wg ->
                            val filteredLogs = logsByGoalId[wg.id].orEmpty().filter { log ->
                                if (window == null) true
                                else {
                                    val d = effectiveLogDate(log)
                                    d == null || (!d.isBefore(window.first) && !d.isAfter(window.second))
                                }
                            }
                            sumLogsCappedPerWeekBucket(wg, filteredLogs)
                        }
                        // B-07: Include end-of-month Buffer/Catch-up logs (Days 29..31) logged directly
                        // onto this Monthly goal (or onto descendant Monthly goals for Q/6M rollups).
                        val monthlyIdsForBuffer = if (horizon == GoalHorizon.MONTHLY) {
                            listOf(parent.id)
                        } else {
                            collectDescendantMonthlyGoals(parent.id).map { it.id }
                        }
                        val bufferUnitsSum = monthlyIdsForBuffer.sumOf { mId ->
                            logsByGoalId[mId].orEmpty().filter { log ->
                                if (window == null) true
                                else {
                                    val d = effectiveLogDate(log)
                                    d == null || (!d.isBefore(window.first) && !d.isAfter(window.second))
                                }
                            }.sumOf { it.completedUnits }
                        }
                        DecimalInputHelper.roundTo2(weeklyUnitsSum + bufferUnitsSum)
                            .coerceIn(0.0, parent.targetValue)
                    } else {
                        DecimalInputHelper.roundTo2(children.sumOf { it.currentValue })
                            .coerceIn(0.0, parent.targetValue)
                    }
                } else if (parent.unit == "%" && parent.startDateIso.isNotBlank()) {
                    val descendantWeeklies = collectDescendantWeeklyGoals(parent.id)
                    if (descendantWeeklies.isNotEmpty()) {
                        val monthsInHorizon = when (horizon) {
                            GoalHorizon.MONTHLY -> 1
                            GoalHorizon.QUARTERLY -> 3
                            GoalHorizon.SIX_MONTH -> 6
                            GoalHorizon.ONE_YEAR -> 12
                            GoalHorizon.WEEKLY -> 0
                        }
                        val weeksInHorizon = (monthsInHorizon * 4).coerceAtLeast(1)
                        val window = timelineCalculator.activeHorizonWindow(
                            startDateIso = parent.startDateIso,
                            monthsPerCycle = monthsInHorizon,
                            todayIso = todayIso
                        )
                        val weeklyCumulative = descendantWeeklies.sumOf { wg ->
                            val filteredLogs = logsByGoalId[wg.id].orEmpty().filter { log ->
                                if (window == null) true
                                else {
                                    val d = effectiveLogDate(log)
                                    d == null || (!d.isBefore(window.first) && !d.isAfter(window.second))
                                }
                            }
                            sumLogsCappedPerWeekBucket(wg, filteredLogs)
                        }
                        val monthlyIdsForBuffer = if (horizon == GoalHorizon.MONTHLY) {
                            listOf(parent.id)
                        } else {
                            collectDescendantMonthlyGoals(parent.id).map { it.id }
                        }
                        val bufferCumulative = monthlyIdsForBuffer.sumOf { mId ->
                            logsByGoalId[mId].orEmpty().filter { log ->
                                if (window == null) true
                                else {
                                    val d = effectiveLogDate(log)
                                    d == null || (!d.isBefore(window.first) && !d.isAfter(window.second))
                                }
                            }.sumOf { it.completedUnits }
                        }
                        val cumulative = weeklyCumulative + bufferCumulative
                        val maxWeeklyTarget = descendantWeeklies.maxOf { it.targetValue }
                        val scaledValue = if (parent.targetValue > maxWeeklyTarget) {
                            cumulative
                        } else {
                            cumulative / weeksInHorizon.toDouble()
                        }
                        DecimalInputHelper.roundTo2(scaledValue).coerceIn(0.0, parent.targetValue)
                    } else {
                        val avgPct = children.sumOf { c ->
                            if (c.targetValue <= 0.0) 0.0
                            else ((c.currentValue * 100.0) / c.targetValue).coerceIn(0.0, 100.0)
                        } / children.size.toDouble()
                        DecimalInputHelper.roundTo2((avgPct * parent.targetValue) / 100.0)
                            .coerceIn(0.0, parent.targetValue)
                    }
                } else {
                    val avgPct = children.sumOf { c ->
                        if (c.targetValue <= 0.0) 0.0
                        else ((c.currentValue * 100.0) / c.targetValue).coerceIn(0.0, 100.0)
                    } / children.size.toDouble()
                    DecimalInputHelper.roundTo2((avgPct * parent.targetValue) / 100.0)
                        .coerceIn(0.0, parent.targetValue)
                }
                updatedById[parent.id] = parent.copy(currentValue = rolledValue)
            }
        }

        return goals.map { original -> updatedById[original.id] ?: original }
    }

    private fun sumLogsCappedPerWeekBucket(
        weeklyGoal: SmartGoal,
        logs: List<DailyProgressLog>
    ): Double {
        if (logs.isEmpty()) return 0.0
        val start = weeklyGoal.startDateIso
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }

        if (start == null) {
            return DecimalInputHelper.roundTo2(logs.sumOf { it.completedUnits })
                .coerceIn(0.0, weeklyGoal.targetValue)
        }

        // B-07: Group logs by real calendar week bucket (YYYY-MM_W1..W4 or YYYY-MM_BUFFER)
        // so each calendar week is capped cleanly at weeklyGoal.targetValue without 28-day drift.
        return logs.groupBy { log ->
            val d = effectiveLogDate(log) ?: start
            timelineCalculator.calendarBucketKey(d)
        }.values.sumOf { weekLogs ->
            DecimalInputHelper.roundTo2(weekLogs.sumOf { it.completedUnits })
                .coerceIn(0.0, weeklyGoal.targetValue)
        }
    }

    /**
     * Validates setting or adding units for a specific day in the Weekly Goal's 7-day tracker.
     * Uses exact 2-decimal scaled integer math so inputs like 1.2 + 1.5 + 2.3 = 5.0 never suffer float drift.
     * - Blocks any value that causes the active week's total to exceed [weeklyTarget].
     * - Returns Result.success(true) when this update hits 100% of [weeklyTarget] ("You've done your goal! Have a relax").
     * - Allows 0.0 to clear a misclicked day.
     */
    fun validateWeeklyGoalDayAllocation(
        weeklyTarget: Double,
        otherDaysTotalInWeek: Double,
        newDayUnits: Double,
        unitLabel: String
    ): Result<Boolean> {
        val targetScaled = DecimalInputHelper.toScaled100(weeklyTarget)
        val otherScaled = DecimalInputHelper.toScaled100(otherDaysTotalInWeek).coerceAtLeast(0L)
        val newScaled = DecimalInputHelper.toScaled100(newDayUnits)

        if (targetScaled <= 0L) {
            return Result.failure(IllegalArgumentException("সাপ্তাহিক লক্ষ্য সঠিক নয়"))
        }
        if (newScaled < 0L) {
            return Result.failure(IllegalArgumentException("সংখ্যা ০ বা তার বেশি হতে হবে"))
        }
        val remainingScaled = (targetScaled - otherScaled).coerceAtLeast(0L)
        val formattedTarget = DecimalInputHelper.formatGoalNumber(weeklyTarget)

        if (newScaled > 0L && remainingScaled == 0L) {
            return Result.failure(
                IllegalStateException(
                    "🎉 You've done your goal! Have a relax ☕ — এই সপ্তাহের লক্ষ্য ($formattedTarget $unitLabel) ইতিমধ্যে পূর্ণ হয়ে গেছে!"
                )
            )
        }
        if (newScaled > remainingScaled) {
            val formattedRemaining = DecimalInputHelper.formatGoalNumber(
                DecimalInputHelper.fromScaled100(remainingScaled)
            )
            return Result.failure(
                IllegalStateException(
                    "🎯 You've done your goal! Have a relax ☕ — সাপ্তাহিক লক্ষ্য $formattedTarget-এর বেশি ইনপুট দেওয়া যাবে না (সর্বোচ্চ বাকি: $formattedRemaining $unitLabel)।"
                )
            )
        }
        val reachedFullGoal = newScaled > 0L && (otherScaled + newScaled == targetScaled)
        return Result.success(reachedFullGoal)
    }

    private fun effectiveLogDate(log: DailyProgressLog): java.time.LocalDate? =
        runCatching { java.time.LocalDate.parse(log.makeupForDateIso ?: log.logDateIso) }.getOrNull()

    fun validateDailyProgressLog(
        completedUnits: Double,
        logDateIso: String,
        todayIso: String
    ): Result<Unit> {
        if (completedUnits <= 0.0) {
            return Result.failure(IllegalArgumentException("সম্পন্ন কাজের পরিমাণ ০-এর বেশি হতে হবে"))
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

data class NextWeekGoalPrompt(
    val monthlyGoal: SmartGoal,
    val previousWeeklyGoal: SmartGoal?,
    val timeline: ActiveWeekTimeline,
    val monthlyCompletedSoFar: Double,
    val remainingMonthlyTarget: Double,
    val remainingWeeksInMonth: Int,
    val suggestedWeeklyTarget: Double
)

data class BufferCatchUpItem(
    val monthlyGoal: SmartGoal,
    val timeline: ActiveWeekTimeline,
    val monthlyCompletedSoFar: Double,
    val remainingMonthlyTarget: Double,
    val isMonthlyGoalComplete: Boolean
)

data class ActiveWeeklyPlanResolution(
    val isBufferPeriod: Boolean,
    val currentCalendarTimeline: ActiveWeekTimeline,
    val activeWeeklyGoals: List<SmartGoal>,
    val pendingNextWeekPrompts: List<NextWeekGoalPrompt>,
    val activeBufferItems: List<BufferCatchUpItem>,
    val standaloneMonthlyGoals: List<SmartGoal>,
    val scoringGoalsForGoalFlow: List<SmartGoal>,
    val upcomingWeeklyGoals: List<SmartGoal> = emptyList()
)

/**
 * Resolves what should appear in the active Weekly / Today views for [todayIso] under the
 * Calendar Month + End-of-Month Buffer model (B-07):
 * - Days 1..7, 8..14, 15..21, 22..28: shows each initiative's active week goal, or prompts the user
 *   to set the next week's goal with a smart suggestion based on remaining Monthly quota.
 * - Days 29..endOfMonth (Buffer / Catch-up): shows each Monthly goal's 2–3 day buffer catch-up bar
 *   so extra work adds directly to the active Calendar Month total.
 */
class ResolveActiveWeeklyPlanUseCase(
    private val timelineCalculator: GoalTimelineCalculator = GoalTimelineCalculator()
) {
    fun resolve(
        goals: List<SmartGoal>,
        todayIso: String = java.time.LocalDate.now().toString()
    ): ActiveWeeklyPlanResolution {
        val currentTimeline = timelineCalculator.computeActiveWeekTimeline(
            startDateIso = todayIso,
            todayIso = todayIso
        )
        val monthlyGoals = goals.filter { it.horizon == GoalHorizon.MONTHLY }
        val monthlyById = monthlyGoals.associateBy { it.id }
        val weeklyGoals = goals.filter { it.horizon == GoalHorizon.WEEKLY }
        val weekliesByMonthlyId = weeklyGoals
            .filter { it.parentGoalId != null && it.parentGoalId in monthlyById }
            .groupBy { it.parentGoalId!! }

        val parentIdsWithChildren = goals.mapNotNull { it.parentGoalId }.toSet()
        val standaloneQuarterlies = goals.filter { q ->
            q.horizon == GoalHorizon.QUARTERLY &&
                q.id !in parentIdsWithChildren &&
                (q.isDefaultSeed ||
                    q.startDateIso.isBlank() ||
                    q.dueDateIso.isBlank() ||
                    timelineCalculator.isDateWithinGoalPeriod(q.startDateIso, q.dueDateIso, todayIso))
        }

        val cascadeMonthlies = monthlyGoals.filter {
            it.parentGoalId != null || it.id in weekliesByMonthlyId
        }
        val startedStandaloneMonthlies = monthlyGoals.filter {
            it.parentGoalId == null &&
                it.id !in weekliesByMonthlyId &&
                (it.isDefaultSeed || !timelineCalculator.isFutureGoal(it.startDateIso, todayIso))
        } + standaloneQuarterlies
        val orphanOrStandaloneWeeklies = weeklyGoals.filter {
            it.parentGoalId == null || it.parentGoalId !in monthlyById
        }

        val upcomingWeeklies = ArrayList<SmartGoal>()

        if (currentTimeline.isBufferPeriod) {
            val startedCascadeMonthlies = cascadeMonthlies.filter { m ->
                m.isDefaultSeed || !timelineCalculator.isFutureGoal(m.startDateIso, todayIso)
            }
            cascadeMonthlies.forEach { m ->
                weekliesByMonthlyId[m.id].orEmpty()
                    .filter { !it.isDefaultSeed && timelineCalculator.isFutureGoal(it.startDateIso, todayIso) }
                    .forEach { upcomingWeeklies.add(it) }
            }
            val bufferItems = (startedCascadeMonthlies + startedStandaloneMonthlies).map { m ->
                val mTimeline = timelineCalculator.computeActiveWeekTimeline(
                    startDateIso = m.startDateIso.ifBlank { todayIso },
                    todayIso = todayIso
                )
                val remaining = DecimalInputHelper.roundTo2((m.targetValue - m.currentValue).coerceAtLeast(0.0))
                val done = m.targetValue > 0.0 &&
                    DecimalInputHelper.toScaled100(m.currentValue) >= DecimalInputHelper.toScaled100(m.targetValue)
                BufferCatchUpItem(
                    monthlyGoal = m,
                    timeline = mTimeline,
                    monthlyCompletedSoFar = m.currentValue,
                    remainingMonthlyTarget = remaining,
                    isMonthlyGoalComplete = done
                )
            }
            val activeStandaloneWeeklies = ArrayList<SmartGoal>()
            orphanOrStandaloneWeeklies.forEach { w ->
                when {
                    !w.isDefaultSeed && timelineCalculator.isFutureGoal(w.startDateIso, todayIso) ->
                        upcomingWeeklies.add(w)
                    w.startDateIso.isBlank() ||
                        w.dueDateIso.isBlank() ||
                        timelineCalculator.isDateWithinGoalPeriod(w.startDateIso, w.dueDateIso, todayIso) ->
                        activeStandaloneWeeklies.add(w)
                }
            }
            return ActiveWeeklyPlanResolution(
                isBufferPeriod = true,
                currentCalendarTimeline = currentTimeline,
                activeWeeklyGoals = activeStandaloneWeeklies,
                pendingNextWeekPrompts = emptyList(),
                activeBufferItems = bufferItems,
                standaloneMonthlyGoals = startedStandaloneMonthlies,
                scoringGoalsForGoalFlow = bufferItems.map { it.monthlyGoal } + activeStandaloneWeeklies,
                upcomingWeeklyGoals = upcomingWeeklies.sortedBy { it.startDateIso }
            )
        }

        val activeWeeklies = ArrayList<SmartGoal>()
        val prompts = ArrayList<NextWeekGoalPrompt>()

        cascadeMonthlies.forEach { m ->
            val children = weekliesByMonthlyId[m.id].orEmpty()
            val futureChildren = children.filter {
                !it.isDefaultSeed && timelineCalculator.isFutureGoal(it.startDateIso, todayIso)
            }
            upcomingWeeklies.addAll(futureChildren)

            if (!m.isDefaultSeed && timelineCalculator.isFutureGoal(m.startDateIso, todayIso)) {
                // Monthly initiative hasn't started yet — do not trigger a premature Next-Week prompt!
                return@forEach
            }

            val coveringToday = children.filter { w ->
                w.startDateIso.isBlank() ||
                    w.dueDateIso.isBlank() ||
                    timelineCalculator.isDateWithinGoalPeriod(w.startDateIso, w.dueDateIso, todayIso)
            }
            if (coveringToday.isNotEmpty()) {
                activeWeeklies.addAll(coveringToday)
            } else if (!m.isDefaultSeed && futureChildren.isEmpty()) {
                val mTimeline = timelineCalculator.computeActiveWeekTimeline(
                    startDateIso = m.startDateIso.ifBlank { todayIso },
                    todayIso = todayIso
                )
                val remaining = DecimalInputHelper.roundTo2((m.targetValue - m.currentValue).coerceAtLeast(0.0))
                val remainingWeeks = (5 - mTimeline.weekInMonth.coerceIn(1, 4)).coerceIn(1, 4)
                val suggested = timelineCalculator.suggestNextWeekTarget(
                    monthlyTarget = m.targetValue,
                    monthlyCompletedSoFar = m.currentValue,
                    weekInMonth = mTimeline.weekInMonth
                )
                val previous = children.maxByOrNull { it.dueDateIso.ifBlank { it.startDateIso } }
                prompts.add(
                    NextWeekGoalPrompt(
                        monthlyGoal = m,
                        previousWeeklyGoal = previous,
                        timeline = mTimeline,
                        monthlyCompletedSoFar = m.currentValue,
                        remainingMonthlyTarget = remaining,
                        remainingWeeksInMonth = remainingWeeks,
                        suggestedWeeklyTarget = suggested
                    )
                )
            } else if (m.isDefaultSeed && children.isNotEmpty()) {
                // Default seed goals stay visible for backward compatibility until cleared
                activeWeeklies.addAll(children)
            }
        }

        orphanOrStandaloneWeeklies.forEach { w ->
            if (!w.isDefaultSeed && timelineCalculator.isFutureGoal(w.startDateIso, todayIso)) {
                upcomingWeeklies.add(w)
            } else {
                val active = w.startDateIso.isBlank() ||
                    w.dueDateIso.isBlank() ||
                    timelineCalculator.isDateWithinGoalPeriod(w.startDateIso, w.dueDateIso, todayIso)
                if (active || w.isDefaultSeed) {
                    activeWeeklies.add(w)
                }
            }
        }

        return ActiveWeeklyPlanResolution(
            isBufferPeriod = false,
            currentCalendarTimeline = currentTimeline,
            activeWeeklyGoals = activeWeeklies,
            pendingNextWeekPrompts = prompts,
            activeBufferItems = emptyList(),
            standaloneMonthlyGoals = startedStandaloneMonthlies,
            scoringGoalsForGoalFlow = activeWeeklies + startedStandaloneMonthlies,
            upcomingWeeklyGoals = upcomingWeeklies.sortedBy { it.startDateIso }
        )
    }
}

/**
 * Propagates shared metadata (`title`, `unit`, `priorityRank`) across all connected goals
 * in the same hierarchy cascade (`SIX_MONTH -> QUARTERLY -> MONTHLY -> WEEKLY`) when any
 * level is edited, while preserving each level's distinct `targetValue`.
 *
 * If a Weekly goal already had a custom per-week sub-title distinct from its parent,
 * editing that Weekly goal keeps the parent's broader title intact while still keeping
 * `unit` and `priorityRank` consistent across the cascade.
 */
class PropagateCascadeGoalEditUseCase {

    fun computeUpdatedGoals(
        allGoals: List<SmartGoal>,
        editedGoalId: String,
        newTitle: String,
        newTargetValue: Double,
        newUnit: String,
        newPriorityRank: GoalPriorityRank
    ): List<SmartGoal> {
        val byId = allGoals.associateBy { it.id }
        val target = byId[editedGoalId] ?: return emptyList()

        // Find cascade root
        var rootId = target.id
        val seenUp = HashSet<String>()
        while (seenUp.add(rootId)) {
            val pid = byId[rootId]?.parentGoalId
            if (pid.isNullOrBlank() || pid !in byId) break
            rootId = pid
        }

        // Collect all members in this cascade tree
        val cascadeIds = LinkedHashSet<String>()
        fun collectDown(id: String) {
            if (!cascadeIds.add(id)) return
            allGoals.filter { it.parentGoalId == id }.forEach { collectDown(it.id) }
        }
        collectDown(rootId)

        val parentGoal = target.parentGoalId?.let { byId[it] }
        val hasCustomWeeklySubtitle =
            target.horizon == GoalHorizon.WEEKLY &&
                parentGoal != null &&
                !target.title.equals(parentGoal.title, ignoreCase = true)
        val propagateTitleToChain = !hasCustomWeeklySubtitle

        val updatedTitleById = HashMap<String, String>(cascadeIds.size)
        cascadeIds.forEach { id ->
            val g = byId.getValue(id)
            val resolvedTitle = when {
                id == editedGoalId -> newTitle
                propagateTitleToChain -> newTitle
                else -> g.title
            }
            updatedTitleById[id] = resolvedTitle
        }

        return cascadeIds.map { id ->
            val g = byId.getValue(id)
            val resolvedTarget = if (id == editedGoalId) newTargetValue else g.targetValue
            val resolvedTitle = updatedTitleById.getValue(id)
            val resolvedParentTitle = g.parentGoalId?.let { pid ->
                updatedTitleById[pid] ?: g.parentGoalTitle
            } ?: g.parentGoalTitle
            g.copy(
                title = resolvedTitle,
                parentGoalTitle = resolvedParentTitle,
                targetValue = resolvedTarget,
                unit = newUnit,
                priorityRank = newPriorityRank,
                measurableMetric = "${DecimalInputHelper.formatGoalNumber(resolvedTarget)} $newUnit"
            )
        }
    }
}
