package com.accountabilityos.app.feature.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.domain.model.*
import java.time.LocalDate

@Composable
fun WeeklyScheduleBoard(
    slots: List<WeeklyScheduleSlot>,
    weeklyGoals: List<SmartGoal>,
    progressLogs: List<DailyProgressLog>,
    onOpenLogDialogForSlot: (WeeklyScheduleSlot) -> Unit,
    onAddScheduleSlot: (
        title: String,
        slotType: ScheduleSlotType,
        timeLabel: String,
        days: Set<RoutineDay>,
        weeklyGoal: SmartGoal,
        rank: GoalPriorityRank
    ) -> Unit,
    onDeleteDefaultSlot: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val todayRoutineDay = remember {
        RoutineDay.fromIsoDayOfWeek(LocalDate.now().dayOfWeek.value)
    }
    var selectedDay by remember { mutableStateOf(todayRoutineDay) }
    var isGridTableView by remember { mutableStateOf(false) }
    var showAddSlotDialog by remember { mutableStateOf(false) }

    val goalsById = remember(weeklyGoals) { weeklyGoals.associateBy { it.id } }
    val daySlots = remember(slots, selectedDay) {
        slots.filter { selectedDay in it.daysOfWeek }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Header Row: Routine Title + Grid/Timeline Switch + Add Slot
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (strings.isBangla) "সাপ্তাহিক রুটিন শীট" else "Weekly Routine Sheet",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = if (strings.isBangla) {
                        "শনিবার – শুক্রবার • উইকলি গোল অটো-লকড 🔒"
                    } else {
                        "Sat – Fri Schedule • Auto-Rolls Up 🔒"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = WarmSlate
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { isGridTableView = !isGridTableView },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (isGridTableView) {
                            Icons.Outlined.ViewAgenda
                        } else {
                            Icons.Outlined.GridOn
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isGridTableView) {
                            if (strings.isBangla) "টাইমলাইন" else "Timeline"
                        } else {
                            if (strings.isBangla) "টেবিল শীট" else "7d Sheet"
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                FilledTonalButton(
                    onClick = { showAddSlotDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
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
                    Text(
                        text = if (strings.isBangla) "স্লট" else "Slot",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (isGridTableView) {
            // Excel-Style 7-Day Horizontal Sheet Grid (Saturday -> Friday)
            SevenDaySpreadsheetGrid(
                slots = slots,
                onTapSlot = onOpenLogDialogForSlot
            )
        } else {
            // 7-Day Pill Strip (Sat .. Fri)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RoutineDay.entries.forEach { day ->
                    val isSelected = day == selectedDay
                    val hasSlot = slots.any { day in it.daysOfWeek }
                    Surface(
                        shape = CircleShape,
                        color = if (isSelected) ForestEmerald else PureCardWhite,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) ForestEmerald else CardHairlineBorder
                        ),
                        modifier = Modifier.clickable { selectedDay = day }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (strings.isBangla) day.shortBn else day.shortEn,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) Color.White else CharcoalInk,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                            if (hasSlot) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) AntiqueGoldSoft else ForestEmerald)
                                )
                            }
                        }
                    }
                }
            }

            if (daySlots.isEmpty()) {
                AccountabilityCard {
                    Text(
                        text = if (strings.isBangla) {
                            "${selectedDay.fullBn}-এ এখনো কোনো রুটিন স্লট নেই। '+ স্লট' বাটনে ট্যাপ করে যোগ করুন।"
                        } else {
                            "No routine slots scheduled for ${selectedDay.fullEn}. Tap '+ Slot' to add."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                daySlots.forEach { slot ->
                    val linkedGoal = goalsById[slot.weeklyGoalId]
                    val todayIso = LocalDate.now().toString()
                    val todayLoggedUnits = progressLogs
                        .filter { it.scheduleSlotId == slot.id && it.logDateIso == todayIso }
                        .sumOf { it.completedUnits }

                    ScheduleSlotCard(
                        slot = slot,
                        linkedGoal = linkedGoal,
                        todayLoggedUnits = todayLoggedUnits,
                        onLogProgress = { onOpenLogDialogForSlot(slot) },
                        onDeleteDefault = if (slot.isDefaultSeed) {
                            { onDeleteDefaultSlot(slot.id) }
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    if (showAddSlotDialog) {
        AddScheduleSlotDialog(
            weeklyGoals = weeklyGoals,
            defaultDay = selectedDay,
            onDismiss = { showAddSlotDialog = false },
            onSave = { title, type, time, days, goal, rank ->
                onAddScheduleSlot(title, type, time, days, goal, rank)
                showAddSlotDialog = false
            }
        )
    }
}

@Composable
fun ScheduleSlotCard(
    slot: WeeklyScheduleSlot,
    linkedGoal: SmartGoal?,
    todayLoggedUnits: Int,
    onLogProgress: () -> Unit,
    onDeleteDefault: (() -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val daysSummary = slot.daysOfWeek
        .sortedBy { it.orderIndex }
        .joinToString(" • ") { if (strings.isBangla) it.shortBn else it.shortEn }

    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPillBadge(
                text = "⏰ ${slot.timeLabel}",
                tone = when (slot.slotType) {
                    ScheduleSlotType.FIXED_TIME -> PillTone.EMERALD
                    ScheduleSlotType.ANYTIME_FLEXIBLE -> PillTone.GOLD
                    ScheduleSlotType.CONDITIONAL_OR_GAP -> PillTone.SLATE
                }
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPillBadge(text = daysSummary, tone = PillTone.OUTLINE)
                if (onDeleteDefault != null) {
                    IconButton(
                        onClick = onDeleteDefault,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete default slot",
                            tint = CrimsonDestructive,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = slot.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(4.dp))
        val goalProgressText = if (linkedGoal != null) {
            "🎯 ${linkedGoal.title} • 🔒 অটো: ${linkedGoal.currentValue}/${linkedGoal.targetValue} ${linkedGoal.unit} (${linkedGoal.progressPercent}%)"
        } else {
            "🎯 ${slot.weeklyGoalTitle}"
        }
        Text(
            text = goalProgressText,
            style = MaterialTheme.typography.bodyMedium,
            color = ForestEmeraldDark
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (todayLoggedUnits > 0) {
                StatusPillBadge(
                    text = if (strings.isBangla) {
                        "✓ আজ +$todayLoggedUnits ${linkedGoal?.unit ?: ""} সম্পন্ন"
                    } else {
                        "✓ Logged +$todayLoggedUnits today"
                    },
                    tone = PillTone.EMERALD
                )
            } else {
                Text(
                    text = if (strings.isBangla) "আজকের আপডেট বাকি" else "Pending today's log",
                    style = MaterialTheme.typography.labelMedium,
                    color = WarmSlate
                )
            }

            Button(
                onClick = onLogProgress,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                shape = CircleShape
            ) {
                Text(
                    text = if (strings.isBangla) "+ ডেইলি আপডেট" else "+ Log Update",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun SevenDaySpreadsheetGrid(
    slots: List<WeeklyScheduleSlot>,
    onTapSlot: (WeeklyScheduleSlot) -> Unit
) {
    val strings = LocalAppStrings.current
    AccountabilityCard(contentPadding = PaddingValues(10.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RoutineDay.entries.forEach { day ->
                val colSlots = slots.filter { day in it.daysOfWeek }
                Column(
                    modifier = Modifier
                        .width(150.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(WarmAlabaster)
                        .border(1.dp, CardHairlineBorder, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ForestEmerald)
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (strings.isBangla) day.fullBn else day.fullEn,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (colSlots.isEmpty()) {
                        Text(
                            text = "—",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        colSlots.forEach { slot ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = PureCardWhite,
                                border = BorderStroke(1.dp, CardHairlineBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onTapSlot(slot) }
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        text = slot.timeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ForestEmeraldDark,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = slot.title,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyProgressLogDialog(
    slot: WeeklyScheduleSlot,
    linkedGoal: SmartGoal?,
    onDismiss: () -> Unit,
    onSaveLog: (
        completedUnits: Int,
        unitLabel: String,
        note: String,
        makeupForDateIso: String?
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var unitsText by remember { mutableStateOf("1") }
    var note by remember { mutableStateOf("") }
    var makeupOffsetDays by remember { mutableIntStateOf(0) } // 0 = Today, 1 = Yesterday, 2 = 2 days ago

    val unitLabel = linkedGoal?.unit ?: "চ্যাপ্টার"
    val today = LocalDate.now()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "ডেইলি কাজের আপডেট লগ" else "Log Daily Execution"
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
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "📌 ${slot.title} (${slot.timeLabel})",
                            style = MaterialTheme.typography.titleSmall,
                            color = ForestEmeraldDark
                        )
                        if (linkedGoal != null) {
                            Text(
                                text = "লিংকড উইকলি টার্গেট: ${linkedGoal.title} (${linkedGoal.currentValue}/${linkedGoal.targetValue} $unitLabel)",
                                style = MaterialTheme.typography.labelMedium,
                                color = ForestEmeraldDark
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = unitsText,
                    onValueChange = { v -> unitsText = v.filter { it.isDigit() } },
                    label = {
                        Text(
                            if (strings.isBangla) "আজ কতটুকু সম্পন্ন হলো? ($unitLabel)"
                            else "Completed Today ($unitLabel)"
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
                        Text(
                            if (strings.isBangla) "সংক্ষিপ্ত নোট (উদা: ১ম চ্যাপ্টার কমপ্লিট)"
                            else "Progress Note (e.g. Chapter 1 complete)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = if (strings.isBangla) {
                        "কাজের দিন নির্বাচন (৪৮ ঘণ্টার গ্যাপ মেকআপ অনুমোদিত):"
                    } else {
                        "Execution Date (48h gap makeup allowed):"
                    },
                    style = MaterialTheme.typography.labelLarge
                )

                SegmentedTabRow(
                    options = if (strings.isBangla) {
                        listOf("আজকে", "গতকাল মেকআপ", "পরশু মেকআপ")
                    } else {
                        listOf("Today", "Yesterday", "2d Ago")
                    },
                    selectedIndex = makeupOffsetDays,
                    onSelect = { makeupOffsetDays = it }
                )
            }
        },
        confirmButton = {
            val parsedUnits = unitsText.toIntOrNull() ?: 0
            Button(
                enabled = parsedUnits > 0,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val makeupIso = if (makeupOffsetDays == 0) {
                        null
                    } else {
                        today.minusDays(makeupOffsetDays.toLong()).toString()
                    }
                    onSaveLog(parsedUnits, unitLabel, note, makeupIso)
                }
            ) {
                Text(
                    if (strings.isBangla) "সেভ ও অটো-আপডেট করুন" else "Save & Auto-Update"
                )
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
private fun AddScheduleSlotDialog(
    weeklyGoals: List<SmartGoal>,
    defaultDay: RoutineDay,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        slotType: ScheduleSlotType,
        timeLabel: String,
        days: Set<RoutineDay>,
        weeklyGoal: SmartGoal,
        rank: GoalPriorityRank
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var timeLabel by remember { mutableStateOf("8:00 AM - 9:00 AM") }
    var slotType by remember { mutableStateOf(ScheduleSlotType.FIXED_TIME) }
    var selectedDays by remember { mutableStateOf(setOf(defaultDay)) }
    var selectedGoalIndex by remember { mutableIntStateOf(0) }
    var selectedRank by remember { mutableStateOf(GoalPriorityRank.PRIMARY_MUST_DO) }

    val activeGoal = weeklyGoals.getOrNull(selectedGoalIndex)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (strings.isBangla) "সাপ্তাহিক রুটিন স্লট যোগ করুন" else "Add Weekly Routine Slot")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(if (strings.isBangla) "কাজের নাম (উদা: Coaching / Tuition)" else "Slot Title")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = if (strings.isBangla) "সময়ের ধরন:" else "Slot Type:",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScheduleSlotType.entries.forEach { st ->
                        FilterChip(
                            selected = slotType == st,
                            onClick = {
                                slotType = st
                                if (st == ScheduleSlotType.ANYTIME_FLEXIBLE && timeLabel == "8:00 AM - 9:00 AM") {
                                    timeLabel = "Anytime (11:00 - 12:00 PM)"
                                }
                            },
                            label = { Text(if (strings.isBangla) st.titleBn else st.titleEn) }
                        )
                    }
                }

                OutlinedTextField(
                    value = timeLabel,
                    onValueChange = { timeLabel = it },
                    label = {
                        Text(if (strings.isBangla) "সময় (উদা: 8:00 AM - 9:00 AM)" else "Time Window")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = if (strings.isBangla) "সপ্তাহের কোন কোন বার?" else "Days of Week:",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RoutineDay.entries.forEach { day ->
                        val picked = day in selectedDays
                        FilterChip(
                            selected = picked,
                            onClick = {
                                selectedDays = if (picked && selectedDays.size > 1) {
                                    selectedDays - day
                                } else {
                                    selectedDays + day
                                }
                            },
                            label = { Text(if (strings.isBangla) day.shortBn else day.shortEn) }
                        )
                    }
                }

                if (weeklyGoals.isEmpty()) {
                    Text(
                        text = if (strings.isBangla) {
                            "আগে 'গোল' ট্যাবে গিয়ে অন্তত একটি সাপ্তাহিক (Weekly) গোল তৈরি করুন।"
                        } else {
                            "Please create a Weekly Goal in the Goals tab first."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonDestructive
                    )
                } else {
                    Text(
                        text = if (strings.isBangla) "কোন সাপ্তাহিক টার্গেটের সাথে যুক্ত?" else "Link Weekly Target:",
                        style = MaterialTheme.typography.labelLarge
                    )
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
                                text = "${wg.periodLabel}: ${wg.title} (${wg.targetValue} ${wg.unit})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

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
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && activeGoal != null && selectedDays.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    activeGoal?.let { wg ->
                        onSave(title, slotType, timeLabel, selectedDays, wg, selectedRank)
                    }
                }
            ) {
                Text(if (strings.isBangla) "রুটিনে যোগ করুন" else "Save Slot")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বাতিল" else "Cancel")
            }
        }
    )
}
