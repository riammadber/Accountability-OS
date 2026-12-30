package com.accountabilityos.domain.model

enum class AppLanguage(val code: String, val displayName: String) {
    BANGLA("bn", "বাংলা"),
    ENGLISH("en", "English");

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: BANGLA
    }
}

enum class LifePriority(
    val emoji: String,
    val titleBn: String,
    val titleEn: String,
    val subFocus: String = ""
) {
    SPIRITUAL("🕌", "আধ্যাত্মিকতা", "Spiritual"),
    CAREER_PROFESSIONAL("💼", "ক্যারিয়ার ও পেশা", "Career & Professional"),
    FINANCIAL("💰", "আর্থিক", "Financial"),
    ACADEMIC_JOB("🎓", "একাডেমিক / জব", "Academic / Job"),
    SELF_GROWTH("📈", "আত্ম-উন্নয়ন", "Self Growth"),
    HEALTH("💪", "স্বাস্থ্য", "Health"),
    PERSONAL_GOALS(
        emoji = "🤲",
        titleBn = "ব্যক্তিগত লক্ষ্য",
        titleEn = "Personal Goals",
        subFocus = "Personal Fulfilment, Relationship, Contribute to Ummah"
    );

    companion object {
        fun fromStored(raw: String): LifePriority = when (raw.trim().uppercase()) {
            "SPIRITUAL", "SPIRITUALITY" -> SPIRITUAL
            "CAREER_PROFESSIONAL" -> CAREER_PROFESSIONAL
            "FINANCIAL", "FINANCE" -> FINANCIAL
            "ACADEMIC_JOB", "ACADEMIC_SKILL_CAREER" -> ACADEMIC_JOB
            "SELF_GROWTH", "PERSONAL_DEVELOPMENT" -> SELF_GROWTH
            "HEALTH", "HEALTH_WELLBEING" -> HEALTH
            "PERSONAL_GOALS", "RELATIONSHIP" -> PERSONAL_GOALS
            else -> SPIRITUAL
        }
    }
}

enum class GoalHorizon(
    val orderIndex: Int,
    val titleBn: String,
    val titleEn: String
) {
    ONE_YEAR(0, "১ বছর", "1-Year"),
    SIX_MONTH(1, "৬ মাস", "6-Month"),
    QUARTERLY(2, "কোয়ার্টার", "Quarter"),
    MONTHLY(3, "মাসিক", "Month"),
    WEEKLY(4, "সাপ্তাহিক", "Week")
}

enum class GoalPriorityRank(
    val titleBn: String,
    val titleEn: String,
    val weightPercent: Int
) {
    PRIMARY_MUST_DO("১ম প্রাধান্য • Must Do", "1st Priority • Must Do", 70),
    SECONDARY_IMPORTANT("২য় প্রাধান্য • Important", "2nd Priority • Important", 30)
}

enum class GoalCreationScope {
    FULL_CASCADE,
    QUARTERLY_ONLY,
    WEEKLY_ONLY,
    MONTHLY_ONLY
}

enum class HabitMeasurementMode(val titleBn: String, val titleEn: String) {
    CHECKBOX("সাধারণ টিক (হ্যাঁ/না)", "Simple Check (Yes/No)"),
    MEASURABLE("সংখ্যাভিত্তিক (গোলের মতো)", "Measurable (Like Goals)")
}

enum class HabitTier(
    val maxRecommended: Int,
    val weightPercent: Int,
    val titleBn: String,
    val titleEn: String,
    val subtitleBn: String,
    val subtitleEn: String
) {
    FIRST_MUST_DO(
        maxRecommended = 3,
        weightPercent = 50,
        titleBn = "১ম প্রাধান্য — Must Do",
        titleEn = "1st Priority — Must Do",
        subtitleBn = "১–৩টি বাধ্যতামূলক অভ্যাস (৫০%)",
        subtitleEn = "1–3 mandatory habits (50%)"
    ),
    SECOND_IMPORTANT(
        maxRecommended = 3,
        weightPercent = 40,
        titleBn = "২য় প্রাধান্য — Important",
        titleEn = "2nd Priority — Important",
        subtitleBn = "১–৩টি গুরুত্বপূর্ণ অভ্যাস (৪০%)",
        subtitleEn = "1–3 important habits (40%)"
    ),
    THIRD_GOOD_TO_DO(
        maxRecommended = 3,
        weightPercent = 10,
        titleBn = "৩য় প্রাধান্য — Good to Do",
        titleEn = "3rd Priority — Good to Do",
        subtitleBn = "১–৩টি সহায়ক অভ্যাস (১০%)",
        subtitleEn = "1–3 good-to-do habits (10%)"
    )
}

enum class MemberRole(val titleBn: String, val titleEn: String) {
    MANAGER("ম্যানেজার (Admin)", "Manager (Admin)"),
    CAPTAIN("মাসিক ক্যাপ্টেন", "Monthly Captain"),
    MEMBER("সদস্য (Partner)", "Accountability Partner")
}

enum class MemberStatus {
    PENDING_APPROVAL,
    ACTIVE,
    REJECTED,
    EXITED_VALID_REASON,
    DROPPED_OUT_FORFEITED
}

enum class UnlockableFeature(
    val titleBn: String,
    val titleEn: String,
    val descriptionBn: String,
    val descriptionEn: String,
    val defaultEnabled: Boolean
) {
    ADVANCED_6M_HIERARCHY(
        titleBn = "৬-মাসের পূর্ণাঙ্গ Goal Hierarchy",
        titleEn = "Advanced 6-Month Hierarchy",
        descriptionBn = "৬ মাস → কোয়ার্টার → মাস → সপ্তাহ ব্রেকডাউন প্ল্যানার",
        descriptionEn = "Full 6M → Quarter → Month → Week cascade planner",
        defaultEnabled = true
    ),
    FINANCIAL_VAULT_SADAQAH(
        titleBn = "Personal Fund ও Sadaqah লেজার",
        titleEn = "Financial Pledge & Sadaqah Vault",
        descriptionBn = "১০%/৫% মাসিক অঙ্গীকার এবং সাদাকা ফান্ড ট্র্যাকার",
        descriptionEn = "10%/5% monthly pledge & Sadaqah Jariyah ledger",
        defaultEnabled = true
    ),
    HABIT_3_TIER_TRACKER(
        titleBn = "৩-স্তরের Habit Tracker",
        titleEn = "3-Tier Habit Tracker",
        descriptionBn = "Must Do, Important ও Good to Do অভ্যাস ট্র্যাকিং",
        descriptionEn = "Separate 3-priority habit consistency tracker",
        defaultEnabled = true
    ),
    WEEKLY_REVIEW_GATE(
        titleBn = "সাপ্তাহিক আপডেট গেট (৭-দিন লক)",
        titleEn = "Weekly Review Gate (7-Day Lock)",
        descriptionBn = "প্রতি ৭ দিন পর বাধ্যতামূলক সাপ্তাহিক সাবমিশন রিমাইন্ডার",
        descriptionEn = "Mandatory 7-day structured weekly check-in gate",
        defaultEnabled = true
    ),
    PEER_EVIDENCE_UPLOAD(
        titleBn = "কাজের প্রমাণ / রিসিট আপলোড",
        titleEn = "Peer Audit & Evidence Upload",
        descriptionBn = "টাস্ক ও সাদাকা জমার ছবি বা রিসিট যুক্ত করার সুবিধা",
        descriptionEn = "Attach task proof screenshots & charity receipts",
        defaultEnabled = false
    ),
    CUSTOM_GOAL_TEMPLATES(
        titleBn = "কাস্টম টেমপ্লেট ও রিপোর্ট এক্সপোর্ট",
        titleEn = "Custom Templates & Report Export",
        descriptionBn = "এক্সেল/শেয়ারেবল মাসিক সামারি রিপোর্ট তৈরি",
        descriptionEn = "Generate shareable monthly summary reports",
        defaultEnabled = false
    ),
    SELF_EDIT_DELETE_GOALS_HABITS(
        titleBn = "নিজে গোল ও অভ্যাস এডিট/ডিলিট",
        titleEn = "Self Edit & Delete Goals/Habits",
        descriptionBn = "চালু থাকলে সদস্য নিজেই গোল/অভ্যাস এডিট ও ডিলিট করতে পারবে; বন্ধ থাকলে ম্যানেজারের অনুমোদন লাগবে",
        descriptionEn = "When ON, members can edit & delete own goals/habits; when OFF, Manager approval is required",
        defaultEnabled = true
    ),
    PEER_PROGRESS_VISIBILITY(
        titleBn = "সবার গোল ও অভ্যাস দেখা (ম্যানেজার সহ)",
        titleEn = "Shared Goals & Habits (Incl. Manager)",
        descriptionBn = "চালু করলে সবাই (ম্যানেজার সহ) একে অপরের বর্তমান গোল ও অভ্যাস দেখতে পারবে এবং ম্যানেজার পূর্বের গোল (History) ও Undo অনুরোধ করতে পারবে। বন্ধ থাকলে কেউ কারোর গোল দেখতে পারবে না।",
        descriptionEn = "When ON, everyone (incl. Manager) sees active goals & habits, plus Managers can review deleted History & send Undo requests. When OFF, nobody sees anyone else's goals.",
        defaultEnabled = false
    ),
    INCOME_VISIBILITY(
        titleBn = "সবার মাসিক আয় দেখা (রিয়েল-টাইম)",
        titleEn = "Shared Monthly Income (Real-Time)",
        descriptionBn = "চালু করলে গ্রুপের সবাই (ম্যানেজার সহ) একে অপরের বর্তমান মাসিক আয় দেখতে পারবে। বন্ধ থাকলে কেউ কারোর আয় দেখতে পারবে না।",
        descriptionEn = "When ON, everyone in the group (incl. Manager) sees each other's current monthly income. When OFF, income is completely private.",
        defaultEnabled = false
    )
}

enum class FundDestination(val titleBn: String, val titleEn: String) {
    PERSONAL_FUND("Personal Fund", "Personal Fund"),
    SADAQAH_FUND("সাদাকা ফান্ড", "Sadaqah Fund")
}

enum class RoutineDay(
    val orderIndex: Int,
    val shortBn: String,
    val shortEn: String,
    val fullBn: String,
    val fullEn: String,
    val isoDayOfWeekValue: Int // java.time.DayOfWeek: MON=1 .. SUN=7
) {
    SATURDAY(0, "শনি", "Sat", "শনিবার", "Saturday", 6),
    SUNDAY(1, "রবি", "Sun", "রবিবার", "Sunday", 7),
    MONDAY(2, "সোম", "Mon", "সোমবার", "Monday", 1),
    TUESDAY(3, "মঙ্গল", "Tue", "মঙ্গলবার", "Tuesday", 2),
    WEDNESDAY(4, "বুধ", "Wed", "বুধবার", "Wednesday", 3),
    THURSDAY(5, "বৃহঃ", "Thu", "বৃহস্পতিবার", "Thursday", 4),
    FRIDAY(6, "শুক্র", "Fri", "শুক্রবার", "Friday", 5);

    companion object {
        fun fromIsoDayOfWeek(isoValue: Int): RoutineDay =
            entries.firstOrNull { it.isoDayOfWeekValue == isoValue } ?: SATURDAY
    }
}

enum class ScheduleSlotType(
    val titleBn: String,
    val titleEn: String
) {
    FIXED_TIME("নির্দিষ্ট সময়", "Fixed Time"),
    ANYTIME_FLEXIBLE("যে কোনো সময় (Anytime)", "Anytime / Flexible"),
    CONDITIONAL_OR_GAP("পরীক্ষা / গ্যাপ মেকআপ", "Conditional / Gap")
}

enum class GoalUnitPreset(
    val unitBn: String,
    val unitEn: String
) {
    ITEM("টি", "Items"),
    WAQT("ওয়াক্ত", "Waqt"),
    PAGE("পৃষ্ঠা", "Pages"),
    MINUTE("মিনিট", "Minutes"),
    HOUR("ঘণ্টা", "Hours"),
    SESSION("ক্লাস/সেশন", "Sessions"),
    CHAPTER("চ্যাপ্টার", "Chapters"),
    PROBLEM("প্রবলেম", "Problems"),
    SUBSCRIBER_FOLLOWER("ফলোয়ার/সাবস্ক্রাইবার", "Followers")
}

enum class DeletionTargetType(
    val titleBn: String,
    val titleEn: String
) {
    GOAL("গোল", "Goal"),
    HABIT("অভ্যাস", "Habit")
}

enum class DeletionRequestStatus(
    val titleBn: String,
    val titleEn: String
) {
    PENDING("অনুমতির অপেক্ষায়", "Pending Approval"),
    APPROVED("অনুমোদিত", "Approved"),
    REJECTED("প্রত্যাখ্যাত", "Rejected")
}
