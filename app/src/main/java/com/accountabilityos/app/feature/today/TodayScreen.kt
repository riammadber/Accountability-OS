package com.accountabilityos.app.feature.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.*

@Composable
fun TodayScreen(
    state: AccountabilityUiState,
    onToggleLanguage: () -> Unit,
    onToggleTask: (String) -> Unit,
    onDeleteDefaultTask: (String) -> Unit,
    onClearAllDefaults: () -> Unit,
    onAddLinkedTask: (title: String, weeklyGoal: SmartGoal, rank: GoalPriorityRank) -> Unit,
    onAddScheduleSlot: (
        title: String,
        slotType: ScheduleSlotType,
        timeLabel: String,
        days: Set<RoutineDay>,
        weeklyGoal: SmartGoal,
        rank: GoalPriorityRank
    ) -> Unit,
    onDeleteDefaultSlot: (String) -> Unit,
    onLogSlotProgress: (
        slot: WeeklyScheduleSlot,
        completedUnits: Int,
        unitLabel: String,
        note: String,
        makeupForDateIso: String?
    ) -> Unit,
    onToggleMustDoHabitToday: (String) -> Unit,
    onShareTodayUpdate: () -> Unit
) {
    val strings = LocalAppStrings.current
    var selectedTopMode by remember { mutableIntStateOf(0) } // 0 = Today Execution, 1 = Weekly Schedule Sheet
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var showClearDefaultsConfirm by remember { mutableStateOf(false) }
    var activeSlotForLog by remember { mutableStateOf<WeeklyScheduleSlot?>(null) }

    val weeklyGoals = remember(state.goals) {
        state.goals.filter { it.horizon == GoalHorizon.WEEKLY }
    }
    val goalsById = remember(weeklyGoals) { weeklyGoals.associateBy { it.id } }
    val mustDoHabits = remember(state.habits) {
        state.habits.filter { it.tier == HabitTier.FIRST_MUST_DO }
    }
    val todayRoutineDay = remember {
        RoutineDay.fromIsoDayOfWeek(java.time.LocalDate.now().dayOfWeek.value)
    }
    val todaysScheduledSlots = remember(state.scheduleSlots, todayRoutineDay) {
        state.scheduleSlots.filter { todayRoutineDay in it.daysOfWeek }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Top Greeting + Month/Day Pill + Language Switch
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${strings.greetingPrefix},",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = state.user.fullName.substringBefore("(").trim(),
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPillBadge(
                        text = if (strings.isBangla) {
                            "মাস ${state.group.currentMonthIndexInCycle} • দিন ${state.group.currentDayOfMonth}"
                        } else {
                            "Month ${state.group.currentMonthIndexInCycle} • Day ${state.group.currentDayOfMonth}"
                        },
                        tone = PillTone.GOLD
                    )
                    IconButton(onClick = onToggleLanguage) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = "Switch Language",
                            tint = ForestEmerald
                        )
                    }
                }
            }
        }

        // 2. Hero 80% Accountability Threshold Card
        item {
            AccountabilityCard(topAccentColor = ForestEmerald) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularThresholdGauge(
                        percentage = state.scoreSummary.completionPercentage,
                        thresholdPercent = 80
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = strings.monthlyScoreTitle,
                            style = MaterialTheme.typography.titleLarge
                        )
                        StatusPillBadge(
                            text = if (state.scoreSummary.isPersonalFundSafe) {
                                strings.personalFundSafeBadge
                            } else {
                                strings.sadaqahRiskBadge
                            },
                            tone = if (state.scoreSummary.isPersonalFundSafe) {
                                PillTone.EMERALD
                            } else {
                                PillTone.TERRACOTTA
                            }
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "${state.scoreSummary.totalTasks}টি To-Do-এর মধ্যে ${state.scoreSummary.completedTasks}টি সম্পন্ন" +
                                    if (state.scoreSummary.tasksNeededFor80Percent > 0) {
                                        " (৮০% ছুঁতে আরও ${state.scoreSummary.tasksNeededFor80Percent}টি প্রয়োজন)"
                                    } else ""
                            } else {
                                "${state.scoreSummary.completedTasks} of ${state.scoreSummary.totalTasks} To-Dos completed"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        // 2.5 Mode Switcher: Today's Work vs Full Sat-Fri Routine Sheet
        item {
            SegmentedTabRow(
                options = if (strings.isBangla) {
                    listOf("আজকের কাজ ও আপডেট", "সাপ্তাহিক রুটিন শীট")
                } else {
                    listOf("Today's Execution", "Weekly Schedule")
                },
                selectedIndex = selectedTopMode,
                onSelect = { selectedTopMode = it }
            )
        }

        if (selectedTopMode == 1) {
            item {
                WeeklyScheduleBoard(
                    slots = state.scheduleSlots,
                    weeklyGoals = weeklyGoals,
                    progressLogs = state.dailyProgressLogs,
                    onOpenLogDialogForSlot = { slot -> activeSlotForLog = slot },
                    onAddScheduleSlot = onAddScheduleSlot,
                    onDeleteDefaultSlot = onDeleteDefaultSlot
                )
            }
        } else {
            // Today's Scheduled Routine Slots (Auto-pulled for today's day of week)
            if (todaysScheduledSlots.isNotEmpty()) {
                item {
                    Text(
                        text = if (strings.isBangla) {
                            "আজকের রুটিন স্লট (${todayRoutineDay.fullBn})"
                        } else {
                            "Today's Scheduled Slots (${todayRoutineDay.fullEn})"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                val todayIso = java.time.LocalDate.now().toString()
                items(todaysScheduledSlots, key = { "today_slot_${it.id}" }) { slot ->
                    val loggedToday = state.dailyProgressLogs
                        .filter { it.scheduleSlotId == slot.id && it.logDateIso == todayIso }
                        .sumOf { it.completedUnits }
                    ScheduleSlotCard(
                        slot = slot,
                        linkedGoal = goalsById[slot.weeklyGoalId],
                        todayLoggedUnits = loggedToday,
                        onLogProgress = { activeSlotForLog = slot },
                        onDeleteDefault = if (slot.isDefaultSeed) {
                            { onDeleteDefaultSlot(slot.id) }
                        } else {
                            null
                        }
                    )
                }
            }

        // 3. Today's Linked To-Dos Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.todaysLinkedTodosTitle,
                    style = MaterialTheme.typography.titleMedium
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${state.scoreSummary.completedTasks}/${state.scoreSummary.totalTasks}",
                        style = MaterialTheme.typography.labelLarge,
                        color = WarmSlate
                    )
                    FilledTonalButton(
                        onClick = { showAddTaskDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ForestEmeraldSoft,
                            contentColor = ForestEmeraldDark
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.addDailyTaskBtn, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Linked To-Do Cards
        items(state.dailyTasks, key = { it.id }) { task ->
            AccountabilityCard(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier.clickable { onToggleTask(task.id) }
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Checkbox(
                        checked = task.isCompleted,
                        onCheckedChange = { onToggleTask(task.id) },
                        colors = CheckboxDefaults.colors(checkedColor = ForestEmerald)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            textDecoration = if (task.isCompleted) {
                                TextDecoration.LineThrough
                            } else {
                                TextDecoration.None
                            },
                            color = if (task.isCompleted) WarmSlate else CharcoalInk
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPillBadge(
                                text = task.weeklyGoalTitle,
                                tone = if (task.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO) {
                                    PillTone.GOLD
                                } else {
                                    PillTone.SLATE
                                }
                            )
                            StatusPillBadge(
                                text = "${task.lifePriority.emoji} ${
                                    if (strings.isBangla) task.lifePriority.titleBn.substringBefore("(").trim()
                                    else task.lifePriority.titleEn
                                }",
                                tone = PillTone.OUTLINE
                            )
                        }
                    }

                    if (task.isDefaultSeed) {
                        IconButton(
                            onClick = { onDeleteDefaultTask(task.id) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete default task",
                                tint = CrimsonDestructive,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        if (state.hasDefaultTasks) {
            item {
                OutlinedButton(
                    onClick = { showClearDefaultsConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, CrimsonDestructive)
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
                            "সব বাই-ডিফল্ট উদাহরণ মুছে ফেলুন"
                        } else {
                            "Delete All Default Seed Items"
                        },
                        color = CrimsonDestructive
                    )
                }
            }
        }

        // 4. Quick Must-Do Habits Strip
        if (UnlockableFeature.HABIT_3_TIER_TRACKER in state.unlockedFeatures && mustDoHabits.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.dailyMustDoHabitsTitle,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val todayIdx = (java.time.LocalDate.now().dayOfWeek.value + 1) % 7
                        mustDoHabits.forEach { habit ->
                            val todayDone = habit.completedDaysThisWeek.getOrElse(todayIdx) { false }
                            Surface(
                                shape = CircleShape,
                                color = if (todayDone) ForestEmeraldSoft else PureCardWhite,
                                border = BorderStroke(
                                    1.dp,
                                    if (todayDone) ForestEmerald else CardHairlineBorder
                                ),
                                modifier = Modifier.clickable {
                                    onToggleMustDoHabitToday(habit.id)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (todayDone) {
                                            Icons.Outlined.CheckCircle
                                        } else {
                                            Icons.Outlined.RadioButtonUnchecked
                                        },
                                        contentDescription = null,
                                        tint = if (todayDone) ForestEmerald else WarmSlate,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = habit.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (todayDone) ForestEmeraldDark else CharcoalInk
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Share Daily Update CTA
        item {
            Spacer(modifier = Modifier.height(4.dp))
            EmeraldPrimaryButton(
                text = strings.shareTodayUpdateCta,
                leadingIcon = Icons.Outlined.Share,
                onClick = onShareTodayUpdate
            )
        }
        } // end else (selectedTopMode == 0)
    }

    activeSlotForLog?.let { slot ->
        DailyProgressLogDialog(
            slot = slot,
            linkedGoal = goalsById[slot.weeklyGoalId],
            onDismiss = { activeSlotForLog = null },
            onSaveLog = { units, unitLabel, note, makeupIso ->
                onLogSlotProgress(slot, units, unitLabel, note, makeupIso)
                activeSlotForLog = null
            }
        )
    }

    if (showAddTaskDialog) {
        AddLinkedDailyTaskDialog(
            weeklyGoals = weeklyGoals,
            onDismiss = { showAddTaskDialog = false },
            onConfirm = { title, goal, rank ->
                onAddLinkedTask(title, goal, rank)
                showAddTaskDialog = false
            }
        )
    }

    if (showClearDefaultsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDefaultsConfirm = false },
            title = {
                Text(
                    if (strings.isBangla) "সব ডিফল্ট আইটেম মুছবেন?" else "Delete All Default Items?"
                )
            },
            text = {
                Text(
                    if (strings.isBangla) {
                        "অ্যাপের বাই-ডিফল্ট গোল, অভ্যাস এবং টাস্কগুলো মুছে যাবে। আপনার নিজের তৈরি করা কোনো ডাটা মুছবে না।"
                    } else {
                        "All pre-loaded default goals, habits, and tasks will be removed. Your own items stay intact."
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
}

@Composable
private fun AddLinkedDailyTaskDialog(
    weeklyGoals: List<SmartGoal>,
    onDismiss: () -> Unit,
    onConfirm: (String, SmartGoal, GoalPriorityRank) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var selectedGoalIndex by remember { mutableIntStateOf(0) }
    var selectedRank by remember { mutableStateOf(GoalPriorityRank.PRIMARY_MUST_DO) }

    val activeGoal = weeklyGoals.getOrNull(selectedGoalIndex)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "নতুন Linked Daily To-Do" else "New Linked Daily To-Do"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (strings.isBangla) {
                        "মনে রাখবেন: প্রতিটি দৈনিক কাজ অবশ্যই একটি সাপ্তাহিক চেকপয়েন্টের সাথে যুক্ত হতে হবে।"
                    } else {
                        "Every Daily To-Do must link directly to a Weekly Target."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (strings.isBangla) "কাজের বিবরণ" else "Task Title") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (weeklyGoals.isNotEmpty()) {
                    Text(
                        text = if (strings.isBangla) "সাপ্তাহিক গোল নির্বাচন:" else "Link Weekly Goal:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    weeklyGoals.forEachIndexed { index, wg ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedGoalIndex = index }
                        ) {
                            RadioButton(
                                selected = selectedGoalIndex == index,
                                onClick = { selectedGoalIndex = index }
                            )
                            Text(
                                text = "${wg.periodLabel}: ${wg.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2
                            )
                        }
                    }
                }
                SegmentedTabRow(
                    options = listOf("Primary (Must)", "Secondary"),
                    selectedIndex = if (selectedRank == GoalPriorityRank.PRIMARY_MUST_DO) 0 else 1,
                    onSelect = { idx ->
                        selectedRank = if (idx == 0) {
                            GoalPriorityRank.PRIMARY_MUST_DO
                        } else {
                            GoalPriorityRank.SECONDARY_IMPORTANT
                        }
                    }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && activeGoal != null,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = { activeGoal?.let { onConfirm(title, it, selectedRank) } }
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
}
