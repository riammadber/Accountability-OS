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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.*

@Composable
fun GoalsScreen(
    state: AccountabilityUiState,
    onAddSmartGoal: (
        title: String,
        metric: String,
        targetValue: Int,
        horizon: GoalHorizon,
        lifePriority: LifePriority,
        rank: GoalPriorityRank,
        periodLabel: String,
        whyImportant: String,
        parentGoal: SmartGoal?
    ) -> Unit,
    onIncrementGoalProgress: (SmartGoal) -> Unit,
    onDeleteDefaultGoal: (String) -> Unit,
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
    var selectedHorizonIndex by remember { mutableIntStateOf(2) } // Default: Month
    var selectedPriorityFilter by remember { mutableStateOf<LifePriority?>(null) }
    var showSmartWizard by remember { mutableStateOf(false) }
    var showClearDefaultsConfirm by remember { mutableStateOf(false) }

    val activeHorizon = horizons[selectedHorizonIndex]
    val advancedHierarchyUnlocked =
        UnlockableFeature.ADVANCED_6M_HIERARCHY in state.unlockedFeatures

    val filteredGoals = remember(state.goals, activeHorizon, selectedPriorityFilter) {
        state.goals.filter { goal ->
            goal.horizon == activeHorizon &&
                (selectedPriorityFilter == null || goal.lifePriority == selectedPriorityFilter)
        }
    }

    val weeklyGoals = remember(state.goals) {
        state.goals.filter { it.horizon == GoalHorizon.WEEKLY }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header + New SMART Goal Button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.goalHierarchyTitle,
                        style = MaterialTheme.typography.headlineMedium
                    )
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

            // 2. Cascade Stepper Tabs (6-Month | Quarter | Month | Week)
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

            // Feature Gate Check for 6-Month / Quarterly Cascade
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
                                    "৬-মাস ও কোয়ার্টার প্ল্যানার বর্তমানে ম্যানেজার কর্তৃক লক করা আছে। মাসিক ও সাপ্তাহিক গোল ব্যবহার করুন।"
                                } else {
                                    "6-Month & Quarterly hierarchy is currently locked by the Group Manager."
                                },
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            } else {
                // Goal Cards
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
                    GoalHierarchyCard(
                        goal = goal,
                        childCheckpoints = if (goal.horizon == GoalHorizon.MONTHLY) {
                            weeklyGoals.filter { it.parentGoalId == goal.id }
                        } else {
                            emptyList()
                        },
                        onIncrementProgress = { onIncrementGoalProgress(goal) },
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
                                    "এই স্তরে এখনো কোনো SMART Goal যোগ করা হয়নি। '+ নতুন SMART গোল' বাটনে ট্যাপ করুন।"
                                } else {
                                    "No SMART goals added for this horizon yet. Tap '+ New SMART Goal'."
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
        SmartGoalWizardDialog(
            defaultHorizon = activeHorizon,
            existingGoals = state.goals,
            onDismiss = { showSmartWizard = false },
            onSave = { title, metric, target, horizon, lp, rank, period, why, parent ->
                onAddSmartGoal(title, metric, target, horizon, lp, rank, period, why, parent)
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
                        "বাই-ডিফল্ট গোল, অভ্যাস এবং টাস্কগুলো মুছে যাবে। আপনার নিজস্ব সেট করা গোল অক্ষত থাকবে।"
                    } else {
                        "Default sample goals, habits, and tasks will be deleted. Your own goals stay safe."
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
private fun GoalHierarchyCard(
    goal: SmartGoal,
    childCheckpoints: List<SmartGoal>,
    onIncrementProgress: () -> Unit,
    onDeleteDefault: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val isPrimary = goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO

    AccountabilityCard(
        modifier = Modifier.clickable { onIncrementProgress() }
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
                    text = "${goal.lifePriority.emoji} ${goal.periodLabel}",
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

        if (!goal.parentGoalTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "↳ ${goal.parentGoalTitle}",
                style = MaterialTheme.typography.bodyMedium,
                textDecoration = TextDecoration.Underline
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LinearProgressIndicator(
                progress = { goal.progressPercent / 100f },
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(CircleShape),
                color = ForestEmerald,
                trackColor = WarmSurfaceContainer
            )
            Text(
                text = "${goal.progressPercent}%",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (!isPrimary) {
                "${goal.measurableMetric} • ${strings.protectsPrimaryNote}"
            } else {
                goal.measurableMetric
            },
            style = MaterialTheme.typography.bodyMedium
        )

        if (childCheckpoints.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WarmAlabaster)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = strings.weeklyCheckpointsLabel,
                    style = MaterialTheme.typography.titleSmall
                )
                childCheckpoints.forEach { cp ->
                    val done = cp.progressPercent >= 100
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (done) {
                                Icons.Outlined.CheckCircle
                            } else {
                                Icons.Outlined.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = if (done) ForestEmerald else WarmSlate,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = cp.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CharcoalInk
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartGoalWizardDialog(
    defaultHorizon: GoalHorizon,
    existingGoals: List<SmartGoal>,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        metric: String,
        targetValue: Int,
        horizon: GoalHorizon,
        lifePriority: LifePriority,
        rank: GoalPriorityRank,
        periodLabel: String,
        whyImportant: String,
        parentGoal: SmartGoal?
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var metric by remember { mutableStateOf("") }
    var targetText by remember { mutableStateOf("100") }
    var whyImportant by remember { mutableStateOf("") }
    var horizon by remember { mutableStateOf(defaultHorizon) }
    var lifePriority by remember { mutableStateOf(LifePriority.ACADEMIC_SKILL_CAREER) }
    var priorityRank by remember { mutableStateOf(GoalPriorityRank.PRIMARY_MUST_DO) }

    val candidateParents = remember(existingGoals, horizon) {
        existingGoals.filter { it.horizon.orderIndex < horizon.orderIndex }
    }
    val selectedParent = candidateParents.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "SMART Goal ও আত্ম-জিজ্ঞাসা" else "SMART Goal Builder"
            )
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
                            "❌ 'পড়াশোনায় ভালো করতে হবে'\n✅ 'আগামী ৬ মাসে সিলেবাস শেষ করে ৫টি Model Test-এ ৮০%+ পাওয়া'"
                        } else {
                            "❌ 'Study harder'\n✅ 'Finish 5 Model Tests with ≥80% score in 6 months'"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = ForestEmeraldDark,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = whyImportant,
                    onValueChange = { whyImportant = it },
                    label = {
                        Text(
                            if (strings.isBangla) "কেন এই Goal গুরুত্বপূর্ণ? (Goal Feedback)"
                            else "Why is this goal truly important?"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (strings.isBangla) "Specific Goal শিরোনাম" else "Specific Goal Title"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = metric,
                    onValueChange = { metric = it },
                    label = {
                        Text(
                            if (strings.isBangla) "Measurable মাপকাঠি (উদা: ৪টি অধ্যায়)"
                            else "Measurable Target (e.g. 4 Chapters)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = targetText,
                    onValueChange = { v -> targetText = v.filter { it.isDigit() } },
                    label = {
                        Text(if (strings.isBangla) "সংখ্যাগত লক্ষ্য (Target)" else "Numeric Target")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = if (strings.isBangla) "Life Priority:" else "Life Priority:",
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
                    options = listOf("Primary (Must Do)", "Secondary"),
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
            Button(
                enabled = title.isNotBlank() && metric.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    onSave(
                        title,
                        metric,
                        targetText.toIntOrNull() ?: 100,
                        horizon,
                        lifePriority,
                        priorityRank,
                        if (horizon == GoalHorizon.MONTHLY) "চলতি মাস" else horizon.titleEn,
                        whyImportant,
                        selectedParent
                    )
                }
            ) {
                Text(if (strings.isBangla) "সংরক্ষণ" else "Save Goal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বাতিল" else "Cancel")
            }
        }
    )
}
