package com.accountabilityos.app.feature.goals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.usecase.DecimalInputHelper
import com.accountabilityos.domain.usecase.EvaluateGoalFlowProgressUseCase
import com.accountabilityos.domain.usecase.GoalTimelineCalculator
import com.accountabilityos.domain.usecase.NextWeekGoalPrompt
import com.accountabilityos.domain.usecase.WeekDaySlot
import java.time.LocalDate

@Composable
fun GoalsScreen(
    state: AccountabilityUiState,
    onAddScopedGoal: (
        title: String,
        unit: String,
        creationScope: GoalCreationScope,
        sixMonthTarget: Double?,
        quarterTarget: Double?,
        monthlyTarget: Double?,
        weeklyTarget: Double?,
        lifePriority: LifePriority,
        rank: GoalPriorityRank,
        startDateIso: String
    ) -> Unit,
    onAddNextWeekGoal: (
        prompt: NextWeekGoalPrompt,
        customTitle: String,
        weeklyTarget: Double
    ) -> Unit = { _, _, _ -> },
    onUpdateWeeklyDayProgress: (
        weeklyGoal: SmartGoal,
        dateIso: String,
        newTotalUnitsForDay: Double,
        note: String
    ) -> Unit,
    onDeleteDefaultGoal: (String) -> Unit,
    onRequestGoalDeletion: (goalId: String, reason: String) -> Unit = { _, _ -> },
    onEditGoal: (goalId: String, title: String, targetValue: Double, unit: String, rank: GoalPriorityRank) -> Unit = { _, _, _, _, _ -> },
    onSelfDeleteGoal: (goalId: String) -> Unit = {},
    onUpdateProgramSchedule: (trialStartIso: String?, trialEndIso: String?, programStartIso: String?) -> Unit = { _, _, _ -> },
    onDeleteDefaultLog: (String) -> Unit,
    onClearAllDefaults: () -> Unit,
    onRespondToGoalRestoreRequest: (requestId: String, accept: Boolean) -> Unit = { _, _ -> }
) {
    val strings = LocalAppStrings.current
    val horizons = remember {
        listOf(
            GoalHorizon.SIX_MONTH,
            GoalHorizon.QUARTERLY,
            GoalHorizon.MONTHLY,
            GoalHorizon.WEEKLY
        )
    }
    var selectedHorizonIndex by remember { mutableIntStateOf(3) }
    var selectedPriorityFilter by remember { mutableStateOf<LifePriority?>(null) }
    var showSmartWizard by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showClearDefaultsConfirm by remember { mutableStateOf(false) }
    var activeDaySelection by remember { mutableStateOf<SelectedDayForGoal?>(null) }
    var activeNextWeekPrompt by remember { mutableStateOf<NextWeekGoalPrompt?>(null) }
    var historyGoal by remember { mutableStateOf<SmartGoal?>(null) }
    var deleteOptionGoal by remember { mutableStateOf<SmartGoal?>(null) }
    var editTargetGoal by remember { mutableStateOf<SmartGoal?>(null) }
    var managerApprovalNotice by remember { mutableStateOf<String?>(null) }

    val goalCascadeRootMap = remember(state.goals) {
        val byId = state.goals.associateBy { it.id }
        state.goals.associate { g ->
            var cur = g.id
            val visited = HashSet<String>()
            while (visited.add(cur)) {
                val p = byId[cur]?.parentGoalId
                if (p.isNullOrBlank() || p !in byId) break
                cur = p
            }
            g.id to cur
        }
    }

    val activeHorizon = horizons[selectedHorizonIndex]
    val advancedHierarchyUnlocked =
        UnlockableFeature.ADVANCED_6M_HIERARCHY in state.unlockedFeatures
    val weeklyResolution = state.weeklyPlanResolution

    val filteredNextWeekPrompts = remember(weeklyResolution, activeHorizon, selectedPriorityFilter) {
        if (activeHorizon != GoalHorizon.WEEKLY) emptyList()
        else weeklyResolution.pendingNextWeekPrompts.filter { prompt ->
            selectedPriorityFilter == null || prompt.monthlyGoal.lifePriority == selectedPriorityFilter
        }
    }
    val filteredBufferItems = remember(weeklyResolution, activeHorizon, selectedPriorityFilter) {
        if (activeHorizon != GoalHorizon.WEEKLY) emptyList()
        else weeklyResolution.activeBufferItems.filter { item ->
            selectedPriorityFilter == null || item.monthlyGoal.lifePriority == selectedPriorityFilter
        }
    }
    val filteredGoals = remember(state.goals, weeklyResolution, activeHorizon, selectedPriorityFilter) {
        val baseList = if (activeHorizon == GoalHorizon.WEEKLY) {
            weeklyResolution.activeWeeklyGoals
        } else {
            state.goals.filter { it.horizon == activeHorizon }
        }
        baseList.filter { goal ->
            selectedPriorityFilter == null || goal.lifePriority == selectedPriorityFilter
        }
    }
    val filteredUpcomingWeeklyGoals = remember(weeklyResolution, activeHorizon, selectedPriorityFilter) {
        if (activeHorizon != GoalHorizon.WEEKLY) emptyList()
        else weeklyResolution.upcomingWeeklyGoals.filter { goal ->
            selectedPriorityFilter == null || goal.lifePriority == selectedPriorityFilter
        }
    }

    val activeHorizonGoalsAll = remember(state.goals, weeklyResolution, activeHorizon, state.todayIso) {
        val calc = GoalTimelineCalculator()
        if (activeHorizon == GoalHorizon.WEEKLY) {
            if (weeklyResolution.isBufferPeriod) {
                weeklyResolution.activeBufferItems.map { it.monthlyGoal } + weeklyResolution.activeWeeklyGoals
            } else {
                weeklyResolution.activeWeeklyGoals
            }
        } else {
            state.goals.filter {
                it.horizon == activeHorizon &&
                    (it.isDefaultSeed || !calc.isFutureGoal(it.startDateIso, state.todayIso))
            }
        }
    }
    val horizonScore = remember(activeHorizonGoalsAll) {
        EvaluateGoalFlowProgressUseCase().evaluateGoalScore(activeHorizonGoalsAll)
    }
    val quotaStatus = state.goalQuotaStatus
    val userPrimaryCount = quotaStatus.primaryCascadeCount
    val userSecondaryCount = quotaStatus.secondaryCascadeCount
    val parentIdsWithChildren = remember(state.goals) {
        state.goals.mapNotNull { it.parentGoalId }.toSet()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header + Solid New Goal Button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.goalHierarchyTitle,
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "সাপ্তাহিক বারে ডেইলি ইনপুট • কার্ডে ট্যাপ করলে হিস্ট্রি"
                            } else {
                                "Tap weekday to log • Card for history"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = WarmSlate
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { showSmartWizard = true },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestEmerald,
                            contentColor = PureCardWhite
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (strings.isBangla) "+ নতুন গোল" else "+ New Goal",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // 1.5 Trial Period Card
            item {
                ProgramScheduleCard(
                    user = state.user,
                    today = state.todayDate,
                    onEditClick = { showScheduleDialog = true }
                )
            }

            if (state.incomingGoalRestoreRequests.isNotEmpty()) {
                items(state.incomingGoalRestoreRequests, key = { "goal_restore_${it.id}" }) { req ->
                    com.accountabilityos.app.feature.group.IncomingGoalRestoreCard(
                        request = req,
                        isBusy = state.isGroupActionInProgress,
                        onAccept = { onRespondToGoalRestoreRequest(req.id, true) },
                        onDecline = { onRespondToGoalRestoreRequest(req.id, false) }
                    )
                }
            }

            // 2. Cascade Tabs (6-Month | Quarter | Month | Week)
            item {
                SegmentedTabRow(
                    options = horizons.map { h ->
                        if (strings.isBangla) h.titleBn else h.titleEn
                    },
                    selectedIndex = selectedHorizonIndex,
                    onSelect = { selectedHorizonIndex = it }
                )
            }

            // 2.5 Weighted Goal Score Summary (70% P1 + 30% P2, clean stripe-free white card)
            item {
                AccountabilityCard(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = if (strings.isBangla) {
                                    "Goal Score (${activeHorizon.titleBn})"
                                } else {
                                    "Goal Score (${activeHorizon.titleEn})"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (strings.isBangla) {
                                    "১ম (৭০%): ${DecimalInputHelper.formatPercentOneDecimal(horizonScore.primaryPercent)} ($userPrimaryCount/৩) • ২য় (৩০%): ${DecimalInputHelper.formatPercentOneDecimal(horizonScore.secondaryPercent)} ($userSecondaryCount/৩)"
                                } else {
                                    "P1 (70%): ${DecimalInputHelper.formatPercentOneDecimal(horizonScore.primaryPercent)} ($userPrimaryCount/3) • P2 (30%): ${DecimalInputHelper.formatPercentOneDecimal(horizonScore.secondaryPercent)} ($userSecondaryCount/3)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSlate
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPillBadge(
                            text = "${DecimalInputHelper.formatPercentOneDecimal(horizonScore.weightedPercent)} • ${
                                if (horizonScore.isOnTarget) "On Target" else "Below Target"
                            }",
                            tone = if (horizonScore.isOnTarget) PillTone.EMERALD else PillTone.CRIMSON
                        )
                    }
                }
            }

            // 3. Scrollable 7 Goal Sector Vector-Icon Pills
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SectorPillChip(
                            label = if (strings.isBangla) "সব সেক্টর" else "All Sectors",
                            icon = Icons.Outlined.GridView,
                            selected = selectedPriorityFilter == null,
                            onClick = { selectedPriorityFilter = null }
                        )
                        LifePriority.entries.forEach { lp ->
                            SectorPillChip(
                                label = if (strings.isBangla) lp.titleBn else lp.titleEn,
                                icon = lifePriorityIcon(lp),
                                selected = selectedPriorityFilter == lp,
                                onClick = {
                                    selectedPriorityFilter =
                                        if (selectedPriorityFilter == lp) null else lp
                                }
                            )
                        }
                    }

                    val activeSubFocus = selectedPriorityFilter?.subFocus.orEmpty()
                    if (activeSubFocus.isNotBlank()) {
                        Surface(
                            color = ForestEmeraldSoft.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${
                                    if (strings.isBangla) selectedPriorityFilter?.titleBn else selectedPriorityFilter?.titleEn
                                }: $activeSubFocus",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = ForestEmeraldDark,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (!advancedHierarchyUnlocked &&
                (activeHorizon == GoalHorizon.SIX_MONTH || activeHorizon == GoalHorizon.QUARTERLY)
            ) {
                item {
                    AccountabilityCard(
                        containerColor = AntiqueGoldSoft,
                        borderColor = AntiqueGold
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = AntiqueGoldDark
                            )
                            Text(
                                text = if (strings.isBangla) {
                                    "৬-মাস ও কোয়ার্টার ভিউ বর্তমানে ম্যানেজার কর্তৃক লক করা আছে।"
                                } else {
                                    "6-Month & Quarterly view is locked by the Group Manager."
                                },
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            } else {
                if (state.hasDefaultGoals) {
                    item {
                        TextButton(
                            onClick = { showClearDefaultsConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = CrimsonDestructive,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (strings.isBangla) {
                                    "সব বাই-ডিফল্ট গোল মুছে ফেলুন"
                                } else {
                                    "Clear All Default Goals"
                                },
                                color = CrimsonDestructive
                            )
                        }
                    }
                }

                if (activeHorizon == GoalHorizon.WEEKLY && weeklyResolution.isBufferPeriod) {
                    val calc = GoalTimelineCalculator()
                    val bufCount = weeklyResolution.currentCalendarTimeline.bufferDaysCount
                    item(key = "buffer_period_banner") {
                        AccountabilityCard(
                            containerColor = AntiqueGoldSoft,
                            borderColor = AntiqueGold,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Text(
                                text = if (strings.isBangla) {
                                    "📅 মাসের বাকি ${calc.toBanglaDigits(bufCount)} দিন (বাফার / ক্যাচ-আপ)"
                                } else {
                                    "📅 End-of-Month Buffer ($bufCount Catch-up Day(s))"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AntiqueGoldDark
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (strings.isBangla) {
                                    "৪টি সপ্তাহ (১–২৮ তারিখ) সম্পন্ন হয়েছে। এই ${calc.toBanglaDigits(bufCount)} দিনে যা যোগ করবেন তা সরাসরি চলতি মাসের মাসিক গোলের সাথে যুক্ত হবে।"
                                } else {
                                    "All 4 calendar weeks (1–28) are complete. Anything logged during these $bufCount day(s) adds directly toward this month's goal."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = CharcoalInk
                            )
                        }
                    }

                    items(filteredBufferItems, key = { "buffer_${it.monthlyGoal.id}" }) { bufferItem ->
                        val directLogs = remember(state.dailyProgressLogs, bufferItem.monthlyGoal.id) {
                            state.dailyProgressLogs.filter { it.weeklyGoalId == bufferItem.monthlyGoal.id }
                        }
                        MonthlyBufferCatchUpCard(
                            item = bufferItem,
                            directLogsForMonthlyGoal = directLogs,
                            onSelectBufferDay = { sel -> activeDaySelection = sel }
                        )
                    }
                }

                if (filteredNextWeekPrompts.isNotEmpty()) {
                    items(filteredNextWeekPrompts, key = { "next_week_${it.monthlyGoal.id}_${it.timeline.weekStartIso}" }) { prompt ->
                        NextWeekPromptCard(
                            prompt = prompt,
                            onSetupNextWeek = { activeNextWeekPrompt = prompt }
                        )
                    }
                }

                items(filteredGoals, key = { it.id }) { goal ->
                    val goalLogs = remember(state.dailyProgressLogs, goal.id) {
                        state.dailyProgressLogs.filter { it.weeklyGoalId == goal.id }
                    }
                    val isStandaloneMonthly = goal.horizon == GoalHorizon.MONTHLY &&
                        goal.parentGoalId == null &&
                        goal.id !in parentIdsWithChildren
                    val rootId = goalCascadeRootMap[goal.id] ?: goal.id
                    val hasPendingDelete = rootId in state.pendingGoalDeletionIds ||
                        goal.id in state.pendingGoalDeletionIds
                    CompactGoalMonitorCard(
                        goal = goal,
                        todayIso = state.todayIso,
                        logsForWeeklyGoal = goalLogs,
                        isStandaloneMonthly = isStandaloneMonthly,
                        hasPendingDeleteRequest = hasPendingDelete,
                        onOpenHistory = if (goal.horizon == GoalHorizon.WEEKLY || isStandaloneMonthly) {
                            { historyGoal = goal }
                        } else {
                            null
                        },
                        onSelectDaySlot = { slot, existingDayUnits, otherDaysUnits ->
                            activeDaySelection = SelectedDayForGoal(
                                weeklyGoal = goal,
                                daySlot = slot,
                                existingDayUnits = existingDayUnits,
                                otherDaysUnitsInWeek = otherDaysUnits
                            )
                        },
                        onDeleteDefault = if (goal.isDefaultSeed) {
                            { onDeleteDefaultGoal(goal.id) }
                        } else {
                            null
                        },
                        onLongPressRequestDelete = if (!goal.isDefaultSeed) {
                            { deleteOptionGoal = goal }
                        } else {
                            null
                        }
                    )
                }

                if (filteredUpcomingWeeklyGoals.isNotEmpty()) {
                    item(key = "upcoming_weekly_header") {
                        Text(
                            text = if (strings.isBangla) {
                                "📅 আসন্ন নির্ধারিত সাপ্তাহিক গোল (${filteredUpcomingWeeklyGoals.size}টি)"
                            } else {
                                "📅 Upcoming Scheduled Weekly Goals (${filteredUpcomingWeeklyGoals.size})"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = AntiqueGoldDark,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(filteredUpcomingWeeklyGoals, key = { "upcoming_${it.id}" }) { goal ->
                        val rootId = goalCascadeRootMap[goal.id] ?: goal.id
                        val hasPendingDelete = rootId in state.pendingGoalDeletionIds ||
                            goal.id in state.pendingGoalDeletionIds
                        CompactGoalMonitorCard(
                            goal = goal,
                            todayIso = state.todayIso,
                            logsForWeeklyGoal = emptyList(),
                            isStandaloneMonthly = false,
                            hasPendingDeleteRequest = hasPendingDelete,
                            onOpenHistory = null,
                            onSelectDaySlot = { _, _, _ -> },
                            onDeleteDefault = null,
                            onLongPressRequestDelete = if (!goal.isDefaultSeed) {
                                { deleteOptionGoal = goal }
                            } else {
                                null
                            }
                        )
                    }
                }

                if (filteredGoals.isEmpty() &&
                    filteredUpcomingWeeklyGoals.isEmpty() &&
                    filteredNextWeekPrompts.isEmpty() &&
                    filteredBufferItems.isEmpty()
                ) {
                    item {
                        AccountabilityCard(
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularIconBadge(
                                    icon = Icons.Outlined.OutlinedFlag,
                                    size = 56.dp,
                                    iconSize = 26.dp
                                )
                                Text(
                                    text = if (strings.isBangla) {
                                        "এখনো কোনো গোল সেট করা হয়নি"
                                    } else {
                                        "No goals set yet"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (strings.isBangla) {
                                        "'নতুন গোল' বাটনে ট্যাপ করে ৬ মাস, কোয়ার্টার, মাসিক ও সাপ্তাহিক SMART লক্ষ্য একসাথে সেট করুন।"
                                    } else {
                                        "Tap 'New Goal' to set 6-Month, Quarterly, Monthly & Weekly SMART targets together."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = WarmSlate,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = { showSmartWizard = true },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ForestEmerald,
                                        contentColor = PureCardWhite
                                    ),
                                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = if (strings.isBangla) "+ SMART গোল তৈরি করুন" else "+ Create SMART Goal",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PureCardWhite
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSmartWizard) {
        UnifiedGoalCascadeDialog(
            today = state.todayDate,
            quotaStatus = quotaStatus,
            advancedHierarchyUnlocked = advancedHierarchyUnlocked,
            relaxedLock = state.isSelfEditDeleteUnlocked,
            onDismiss = { showSmartWizard = false },
            onSaveScopedGoal = { title, unit, scope, m6, q, m, w, lp, rank, startDateIso ->
                onAddScopedGoal(title, unit, scope, m6, q, m, w, lp, rank, startDateIso)
                showSmartWizard = false
            }
        )
    }

    if (showScheduleDialog) {
        ProgramScheduleSetupDialog(
            user = state.user,
            today = state.todayDate,
            onDismiss = { showScheduleDialog = false },
            onSave = { ts, te, ps ->
                onUpdateProgramSchedule(ts, te, ps)
                showScheduleDialog = false
            }
        )
    }

    editTargetGoal?.let { g ->
        EditGoalDialog(
            goal = g,
            onDismiss = { editTargetGoal = null },
            onSave = { newTitle, newTarget, newUnit, newRank ->
                onEditGoal(g.id, newTitle, newTarget, newUnit, newRank)
                editTargetGoal = null
            }
        )
    }

    if (showClearDefaultsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDefaultsConfirm = false },
            title = {
                Text(if (strings.isBangla) "সব ডিফল্ট আইটেম মুছবেন?" else "Delete All Defaults?")
            },
            text = {
                Text(
                    if (strings.isBangla) {
                        "বাই-ডিফল্ট গোল, রুটিন স্লট, অভ্যাস এবং টাস্কগুলো মুছে যাবে। আপনার নিজস্ব সেট করা ডাটা অক্ষত থাকবে।"
                    } else {
                        "Default sample goals, schedule slots, habits, and tasks will be deleted. Your own items stay safe."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllDefaults()
                        showClearDefaultsConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                ) {
                    Text(if (strings.isBangla) "হ্যাঁ, মুছে ফেলুন" else "Delete Defaults")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDefaultsConfirm = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }

    activeDaySelection?.let { sel ->
        WeeklyDayProgressDialog(
            weeklyGoal = sel.weeklyGoal,
            daySlot = sel.daySlot,
            existingDayUnits = sel.existingDayUnits,
            otherDaysUnitsInWeek = sel.otherDaysUnitsInWeek,
            onDismiss = { activeDaySelection = null },
            onSaveDayTotal = { newDayTotal, note ->
                onUpdateWeeklyDayProgress(sel.weeklyGoal, sel.daySlot.dateIso, newDayTotal, note)
                activeDaySelection = null
            }
        )
    }

    activeNextWeekPrompt?.let { prompt ->
        SetNextWeekGoalDialog(
            prompt = prompt,
            onDismiss = { activeNextWeekPrompt = null },
            onConfirm = { customTitle, target ->
                onAddNextWeekGoal(prompt, customTitle, target)
                activeNextWeekPrompt = null
            }
        )
    }

    historyGoal?.let { g ->
        val logs = state.dailyProgressLogs.filter { it.weeklyGoalId == g.id }
        GoalHistoryDialog(
            goal = g,
            logs = logs,
            onDeleteDefaultLog = onDeleteDefaultLog,
            onDismiss = { historyGoal = null }
        )
    }

    deleteOptionGoal?.let { targetGoal ->
        var reason by remember(targetGoal.id) { mutableStateOf("") }
        val rootId = goalCascadeRootMap[targetGoal.id] ?: targetGoal.id
        val alreadyPending = rootId in state.pendingGoalDeletionIds ||
            targetGoal.id in state.pendingGoalDeletionIds
        val canSelfEditDelete = state.isSelfEditDeleteUnlocked
        AlertDialog(
            onDismissRequest = { deleteOptionGoal = null },
            title = {
                Text(
                    if (canSelfEditDelete) {
                        if (strings.isBangla) "গোল এডিট বা ডিলিট করুন" else "Edit or Delete Goal"
                    } else {
                        if (strings.isBangla) "গোল ডিলিট অপশন" else "Delete Goal Option"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = targetGoal.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (canSelfEditDelete) {
                        Text(
                            text = if (strings.isBangla) {
                                "🔓 বর্তমানে নিজে এডিট ও ডিলিট সুবিধা আনলক আছে। আপনি চাইলে গোলটি এডিট অথবা সরাসরি ডিলিট করতে পারবেন।"
                            } else {
                                "🔓 Self edit & delete is currently unlocked. You can edit or delete this goal directly."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = ForestEmeraldDark
                        )
                        OutlinedButton(
                            onClick = {
                                val g = targetGoal
                                deleteOptionGoal = null
                                editTargetGoal = g
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestEmeraldDark)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (strings.isBangla) "গোল এডিট করুন" else "Edit Goal", color = ForestEmeraldDark)
                        }
                    } else {
                        Text(
                            text = if (alreadyPending) {
                                if (strings.isBangla) {
                                    "এই গোলটি ডিলিট করার আবেদন ইতিমধ্যে ম্যানেজারের অনুমতির কাছে পাঠানো হয়েছে। ম্যানেজারের অনুমতির জন্য অপেক্ষা করুন।"
                                } else {
                                    "A deletion request for this goal is already pending Manager approval."
                                }
                            } else {
                                if (strings.isBangla) {
                                    "🔒 ম্যানেজার বর্তমানে সরাসরি ডিলিট লক করে রেখেছেন। নিচের 'ডিলিট আবেদন' বাটনে চাপলে আবেদনটি ম্যানেজারের অনুমতির কাছে যাবে।"
                                } else {
                                    "🔒 Direct delete is locked by Manager. Submit a request for Manager approval."
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmSlate
                        )
                        if (!alreadyPending) {
                            OutlinedTextField(
                                value = reason,
                                onValueChange = { reason = it },
                                label = {
                                    Text(if (strings.isBangla) "কারণ (ঐচ্ছিক)" else "Reason (Optional)")
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (canSelfEditDelete) {
                    Button(
                        onClick = {
                            onSelfDeleteGoal(targetGoal.id)
                            deleteOptionGoal = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                    ) {
                        Text(if (strings.isBangla) "হ্যাঁ, ডিলিট করুন" else "Yes, Delete")
                    }
                } else if (!alreadyPending) {
                    Button(
                        onClick = {
                            onRequestGoalDeletion(targetGoal.id, reason)
                            deleteOptionGoal = null
                            managerApprovalNotice = if (strings.isBangla) {
                                "এটা ম্যানেজারের অনুমতির কাছে যাইতেছে। ম্যানেজারের অনুমতির জন্য অপেক্ষা করুন।"
                            } else {
                                "This request has been sent to the Manager for approval. Please wait for Manager approval."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                    ) {
                        Text(if (strings.isBangla) "ডিলিট আবেদন" else "Request Delete")
                    }
                } else {
                    Button(
                        onClick = { deleteOptionGoal = null },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
                    ) {
                        Text(if (strings.isBangla) "ঠিক আছে" else "OK")
                    }
                }
            },
            dismissButton = {
                if (canSelfEditDelete || !alreadyPending) {
                    TextButton(onClick = { deleteOptionGoal = null }) {
                        Text(if (strings.isBangla) "বাতিল" else "Cancel")
                    }
                }
            }
        )
    }

    managerApprovalNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = { managerApprovalNotice = null },
            title = {
                Text(if (strings.isBangla) "⏳ ম্যানেজারের অনুমতির অপেক্ষায়" else "⏳ Waiting for Manager Approval")
            },
            text = { Text(notice, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = { managerApprovalNotice = null },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
                ) {
                    Text(if (strings.isBangla) "ঠিক আছে" else "OK")
                }
            }
        )
    }
}

private fun lifePriorityIcon(lp: LifePriority): ImageVector = when (lp) {
    LifePriority.SPIRITUAL -> Icons.Outlined.Mosque
    LifePriority.CAREER_PROFESSIONAL -> Icons.Outlined.WorkOutline
    LifePriority.ACADEMIC_JOB -> Icons.Outlined.School
    LifePriority.FINANCIAL -> Icons.Outlined.AccountBalanceWallet
    LifePriority.HEALTH -> Icons.Outlined.FavoriteBorder
    LifePriority.PERSONAL_GOALS -> Icons.Outlined.Groups
    LifePriority.SELF_GROWTH -> Icons.Outlined.AutoAwesome
}

@Composable
private fun SectorPillChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (selected) MintSurfaceTonal else PureCardWhite,
        border = BorderStroke(if (selected) 1.2.dp else 1.dp, if (selected) ForestEmerald else CardHairlineBorder),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) ForestEmerald else WarmSlate,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) ForestEmeraldDark else CharcoalInk,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactGoalMonitorCard(
    goal: SmartGoal,
    todayIso: String,
    logsForWeeklyGoal: List<DailyProgressLog>,
    isStandaloneMonthly: Boolean = false,
    hasPendingDeleteRequest: Boolean = false,
    onOpenHistory: (() -> Unit)?,
    onSelectDaySlot: (slot: WeekDaySlot, existingDayUnits: Double, otherDaysUnits: Double) -> Unit,
    onDeleteDefault: (() -> Unit)? = null,
    onLongPressRequestDelete: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val calc = remember { GoalTimelineCalculator() }
    val isPrimary = goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO
    val isWeekly = goal.horizon == GoalHorizon.WEEKLY
    val isFutureGoal = remember(goal.startDateIso, goal.isDefaultSeed, todayIso) {
        !goal.isDefaultSeed && calc.isFutureGoal(goal.startDateIso, todayIso)
    }
    val weeklyDayState = if (isWeekly && !isFutureGoal) {
        rememberWeeklyGoalDayState(
            goal = goal,
            logsForWeeklyGoal = logsForWeeklyGoal,
            todayIso = todayIso
        )
    } else {
        null
    }
    val weekTimeline = weeklyDayState?.weekTimeline

    AccountabilityCard(
        modifier = when {
            onOpenHistory != null || onLongPressRequestDelete != null -> {
                Modifier.combinedClickable(
                    onClick = { onOpenHistory?.invoke() },
                    onLongClick = { onLongPressRequestDelete?.invoke() }
                )
            }
            else -> Modifier
        }
    ) {
        // Row 1: Priority Pill + Minimalist Week/Month/Day Pill (on Weekly) or Horizon Pill (on 1M/Q/6M)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPillBadge(
                text = if (isPrimary) {
                    "🥇 ${if (strings.isBangla) "১ম প্রাধান্য" else "Must Do"}"
                } else {
                    "🥈 ${if (strings.isBangla) "২য় প্রাধান্য" else "Important"}"
                },
                tone = if (isPrimary) PillTone.GOLD else PillTone.SLATE
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isFutureGoal) {
                    StatusPillBadge(
                        text = if (strings.isBangla) {
                            "📅 শুরু: ${calc.formatDateLabel(goal.startDateIso, true)}"
                        } else {
                            "📅 Starts ${calc.formatDateLabel(goal.startDateIso, false)}"
                        },
                        tone = PillTone.GOLD
                    )
                } else if (weekTimeline != null) {
                    // Minimalist single-line running tracker: "১ম মাস • ১ম সপ্তাহ • দিন ১/৭"
                    StatusPillBadge(
                        text = if (strings.isBangla) {
                            weekTimeline.compactHeaderBn
                        } else {
                            weekTimeline.compactHeaderEn
                        },
                        tone = PillTone.EMERALD
                    )
                } else {
                    StatusPillBadge(
                        text = "${goal.lifePriority.emoji} ${if (strings.isBangla) goal.lifePriority.titleBn else goal.lifePriority.titleEn}",
                        tone = PillTone.OUTLINE
                    )
                }

                if (onDeleteDefault != null) {
                    IconButton(
                        onClick = onDeleteDefault,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete default goal",
                            tint = CrimsonDestructive,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Row 2: Goal Title + Inline Achieved Ratio + Percent
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isWeekly) {
                    Text(
                        text = "${goal.lifePriority.emoji} ${if (strings.isBangla) goal.lifePriority.titleBn else goal.lifePriority.titleEn}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                } else if (goal.startDateIso.isNotBlank() && goal.dueDateIso.isNotBlank()) {
                    Text(
                        text = "🗓️ ${calc.formatDateLabel(goal.startDateIso, strings.isBangla)} – ${calc.formatDateLabel(goal.dueDateIso, strings.isBangla, includeYear = goal.horizon == GoalHorizon.SIX_MONTH)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            val goalOnTarget = goal.isOnTarget
            val ratioColor = if (goalOnTarget) ForestEmeraldDark else CrimsonDestructive
            Text(
                text = "${formatGoalNum(goal.currentValue)} / ${formatGoalNum(goal.targetValue)} ${goal.unit} (${goal.formattedProgressPercent})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = ratioColor
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        val progressBarColor = if (goal.isOnTarget) ForestEmerald else CrimsonDestructive
        LinearProgressIndicator(
            progress = {
                if (goal.targetValue <= 0.0) 0f
                else (goal.currentValue.toFloat() / goal.targetValue.toFloat()).coerceIn(0f, 1f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape),
            color = progressBarColor,
            trackColor = WarmSurfaceContainer
        )

        if (isWeekly &&
            goal.targetValue > 0.0 &&
            DecimalInputHelper.toScaled100(goal.currentValue) >= DecimalInputHelper.toScaled100(goal.targetValue)
        ) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = ForestEmeraldSoft,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "🎉 You've done your goal! Have a relax ☕",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ForestEmeraldDark,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Row 3: Interactive 7-Day Weekday Row ONLY on Weekly (no bottom log clutter!)
        if (isFutureGoal) {
            Spacer(modifier = Modifier.height(6.dp))
            val startPretty = calc.formatDateLabel(goal.startDateIso, strings.isBangla)
            val duePretty = if (goal.dueDateIso.isNotBlank()) {
                calc.formatDateLabel(goal.dueDateIso, strings.isBangla, includeYear = goal.horizon == GoalHorizon.SIX_MONTH)
            } else ""
            Surface(
                color = AntiqueGoldSoft,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (strings.isBangla) {
                        "⏳ নির্ধারিত: $startPretty${if (duePretty.isNotBlank()) " – $duePretty" else ""} • এই তারিখ থেকে ইনপুট চালু হবে"
                    } else {
                        "⏳ Scheduled: $startPretty${if (duePretty.isNotBlank()) " – $duePretty" else ""} • Logging opens on start date"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = AntiqueGoldDark,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        } else if (weeklyDayState != null) {
            Spacer(modifier = Modifier.height(8.dp))
            CompactWeeklySevenDayBar(
                timeline = weeklyDayState.weekTimeline,
                daysOverride = weeklyDayState.displayDays,
                unitsByDateIso = weeklyDayState.unitsByDateInActiveWeek,
                onSelectDay = { slot ->
                    onSelectDaySlot(
                        slot,
                        weeklyDayState.existingDirectFor(slot.dateIso),
                        weeklyDayState.otherDaysUnitsExcluding(slot.dateIso)
                    )
                }
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (strings.isBangla) {
                        "বারে ট্যাপ করে ডেইলি ইনপুট বা সংশোধন"
                    } else {
                        "Tap day to log or edit"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmSlate
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = ForestEmeraldDark,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (strings.isBangla) "হিস্ট্রি (${logsForWeeklyGoal.size})" else "History (${logsForWeeklyGoal.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = ForestEmeraldDark
                    )
                }
            }
        } else if (isStandaloneMonthly) {
            Spacer(modifier = Modifier.height(8.dp))
            val monthlyDayState = rememberWeeklyGoalDayState(
                goal = goal,
                logsForWeeklyGoal = logsForWeeklyGoal,
                todayIso = todayIso
            )
            val todaySlot = monthlyDayState.todaySlot()
            val todayLogged = logsForWeeklyGoal
                .filter { (it.makeupForDateIso ?: it.logDateIso) == todayIso }
                .sumOf { it.completedUnits }
            val latestPriorLog = logsForWeeklyGoal
                .filter { (it.makeupForDateIso ?: it.logDateIso) != todayIso }
                .maxByOrNull { it.makeupForDateIso ?: it.logDateIso }
            val otherDaysMonth = DecimalInputHelper.roundTo2((goal.currentValue - todayLogged).coerceAtLeast(0.0))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPillBadge(
                    text = if (strings.isBangla) "🔒 শুধু মাসিক গোল" else "🔒 Monthly Only",
                    tone = PillTone.GOLD
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (latestPriorLog != null) {
                        val priorDateIso = latestPriorLog.makeupForDateIso ?: latestPriorLog.logDateIso
                        val priorUnits = logsForWeeklyGoal
                            .filter { (it.makeupForDateIso ?: it.logDateIso) == priorDateIso }
                            .sumOf { it.completedUnits }
                        val priorOther = DecimalInputHelper.roundTo2((goal.currentValue - priorUnits).coerceAtLeast(0.0))
                        OutlinedButton(
                            onClick = {
                                val priorSlot = todaySlot.copy(dateIso = priorDateIso)
                                onSelectDaySlot(priorSlot, priorUnits, priorOther)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = CircleShape
                        ) {
                            Text(
                                text = if (strings.isBangla) "আগের দিন সংশোধন" else "Edit Last",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Button(
                        onClick = { onSelectDaySlot(todaySlot, todayLogged, otherDaysMonth) },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        shape = CircleShape
                    ) {
                        Text(
                            text = if (strings.isBangla) "+ মাসিক আপডেট" else "+ Log Monthly",
                            style = MaterialTheme.typography.labelLarge,
                            color = PureCardWhite
                        )
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = WarmSlate,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (strings.isBangla) {
                        "সাপ্তাহিক ডেইলি ইনপুট থেকে স্বয়ংক্রিয়ভাবে হিসাবকৃত"
                    } else {
                        "Auto-calculated from Weekly daily inputs"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmSlate
                )
            }
        }

        if (hasPendingDeleteRequest) {
            Spacer(modifier = Modifier.height(6.dp))
            StatusPillBadge(
                text = if (strings.isBangla) "⏳ ডিলিট অনুমতির অপেক্ষায় (ম্যানেজার)" else "⏳ Pending Delete Approval",
                tone = PillTone.GOLD
            )
        }

        if (!goal.isDefaultSeed && !hasPendingDeleteRequest) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (strings.isBangla) {
                    "ডিলিট আবেদনের জন্য কার্ডে চেপে ধরে রাখুন"
                } else {
                    "Long-press card to request deletion"
                },
                style = MaterialTheme.typography.labelSmall,
                color = WarmSlate.copy(alpha = 0.7f)
            )
        }
    }
}
