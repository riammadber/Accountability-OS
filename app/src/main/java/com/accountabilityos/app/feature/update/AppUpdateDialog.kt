package com.accountabilityos.app.feature.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.accountabilityos.app.BuildConfig
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.data.update.ApkDownloadProgress
import com.accountabilityos.domain.usecase.AppUpdateEvaluation
import java.util.Locale

@Composable
fun AppUpdateDialog(
    evaluation: AppUpdateEvaluation,
    downloadState: ApkDownloadProgress,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismissForSession: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onLaunchInstaller: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val release = evaluation.release
    val changelog = release.localizedChangelog(strings.isBangla)
    val canDismiss = !evaluation.isMandatory &&
        downloadState !is ApkDownloadProgress.Downloading &&
        downloadState !is ApkDownloadProgress.Verifying

    if (downloadState is ApkDownloadProgress.ReadyToInstall) {
        LaunchedEffect(downloadState.apkFilePath) {
            onLaunchInstaller(downloadState.apkFilePath)
        }
    }

    Dialog(
        onDismissRequest = { if (canDismiss) onDismissForSession() },
        properties = DialogProperties(
            dismissOnBackPress = canDismiss,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            color = PureCardWhite,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, CardHairlineBorder),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularIconBadge(
                        icon = Icons.Outlined.SystemUpdate,
                        containerColor = if (evaluation.isMandatory) AntiqueGoldSoft else ForestEmeraldSoft,
                        iconTint = if (evaluation.isMandatory) AntiqueGoldDark else ForestEmerald,
                        size = 48.dp,
                        iconSize = 24.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (strings.isBangla) "নতুন আপডেট পাওয়া গেছে" else "New Update Available",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalInk
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPillBadge(
                                text = "v${BuildConfig.VERSION_NAME} → v${release.versionName}",
                                tone = PillTone.EMERALD
                            )
                            val sizeMb = release.fileSizeMb
                            if (sizeMb != null && sizeMb > 0.0) {
                                StatusPillBadge(
                                    text = "~${String.format(Locale.US, "%.1f", sizeMb)} MB",
                                    tone = PillTone.SLATE
                                )
                            }
                        }
                    }
                }

                if (evaluation.isMandatory) {
                    Surface(
                        color = AntiqueGoldSoft,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AntiqueGold.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (strings.isBangla) {
                                "গুরুত্বপূর্ণ নিরাপত্তা ও সামঞ্জস্যতার জন্য এই আপডেটটি ইনস্টল করা প্রয়োজন।"
                            } else {
                                "This update is required to continue using GoalFlow smoothly."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AntiqueGoldDark,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                if (changelog.isNotBlank()) {
                    Text(
                        text = if (strings.isBangla) "এই ভার্সনে কী কী পরিবর্তন হয়েছে:" else "What's new in this update:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = CharcoalInk
                    )
                    Surface(
                        color = MintSurfaceTonal,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CardHairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                    ) {
                        Text(
                            text = changelog,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CharcoalInk,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                }

                when (downloadState) {
                    is ApkDownloadProgress.Idle -> {
                        EmeraldPrimaryButton(
                            text = if (strings.isBangla) "ডাউনলোড ও ইনস্টল করুন" else "Download & Install",
                            leadingIcon = Icons.Outlined.Download,
                            onClick = onStartDownload
                        )
                        if (!evaluation.isMandatory) {
                            TextButton(
                                onClick = onDismissForSession,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (strings.isBangla) "পরে করব (পরের বার মনে করিয়ে দেবে)" else "Later (Remind me next time)",
                                    color = WarmSlate
                                )
                            }
                        }
                    }

                    is ApkDownloadProgress.Downloading -> {
                        val downloadedMb = downloadState.bytesDownloaded / (1024.0 * 1024.0)
                        val totalMb = downloadState.totalBytes / (1024.0 * 1024.0)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (strings.isBangla) "ডাউনলোড হচ্ছে..." else "Downloading...",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ForestEmeraldDark
                                )
                                Text(
                                    text = if (downloadState.totalBytes > 0L) {
                                        "${downloadState.percent}% (${String.format(Locale.US, "%.1f", downloadedMb)} / ${String.format(Locale.US, "%.1f", totalMb)} MB)"
                                    } else {
                                        "${String.format(Locale.US, "%.1f", downloadedMb)} MB"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = WarmSlate
                                )
                            }
                            if (downloadState.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { (downloadState.percent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape),
                                    color = ForestEmerald,
                                    trackColor = MintSurfaceTonal
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape),
                                    color = ForestEmerald,
                                    trackColor = MintSurfaceTonal
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = onCancelDownload,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, CardHairlineBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (strings.isBangla) "বাতিল করুন" else "Cancel", color = WarmSlate)
                            }
                        }
                    }

                    is ApkDownloadProgress.Verifying -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (strings.isBangla) "ফাইল যাচাই করা হচ্ছে..." else "Verifying update file...",
                                style = MaterialTheme.typography.labelLarge,
                                color = ForestEmeraldDark
                            )
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                                color = ForestEmerald,
                                trackColor = MintSurfaceTonal
                            )
                        }
                    }

                    is ApkDownloadProgress.NeedsInstallPermission -> {
                        Surface(
                            color = MintSurfaceTonal,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CardHairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = null,
                                    tint = ForestEmerald,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (strings.isBangla) {
                                        "আপডেটটি ডাউনলোড হয়েছে! প্রথমবার ইনস্টলের জন্য নিচের বাটন থেকে 'Allow from this source' চালু করে ব্যাক করুন।"
                                    } else {
                                        "Update downloaded! Enable 'Allow from this source' in Settings and return to install."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CharcoalInk
                                )
                            }
                        }
                        EmeraldPrimaryButton(
                            text = if (strings.isBangla) "সেটিংস থেকে অনুমতি দিন" else "Allow in Settings",
                            onClick = onOpenInstallPermissionSettings
                        )
                    }

                    is ApkDownloadProgress.ReadyToInstall -> {
                        Text(
                            text = if (strings.isBangla) {
                                "আপডেট ইনস্টলের জন্য প্রস্তুত। আপনার সব ডেটা নিরাপদ থাকবে।"
                            } else {
                                "Update is ready to install. All your data will stay safe."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = ForestEmeraldDark
                        )
                        EmeraldPrimaryButton(
                            text = if (strings.isBangla) "ইনস্টল শুরু করুন" else "Install Update",
                            leadingIcon = Icons.Outlined.SystemUpdate,
                            onClick = { onLaunchInstaller(downloadState.apkFilePath) }
                        )
                        if (!evaluation.isMandatory) {
                            TextButton(
                                onClick = onDismissForSession,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (strings.isBangla) "পরে করব" else "Later", color = WarmSlate)
                            }
                        }
                    }

                    is ApkDownloadProgress.Error -> {
                        Surface(
                            color = CrimsonSoft,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (strings.isBangla) downloadState.messageBn else downloadState.messageEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = CrimsonDestructive,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        EmeraldPrimaryButton(
                            text = if (strings.isBangla) "আবার চেষ্টা করুন" else "Retry Download",
                            leadingIcon = Icons.Outlined.Download,
                            onClick = onStartDownload
                        )
                        OutlinedButton(
                            onClick = { onOpenInBrowser(downloadState.fallbackUrl) },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, CardHairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInBrowser,
                                contentDescription = null,
                                tint = ForestEmeraldDark,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (strings.isBangla) "ব্রাউজারে ডাউনলোড করুন" else "Download in Browser",
                                color = ForestEmeraldDark,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (!evaluation.isMandatory) {
                            TextButton(
                                onClick = onDismissForSession,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (strings.isBangla) "পরে করব" else "Later", color = WarmSlate)
                            }
                        }
                    }
                }
            }
        }
    }
}
