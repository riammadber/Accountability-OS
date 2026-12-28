package com.accountabilityos.app.data.remote

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class AuthDeepLinkError(
    val errorCode: String,
    val description: String,
    val isExpiredOrInvalid: Boolean,
    val isRecovery: Boolean
)

/**
 * Parses Supabase Auth callback URIs (`accountabilityos://auth-callback?...#...`)
 * to detect expired/invalid/consumed verification or recovery links instead of
 * silently ignoring them.
 */
object AuthDeepLinkParser {

    fun parseError(rawUri: String): AuthDeepLinkError? {
        if (rawUri.isBlank()) return null
        val params = LinkedHashMap<String, String>()

        val queryPart = rawUri.substringAfter("?", missingDelimiterValue = "")
            .substringBefore("#")
        val fragmentPart = rawUri.substringAfter("#", missingDelimiterValue = "")

        fun extractParams(segment: String) {
            if (segment.isBlank()) return
            segment.split("&").forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val key = decode(pair.substring(0, idx)).lowercase()
                    val value = decode(pair.substring(idx + 1))
                    if (key.isNotBlank()) params[key] = value
                }
            }
        }

        extractParams(queryPart)
        extractParams(fragmentPart)

        val error = params["error"].orEmpty()
        val errorCode = params["error_code"].orEmpty()
        val description = params["error_description"].orEmpty()

        if (error.isBlank() && errorCode.isBlank()) return null

        val combined = "$error $errorCode $description".lowercase()
        val isRecovery = params["flow"].equals("recovery", ignoreCase = true) ||
            params["type"].equals("recovery", ignoreCase = true) ||
            combined.contains("recovery")
        val isExpiredOrInvalid = combined.contains("otp_expired") ||
            combined.contains("expired") ||
            combined.contains("invalid") ||
            combined.contains("access_denied")

        return AuthDeepLinkError(
            errorCode = errorCode.ifBlank { error },
            description = description,
            isExpiredOrInvalid = isExpiredOrInvalid,
            isRecovery = isRecovery
        )
    }

    fun formatUserNotice(err: AuthDeepLinkError, isBangla: Boolean): String {
        return when {
            err.isRecovery && err.isExpiredOrInvalid -> if (isBangla) {
                "পাসওয়ার্ড রিসেট লিংকটির মেয়াদ শেষ বা ইতিমধ্যে ব্যবহৃত হয়েছে। অনুগ্রহ করে নিচে থেকে নতুন রিসেট লিংক পাঠান।"
            } else {
                "This password reset link has expired or was already used. Please request a new reset link below."
            }
            err.isExpiredOrInvalid -> if (isBangla) {
                "ভেরিফিকেশন লিংকটির মেয়াদ শেষ বা ইতিমধ্যে ব্যবহৃত হয়েছে। (অনেক সময় মেইল স্ক্যানার আগেই ভেরিফাই করে ফেলে — একবার 'লগইন' ট্যাব থেকে পাসওয়ার্ড দিয়ে লগইন করে দেখুন, অথবা নিচে 'নতুন ভেরিফিকেশন লিংক পাঠান' বাটনে চাপুন।)"
            } else {
                "This verification link has expired or was already used. (Sometimes email scanners auto-verify it — try 'Log In' with your password first, or tap 'Resend Verification Link' below.)"
            }
            else -> if (isBangla) {
                "ইমেইল লিংক যাচাই করা যায়নি। অনুগ্রহ করে নতুন লিংক পাঠিয়ে আবার চেষ্টা করুন।"
            } else {
                "Could not verify the email link. Please request a new link and try again."
            }
        }
    }

    private fun decode(raw: String): String = runCatching {
        URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
    }.getOrDefault(raw)
}
