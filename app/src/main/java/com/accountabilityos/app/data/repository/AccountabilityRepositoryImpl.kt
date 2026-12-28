package com.accountabilityos.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.accountabilityos.app.data.local.*
import com.accountabilityos.app.data.remote.SupabaseSyncService
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.repository.AccountabilityRepository
import com.accountabilityos.domain.usecase.CalculateGoalHierarchyRollupUseCase
import com.accountabilityos.domain.usecase.CalculateMonthlyFundSettlementUseCase
import com.accountabilityos.domain.usecase.RotateMonthlyCaptainUseCase
import com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

private val Context.accountabilityDataStore by preferencesDataStore(name = "accountability_prefs")

class AccountabilityRepositoryImpl(
    private val context: Context,
    private val appScope: CoroutineScope,
    private val dao: AccountabilityDao,
    private val supabaseSync: SupabaseSyncService,
    private val validator: ValidateGoalAndHabitRulesUseCase,
    private val rotateCaptainUseCase: RotateMonthlyCaptainUseCase,
    private val fundSettlementUseCase: CalculateMonthlyFundSettlementUseCase,
    private val rollupUseCase: CalculateGoalHierarchyRollupUseCase
) : AccountabilityRepository {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language_code")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val MONTHLY_INCOME = longPreferencesKey("private_monthly_income_bdt")
        val COVENANT_ACCEPTED = booleanPreferencesKey("covenant_accepted")
        val GROUP_ENABLED_FEATURES = stringSetPreferencesKey("group_enabled_features")
        val INITIAL_SEED_COMPLETED = booleanPreferencesKey("initial_seed_completed")
        val SCHEDULE_SEED_COMPLETED = booleanPreferencesKey("schedule_seed_completed")

        fun captainIdKey(subTeamId: String) = stringPreferencesKey("captain_id_$subTeamId")
        fun captainMonthKey(subTeamId: String) = stringPreferencesKey("captain_month_$subTeamId")
    }

    init {
        appScope.launch {
            val prefs = context.accountabilityDataStore.data.first()
            val alreadySeeded = prefs[Keys.INITIAL_SEED_COMPLETED] ?: false
            if (!alreadySeeded) {
                if (dao.countGoals() == 0) {
                    InitialSeedData.populate(dao)
                }
                context.accountabilityDataStore.edit {
                    it[Keys.INITIAL_SEED_COMPLETED] = true
                    it[Keys.SCHEDULE_SEED_COMPLETED] = true
                }
            } else if (!(prefs[Keys.SCHEDULE_SEED_COMPLETED] ?: false)) {
                val hasDefaultGoals = dao.observeGoals().first().any { it.isDefaultSeed }
                if (hasDefaultGoals && dao.countScheduleSlots() == 0) {
                    InitialSeedData.seedDefaultScheduleAndLogs(dao)
                }
                context.accountabilityDataStore.edit {
                    it[Keys.SCHEDULE_SEED_COMPLETED] = true
                }
            }
        }
    }

    override fun isLiveSupabaseConfigured(): Boolean = supabaseSync.isConfigured

    override fun observeCurrentUser(): Flow<UserProfile> =
        context.accountabilityDataStore.data.map { prefs ->
            val fullName = prefs[Keys.USER_NAME] ?: "তারিক ইসলাম (Tariq)"
            val initials = fullName
                .trim()
                .split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
                .ifBlank { "TI" }
            UserProfile(
                id = SeedIds.USER_TARIQ,
                fullName = fullName,
                email = prefs[Keys.USER_EMAIL] ?: "tariq@accountability.os",
                avatarInitials = initials,
                preferredLanguage = AppLanguage.fromCode(prefs[Keys.LANGUAGE] ?: "bn"),
                covenantAccepted = prefs[Keys.COVENANT_ACCEPTED] ?: false,
                privateMonthlyIncomeBdt = prefs[Keys.MONTHLY_INCOME] ?: 30_000L
            )
        }

    override fun observeActiveGroup(): Flow<AccountabilityGroup> = combine(
        context.accountabilityDataStore.data,
        dao.observeActiveMembers()
    ) { prefs, memberEntities ->
        val enabledFeatureNames = prefs[Keys.GROUP_ENABLED_FEATURES]
            ?: UnlockableFeature.entries.filter { it.defaultEnabled }.map { it.name }.toSet()

        val enabledFeatures = enabledFeatureNames.mapNotNull { name ->
            UnlockableFeature.entries.firstOrNull { it.name == name }
        }.toSet()

        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        val fajrCaptainId = prefs[Keys.captainIdKey(SeedIds.TEAM_AL_FAJR)] ?: SeedIds.MEMBER_RAFI
        val itqanCaptainId = prefs[Keys.captainIdKey(SeedIds.TEAM_AL_ITQAN)] ?: SeedIds.MEMBER_MAHMUD

        val subTeams = listOf(
            SubTeam(
                id = SeedIds.TEAM_AL_FAJR,
                groupId = SeedIds.GROUP_BARAKAH,
                name = "আল-ফজর স্কোয়াড (Al-Fajr Squad)",
                maxMembers = 5,
                currentCaptainMemberId = fajrCaptainId,
                captainMonthKey = prefs[Keys.captainMonthKey(SeedIds.TEAM_AL_FAJR)] ?: ym.toString()
            ),
            SubTeam(
                id = SeedIds.TEAM_AL_ITQAN,
                groupId = SeedIds.GROUP_BARAKAH,
                name = "আল-ইতকান স্কোয়াড (Al-Itqan Squad)",
                maxMembers = 5,
                currentCaptainMemberId = itqanCaptainId,
                captainMonthKey = prefs[Keys.captainMonthKey(SeedIds.TEAM_AL_ITQAN)] ?: ym.toString()
            )
        )

        val captainIds = setOf(fajrCaptainId, itqanCaptainId)
        val members = memberEntities.map { it.toDomain() }.map { m ->
            if (m.role == MemberRole.MANAGER) m
            else m.copy(role = if (m.id in captainIds) MemberRole.CAPTAIN else MemberRole.MEMBER)
        }

        AccountabilityGroup(
            id = SeedIds.GROUP_BARAKAH,
            name = "Accountability OS Cohort • Batch 01",
            description = "নিয়মিত To-Do, ৬ মাসের গোল এবং দুনিয়া ও আখিরাতের কল্যাণে জবাবদিহিতা গ্রুপ",
            inviteCode = "AOS-80P",
            managerUserId = SeedIds.USER_TARIQ,
            currentCycleNumber = 1,
            cycleLabel = "Cycle 1 (Jan–Jun)",
            currentMonthIndexInCycle = ((today.monthValue - 1) % 6) + 1,
            currentDayOfMonth = today.dayOfMonth,
            totalDaysInMonth = ym.lengthOfMonth(),
            enabledFeatures = enabledFeatures,
            subTeams = subTeams,
            members = members
        )
    }

    override fun observeGoals(): Flow<List<SmartGoal>> = combine(
        dao.observeGoals(),
        dao.observeDailyProgressLogs()
    ) { goalEntities, logEntities ->
        rollupUseCase.computeRolledUpGoals(
            goals = goalEntities.map { it.toDomain() },
            progressLogs = logEntities.map { it.toDomain() }
        )
    }

    override fun observeScheduleSlots(): Flow<List<WeeklyScheduleSlot>> =
        dao.observeScheduleSlots().map { list -> list.map { it.toDomain() } }

    override fun observeDailyProgressLogs(): Flow<List<DailyProgressLog>> =
        dao.observeDailyProgressLogs().map { list -> list.map { it.toDomain() } }

    override fun observeDailyTasks(): Flow<List<DailyTask>> =
        dao.observeDailyTasks().map { list -> list.map { it.toDomain() } }

    override fun observeHabits(): Flow<List<Habit>> =
        dao.observeHabits().map { list -> list.map { it.toDomain() } }

    override fun observeWeeklySubmissions(): Flow<List<WeeklySubmission>> =
        dao.observeWeeklySubmissions().map { list -> list.map { it.toDomain() } }

    override fun observeFundEntries(): Flow<List<MonthlyFundEntry>> =
        dao.observeFundEntries().map { list -> list.map { it.toDomain() } }

    override fun observeSadaqahDisbursements(): Flow<List<SadaqahDisbursement>> =
        dao.observeSadaqahDisbursements().map { list -> list.map { it.toDomain() } }

    override suspend fun setLanguage(language: AppLanguage) {
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = language.code
        }
    }

    override suspend fun acceptCovenantAndSignIn(
        fullName: String,
        email: String,
        monthlyIncomeBdt: Long
    ) {
        val cleanIncome = monthlyIncomeBdt.coerceAtLeast(1_000L)
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.USER_NAME] = fullName.trim().ifBlank { "তারিক ইসলাম" }
            prefs[Keys.USER_EMAIL] = email.trim().ifBlank { "member@accountability.os" }
            prefs[Keys.MONTHLY_INCOME] = cleanIncome
            prefs[Keys.COVENANT_ACCEPTED] = true
        }
        rebindStoredFundEntriesToIncome(cleanIncome)
    }

    override suspend fun updatePrivateMonthlyIncome(monthlyIncomeBdt: Long): Result<Unit> {
        val cleanIncome = monthlyIncomeBdt.coerceAtLeast(1_000L)
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.MONTHLY_INCOME] = cleanIncome
        }
        rebindStoredFundEntriesToIncome(cleanIncome)
        return Result.success(Unit)
    }

    override suspend fun resetFundLedgerToFreshCycle(): Result<Unit> {
        markSeedCompleted()
        val user = observeCurrentUser().first()
        val ym = YearMonth.now()
        val tasks = dao.observeDailyTasks().first()
        val pct = if (tasks.isEmpty()) 100 else (tasks.count { it.isCompleted } * 100) / tasks.size

        dao.deleteAllFundEntries()
        dao.deleteAllSadaqahDisbursements()

        val month1Entry = fundSettlementUseCase.calculateMonthlyEntry(
            groupId = SeedIds.GROUP_BARAKAH,
            memberId = SeedIds.MEMBER_TARIQ,
            monthKey = ym.toString(),
            monthDisplayLabel = "মাস ১ • ১০% শুরু জমা (চলমান: $pct%)",
            monthNumberInCycle = 1,
            monthlyIncomeBdt = user.privateMonthlyIncomeBdt,
            completionPercentage = pct
        ).copy(
            id = "00000000-0000-4000-8000-000000000601",
            isCurrentActiveMonth = true
        )
        dao.upsertFundEntries(listOf(month1Entry.toEntity()))
        return Result.success(Unit)
    }

    private suspend fun rebindStoredFundEntriesToIncome(incomeBdt: Long) {
        val current = dao.observeFundEntries().first().map { it.toDomain() }
        if (current.isNotEmpty()) {
            val updated = fundSettlementUseCase.rebindEntriesToIncome(current, incomeBdt)
            dao.upsertFundEntries(updated.map { it.toEntity() })
        }
    }

    override suspend fun createSmartGoal(goal: SmartGoal): Result<Unit> {
        val monthlyExisting = dao.observeGoals().first()
            .map { it.toDomain() }
            .filter { it.horizon == GoalHorizon.MONTHLY && it.periodLabel == goal.periodLabel }

        val check = validator.validateNewGoal(
            title = goal.title,
            measurableMetric = goal.measurableMetric,
            targetValue = goal.targetValue,
            horizon = goal.horizon,
            priorityRank = goal.priorityRank,
            existingMonthlyGoalsForPeriod = monthlyExisting
        )
        if (check.isFailure) return check
        // New goals ALWAYS start at 0 currentValue — progress comes strictly from Daily Logs!
        dao.upsertGoal(goal.copy(currentValue = 0).toEntity())
        return Result.success(Unit)
    }

    override suspend fun createGoalCascade(goals: List<SmartGoal>): Result<Unit> {
        if (goals.isEmpty()) {
            return Result.failure(IllegalArgumentException("গোল তালিকা খালি"))
        }
        dao.upsertGoals(goals.map { it.copy(currentValue = 0).toEntity() })
        return Result.success(Unit)
    }

    override suspend fun createScheduleSlot(slot: WeeklyScheduleSlot): Result<Unit> {
        if (slot.title.isBlank() || slot.weeklyGoalId.isBlank() || slot.daysOfWeek.isEmpty()) {
            return Result.failure(IllegalArgumentException("কাজের নাম, বার এবং সাপ্তাহিক গোল নির্বাচন করুন"))
        }
        dao.upsertScheduleSlot(slot.toEntity())
        supabaseSync.syncScheduleSlot(slot)
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultScheduleSlot(slotId: String): Result<Unit> {
        val existing = dao.getScheduleSlotById(slotId)
            ?: return Result.failure(IllegalArgumentException("Schedule slot not found"))
        val check = validator.validateDefaultItemDeletion(existing.isDefaultSeed)
        if (check.isFailure) return check

        markSeedCompleted()
        dao.deleteDefaultScheduleSlotById(slotId)
        return Result.success(Unit)
    }

    override suspend fun logDailySlotProgress(
        log: DailyProgressLog,
        todayIso: String
    ): Result<Unit> {
        val targetDateToValidate = log.makeupForDateIso ?: log.logDateIso
        val check = rollupUseCase.validateDailyProgressLog(
            completedUnits = log.completedUnits,
            logDateIso = targetDateToValidate,
            todayIso = todayIso
        )
        if (check.isFailure) return check

        dao.upsertProgressLog(log.toEntity())
        refreshCurrentUserTaskProgress()
        supabaseSync.syncDailyProgressLog(log)
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultProgressLog(logId: String): Result<Unit> {
        val existing = dao.getProgressLogById(logId)
            ?: return Result.failure(IllegalArgumentException("Log not found"))
        val check = validator.validateDefaultItemDeletion(existing.isDefaultSeed)
        if (check.isFailure) return check

        markSeedCompleted()
        dao.deleteDefaultProgressLogById(logId)
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultGoal(goalId: String): Result<Unit> {
        val existing = dao.getGoalById(goalId)
            ?: return Result.failure(IllegalArgumentException("Goal not found"))
        val check = validator.validateDefaultItemDeletion(existing.isDefaultSeed)
        if (check.isFailure) return check

        markSeedCompleted()
        deleteGoalCascadeDefaultOnly(goalId)
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    private suspend fun deleteGoalCascadeDefaultOnly(goalId: String) {
        val childDefaults = dao.getDefaultChildGoals(goalId)
        childDefaults.forEach { child ->
            deleteGoalCascadeDefaultOnly(child.id)
        }
        dao.deleteDefaultTasksForWeeklyGoal(goalId)
        dao.deleteDefaultGoalById(goalId)
    }

    override suspend fun createDailyTask(task: DailyTask): Result<Unit> {
        val check = validator.validateNewDailyTask(task.title, task.weeklyGoalId)
        if (check.isFailure) return check
        dao.upsertDailyTask(task.toEntity())
        supabaseSync.syncDailyTask(task)
        return Result.success(Unit)
    }

    override suspend fun toggleDailyTask(taskId: String): Result<Unit> {
        val existing = dao.getDailyTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val updated = existing.copy(isCompleted = !existing.isCompleted)
        dao.upsertDailyTask(updated)

        val currentYmPrefix = YearMonth.now().toString()
        val monthlyTasks = dao.observeDailyTasks().first()
            .filter { it.scheduledDateIso.startsWith(currentYmPrefix) }
            .ifEmpty { dao.observeDailyTasks().first() }

        val completed = monthlyTasks.count { it.isCompleted }
        val pct = if (monthlyTasks.isEmpty()) 0 else (completed * 100) / monthlyTasks.size
        dao.getMemberById(SeedIds.MEMBER_TARIQ)?.let { me ->
            dao.upsertMember(
                me.copy(
                    currentMonthCompletionPercent = pct,
                    todayTasksCompleted = completed,
                    todayTasksTotal = monthlyTasks.size
                )
            )
        }

        supabaseSync.syncDailyTask(updated.toDomain())
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultDailyTask(taskId: String): Result<Unit> {
        val existing = dao.getDailyTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val check = validator.validateDefaultItemDeletion(existing.isDefaultSeed)
        if (check.isFailure) return check

        markSeedCompleted()
        dao.deleteDefaultDailyTaskById(taskId)
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun createHabit(habit: Habit): Result<Unit> {
        val existingInTier = dao.observeHabits().first()
            .map { it.toDomain() }
            .filter { it.tier == habit.tier }
        val check = validator.validateNewHabit(
            title = habit.title,
            tier = habit.tier,
            targetDaysPerWeek = habit.targetDaysPerWeek,
            existingHabitsInTier = existingInTier
        )
        if (check.isFailure) return check
        dao.upsertHabit(habit.toEntity())
        return Result.success(Unit)
    }

    override suspend fun toggleHabitDay(habitId: String, dayIndex: Int): Result<Unit> {
        val existing = dao.getHabitById(habitId)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("Habit not found"))
        if (dayIndex !in 0..6) return Result.failure(IllegalArgumentException("Invalid day index"))
        val newDays = existing.completedDaysThisWeek.mapIndexed { idx, done ->
            if (idx == dayIndex) !done else done
        }
        val activeCount = newDays.count { it }
        val updated = existing.copy(
            completedDaysThisWeek = newDays,
            currentStreakDays = activeCount.coerceAtLeast(if (newDays[dayIndex]) 1 else 0)
        )
        dao.upsertHabit(updated.toEntity())
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultHabit(habitId: String): Result<Unit> {
        val existing = dao.getHabitById(habitId)
            ?: return Result.failure(IllegalArgumentException("Habit not found"))
        val check = validator.validateDefaultItemDeletion(existing.isDefaultSeed)
        if (check.isFailure) return check

        markSeedCompleted()
        dao.deleteDefaultHabitById(habitId)
        return Result.success(Unit)
    }

    override suspend fun clearAllDefaultSeedItems(): Result<Unit> {
        markSeedCompleted()
        dao.deleteAllDefaultProgressLogs()
        dao.deleteAllDefaultScheduleSlots()
        dao.deleteAllDefaultDailyTasks()
        dao.deleteAllDefaultGoals()
        dao.deleteAllDefaultHabits()
        resetFundLedgerToFreshCycle()
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    private suspend fun markSeedCompleted() {
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.INITIAL_SEED_COMPLETED] = true
            prefs[Keys.SCHEDULE_SEED_COMPLETED] = true
        }
    }

    private suspend fun refreshCurrentUserTaskProgress() {
        val allTasks = dao.observeDailyTasks().first()
        val completed = allTasks.count { it.isCompleted }
        val pct = if (allTasks.isEmpty()) 0 else (completed * 100) / allTasks.size
        dao.getMemberById(SeedIds.MEMBER_TARIQ)?.let { me ->
            dao.upsertMember(
                me.copy(
                    currentMonthCompletionPercent = pct,
                    todayTasksCompleted = completed,
                    todayTasksTotal = allTasks.size
                )
            )
        }
    }

    override suspend fun shareTodayUpdateWithTeam(note: String): Result<Unit> {
        val tasks = dao.observeDailyTasks().first()
        val done = tasks.count { it.isCompleted }
        val total = tasks.size.coerceAtLeast(1)
        val pct = (done * 100) / total
        val user = observeCurrentUser().first()

        val submission = WeeklySubmission(
            id = UUID.randomUUID().toString(),
            groupId = SeedIds.GROUP_BARAKAH,
            subTeamId = SeedIds.TEAM_AL_FAJR,
            memberId = SeedIds.MEMBER_TARIQ,
            memberName = user.fullName,
            memberInitials = user.avatarInitials,
            weekLabel = "Daily Update • ${LocalDate.now()}",
            weeklyTarget = "$total Linked To-Dos",
            completedSummary = "$done/$total completed ($pct%). ${note.trim()}".trim(),
            completionPercentage = pct,
            isTargetMet = pct >= 80,
            whyNotMet = "",
            nextWeekImprovement = "Start Primary Must-Do right after Fajr",
            encouragementsCount = 1,
            captainVerified = false,
            submittedTimeLabel = "Now"
        )
        dao.upsertSubmission(submission.toEntity())
        supabaseSync.syncWeeklySubmission(submission)
        return Result.success(Unit)
    }

    override suspend fun submitWeeklyReview(submission: WeeklySubmission): Result<Unit> {
        if (submission.weeklyTarget.isBlank() || submission.completedSummary.isBlank()) {
            return Result.failure(IllegalArgumentException("Target and Completed fields are required"))
        }
        dao.upsertSubmission(submission.toEntity())
        supabaseSync.syncWeeklySubmission(submission)
        return Result.success(Unit)
    }

    override suspend fun encourageSubmission(submissionId: String): Result<Unit> {
        val existing = dao.getSubmissionById(submissionId) ?: return Result.success(Unit)
        dao.upsertSubmission(existing.copy(encouragementsCount = existing.encouragementsCount + 1))
        return Result.success(Unit)
    }

    override suspend fun verifySubmissionAsCaptain(submissionId: String): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val actor = group.members.firstOrNull { it.userId == user.id }
        val allowed = group.managerUserId == user.id || actor?.role == MemberRole.CAPTAIN
        if (!allowed) {
            return Result.failure(IllegalStateException("Only Captain or Manager can verify submissions"))
        }
        val existing = dao.getSubmissionById(submissionId) ?: return Result.success(Unit)
        dao.upsertSubmission(existing.copy(captainVerified = !existing.captainVerified))
        return Result.success(Unit)
    }

    override suspend fun addGroupMember(
        fullName: String,
        subTeamId: String?,
        role: MemberRole
    ): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val cleanName = fullName.trim()
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Valid member name required"))
        }
        val initials = cleanName.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "MB" }

        val newMember = GroupMember(
            id = UUID.randomUUID().toString(),
            groupId = SeedIds.GROUP_BARAKAH,
            subTeamId = subTeamId ?: SeedIds.TEAM_AL_FAJR,
            userId = UUID.randomUUID().toString(),
            fullName = cleanName,
            avatarInitials = initials,
            role = role,
            status = MemberStatus.ACTIVE,
            currentMonthCompletionPercent = 85,
            todayTasksCompleted = 4,
            todayTasksTotal = 5
        )
        dao.upsertMember(newMember.toEntity())
        return Result.success(Unit)
    }

    override suspend fun removeGroupMember(memberId: String): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        if (memberId == SeedIds.MEMBER_TARIQ) {
            return Result.failure(IllegalArgumentException("Group Manager cannot remove themselves"))
        }
        dao.deleteMemberById(memberId)
        return Result.success(Unit)
    }

    override suspend fun rotateSubTeamCaptain(
        subTeamId: String,
        nextMonthKey: String
    ): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val group = observeActiveGroup().first()
        val team = group.subTeams.firstOrNull { it.id == subTeamId }
            ?: return Result.failure(IllegalArgumentException("Sub-team not found"))
        val squadMembers = group.members.filter {
            it.subTeamId == subTeamId && it.role != MemberRole.MANAGER
        }

        val rotated = rotateCaptainUseCase(team, squadMembers, nextMonthKey).getOrElse {
            return Result.failure(it)
        }
        context.accountabilityDataStore.edit { prefs ->
            rotated.currentCaptainMemberId?.let { prefs[Keys.captainIdKey(subTeamId)] = it }
            prefs[Keys.captainMonthKey(subTeamId)] = rotated.captainMonthKey
        }
        return Result.success(Unit)
    }

    override suspend fun toggleGroupFeature(
        feature: UnlockableFeature,
        enabled: Boolean
    ): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        context.accountabilityDataStore.edit { prefs ->
            val current = prefs[Keys.GROUP_ENABLED_FEATURES]
                ?: UnlockableFeature.entries.filter { it.defaultEnabled }.map { it.name }.toSet()
            prefs[Keys.GROUP_ENABLED_FEATURES] =
                if (enabled) current + feature.name else current - feature.name
        }
        return Result.success(Unit)
    }

    override suspend fun setMemberFeatureOverride(
        memberId: String,
        feature: UnlockableFeature,
        unlocked: Boolean?
    ): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val existing = dao.getMemberById(memberId)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("Member not found"))
        val updatedMap = if (unlocked == null) {
            existing.featureOverrides - feature
        } else {
            existing.featureOverrides + (feature to unlocked)
        }
        dao.upsertMember(existing.copy(featureOverrides = updatedMap).toEntity())
        supabaseSync.syncMemberFeatureOverride(
            memberId = memberId,
            feature = feature,
            unlocked = unlocked,
            managerUserId = SeedIds.USER_TARIQ
        )
        return Result.success(Unit)
    }

    override suspend fun publishMonthlyResults(
        monthKey: String,
        monthDisplayLabel: String,
        welfareProjectTitle: String
    ): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val tasks = dao.observeDailyTasks().first()
        val pct = if (tasks.isEmpty()) 84 else (tasks.count { it.isCompleted } * 100) / tasks.size

        val rawEntry = fundSettlementUseCase.calculateMonthlyEntry(
            groupId = group.id,
            memberId = SeedIds.MEMBER_TARIQ,
            monthKey = monthKey,
            monthDisplayLabel = monthDisplayLabel,
            monthNumberInCycle = 6,
            monthlyIncomeBdt = user.privateMonthlyIncomeBdt,
            completionPercentage = pct
        ).copy(id = "00000000-0000-4000-8000-000000000606", isCurrentActiveMonth = false)

        dao.upsertFundEntries(listOf(rawEntry.toEntity()))

        val allFundEntries = dao.observeFundEntries().first().map { it.toDomain() }
        val sadaqahPoolSum = allFundEntries
            .filter { it.destination == FundDestination.SADAQAH_FUND }
            .sumOf { it.amountBdt }
            .coerceAtLeast(3_000L)

        val achievers = fundSettlementUseCase.selectSadaqahCreditedAchievers(group.members)

        dao.upsertSadaqahDisbursements(
            listOf(
                SadaqahDisbursement(
                    id = UUID.randomUUID().toString(),
                    groupId = group.id,
                    monthDisplayLabel = monthDisplayLabel,
                    totalSadaqahBdt = sadaqahPoolSum,
                    welfareProjectTitle = welfareProjectTitle.ifBlank {
                        "আস-সুন্নাহ ফাউন্ডেশন মসজিদ কমপ্লেক্স"
                    },
                    isReceiptVerified = true,
                    creditedAchieverNames = achievers.map { it.fullName.substringBefore(" ") }
                ).toEntity()
            )
        )
        return Result.success(Unit)
    }

    private suspend fun isCurrentUserManager(): Boolean {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        return group.managerUserId == user.id
    }
}
