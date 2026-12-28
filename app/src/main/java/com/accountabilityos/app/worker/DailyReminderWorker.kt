package com.accountabilityos.app.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import com.accountabilityos.app.MainActivity
import com.accountabilityos.domain.model.AppLanguage
import com.accountabilityos.domain.model.DailyTask
import com.accountabilityos.domain.model.Habit
import com.accountabilityos.domain.model.RoutineDay
import com.accountabilityos.domain.repository.AccountabilityRepository
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

class DailyReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val repository: AccountabilityRepository by inject()

    override suspend fun doWork(): Result {
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) {
            return Result.success()
        }

        val user = runCatching { repository.observeCurrentUser().first() }.getOrNull()
            ?: return Result.success()
        if (!user.covenantAccepted) {
            return Result.success()
        }

        val today = LocalDate.now()
        val todayIso = today.toString()
        val todayRoutineDay = RoutineDay.fromIsoDayOfWeek(today.dayOfWeek.value)
        val habits = runCatching { repository.observeHabits().first() }.getOrDefault(emptyList())
        val tasks = runCatching { repository.observeDailyTasks().first() }.getOrDefault(emptyList())

        if (!shouldShowDailyReminder(user.covenantAccepted, habits, tasks, todayIso, todayRoutineDay)) {
            return Result.success()
        }

        ensureNotificationChannel(applicationContext, user.preferredLanguage)
        val manager =
            applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val (title, body) = reminderCopy(user.preferredLanguage)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
        return Result.success()
    }

    companion object {
        private const val CHANNEL_ID = "accountability_daily_channel"
        private const val LEGACY_WORK_NAME = "accountability_daily_reminder"
        private const val WORK_NAME = "accountability_daily_reminder_v2"
        private const val NOTIFICATION_ID = 1080
        private const val REMINDER_HOUR = 21 // 9:00 PM local time
        private const val REMINDER_MINUTE = 0

        internal fun computeDelayMillisUntilNextReminder(
            now: LocalDateTime,
            targetHour: Int = REMINDER_HOUR,
            targetMinute: Int = REMINDER_MINUTE
        ): Long {
            var nextTarget = now.toLocalDate().atTime(targetHour, targetMinute)
            if (!nextTarget.isAfter(now)) {
                nextTarget = nextTarget.plusDays(1)
            }
            return Duration.between(now, nextTarget).toMillis().coerceAtLeast(60_000L)
        }

        internal fun shouldShowDailyReminder(
            covenantAccepted: Boolean,
            habits: List<Habit>,
            tasks: List<DailyTask>,
            todayIso: String,
            todayRoutineDay: RoutineDay
        ): Boolean {
            if (!covenantAccepted) return false
            val scheduledHabits = habits.filter {
                !it.isDefaultSeed && (it.scheduledDays.isEmpty() || todayRoutineDay in it.scheduledDays)
            }
            val todayTasks = tasks.filter { !it.isDefaultSeed && it.scheduledDateIso == todayIso }
            if (scheduledHabits.isEmpty() && todayTasks.isEmpty()) {
                return true
            }
            val allHabitsDone = scheduledHabits.all { it.dailyScoreFraction(todayIso) >= 1.0 }
            val allTasksDone = todayTasks.all { it.isCompleted }
            return !(allHabitsDone && allTasksDone)
        }

        internal fun reminderCopy(language: AppLanguage): Pair<String, String> =
            if (language == AppLanguage.BANGLA) {
                "আজকের কাজের আপডেট শেয়ার করেছেন?" to
                    "৮০%+ লক্ষ্য ধরে রাখতে আজকের গোল ও অভ্যাস সম্পন্ন করে আপডেট দিন।"
            } else {
                "Logged today's progress yet?" to
                    "Complete today's goals and habits to stay on track for your 80%+ target."
            }

        fun ensureNotificationChannel(
            context: Context,
            language: AppLanguage = AppLanguage.BANGLA
        ) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channelName = if (language == AppLanguage.BANGLA) {
                "দৈনিক চেক-ইন রিমাইন্ডার"
            } else {
                "Daily Check-in Reminder"
            }
            val channel = NotificationChannel(
                CHANNEL_ID,
                channelName,
                NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(channel)
        }

        fun schedulePeriodicReminder(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(LEGACY_WORK_NAME)
            val initialDelayMs = computeDelayMillisUntilNextReminder(LocalDateTime.now())
            val request = PeriodicWorkRequestBuilder<DailyReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
                .build()

            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(LEGACY_WORK_NAME)
            wm.cancelUniqueWork(WORK_NAME)
        }
    }
}
