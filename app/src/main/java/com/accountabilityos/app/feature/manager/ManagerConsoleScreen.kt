package com.accountabilityos.app.feature.manager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.*

@Composable
fun ManagerConsoleScreen(
    state: AccountabilityUiState,
    onBack: () -> Unit,
    onAddMember: (fullName: String, subTeamId: String?) -> Unit,
    onRemoveMember: (memberId: String) -> Unit,
    onRotateCaptain: (subTeamId: String) -> Unit,
    onToggleGroupFeature: (UnlockableFeature, Boolean) -> Unit,
    onSetMemberFeatureOverride: (memberId: String, feature: UnlockableFeature, unlocked: Boolean?) -> Unit,
    onPublishMonthlyResults: (welfareProjectTitle: String) -> Unit
) {
    val strings = LocalAppStrings.current
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var showPublishDialog by remember { mutableStateOf(false) }
    var selectedMemberForUnlocks by remember { mutableStateOf<GroupMember?>(null) }

    val primarySubTeam = state.group.subTeams.firstOrNull()
    val currentCaptainName = remember(state.group, primarySubTeam) {
        state.group.members.firstOrNull {
            it.id == primarySubTeam?.currentCaptainMemberId || it.role == MemberRole.CAPTAIN
        }?.fullName?.substringBefore("(")?.trim() ?: "Rafi"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Top App Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    Text(
                        text = strings.managerConsoleTitle,
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
                StatusPillBadge(text = "Admin • ${state.group.inviteCode}", tone = PillTone.EMERALD)
            }
        }

        // 2. Quick Action Cards (+ Add Member | Rotate Captain)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccountabilityCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showAddMemberDialog = true },
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PersonAdd,
                            contentDescription = null,
                            tint = ForestEmerald,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(strings.addMemberAction, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Code: ${state.group.inviteCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                }

                AccountabilityCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            primarySubTeam?.let { onRotateCaptain(it.id) }
                        },
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Autorenew,
                            contentDescription = null,
                            tint = AntiqueGold,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(strings.rotateCaptainAction, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "বর্তমান: $currentCaptainName → Next",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                }
            }
        }

        // 3. Group Members Roster (Add / Remove / Per-Member Feature Unlock)
        item {
            Text(
                text = "${strings.groupMembersSection} (${state.group.members.size})",
                style = MaterialTheme.typography.titleLarge
            )
        }

        item {
            AccountabilityCard(contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)) {
                state.group.members.forEachIndexed { index, member ->
                    if (index > 0) {
                        HorizontalDivider(color = CardHairlineBorder)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (member.role == MemberRole.CAPTAIN) AntiqueGoldSoft
                                    else WarmSurfaceContainer
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = member.avatarInitials,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = member.fullName,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${member.currentMonthCompletionPercent}% • ${
                                    if (member.featureOverrides.isNotEmpty())
                                        "${member.featureOverrides.size} কাস্টম আনলক"
                                    else "ডিফল্ট অ্যাক্সেস"
                                }",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSlate
                            )
                        }

                        if (member.role == MemberRole.CAPTAIN) {
                            StatusPillBadge(text = "Captain", tone = PillTone.GOLD)
                        } else if (member.role == MemberRole.MANAGER) {
                            StatusPillBadge(text = "Manager", tone = PillTone.EMERALD)
                        }

                        if (member.role != MemberRole.MANAGER) {
                            Surface(
                                shape = CircleShape,
                                color = WarmSurfaceContainer,
                                modifier = Modifier.clickable { selectedMemberForUnlocks = member }
                            ) {
                                Text(
                                    text = "Unlock",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }

                            IconButton(
                                onClick = { onRemoveMember(member.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RemoveCircleOutline,
                                    contentDescription = "Remove member",
                                    tint = CrimsonDestructive,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Group-Level Modular Feature Unlocks & Controls
        item {
            Text(
                text = strings.featureUnlocksSection,
                style = MaterialTheme.typography.titleLarge
            )
        }

        item {
            AccountabilityCard {
                Text(
                    text = strings.featureUnlocksSubtitle,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(10.dp))

                UnlockableFeature.entries.forEachIndexed { idx, feature ->
                    if (idx > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = CardHairlineBorder
                        )
                    }
                    val enabled = feature in state.group.enabledFeatures
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (strings.isBangla) feature.titleBn else feature.titleEn,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (strings.isBangla) feature.descriptionBn else feature.descriptionEn,
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSlate
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = enabled,
                            onCheckedChange = { onToggleGroupFeature(feature, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureCardWhite,
                                checkedTrackColor = ForestEmerald
                            )
                        )
                    }
                }
            }
        }

        // 5. Monthly Result Release (By 10th of next month)
        item {
            AccountabilityCard(
                containerColor = AntiqueGoldSoft,
                borderColor = AntiqueGold
            ) {
                Text(
                    text = strings.monthlyResultReleaseTitle,
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.monthlyResultReleaseSubtitle,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(12.dp))
                EmeraldPrimaryButton(
                    text = strings.publishResultsCta,
                    onClick = { showPublishDialog = true }
                )
            }
        }
    }

    if (showAddMemberDialog) {
        AddMemberDialog(
            subTeams = state.group.subTeams,
            onDismiss = { showAddMemberDialog = false },
            onAdd = { name, teamId ->
                onAddMember(name, teamId)
                showAddMemberDialog = false
            }
        )
    }

    selectedMemberForUnlocks?.let { targetMember ->
        val freshMember = state.group.members.firstOrNull { it.id == targetMember.id } ?: targetMember
        MemberFeatureOverrideDialog(
            member = freshMember,
            groupEnabledFeatures = state.group.enabledFeatures,
            onDismiss = { selectedMemberForUnlocks = null },
            onToggleOverride = { feature, value ->
                onSetMemberFeatureOverride(freshMember.id, feature, value)
            }
        )
    }

    if (showPublishDialog) {
        PublishMonthlyResultsDialog(
            onDismiss = { showPublishDialog = false },
            onConfirm = { projectTitle ->
                onPublishMonthlyResults(projectTitle)
                showPublishDialog = false
            }
        )
    }
}

@Composable
private fun AddMemberDialog(
    subTeams: List<SubTeam>,
    onDismiss: () -> Unit,
    onAdd: (String, String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedTeamId by remember { mutableStateOf(subTeams.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("নতুন সদস্য যোগ করুন") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("সদস্যের পূর্ণ নাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("স্কোয়াড (৪–৫ জন) নির্বাচন:", style = MaterialTheme.typography.labelLarge)
                subTeams.forEach { team ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTeamId = team.id }
                    ) {
                        RadioButton(
                            selected = selectedTeamId == team.id,
                            onClick = { selectedTeamId = team.id }
                        )
                        Text(team.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = { onAdd(name, selectedTeamId) }
            ) {
                Text("যোগ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}

@Composable
private fun MemberFeatureOverrideDialog(
    member: GroupMember,
    groupEnabledFeatures: Set<UnlockableFeature>,
    onDismiss: () -> Unit,
    onToggleOverride: (UnlockableFeature, Boolean?) -> Unit
) {
    val strings = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("${member.fullName.substringBefore("(").trim()} • Feature Unlocks")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "এই সদস্যের জন্য যেকোনো ফিচার ব্যক্তিগতভাবে আনলক বা লক করুন:",
                    style = MaterialTheme.typography.bodyMedium
                )
                UnlockableFeature.entries.forEach { feature ->
                    val effective = member.featureOverrides[feature] ?: (feature in groupEnabledFeatures)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (strings.isBangla) feature.titleBn else feature.titleEn,
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (member.featureOverrides.containsKey(feature)) {
                                Text(
                                    text = "ব্যক্তিগত ওভাররাইড সক্রিয় (রিসেট করতে ট্যাপ করুন)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ForestEmerald,
                                    modifier = Modifier.clickable { onToggleOverride(feature, null) }
                                )
                            }
                        }
                        Switch(
                            checked = effective,
                            onCheckedChange = { onToggleOverride(feature, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ForestEmerald)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
            ) {
                Text("সম্পন্ন")
            }
        }
    )
}

@Composable
private fun PublishMonthlyResultsDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var project by remember {
        mutableStateOf("আস-সুন্নাহ ফাউন্ডেশন মসজিদ কমপ্লেক্স (১ বর্গফুট)")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("মাসিক ফলাফল ও সাদাকা বরাদ্দ প্রকাশ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "≥৮০% সদস্যদের ৫% Personal Fund-এ যুক্ত হবে এবং <৮০% সদস্যদের ১০% সাদাকা ফান্ডে যাবে (যার সওয়াবের অংশীদার হবেন ≥৮০% অর্জনকারীরা)।",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = project,
                    onValueChange = { project = it },
                    label = { Text("কল্যাণকর সাদাকা খাতের নাম") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(project) },
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
            ) {
                Text("ফলাফল প্রকাশ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}
