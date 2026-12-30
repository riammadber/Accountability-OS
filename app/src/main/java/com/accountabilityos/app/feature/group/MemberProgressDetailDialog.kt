package com.accountabilityos.app.feature.group

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.usecase.DecimalInputHelper
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun MemberProgressDetailDialog(
    snapshot: MemberInspectionSnapshot,
    sentRestoreRequests: List<GoalRestoreRequest> = emptyList(),
    canDirectDelete: Boolean,
    todayDate: LocalDate,
    onDismiss: () -> Unit,
    onDirectDeleteGoal: (String) -> Unit,
    onDirectDeleteHabit: (String) -> Unit,
    onRefreshMember: () -> Unit = {},
    onRequestGoalRestore: (goalId: String, targetUserId: String, reason: String) -> Unit = { _, _, _ -> },
    onCancelGoalRestore: (requestId: String, goalId: String) -> Unit = { _, _ -> }
) {
    val strings = LocalAppStrings.current
    val isBangla = strings.isBangla
    val member = snapshot.member

    var selectedTabIndex by remember { mutableIntStateOf(0) } // 0 = Active Goals, 1 = Habits, 2 = History (if allowed)
    var selectedHorizon by remember { mutableStateOf<GoalHorizon?>(null) } // null = All
    var pendingDelete by remember { mutableStateOf<Triple<DeletionTargetType, String, String>?>(null) }
    var undoTargetGoal by remember { mutableStateOf<SmartGoal?>(null) }
    var undoReasonText by remember { mutableStateOf("") }

    val memberEffectiveStart = remember(member.programStartDateIso, member.trialStartDateIso, member.trialEndDateIso, todayDate) {
        val ps = parseIsoDate(member.programStartDateIso)
        if (ps != null && !ps.isAfter(todayDate)) ps else null
    }
    val earliestGoalStart = remember(snapshot.goals) {
        snapshot.goals
            .mapNotNull { parseIsoDate(it.startDateIso) }
            .minOrNull()
    }
    val todayIso = todayDate.toString()

    val filteredGoals = remember(snapshot.goals, selectedHorizon) {
        val sorted = snapshot.goals.sortedWith(
            compareBy<SmartGoal> { it.horizon.orderIndex }
                .thenBy { it.priorityRank.ordinal }
                .thenBy { it.startDateIso }
        )
        if (selectedHorizon == null) sorted else sorted.filter { it.horizon == selectedHorizon }
    }

    val archivedIds = remember(snapshot.archivedGoals) {
        snapshot.archivedGoals.map { it.id }.toSet()
    }
    val sentByGoalId = remember(sentRestoreRequests, member.userId) {
        sentRestoreRequests
            .filter { it.targetUserId == member.userId }
            .associateBy { it.goalId }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(24.dp),
            color = WarmAlabaster,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, CardHairlineBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. Dark Emerald Hero Header
                Surface(
                    color = ForestEmerald,
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(HeroTileGlass),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = member.avatarInitials,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PureCardWhite
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = member.fullName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = PureCardWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = HeroTileGlass
                                    ) {
                                        Text(
                                            text = roleLabel(member.role, isBangla),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PureCardWhite,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (snapshot.isReadOnly) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.White.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = if (isBangla) "শুধু দেখার জন্য" else "Read-Only",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PureCardWhite.copy(alpha = 0.95f),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            IconButton(onClick = onRefreshMember) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = if (isBangla) "রিফ্রেশ" else "Refresh",
                                    tint = PureCardWhite
                                )
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = if (isBangla) "বন্ধ করুন" else "Close",
                                    tint = PureCardWhite
                                )
                            }
                        }

                        // Real-Time Income Pill (ONLY visible when INCOME_VISIBILITY is ON or own profile!)
                        snapshot.visibleMonthlyIncomeBdt?.let { incomeBdt ->
                            Surface(
                                shape = CircleShape,
                                color = HeroTileGlass
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = HeroRingOnTarget,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isBangla) {
                                            "বর্তমান মাসিক আয়: ৳${formatBdt(incomeBdt)}"
                                        } else {
                                            "Current Monthly Income: ৳${formatBdt(incomeBdt)}"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureCardWhite
                                    )
                                }
                            }
                        }

                        // Program Start / Trial Schedule Strip
                        val scheduleLabel = buildScheduleSummary(
                            member = member,
                            earliestGoalStart = earliestGoalStart,
                            isBangla = isBangla
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                tint = PureCardWhite.copy(alpha = 0.85f),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = scheduleLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = PureCardWhite.copy(alpha = 0.92f)
                            )
                        }

                        // 3-Tile Monthly Report Breakdown (Strictly Current Calendar Month / 100%)
                        val monthLabel = remember(todayDate, isBangla) {
                            com.accountabilityos.domain.usecase.GoalTimelineCalculator()
                                .formatMonthYearLabel(todayDate.toString(), isBangla)
                        }
                        Text(
                            text = if (isBangla) "$monthLabel — মাসিক রিপোর্ট (১০০%-এর মধ্যে)" else "$monthLabel — Monthly Report (of 100%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = PureCardWhite.copy(alpha = 0.85f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HeroMetricTile(
                                modifier = Modifier.weight(1f),
                                label = if (isBangla) "মাসিক মোট" else "Monthly Total",
                                value = "${member.currentMonthCompletionPercent}%",
                                subLabel = if (isBangla) "সাপ্তাহিক: ${member.weeklyCompletionPercent}%" else "Wk: ${member.weeklyCompletionPercent}%",
                                accentColor = if (member.currentMonthCompletionPercent >= 80) HeroRingOnTarget else HeroRingBelowTarget
                            )
                            HeroMetricTile(
                                modifier = Modifier.weight(1f),
                                label = if (isBangla) "মাসিক গোল (৭০%)" else "Goal (70%)",
                                value = "${member.goalCompletionPercent}%",
                                subLabel = if (isBangla) "${snapshot.goals.size} টি" else "${snapshot.goals.size} items",
                                accentColor = PureCardWhite
                            )
                            HeroMetricTile(
                                modifier = Modifier.weight(1f),
                                label = if (isBangla) "মাসিক অভ্যাস (৩০%)" else "Habit (30%)",
                                value = "${member.habitCompletionPercent}%",
                                subLabel = if (isBangla) "${snapshot.habits.size} টি" else "${snapshot.habits.size} items",
                                accentColor = PureCardWhite
                            )
                        }
                    }
                }

                // 2. Privacy Note + Segmented Tabs (2 for Peers, 3 for Manager/Owner with History)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = ForestEmeraldDark,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isBangla) {
                                "দৈনিক To-Do ও Fund লেজার সবসময় সম্পূর্ণ গোপন থাকে।"
                            } else {
                                "Personal To-Dos and Fund ledger remain strictly private."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                    val tabOptions = buildList {
                        add(if (isBangla) "বর্তমান (${snapshot.goals.size})" else "Active (${snapshot.goals.size})")
                        add(if (isBangla) "অভ্যাস (${snapshot.habits.size})" else "Habits (${snapshot.habits.size})")
                        if (snapshot.canViewHistory) {
                            add(if (isBangla) "পূর্বের (${snapshot.archivedGoals.size})" else "History (${snapshot.archivedGoals.size})")
                        }
                    }
                    if (selectedTabIndex >= tabOptions.size) selectedTabIndex = 0
                    SegmentedTabRow(
                        options = tabOptions,
                        selectedIndex = selectedTabIndex,
                        onSelect = { selectedTabIndex = it }
                    )
                }

                // 3. Body Content
                when (selectedTabIndex) {
                    0 -> {
                        // Horizon Filter Pills
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val filters: List<Pair<GoalHorizon?, String>> = listOf(
                                null to (if (isBangla) "সব" else "All"),
                                GoalHorizon.SIX_MONTH to (if (isBangla) "৬ মাস" else "6M"),
                                GoalHorizon.QUARTERLY to (if (isBangla) "কোয়ার্টার" else "Quarter"),
                                GoalHorizon.MONTHLY to (if (isBangla) "মাসিক" else "Month"),
                                GoalHorizon.WEEKLY to (if (isBangla) "সাপ্তাহিক" else "Week")
                            )
                            filters.forEach { (horizon, label) ->
                                val selected = selectedHorizon == horizon
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) ForestEmerald else PureCardWhite,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) ForestEmerald else CardHairlineBorder
                                    ),
                                    onClick = { selectedHorizon = horizon }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) PureCardWhite else CharcoalInk,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (filteredGoals.isEmpty()) {
                                item {
                                    EmptyInspectionCard(
                                        text = if (isBangla) {
                                            "এই বিভাগে কোনো বর্তমান গোল পাওয়া যায়নি।"
                                        } else {
                                            "No active goals found in this filter."
                                        }
                                    )
                                }
                            } else {
                                items(filteredGoals, key = { "insp_goal_${it.id}" }) { goal ->
                                    InspectedGoalCard(
                                        goal = goal,
                                        todayIso = todayIso,
                                        isBangla = isBangla,
                                        canDirectDelete = canDirectDelete,
                                        onDeleteClick = {
                                            pendingDelete = Triple(DeletionTargetType.GOAL, goal.id, goal.title)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        val groupedHabits = remember(snapshot.habits) {
                            HabitTier.entries.mapNotNull { tier ->
                                val items = snapshot.habits.filter { it.tier == tier }
                                if (items.isEmpty()) null else tier to items
                            }
                        }
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (groupedHabits.isEmpty()) {
                                item {
                                    EmptyInspectionCard(
                                        text = if (isBangla) {
                                            "কোনো অভ্যাস এখনো যুক্ত করা হয়নি।"
                                        } else {
                                            "No habits synced yet."
                                        }
                                    )
                                }
                            } else {
                                groupedHabits.forEach { (tier, tierHabits) ->
                                    item(key = "tier_hdr_${tier.name}") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = if (isBangla) tier.titleBn else tier.titleEn,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = ForestEmeraldDark
                                            )
                                            StatusPillBadge(
                                                text = "${tier.weightPercent}%",
                                                tone = when (tier) {
                                                    HabitTier.FIRST_MUST_DO -> PillTone.EMERALD
                                                    HabitTier.SECOND_IMPORTANT -> PillTone.GOLD
                                                    HabitTier.THIRD_GOOD_TO_DO -> PillTone.SLATE
                                                }
                                            )
                                        }
                                    }
                                    items(tierHabits, key = { "insp_habit_${it.id}" }) { habit ->
                                        InspectedHabitCard(
                                            habit = habit,
                                            todayDate = todayDate,
                                            effectiveStart = memberEffectiveStart,
                                            isBangla = isBangla,
                                            canDirectDelete = canDirectDelete,
                                            onDeleteClick = {
                                                pendingDelete = Triple(DeletionTargetType.HABIT, habit.id, habit.title)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        // Manager / Owner Goal History (Previous / Archived Goals) + Undo Request action
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (snapshot.archivedGoals.isEmpty()) {
                                item {
                                    EmptyInspectionCard(
                                        text = if (isBangla) {
                                            "কোনো পূর্বের (ডিলিট করা) গোল History-তে নেই।"
                                        } else {
                                            "No previous (archived) goals in history."
                                        }
                                    )
                                }
                            } else {
                                items(snapshot.archivedGoals, key = { "hist_goal_${it.id}" }) { goal ->
                                    val isArchivedRoot = goal.parentGoalId == null || goal.parentGoalId !in archivedIds
                                    val pendingReq = sentByGoalId[goal.id]
                                    val isPending = goal.id in snapshot.pendingRestoreGoalIds || pendingReq != null
                                    ArchivedHistoryGoalCard(
                                        goal = goal,
                                        isBangla = isBangla,
                                        canShowUndoButton = snapshot.canRequestUndo && isArchivedRoot,
                                        isUndoPending = isPending,
                                        onRequestUndoClick = {
                                            undoReasonText = ""
                                            undoTargetGoal = goal
                                        },
                                        onCancelUndoClick = pendingReq?.let { req ->
                                            { onCancelGoalRestore(req.id, req.goalId) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { (type, id, title) ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(if (isBangla) "অ্যাডমিন আর্কাইভ/ডিলিট নিশ্চিত করুন" else "Confirm Admin Archive/Delete")
            },
            text = {
                Text(
                    if (isBangla) {
                        if (type == DeletionTargetType.GOAL) {
                            "আপনি কি \"$title\" বর্তমান তালিকা থেকে History-তে পাঠাতে চান?"
                        } else {
                            "আপনি কি \"$title\" স্থায়ীভাবে ডিলিট করতে চান?"
                        }
                    } else {
                        if (type == DeletionTargetType.GOAL) {
                            "Move \"$title\" from active goals to History?"
                        } else {
                            "Permanently delete \"$title\"?"
                        }
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (type) {
                            DeletionTargetType.GOAL -> onDirectDeleteGoal(id)
                            DeletionTargetType.HABIT -> onDirectDeleteHabit(id)
                        }
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive)
                ) {
                    Text(if (isBangla) "হ্যাঁ, নিশ্চিত" else "Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(if (isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }

    undoTargetGoal?.let { targetGoal ->
        AlertDialog(
            onDismissRequest = { undoTargetGoal = null },
            containerColor = PureCardWhite,
            title = {
                Text(
                    if (isBangla) "Undo অনুরোধ পাঠান" else "Send Undo Request",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBangla) {
                            "\"${targetGoal.title}\" গোলটি পুনরায় চালু করার অনুরোধ ${member.fullName}-এর কাছে যাবে। তিনি গ্রহণ করলে এটি তার বর্তমান গোল তালিকায় যোগ হবে।"
                        } else {
                            "A request to restore \"${targetGoal.title}\" will be sent to ${member.fullName}. Once accepted, it returns to their active goal list."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = WarmSlate
                    )
                    OutlinedTextField(
                        value = undoReasonText,
                        onValueChange = { undoReasonText = it },
                        label = {
                            Text(if (isBangla) "কারণ / নোট (ঐচ্ছিক)" else "Reason / Note (Optional)")
                        },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestGoalRestore(targetGoal.id, member.userId, undoReasonText)
                        undoTargetGoal = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
                ) {
                    Text(if (isBangla) "অনুরোধ পাঠান" else "Send Request")
                }
            },
            dismissButton = {
                TextButton(onClick = { undoTargetGoal = null }) {
                    Text(if (isBangla) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun ArchivedHistoryGoalCard(
    goal: SmartGoal,
    isBangla: Boolean,
    canShowUndoButton: Boolean,
    isUndoPending: Boolean,
    onRequestUndoClick: () -> Unit,
    onCancelUndoClick: (() -> Unit)?
) {
    val pct = goal.progressPercent.coerceIn(0, 100)
    val deletedLabel = formatIsoTimestampDate(goal.deletedAtIso)
    val startLabel = formatShortDate(goal.startDateIso)

    AccountabilityCard(
        containerColor = PureCardWhite,
        borderColor = CardHairlineBorder,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPillBadge(
                        text = if (isBangla) goal.horizon.titleBn else goal.horizon.titleEn,
                        tone = PillTone.SLATE
                    )
                    StatusPillBadge(
                        text = if (isBangla) "পূর্বের / History" else "Archived",
                        tone = PillTone.GOLD
                    )
                }
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = WarmSlate
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = CharcoalInk
                )
                Text(
                    text = "${goal.lifePriority.emoji} ${if (isBangla) goal.lifePriority.titleBn else goal.lifePriority.titleEn} • ${DecimalInputHelper.formatGoalNumber(goal.currentValue)} / ${DecimalInputHelper.formatGoalNumber(goal.targetValue)} ${goal.unit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = WarmSlate
                )
            }

            if (startLabel.isNotBlank() || deletedLabel.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = AntiqueGoldDark,
                        modifier = Modifier.size(14.dp)
                    )
                    val dateText = buildList {
                        if (startLabel.isNotBlank()) add(if (isBangla) "শুরু: $startLabel" else "Start: $startLabel")
                        if (deletedLabel.isNotBlank()) add(if (isBangla) "ডিলিট: $deletedLabel" else "Archived: $deletedLabel")
                    }.joinToString(" → ")
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = AntiqueGoldDark,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (goal.deleteReason.isNotBlank()) {
                Text(
                    text = if (isBangla) "কারণ: ${goal.deleteReason}" else "Reason: ${goal.deleteReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmSlate
                )
            }

            if (canShowUndoButton) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isUndoPending) {
                        StatusPillBadge(
                            text = if (isBangla) "⏳ Undo অনুরোধ পেন্ডিং" else "⏳ Undo Pending",
                            tone = PillTone.GOLD
                        )
                        if (onCancelUndoClick != null) {
                            TextButton(onClick = onCancelUndoClick) {
                                Text(
                                    text = if (isBangla) "বাতিল" else "Cancel",
                                    color = CrimsonDestructive,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRequestUndoClick,
                            border = BorderStroke(1.dp, ForestEmerald),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Undo,
                                contentDescription = null,
                                tint = ForestEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBangla) "Undo অনুরোধ করুন" else "Request Undo",
                                color = ForestEmeraldDark,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IncomingGoalRestoreCard(
    request: GoalRestoreRequest,
    isBusy: Boolean = false,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val isBangla = LocalAppStrings.current.isBangla
    AccountabilityCard(
        containerColor = ForestEmeraldSoft,
        borderColor = ForestEmerald,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Undo,
                    contentDescription = null,
                    tint = ForestEmeraldDark,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBangla) "গোল Undo / রিস্টোর অনুরোধ" else "Goal Restore Request",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ForestEmeraldDark
                    )
                    Text(
                        text = if (isBangla) {
                            "${request.requestedByName.ifBlank { "ম্যানেজার" }} আপনার \"${request.goalTitle}\" (${request.goalHorizon.titleBn}) গোলটি পুনরায় চালু করতে বলেছেন।"
                        } else {
                            "${request.requestedByName.ifBlank { "Manager" }} requested restoring \"${request.goalTitle}\" (${request.goalHorizon.titleEn})."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CharcoalInk
                    )
                }
            }
            if (request.reason.isNotBlank()) {
                Text(
                    text = if (isBangla) "ম্যানেজারের নোট: ${request.reason}" else "Note: ${request.reason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmSlate
                )
            }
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
                        text = if (isBangla) "প্রত্যাখ্যান" else "Decline",
                        color = CrimsonDestructive
                    )
                }
                Button(
                    modifier = Modifier.weight(1f),
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                    onClick = onAccept
                ) {
                    Text(if (isBangla) "গ্রহণ ও যোগ করুন" else "Accept & Restore")
                }
            }
        }
    }
}

@Composable
private fun HeroMetricTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    subLabel: String,
    accentColor: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = HeroTileGlass
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = PureCardWhite.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall,
                color = PureCardWhite.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InspectedGoalCard(
    goal: SmartGoal,
    todayIso: String,
    isBangla: Boolean,
    canDirectDelete: Boolean,
    onDeleteClick: () -> Unit
) {
    val pct = goal.progressPercent.coerceIn(0, 100)
    val isUpcoming = goal.startDateIso.isNotBlank() && goal.startDateIso > todayIso
    val barColor = when {
        pct >= 80 -> ForestEmerald
        pct >= 50 -> AntiqueGold
        else -> TerracottaAlert
    }

    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPillBadge(
                        text = if (isBangla) goal.horizon.titleBn else goal.horizon.titleEn,
                        tone = PillTone.EMERALD
                    )
                    StatusPillBadge(
                        text = if (goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO) {
                            if (isBangla) "১ম প্রাধান্য" else "1st Priority"
                        } else {
                            if (isBangla) "২য় প্রাধান্য" else "2nd Priority"
                        },
                        tone = if (goal.priorityRank == GoalPriorityRank.PRIMARY_MUST_DO) PillTone.GOLD else PillTone.SLATE
                    )
                    if (isUpcoming) {
                        StatusPillBadge(
                            text = if (isBangla) "আসন্ন" else "Upcoming",
                            tone = PillTone.SLATE
                        )
                    }
                }
                if (canDirectDelete) {
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete goal",
                            tint = CrimsonDestructive,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = CharcoalInk
                )
                Text(
                    text = if (isBangla) "${goal.lifePriority.emoji} ${goal.lifePriority.titleBn}" else "${goal.lifePriority.emoji} ${goal.lifePriority.titleEn}",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmSlate
                )
            }

            if (goal.startDateIso.isNotBlank() || goal.dueDateIso.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Event,
                        contentDescription = null,
                        tint = ForestEmeraldDark,
                        modifier = Modifier.size(14.dp)
                    )
                    val startLabel = formatShortDate(goal.startDateIso)
                    val endLabel = formatShortDate(goal.dueDateIso)
                    val dateRange = when {
                        startLabel.isNotBlank() && endLabel.isNotBlank() ->
                            if (isBangla) "শুরু: $startLabel → শেষ: $endLabel" else "Start: $startLabel → Due: $endLabel"
                        startLabel.isNotBlank() ->
                            if (isBangla) "শুরু: $startLabel" else "Start: $startLabel"
                        else ->
                            if (isBangla) "শেষ: $endLabel" else "Due: $endLabel"
                    }
                    Text(
                        text = dateRange,
                        style = MaterialTheme.typography.labelSmall,
                        color = ForestEmeraldDark,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${DecimalInputHelper.formatGoalNumber(goal.currentValue)} / ${DecimalInputHelper.formatGoalNumber(goal.targetValue)} ${goal.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmSlate,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelMedium,
                        color = barColor,
                        fontWeight = FontWeight.Bold
                    )
                }
                LinearProgressIndicator(
                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(CircleShape),
                    color = barColor,
                    trackColor = WarmSurfaceContainer
                )
            }
        }
    }
}

@Composable
private fun InspectedHabitCard(
    habit: Habit,
    todayDate: LocalDate,
    effectiveStart: LocalDate?,
    isBangla: Boolean,
    canDirectDelete: Boolean,
    onDeleteClick: () -> Unit
) {
    val pacePct = habit.paceConsistencyPercent(todayDate, effectiveStart)
    val daysSinceSat = (todayDate.dayOfWeek.value + 1) % 7
    val weekSat = todayDate.minusDays(daysSinceSat.toLong())
    val weekSatIso = weekSat.toString()

    AccountabilityCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = habit.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = CharcoalInk
                    )
                    val targetSuffix = habit.formattedTargetLabel(isBangla).takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                    Text(
                        text = "${habit.lifePriority.emoji} ${habit.formattedScheduledDays(isBangla)}$targetSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmSlate
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusPillBadge(
                        text = "$pacePct%",
                        tone = if (pacePct >= 80) PillTone.EMERALD else if (pacePct >= 50) PillTone.GOLD else PillTone.TERRACOTTA
                    )
                    if (habit.currentStreakDays > 0) {
                        StatusPillBadge(
                            text = "🔥 ${habit.currentStreakDays}d",
                            tone = PillTone.GOLD
                        )
                    }
                    if (canDirectDelete) {
                        IconButton(
                            onClick = onDeleteClick,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete habit",
                                tint = CrimsonDestructive,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                RoutineDay.entries.forEachIndexed { offset, day ->
                    val date = weekSat.plusDays(offset.toLong())
                    val dateIso = date.toString()
                    val isScheduled = habit.scheduledDays.isEmpty() || day in habit.scheduledDays
                    val isDone = habit.isCompletedOnDate(dateIso, weekSatIso)
                    val dailyPct = habit.dailyPercent(dateIso, weekSatIso)
                    val isFuture = date.isAfter(todayDate)

                    val bgColor = when {
                        isDone -> ForestEmerald
                        habit.isMeasurable && dailyPct > 0 -> AntiqueGoldSoft
                        !isScheduled -> WarmSurfaceContainer.copy(alpha = 0.5f)
                        isFuture -> WarmSurfaceContainer
                        else -> MutedSlateSoft
                    }
                    val fgColor = when {
                        isDone -> PureCardWhite
                        habit.isMeasurable && dailyPct > 0 -> AntiqueGoldDark
                        else -> WarmSlate
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(bgColor),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                isDone -> Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = PureCardWhite,
                                    modifier = Modifier.size(15.dp)
                                )
                                habit.isMeasurable && dailyPct > 0 -> Text(
                                    text = "$dailyPct",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = fgColor
                                )
                                else -> Text(
                                    text = if (isScheduled) "·" else "-",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = fgColor
                                )
                            }
                        }
                        Text(
                            text = if (isBangla) day.shortBn else day.shortEn.take(2),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (date == todayDate) ForestEmeraldDark else WarmSlate,
                            fontWeight = if (date == todayDate) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyInspectionCard(text: String) {
    AccountabilityCard(contentPadding = PaddingValues(20.dp)) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = WarmSlate
            )
        }
    }
}

private fun roleLabel(role: MemberRole, isBangla: Boolean): String = when (role) {
    MemberRole.MANAGER -> if (isBangla) "ম্যানেজার" else "Manager"
    MemberRole.CAPTAIN -> if (isBangla) "ক্যাপ্টেন" else "Captain"
    MemberRole.MEMBER -> if (isBangla) "সদস্য" else "Member"
}

private fun parseIsoDate(raw: String?): LocalDate? =
    raw?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }

private fun formatShortDate(raw: String?): String {
    val date = parseIsoDate(raw) ?: return ""
    return date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
}

private fun formatIsoTimestampDate(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val instantDate = runCatching {
        Instant.parse(raw.trim()).atZone(ZoneId.systemDefault()).toLocalDate()
    }.getOrNull()
    val date = instantDate ?: parseIsoDate(raw.take(10)) ?: return ""
    return date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
}

internal fun formatBdt(amount: Long): String =
    runCatching { NumberFormat.getNumberInstance(Locale.US).format(amount) }.getOrDefault(amount.toString())

private fun buildScheduleSummary(
    member: GroupMember,
    earliestGoalStart: LocalDate?,
    isBangla: Boolean
): String {
    val ps = parseIsoDate(member.programStartDateIso)
    val ts = parseIsoDate(member.trialStartDateIso)
    val te = parseIsoDate(member.trialEndDateIso)
    val parts = mutableListOf<String>()
    if (ts != null && te != null) {
        val tStr = "${ts.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}–${te.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}"
        parts.add(if (isBangla) "ট্রায়াল: $tStr" else "Trial: $tStr")
    }
    if (ps != null) {
        val pStr = ps.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
        parts.add(if (isBangla) "৬ মাস শুরু: $pStr" else "6M Start: $pStr")
    } else if (earliestGoalStart != null) {
        val eStr = earliestGoalStart.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
        parts.add(if (isBangla) "প্রথম গোল শুরু: $eStr" else "First Goal: $eStr")
    }
    return if (parts.isEmpty()) {
        if (isBangla) "শুরুর তারিখ এখনো সেট করা হয়নি" else "Start date not set yet"
    } else {
        parts.joinToString(" • ")
    }
}
