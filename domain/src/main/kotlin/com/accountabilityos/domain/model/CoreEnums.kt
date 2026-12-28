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
    val titleEn: String
) {
    SPIRITUALITY("🕌", "আধ্যাত্মিকতা (Spirituality)", "Spirituality"),
    RELATIONSHIP("❤️", "সম্পর্ক (Relationship)", "Relationship"),
    FINANCE("💰", "আর্থিক (Finance)", "Finance"),
    HEALTH_WELLBEING("🧘", "স্বাস্থ্য ও সুস্থতা", "Health & Wellbeing"),
    ACADEMIC_SKILL_CAREER("📚", "একাডেমিক / স্কিল / ক্যারিয়ার", "Academic / Skill / Career"),
    PERSONAL_DEVELOPMENT("🌱", "ব্যক্তিগত উন্নয়ন", "Personal Development")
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
    val titleEn: String
) {
    PRIMARY_MUST_DO("১ম প্রাধান্য • Must Do", "1st Priority • Must Do"),
    SECONDARY_IMPORTANT("২য় প্রাধান্য • Important", "2nd Priority • Important")
}

enum class HabitTier(
    val maxRecommended: Int?,
    val titleBn: String,
    val titleEn: String,
    val subtitleBn: String,
    val subtitleEn: String
) {
    FIRST_MUST_DO(
        maxRecommended = 3,
        titleBn = "১ম প্রাধান্য — Must Do",
        titleEn = "1st Priority — Must Do",
        subtitleBn = "১–৩টি বাধ্যতামূলক নিয়মিত অভ্যাস",
        subtitleEn = "1–3 mandatory daily/weekly habits"
    ),
    SECOND_IMPORTANT(
        maxRecommended = 3,
        titleBn = "২য় প্রাধান্য — Important",
        titleEn = "2nd Priority — Important",
        subtitleBn = "১–৩টি গুরুত্বপূর্ণ অভ্যাস",
        subtitleEn = "1–3 important habits to maintain"
    ),
    THIRD_GOOD_TO_DO(
        maxRecommended = null,
        titleBn = "৩য় প্রাধান্য — Good to Do",
        titleEn = "3rd Priority — Good to Do",
        subtitleBn = "সময় থাকলে করণীয় (আলসেমিতে বাদ নয়)",
        subtitleEn = "When time allows (never skip out of laziness)"
    )
}

enum class MemberRole(val titleBn: String, val titleEn: String) {
    MANAGER("ম্যানেজার (Admin)", "Manager (Admin)"),
    CAPTAIN("মাসিক ক্যাপ্টেন", "Monthly Captain"),
    MEMBER("সদস্য (Partner)", "Accountability Partner")
}

enum class MemberStatus {
    ACTIVE,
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
    SUBSCRIBER_FOLLOWER("ফলোয়ার/সাবস্ক্রাইবার", "Followers"),
    CHAPTER("চ্যাপ্টার", "Chapters"),
    HOUR("ঘণ্টা", "Hours"),
    SESSION("ক্লাস/সেশন", "Sessions"),
    PROBLEM("প্রবলেম", "Problems"),
    PAGE("পৃষ্ঠা", "Pages")
}
