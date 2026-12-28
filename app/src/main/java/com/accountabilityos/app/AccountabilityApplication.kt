package com.accountabilityos.app

import android.app.Application
import com.accountabilityos.app.di.appModules
import com.accountabilityos.app.worker.CloudSyncWorker
import com.accountabilityos.app.worker.DailyReminderWorker
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class AccountabilityApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@AccountabilityApplication)
            modules(appModules)
        }
        DailyReminderWorker.ensureNotificationChannel(this)
        DailyReminderWorker.schedulePeriodicReminder(this)
        CloudSyncWorker.schedulePeriodicSync(this)
    }
}
