package com.accountabilityos.app.feature.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.feature.goals.formatGoalNum
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase

@Composable
fun ManagerConsoleScreen(
    state: AccountabilityUiState,
    onBack: () -> Unit,
    onRefreshSync: () -> Unit = {},
    onAddMember: (fullName: String, subTeamId: String?) -> Unit,
    onInviteOrAddMemberByEmail: (email: String, subTeamId: String?) -> Unit = { _, _ -> },
    onCancelGroupInvitation: (invitationId: String) -> Unit = {},
    onRemoveMember: (memberId: String) -> Unit,
    onRotateCaptain: (subTeamId: String) -> Unit,
    onSetSubTeamCaptain: (subTeamId: String, memberId: String?) -> Unit = { _, _ -> },
    onToggleGroupFeature: (UnlockableFeature, Boolean) -> Unit,
    onSetMemberFeatureOverride: (memberId: String, feature: UnlockableFeature, unlocked: Boolean?) -> Unit,
    onPublishMonthlyResults: (welfareProjectTitle: String) -> Unit,
    onApproveDeletionRequest: (requestId: String) -> Unit = {},
    onRejectDeletionRequest: (requestId: String) -> Unit = {},
    onResolveJoinRequest: (memberId: String, approve: Boolean) -> Unit = { _, _ -> },
    onSetMemberManagerRole: (memberId: String, makeManager: Boolean) -> Unit = { _, _ -> },
    onStepDownManager: () -> Unit = {},
    onInspectMember: (GroupMember) -> Unit = {},
    onLockedPeerTap: () -> Unit = {},
    onDismissMemberInspection: () -> Unit = {},
    onManagerDirectDeleteGoal: (goalId: String) -> Unit = {},
    onManagerDirectDeleteHabit: (habitId: String) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var showCaptainPickerDialog by remember { mutableStateOf(false) }
    var showPublishDialog by remember { mutableStateOf(false) }
    var selectedMemberForUnlocks by remember { mutableStateOf<GroupMember?>(null) }
    var adminDeleteConfirm by remember { mutableStateOf<Triple<DeletionTargetType, String, String>?>(null) }
    var memberToRemoveConfirm by remember { mutableStateOf<GroupMember?>(null) }
    var memberRoleChangeConfirm by remember { mutableStateOf<Pair<GroupMember, Boolean>?>(null) }
    var showStepDownConfirm by remember { mutableStateOf(false) }
    var selectedSquadIndex by remember { mutableIntStateOf(0) }

    val pendingDeletions = state.pendingDeletionRequests
    val pendingJoins = state.group.pendingJoinRequests
    val peerProgressUnlocked = UnlockableFeature.PEER_PROGRESS_VISIBILITY in state.unlockedFeatures
    val incomeVisibilityUnlocked = UnlockableFeature.INCOME_VISIBILITY in state.unlockedFeatures
    val canInspectMember: (GroupMember) -> Boolean = { m ->
        m.userId == state.user.id || (peerProgressUnlocked && !state.group.isSoloMode)
    }
    val onMemberClick: (GroupMember) -> Unit = { m ->
        if (canInspectMember(m)) onInspectMember(m) else onLockedPeerTap()
    }
    // Even a Manager cannot directly self-delete their OWN Goals/Habits (must request peer Manager!)
    val userGoalRoots = remember(state.goals, state.user.id, state.user.isSuperAdmin) {
        val nonDefaults = state.goals.filter {
            !it.isDefaultSeed && (state.user.isSuperAdmin || it.userId != state.user.id)
        }
        val nonDefaultIds = nonDefaults.map { it.id }.toSet()
        nonDefaults.filter { it.parentGoalId == null || it.parentGoalId !in nonDefaultIds }
    }
    val userHabits = remember(state.habits, state.user.id, state.user.isSuperAdmin) {
        state.habits.filter {
            !it.isDefaultSeed && (state.user.isSuperAdmin || it.userId != state.user.id)
        }
    }

    val subTeams = state.group.subTeams
    val selectedSubTeam = subTeams.getOrNull(selectedSquadIndex.coerceIn(0, (subTeams.size - 1).coerceAtLeast(0)))
    val currentCaptainMember = remember(state.group, selectedSubTeam) {
        val teamMembers = if (selectedSubTeam == null) state.group.activeMembers
        else state.group.activeMembers.filter { it.subTeamId == selectedSubTeam.id }
        teamMembers.firstOrNull {
            it.role != MemberRole.MANAGER &&
                (it.id == selectedSubTeam?.currentCaptainMemberId || it.role == MemberRole.CAPTAIN)
        }
    }
    val currentCaptainName = currentCaptainMember?.fullName?.substringBefore("(")?.trim()
        ?: if (strings.isBangla) "কেউ নয়" else "None"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Top App Bar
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onRefreshSync) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh requests",
                            tint = ForestEmerald
                        )
                    }
                    StatusPillBadge(text = "Admin • ${state.group.inviteCode}", tone = PillTone.EMERALD)
                }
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
                            if (selectedSubTeam != null) {
                                showCaptainPickerDialog = true
                            }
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
                            text = if (strings.isBangla) {
                                "বর্তমান: $currentCaptainName"
                            } else {
                                "Current: $currentCaptainName"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                }
            }

            if (subTeams.size > 1) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subTeams.forEachIndexed { idx, team ->
                        FilterChip(
                            selected = idx == selectedSquadIndex,
                            onClick = { selectedSquadIndex = idx },
                            label = {
                                Text(
                                    text = team.name,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }
        }

        // 2.2 Pending Group Join Requests (Always visible so Manager always knows where requests arrive!)
        item {
            AccountabilityCard(
                topAccentColor = if (pendingJoins.isNotEmpty()) AntiqueGold else ForestEmerald
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "নতুন জয়েন রিকোয়েস্ট (${pendingJoins.size})"
                        } else {
                            "Pending Group Join Requests (${pendingJoins.size})"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = onRefreshSync,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = ForestEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (strings.isBangla) "রিফ্রেশ" else "Refresh",
                            color = ForestEmeraldDark
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (pendingJoins.isEmpty()) {
                    Text(
                        text = if (strings.isBangla) {
                            "বর্তমানে কোনো পেন্ডিং জয়েন রিকোয়েস্ট নেই। কেউ কোড (${state.group.inviteCode}) দিয়ে সাইন-আপ ও ইমেইল ভেরিফাই করলে এখানে এক্সেপ্ট/বাতিল করার জন্য দেখাবে।"
                        } else {
                            "No pending join requests right now. When someone signs up with code ${state.group.inviteCode} and verifies their email, they will appear here for Accept/Reject."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmSlate
                    )
                } else {
                    pendingJoins.forEachIndexed { idx, pm ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = CardHairlineBorder
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pm.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (strings.isBangla) "কোড দিয়ে জয়েন আবেদন করেছেন" else "Requested via invite code",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onResolveJoinRequest(pm.id, false) },
                                    enabled = !state.isGroupActionInProgress
                                ) {
                                    Text(if (strings.isBangla) "বাতিল" else "Reject", color = CrimsonDestructive)
                                }
                                Button(
                                    onClick = { onResolveJoinRequest(pm.id, true) },
                                    enabled = !state.isGroupActionInProgress,
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
                                ) {
                                    Text(if (strings.isBangla) "এক্সেপ্ট" else "Accept")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2.4.5 Outgoing Pending Group Invitations sent by Managers to users in other groups
        if (state.sentGroupInvitations.isNotEmpty()) {
            item {
                AccountabilityCard(
                    containerColor = ForestEmeraldSoft.copy(alpha = 0.45f),
                    borderColor = ForestEmerald.copy(alpha = 0.35f)
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "✉️ পাঠানো জয়েন রিকোয়েস্ট / আমন্ত্রণ (${state.sentGroupInvitations.size})"
                        } else {
                            "✉️ Sent Group Invitations (${state.sentGroupInvitations.size})"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ForestEmeraldDark
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    state.sentGroupInvitations.forEachIndexed { idx, inv ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 6.dp),
                                color = CardHairlineBorder
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = inv.invitedUserName.ifBlank { inv.invitedEmail },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (strings.isBangla) {
                                        "${inv.invitedEmail} • উত্তরের অপেক্ষায়"
                                    } else {
                                        "${inv.invitedEmail} • Awaiting response"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                            }
                            TextButton(
                                enabled = !state.isGroupActionInProgress,
                                onClick = { onCancelGroupInvitation(inv.id) }
                            ) {
                                Text(
                                    if (strings.isBangla) "বাতিল" else "Cancel",
                                    color = CrimsonDestructive
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2.5 Group Admin Deletion Approval Dashboard (Goal & Habit Delete Requests)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (strings.isBangla) {
                        "ডিলিট অনুমোদন ড্যাশবোর্ড (${pendingDeletions.size})"
                    } else {
                        "Deletion Approval Dashboard (${pendingDeletions.size})"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                StatusPillBadge(
                    text = if (pendingDeletions.isNotEmpty()) {
                        if (strings.isBangla) "অপেক্ষমাণ: ${pendingDeletions.size}" else "Pending: ${pendingDeletions.size}"
                    } else {
                        if (strings.isBangla) "সব ক্লিয়ার ✓" else "All Clear ✓"
                    },
                    tone = if (pendingDeletions.isNotEmpty()) PillTone.GOLD else PillTone.EMERALD
                )
            }
        }

        item {
            if (pendingDeletions.isEmpty()) {
                AccountabilityCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircleOutline,
                            contentDescription = null,
                            tint = ForestEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "বর্তমানে কোনো গোল বা অভ্যাস ডিলিটের পেন্ডিং আবেদন নেই। কোনো সদস্য গোল/অভ্যাস ডিলিট আবেদন করলে এখানে অনুমোদনের জন্য দেখাবে।"
                            } else {
                                "No pending Goal or Habit deletion requests. Member requests will appear here for Admin approval."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmSlate
                        )
                    }
                }
            } else {
                AccountabilityCard(
                    topAccentColor = AntiqueGold,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    pendingDeletions.forEachIndexed { idx, req ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = CardHairlineBorder
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPillBadge(
                                    text = if (req.targetType == DeletionTargetType.GOAL) {
                                        if (strings.isBangla) "🎯 গোল ডিলিট আবেদন" else "🎯 Goal Delete"
                                    } else {
                                        if (strings.isBangla) "🔁 অভ্যাস ডিলিট আবেদন" else "🔁 Habit Delete"
                                    },
                                    tone = PillTone.GOLD
                                )
                                Text(
                                    text = req.createdDateIso,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                            }
                            Text(
                                text = req.targetTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (strings.isBangla) {
                                    "আবেদনকারী: ${req.requesterName} • ${req.targetMeta}"
                                } else {
                                    "Requested by: ${req.requesterName} • ${req.targetMeta}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSlate
                            )
                            if (req.reason.isNotBlank()) {
                                Text(
                                    text = if (strings.isBangla) "কারণ: ${req.reason}" else "Reason: ${req.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CharcoalInk
                                )
                            }
                            val isOwnRequest = req.requesterUserId == state.user.id && !state.user.isSuperAdmin
                            if (isOwnRequest) {
                                StatusPillBadge(
                                    text = if (strings.isBangla) {
                                        "🔒 আপনার নিজের আবেদন — অন্য ম্যানেজারের অনুমোদনের অপেক্ষায়"
                                    } else {
                                        "🔒 Your own request — another Manager must approve"
                                    },
                                    tone = PillTone.GOLD
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onRejectDeletionRequest(req.id) },
                                        enabled = !state.isGroupActionInProgress,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (strings.isBangla) "বাতিল (রাখুন)" else "Reject")
                                    }
                                    Button(
                                        onClick = { onApproveDeletionRequest(req.id) },
                                        enabled = !state.isGroupActionInProgress,
                                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (strings.isBangla) "অনুমোদন ও ডিলিট" else "Approve & Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2.6 Group Admin Direct Delete Controls for Active User Goals & Habits
        if (userGoalRoots.isNotEmpty() || userHabits.isNotEmpty()) {
            item {
                AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = if (strings.isBangla) {
                            "অ্যাডমিন সরাসরি নিয়ন্ত্রণ (সদস্যদের গোল ও অভ্যাস)"
                        } else {
                            "Admin Direct Control (Active Goals & Habits)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (strings.isBangla) {
                            "শুধুমাত্র গ্রুপ অ্যাডমিন/ম্যানেজার এখান থেকে সরাসরি গোল বা অভ্যাস ডিলিট করতে পারবেন।"
                        } else {
                            "Only Group Admin/Manager has direct delete access for user Goals & Habits."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    userGoalRoots.forEachIndexed { idx, goal ->
                        if (idx > 0) HorizontalDivider(color = CardHairlineBorder)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "🎯 ${goal.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${goal.priorityRank.titleBn} • ${goal.horizon.titleBn}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                            }
                            IconButton(
                                onClick = {
                                    adminDeleteConfirm = Triple(DeletionTargetType.GOAL, goal.id, goal.title)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Admin delete goal",
                                    tint = CrimsonDestructive,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    if (userGoalRoots.isNotEmpty() && userHabits.isNotEmpty()) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = CardHairlineBorder
                        )
                    }

                    userHabits.forEachIndexed { idx, habit ->
                        if (idx > 0) HorizontalDivider(color = CardHairlineBorder)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "🔁 ${habit.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = habit.tier.titleBn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                            }
                            IconButton(
                                onClick = {
                                    adminDeleteConfirm = Triple(DeletionTargetType.HABIT, habit.id, habit.title)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Admin delete habit",
                                    tint = CrimsonDestructive,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Group Members Roster (Inspect Goals/Habits, Co-Manager Role, Unlock, Kick)
        item {
            Text(
                text = "${strings.groupMembersSection} (${state.group.activeMembers.size})",
                style = MaterialTheme.typography.titleLarge
            )
        }

        item {
            AccountabilityCard(contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)) {
                state.group.activeMembers.forEachIndexed { index, member ->
                    if (index > 0) {
                        HorizontalDivider(color = CardHairlineBorder)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onMemberClick(member) },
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
                                    text = if (strings.isBangla) {
                                        "মাস ${member.currentMonthCompletionPercent}% • গোল ${member.goalCompletionPercent}% • অভ্যাস ${member.habitCompletionPercent}%"
                                    } else {
                                        "Mo ${member.currentMonthCompletionPercent}% • Goal ${member.goalCompletionPercent}% • Habit ${member.habitCompletionPercent}%"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmSlate
                                )
                                if (incomeVisibilityUnlocked) {
                                    val incVal = if (member.userId == state.user.id) state.user.privateMonthlyIncomeBdt else member.visibleMonthlyIncomeBdt
                                    incVal?.let { inc ->
                                        Text(
                                            text = if (strings.isBangla) "💰 আয়: ৳${com.accountabilityos.app.feature.group.formatBdt(inc)}"
                                            else "💰 Income: ৳${com.accountabilityos.app.feature.group.formatBdt(inc)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AntiqueGoldDark,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            if (member.role == MemberRole.CAPTAIN) {
                                StatusPillBadge(text = "Captain", tone = PillTone.GOLD)
                            } else if (member.role == MemberRole.MANAGER) {
                                StatusPillBadge(text = "Manager", tone = PillTone.EMERALD)
                            }

                            if (member.userId != state.user.id) {
                                IconButton(
                                    onClick = { memberToRemoveConfirm = member },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.RemoveCircleOutline,
                                        contentDescription = "Kick member",
                                        tint = CrimsonDestructive,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Action chips in wrapping FlowRow so nothing clips off-screen on 360dp devices
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val inspectable = canInspectMember(member)
                            Surface(
                                shape = CircleShape,
                                color = if (inspectable) ForestEmeraldSoft else MutedSlateSoft,
                                modifier = Modifier.clickable { onMemberClick(member) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (inspectable) Icons.Outlined.Visibility else Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = if (inspectable) ForestEmeraldDark else WarmSlate,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (inspectable) {
                                            if (strings.isBangla) "গোল ও History" else "Goals & History"
                                        } else {
                                            if (strings.isBangla) "বন্ধ (OFF)" else "Hidden (OFF)"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (inspectable) ForestEmeraldDark else WarmSlate
                                    )
                                }
                            }

                            if (member.userId != state.user.id || state.user.isSuperAdmin) {
                                val isMemberManager = member.role == MemberRole.MANAGER
                                Surface(
                                    shape = CircleShape,
                                    color = if (isMemberManager) AntiqueGoldSoft else WarmSurfaceContainer,
                                    modifier = Modifier.clickable {
                                        memberRoleChangeConfirm = member to !isMemberManager
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AdminPanelSettings,
                                            contentDescription = null,
                                            tint = if (isMemberManager) AntiqueGoldDark else CharcoalInk,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (isMemberManager) {
                                                if (strings.isBangla) "ম্যানেজার ✓" else "Demote"
                                            } else {
                                                if (strings.isBangla) "+ কো-ম্যানেজার" else "+ Co-Manager"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isMemberManager) AntiqueGoldDark else CharcoalInk
                                        )
                                    }
                                }
                            }

                            // 1-Tap Per-Member Self Edit/Delete Lock/Unlock Pill (not for self unless Super Admin)
                            if (member.userId != state.user.id || state.user.isSuperAdmin) {
                                val effectiveSelfEditUnlocked = member.featureOverrides[UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS]
                                    ?: (UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS in state.group.enabledFeatures)
                                Surface(
                                    shape = CircleShape,
                                    color = if (effectiveSelfEditUnlocked) ForestEmeraldSoft else CrimsonSoft,
                                    modifier = Modifier.clickable {
                                        onSetMemberFeatureOverride(
                                            member.id,
                                            UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS,
                                            !effectiveSelfEditUnlocked
                                        )
                                    }
                                ) {
                                    Text(
                                        text = if (effectiveSelfEditUnlocked) {
                                            if (strings.isBangla) "🔓 আনলক" else "🔓 Unlocked"
                                        } else {
                                            if (strings.isBangla) "🔒 লক" else "🔒 Locked"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (effectiveSelfEditUnlocked) ForestEmeraldDark else CrimsonDestructive,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            if (member.role != MemberRole.MANAGER) {
                                Surface(
                                    shape = CircleShape,
                                    color = WarmSurfaceContainer,
                                    modifier = Modifier.clickable { selectedMemberForUnlocks = member }
                                ) {
                                    Text(
                                        text = if (strings.isBangla) "ফিচার" else "Features",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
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
                                checkedTrackColor = ForestEmerald,
                                checkedBorderColor = ForestEmeraldDark,
                                uncheckedThumbColor = WarmSlate,
                                uncheckedTrackColor = SwitchOffTrack,
                                uncheckedBorderColor = WarmSlate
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

        // 6. Voluntary Manager Step-Down Card (with mandatory confirmation popup)
        val meAsActiveManager = state.group.activeMembers.any {
            it.userId == state.user.id && it.role == MemberRole.MANAGER
        }
        if (meAsActiveManager) {
            item {
                AccountabilityCard(
                    containerColor = CrimsonSoft.copy(alpha = 0.4f),
                    borderColor = CrimsonDestructive.copy(alpha = 0.35f)
                ) {
                    Text(
                        text = if (strings.isBangla) "ম্যানেজার পদ ত্যাগ করুন" else "Step Down from Manager Role",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = CrimsonDestructive
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (strings.isBangla) {
                            "চাইলে আপনি ম্যানেজার পদ থেকে সরে সাধারণ সদস্য হয়ে যেতে পারেন (কমপক্ষে অন্য একজন সক্রিয় ম্যানেজার থাকতে হবে)।"
                        } else {
                            "You may step down from Manager to regular Member (at least one other active Manager is required)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CharcoalInk
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showStepDownConfirm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (strings.isBangla) "ম্যানেজার পদ থেকে সরে দাঁড়ান" else "Step Down as Manager",
                            color = CrimsonDestructive,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showStepDownConfirm) {
        val otherManagers = state.group.activeMembers.count { it.userId != state.user.id && it.role == MemberRole.MANAGER }
        AlertDialog(
            onDismissRequest = { showStepDownConfirm = false },
            title = {
                Text(if (strings.isBangla) "ম্যানেজার পদ ছাড়তে চান?" else "Confirm Step Down")
            },
            text = {
                Text(
                    if (otherManagers <= 0 && !state.user.isSuperAdmin) {
                        if (strings.isBangla) {
                            "আপনি এই গ্রুপের একমাত্র ম্যানেজার। পদ ছাড়ার আগে উপরের সদস্য তালিকা থেকে অন্য একজনকে '+ কো-ম্যানেজার' বানিয়ে নিন।"
                        } else {
                            "You are the sole Manager. Promote another member to '+ Co-Manager' first."
                        }
                    } else {
                        if (strings.isBangla) {
                            "আপনি কি নিশ্চিতভাবে ম্যানেজার পদ থেকে সরে গিয়ে সাধারণ সদস্য হতে চান?"
                        } else {
                            "Are you sure you want to step down from Manager to regular Member?"
                        }
                    }
                )
            },
            confirmButton = {
                if (otherManagers > 0 || state.user.isSuperAdmin) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive),
                        onClick = {
                            showStepDownConfirm = false
                            onStepDownManager()
                        }
                    ) {
                        Text(if (strings.isBangla) "হ্যাঁ, সরে দাঁড়ান" else "Yes, Step Down")
                    }
                } else {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                        onClick = { showStepDownConfirm = false }
                    ) {
                        Text(if (strings.isBangla) "ঠিক আছে" else "OK")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showStepDownConfirm = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }

    memberRoleChangeConfirm?.let { (target, makeManager) ->
        AlertDialog(
            onDismissRequest = { memberRoleChangeConfirm = null },
            title = {
                Text(
                    if (makeManager) {
                        if (strings.isBangla) "কো-ম্যানেজার বানাবেন?" else "Promote to Co-Manager?"
                    } else {
                        if (strings.isBangla) "ম্যানেজার পদ সরাবেন?" else "Remove Manager Role?"
                    }
                )
            },
            text = {
                Text(
                    if (makeManager) {
                        if (strings.isBangla) "'${target.fullName}'-কে গ্রুপের কো-ম্যানেজার বানাতে চান?"
                        else "Promote '${target.fullName}' to Co-Manager?"
                    } else {
                        if (strings.isBangla) "'${target.fullName}'-কে ম্যানেজার পদ থেকে সাধারণ সদস্য করতে চান?"
                        else "Demote '${target.fullName}' from Manager to regular Member?"
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (makeManager) ForestEmerald else CrimsonDestructive
                    ),
                    onClick = {
                        onSetMemberManagerRole(target.id, makeManager)
                        memberRoleChangeConfirm = null
                    }
                ) {
                    Text(if (strings.isBangla) "হ্যাঁ, নিশ্চিত" else "Yes, Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { memberRoleChangeConfirm = null }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }

    if (showAddMemberDialog) {
        if (state.isLiveSupabaseSync) {
            AddOrInviteMemberByEmailDialog(
                inviteCode = state.group.inviteCode,
                subTeams = state.group.subTeams,
                isBusy = state.isGroupActionInProgress,
                onDismiss = { showAddMemberDialog = false },
                onSubmitEmail = { emailInput, subTeamId ->
                    onInviteOrAddMemberByEmail(emailInput, subTeamId)
                    showAddMemberDialog = false
                }
            )
        } else {
            AddMemberDialog(
                subTeams = state.group.subTeams,
                onDismiss = { showAddMemberDialog = false },
                onAdd = { name, teamId ->
                    onAddMember(name, teamId)
                    showAddMemberDialog = false
                }
            )
        }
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

    memberToRemoveConfirm?.let { targetMember ->
        AlertDialog(
            onDismissRequest = { memberToRemoveConfirm = null },
            title = {
                Text(if (strings.isBangla) "সদস্য অপসারণ নিশ্চিত করুন" else "Confirm Member Removal")
            },
            text = {
                Text(
                    if (strings.isBangla) {
                        "'${targetMember.fullName}'-কে গ্রুপ থেকে অপসারণ করতে চান?"
                    } else {
                        "Remove '${targetMember.fullName}' from the accountability group?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveMember(targetMember.id)
                        memberToRemoveConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                ) {
                    Text(if (strings.isBangla) "হ্যাঁ, অপসারণ করুন" else "Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { memberToRemoveConfirm = null }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }

    if (showCaptainPickerDialog && selectedSubTeam != null) {
        val eligibleCandidates = remember(state.group.activeMembers, selectedSubTeam.id) {
            state.group.activeMembers.filter {
                it.role != MemberRole.MANAGER &&
                    (it.subTeamId == null || it.subTeamId == selectedSubTeam.id)
            }
        }
        var chosenMemberId by remember(selectedSubTeam.id, currentCaptainMember?.id) {
            mutableStateOf(currentCaptainMember?.id)
        }
        AlertDialog(
            onDismissRequest = { showCaptainPickerDialog = false },
            title = {
                Text(if (strings.isBangla) "ক্যাপ্টেন নির্বাচন / পরিবর্তন" else "Select or Remove Captain")
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "নিচের তালিকা থেকে যেকোনো সক্রিয় সদস্যকে ক্যাপ্টেন করুন অথবা ক্যাপ্টেন সরিয়ে দিন। এটি ক্লাউডেও সিঙ্ক হবে।"
                        } else {
                            "Pick any active member as Captain, or clear the Captain role. Syncs automatically to the cloud."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmSlate
                    )

                    // Option 0: Remove / No Captain
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { chosenMemberId = null }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = chosenMemberId == null,
                            onClick = { chosenMemberId = null }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (strings.isBangla) "কোনো ক্যাপ্টেন নয় (ক্যাপ্টেন সরান)" else "No Captain (Remove Captain)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (chosenMemberId == null) CrimsonDestructive else CharcoalInk,
                            fontWeight = if (chosenMemberId == null) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }

                    HorizontalDivider(color = CardHairlineBorder)

                    if (eligibleCandidates.isEmpty()) {
                        Text(
                            text = if (strings.isBangla) {
                                "এই স্কোয়াডে ম্যানেজার ছাড়া এখনো কোনো সক্রিয় সাধারণ সদস্য নেই।"
                            } else {
                                "No active regular members in this squad yet."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = WarmSlate
                        )
                    } else {
                        eligibleCandidates.forEach { candidate ->
                            val isSelected = chosenMemberId == candidate.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { chosenMemberId = candidate.id }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { chosenMemberId = candidate.id }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = candidate.fullName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = "${candidate.currentMonthCompletionPercent}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarmSlate
                                    )
                                }
                            }
                        }

                        if (eligibleCandidates.size >= 2) {
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = {
                                    onRotateCaptain(selectedSubTeam.id)
                                    showCaptainPickerDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Autorenew,
                                    contentDescription = null,
                                    tint = AntiqueGoldDark,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (strings.isBangla) "অটো-রোটেশন (পরবর্তী সদস্য)" else "Auto-Rotate to Next Member",
                                    color = AntiqueGoldDark
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    onClick = {
                        onSetSubTeamCaptain(selectedSubTeam.id, chosenMemberId)
                        showCaptainPickerDialog = false
                    }
                ) {
                    Text(if (strings.isBangla) "সেভ করুন" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCaptainPickerDialog = false }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }

    adminDeleteConfirm?.let { (type, id, title) ->
        AlertDialog(
            onDismissRequest = { adminDeleteConfirm = null },
            title = {
                Text(
                    if (strings.isBangla) "অ্যাডমিন ডিলিট নিশ্চিত করুন"
                    else "Confirm Admin Delete"
                )
            },
            text = {
                Text(
                    if (strings.isBangla) {
                        "'$title' (${type.titleBn}) স্থায়ীভাবে ডিলিট করতে চান? গোলের ক্ষেত্রে সব স্তর একসাথে মুছে যাবে।"
                    } else {
                        "Permanently delete '$title' (${type.titleEn})? For goals, all linked horizons will be removed."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (type) {
                            DeletionTargetType.GOAL -> onManagerDirectDeleteGoal(id)
                            DeletionTargetType.HABIT -> onManagerDirectDeleteHabit(id)
                        }
                        adminDeleteConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                ) {
                    Text(if (strings.isBangla) "হ্যাঁ, ডিলিট করুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { adminDeleteConfirm = null }) {
                    Text(if (strings.isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun AddOrInviteMemberByEmailDialog(
    inviteCode: String,
    subTeams: List<SubTeam>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmitEmail: (email: String, subTeamId: String?) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val validator = remember { ValidateGoalAndHabitRulesUseCase() }
    var email by remember { mutableStateOf("") }
    var selectedTeamId by remember(subTeams) { mutableStateOf(subTeams.firstOrNull()?.id) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (strings.isBangla) "নতুন সদস্য যোগ করুন" else "Add / Invite Member")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Group Invite Code Box + One-Tap Copy
                Text(
                    text = if (strings.isBangla) "গ্রুপ ইনভাইট কোড:" else "Group Invite Code:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = CharcoalInk
                )
                Surface(
                    color = ForestEmeraldSoft,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = inviteCode.ifBlank { "—" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = ForestEmeraldDark
                        )
                        if (inviteCode.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Group Invite Code", inviteCode))
                                    Toast.makeText(
                                        context,
                                        if (strings.isBangla) "গ্রুপ কোড কপি হয়েছে ✓" else "Invite code copied ✓",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy code",
                                    tint = ForestEmeraldDark
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = CardHairlineBorder)

                // 2. Direct Add / Invite by Registered Email
                Text(
                    text = if (strings.isBangla) {
                        "অথবা নিবন্ধিত ইউজারের ইমেইল দিন:"
                    } else {
                        "Or add an existing user by email:"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = CharcoalInk
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    enabled = !isBusy,
                    label = {
                        Text(if (strings.isBangla) "ইমেইল অ্যাড্রেস" else "Email Address")
                    },
                    placeholder = { Text("name@example.com") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.MailOutline,
                            contentDescription = null,
                            tint = ForestEmerald
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (strings.isBangla) {
                        "• ইউজার কোনো গ্রুপে না থাকলে সরাসরি আপনার গ্রুপে যুক্ত হয়ে যাবে।\n• ইতিমধ্যে অন্য কোনো গ্রুপে থাকলে তার কাছে জয়েনের রিকোয়েস্ট যাবে।"
                    } else {
                        "• If the user isn't in any group yet, they'll join directly.\n• If already in another group, they'll receive an invitation request to accept or decline."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmSlate
                )

                if (subTeams.size > 1) {
                    Text(
                        text = if (strings.isBangla) "স্কোয়াড নির্বাচন:" else "Select Squad:",
                        style = MaterialTheme.typography.labelLarge
                    )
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
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val clean = email.trim()
                    if (!validator.isValidEmailFormat(clean)) {
                        validationError = if (strings.isBangla) {
                            "অনুগ্রহ করে সঠিক ইমেইল অ্যাড্রেস লিখুন।"
                        } else {
                            "Please enter a valid email address."
                        }
                    } else {
                        onSubmitEmail(clean, selectedTeamId)
                    }
                }
            ) {
                Text(if (strings.isBangla) "যোগ করুন / পাঠান" else "Add / Send")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (strings.isBangla) "বন্ধ করুন" else "Close")
            }
        }
    )
    ValidationWarningPopup(message = validationError, onDismiss = { validationError = null })
}

@Composable
private fun AddMemberDialog(
    subTeams: List<SubTeam>,
    onDismiss: () -> Unit,
    onAdd: (String, String?) -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    var selectedTeamId by remember(subTeams) { mutableStateOf(subTeams.firstOrNull()?.id) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (strings.isBangla) "নতুন সদস্য যোগ করুন" else "Add New Member") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (strings.isBangla) "সদস্যের পূর্ণ নাম" else "Member Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (strings.isBangla) "স্কোয়াড (৪–৫ জন) নির্বাচন:" else "Select Squad (4–5 members):",
                    style = MaterialTheme.typography.labelLarge
                )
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
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    if (name.isBlank()) {
                        validationError = if (strings.isBangla) {
                            "অনুগ্রহ করে সদস্যের পূর্ণ নাম লিখুন।"
                        } else {
                            "Please enter the member's full name."
                        }
                    } else {
                        onAdd(name, selectedTeamId)
                    }
                }
            ) {
                Text(if (strings.isBangla) "যোগ করুন" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (strings.isBangla) "বাতিল" else "Cancel") }
        }
    )

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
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
                    text = if (strings.isBangla) {
                        "এই সদস্যের জন্য যেকোনো ফিচার ব্যক্তিগতভাবে আনলক বা লক করুন:"
                    } else {
                        "Override any feature individually for this member:"
                    },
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
                                    text = if (strings.isBangla) {
                                        "ব্যক্তিগত ওভাররাইড সক্রিয় (রিসেট করতে ট্যাপ করুন)"
                                    } else {
                                        "Custom override active (tap to reset)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ForestEmerald,
                                    modifier = Modifier.clickable { onToggleOverride(feature, null) }
                                )
                            }
                        }
                        Switch(
                            checked = effective,
                            onCheckedChange = { onToggleOverride(feature, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureCardWhite,
                                checkedTrackColor = ForestEmerald,
                                checkedBorderColor = ForestEmeraldDark,
                                uncheckedThumbColor = WarmSlate,
                                uncheckedTrackColor = SwitchOffTrack,
                                uncheckedBorderColor = WarmSlate
                            )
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
                Text(if (strings.isBangla) "সম্পন্ন" else "Done")
            }
        }
    )
}

@Composable
private fun PublishMonthlyResultsDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    var project by remember(strings.isBangla) {
        mutableStateOf(
            if (strings.isBangla) "আস-সুন্নাহ ফাউন্ডেশন মসজিদ কমপ্লেক্স (১ বর্গফুট)"
            else "As-Sunnah Foundation Mosque Complex (1 sq ft)"
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (strings.isBangla) "মাসিক ফলাফল ও সাদাকা বরাদ্দ প্রকাশ"
                else "Publish Monthly Results & Sadaqah"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (strings.isBangla) {
                        "≥৮০% সদস্যদের ৫% Personal Fund-এ যুক্ত হবে এবং <৮০% সদস্যদের ১০% সাদাকা ফান্ডে যাবে (যার সওয়াবের অংশীদার হবেন ≥৮০% অর্জনকারীরা)।"
                    } else {
                        "Members ≥80% add 5% to Personal Fund; members <80% contribute 10% to Sadaqah credited to ≥80% achievers."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = project,
                    onValueChange = { project = it },
                    label = {
                        Text(if (strings.isBangla) "কল্যাণকর সাদাকা খাতের নাম" else "Welfare / Sadaqah Project Name")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (project.isBlank()) {
                        validationError = if (strings.isBangla) {
                            "অনুগ্রহ করে কল্যাণকর সাদাকা খাতের নাম লিখুন।"
                        } else {
                            "Please enter a welfare / Sadaqah project name."
                        }
                    } else {
                        onConfirm(project)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
            ) {
                Text(if (strings.isBangla) "ফলাফল প্রকাশ করুন" else "Publish Results")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (strings.isBangla) "বাতিল" else "Cancel") }
        }
    )

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
    )
}
