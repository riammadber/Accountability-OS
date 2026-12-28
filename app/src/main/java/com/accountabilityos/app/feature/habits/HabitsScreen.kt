package com.accountabilityos.app.feature.habits

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.GoalUnitPreset
import com.accountabilityos.domain.model.Habit
import com.accountabilityos.domain.model.HabitMeasurementMode
import com.accountabilityos.domain.model.HabitTier
import com.accountabilityos.domain.model.LifePriority
import com.accountabilityos.domain.model.RoutineDay
import com.accountabilityos.domain.model.UnlockableFeature
import com.accountabilityos.domain.usecase.DecimalInputHelper
import com.accountabilityos.domain.usecase.EvaluateGoalFlowProgressUseCase
import com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase

@Composable
fun HabitsScreen(
    state: AccountabilityUiState,
    onToggleHabitDay: (habitId: String, dayIndex: Int) -> Unit,
    onToggleHabitDate: (habitId: String, targetDateIso: String) -> Unit = { _, _ -> },
    onLogHabitUnits: (habitId: String, targetDateIso: String, units: Double) -> Unit = { _, _, _ -> },
    onAddHabit: (
        title: String,
        tier: HabitTier,
        lifePriority: LifePriority,
        scheduledDays: Set<RoutineDay>,
        measurementMode: HabitMeasurementMode,
        dailyTargetValue: Double,
        unit: String
    ) -> Unit,
    onEditHabit: (Habit) -> Unit = {},
    onSelfDeleteHabit: (String) -> Unit = {},
    onDeleteDefaultHabit: (String) -> Unit,
    onRequestHabitDeletion: (habitId: String, reason: String) -> Unit = { _, _ -> },
    onClearAllDefaults: () -> Unit
) {
    val strings = LocalAppStrings.current
    val habitsUnlocked = UnlockableFeature.HABIT_3_TIER_TRACKER in state.unlockedFeatures
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogInitialTier by remember { mutableStateOf<HabitTier?>(null) }
    var editingHabit by remember { mutableStateOf<Habit?>(null) }
    var measurableLogTarget by remember { mutableStateOf<Pair<Habit, String>?>(null) }
    var showClearDefaultsConfirm by remember { mutableStateOf(false) }
    var deleteOptionHabit by remember { mutableStateOf<Habit?>(null) }
    var managerApprovalNotice by remember { mutableStateOf<String?>(null) }

    val todayDate = state.todayDate
    val effectiveStartDate = remember(state.user, todayDate) {
        state.user.effectiveScoringStartDate(todayDate)
    }
    val habitSummary = state.goalFlowSummary.habitScore
    val countsByTier = remember(state.habits) {
        HabitTier.entries.associateWith { t -> state.habits.count { it.tier == t && !it.isDefaultSeed } }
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
        // 1. Header + Solid Add Habit Button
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
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        addDialogInitialTier = null
                        showAddDialog = true
                    },
                    enabled = habitsUnlocked,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestEmerald,
                        contentColor = PureCardWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(strings.addHabitBtn, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }

        if (!habitsUnlocked) {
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
                                "৩-স্তরের Habit Tracker ফিচারটি বর্তমানে ম্যানেজার কর্তৃক লক করা আছে।"
                            } else {
                                "3-Tier Habit Tracker is currently locked by the Group Manager."
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        } else {
        // 2. Weighted Habit Score Summary Card (Full-width 7-day strip + 3-column P1/P2/P3 grid)
        item {
            val todayIdx = remember(todayDate) { (todayDate.dayOfWeek.value + 1) % 7 }
            AccountabilityCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    text = if (strings.isBangla) {
                        "Habit Score (৫০% + ৪০% + ১০%)"
                    } else {
                        "Weighted Habit Score (50/40/10)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmSlate
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = DecimalInputHelper.formatPercentOneDecimal(habitSummary.weightedPercent),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = CharcoalInk
                    )
                    StatusPillBadge(
                        text = if (habitSummary.isOnTarget) "On Target" else "Below Target",
                        tone = if (habitSummary.isOnTarget) PillTone.EMERALD else PillTone.CRIMSON
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MintSurfaceTonal,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        dayInitials.forEachIndexed { idx, d ->
                            val isTodayDay = idx == todayIdx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isTodayDay) ForestEmerald else Color.Transparent)
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = d,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isTodayDay) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isTodayDay) PureCardWhite else WarmSlate
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = CardHairlineBorder)
                Spacer(modifier = Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (strings.isBangla) "P1 (৫০%)" else "P1 (50%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                        Text(
                            text = "${DecimalInputHelper.formatPercentOneDecimal(habitSummary.firstTierPercent)} · ${habitSummary.firstCount}/3",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalInk
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (strings.isBangla) "P2 (৪০%)" else "P2 (40%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                        Text(
                            text = "${DecimalInputHelper.formatPercentOneDecimal(habitSummary.secondTierPercent)} · ${habitSummary.secondCount}/3",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalInk
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (strings.isBangla) "P3 (১০%)" else "P3 (10%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                        Text(
                            text = "${DecimalInputHelper.formatPercentOneDecimal(habitSummary.thirdTierPercent)} · ${habitSummary.thirdCount}/3",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalInk
                        )
                    }
                }
            }
        }

        // 3. Grouped Priority Tier Cards (Must Do -> Important -> Good to Do) with per-tier '+' button
        items(HabitTier.entries, key = { "tier_card_${it.name}" }) { tier ->
            val tierHabits = state.habits.filter { it.tier == tier }
            val dotColor = when (tier) {
                HabitTier.FIRST_MUST_DO -> ForestEmerald
                HabitTier.SECOND_IMPORTANT -> AntiqueGold
                HabitTier.THIRD_GOOD_TO_DO -> WarmSlate
            }
            val canAddInTier = (countsByTier[tier] ?: 0) < tier.maxRecommended
            AccountabilityCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBangla) tier.titleBn else tier.titleEn,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalInk
                        )
                        Text(
                            text = if (strings.isBangla) tier.subtitleBn else tier.subtitleEn,
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmSlate
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (canAddInTier) ForestEmeraldSoft else MutedSlateSoft,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canAddInTier) {
                                addDialogInitialTier = tier
                                showAddDialog = true
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Add habit in tier",
                                tint = if (canAddInTier) ForestEmeraldDark else WarmSlate.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                tierHabits.forEach { habit ->
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = CardHairlineBorder)
                    Spacer(modifier = Modifier.height(12.dp))
                    HabitRowContent(
                        habit = habit,
                        todayDate = todayDate,
                        effectiveStartDate = effectiveStartDate,
                        dayInitials = dayInitials,
                        canSelfEditDelete = state.isSelfEditDeleteUnlocked,
                        hasPendingDeleteRequest = habit.id in state.pendingHabitDeletionIds,
                        onToggleDay = { dayIdx -> onToggleHabitDay(habit.id, dayIdx) },
                        onToggleDate = { dateIso -> onToggleHabitDate(habit.id, dateIso) },
                        onSelectMeasurableDate = { dateIso -> measurableLogTarget = habit to dateIso },
                        onDeleteDefault = if (habit.isDefaultSeed) {
                            { onDeleteDefaultHabit(habit.id) }
                        } else {
                            null
                        },
                        onLongPressRequestDelete = if (!habit.isDefaultSeed) {
                            { deleteOptionHabit = habit }
                        } else {
                            null
                        }
                    )
                }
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
    }

    if (showAddDialog) {
        AddHabitDialog(
            countsByTier = countsByTier,
            editingHabit = null,
            initialTier = addDialogInitialTier,
            onDismiss = {
                showAddDialog = false
                addDialogInitialTier = null
            },
            onSave = { title, tier, lp, pickedDays, mode, dailyTarget, unit ->
                onAddHabit(title, tier, lp, pickedDays, mode, dailyTarget, unit)
                showAddDialog = false
                addDialogInitialTier = null
            }
        )
    }

    editingHabit?.let { existing ->
        AddHabitDialog(
            countsByTier = countsByTier,
            editingHabit = existing,
            onDismiss = { editingHabit = null },
            onSave = { title, tier, lp, pickedDays, mode, dailyTarget, unit ->
                onEditHabit(
                    existing.copy(
                        title = title.trim(),
                        tier = tier,
                        lifePriority = lp,
                        scheduledDays = pickedDays,
                        targetDaysPerWeek = pickedDays.size,
                        measurementMode = mode,
                        dailyTargetValue = dailyTarget,
                        unit = unit
                    )
                )
                editingHabit = null
            }
        )
    }

    measurableLogTarget?.let { (habit, dateIso) ->
        val freshHabit = state.habits.firstOrNull { it.id == habit.id } ?: habit
        HabitDailyUnitsDialog(
            habit = freshHabit,
            dateIso = dateIso,
            onDismiss = { measurableLogTarget = null },
            onSaveUnits = { newUnits ->
                onLogHabitUnits(freshHabit.id, dateIso, newUnits)
                measurableLogTarget = null
            }
        )
    }

    deleteOptionHabit?.let { targetHabit ->
        var reason by remember(targetHabit.id) { mutableStateOf("") }
        val alreadyPending = targetHabit.id in state.pendingHabitDeletionIds
        val canSelfEditDelete = state.isSelfEditDeleteUnlocked
        AlertDialog(
            onDismissRequest = { deleteOptionHabit = null },
            title = {
                Text(
                    if (canSelfEditDelete) {
                        if (strings.isBangla) "অভ্যাস এডিট বা ডিলিট করুন" else "Edit or Delete Habit"
                    } else {
                        if (strings.isBangla) "অভ্যাস ডিলিট অপশন" else "Delete Habit Option"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = targetHabit.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (canSelfEditDelete) {
                        Text(
                            text = if (strings.isBangla) {
                                "🔓 বর্তমানে নিজে এডিট ও ডিলিট সুবিধা আনলক আছে। আপনি চাইলে অভ্যাসটি এডিট অথবা সরাসরি ডিলিট করতে পারবেন।"
                            } else {
                                "🔓 Self edit & delete is unlocked. You can edit or delete this habit directly."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = ForestEmeraldDark
                        )
                        OutlinedButton(
                            onClick = {
                                val h = targetHabit
                                deleteOptionHabit = null
                                editingHabit = h
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestEmeraldDark)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (strings.isBangla) "অভ্যাস এডিট করুন" else "Edit Habit", color = ForestEmeraldDark)
                        }
                    } else {
                        Text(
                            text = if (alreadyPending) {
                                if (strings.isBangla) {
                                    "এই অভ্যাসটি ডিলিট করার আবেদন ইতিমধ্যে ম্যানেজারের অনুমতির কাছে পাঠানো হয়েছে। ম্যানেজারের অনুমতির জন্য অপেক্ষা করুন।"
                                } else {
                                    "A deletion request for this habit is already pending Manager approval."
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
                            onSelfDeleteHabit(targetHabit.id)
                            deleteOptionHabit = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                    ) {
                        Text(if (strings.isBangla) "হ্যাঁ, ডিলিট করুন" else "Yes, Delete")
                    }
                } else if (!alreadyPending) {
                    Button(
                        onClick = {
                            onRequestHabitDeletion(targetHabit.id, reason)
                            deleteOptionHabit = null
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
                        onClick = { deleteOptionHabit = null },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
                    ) {
                        Text(if (strings.isBangla) "ঠিক আছে" else "OK")
                    }
                }
            },
            dismissButton = {
                if (canSelfEditDelete || !alreadyPending) {
                    TextButton(onClick = { deleteOptionHabit = null }) {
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

fun habitDayInitials(isBangla: Boolean): List<String> = RoutineDay.entries.map { day ->
    if (isBangla) {
        when (day) {
            RoutineDay.SATURDAY -> "শ"
            RoutineDay.SUNDAY -> "র"
            RoutineDay.MONDAY -> "সো"
            RoutineDay.TUESDAY -> "ম"
            RoutineDay.WEDNESDAY -> "বু"
            RoutineDay.THURSDAY -> "বৃ"
            RoutineDay.FRIDAY -> "শু"
        }
    } else {
        day.shortEn.take(2)
    }
}

fun habitTierFillColor(tier: HabitTier): Color = when (tier) {
    HabitTier.FIRST_MUST_DO -> ForestEmerald
    HabitTier.SECOND_IMPORTANT -> AntiqueGold
    HabitTier.THIRD_GOOD_TO_DO -> WarmSlate
}

@Composable
fun HabitWeekCirclesRow(
    habit: Habit,
    dayInitials: List<String>,
    activeFillColor: Color,
    onToggleDay: (Int) -> Unit,
    onToggleDate: ((String) -> Unit)? = null,
    onSelectMeasurableDate: ((String) -> Unit)? = null,
    todayDate: java.time.LocalDate = java.time.LocalDate.now()
) {
    val strings = LocalAppStrings.current
    val todayIdx = remember(todayDate) { (todayDate.dayOfWeek.value + 1) % 7 }
    val weekStartSat = remember(todayDate) { todayDate.minusDays(todayIdx.toLong()) }
    val yesterdayFridayIso = remember(todayDate) { todayDate.minusDays(1).toString() }
    val toggleDateHandler = onToggleDate
    val measurableHandler = onSelectMeasurableDate

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (todayIdx == 0 && RoutineDay.FRIDAY in habit.scheduledDays && (toggleDateHandler != null || measurableHandler != null)) {
            val fridayScore = habit.dailyScoreFraction(yesterdayFridayIso, weekStartSat.toString())
            val fridayDone = fridayScore >= 1.0 - 1e-9
            Surface(
                color = if (fridayDone) ForestEmeraldSoft else AntiqueGoldSoft,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        if (habit.isMeasurable && measurableHandler != null) {
                            measurableHandler(yesterdayFridayIso)
                        } else {
                            toggleDateHandler?.invoke(yesterdayFridayIso)
                        }
                    }
            ) {
                Text(
                    text = if (fridayDone) {
                        if (strings.isBangla) "✓ গতকাল (শুক্রবার) সম্পন্ন হয়েছে (গ্রেস-উইন্ডো খোলা)"
                        else "✓ Yesterday (Fri) completed (grace window open)"
                    } else {
                        if (strings.isBangla) "⏳ গতকাল (শুক্রবার) আপডেট বাকি — ট্যাপ করে আপডেট দিন"
                        else "⏳ Yesterday (Fri) pending — tap to update"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (fridayDone) ForestEmeraldDark else AntiqueGoldDark,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RoutineDay.entries.forEachIndexed { idx, routineDay ->
                val dayIso = weekStartSat.plusDays(idx.toLong()).toString()
                val fraction = habit.dailyScoreFraction(dayIso, weekStartSat.toString())
                val loggedUnits = habit.loggedUnitsOnDate(dayIso, weekStartSat.toString())
                val isFull = fraction >= 1.0 - 1e-9
                val isPartial = habit.isMeasurable && fraction > 0.0 && !isFull
                val done = isFull || (!habit.isMeasurable && habit.completedDaysThisWeek.getOrElse(idx) { false })
                val isScheduled = routineDay in habit.scheduledDays
                val isWithinGraceWindow = idx == todayIdx || (todayIdx > 0 && idx == todayIdx - 1)
                val canClick = isScheduled || done || isPartial
                val contentAlpha = if (isWithinGraceWindow || done || isPartial) 1f else 0.55f

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    done -> activeFillColor
                                    isPartial -> AntiqueGoldSoft
                                    isScheduled && isWithinGraceWindow -> WarmAlabaster
                                    else -> WarmAlabaster.copy(alpha = 0.35f)
                                }
                            )
                            .border(
                                width = if ((!done && isScheduled && isWithinGraceWindow) || isPartial) 1.6.dp else 1.dp,
                                color = when {
                                    done -> activeFillColor
                                    isPartial -> AntiqueGold
                                    idx == todayIdx && isScheduled -> ForestEmerald
                                    isScheduled && isWithinGraceWindow -> activeFillColor.copy(alpha = 0.7f)
                                    else -> CardHairlineBorder.copy(alpha = 0.35f)
                                },
                                shape = CircleShape
                            )
                            .clickable(enabled = canClick) {
                                if (habit.isMeasurable && measurableHandler != null) {
                                    measurableHandler(dayIso)
                                } else {
                                    onToggleDay(idx)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (habit.isMeasurable && (done || isPartial)) {
                            Text(
                                text = "${DecimalInputHelper.formatGoalNumber(loggedUnits)}/${DecimalInputHelper.formatGoalNumber(habit.dailyTargetValue)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.Bold,
                                color = if (done) Color.White else AntiqueGoldDark,
                                maxLines = 1
                            )
                        } else if (done) {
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
                                fontWeight = if (isScheduled && isWithinGraceWindow) FontWeight.Bold else FontWeight.Normal,
                                color = if (isScheduled) CharcoalInk.copy(alpha = contentAlpha) else WarmSlate.copy(alpha = 0.35f)
                            )
                        }
                    }
                    if (habit.isMeasurable) {
                        Text(
                            text = dayInitials.getOrElse(idx) { "" },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = WarmSlate
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HabitRowContent(
    habit: Habit,
    todayDate: java.time.LocalDate,
    effectiveStartDate: java.time.LocalDate? = null,
    dayInitials: List<String>,
    canSelfEditDelete: Boolean = false,
    hasPendingDeleteRequest: Boolean = false,
    onToggleDay: (Int) -> Unit,
    onToggleDate: (String) -> Unit,
    onSelectMeasurableDate: (String) -> Unit,
    onDeleteDefault: (() -> Unit)? = null,
    onLongPressRequestDelete: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val activeFillColor = habitTierFillColor(habit.tier)
    val pacePct = habit.paceConsistencyPercent(todayDate, effectiveStartDate)
    val elapsedDays = habit.elapsedScheduledDaysCount(todayDate, effectiveStartDate)
    val habitOnTarget = pacePct >= 80
    val targetLabel = habit.formattedTargetLabel(strings.isBangla)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onLongPressRequestDelete != null) {
                    Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = { onLongPressRequestDelete() }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = habit.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        if (targetLabel.isNotBlank()) {
                            append("🎯 $targetLabel • ")
                        }
                        append(
                            if (strings.isBangla) habit.formattedScheduledDays(isBangla = true)
                            else habit.formattedScheduledDays(isBangla = false)
                        )
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = ForestEmeraldDark
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPillBadge(
                text = if (elapsedDays == 0) {
                    if (strings.isBangla) "আসন্ন (${habit.effectiveTargetDaysPerWeek}d)" else "Upcoming (${habit.effectiveTargetDaysPerWeek}d)"
                } else if (habit.isMeasurable) {
                    "$pacePct% • 🔥${habit.currentStreakDays}d"
                } else if (habit.tier == HabitTier.FIRST_MUST_DO) {
                    "${habit.completedCountThisWeek}/${habit.effectiveTargetDaysPerWeek}d ($pacePct%) • 🔥${habit.currentStreakDays}d"
                } else {
                    "${habit.completedCountThisWeek}/${habit.effectiveTargetDaysPerWeek}d ($pacePct%)"
                },
                tone = if (elapsedDays == 0) PillTone.OUTLINE else if (habitOnTarget) PillTone.EMERALD else PillTone.CRIMSON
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

        if (hasPendingDeleteRequest) {
            Spacer(modifier = Modifier.height(6.dp))
            StatusPillBadge(
                text = if (strings.isBangla) "⏳ ডিলিট অনুমতির অপেক্ষায় (ম্যানেজার)" else "⏳ Pending Delete Approval",
                tone = PillTone.GOLD
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        HabitWeekCirclesRow(
            habit = habit,
            dayInitials = dayInitials,
            activeFillColor = activeFillColor,
            onToggleDay = onToggleDay,
            onToggleDate = onToggleDate,
            onSelectMeasurableDate = onSelectMeasurableDate,
            todayDate = todayDate
        )

        if (!habit.isDefaultSeed) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (canSelfEditDelete) {
                    if (strings.isBangla) "🔓 এডিট বা ডিলিট করতে কার্ডে চেপে ধরে রাখুন"
                    else "🔓 Long-press card to edit or delete"
                } else {
                    if (strings.isBangla) "ডিলিট আবেদনের জন্য কার্ডে চেপে ধরে রাখুন"
                    else "Long-press card to request deletion"
                },
                style = MaterialTheme.typography.labelSmall,
                color = WarmSlate.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
fun HabitDailyUnitsDialog(
    habit: Habit,
    dateIso: String,
    onDismiss: () -> Unit,
    onSaveUnits: (Double) -> Unit
) {
    val strings = LocalAppStrings.current
    val existing = habit.loggedUnitsOnDate(dateIso)
    var inputText by remember(habit.id, dateIso) {
        mutableStateOf(if (existing > 0.0) DecimalInputHelper.formatEditableNumber(existing) else "")
    }
    val unitLabel = habit.unit.ifBlank { if (strings.isBangla) "টি" else "units" }
    val targetFmt = DecimalInputHelper.formatGoalNumber(habit.dailyTargetValue)
    val parsed = DecimalInputHelper.parseDecimalOrNull(inputText) ?: 0.0
    val previewPct = if (habit.dailyTargetValue > 0.0) {
        kotlin.math.round(((parsed / habit.dailyTargetValue).coerceIn(0.0, 1.0)) * 100.0).toInt()
    } else 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "${habit.title} ($dateIso)" else "${habit.title} ($dateIso)",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = if (previewPct >= 80) ForestEmeraldSoft else AntiqueGoldSoft,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "দৈনিক লক্ষ্য: $targetFmt $unitLabel • আজকের স্কোর: $previewPct%"
                        } else {
                            "Daily Target: $targetFmt $unitLabel • Score: $previewPct%"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (previewPct >= 80) ForestEmeraldDark else AntiqueGoldDark,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                // Quick 1-tap shortcuts (+1 | Full | Reset 0)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val next = DecimalInputHelper.roundTo2((parsed + 1.0).coerceAtMost(habit.dailyTargetValue))
                            inputText = DecimalInputHelper.formatEditableNumber(next)
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text("+1", fontWeight = FontWeight.Bold, color = ForestEmeraldDark)
                    }
                    Button(
                        onClick = {
                            onSaveUnits(habit.dailyTargetValue)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                        modifier = Modifier.weight(1.4f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(if (strings.isBangla) "পূর্ণ ($targetFmt)" else "Full ($targetFmt)", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onSaveUnits(0.0) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(if (strings.isBangla) "০" else "0", color = CrimsonDestructive)
                    }
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = DecimalInputHelper.sanitizeDecimalInput(it) },
                    label = {
                        Text(
                            if (strings.isBangla) "আজকে কতটুকু করেছেন ($unitLabel)?"
                            else "Completed today ($unitLabel)"
                        )
                    },
                    placeholder = { Text(targetFmt) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = { onSaveUnits(parsed.coerceAtLeast(0.0)) }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddHabitDialog(
    countsByTier: Map<HabitTier, Int>,
    editingHabit: Habit? = null,
    initialTier: HabitTier? = null,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        tier: HabitTier,
        sector: LifePriority,
        days: Set<RoutineDay>,
        mode: HabitMeasurementMode,
        dailyTarget: Double,
        unit: String
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember(editingHabit?.id) { mutableStateOf(editingHabit?.title.orEmpty()) }
    var selectedTier by remember(countsByTier, editingHabit?.id, initialTier) {
        mutableStateOf(
            editingHabit?.tier
                ?: initialTier
                ?: HabitTier.entries.firstOrNull { (countsByTier[it] ?: 0) < it.maxRecommended }
                ?: HabitTier.FIRST_MUST_DO
        )
    }
    var selectedSector by remember(editingHabit?.id) { mutableStateOf(editingHabit?.lifePriority ?: LifePriority.HEALTH) }
    var selectedDays by remember(editingHabit?.id) { mutableStateOf(editingHabit?.scheduledDays ?: emptySet()) }
    var measurementMode by remember(editingHabit?.id) {
        mutableStateOf(editingHabit?.measurementMode ?: HabitMeasurementMode.CHECKBOX)
    }
    var dailyTargetText by remember(editingHabit?.id) {
        mutableStateOf(
            if (editingHabit?.isMeasurable == true) DecimalInputHelper.formatEditableNumber(editingHabit.dailyTargetValue)
            else ""
        )
    }
    val initialPreset = remember(editingHabit?.id) {
        GoalUnitPreset.entries.firstOrNull {
            it.unitBn.equals(editingHabit?.unit, ignoreCase = true) ||
                it.unitEn.equals(editingHabit?.unit, ignoreCase = true)
        }
    }
    var isCustomUnit by remember(editingHabit?.id) {
        mutableStateOf(editingHabit?.isMeasurable == true && initialPreset == null && !editingHabit.unit.isBlank())
    }
    var selectedUnitPreset by remember(editingHabit?.id) { mutableStateOf(initialPreset ?: GoalUnitPreset.WAQT) }
    var customUnitText by remember(editingHabit?.id) { mutableStateOf(if (isCustomUnit) editingHabit?.unit.orEmpty() else "") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val validator = remember { ValidateGoalAndHabitRulesUseCase() }
    val selectedTierCount = countsByTier[selectedTier] ?: 0
    val tierFull = editingHabit == null && selectedTierCount >= selectedTier.maxRecommended
    val allSelected = selectedDays.size == RoutineDay.entries.size

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = {
            Text(
                if (editingHabit != null) {
                    if (strings.isBangla) "অভ্যাস এডিট করুন" else "Edit Habit"
                } else {
                    if (strings.isBangla) "নতুন অভ্যাস (Habit) যুক্ত করুন" else "Add New Habit"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Measurement Mode Toggle (Simple Checkbox vs Goal-Style Measurable Partial Marking!)
                Text(
                    text = if (strings.isBangla) "মার্কিং ধরন (হ্যাবিট ৩০ মার্ক):" else "Marking Mode (30 Habit Marks):",
                    style = MaterialTheme.typography.labelLarge
                )
                SegmentedTabRow(
                    options = listOf(
                        if (strings.isBangla) "সাধারণ টিক (হ্যাঁ/না)" else "Simple Check",
                        if (strings.isBangla) "সংখ্যাভিত্তিক (গোলের মতো)" else "Measurable"
                    ),
                    selectedIndex = if (measurementMode == HabitMeasurementMode.CHECKBOX) 0 else 1,
                    onSelect = { idx ->
                        measurementMode = if (idx == 0) HabitMeasurementMode.CHECKBOX else HabitMeasurementMode.MEASURABLE
                    }
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (measurementMode == HabitMeasurementMode.MEASURABLE) {
                                if (strings.isBangla) "অভ্যাসের নাম (উদা: ৫ ওয়াক্ত নামাজ / ১০ পৃষ্ঠা পড়া)"
                                else "Habit Name (e.g. 5 Waqt Salah / Read 10 Pages)"
                            } else {
                                if (strings.isBangla) "অভ্যাসের নাম (উদা: সকালে হাঁটা / কুরআন পড়া)"
                                else "Habit Name"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (measurementMode == HabitMeasurementMode.MEASURABLE) {
                    OutlinedTextField(
                        value = dailyTargetText,
                        onValueChange = { dailyTargetText = DecimalInputHelper.sanitizeDecimalInput(it) },
                        label = {
                            Text(
                                if (strings.isBangla) "দৈনিক লক্ষ্য সংখ্যা (উদা: ৫, ১০, ৩০)"
                                else "Daily Target (e.g. 5, 10, 30)"
                            )
                        },
                        placeholder = { Text("5") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = if (strings.isBangla) "পরিমাপের একক (গোলের মতোই):" else "Unit (Same as Goals):",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = isCustomUnit,
                            onClick = { isCustomUnit = true },
                            label = { Text(if (strings.isBangla) "কাস্টম" else "Custom") }
                        )
                        GoalUnitPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = !isCustomUnit && selectedUnitPreset == preset,
                                onClick = {
                                    isCustomUnit = false
                                    selectedUnitPreset = preset
                                },
                                label = { Text(if (strings.isBangla) preset.unitBn else preset.unitEn) }
                            )
                        }
                    }
                    if (isCustomUnit) {
                        OutlinedTextField(
                            value = customUnitText,
                            onValueChange = { customUnitText = it },
                            label = {
                                Text(if (strings.isBangla) "কাস্টম একক (উদা: রাকাত, সূরা, কিমি)" else "Custom Unit")
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Text(
                    text = if (strings.isBangla) "প্রাধান্য স্তর (৫০% / ৪০% / ১০%):" else "Priority Tier (50% / 40% / 10%):",
                    style = MaterialTheme.typography.labelLarge
                )
                HabitTier.entries.forEach { tier ->
                    val count = countsByTier[tier] ?: 0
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
                            text = "${if (strings.isBangla) tier.titleBn else tier.titleEn} (${count}/${tier.maxRecommended})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (editingHabit == null && count >= tier.maxRecommended) WarmSlate else CharcoalInk
                        )
                    }
                }
                if (tierFull) {
                    Text(
                        text = if (strings.isBangla) "এই প্রাধান্য স্তরে সর্বোচ্চ ৩টি অভ্যাস পূরণ হয়ে গেছে।" else "Max 3 habits reached in this tier.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrimsonDestructive
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (strings.isBangla) "সপ্তাহের কোন কোন বার? (${selectedDays.size} দিন)" else "Days of Week (${selectedDays.size}d)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (allSelected) ForestEmerald else ForestEmeraldSoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                selectedDays = if (allSelected) emptySet() else RoutineDay.entries.toSet()
                            }
                    ) {
                        Text(
                            text = if (allSelected) {
                                if (strings.isBangla) "সব বাদ" else "Clear"
                            } else {
                                if (strings.isBangla) "প্রতিদিন (৭)" else "Every Day"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (allSelected) Color.White else ForestEmeraldDark,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RoutineDay.entries.forEach { day ->
                        val picked = day in selectedDays
                        FilterChip(
                            selected = picked,
                            onClick = {
                                selectedDays = if (picked) selectedDays - day else selectedDays + day
                            },
                            label = {
                                Text(
                                    text = if (strings.isBangla) day.shortBn else day.shortEn,
                                    fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }

                Text(
                    text = if (strings.isBangla) "জীবনের খাত (Sector):" else "Life Sector:",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LifePriority.entries.forEach { sector ->
                        val picked = selectedSector == sector
                        FilterChip(
                            selected = picked,
                            onClick = { selectedSector = sector },
                            label = {
                                Text(
                                    text = "${sector.emoji} ${if (strings.isBangla) sector.titleBn else sector.titleEn}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val parsedTarget = DecimalInputHelper.parseDecimalOrNull(dailyTargetText)
                    val resolvedUnit = if (isCustomUnit) {
                        customUnitText.trim()
                    } else if (strings.isBangla) {
                        selectedUnitPreset.unitBn
                    } else {
                        selectedUnitPreset.unitEn
                    }
                    val err = validator.validateHabitDialogInput(
                        title = title,
                        tier = selectedTier,
                        tierCount = selectedTierCount,
                        selectedDays = selectedDays,
                        isBangla = strings.isBangla,
                        measurementMode = measurementMode,
                        parsedDailyTarget = if (measurementMode == HabitMeasurementMode.MEASURABLE) parsedTarget else 1.0,
                        isCustomUnit = isCustomUnit,
                        customUnitText = customUnitText,
                        isEditingExisting = editingHabit != null
                    )
                    if (err != null) {
                        validationError = err
                    } else {
                        onSave(
                            title,
                            selectedTier,
                            selectedSector,
                            selectedDays,
                            measurementMode,
                            if (measurementMode == HabitMeasurementMode.MEASURABLE) parsedTarget!! else 1.0,
                            if (measurementMode == HabitMeasurementMode.MEASURABLE) resolvedUnit else ""
                        )
                    }
                }
            ) {
                Text(
                    if (editingHabit != null) {
                        if (strings.isBangla) "আপডেট" else "Update"
                    } else {
                        if (strings.isBangla) "যোগ করুন" else "Add"
                    }
                )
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
