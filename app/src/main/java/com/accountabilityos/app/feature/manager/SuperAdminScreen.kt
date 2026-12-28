package com.accountabilityos.app.feature.manager

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.BuildConfig
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.presentation.AccountabilityUiState
import com.accountabilityos.domain.model.DeletionTargetType
import com.accountabilityos.domain.model.MemberRole
import com.accountabilityos.domain.model.MemberStatus
import com.accountabilityos.domain.usecase.AppUpdateUrlHelper

@Composable
fun SuperAdminScreen(
    state: AccountabilityUiState,
    onBack: () -> Unit,
    onRefreshGroups: () -> Unit,
    onApproveDeletionRequest: (String) -> Unit,
    onRejectDeletionRequest: (String) -> Unit,
    onResolveJoinRequest: (memberId: String, approve: Boolean) -> Unit,
    onPublishAppRelease: (
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        changelogBn: String,
        changelogEn: String,
        fileSizeMb: Double?,
        sha256Checksum: String?,
        isMandatory: Boolean,
        minSupportedVersionCode: Int
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> }
) {
    val strings = LocalAppStrings.current
    var showPublishReleaseDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshGroups()
    }

    val groupsToShow = state.superAdminAllGroups.ifEmpty {
        if (state.group.isSoloMode) emptyList() else listOf(state.group)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = ForestEmerald
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (strings.isBangla) "সুপার অ্যাডমিন ড্যাশবোর্ড" else "Super Admin Console",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                IconButton(
                    onClick = onRefreshGroups,
                    enabled = !state.isGroupActionInProgress
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                }
            }
            if (state.isGroupActionInProgress) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    color = ForestEmerald
                )
            }
        }

        // App Update Publish Control Card (Google Drive / HTTPS APK)
        item {
            AccountabilityCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularIconBadge(
                        icon = Icons.Outlined.SystemUpdate,
                        size = 44.dp,
                        iconSize = 22.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (strings.isBangla) "অ্যাপ আপডেট পাবলিশ করুন" else "Publish App Update",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (strings.isBangla) {
                                "বর্তমান ভার্সন: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})"
                            } else {
                                "Current: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                    Button(
                        onClick = { showPublishReleaseDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(if (strings.isBangla) "নতুন রিলিজ" else "New Release")
                    }
                }
            }
        }

        // Global Pending Deletion Overrides (including Manager self-delete requests!)
        if (state.pendingDeletionRequests.isNotEmpty()) {
            item {
                AccountabilityCard(topAccentColor = AntiqueGold) {
                    Text(
                        text = if (strings.isBangla) {
                            "সব পেন্ডিং ডিলিট রিকোয়েস্ট (${state.pendingDeletionRequests.size})"
                        } else {
                            "Pending Deletion Overrides (${state.pendingDeletionRequests.size})"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    state.pendingDeletionRequests.forEachIndexed { idx, req ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = CardHairlineBorder
                            )
                        }
                        Text(
                            text = "${if (req.targetType == DeletionTargetType.GOAL) "🎯" else "🔁"} ${req.targetTitle}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${req.requesterName} • ${req.targetMeta}",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onRejectDeletionRequest(req.id) },
                                enabled = !state.isGroupActionInProgress,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (strings.isBangla) "বাতিল" else "Reject")
                            }
                            Button(
                                onClick = { onApproveDeletionRequest(req.id) },
                                enabled = !state.isGroupActionInProgress,
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonDestructive),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (strings.isBangla) "অনুমোদন ও ডিলিট" else "Approve")
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = if (strings.isBangla) {
                    "সকল গ্রুপ ও মেম্বার ওভারভিউ (${groupsToShow.size})"
                } else {
                    "All Platform Groups (${groupsToShow.size})"
                },
                style = MaterialTheme.typography.titleLarge
            )
        }

        items(groupsToShow, key = { it.id }) { grp ->
            val activeCount = grp.members.count { it.status == MemberStatus.ACTIVE }
            val managerCount = grp.members.count { it.role == MemberRole.MANAGER && it.status == MemberStatus.ACTIVE }
            val pendingJoins = grp.members.filter { it.status == MemberStatus.PENDING_APPROVAL }

            AccountabilityCard(topAccentColor = ForestEmerald) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(grp.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (strings.isBangla) {
                                "সক্রিয় সদস্য: $activeCount • ম্যানেজার: $managerCount"
                            } else {
                                "Active: $activeCount • Managers: $managerCount"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                    StatusPillBadge(text = "Code: ${grp.inviteCode}", tone = PillTone.EMERALD)
                }

                if (pendingJoins.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = CardHairlineBorder)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (strings.isBangla) "পেন্ডিং জয়েন রিকোয়েস্ট:" else "Pending Join Requests:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AntiqueGoldDark
                    )
                    pendingJoins.forEach { pm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(pm.fullName, style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    onClick = { onResolveJoinRequest(pm.id, false) },
                                    enabled = !state.isGroupActionInProgress
                                ) {
                                    Text(if (strings.isBangla) "বাতিল" else "Reject", color = CrimsonDestructive)
                                }
                                Button(
                                    onClick = { onResolveJoinRequest(pm.id, true) },
                                    enabled = !state.isGroupActionInProgress,
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(if (strings.isBangla) "অনুমোদন" else "Approve")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPublishReleaseDialog) {
        PublishAppReleaseDialog(
            onDismiss = { showPublishReleaseDialog = false },
            onPublish = { code, name, url, bn, en, sizeMb, sha, mandatory ->
                onPublishAppRelease(code, name, url, bn, en, sizeMb, sha, mandatory, if (mandatory) code else 1)
                showPublishReleaseDialog = false
            }
        )
    }
}

@Composable
private fun PublishAppReleaseDialog(
    onDismiss: () -> Unit,
    onPublish: (
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        changelogBn: String,
        changelogEn: String,
        fileSizeMb: Double?,
        sha256Checksum: String?,
        isMandatory: Boolean
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var versionCodeText by remember { mutableStateOf((BuildConfig.VERSION_CODE + 1).toString()) }
    var versionNameText by remember { mutableStateOf("") }
    var downloadUrlText by remember { mutableStateOf("") }
    var fileSizeText by remember { mutableStateOf("") }
    var changelogBnText by remember { mutableStateOf("") }
    var changelogEnText by remember { mutableStateOf("") }
    var sha256Text by remember { mutableStateOf("") }
    var isMandatory by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureCardWhite,
        title = {
            Text(if (strings.isBangla) "নতুন ভার্সন পাবলিশ করুন" else "Publish New App Release")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = versionCodeText,
                        onValueChange = { versionCodeText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Version Code *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = versionNameText,
                        onValueChange = { versionNameText = it },
                        label = { Text("Version Name *") },
                        placeholder = { Text("1.1.0") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = downloadUrlText,
                    onValueChange = { downloadUrlText = it },
                    label = { Text(if (strings.isBangla) "Google Drive / HTTPS APK লিঙ্ক *" else "Google Drive / HTTPS APK URL *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fileSizeText,
                    onValueChange = { fileSizeText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(if (strings.isBangla) "ফাইল সাইজ (MB, ঐচ্ছিক)" else "File Size (MB, optional)") },
                    placeholder = { Text("3.1") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = changelogBnText,
                    onValueChange = { changelogBnText = it },
                    label = { Text("কী কী পরিবর্তন হয়েছে (বাংলা)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = changelogEnText,
                    onValueChange = { changelogEnText = it },
                    label = { Text("What's New (English)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sha256Text,
                    onValueChange = { sha256Text = it },
                    label = { Text("SHA-256 (ঐচ্ছিক / Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBangla) "বাধ্যতামূলক আপডেট (Force Update)" else "Force Update",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (strings.isBangla) "চালু করলে 'পরে করব' বাটন দেখাবে না" else "Hides 'Later' button",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmSlate
                        )
                    }
                    Switch(
                        checked = isMandatory,
                        onCheckedChange = { isMandatory = it },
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
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald),
                onClick = {
                    val code = versionCodeText.toIntOrNull()
                    val cleanName = versionNameText.trim()
                    val cleanUrl = downloadUrlText.trim()
                    val err = when {
                        code == null || code < 1 -> if (strings.isBangla) "সঠিক Version Code দিন" else "Enter valid Version Code"
                        cleanName.isBlank() -> if (strings.isBangla) "Version Name লিখুন (যেমন 1.1.0)" else "Enter Version Name"
                        !AppUpdateUrlHelper.isSafeHttpsDownloadUrl(cleanUrl) -> if (strings.isBangla) "বৈধ HTTPS লিঙ্ক দিন" else "Enter a valid HTTPS URL"
                        !AppUpdateUrlHelper.isValidSha256Hex(sha256Text) -> if (strings.isBangla) "SHA-256 অবশ্যই ৬৪ হেক্স অক্ষরের হতে হবে" else "SHA-256 must be 64 hex chars"
                        else -> null
                    }
                    if (err != null) {
                        validationError = err
                    } else {
                        onPublish(
                            code!!,
                            cleanName,
                            cleanUrl,
                            changelogBnText,
                            changelogEnText,
                            fileSizeText.toDoubleOrNull(),
                            sha256Text.trim().ifBlank { null },
                            isMandatory
                        )
                    }
                }
            ) {
                Text(if (strings.isBangla) "পাবলিশ করুন" else "Publish")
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
