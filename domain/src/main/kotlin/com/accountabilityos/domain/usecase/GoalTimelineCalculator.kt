package com.accountabilityos.domain.usecase

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class GoalCascadeDates(
    val startDateIso: String,
    val weeklyStartDateIso: String,
    val weeklyDueDateIso: String,
    val monthlyDueDateIso: String,
    val quarterlyDueDateIso: String,
    val sixMonthDueDateIso: String,
    val initialWeekPeriodLabelBn: String,
    val initialWeekPeriodLabelEn: String,
    val isStartingInBuffer: Boolean = false
)

data class WeekDaySlot(
    val dayNumberInWeek: Int, // 1..7 (or 1..3 in end-of-month buffer)
    val dateIso: String,
    val shortDayBn: String,
    val fullDayBn: String,
    val shortDayEn: String,
    val dayOfMonthBn: String,
    val dayOfMonthEn: String,
    val isToday: Boolean,
    val isBufferDay: Boolean = false
)

data class ActiveWeekTimeline(
    val startDateIso: String,
    val overallWeekNumber: Int,
    val monthCycleNumber: Int,
    val weekInMonth: Int, // 1..4 for calendar weeks (1-7, 8-14, 15-21, 22-28); 5 for end-of-month buffer (29-31)
    val dayInWeek: Int,
    val daysRemainingInclusive: Int,
    val weekStartIso: String,
    val weekEndIso: String,
    val weekTitleBn: String,
    val weekTitleEn: String,
    val compactHeaderBn: String,
    val compactHeaderEn: String,
    val days: List<WeekDaySlot>,
    val isBufferPeriod: Boolean = false,
    val bufferDaysCount: Int = 0,
    val calendarMonthKey: String = "",
    val monthNameBn: String = "",
    val monthNameEn: String = ""
)

/**
 * Calendar Month + End-of-Month Buffer/Review Days Timeline Engine (B-07):
 * - Every month follows the real calendar month (28, 29, 30, or 31 days).
 * - Days 1..7   -> Week 1
 * - Days 8..14  -> Week 2
 * - Days 15..21 -> Week 3
 * - Days 22..28 -> Week 4
 * - Days 29..endOfMonth -> Buffer / Catch-up / Review Days (0..3 days) that add directly to the Monthly goal.
 */
class GoalTimelineCalculator {

    fun computeCascadeDates(
        startDateIso: String = LocalDate.now().toString()
    ): GoalCascadeDates {
        val start = parseOrToday(startDateIso)
        val timeline = computeActiveWeekTimeline(startDateIso = start.toString(), todayIso = start.toString())

        // Exact inclusive rolling horizons from the chosen start date:
        // - Start 2026-12-01 -> 1M: 2026-12-31, 3M: 2027-02-28, 6M: 2027-05-31
        // - Start 2026-12-12 -> 1M: 2027-01-11, 3M: 2027-03-11, 6M: 2027-06-11
        val monthlyDue = exactInclusiveMonthsEnd(start, 1L)
        val quarterlyDue = exactInclusiveMonthsEnd(start, 3L)
        val sixMonthDue = exactInclusiveMonthsEnd(start, 6L)

        return GoalCascadeDates(
            startDateIso = start.toString(),
            weeklyStartDateIso = timeline.weekStartIso,
            weeklyDueDateIso = timeline.weekEndIso,
            monthlyDueDateIso = monthlyDue.toString(),
            quarterlyDueDateIso = quarterlyDue.toString(),
            sixMonthDueDateIso = sixMonthDue.toString(),
            initialWeekPeriodLabelBn = formatPeriodRangeLabel(timeline, isBangla = true),
            initialWeekPeriodLabelEn = formatPeriodRangeLabel(timeline, isBangla = false),
            isStartingInBuffer = timeline.isBufferPeriod
        )
    }

    private fun exactInclusiveMonthsEnd(start: LocalDate, months: Long): LocalDate {
        val candidate = start.plusMonths(months).minusDays(1L)
        return if (candidate.isBefore(start)) start else candidate
    }

    fun computeActiveWeekTimeline(
        startDateIso: String,
        todayIso: String = LocalDate.now().toString(),
        fallbackPeriodLabel: String = ""
    ): ActiveWeekTimeline {
        val today = parseOrToday(todayIso)
        val todayYm = YearMonth.from(today)
        val effectiveStart = if (startDateIso.isNotBlank()) {
            runCatching { LocalDate.parse(startDateIso) }.getOrDefault(today)
        } else {
            val fallbackWeek = extractWeekNumber(fallbackPeriodLabel)
            if (fallbackWeek != null && fallbackWeek > 1) {
                todayYm.atDay(((fallbackWeek - 1) * 7 + 1).coerceAtMost(28))
            } else {
                todayYm.atDay(1)
            }
        }

        val startYm = YearMonth.from(effectiveStart)
        val monthsElapsed = ChronoUnit.MONTHS.between(startYm, todayYm).coerceAtLeast(0L).toInt()
        val monthCycle = monthsElapsed + 1
        val monthNameBn = BANGLA_MONTHS[todayYm.monthValue - 1]
        val monthNameEn = ENGLISH_SHORT_MONTHS[todayYm.monthValue - 1]
        val calendarMonthKey = todayYm.toString()

        val dayOfMonth = today.dayOfMonth
        if (dayOfMonth >= 29) {
            val bufferStart = todayYm.atDay(29)
            val bufferEnd = todayYm.atEndOfMonth()
            val bufferLen = (bufferEnd.dayOfMonth - 29 + 1).coerceIn(1, 3)
            val dayInBuffer = (dayOfMonth - 29 + 1).coerceIn(1, bufferLen)
            val daysRemaining = (bufferLen - dayInBuffer + 1).coerceIn(1, bufferLen)
            val overallWeek = monthCycle * 4

            val slots = (0 until bufferLen).map { offset ->
                val slotDate = bufferStart.plusDays(offset.toLong())
                val (shortBn, fullBn, shortEn) = mapWeekdayNames(slotDate.dayOfWeek)
                WeekDaySlot(
                    dayNumberInWeek = offset + 1,
                    dateIso = slotDate.toString(),
                    shortDayBn = shortBn,
                    fullDayBn = fullBn,
                    shortDayEn = shortEn,
                    dayOfMonthBn = toBanglaDigits(slotDate.dayOfMonth),
                    dayOfMonthEn = slotDate.dayOfMonth.toString(),
                    isToday = slotDate == today,
                    isBufferDay = true
                )
            }

            val titleBn = "মাসের বাকি ${toBanglaDigits(bufferLen)} দিন (বাফার)"
            val titleEn = "Buffer (${bufferLen}d Catch-up)"
            return ActiveWeekTimeline(
                startDateIso = effectiveStart.toString(),
                overallWeekNumber = overallWeek,
                monthCycleNumber = monthCycle,
                weekInMonth = BUFFER_WEEK_INDEX,
                dayInWeek = dayInBuffer,
                daysRemainingInclusive = daysRemaining,
                weekStartIso = bufferStart.toString(),
                weekEndIso = bufferEnd.toString(),
                weekTitleBn = titleBn,
                weekTitleEn = titleEn,
                compactHeaderBn = "${formatBanglaOrdinal(monthCycle)} মাস • বাকি ${toBanglaDigits(bufferLen)} দিন (বাফার) • দিন ${toBanglaDigits(dayInBuffer)}/${toBanglaDigits(bufferLen)}",
                compactHeaderEn = "M$monthCycle • Buffer ${bufferLen}d — Day $dayInBuffer/$bufferLen",
                days = slots,
                isBufferPeriod = true,
                bufferDaysCount = bufferLen,
                calendarMonthKey = calendarMonthKey,
                monthNameBn = monthNameBn,
                monthNameEn = monthNameEn
            )
        }

        val weekInMonth = ((dayOfMonth - 1) / 7) + 1 // 1..4
        val weekStartDay = (weekInMonth - 1) * 7 + 1 // 1, 8, 15, 22
        val weekEndDay = weekInMonth * 7 // 7, 14, 21, 28
        val weekStart = todayYm.atDay(weekStartDay)
        val weekEnd = todayYm.atDay(weekEndDay)
        val overallWeek = ((monthCycle - 1) * 4) + weekInMonth
        val dayInWeek = (dayOfMonth - weekStartDay + 1).coerceIn(1, 7)
        val daysRemaining = (7 - dayInWeek + 1).coerceIn(1, 7)

        val slots = (0 until 7).map { offset ->
            val slotDate = weekStart.plusDays(offset.toLong())
            val (shortBn, fullBn, shortEn) = mapWeekdayNames(slotDate.dayOfWeek)
            WeekDaySlot(
                dayNumberInWeek = offset + 1,
                dateIso = slotDate.toString(),
                shortDayBn = shortBn,
                fullDayBn = fullBn,
                shortDayEn = shortEn,
                dayOfMonthBn = toBanglaDigits(slotDate.dayOfMonth),
                dayOfMonthEn = slotDate.dayOfMonth.toString(),
                isToday = slotDate == today,
                isBufferDay = false
            )
        }

        val weekTitleBn = formatBanglaOrdinalWeek(weekInMonth)
        val weekTitleEn = "Week $weekInMonth"

        return ActiveWeekTimeline(
            startDateIso = effectiveStart.toString(),
            overallWeekNumber = overallWeek,
            monthCycleNumber = monthCycle,
            weekInMonth = weekInMonth,
            dayInWeek = dayInWeek,
            daysRemainingInclusive = daysRemaining,
            weekStartIso = weekStart.toString(),
            weekEndIso = weekEnd.toString(),
            weekTitleBn = weekTitleBn,
            weekTitleEn = weekTitleEn,
            compactHeaderBn = "${formatBanglaOrdinal(monthCycle)} মাস • $weekTitleBn • দিন ${toBanglaDigits(dayInWeek)}/৭",
            compactHeaderEn = "M$monthCycle • W$weekInMonth — Day $dayInWeek/7",
            days = slots,
            isBufferPeriod = false,
            bufferDaysCount = 0,
            calendarMonthKey = calendarMonthKey,
            monthNameBn = monthNameBn,
            monthNameEn = monthNameEn
        )
    }

    /**
     * Exact rolling window for Monthly (1), Quarterly (3), 6-Month (6), or 1-Year (12) horizons
     * anchored to [startDateIso].
     * - When started on the 1st (e.g. 2026-12-01): aligns identically to calendar months (Dec 1..Dec 31, etc.).
     * - When started mid-month (e.g. 2026-12-12): ends exactly N months later (1M -> Jan 11, 3M -> Mar 11, 6M -> Jun 11).
     *   During Cycle 0, window start extends back to the start of that calendar week so any same-week B-03 backfill rolls up cleanly.
     */
    fun activeHorizonWindow(
        startDateIso: String,
        monthsPerCycle: Int,
        todayIso: String
    ): Pair<LocalDate, LocalDate>? {
        if (startDateIso.isBlank() || monthsPerCycle <= 0) return null
        val start = runCatching { LocalDate.parse(startDateIso) }.getOrNull() ?: return null
        val today = runCatching { LocalDate.parse(todayIso) }.getOrNull() ?: LocalDate.now()
        val monthsLong = monthsPerCycle.toLong()

        if (today.isBefore(start)) {
            return start to exactInclusiveMonthsEnd(start, monthsLong)
        }

        var cycleIndex = (ChronoUnit.MONTHS.between(start, today) / monthsLong).coerceAtLeast(0L)
        while (!today.isBefore(start.plusMonths((cycleIndex + 1L) * monthsLong))) {
            cycleIndex++
        }
        while (cycleIndex > 0L && today.isBefore(start.plusMonths(cycleIndex * monthsLong))) {
            cycleIndex--
        }

        val cycleStart = start.plusMonths(cycleIndex * monthsLong)
        val cycleEnd = start.plusMonths((cycleIndex + 1L) * monthsLong).minusDays(1L)
        val safeEnd = if (cycleEnd.isBefore(cycleStart)) cycleStart else cycleEnd

        val effectiveStart = if (cycleIndex == 0L) {
            val startWeek = computeActiveWeekTimeline(startDateIso = start.toString(), todayIso = start.toString())
            val weekStartDate = runCatching { LocalDate.parse(startWeek.weekStartIso) }.getOrDefault(start)
            if (weekStartDate.isBefore(cycleStart)) weekStartDate else cycleStart
        } else {
            cycleStart
        }
        return effectiveStart to safeEnd
    }

    /**
     * Suggests the target for an upcoming calendar week (Week 1..4) by dividing the remaining
     * Monthly quota evenly across the remaining weeks of the month (W1 -> /4, W2 -> /3, W3 -> /2, W4 -> /1).
     * Users can freely adjust the suggested value higher or lower.
     */
    fun suggestNextWeekTarget(
        monthlyTarget: Double,
        monthlyCompletedSoFar: Double,
        weekInMonth: Int
    ): Double {
        if (monthlyTarget <= 0.0) return 1.0
        val clampedWeek = weekInMonth.coerceIn(1, 4)
        val remainingWeeks = (5 - clampedWeek).coerceIn(1, 4)
        val remainingMonthly = (monthlyTarget - monthlyCompletedSoFar.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        return if (DecimalInputHelper.toScaled100(remainingMonthly) > 0L) {
            DecimalInputHelper.roundTo2(remainingMonthly / remainingWeeks.toDouble()).coerceAtLeast(0.01)
        } else {
            DecimalInputHelper.roundTo2(monthlyTarget / 4.0).coerceAtLeast(0.01)
        }
    }

    fun calendarBucketKey(date: LocalDate): String {
        val ym = YearMonth.from(date)
        return if (date.dayOfMonth >= 29) {
            "${ym}_BUFFER"
        } else {
            val week = ((date.dayOfMonth - 1) / 7) + 1
            "${ym}_W$week"
        }
    }

    fun isDateWithinGoalPeriod(
        goalStartIso: String,
        goalDueIso: String,
        dateIso: String
    ): Boolean {
        val target = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return false
        val start = runCatching { LocalDate.parse(goalStartIso) }.getOrNull() ?: return false
        val due = runCatching { LocalDate.parse(goalDueIso) }.getOrNull() ?: return false
        return !target.isBefore(start) && !target.isAfter(due)
    }

    /**
     * Always returns a 7-day rolling input bar ending on [todayIso]:
     * [today - 6 days, ..., yesterday, today] — total 7 days, ZERO future dates.
     * Used by Goals so users can review/fill the entire past week in one sitting even during
     * end-of-month days (29th–31st), while Habits remain on their 2-day rule.
     */
    fun buildGoalSevenDayInputSlots(
        todayIso: String = LocalDate.now().toString()
    ): List<WeekDaySlot> {
        val today = parseOrToday(todayIso)
        return (6 downTo 0).mapIndexed { idx, daysAgo ->
            val slotDate = today.minusDays(daysAgo.toLong())
            val (shortBn, fullBn, shortEn) = mapWeekdayNames(slotDate.dayOfWeek)
            WeekDaySlot(
                dayNumberInWeek = idx + 1,
                dateIso = slotDate.toString(),
                shortDayBn = shortBn,
                fullDayBn = fullBn,
                shortDayEn = shortEn,
                dayOfMonthBn = toBanglaDigits(slotDate.dayOfMonth),
                dayOfMonthEn = slotDate.dayOfMonth.toString(),
                isToday = slotDate == today,
                isBufferDay = slotDate.dayOfMonth >= 29
            )
        }
    }

    /**
     * Enforces the Goal daily input window: allows [today - 6 days .. today] (7 days inclusive)
     * and strictly blocks future dates or dates older than 6 days ago.
     */
    fun validateGoalLogDateWindow(
        targetDateIso: String,
        todayIso: String = LocalDate.now().toString()
    ): Result<Unit> {
        val target = runCatching { LocalDate.parse(targetDateIso) }.getOrElse {
            return Result.failure(IllegalArgumentException("সঠিক তারিখ দিন (YYYY-MM-DD)"))
        }
        val today = parseOrToday(todayIso)
        if (target.isAfter(today)) {
            return Result.failure(
                IllegalStateException("⏳ সামনের (ভবিষ্যতের) তারিখে গোলের ইনপুট দেওয়া যাবে না।")
            )
        }
        val daysAgo = ChronoUnit.DAYS.between(target, today)
        if (daysAgo > 6L) {
            return Result.failure(
                IllegalStateException("🔒 গোলের ক্ষেত্রে আজকে সহ পিছনের সর্বোচ্চ ৬ দিন (মোট ৭ দিন) ইনপুট বা সংশোধন করা যাবে।")
            )
        }
        return Result.success(Unit)
    }

    fun isFutureGoal(
        goalStartIso: String,
        todayIso: String = LocalDate.now().toString()
    ): Boolean {
        if (goalStartIso.isBlank()) return false
        val start = runCatching { LocalDate.parse(goalStartIso) }.getOrNull() ?: return false
        val today = runCatching { LocalDate.parse(todayIso) }.getOrNull() ?: return false
        return start.isAfter(today)
    }

    /**
     * Inclusive trial end date: 1 day starting 2026-12-12 -> 2026-12-12;
     * 7 days starting 2026-12-12 -> 2026-12-18; 30 days -> start + 29 days.
     */
    fun computeTrialEndDateIso(
        trialStartIso: String,
        durationDays: Int
    ): String {
        val start = parseOrToday(trialStartIso)
        val clampedDays = durationDays.coerceIn(MIN_TRIAL_DAYS, MAX_TRIAL_DAYS)
        return start.plusDays((clampedDays - 1).toLong()).toString()
    }

    fun computeTrialDurationDays(
        trialStartIso: String?,
        trialEndIso: String?
    ): Int? {
        if (trialStartIso.isNullOrBlank() || trialEndIso.isNullOrBlank()) return null
        val start = runCatching { LocalDate.parse(trialStartIso) }.getOrNull() ?: return null
        val end = runCatching { LocalDate.parse(trialEndIso) }.getOrNull() ?: return null
        if (end.isBefore(start)) return null
        return (ChronoUnit.DAYS.between(start, end).toInt() + 1).coerceIn(MIN_TRIAL_DAYS, MAX_TRIAL_DAYS)
    }

    /**
     * Parses custom trial duration input (supports both English 0-9 and Bangla ০-৯ digits)
     * and enforces the inclusive 1..30 day window.
     */
    fun validateTrialDurationDays(
        rawInput: String,
        isBangla: Boolean
    ): Pair<Int?, String?> {
        val normalized = toEnglishDigits(rawInput).trim()
        val days = normalized.toIntOrNull()
        if (days == null || days !in MIN_TRIAL_DAYS..MAX_TRIAL_DAYS) {
            val msg = if (isBangla) {
                "ট্রায়ালের মেয়াদ ১ থেকে ৩০ দিনের মধ্যে দিন (যেমন: ৭, ১৪ বা ৩০)।"
            } else {
                "Enter a trial duration between 1 and 30 days (e.g. 7, 14, or 30)."
            }
            return null to msg
        }
        return days to null
    }

    fun formatMonthYearLabel(
        dateIso: String,
        isBangla: Boolean
    ): String {
        val date = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
        return if (isBangla) {
            "${BANGLA_MONTHS[date.monthValue - 1]} ${toBanglaDigits(date.year)}"
        } else {
            "${ENGLISH_SHORT_MONTHS[date.monthValue - 1]} ${date.year}"
        }
    }

    fun toEnglishDigits(raw: String): String =
        raw.map { ch ->
            if (ch in '০'..'৯') ('0'.code + (ch.code - '০'.code)).toChar() else ch
        }.joinToString("")

    fun formatPeriodRangeLabel(
        timeline: ActiveWeekTimeline,
        isBangla: Boolean
    ): String {
        val startDay = runCatching { LocalDate.parse(timeline.weekStartIso).dayOfMonth }.getOrDefault(1)
        val endDay = runCatching { LocalDate.parse(timeline.weekEndIso).dayOfMonth }.getOrDefault(7)
        return if (timeline.isBufferPeriod) {
            if (isBangla) {
                "মাসের বাকি ${toBanglaDigits(timeline.bufferDaysCount)} দিন (${toBanglaDigits(startDay)}–${toBanglaDigits(endDay)} ${timeline.monthNameBn})"
            } else {
                "Buffer ${timeline.bufferDaysCount}d ($startDay–$endDay ${timeline.monthNameEn})"
            }
        } else {
            if (isBangla) {
                "${timeline.weekTitleBn} (${toBanglaDigits(startDay)}–${toBanglaDigits(endDay)} ${timeline.monthNameBn})"
            } else {
                "${timeline.weekTitleEn} ($startDay–$endDay ${timeline.monthNameEn})"
            }
        }
    }

    fun formatDateLabel(
        dateIso: String,
        isBangla: Boolean,
        includeYear: Boolean = false
    ): String {
        val date = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
        return if (isBangla) {
            val day = toBanglaDigits(date.dayOfMonth)
            val month = BANGLA_MONTHS[date.monthValue - 1]
            if (includeYear) "$day $month ${toBanglaDigits(date.year)}" else "$day $month"
        } else {
            val month = ENGLISH_SHORT_MONTHS[date.monthValue - 1]
            if (includeYear) "${date.dayOfMonth} $month ${date.year}" else "${date.dayOfMonth} $month"
        }
    }

    fun formatBanglaOrdinal(number: Int): String = when (number) {
        1 -> "১ম"
        2 -> "২য়"
        3 -> "৩য়"
        4 -> "৪র্থ"
        5 -> "৫ম"
        6 -> "৬ষ্ঠ"
        7 -> "৭ম"
        8 -> "৮ম"
        9 -> "৯ম"
        10 -> "১০ম"
        else -> "${toBanglaDigits(number)}তম"
    }

    fun formatBanglaOrdinalWeek(weekNumber: Int): String =
        "${formatBanglaOrdinal(weekNumber)} সপ্তাহ"

    fun toBanglaDigits(value: Int): String =
        value.toString().map { ch ->
            if (ch in '0'..'9') ('০'.code + (ch.code - '0'.code)).toChar() else ch
        }.joinToString("")

    private fun mapWeekdayNames(dow: DayOfWeek): Triple<String, String, String> = when (dow) {
        DayOfWeek.SATURDAY -> Triple("শ", "শনিবার", "Sat")
        DayOfWeek.SUNDAY -> Triple("র", "রবিবার", "Sun")
        DayOfWeek.MONDAY -> Triple("সো", "সোমবার", "Mon")
        DayOfWeek.TUESDAY -> Triple("ম", "মঙ্গলবার", "Tue")
        DayOfWeek.WEDNESDAY -> Triple("বু", "বুধবার", "Wed")
        DayOfWeek.THURSDAY -> Triple("বৃ", "বৃহস্পতিবার", "Thu")
        DayOfWeek.FRIDAY -> Triple("শু", "শুক্রবার", "Fri")
    }

    private fun parseOrToday(iso: String): LocalDate =
        if (iso.isBlank()) LocalDate.now()
        else runCatching { LocalDate.parse(iso) }.getOrElse { LocalDate.now() }

    private fun extractWeekNumber(label: String): Int? {
        val digits = Regex("""(\d+)""").find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return digits?.takeIf { it in 1..52 }
    }

    companion object {
        const val BUFFER_WEEK_INDEX = 5
        const val MIN_TRIAL_DAYS = 1
        const val MAX_TRIAL_DAYS = 30

        private val BANGLA_MONTHS = listOf(
            "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
            "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
        )
        private val ENGLISH_SHORT_MONTHS = listOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
        )
    }
}
