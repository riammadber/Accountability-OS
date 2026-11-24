package com.accountabilityos.app.feature.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.Habit
import com.accountabilityos.domain.model.HabitTier
import com.accountabilityos.domain.model.LifePriority

@Composable
fun HabitsScreen(
    state: AccountabilityUiState,
    onToggleHabitDay: (habitId: String, dayIndex: Int) -> Unit,
    onAddHabit: (title: String, tier: HabitTier, lifePriority: LifePriority, daysPerWeek: Int) -> Unit,
    onDeleteDefaultHabit: (String) -> Unit,
    onClearAllDefaults: () -> Unit
) {
    val strings = LocalAppStrings.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearDefaultsConfirm by remember { mutableStateOf(false) }

    val overallConsistency = remember(state.habits) {
        if (state.habits.isEmpty()) 0
        else state.habits.sumOf { it.weeklyConsistencyPercent } / state.habits.size
    }

    val dayInitials = remember(strings.isBangla) {
        if (strings.isBangla) listOf("শ", "র", "সো", "ম", "বু", "বৃ", "শু")
        else listOf("S", "M", "T", "W", "T", "F", "S")
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.habitTrackerTitle,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = strings.habitTrackerSubtitle,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                OutlinedButton(onClick = { showAddDialog = true }) {
                    Text(strings.addHabitBtn, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 2. Weekly Consistency Summary Strip
        item {
            AccountabilityCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = strings.weeklyConsistencyLabel,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "$overallConsistency%",
                            style = MaterialTheme.typography.headlineMedium,
                            color = ForestEmerald
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = ForestEmeraldSoft
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            dayInitials.forEach { d ->
                                Text(
                                    text = d,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = ForestEmeraldDark
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Render 3 Priority Tiers (Must Do -> Important -> Good to Do)
        HabitTier.entries.forEach { tier ->
            val tierHabits = state.habits.filter { it.tier == tier }
            item(key = "header_${tier.name}") {
                val dotColor = when (tier) {
                    HabitTier.FIRST_MUST_DO -> ForestEmerald
                    HabitTier.SECOND_IMPORTANT -> AntiqueGold
                    HabitTier.THIRD_GOOD_TO_DO -> WarmSlate
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = if (strings.isBangla) tier.titleBn else tier.titleEn,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = if (strings.isBangla) tier.subtitleBn else tier.subtitleEn,
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                }
            }

            items(tierHabits, key = { it.id }) { habit ->
                HabitRowCard(
                    habit = habit,
                    dayInitials = dayInitials,
                    onToggleDay = { dayIdx -> onToggleHabitDay(habit.id, dayIdx) },
                    onDeleteDefault = if (habit.isDefaultSeed) {
                        { onDeleteDefaultHabit(habit.id) }
                    } else {
                        null
                    }
                )
            }
        }

        if (state.hasDefaultHabits) {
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
                            "সব বাই-ডিফল্ট অভ্যাস মুছে ফেলুন"
                        } else {
                            "Clear All Default Habits"
                        },
                        color = CrimsonDestructive
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddHabitDialog(
            onDismiss = { showAddDialog = false },
            onSave = { title, tier, lp, days ->
                onAddHabit(title, tier, lp, days)
                showAddDialog = false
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
                        "বাই-ডিফল্ট অভ্যাস, গোল এবং টাস্কগুলো মুছে যাবে। আপনার নিজস্ব সেট করা অভ্যাস অক্ষত থাকবে।"
                    } else {
                        "Default sample habits, goals, and tasks will be removed. Your own items stay intact."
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
private fun HabitRowCard(
    habit: Habit,
    dayInitials: List<String>,
    onToggleDay: (Int) -> Unit,
    onDeleteDefault: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val activeFillColor = when (habit.tier) {
        HabitTier.FIRST_MUST_DO -> ForestEmerald
        HabitTier.SECOND_IMPORTANT -> AntiqueGold
        HabitTier.THIRD_GOOD_TO_DO -> WarmSlate
    }

    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = habit.title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            StatusPillBadge(
                text = if (habit.tier == HabitTier.FIRST_MUST_DO) {
                    "${habit.currentStreakDays}d streak"
                } else {
                    "${habit.completedCountThisWeek}/${habit.targetDaysPerWeek}d (${habit.weeklyConsistencyPercent}%)"
                },
                tone = when (habit.tier) {
                    HabitTier.FIRST_MUST_DO -> PillTone.EMERALD
                    HabitTier.SECOND_IMPORTANT -> PillTone.GOLD
                    HabitTier.THIRD_GOOD_TO_DO -> PillTone.SLATE
                }
            )
            if (onDeleteDefault != null) {
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onDeleteDefault,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete default habit",
                        tint = CrimsonDestructive,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            habit.completedDaysThisWeek.forEachIndexed { idx, done ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (done) activeFillColor else WarmAlabaster)
                            .border(
                                width = 1.dp,
                                color = if (done) activeFillColor else CardHairlineBorder,
                                shape = CircleShape
                            )
                            .clickable { onToggleDay(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (done) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text(
                                text = dayInitials.getOrElse(idx) { "" },
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSlate
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddHabitDialog(
    onDismiss: () -> Unit,
    onSave: (String, HabitTier, LifePriority, Int) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var selectedTier by remember { mutableStateOf(HabitTier.FIRST_MUST_DO) }
    var targetDays by remember { mutableIntStateOf(5) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (strings.isBangla) "নতুন অভ্যাস (Habit) যুক্ত করুন" else "Add New Habit")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (strings.isBangla) "অভ্যাসের নাম (উদা: সপ্তাহে ৪ দিন হাঁটা)"
                            else "Habit Name"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (strings.isBangla) "প্রাধান্য স্তর (Priority Tier):" else "Priority Tier:",
                    style = MaterialTheme.typography.labelLarge
                )
                HabitTier.entries.forEach { tier ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTier = tier }
                    ) {
                        RadioButton(
                            selected = selectedTier == tier,
                            onClick = { selectedTier = tier }
                        )
                        Text(
                            text = if (strings.isBangla) tier.titleBn else tier.titleEn,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Text(
                    text = if (strings.isBangla) {
                        "সপ্তাহে লক্ষ্য: $targetDays দিন"
                    } else {
                        "Target days/week: $targetDays"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = targetDays.toFloat(),
                    onValueChange = { targetDays = it.toInt().coerceIn(1, 7) },
                    valueRange = 1f..7f,
                    steps = 5
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    onSave(title, selectedTier, LifePriority.HEALTH_WELLBEING, targetDays)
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
}
