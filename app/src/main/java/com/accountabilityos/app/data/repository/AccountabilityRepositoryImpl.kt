package com.accountabilityos.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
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
    private val database: AccountabilityDatabase,
    private val dao: AccountabilityDao,
    private val supabaseSync: SupabaseSyncService,
    private val validator: ValidateGoalAndHabitRulesUseCase,
    private val rotateCaptainUseCase: RotateMonthlyCaptainUseCase,
    private val fundSettlementUseCase: CalculateMonthlyFundSettlementUseCase,
    private val rollupUseCase: CalculateGoalHierarchyRollupUseCase
) : AccountabilityRepository {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language_code")
        val AUTH_USER_ID = stringPreferencesKey("auth_user_id")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val IS_SUPER_ADMIN = booleanPreferencesKey("is_super_admin")
        val IS_CLOUD_AUTHENTICATED = booleanPreferencesKey("is_cloud_authenticated")
        val PENDING_GROUP_INVITE_CODE = stringPreferencesKey("pending_group_invite_code")
        val IS_SOLO_MODE = booleanPreferencesKey("is_solo_mode")
        val ACTIVE_GROUP_ID = stringPreferencesKey("active_group_id")
        val ACTIVE_GROUP_NAME = stringPreferencesKey("active_group_name")
        val ACTIVE_GROUP_CODE = stringPreferencesKey("active_group_code")
        val ACTIVE_GROUP_MANAGER_ID = stringPreferencesKey("active_group_manager_id")
        val MONTHLY_INCOME = longPreferencesKey("private_monthly_income_bdt")
        val COVENANT_ACCEPTED = booleanPreferencesKey("covenant_accepted")
        val GROUP_ENABLED_FEATURES = stringSetPreferencesKey("group_enabled_features")
        val TRIAL_START_DATE = stringPreferencesKey("trial_start_date")
        val TRIAL_END_DATE = stringPreferencesKey("trial_end_date")
        val PROGRAM_START_DATE = stringPreferencesKey("program_start_date")
        val INITIAL_SEED_COMPLETED = booleanPreferencesKey("initial_seed_completed")
        val SCHEDULE_SEED_COMPLETED = booleanPreferencesKey("schedule_seed_completed")

        fun captainIdKey(subTeamId: String) = stringPreferencesKey("captain_id_$subTeamId")
        fun captainMonthKey(subTeamId: String) = stringPreferencesKey("captain_month_$subTeamId")
    }

    private val _pendingPasswordRecovery = MutableStateFlow(false)
    private val _authDeepLinkError = MutableStateFlow<AuthDeepLinkErrorEvent?>(null)

    override fun observePendingPasswordRecovery(): Flow<Boolean> = _pendingPasswordRecovery.asStateFlow()

    override fun observeAuthDeepLinkError(): Flow<AuthDeepLinkErrorEvent?> = _authDeepLinkError.asStateFlow()

    override fun reportAuthDeepLinkError(
        errorCode: String,
        description: String,
        isExpiredOrInvalid: Boolean,
        isRecovery: Boolean
    ) {
        _authDeepLinkError.value = AuthDeepLinkErrorEvent(
            errorCode = errorCode,
            description = description,
            isExpiredOrInvalid = isExpiredOrInvalid,
            isRecovery = isRecovery
        )
    }

    override fun clearAuthDeepLinkError() {
        _authDeepLinkError.value = null
    }

    private val syncEngine: OfflineCloudSyncEngine = OfflineCloudSyncEngine(
        context = context,
        appScope = appScope,
        database = database,
        dao = dao,
        supabaseSync = supabaseSync,
        triggerImmediateCloudSync = { syncWithCloud() }
    )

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

    override fun observePendingOutboxCount(): Flow<Int> = dao.observeOutboxCount()

    override fun observeCurrentUser(): Flow<UserProfile> =
        context.accountabilityDataStore.data.map { prefs ->
            val uid = supabaseSync.currentAuthUserId()
                ?: prefs[Keys.AUTH_USER_ID]
                ?: SeedIds.USER_TARIQ
            val fullName = prefs[Keys.USER_NAME] ?: "তারিক ইসলাম (Tariq)"
            val initials = fullName
                .trim()
                .split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
                .ifBlank { "TI" }
            UserProfile(
                id = uid,
                fullName = fullName,
                email = prefs[Keys.USER_EMAIL] ?: "tariq@accountability.os",
                avatarInitials = initials,
                preferredLanguage = AppLanguage.fromCode(prefs[Keys.LANGUAGE] ?: "bn"),
                covenantAccepted = prefs[Keys.COVENANT_ACCEPTED] ?: false,
                privateMonthlyIncomeBdt = prefs[Keys.MONTHLY_INCOME] ?: 30_000L,
                isSuperAdmin = prefs[Keys.IS_SUPER_ADMIN] ?: false,
                isCloudAuthenticated = (prefs[Keys.IS_CLOUD_AUTHENTICATED] ?: false) || supabaseSync.currentAuthUserId() != null,
                pendingGroupInviteCode = prefs[Keys.PENDING_GROUP_INVITE_CODE].orEmpty(),
                trialStartDateIso = prefs[Keys.TRIAL_START_DATE]?.takeIf { it.isNotBlank() },
                trialEndDateIso = prefs[Keys.TRIAL_END_DATE]?.takeIf { it.isNotBlank() },
                programStartDateIso = prefs[Keys.PROGRAM_START_DATE]?.takeIf { it.isNotBlank() }
            )
        }

    override fun observeActiveGroup(): Flow<AccountabilityGroup> = combine(
        context.accountabilityDataStore.data,
        dao.observeVisibleGroupMembers()
    ) { prefs, memberEntities ->
        val enabledFeatureNames = prefs[Keys.GROUP_ENABLED_FEATURES]
            ?: UnlockableFeature.entries.filter { it.defaultEnabled }.map { it.name }.toSet()

        val enabledFeatures = enabledFeatureNames.mapNotNull { name ->
            UnlockableFeature.entries.firstOrNull { it.name == name }
        }.toSet()

        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        val groupId = prefs[Keys.ACTIVE_GROUP_ID] ?: SeedIds.GROUP_BARAKAH
        val groupName = prefs[Keys.ACTIVE_GROUP_NAME] ?: "GoalFlow Cohort • Batch 01"
        val inviteCode = prefs[Keys.ACTIVE_GROUP_CODE] ?: "AOS-80P"
        val managerUserId = prefs[Keys.ACTIVE_GROUP_MANAGER_ID] ?: SeedIds.USER_TARIQ
        val isSoloMode = prefs[Keys.IS_SOLO_MODE] ?: false

        val fajrCaptainId = (prefs[Keys.captainIdKey(SeedIds.TEAM_AL_FAJR)] ?: SeedIds.MEMBER_RAFI).takeIf { it.isNotBlank() }
        val itqanCaptainId = (prefs[Keys.captainIdKey(SeedIds.TEAM_AL_ITQAN)] ?: SeedIds.MEMBER_MAHMUD).takeIf { it.isNotBlank() }

        val subTeams = if (groupId == SeedIds.GROUP_BARAKAH) {
            listOf(
                SubTeam(
                    id = SeedIds.TEAM_AL_FAJR,
                    groupId = groupId,
                    name = "আল-ফজর স্কোয়াড (Al-Fajr Squad)",
                    maxMembers = 9999,
                    currentCaptainMemberId = fajrCaptainId,
                    captainMonthKey = prefs[Keys.captainMonthKey(SeedIds.TEAM_AL_FAJR)] ?: ym.toString()
                ),
                SubTeam(
                    id = SeedIds.TEAM_AL_ITQAN,
                    groupId = groupId,
                    name = "আল-ইতকান স্কোয়াড (Al-Itqan Squad)",
                    maxMembers = 9999,
                    currentCaptainMemberId = itqanCaptainId,
                    captainMonthKey = prefs[Keys.captainMonthKey(SeedIds.TEAM_AL_ITQAN)] ?: ym.toString()
                )
            )
        } else {
            val dynamicTeamIds = memberEntities.mapNotNull { it.subTeamId }.distinct()
            if (dynamicTeamIds.isEmpty()) {
                listOf(
                    SubTeam(
                        id = "team_$groupId",
                        groupId = groupId,
                        name = groupName,
                        maxMembers = 9999,
                        currentCaptainMemberId = memberEntities
                            .firstOrNull { it.role == MemberRole.CAPTAIN.name && it.status == MemberStatus.ACTIVE.name }?.id,
                        captainMonthKey = ym.toString()
                    )
                )
            } else {
                dynamicTeamIds.mapIndexed { idx, tid ->
                    val storedCaptainPref = prefs[Keys.captainIdKey(tid)]
                    val resolvedCaptainId = when {
                        storedCaptainPref != null -> storedCaptainPref.takeIf { it.isNotBlank() }
                        else -> memberEntities.firstOrNull {
                            it.subTeamId == tid &&
                                it.role == MemberRole.CAPTAIN.name &&
                                it.status == MemberStatus.ACTIVE.name
                        }?.id
                    }
                    SubTeam(
                        id = tid,
                        groupId = groupId,
                        name = if (dynamicTeamIds.size == 1) groupName else "Squad ${idx + 1}",
                        maxMembers = 9999,
                        currentCaptainMemberId = resolvedCaptainId,
                        captainMonthKey = prefs[Keys.captainMonthKey(tid)] ?: ym.toString()
                    )
                }
            }
        }

        val captainIds = subTeams.mapNotNull { it.currentCaptainMemberId }.toSet()
        val members = memberEntities.map { it.toDomain() }.map { m ->
            if (m.role == MemberRole.MANAGER || m.status != MemberStatus.ACTIVE) m
            else m.copy(role = if (m.id in captainIds) MemberRole.CAPTAIN else MemberRole.MEMBER)
        }

        AccountabilityGroup(
            id = groupId,
            name = if (isSoloMode) "ব্যক্তিগত মোড (Solo Mode)" else groupName,
            description = "নিয়মিত To-Do, ৬ মাসের গোল এবং দুনিয়া ও আখিরাতের কল্যাণে জবাবদিহিতা গ্রুপ",
            inviteCode = if (isSoloMode) "" else inviteCode,
            managerUserId = managerUserId,
            isSoloMode = isSoloMode,
            currentCycleNumber = 1,
            cycleLabel = "Cycle 1 (Jan–Jun)",
            currentMonthIndexInCycle = ((today.monthValue - 1) % 6) + 1,
            currentDayOfMonth = today.dayOfMonth,
            totalDaysInMonth = ym.lengthOfMonth(),
            enabledFeatures = enabledFeatures,
            subTeams = if (isSoloMode) emptyList() else subTeams,
            members = if (isSoloMode) emptyList() else members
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

    override fun observeArchivedGoals(): Flow<List<SmartGoal>> = combine(
        dao.observeArchivedGoals(),
        dao.observeDailyProgressLogs()
    ) { goalEntities, logEntities ->
        rollupUseCase.computeRolledUpGoals(
            goals = goalEntities.map { it.toDomain() },
            progressLogs = logEntities.map { it.toDomain() }
        ).sortedByDescending { it.deletedAtIso.orEmpty() }
    }

    override fun observeIncomingGoalRestoreRequests(): Flow<List<GoalRestoreRequest>> =
        dao.observeIncomingGoalRestoreRequests().map { list -> list.map { it.toDomain() } }

    override fun observeSentGoalRestoreRequests(): Flow<List<GoalRestoreRequest>> =
        dao.observeSentGoalRestoreRequests().map { list -> list.map { it.toDomain() } }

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

    override fun observeTimeLogs(): Flow<List<DailyTimeLog>> =
        combine(observeCurrentUser(), dao.observeTimeLogs()) { user, list ->
            list.filter { it.userId == user.id || it.userId.isBlank() }
                .groupBy { it.dateIso }
                .values
                .map { group ->
                    (group.firstOrNull { it.userId == user.id } ?: group.first()).toDomain()
                }
                .sortedByDescending { it.dateIso }
        }

    override fun observeDeletionRequests(): Flow<List<DeletionRequest>> =
        dao.observeDeletionRequests().map { list -> list.map { it.toDomain() } }

    override fun observeIncomingGroupInvitations(): Flow<List<GroupInvitation>> =
        dao.observeIncomingGroupInvitations().map { list -> list.map { it.toDomain() } }

    override fun observeSentGroupInvitations(): Flow<List<GroupInvitation>> =
        dao.observeSentGroupInvitations().map { list -> list.map { it.toDomain() } }

    private suspend fun computeLiveMemberProgressMetrics(
        today: LocalDate = LocalDate.now()
    ): LiveMemberProgressMetrics {
        val user = observeCurrentUser().first()
        val effectiveStart = user.effectiveScoringStartDate(today)
        val rolledGoals = observeGoals().first()
        val allLogs = observeDailyProgressLogs().first()
        val habits = observeHabits().first()
        val todayIso = today.toString()
        val todayTimeLog = observeTimeLogs().first().firstOrNull { it.dateIso == todayIso }
        val flowUseCase = com.accountabilityos.domain.usecase.EvaluateGoalFlowProgressUseCase()
        val monthlyReportUseCase = com.accountabilityos.domain.usecase.EvaluateMonthlyMemberReportUseCase(flowUseCase)
        val planResolution = com.accountabilityos.domain.usecase.ResolveActiveWeeklyPlanUseCase()
            .resolve(rolledGoals, todayIso)
        val activeWeeklyGoals = planResolution.scoringGoalsForGoalFlow.ifEmpty {
            flowUseCase.activeGoalsForFlow(rolledGoals)
        }
        val weeklySummary = flowUseCase.evaluate(
            weeklyOrActiveGoals = activeWeeklyGoals,
            habits = habits,
            todayTimeLog = todayTimeLog,
            today = today,
            effectiveStartDate = effectiveStart,
            useMonthlyProratedWindow = false
        )
        val monthlySummary = monthlyReportUseCase.evaluate(
            allGoals = rolledGoals,
            progressLogs = allLogs,
            habits = habits,
            today = today,
            effectiveStartDate = effectiveStart
        )
        return LiveMemberProgressMetrics(
            weeklyOverallPercent = kotlin.math.round(weeklySummary.overallPercent).toInt().coerceIn(0, 100),
            monthlyOverallPercent = kotlin.math.round(monthlySummary.overallPercent).toInt().coerceIn(0, 100),
            goalCompletionPercent = kotlin.math.round(monthlySummary.goalScore.weightedPercent).toInt().coerceIn(0, 100),
            habitCompletionPercent = kotlin.math.round(monthlySummary.habitScore.weightedPercent).toInt().coerceIn(0, 100)
        )
    }

    private suspend fun computeLiveGoalFlowSummary(
        today: LocalDate = LocalDate.now()
    ): GoalFlowProgressSummary {
        val user = observeCurrentUser().first()
        val effectiveStart = user.effectiveScoringStartDate(today)
        val rolledGoals = observeGoals().first()
        val habits = observeHabits().first()
        val todayIso = today.toString()
        val todayTimeLog = observeTimeLogs().first().firstOrNull { it.dateIso == todayIso }
        val flowUseCase = com.accountabilityos.domain.usecase.EvaluateGoalFlowProgressUseCase()
        val planResolution = com.accountabilityos.domain.usecase.ResolveActiveWeeklyPlanUseCase()
            .resolve(rolledGoals, todayIso)
        val activeGoals = planResolution.scoringGoalsForGoalFlow.ifEmpty {
            flowUseCase.activeGoalsForFlow(rolledGoals)
        }
        return flowUseCase.evaluate(
            weeklyOrActiveGoals = activeGoals,
            habits = habits,
            todayTimeLog = todayTimeLog,
            today = today,
            effectiveStartDate = effectiveStart,
            useMonthlyProratedWindow = false
        )
    }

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
        val cleanName = fullName.trim().ifBlank { "তারিক ইসলাম" }
        val cleanIncome = monthlyIncomeBdt.coerceAtLeast(1L)
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.USER_NAME] = cleanName
            prefs[Keys.USER_EMAIL] = email.trim().ifBlank { "member@accountability.os" }
            prefs[Keys.MONTHLY_INCOME] = cleanIncome
            prefs[Keys.COVENANT_ACCEPTED] = true
        }
        val initials = cleanName
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "TI" }
        dao.getMemberById(SeedIds.MEMBER_TARIQ)?.let { me ->
            dao.upsertMember(
                me.copy(
                    fullName = "$cleanName (You • Manager)",
                    avatarInitials = initials
                )
            )
        }
        rebindStoredFundEntriesToIncome(cleanIncome)
    }

    override suspend fun updatePrivateMonthlyIncome(monthlyIncomeBdt: Long): Result<Unit> {
        val cleanIncome = monthlyIncomeBdt.coerceAtLeast(1L)
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.MONTHLY_INCOME] = cleanIncome
        }
        rebindStoredFundEntriesToIncome(cleanIncome)
        syncEngine.queueOutboxAndTriggerSync("PRIVATE_INCOME", "income", "UPSERT", cleanIncome.toString())
        return Result.success(Unit)
    }

    override suspend fun updateProgramSchedule(
        trialStartDateIso: String?,
        trialEndDateIso: String?,
        programStartDateIso: String?
    ): Result<Unit> {
        val cleanTrialStart = trialStartDateIso?.trim()?.takeIf { it.isNotBlank() }
        val cleanTrialEnd = trialEndDateIso?.trim()?.takeIf { it.isNotBlank() }
        val cleanProgramStart = programStartDateIso?.trim()?.takeIf { it.isNotBlank() }

        if (cleanTrialStart != null && cleanTrialEnd != null) {
            val ts = runCatching { LocalDate.parse(cleanTrialStart) }.getOrNull()
            val te = runCatching { LocalDate.parse(cleanTrialEnd) }.getOrNull()
            if (ts == null || te == null || te.isBefore(ts)) {
                return Result.failure(IllegalArgumentException("ট্রায়ালের শেষ তারিখ শুরুর তারিখের আগে হতে পারবে না"))
            }
        }
        if (cleanProgramStart != null && runCatching { LocalDate.parse(cleanProgramStart) }.isFailure) {
            return Result.failure(IllegalArgumentException("৬ মাসের প্রোগ্রাম শুরুর সঠিক তারিখ দিন"))
        }

        context.accountabilityDataStore.edit { prefs ->
            if (cleanTrialStart != null) prefs[Keys.TRIAL_START_DATE] = cleanTrialStart else prefs.remove(Keys.TRIAL_START_DATE)
            if (cleanTrialEnd != null) prefs[Keys.TRIAL_END_DATE] = cleanTrialEnd else prefs.remove(Keys.TRIAL_END_DATE)
            if (cleanProgramStart != null) prefs[Keys.PROGRAM_START_DATE] = cleanProgramStart else prefs.remove(Keys.PROGRAM_START_DATE)
        }
        val user = observeCurrentUser().first()
        dao.observeVisibleGroupMembers().first()
            .firstOrNull { it.userId == user.id }
            ?.let { me ->
                dao.upsertMember(
                    me.copy(
                        trialStartDateIso = cleanTrialStart,
                        trialEndDateIso = cleanTrialEnd,
                        programStartDateIso = cleanProgramStart
                    )
                )
            }
        syncEngine.queueOutboxAndTriggerSync(
            entityType = "UPDATE_SCHEDULE",
            entityId = "schedule",
            operation = "UPSERT",
            payloadJson = "${cleanTrialStart.orEmpty()}|${cleanTrialEnd.orEmpty()}|${cleanProgramStart.orEmpty()}"
        )
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun resetFundLedgerToFreshCycle(): Result<Unit> {
        markSeedCompleted()
        val user = observeCurrentUser().first()
        val ym = YearMonth.now()
        val liveSummary = computeLiveGoalFlowSummary()
        val pct = kotlin.math.round(liveSummary.overallPercent).toInt().coerceIn(0, 100)

        dao.deleteAllDefaultFundEntries()
        dao.deleteAllDefaultSadaqahDisbursements()

        val remainingEntries = dao.observeFundEntries().first()
        if (remainingEntries.isEmpty()) {
            val group = observeActiveGroup().first()
            val myMemberId = group.members.firstOrNull { it.userId == user.id }?.id ?: SeedIds.MEMBER_TARIQ
            val targetGroupId = group.id.takeIf { it.isNotBlank() } ?: SeedIds.GROUP_BARAKAH
            val month1Entry = fundSettlementUseCase.calculateMonthlyEntry(
                groupId = targetGroupId,
                memberId = myMemberId,
                monthKey = ym.toString(),
                monthDisplayLabel = "মাস ১ • ১০% শুরু জমা (চলমান: $pct%)",
                monthNumberInCycle = 1,
                monthlyIncomeBdt = user.privateMonthlyIncomeBdt,
                completionPercentage = pct
            ).copy(
                id = CloudSnapshotHydrator.deterministicFundEntryId(myMemberId, ym.toString()),
                isCurrentActiveMonth = true,
                isDefaultSeed = false
            )
            dao.upsertFundEntries(listOf(month1Entry.toEntity()))
        }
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
        val cleanGoal = goal.copy(currentValue = 0.0)
        dao.upsertGoal(cleanGoal.toEntity())
        if (!cleanGoal.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("GOAL", cleanGoal.id, "UPSERT")
        }
        return Result.success(Unit)
    }

    override suspend fun createGoalCascade(goals: List<SmartGoal>): Result<Unit> {
        if (goals.isEmpty()) {
            return Result.failure(IllegalArgumentException("গোল তালিকা খালি"))
        }
        val byHorizon = goals.associateBy { it.horizon }
        val g6m = byHorizon[GoalHorizon.SIX_MONTH]
        val gQ = byHorizon[GoalHorizon.QUARTERLY]
        val gM = byHorizon[GoalHorizon.MONTHLY]
        val gW = byHorizon[GoalHorizon.WEEKLY]
        val existingGoals = dao.observeGoals().first().map { it.toDomain() }

        val scopeAndAnchor = when {
            g6m != null && gQ != null && gM != null && gW != null -> {
                if (g6m.targetValue <= 0.0 || gQ.targetValue <= 0.0 || gM.targetValue <= 0.0 || gW.targetValue <= 0.0) {
                    return Result.failure(IllegalArgumentException("সব স্তরের লক্ষ্য সংখ্যা ০-এর বেশি হতে হবে"))
                }
                if (gM.targetValue < gW.targetValue || gQ.targetValue < gM.targetValue || g6m.targetValue < gQ.targetValue) {
                    return Result.failure(IllegalArgumentException("লক্ষ্যের ক্রম সঠিক নয়: সাপ্তাহিক ≤ মাসিক ≤ কোয়ার্টার ≤ ৬ মাস হতে হবে"))
                }
                GoalCreationScope.FULL_CASCADE to gW
            }
            g6m == null && gQ != null -> {
                if (gQ.targetValue <= 0.0) {
                    return Result.failure(IllegalArgumentException("কোয়ার্টার (৩ মাস) লক্ষ্য ০-এর বেশি হতে হবে"))
                }
                if (gM != null && gM.targetValue > gQ.targetValue) {
                    return Result.failure(IllegalArgumentException("মাসিক লক্ষ্য কোয়ার্টার লক্ষ্যের চেয়ে বড় হতে পারবে না"))
                }
                if (gW != null && gM != null && gW.targetValue > gM.targetValue) {
                    return Result.failure(IllegalArgumentException("সাপ্তাহিক লক্ষ্য মাসিক লক্ষ্যের চেয়ে বড় হতে পারবে না"))
                }
                GoalCreationScope.QUARTERLY_ONLY to (gW ?: gM ?: gQ)
            }
            goals.size == 1 && gW != null && gW.parentGoalId == null -> {
                if (gW.targetValue <= 0.0) {
                    return Result.failure(IllegalArgumentException("সাপ্তাহিক লক্ষ্য ০-এর বেশি হতে হবে"))
                }
                GoalCreationScope.WEEKLY_ONLY to gW
            }
            goals.size == 1 && gM != null && gM.parentGoalId == null -> {
                if (gM.targetValue <= 0.0) {
                    return Result.failure(IllegalArgumentException("মাসিক লক্ষ্য ০-এর বেশি হতে হবে"))
                }
                GoalCreationScope.MONTHLY_ONLY to gM
            }
            else -> null
        }

        if (scopeAndAnchor != null) {
            val (scope, anchor) = scopeAndAnchor
            val relaxed = isSelfEditDeleteUnlockedForCurrentUser()
            val quotaCheck = validator.validateGoalCreationWithQuota(
                title = anchor.title,
                scope = scope,
                priorityRank = anchor.priorityRank,
                existingGoals = existingGoals,
                relaxedLock = relaxed
            )
            if (quotaCheck.isFailure) return quotaCheck
        }

        database.withTransaction {
            dao.upsertGoals(goals.map { it.copy(currentValue = 0.0).toEntity() })
        }
        goals.filter { !it.isDefaultSeed }.forEach { g ->
            syncEngine.queueOutboxAndTriggerSync("GOAL", g.id, "UPSERT")
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun createNextWeekGoal(goal: SmartGoal): Result<Unit> {
        if (goal.title.isBlank()) {
            return Result.failure(IllegalArgumentException("সাপ্তাহিক গোলের নাম লিখুন"))
        }
        if (goal.targetValue <= 0.0) {
            return Result.failure(IllegalArgumentException("সাপ্তাহিক লক্ষ্য ০-এর বেশি হতে হবে"))
        }
        if (goal.parentGoalId.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("মূল মাসিক গোল পাওয়া যায়নি"))
        }
        val existingGoals = dao.observeGoals().first().map { it.toDomain() }
        val duplicate = existingGoals.any {
            it.horizon == GoalHorizon.WEEKLY &&
                it.parentGoalId == goal.parentGoalId &&
                it.startDateIso == goal.startDateIso &&
                it.startDateIso.isNotBlank()
        }
        if (duplicate) {
            return Result.failure(IllegalStateException("এই সপ্তাহের গোল ইতিমধ্যে সেট করা আছে"))
        }
        markSeedCompleted()
        val cleanGoal = goal.copy(currentValue = 0.0, isDefaultSeed = false)
        database.withTransaction {
            dao.upsertGoal(cleanGoal.toEntity())
        }
        syncEngine.queueOutboxAndTriggerSync("GOAL", cleanGoal.id, "UPSERT")
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun editGoal(
        goalId: String,
        title: String,
        targetValue: Double,
        unit: String,
        priorityRank: GoalPriorityRank
    ): Result<Unit> {
        if (!isSelfEditDeleteUnlockedForCurrentUser()) {
            return Result.failure(
                IllegalStateException("🔒 গ্রুপ ম্যানেজার বর্তমানে নিজে এডিট/ডিলিট লক করে রেখেছেন।")
            )
        }
        val existing = dao.getGoalById(goalId)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("গোল পাওয়া যায়নি"))
        val cleanTitle = title.trim()
        val cleanUnit = unit.trim().ifBlank { existing.unit.ifBlank { "টি" } }
        val cleanTarget = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(targetValue)
        if (cleanTitle.isBlank() || cleanTarget <= 0.0) {
            return Result.failure(IllegalArgumentException("সঠিক গোলের নাম ও লক্ষ্য সংখ্যা লিখুন"))
        }
        val allGoals = dao.observeGoals().first().map { it.toDomain() }
        val updatedChain = com.accountabilityos.domain.usecase.PropagateCascadeGoalEditUseCase()
            .computeUpdatedGoals(
                allGoals = allGoals,
                editedGoalId = existing.id,
                newTitle = cleanTitle,
                newTargetValue = cleanTarget,
                newUnit = cleanUnit,
                newPriorityRank = priorityRank
            )
        val goalsToSave = updatedChain.ifEmpty {
            listOf(
                existing.copy(
                    title = cleanTitle,
                    targetValue = cleanTarget,
                    unit = cleanUnit,
                    priorityRank = priorityRank,
                    measurableMetric = "${com.accountabilityos.domain.usecase.DecimalInputHelper.formatGoalNumber(cleanTarget)} $cleanUnit"
                )
            )
        }
        database.withTransaction {
            dao.upsertGoals(goalsToSave.map { it.toEntity() })
        }
        goalsToSave
            .filter { !it.isDefaultSeed }
            .sortedBy { it.horizon.orderIndex }
            .forEach { g ->
                syncEngine.queueOutboxAndTriggerSync("GOAL", g.id, "UPSERT")
            }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun selfDeleteGoal(goalId: String): Result<Unit> {
        val user = observeCurrentUser().first()
        val existing = dao.getGoalById(goalId)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("গোল পাওয়া যায়নি"))
        if (existing.isDefaultSeed) return deleteDefaultGoal(goalId)
        if (!isSelfEditDeleteUnlockedForCurrentUser()) {
            return Result.failure(
                IllegalStateException("🔒 সরাসরি ডিলিট লক করা আছে — ম্যানেজারের অনুমোদনের জন্য ডিলিট আবেদন পাঠান।")
            )
        }
        val rootId = findGoalCascadeRootId(goalId)
        archiveGoalTreeLocally(rootId, user.id, "User deleted")
        dao.deleteDeletionRequestsForTarget(DeletionTargetType.GOAL.name, rootId)
        dao.deleteDeletionRequestsForTarget(DeletionTargetType.GOAL.name, goalId)
        syncEngine.queueOutboxAndTriggerSync("GOAL", rootId, "SELF_DELETE")
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun upsertDailyTimeLog(log: DailyTimeLog): Result<Unit> {
        val deadlineCheck = validator.validateUpdateDeadline(log.dateIso)
        if (deadlineCheck.isFailure) return deadlineCheck
        if (log.plannedMinutes !in 1..1_440) {
            return Result.failure(IllegalArgumentException("পরিকল্পিত সময় ১ মিনিট থেকে ২৪ ঘণ্টার (১,৪৪০ মিনিট) মধ্যে হতে হবে"))
        }
        if (log.actualMinutes !in 0..1_440) {
            return Result.failure(IllegalArgumentException("কাজের সময় ০ থেকে ২৪ ঘণ্টার (১,৪৪০ মিনিট) মধ্যে হতে হবে"))
        }
        val currentUid = log.userId.ifBlank { observeCurrentUser().first().id }
        val stamped = log.copy(userId = currentUid)
        dao.upsertTimeLog(stamped.toEntity())
        if (currentUid.isNotBlank()) {
            dao.deleteTimeLog("", log.dateIso)
        }
        if (!stamped.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("TIME_LOG", stamped.dateIso, "UPSERT")
        }
        return Result.success(Unit)
    }

    override suspend fun createScheduleSlot(slot: WeeklyScheduleSlot): Result<Unit> {
        if (slot.title.isBlank() || slot.weeklyGoalId.isBlank() || slot.daysOfWeek.isEmpty()) {
            return Result.failure(IllegalArgumentException("কাজের নাম, বার এবং সাপ্তাহিক গোল নির্বাচন করুন"))
        }
        dao.upsertScheduleSlot(slot.toEntity())
        if (!slot.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("SCHEDULE_SLOT", slot.id, "UPSERT")
        }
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

        val weeklyGoalEntity = dao.getGoalById(log.weeklyGoalId)
        if (weeklyGoalEntity != null) {
            val allLogs = dao.observeDailyProgressLogs().first().map { it.toDomain() }
                .filter { it.weeklyGoalId == log.weeklyGoalId }
            val existingSum = computeActiveWeekLogSum(
                weeklyGoal = weeklyGoalEntity.toDomain(),
                logs = allLogs,
                referenceDateIso = targetDateToValidate,
                excludeDirectDateIso = null
            )
            val capCheck = rollupUseCase.validateWeeklyGoalDayAllocation(
                weeklyTarget = weeklyGoalEntity.targetValue,
                otherDaysTotalInWeek = existingSum,
                newDayUnits = log.completedUnits,
                unitLabel = weeklyGoalEntity.unit
            )
            if (capCheck.isFailure) return capCheck.map { }
        }

        dao.upsertProgressLog(log.toEntity())
        refreshCurrentUserTaskProgress()
        if (!log.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("PROGRESS_LOG", log.id, "UPSERT")
        }
        return Result.success(Unit)
    }

    override suspend fun updateWeeklyGoalDayProgress(
        weeklyGoalId: String,
        dateIso: String,
        newTotalUnitsForDay: Double,
        unitLabel: String,
        note: String,
        todayIso: String
    ): Result<Boolean> {
        val windowCheck = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
            .validateGoalLogDateWindow(targetDateIso = dateIso, todayIso = todayIso)
        if (windowCheck.isFailure) return Result.failure(windowCheck.exceptionOrNull()!!)

        val goalEntity = dao.getGoalById(weeklyGoalId)
            ?: return Result.failure(IllegalArgumentException("সাপ্তাহিক গোল পাওয়া যায়নি"))
        val weeklyGoal = goalEntity.toDomain()
        val allGoals = dao.observeGoals().first().map { it.toDomain() }
        val allLogs = dao.observeDailyProgressLogs().first().map { it.toDomain() }
        val logsForGoal = allLogs.filter { it.weeklyGoalId == weeklyGoalId }

        val otherDaysSum = if (weeklyGoal.horizon == GoalHorizon.MONTHLY) {
            computeActiveMonthOtherUnitsSum(
                monthlyGoal = weeklyGoal,
                allGoals = allGoals,
                allLogs = allLogs,
                referenceDateIso = dateIso,
                excludeDirectDateIso = dateIso
            )
        } else {
            computeActiveWeekLogSum(
                weeklyGoal = weeklyGoal,
                logs = logsForGoal,
                referenceDateIso = dateIso,
                excludeDirectDateIso = dateIso
            )
        }

        val validation = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = weeklyGoal.targetValue,
            otherDaysTotalInWeek = otherDaysSum,
            newDayUnits = newTotalUnitsForDay,
            unitLabel = unitLabel
        )
        if (validation.isFailure) return validation

        val user = observeCurrentUser().first()
        val existingLogsForDate = logsForGoal.filter {
            (it.makeupForDateIso ?: it.logDateIso) == dateIso
        }
        val reusedLogId = existingLogsForDate.firstOrNull()?.id ?: UUID.randomUUID().toString()
        val hadMultipleLogsForDate = existingLogsForDate.size > 1
        var syncedLog: DailyProgressLog? = null
        database.withTransaction {
            dao.deleteDirectGoalLogsForDate(weeklyGoalId, dateIso)
            if (com.accountabilityos.domain.usecase.DecimalInputHelper.toScaled100(newTotalUnitsForDay) > 0L) {
                val newLog = DailyProgressLog(
                    id = reusedLogId,
                    userId = user.id,
                    groupId = weeklyGoal.groupId,
                    scheduleSlotId = null,
                    scheduleSlotTitle = weeklyGoal.periodLabel,
                    weeklyGoalId = weeklyGoalId,
                    logDateIso = dateIso,
                    makeupForDateIso = null,
                    completedUnits = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(newTotalUnitsForDay),
                    unitLabel = unitLabel,
                    note = note.trim()
                )
                dao.upsertProgressLog(newLog.toEntity())
                syncedLog = newLog
            }
        }
        val synced = syncedLog
        if (synced != null) {
            if (hadMultipleLogsForDate) {
                syncEngine.queueOutboxAndTriggerSync(
                    "PROGRESS_LOG",
                    "${weeklyGoalId}_${dateIso}_cleanup",
                    "DELETE_DATE",
                    payloadJson = "$weeklyGoalId|$dateIso"
                )
            }
            syncEngine.queueOutboxAndTriggerSync("PROGRESS_LOG", synced.id, "UPSERT")
        } else {
            syncEngine.queueOutboxAndTriggerSync(
                "PROGRESS_LOG",
                "${weeklyGoalId}_$dateIso",
                "DELETE_DATE",
                payloadJson = "$weeklyGoalId|$dateIso"
            )
        }
        refreshCurrentUserTaskProgress()
        return validation
    }

    private fun computeActiveWeekLogSum(
        weeklyGoal: SmartGoal,
        logs: List<DailyProgressLog>,
        referenceDateIso: String,
        excludeDirectDateIso: String?
    ): Double {
        val calc = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
        val filtered = logs.filterNot { log ->
            excludeDirectDateIso != null &&
                (log.makeupForDateIso ?: log.logDateIso) == excludeDirectDateIso
        }
        if (weeklyGoal.startDateIso.isBlank()) {
            return com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(
                filtered.sumOf { it.completedUnits }
            )
        }
        if (weeklyGoal.horizon == GoalHorizon.MONTHLY) {
            val window = calc.activeHorizonWindow(weeklyGoal.startDateIso, 1, referenceDateIso)
            return com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(
                filtered.filter { log ->
                    if (window == null) true
                    else {
                        val d = runCatching { LocalDate.parse(log.makeupForDateIso ?: log.logDateIso) }.getOrNull()
                        d == null || (!d.isBefore(window.first) && !d.isAfter(window.second))
                    }
                }.sumOf { it.completedUnits }
            )
        }
        val activeWeek = calc.computeActiveWeekTimeline(
            startDateIso = weeklyGoal.startDateIso,
            todayIso = referenceDateIso,
            fallbackPeriodLabel = weeklyGoal.periodLabel
        )
        val ws = LocalDate.parse(activeWeek.weekStartIso)
        val we = LocalDate.parse(activeWeek.weekEndIso)
        return com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(
            filtered.filter { log ->
                val d = runCatching { LocalDate.parse(log.makeupForDateIso ?: log.logDateIso) }.getOrNull()
                d == null || (!d.isBefore(ws) && !d.isAfter(we))
            }.sumOf { it.completedUnits }
        )
    }

    /**
     * B-07: Computes total units already logged in the active Calendar Month for a Monthly goal
     * (child Weekly goals W1..W4 capped per calendar week + other direct/buffer days in that month),
     * excluding [excludeDirectDateIso] on the Monthly goal itself so editing a buffer day stays exact.
     */
    private fun computeActiveMonthOtherUnitsSum(
        monthlyGoal: SmartGoal,
        allGoals: List<SmartGoal>,
        allLogs: List<DailyProgressLog>,
        referenceDateIso: String,
        excludeDirectDateIso: String?
    ): Double {
        val calc = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
        val window = calc.activeHorizonWindow(
            startDateIso = monthlyGoal.startDateIso.ifBlank { referenceDateIso },
            monthsPerCycle = 1,
            todayIso = referenceDateIso
        )
        fun inWindow(log: DailyProgressLog): Boolean {
            if (window == null) return true
            val d = runCatching { LocalDate.parse(log.makeupForDateIso ?: log.logDateIso) }.getOrNull()
            return d == null || (!d.isBefore(window.first) && !d.isAfter(window.second))
        }
        val childWeeklies = allGoals.filter {
            it.horizon == GoalHorizon.WEEKLY && it.parentGoalId == monthlyGoal.id
        }
        val weeklySum = childWeeklies.sumOf { wg ->
            val wgLogs = allLogs.filter { it.weeklyGoalId == wg.id && inWindow(it) }
            wgLogs.groupBy { log ->
                val d = runCatching { LocalDate.parse(log.makeupForDateIso ?: log.logDateIso) }.getOrNull()
                    ?: LocalDate.parse(referenceDateIso)
                calc.calendarBucketKey(d)
            }.values.sumOf { bucketLogs ->
                com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(
                    bucketLogs.sumOf { it.completedUnits }
                ).coerceIn(0.0, wg.targetValue)
            }
        }
        val directOtherSum = allLogs
            .filter { it.weeklyGoalId == monthlyGoal.id && inWindow(it) }
            .filterNot { log ->
                excludeDirectDateIso != null &&
                    (log.makeupForDateIso ?: log.logDateIso) == excludeDirectDateIso
            }
            .sumOf { it.completedUnits }
        return com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(weeklySum + directOtherSum)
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
        database.withTransaction {
            // Walk up to default seed root so deleting a default weekly goal doesn't leave 0% locked parent shells
            var rootId = goalId
            val visited = HashSet<String>()
            while (visited.add(rootId)) {
                val pId = dao.getGoalById(rootId)?.parentGoalId
                if (pId.isNullOrBlank()) break
                val parent = dao.getGoalById(pId) ?: break
                if (!parent.isDefaultSeed) break
                // Only walk up if parent has no other surviving siblings
                val siblings = dao.getDefaultChildGoals(pId)
                if (siblings.size > 1) break
                rootId = pId
            }
            deleteGoalCascadeDefaultOnly(rootId)
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    private suspend fun deleteGoalCascadeDefaultOnly(goalId: String) {
        val childDefaults = dao.getDefaultChildGoals(goalId)
        childDefaults.forEach { child ->
            deleteGoalCascadeDefaultOnly(child.id)
        }
        dao.deleteProgressLogsForGoal(goalId)
        dao.deleteScheduleSlotsForGoal(goalId)
        dao.deleteDefaultTasksForWeeklyGoal(goalId)
        dao.deleteDefaultGoalById(goalId)
    }

    override suspend fun createDailyTask(task: DailyTask): Result<Unit> {
        val check = validator.validateNewDailyTask(task.title, task.weeklyGoalId)
        if (check.isFailure) return check
        val deadlineCheck = validator.validateUpdateDeadline(task.scheduledDateIso)
        if (deadlineCheck.isFailure) return deadlineCheck
        dao.upsertDailyTask(task.toEntity())
        refreshCurrentUserTaskProgress()
        if (!task.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("DAILY_TASK", task.id, "UPSERT")
        }
        return Result.success(Unit)
    }

    override suspend fun toggleDailyTask(taskId: String): Result<Unit> {
        val existing = dao.getDailyTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("Task not found"))
        val deadlineCheck = validator.validateUpdateDeadline(existing.scheduledDateIso)
        if (deadlineCheck.isFailure) return deadlineCheck

        val updated = existing.copy(isCompleted = !existing.isCompleted)
        dao.upsertDailyTask(updated)
        refreshCurrentUserTaskProgress()

        if (!updated.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("DAILY_TASK", updated.id, "UPSERT")
        }
        return Result.success(Unit)
    }

    override suspend fun deleteDailyTask(taskId: String): Result<Unit> {
        val existing = dao.getDailyTaskById(taskId)
            ?: return Result.failure(IllegalArgumentException("টাস্ক পাওয়া যায়নি"))
        if (!existing.isDefaultSeed) {
            val deadlineCheck = validator.validateUpdateDeadline(existing.scheduledDateIso)
            if (deadlineCheck.isFailure) return deadlineCheck
        } else {
            markSeedCompleted()
        }
        dao.deleteDailyTaskById(taskId)
        refreshCurrentUserTaskProgress()
        if (!existing.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("DAILY_TASK", taskId, "DELETE")
        }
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
            .filter { it.tier == habit.tier && !it.isDefaultSeed }
        val check = validator.validateNewHabit(
            title = habit.title,
            tier = habit.tier,
            scheduledDays = habit.scheduledDays,
            existingHabitsInTier = existingInTier
        )
        if (check.isFailure) return check
        dao.upsertHabit(habit.toEntity())
        if (!habit.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("HABIT", habit.id, "UPSERT")
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun toggleHabitDay(habitId: String, dayIndex: Int): Result<Unit> {
        if (dayIndex !in 0..6) return Result.failure(IllegalArgumentException("Invalid day index"))
        val targetDateIso = validator.weekDateForHabitIndex(dayIndex, LocalDate.now()).toString()
        return toggleHabitDate(habitId, targetDateIso)
    }

    override suspend fun toggleHabitDate(habitId: String, targetDateIso: String): Result<Unit> {
        val existing = dao.getHabitById(habitId)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("Habit not found"))
        val toggleCheck = validator.validateHabitDateToggle(existing, targetDateIso)
        if (toggleCheck.isFailure) return toggleCheck

        val today = LocalDate.now()
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSaturday = today.minusDays(daysSinceSat.toLong())

        val updatedDates = existing.completedDates.toMutableSet()
        // Materialize ONLY elapsed scheduled days (<= today) from legacy flags so future dates are never stamped.
        if (updatedDates.isEmpty() && existing.completedDaysThisWeek.any { it }) {
            existing.completedDaysThisWeek.forEachIndexed { idx, done ->
                if (done && idx <= daysSinceSat) {
                    val dayDate = weekSaturday.plusDays(idx.toLong())
                    val routineDay = RoutineDay.fromIsoDayOfWeek(dayDate.dayOfWeek.value)
                    if (existing.scheduledDays.isEmpty() || routineDay in existing.scheduledDays) {
                        updatedDates.add(dayDate.toString())
                    }
                }
            }
        }
        if (targetDateIso in updatedDates) {
            updatedDates.remove(targetDateIso)
        } else {
            updatedDates.add(targetDateIso)
        }

        val updatedWeekFlags = (0..6).map { offset ->
            weekSaturday.plusDays(offset.toLong()).toString() in updatedDates
        }
        val realStreak = validator.calculateHabitStreak(
            scheduledDays = existing.scheduledDays,
            completedDates = updatedDates,
            today = today
        )
        val updated = existing.copy(
            completedDaysThisWeek = updatedWeekFlags,
            completedDates = updatedDates,
            currentStreakDays = realStreak
        )
        dao.upsertHabit(updated.toEntity())
        if (!updated.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("HABIT", updated.id, "UPSERT")
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun editHabit(habit: Habit): Result<Unit> {
        if (!isSelfEditDeleteUnlockedForCurrentUser()) {
            return Result.failure(
                IllegalStateException("🔒 গ্রুপ ম্যানেজার বর্তমানে নিজে এডিট/ডিলিট লক করে রেখেছেন।")
            )
        }
        val existing = dao.getHabitById(habit.id)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("অভ্যাস পাওয়া যায়নি"))
        val cleanTitle = habit.title.trim()
        if (cleanTitle.isBlank()) {
            return Result.failure(IllegalArgumentException("অভ্যাসের নাম লিখুন"))
        }
        if (habit.scheduledDays.isEmpty()) {
            return Result.failure(IllegalArgumentException("সপ্তাহের অন্তত ১টি বার নির্বাচন করুন"))
        }
        val safeTarget = if (habit.measurementMode == HabitMeasurementMode.MEASURABLE) {
            com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(habit.dailyTargetValue)
                .takeIf { it > 0.0 }
                ?: return Result.failure(IllegalArgumentException("দৈনিক লক্ষ্য ০-এর বেশি হতে হবে"))
        } else {
            1.0
        }
        val today = LocalDate.now()
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSaturday = today.minusDays(daysSinceSat.toLong())
        val recalculatedDates = if (habit.measurementMode == HabitMeasurementMode.MEASURABLE && existing.dailyLoggedUnits.isNotEmpty()) {
            existing.dailyLoggedUnits.entries
                .filter { (_, logged) -> logged + 1e-9 >= safeTarget }
                .map { it.key }
                .toSet()
        } else {
            existing.completedDates
        }
        val recalculatedWeekFlags = (0..6).map { offset ->
            weekSaturday.plusDays(offset.toLong()).toString() in recalculatedDates
        }
        val updated = existing.copy(
            title = cleanTitle,
            tier = habit.tier,
            lifePriority = habit.lifePriority,
            scheduledDays = habit.scheduledDays,
            targetDaysPerWeek = habit.scheduledDays.size,
            measurementMode = habit.measurementMode,
            dailyTargetValue = safeTarget,
            unit = if (habit.measurementMode == HabitMeasurementMode.MEASURABLE) habit.unit.trim() else "",
            completedDates = recalculatedDates,
            completedDaysThisWeek = recalculatedWeekFlags
        )
        val recalculatedStreak = validator.calculateHabitStreak(updated, today)
        val finalHabit = updated.copy(currentStreakDays = recalculatedStreak)
        dao.upsertHabit(finalHabit.toEntity())
        if (!finalHabit.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("HABIT", finalHabit.id, "UPSERT")
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun logHabitUnits(
        habitId: String,
        targetDateIso: String,
        units: Double
    ): Result<Unit> {
        val existing = dao.getHabitById(habitId)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("অভ্যাস পাওয়া যায়নি"))
        val toggleCheck = validator.validateHabitDateToggle(existing, targetDateIso)
        if (toggleCheck.isFailure) return toggleCheck

        val today = LocalDate.now()
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSaturday = today.minusDays(daysSinceSat.toLong())
        val cleanUnits = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(units.coerceAtLeast(0.0))

        val updatedUnits = existing.dailyLoggedUnits.toMutableMap()
        val updatedDates = existing.completedDates.toMutableSet()
        if (cleanUnits <= 0.0) {
            updatedUnits.remove(targetDateIso)
            updatedDates.remove(targetDateIso)
        } else {
            updatedUnits[targetDateIso] = cleanUnits
            if (existing.dailyTargetValue > 0.0 && cleanUnits + 1e-9 >= existing.dailyTargetValue) {
                updatedDates.add(targetDateIso)
            } else {
                updatedDates.remove(targetDateIso)
            }
        }

        val updatedWeekFlags = (0..6).map { offset ->
            val iso = weekSaturday.plusDays(offset.toLong()).toString()
            val u = updatedUnits[iso] ?: 0.0
            (existing.dailyTargetValue > 0.0 && u + 1e-9 >= existing.dailyTargetValue) || iso in updatedDates
        }
        val draft = existing.copy(
            completedDaysThisWeek = updatedWeekFlags,
            completedDates = updatedDates,
            dailyLoggedUnits = updatedUnits
        )
        val realStreak = validator.calculateHabitStreak(draft, today)
        val finalHabit = draft.copy(currentStreakDays = realStreak)
        dao.upsertHabit(finalHabit.toEntity())
        if (!finalHabit.isDefaultSeed) {
            syncEngine.queueOutboxAndTriggerSync("HABIT", finalHabit.id, "UPSERT")
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun selfDeleteHabit(habitId: String): Result<Unit> {
        val existing = dao.getHabitById(habitId)?.toDomain()
            ?: return Result.failure(IllegalArgumentException("অভ্যাস পাওয়া যায়নি"))
        if (existing.isDefaultSeed) return deleteDefaultHabit(habitId)
        if (!isSelfEditDeleteUnlockedForCurrentUser()) {
            return Result.failure(
                IllegalStateException("🔒 সরাসরি ডিলিট লক করা আছে — ম্যানেজারের অনুমোদনের জন্য ডিলিট আবেদন পাঠান।")
            )
        }
        dao.deleteHabitById(habitId)
        dao.deleteDeletionRequestsForTarget(DeletionTargetType.HABIT.name, habitId)
        syncEngine.queueOutboxAndTriggerSync("HABIT", habitId, "SELF_DELETE")
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultHabit(habitId: String): Result<Unit> {
        val existing = dao.getHabitById(habitId)
            ?: return Result.failure(IllegalArgumentException("Habit not found"))
        val check = validator.validateDefaultItemDeletion(existing.isDefaultSeed)
        if (check.isFailure) return check

        markSeedCompleted()
        dao.deleteDefaultHabitById(habitId)
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun clearAllDefaultSeedItems(): Result<Unit> {
        markSeedCompleted()
        dao.deleteAllDefaultProgressLogs()
        dao.deleteAllDefaultScheduleSlots()
        dao.deleteAllDefaultDailyTasks()
        dao.deleteAllDefaultGoals()
        dao.deleteAllDefaultHabits()
        dao.deleteAllDefaultFundEntries()
        dao.deleteAllDefaultSadaqahDisbursements()

        // Only create a clean non-default Month 1 entry if user has zero real fund entries yet
        if (dao.observeFundEntries().first().isEmpty()) {
            val user = observeCurrentUser().first()
            val group = observeActiveGroup().first()
            val myMemberId = group.members.firstOrNull { it.userId == user.id }?.id ?: SeedIds.MEMBER_TARIQ
            val targetGroupId = group.id.takeIf { it.isNotBlank() } ?: SeedIds.GROUP_BARAKAH
            val ym = YearMonth.now()
            val liveSummary = computeLiveGoalFlowSummary()
            val pct = kotlin.math.round(liveSummary.overallPercent).toInt().coerceIn(0, 100)
            val month1Entry = fundSettlementUseCase.calculateMonthlyEntry(
                groupId = targetGroupId,
                memberId = myMemberId,
                monthKey = ym.toString(),
                monthDisplayLabel = "মাস ১ • ১০% শুরু জমা (চলমান: $pct%)",
                monthNumberInCycle = 1,
                monthlyIncomeBdt = user.privateMonthlyIncomeBdt,
                completionPercentage = pct
            ).copy(
                id = CloudSnapshotHydrator.deterministicFundEntryId(myMemberId, ym.toString()),
                isCurrentActiveMonth = true,
                isDefaultSeed = false
            )
            dao.upsertFundEntries(listOf(month1Entry.toEntity()))
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun requestItemDeletion(
        targetType: DeletionTargetType,
        targetId: String,
        reason: String
    ): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()

        val (resolvedId, title, meta) = when (targetType) {
            DeletionTargetType.GOAL -> {
                val goal = dao.getGoalById(targetId)?.toDomain()
                    ?: return Result.failure(IllegalArgumentException("গোল পাওয়া যায়নি"))
                if (goal.isDefaultSeed) {
                    return deleteDefaultGoal(goal.id)
                }
                val rootId = findGoalCascadeRootId(goal.id)
                val rankLabel = if (goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO) "১ম প্রাধান্য" else "২য় প্রাধান্য"
                Triple(rootId, goal.title, "$rankLabel • ${goal.horizon.titleBn}")
            }
            DeletionTargetType.HABIT -> {
                val habit = dao.getHabitById(targetId)?.toDomain()
                    ?: return Result.failure(IllegalArgumentException("অভ্যাস পাওয়া যায়নি"))
                if (habit.isDefaultSeed) {
                    return deleteDefaultHabit(habit.id)
                }
                Triple(habit.id, habit.title, "${habit.tier.titleBn} • ${habit.formattedScheduledDays(isBangla = true)}")
            }
        }

        val existingPending = dao.getPendingDeletionRequest(targetType.name, resolvedId)
        if (existingPending != null) {
            return Result.success(Unit)
        }

        val request = DeletionRequest(
            id = UUID.randomUUID().toString(),
            groupId = group.id,
            requesterUserId = user.id,
            requesterName = user.fullName,
            targetType = targetType,
            targetId = resolvedId,
            targetTitle = title,
            targetMeta = meta,
            reason = reason.trim(),
            status = DeletionRequestStatus.PENDING,
            createdDateIso = LocalDate.now().toString()
        )
        dao.upsertDeletionRequest(request.toEntity())
        syncEngine.queueOutboxAndTriggerSync("DELETION_REQUEST", request.id, "UPSERT")
        return Result.success(Unit)
    }

    override suspend fun approveDeletionRequest(requestId: String): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val isManager = group.isUserManager(user.id, user.isSuperAdmin)
        val req = dao.getDeletionRequestById(requestId)?.toDomain()

        if (req == null) {
            if (user.isSuperAdmin && supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
                return supabaseSync.resolveItemDeletionRequest(requestId, approve = true)
            }
            return Result.failure(IllegalArgumentException("ডিলিট আবেদন পাওয়া যায়নি"))
        }

        val peerCheck = validator.validatePeerManagerDeletionApproval(
            request = req,
            approverUserId = user.id,
            isApproverGroupManager = isManager,
            isApproverSuperAdmin = user.isSuperAdmin
        )
        if (peerCheck.isFailure) return peerCheck

        var syncedDeletionRemotely = false
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            val remoteRes = supabaseSync.resolveItemDeletionRequest(requestId, approve = true)
            if (remoteRes.isSuccess) {
                syncedDeletionRemotely = true
            } else {
                val msg = remoteRes.exceptionOrNull()?.message.orEmpty()
                when {
                    msg.contains("cannot approve", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("আপনি নিজের ডিলিট আবেদন নিজে অনুমোদন করতে পারবেন না। অন্য একজন ম্যানেজারের অনুমোদন প্রয়োজন।"))
                    msg.contains("not found", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("এই ডিলিট আবেদনটি আর পেন্ডিং অবস্থায় নেই।"))
                    msg.contains("authorization", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("এই কাজটি করার অনুমতি আপনার নেই।"))
                }
            }
        }

        when (req.targetType) {
            DeletionTargetType.GOAL -> archiveGoalTreeLocally(
                rootId = req.targetId,
                actorUserId = user.id,
                reason = req.reason.ifBlank { "Approved deletion" }
            )
            DeletionTargetType.HABIT -> dao.deleteHabitById(req.targetId)
        }
        dao.upsertDeletionRequest(req.copy(status = DeletionRequestStatus.APPROVED).toEntity())
        if (!syncedDeletionRemotely) {
            syncEngine.queueOutboxAndTriggerSync("RESOLVE_DELETION", requestId, "UPSERT", "true")
        }
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun rejectDeletionRequest(requestId: String): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val isManager = group.isUserManager(user.id, user.isSuperAdmin)
        val req = dao.getDeletionRequestById(requestId)?.toDomain()

        if (req == null) {
            if (user.isSuperAdmin && supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
                return supabaseSync.resolveItemDeletionRequest(requestId, approve = false)
            }
            return Result.failure(IllegalArgumentException("ডিলিট আবেদন পাওয়া যায়নি"))
        }

        val peerCheck = validator.validatePeerManagerDeletionApproval(
            request = req,
            approverUserId = user.id,
            isApproverGroupManager = isManager,
            isApproverSuperAdmin = user.isSuperAdmin
        )
        if (peerCheck.isFailure) return peerCheck

        var syncedRejectRemotely = false
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            val remoteRes = supabaseSync.resolveItemDeletionRequest(requestId, approve = false)
            if (remoteRes.isSuccess) {
                syncedRejectRemotely = true
            } else {
                val msg = remoteRes.exceptionOrNull()?.message.orEmpty()
                when {
                    msg.contains("cannot approve", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("আপনি নিজের ডিলিট আবেদন নিজে প্রত্যাখ্যান করতে পারবেন না।"))
                    msg.contains("authorization", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("এই কাজটি করার অনুমতি আপনার নেই।"))
                }
            }
        }
        dao.upsertDeletionRequest(req.copy(status = DeletionRequestStatus.REJECTED).toEntity())
        if (!syncedRejectRemotely) {
            syncEngine.queueOutboxAndTriggerSync("RESOLVE_DELETION", requestId, "UPSERT", "false")
        }
        return Result.success(Unit)
    }

    override suspend fun managerDirectDeleteGoal(goalId: String): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val isManager = group.isUserManager(user.id, user.isSuperAdmin)
        val target = dao.getGoalById(goalId)?.toDomain()

        if (target == null) {
            if (!isManager) {
                return Result.failure(IllegalStateException("শুধুমাত্র ম্যানেজার গোল ডিলিট করতে পারবেন"))
            }
            if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
                return supabaseSync.managerDirectDeleteItem("GOAL", goalId)
            }
            return Result.failure(IllegalArgumentException("গোল পাওয়া যায়নি"))
        }

        val check = validator.validateDirectUserDeletion(
            targetType = DeletionTargetType.GOAL,
            isDefaultSeed = target.isDefaultSeed,
            isManager = isManager,
            ownerUserId = target.userId,
            actorUserId = user.id,
            isSuperAdmin = user.isSuperAdmin
        )
        if (check.isFailure) return check

        val rootId = findGoalCascadeRootId(goalId)
        archiveGoalTreeLocally(rootId, user.id, "Manager archived")
        dao.deleteDeletionRequestsForTarget(DeletionTargetType.GOAL.name, rootId)
        dao.deleteDeletionRequestsForTarget(DeletionTargetType.GOAL.name, goalId)
        val op = if (group.isSoloMode) "SELF_DELETE" else "MANAGER_DELETE"
        syncEngine.queueOutboxAndTriggerSync("GOAL", rootId, op)
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun managerDirectDeleteHabit(habitId: String): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val isManager = group.isUserManager(user.id, user.isSuperAdmin)
        val target = dao.getHabitById(habitId)?.toDomain()

        if (target == null) {
            if (!isManager) {
                return Result.failure(IllegalStateException("শুধুমাত্র ম্যানেজার অভ্যাস ডিলিট করতে পারবেন"))
            }
            if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
                return supabaseSync.managerDirectDeleteItem("HABIT", habitId)
            }
            return Result.failure(IllegalArgumentException("অভ্যাস পাওয়া যায়নি"))
        }

        val check = validator.validateDirectUserDeletion(
            targetType = DeletionTargetType.HABIT,
            isDefaultSeed = target.isDefaultSeed,
            isManager = isManager,
            ownerUserId = target.userId,
            actorUserId = user.id,
            isSuperAdmin = user.isSuperAdmin
        )
        if (check.isFailure) return check

        dao.deleteHabitById(habitId)
        dao.deleteDeletionRequestsForTarget(DeletionTargetType.HABIT.name, habitId)
        val op = if (group.isSoloMode) "DELETE" else "MANAGER_DELETE"
        syncEngine.queueOutboxAndTriggerSync("HABIT", habitId, op)
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    private suspend fun findGoalCascadeRootId(goalId: String): String {
        var currentId = goalId
        val visited = HashSet<String>()
        while (visited.add(currentId)) {
            val parentId = dao.getGoalById(currentId)?.parentGoalId
            if (parentId.isNullOrBlank()) break
            val parentExists = dao.getGoalById(parentId) != null
            if (!parentExists) break
            currentId = parentId
        }
        return currentId
    }

    private suspend fun archiveGoalTreeLocally(
        rootId: String,
        actorUserId: String,
        reason: String
    ) {
        val nowIso = java.time.Instant.now().toString()
        val idsToArchive = mutableListOf<String>()
        suspend fun collect(id: String) {
            idsToArchive.add(id)
            dao.getChildGoals(id).forEach { child -> collect(child.id) }
        }
        collect(rootId)
        database.withTransaction {
            idsToArchive.forEach { id ->
                dao.getGoalById(id)?.let { existing ->
                    if (existing.deletedAtIso.isNullOrBlank()) {
                        dao.upsertGoal(
                            existing.copy(
                                deletedAtIso = nowIso,
                                deletedByUserId = actorUserId,
                                deleteReason = reason.trim().ifBlank { existing.deleteReason }
                            )
                        )
                    }
                }
                // Drop any queued UPSERT for archived descendants so it never races with SELF_DELETE
                if (id != rootId) {
                    dao.deleteOutboxItemById("GOAL_$id")
                }
            }
        }
    }

    private suspend fun restoreGoalTreeLocally(rootId: String) {
        val idsToRestore = mutableListOf<String>()
        suspend fun collect(id: String) {
            idsToRestore.add(id)
            dao.getChildGoals(id).forEach { child -> collect(child.id) }
        }
        collect(rootId)
        database.withTransaction {
            idsToRestore.forEach { id ->
                dao.getGoalById(id)?.let { existing ->
                    dao.upsertGoal(
                        existing.copy(
                            deletedAtIso = null,
                            deletedByUserId = null,
                            deleteReason = ""
                        )
                    )
                }
            }
        }
    }

    private suspend fun deleteGoalTreeCompletely(goalId: String) {
        val children = dao.getChildGoals(goalId)
        children.forEach { child ->
            deleteGoalTreeCompletely(child.id)
        }
        dao.deleteProgressLogsForGoal(goalId)
        dao.deleteScheduleSlotsForGoal(goalId)
        dao.deleteTasksForWeeklyGoal(goalId)
        dao.deleteGoalById(goalId)
    }

    private suspend fun markSeedCompleted() {
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.INITIAL_SEED_COMPLETED] = true
            prefs[Keys.SCHEDULE_SEED_COMPLETED] = true
        }
    }

    private suspend fun refreshCurrentUserTaskProgress() {
        val today = LocalDate.now()
        val todayIso = today.toString()
        val metrics = computeLiveMemberProgressMetrics(today)

        val todayTasks = dao.observeDailyTasks().first().filter { it.scheduledDateIso == todayIso }
        val completedToday = todayTasks.count { it.isCompleted }

        val user = observeCurrentUser().first()
        val activeMembers = dao.observeActiveMembers().first()
        val meEntity = activeMembers.firstOrNull { it.userId == user.id }
            ?: dao.getMemberById(SeedIds.MEMBER_TARIQ)

        meEntity?.let { me ->
            dao.upsertMember(
                me.copy(
                    currentMonthCompletionPercent = metrics.monthlyOverallPercent,
                    weeklyCompletionPercent = metrics.weeklyOverallPercent,
                    goalCompletionPercent = metrics.goalCompletionPercent,
                    habitCompletionPercent = metrics.habitCompletionPercent,
                    todayTasksCompleted = completedToday,
                    todayTasksTotal = todayTasks.size
                )
            )
        }
    }

    override suspend fun shareTodayUpdateWithTeam(note: String): Result<Unit> {
        val summary = computeLiveGoalFlowSummary()
        val pct = kotlin.math.round(summary.overallPercent).toInt().coerceIn(0, 100)
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val meMember = group.members.firstOrNull { it.userId == user.id }

        val submission = WeeklySubmission(
            id = UUID.randomUUID().toString(),
            groupId = group.id,
            subTeamId = meMember?.subTeamId ?: group.subTeams.firstOrNull()?.id,
            memberId = meMember?.id ?: SeedIds.MEMBER_TARIQ,
            memberName = user.fullName,
            memberInitials = user.avatarInitials,
            weekLabel = "Daily Update • ${LocalDate.now()}",
            weeklyTarget = "Goal (70%) + Habit (30%)",
            completedSummary = "Goal: ${summary.goalScore.weightedPercent}% • Habit: ${summary.habitScore.weightedPercent}% → Overall $pct%. ${note.trim()}".trim(),
            completionPercentage = pct,
            isTargetMet = pct >= 80,
            whyNotMet = "",
            nextWeekImprovement = "Stay consistent on scheduled habits and weekly goals",
            encouragementsCount = 0,
            captainVerified = false,
            submittedTimeLabel = "এইমাত্র"
        )
        dao.upsertSubmission(submission.toEntity())
        refreshCurrentUserTaskProgress()
        syncEngine.queueOutboxAndTriggerSync("WEEKLY_SUBMISSION", submission.id, "UPSERT")
        return Result.success(Unit)
    }

    override suspend fun submitWeeklyReview(submission: WeeklySubmission): Result<Unit> {
        if (submission.weeklyTarget.isBlank() || submission.completedSummary.isBlank()) {
            return Result.failure(IllegalArgumentException("Target and Completed fields are required"))
        }
        dao.upsertSubmission(submission.toEntity())
        syncEngine.queueOutboxAndTriggerSync("WEEKLY_SUBMISSION", submission.id, "UPSERT")
        return Result.success(Unit)
    }

    override suspend fun encourageSubmission(submissionId: String): Result<Unit> {
        dao.incrementSubmissionEncouragement(submissionId)
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            supabaseSync.encourageWeeklySubmission(submissionId)
        }
        return Result.success(Unit)
    }

    override suspend fun verifySubmissionAsCaptain(submissionId: String): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val existing = dao.getSubmissionById(submissionId) ?: return Result.success(Unit)
        val actor = group.members.firstOrNull { it.userId == user.id }
        val isManager = group.isUserManager(user.id, user.isSuperAdmin)
        val isOwnSquadCaptain = actor?.role == MemberRole.CAPTAIN &&
            (existing.subTeamId == null || existing.subTeamId == actor.subTeamId)
        if (!isManager && !isOwnSquadCaptain) {
            return Result.failure(IllegalStateException("শুধুমাত্র গ্রুপ ম্যানেজার বা নিজ স্কোয়াডের ক্যাপ্টেন ভেরিফাই করতে পারবেন"))
        }
        dao.upsertSubmission(existing.copy(captainVerified = !existing.captainVerified))
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            supabaseSync.captainVerifyWeeklySubmission(submissionId)
        }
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
            return Result.failure(IllegalArgumentException("সদস্যের সঠিক পূর্ণ নাম লিখুন"))
        }
        val group = observeActiveGroup().first()
        val targetTeamId = subTeamId ?: group.subTeams.firstOrNull()?.id ?: SeedIds.TEAM_AL_FAJR
        val initials = cleanName.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "MB" }

        val newMember = GroupMember(
            id = UUID.randomUUID().toString(),
            groupId = group.id,
            subTeamId = targetTeamId,
            userId = UUID.randomUUID().toString(),
            fullName = cleanName,
            avatarInitials = initials,
            role = role,
            status = MemberStatus.ACTIVE,
            currentMonthCompletionPercent = 0,
            weeklyCompletionPercent = 0,
            todayTasksCompleted = 0,
            todayTasksTotal = 0
        )
        dao.upsertMember(newMember.toEntity())
        return Result.success(Unit)
    }

    override suspend fun inviteOrAddMemberByEmail(
        email: String,
        subTeamId: String?
    ): Result<EmailMemberInviteResult> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("শুধুমাত্র গ্রুপ ম্যানেজার নতুন সদস্য যোগ করতে পারবেন।"))
        }
        val cleanEmail = email.trim().lowercase()
        if (!validator.isValidEmailFormat(cleanEmail)) {
            return Result.failure(IllegalArgumentException("সঠিক ইমেইল অ্যাড্রেস লিখুন।"))
        }
        if (!supabaseSync.isConfigured || supabaseSync.awaitAuthUserId() == null) {
            return Result.failure(IllegalStateException("ইমেইল দিয়ে সদস্য খুঁজতে ইন্টারনেট ও ক্লাউড লগইন প্রয়োজন।"))
        }
        val group = observeActiveGroup().first()
        val res = supabaseSync.inviteOrAddMemberByEmail(
            groupId = group.id,
            email = cleanEmail,
            subTeamId = subTeamId ?: group.subTeams.firstOrNull()?.id
        )
        if (res.isFailure) return Result.failure(res.exceptionOrNull() ?: IllegalStateException("সদস্য যোগ ব্যর্থ হয়েছে।"))
        val json = res.getOrThrow()
        val rawOutcome = json["outcome"]?.toString()?.trim('"').orEmpty()
        val memberName = json["member_name"]?.toString()?.trim('"').orEmpty()
        val outcome = when (rawOutcome) {
            "ADDED_DIRECTLY" -> EmailMemberInviteOutcome.ADDED_DIRECTLY
            "INVITATION_SENT" -> EmailMemberInviteOutcome.INVITATION_SENT
            "ALREADY_IN_THIS_GROUP" -> EmailMemberInviteOutcome.ALREADY_IN_THIS_GROUP
            else -> EmailMemberInviteOutcome.USER_NOT_FOUND
        }
        if (outcome == EmailMemberInviteOutcome.ADDED_DIRECTLY || outcome == EmailMemberInviteOutcome.INVITATION_SENT) {
            syncEngine.resetSnapshotCache()
            syncWithCloud()
        }
        return Result.success(
            EmailMemberInviteResult(
                outcome = outcome,
                memberName = memberName,
                email = cleanEmail
            )
        )
    }

    override suspend fun respondToGroupInvitation(
        invitationId: String,
        accept: Boolean
    ): Result<String> {
        if (!supabaseSync.isConfigured || supabaseSync.awaitAuthUserId() == null) {
            return Result.failure(IllegalStateException("ইনভাইট গ্রহণ বা বাতিল করতে ইন্টারনেট সংযোগ প্রয়োজন।"))
        }
        val res = supabaseSync.respondToGroupInvitation(invitationId, accept)
        if (res.isFailure) {
            val raw = res.exceptionOrNull()?.message.orEmpty()
            if (raw.contains("only Manager", ignoreCase = true) || raw.contains("Promote another", ignoreCase = true)) {
                return Result.failure(
                    IllegalStateException("আপনি বর্তমান গ্রুপের একমাত্র ম্যানেজার। নতুন গ্রুপে যাওয়ার আগে বর্তমান গ্রুপে অন্য একজনকে ম্যানেজার বানান।")
                )
            }
            return Result.failure(res.exceptionOrNull() ?: IllegalStateException("অ্যাকশন ব্যর্থ হয়েছে।"))
        }
        val json = res.getOrThrow()
        val groupName = json["group_name"]?.toString()?.trim('"').orEmpty()
        dao.deleteGroupInvitationById(invitationId)
        syncEngine.resetSnapshotCache()
        syncWithCloud()
        return Result.success(groupName)
    }

    override suspend fun cancelGroupInvitation(invitationId: String): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("শুধুমাত্র গ্রুপ ম্যানেজার আমন্ত্রণ বাতিল করতে পারবেন।"))
        }
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            val res = supabaseSync.cancelGroupInvitation(invitationId)
            if (res.isFailure) return res
        }
        dao.deleteGroupInvitationById(invitationId)
        syncEngine.resetSnapshotCache()
        return Result.success(Unit)
    }

    override suspend fun removeGroupMember(memberId: String): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val removed = group.members.firstOrNull { it.id == memberId }
        if (memberId == SeedIds.MEMBER_TARIQ || removed?.userId == user.id) {
            return Result.failure(IllegalArgumentException("নিজেকে রিমুভ করার জন্য 'গ্রুপ থেকে লিভ নিন' ব্যবহার করুন"))
        }
        if (removed?.role == MemberRole.MANAGER && removed.status == MemberStatus.ACTIVE && !user.isSuperAdmin) {
            val otherManagers = group.activeMembers.count { it.role == MemberRole.MANAGER && it.id != memberId }
            if (otherManagers <= 0) {
                return Result.failure(IllegalStateException("গ্রুপের শেষ সক্রিয় ম্যানেজারকে রিমুভ করা যাবে না"))
            }
        }

        val isCloudOnline = supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null
        var syncedRemotely = false
        if (isCloudOnline) {
            val rpcRes = supabaseSync.removeGroupMember(memberId)
            if (rpcRes.isSuccess) {
                syncedRemotely = true
            } else {
                val msg = rpcRes.exceptionOrNull()?.message.orEmpty()
                when {
                    msg.contains("last active manager", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("গ্রুপের একমাত্র সক্রিয় ম্যানেজারকে সরানো যাবে না। আগে অন্য একজনকে ম্যানেজার বানান।"))
                    msg.contains("Leave Group", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("নিজেকে সরাতে 'গ্রুপ ছাড়ুন' বাটন ব্যবহার করুন।"))
                    msg.contains("authorization", ignoreCase = true) ->
                        return Result.failure(IllegalStateException("সদস্য সরানোর অনুমতি আপনার নেই।"))
                }
            }
        }

        dao.deleteMemberById(memberId)
        if (removed != null && removed.subTeamId != null) {
            val team = group.subTeams.firstOrNull { it.id == removed.subTeamId }
            if (team?.currentCaptainMemberId == memberId) {
                context.accountabilityDataStore.edit { prefs ->
                    prefs.remove(Keys.captainIdKey(team.id))
                }
            }
        }

        if (!syncedRemotely) {
            syncEngine.queueOutboxAndTriggerSync("REMOVE_MEMBER", memberId, "DELETE")
        } else {
            syncWithCloud()
        }
        return Result.success(Unit)
    }

    override suspend fun leaveCurrentGroup(): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        if (group.isSoloMode) {
            return Result.failure(IllegalStateException("আপনি বর্তমানে কোনো গ্রুপে নেই"))
        }
        val meMember = group.activeMembers.firstOrNull { it.userId == user.id }
        val otherActiveMembers = group.activeMembers.count { it.userId != user.id }
        val otherActiveManagers = group.activeMembers.count { it.userId != user.id && it.role == MemberRole.MANAGER }
        if (meMember?.role == MemberRole.MANAGER && otherActiveMembers > 0 && otherActiveManagers <= 0) {
            return Result.failure(
                IllegalStateException("আপনি এই গ্রুপের একমাত্র ম্যানেজার। লিভ নেওয়ার আগে অন্য একজন সক্রিয় সদস্যকে ম্যানেজার বানান।")
            )
        }

        val isCloudOnline = supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null
        var syncedRemotely = false
        if (isCloudOnline) {
            val rpcRes = supabaseSync.leaveAccountabilityGroup(group.id)
            if (rpcRes.isSuccess) {
                syncedRemotely = true
            } else {
                val msg = rpcRes.exceptionOrNull()?.message.orEmpty()
                if (msg.contains("only Manager", ignoreCase = true) ||
                    msg.contains("Promote another", ignoreCase = true)
                ) {
                    return Result.failure(
                        IllegalStateException("আপনি এই গ্রুপের একমাত্র ম্যানেজার। লিভ নেওয়ার আগে অন্য একজন সক্রিয় সদস্যকে ম্যানেজার বানান।")
                    )
                }
            }
        }

        // Cleanly transition back to Solo Mode locally without losing personal Goals/Habits!
        context.accountabilityDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_GROUP_ID)
            prefs.remove(Keys.ACTIVE_GROUP_NAME)
            prefs.remove(Keys.ACTIVE_GROUP_CODE)
            prefs.remove(Keys.ACTIVE_GROUP_MANAGER_ID)
            prefs.remove(Keys.GROUP_ENABLED_FEATURES)
            prefs[Keys.IS_SOLO_MODE] = true
            prefs[Keys.PENDING_GROUP_INVITE_CODE] = ""
        }
        database.withTransaction {
            dao.deleteAllMembers()
            dao.deleteAllSubmissions()
            dao.deleteAllDeletionRequests()
            dao.clearGroupIdOnGoals(user.id)
            dao.clearGroupIdOnHabits(user.id)
            dao.clearGroupIdOnProgressLogs(user.id)
            dao.clearGroupIdOnScheduleSlots(user.id)
        }

        if (!syncedRemotely) {
            syncEngine.queueOutboxAndTriggerSync("LEAVE_GROUP", group.id, "DELETE")
        } else {
            syncWithCloud()
        }
        return Result.success(Unit)
    }

    override suspend fun stepDownAsManager(): Result<Unit> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        if (group.isSoloMode) {
            return Result.failure(IllegalStateException("সোলো মোডে ম্যানেজার পদ নেই"))
        }
        val meMember = group.activeMembers.firstOrNull { it.userId == user.id }
            ?: return Result.failure(IllegalStateException("গ্রুপে আপনার সক্রিয় সদস্যপদ পাওয়া যায়নি"))
        if (meMember.role != MemberRole.MANAGER) {
            return Result.failure(IllegalStateException("আপনি বর্তমানে ম্যানেজার পদে নেই"))
        }
        val otherActiveManagers = group.activeMembers.filter { it.userId != user.id && it.role == MemberRole.MANAGER }
        if (otherActiveManagers.isEmpty() && !user.isSuperAdmin) {
            return Result.failure(
                IllegalStateException("ম্যানেজার পদ ছাড়ার আগে গ্রুপের অন্য একজন সক্রিয় সদস্যকে ম্যানেজার বানান।")
            )
        }

        val isCloudOnline = supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null
        var syncedRemotely = false
        if (isCloudOnline) {
            val rpcRes = supabaseSync.stepDownAsManager(group.id)
            if (rpcRes.isSuccess) {
                syncedRemotely = true
            } else {
                val msg = rpcRes.exceptionOrNull()?.message.orEmpty()
                if (msg.contains("other active Manager", ignoreCase = true) ||
                    msg.contains("not currently an active Manager", ignoreCase = true)
                ) {
                    return Result.failure(
                        IllegalStateException("ম্যানেজার পদ ছাড়ার আগে গ্রুপের অন্য একজন সক্রিয় সদস্যকে ম্যানেজার বানান।")
                    )
                }
            }
        }

        dao.getMemberById(meMember.id)?.let { existing ->
            dao.upsertMember(existing.copy(role = MemberRole.MEMBER.name))
        }
        otherActiveManagers.firstOrNull()?.let { nextMgr ->
            context.accountabilityDataStore.edit { prefs ->
                if (prefs[Keys.ACTIVE_GROUP_MANAGER_ID] == user.id) {
                    prefs[Keys.ACTIVE_GROUP_MANAGER_ID] = nextMgr.userId
                }
            }
        }

        if (!syncedRemotely) {
            syncEngine.queueOutboxAndTriggerSync("STEP_DOWN_MANAGER", group.id, "UPDATE")
        } else {
            syncWithCloud()
        }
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
            it.subTeamId == subTeamId && it.role != MemberRole.MANAGER && it.status == MemberStatus.ACTIVE
        }

        val rotated = rotateCaptainUseCase(team, squadMembers, nextMonthKey).getOrElse {
            return Result.failure(it)
        }
        return setSubTeamCaptain(
            subTeamId = subTeamId,
            memberId = rotated.currentCaptainMemberId,
            monthKey = rotated.captainMonthKey
        )
    }

    override suspend fun setSubTeamCaptain(
        subTeamId: String,
        memberId: String?,
        monthKey: String
    ): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val group = observeActiveGroup().first()
        if (memberId != null) {
            val target = group.members.firstOrNull { it.id == memberId }
                ?: return Result.failure(IllegalArgumentException("সদস্য পাওয়া যায়নি"))
            if (target.status != MemberStatus.ACTIVE) {
                return Result.failure(IllegalStateException("শুধুমাত্র সক্রিয় সদস্যকে ক্যাপ্টেন করা যাবে"))
            }
            if (target.role == MemberRole.MANAGER) {
                return Result.failure(IllegalStateException("ম্যানেজারের আগে থেকেই পূর্ণ ক্ষমতা আছে — সাধারণ সদস্য নির্বাচন করুন"))
            }
        }

        // Update local DataStore + Room roles immediately (100% offline-first!)
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.captainIdKey(subTeamId)] = memberId.orEmpty()
            prefs[Keys.captainMonthKey(subTeamId)] = monthKey
        }
        database.withTransaction {
            val existing = dao.observeVisibleGroupMembers().first()
            existing.filter { it.subTeamId == subTeamId && it.role != MemberRole.MANAGER.name }.forEach { m ->
                val desiredRole = if (m.id == memberId) MemberRole.CAPTAIN.name else MemberRole.MEMBER.name
                if (m.role != desiredRole) {
                    dao.upsertMember(m.copy(role = desiredRole))
                }
            }
        }

        syncEngine.queueOutboxAndTriggerSync(
            entityType = "SET_CAPTAIN",
            entityId = subTeamId,
            operation = "UPSERT",
            payloadJson = memberId.orEmpty()
        )
        return Result.success(Unit)
    }

    override suspend fun toggleGroupFeature(
        feature: UnlockableFeature,
        enabled: Boolean
    ): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val group = observeActiveGroup().first()
        var updatedSet = emptySet<String>()
        context.accountabilityDataStore.edit { prefs ->
            val current = prefs[Keys.GROUP_ENABLED_FEATURES]
                ?: UnlockableFeature.entries.filter { it.defaultEnabled }.map { it.name }.toSet()
            updatedSet = if (enabled) current + feature.name else current - feature.name
            prefs[Keys.GROUP_ENABLED_FEATURES] = updatedSet
        }
        if (!group.isSoloMode) {
            syncEngine.queueOutboxAndTriggerSync(
                entityType = "UPDATE_GROUP_FEATURES",
                entityId = group.id,
                operation = "UPSERT",
                payloadJson = updatedSet.sorted().joinToString(",")
            )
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
        val unlockedToken = when (unlocked) {
            true -> "true"
            false -> "false"
            null -> "null"
        }
        syncEngine.queueOutboxAndTriggerSync(
            entityType = "SET_MEMBER_OVERRIDE",
            entityId = "$memberId|${feature.name}",
            operation = "UPSERT",
            payloadJson = "${feature.name}|$unlockedToken"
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
        val myMemberId = group.members.firstOrNull { it.userId == user.id }?.id ?: SeedIds.MEMBER_TARIQ
        val liveSummary = computeLiveGoalFlowSummary()
        val pct = kotlin.math.round(liveSummary.overallPercent).toInt().coerceIn(0, 100)

        val existingEntries = dao.observeFundEntries().first().map { it.toDomain() }
        val existingForMonth = existingEntries.firstOrNull { it.monthKey == monthKey && !it.isDefaultSeed }
        val nextCycleNum = existingForMonth?.monthNumberInCycle
            ?: ((existingEntries.filter { !it.isDefaultSeed }.maxOfOrNull { it.monthNumberInCycle } ?: 0) + 1)
                .coerceIn(1, 6)

        val fundEntryId = existingForMonth?.id
            ?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }
            ?: CloudSnapshotHydrator.deterministicFundEntryId(myMemberId, monthKey)

        val rawEntry = fundSettlementUseCase.calculateMonthlyEntry(
            groupId = group.id,
            memberId = myMemberId,
            monthKey = monthKey,
            monthDisplayLabel = monthDisplayLabel,
            monthNumberInCycle = nextCycleNum,
            monthlyIncomeBdt = user.privateMonthlyIncomeBdt,
            completionPercentage = pct
        ).copy(
            id = fundEntryId,
            isCurrentActiveMonth = false,
            isDefaultSeed = false
        )

        var createdSadaqah: SadaqahDisbursement? = null
        database.withTransaction {
            if (existingForMonth != null && existingForMonth.id != fundEntryId) {
                dao.deleteFundEntryById(existingForMonth.id)
            }
            dao.upsertFundEntries(listOf(rawEntry.toEntity()))

            val monthSadaqahPool = dao.observeFundEntries().first()
                .map { it.toDomain() }
                .filter { !it.isDefaultSeed && it.monthKey == monthKey && it.destination == FundDestination.SADAQAH_FUND }
                .sumOf { it.amountBdt }

            // Only create a Sadaqah disbursement record if actual forfeited funds > 0 BDT
            if (monthSadaqahPool > 0L) {
                val achievers = fundSettlementUseCase.selectSadaqahCreditedAchievers(group.activeMembers)
                val sadaqahRecord = SadaqahDisbursement(
                    id = CloudSnapshotHydrator.deterministicSadaqahId(group.id, monthKey),
                    groupId = group.id,
                    monthDisplayLabel = monthDisplayLabel,
                    totalSadaqahBdt = monthSadaqahPool,
                    welfareProjectTitle = welfareProjectTitle.ifBlank {
                        "আস-সুন্নাহ ফাউন্ডেশন মসজিদ কমপ্লেক্স"
                    },
                    isReceiptVerified = true,
                    creditedAchieverNames = achievers.map { it.fullName.substringBefore("(").trim() },
                    isDefaultSeed = false,
                    monthKey = monthKey,
                    creditedAchieverMemberIds = achievers.map { it.id }
                )
                createdSadaqah = sadaqahRecord
                dao.upsertSadaqahDisbursements(listOf(sadaqahRecord.toEntity()))
            }
        }

        // Queue offline-first cloud sync for both monthly_fund_entries & sadaqah_disbursements
        if (!group.isSoloMode) {
            syncEngine.queueOutboxAndTriggerSync("FUND_ENTRY", rawEntry.id, "UPSERT")
            createdSadaqah?.let { disb ->
                syncEngine.queueOutboxAndTriggerSync("SADAQAH_DISBURSEMENT", disb.id, "UPSERT")
            }
        }
        return Result.success(Unit)
    }

    private suspend fun isCurrentUserManager(): Boolean {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        return group.isUserManager(user.id, user.isSuperAdmin)
    }

    private suspend fun isSelfEditDeleteUnlockedForCurrentUser(): Boolean {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        if (group.isSoloMode || user.isSuperAdmin) return true
        val meMember = group.members.firstOrNull { it.userId == user.id }
            ?: return UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS in group.enabledFeatures
        return com.accountabilityos.domain.usecase.EvaluateFeatureAccessUseCase().isFeatureUnlocked(
            feature = UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS,
            group = group,
            member = meMember
        )
    }

    // =========================================================================
    // Auth, Offline/Solo Entry, Cloud Sync, Group Join/Create & Super Admin
    // =========================================================================

    override suspend fun enterOfflineOrSoloMode(
        fullName: String,
        email: String,
        groupInviteCode: String,
        monthlyIncomeBdt: Long
    ): Result<Unit> {
        val cleanName = fullName.trim().ifBlank { "সদস্য" }
        val cleanEmail = email.trim().lowercase()
        val cleanCode = groupInviteCode.trim().uppercase()
        val cleanIncome = monthlyIncomeBdt.coerceAtLeast(1L)

        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.USER_NAME] = cleanName
            if (cleanEmail.isNotBlank()) prefs[Keys.USER_EMAIL] = cleanEmail
            prefs[Keys.MONTHLY_INCOME] = cleanIncome
            prefs[Keys.COVENANT_ACCEPTED] = true
            prefs[Keys.IS_SOLO_MODE] = cleanCode.isBlank()
            prefs[Keys.PENDING_GROUP_INVITE_CODE] = cleanCode
        }
        if (cleanCode.isNotBlank()) {
            syncEngine.queueOutboxAndTriggerSync(
                entityType = "JOIN_GROUP_CODE",
                entityId = "join_req",
                operation = "UPSERT",
                payloadJson = cleanCode
            )
        }
        return Result.success(Unit)
    }

    override suspend fun signUpWithEmailPassword(
        fullName: String,
        email: String,
        password: String,
        groupInviteCode: String
    ): Result<Boolean> {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanCode = groupInviteCode.trim().uppercase()

        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.USER_NAME] = cleanName
            prefs[Keys.USER_EMAIL] = cleanEmail
            prefs[Keys.PENDING_GROUP_INVITE_CODE] = cleanCode
            prefs[Keys.IS_SOLO_MODE] = cleanCode.isBlank()
        }

        val res = supabaseSync.signUpWithEmailPassword(
            fullName = cleanName,
            email = cleanEmail,
            password = password
        )
        if (res.isFailure) return res

        val autoSignedIn = res.getOrThrow()
        if (autoSignedIn) {
            val uid = supabaseSync.awaitAuthUserId()
            if (uid != null) {
                completeAuthFromDeepLink(userId = uid, email = cleanEmail, isRecovery = false)
            }
        }
        return Result.success(autoSignedIn)
    }

    override suspend fun resendSignUpVerificationEmail(email: String): Result<Unit> {
        _authDeepLinkError.value = null
        return supabaseSync.resendSignUpVerificationEmail(email)
    }

    override suspend fun completeAuthFromDeepLink(
        userId: String,
        email: String,
        isRecovery: Boolean
    ): Result<Unit> {
        _authDeepLinkError.value = null
        if (isRecovery) {
            _pendingPasswordRecovery.value = true
            return Result.success(Unit)
        }
        val prefsSnapshot = context.accountabilityDataStore.data.first()
        val savedName = prefsSnapshot[Keys.USER_NAME].orEmpty().ifBlank {
            email.substringBefore("@").ifBlank { "Member" }
        }
        val cleanCode = prefsSnapshot[Keys.PENDING_GROUP_INVITE_CODE].orEmpty().trim().uppercase()

        supabaseSync.upsertProfile(userId, savedName, email)

        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.AUTH_USER_ID] = userId
            prefs[Keys.USER_NAME] = savedName
            if (email.isNotBlank()) prefs[Keys.USER_EMAIL] = email.trim().lowercase()
            prefs[Keys.IS_CLOUD_AUTHENTICATED] = true
            prefs[Keys.COVENANT_ACCEPTED] = true
            prefs[Keys.IS_SOLO_MODE] = cleanCode.isBlank()
        }

        if (cleanCode.isNotBlank()) {
            val joinRes = supabaseSync.requestJoinGroupByCode(cleanCode)
            if (joinRes.isFailure) {
                syncEngine.queueOutboxAndTriggerSync("JOIN_GROUP_CODE", "join_req", "UPSERT", cleanCode)
            }
        }
        enqueueAllLocalUserItemsForInitialUpload(userId)
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun sendPasswordResetLink(email: String): Result<Unit> =
        supabaseSync.sendPasswordResetLink(email)

    override suspend fun updatePasswordAfterRecovery(newPassword: String): Result<Unit> {
        val uidRes = supabaseSync.updatePasswordForCurrentSession(newPassword)
        if (uidRes.isFailure) return uidRes.map { }
        val uid = uidRes.getOrThrow()
        _pendingPasswordRecovery.value = false
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.AUTH_USER_ID] = uid
            prefs[Keys.IS_CLOUD_AUTHENTICATED] = true
            prefs[Keys.COVENANT_ACCEPTED] = true
        }
        enqueueAllLocalUserItemsForInitialUpload(uid)
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun sendSignUpOtp(fullName: String, email: String): Result<Unit> =
        supabaseSync.sendSignUpOtp(fullName, email)

    override suspend fun verifySignUpOtpAndSetPassword(
        fullName: String,
        email: String,
        otpCode: String,
        newPassword: String,
        groupInviteCode: String
    ): Result<Unit> {
        val uidResult = supabaseSync.verifySignUpOtpAndSetPassword(
            fullName = fullName,
            email = email,
            otpCode = otpCode,
            newPassword = newPassword
        )
        if (uidResult.isFailure) return uidResult.map { }
        val uid = uidResult.getOrThrow()
        val cleanCode = groupInviteCode.trim().uppercase()

        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.AUTH_USER_ID] = uid
            prefs[Keys.USER_NAME] = fullName.trim()
            prefs[Keys.USER_EMAIL] = email.trim().lowercase()
            prefs[Keys.IS_CLOUD_AUTHENTICATED] = true
            prefs[Keys.COVENANT_ACCEPTED] = true
            prefs[Keys.IS_SOLO_MODE] = cleanCode.isBlank()
            prefs[Keys.PENDING_GROUP_INVITE_CODE] = cleanCode
        }

        if (cleanCode.isNotBlank()) {
            val joinRes = supabaseSync.requestJoinGroupByCode(cleanCode)
            if (joinRes.isFailure) {
                syncEngine.queueOutboxAndTriggerSync("JOIN_GROUP_CODE", "join_req", "UPSERT", cleanCode)
            }
        }
        enqueueAllLocalUserItemsForInitialUpload(uid)
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun signInWithEmailPassword(
        email: String,
        password: String,
        groupInviteCode: String
    ): Result<Unit> {
        val uidResult = supabaseSync.signInWithPassword(email, password)
        if (uidResult.isFailure) return uidResult.map { }
        val uid = uidResult.getOrThrow()
        val savedPendingCode = context.accountabilityDataStore.data.first()[Keys.PENDING_GROUP_INVITE_CODE].orEmpty()
        val cleanCode = groupInviteCode.trim().uppercase().ifBlank { savedPendingCode.trim().uppercase() }

        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.AUTH_USER_ID] = uid
            prefs[Keys.USER_EMAIL] = email.trim().lowercase()
            prefs[Keys.IS_CLOUD_AUTHENTICATED] = true
            prefs[Keys.COVENANT_ACCEPTED] = true
            if (cleanCode.isNotBlank()) {
                prefs[Keys.PENDING_GROUP_INVITE_CODE] = cleanCode
                prefs[Keys.IS_SOLO_MODE] = false
            }
        }

        if (cleanCode.isNotBlank()) {
            val joinRes = supabaseSync.requestJoinGroupByCode(cleanCode)
            if (joinRes.isFailure) {
                syncEngine.queueOutboxAndTriggerSync("JOIN_GROUP_CODE", "join_req", "UPSERT", cleanCode)
            }
        }
        enqueueAllLocalUserItemsForInitialUpload(uid)
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun sendPasswordResetOtp(email: String): Result<Unit> =
        supabaseSync.sendPasswordResetOtp(email)

    override suspend fun verifyPasswordResetOtpAndUpdatePassword(
        email: String,
        otpCode: String,
        newPassword: String
    ): Result<Unit> {
        val uidRes = supabaseSync.verifyPasswordResetOtpAndUpdatePassword(email, otpCode, newPassword)
        if (uidRes.isFailure) return uidRes.map { }
        val uid = uidRes.getOrThrow()
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.AUTH_USER_ID] = uid
            prefs[Keys.USER_EMAIL] = email.trim().lowercase()
            prefs[Keys.IS_CLOUD_AUTHENTICATED] = true
            prefs[Keys.COVENANT_ACCEPTED] = true
        }
        enqueueAllLocalUserItemsForInitialUpload(uid)
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun signOutAccount(): Result<Unit> {
        // Cancel background sync & daily reminder FIRST so nothing fires after sign-out.
        syncEngine.resetSnapshotCache()
        runCatching { com.accountabilityos.app.worker.CloudSyncWorker.cancel(context) }
        runCatching { com.accountabilityos.app.worker.DailyReminderWorker.cancel(context) }
        supabaseSync.signOut()
        val currentLang = context.accountabilityDataStore.data.first()[Keys.LANGUAGE] ?: "bn"
        database.withTransaction {
            database.clearAllTables()
        }
        InitialSeedData.populate(dao)
        context.accountabilityDataStore.edit { prefs ->
            prefs.clear()
            prefs[Keys.LANGUAGE] = currentLang
            prefs[Keys.INITIAL_SEED_COMPLETED] = true
            prefs[Keys.SCHEDULE_SEED_COMPLETED] = true
            prefs[Keys.COVENANT_ACCEPTED] = false
            prefs[Keys.IS_CLOUD_AUTHENTICATED] = false
        }
        return Result.success(Unit)
    }

    override suspend fun syncWithCloud(): Result<Int> {
        return syncEngine.executeFullSync(
            computeFreshProgressPercentages = { computeLiveMemberProgressMetrics() },
            onProfileSynced = { fullName, isSuperAdmin, remoteIncomeBdt, trialStartIso, trialEndIso, programStartIso, hasPendingScheduleUpdate ->
                context.accountabilityDataStore.edit { prefs ->
                    if (fullName.isNotBlank()) prefs[Keys.USER_NAME] = fullName
                    prefs[Keys.IS_SUPER_ADMIN] = isSuperAdmin
                    if (remoteIncomeBdt != null && remoteIncomeBdt > 0L) {
                        prefs[Keys.MONTHLY_INCOME] = remoteIncomeBdt
                    }
                    if (!hasPendingScheduleUpdate) {
                        if (!trialStartIso.isNullOrBlank()) prefs[Keys.TRIAL_START_DATE] = trialStartIso else prefs.remove(Keys.TRIAL_START_DATE)
                        if (!trialEndIso.isNullOrBlank()) prefs[Keys.TRIAL_END_DATE] = trialEndIso else prefs.remove(Keys.TRIAL_END_DATE)
                        if (!programStartIso.isNullOrBlank()) prefs[Keys.PROGRAM_START_DATE] = programStartIso else prefs.remove(Keys.PROGRAM_START_DATE)
                    }
                }
            },
            onGroupSynced = { groupId, groupName, inviteCode, managerUserId, enabledFeatures, hasPendingFeaturesUpdate ->
                context.accountabilityDataStore.edit { prefs ->
                    prefs[Keys.ACTIVE_GROUP_ID] = groupId
                    prefs[Keys.ACTIVE_GROUP_NAME] = groupName
                    prefs[Keys.ACTIVE_GROUP_CODE] = inviteCode
                    prefs[Keys.ACTIVE_GROUP_MANAGER_ID] = managerUserId
                    prefs[Keys.IS_SOLO_MODE] = false
                    prefs[Keys.PENDING_GROUP_INVITE_CODE] = ""
                    if (!hasPendingFeaturesUpdate) {
                        prefs[Keys.GROUP_ENABLED_FEATURES] = enabledFeatures
                    }
                }
            },
            onSubTeamsSynced = { remoteTeams, remoteMembers, hasPendingCaptainUpdate ->
                if (remoteTeams.isNotEmpty() && !hasPendingCaptainUpdate) {
                    context.accountabilityDataStore.edit { prefs ->
                        remoteTeams.forEach { team ->
                            val captainMemberId = team.currentCaptainUserId?.let { capUid ->
                                remoteMembers.firstOrNull {
                                    it.userId == capUid &&
                                        it.status == "ACTIVE" &&
                                        it.role != "MANAGER"
                                }?.id
                            } ?: remoteMembers.firstOrNull {
                                it.subTeamId == team.id &&
                                    it.role == "CAPTAIN" &&
                                    it.status == "ACTIVE"
                            }?.id
                            prefs[Keys.captainIdKey(team.id)] = captainMemberId.orEmpty()
                            if (team.captainMonthKey.isNotBlank()) {
                                prefs[Keys.captainMonthKey(team.id)] = team.captainMonthKey
                            }
                        }
                    }
                }
            },
            onNoActiveGroup = { hasPendingJoinMembership ->
                context.accountabilityDataStore.edit { prefs ->
                    prefs.remove(Keys.ACTIVE_GROUP_ID)
                    prefs.remove(Keys.ACTIVE_GROUP_NAME)
                    prefs.remove(Keys.ACTIVE_GROUP_CODE)
                    prefs.remove(Keys.ACTIVE_GROUP_MANAGER_ID)
                    prefs.remove(Keys.GROUP_ENABLED_FEATURES)
                    if (!hasPendingJoinMembership) {
                        prefs[Keys.IS_SOLO_MODE] = true
                        prefs[Keys.PENDING_GROUP_INVITE_CODE] = ""
                    } else {
                        prefs[Keys.IS_SOLO_MODE] = false
                        if (prefs[Keys.PENDING_GROUP_INVITE_CODE].isNullOrBlank()) {
                            prefs[Keys.PENDING_GROUP_INVITE_CODE] = "PENDING"
                        }
                    }
                }
            }
        )
    }

    override suspend fun createNewAccountabilityGroup(
        groupName: String,
        description: String
    ): Result<String> {
        val cleanName = groupName.trim()
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("গ্রুপের নাম কমপক্ষে ২ অক্ষরের হতে হবে"))
        }
        val user = observeCurrentUser().first()

        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            val rpcRes = supabaseSync.createAccountabilityGroup(cleanName, description)
            if (rpcRes.isSuccess) {
                val json = rpcRes.getOrThrow()
                val gId = json["group_id"]?.toString()?.trim('"') ?: UUID.randomUUID().toString()
                val code = json["invite_code"]?.toString()?.trim('"') ?: generateLocalInviteCode()
                val teamId = json["sub_team_id"]?.toString()?.trim('"') ?: UUID.randomUUID().toString()
                val memberId = json["member_id"]?.toString()?.trim('"') ?: UUID.randomUUID().toString()
                persistCreatedGroupLocally(gId, cleanName, code, user, teamId, memberId)
                syncWithCloud()
                return Result.success(code)
            }
        }

        // Offline fallback: create locally right away and queue sync for when internet returns!
        val localGroupId = UUID.randomUUID().toString()
        val localCode = generateLocalInviteCode()
        val localTeamId = UUID.randomUUID().toString()
        val localMemberId = UUID.randomUUID().toString()
        persistCreatedGroupLocally(localGroupId, cleanName, localCode, user, localTeamId, localMemberId)
        syncEngine.queueOutboxAndTriggerSync("CREATE_GROUP", localGroupId, "UPSERT", cleanName)
        return Result.success(localCode)
    }

    private suspend fun persistCreatedGroupLocally(
        groupId: String,
        groupName: String,
        inviteCode: String,
        user: UserProfile,
        teamId: String,
        memberId: String
    ) {
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_GROUP_ID] = groupId
            prefs[Keys.ACTIVE_GROUP_NAME] = groupName
            prefs[Keys.ACTIVE_GROUP_CODE] = inviteCode
            prefs[Keys.ACTIVE_GROUP_MANAGER_ID] = user.id
            prefs[Keys.IS_SOLO_MODE] = false
            prefs[Keys.PENDING_GROUP_INVITE_CODE] = ""
        }
        val founderMember = GroupMember(
            id = memberId,
            groupId = groupId,
            subTeamId = teamId,
            userId = user.id,
            fullName = user.fullName,
            avatarInitials = user.avatarInitials,
            role = MemberRole.MANAGER,
            status = MemberStatus.ACTIVE
        )
        database.withTransaction {
            dao.deleteAllMembers()
            dao.upsertMember(founderMember.toEntity())
        }
        refreshCurrentUserTaskProgress()
    }

    override suspend fun requestJoinGroupByCode(inviteCode: String): Result<String> {
        val cleanCode = inviteCode.trim().uppercase()
        if (cleanCode.length < 4) {
            return Result.failure(IllegalArgumentException("সঠিক গ্রুপ ইনভাইট কোড লিখুন"))
        }
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            val res = supabaseSync.requestJoinGroupByCode(cleanCode)
            if (res.isSuccess) {
                val json = res.getOrThrow()
                val status = json["status"]?.toString()?.trim('"') ?: "PENDING_APPROVAL"
                context.accountabilityDataStore.edit { prefs ->
                    prefs[Keys.IS_SOLO_MODE] = false
                    prefs[Keys.PENDING_GROUP_INVITE_CODE] = if (status == "ACTIVE") "" else cleanCode
                }
                syncWithCloud()
                return Result.success(status)
            } else {
                val msg = res.exceptionOrNull()?.message.orEmpty()
                if (msg.contains("Invalid", ignoreCase = true)) {
                    return Result.failure(IllegalArgumentException("এই কোডের কোনো গ্রুপ পাওয়া যায়নি"))
                }
            }
        }

        // Offline queue: store pending code & auto-send when connected!
        context.accountabilityDataStore.edit { prefs ->
            prefs[Keys.PENDING_GROUP_INVITE_CODE] = cleanCode
        }
        syncEngine.queueOutboxAndTriggerSync("JOIN_GROUP_CODE", "join_req", "UPSERT", cleanCode)
        return Result.success("QUEUED_OFFLINE")
    }

    override suspend fun resolveGroupJoinRequest(memberId: String, approve: Boolean): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            val rpcRes = supabaseSync.resolveGroupJoinRequest(memberId, approve)
            if (rpcRes.isFailure) return rpcRes
        }
        dao.getMemberById(memberId)?.let { existing ->
            val nextStatus = if (approve) MemberStatus.ACTIVE else MemberStatus.REJECTED
            dao.upsertMember(existing.copy(status = nextStatus.name))
        }
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun setMemberManagerRole(memberId: String, makeManager: Boolean): Result<Unit> {
        if (!isCurrentUserManager()) {
            return Result.failure(IllegalStateException("Manager authorization required"))
        }
        val existing = dao.getMemberById(memberId)
        val user = observeCurrentUser().first()
        if (!makeManager && existing?.role == MemberRole.MANAGER.name && !user.isSuperAdmin) {
            val activeManagers = dao.observeVisibleGroupMembers().first()
                .count { it.role == MemberRole.MANAGER.name && it.status == MemberStatus.ACTIVE.name }
            if (activeManagers <= 1) {
                return Result.failure(
                    IllegalStateException("গ্রুপে অন্তত ১ জন সক্রিয় ম্যানেজার থাকতে হবে")
                )
            }
        }
        if (supabaseSync.isConfigured && supabaseSync.awaitAuthUserId() != null) {
            val rpcRes = supabaseSync.setMemberManagerRole(memberId, makeManager)
            if (rpcRes.isFailure) return rpcRes
        }
        if (existing != null) {
            val nextRole = if (makeManager) MemberRole.MANAGER else MemberRole.MEMBER
            dao.upsertMember(existing.copy(role = nextRole.name))
        }
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun fetchMemberGoalsAndHabitsForManager(
        member: GroupMember
    ): Result<MemberInspectionSnapshot> {
        val user = observeCurrentUser().first()
        val group = observeActiveGroup().first()
        val isOwnProfile = member.userId == user.id
        val viewerMember = group.members.firstOrNull { it.userId == user.id && it.status == MemberStatus.ACTIVE }
        val accessUseCase = com.accountabilityos.domain.usecase.EvaluateFeatureAccessUseCase()
        // Strict symmetric visibility (approved Options 1ক & 2ক):
        // When PEER_PROGRESS_VISIBILITY is OFF, NOBODY (incl. Manager & Super Admin) can inspect others!
        val isVisibilityUnlocked = !group.isSoloMode && viewerMember != null &&
            accessUseCase.isFeatureUnlocked(
                feature = UnlockableFeature.PEER_PROGRESS_VISIBILITY,
                group = group,
                member = viewerMember
            )
        val isTargetActiveInGroup = group.members.any {
            it.userId == member.userId && it.status == MemberStatus.ACTIVE
        }
        if (!isOwnProfile && !(isVisibilityUnlocked && isTargetActiveInGroup)) {
            return Result.failure(
                IllegalStateException("সদস্যদের গোল ও অভ্যাস দেখা বর্তমানে বন্ধ (OFF) আছে। ম্যানেজার চালু করলে সবাই দেখতে পারবেন।")
            )
        }
        val canViewHistory = isOwnProfile || (isVisibilityUnlocked && viewerMember?.role == MemberRole.MANAGER && isTargetActiveInGroup)
        val canRequestUndo = !isOwnProfile && canViewHistory
        val isReadOnlyView = !(isVisibilityUnlocked && viewerMember?.role == MemberRole.MANAGER)
        val isIncomeUnlocked = !group.isSoloMode && viewerMember != null &&
            accessUseCase.isFeatureUnlocked(
                feature = UnlockableFeature.INCOME_VISIBILITY,
                group = group,
                member = viewerMember
            )
        val pendingRestoreGoalIds = dao.observeSentGoalRestoreRequests().first()
            .filter { it.targetUserId == member.userId }
            .map { it.goalId }
            .toSet()

        val authUid = if (supabaseSync.isConfigured) supabaseSync.awaitAuthUserId() else null
        // Local fast path if inspecting own profile or offline local records
        if (isOwnProfile || !supabaseSync.isConfigured || authUid == null) {
            val allLocalGoals = dao.getAllGoalsRaw().map { it.toDomain() }
                .filter { it.userId == member.userId && !it.isDefaultSeed }
            val localLogs = observeDailyProgressLogs().first()
                .filter { it.userId == member.userId && !it.isDefaultSeed }
            val rolledAll = rollupUseCase.computeRolledUpGoals(allLocalGoals, localLogs)
            val activeGoals = rolledAll.filter { !it.isArchived }
            val archivedGoals = if (canViewHistory) {
                rolledAll.filter { it.isArchived }.sortedByDescending { it.deletedAtIso.orEmpty() }
            } else emptyList()
            val localHabits = observeHabits().first()
                .filter { it.userId == member.userId && !it.isDefaultSeed }
            val income = when {
                isOwnProfile -> user.privateMonthlyIncomeBdt
                isIncomeUnlocked -> member.visibleMonthlyIncomeBdt
                else -> null
            }
            val today = LocalDate.now()
            val memberStart = member.programStartDateIso?.takeIf { it.isNotBlank() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?.takeIf { !it.isAfter(today) && java.time.YearMonth.from(it) == java.time.YearMonth.from(today) }
            val liveMonthly = com.accountabilityos.domain.usecase.EvaluateMonthlyMemberReportUseCase()
                .evaluate(
                    allGoals = activeGoals,
                    progressLogs = localLogs,
                    habits = localHabits,
                    today = today,
                    effectiveStartDate = memberStart
                )
            val refreshedMember = if (activeGoals.isNotEmpty() || localHabits.isNotEmpty()) {
                member.copy(
                    currentMonthCompletionPercent = kotlin.math.round(liveMonthly.overallPercent).toInt().coerceIn(0, 100),
                    goalCompletionPercent = kotlin.math.round(liveMonthly.goalScore.weightedPercent).toInt().coerceIn(0, 100),
                    habitCompletionPercent = kotlin.math.round(liveMonthly.habitScore.weightedPercent).toInt().coerceIn(0, 100)
                )
            } else member
            return Result.success(
                MemberInspectionSnapshot(
                    member = refreshedMember,
                    goals = activeGoals,
                    habits = localHabits,
                    isReadOnly = isReadOnlyView,
                    progressLogs = localLogs,
                    archivedGoals = archivedGoals,
                    canViewHistory = canViewHistory,
                    canRequestUndo = canRequestUndo,
                    pendingRestoreGoalIds = pendingRestoreGoalIds,
                    visibleMonthlyIncomeBdt = income
                )
            )
        }

        val remoteIncome = if (isIncomeUnlocked) {
            supabaseSync.fetchMemberIncomeIfAllowed(member.userId) ?: member.visibleMonthlyIncomeBdt
        } else null

        return supabaseSync.fetchMemberGoalsAndHabitsForManager(member.userId).map { (rGoals, rHabits, rLogs) ->
            val domainGoals = CloudSnapshotHydrator.hydrateGoals(
                remoteGoals = rGoals,
                existingLocalGoalsById = emptyMap()
            )
            val goalsById = domainGoals.associateBy { it.id }
            val domainLogs = rLogs.map { rl ->
                CloudSnapshotHydrator.hydrateProgressLog(
                    remote = rl,
                    goalsById = goalsById,
                    slotsById = emptyMap(),
                    existingLocalLog = null
                )
            }
            val rolledAll = rollupUseCase.computeRolledUpGoals(
                goals = domainGoals,
                progressLogs = domainLogs
            )
            val activeGoals = rolledAll.filter { !it.isArchived }
            val archivedGoals = if (canViewHistory) {
                rolledAll.filter { it.isArchived }.sortedByDescending { it.deletedAtIso.orEmpty() }
            } else emptyList()
            val domainHabits = rHabits.map { it.toDomainHabit() }
            val today = LocalDate.now()
            val memberStart = member.programStartDateIso?.takeIf { it.isNotBlank() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?.takeIf { !it.isAfter(today) && java.time.YearMonth.from(it) == java.time.YearMonth.from(today) }
            val liveMonthly = com.accountabilityos.domain.usecase.EvaluateMonthlyMemberReportUseCase()
                .evaluate(
                    allGoals = activeGoals,
                    progressLogs = domainLogs,
                    habits = domainHabits,
                    today = today,
                    effectiveStartDate = memberStart
                )
            val refreshedMember = if (activeGoals.isNotEmpty() || domainHabits.isNotEmpty()) {
                member.copy(
                    currentMonthCompletionPercent = kotlin.math.round(liveMonthly.overallPercent).toInt().coerceIn(0, 100),
                    goalCompletionPercent = kotlin.math.round(liveMonthly.goalScore.weightedPercent).toInt().coerceIn(0, 100),
                    habitCompletionPercent = kotlin.math.round(liveMonthly.habitScore.weightedPercent).toInt().coerceIn(0, 100)
                )
            } else member
            MemberInspectionSnapshot(
                member = refreshedMember,
                goals = activeGoals,
                habits = domainHabits,
                isReadOnly = isReadOnlyView,
                progressLogs = domainLogs,
                archivedGoals = archivedGoals,
                canViewHistory = canViewHistory,
                canRequestUndo = canRequestUndo,
                pendingRestoreGoalIds = pendingRestoreGoalIds,
                visibleMonthlyIncomeBdt = remoteIncome
            )
        }
    }

    override suspend fun requestGoalRestore(
        goalId: String,
        targetUserId: String,
        reason: String
    ): Result<Unit> {
        val group = observeActiveGroup().first()
        if (group.isSoloMode) {
            return Result.failure(IllegalStateException("সলো মোডে Undo অনুরোধ পাঠানো যায় না"))
        }
        if (!supabaseSync.isConfigured || supabaseSync.awaitAuthUserId() == null) {
            return Result.failure(IllegalStateException("ইন্টারনেট সংযোগ প্রয়োজন"))
        }
        val res = supabaseSync.requestGoalRestore(group.id, goalId, reason)
        if (res.isFailure) return Result.failure(res.exceptionOrNull()!!)
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun respondToGoalRestoreRequest(
        requestId: String,
        accept: Boolean
    ): Result<Unit> {
        if (!supabaseSync.isConfigured || supabaseSync.awaitAuthUserId() == null) {
            return Result.failure(IllegalStateException("ইন্টারনেট সংযোগ প্রয়োজন"))
        }
        val pendingReq = dao.observeIncomingGoalRestoreRequests().first().firstOrNull { it.id == requestId }
        val res = supabaseSync.respondToGoalRestoreRequest(requestId, accept)
        if (res.isFailure) return Result.failure(res.exceptionOrNull()!!)
        if (accept && pendingReq != null) {
            restoreGoalTreeLocally(pendingReq.goalId)
        }
        dao.deleteGoalRestoreRequestById(requestId)
        syncWithCloud()
        refreshCurrentUserTaskProgress()
        return Result.success(Unit)
    }

    override suspend fun cancelGoalRestoreRequest(requestId: String): Result<Unit> {
        if (!supabaseSync.isConfigured || supabaseSync.awaitAuthUserId() == null) {
            return Result.failure(IllegalStateException("ইন্টারনেট সংযোগ প্রয়োজন"))
        }
        val res = supabaseSync.cancelGoalRestoreRequest(requestId)
        if (res.isFailure) return res
        dao.deleteGoalRestoreRequestById(requestId)
        syncWithCloud()
        return Result.success(Unit)
    }

    override suspend fun fetchAllGroupsForSuperAdmin(): Result<List<AccountabilityGroup>> {
        val user = observeCurrentUser().first()
        if (!user.isSuperAdmin) {
            return Result.failure(IllegalStateException("Super Admin authorization required"))
        }
        if (!supabaseSync.isConfigured || supabaseSync.awaitAuthUserId() == null) {
            return Result.success(listOf(observeActiveGroup().first()))
        }
        return supabaseSync.fetchAllGroupsForSuperAdmin().map { pairs ->
            pairs.map { (g, mList) ->
                AccountabilityGroup(
                    id = g.id,
                    name = g.name,
                    description = g.description,
                    inviteCode = g.inviteCode,
                    managerUserId = g.managerId,
                    members = mList.map { rm ->
                        GroupMember(
                            id = rm.id,
                            groupId = rm.groupId,
                            subTeamId = rm.subTeamId,
                            userId = rm.userId,
                            fullName = rm.fullName,
                            avatarInitials = rm.avatarInitials,
                            role = runCatching { MemberRole.valueOf(rm.role) }.getOrDefault(MemberRole.MEMBER),
                            status = runCatching { MemberStatus.valueOf(rm.status) }.getOrDefault(MemberStatus.ACTIVE),
                            currentMonthCompletionPercent = rm.monthlyCompletionPercent,
                            weeklyCompletionPercent = rm.weeklyCompletionPercent,
                            goalCompletionPercent = rm.goalCompletionPercent,
                            habitCompletionPercent = rm.habitCompletionPercent
                        )
                    }
                )
            }
        }
    }

    private suspend fun enqueueAllLocalUserItemsForInitialUpload(newUserId: String) {
        val eligibleOwners = setOf(SeedIds.USER_TARIQ, newUserId)
        val localGoals = dao.observeGoals().first()
            .filter { !it.isDefaultSeed && it.userId in eligibleOwners }
            .sortedBy { runCatching { GoalHorizon.valueOf(it.horizon).orderIndex }.getOrDefault(99) }
        val localSlots = dao.observeScheduleSlots().first()
            .filter { !it.isDefaultSeed && it.userId in eligibleOwners }
        val localLogs = dao.observeDailyProgressLogs().first()
            .filter { !it.isDefaultSeed && it.userId in eligibleOwners }
        val localHabits = dao.observeHabits().first()
            .filter { !it.isDefaultSeed && it.userId in eligibleOwners }
        val localTasks = dao.observeDailyTasks().first()
            .filter { !it.isDefaultSeed && it.userId in eligibleOwners }
        val localTimeLogs = dao.observeTimeLogs().first()
            .filter { !it.isDefaultSeed }
        val localIncome = context.accountabilityDataStore.data.first()[Keys.MONTHLY_INCOME]

        database.withTransaction {
            if (localGoals.isNotEmpty()) {
                dao.upsertGoals(localGoals.map { it.copy(userId = newUserId) })
            }
            if (localSlots.isNotEmpty()) {
                dao.upsertScheduleSlots(localSlots.map { it.copy(userId = newUserId) })
            }
            if (localLogs.isNotEmpty()) {
                dao.upsertProgressLogs(localLogs.map { it.copy(userId = newUserId) })
            }
            if (localHabits.isNotEmpty()) {
                dao.upsertHabits(localHabits.map { it.copy(userId = newUserId) })
            }
            if (localTasks.isNotEmpty()) {
                dao.upsertDailyTasks(localTasks.map { it.copy(userId = newUserId) })
            }
        }
        localGoals.forEach { syncEngine.queueOutboxAndTriggerSync("GOAL", it.id, "UPSERT") }
        localSlots.forEach { syncEngine.queueOutboxAndTriggerSync("SCHEDULE_SLOT", it.id, "UPSERT") }
        localLogs.forEach { syncEngine.queueOutboxAndTriggerSync("PROGRESS_LOG", it.id, "UPSERT") }
        localHabits.forEach { syncEngine.queueOutboxAndTriggerSync("HABIT", it.id, "UPSERT") }
        localTasks.forEach { syncEngine.queueOutboxAndTriggerSync("DAILY_TASK", it.id, "UPSERT") }
        localTimeLogs.forEach { syncEngine.queueOutboxAndTriggerSync("TIME_LOG", it.dateIso, "UPSERT") }
        if (localIncome != null && localIncome > 0L) {
            syncEngine.queueOutboxAndTriggerSync("PRIVATE_INCOME", "income", "UPSERT", localIncome.toString())
        }
    }

    override suspend fun fetchLatestAppRelease(): Result<AppReleaseInfo?> {
        if (!supabaseSync.isConfigured) return Result.success(null)
        return supabaseSync.fetchLatestActiveAppRelease().map { dto ->
            dto?.let {
                AppReleaseInfo(
                    id = it.id,
                    versionCode = it.versionCode,
                    versionName = it.versionName,
                    changelogBn = it.changelogBn,
                    changelogEn = it.changelogEn,
                    downloadUrl = it.downloadUrl,
                    fileSizeMb = it.fileSizeMb,
                    sha256Checksum = it.sha256Checksum,
                    isMandatory = it.isMandatory,
                    minSupportedVersionCode = it.minSupportedVersionCode,
                    publishedAtIso = it.createdAt
                )
            }
        }
    }

    override suspend fun publishAppRelease(release: AppReleaseInfo): Result<Unit> {
        if (!supabaseSync.isConfigured) {
            return Result.failure(IllegalStateException("Supabase সংযুক্ত নেই"))
        }
        val me = observeCurrentUser().first()
        if (!me.isSuperAdmin) {
            return Result.failure(IllegalStateException("শুধুমাত্র সুপার অ্যাডমিন নতুন ভার্সন পাবলিশ করতে পারবেন"))
        }
        return supabaseSync.publishAppRelease(release)
    }

    private fun generateLocalInviteCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = (1..8).map { chars.random() }.joinToString("")
        return "AOS-$suffix"
    }
}
