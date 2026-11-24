package com.accountabilityos.app.feature.fund

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.FundDestination
import com.accountabilityos.domain.model.UnlockableFeature
import java.text.NumberFormat
import java.util.Locale

@Composable
fun FundScreen(
    state: AccountabilityUiState,
    onUpdateMonthlyIncome: (Long) -> Unit,
    onResetDemoFundLedger: () -> Unit
) {
    val strings = LocalAppStrings.current
    val vaultUnlocked = UnlockableFeature.FINANCIAL_VAULT_SADAQAH in state.unlockedFeatures

    var showEditIncomeDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val income = state.user.privateMonthlyIncomeBdt
    val opening10Pct = (income * 10) / 100L
    val monthly5Pct = (income * 5) / 100L
    val fullSixMonthReward35Pct = opening10Pct + (monthly5Pct * 5)

    val myForfeitedSadaqahBdt = state.fundSummary.forfeitedToSadaqahBdt
    val latestSadaqah = state.sadaqahDisbursements.firstOrNull()
    val hasDemoHistory = state.fundSummary.entries.size > 1 || latestSadaqah != null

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
                    color = ForestEmeraldSoft,
                    modifier = Modifier.clickable { showEditIncomeDialog = true }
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
            // 2. Dual Balance Summary Row (My Personal Vault vs My Sadaqah + Group Sadaqah)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AccountabilityCard(
                        modifier = Modifier.weight(1f),
                        containerColor = ForestEmerald,
                        borderColor = ForestEmeraldDark
                    ) {
                        Text(
                            text = if (strings.isBangla) "আমার Personal Vault" else "My Personal Vault",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "৳ ${formatBdt(state.fundSummary.personalVaultBalanceBdt)}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.personalVaultSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }

                    AccountabilityCard(
                        modifier = Modifier.weight(1f),
                        containerColor = AntiqueGoldSoft,
                        borderColor = AntiqueGold
                    ) {
                        Text(
                            text = if (strings.isBangla) "আমার সাদাকা স্থানান্তর" else "My Sadaqah Transfer",
                            style = MaterialTheme.typography.labelLarge,
                            color = AntiqueGoldDark
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "৳ ${formatBdt(myForfeitedSadaqahBdt)}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CharcoalInk
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (latestSadaqah != null) {
                                if (strings.isBangla) {
                                    "পুরো গ্রুপের মোট সাদাকা পুল: ৳ ${formatBdt(latestSadaqah.totalSadaqahBdt)}"
                                } else {
                                    "Whole Group Sadaqah Pool: ৳ ${formatBdt(latestSadaqah.totalSadaqahBdt)}"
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

            // 3. Crystal-Clear Income Breakdown Formula Card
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
                                "আপনার ৳ ${formatBdt(income)} মাসিক আয়ের হিসাব সূত্র"
                            } else {
                                "Breakdown for Your ৳ ${formatBdt(income)} Monthly Income"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (strings.isBangla) {
                            "• ১ম মাস (১০% শুরু জমা): ৳ ${formatBdt(opening10Pct)} → Personal Fund\n" +
                                "• ২য়–৬ষ্ঠ সফল মাস (≥৮০% হলে ৫%): ৳ ${formatBdt(monthly5Pct)} / মাস → Personal Fund\n" +
                                "• কোনো মাসে <৮০% হলে (১০%): ৳ ${formatBdt(opening10Pct)} → সাদাকা ফান্ড\n" +
                                "• ৬ মাস পূর্ণ সফল হলে মোট ফেরত (৩৫%): ৳ ${formatBdt(fullSixMonthReward35Pct)}"
                        } else {
                            "• Month 1 (10% opening): ৳ ${formatBdt(opening10Pct)} → Personal Fund\n" +
                                "• Months 2–6 passed (≥80% → 5%): ৳ ${formatBdt(monthly5Pct)} / mo → Personal Fund\n" +
                                "• Failed month (<80% → 10%): ৳ ${formatBdt(opening10Pct)} → Sadaqah Fund\n" +
                                "• Full 6-month Self-Reward (35%): ৳ ${formatBdt(fullSixMonthReward35Pct)}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CharcoalInk
                    )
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
                                    text = entry.monthDisplayLabel,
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
                                        tone = PillTone.OUTLINE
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
                    AccountabilityCard(topAccentColor = AntiqueGold) {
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
        }
    }

    if (showEditIncomeDialog) {
        var text by remember(income) { mutableStateOf(income.toString()) }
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
                        onValueChange = { v -> text = v.filter { it.isDigit() } },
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
                        val parsed = text.toLongOrNull() ?: income
                        onUpdateMonthlyIncome(parsed)
                        showEditIncomeDialog = false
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

private fun formatBdt(amount: Long): String =
    NumberFormat.getNumberInstance(Locale.US).format(amount)
