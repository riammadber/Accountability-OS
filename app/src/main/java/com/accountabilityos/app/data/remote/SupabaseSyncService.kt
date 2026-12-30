package com.accountabilityos.app.data.remote

import android.content.Intent
import com.accountabilityos.app.BuildConfig
import com.accountabilityos.domain.model.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.OTP
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
data class RemoteProfileDto(
    val id: String,
    @SerialName("full_name") val fullName: String = "",
    val email: String = "",
    @SerialName("avatar_initials") val avatarInitials: String = "AO",
    @SerialName("preferred_language") val preferredLanguage: String = "bn",
    @SerialName("is_super_admin") val isSuperAdmin: Boolean = false,
    @SerialName("trial_start_date") val trialStartDate: String? = null,
    @SerialName("trial_end_date") val trialEndDate: String? = null,
    @SerialName("program_start_date") val programStartDate: String? = null
)

@Serializable
data class RemoteAppReleaseDto(
    val id: String = "",
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    @SerialName("changelog_bn") val changelogBn: String = "",
    @SerialName("changelog_en") val changelogEn: String = "",
    @SerialName("download_url") val downloadUrl: String,
    @SerialName("file_size_mb") val fileSizeMb: Double? = null,
    @SerialName("sha256_checksum") val sha256Checksum: String? = null,
    @SerialName("is_mandatory") val isMandatory: Boolean = false,
    @SerialName("min_supported_version_code") val minSupportedVersionCode: Int = 1,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class RemotePrivateFinanceDto(
    @SerialName("user_id") val userId: String,
    @SerialName("monthly_income_bdt") val monthlyIncomeBdt: Double
)

@Serializable
data class RemoteGroupDto(
    val id: String,
    val name: String,
    val description: String = "",
    @SerialName("invite_code") val inviteCode: String,
    @SerialName("manager_id") val managerId: String,
    @SerialName("current_cycle_number") val currentCycleNumber: Int = 1,
    @SerialName("cycle_start_month") val cycleStartMonth: String = "",
    @SerialName("enabled_features") val enabledFeatures: List<String> = emptyList()
)

@Serializable
data class RemoteSubTeamDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    val name: String,
    @SerialName("max_members") val maxMembers: Int = 9999,
    @SerialName("current_captain_user_id") val currentCaptainUserId: String? = null,
    @SerialName("captain_month_key") val captainMonthKey: String = ""
)

@Serializable
data class RemoteGroupMemberDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("sub_team_id") val subTeamId: String? = null,
    @SerialName("user_id") val userId: String,
    @SerialName("full_name") val fullName: String = "",
    @SerialName("avatar_initials") val avatarInitials: String = "AO",
    val role: String = "MEMBER",
    val status: String = "ACTIVE",
    @SerialName("weekly_completion_percent") val weeklyCompletionPercent: Int = 0,
    @SerialName("monthly_completion_percent") val monthlyCompletionPercent: Int = 0,
    @SerialName("goal_completion_percent") val goalCompletionPercent: Int = 0,
    @SerialName("habit_completion_percent") val habitCompletionPercent: Int = 0,
    @SerialName("trial_start_date") val trialStartDate: String? = null,
    @SerialName("trial_end_date") val trialEndDate: String? = null,
    @SerialName("program_start_date") val programStartDate: String? = null
)

@Serializable
private data class RemoteGoalLegacyDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("parent_goal_id") val parentGoalId: String? = null,
    val horizon: String,
    @SerialName("life_priority") val lifePriority: String,
    @SerialName("priority_rank") val priorityRank: String,
    @SerialName("period_label") val periodLabel: String,
    val title: String,
    @SerialName("reflection_why_important") val whyImportant: String = "",
    @SerialName("measurable_metric") val measurableMetric: String = "",
    @SerialName("target_value") val targetValue: Double,
    @SerialName("current_value") val currentValue: Double = 0.0,
    val unit: String = "%",
    @SerialName("start_date") val startDate: String = "",
    @SerialName("due_date") val dueDate: String? = null
)

@Serializable
data class RemoteGoalDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("parent_goal_id") val parentGoalId: String? = null,
    val horizon: String,
    @SerialName("life_priority") val lifePriority: String,
    @SerialName("priority_rank") val priorityRank: String,
    @SerialName("period_label") val periodLabel: String,
    val title: String,
    @SerialName("reflection_why_important") val whyImportant: String = "",
    @SerialName("measurable_metric") val measurableMetric: String = "",
    @SerialName("target_value") val targetValue: Double,
    @SerialName("current_value") val currentValue: Double = 0.0,
    val unit: String = "%",
    @SerialName("start_date") val startDate: String = "",
    @SerialName("due_date") val dueDate: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("deleted_by") val deletedBy: String? = null,
    @SerialName("delete_reason") val deleteReason: String = ""
)

@Serializable
data class RemoteHabitDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("life_priority") val lifePriority: String,
    val tier: String,
    val title: String,
    @SerialName("target_days_per_week") val targetDaysPerWeek: Int = 7,
    @SerialName("completed_days_csv") val completedDaysCsv: String = "false,false,false,false,false,false,false",
    @SerialName("scheduled_days_csv") val scheduledDaysCsv: String = "",
    @SerialName("completed_dates_csv") val completedDatesCsv: String = "",
    @SerialName("current_streak_days") val currentStreakDays: Int = 0,
    @SerialName("measurement_mode") val measurementMode: String = "CHECKBOX",
    @SerialName("daily_target_value") val dailyTargetValue: Double = 1.0,
    val unit: String = "",
    @SerialName("daily_logged_units_json") val dailyLoggedUnitsJson: String = "{}"
)

@Serializable
data class RemoteDailyTaskDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("weekly_goal_id") val weeklyGoalId: String? = null,
    @SerialName("scheduled_date") val scheduledDate: String,
    val title: String,
    @SerialName("priority_rank") val priorityRank: String,
    @SerialName("is_completed") val isCompleted: Boolean
)

@Serializable
data class RemoteWeeklySubmissionDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("sub_team_id") val subTeamId: String? = null,
    @SerialName("group_member_id") val groupMemberId: String,
    @SerialName("week_label") val weekLabel: String,
    @SerialName("weekly_target") val weeklyTarget: String,
    @SerialName("completed_summary") val completedSummary: String,
    @SerialName("completion_percentage") val completionPercentage: Int,
    @SerialName("is_target_met") val isTargetMet: Boolean,
    @SerialName("why_not_met") val whyNotMet: String = "",
    @SerialName("next_week_improvement") val nextWeekImprovement: String,
    @SerialName("encouragements_count") val encouragementsCount: Int = 0,
    @SerialName("captain_verified") val captainVerified: Boolean = false
)

@Serializable
data class RemoteFeatureOverrideDto(
    @SerialName("group_member_id") val groupMemberId: String,
    @SerialName("feature_key") val featureKey: String,
    @SerialName("is_unlocked") val isUnlocked: Boolean,
    @SerialName("updated_by") val updatedBy: String
)

@Serializable
data class RemoteScheduleSlotDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("weekly_goal_id") val weeklyGoalId: String,
    val title: String,
    @SerialName("slot_type") val slotType: String,
    @SerialName("time_label") val timeLabel: String,
    @SerialName("days_of_week") val daysOfWeek: List<String>,
    @SerialName("priority_rank") val priorityRank: String
)

@Serializable
data class RemoteDailyProgressLogDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("schedule_slot_id") val scheduleSlotId: String? = null,
    @SerialName("weekly_goal_id") val weeklyGoalId: String,
    @SerialName("log_date") val logDate: String,
    @SerialName("makeup_for_date") val makeupForDate: String? = null,
    @SerialName("completed_units") val completedUnits: Double,
    val note: String = ""
)

@Serializable
data class RemoteDailyTimeLogDto(
    @SerialName("user_id") val userId: String,
    @SerialName("date_iso") val dateIso: String,
    @SerialName("planned_minutes") val plannedMinutes: Int,
    @SerialName("actual_minutes") val actualMinutes: Int,
    val note: String = ""
)

@Serializable
data class RemoteDeletionRequestDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("requester_user_id") val requesterUserId: String,
    @SerialName("requester_name") val requesterName: String,
    @SerialName("target_type") val targetType: String,
    @SerialName("target_id") val targetId: String,
    @SerialName("target_title") val targetTitle: String,
    @SerialName("target_meta") val targetMeta: String = "",
    val reason: String = "",
    val status: String = "PENDING",
    @SerialName("created_date_iso") val createdDateIso: String = ""
)

@Serializable
data class RemoteMonthlyFundEntryDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("group_member_id") val groupMemberId: String,
    @SerialName("month_key") val monthKey: String,
    @SerialName("month_number_in_cycle") val monthNumberInCycle: Int,
    @SerialName("is_opening_deposit") val isOpeningDeposit: Boolean = false,
    @SerialName("completion_percentage") val completionPercentage: Int = 0,
    @SerialName("pledge_rate_percent") val pledgeRatePercent: Int = 10,
    @SerialName("amount_bdt") val amountBdt: Double = 0.0,
    val destination: String = "PERSONAL_FUND",
    @SerialName("payment_status") val paymentStatus: String = "PAID"
)

@Serializable
data class RemoteSadaqahDisbursementDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("month_key") val monthKey: String,
    @SerialName("total_sadaqah_bdt") val totalSadaqahBdt: Double = 0.0,
    @SerialName("welfare_project_title") val welfareProjectTitle: String,
    @SerialName("receipt_url") val receiptUrl: String? = null,
    @SerialName("credited_achiever_member_ids") val creditedAchieverMemberIds: List<String> = emptyList(),
    @SerialName("published_by") val publishedBy: String
)

@Serializable
data class RemoteGroupInvitationDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("group_name") val groupName: String = "",
    @SerialName("sub_team_id") val subTeamId: String? = null,
    @SerialName("invited_user_id") val invitedUserId: String,
    @SerialName("invited_email") val invitedEmail: String = "",
    @SerialName("invited_user_name") val invitedUserName: String = "",
    @SerialName("invited_by_user_id") val invitedByUserId: String,
    @SerialName("invited_by_name") val invitedByName: String = "",
    val status: String = "PENDING"
)

@Serializable
data class RemoteMemberIncomeDto(
    @SerialName("user_id") val userId: String,
    @SerialName("monthly_income_bdt") val monthlyIncomeBdt: Double = 0.0
)

@Serializable
data class RemoteGoalRestoreRequestDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("goal_id") val goalId: String,
    @SerialName("goal_title") val goalTitle: String = "",
    @SerialName("goal_horizon") val goalHorizon: String = "WEEKLY",
    @SerialName("target_user_id") val targetUserId: String,
    @SerialName("requested_by_user_id") val requestedByUserId: String,
    @SerialName("requested_by_name") val requestedByName: String = "",
    val reason: String = "",
    val status: String = "PENDING",
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class RemoteCloudSnapshotEnvelope(
    val unchanged: Boolean = false,
    val fingerprint: String? = null,
    val profile: RemoteProfileDto? = null,
    val group: RemoteGroupDto? = null,
    @SerialName("has_pending_join") val hasPendingJoin: Boolean = false,
    @SerialName("sub_teams") val subTeams: List<RemoteSubTeamDto> = emptyList(),
    val members: List<RemoteGroupMemberDto> = emptyList(),
    @SerialName("feature_overrides") val featureOverrides: List<RemoteFeatureOverrideDto> = emptyList(),
    @SerialName("my_goals") val myGoals: List<RemoteGoalDto> = emptyList(),
    @SerialName("my_progress_logs") val myProgressLogs: List<RemoteDailyProgressLogDto> = emptyList(),
    @SerialName("my_schedule_slots") val myScheduleSlots: List<RemoteScheduleSlotDto> = emptyList(),
    @SerialName("my_habits") val myHabits: List<RemoteHabitDto> = emptyList(),
    @SerialName("my_daily_tasks") val myDailyTasks: List<RemoteDailyTaskDto> = emptyList(),
    @SerialName("my_time_logs") val myTimeLogs: List<RemoteDailyTimeLogDto> = emptyList(),
    @SerialName("my_private_finance") val myPrivateFinance: RemotePrivateFinanceDto? = null,
    @SerialName("deletion_requests") val deletionRequests: List<RemoteDeletionRequestDto> = emptyList(),
    @SerialName("weekly_submissions") val weeklySubmissions: List<RemoteWeeklySubmissionDto> = emptyList(),
    @SerialName("my_fund_entries") val myFundEntries: List<RemoteMonthlyFundEntryDto> = emptyList(),
    @SerialName("sadaqah_disbursements") val sadaqahDisbursements: List<RemoteSadaqahDisbursementDto> = emptyList(),
    @SerialName("incoming_invitations") val incomingInvitations: List<RemoteGroupInvitationDto> = emptyList(),
    @SerialName("sent_invitations") val sentInvitations: List<RemoteGroupInvitationDto> = emptyList(),
    @SerialName("member_incomes") val memberIncomes: List<RemoteMemberIncomeDto> = emptyList(),
    @SerialName("incoming_restore_requests") val incomingRestoreRequests: List<RemoteGoalRestoreRequestDto> = emptyList(),
    @SerialName("sent_restore_requests") val sentRestoreRequests: List<RemoteGoalRestoreRequestDto> = emptyList()
)

data class PulledCloudSnapshot(
    val profile: RemoteProfileDto?,
    val group: RemoteGroupDto?,
    val hasPendingJoinMembership: Boolean,
    val subTeams: List<RemoteSubTeamDto>,
    val members: List<RemoteGroupMemberDto>,
    val featureOverrides: List<RemoteFeatureOverrideDto>,
    val myGoals: List<RemoteGoalDto>,
    val myProgressLogs: List<RemoteDailyProgressLogDto>,
    val myScheduleSlots: List<RemoteScheduleSlotDto>,
    val myHabits: List<RemoteHabitDto>,
    val myDailyTasks: List<RemoteDailyTaskDto>,
    val myTimeLogs: List<RemoteDailyTimeLogDto>,
    val myPrivateFinance: RemotePrivateFinanceDto?,
    val deletionRequests: List<RemoteDeletionRequestDto>,
    val weeklySubmissions: List<RemoteWeeklySubmissionDto>,
    val myFundEntries: List<RemoteMonthlyFundEntryDto> = emptyList(),
    val sadaqahDisbursements: List<RemoteSadaqahDisbursementDto> = emptyList(),
    val incomingInvitations: List<RemoteGroupInvitationDto> = emptyList(),
    val sentInvitations: List<RemoteGroupInvitationDto> = emptyList(),
    val memberIncomes: List<RemoteMemberIncomeDto> = emptyList(),
    val incomingRestoreRequests: List<RemoteGoalRestoreRequestDto> = emptyList(),
    val sentRestoreRequests: List<RemoteGoalRestoreRequestDto> = emptyList(),
    val unchanged: Boolean = false,
    val fingerprint: String? = null
) {
    companion object {
        fun unchanged(fingerprint: String?): PulledCloudSnapshot = PulledCloudSnapshot(
            profile = null,
            group = null,
            hasPendingJoinMembership = false,
            subTeams = emptyList(),
            members = emptyList(),
            featureOverrides = emptyList(),
            myGoals = emptyList(),
            myProgressLogs = emptyList(),
            myScheduleSlots = emptyList(),
            myHabits = emptyList(),
            myDailyTasks = emptyList(),
            myTimeLogs = emptyList(),
            myPrivateFinance = null,
            deletionRequests = emptyList(),
            weeklySubmissions = emptyList(),
            unchanged = true,
            fingerprint = fingerprint
        )
    }
}

class SupabaseSyncService {

    companion object {
        const val DEEP_LINK_SCHEME = "accountabilityos"
        const val DEEP_LINK_HOST = "auth-callback"
        const val AUTH_REDIRECT_URL = "$DEEP_LINK_SCHEME://$DEEP_LINK_HOST"
        const val RECOVERY_REDIRECT_URL = "$DEEP_LINK_SCHEME://$DEEP_LINK_HOST?flow=recovery"
    }

    val isConfigured: Boolean =
        BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    val client: SupabaseClient? by lazy {
        if (!isConfigured) {
            null
        } else {
            createSupabaseClient(
                supabaseUrl = BuildConfig.SUPABASE_URL,
                supabaseKey = BuildConfig.SUPABASE_ANON_KEY
            ) {
                install(Auth) {
                    scheme = DEEP_LINK_SCHEME
                    host = DEEP_LINK_HOST
                    // IMPLICIT avoids PKCE code_verifier mismatches when users tap email
                    // verification links from another browser/device or after app restart.
                    flowType = FlowType.IMPLICIT
                }
                install(Postgrest)
            }
        }
    }

    private val snapshotJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun handleAuthDeepLink(
        intent: Intent,
        onSessionReady: (userId: String, email: String, isRecovery: Boolean) -> Unit,
        onAuthError: (AuthDeepLinkError) -> Unit = {}
    ) {
        val data = intent.data ?: return
        if (data.scheme != DEEP_LINK_SCHEME || data.host != DEEP_LINK_HOST) return
        val rawUri = data.toString()
        val parsedError = AuthDeepLinkParser.parseError(rawUri)
        if (parsedError != null) {
            onAuthError(parsedError)
            return
        }
        val isRecovery = rawUri.contains("flow=recovery", ignoreCase = true) ||
            rawUri.contains("type=recovery", ignoreCase = true)
        val activeClient = client ?: return
        activeClient.handleDeeplinks(intent) { session ->
            val uid = session.user?.id ?: activeClient.auth.currentUserOrNull()?.id
            val userEmail = session.user?.email ?: activeClient.auth.currentUserOrNull()?.email.orEmpty()
            if (!uid.isNullOrBlank()) {
                onSessionReady(uid, userEmail, isRecovery)
            }
        }
    }

    fun currentAuthUserId(): String? = client?.auth?.currentUserOrNull()?.id

    suspend fun awaitAuthUserId(): String? {
        val activeClient = client ?: return null
        activeClient.auth.awaitInitialization()
        return activeClient.auth.currentUserOrNull()?.id
    }

    private inline fun <T> suspendSafeCatching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }

    // =========================================================================
    // 1. Auth: Email Link Sign-Up + Deep Link Auto-Verify, Password Login & Reset
    // =========================================================================

    /**
     * Creates an account with Email + Password and sends Supabase's default confirmation email
     * pointing to `accountabilityos://auth-callback`.
     * Returns `true` if the session is already active (email confirmation disabled),
     * or `false` if waiting for the user to click the confirmation link in their email.
     */
    suspend fun signUpWithEmailPassword(
        fullName: String,
        email: String,
        password: String
    ): Result<Boolean> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
        val cleanName = fullName.trim().take(100)
        if (cleanName.length < 2) throw IllegalArgumentException("অনুগ্রহ করে পূর্ণ নাম লিখুন।")
        if (password.length < 6) throw IllegalArgumentException("পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।")
        val cleanEmail = email.trim().lowercase()
        activeClient.auth.signUpWith(Email, redirectUrl = AUTH_REDIRECT_URL) {
            this.email = cleanEmail
            this.password = password
            data = buildJsonObject {
                put("full_name", cleanName)
            }
        }
        val uid = activeClient.auth.currentUserOrNull()?.id
        if (uid != null) {
            upsertProfile(uid, cleanName, cleanEmail)
            true
        } else {
            false
        }
    }

    suspend fun resendSignUpVerificationEmail(email: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            throw IllegalArgumentException("অনুগ্রহ করে সঠিক ইমেইল ঠিকানা লিখুন।")
        }
        activeClient.auth.resendEmail(OtpType.Email.SIGNUP, cleanEmail)
    }

    suspend fun upsertProfile(userId: String, fullName: String, email: String): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            val cleanName = fullName.trim().ifBlank { email.substringBefore("@").ifBlank { "Member" } }
            val initials = cleanName.split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
                .ifBlank { "AO" }
            activeClient.from("profiles").upsert(
                RemoteProfileDto(
                    id = userId,
                    fullName = cleanName,
                    email = email.trim().lowercase(),
                    avatarInitials = initials
                )
            )
        }

    suspend fun sendPasswordResetLink(email: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
        activeClient.auth.resetPasswordForEmail(
            email = email.trim().lowercase(),
            redirectUrl = RECOVERY_REDIRECT_URL
        )
    }

    suspend fun updatePasswordForCurrentSession(newPassword: String): Result<String> =
        suspendSafeCatching {
            val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
            if (newPassword.length < 6) throw IllegalArgumentException("পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।")
            activeClient.auth.updateUser {
                password = newPassword
            }
            activeClient.auth.currentUserOrNull()?.id
                ?: throw IllegalStateException("পাসওয়ার্ড আপডেট করা যায়নি")
        }

    suspend fun sendSignUpOtp(fullName: String, email: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
        val cleanName = fullName.trim().take(100)
        if (cleanName.length < 2) throw IllegalArgumentException("অনুগ্রহ করে পূর্ণ নাম লিখুন।")
        val cleanEmail = email.trim().lowercase()
        activeClient.auth.signInWith(OTP) {
            this.email = cleanEmail
            createUser = true
            data = buildJsonObject {
                put("full_name", cleanName)
            }
        }
    }

    suspend fun verifySignUpOtpAndSetPassword(
        fullName: String,
        email: String,
        otpCode: String,
        newPassword: String
    ): Result<String> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
        val cleanName = fullName.trim().take(100)
        if (cleanName.length < 2) throw IllegalArgumentException("অনুগ্রহ করে পূর্ণ নাম লিখুন।")
        if (newPassword.length < 6) throw IllegalArgumentException("পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।")
        val cleanEmail = email.trim().lowercase()
        val cleanOtp = otpCode.trim()

        val verified = suspendSafeCatching {
            activeClient.auth.verifyEmailOtp(
                type = OtpType.Email.EMAIL,
                email = cleanEmail,
                token = cleanOtp
            )
        }
        if (verified.isFailure) {
            activeClient.auth.verifyEmailOtp(
                type = OtpType.Email.SIGNUP,
                email = cleanEmail,
                token = cleanOtp
            )
        }

        activeClient.auth.updateUser {
            password = newPassword
            data = buildJsonObject {
                put("full_name", cleanName)
            }
        }

        val uid = activeClient.auth.currentUserOrNull()?.id
            ?: throw IllegalStateException("Authentication session could not be established")
        val initials = cleanName.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "AO" }

        activeClient.from("profiles").upsert(
            RemoteProfileDto(
                id = uid,
                fullName = cleanName,
                email = cleanEmail,
                avatarInitials = initials
            )
        )
        uid
    }

    suspend fun signInWithPassword(email: String, password: String): Result<String> =
        suspendSafeCatching {
            val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
            activeClient.auth.signInWith(Email) {
                this.email = email.trim().lowercase()
                this.password = password
            }
            activeClient.auth.currentUserOrNull()?.id
                ?: throw IllegalStateException("Login failed")
        }

    suspend fun sendPasswordResetOtp(email: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
        val cleanEmail = email.trim().lowercase()
        val otpTry = suspendSafeCatching {
            activeClient.auth.signInWith(OTP) {
                this.email = cleanEmail
                createUser = false
            }
        }
        if (otpTry.isFailure) {
            activeClient.auth.resetPasswordForEmail(cleanEmail)
        }
    }

    suspend fun verifyPasswordResetOtpAndUpdatePassword(
        email: String,
        otpCode: String,
        newPassword: String
    ): Result<String> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase URL/Key এখনো সেট করা হয়নি।")
        if (newPassword.length < 6) throw IllegalArgumentException("পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।")
        val cleanEmail = email.trim().lowercase()
        val cleanOtp = otpCode.trim()

        val firstTry = suspendSafeCatching {
            activeClient.auth.verifyEmailOtp(
                type = OtpType.Email.EMAIL,
                email = cleanEmail,
                token = cleanOtp
            )
        }
        if (firstTry.isFailure) {
            activeClient.auth.verifyEmailOtp(
                type = OtpType.Email.RECOVERY,
                email = cleanEmail,
                token = cleanOtp
            )
        }

        activeClient.auth.updateUser {
            password = newPassword
        }
        activeClient.auth.currentUserOrNull()?.id
            ?: throw IllegalStateException("Password reset failed")
    }

    suspend fun signOut(): Result<Unit> = suspendSafeCatching {
        client?.auth?.signOut()
    }

    // =========================================================================
    // 2. Group Create, Invite-Code Join, Multi-Manager & Peer-Manager Delete RPCs
    // =========================================================================

    suspend fun createAccountabilityGroup(
        groupName: String,
        description: String
    ): Result<JsonObject> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase not configured")
        activeClient.postgrest.rpc(
            function = "create_accountability_group",
            parameters = buildJsonObject {
                put("p_name", groupName.trim())
                put("p_description", description.trim())
            }
        ).decodeAs<JsonObject>()
    }

    suspend fun requestJoinGroupByCode(inviteCode: String): Result<JsonObject> =
        suspendSafeCatching {
            val activeClient = client ?: throw IllegalStateException("Supabase not configured")
            activeClient.postgrest.rpc(
                function = "request_join_group_by_code",
                parameters = buildJsonObject {
                    put("p_invite_code", inviteCode.trim().uppercase())
                }
            ).decodeAs<JsonObject>()
        }

    suspend fun resolveGroupJoinRequest(memberId: String, approve: Boolean): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "resolve_group_join_request",
                parameters = buildJsonObject {
                    put("p_member_id", memberId)
                    put("p_approve", approve)
                }
            )
        }

    suspend fun setMemberManagerRole(memberId: String, makeManager: Boolean): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "set_member_manager_role",
                parameters = buildJsonObject {
                    put("p_member_id", memberId)
                    put("p_make_manager", makeManager)
                }
            )
        }

    suspend fun resolveItemDeletionRequest(requestId: String, approve: Boolean): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "resolve_item_deletion_request",
                parameters = buildJsonObject {
                    put("p_request_id", requestId)
                    put("p_approve", approve)
                }
            )
        }

    suspend fun syncMyProgressPercentages(
        groupId: String,
        weeklyPct: Int,
        monthlyPct: Int,
        goalPct: Int = 0,
        habitPct: Int = 0
    ): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        val w = weeklyPct.coerceIn(0, 100)
        val m = monthlyPct.coerceIn(0, 100)
        val g = goalPct.coerceIn(0, 100)
        val h = habitPct.coerceIn(0, 100)
        val fiveArgAttempt = suspendSafeCatching {
            activeClient.postgrest.rpc(
                function = "sync_my_progress_percentages",
                parameters = buildJsonObject {
                    put("p_group_id", groupId)
                    put("p_weekly_pct", w)
                    put("p_monthly_pct", m)
                    put("p_goal_pct", g)
                    put("p_habit_pct", h)
                }
            )
        }
        if (fiveArgAttempt.isFailure) {
            val errMsg = fiveArgAttempt.exceptionOrNull()?.message.orEmpty()
            val isSignatureMismatch = errMsg.contains("PGRST202", ignoreCase = true) ||
                errMsg.contains("does not exist", ignoreCase = true) ||
                errMsg.contains("Could not find the function", ignoreCase = true)
            if (isSignatureMismatch) {
                activeClient.postgrest.rpc(
                    function = "sync_my_progress_percentages",
                    parameters = buildJsonObject {
                        put("p_group_id", groupId)
                        put("p_weekly_pct", w)
                        put("p_monthly_pct", m)
                    }
                )
            } else {
                throw fiveArgAttempt.exceptionOrNull()!!
            }
        }
    }

    suspend fun managerDirectDeleteItem(targetType: String, targetId: String): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(targetId)) return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "manager_direct_delete_item",
                parameters = buildJsonObject {
                    put("p_target_type", targetType)
                    put("p_target_id", targetId)
                }
            )
        }

    suspend fun encourageWeeklySubmission(submissionId: String): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(submissionId)) return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "encourage_weekly_submission",
                parameters = buildJsonObject {
                    put("target_submission_id", submissionId)
                }
            )
        }

    suspend fun captainVerifyWeeklySubmission(submissionId: String): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(submissionId)) return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "captain_verify_weekly_submission",
                parameters = buildJsonObject {
                    put("target_submission_id", submissionId)
                }
            )
        }

    suspend fun setSubTeamCaptain(subTeamId: String, memberId: String?): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(subTeamId)) return Result.success(Unit)
            if (memberId != null && !isValidUuid(memberId)) return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "set_sub_team_captain",
                parameters = buildJsonObject {
                    put("p_sub_team_id", subTeamId)
                    if (memberId.isNullOrBlank()) {
                        put("p_member_id", JsonNull)
                    } else {
                        put("p_member_id", memberId)
                    }
                }
            )
        }

    suspend fun removeGroupMember(memberId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(memberId)) return Result.success(Unit)
        activeClient.postgrest.rpc(
            function = "remove_group_member",
            parameters = buildJsonObject {
                put("p_member_id", memberId)
            }
        )
    }

    suspend fun leaveAccountabilityGroup(groupId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(groupId)) return Result.success(Unit)
        activeClient.postgrest.rpc(
            function = "leave_accountability_group",
            parameters = buildJsonObject {
                put("p_group_id", groupId)
            }
        )
    }

    suspend fun stepDownAsManager(groupId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(groupId)) return Result.success(Unit)
        activeClient.postgrest.rpc(
            function = "step_down_as_manager",
            parameters = buildJsonObject {
                put("p_group_id", groupId)
            }
        )
    }

    suspend fun inviteOrAddMemberByEmail(
        groupId: String,
        email: String,
        subTeamId: String?
    ): Result<JsonObject> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase not configured")
        if (!isValidUuid(groupId)) throw IllegalStateException("Invalid cloud group ID")
        val res = activeClient.postgrest.rpc(
            function = "invite_or_add_member_by_email",
            parameters = buildJsonObject {
                put("p_group_id", groupId)
                put("p_email", email.trim().lowercase())
                if (!subTeamId.isNullOrBlank() && isValidUuid(subTeamId)) {
                    put("p_sub_team_id", subTeamId)
                } else {
                    put("p_sub_team_id", JsonNull)
                }
            }
        )
        res.decodeAs<JsonObject>()
    }

    suspend fun respondToGroupInvitation(
        invitationId: String,
        accept: Boolean
    ): Result<JsonObject> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase not configured")
        if (!isValidUuid(invitationId)) throw IllegalStateException("Invalid invitation ID")
        val res = activeClient.postgrest.rpc(
            function = "respond_to_group_invitation",
            parameters = buildJsonObject {
                put("p_invitation_id", invitationId)
                put("p_accept", accept)
            }
        )
        res.decodeAs<JsonObject>()
    }

    suspend fun cancelGroupInvitation(invitationId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(invitationId)) return Result.success(Unit)
        activeClient.postgrest.rpc(
            function = "cancel_group_invitation",
            parameters = buildJsonObject {
                put("p_invitation_id", invitationId)
            }
        )
    }

    suspend fun updateGroupEnabledFeatures(groupId: String, enabledFeatures: Set<String>): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(groupId)) return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "update_group_enabled_features",
                parameters = buildJsonObject {
                    put("p_group_id", groupId)
                    put(
                        "p_enabled_features",
                        kotlinx.serialization.json.JsonArray(
                            enabledFeatures.sorted().map { kotlinx.serialization.json.JsonPrimitive(it) }
                        )
                    )
                }
            )
        }

    suspend fun updateMyProgramSchedule(
        trialStartIso: String?,
        trialEndIso: String?,
        programStartIso: String?
    ): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.postgrest.rpc(
            function = "update_my_program_schedule",
            parameters = buildJsonObject {
                if (trialStartIso.isNullOrBlank()) put("p_trial_start", JsonNull) else put("p_trial_start", trialStartIso)
                if (trialEndIso.isNullOrBlank()) put("p_trial_end", JsonNull) else put("p_trial_end", trialEndIso)
                if (programStartIso.isNullOrBlank()) put("p_program_start", JsonNull) else put("p_program_start", programStartIso)
            }
        )
    }

    suspend fun selfDeleteUnlockedItem(targetType: String, targetId: String): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(targetId)) return Result.success(Unit)
            activeClient.postgrest.rpc(
                function = "self_delete_unlocked_item",
                parameters = buildJsonObject {
                    put("p_target_type", targetType)
                    put("p_target_id", targetId)
                }
            )
        }

    suspend fun requestGoalRestore(
        groupId: String,
        goalId: String,
        reason: String
    ): Result<JsonObject> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase not configured")
        if (!isValidUuid(groupId) || !isValidUuid(goalId)) {
            throw IllegalStateException("Invalid cloud goal or group ID")
        }
        val res = activeClient.postgrest.rpc(
            function = "request_goal_restore",
            parameters = buildJsonObject {
                put("p_group_id", groupId)
                put("p_goal_id", goalId)
                put("p_reason", reason.trim())
            }
        )
        res.decodeAs<JsonObject>()
    }

    suspend fun respondToGoalRestoreRequest(
        requestId: String,
        accept: Boolean
    ): Result<JsonObject> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase not configured")
        if (!isValidUuid(requestId)) throw IllegalStateException("Invalid restore request ID")
        val res = activeClient.postgrest.rpc(
            function = "respond_to_goal_restore_request",
            parameters = buildJsonObject {
                put("p_request_id", requestId)
                put("p_accept", accept)
            }
        )
        res.decodeAs<JsonObject>()
    }

    suspend fun cancelGoalRestoreRequest(requestId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(requestId)) return Result.success(Unit)
        activeClient.postgrest.rpc(
            function = "cancel_goal_restore_request",
            parameters = buildJsonObject {
                put("p_request_id", requestId)
            }
        )
    }

    suspend fun fetchActiveCloudGroupId(userId: String): Result<String?> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(null)
        val activeMembership = activeClient.from("group_members")
            .select {
                filter {
                    eq("user_id", userId)
                    eq("status", "ACTIVE")
                }
            }
            .decodeList<RemoteGroupMemberDto>()
            .firstOrNull()
        activeMembership?.groupId
    }

    // =========================================================================
    // 3. Entity Push (Upload Outbox Items to Supabase)
    // =========================================================================

    private fun SmartGoal.toRemoteGoalDto(): RemoteGoalDto = RemoteGoalDto(
        id = id,
        userId = userId,
        groupId = groupId?.takeIf { it.isNotBlank() && isValidUuid(it) },
        parentGoalId = parentGoalId?.takeIf { it.isNotBlank() },
        horizon = horizon.name,
        lifePriority = lifePriority.name,
        priorityRank = priorityRank.name,
        periodLabel = periodLabel,
        title = title,
        whyImportant = reflection.whyImportant,
        measurableMetric = measurableMetric,
        targetValue = targetValue,
        currentValue = currentValue,
        unit = unit,
        startDate = startDateIso.ifBlank { java.time.LocalDate.now().toString() },
        dueDate = dueDateIso.takeIf { it.isNotBlank() },
        deletedAt = deletedAtIso?.takeIf { it.isNotBlank() },
        deletedBy = deletedByUserId?.takeIf { it.isNotBlank() && isValidUuid(it) },
        deleteReason = deleteReason
    )

    private fun SmartGoal.toRemoteGoalLegacyDto(): RemoteGoalLegacyDto = RemoteGoalLegacyDto(
        id = id,
        userId = userId,
        groupId = groupId?.takeIf { it.isNotBlank() && isValidUuid(it) },
        parentGoalId = parentGoalId?.takeIf { it.isNotBlank() },
        horizon = horizon.name,
        lifePriority = lifePriority.name,
        priorityRank = priorityRank.name,
        periodLabel = periodLabel,
        title = title,
        whyImportant = reflection.whyImportant,
        measurableMetric = measurableMetric,
        targetValue = targetValue,
        currentValue = currentValue,
        unit = unit,
        startDate = startDateIso.ifBlank { java.time.LocalDate.now().toString() },
        dueDate = dueDateIso.takeIf { it.isNotBlank() }
    )

    private fun isMissingArchiveColumnsError(err: Throwable?): Boolean {
        val msg = err?.message.orEmpty()
        return msg.contains("PGRST204", ignoreCase = true) ||
            msg.contains("deleted_at", ignoreCase = true) ||
            msg.contains("deleted_by", ignoreCase = true) ||
            msg.contains("delete_reason", ignoreCase = true) ||
            (msg.contains("column", ignoreCase = true) && msg.contains("does not exist", ignoreCase = true))
    }

    suspend fun upsertGoal(goal: SmartGoal): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        val primary = suspendSafeCatching {
            activeClient.from("goals").upsert(goal.toRemoteGoalDto())
        }
        if (primary.isFailure) {
            val err = primary.exceptionOrNull()
            if (isMissingArchiveColumnsError(err)) {
                activeClient.from("goals").upsert(goal.toRemoteGoalLegacyDto())
            } else {
                throw err!!
            }
        }
    }

    suspend fun upsertGoalsBatch(goals: List<SmartGoal>): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (goals.isEmpty()) return Result.success(Unit)
        val primary = suspendSafeCatching {
            activeClient.from("goals").upsert(goals.map { it.toRemoteGoalDto() })
        }
        if (primary.isFailure) {
            val err = primary.exceptionOrNull()
            if (isMissingArchiveColumnsError(err)) {
                activeClient.from("goals").upsert(goals.map { it.toRemoteGoalLegacyDto() })
            } else {
                throw err!!
            }
        }
    }

    suspend fun deleteGoal(goalId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("goals").delete {
            filter { eq("id", goalId) }
        }
    }

    private fun Habit.toRemoteHabitDto(): RemoteHabitDto = RemoteHabitDto(
        id = id,
        userId = userId,
        groupId = groupId?.takeIf { it.isNotBlank() && isValidUuid(it) },
        lifePriority = lifePriority.name,
        tier = tier.name,
        title = title,
        targetDaysPerWeek = effectiveTargetDaysPerWeek,
        completedDaysCsv = completedDaysThisWeek.joinToString(","),
        scheduledDaysCsv = scheduledDays.sortedBy { it.orderIndex }.joinToString(",") { it.name },
        completedDatesCsv = completedDates.sorted().joinToString(","),
        currentStreakDays = currentStreakDays,
        measurementMode = measurementMode.name,
        dailyTargetValue = if (dailyTargetValue > 0.0) dailyTargetValue else 1.0,
        unit = unit,
        dailyLoggedUnitsJson = Json.encodeToString(dailyLoggedUnits)
    )

    suspend fun upsertHabit(habit: Habit): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("habits").upsert(habit.toRemoteHabitDto())
    }

    suspend fun upsertHabitsBatch(habits: List<Habit>): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (habits.isEmpty()) return Result.success(Unit)
        activeClient.from("habits").upsert(habits.map { it.toRemoteHabitDto() })
    }

    suspend fun deleteHabit(habitId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("habits").delete {
            filter { eq("id", habitId) }
        }
    }

    private fun DailyTask.toRemoteDailyTaskDto(): RemoteDailyTaskDto = RemoteDailyTaskDto(
        id = id,
        userId = userId,
        groupId = groupId?.takeIf { it.isNotBlank() && isValidUuid(it) },
        weeklyGoalId = weeklyGoalId.takeIf { it.isNotBlank() && isValidUuid(it) },
        scheduledDate = scheduledDateIso,
        title = title,
        priorityRank = priorityRank.name,
        isCompleted = isCompleted
    )

    suspend fun syncDailyTask(task: DailyTask): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("daily_tasks").upsert(task.toRemoteDailyTaskDto())
    }

    suspend fun syncDailyTasksBatch(tasks: List<DailyTask>): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (tasks.isEmpty()) return Result.success(Unit)
        activeClient.from("daily_tasks").upsert(tasks.map { it.toRemoteDailyTaskDto() })
    }

    suspend fun deleteDailyTask(taskId: String): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("daily_tasks").delete {
            filter { eq("id", taskId) }
        }
    }

    suspend fun upsertDailyTimeLog(userId: String, log: DailyTimeLog): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            activeClient.from("daily_time_logs").upsert(
                RemoteDailyTimeLogDto(
                    userId = userId,
                    dateIso = log.dateIso,
                    plannedMinutes = log.plannedMinutes,
                    actualMinutes = log.actualMinutes,
                    note = log.note
                )
            )
        }

    suspend fun upsertDeletionRequest(req: DeletionRequest): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(req.groupId)) return Result.success(Unit)
        activeClient.from("deletion_requests").upsert(
            RemoteDeletionRequestDto(
                id = req.id,
                groupId = req.groupId,
                requesterUserId = req.requesterUserId,
                requesterName = req.requesterName,
                targetType = req.targetType.name,
                targetId = req.targetId,
                targetTitle = req.targetTitle,
                targetMeta = req.targetMeta,
                reason = req.reason,
                status = req.status.name,
                createdDateIso = req.createdDateIso.ifBlank { java.time.LocalDate.now().toString() }
            )
        )
    }

    suspend fun upsertPrivateIncome(userId: String, incomeBdt: Long): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            activeClient.from("member_private_finances").upsert(
                RemotePrivateFinanceDto(
                    userId = userId,
                    monthlyIncomeBdt = incomeBdt.toDouble()
                )
            )
        }

    suspend fun syncWeeklySubmission(submission: WeeklySubmission): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(submission.groupId) || !isValidUuid(submission.memberId)) {
                return Result.success(Unit)
            }
            activeClient.from("weekly_submissions").upsert(
                RemoteWeeklySubmissionDto(
                    id = submission.id,
                    groupId = submission.groupId,
                    subTeamId = submission.subTeamId?.takeIf { isValidUuid(it) },
                    groupMemberId = submission.memberId,
                    weekLabel = submission.weekLabel,
                    weeklyTarget = submission.weeklyTarget,
                    completedSummary = submission.completedSummary,
                    completionPercentage = submission.completionPercentage,
                    isTargetMet = submission.isTargetMet,
                    whyNotMet = submission.whyNotMet,
                    nextWeekImprovement = submission.nextWeekImprovement
                )
            )
        }

    suspend fun syncMemberFeatureOverride(
        memberId: String,
        feature: UnlockableFeature,
        unlocked: Boolean?,
        managerUserId: String
    ): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(memberId) || !isValidUuid(managerUserId)) return Result.success(Unit)
        if (unlocked == null) {
            activeClient.from("member_feature_overrides").delete {
                filter {
                    eq("group_member_id", memberId)
                    eq("feature_key", feature.name)
                }
            }
        } else {
            activeClient.from("member_feature_overrides").upsert(
                RemoteFeatureOverrideDto(
                    groupMemberId = memberId,
                    featureKey = feature.name,
                    isUnlocked = unlocked,
                    updatedBy = managerUserId
                )
            ) {
                onConflict = "group_member_id,feature_key"
            }
        }
    }

    private fun WeeklyScheduleSlot.toRemoteScheduleSlotDto(): RemoteScheduleSlotDto = RemoteScheduleSlotDto(
        id = id,
        userId = userId,
        groupId = groupId?.takeIf { isValidUuid(it) },
        weeklyGoalId = weeklyGoalId,
        title = title,
        slotType = slotType.name,
        timeLabel = timeLabel,
        daysOfWeek = daysOfWeek.sortedBy { it.orderIndex }.map { it.shortEn.uppercase() },
        priorityRank = priorityRank.name
    )

    suspend fun syncScheduleSlot(slot: WeeklyScheduleSlot): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("weekly_schedule_slots").upsert(slot.toRemoteScheduleSlotDto())
    }

    suspend fun syncScheduleSlotsBatch(slots: List<WeeklyScheduleSlot>): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (slots.isEmpty()) return Result.success(Unit)
        activeClient.from("weekly_schedule_slots").upsert(slots.map { it.toRemoteScheduleSlotDto() })
    }

    private fun DailyProgressLog.toRemoteProgressLogDto(): RemoteDailyProgressLogDto = RemoteDailyProgressLogDto(
        id = id,
        userId = userId,
        groupId = groupId?.takeIf { isValidUuid(it) },
        scheduleSlotId = scheduleSlotId?.takeIf { isValidUuid(it) },
        weeklyGoalId = weeklyGoalId,
        logDate = logDateIso,
        makeupForDate = makeupForDateIso,
        completedUnits = completedUnits,
        note = note
    )

    suspend fun syncDailyProgressLog(log: DailyProgressLog): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        activeClient.from("daily_progress_logs").upsert(log.toRemoteProgressLogDto())
    }

    suspend fun syncDailyProgressLogsBatch(logs: List<DailyProgressLog>): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (logs.isEmpty()) return Result.success(Unit)
        activeClient.from("daily_progress_logs").upsert(logs.map { it.toRemoteProgressLogDto() })
    }

    suspend fun deleteProgressLogsForGoalDate(weeklyGoalId: String, dateIso: String): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            activeClient.from("daily_progress_logs").delete {
                filter {
                    eq("weekly_goal_id", weeklyGoalId)
                    eq("log_date", dateIso)
                }
            }
            activeClient.from("daily_progress_logs").delete {
                filter {
                    eq("weekly_goal_id", weeklyGoalId)
                    eq("makeup_for_date", dateIso)
                }
            }
        }

    suspend fun syncMonthlyFundEntry(entry: MonthlyFundEntry): Result<Unit> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(Unit)
            if (!isValidUuid(entry.id) || !isValidUuid(entry.groupId) || !isValidUuid(entry.memberId)) {
                return Result.success(Unit)
            }
            activeClient.from("monthly_fund_entries").upsert(
                RemoteMonthlyFundEntryDto(
                    id = entry.id,
                    groupId = entry.groupId,
                    groupMemberId = entry.memberId,
                    monthKey = entry.monthKey,
                    monthNumberInCycle = entry.monthNumberInCycle.coerceIn(1, 6),
                    isOpeningDeposit = entry.isOpeningDeposit,
                    completionPercentage = entry.completionPercentage.coerceIn(0, 100),
                    pledgeRatePercent = if (entry.pledgeRatePercent == 5) 5 else 10,
                    amountBdt = entry.amountBdt.coerceAtLeast(0L).toDouble(),
                    destination = entry.destination.name,
                    paymentStatus = "PAID"
                )
            ) {
                onConflict = "group_member_id,month_key"
            }
        }

    suspend fun syncSadaqahDisbursement(
        disbursement: SadaqahDisbursement,
        publishedByUserId: String
    ): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Unit)
        if (!isValidUuid(disbursement.id) || !isValidUuid(disbursement.groupId) || !isValidUuid(publishedByUserId)) {
            return Result.success(Unit)
        }
        val cleanMonthKey = disbursement.monthKey.ifBlank { java.time.YearMonth.now().toString() }
        activeClient.from("sadaqah_disbursements").upsert(
            RemoteSadaqahDisbursementDto(
                id = disbursement.id,
                groupId = disbursement.groupId,
                monthKey = cleanMonthKey,
                totalSadaqahBdt = disbursement.totalSadaqahBdt.coerceAtLeast(0L).toDouble(),
                welfareProjectTitle = disbursement.welfareProjectTitle,
                receiptUrl = if (disbursement.isReceiptVerified) "verified://manager" else null,
                creditedAchieverMemberIds = disbursement.creditedAchieverMemberIds.filter { isValidUuid(it) },
                publishedBy = publishedByUserId
            )
        ) {
            onConflict = "group_id,month_key"
        }
    }

    // =========================================================================
    // 4. Pull Phase + Manager Member Inspection + Super Admin Overview
    // =========================================================================

    suspend fun pullCloudSnapshot(
        userId: String,
        knownFingerprint: String? = null
    ): Result<PulledCloudSnapshot> = suspendSafeCatching {
        val activeClient = client ?: throw IllegalStateException("Supabase not configured")

        // Fast path (OPT-01 + OPT-03): 1 single SECURITY INVOKER RPC with fingerprint delta skip!
        val rpcSnap = suspendSafeCatching {
            val res = activeClient.postgrest.rpc(
                function = "pull_cloud_snapshot",
                parameters = buildJsonObject {
                    if (!knownFingerprint.isNullOrBlank()) {
                        put("p_known_fingerprint", knownFingerprint)
                    } else {
                        put("p_known_fingerprint", JsonNull)
                    }
                }
            )
            val jsonObj = res.decodeAs<JsonObject>()
            val env = snapshotJson.decodeFromJsonElement<RemoteCloudSnapshotEnvelope>(jsonObj)
            if (env.unchanged) {
                PulledCloudSnapshot.unchanged(env.fingerprint)
            } else {
                PulledCloudSnapshot(
                    profile = env.profile,
                    group = env.group,
                    hasPendingJoinMembership = env.hasPendingJoin,
                    subTeams = env.subTeams,
                    members = env.members,
                    featureOverrides = env.featureOverrides,
                    myGoals = env.myGoals,
                    myProgressLogs = env.myProgressLogs,
                    myScheduleSlots = env.myScheduleSlots,
                    myHabits = env.myHabits,
                    myDailyTasks = env.myDailyTasks,
                    myTimeLogs = env.myTimeLogs,
                    myPrivateFinance = env.myPrivateFinance,
                    deletionRequests = env.deletionRequests,
                    weeklySubmissions = env.weeklySubmissions,
                    myFundEntries = env.myFundEntries,
                    sadaqahDisbursements = env.sadaqahDisbursements,
                    incomingInvitations = env.incomingInvitations,
                    sentInvitations = env.sentInvitations,
                    memberIncomes = env.memberIncomes,
                    incomingRestoreRequests = env.incomingRestoreRequests,
                    sentRestoreRequests = env.sentRestoreRequests,
                    unchanged = false,
                    fingerprint = env.fingerprint
                )
            }
        }
        if (rpcSnap.isSuccess) {
            return@suspendSafeCatching rpcSnap.getOrThrow()
        }

        // Graceful fallback (before Migration 012 is run): 2 parallel waves instead of 17 sequential calls!
        coroutineScope {
            val profileDeferred = async {
                activeClient.from("profiles")
                    .select { filter { eq("id", userId) } }
                    .decodeSingleOrNull<RemoteProfileDto>()
            }
            val membershipsDeferred = async {
                activeClient.from("group_members")
                    .select { filter { eq("user_id", userId) } }
                    .decodeList<RemoteGroupMemberDto>()
            }
            val goalsDeferred = async {
                activeClient.from("goals")
                    .select { filter { eq("user_id", userId) } }
                    .decodeList<RemoteGoalDto>()
            }
            val logsDeferred = async {
                activeClient.from("daily_progress_logs")
                    .select { filter { eq("user_id", userId) } }
                    .decodeList<RemoteDailyProgressLogDto>()
            }
            val slotsDeferred = async {
                activeClient.from("weekly_schedule_slots")
                    .select { filter { eq("user_id", userId) } }
                    .decodeList<RemoteScheduleSlotDto>()
            }
            val habitsDeferred = async {
                activeClient.from("habits")
                    .select { filter { eq("user_id", userId) } }
                    .decodeList<RemoteHabitDto>()
            }
            val tasksDeferred = async {
                activeClient.from("daily_tasks")
                    .select { filter { eq("user_id", userId) } }
                    .decodeList<RemoteDailyTaskDto>()
            }
            val timeLogsDeferred = async {
                activeClient.from("daily_time_logs")
                    .select { filter { eq("user_id", userId) } }
                    .decodeList<RemoteDailyTimeLogDto>()
            }
            val financeDeferred = async {
                suspendSafeCatching {
                    activeClient.from("member_private_finances")
                        .select { filter { eq("user_id", userId) } }
                        .decodeSingleOrNull<RemotePrivateFinanceDto>()
                }.getOrNull()
            }

            val profile = profileDeferred.await()
            val myMemberships = membershipsDeferred.await()
            val activeMembership = myMemberships.firstOrNull { it.status == "ACTIVE" }
            val hasPendingJoin = activeMembership == null &&
                myMemberships.any { it.status == "PENDING_APPROVAL" }
            val activeGroupId = activeMembership?.groupId

            // Wave 2: Group-scoped fetches in parallel (strictly only when APPROVED ACTIVE member)
            val groupDeferred = async {
                activeGroupId?.let { gid ->
                    activeClient.from("groups")
                        .select { filter { eq("id", gid) } }
                        .decodeSingleOrNull<RemoteGroupDto>()
                }
            }
            val subTeamsDeferred = async {
                if (activeGroupId != null) {
                    activeClient.from("sub_teams")
                        .select { filter { eq("group_id", activeGroupId) } }
                        .decodeList<RemoteSubTeamDto>()
                } else emptyList()
            }
            val membersDeferred = async {
                if (activeGroupId != null) {
                    activeClient.from("group_members")
                        .select { filter { eq("group_id", activeGroupId) } }
                        .decodeList<RemoteGroupMemberDto>()
                } else emptyList()
            }
            val overridesDeferred = async {
                if (activeGroupId != null) {
                    suspendSafeCatching {
                        activeClient.from("member_feature_overrides")
                            .select()
                            .decodeList<RemoteFeatureOverrideDto>()
                    }.getOrDefault(emptyList())
                } else emptyList()
            }
            val deletionsDeferred = async {
                if (profile?.isSuperAdmin == true) {
                    activeClient.from("deletion_requests")
                        .select()
                        .decodeList<RemoteDeletionRequestDto>()
                } else if (activeGroupId != null) {
                    activeClient.from("deletion_requests")
                        .select { filter { eq("group_id", activeGroupId) } }
                        .decodeList<RemoteDeletionRequestDto>()
                } else emptyList()
            }
            val submissionsDeferred = async {
                if (activeGroupId != null) {
                    activeClient.from("weekly_submissions")
                        .select { filter { eq("group_id", activeGroupId) } }
                        .decodeList<RemoteWeeklySubmissionDto>()
                } else emptyList()
            }
            val fundEntriesDeferred = async {
                if (activeMembership != null) {
                    suspendSafeCatching {
                        activeClient.from("monthly_fund_entries")
                            .select { filter { eq("group_member_id", activeMembership.id) } }
                            .decodeList<RemoteMonthlyFundEntryDto>()
                    }.getOrDefault(emptyList())
                } else emptyList()
            }
            val sadaqahDeferred = async {
                if (activeGroupId != null) {
                    suspendSafeCatching {
                        activeClient.from("sadaqah_disbursements")
                            .select { filter { eq("group_id", activeGroupId) } }
                            .decodeList<RemoteSadaqahDisbursementDto>()
                    }.getOrDefault(emptyList())
                } else emptyList()
            }
            val incomingInvDeferred = async {
                suspendSafeCatching {
                    activeClient.from("group_invitations")
                        .select {
                            filter {
                                eq("invited_user_id", userId)
                                eq("status", "PENDING")
                            }
                        }
                        .decodeList<RemoteGroupInvitationDto>()
                }.getOrDefault(emptyList())
            }
            val sentInvDeferred = async {
                if (activeGroupId != null) {
                    suspendSafeCatching {
                        activeClient.from("group_invitations")
                            .select {
                                filter {
                                    eq("group_id", activeGroupId)
                                    eq("status", "PENDING")
                                }
                            }
                            .decodeList<RemoteGroupInvitationDto>()
                    }.getOrDefault(emptyList())
                } else emptyList()
            }

            val group = groupDeferred.await()
            PulledCloudSnapshot(
                profile = profile,
                group = group,
                hasPendingJoinMembership = hasPendingJoin,
                subTeams = if (group != null) subTeamsDeferred.await() else emptyList(),
                members = if (group != null) membersDeferred.await() else emptyList(),
                featureOverrides = if (group != null) overridesDeferred.await() else emptyList(),
                myGoals = goalsDeferred.await(),
                myProgressLogs = logsDeferred.await(),
                myScheduleSlots = slotsDeferred.await(),
                myHabits = habitsDeferred.await(),
                myDailyTasks = tasksDeferred.await(),
                myTimeLogs = timeLogsDeferred.await(),
                myPrivateFinance = financeDeferred.await(),
                deletionRequests = deletionsDeferred.await(),
                weeklySubmissions = if (group != null) submissionsDeferred.await() else emptyList(),
                myFundEntries = if (group != null) fundEntriesDeferred.await() else emptyList(),
                sadaqahDisbursements = if (group != null) sadaqahDeferred.await() else emptyList(),
                incomingInvitations = incomingInvDeferred.await(),
                sentInvitations = if (group != null) sentInvDeferred.await() else emptyList()
            )
        }
    }

    /**
     * Strictly enforced by RLS: ONLY Group Managers of the member's group (or Super Admin)
     * receive rows here; regular peers get 0 rows. Personal To-Dos are NEVER fetched!
     * Also fetches `daily_progress_logs` so Manager sees true rolled-up Goal progress (not 0%).
     */
    suspend fun fetchMemberIncomeIfAllowed(targetUserId: String): Long? {
        val activeClient = client ?: return null
        if (!isValidUuid(targetUserId)) return null
        return suspendSafeCatching {
            activeClient.from("member_private_finances")
                .select { filter { eq("user_id", targetUserId) } }
                .decodeSingleOrNull<RemotePrivateFinanceDto>()
                ?.monthlyIncomeBdt
                ?.toLong()
        }.getOrNull()
    }

    suspend fun fetchMemberGoalsAndHabitsForManager(
        targetUserId: String
    ): Result<Triple<List<RemoteGoalDto>, List<RemoteHabitDto>, List<RemoteDailyProgressLogDto>>> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(Triple(emptyList(), emptyList(), emptyList()))
        coroutineScope {
            val goalsD = async {
                activeClient.from("goals")
                    .select { filter { eq("user_id", targetUserId) } }
                    .decodeList<RemoteGoalDto>()
            }
            val habitsD = async {
                activeClient.from("habits")
                    .select { filter { eq("user_id", targetUserId) } }
                    .decodeList<RemoteHabitDto>()
            }
            val logsD = async {
                suspendSafeCatching {
                    activeClient.from("daily_progress_logs")
                        .select { filter { eq("user_id", targetUserId) } }
                        .decodeList<RemoteDailyProgressLogDto>()
                }.getOrDefault(emptyList())
            }
            Triple(goalsD.await(), habitsD.await(), logsD.await())
        }
    }

    suspend fun fetchAllGroupsForSuperAdmin(): Result<List<Pair<RemoteGroupDto, List<RemoteGroupMemberDto>>>> =
        suspendSafeCatching {
            val activeClient = client ?: return Result.success(emptyList())
            coroutineScope {
                val groupsD = async { activeClient.from("groups").select().decodeList<RemoteGroupDto>() }
                val membersD = async { activeClient.from("group_members").select().decodeList<RemoteGroupMemberDto>() }
                val byGroup = membersD.await().groupBy { it.groupId }
                groupsD.await().map { g -> g to byGroup[g.id].orEmpty() }
            }
        }

    suspend fun fetchLatestActiveAppRelease(): Result<RemoteAppReleaseDto?> = suspendSafeCatching {
        val activeClient = client ?: return Result.success(null)
        activeClient.from("app_releases")
            .select {
                filter { eq("is_active", true) }
            }
            .decodeList<RemoteAppReleaseDto>()
            .maxByOrNull { it.versionCode }
    }

    suspend fun publishAppRelease(release: AppReleaseInfo): Result<Unit> = suspendSafeCatching {
        val activeClient = client ?: return Result.failure(IllegalStateException("Supabase not configured"))
        val actorId = activeClient.auth.currentUserOrNull()?.id
        activeClient.from("app_releases").upsert(
            value = buildJsonObject {
                put("version_code", release.versionCode)
                put("version_name", release.versionName.trim())
                put("changelog_bn", release.changelogBn.trim())
                put("changelog_en", release.changelogEn.trim())
                put("download_url", release.downloadUrl.trim())
                if (release.fileSizeMb != null && release.fileSizeMb!! > 0.0) {
                    put("file_size_mb", release.fileSizeMb)
                } else {
                    put("file_size_mb", JsonNull)
                }
                val cleanSha = release.sha256Checksum?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                if (cleanSha != null) put("sha256_checksum", cleanSha) else put("sha256_checksum", JsonNull)
                put("is_mandatory", release.isMandatory)
                put("min_supported_version_code", release.minSupportedVersionCode.coerceAtLeast(1))
                put("is_active", true)
                if (!actorId.isNullOrBlank()) put("published_by", actorId)
            }
        ) {
            onConflict = "version_code"
        }
    }

    private fun isValidUuid(value: String): Boolean =
        runCatching { java.util.UUID.fromString(value) }.isSuccess
}
