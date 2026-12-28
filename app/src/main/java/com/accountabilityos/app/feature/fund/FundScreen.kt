package com.accountabilityos.app.feature.fund

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.FundDestination
import com.accountabilityos.domain.model.MonthlyFundEntry
import com.accountabilityos.domain.model.UnlockableFeature
import com.accountabilityos.domain.usecase.DecimalInputHelper
import java.text.NumberFormat
import java.util.Locale

@Composable
fun FundScreen(
    state: AccountabilityUiState,
    onUpdateMonthlyIncome: (Long) -> Unit,
    onResetDemoFundLedger: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val vaultUnlocked = UnlockableFeature.FINANCIAL_VAULT_SADAQAH in state.unlockedFeatures
    val exportReportUnlocked = UnlockableFeature.CUSTOM_GOAL_TEMPLATES in state.unlockedFeatures

    var showEditIncomeDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val income = state.user.privateMonthlyIncomeBdt
    val opening10Pct = (income * 10) / 100L
    val monthly5Pct = (income * 5) / 100L
    val fullSixMonthReward35Pct = opening10Pct + (monthly5Pct * 5)

    val myForfeitedSadaqahBdt = state.fundSummary.forfeitedToSadaqahBdt
    val latestSadaqah = state.sadaqahDisbursements.firstOrNull()
    val hasDemoHistory = state.hasDefaultFundData

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header + Editable Private Income Chip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.fundScreenTitle,
                    style = MaterialTheme.typography.headlineMedium
                )
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = if (vaultUnlocked) ForestEmeraldSoft else WarmSurfaceContainer,
                    modifier = if (vaultUnlocked) {
                        Modifier.clickable { showEditIncomeDialog = true }
                    } else {
                        Modifier
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = if (strings.isBangla) {
                                "আয়: ৳ ${formatBdt(income)}"
                            } else {
                                "Income: ৳ ${formatBdt(income)}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = ForestEmeraldDark
                        )
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit Income",
                            tint = ForestEmeraldDark,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (state.user.isInTrialPeriod(state.todayDate)) {
            item {
                AccountabilityCard(
                    containerColor = AntiqueGoldSoft,
                    borderColor = AntiqueGold
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "🧪 ট্রায়াল পিরিয়ড চলছে (${state.user.trialStartDateIso} – ${state.user.trialEndDateIso})"
                        } else {
                            "🧪 Trial Period Active (${state.user.trialStartDateIso} – ${state.user.trialEndDateIso})"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = AntiqueGoldDark
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (strings.isBangla) {
                            "ট্রায়াল চলাকালীন কোনো বাধ্যতামূলক ফান্ড বা সাদাকা জরিমানা কাটা হবে না। আপনার ৬ মাসের গোল শুরু (${state.user.programStartDateIso ?: "গোল সেট করার সময় নির্ধারিত"}) থেকে মাস ১ (১০% ওপেনিং) শুরু হবে।"
                        } else {
                            "No mandatory pledge or Sadaqah forfeiture applies during Trial. Month 1 (10% opening) begins on your 6-Month goal start date (${state.user.programStartDateIso ?: "set when creating a goal"})."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CharcoalInk
                    )
                }
            }
        }

        if (!vaultUnlocked) {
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
                                "ফান্ড লেজার ফিচারটি বর্তমানে ম্যানেজার কর্তৃক লক করা আছে।"
                            } else {
                                "Financial Vault is currently locked by the Group Manager."
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        } else {
            // 2. Dual Equal-Height Balance Summary Row (Emerald Personal Vault + Clean White Sadaqah Transfer)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AccountabilityCard(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        containerColor = ForestEmerald,
                        borderColor = ForestEmeraldDark
                    ) {
                        Column(modifier = Modifier.fillMaxHeight()) {
                            Text(
                                text = if (strings.isBangla) "আমার Personal Vault" else "My Personal Vault",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "৳ ${formatBdt(state.fundSummary.personalVaultBalanceBdt)}",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = strings.personalVaultSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }

                    AccountabilityCard(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        containerColor = PureCardWhite,
                        borderColor = CardHairlineBorder
                    ) {
                        Column(modifier = Modifier.fillMaxHeight()) {
                            Text(
                                text = if (strings.isBangla) "আমার সাদাকা স্থানান্তর" else "Sadaqah Transfer",
                                style = MaterialTheme.typography.labelLarge,
                                color = WarmSlate
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "৳ ${formatBdt(myForfeitedSadaqahBdt)}",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = CharcoalInk
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (latestSadaqah != null) {
                                    if (strings.isBangla) {
                                        "পুরো গ্রুপের সাদাকা পুল: ৳ ${formatBdt(latestSadaqah.totalSadaqahBdt)}"
                                    } else {
                                        "Group Sadaqah Pool: ৳ ${formatBdt(latestSadaqah.totalSadaqahBdt)}"
                                    }
                                } else {
                                    if (strings.isBangla) "<৮০% হলে ১০% এখানে যোগ হবে" else "10% routes here if <80%"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSlate
                            )
                        }
                    }
                }
            }

            // 3. Clean 2-Column Income Breakdown Table Card
            item {
                AccountabilityCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = ForestEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "আপনার ৳ ${formatBdt(income)} মাসিক আয়ের হিসাব"
                            } else {
                                "Breakdown for ৳ ${formatBdt(income)} Monthly Income"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FundBreakdownRow(
                            label = if (strings.isBangla) "১ম মাস (১০% শুরু জমা)" else "Month 1 (10% opening)",
                            value = if (strings.isBangla) "৳ ${formatBdt(opening10Pct)} → পার্সোনাল" else "৳ ${formatBdt(opening10Pct)} → Personal"
                        )
                        FundBreakdownRow(
                            label = if (strings.isBangla) "২য়–৬ষ্ঠ সফল মাস (≥৮০%)" else "Months 2–6 passed (≥80%)",
                            value = if (strings.isBangla) "৳ ${formatBdt(monthly5Pct)}/মাস → পার্সোনাল" else "৳ ${formatBdt(monthly5Pct)}/mo → Personal"
                        )
                        FundBreakdownRow(
                            label = if (strings.isBangla) "ব্যর্থ মাস (<৮০% → ১০%)" else "Failed month (<80% → 10%)",
                            value = if (strings.isBangla) "৳ ${formatBdt(opening10Pct)} → সাদাকা" else "৳ ${formatBdt(opening10Pct)} → Sadaqah"
                        )
                        HorizontalDivider(color = CardHairlineBorder)
                        FundBreakdownRow(
                            label = if (strings.isBangla) "৬ মাসের পূর্ণ সেলফ-রিওয়ার্ড (৩৫%)" else "Full 6-month Self-Reward (35%)",
                            value = "৳ ${formatBdt(fullSixMonthReward35Pct)}",
                            highlightValue = true
                        )
                    }
                }
            }

            // 4. Reset Demo History Button (if demo months are present)
            if (hasDemoHistory) {
                item {
                    OutlinedButton(
                        onClick = { showResetConfirmDialog = true },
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
                                "ডিফল্ট ডেমো ইতিহাস মুছে ১ম মাস (৳ ${formatBdt(opening10Pct)}) থেকে শুরু করুন"
                            } else {
                                "Clear Demo History & Start Fresh at Month 1 (৳ ${formatBdt(opening10Pct)})"
                            },
                            color = CrimsonDestructive
                        )
                    }
                }
            }

            // 5. 6-Month Accountability Ledger Table
            item {
                Text(
                    text = strings.sixMonthLedgerTitle,
                    style = MaterialTheme.typography.titleLarge
                )
            }

            item {
                AccountabilityCard(
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 14.dp)
                ) {
                    state.fundSummary.entries.forEachIndexed { idx, entry ->
                        if (idx > 0) {
                            HorizontalDivider(color = CardHairlineBorder)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = localizedFundEntryTitle(entry, strings.isBangla),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "৳ ${formatBdt(entry.amountBdt)} (${entry.pledgeRatePercent}% of ৳ ${formatBdt(income)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                            }

                            when {
                                entry.isCurrentActiveMonth -> {
                                    StatusPillBadge(
                                        text = if (strings.isBangla) "চলমান" else "In Progress",
                                        tone = PillTone.EMERALD
                                    )
                                }

                                entry.destination == FundDestination.PERSONAL_FUND -> {
                                    StatusPillBadge(
                                        text = if (strings.isBangla) {
                                            entry.destination.titleBn
                                        } else {
                                            entry.destination.titleEn
                                        },
                                        tone = PillTone.EMERALD
                                    )
                                }

                                else -> {
                                    StatusPillBadge(
                                        text = if (strings.isBangla) {
                                            entry.destination.titleBn
                                        } else {
                                            entry.destination.titleEn
                                        },
                                        tone = PillTone.TERRACOTTA
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Sadaqah Jariyah Achiever Attribution Card
            latestSadaqah?.let { sadaqah ->
                item {
                    AccountabilityCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VolunteerActivism,
                                contentDescription = null,
                                tint = AntiqueGoldDark
                            )
                            Text(
                                text = strings.sadaqahCreditTitle,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (strings.isBangla) {
                                "পুরো গ্রুপের যেসব সদস্য <৮০% করেছে তাদের জমা থেকে মোট ৳ ${formatBdt(sadaqah.totalSadaqahBdt)} সাদাকা করা হয়েছে:"
                            } else {
                                "Donated from all group members who scored <80% (৳ ${formatBdt(sadaqah.totalSadaqahBdt)} total):"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = WarmSlate
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${sadaqah.welfareProjectTitle} • ${strings.verifiedReceiptLabel}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = ForestEmeraldDark
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            sadaqah.creditedAchieverNames.forEach { name ->
                                StatusPillBadge(text = name, tone = PillTone.OUTLINE)
                            }
                        }
                    }
                }
            }

            if (exportReportUnlocked) {
                item {
                    OutlinedButton(
                        onClick = {
                            val summary = buildString {
                                appendLine(
                                    if (strings.isBangla) "📊 GoalFlow — মাসিক রিপোর্ট (${state.user.fullName})"
                                    else "📊 GoalFlow — Monthly Report (${state.user.fullName})"
                                )
                                appendLine("Overall: ${DecimalInputHelper.formatPercentOneDecimal(state.goalFlowSummary.overallPercent)} | Goal: ${DecimalInputHelper.formatPercentOneDecimal(state.goalFlowSummary.goalScore.weightedPercent)} | Habit: ${DecimalInputHelper.formatPercentOneDecimal(state.goalFlowSummary.habitScore.weightedPercent)}")
                                appendLine("Personal Vault: ৳ ${formatBdt(state.fundSummary.personalVaultBalanceBdt)} | Sadaqah: ৳ ${formatBdt(myForfeitedSadaqahBdt)}")
                            }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            context.startActivity(
                                Intent.createChooser(
                                    shareIntent,
                                    if (strings.isBangla) "মাসিক রিপোর্ট শেয়ার করুন" else "Export Monthly Report"
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, CardHairlineBorder)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            tint = ForestEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (strings.isBangla) "মাসিক রিপোর্ট এক্সপোর্ট / শেয়ার করুন" else "Export / Share Monthly Report",
                            fontWeight = FontWeight.SemiBold,
                            color = ForestEmeraldDark
                        )
                    }
                }
            }
        }
    }

    if (showEditIncomeDialog) {
        var text by remember(income) { mutableStateOf(income.toString()) }
        var validationError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showEditIncomeDialog = false },
            title = {
                Text(if (strings.isBangla) "মাসিক আয় আপডেট করুন" else "Update Monthly Income")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.monthlyIncomePrivacyHint,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v -> text = DecimalInputHelper.sanitizeWholeNumberInput(v) },
                        label = { Text(strings.monthlyIncomeLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = text.toLongOrNull()
                        if (parsed == null || parsed <= 0L) {
                            validationError = if (strings.isBangla) {
                                "অনুগ্রহ করে আপনার মাসিক আয় (০-এর বেশি) সঠিকভাবে লিখুন।"
                            } else {
                                "Please enter a valid monthly income greater than 0."
                            }
                        } else {
                            onUpdateMonthlyIncome(parsed)
                            showEditIncomeDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
                ) {
                    Text(if (strings.isBangla) "সংরক্ষণ" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditIncomeDialog = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )

        ValidationWarningPopup(
            message = validationError,
            onDismiss = { validationError = null }
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = {
                Text(
                    if (strings.isBangla) "ডেমো ফান্ড ইতিহাস রিসেট করবেন?"
                    else "Reset Demo Fund History?"
                )
            },
            text = {
                Text(
                    if (strings.isBangla) {
                        "উদাহরণের ৬ মাসের পুরনো তালিকা ও ১২,০০০ টাকার গ্রুপ সাদাকা ডেমো মুছে যাবে এবং আপনার ৳ ${formatBdt(income)} আয়ের ভিত্তিতে শুধু ১ম মাস (১০% = ৳ ${formatBdt(opening10Pct)}) থেকে নতুন হিসাব শুরু হবে।"
                    } else {
                        "Clears the 6-month sample history & ৳ 12,000 demo group pool, starting cleanly at Month 1 (10% = ৳ ${formatBdt(opening10Pct)})."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetDemoFundLedger()
                        showResetConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                ) {
                    Text(if (strings.isBangla) "হ্যাঁ, ১ম মাস থেকে শুরু করুন" else "Start Fresh")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun FundBreakdownRow(
    label: String,
    value: String,
    highlightValue: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlightValue) CharcoalInk else WarmSlate,
            fontWeight = if (highlightValue) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (highlightValue) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlightValue) ForestEmeraldDark else CharcoalInk,
            softWrap = false,
            maxLines = 1
        )
    }
}

private fun localizedFundEntryTitle(
    entry: MonthlyFundEntry,
    isBangla: Boolean
): String {
    val raw = entry.monthDisplayLabel
    val isStandardAutoLabel = entry.isCurrentActiveMonth ||
        raw.contains("শুরু জমা") ||
        raw.contains("মাস ") ||
        raw.startsWith("Month ")
    if (!isStandardAutoLabel && raw.isNotBlank()) return raw

    val calc = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
    return if (isBangla) {
        val mNum = calc.toBanglaDigits(entry.monthNumberInCycle)
        val rate = calc.toBanglaDigits(entry.pledgeRatePercent)
        val kind = if (entry.isOpeningDeposit || entry.monthNumberInCycle == 1) "শুরু জমা" else "জমা"
        val activeSuffix = if (entry.isCurrentActiveMonth) {
            " (চলমান: ${calc.toBanglaDigits(entry.completionPercentage)}%)"
        } else {
            ""
        }
        "মাস $mNum · $rate% $kind$activeSuffix"
    } else {
        val kind = if (entry.isOpeningDeposit || entry.monthNumberInCycle == 1) "Opening Deposit" else "Deposit"
        val activeSuffix = if (entry.isCurrentActiveMonth) {
            " (Active: ${entry.completionPercentage}%)"
        } else {
            ""
        }
        "Month ${entry.monthNumberInCycle} · ${entry.pledgeRatePercent}% $kind$activeSuffix"
    }
}

private fun formatBdt(amount: Long): String =
    NumberFormat.getNumberInstance(Locale.US).format(amount)
