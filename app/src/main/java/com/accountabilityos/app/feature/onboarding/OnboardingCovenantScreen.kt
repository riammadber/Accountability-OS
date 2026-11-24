package com.accountabilityos.app.feature.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.domain.model.UserProfile

@Composable
fun OnboardingCovenantScreen(
    currentUser: UserProfile,
    onToggleLanguage: () -> Unit,
    onAcceptCovenant: (fullName: String, email: String, incomeBdt: Long) -> Unit
) {
    val strings = LocalAppStrings.current
    var fullName by remember(currentUser.fullName) { mutableStateOf(currentUser.fullName) }
    var email by remember(currentUser.email) { mutableStateOf(currentUser.email) }
    var incomeText by remember(currentUser.privateMonthlyIncomeBdt) {
        mutableStateOf(currentUser.privateMonthlyIncomeBdt.toString())
    }
    var agreed by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = WarmAlabaster
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = ForestEmerald,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.appTitle,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                OutlinedButton(
                    onClick = onToggleLanguage,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (strings.isBangla) "EN" else "বাংলা")
                }
            }

            AccountabilityCard(topAccentColor = ForestEmerald) {
                StatusPillBadge(
                    text = if (strings.isBangla) "অপরিবর্তনীয় অঙ্গীকারনামা" else "Binding Covenant",
                    tone = PillTone.GOLD
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = strings.covenantHeader,
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.covenantSubtitle,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(14.dp))

                strings.covenantRules.forEach { rule ->
                    Text(
                        text = rule,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 5.dp)
                    )
                }
            }

            AccountabilityCard {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text(strings.nameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(strings.emailLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = incomeText,
                    onValueChange = { value -> incomeText = value.filter { it.isDigit() } },
                    label = { Text(strings.monthlyIncomeLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.monthlyIncomePrivacyHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = ForestEmeraldDark
                )
            }

            AccountabilityCard(containerColor = AntiqueGoldSoft, borderColor = AntiqueGold) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = agreed,
                        onCheckedChange = { agreed = it },
                        colors = CheckboxDefaults.colors(checkedColor = ForestEmerald)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.acceptCovenantCheckbox,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            EmeraldPrimaryButton(
                text = strings.enterAppCta,
                enabled = agreed && fullName.isNotBlank(),
                onClick = {
                    val parsedIncome = incomeText.toLongOrNull() ?: 30_000L
                    onAcceptCovenant(fullName, email, parsedIncome)
                }
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
