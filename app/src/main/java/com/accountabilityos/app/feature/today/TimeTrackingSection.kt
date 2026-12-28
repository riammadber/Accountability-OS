package com.accountabilityos.app.feature.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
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
import com.accountabilityos.domain.model.TimeTrackingSummary
import com.accountabilityos.domain.usecase.DecimalInputHelper

@Composable
internal fun DailyTimeTrackingCard(
    timeSummary: TimeTrackingSummary,
    dateLabel: String = "",
    isLocked: Boolean = false,
    onOpenTimeDialog: () -> Unit
) {
    val strings = LocalAppStrings.current
    val hasPlan = timeSummary.hasPlan
    val statusColor = when {
        !hasPlan -> WarmSlate
        timeSummary.isOnTarget -> ForestEmerald
        else -> CrimsonDestructive
    }

    AccountabilityCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                CircularIconBadge(
                    icon = Icons.Outlined.Schedule,
                    containerColor = if (hasPlan) statusColor.copy(alpha = 0.12f) else ForestEmeraldSoft,
                    iconTint = if (hasPlan) statusColor else ForestEmerald,
                    size = 42.dp,
                    iconSize = 20.dp
                )
                Column {
                    Text(
                        text = if (dateLabel.isNotBlank()) "Time Tracking ($dateLabel)" else if (strings.isBangla) "Time Tracking (সময়ের হিসাব)" else "Time Tracking",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (strings.isBangla) {
                            "পরিকল্পনা বনাম বাস্তব কাজের সময়"
                        } else {
                            "Planned vs Actual Worked"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                }
            }

            if (hasPlan) {
                val pctLabel = DecimalInputHelper.formatPercentOneDecimal(timeSummary.completionPercent)
                StatusPillBadge(
                    text = if (timeSummary.isOnTarget) {
                        "$pctLabel • On Target"
                    } else {
                        "$pctLabel • Below Target"
                    },
                    tone = if (timeSummary.isOnTarget) PillTone.EMERALD else PillTone.CRIMSON
                )
            } else {
                StatusPillBadge(
                    text = if (strings.isBangla) "সেট করা হয়নি" else "Not Set",
                    tone = PillTone.SLATE
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (hasPlan) {
            val plannedStr = DecimalInputHelper.formatDurationHm(timeSummary.plannedMinutes, strings.isBangla)
            val actualStr = DecimalInputHelper.formatDurationHm(timeSummary.actualMinutes, strings.isBangla)

            Surface(
                color = WarmAlabaster,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (strings.isBangla) "পরিকল্পিত" else "Planned",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                        Text(
                            text = plannedStr,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalInk
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (strings.isBangla) "বাস্তবে কাজ হয়েছে" else "Worked",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                        Text(
                            text = actualStr,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = {
                    (timeSummary.completionPercent.toFloat() / 100f).coerceIn(0f, 1f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape),
                color = statusColor,
                trackColor = WarmSurfaceContainer
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        FilledTonalButton(
            onClick = onOpenTimeDialog,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (isLocked) CrimsonSoft else MintSurfaceTonal,
                contentColor = if (isLocked) CrimsonDestructive else if (hasPlan) statusColor else ForestEmeraldDark
            ),
            border = BorderStroke(
                1.dp,
                if (isLocked) CrimsonDestructive.copy(alpha = 0.35f)
                else if (hasPlan) statusColor.copy(alpha = 0.35f)
                else CardHairlineBorder
            )
        ) {
            Icon(
                imageVector = if (isLocked) Icons.Outlined.Lock else Icons.Outlined.Timer,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isLocked) {
                    if (strings.isBangla) "এই তারিখের সময় লকড" else "Locked Past Midnight"
                } else if (hasPlan) {
                    if (strings.isBangla) "কাজের সময় যোগ / আপডেট করুন" else "Update Time Log"
                } else {
                    if (strings.isBangla) "পরিকল্পিত ও কাজের সময় লিখুন" else "Set Planned & Worked Time"
                },
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun TimeTrackingDialog(
    currentSummary: TimeTrackingSummary,
    onDismiss: () -> Unit,
    onSave: (plannedMinutes: Int, actualMinutes: Int, note: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val initialPlannedH = if (currentSummary.plannedMinutes > 0) currentSummary.plannedMinutes / 60 else 2
    val initialPlannedM = if (currentSummary.plannedMinutes > 0) currentSummary.plannedMinutes % 60 else 0
    val hasExistingActual = currentSummary.actualMinutes > 0

    var plannedHoursText by remember(currentSummary.dateIso, currentSummary.plannedMinutes) {
        mutableStateOf(initialPlannedH.toString())
    }
    var plannedMinsText by remember(currentSummary.dateIso, currentSummary.plannedMinutes) {
        mutableStateOf(initialPlannedM.toString())
    }
    // mode 0 = set exact worked total, mode 1 = add session to existing worked time
    var mode by remember(currentSummary.dateIso, hasExistingActual) {
        mutableIntStateOf(if (hasExistingActual) 1 else 0)
    }
    var workedHoursText by remember(currentSummary.dateIso, mode, currentSummary.actualMinutes) {
        mutableStateOf(
            if (mode == 0 && hasExistingActual) (currentSummary.actualMinutes / 60).toString() else ""
        )
    }
    var workedMinsText by remember(currentSummary.dateIso, mode, currentSummary.actualMinutes) {
        mutableStateOf(
            if (mode == 0 && hasExistingActual) (currentSummary.actualMinutes % 60).toString() else ""
        )
    }
    var note by remember(currentSummary.dateIso, currentSummary.note) {
        mutableStateOf(currentSummary.note)
    }
    var validationError by remember(currentSummary.dateIso) { mutableStateOf<String?>(null) }
    val validator = remember { com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase() }

    val pH = plannedHoursText.toIntOrNull() ?: 0
    val pM = plannedMinsText.toIntOrNull() ?: 0
    val plannedTotalMin = pH * 60 + pM

    val wH = workedHoursText.toIntOrNull() ?: 0
    val wM = workedMinsText.toIntOrNull() ?: 0
    val enteredWorkedMin = wH * 60 + wM
    val resultingActualMin = if (mode == 1) currentSummary.actualMinutes + enteredWorkedMin else enteredWorkedMin

    val previewPercent = if (plannedTotalMin > 0) {
        DecimalInputHelper.roundTo1((resultingActualMin.toDouble() * 100.0) / plannedTotalMin.toDouble())
    } else 0.0
    val previewOnTarget = plannedTotalMin > 0 && previewPercent >= 80.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (strings.isBangla) "সময়ের হিসাব (Time Tracking)" else "Daily Time Tracking")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (strings.isBangla) "পরিকল্পিত সময় (Planned):" else "Planned Time:",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = plannedHoursText,
                        onValueChange = { v -> plannedHoursText = DecimalInputHelper.sanitizeWholeNumberInput(v, 2) },
                        label = { Text(if (strings.isBangla) "ঘণ্টা" else "Hours") },
                        placeholder = { Text("2") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = plannedMinsText,
                        onValueChange = { v -> plannedMinsText = DecimalInputHelper.sanitizeWholeNumberInput(v, 2) },
                        label = { Text(if (strings.isBangla) "মিনিট (০–৫৯)" else "Minutes") },
                        placeholder = { Text("0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (hasExistingActual) {
                    Text(
                        text = if (strings.isBangla) {
                            "ইতিমধ্যে কাজ হয়েছে: ${DecimalInputHelper.formatDurationHm(currentSummary.actualMinutes, true)}"
                        } else {
                            "Already logged: ${DecimalInputHelper.formatDurationHm(currentSummary.actualMinutes, false)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = ForestEmeraldDark
                    )
                    SegmentedTabRow(
                        options = if (strings.isBangla) {
                            listOf("মোট সময় সেট", "+ সেশন যোগ")
                        } else {
                            listOf("Set Total", "+ Add Session")
                        },
                        selectedIndex = mode,
                        onSelect = { mode = it }
                    )
                }

                Text(
                    text = if (mode == 1) {
                        if (strings.isBangla) "নতুন কাজের সময় যোগ করুন:" else "Add Worked Session:"
                    } else {
                        if (strings.isBangla) "বাস্তবে মোট কাজ হয়েছে (Worked):" else "Actual Time Worked:"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = workedHoursText,
                        onValueChange = { v -> workedHoursText = DecimalInputHelper.sanitizeWholeNumberInput(v, 2) },
                        label = { Text(if (strings.isBangla) "ঘণ্টা" else "Hours") },
                        placeholder = { Text("1") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = workedMinsText,
                        onValueChange = { v -> workedMinsText = DecimalInputHelper.sanitizeWholeNumberInput(v, 2) },
                        label = { Text(if (strings.isBangla) "মিনিট (০–৫৯)" else "Minutes") },
                        placeholder = { Text("35") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (plannedTotalMin > 0) {
                    val badgeColor = if (previewOnTarget) ForestEmeraldSoft else CrimsonSoft
                    val textColor = if (previewOnTarget) ForestEmeraldDark else CrimsonDestructive
                    Surface(
                        color = badgeColor,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (strings.isBangla) {
                                "লাইভ হিসাব: ${DecimalInputHelper.formatPercentOneDecimal(previewPercent)} (${if (previewOnTarget) "সবুজ • On Target ≥৮০%" else "লাল • Below Target <৮০%"})"
                            } else {
                                "Preview: ${DecimalInputHelper.formatPercentOneDecimal(previewPercent)} (${if (previewOnTarget) "Green • On Target" else "Red • Below Target"})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(if (strings.isBangla) "কাজের নোট (ঐচ্ছিক)" else "Note (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val err = validator.validateTimeTrackingInput(
                        plannedTotalMin = plannedTotalMin,
                        enteredWorkedMin = enteredWorkedMin,
                        hasExistingActual = hasExistingActual,
                        isAddSessionMode = mode == 1,
                        isBangla = strings.isBangla,
                        plannedMinsPart = pM,
                        workedMinsPart = wM,
                        resultingActualMin = resultingActualMin
                    )
                    if (err != null) {
                        validationError = err
                    } else {
                        onSave(plannedTotalMin, resultingActualMin, note)
                    }
                }
            ) {
                Text(if (strings.isBangla) "সেভ করুন" else "Save", color = Color.White)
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
