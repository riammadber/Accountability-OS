package com.accountabilityos.domain.usecase

import com.accountabilityos.domain.model.AppReleaseInfo

data class AppUpdateEvaluation(
    val release: AppReleaseInfo,
    val isMandatory: Boolean,
    val normalizedDownloadUrl: String
)

object AppUpdateUrlHelper {
    private val driveFilePathRegex = Regex("""/file/d/([A-Za-z0-9_-]{10,})""")
    private val driveQueryIdRegex = Regex("""[?&]id=([A-Za-z0-9_-]{10,})""")
    private val sha256HexRegex = Regex("""^[0-9a-fA-F]{64}$""")

    fun extractGoogleDriveFileId(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        val isDriveHost = lower.contains("drive.google.com") || lower.contains("drive.usercontent.google.com")
        if (!isDriveHost) return null

        driveFilePathRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        driveQueryIdRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    fun normalizeDownloadUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val driveId = extractGoogleDriveFileId(trimmed)
        return if (driveId != null) {
            "https://drive.usercontent.google.com/download?id=$driveId&export=download&confirm=t"
        } else {
            trimmed
        }
    }

    fun isSafeHttpsDownloadUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        if (trimmed.any { it.isWhitespace() }) return false
        val afterScheme = trimmed.substring(8)
        val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        return host.isNotBlank() && host.contains('.')
    }

    fun isValidApkZipHeader(firstBytes: ByteArray): Boolean =
        firstBytes.size >= 4 &&
            firstBytes[0] == 0x50.toByte() &&
            firstBytes[1] == 0x4B.toByte() &&
            firstBytes[2] == 0x03.toByte() &&
            firstBytes[3] == 0x04.toByte()

    fun normalizeSha256(raw: String?): String? =
        raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    fun isValidSha256Hex(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        return trimmed.isEmpty() || sha256HexRegex.matches(trimmed)
    }
}

class EvaluateAppUpdateUseCase {
    fun evaluate(
        installedVersionCode: Int,
        latestRelease: AppReleaseInfo?
    ): AppUpdateEvaluation? {
        if (latestRelease == null) return null
        if (latestRelease.versionCode <= installedVersionCode) return null
        if (!AppUpdateUrlHelper.isSafeHttpsDownloadUrl(latestRelease.downloadUrl)) return null
        return AppUpdateEvaluation(
            release = latestRelease,
            isMandatory = latestRelease.isUpdateRequiredFor(installedVersionCode),
            normalizedDownloadUrl = AppUpdateUrlHelper.normalizeDownloadUrl(latestRelease.downloadUrl)
        )
    }
}
