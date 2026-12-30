package com.accountabilityos.app.feature.group

import android.content.Intent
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
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.BuildConfig
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.GroupInvitation
import com.accountabilityos.domain.model.GroupMember
import com.accountabilityos.domain.model.MemberRole
import com.accountabilityos.domain.model.MemberStatus
import com.accountabilityos.domain.model.UnlockableFeature
import com.accountabilityos.domain.model.WeeklySubmission

@Composable
fun GroupScreen(
    state: AccountabilityUiState,
    onOpenManagerConsole: () -> Unit,
    onOpenSuperAdmin: () -> Unit = {},
    onCreateGroup: (groupName: String, description: String) -> Unit = { _, _ -> },
    onJoinGroupByCode: (inviteCode: String) -> Unit = {},
    onLeaveGroup: () -> Unit = {},
    onStepDownManager: () -> Unit = {},
    onRespondToGroupInvitation: (invitationId: String, accept: Boolean) -> Unit = { _, _ -> },
    onTriggerSync: () -> Unit = {},
    onCheckForUpdate: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onSyncAndSignOut: () -> Unit = {},
    onSubmitWeeklyReview: (
        weekLabel: String,
        target: String,
        completed: String,
        whyNot: String,
        improvement: String
    ) -> Unit,
    onEncourageSubmission: (String) -> Unit,
    onVerifySubmission: (String) -> Unit,
    onInspectMember: (GroupMember) -> Unit = {},
    onLockedPeerTap: () -> Unit = {},
    onRespondToGoalRestoreRequest: (requestId: String, accept: Boolean) -> Unit = { _, _ -> }
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var selectedSubTeamIndex by remember { mutableIntStateOf(0) }
    var selectedTabIndex by remember { mutableIntStateOf(1) } // Default: Weekly Submit
    var showWeeklySubmitDialog by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinByCodeDialog by remember { mutableStateOf(false) }
    var showSignOutConfirmDialog by remember { mutableStateOf(false) }
    var showLeaveGroupConfirmDialog by remember { mutableStateOf(false) }
    var showStepDownConfirmDialog by remember { mutableStateOf(false) }
    var invitationToAcceptConfirm by remember { mutableStateOf<GroupInvitation?>(null) }

    val subTeams = state.group.subTeams
    val activeSubTeam = subTeams.getOrNull(selectedSubTeamIndex)

    val activeRoster = state.group.activeMembers
    val squadMembers = remember(activeRoster, activeSubTeam) {
        if (activeSubTeam == null) activeRoster
        else activeRoster.filter { it.subTeamId == activeSubTeam.id }
    }

    val isManager = state.group.isUserManager(state.user.id, state.user.isSuperAdmin)
    val meMember = state.group.members.firstOrNull { it.userId == state.user.id }
    val isPendingApproval = meMember?.status == MemberStatus.PENDING_APPROVAL ||
        state.user.pendingGroupInviteCode.isNotBlank()
    val canVerifyAsLeader = isManager || meMember?.role == MemberRole.CAPTAIN
    val weeklyReviewUnlocked = UnlockableFeature.WEEKLY_REVIEW_GATE in state.unlockedFeatures
    val peerEvidenceUnlocked = UnlockableFeature.PEER_EVIDENCE_UPLOAD in state.unlockedFeatures
    val peerProgressUnlocked = UnlockableFeature.PEER_PROGRESS_VISIBILITY in state.unlockedFeatures
    val incomeVisibilityUnlocked = UnlockableFeature.INCOME_VISIBILITY in state.unlockedFeatures
    // Strict symmetric visibility (approved Options 1ক & 2ক): OFF blocks Manager & Super Admin too!
    val canInspectMember: (GroupMember) -> Boolean = { m ->
        m.userId == state.user.id || (peerProgressUnlocked && !state.group.isSoloMode)
    }
    val onMemberClick: (GroupMember) -> Unit = { m ->
        if (canInspectMember(m)) onInspectMember(m) else onLockedPeerTap()
    }
    val squadSubmissions = remember(state.weeklySubmissions, activeSubTeam) {
        if (activeSubTeam == null) state.weeklySubmissions
        else state.weeklySubmissions.filter { it.subTeamId == null || it.subTeamId == activeSubTeam.id }
    }

    if (state.group.isSoloMode && !isPendingApproval) {
        SoloGroupSetupView(
            isSuperAdmin = state.user.isSuperAdmin,
            incomingInvitations = state.incomingGroupInvitations,
            isBusy = state.isGroupActionInProgress,
            onAcceptInvitation = { inv -> onRespondToGroupInvitation(inv.id, true) },
            onDeclineInvitation = { inv -> onRespondToGroupInvitation(inv.id, false) },
            onCreateGroupClick = { showCreateGroupDialog = true },
            onJoinByCodeClick = { showJoinByCodeDialog = true },
            onOpenSuperAdmin = onOpenSuperAdmin,
            onCheckForUpdate = onCheckForUpdate,
            isCheckingForUpdate = state.isCheckingForUpdate,
            onSignOut = { showSignOutConfirmDialog = true }
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.isInspectingMember) {
                item {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = ForestEmerald,
                        trackColor = ForestEmeraldSoft
                    )
                }
            }

            if (state.incomingGroupInvitations.isNotEmpty()) {
                items(state.incomingGroupInvitations, key = { "incoming_inv_${it.id}" }) { inv ->
                    IncomingGroupInvitationCard(
                        invitation = inv,
                        isBusy = state.isGroupActionInProgress,
                        onAccept = { invitationToAcceptConfirm = inv },
                        onDecline = { onRespondToGroupInvitation(inv.id, false) }
                    )
                }
            }

            if (state.incomingGoalRestoreRequests.isNotEmpty()) {
                items(state.incomingGoalRestoreRequests, key = { "group_restore_${it.id}" }) { req ->
                    IncomingGoalRestoreCard(
                        request = req,
                        isBusy = state.isGroupActionInProgress,
                        onAccept = { onRespondToGoalRestoreRequest(req.id, true) },
                        onDecline = { onRespondToGoalRestoreRequest(req.id, false) }
                    )
                }
            }

            if (isPendingApproval) {
                item {
                    val codeLabel = state.user.pendingGroupInviteCode.ifBlank { state.group.inviteCode }
                    AccountabilityCard(
                        containerColor = AntiqueGoldSoft,
                        borderColor = AntiqueGold
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (strings.isBangla) {
                                        "⏳ গ্রুপ জয়েন রিকোয়েস্ট পেন্ডিং ($codeLabel)"
                                    } else {
                                        "⏳ Group Join Request Pending ($codeLabel)"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AntiqueGoldDark
                                )
                                Text(
                                    text = if (strings.isBangla) {
                                        "ম্যানেজার আপনার রিকোয়েস্ট অনুমোদন করলেই গ্রুপে যুক্ত হয়ে যাবেন।"
                                    } else {
                                        "Once a Group Manager approves your request, you will join automatically."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CharcoalInk
                                )
                            }
                            IconButton(onClick = onTriggerSync) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh status")
                            }
                        }
                    }
                }
            }

            // 1. Squad Header + Invite Share + Manager / Super Admin Buttons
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
                            text = if (strings.isBangla) {
                                "${squadMembers.size} সদস্য • কোড: ${state.group.inviteCode}"
                            } else {
                                "${squadMembers.size} members • Code: ${state.group.inviteCode}"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.group.inviteCode.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    val shareText = if (strings.isBangla) {
                                        "GoalFlow গ্রুপে যোগ দিন! আমাদের গ্রুপ কোড: ${state.group.inviteCode}"
                                    } else {
                                        "Join our GoalFlow group! Invite code: ${state.group.inviteCode}"
                                    }
                                    context.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                            },
                                            "Invite"
                                        )
                                    )
                                }
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = "Share Invite Code", tint = ForestEmerald)
                            }
                        }

                        if (state.user.isSuperAdmin) {
                            IconButton(onClick = onOpenSuperAdmin) {
                                Icon(Icons.Outlined.Shield, contentDescription = "Super Admin", tint = ForestEmeraldDark)
                            }
                        }

                        if (isManager) {
                            val pendingCount = state.pendingDeletionRequests.size +
                                state.group.pendingJoinRequests.size
                            OutlinedButton(
                                onClick = onOpenManagerConsole,
                                shape = CircleShape,
                                border = BorderStroke(
                                    1.dp,
                                    if (pendingCount > 0) AntiqueGold else CardHairlineBorder
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = if (pendingCount > 0) AntiqueGoldDark else ForestEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (pendingCount > 0) {
                                        "${strings.managerButtonLabel} ($pendingCount)"
                                    } else {
                                        strings.managerButtonLabel
                                    },
                                    color = if (pendingCount > 0) AntiqueGoldDark else CharcoalInk,
                                    fontWeight = if (pendingCount > 0) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // 2. Member Avatar Progress Ring Strip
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
                                    member.role == MemberRole.CAPTAIN,
                                isInspectable = canInspectMember(member),
                                onClick = { onMemberClick(member) }
                            )
                        }
                    }
                }
            }

            // 3. Segmented Feed Tabs (Progress % | Weekly Submit | Leaderboard)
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

            // 4. Tab Content (Default: ALL members see Overall %, Monthly %, Goal % & Habit %;
            //    Detailed Goals & Habits are visible to Managers or when PEER_PROGRESS_VISIBILITY is unlocked)
            when (selectedTabIndex) {
                0 -> {
                    items(squadMembers, key = { "daily_${it.id}" }) { member ->
                        val weeklyPct = member.weeklyCompletionPercent
                        val inspectable = canInspectMember(member)
                        AccountabilityCard(
                            modifier = Modifier.clickable { onMemberClick(member) },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(member.fullName, style = MaterialTheme.typography.titleSmall)
                                            val cycleTag = member.cycleStatusLabel(state.todayDate, strings.isBangla)
                                            if (cycleTag.isNotBlank()) {
                                                StatusPillBadge(text = cycleTag, tone = PillTone.GOLD)
                                            }
                                        }
                                        Text(
                                            text = if (strings.isBangla) {
                                                "সাপ্তাহিক: $weeklyPct% • মাসিক: ${member.currentMonthCompletionPercent}%"
                                            } else {
                                                "Weekly: $weeklyPct% • Monthly: ${member.currentMonthCompletionPercent}%"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = WarmSlate
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatusPillBadge(
                                            text = "${member.currentMonthCompletionPercent}%",
                                            tone = if (member.currentMonthCompletionPercent >= 80) {
                                                PillTone.EMERALD
                                            } else {
                                                PillTone.TERRACOTTA
                                            }
                                        )
                                        Icon(
                                            imageVector = if (inspectable) Icons.Outlined.Visibility else Icons.Outlined.Lock,
                                            contentDescription = if (inspectable) "Inspect progress" else "Locked",
                                            tint = if (inspectable) ForestEmerald else WarmSlate,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StatusPillBadge(
                                        text = if (strings.isBangla) {
                                            "🎯 মাসিক গোল: ${member.goalCompletionPercent}%"
                                        } else {
                                            "🎯 Monthly Goal: ${member.goalCompletionPercent}%"
                                        },
                                        tone = if (member.goalCompletionPercent >= 80) PillTone.EMERALD else PillTone.SLATE
                                    )
                                    StatusPillBadge(
                                        text = if (strings.isBangla) {
                                            "🔁 মাসিক অভ্যাস: ${member.habitCompletionPercent}%"
                                        } else {
                                            "🔁 Monthly Habit: ${member.habitCompletionPercent}%"
                                        },
                                        tone = if (member.habitCompletionPercent >= 80) PillTone.EMERALD else PillTone.SLATE
                                    )
                                }
                                if (incomeVisibilityUnlocked) {
                                    val incomeValue = if (member.userId == state.user.id) {
                                        state.user.privateMonthlyIncomeBdt
                                    } else {
                                        member.visibleMonthlyIncomeBdt
                                    }
                                    incomeValue?.let { inc ->
                                        StatusPillBadge(
                                            text = if (strings.isBangla) {
                                                "💰 মাসিক আয়: ৳${formatBdt(inc)}"
                                            } else {
                                                "💰 Monthly Income: ৳${formatBdt(inc)}"
                                            },
                                            tone = PillTone.GOLD
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    items(squadSubmissions, key = { it.id }) { sub ->
                        WeeklySubmissionCard(
                            submission = sub,
                            canVerify = canVerifyAsLeader,
                            isEncouraged = sub.id in state.encouragedSubmissionIds,
                            onEncourage = { onEncourageSubmission(sub.id) },
                            onVerify = { onVerifySubmission(sub.id) }
                        )
                    }
                }

                else -> {
                    val sorted = squadMembers.sortedByDescending { it.currentMonthCompletionPercent }
                    items(sorted, key = { "rank_${it.id}" }) { member ->
                        val inspectable = canInspectMember(member)
                        AccountabilityCard(
                            modifier = Modifier.clickable { onMemberClick(member) },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = member.fullName,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        val cycleTag = member.cycleStatusLabel(state.todayDate, strings.isBangla)
                                        if (cycleTag.isNotBlank()) {
                                            Text(
                                                text = cycleTag,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AntiqueGoldDark
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatusPillBadge(
                                            text = if (member.currentMonthCompletionPercent >= 80) {
                                                if (strings.isBangla) {
                                                    "≥80% সাদাকার অংশীদার (${member.currentMonthCompletionPercent}%)"
                                                } else {
                                                    "≥80% Sadaqah Achiever (${member.currentMonthCompletionPercent}%)"
                                                }
                                            } else {
                                                if (strings.isBangla) {
                                                    "${member.currentMonthCompletionPercent}% • উন্নতি প্রয়োজন"
                                                } else {
                                                    "${member.currentMonthCompletionPercent}% • Needs Boost"
                                                }
                                            },
                                            tone = if (member.currentMonthCompletionPercent >= 80) {
                                                PillTone.EMERALD
                                            } else {
                                                PillTone.TERRACOTTA
                                            }
                                        )
                                        Icon(
                                            imageVector = if (inspectable) Icons.Outlined.Visibility else Icons.Outlined.Lock,
                                            contentDescription = null,
                                            tint = if (inspectable) ForestEmerald else WarmSlate,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (strings.isBangla) {
                                        "সাপ্তাহিক: ${member.weeklyCompletionPercent}% • গোল: ${member.goalCompletionPercent}% • অভ্যাস: ${member.habitCompletionPercent}%"
                                    } else {
                                        "Weekly: ${member.weeklyCompletionPercent}% • Goal: ${member.goalCompletionPercent}% • Habit: ${member.habitCompletionPercent}%"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                            }
                        }
                    }
                }
            }

            // 5. Submit Weekly Review CTA (gated by WEEKLY_REVIEW_GATE)
            item {
                if (weeklyReviewUnlocked) {
                    EmeraldPrimaryButton(
                        text = strings.submitWeeklyReviewCta,
                        onClick = { showWeeklySubmitDialog = true }
                    )
                } else {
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
                                    "সাপ্তাহিক রিভিউ সাবমিশন বর্তমানে ম্যানেজার কর্তৃক লক করা আছে।"
                                } else {
                                    "Weekly Review submission is currently locked by the Group Manager."
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!state.group.isSoloMode && !isPendingApproval) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (meMember?.role == MemberRole.MANAGER) {
                                OutlinedButton(
                                    onClick = { showStepDownConfirmDialog = true },
                                    border = BorderStroke(1.dp, AntiqueGold)
                                ) {
                                    Text(
                                        text = if (strings.isBangla) "ম্যানেজার পদ ছাড়ুন" else "Step Down",
                                        color = AntiqueGoldDark,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showLeaveGroupConfirmDialog = true },
                                border = BorderStroke(1.dp, CrimsonDestructive.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = if (strings.isBangla) "গ্রুপ থেকে লিভ নিন" else "Leave Group",
                                    color = CrimsonDestructive,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                    TextButton(onClick = { showSignOutConfirmDialog = true }) {
                        Text(
                            text = if (strings.isBangla) "অ্যাকাউন্ট লগআউট / পরিবর্তন" else "Sign Out / Switch Account",
                            color = WarmSlate
                        )
                    }
                    TextButton(
                        onClick = onCheckForUpdate,
                        enabled = !state.isCheckingForUpdate
                    ) {
                        Text(
                            text = if (state.isCheckingForUpdate) {
                                if (strings.isBangla) "আপডেট চেক হচ্ছে..." else "Checking for updates..."
                            } else {
                                if (strings.isBangla) {
                                    "GoalFlow v${BuildConfig.VERSION_NAME} • আপডেট চেক করুন"
                                } else {
                                    "GoalFlow v${BuildConfig.VERSION_NAME} • Check for Updates"
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ForestEmeraldDark
                        )
                    }
                }
            }
        }
    }

    if (showLeaveGroupConfirmDialog) {
        val otherActiveMembers = state.group.activeMembers.count { it.userId != state.user.id }
        val otherManagers = state.group.activeMembers.count { it.userId != state.user.id && it.role == MemberRole.MANAGER }
        val isSoleManagerWithOthers = meMember?.role == MemberRole.MANAGER && otherActiveMembers > 0 && otherManagers <= 0
        AlertDialog(
            onDismissRequest = { showLeaveGroupConfirmDialog = false },
            title = {
                Text(if (strings.isBangla) "গ্রুপ থেকে লিভ নিবেন?" else "Leave Accountability Group?")
            },
            text = {
                Text(
                    if (isSoleManagerWithOthers) {
                        if (strings.isBangla) {
                            "আপনি '${state.group.name}' গ্রুপের একমাত্র ম্যানেজার। গ্রুপ ছাড়ার আগে ম্যানেজার কনসোল থেকে অন্য একজন সক্রিয় সদস্যকে কো-ম্যানেজার বানিয়ে নিন।"
                        } else {
                            "You are the only Manager of '${state.group.name}'. Please promote another active member to Manager before leaving."
                        }
                    } else {
                        if (strings.isBangla) {
                            "আপনি কি নিশ্চিতভাবে '${state.group.name}' গ্রুপ থেকে বের হয়ে যেতে চান? আপনার ব্যক্তিগত গোল ও অভ্যাস অক্ষত থাকবে এবং আপনি ব্যক্তিগত সোলো মোডে ফিরে যাবেন।"
                        } else {
                            "Are you sure you want to leave '${state.group.name}'? Your personal goals and habits will stay safe in Solo Mode."
                        }
                    }
                )
            },
            confirmButton = {
                if (!isSoleManagerWithOthers) {
                    Button(
                        enabled = !state.isGroupActionInProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive),
                        onClick = {
                            showLeaveGroupConfirmDialog = false
                            onLeaveGroup()
                        }
                    ) {
                        Text(if (strings.isBangla) "হ্যাঁ, লিভ নিন" else "Yes, Leave Group")
                    }
                } else {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                        onClick = {
                            showLeaveGroupConfirmDialog = false
                            onOpenManagerConsole()
                        }
                    ) {
                        Text(if (strings.isBangla) "ম্যানেজার কনসোল খুলুন" else "Open Manager Console")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveGroupConfirmDialog = false }) {
                    Text(if (strings.isBangla) "না, থাকব" else "Cancel")
                }
            }
        )
    }

    if (showStepDownConfirmDialog) {
        val otherManagers = state.group.activeMembers.count { it.userId != state.user.id && it.role == MemberRole.MANAGER }
        AlertDialog(
            onDismissRequest = { showStepDownConfirmDialog = false },
            title = {
                Text(if (strings.isBangla) "ম্যানেজার পদ থেকে সরে দাঁড়াবেন?" else "Step Down as Manager?")
            },
            text = {
                Text(
                    if (otherManagers <= 0 && !state.user.isSuperAdmin) {
                        if (strings.isBangla) {
                            "গ্রুপে বর্তমানে অন্য কোনো সক্রিয় ম্যানেজার নেই। পদ ছাড়ার আগে ম্যানেজার কনসোল থেকে অন্তত একজন সদস্যকে কো-ম্যানেজার বানিয়ে নিন।"
                        } else {
                            "There is no other active Manager yet. Please promote another member to Co-Manager first."
                        }
                    } else {
                        if (strings.isBangla) {
                            "আপনি কি নিশ্চিতভাবে ম্যানেজার পদ থেকে সরে গিয়ে সাধারণ সদস্য হতে চান? এরপর ম্যানেজার কনসোল অ্যাক্সেস থাকবে না।"
                        } else {
                            "Are you sure you want to step down from Manager to a regular Member?"
                        }
                    }
                )
            },
            confirmButton = {
                if (otherManagers > 0 || state.user.isSuperAdmin) {
                    Button(
                        enabled = !state.isGroupActionInProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive),
                        onClick = {
                            showStepDownConfirmDialog = false
                            onStepDownManager()
                        }
                    ) {
                        Text(if (strings.isBangla) "হ্যাঁ, সরে দাঁড়ান" else "Yes, Step Down")
                    }
                } else {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                        onClick = {
                            showStepDownConfirmDialog = false
                            onOpenManagerConsole()
                        }
                    ) {
                        Text(if (strings.isBangla) "ঠিক আছে" else "OK")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showStepDownConfirmDialog = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }

    if (showWeeklySubmitDialog && weeklyReviewUnlocked) {
        WeeklyReviewSubmitDialog(
            peerEvidenceUnlocked = peerEvidenceUnlocked,
            onDismiss = { showWeeklySubmitDialog = false },
            onSubmit = { week, target, completed, whyNot, improvement ->
                onSubmitWeeklyReview(week, target, completed, whyNot, improvement)
                showWeeklySubmitDialog = false
            }
        )
    }

    if (showCreateGroupDialog) {
        var groupName by remember { mutableStateOf("") }
        var groupDesc by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            title = {
                Text(if (strings.isBangla) "নতুন গ্রুপ তৈরি করুন" else "Create Accountability Group")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (strings.isBangla) {
                            "গ্রুপ তৈরি করলে আপনি এই গ্রুপের ম্যানেজার হবেন এবং একটি ইউনিক কোড পাবেন, যা দিয়ে যত খুশি মানুষকে যুক্ত করতে পারবেন।"
                        } else {
                            "You will become the Group Manager and receive a unique invite code to invite unlimited members."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmSlate
                    )
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text(if (strings.isBangla) "গ্রুপের নাম" else "Group Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = groupDesc,
                        onValueChange = { groupDesc = it },
                        label = { Text(if (strings.isBangla) "সংক্ষিপ্ত বিবরণ (ঐচ্ছিক)" else "Description (Optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    onClick = {
                        if (groupName.trim().length < 2) {
                            err = if (strings.isBangla) "গ্রুপের নাম কমপক্ষে ২ অক্ষরের লিখুন।" else "Enter a valid group name."
                        } else {
                            onCreateGroup(groupName, groupDesc)
                            showCreateGroupDialog = false
                        }
                    }
                ) {
                    Text(if (strings.isBangla) "গ্রুপ তৈরি করুন" else "Create Group")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
        ValidationWarningPopup(message = err, onDismiss = { err = null })
    }

    if (showJoinByCodeDialog) {
        var code by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showJoinByCodeDialog = false },
            title = {
                Text(if (strings.isBangla) "কোড দিয়ে গ্রুপে যোগ দিন" else "Join Group by Invite Code")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (strings.isBangla) {
                            "গ্রুপের কোড দিলে ম্যানেজারের কাছে জয়েন রিকোয়েস্ট যাবে। ম্যানেজার অনুমোদন করলেই আপনি যুক্ত হবেন।"
                        } else {
                            "Entering the code sends a join request to the Group Manager for approval."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmSlate
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.uppercase() },
                        label = { Text(if (strings.isBangla) "গ্রুপ কোড (যেমন: AOS-80P)" else "Invite Code (e.g. AOS-80P)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    onClick = {
                        if (code.trim().length < 4) {
                            err = if (strings.isBangla) "সঠিক গ্রুপ কোড লিখুন।" else "Please enter a valid invite code."
                        } else {
                            onJoinGroupByCode(code)
                            showJoinByCodeDialog = false
                        }
                    }
                ) {
                    Text(if (strings.isBangla) "জয়েন রিকোয়েস্ট পাঠান" else "Send Join Request")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinByCodeDialog = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
        ValidationWarningPopup(message = err, onDismiss = { err = null })
    }

    invitationToAcceptConfirm?.let { targetInv ->
        AlertDialog(
            onDismissRequest = { invitationToAcceptConfirm = null },
            title = {
                Text(
                    if (strings.isBangla) "নতুন গ্রুপে জয়েন করবেন?"
                    else "Switch to New Group?"
                )
            },
            text = {
                Text(
                    if (strings.isBangla) {
                        "আপনি বর্তমানে '${state.group.name}' গ্রুপে আছেন। '${targetInv.groupName}' গ্রুপের আমন্ত্রণ গ্রহণ করলে বর্তমান গ্রুপ থেকে লিভ নিয়ে নতুন গ্রুপে যুক্ত হয়ে যাবেন। আপনি কি নিশ্চিত?"
                    } else {
                        "You are currently in '${state.group.name}'. Accepting '${targetInv.groupName}' will leave your current group and move you to the new group. Are you sure?"
                    }
                )
            },
            confirmButton = {
                Button(
                    enabled = !state.isGroupActionInProgress,
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    onClick = {
                        val id = targetInv.id
                        invitationToAcceptConfirm = null
                        onRespondToGroupInvitation(id, true)
                    }
                ) {
                    Text(if (strings.isBangla) "হ্যাঁ, জয়েন করুন" else "Yes, Switch & Join")
                }
            },
            dismissButton = {
                TextButton(onClick = { invitationToAcceptConfirm = null }) {
                    Text(if (strings.isBangla) "না, বাতিল" else "Cancel")
                }
            }
        )
    }

    if (showSignOutConfirmDialog) {
        val pendingCount = state.syncStatus.pendingOutboxCount
        val isSyncingNow = state.syncStatus.isSyncingNow
        AlertDialog(
            onDismissRequest = { showSignOutConfirmDialog = false },
            title = {
                Text(
                    text = if (strings.isBangla) "অ্যাকাউন্ট থেকে লগআউট করবেন?" else "Log Out of Account?"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (strings.isBangla) {
                            "আপনি কি নিশ্চিতভাবে এই অ্যাকাউন্ট থেকে লগআউট করতে চান? পরে আবার ইমেইল ও পাসওয়ার্ড দিয়ে লগইন করতে পারবেন।"
                        } else {
                            "Are you sure you want to log out of this account? You can log back in anytime with your email and password."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CharcoalInk
                    )
                    if (pendingCount > 0) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = CrimsonDestructive.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, CrimsonDestructive.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = if (strings.isBangla) {
                                    "⚠️ সতর্কতা: আপনার ${pendingCount}টি অফলাইন পরিবর্তন এখনো ক্লাউডে যায়নি। সিঙ্ক ছাড়া লগআউট করলে সেগুলো এই ফোন থেকে চিরতরে মুছে যাবে।"
                                } else {
                                    "⚠️ Warning: $pendingCount offline change(s) haven't synced to the cloud yet. Logging out without syncing will permanently delete them from this phone."
                                },
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = CrimsonDestructive,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isSyncingNow,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                            onClick = {
                                showSignOutConfirmDialog = false
                                onSyncAndSignOut()
                            }
                        ) {
                            Text(
                                if (strings.isBangla) "আগে সিঙ্ক করে লগআউট করুন"
                                else "Sync First & Log Out"
                            )
                        }
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isSyncingNow,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonDestructive),
                            border = BorderStroke(1.dp, CrimsonDestructive.copy(alpha = 0.6f)),
                            onClick = {
                                showSignOutConfirmDialog = false
                                onSignOut()
                            }
                        ) {
                            Text(
                                if (strings.isBangla) "সিঙ্ক ছাড়াই লগআউট করুন (ডেটা মুছবে)"
                                else "Log Out Without Syncing (Lose Data)"
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (pendingCount == 0) {
                    Button(
                        enabled = !isSyncingNow,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive),
                        onClick = {
                            showSignOutConfirmDialog = false
                            onSignOut()
                        }
                    ) {
                        Text(if (strings.isBangla) "হ্যাঁ, লগআউট করুন" else "Yes, Log Out")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirmDialog = false }) {
                    Text(if (strings.isBangla) "না, বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun IncomingGroupInvitationCard(
    invitation: GroupInvitation,
    isBusy: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val strings = LocalAppStrings.current
    AccountabilityCard(
        containerColor = AntiqueGoldSoft,
        borderColor = AntiqueGold
    ) {
        Text(
            text = if (strings.isBangla) {
                "✉️ নতুন গ্রুপে জয়েনের আমন্ত্রণ"
            } else {
                "✉️ Group Join Invitation"
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = AntiqueGoldDark
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (strings.isBangla) {
                "'${invitation.groupName}' গ্রুপের ম্যানেজার (${invitation.invitedByName.ifBlank { "ম্যানেজার" }}) আপনাকে তাদের গ্রুপে জয়েন করার রিকোয়েস্ট পাঠিয়েছেন। আপনি কি জয়েন করতে চান?"
            } else {
                "The Manager (${invitation.invitedByName.ifBlank { "Manager" }}) of '${invitation.groupName}' invited you to join their group. Would you like to join?"
            },
            style = MaterialTheme.typography.bodySmall,
            color = CharcoalInk
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = !isBusy,
                onClick = onDecline
            ) {
                Text(
                    if (strings.isBangla) "প্রত্যাখ্যান" else "Decline",
                    color = CrimsonDestructive
                )
            }
            Button(
                modifier = Modifier.weight(1f),
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = onAccept
            ) {
                Text(if (strings.isBangla) "জয়েন করুন" else "Accept & Join")
            }
        }
    }
}

@Composable
private fun SoloGroupSetupView(
    isSuperAdmin: Boolean,
    incomingInvitations: List<GroupInvitation> = emptyList(),
    isBusy: Boolean = false,
    onAcceptInvitation: (GroupInvitation) -> Unit = {},
    onDeclineInvitation: (GroupInvitation) -> Unit = {},
    onCreateGroupClick: () -> Unit,
    onJoinByCodeClick: () -> Unit,
    onOpenSuperAdmin: () -> Unit,
    onCheckForUpdate: () -> Unit = {},
    isCheckingForUpdate: Boolean = false,
    onSignOut: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (strings.isBangla) "জবাবদিহিতা গ্রুপ" else "Accountability Group",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = if (strings.isBangla) {
                        "যৌথ অগ্রগতি ও দৈনিক উৎসাহ"
                    } else {
                        "Shared progress & daily encouragement"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmSlate
                )
            }
            if (isSuperAdmin) {
                IconButton(onClick = onOpenSuperAdmin) {
                    Icon(Icons.Outlined.Shield, contentDescription = "Super Admin", tint = ForestEmeraldDark)
                }
            }
        }

        incomingInvitations.forEach { inv ->
            IncomingGroupInvitationCard(
                invitation = inv,
                isBusy = isBusy,
                onAccept = { onAcceptInvitation(inv) },
                onDecline = { onDeclineInvitation(inv) }
            )
        }

        AccountabilityCard(contentPadding = PaddingValues(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                CircularIconBadge(
                    icon = Icons.Outlined.Groups,
                    size = 48.dp,
                    iconSize = 24.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPillBadge(
                        text = if (strings.isBangla) "ব্যক্তিগত (Solo) মোড" else "Personal (Solo) Mode",
                        tone = PillTone.EMERALD
                    )
                    Text(
                        text = if (strings.isBangla) {
                            "একসাথে এগিয়ে যান জবাবদিহিতা গ্রুপে"
                        } else {
                            "Grow together with an accountability circle"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (strings.isBangla) {
                            "চাইলে নিজে নতুন গ্রুপ তৈরি করে সদস্যদের ইনভাইট করতে পারেন, অথবা কোড দিয়ে অন্য গ্রুপে যোগ দিতে পারেন।"
                        } else {
                            "Create your own group and invite unlimited members with a unique code, or join an existing group using an invite code."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmSlate
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            EmeraldPrimaryButton(
                text = if (strings.isBangla) "নতুন গ্রুপ তৈরি করুন" else "Create New Group",
                leadingIcon = Icons.Outlined.AddCircleOutline,
                onClick = onCreateGroupClick
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onJoinByCodeClick,
                shape = CircleShape,
                border = BorderStroke(1.dp, CardHairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Outlined.GroupAdd, contentDescription = null, tint = ForestEmeraldDark, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (strings.isBangla) "কোড দিয়ে গ্রুপে যোগ দিন" else "Join Group with Invite Code",
                    style = MaterialTheme.typography.titleSmall,
                    color = ForestEmeraldDark,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(onClick = onSignOut) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = null,
                        tint = CharcoalInk,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (strings.isBangla) "অ্যাকাউন্ট লগআউট / পরিবর্তন" else "Sign Out / Switch Account",
                        style = MaterialTheme.typography.titleSmall,
                        color = CharcoalInk,
                        fontWeight = FontWeight.Medium
                    )
                }
                TextButton(
                    onClick = onCheckForUpdate,
                    enabled = !isCheckingForUpdate
                ) {
                    Text(
                        text = if (isCheckingForUpdate) {
                            if (strings.isBangla) "আপডেট চেক হচ্ছে..." else "Checking for updates..."
                        } else {
                            if (strings.isBangla) {
                                "GoalFlow v${BuildConfig.VERSION_NAME} • আপডেট চেক করুন"
                            } else {
                                "GoalFlow v${BuildConfig.VERSION_NAME} • Check for Updates"
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ForestEmeraldDark
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberAvatarProgressRing(
    member: GroupMember,
    isCaptain: Boolean,
    isInspectable: Boolean = true,
    onClick: () -> Unit = {}
) {
    val safe = member.currentMonthCompletionPercent >= 80
    val ringColor = if (safe) ForestEmerald else CrimsonDestructive

    Column(
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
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
            } else if (!isInspectable) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Locked",
                    tint = WarmSlate,
                    modifier = Modifier
                        .size(14.dp)
                        .align(Alignment.BottomEnd)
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
    isEncouraged: Boolean = false,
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
            TextButton(
                onClick = onEncourage,
                enabled = !isEncouraged
            ) {
                Icon(
                    imageVector = if (isEncouraged) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = if (isEncouraged) ForestEmerald else CharcoalInk,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${strings.encourageBtn} (${submission.encouragementsCount})",
                    color = if (isEncouraged) ForestEmeraldDark else CharcoalInk
                )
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
    peerEvidenceUnlocked: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String, String) -> Unit
) {
    val strings = LocalAppStrings.current
    var weekLabel by remember(strings.isBangla) {
        mutableStateOf(if (strings.isBangla) "সাপ্তাহিক আপডেট" else "Weekly Update")
    }
    var target by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf("") }
    var evidenceNote by remember { mutableStateOf("") }
    var whyNot by remember { mutableStateOf("") }
    var improvement by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    val validator = remember { com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase() }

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
                if (peerEvidenceUnlocked) {
                    OutlinedTextField(
                        value = evidenceNote,
                        onValueChange = { evidenceNote = it },
                        label = {
                            Text(
                                if (strings.isBangla) "প্রমাণ / রিসিট লিংক বা নোট (ঐচ্ছিক)"
                                else "Evidence / Receipt Link or Note (Optional)"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val err = validator.validateWeeklyReviewInput(
                        target = target,
                        completed = completed,
                        isBangla = strings.isBangla
                    )
                    if (err != null) {
                        validationError = err
                    } else {
                        val completedWithEvidence = if (peerEvidenceUnlocked && evidenceNote.isNotBlank()) {
                            val tag = if (strings.isBangla) "প্রমাণ" else "Evidence"
                            "${completed.trim()} • $tag: ${evidenceNote.trim()}"
                        } else {
                            completed
                        }
                        onSubmit(weekLabel, target, completedWithEvidence, whyNot, improvement)
                    }
                }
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

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
    )
}
