package com.accountabilityos.app.core.strings

import androidx.compose.runtime.staticCompositionLocalOf
import com.accountabilityos.domain.model.AppLanguage

data class AppStrings(
    val language: AppLanguage,
    // Bottom Navigation
    val navToday: String,
    val navGoals: String,
    val navHabits: String,
    val navGroup: String,
    val navFund: String,

    // Onboarding & Covenant
    val appTitle: String,
    val covenantHeader: String,
    val covenantSubtitle: String,
    val covenantRules: List<String>,
    val nameLabel: String,
    val emailLabel: String,
    val monthlyIncomeLabel: String,
    val monthlyIncomePrivacyHint: String,
    val acceptCovenantCheckbox: String,
    val enterAppCta: String,

    // Today Screen
    val greetingPrefix: String,
    val monthlyScoreTitle: String,
    val personalFundSafeBadge: String,
    val sadaqahRiskBadge: String,
    val todaysLinkedTodosTitle: String,
    val addDailyTaskBtn: String,
    val dailyMustDoHabitsTitle: String,
    val shareTodayUpdateCta: String,

    // Goals Screen
    val goalHierarchyTitle: String,
    val newSmartGoalBtn: String,
    val weeklyCheckpointsLabel: String,
    val protectsPrimaryNote: String,

    // Habits Screen
    val habitTrackerTitle: String,
    val habitTrackerSubtitle: String,
    val weeklyConsistencyLabel: String,
    val addHabitBtn: String,

    // Group & Squad Screen
    val managerButtonLabel: String,
    val monthlyCaptainPrefix: String,
    val tabDailyUpdates: String,
    val tabWeeklySubmit: String,
    val tabLeaderboard: String,
    val submitWeeklyReviewCta: String,
    val encourageBtn: String,
    val captainVerifyBtn: String,

    // Manager Console
    val managerConsoleTitle: String,
    val addMemberAction: String,
    val rotateCaptainAction: String,
    val groupMembersSection: String,
    val featureUnlocksSection: String,
    val featureUnlocksSubtitle: String,
    val monthlyResultReleaseTitle: String,
    val monthlyResultReleaseSubtitle: String,
    val publishResultsCta: String,

    // Fund & Sadaqah Screen
    val fundScreenTitle: String,
    val personalVaultTitle: String,
    val personalVaultSubtitle: String,
    val sadaqahPoolTitle: String,
    val sadaqahPoolSubtitle: String,
    val sixMonthLedgerTitle: String,
    val sadaqahCreditTitle: String,
    val verifiedReceiptLabel: String
) {
    val isBangla: Boolean get() = language == AppLanguage.BANGLA

    companion object {
        fun forLanguage(language: AppLanguage): AppStrings = when (language) {
            AppLanguage.BANGLA -> BANGLA
            AppLanguage.ENGLISH -> ENGLISH
        }

        val BANGLA = AppStrings(
            language = AppLanguage.BANGLA,
            navToday = "আজকে",
            navGoals = "গোল",
            navHabits = "অভ্যাস",
            navGroup = "গ্রুপ",
            navFund = "ফান্ড",
            appTitle = "Accountability OS",
            covenantHeader = "অঙ্গীকারনামা ও সিস্টেম শর্তাবলি",
            covenantSubtitle = "গ্রুপে যুক্ত হওয়ার আগে নিচের নিয়মগুলো মনোযোগ দিয়ে পড়ুন এবং সম্মতি দিন:",
            covenantRules = listOf(
                "১. ৬ মাসের গোলকে ৩ মাস → ১ মাস → সাপ্তাহিক চেকপয়েন্ট → দৈনিক To-Do-তে ভাগ করে কাজ করতে হবে।",
                "২. প্রথম মাসে আয়ের ১০% এবং পরবর্তী সফল মাসগুলোতে (≥৮০% To-Do সম্পন্ন) ৫% করে Personal Fund-এ জমা থাকবে।",
                "৩. কোনো মাসে ৮০%-এর কম To-Do সম্পন্ন হলে ওই মাসের ১০% সাদাকা ফান্ডে চলে যাবে (আগের সফল মাসের টাকা অক্ষত থাকবে)।",
                "৪. ওই মাসের সাদাকার সওয়াবের অংশীদার হবেন শুধুমাত্র যারা ≥৮০% To-Do সম্পন্ন করেছেন।",
                "৫. ৬ মাস পূর্ণ হলে জমাকৃত Personal Fund ফেরত পাওয়া যাবে; যৌক্তিক কারণ ছাড়া মাঝপথে ছেড়ে দিলে সম্পূর্ণ অর্থ সাদাকা ফান্ডে যাবে।"
            ),
            nameLabel = "আপনার পূর্ণ নাম",
            emailLabel = "ইমেইল ঠিকানা",
            monthlyIncomeLabel = "মাসিক আয় (৳ — সম্পূর্ণ গোপন থাকবে)",
            monthlyIncomePrivacyHint = "আপনার আয়ের তথ্য অন্য কোনো সদস্য দেখতে পাবে না (RLS সুরক্ষিত)।",
            acceptCovenantCheckbox = "আমি উপরের সকল অপরিবর্তনীয় শর্ত পড়েছি এবং পূর্ণ সম্মতি দিচ্ছি।",
            enterAppCta = "অঙ্গীকার নিশ্চিত করে শুরু করুন",
            greetingPrefix = "আসসালামু আলাইকুম",
            monthlyScoreTitle = "মাসিক স্কোর",
            personalFundSafeBadge = "Personal Fund নিরাপদ (≥৮০%)",
            sadaqahRiskBadge = "৮০%-এর নিচে • সাদাকা সতর্কতা",
            todaysLinkedTodosTitle = "আজকের Linked To-Do তালিকা",
            addDailyTaskBtn = "+ টাস্ক যোগ",
            dailyMustDoHabitsTitle = "দৈনিক অভ্যাস (Must Do)",
            shareTodayUpdateCta = "টিমে আজকের To-Do আপডেট শেয়ার করুন",
            goalHierarchyTitle = "Goal Hierarchy",
            newSmartGoalBtn = "+ নতুন SMART গোল",
            weeklyCheckpointsLabel = "সাপ্তাহিক চেকপয়েন্টসমূহ",
            protectsPrimaryNote = "Primary Goal অক্ষুণ্ণ রেখে",
            habitTrackerTitle = "Habit Tracker",
            habitTrackerSubtitle = "Goal থেকে আলাদা • নিয়মিত ধারাবাহিকতা",
            weeklyConsistencyLabel = "এই সপ্তাহের ধারাবাহিকতা",
            addHabitBtn = "+ অভ্যাস",
            managerButtonLabel = "ম্যানেজার",
            monthlyCaptainPrefix = "মাসিক ক্যাপ্টেন",
            tabDailyUpdates = "দৈনিক আপডেট",
            tabWeeklySubmit = "সাপ্তাহিক সাবমিট",
            tabLeaderboard = "লিডারবোর্ড",
            submitWeeklyReviewCta = "আমার সাপ্তাহিক আপডেট জমা দিন",
            encourageBtn = "উৎসাহ দিন",
            captainVerifyBtn = "ভেরিফাই (ক্যাপ্টেন)",
            managerConsoleTitle = "ম্যানেজার কনসোল",
            addMemberAction = "+ সদস্য যোগ করুন",
            rotateCaptainAction = "ক্যাপ্টেন পরিবর্তন",
            groupMembersSection = "গ্রুপের সদস্যবৃন্দ",
            featureUnlocksSection = "ফিচার আনলক ও নিয়ন্ত্রণ",
            featureUnlocksSubtitle = "গ্রুপ এবং সদস্যদের জন্য ফিচার আনলক বা লক করুন",
            monthlyResultReleaseTitle = "মাসিক ফলাফল প্রকাশ (১০ তারিখের মধ্যে)",
            monthlyResultReleaseSubtitle = "পরবর্তী মাসের ১০ তারিখের মধ্যে To-Do ও সাদাকা ফলাফল প্রকাশ",
            publishResultsCta = "ফলাফল যাচাই ও প্রকাশ করুন",
            fundScreenTitle = "Accountability ফান্ড",
            personalVaultTitle = "Personal Vault",
            personalVaultSubtitle = "৬ মাস শেষে ফেরতযোগ্য • সুরক্ষিত",
            sadaqahPoolTitle = "সাদাকা ফান্ড (চলতি)",
            sadaqahPoolSubtitle = "<৮০% সদস্যদের ১০% জমা থেকে",
            sixMonthLedgerTitle = "৬-মাসের অ্যাকাউন্ট্যাবিলিটি লেজার",
            sadaqahCreditTitle = "সাদাকায়ে জারিয়া সওয়াবের অংশীদার (≥৮০%)",
            verifiedReceiptLabel = "ভেরিফায়েড রিসিট ✓"
        )

        val ENGLISH = AppStrings(
            language = AppLanguage.ENGLISH,
            navToday = "Today",
            navGoals = "Goals",
            navHabits = "Habits",
            navGroup = "Group",
            navFund = "Fund",
            appTitle = "Accountability OS",
            covenantHeader = "Accountability Covenant & Terms",
            covenantSubtitle = "Review and accept all non-negotiable group accountability rules before joining:",
            covenantRules = listOf(
                "1. Break down 6-Month Goals into Quarterly → Monthly → Weekly Checkpoints → Linked Daily To-Dos.",
                "2. Pledge 10% of income in Month 1, and 5% in subsequent successful months (≥80% completion) to your Personal Fund.",
                "3. Scoring below 80% in a month routes 10% for that month to the Sadaqah Fund (previous Personal Fund stays intact).",
                "4. Monthly Sadaqah is donated on behalf of active members who achieved ≥80% completion.",
                "5. Complete the 6-month cycle to receive 100% of your Personal Fund back; unjustified early exit forfeits it to Sadaqah."
            ),
            nameLabel = "Full Name",
            emailLabel = "Email Address",
            monthlyIncomeLabel = "Monthly Income (৳ — Strictly Private)",
            monthlyIncomePrivacyHint = "Protected by PostgreSQL RLS — never visible to other members.",
            acceptCovenantCheckbox = "I have read and unconditionally agree to all system rules.",
            enterAppCta = "Accept Covenant & Continue",
            greetingPrefix = "Assalamu Alaikum",
            monthlyScoreTitle = "Monthly Score",
            personalFundSafeBadge = "Personal Fund Safe (≥80%)",
            sadaqahRiskBadge = "Below 80% • Sadaqah Alert",
            todaysLinkedTodosTitle = "Today's Linked To-Dos",
            addDailyTaskBtn = "+ Add Task",
            dailyMustDoHabitsTitle = "Daily Habits (Must Do)",
            shareTodayUpdateCta = "Share Today's Update with Team",
            goalHierarchyTitle = "Goal Hierarchy",
            newSmartGoalBtn = "+ New SMART Goal",
            weeklyCheckpointsLabel = "Weekly Checkpoints",
            protectsPrimaryNote = "Protects Primary Goal",
            habitTrackerTitle = "Habit Tracker",
            habitTrackerSubtitle = "Separate from Goals • Consistency First",
            weeklyConsistencyLabel = "This Week Consistency",
            addHabitBtn = "+ Add Habit",
            managerButtonLabel = "Manager",
            monthlyCaptainPrefix = "Monthly Captain",
            tabDailyUpdates = "Daily Updates",
            tabWeeklySubmit = "Weekly Submit",
            tabLeaderboard = "Leaderboard",
            submitWeeklyReviewCta = "Submit My Weekly Review",
            encourageBtn = "Encourage",
            captainVerifyBtn = "Verify (Captain)",
            managerConsoleTitle = "Manager Console",
            addMemberAction = "+ Add Member",
            rotateCaptainAction = "Rotate Captain",
            groupMembersSection = "Group Members",
            featureUnlocksSection = "Feature Unlocks & Controls",
            featureUnlocksSubtitle = "Manage features unlocked for group & individual members",
            monthlyResultReleaseTitle = "Monthly Result Release (By 10th)",
            monthlyResultReleaseSubtitle = "Publish previous month completion & Sadaqah allocation",
            publishResultsCta = "Review & Publish Results",
            fundScreenTitle = "Accountability Fund",
            personalVaultTitle = "Personal Vault",
            personalVaultSubtitle = "Refundable after 6 mos • Intact",
            sadaqahPoolTitle = "Sadaqah Pool",
            sadaqahPoolSubtitle = "From <80% monthly pledges",
            sixMonthLedgerTitle = "6-Month Accountability Ledger",
            sadaqahCreditTitle = "Sadaqah Credit (Achievers ≥80%)",
            verifiedReceiptLabel = "Verified Receipt ✓"
        )
    }
}

val LocalAppStrings = staticCompositionLocalOf { AppStrings.BANGLA }
