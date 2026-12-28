package com.accountabilityos.app.worker

import com.accountabilityos.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class WorkerLogicTest {

    @Test
    fun `reminder delay schedules for 9 PM same day when opened in afternoon`() {
        val now = LocalDateTime.of(2026, 12, 12, 15, 0) // 3:00 PM
        val delayMs = DailyReminderWorker.computeDelayMillisUntilNextReminder(now)
        assertEquals(6L * 60 * 60 * 1000L, delayMs) // 6 hours -> 9:00 PM (not 3:00 AM!)
    }

    @Test
    fun `reminder delay schedules for 9 PM next day when opened after 9 PM`() {
        val now = LocalDateTime.of(2026, 12, 12, 22, 30) // 10:30 PM
        val delayMs = DailyReminderWorker.computeDelayMillisUntilNextReminder(now)
        assertEquals((22L * 60 + 30L) * 60 * 1000L, delayMs) // 22h 30m -> next day 9:00 PM
    }

    @Test
    fun `reminder is suppressed when user has not signed in or accepted covenant`() {
        assertFalse(
            DailyReminderWorker.shouldShowDailyReminder(
                covenantAccepted = false,
                habits = emptyList(),
                tasks = emptyList(),
                todayIso = "2026-12-12",
                todayRoutineDay = RoutineDay.SATURDAY
            )
        )
    }

    @Test
    fun `reminder is suppressed when all scheduled habits and todays tasks are 100 percent complete`() {
        val habitDone = Habit(
            id = "h1",
            userId = "u1",
            groupId = null,
            lifePriority = LifePriority.SPIRITUAL,
            tier = HabitTier.FIRST_MUST_DO,
            title = "Quran",
            targetDaysPerWeek = 7,
            completedDaysThisWeek = List(7) { true },
            scheduledDays = RoutineDay.entries.toSet(),
            completedDates = setOf("2026-12-12"),
            isDefaultSeed = false
        )
        val taskDone = DailyTask(
            id = "t1",
            userId = "u1",
            groupId = null,
            weeklyGoalId = "g1",
            weeklyGoalTitle = "Goal",
            lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            scheduledDateIso = "2026-12-12",
            title = "Done task",
            isCompleted = true,
            isDefaultSeed = false
        )
        assertFalse(
            DailyReminderWorker.shouldShowDailyReminder(
                covenantAccepted = true,
                habits = listOf(habitDone),
                tasks = listOf(taskDone),
                todayIso = "2026-12-12",
                todayRoutineDay = RoutineDay.SATURDAY
            )
        )

        val taskPending = taskDone.copy(id = "t2", isCompleted = false)
        assertTrue(
            DailyReminderWorker.shouldShowDailyReminder(
                covenantAccepted = true,
                habits = listOf(habitDone),
                tasks = listOf(taskDone, taskPending),
                todayIso = "2026-12-12",
                todayRoutineDay = RoutineDay.SATURDAY
            )
        )
    }

    @Test
    fun `reminder copy switches cleanly between Bangla and English`() {
        val (titleBn, bodyBn) = DailyReminderWorker.reminderCopy(AppLanguage.BANGLA)
        val (titleEn, bodyEn) = DailyReminderWorker.reminderCopy(AppLanguage.ENGLISH)
        assertTrue(titleBn.contains("আজকের"))
        assertTrue(bodyBn.contains("৮০%"))
        assertTrue(titleEn.contains("today", ignoreCase = true))
        assertTrue(bodyEn.contains("80%"))
    }

    @Test
    fun `cloud sync worker treats only auth errors as permanent failure and retries network failures`() {
        assertTrue(CloudSyncWorker.isPermanentAuthFailure(IllegalStateException("JWT expired")))
        assertTrue(CloudSyncWorker.isPermanentAuthFailure(IllegalStateException("invalid_grant: refresh_token revoked")))
        assertFalse(CloudSyncWorker.isPermanentAuthFailure(java.io.IOException("Unable to resolve host")))
        assertFalse(CloudSyncWorker.isPermanentAuthFailure(RuntimeException("timeout")))
    }
}
