package com.accountabilityos.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.accountabilityos.app.BuildConfig
import com.accountabilityos.domain.model.AppReleaseInfo
import com.accountabilityos.domain.usecase.AppUpdateUrlHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

@Immutable
sealed interface ApkDownloadProgress {
    data object Idle : ApkDownloadProgress
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val percent: Int
    ) : ApkDownloadProgress

    data object Verifying : ApkDownloadProgress
    data class NeedsInstallPermission(
        val apkFilePath: String,
        val versionCode: Int
    ) : ApkDownloadProgress

    data class ReadyToInstall(
        val apkFilePath: String,
        val versionCode: Int
    ) : ApkDownloadProgress

    data class Error(
        val messageBn: String,
        val messageEn: String,
        val fallbackUrl: String
    ) : ApkDownloadProgress
}

class AppUpdateManager(
    private val appContext: Context
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val updatesDir: File
        get() = File(appContext.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    private fun finalApkFile(versionCode: Int): File =
        File(updatesDir, "goalflow-v$versionCode.apk")

    private fun tempPartFile(versionCode: Int): File =
        File(updatesDir, "goalflow-v$versionCode.apk.part")

    fun cleanupObsoleteCachedApks(installedVersionCode: Int) {
        runCatching {
            updatesDir.listFiles()?.forEach { file ->
                val name = file.name
                if (name.endsWith(".part")) {
                    file.delete()
                } else {
                    val match = apkVersionRegex.matchEntire(name)
                    val version = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (version != null && version <= installedVersionCode) {
                        file.delete()
                    }
                }
            }
        }
    }

    fun getVerifiedCachedApk(release: AppReleaseInfo): File? {
        val file = finalApkFile(release.versionCode)
        if (!file.exists() || file.length() < MIN_VALID_APK_BYTES) return null
        val header = ByteArray(4)
        val read = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        if (read < 4 || !AppUpdateUrlHelper.isValidApkZipHeader(header)) {
            file.delete()
            return null
        }
        val expectedSha = AppUpdateUrlHelper.normalizeSha256(release.sha256Checksum)
        if (expectedSha != null) {
            val actualSha = computeFileSha256(file)
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                file.delete()
                return null
            }
        }
        return file
    }

    suspend fun downloadAndVerifyApk(
        release: AppReleaseInfo,
        onProgress: (ApkDownloadProgress) -> Unit
    ): ApkDownloadProgress = withContext(Dispatchers.IO) {
        val fallbackUrl = release.downloadUrl.trim()
        val cached = getVerifiedCachedApk(release)
        if (cached != null) {
            val next = if (canInstallPackages()) {
                ApkDownloadProgress.ReadyToInstall(cached.absolutePath, release.versionCode)
            } else {
                ApkDownloadProgress.NeedsInstallPermission(cached.absolutePath, release.versionCode)
            }
            onProgress(next)
            return@withContext next
        }

        val normalizedUrl = AppUpdateUrlHelper.normalizeDownloadUrl(release.downloadUrl)
        if (!AppUpdateUrlHelper.isSafeHttpsDownloadUrl(normalizedUrl)) {
            val err = ApkDownloadProgress.Error(
                messageBn = "ডাউনলোড লিঙ্কটি নিরাপদ HTTPS নয়। অ্যাডমিনের সাথে যোগাযোগ করুন।",
                messageEn = "Download URL is not a valid HTTPS link. Please contact the admin.",
                fallbackUrl = fallbackUrl
            )
            onProgress(err)
            return@withContext err
        }

        val partFile = tempPartFile(release.versionCode)
        val targetFile = finalApkFile(release.versionCode)
        if (partFile.exists()) partFile.delete()

        val estimatedTotalBytes = ((release.fileSizeMb ?: 0.0) * 1024.0 * 1024.0).toLong()
            .coerceAtLeast(0L)

        val request = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", "GoalFlow-Android/${BuildConfig.VERSION_NAME}")
            .build()

        val call = httpClient.newCall(request)
        val cancelHandle = coroutineContext.job.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }

        try {
            onProgress(ApkDownloadProgress.Downloading(0L, estimatedTotalBytes, 0))
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val err = ApkDownloadProgress.Error(
                        messageBn = "ডাউনলোড শুরু করা যায়নি (HTTP ${response.code})। নিচ থেকে ব্রাউজারে ডাউনলোড করে ইনস্টল করতে পারবেন।",
                        messageEn = "Download failed (HTTP ${response.code}). You can download directly in your browser below.",
                        fallbackUrl = fallbackUrl
                    )
                    onProgress(err)
                    return@withContext err
                }

                val body = response.body
                if (body == null) {
                    val err = ApkDownloadProgress.Error(
                        messageBn = "সার্ভার থেকে খালি রেসপন্স এসেছে। নিচের বাটন থেকে ব্রাউজারে ডাউনলোড করুন।",
                        messageEn = "Server returned an empty response. Please download in your browser below.",
                        fallbackUrl = fallbackUrl
                    )
                    onProgress(err)
                    return@withContext err
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.startsWith("text/html")) {
                    val err = ApkDownloadProgress.Error(
                        messageBn = "Google Drive এখন সরাসরি APK ফাইল দেয়নি (ওয়ার্নিং বা কোটা লিমিট হতে পারে)। নিচের বাটনে চাপ দিয়ে ব্রাউজারে ডাউনলোড করুন।",
                        messageEn = "Google Drive returned a warning/quota page instead of the APK. Tap below to download in your browser.",
                        fallbackUrl = fallbackUrl
                    )
                    onProgress(err)
                    return@withContext err
                }

                val contentLength = body.contentLength().takeIf { it > 0L } ?: estimatedTotalBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var bytesCopied = 0L
                var checkedHeader = false
                var lastEmitMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            if (!checkedHeader && count >= 4) {
                                checkedHeader = true
                                if (!AppUpdateUrlHelper.isValidApkZipHeader(buffer)) {
                                    partFile.delete()
                                    val err = ApkDownloadProgress.Error(
                                        messageBn = "ডাউনলোড হওয়া ফাইলটি সঠিক APK নয় (Google Drive ওয়ার্নিং পেজ হতে পারে)। ব্রাউজারে ডাউনলোড করে ইনস্টল করুন।",
                                        messageEn = "Downloaded file is not a valid APK (possibly a Google Drive warning page). Please download via browser.",
                                        fallbackUrl = fallbackUrl
                                    )
                                    onProgress(err)
                                    return@withContext err
                                }
                            }
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            bytesCopied += count

                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastEmitMs >= 120L) {
                                lastEmitMs = nowMs
                                val pct = if (contentLength > 0L) {
                                    ((bytesCopied * 100L) / contentLength).toInt().coerceIn(0, 99)
                                } else {
                                    0
                                }
                                onProgress(ApkDownloadProgress.Downloading(bytesCopied, contentLength, pct))
                            }
                        }
                    }
                }

                if (!checkedHeader || bytesCopied < MIN_VALID_APK_BYTES) {
                    partFile.delete()
                    val err = ApkDownloadProgress.Error(
                        messageBn = "APK ফাইলটি অসম্পূর্ণভাবে ডাউনলোড হয়েছে। আবার চেষ্টা করুন অথবা ব্রাউজারে ডাউনলোড করুন।",
                        messageEn = "Downloaded APK looks incomplete. Please retry or download via browser.",
                        fallbackUrl = fallbackUrl
                    )
                    onProgress(err)
                    return@withContext err
                }

                onProgress(ApkDownloadProgress.Verifying)
                val expectedSha = AppUpdateUrlHelper.normalizeSha256(release.sha256Checksum)
                if (expectedSha != null) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                        partFile.delete()
                        val err = ApkDownloadProgress.Error(
                            messageBn = "নিরাপত্তা যাচাই (SHA-256) মেলেনি। ফাইলটি বাতিল করা হয়েছে — আবার চেষ্টা করুন।",
                            messageEn = "Security checksum (SHA-256) mismatch. File discarded — please retry.",
                            fallbackUrl = fallbackUrl
                        )
                        onProgress(err)
                        return@withContext err
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                val readyState = if (canInstallPackages()) {
                    ApkDownloadProgress.ReadyToInstall(targetFile.absolutePath, release.versionCode)
                } else {
                    ApkDownloadProgress.NeedsInstallPermission(targetFile.absolutePath, release.versionCode)
                }
                onProgress(readyState)
                return@withContext readyState
            }
        } catch (ce: CancellationException) {
            partFile.delete()
            throw ce
        } catch (t: Throwable) {
            partFile.delete()
            val err = ApkDownloadProgress.Error(
                messageBn = "ডাউনলোডে সমস্যা হয়েছে (নেটওয়ার্ক চেক করুন)। চাইলে ব্রাউজার থেকেও নামাতে পারেন।",
                messageEn = "Download interrupted (check your connection). You can also download in your browser.",
                fallbackUrl = fallbackUrl
            )
            onProgress(err)
            return@withContext err
        } finally {
            cancelHandle.dispose()
        }
    }

    fun canInstallPackages(): Boolean =
        appContext.packageManager.canRequestPackageInstalls()

    fun launchUnknownSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun launchApkInstaller(context: Context, apkFilePath: String): Boolean {
        val file = File(apkFilePath)
        if (!file.exists()) return false
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openFallbackInBrowser(context: Context, url: String) {
        if (!AppUpdateUrlHelper.isSafeHttpsDownloadUrl(url)) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MIN_VALID_APK_BYTES = 100L * 1024L
        private val apkVersionRegex = Regex("""goalflow-v(\d+)\.apk""")
    }
}
