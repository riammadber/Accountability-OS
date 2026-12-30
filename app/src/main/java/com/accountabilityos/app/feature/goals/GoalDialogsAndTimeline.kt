package com.accountabilityos.app.feature.goals

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.usecase.ActiveWeekTimeline
import com.accountabilityos.domain.usecase.BufferCatchUpItem
import com.accountabilityos.domain.usecase.DecimalInputHelper
import com.accountabilityos.domain.usecase.GoalTimelineCalculator
import com.accountabilityos.domain.usecase.NextWeekGoalPrompt
import com.accountabilityos.domain.usecase.WeekDaySlot
import java.time.LocalDate
import java.time.ZoneId

data class SelectedDayForGoal(
    val weeklyGoal: SmartGoal,
    val daySlot: WeekDaySlot,
    val existingDayUnits: Double,
    val otherDaysUnitsInWeek: Double
)

data class WeeklyGoalDayState(
    val weekTimeline: ActiveWeekTimeline,
    val displayDays: List<WeekDaySlot>,
    val unitsByDateInActiveWeek: Map<String, Double>,
    val directUnitsByDateInActiveWeek: Map<String, Double>
) {
    fun todaySlot(): WeekDaySlot =
        displayDays.firstOrNull { it.isToday } ?: displayDays.last()

    fun loggedTotalFor(dateIso: String): Double =
        unitsByDateInActiveWeek[dateIso] ?: 0.0

    fun existingDirectFor(dateIso: String): Double =
        directUnitsByDateInActiveWeek[dateIso] ?: 0.0

    fun otherDaysUnitsExcluding(dateIso: String): Double {
        val existingDirect = existingDirectFor(dateIso)
        return DecimalInputHelper.roundTo2(
            (unitsByDateInActiveWeek.values.sum() - existingDirect).coerceAtLeast(0.0)
        )
    }

    fun selectionFor(goal: SmartGoal, slot: WeekDaySlot): SelectedDayForGoal =
        SelectedDayForGoal(
            weeklyGoal = goal,
            daySlot = slot,
            existingDayUnits = existingDirectFor(slot.dateIso),
            otherDaysUnitsInWeek = otherDaysUnitsExcluding(slot.dateIso)
        )
}

@Composable
fun rememberWeeklyGoalDayState(
    goal: SmartGoal,
    logsForWeeklyGoal: List<DailyProgressLog>,
    todayIso: String = LocalDate.now().toString()
): WeeklyGoalDayState {
    val calculator = remember { GoalTimelineCalculator() }
    val weekTimeline = remember(goal.startDateIso, goal.periodLabel, todayIso) {
        calculator.computeActiveWeekTimeline(
            startDateIso = goal.startDateIso,
            todayIso = todayIso,
            fallbackPeriodLabel = goal.periodLabel
        )
    }
    val displayDays = remember(todayIso) {
        calculator.buildGoalSevenDayInputSlots(todayIso)
    }
    val activeWeekDates = remember(displayDays) {
        displayDays.map { it.dateIso }.toSet()
    }
    val unitsByDate = remember(logsForWeeklyGoal, activeWeekDates) {
        logsForWeeklyGoal
            .filter { (it.makeupForDateIso ?: it.logDateIso) in activeWeekDates }
            .groupBy { it.makeupForDateIso ?: it.logDateIso }
            .mapValues { (_, list) -> list.sumOf { it.completedUnits } }
    }
    return WeeklyGoalDayState(
        weekTimeline = weekTimeline,
        displayDays = displayDays,
        unitsByDateInActiveWeek = unitsByDate,
        directUnitsByDateInActiveWeek = unitsByDate
    )
}

@Composable
fun CompactWeeklySevenDayBar(
    timeline: ActiveWeekTimeline,
    unitsByDateIso: Map<String, Double>,
    onSelectDay: (WeekDaySlot) -> Unit,
    daysOverride: List<WeekDaySlot>? = null
) {
    val strings = LocalAppStrings.current
    val effectiveDays = daysOverride ?: timeline.days

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        effectiveDays.forEach { slot ->
            val logged = unitsByDateIso[slot.dateIso] ?: 0.0
            val hasLogged = DecimalInputHelper.toScaled100(logged) > 0L

            val bgColor = when {
                hasLogged -> ForestEmerald
                slot.isToday -> AntiqueGoldSoft
                slot.isBufferDay -> AntiqueGoldSoft.copy(alpha = 0.45f)
                else -> WarmAlabaster
            }
            val borderColor = when {
                hasLogged -> ForestEmeraldDark
                slot.isToday -> ForestEmerald
                slot.isBufferDay -> AntiqueGold
                else -> WarmSlate.copy(alpha = 0.25f)
            }
            val borderWidth = if (slot.isToday && !hasLogged) 1.6.dp else 1.dp
            val titleColor = when {
                hasLogged -> PureCardWhite
                slot.isToday -> ForestEmeraldDark
                else -> CharcoalInk
            }
            val subColor = when {
                hasLogged -> AntiqueGoldSoft
                slot.isToday -> ForestEmeraldDark
                else -> WarmSlate
            }

            Surface(
                color = bgColor,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(borderWidth, borderColor),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectDay(slot) }
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 5.dp, horizontal = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (strings.isBangla) slot.shortDayBn else slot.shortDayEn.take(2),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        maxLines = 1
                    )
                    Text(
                        text = if (hasLogged) {
                            "+${compactUnitBadge(logged)}"
                        } else if (strings.isBangla) {
                            slot.dayOfMonthBn
                        } else {
                            slot.dayOfMonthEn
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = (-0.2).sp
                        ),
                        fontWeight = if (hasLogged || slot.isToday) FontWeight.SemiBold else FontWeight.Normal,
                        color = subColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun WeeklyDayProgressDialog(
    weeklyGoal: SmartGoal,
    daySlot: WeekDaySlot,
    existingDayUnits: Double,
    otherDaysUnitsInWeek: Double,
    onDismiss: () -> Unit,
    onSaveDayTotal: (newTotalForDay: Double, note: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val calculator = remember { GoalTimelineCalculator() }
    val datePretty = remember(daySlot.dateIso, strings.isBangla) {
        calculator.formatDateLabel(daySlot.dateIso, strings.isBangla)
    }

    val targetScaled = DecimalInputHelper.toScaled100(weeklyGoal.targetValue)
    val otherScaled = DecimalInputHelper.toScaled100(otherDaysUnitsInWeek).coerceAtLeast(0L)
    val existingScaled = DecimalInputHelper.toScaled100(existingDayUnits).coerceAtLeast(0L)
    val currentTotalScaled = otherScaled + existingScaled
    val remainingScaled = (targetScaled - currentTotalScaled).coerceAtLeast(0L)
    val maxForThisDayScaled = (targetScaled - otherScaled).coerceAtLeast(0L)

    val remainingToAdd = DecimalInputHelper.fromScaled100(remainingScaled)
    val maxTotalForThisDay = DecimalInputHelper.fromScaled100(maxForThisDayScaled)
    val goalAlreadyFullAndThisDayEmpty = remainingScaled == 0L && existingScaled == 0L

    val isMonthlyGoal = weeklyGoal.horizon == GoalHorizon.MONTHLY
    val horizonWordBn = if (isMonthlyGoal) "মাসিক" else "সাপ্তাহিক"
    val horizonWordEn = if (isMonthlyGoal) "Month" else "Week"

    // Mode 0 = Add to today (+ নতুন যোগ), Mode 1 = Edit/Fix misclick (সংশোধন / রিসেট)
    var editMode by remember(weeklyGoal.id, daySlot.dateIso, existingScaled, remainingScaled) {
        mutableIntStateOf(if (existingScaled > 0L && remainingScaled == 0L) 1 else 0)
    }
    var inputText by remember(weeklyGoal.id, daySlot.dateIso, editMode, existingScaled) {
        mutableStateOf(
            if (editMode == 1 && existingScaled > 0L) {
                DecimalInputHelper.formatEditableNumber(existingDayUnits)
            } else {
                ""
            }
        )
    }
    var note by remember(weeklyGoal.id, daySlot.dateIso) { mutableStateOf("") }
    var validationError by remember(weeklyGoal.id, daySlot.dateIso) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "${daySlot.fullDayBn} ($datePretty)"
                else "${daySlot.shortDayEn}, $datePretty"
            )
        },
        text = {
            if (goalAlreadyFullAndThisDayEmpty) {
                Surface(
                    color = ForestEmeraldSoft,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ForestEmerald)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "🎉 You've done your goal! Have a relax ☕",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ForestEmeraldDark
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "মাশাআল্লাহ! এই $horizonWordBn লক্ষ্য (${formatGoalNum(weeklyGoal.targetValue)} ${weeklyGoal.unit}) সম্পূর্ণ পূরণ হয়ে গেছে। এর বেশি ইনপুট নেওয়া হবে না—এখন নিশ্চিন্তে বিশ্রাম নিন!"
                            } else {
                                "Your ${horizonWordEn.lowercase()}ly target (${formatGoalNum(weeklyGoal.targetValue)} ${weeklyGoal.unit}) is 100% complete! Enjoy a well-deserved break."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = CharcoalInk
                        )
                    }
                }
            } else {
                val typedNum = DecimalInputHelper.parseDecimalOrNull(inputText)
                val proposedDayTotalScaled = when {
                    typedNum == null -> null
                    editMode == 0 -> existingScaled + DecimalInputHelper.toScaled100(typedNum)
                    else -> DecimalInputHelper.toScaled100(typedNum)
                }
                val exceedsQuota = proposedDayTotalScaled != null && proposedDayTotalScaled > maxForThisDayScaled

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = WarmAlabaster,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = weeklyGoal.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = CharcoalInk
                            )
                            Text(
                                text = if (strings.isBangla) {
                                    "$horizonWordBn অগ্রগতি: ${formatGoalNum(DecimalInputHelper.fromScaled100(currentTotalScaled))} / ${formatGoalNum(weeklyGoal.targetValue)} ${weeklyGoal.unit} • বাকি কোটা: ${formatGoalNum(remainingToAdd)}"
                                } else {
                                    "$horizonWordEn: ${formatGoalNum(DecimalInputHelper.fromScaled100(currentTotalScaled))} / ${formatGoalNum(weeklyGoal.targetValue)} • Remaining: ${formatGoalNum(remainingToAdd)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = ForestEmeraldDark
                            )
                            if (existingScaled > 0L) {
                                Text(
                                    text = if (strings.isBangla) {
                                        "এই দিনে ইতিমধ্যে দেওয়া আছে: ${formatGoalNum(existingDayUnits)} ${weeklyGoal.unit}"
                                    } else {
                                        "Logged on this day: ${formatGoalNum(existingDayUnits)} ${weeklyGoal.unit}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AntiqueGoldDark
                                )
                            }
                        }
                    }

                    if (existingScaled > 0L) {
                        SegmentedTabRow(
                            options = if (strings.isBangla) {
                                listOf("+ নতুন যোগ", "ভুল ক্লিক সংশোধন")
                            } else {
                                listOf("+ Add More", "Edit / Reset")
                            },
                            selectedIndex = editMode,
                            onSelect = { editMode = it }
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { v -> inputText = DecimalInputHelper.sanitizeDecimalInput(v) },
                        label = {
                            Text(
                                when {
                                    editMode == 1 && strings.isBangla ->
                                        "সংশোধিত মোট সংখ্যা (০ দিলে রিসেট হবে)"
                                    editMode == 1 ->
                                        "Corrected day total (0 to clear)"
                                    strings.isBangla ->
                                        "অর্জিত সংখ্যা (উদা: 1.5 ${weeklyGoal.unit})"
                                    else ->
                                        "Achieved (e.g. 1.5 ${weeklyGoal.unit})"
                                }
                            )
                        },
                        placeholder = { Text("1.5") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = exceedsQuota,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (exceedsQuota) {
                        Surface(
                            color = AntiqueGoldSoft,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AntiqueGold)
                        ) {
                            Text(
                                text = if (strings.isBangla) {
                                    "🎉 You've done your goal! Have a relax ☕\nলক্ষ্য ${formatGoalNum(weeklyGoal.targetValue)}-এর বেশি নেওয়া যাবে না! এখানে সর্বোচ্চ ${
                                        formatGoalNum(if (editMode == 0) remainingToAdd else maxTotalForThisDay)
                                    } ${weeklyGoal.unit} দিতে পারবেন।"
                                } else {
                                    "🎉 You've done your goal! Have a relax ☕\nCannot exceed weekly target of ${formatGoalNum(weeklyGoal.targetValue)} (max allowed: ${
                                        formatGoalNum(if (editMode == 0) remainingToAdd else maxTotalForThisDay)
                                    })."
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = AntiqueGoldDark,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = {
                            Text(if (strings.isBangla) "সংক্ষিপ্ত নোট (ঐচ্ছিক)" else "Note (Optional)")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (goalAlreadyFullAndThisDayEmpty) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    onClick = onDismiss
                ) {
                    Text(if (strings.isBangla) "আলহামদুলিল্লাহ!" else "Got it!")
                }
            } else {
                val typed = DecimalInputHelper.parseDecimalOrNull(inputText)
                val finalDayScaled = when {
                    typed == null -> -1L
                    editMode == 0 -> {
                        val typedScaled = DecimalInputHelper.toScaled100(typed)
                        if (typedScaled <= 0L) -1L else existingScaled + typedScaled
                    }
                    else -> DecimalInputHelper.toScaled100(typed)
                }
                val canSave = finalDayScaled in 0L..maxForThisDayScaled &&
                    !(editMode == 0 && (typed ?: 0.0) <= 0.0)

                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    onClick = {
                        when {
                            inputText.isBlank() || typed == null -> {
                                validationError = if (strings.isBangla) {
                                    "অনুগ্রহ করে আজকের অর্জিত সংখ্যা লিখুন (যেমন: 1 বা 1.5) অথবা 'বাতিল' চাপুন।"
                                } else {
                                    "Please enter an achieved number (e.g. 1 or 1.5), or tap Cancel."
                                }
                            }
                            editMode == 0 && typed <= 0.0 -> {
                                validationError = if (strings.isBangla) {
                                    "নতুন যোগ করার জন্য সংখ্যা ০-এর বেশি হতে হবে।"
                                } else {
                                    "Amount to add must be greater than 0."
                                }
                            }
                            !canSave -> {
                                val maxAllowed = if (editMode == 0) remainingToAdd else maxTotalForThisDay
                                validationError = if (strings.isBangla) {
                                    "🎉 You've done your goal! Have a relax ☕\nলক্ষ্য ${formatGoalNum(weeklyGoal.targetValue)}-এর বেশি ইনপুট নেওয়া যাবে না (সর্বোচ্চ বাকি: ${formatGoalNum(maxAllowed)} ${weeklyGoal.unit})।"
                                } else {
                                    "🎉 You've done your goal! Have a relax ☕\nCannot exceed target of ${formatGoalNum(weeklyGoal.targetValue)} (max allowed: ${formatGoalNum(maxAllowed)} ${weeklyGoal.unit})."
                                }
                            }
                            else -> onSaveDayTotal(DecimalInputHelper.fromScaled100(finalDayScaled), note)
                        }
                    }
                ) {
                    Text(if (strings.isBangla) "সেভ করুন" else "Save")
                }
            }
        },
        dismissButton = {
            if (!goalAlreadyFullAndThisDayEmpty) {
                TextButton(onClick = onDismiss) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        }
    )

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
    )
}

@Composable
internal fun GoalHistoryDialog(
    goal: SmartGoal,
    logs: List<DailyProgressLog>,
    onDeleteDefaultLog: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val calculator = remember { GoalTimelineCalculator() }

    val sortedLogs = remember(logs) {
        logs.sortedByDescending { it.makeupForDateIso ?: it.logDateIso }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = ForestEmeraldDark
                )
                Column {
                    Text(
                        text = goal.title,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (strings.isBangla) "কবে কয়টা অর্জিত হয়েছে (হিস্ট্রি)" else "Achievement History",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                }
            }
        },
        text = {
            if (sortedLogs.isEmpty()) {
                Text(
                    text = if (strings.isBangla) {
                        "এখনো কোনো ডেইলি অর্জন রেকর্ড করা হয়নি। কার্ডের ৭টি বারের যেকোনো দিনে ট্যাপ করে ইনপুট দিন।"
                    } else {
                        "No daily records yet. Tap a weekday chip on the card to log your progress."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmSlate
                )
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sortedLogs.forEach { log ->
                        val effectiveIso = log.makeupForDateIso ?: log.logDateIso
                        val weekInfo = calculator.computeActiveWeekTimeline(
                            startDateIso = goal.startDateIso,
                            todayIso = effectiveIso,
                            fallbackPeriodLabel = goal.periodLabel
                        )
                        val datePretty = calculator.formatDateLabel(
                            dateIso = effectiveIso,
                            isBangla = strings.isBangla,
                            includeYear = true
                        )

                        Surface(
                            color = WarmAlabaster,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (strings.isBangla) {
                                            "${weekInfo.weekTitleBn} • $datePretty"
                                        } else {
                                            "${weekInfo.weekTitleEn} • $datePretty"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarmSlate
                                    )
                                    Text(
                                        text = "+${formatGoalNum(log.completedUnits)} ${log.unitLabel}" +
                                            if (log.note.isNotBlank()) " — ${log.note}" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ForestEmeraldDark
                                    )
                                }
                                if (log.isDefaultSeed) {
                                    IconButton(
                                        onClick = { onDeleteDefaultLog(log.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete default log",
                                            tint = CrimsonDestructive,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বন্ধ করুন" else "Close")
            }
        }
    )
}

@Composable
internal fun UnifiedGoalCascadeDialog(
    today: LocalDate = LocalDate.now(),
    quotaStatus: GoalQuotaStatus = GoalQuotaStatus(),
    advancedHierarchyUnlocked: Boolean = true,
    relaxedLock: Boolean = false,
    onDismiss: () -> Unit,
    onSaveScopedGoal: (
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
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val calculator = remember { GoalTimelineCalculator() }
    var startDateIso by remember(today) { mutableStateOf(today.toString()) }
    val previewDates = remember(startDateIso) { calculator.computeCascadeDates(startDateIso) }
    val isStartingToday = startDateIso == today.toString()

    fun openStartDatePicker() {
        val parsed = runCatching { LocalDate.parse(startDateIso) }.getOrDefault(today)
        val picker = DatePickerDialog(
            context,
            { _, year, monthZeroBased, dayOfMonth ->
                val picked = LocalDate.of(year, monthZeroBased + 1, dayOfMonth)
                startDateIso = if (picked.isBefore(today)) today.toString() else picked.toString()
            },
            parsed.year,
            parsed.monthValue - 1,
            parsed.dayOfMonth
        )
        picker.datePicker.minDate = today
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        picker.show()
    }

    var title by remember { mutableStateOf("") }
    var isCustomUnit by remember { mutableStateOf(false) }
    var customUnitText by remember { mutableStateOf("") }
    var selectedUnitPreset by remember { mutableStateOf(GoalUnitPreset.ITEM) }

    var sixMonthText by remember { mutableStateOf("") }
    var quarterText by remember { mutableStateOf("") }
    var monthlyText by remember { mutableStateOf("") }
    var weeklyText by remember { mutableStateOf("") }
    var creationScope by remember(advancedHierarchyUnlocked) {
        mutableStateOf(
            when {
                advancedHierarchyUnlocked -> GoalCreationScope.FULL_CASCADE
                quotaStatus.canCreateWeeklyOnly -> GoalCreationScope.WEEKLY_ONLY
                else -> GoalCreationScope.MONTHLY_ONLY
            }
        )
    }

    var lifePriority by remember { mutableStateOf(LifePriority.SPIRITUAL) }
    // Starts UNSELECTED (null) so user MUST explicitly choose 1st (Gold) or 2nd (Silver) Priority!
    var priorityRank by remember { mutableStateOf<GoalPriorityRank?>(null) }

    val parsedW = DecimalInputHelper.parseDecimalOrNull(weeklyText)?.takeIf { it > 0.0 }
    val parsedM = DecimalInputHelper.parseDecimalOrNull(monthlyText)?.takeIf { it > 0.0 }
    val parsedQ = DecimalInputHelper.parseDecimalOrNull(quarterText)?.takeIf { it > 0.0 }
    val parsed6M = DecimalInputHelper.parseDecimalOrNull(sixMonthText)?.takeIf { it > 0.0 }

    val monthlyLockedOnly = creationScope == GoalCreationScope.MONTHLY_ONLY
    val weeklyLockedOnly = creationScope == GoalCreationScope.WEEKLY_ONLY
    val quarterlyOnly = creationScope == GoalCreationScope.QUARTERLY_ONLY
    val isCascadeScope = creationScope == GoalCreationScope.FULL_CASCADE && advancedHierarchyUnlocked
    var validationError by remember { mutableStateOf<String?>(null) }
    val dialogValidator = remember { com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase() }

    var manualHorizons by remember { mutableStateOf(emptySet<GoalHorizon>()) }
    var helperAnchor by remember { mutableStateOf<Pair<GoalHorizon, Double>?>(null) }

    val anchorSuggestions = helperAnchor?.let { (anchorHorizon, anchorVal) ->
        dialogValidator.computeProportionalTargets(anchorHorizon, anchorVal)
    }

    fun fallbackAnchorExcluding(excluded: GoalHorizon): Pair<GoalHorizon, Double>? = listOf(
        GoalHorizon.WEEKLY to parsedW,
        GoalHorizon.MONTHLY to parsedM,
        GoalHorizon.QUARTERLY to parsedQ,
        GoalHorizon.SIX_MONTH to parsed6M
    ).firstOrNull { (horizon, value) -> horizon != excluded && value != null }
        ?.let { (horizon, value) -> horizon to value!! }

    fun applyWeeklyCascade(wVal: Double?) {
        val scaled = wVal?.let { dialogValidator.computeProportionalTargets(GoalHorizon.WEEKLY, it) }
        if (GoalHorizon.MONTHLY !in manualHorizons) {
            monthlyText = scaled?.let { DecimalInputHelper.formatEditableNumber(it.monthly) } ?: ""
        }
        if (GoalHorizon.QUARTERLY !in manualHorizons) {
            quarterText = scaled?.let { DecimalInputHelper.formatEditableNumber(it.quarter) } ?: ""
        }
        if (isCascadeScope && GoalHorizon.SIX_MONTH !in manualHorizons) {
            sixMonthText = scaled?.let { DecimalInputHelper.formatEditableNumber(it.sixMonth) } ?: ""
        }
    }

    fun onUpperHorizonChanged(horizon: GoalHorizon, raw: String, assignText: (String) -> Unit) {
        val sanitized = DecimalInputHelper.sanitizeDecimalInput(raw)
        assignText(sanitized)
        val parsed = DecimalInputHelper.parseDecimalOrNull(sanitized)?.takeIf { it > 0.0 }
        if (parsed != null) {
            manualHorizons = manualHorizons + horizon
            helperAnchor = horizon to parsed
            if (quarterlyOnly && horizon == GoalHorizon.QUARTERLY) {
                val scaled = dialogValidator.computeProportionalTargets(GoalHorizon.QUARTERLY, parsed)
                if (GoalHorizon.MONTHLY !in manualHorizons) {
                    monthlyText = scaled?.let { DecimalInputHelper.formatEditableNumber(it.monthly) } ?: ""
                }
                if (GoalHorizon.WEEKLY !in manualHorizons) {
                    weeklyText = scaled?.let { DecimalInputHelper.formatEditableNumber(it.weekly) } ?: ""
                }
            }
        } else {
            manualHorizons = manualHorizons - horizon
            if (helperAnchor?.first == horizon) {
                helperAnchor = fallbackAnchorExcluding(horizon)
            }
        }
    }

    fun onWeeklyChanged(raw: String) {
        val sanitized = DecimalInputHelper.sanitizeDecimalInput(raw)
        weeklyText = sanitized
        val parsed = DecimalInputHelper.parseDecimalOrNull(sanitized)?.takeIf { it > 0.0 }
        if (isCascadeScope || quarterlyOnly) {
            applyWeeklyCascade(parsed)
        }
        helperAnchor = if (parsed != null) {
            GoalHorizon.WEEKLY to parsed
        } else {
            fallbackAnchorExcluding(GoalHorizon.WEEKLY)
        }
    }

    fun placeholderTextFor(horizon: GoalHorizon, isDisabled: Boolean): String? {
        if (isDisabled) return "—"
        val suggested = when (horizon) {
            GoalHorizon.SIX_MONTH -> anchorSuggestions?.sixMonth
            GoalHorizon.QUARTERLY -> anchorSuggestions?.quarter
            GoalHorizon.MONTHLY -> anchorSuggestions?.monthly
            GoalHorizon.WEEKLY -> anchorSuggestions?.weekly
            GoalHorizon.ONE_YEAR -> null
        } ?: return null
        return formatGoalNum(suggested)
    }

    val goldBg = Color(0xFFFFF6DE)
    val goldBorder = Color(0xFFD4A017)
    val silverBg = Color(0xFFF1F3F6)
    val silverBorder = Color(0xFF8C96A5)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            dismissOnBackPress = true,
            usePlatformDefaultWidth = false
        )
    ) {
        val focusManager = LocalFocusManager.current
        val isKeyboardOpen = rememberIsKeyboardOpen()
        Surface(
            color = PureCardWhite,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Sticky Header with Keyboard-Hide (ONLY when keyboard is open) + Close icon
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (strings.isBangla) "নতুন SMART গোল নির্ধারণ" else "New SMART Goal",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (isKeyboardOpen) {
                            IconButton(
                                onClick = {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardHide,
                                    contentDescription = if (strings.isBangla) "কিবোর্ড বন্ধ করুন" else "Hide keyboard",
                                    tint = ForestEmeraldDark
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close",
                                tint = WarmSlate
                            )
                        }
                    }
                }
                HorizontalDivider(color = CardHairlineBorder)

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 0. MANDATORY TOP PRIORITY SELECTOR (Gold 1st vs Silver 2nd — Above Title!)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (strings.isBangla) {
                                "প্রথমে প্রাধান্য নির্বাচন করুন (বাধ্যতামূলক) *"
                            } else {
                                "1. Select Priority First (Required) *"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (priorityRank == null) AntiqueGoldDark else ForestEmeraldDark
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val isP1 = priorityRank == GoalPriorityRank.PRIMARY_MUST_DO
                            Surface(
                                color = if (isP1) goldBg else WarmAlabaster,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (isP1) 2.2.dp else 1.2.dp,
                                    color = if (isP1) goldBorder else goldBorder.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { priorityRank = GoalPriorityRank.PRIMARY_MUST_DO }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Star,
                                            contentDescription = null,
                                            tint = goldBorder,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (strings.isBangla) "১ম প্রাধান্য" else "1st Priority",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = AntiqueGoldDark
                                        )
                                    }
                                    Text(
                                        text = if (strings.isBangla) {
                                            "সোনালি • Must Do (৭০%) • ${quotaStatus.primaryCascadeCount}/৩"
                                        } else {
                                            "Gold • Must Do (70%) • ${quotaStatus.primaryCascadeCount}/3"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CharcoalInk
                                    )
                                }
                            }

                            val isP2 = priorityRank == GoalPriorityRank.SECONDARY_IMPORTANT
                            Surface(
                                color = if (isP2) silverBg else WarmAlabaster,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (isP2) 2.2.dp else 1.2.dp,
                                    color = if (isP2) silverBorder else silverBorder.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Star,
                                            contentDescription = null,
                                            tint = silverBorder,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (strings.isBangla) "২য় প্রাধান্য" else "2nd Priority",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = CharcoalInk
                                        )
                                    }
                                    Text(
                                        text = if (strings.isBangla) {
                                            "সিলভার • Important (৩০%) • ${quotaStatus.secondaryCascadeCount}/৩"
                                        } else {
                                            "Silver • Important (30%) • ${quotaStatus.secondaryCascadeCount}/3"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarmSlate
                                    )
                                }
                            }
                        }
                    }

                    // 1. Goal Title
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = {
                            Text(
                                if (strings.isBangla) "গোলের নাম (উদা: কুরআন মুখস্থ / বই পড়া)"
                                else "Goal Title (e.g. Read 12 Books)"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // 2. Unit Selection: Custom chip FIRST followed by all presets
                    Text(
                        text = if (strings.isBangla) "পরিমাপের একক (সব স্তরে একই থাকবে):" else "Measurement Unit:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = isCustomUnit,
                            onClick = { isCustomUnit = true },
                            label = {
                                Text(
                                    text = if (strings.isBangla) "কাস্টম" else "Custom",
                                    fontWeight = if (isCustomUnit) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        )
                        GoalUnitPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = !isCustomUnit && selectedUnitPreset == preset,
                                onClick = {
                                    isCustomUnit = false
                                    selectedUnitPreset = preset
                                },
                                label = {
                                    Text(if (strings.isBangla) preset.unitBn else preset.unitEn)
                                }
                            )
                        }
                    }
                    if (isCustomUnit) {
                        OutlinedTextField(
                            value = customUnitText,
                            onValueChange = { customUnitText = it },
                            label = {
                                Text(
                                    if (strings.isBangla) "কাস্টম একক লিখুন (উদা: সূরা, মাইল, কোর্স)"
                                    else "Custom unit (e.g. miles, courses)"
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 3. 2x2 Scope Grid (6M Full | 3M Quarterly-Only | 1M Monthly-Only | 1W Weekly-Only)
                    Text(
                        text = if (strings.isBangla) "গোলের মেয়াদ বেছে নিন:" else "Choose Goal Scope:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ScopeChoiceCard(
                                title = if (strings.isBangla) "৬ মাসের পূর্ণ গোল" else "Full 6-Month",
                                subtitle = if (strings.isBangla) "৬ মাস → ৩ মাস → ১ মাস → ১ সপ্তাহ" else "6M → 3M → 1M → 1W",
                                selected = creationScope == GoalCreationScope.FULL_CASCADE,
                                enabled = advancedHierarchyUnlocked,
                                onClick = { creationScope = GoalCreationScope.FULL_CASCADE },
                                modifier = Modifier.weight(1f)
                            )
                            ScopeChoiceCard(
                                title = if (strings.isBangla) "শুধু কোয়ার্টার (৩ মাস)" else "Quarterly Only (3M)",
                                subtitle = if (strings.isBangla) "৩ মাস → মাসিক → সাপ্তাহিক" else "3M → Month → Week",
                                selected = creationScope == GoalCreationScope.QUARTERLY_ONLY,
                                enabled = advancedHierarchyUnlocked && (relaxedLock || quotaStatus.canCreateQuarterlyOnly),
                                onClick = { creationScope = GoalCreationScope.QUARTERLY_ONLY },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ScopeChoiceCard(
                                title = if (strings.isBangla) "শুধু মাসিক (১ মাস)" else "Monthly Only (1M)",
                                subtitle = if (strings.isBangla) "চলতি মাসের লক্ষ্য" else "This calendar month",
                                selected = creationScope == GoalCreationScope.MONTHLY_ONLY,
                                enabled = relaxedLock || quotaStatus.canCreateMonthlyOnly,
                                onClick = { creationScope = GoalCreationScope.MONTHLY_ONLY },
                                modifier = Modifier.weight(1f)
                            )
                            ScopeChoiceCard(
                                title = if (strings.isBangla) "শুধু সাপ্তাহিক (১ সপ্তাহ)" else "Weekly Only (1W)",
                                subtitle = if (strings.isBangla) "এই সপ্তাহের লক্ষ্য" else "This week only",
                                selected = creationScope == GoalCreationScope.WEEKLY_ONLY,
                                enabled = relaxedLock || quotaStatus.canCreateWeeklyOnly,
                                onClick = { creationScope = GoalCreationScope.WEEKLY_ONLY },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // 3.5 Unified Goal Start Date Picker (Today or Any Future Date — applies to ALL 4 scopes!)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (strings.isBangla) {
                                "গোলের শুরুর তারিখ (শেষ তারিখ স্বয়ংক্রিয়ভাবে হিসাব হবে):"
                            } else {
                                "Goal Start Date (End date auto-calculated):"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (isStartingToday) ForestEmeraldSoft else WarmAlabaster,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = if (isStartingToday) 1.8.dp else 1.dp,
                                    color = if (isStartingToday) ForestEmerald else CardHairlineBorder
                                ),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { startDateIso = today.toString() }
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (strings.isBangla) "আজ থেকে" else "Start Today",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isStartingToday) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isStartingToday) ForestEmeraldDark else CharcoalInk
                                    )
                                    Text(
                                        text = calculator.formatDateLabel(today.toString(), strings.isBangla),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarmSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Surface(
                                color = if (!isStartingToday) ForestEmeraldSoft else WarmAlabaster,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = if (!isStartingToday) 1.8.dp else 1.dp,
                                    color = if (!isStartingToday) ForestEmerald else CardHairlineBorder
                                ),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { openStartDatePicker() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarMonth,
                                        contentDescription = null,
                                        tint = if (!isStartingToday) ForestEmeraldDark else ForestEmerald,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = if (isStartingToday) {
                                                if (strings.isBangla) "সামনের তারিখ বাছাই" else "Pick Future Date"
                                            } else {
                                                if (strings.isBangla) "নির্ধারিত তারিখ" else "Scheduled Start"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (!isStartingToday) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (!isStartingToday) ForestEmeraldDark else CharcoalInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isStartingToday) {
                                                if (strings.isBangla) "ট্যাপ করে তারিখ দিন" else "Tap to choose date"
                                            } else {
                                                calculator.formatDateLabel(startDateIso, strings.isBangla, includeYear = true)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (!isStartingToday) ForestEmeraldDark else WarmSlate,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        val startYear = runCatching { LocalDate.parse(previewDates.startDateIso).year }.getOrDefault(today.year)
                        fun duePretty(iso: String): String {
                            val yr = runCatching { LocalDate.parse(iso).year }.getOrDefault(startYear)
                            return calculator.formatDateLabel(iso, strings.isBangla, includeYear = yr != startYear)
                        }
                        val startPretty = calculator.formatDateLabel(previewDates.startDateIso, strings.isBangla)
                        val weekStartPretty = calculator.formatDateLabel(
                            if (isStartingToday) previewDates.weeklyStartDateIso else previewDates.startDateIso,
                            strings.isBangla
                        )
                        val weekDuePretty = duePretty(previewDates.weeklyDueDateIso)
                        val monthDuePretty = duePretty(previewDates.monthlyDueDateIso)
                        val quarterDuePretty = duePretty(previewDates.quarterlyDueDateIso)
                        val sixMonthDuePretty = calculator.formatDateLabel(previewDates.sixMonthDueDateIso, strings.isBangla, includeYear = true)

                        val scopeTimelineLine = when (creationScope) {
                            GoalCreationScope.FULL_CASCADE -> if (strings.isBangla) {
                                "৬ মাস: $startPretty – $sixMonthDuePretty • কোয়ার্টার (৩ মাস): $quarterDuePretty • মাসিক: $monthDuePretty • সপ্তাহ: $weekStartPretty – $weekDuePretty"
                            } else {
                                "6M: $startPretty – $sixMonthDuePretty • Q (3M): $quarterDuePretty • 1M: $monthDuePretty • Week: $weekStartPretty – $weekDuePretty"
                            }
                            GoalCreationScope.QUARTERLY_ONLY -> if (strings.isBangla) {
                                "কোয়ার্টার (৩ মাস): $startPretty – $quarterDuePretty • মাসিক (১ মাস): $monthDuePretty • সপ্তাহ: $weekStartPretty – $weekDuePretty"
                            } else {
                                "Quarter (3M): $startPretty – $quarterDuePretty • 1M: $monthDuePretty • Week: $weekStartPretty – $weekDuePretty"
                            }
                            GoalCreationScope.MONTHLY_ONLY -> if (strings.isBangla) {
                                "মাসিক (১ মাস): $startPretty – $monthDuePretty"
                            } else {
                                "Monthly (1M): $startPretty – $monthDuePretty"
                            }
                            GoalCreationScope.WEEKLY_ONLY -> if (strings.isBangla) {
                                "সাপ্তাহিক: $weekStartPretty – $weekDuePretty"
                            } else {
                                "Weekly: $weekStartPretty – $weekDuePretty"
                            }
                        }

                        Surface(
                            color = if (isStartingToday) ForestEmeraldSoft.copy(alpha = 0.45f) else AntiqueGoldSoft,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isStartingToday) ForestEmerald.copy(alpha = 0.35f) else AntiqueGold
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "🗓️ $scopeTimelineLine",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isStartingToday) ForestEmeraldDark else CharcoalInk
                                )
                                if (!isStartingToday) {
                                    Text(
                                        text = if (strings.isBangla) {
                                            "⏳ ভবিষ্যতের তারিখে নির্ধারিত — $startPretty থেকে স্বয়ংক্রিয়ভাবে চালু হবে"
                                        } else {
                                            "⏳ Scheduled ahead — activates automatically on $startPretty"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AntiqueGoldDark
                                    )
                                }
                            }
                        }
                    }

                    // 4. Horizon Target Numeric Inputs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isCascadeScope) {
                            OutlinedTextField(
                                value = sixMonthText,
                                onValueChange = { v -> onUpperHorizonChanged(GoalHorizon.SIX_MONTH, v) { sixMonthText = it } },
                                label = { Text(if (strings.isBangla) "৬ মাসের লক্ষ্য" else "6-Month") },
                                placeholder = placeholderTextFor(GoalHorizon.SIX_MONTH, false)?.let { hint -> { Text(hint) } },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (isCascadeScope || quarterlyOnly) {
                            OutlinedTextField(
                                value = quarterText,
                                onValueChange = { v -> onUpperHorizonChanged(GoalHorizon.QUARTERLY, v) { quarterText = it } },
                                label = { Text(if (strings.isBangla) "কোয়ার্টার (৩ মাস)" else "Quarter (3M)") },
                                placeholder = placeholderTextFor(GoalHorizon.QUARTERLY, false)?.let { hint -> { Text(hint) } },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!weeklyLockedOnly) {
                            OutlinedTextField(
                                value = monthlyText,
                                onValueChange = { v -> onUpperHorizonChanged(GoalHorizon.MONTHLY, v) { monthlyText = it } },
                                label = { Text(if (strings.isBangla) "মাসিক লক্ষ্য" else "Monthly") },
                                placeholder = placeholderTextFor(GoalHorizon.MONTHLY, false)?.let { hint -> { Text(hint) } },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!monthlyLockedOnly) {
                            OutlinedTextField(
                                value = weeklyText,
                                onValueChange = ::onWeeklyChanged,
                                label = { Text(if (strings.isBangla) "সাপ্তাহিক লক্ষ্য" else "Weekly") },
                                placeholder = placeholderTextFor(GoalHorizon.WEEKLY, false)?.let { hint -> { Text(hint) } },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // 5. 7 Core Goal Sectors
                    Text(
                        text = if (strings.isBangla) "গোলের সেক্টর (Goal Sector):" else "Goal Sector:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LifePriority.entries.forEach { lp ->
                            val selected = lifePriority == lp
                            Surface(
                                color = if (selected) ForestEmeraldSoft else WarmAlabaster,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) ForestEmerald else WarmSlate.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { lifePriority = lp }
                            ) {
                                Text(
                                    text = "${lp.emoji} ${if (strings.isBangla) lp.titleBn else lp.titleEn}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) ForestEmeraldDark else CharcoalInk,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        color = ForestEmeraldSoft.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (strings.isBangla) {
                                "শুরুর তারিখ: ${calculator.formatDateLabel(previewDates.startDateIso, true)} • ${
                                    if (relaxedLock) "🔓 আনলক মোড (সংশোধন খোলা)" else "মোট স্লট: ${quotaStatus.totalActiveInitiatives}/${quotaStatus.maxTotalInitiatives}"
                                }"
                            } else {
                                "Start: ${calculator.formatDateLabel(previewDates.startDateIso, false)} • ${
                                    if (relaxedLock) "🔓 Unlocked mode" else "Slots: ${quotaStatus.totalActiveInitiatives}/${quotaStatus.maxTotalInitiatives}"
                                }"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ForestEmeraldDark,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                // Sticky Bottom Save / Cancel Bar (Always visible above keyboard!)
                HorizontalDivider(color = CardHairlineBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (strings.isBangla) "বাতিল" else "Cancel")
                    }
                    val unitStr = if (isCustomUnit) {
                        customUnitText.trim()
                    } else if (strings.isBangla) {
                        selectedUnitPreset.unitBn
                    } else {
                        selectedUnitPreset.unitEn
                    }
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                        modifier = Modifier.weight(1.4f),
                        onClick = {
                            val scoped6M = if (isCascadeScope) parsed6M else null
                            val scopedQ = if (isCascadeScope || quarterlyOnly) parsedQ else null
                            val scopedM = if (!weeklyLockedOnly) parsedM else null
                            val scopedW = if (!monthlyLockedOnly) parsedW else null
                            val err = dialogValidator.validateGoalDialogInput(
                                title = title,
                                isCustomUnit = isCustomUnit,
                                customUnitText = customUnitText,
                                scope = creationScope,
                                parsedSixMonth = scoped6M,
                                parsedQuarter = scopedQ,
                                parsedMonthly = scopedM,
                                parsedWeekly = scopedW,
                                priorityRank = priorityRank,
                                quotaStatus = quotaStatus,
                                isBangla = strings.isBangla,
                                relaxedLock = relaxedLock
                            )
                            if (err != null) {
                                validationError = err
                            } else {
                                onSaveScopedGoal(
                                    title,
                                    unitStr,
                                    creationScope,
                                    scoped6M,
                                    scopedQ,
                                    scopedM,
                                    scopedW,
                                    lifePriority,
                                    priorityRank!!,
                                    startDateIso
                                )
                            }
                        }
                    ) {
                        Text(
                            when (creationScope) {
                                GoalCreationScope.FULL_CASCADE -> if (strings.isBangla) "সব স্তরে সেভ" else "Save All"
                                GoalCreationScope.QUARTERLY_ONLY -> if (strings.isBangla) "৩ মাসের গোল সেভ" else "Save 3M Goal"
                                GoalCreationScope.WEEKLY_ONLY -> if (strings.isBangla) "সাপ্তাহিক সেভ" else "Save Weekly"
                                GoalCreationScope.MONTHLY_ONLY -> if (strings.isBangla) "মাসিক সেভ" else "Save Monthly"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
    )
}

@Composable
private fun ScopeChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = when {
            selected -> ForestEmeraldSoft
            enabled -> WarmAlabaster
            else -> WarmAlabaster.copy(alpha = 0.45f)
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 1.8.dp else 1.dp,
            color = when {
                selected -> ForestEmerald
                enabled -> CardHairlineBorder
                else -> CardHairlineBorder.copy(alpha = 0.4f)
            }
        ),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) ForestEmeraldDark else if (enabled) CharcoalInk else WarmSlate.copy(alpha = 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = WarmSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ProgramScheduleCard(
    user: UserProfile,
    today: LocalDate,
    onEditClick: () -> Unit
) {
    val strings = LocalAppStrings.current
    val calc = remember { GoalTimelineCalculator() }
    val ts = user.trialStartDateIso?.takeIf { it.isNotBlank() }
    val te = user.trialEndDateIso?.takeIf { it.isNotBlank() }
    val hasTrialDates = ts != null && te != null
    val inTrial = user.isInTrialPeriod(today)
    val trialDays = remember(ts, te) { calc.computeTrialDurationDays(ts, te) }
    val parsedStart = remember(ts) { ts?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
    val parsedEnd = remember(te) { te?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
    val isFutureTrial = parsedStart != null && today.isBefore(parsedStart)
    val isEndedTrial = parsedEnd != null && today.isAfter(parsedEnd)

    AccountabilityCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { onEditClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularIconBadge(
                icon = Icons.Outlined.CalendarMonth,
                containerColor = if (inTrial || isFutureTrial) AntiqueGoldSoft else ForestEmeraldSoft,
                iconTint = if (inTrial || isFutureTrial) AntiqueGoldDark else ForestEmerald,
                size = 44.dp,
                iconSize = 20.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (strings.isBangla) "ট্রায়াল পিরিয়ড" else "Trial Period",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = CharcoalInk
                )
                if (ts != null && te != null && trialDays != null) {
                    val s = calc.formatDateLabel(ts, strings.isBangla)
                    val e = calc.formatDateLabel(te, strings.isBangla)
                    val daysPretty = if (strings.isBangla) "${calc.toBanglaDigits(trialDays)} দিন" else "$trialDays day${if (trialDays == 1) "" else "s"}"
                    val statusPrefix = when {
                        inTrial -> ""
                        isFutureTrial -> if (strings.isBangla) "নির্ধারিত: " else "Scheduled: "
                        isEndedTrial -> if (strings.isBangla) "সম্পন্ন: " else "Ended: "
                        else -> ""
                    }
                    Text(
                        text = "$statusPrefix$s – $e ($daysPretty)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (inTrial) ForestEmerald else if (isFutureTrial) AntiqueGoldDark else WarmSlate
                    )
                    Text(
                        text = if (strings.isBangla) {
                            "প্র্যাকটিস সময় — ফান্ড জরিমানা হবে না"
                        } else {
                            "Calibration window — no fund penalty"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                } else {
                    Text(
                        text = if (strings.isBangla) {
                            "বন্ধ আছে • ১–৩০ দিনের ট্রায়াল চালু করুন"
                        } else {
                            "Off • Tap to set a 1–30 day trial"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                }
            }
            OutlinedButton(
                onClick = onEditClick,
                shape = CircleShape,
                border = BorderStroke(1.dp, CardHairlineBorder),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.EditCalendar,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = CharcoalInk
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (hasTrialDates) {
                        if (strings.isBangla) "এডিট" else "Edit"
                    } else {
                        if (strings.isBangla) "সেট" else "Set"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = CharcoalInk
                )
            }
        }
    }
}

@Composable
fun ProgramScheduleSetupDialog(
    user: UserProfile,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (trialStartIso: String?, trialEndIso: String?, programStartIso: String?) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val calc = remember { GoalTimelineCalculator() }

    val existingDays = remember(user.trialStartDateIso, user.trialEndDateIso) {
        calc.computeTrialDurationDays(user.trialStartDateIso, user.trialEndDateIso)
    }

    var trialEnabled by remember {
        mutableStateOf(!user.trialStartDateIso.isNullOrBlank() && !user.trialEndDateIso.isNullOrBlank())
    }
    var trialStart by remember {
        mutableStateOf(user.trialStartDateIso?.takeIf { it.isNotBlank() } ?: today.toString())
    }
    var durationText by remember {
        mutableStateOf((existingDays ?: 7).toString())
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val (parsedDays, _) = remember(durationText) {
        calc.validateTrialDurationDays(durationText, strings.isBangla)
    }
    val computedTrialEnd = remember(trialStart, parsedDays) {
        parsedDays?.let { calc.computeTrialEndDateIso(trialStart, it) }
    }

    fun pickTrialStartDate() {
        val parsed = runCatching { LocalDate.parse(trialStart) }.getOrDefault(today)
        DatePickerDialog(
            context,
            { _, year, monthZeroBased, dayOfMonth ->
                trialStart = LocalDate.of(year, monthZeroBased + 1, dayOfMonth).toString()
            },
            parsed.year,
            parsed.monthValue - 1,
            parsed.dayOfMonth
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (strings.isBangla) "ট্রায়াল পিরিয়ড সেটআপ" else "Trial Period Setup")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (strings.isBangla) {
                        "ট্রায়াল চলাকালীন কোনো ফান্ড জরিমানা হবে না। ১ থেকে ৩০ দিনের মধ্যে যেকোনো মেয়াদ কাস্টমভাবে ঠিক করতে পারবেন।"
                    } else {
                        "No fund penalty applies during your trial. Choose any custom duration between 1 and 30 days."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = WarmSlate
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBangla) "ট্রায়াল পিরিয়ড চালু রাখুন" else "Enable Trial Period",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "প্র্যাকটিস সময় — ফান্ড জরিমানা হবে না"
                            } else {
                                "Calibration window — no fund penalty"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                    Switch(
                        checked = trialEnabled,
                        onCheckedChange = { trialEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PureCardWhite,
                            checkedTrackColor = AntiqueGold,
                            checkedBorderColor = AntiqueGoldDark,
                            uncheckedThumbColor = WarmSlate,
                            uncheckedTrackColor = SwitchOffTrack,
                            uncheckedBorderColor = WarmSlate
                        )
                    )
                }

                if (trialEnabled) {
                    HorizontalDivider(color = CardHairlineBorder)

                    Text(
                        text = if (strings.isBangla) "ট্রায়াল শুরুর তারিখ" else "Trial Start Date",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(
                        onClick = { pickTrialStartDate() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = AntiqueGoldDark)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = calc.formatDateLabel(trialStart, strings.isBangla, includeYear = true),
                            fontWeight = FontWeight.Bold,
                            color = CharcoalInk
                        )
                    }

                    Text(
                        text = if (strings.isBangla) {
                            "ট্রায়ালের মেয়াদ (১ – ৩০ দিন) *"
                        } else {
                            "Trial Duration (1 – 30 days) *"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(7, 14, 21, 30).forEach { preset ->
                            FilterChip(
                                selected = parsedDays == preset,
                                onClick = { durationText = preset.toString() },
                                label = {
                                    Text(
                                        text = if (strings.isBangla) {
                                            "${calc.toBanglaDigits(preset)} দিন"
                                        } else {
                                            "${preset}d"
                                        },
                                        fontWeight = if (parsedDays == preset) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            )
                        }
                    }

                    val isDurationInvalid = durationText.isNotBlank() && parsedDays == null
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = { raw ->
                            val filtered = calc.toEnglishDigits(raw).filter { it.isDigit() }.take(2)
                            durationText = filtered
                        },
                        label = {
                            Text(
                                if (strings.isBangla) "কাস্টম দিন লিখুন (১ থেকে ৩০)" else "Custom days (1 to 30)"
                            )
                        },
                        suffix = {
                            Text(if (strings.isBangla) "দিন" else "days")
                        },
                        isError = isDurationInvalid,
                        supportingText = if (isDurationInvalid) {
                            {
                                Text(
                                    if (strings.isBangla) "১ থেকে ৩০-এর মধ্যে সংখ্যা লিখুন"
                                    else "Enter a number between 1 and 30"
                                )
                            }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (parsedDays != null && computedTrialEnd != null) {
                        val startPretty = calc.formatDateLabel(trialStart, strings.isBangla)
                        val endPretty = calc.formatDateLabel(computedTrialEnd, strings.isBangla, includeYear = true)
                        val daysLabel = if (strings.isBangla) {
                            "${calc.toBanglaDigits(parsedDays)} দিন"
                        } else {
                            "$parsedDays day${if (parsedDays == 1) "" else "s"}"
                        }
                        Surface(
                            color = AntiqueGoldSoft,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AntiqueGold),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (strings.isBangla) {
                                        "📅 ট্রায়াল সময়কাল: $startPretty – $endPretty ($daysLabel)"
                                    } else {
                                        "📅 Trial Window: $startPretty – $endPretty ($daysLabel)"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AntiqueGoldDark
                                )
                                Text(
                                    text = if (strings.isBangla) {
                                        "গোলের শুরুর তারিখ প্রতিটি গোল তৈরি করার সময়ই সেট করতে পারবেন।"
                                    } else {
                                        "Goal start dates can be chosen directly when creating any goal."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CharcoalInk
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        color = WarmAlabaster,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (strings.isBangla) {
                                "ট্রায়াল চালু করলে ১ থেকে ৩০ দিনের মধ্যে যেকোনো কাস্টম সময়কাল ঠিক করতে পারবেন। গোলের তারিখ গোল সেট করার সময় নির্ধারণ করা যাবে।"
                            } else {
                                "Enable Trial to pick any custom duration from 1 to 30 days. Goal start dates are set inside the New Goal dialog."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    if (trialEnabled) {
                        val (validDays, errMsg) = calc.validateTrialDurationDays(durationText, strings.isBangla)
                        if (validDays == null || errMsg != null) {
                            validationError = errMsg
                        } else {
                            val endIso = calc.computeTrialEndDateIso(trialStart, validDays)
                            onSave(trialStart, endIso, user.programStartDateIso)
                        }
                    } else {
                        onSave(null, null, user.programStartDateIso)
                    }
                }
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

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
    )
}

@Composable
internal fun EditGoalDialog(
    goal: SmartGoal,
    onDismiss: () -> Unit,
    onSave: (title: String, targetValue: Double, unit: String, priorityRank: GoalPriorityRank) -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember(goal.id) { mutableStateOf(goal.title) }
    var targetText by remember(goal.id) { mutableStateOf(DecimalInputHelper.formatEditableNumber(goal.targetValue)) }
    var unit by remember(goal.id) { mutableStateOf(goal.unit) }
    var rank by remember(goal.id) { mutableStateOf(goal.priorityRank) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (strings.isBangla) "গোল এডিট করুন" else "Edit Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SegmentedTabRow(
                    options = listOf(
                        if (strings.isBangla) "১ম প্রাধান্য (৭০%)" else "1st Priority (70%)",
                        if (strings.isBangla) "২য় প্রাধান্য (৩০%)" else "2nd Priority (30%)"
                    ),
                    selectedIndex = if (rank == GoalPriorityRank.PRIMARY_MUST_DO) 0 else 1,
                    onSelect = {
                        rank = if (it == 0) GoalPriorityRank.PRIMARY_MUST_DO else GoalPriorityRank.SECONDARY_IMPORTANT
                    }
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (strings.isBangla) "গোলের নাম" else "Goal Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { targetText = DecimalInputHelper.sanitizeDecimalInput(it) },
                        label = { Text(if (strings.isBangla) "লক্ষ্য সংখ্যা" else "Target") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text(if (strings.isBangla) "একক" else "Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            val parsed = DecimalInputHelper.parseDecimalOrNull(targetText)
            Button(
                enabled = title.isNotBlank() && parsed != null && parsed > 0.0,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = { onSave(title.trim(), parsed!!, unit.trim().ifBlank { goal.unit }, rank) }
            ) {
                Text(if (strings.isBangla) "আপডেট করুন" else "Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (strings.isBangla) "বাতিল" else "Cancel") }
        }
    )
}

@Composable
private fun HorizonLockToggleBox(
    label: String,
    isLocked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        color = when {
            isLocked -> AntiqueGoldSoft
            enabled -> WarmAlabaster
            else -> WarmAlabaster.copy(alpha = 0.45f)
        },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isLocked) 1.5.dp else 1.dp,
            color = when {
                isLocked -> AntiqueGold
                enabled -> WarmSlate.copy(alpha = 0.35f)
                else -> CardHairlineBorder.copy(alpha = 0.4f)
            }
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                contentDescription = null,
                tint = when {
                    isLocked -> AntiqueGoldDark
                    enabled -> ForestEmeraldDark
                    else -> WarmSlate.copy(alpha = 0.45f)
                },
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isLocked) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    isLocked -> AntiqueGoldDark
                    enabled -> CharcoalInk
                    else -> WarmSlate.copy(alpha = 0.45f)
                }
            )
        }
    }
}

fun formatGoalNum(value: Double): String =
    DecimalInputHelper.formatGoalNumber(value)

/**
 * B-07: Shown when a previous calendar week has ended and the user needs to set the
 * next week's goal (Week 2: 8–14, Week 3: 15–21, Week 4: 22–28, or next Month Week 1: 1–7).
 */
@Composable
fun NextWeekPromptCard(
    prompt: NextWeekGoalPrompt,
    onSetupNextWeek: () -> Unit
) {
    val strings = LocalAppStrings.current
    val calc = remember { GoalTimelineCalculator() }
    val isPrimary = prompt.monthlyGoal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO
    val rangeLabel = remember(prompt.timeline, strings.isBangla) {
        calc.formatPeriodRangeLabel(prompt.timeline, strings.isBangla)
    }

    AccountabilityCard(
        topAccentColor = AntiqueGold,
        contentPadding = PaddingValues(14.dp)
    ) {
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
            StatusPillBadge(
                text = rangeLabel,
                tone = PillTone.GOLD
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = prompt.monthlyGoal.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (strings.isBangla) {
                "মাসিক লক্ষ্য: ${formatGoalNum(prompt.monthlyGoal.targetValue)} ${prompt.monthlyGoal.unit} • " +
                    "সম্পন্ন: ${formatGoalNum(prompt.monthlyCompletedSoFar)} • " +
                    "বাকি: ${formatGoalNum(prompt.remainingMonthlyTarget)} (${calc.toBanglaDigits(prompt.remainingWeeksInMonth)} সপ্তাহ)"
            } else {
                "Monthly: ${formatGoalNum(prompt.monthlyGoal.targetValue)} ${prompt.monthlyGoal.unit} • " +
                    "Done: ${formatGoalNum(prompt.monthlyCompletedSoFar)} • " +
                    "Left: ${formatGoalNum(prompt.remainingMonthlyTarget)} (${prompt.remainingWeeksInMonth}w left)"
            },
            style = MaterialTheme.typography.labelMedium,
            color = WarmSlate
        )

        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onSetupNextWeek,
            colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (strings.isBangla) {
                    "${prompt.timeline.weekTitleBn}-এর গোল দিন (সাজেশন: ${formatGoalNum(prompt.suggestedWeeklyTarget)} ${prompt.monthlyGoal.unit})"
                } else {
                    "Set ${prompt.timeline.weekTitleEn} Goal (Suggested: ${formatGoalNum(prompt.suggestedWeeklyTarget)} ${prompt.monthlyGoal.unit})"
                },
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * B-07: Dialog prompting the user to set the target (and optional focus title) for the newly
 * started calendar week, pre-filled with Remaining Monthly Quota ÷ Remaining Weeks (editable!).
 */
@Composable
fun SetNextWeekGoalDialog(
    prompt: NextWeekGoalPrompt,
    onDismiss: () -> Unit,
    onConfirm: (customTitle: String, weeklyTarget: Double) -> Unit
) {
    val strings = LocalAppStrings.current
    val calc = remember { GoalTimelineCalculator() }
    val rangeLabel = remember(prompt.timeline, strings.isBangla) {
        calc.formatPeriodRangeLabel(prompt.timeline, strings.isBangla)
    }
    var titleText by remember(prompt.monthlyGoal.id, prompt.timeline.weekStartIso) {
        mutableStateOf(prompt.monthlyGoal.title)
    }
    var targetText by remember(prompt.monthlyGoal.id, prompt.timeline.weekStartIso) {
        mutableStateOf(DecimalInputHelper.formatEditableNumber(prompt.suggestedWeeklyTarget))
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "পরবর্তী সপ্তাহের গোল সেট করুন"
                else "Set Next Week's Goal"
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = ForestEmeraldSoft,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "📅 $rangeLabel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ForestEmeraldDark
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "মাসিক লক্ষ্য: ${formatGoalNum(prompt.monthlyGoal.targetValue)} ${prompt.monthlyGoal.unit} • সম্পন্ন: ${formatGoalNum(prompt.monthlyCompletedSoFar)} • বাকি: ${formatGoalNum(prompt.remainingMonthlyTarget)}"
                            } else {
                                "Monthly: ${formatGoalNum(prompt.monthlyGoal.targetValue)} ${prompt.monthlyGoal.unit} • Done: ${formatGoalNum(prompt.monthlyCompletedSoFar)} • Left: ${formatGoalNum(prompt.remainingMonthlyTarget)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ForestEmeraldDark
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "বাকি ${calc.toBanglaDigits(prompt.remainingWeeksInMonth)} সপ্তাহ হিসেবে সাজেশন: ${formatGoalNum(prompt.suggestedWeeklyTarget)} ${prompt.monthlyGoal.unit} (আপনি চাইলে কম-বেশি করতে পারবেন)"
                            } else {
                                "Suggested across ${prompt.remainingWeeksInMonth} remaining week(s): ${formatGoalNum(prompt.suggestedWeeklyTarget)} ${prompt.monthlyGoal.unit} (freely editable)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                }

                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = {
                        Text(if (strings.isBangla) "এই সপ্তাহের গোলের নাম" else "Weekly Goal Title")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = DecimalInputHelper.sanitizeDecimalInput(it) },
                    label = {
                        Text(
                            if (strings.isBangla) {
                                "এই সপ্তাহের লক্ষ্য (${prompt.monthlyGoal.unit})"
                            } else {
                                "This Week's Target (${prompt.monthlyGoal.unit})"
                            }
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val parsed = DecimalInputHelper.parseDecimalOrNull(targetText)
                    if (titleText.isBlank()) {
                        validationError = if (strings.isBangla) "অনুগ্রহ করে গোলের নাম লিখুন।" else "Please enter a goal title."
                    } else if (parsed == null || parsed <= 0.0) {
                        validationError = if (strings.isBangla) "অনুগ্রহ করে ০-এর বেশি সঠিক লক্ষ্য সংখ্যা লিখুন।" else "Please enter a valid target greater than 0."
                    } else {
                        onConfirm(titleText.trim(), parsed)
                    }
                }
            ) {
                Text(if (strings.isBangla) "সপ্তাহের গোল সেভ করুন" else "Save Week Goal")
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

/**
 * B-07: End-of-Month Buffer / Catch-up / Review Card (Days 29..31).
 * Shows ONLY the remaining 1–3 buffer days of the calendar month. Any progress logged here
 * adds directly into the Monthly Goal (and automatically rolls up to Quarter & 6-Month).
 */
@Composable
fun MonthlyBufferCatchUpCard(
    item: BufferCatchUpItem,
    directLogsForMonthlyGoal: List<DailyProgressLog>,
    onSelectBufferDay: (SelectedDayForGoal) -> Unit
) {
    val strings = LocalAppStrings.current
    val calc = remember { GoalTimelineCalculator() }
    val goal = item.monthlyGoal
    val isPrimary = goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO
    val bufferDates = remember(item.timeline) { item.timeline.days.map { it.dateIso }.toSet() }
    val bufferUnitsByDate = remember(directLogsForMonthlyGoal, bufferDates) {
        directLogsForMonthlyGoal
            .filter { (it.makeupForDateIso ?: it.logDateIso) in bufferDates }
            .groupBy { it.makeupForDateIso ?: it.logDateIso }
            .mapValues { (_, list) -> list.sumOf { it.completedUnits } }
    }
    val goalOnTarget = goal.isOnTarget

    AccountabilityCard(
        topAccentColor = if (item.isMonthlyGoalComplete) ForestEmerald else AntiqueGold,
        contentPadding = PaddingValues(14.dp)
    ) {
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
            StatusPillBadge(
                text = if (strings.isBangla) item.timeline.compactHeaderBn else item.timeline.compactHeaderEn,
                tone = PillTone.GOLD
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
                .height(7.dp)
                .clip(CircleShape),
            color = if (goalOnTarget) ForestEmerald else CrimsonDestructive,
            trackColor = WarmSurfaceContainer
        )

        Spacer(modifier = Modifier.height(6.dp))
        Surface(
            color = if (item.isMonthlyGoalComplete) ForestEmeraldSoft else AntiqueGoldSoft,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (item.isMonthlyGoalComplete) {
                    if (strings.isBangla) {
                        "🎉 মাসিক লক্ষ্য ১০০% পূর্ণ! এই ${calc.toBanglaDigits(item.timeline.bufferDaysCount)} দিন রিভিউ ও বিশ্রামের জন্য ☕"
                    } else {
                        "🎉 Monthly goal 100% complete! Enjoy these ${item.timeline.bufferDaysCount} review/buffer days ☕"
                    }
                } else {
                    if (strings.isBangla) {
                        "⏳ মাসের বাকি ${calc.toBanglaDigits(item.timeline.bufferDaysCount)} দিন (বাফার) • বাকি ${formatGoalNum(item.remainingMonthlyTarget)} ${goal.unit} যোগ করলে মাসিক গোলে যুক্ত হবে"
                    } else {
                        "⏳ ${item.timeline.bufferDaysCount} buffer day(s) left • Log up to ${formatGoalNum(item.remainingMonthlyTarget)} ${goal.unit} directly toward this month"
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (item.isMonthlyGoalComplete) ForestEmeraldDark else AntiqueGoldDark,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        val rollingSevenDays = remember(item.timeline) {
            val todayIso = item.timeline.days.firstOrNull { it.isToday }?.dateIso
                ?: item.timeline.weekEndIso
            calc.buildGoalSevenDayInputSlots(todayIso)
        }
        val rollingDateSet = remember(rollingSevenDays) {
            rollingSevenDays.map { it.dateIso }.toSet()
        }
        val rollingUnitsByDate = remember(directLogsForMonthlyGoal, rollingDateSet) {
            directLogsForMonthlyGoal
                .filter { (it.makeupForDateIso ?: it.logDateIso) in rollingDateSet }
                .groupBy { it.makeupForDateIso ?: it.logDateIso }
                .mapValues { (_, list) -> list.sumOf { it.completedUnits } }
        }
        CompactWeeklySevenDayBar(
            timeline = item.timeline,
            daysOverride = rollingSevenDays,
            unitsByDateIso = rollingUnitsByDate,
            onSelectDay = { slot ->
                val existingOnDay = rollingUnitsByDate[slot.dateIso] ?: 0.0
                val otherInMonth = DecimalInputHelper.roundTo2((goal.currentValue - existingOnDay).coerceAtLeast(0.0))
                onSelectBufferDay(
                    SelectedDayForGoal(
                        weeklyGoal = goal,
                        daySlot = slot,
                        existingDayUnits = existingOnDay,
                        otherDaysUnitsInWeek = otherInMonth
                    )
                )
            }
        )
    }
}

private fun compactUnitBadge(value: Double): String = when {
    value >= 10_000.0 -> "${(value / 1_000.0).toInt()}k"
    value >= 1_000.0 -> {
        val kRounded = kotlin.math.round((value / 1_000.0) * 10.0) / 10.0
        if (kRounded % 1.0 == 0.0) "${kRounded.toInt()}k" else "${kRounded}k"
    }
    else -> DecimalInputHelper.formatEditableNumber(value)
}

@Composable
private fun rememberIsKeyboardOpen(): Boolean {
    val view = LocalView.current
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    var layoutKeyboardOpen by remember { mutableStateOf(false) }

    DisposableEffect(view) {
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            val rect = android.graphics.Rect()
            view.getWindowVisibleDisplayFrame(rect)
            val screenHeight = view.rootView.height
            val keypadHeight = screenHeight - rect.bottom
            layoutKeyboardOpen = screenHeight > 0 && keypadHeight > screenHeight * 0.15
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        onDispose {
            view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
        }
    }

    return imeBottom > 0 || layoutKeyboardOpen
}
