package com.accountabilityos.app.feature.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.*
import java.text.NumberFormat
import java.util.Locale

@Composable
fun GoalsScreen(
    state: AccountabilityUiState,
    onAddGoalCascade: (
        title: String,
        unit: String,
        sixMonthTarget: Int,
        quarterTarget: Int,
        monthlyTarget: Int,
        weeklyTarget: Int,
        lifePriority: LifePriority,
        rank: GoalPriorityRank
    ) -> Unit,
    onLogWeeklyGoalProgress: (weeklyGoal: SmartGoal, completedUnits: Int, note: String) -> Unit,
    onDeleteDefaultGoal: (String) -> Unit,
    onDeleteDefaultLog: (String) -> Unit,
    onClearAllDefaults: () -> Unit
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
    var selectedHorizonIndex by remember { mutableIntStateOf(3) } // Default open on Weekly or switch freely
    var selectedPriorityFilter by remember { mutableStateOf<LifePriority?>(null) }
    var showSmartWizard by remember { mutableStateOf(false) }
    var showClearDefaultsConfirm by remember { mutableStateOf(false) }
    var activeWeeklyGoalForUpdate by remember { mutableStateOf<SmartGoal?>(null) }

    val activeHorizon = horizons[selectedHorizonIndex]
    val advancedHierarchyUnlocked =
        UnlockableFeature.ADVANCED_6M_HIERARCHY in state.unlockedFeatures

    val filteredGoals = remember(state.goals, activeHorizon, selectedPriorityFilter) {
        state.goals.filter { goal ->
            goal.horizon == activeHorizon &&
                (selectedPriorityFilter == null || goal.lifePriority == selectedPriorityFilter)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header + New Goal Cascade Button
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
                                "সাপ্তাহিক ট্যাবে অর্জন ইনপুট দিন • বাকি স্তর অটো-হিসাবকৃত"
                            } else {
                                "Input progress in Weekly tab • Other horizons auto-update"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = ForestEmeraldDark
                        )
                    }
                    FilledTonalButton(
                        onClick = { showSmartWizard = true },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ForestEmeraldSoft,
                            contentColor = ForestEmeraldDark
                        )
                    ) {
                        Text(strings.newSmartGoalBtn, fontWeight = FontWeight.SemiBold)
                    }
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

            // 3. Scrollable 6 Life Priority Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedPriorityFilter == null,
                        onClick = { selectedPriorityFilter = null },
                        label = { Text(if (strings.isBangla) "সব ক্ষেত্র" else "All") }
                    )
                    LifePriority.entries.forEach { lp ->
                        FilterChip(
                            selected = selectedPriorityFilter == lp,
                            onClick = {
                                selectedPriorityFilter =
                                    if (selectedPriorityFilter == lp) null else lp
                            },
                            label = {
                                Text(
                                    "${lp.emoji} ${
                                        if (strings.isBangla) lp.titleBn.substringBefore("(").trim()
                                        else lp.titleEn
                                    }"
                                )
                            }
                        )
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

                items(filteredGoals, key = { it.id }) { goal ->
                    val goalLogs = if (goal.horizon == GoalHorizon.WEEKLY) {
                        state.dailyProgressLogs.filter { it.weeklyGoalId == goal.id }
                    } else {
                        emptyList()
                    }
                    GoalProgressMonitorCard(
                        goal = goal,
                        dailyLogsForGoal = goalLogs,
                        onLogWeeklyProgress = if (goal.horizon == GoalHorizon.WEEKLY) {
                            { activeWeeklyGoalForUpdate = goal }
                        } else {
                            null
                        },
                        onDeleteDefaultLog = onDeleteDefaultLog,
                        onDeleteDefault = if (goal.isDefaultSeed) {
                            { onDeleteDefaultGoal(goal.id) }
                        } else {
                            null
                        }
                    )
                }

                if (filteredGoals.isEmpty()) {
                    item {
                        AccountabilityCard {
                            Text(
                                text = if (strings.isBangla) {
                                    "এই স্তরে এখনো কোনো গোল নেই। '+ নতুন SMART গোল' বাটনে ট্যাপ করে ৬ মাস, কোয়ার্টার, মাসিক ও সাপ্তাহিক লক্ষ্য একসাথে সেট করুন।"
                                } else {
                                    "No goals yet. Tap '+ New SMART Goal' to set 6-Month, Quarterly, Monthly & Weekly targets together."
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showSmartWizard = true },
            containerColor = ForestEmerald,
            contentColor = PureCardWhite,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "Add SMART Goal")
        }
    }

    if (showSmartWizard) {
        UnifiedGoalCascadeDialog(
            onDismiss = { showSmartWizard = false },
            onSaveCascade = { title, unit, m6, q, m, w, lp, rank ->
                onAddGoalCascade(title, unit, m6, q, m, w, lp, rank)
                showSmartWizard = false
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

    activeWeeklyGoalForUpdate?.let { weeklyGoal ->
        WeeklyGoalProgressDialog(
            weeklyGoal = weeklyGoal,
            onDismiss = { activeWeeklyGoalForUpdate = null },
            onSave = { units, note ->
                onLogWeeklyGoalProgress(weeklyGoal, units, note)
                activeWeeklyGoalForUpdate = null
            }
        )
    }
}

@Composable
private fun GoalProgressMonitorCard(
    goal: SmartGoal,
    dailyLogsForGoal: List<DailyProgressLog>,
    onLogWeeklyProgress: (() -> Unit)? = null,
    onDeleteDefaultLog: (String) -> Unit,
    onDeleteDefault: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val isPrimary = goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO
    var expandedLogs by remember { mutableStateOf(false) }

    AccountabilityCard(
        modifier = if (dailyLogsForGoal.isNotEmpty()) {
            Modifier.clickable { expandedLogs = !expandedLogs }
        } else {
            Modifier
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPillBadge(
                text = if (isPrimary) {
                    "🥇 ${if (strings.isBangla) goal.priorityRank.titleBn else goal.priorityRank.titleEn}"
                } else {
                    "🥈 ${if (strings.isBangla) goal.priorityRank.titleBn else goal.priorityRank.titleEn}"
                },
                tone = if (isPrimary) PillTone.GOLD else PillTone.SLATE
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StatusPillBadge(
                    text = "${goal.lifePriority.emoji} ${
                        if (strings.isBangla) goal.horizon.titleBn else goal.horizon.titleEn
                    }",
                    tone = PillTone.OUTLINE
                )
                if (onDeleteDefault != null) {
                    IconButton(
                        onClick = onDeleteDefault,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete default goal",
                            tint = CrimsonDestructive,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = goal.title,
            style = MaterialTheme.typography.titleLarge
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Clear answer to "আমি কতটুকু অর্জন করছি"
        Surface(
            color = WarmAlabaster,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "অর্জিত হয়েছে: ${formatNum(goal.currentValue)} / ${formatNum(goal.targetValue)} ${goal.unit}"
                        } else {
                            "Achieved: ${formatNum(goal.currentValue)} / ${formatNum(goal.targetValue)} ${goal.unit}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = CharcoalInk
                    )
                    StatusPillBadge(
                        text = goal.formattedProgressPercent,
                        tone = if (goal.progressPercent >= 80) PillTone.EMERALD else PillTone.GOLD
                    )
                }

                LinearProgressIndicator(
                    progress = {
                        if (goal.targetValue <= 0) 0f
                        else (goal.currentValue.toFloat() / goal.targetValue.toFloat()).coerceIn(0f, 1f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(CircleShape),
                    color = ForestEmerald,
                    trackColor = WarmSurfaceContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (onLogWeeklyProgress != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (strings.isBangla) {
                        "এই সপ্তাহে কতটুকু অর্জন করলেন?"
                    } else {
                        "How much did you achieve this week?"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = WarmSlate,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onLogWeeklyProgress,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    shape = CircleShape
                ) {
                    Text(
                        text = if (strings.isBangla) "+ অর্জন ইনপুট দিন" else "+ Log Achieved",
                        style = MaterialTheme.typography.labelLarge,
                        color = PureCardWhite
                    )
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = WarmSlate,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (strings.isBangla) {
                        "শুধুমাত্র দেখার জন্য (সাপ্তাহিক ইনপুট থেকে স্বয়ংক্রিয়ভাবে হিসাবকৃত)"
                    } else {
                        "Monitor only (auto-calculated from your Weekly inputs)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmSlate
                )
            }
        }

        if (dailyLogsForGoal.isNotEmpty() && expandedLogs) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ForestEmeraldSoft.copy(alpha = 0.4f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                dailyLogsForGoal.forEach { log ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "✓ +${formatNum(log.completedUnits)} ${log.unitLabel} (${log.logDateIso}) ${log.note}".trim(),
                            style = MaterialTheme.typography.labelMedium,
                            color = ForestEmeraldDark,
                            modifier = Modifier.weight(1f)
                        )
                        if (log.isDefaultSeed) {
                            IconButton(
                                onClick = { onDeleteDefaultLog(log.id) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete default log",
                                    tint = CrimsonDestructive,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnifiedGoalCascadeDialog(
    onDismiss: () -> Unit,
    onSaveCascade: (
        title: String,
        unit: String,
        sixMonthTarget: Int,
        quarterTarget: Int,
        monthlyTarget: Int,
        weeklyTarget: Int,
        lifePriority: LifePriority,
        rank: GoalPriorityRank
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var selectedUnitPreset by remember { mutableStateOf(GoalUnitPreset.ITEM) }

    // 4 completely independent target state variables!
    var sixMonthText by remember { mutableStateOf("") }
    var quarterText by remember { mutableStateOf("") }
    var monthlyText by remember { mutableStateOf("") }
    var weeklyText by remember { mutableStateOf("") }

    var lifePriority by remember { mutableStateOf(LifePriority.ACADEMIC_SKILL_CAREER) }
    var priorityRank by remember { mutableStateOf(GoalPriorityRank.PRIMARY_MUST_DO) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "নতুন গোল ও ৪-স্তরের লক্ষ্য নির্ধারণ"
                else "New Goal & 4-Horizon Targets"
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Shared Title (Same across all horizons)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (strings.isBangla) "গোলের নাম (উদা: LinkedIn Followers)"
                            else "Goal Title (e.g. LinkedIn Followers)"
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // 2. Shared Unit (Same across all horizons)
                Text(
                    text = if (strings.isBangla) "পরিমাপের একক (সব স্তরে একই থাকবে):" else "Unit:",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GoalUnitPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedUnitPreset == preset,
                            onClick = { selectedUnitPreset = preset },
                            label = {
                                Text(if (strings.isBangla) preset.unitBn else preset.unitEn)
                            }
                        )
                    }
                }

                // 3. Separate Target Inputs for 6-Month, Quarter, Month, and Week
                Text(
                    text = if (strings.isBangla) {
                        "প্রতিটি সময়ের জন্য আলাদা লক্ষ্য সংখ্যা লিখুন:"
                    } else {
                        "Set separate target numbers for each horizon:"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = ForestEmeraldDark
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = sixMonthText,
                        onValueChange = { v -> sixMonthText = v.filter { it.isDigit() } },
                        label = { Text(if (strings.isBangla) "৬ মাসের লক্ষ্য" else "6-Month") },
                        placeholder = { Text("10000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = quarterText,
                        onValueChange = { v -> quarterText = v.filter { it.isDigit() } },
                        label = { Text(if (strings.isBangla) "কোয়ার্টার লক্ষ্য" else "Quarter") },
                        placeholder = { Text("2500") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = monthlyText,
                        onValueChange = { v -> monthlyText = v.filter { it.isDigit() } },
                        label = { Text(if (strings.isBangla) "মাসিক লক্ষ্য" else "Monthly") },
                        placeholder = { Text("800") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = weeklyText,
                        onValueChange = { v -> weeklyText = v.filter { it.isDigit() } },
                        label = { Text(if (strings.isBangla) "সাপ্তাহিক লক্ষ্য" else "Weekly") },
                        placeholder = { Text("200") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // 4. Category & Priority
                Text(
                    text = if (strings.isBangla) "জীবনের ক্ষেত্র (Life Priority):" else "Life Priority:",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LifePriority.entries.forEach { lp ->
                        FilterChip(
                            selected = lifePriority == lp,
                            onClick = { lifePriority = lp },
                            label = { Text("${lp.emoji} ${lp.titleEn}") }
                        )
                    }
                }

                SegmentedTabRow(
                    options = listOf("1st Priority (Must)", "2nd Priority"),
                    selectedIndex = if (priorityRank == GoalPriorityRank.PRIMARY_MUST_DO) 0 else 1,
                    onSelect = { idx ->
                        priorityRank = if (idx == 0) {
                            GoalPriorityRank.PRIMARY_MUST_DO
                        } else {
                            GoalPriorityRank.SECONDARY_IMPORTANT
                        }
                    }
                )
            }
        },
        confirmButton = {
            val m6 = sixMonthText.toIntOrNull() ?: 0
            val q = quarterText.toIntOrNull() ?: 0
            val m = monthlyText.toIntOrNull() ?: 0
            val w = weeklyText.toIntOrNull() ?: 0
            val unitStr = if (strings.isBangla) selectedUnitPreset.unitBn else selectedUnitPreset.unitEn

            Button(
                enabled = title.isNotBlank() && m6 > 0 && q > 0 && m > 0 && w > 0,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    onSaveCascade(title, unitStr, m6, q, m, w, lifePriority, priorityRank)
                }
            ) {
                Text(if (strings.isBangla) "সব স্তরে সেভ করুন" else "Save All")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
private fun WeeklyGoalProgressDialog(
    weeklyGoal: SmartGoal,
    onDismiss: () -> Unit,
    onSave: (completedUnits: Int, note: String) -> Unit
) {
    val strings = LocalAppStrings.current
    var unitsText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "এই সপ্তাহে কতটুকু অর্জন করেছেন?"
                else "Weekly Progress Input"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = ForestEmeraldSoft,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = weeklyGoal.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = ForestEmeraldDark
                        )
                        Text(
                            text = "বর্তমান অর্জন: ${formatNum(weeklyGoal.currentValue)} / ${formatNum(weeklyGoal.targetValue)} ${weeklyGoal.unit} (${weeklyGoal.formattedProgressPercent})",
                            style = MaterialTheme.typography.labelMedium,
                            color = ForestEmeraldDark
                        )
                    }
                }

                OutlinedTextField(
                    value = unitsText,
                    onValueChange = { v -> unitsText = v.filter { it.isDigit() } },
                    label = {
                        Text(
                            if (strings.isBangla) "নতুন অর্জিত সংখ্যা (${weeklyGoal.unit})"
                            else "Newly Achieved (${weeklyGoal.unit})"
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = {
                        Text(if (strings.isBangla) "সংক্ষিপ্ত নোট (ঐচ্ছিক)" else "Note (Optional)")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val units = unitsText.toIntOrNull() ?: 0
            Button(
                enabled = units > 0,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = { onSave(units, note) }
            ) {
                Text(if (strings.isBangla) "সেভ করুন" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বাতিল" else "Cancel")
            }
        }
    )
}

private fun formatNum(value: Int): String =
    NumberFormat.getNumberInstance(Locale.US).format(value)
