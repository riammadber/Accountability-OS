package com.accountabilityos.app.feature.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.feature.goals.*
import com.accountabilityos.app.feature.habits.HabitDailyUnitsDialog
import com.accountabilityos.app.feature.habits.HabitWeekCirclesRow
import com.accountabilityos.app.feature.habits.habitDayInitials
import com.accountabilityos.app.feature.habits.habitTierFillColor
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.usecase.DecimalInputHelper
import com.accountabilityos.domain.usecase.EvaluateGoalFlowProgressUseCase
import com.accountabilityos.domain.usecase.GoalTimelineCalculator
import com.accountabilityos.domain.usecase.NextWeekGoalPrompt
import com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
fun TodayScreen(
    state: AccountabilityUiState,
    onToggleLanguage: () -> Unit,
    onToggleHabitDate: (habitId: String, targetDateIso: String) -> Unit,
    onToggleHabitDay: (habitId: String, dayIndex: Int) -> Unit,
    onLogHabitUnits: (habitId: String, targetDateIso: String, units: Double) -> Unit = { _, _, _ -> },
    onUpdateProgramSchedule: (trialStartIso: String?, trialEndIso: String?, programStartIso: String?) -> Unit = { _, _, _ -> },
    onToggleTask: (String) -> Unit,
    onAddDailyTodo: (
        title: String,
        weeklyGoal: SmartGoal?,
        priorityRank: GoalPriorityRank,
        scheduledDateIso: String
    ) -> Unit,
    onDeleteTask: (String) -> Unit,
    onUpdateWeeklyDayProgress: (
        weeklyGoal: SmartGoal,
        dateIso: String,
        newTotalUnitsForDay: Double,
        note: String
    ) -> Unit,
    onAddNextWeekGoal: (
        prompt: NextWeekGoalPrompt,
        customTitle: String,
        weeklyTarget: Double
    ) -> Unit = { _, _, _ -> },
    onSaveDailyTimeLog: (dateIso: String, plannedMinutes: Int, actualMinutes: Int, note: String) -> Unit,
    onShareTodayUpdate: () -> Unit,
    onTriggerSync: () -> Unit = {},
    liveNow: LocalDateTime = LocalDateTime.now()
) {
    val strings = LocalAppStrings.current
    val habitsUnlocked = UnlockableFeature.HABIT_3_TIER_TRACKER in state.unlockedFeatures
    var selectedTopMode by remember { mutableIntStateOf(0) } // 0 = Today Execution (Habit + To-Do), 1 = Weekly Sheet
    var selectedDayOffset by remember { mutableIntStateOf(0) } // 0 = Today, 1 = Yesterday, 2 = 2 days ago (Locked)
    var showAddTodoDialog by remember { mutableStateOf(false) }
    var showTimeTrackingDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var measurableHabitDialogTarget by remember { mutableStateOf<Pair<Habit, String>?>(null) }
    var activeDaySelection by remember { mutableStateOf<SelectedDayForGoal?>(null) }
    var activeNextWeekPrompt by remember { mutableStateOf<NextWeekGoalPrompt?>(null) }
    var lockedActionWarning by remember { mutableStateOf<String?>(null) }

    val flowUseCase = remember { EvaluateGoalFlowProgressUseCase() }
    val timelineCalculator = remember { GoalTimelineCalculator() }
    val rulesValidator = remember { ValidateGoalAndHabitRulesUseCase() }

    val nowDateTime = liveNow
    val todayDate = state.todayDate
    val todayIso = todayDate.toString()

    val selectedDate = todayDate.minusDays(selectedDayOffset.toLong())
    val selectedDateIso = selectedDate.toString()
    val selectedRoutineDay = RoutineDay.fromIsoDayOfWeek(selectedDate.dayOfWeek.value)
    val isSelectedDateLocked = !rulesValidator.isWithinNextDayMidnightDeadline(selectedDateIso, nowDateTime)
    val remainingUntilCutoff = rulesValidator.remainingDurationUntilMidnightDeadline(selectedDateIso, nowDateTime)

    val daysSinceSaturday = (todayDate.dayOfWeek.value + 1) % 7
    val currentWeekStartIso = todayDate.minusDays(daysSinceSaturday.toLong()).toString()

    val prettyToday = remember(todayIso, strings.isBangla) {
        timelineCalculator.formatDateLabel(todayIso, strings.isBangla)
    }
    val prettySelectedDate = remember(selectedDateIso, strings.isBangla) {
        timelineCalculator.formatDateLabel(selectedDateIso, strings.isBangla)
    }
    val prettyDeadlineDate = remember(selectedDateIso, strings.isBangla) {
        timelineCalculator.formatDateLabel(selectedDate.plusDays(1).toString(), strings.isBangla)
    }

    val habitsForSelectedDay = remember(state.habits, selectedRoutineDay, selectedDateIso, currentWeekStartIso) {
        state.habits
            .filter { habit ->
                selectedRoutineDay in habit.scheduledDays ||
                    habit.isCompletedOnDate(selectedDateIso, currentWeekStartIso)
            }
            .sortedBy { it.tier.ordinal }
    }

    val todosForSelectedDay = remember(state.dailyTasks, selectedDateIso) {
        state.dailyTasks
            .filter { it.scheduledDateIso == selectedDateIso }
            .sortedBy { it.priorityRank.ordinal }
    }
    val selectedTodoDoneCount = todosForSelectedDay.count { it.isCompleted }
    val selectedTodoTotalCount = todosForSelectedDay.size
    val selectedTodoPercent = if (selectedTodoTotalCount == 0) 0 else (selectedTodoDoneCount * 100) / selectedTodoTotalCount

    val weeklyResolution = state.weeklyPlanResolution
    val weeklyGoals = remember(weeklyResolution) {
        weeklyResolution.activeWeeklyGoals.sortedBy { it.priorityRank.ordinal }
    }
    val pendingNextWeekPrompts = weeklyResolution.pendingNextWeekPrompts
    val activeBufferItems = weeklyResolution.activeBufferItems
    val standaloneMonthlyGoals = remember(weeklyResolution) {
        if (weeklyResolution.isBufferPeriod) emptyList()
        else weeklyResolution.standaloneMonthlyGoals.sortedBy { it.priorityRank.ordinal }
    }
    val selectedTimeSummary = remember(state.timeLogs, selectedDateIso) {
        flowUseCase.evaluateTime(state.timeLogs.firstOrNull { it.dateIso == selectedDateIso })
    }
    val logsByGoalId = remember(state.dailyProgressLogs) {
        state.dailyProgressLogs.groupBy { it.weeklyGoalId }
    }
    val allWeeklyHabits = remember(state.habits) {
        state.habits.sortedBy { it.tier.ordinal }
    }
    val dayInitials = remember(strings.isBangla) {
        habitDayInitials(strings.isBangla)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Top Greeting + Sync/Trial Pill + Language Switch
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.greetingPrefix,
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmSlate
                    )
                    Text(
                        text = state.user.fullName.substringBefore("(").trim().ifBlank { "GoalFlow" },
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.syncStatus.pendingOutboxCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = AntiqueGoldSoft,
                            border = BorderStroke(1.dp, AntiqueGold),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onTriggerSync() }
                        ) {
                            Text(
                                text = "☁️ ${state.syncStatus.pendingOutboxCount}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AntiqueGoldDark,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                    val inTrial = state.user.isInTrialPeriod(todayDate)
                    Surface(
                        shape = CircleShape,
                        color = if (inTrial) ForestEmeraldSoft else MintSurfaceTonal,
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showScheduleDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = ForestEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = state.user.scheduleBadgeLabel(todayDate),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestEmeraldDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = PureCardWhite,
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { onToggleLanguage() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = "Switch Language",
                                tint = ForestEmerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Dark Emerald Hero Overall Progress Card (Goal 70% + Habit 30% + To-Do Tiles)
        item {
            val flow = state.goalFlowSummary
            val overallFormatted = DecimalInputHelper.formatPercentOneDecimal(flow.overallPercent)
            val goalFormatted = DecimalInputHelper.formatPercentOneDecimal(flow.goalScore.weightedPercent)
            val habitFormatted = DecimalInputHelper.formatPercentOneDecimal(flow.habitScore.weightedPercent)

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ForestEmerald,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularThresholdGauge(
                            percentage = flow.overallPercent,
                            formattedPercent = overallFormatted,
                            thresholdPercent = 80,
                            size = 92.dp,
                            strokeWidth = 8.dp,
                            onDarkSurface = true
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Overall Progress",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (flow.isOverallOnTarget) ForestEmeraldSoft else CrimsonSoft
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (flow.isOverallOnTarget) {
                                            Icons.Outlined.CheckCircle
                                        } else {
                                            Icons.Outlined.Info
                                        },
                                        contentDescription = null,
                                        tint = if (flow.isOverallOnTarget) ForestEmeraldDark else CrimsonDestructive,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (flow.isOverallOnTarget) {
                                            if (strings.isBangla) "লক্ষ্যে আছে (≥৮০%)" else "On Target (≥80%)"
                                        } else {
                                            if (strings.isBangla) "লক্ষ্যের নিচে (<৮০%)" else "Below Target (<80%)"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (flow.isOverallOnTarget) ForestEmeraldDark else CrimsonDestructive,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = HeroTileGlass,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.TrackChanges,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (strings.isBangla) "গোল (৭০%)" else "Goal (70%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = goalFormatted,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        Surface(
                            color = HeroTileGlass,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Loop,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (strings.isBangla) "অভ্যাস (৩০%)" else "Habit (30%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = habitFormatted,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        Surface(
                            color = HeroTileGlass,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckBox,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "To-Do",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "$selectedTodoDoneCount/$selectedTodoTotalCount",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Dedicated Time Tracking Card (Planned vs Actual Worked -> Separate %, follows selected date!)
        item {
            DailyTimeTrackingCard(
                timeSummary = selectedTimeSummary,
                dateLabel = prettySelectedDate,
                isLocked = isSelectedDateLocked,
                onOpenTimeDialog = {
                    if (isSelectedDateLocked) {
                        lockedActionWarning = rulesValidator.validateDailyTodoInput(
                            title = "check",
                            isDateLocked = true,
                            isBangla = strings.isBangla
                        )
                    } else {
                        showTimeTrackingDialog = true
                    }
                }
            )
        }

        // 4. Mode Switcher: Today (Habit + To-Do) vs Weekly Sheet
        item {
            SegmentedTabRow(
                options = if (strings.isBangla) {
                    listOf("আজকের আপডেট", "সাপ্তাহিক রুটিন")
                } else {
                    listOf("Today's Updates", "Weekly Routine")
                },
                selectedIndex = selectedTopMode,
                onSelect = { selectedTopMode = it }
            )
        }

        if (selectedTopMode == 0) {
            // ================= TAB 0: HABIT + TO-DO WITH NEXT-DAY 12:00 AM DEADLINE =================
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val yesterdayDayNum = todayDate.minusDays(1).dayOfMonth
                    val twoDaysAgoDayNum = todayDate.minusDays(2).dayOfMonth
                    val dateOptions = listOf(
                        Triple(
                            0,
                            if (strings.isBangla) "আজ ($prettyToday)" else "Today ($prettyToday)",
                            false
                        ),
                        Triple(
                            1,
                            if (strings.isBangla) {
                                "গতকাল (${timelineCalculator.toBanglaDigits(yesterdayDayNum)})"
                            } else {
                                "Yesterday ($yesterdayDayNum)"
                            },
                            false
                        ),
                        Triple(
                            2,
                            if (strings.isBangla) {
                                "পরশু (${timelineCalculator.toBanglaDigits(twoDaysAgoDayNum)})"
                            } else {
                                "2d Ago ($twoDaysAgoDayNum)"
                            },
                            true
                        )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        dateOptions.forEach { (offset, label, lockedChip) ->
                            val isSelected = selectedDayOffset == offset
                            val pillBg = when {
                                isSelected && lockedChip -> CrimsonSoft
                                isSelected -> MintSurfaceTonal
                                else -> PureCardWhite
                            }
                            val pillBorder = when {
                                isSelected && lockedChip -> CrimsonDestructive
                                isSelected -> ForestEmerald
                                else -> CardHairlineBorder
                            }
                            val pillFg = when {
                                lockedChip -> CrimsonDestructive
                                isSelected -> ForestEmeraldDark
                                else -> CharcoalInk
                            }
                            Surface(
                                shape = CircleShape,
                                color = pillBg,
                                border = BorderStroke(if (isSelected) 1.2.dp else 1.dp, pillBorder),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { selectedDayOffset = offset }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (lockedChip) {
                                        Icon(
                                            imageVector = Icons.Outlined.Lock,
                                            contentDescription = null,
                                            tint = CrimsonDestructive,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = pillFg,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    val bannerBg = when {
                        isSelectedDateLocked -> CrimsonSoft
                        selectedDayOffset == 1 -> AntiqueGoldSoft
                        else -> MintSurfaceTonal
                    }
                    val bannerBorder = when {
                        isSelectedDateLocked -> CrimsonDestructive.copy(alpha = 0.4f)
                        selectedDayOffset == 1 -> AntiqueGold.copy(alpha = 0.55f)
                        else -> CardHairlineBorder
                    }
                    val bannerTextColor = when {
                        isSelectedDateLocked -> CrimsonDestructive
                        selectedDayOffset == 1 -> AntiqueGoldDark
                        else -> ForestEmeraldDark
                    }
                    val bannerIcon = when {
                        isSelectedDateLocked -> Icons.Outlined.Lock
                        selectedDayOffset == 1 -> Icons.Outlined.Schedule
                        else -> Icons.Outlined.Info
                    }
                    val bannerText = when {
                        isSelectedDateLocked -> if (strings.isBangla) {
                            "সময়সীমা শেষ: $prettySelectedDate-এর আপডেট $prettyDeadlineDate রাত ১২:০০টায় লক হয়ে গেছে।"
                        } else {
                            "Locked: Deadline for $prettySelectedDate ended at 12:00 AM midnight after $prettyDeadlineDate."
                        }
                        selectedDayOffset == 1 -> {
                            val hrs = remainingUntilCutoff?.toHours() ?: 0L
                            val mins = (remainingUntilCutoff?.toMinutes() ?: 0L) % 60L
                            if (strings.isBangla) {
                                "শেষ সুযোগ: $prettySelectedDate-এর To-Do ও Habit আজ রাত ১২:০০টার আগ পর্যন্ত খোলা (বাকি: ${hrs}ঘ ${mins}মি)।"
                            } else {
                                "Grace Window: $prettySelectedDate updates close tonight at 12:00 AM (${hrs}h ${mins}m left)."
                            }
                        }
                        else -> if (strings.isBangla) {
                            "আজকের To-Do ও Habit আপডেট আগামীকাল রাত ১২:০০টা ($prettyDeadlineDate) পর্যন্ত দেওয়া যাবে।"
                        } else {
                            "Today's To-Do & Habit updates stay open until tomorrow 12:00 AM midnight ($prettyDeadlineDate)."
                        }
                    }

                    Surface(
                        color = bannerBg,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, bannerBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = bannerIcon,
                                contentDescription = null,
                                tint = bannerTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = bannerText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (isSelectedDateLocked || selectedDayOffset == 1) bannerTextColor else CharcoalInk
                            )
                        }
                    }
                }
            }

            // Section A: Habits Scheduled for Selected Day
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "দিনের অভ্যাস (${selectedRoutineDay.fullBn})"
                        } else {
                            "Habits (${selectedRoutineDay.fullEn})"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    StatusPillBadge(
                        text = "${habitsForSelectedDay.count { it.isCompletedOnDate(selectedDateIso, currentWeekStartIso) }}/${habitsForSelectedDay.size}",
                        tone = if (isSelectedDateLocked) PillTone.CRIMSON else PillTone.EMERALD
                    )
                }
            }

            if (!habitsUnlocked) {
                item {
                    AccountabilityCard(containerColor = AntiqueGoldSoft, borderColor = AntiqueGold) {
                        Text(
                            text = if (strings.isBangla) {
                                "🔒 ৩-স্তরের Habit Tracker বর্তমানে ম্যানেজার কর্তৃক লক করা আছে।"
                            } else {
                                "🔒 3-Tier Habit Tracker is locked by the Group Manager."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = AntiqueGoldDark
                        )
                    }
                }
            } else if (habitsForSelectedDay.isEmpty()) {
                item {
                    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularIconBadge(
                                icon = Icons.Outlined.EventAvailable,
                                size = 40.dp,
                                iconSize = 20.dp
                            )
                            Text(
                                text = if (strings.isBangla) {
                                    "${selectedRoutineDay.fullBn}-এ কোনো নির্ধারিত অভ্যাস নেই। 'অভ্যাস' ট্যাব থেকে অভ্যাস যুক্ত করতে পারবেন।"
                                } else {
                                    "No habits scheduled for ${selectedRoutineDay.fullEn}. Add habits from the Habits tab."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = WarmSlate,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else {
                items(habitsForSelectedDay, key = { "today_habit_${selectedDateIso}_${it.id}" }) { habit ->
                    DayScheduledHabitCard(
                        habit = habit,
                        todayDate = todayDate,
                        effectiveStartDate = state.user.effectiveScoringStartDate(todayDate),
                        targetDateIso = selectedDateIso,
                        currentWeekStartIso = currentWeekStartIso,
                        isLocked = isSelectedDateLocked,
                        onToggle = {
                            if (isSelectedDateLocked) {
                                lockedActionWarning = rulesValidator.validateDailyTodoInput(
                                    title = "check",
                                    isDateLocked = true,
                                    isBangla = strings.isBangla
                                )
                            } else if (habit.isMeasurable) {
                                measurableHabitDialogTarget = habit to selectedDateIso
                            } else {
                                onToggleHabitDate(habit.id, selectedDateIso)
                            }
                        }
                    )
                }
            }

            // Section B: Daily To-Do List (Right beside/below Habits — No Weekly Goal updates here!)
            item {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (strings.isBangla) {
                                if (selectedDayOffset == 0) "আজকের To-Do ($selectedTodoDoneCount/$selectedTodoTotalCount)"
                                else "$prettySelectedDate-এর To-Do ($selectedTodoDoneCount/$selectedTodoTotalCount)"
                            } else {
                                "To-Do ($selectedTodoDoneCount/$selectedTodoTotalCount)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (isSelectedDateLocked) {
                            StatusPillBadge(
                                text = if (strings.isBangla) "লকড" else "Locked",
                                tone = PillTone.CRIMSON
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            if (isSelectedDateLocked) {
                                lockedActionWarning = rulesValidator.validateDailyTodoInput(
                                    title = "check",
                                    isDateLocked = true,
                                    isBangla = strings.isBangla
                                )
                            } else {
                                showAddTodoDialog = true
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isSelectedDateLocked) CrimsonSoft else ForestEmeraldSoft,
                            contentColor = if (isSelectedDateLocked) CrimsonDestructive else ForestEmeraldDark
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (strings.isBangla) "নতুন To-Do" else "Add To-Do",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (todosForSelectedDay.isEmpty()) {
                item {
                    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularIconBadge(
                                icon = Icons.Outlined.Checklist,
                                size = 40.dp,
                                iconSize = 20.dp
                            )
                            Text(
                                text = if (isSelectedDateLocked) {
                                    if (strings.isBangla) {
                                        "এই তারিখে কোনো To-Do নেই এবং আপডেটের সময়সীমা শেষ হয়ে গেছে।"
                                    } else {
                                        "No To-Dos on this date and editing window has expired."
                                    }
                                } else {
                                    if (strings.isBangla) {
                                        "$prettySelectedDate-এর জন্য এখনো কোনো To-Do নেই। 'নতুন To-Do' বাটনে ট্যাপ করে যোগ করুন।"
                                    } else {
                                        "No To-Dos for $prettySelectedDate yet. Tap 'Add To-Do' to plan your day."
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = WarmSlate,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else {
                items(todosForSelectedDay, key = { "todo_${it.id}" }) { task ->
                    DailyTodoRowCard(
                        task = task,
                        isLocked = isSelectedDateLocked,
                        onToggle = {
                            if (isSelectedDateLocked) {
                                lockedActionWarning = rulesValidator.validateDailyTodoInput(
                                    title = "check",
                                    isDateLocked = true,
                                    isBangla = strings.isBangla
                                )
                            } else {
                                onToggleTask(task.id)
                            }
                        },
                        onDelete = if (!isSelectedDateLocked || task.isDefaultSeed) {
                            { onDeleteTask(task.id) }
                        } else {
                            null
                        }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                EmeraldPrimaryButton(
                    text = strings.shareTodayUpdateCta,
                    leadingIcon = Icons.Outlined.Share,
                    onClick = onShareTodayUpdate
                )
            }
        } else {
            // ================= TAB 1: WEEKLY ROUTINE SHEET (ALL WEEKLY GOALS + ALL HABITS) =================
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (strings.isBangla) "সাপ্তাহিক রুটিন শীট" else "Weekly Routine Sheet",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (strings.isBangla) {
                            "চলতি সপ্তাহের সব গোল (১ম ও ২য় প্রাধান্য) এবং সবগুলো অভ্যাস"
                        } else {
                            "All active Weekly Goals (1st & 2nd Priority) and all Weekly Habits"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = WarmSlate
                    )
                }
            }

            val totalActiveSheetGoals = weeklyGoals.size + pendingNextWeekPrompts.size + activeBufferItems.size
            item {
                Text(
                    text = if (weeklyResolution.isBufferPeriod) {
                        val bufDays = weeklyResolution.currentCalendarTimeline.bufferDaysCount
                        if (strings.isBangla) {
                            "মাসের বাকি ${timelineCalculator.toBanglaDigits(bufDays)} দিন • বাফার ক্যাচ-আপ ($totalActiveSheetGoals)"
                        } else {
                            "End-of-Month Buffer ($bufDays Day(s) Catch-up • $totalActiveSheetGoals)"
                        }
                    } else {
                        if (strings.isBangla) {
                            "এই সপ্তাহের গোলসমূহ ($totalActiveSheetGoals/৬)"
                        } else {
                            "This Week's Goals ($totalActiveSheetGoals/6)"
                        }
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (activeBufferItems.isNotEmpty()) {
                items(activeBufferItems, key = { "today_buffer_${it.monthlyGoal.id}" }) { bufferItem ->
                    MonthlyBufferCatchUpCard(
                        item = bufferItem,
                        directLogsForMonthlyGoal = logsByGoalId[bufferItem.monthlyGoal.id].orEmpty(),
                        onSelectBufferDay = { sel -> activeDaySelection = sel }
                    )
                }
            }

            if (pendingNextWeekPrompts.isNotEmpty()) {
                items(pendingNextWeekPrompts, key = { "today_next_week_${it.monthlyGoal.id}_${it.timeline.weekStartIso}" }) { prompt ->
                    NextWeekPromptCard(
                        prompt = prompt,
                        onSetupNextWeek = { activeNextWeekPrompt = prompt }
                    )
                }
            }

            if (totalActiveSheetGoals == 0) {
                item {
                    AccountabilityCard {
                        Text(
                            text = if (strings.isBangla) {
                                "কোনো সাপ্তাহিক গোল নেই। 'গোল' ট্যাব থেকে ১ম ও ২য় প্রাধান্যের গোল যোগ করুন।"
                            } else {
                                "No active Weekly Goals. Add 1st & 2nd Priority goals from the Goals tab."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmSlate
                        )
                    }
                }
            } else if (weeklyGoals.isNotEmpty()) {
                items(weeklyGoals, key = { "weekly_sheet_goal_${it.id}" }) { goal ->
                    WeeklySheetGoalCard(
                        goal = goal,
                        logsForGoal = logsByGoalId[goal.id].orEmpty(),
                        todayIso = todayIso,
                        onSelectDay = { sel -> activeDaySelection = sel }
                    )
                }
            }

            if (standaloneMonthlyGoals.isNotEmpty()) {
                item {
                    Text(
                        text = if (strings.isBangla) {
                            "চলতি মাসের একক গোল (${standaloneMonthlyGoals.size})"
                        } else {
                            "Standalone Monthly Goals (${standaloneMonthlyGoals.size})"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(standaloneMonthlyGoals, key = { "weekly_sheet_monthly_${it.id}" }) { mg ->
                    val mgLogs = logsByGoalId[mg.id].orEmpty()
                    val mgDayState = rememberWeeklyGoalDayState(mg, mgLogs, todayIso)
                    val todaySlot = mgDayState.todaySlot()
                    val todayLogged = mgLogs
                        .filter { (it.makeupForDateIso ?: it.logDateIso) == todayIso }
                        .sumOf { it.completedUnits }
                    val otherDays = DecimalInputHelper.roundTo2((mg.currentValue - todayLogged).coerceAtLeast(0.0))
                    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mg.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${formatGoalNum(mg.currentValue)} / ${formatGoalNum(mg.targetValue)} ${mg.unit} (${mg.formattedProgressPercent})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (mg.isOnTarget) ForestEmeraldDark else CrimsonDestructive
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    activeDaySelection = SelectedDayForGoal(
                                        weeklyGoal = mg,
                                        daySlot = todaySlot,
                                        existingDayUnits = todayLogged,
                                        otherDaysUnitsInWeek = otherDays
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(if (strings.isBangla) "+ আপডেট" else "+ Log", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (strings.isBangla) {
                        "সাপ্তাহিক সব অভ্যাস (${allWeeklyHabits.size}টি)"
                    } else {
                        "All Weekly Habits (${allWeeklyHabits.size})"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (allWeeklyHabits.isEmpty()) {
                item {
                    AccountabilityCard {
                        Text(
                            text = if (strings.isBangla) {
                                "কোনো অভ্যাস নেই। 'অভ্যাস' ট্যাব থেকে নতুন অভ্যাস যুক্ত করুন।"
                            } else {
                                "No habits added yet. Create habits from the Habits tab."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmSlate
                        )
                    }
                }
            } else {
                items(allWeeklyHabits, key = { "weekly_sheet_habit_${it.id}" }) { habit ->
                    WeeklySheetHabitCard(
                        habit = habit,
                        todayDate = todayDate,
                        dayInitials = dayInitials,
                        onToggleDay = { dayIdx -> onToggleHabitDay(habit.id, dayIdx) },
                        onToggleDate = { dateIso -> onToggleHabitDate(habit.id, dateIso) }
                    )
                }
            }
        }
    }

    if (showAddTodoDialog) {
        val dayName = if (strings.isBangla) selectedRoutineDay.fullBn else selectedRoutineDay.fullEn
        AddDailyTodoDialog(
            selectedDateLabel = "$prettySelectedDate ($dayName)",
            deadlineDateLabel = prettyDeadlineDate,
            weeklyGoals = weeklyGoals,
            onDismiss = { showAddTodoDialog = false },
            onConfirm = { title, goal, rank ->
                onAddDailyTodo(title, goal, rank, selectedDateIso)
                showAddTodoDialog = false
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

    if (showTimeTrackingDialog) {
        TimeTrackingDialog(
            currentSummary = selectedTimeSummary.copy(dateIso = selectedDateIso),
            onDismiss = { showTimeTrackingDialog = false },
            onSave = { plannedMin, actualMin, note ->
                onSaveDailyTimeLog(selectedDateIso, plannedMin, actualMin, note)
                showTimeTrackingDialog = false
            }
        )
    }

    if (showScheduleDialog) {
        ProgramScheduleSetupDialog(
            user = state.user,
            today = todayDate,
            onDismiss = { showScheduleDialog = false },
            onSave = { ts, te, ps ->
                onUpdateProgramSchedule(ts, te, ps)
                showScheduleDialog = false
            }
        )
    }

    measurableHabitDialogTarget?.let { (habit, dateIso) ->
        val freshHabit = state.habits.firstOrNull { it.id == habit.id } ?: habit
        HabitDailyUnitsDialog(
            habit = freshHabit,
            dateIso = dateIso,
            onDismiss = { measurableHabitDialogTarget = null },
            onSaveUnits = { units ->
                onLogHabitUnits(freshHabit.id, dateIso, units)
                measurableHabitDialogTarget = null
            }
        )
    }

    ValidationWarningPopup(
        message = lockedActionWarning,
        onDismiss = { lockedActionWarning = null }
    )
}

private fun habitTierLabel(tier: HabitTier, isBangla: Boolean): String = when (tier) {
    HabitTier.FIRST_MUST_DO -> if (isBangla) "🥇 ১ম প্রাধান্য" else "🥇 1st Priority"
    HabitTier.SECOND_IMPORTANT -> if (isBangla) "🥈 ২য় প্রাধান্য" else "🥈 2nd Priority"
    HabitTier.THIRD_GOOD_TO_DO -> if (isBangla) "🥉 ৩য় প্রাধান্য" else "🥉 3rd Priority"
}

@Composable
private fun DayScheduledHabitCard(
    habit: Habit,
    todayDate: LocalDate,
    effectiveStartDate: LocalDate? = null,
    targetDateIso: String,
    currentWeekStartIso: String,
    isLocked: Boolean,
    onToggle: () -> Unit
) {
    val strings = LocalAppStrings.current
    val doneOnDay = habit.isCompletedOnDate(targetDateIso, currentWeekStartIso)
    val loggedToday = habit.loggedUnitsOnDate(targetDateIso, currentWeekStartIso)
    val todayFraction = habit.dailyScoreFraction(targetDateIso, currentWeekStartIso)
    val isPartialToday = habit.isMeasurable && todayFraction > 0.0 && !doneOnDay
    val pacePct = habit.paceConsistencyPercent(todayDate, effectiveStartDate)
    val elapsedDays = habit.elapsedScheduledDaysCount(todayDate, effectiveStartDate)
    val onTarget = pacePct >= 80
    val tierTag = habitTierLabel(habit.tier, strings.isBangla)

    AccountabilityCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier.clickable { onToggle() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = when {
                    doneOnDay -> Icons.Outlined.CheckCircle
                    isLocked -> Icons.Outlined.Lock
                    else -> Icons.Outlined.RadioButtonUnchecked
                },
                contentDescription = null,
                tint = when {
                    doneOnDay -> ForestEmerald
                    isPartialToday -> AntiqueGold
                    isLocked -> CrimsonDestructive
                    else -> WarmSlate
                },
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = habit.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = CharcoalInk
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPillBadge(
                        text = tierTag,
                        tone = when (habit.tier) {
                            HabitTier.FIRST_MUST_DO -> PillTone.GOLD
                            HabitTier.SECOND_IMPORTANT -> PillTone.SLATE
                            HabitTier.THIRD_GOOD_TO_DO -> PillTone.OUTLINE
                        }
                    )
                    StatusPillBadge(
                        text = if (habit.isMeasurable) {
                            "${DecimalInputHelper.formatGoalNumber(loggedToday)}/${DecimalInputHelper.formatGoalNumber(habit.dailyTargetValue)} • $pacePct%"
                        } else {
                            "${habit.completedCountThisWeek}/${habit.effectiveTargetDaysPerWeek}d ($pacePct%)"
                        },
                        tone = if (elapsedDays == 0) PillTone.OUTLINE else if (onTarget) PillTone.EMERALD else PillTone.CRIMSON
                    )
                }
            }
            StatusPillBadge(
                text = when {
                    habit.isMeasurable && !isLocked -> {
                        val dayPct = habit.dailyPercent(targetDateIso, currentWeekStartIso)
                        if (doneOnDay) "✓ 100%" else if (isPartialToday) "$dayPct%" else if (strings.isBangla) "+ মার্ক" else "+ Log"
                    }
                    doneOnDay -> if (strings.isBangla) "✓ সম্পন্ন" else "✓ Done"
                    isLocked -> if (strings.isBangla) "🔒 লকড" else "🔒 Locked"
                    else -> if (strings.isBangla) "বাকি" else "Pending"
                },
                tone = when {
                    doneOnDay -> PillTone.EMERALD
                    isPartialToday -> PillTone.GOLD
                    isLocked -> PillTone.CRIMSON
                    else -> PillTone.OUTLINE
                }
            )
        }
    }
}

@Composable
private fun DailyTodoRowCard(
    task: DailyTask,
    isLocked: Boolean,
    onToggle: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val strings = LocalAppStrings.current
    AccountabilityCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier.clickable { onToggle() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Checkbox(
                checked = task.isCompleted,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = ForestEmerald,
                    uncheckedColor = if (isLocked) CrimsonDestructive.copy(alpha = 0.6f) else WarmSlate
                )
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (task.isCompleted) WarmSlate else CharcoalInk
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPillBadge(
                        text = if (task.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO) {
                            if (strings.isBangla) "🥇 ১ম প্রাধান্য" else "🥇 1st Priority"
                        } else {
                            if (strings.isBangla) "🥈 ২য় প্রাধান্য" else "🥈 2nd Priority"
                        },
                        tone = if (task.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO) {
                            PillTone.GOLD
                        } else {
                            PillTone.SLATE
                        }
                    )
                    if (task.weeklyGoalTitle.isNotBlank()) {
                        StatusPillBadge(
                            text = task.weeklyGoalTitle,
                            tone = PillTone.OUTLINE
                        )
                    }
                }
            }

            if (isLocked) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Locked past midnight",
                    tint = CrimsonDestructive,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete To-Do",
                        tint = CrimsonDestructive,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AddDailyTodoDialog(
    selectedDateLabel: String,
    deadlineDateLabel: String,
    weeklyGoals: List<SmartGoal>,
    onDismiss: () -> Unit,
    onConfirm: (title: String, linkedGoal: SmartGoal?, rank: GoalPriorityRank) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var selectedGoalIndex by remember(weeklyGoals) { mutableIntStateOf(if (weeklyGoals.isNotEmpty()) 0 else -1) }
    var selectedRank by remember { mutableStateOf(GoalPriorityRank.PRIMARY_MUST_DO) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val validator = remember { ValidateGoalAndHabitRulesUseCase() }

    val pickedGoal = weeklyGoals.getOrNull(selectedGoalIndex)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (strings.isBangla) "নতুন দৈনিক To-Do" else "Add Daily To-Do")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = ForestEmeraldSoft,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "তারিখ: $selectedDateLabel • আপডেট খোলা $deadlineDateLabel রাত ১২:০০টা পর্যন্ত"
                        } else {
                            "Date: $selectedDateLabel • Editable until $deadlineDateLabel 12:00 AM"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = ForestEmeraldDark,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (strings.isBangla) "কাজের নাম (উদা: ২টি চ্যাপ্টার নোট)" else "Task Title") },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = if (strings.isBangla) "প্রাধান্য স্তর:" else "Priority:",
                    style = MaterialTheme.typography.labelLarge
                )
                SegmentedTabRow(
                    options = listOf("1st Priority", "2nd Priority"),
                    selectedIndex = if (selectedRank == GoalPriorityRank.PRIMARY_MUST_DO) 0 else 1,
                    onSelect = { idx ->
                        selectedRank = if (idx == 0) {
                            GoalPriorityRank.PRIMARY_MUST_DO
                        } else {
                            GoalPriorityRank.SECONDARY_IMPORTANT
                        }
                    }
                )

                if (weeklyGoals.isNotEmpty()) {
                    Text(
                        text = if (strings.isBangla) "সাপ্তাহিক গোলের সাথে লিংক (ঐচ্ছিক):" else "Link to Weekly Goal (Optional):",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedGoalIndex = -1 }
                    ) {
                        RadioButton(
                            selected = selectedGoalIndex == -1,
                            onClick = { selectedGoalIndex = -1 }
                        )
                        Text(
                            text = if (strings.isBangla) "সাধারণ দৈনিক To-Do" else "General Daily To-Do",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    weeklyGoals.forEachIndexed { idx, wg ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedGoalIndex = idx }
                        ) {
                            RadioButton(
                                selected = selectedGoalIndex == idx,
                                onClick = { selectedGoalIndex = idx }
                            )
                            Text(
                                text = "${wg.periodLabel}: ${wg.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val err = validator.validateDailyTodoInput(
                        title = title,
                        isDateLocked = false,
                        isBangla = strings.isBangla
                    )
                    if (err != null) {
                        validationError = err
                    } else {
                        onConfirm(title, pickedGoal, selectedRank)
                    }
                }
            ) {
                Text(if (strings.isBangla) "যোগ করুন" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বাতিল" else "Cancel")
            }
        }
    )

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
    )
}

@Composable
private fun WeeklySheetGoalCard(
    goal: SmartGoal,
    logsForGoal: List<DailyProgressLog>,
    todayIso: String,
    onSelectDay: (SelectedDayForGoal) -> Unit
) {
    val strings = LocalAppStrings.current
    val dayState = rememberWeeklyGoalDayState(goal, logsForGoal, todayIso)
    val goalOnTarget = goal.isOnTarget
    val isPrimary = goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO

    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPillBadge(
                text = if (isPrimary) {
                    if (strings.isBangla) "🥇 ১ম প্রাধান্য" else "🥇 1st Priority"
                } else {
                    if (strings.isBangla) "🥈 ২য় প্রাধান্য" else "🥈 2nd Priority"
                },
                tone = if (isPrimary) PillTone.GOLD else PillTone.SLATE
            )
            StatusPillBadge(
                text = if (strings.isBangla) dayState.weekTimeline.compactHeaderBn else dayState.weekTimeline.compactHeaderEn,
                tone = PillTone.EMERALD
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = goal.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${formatGoalNum(goal.currentValue)} / ${formatGoalNum(goal.targetValue)} ${goal.unit} (${goal.formattedProgressPercent})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (goalOnTarget) ForestEmeraldDark else CrimsonDestructive
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        LinearProgressIndicator(
            progress = {
                if (goal.targetValue <= 0.0) 0f
                else (goal.currentValue.toFloat() / goal.targetValue.toFloat()).coerceIn(0f, 1f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = if (goalOnTarget) ForestEmerald else CrimsonDestructive,
            trackColor = WarmSurfaceContainer
        )

        if (goal.targetValue > 0.0 &&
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

        Spacer(modifier = Modifier.height(8.dp))
        CompactWeeklySevenDayBar(
            timeline = dayState.weekTimeline,
            daysOverride = dayState.displayDays,
            unitsByDateIso = dayState.unitsByDateInActiveWeek,
            onSelectDay = { slot -> onSelectDay(dayState.selectionFor(goal, slot)) }
        )
    }
}

@Composable
private fun WeeklySheetHabitCard(
    habit: Habit,
    todayDate: LocalDate,
    dayInitials: List<String>,
    onToggleDay: (Int) -> Unit,
    onToggleDate: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val pacePct = habit.paceConsistencyPercent(todayDate)
    val elapsedDays = habit.elapsedScheduledDaysCount(todayDate)
    val onTarget = pacePct >= 80
    val tierLabel = habitTierLabel(habit.tier, strings.isBangla)

    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$tierLabel • ${habit.title}",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (strings.isBangla) {
                        "নির্ধারিত বার: ${habit.formattedScheduledDays(isBangla = true)}"
                    } else {
                        "Scheduled: ${habit.formattedScheduledDays(isBangla = false)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = ForestEmeraldDark
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPillBadge(
                text = if (elapsedDays == 0) {
                    if (strings.isBangla) "আসন্ন (${habit.effectiveTargetDaysPerWeek}d)" else "Upcoming (${habit.effectiveTargetDaysPerWeek}d)"
                } else {
                    "${habit.completedCountThisWeek}/${habit.effectiveTargetDaysPerWeek}d ($pacePct%)"
                },
                tone = if (elapsedDays == 0) PillTone.OUTLINE else if (onTarget) PillTone.EMERALD else PillTone.CRIMSON
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        HabitWeekCirclesRow(
            habit = habit,
            dayInitials = dayInitials,
            activeFillColor = habitTierFillColor(habit.tier),
            onToggleDay = onToggleDay,
            onToggleDate = onToggleDate,
            todayDate = todayDate
        )
    }
}
