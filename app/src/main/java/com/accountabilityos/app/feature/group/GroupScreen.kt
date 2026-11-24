package com.accountabilityos.app.feature.group

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.GroupMember
import com.accountabilityos.domain.model.MemberRole
import com.accountabilityos.domain.model.WeeklySubmission

@Composable
fun GroupScreen(
    state: AccountabilityUiState,
    onOpenManagerConsole: () -> Unit,
    onSubmitWeeklyReview: (
        weekLabel: String,
        target: String,
        completed: String,
        whyNot: String,
        improvement: String
    ) -> Unit,
    onEncourageSubmission: (String) -> Unit,
    onVerifySubmission: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    var selectedSubTeamIndex by remember { mutableIntStateOf(0) }
    var selectedTabIndex by remember { mutableIntStateOf(1) } // Default: Weekly Submit
    var showWeeklySubmitDialog by remember { mutableStateOf(false) }

    val subTeams = state.group.subTeams
    val activeSubTeam = subTeams.getOrNull(selectedSubTeamIndex)

    val squadMembers = remember(state.group.members, activeSubTeam) {
        if (activeSubTeam == null) state.group.members
        else state.group.members.filter { it.subTeamId == activeSubTeam.id }
    }

    val captainMember = remember(squadMembers, activeSubTeam) {
        squadMembers.firstOrNull { it.id == activeSubTeam?.currentCaptainMemberId }
            ?: squadMembers.firstOrNull { it.role == MemberRole.CAPTAIN }
    }

    val isManager = state.group.managerUserId == state.user.id
    val meMember = state.group.members.firstOrNull { it.userId == state.user.id }
    val canVerifyAsLeader = isManager || meMember?.role == MemberRole.CAPTAIN

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Squad Header + Manager Console Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            if (subTeams.size > 1) {
                                selectedSubTeamIndex = (selectedSubTeamIndex + 1) % subTeams.size
                            }
                        }
                ) {
                    Text(
                        text = "${activeSubTeam?.name ?: state.group.name} ▾",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${squadMembers.size} সদস্য • ${strings.monthlyCaptainPrefix}: ${
                            captainMember?.fullName?.substringBefore("(")?.trim() ?: "N/A"
                        }",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                if (isManager) {
                    OutlinedButton(
                        onClick = onOpenManagerConsole,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AdminPanelSettings,
                            contentDescription = null,
                            tint = ForestEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.managerButtonLabel, color = CharcoalInk)
                    }
                }
            }
        }

        // 2. 4–5 Member Avatar Progress Ring Strip
        item {
            AccountabilityCard(contentPadding = PaddingValues(vertical = 14.dp, horizontal = 12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    squadMembers.forEach { member ->
                        MemberAvatarProgressRing(
                            member = member,
                            isCaptain = member.id == activeSubTeam?.currentCaptainMemberId ||
                                member.role == MemberRole.CAPTAIN
                        )
                    }
                }
            }
        }

        // 3. Segmented Feed Tabs (Daily Updates | Weekly Submit | Leaderboard)
        item {
            SegmentedTabRow(
                options = listOf(
                    strings.tabDailyUpdates,
                    strings.tabWeeklySubmit,
                    strings.tabLeaderboard
                ),
                selectedIndex = selectedTabIndex,
                onSelect = { selectedTabIndex = it }
            )
        }

        // 4. Tab Content
        when (selectedTabIndex) {
            0 -> {
                items(squadMembers, key = { "daily_${it.id}" }) { member ->
                    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(member.fullName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (strings.isBangla) {
                                        "আজকের To-Do: ${member.todayTasksCompleted}/${member.todayTasksTotal} সম্পন্ন"
                                    } else {
                                        "Today's To-Dos: ${member.todayTasksCompleted}/${member.todayTasksTotal} done"
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            StatusPillBadge(
                                text = "${member.currentMonthCompletionPercent}%",
                                tone = if (member.currentMonthCompletionPercent >= 80) {
                                    PillTone.EMERALD
                                } else {
                                    PillTone.TERRACOTTA
                                }
                            )
                        }
                    }
                }
            }

            1 -> {
                items(state.weeklySubmissions, key = { it.id }) { sub ->
                    WeeklySubmissionCard(
                        submission = sub,
                        canVerify = canVerifyAsLeader,
                        onEncourage = { onEncourageSubmission(sub.id) },
                        onVerify = { onVerifySubmission(sub.id) }
                    )
                }
            }

            else -> {
                val sorted = squadMembers.sortedByDescending { it.currentMonthCompletionPercent }
                items(sorted, key = { "rank_${it.id}" }) { member ->
                    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = member.fullName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            StatusPillBadge(
                                text = if (member.currentMonthCompletionPercent >= 80) {
                                    "≥80% সাদাকার অংশীদার (${member.currentMonthCompletionPercent}%)"
                                } else {
                                    "${member.currentMonthCompletionPercent}% • Needs Boost"
                                },
                                tone = if (member.currentMonthCompletionPercent >= 80) {
                                    PillTone.EMERALD
                                } else {
                                    PillTone.TERRACOTTA
                                }
                            )
                        }
                    }
                }
            }
        }

        // 5. Submit Weekly Review CTA
        item {
            EmeraldPrimaryButton(
                text = strings.submitWeeklyReviewCta,
                onClick = { showWeeklySubmitDialog = true }
            )
        }
    }

    if (showWeeklySubmitDialog) {
        WeeklyReviewSubmitDialog(
            onDismiss = { showWeeklySubmitDialog = false },
            onSubmit = { week, target, completed, whyNot, improvement ->
                onSubmitWeeklyReview(week, target, completed, whyNot, improvement)
                showWeeklySubmitDialog = false
            }
        )
    }
}

@Composable
private fun MemberAvatarProgressRing(
    member: GroupMember,
    isCaptain: Boolean
) {
    val safe = member.currentMonthCompletionPercent >= 80
    val ringColor = if (safe) ForestEmerald else TerracottaAlert

    Column(
        modifier = Modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier.size(62.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 4.dp.toPx()
                val inset = stroke / 2f + 2.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(
                    color = WarmSurfaceContainer,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke)
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * (member.currentMonthCompletionPercent / 100f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (isCaptain) AntiqueGoldSoft else WarmSurfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = member.avatarInitials,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isCaptain) AntiqueGoldDark else CharcoalInk
                )
            }

            if (isCaptain) {
                Icon(
                    imageVector = Icons.Outlined.WorkspacePremium,
                    contentDescription = "Captain",
                    tint = AntiqueGold,
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.TopEnd)
                )
            }
        }

        Text(
            text = member.fullName.substringBefore(" "),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = CharcoalInk
        )
        Text(
            text = "${member.currentMonthCompletionPercent}%",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = ringColor
        )
    }
}

@Composable
private fun WeeklySubmissionCard(
    submission: WeeklySubmission,
    canVerify: Boolean,
    onEncourage: () -> Unit,
    onVerify: () -> Unit
) {
    val strings = LocalAppStrings.current

    AccountabilityCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ForestEmeraldSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = submission.memberInitials,
                        style = MaterialTheme.typography.labelLarge,
                        color = ForestEmeraldDark
                    )
                }
                Column {
                    Text(submission.memberName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${submission.weekLabel} • ${submission.submittedTimeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                }
            }

            StatusPillBadge(
                text = if (submission.isTargetMet) {
                    "Target Met • ${submission.completionPercentage}%"
                } else {
                    "${submission.completionPercentage}% • Needs Boost"
                },
                tone = if (submission.isTargetMet) PillTone.EMERALD else PillTone.TERRACOTTA
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 10.dp),
            color = CardHairlineBorder
        )

        LabeledReviewRow(
            label = if (strings.isBangla) "সাপ্তাহিক লক্ষ্য:" else "Target:",
            value = submission.weeklyTarget
        )
        Spacer(modifier = Modifier.height(6.dp))
        LabeledReviewRow(
            label = if (strings.isBangla) "সম্পন্ন হয়েছে:" else "Completed:",
            value = submission.completedSummary
        )
        if (submission.whyNotMet.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            LabeledReviewRow(
                label = if (strings.isBangla) "কেন পূর্ণ হয়নি:" else "Blocker:",
                value = submission.whyNotMet
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LabeledReviewRow(
            label = if (strings.isBangla) "আগামী সপ্তাহে উন্নতি:" else "Next Week Improvement:",
            value = submission.nextWeekImprovement
        )

        HorizontalDivider(
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
            color = CardHairlineBorder
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onEncourage) {
                Icon(
                    imageVector = Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("${strings.encourageBtn} (${submission.encouragementsCount})")
            }

            if (canVerify) {
                TextButton(onClick = onVerify) {
                    Icon(
                        imageVector = Icons.Outlined.Verified,
                        contentDescription = null,
                        tint = if (submission.captainVerified) ForestEmerald else WarmSlate,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (submission.captainVerified) "Verified ✓" else strings.captainVerifyBtn,
                        color = if (submission.captainVerified) ForestEmeraldDark else WarmSlate
                    )
                }
            }
        }
    }
}

@Composable
private fun LabeledReviewRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = CharcoalInk
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = CharcoalInk
        )
    }
}

@Composable
private fun WeeklyReviewSubmitDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String, String) -> Unit
) {
    val strings = LocalAppStrings.current
    var weekLabel by remember { mutableStateOf("সপ্তাহ ৩ আপডেট") }
    var target by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf("") }
    var whyNot by remember { mutableStateOf("") }
    var improvement by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "সাপ্তাহিক Task আপডেট জমা দিন"
                else "Submit 7-Day Weekly Update"
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = weekLabel,
                    onValueChange = { weekLabel = it },
                    label = { Text(if (strings.isBangla) "সপ্তাহ" else "Week Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = {
                        Text(if (strings.isBangla) "Weekly Target কী ছিল?" else "Weekly Target")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = completed,
                    onValueChange = { completed = it },
                    label = {
                        Text(if (strings.isBangla) "কতটুকু Complete হয়েছে?" else "What was completed?")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = whyNot,
                    onValueChange = { whyNot = it },
                    label = {
                        Text(
                            if (strings.isBangla) "পূর্ণ না হলে কেন হয়নি? (ঐচ্ছিক)"
                            else "If missed, why? (Optional)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = improvement,
                    onValueChange = { improvement = it },
                    label = {
                        Text(
                            if (strings.isBangla) "পরবর্তী সপ্তাহে কীভাবে Improve করবেন?"
                            else "How will you improve next week?"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = target.isNotBlank() && completed.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = { onSubmit(weekLabel, target, completed, whyNot, improvement) }
            ) {
                Text(if (strings.isBangla) "গ্রুপে জমা দিন" else "Submit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বাতিল" else "Cancel")
            }
        }
    )
}
