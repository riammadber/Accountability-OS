package com.accountabilityos.app.presentation

/**
 * Converts any Throwable into a short, human-friendly message for snackbars/dialogs.
 *
 * Raw Supabase/Ktor exceptions include the request URL, headers and the publishable key,
 * so they must NEVER be shown to the user directly. Known causes get a clear message;
 * anything else that looks technical falls back to the caller-supplied friendly text.
 */
object UserFacingErrorMapper {

    private const val MAX_PASSTHROUGH_LENGTH = 160

    private val technicalMarkers = listOf(
        "url:", "headers:", "apikey", "http method", "bearer ", "authorization=[",
        "supabase.co", "exception", "io.ktor", "java.", "kotlinx.", "postgrest",
        "pgrst", "{\"code\"", "{\"error\"", "violates ", "sqlstate",
        "\tat ", "stacktrace"
    )

    fun map(err: Throwable?, fallback: String, isBangla: Boolean): String {
        if (err == null) return fallback
        val full = err.message.orEmpty().trim()
        // Only the first part of a Supabase error is the real reason; the rest is URL/headers.
        val raw = full.substringBefore("URL:").substringBefore("Headers:").trim()
        val lower = raw.lowercase()

        fun pick(bn: String, en: String) = if (isBangla) bn else en

        return when {
            lower.contains("email not confirmed") || lower.contains("email_not_confirmed") -> pick(
                "আপনার ইমেইল এখনো ভেরিফাই করা হয়নি। ইমেইলের ইনবক্স (বা Spam) থেকে 'Confirm email address' লিংকে ক্লিক করে ভেরিফাই করুন।",
                "Your email is not verified yet. Please open your inbox (or Spam) and tap 'Confirm email address' first."
            )
            lower.contains("over_email_send_rate_limit") || lower.contains("rate limit") ||
                lower.contains("for security purposes") || lower.contains("too many requests") ||
                lower.contains("status 429") || lower.contains("http 429") ||
                (raw.length != full.length && full.contains("429")) -> pick(
                "কিছুক্ষণের মধ্যে অনেকবার চেষ্টা করা হয়েছে। অনুগ্রহ করে কয়েক মিনিট পর আবার চেষ্টা করুন।",
                "Too many attempts in a short time. Please wait a few minutes and try again."
            )
            lower.contains("invalid login credentials") || lower.contains("invalid_credentials") -> pick(
                "ইমেইল বা পাসওয়ার্ড সঠিক নয়। আবার চেক করে চেষ্টা করুন।",
                "Incorrect email or password. Please check and try again."
            )
            lower.contains("already registered") || lower.contains("user already exists") -> pick(
                "এই ইমেইল দিয়ে ইতিমধ্যে অ্যাকাউন্ট খোলা আছে। 'লগইন' ট্যাব থেকে লগইন করুন।",
                "An account with this email already exists. Please use the 'Log In' tab."
            )
            lower.contains("weak_password") || lower.contains("password should be") -> pick(
                "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।",
                "Password must be at least 6 characters."
            )
            lower.contains("otp_expired") || lower.contains("token has expired") ||
                lower.contains("invalid otp") -> pick(
                "কোডটি ভুল বা মেয়াদ শেষ। নতুন কোড নিয়ে আবার চেষ্টা করুন।",
                "The code is wrong or expired. Please request a new one."
            )
            isNetworkError(err, lower) -> pick(
                "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। নেট চালু করে আবার চেষ্টা করুন। আপনার কাজ ফোনে সেভ আছে।",
                "No internet connection. Please reconnect and try again. Your work is saved on this phone."
            )
            lower.contains("jwt expired") || lower.contains("refresh_token") ||
                lower.contains("session_not_found") || lower.contains("not authenticated") -> pick(
                "আপনার লগইন সেশনের মেয়াদ শেষ হয়েছে। অনুগ্রহ করে আবার লগইন করুন।",
                "Your session has expired. Please log in again."
            )
            lower.contains("last active manager") || lower.contains("promote another") -> pick(
                "আপনি এই গ্রুপের একমাত্র ম্যানেজার। আগে অন্য একজন সদস্যকে ম্যানেজার বানান।",
                "You are the only manager of this group. Promote another member first."
            )
            lower.contains("authorization") || lower.contains("not authorized") ||
                lower.contains("permission denied") || lower.contains("row-level security") ||
                lower.contains("42501") -> pick(
                "এই কাজটি করার অনুমতি আপনার নেই।",
                "You don't have permission to do this."
            )
            raw.isBlank() -> fallback
            looksTechnical(lower) || raw.length != full.length -> fallback
            raw.length <= MAX_PASSTHROUGH_LENGTH -> raw
            else -> fallback
        }
    }

    private fun isNetworkError(err: Throwable, lower: String): Boolean {
        var cur: Throwable? = err
        while (cur != null) {
            if (cur is java.io.IOException) return true
            cur = cur.cause.takeIf { it !== cur }
        }
        return lower.contains("unable to resolve host") ||
            lower.contains("failed to connect") ||
            lower.contains("timeout") ||
            lower.contains("timed out") ||
            lower.contains("network is unreachable") ||
            lower.contains("connection reset")
    }

    private fun looksTechnical(lower: String): Boolean =
        lower.contains('\n') || technicalMarkers.any { lower.contains(it) }
}
