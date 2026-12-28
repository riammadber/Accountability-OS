package com.accountabilityos.app.di

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.accountabilityos.app.data.local.AccountabilityDatabase
import com.accountabilityos.app.data.remote.SupabaseSyncService
import com.accountabilityos.app.data.repository.AccountabilityRepositoryImpl
import com.accountabilityos.app.presentation.AccountabilityViewModel
import com.accountabilityos.domain.repository.AccountabilityRepository
import com.accountabilityos.domain.usecase.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val domainModule = module {
    factory { CalculateMonthlyFundSettlementUseCase() }
    factory { EvaluateCompletionScoreUseCase() }
    factory { EvaluateFeatureAccessUseCase() }
    factory { ValidateGoalAndHabitRulesUseCase() }
    factory { RotateMonthlyCaptainUseCase() }
    factory { CalculateGoalHierarchyRollupUseCase() }
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE goals ADD COLUMN isDefaultSeed INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE daily_tasks ADD COLUMN isDefaultSeed INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE habits ADD COLUMN isDefaultSeed INTEGER NOT NULL DEFAULT 0")

        // Mark pre-existing seeded rows on upgraded devices as default items so they can be deleted
        db.execSQL("UPDATE goals SET isDefaultSeed = 1 WHERE id LIKE '00000000-0000-4000-8000-%' OR id LIKE 'goal_%'")
        db.execSQL("UPDATE daily_tasks SET isDefaultSeed = 1 WHERE id LIKE '00000000-0000-4000-8000-%' OR id LIKE 'task_%'")
        db.execSQL("UPDATE habits SET isDefaultSeed = 1 WHERE id LIKE '00000000-0000-4000-8000-%' OR id LIKE 'habit_%'")
    }
}

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `weekly_schedule_slots` (
                `id` TEXT NOT NULL,
                `userId` TEXT NOT NULL,
                `groupId` TEXT,
                `weeklyGoalId` TEXT NOT NULL,
                `weeklyGoalTitle` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `slotType` TEXT NOT NULL,
                `timeLabel` TEXT NOT NULL,
                `daysOfWeekCsv` TEXT NOT NULL,
                `priorityRank` TEXT NOT NULL,
                `isDefaultSeed` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_progress_logs` (
                `id` TEXT NOT NULL,
                `userId` TEXT NOT NULL,
                `groupId` TEXT,
                `scheduleSlotId` TEXT,
                `scheduleSlotTitle` TEXT NOT NULL,
                `weeklyGoalId` TEXT NOT NULL,
                `logDateIso` TEXT NOT NULL,
                `makeupForDateIso` TEXT,
                `completedUnits` INTEGER NOT NULL,
                `unitLabel` TEXT NOT NULL,
                `note` TEXT NOT NULL,
                `isDefaultSeed` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
    }
}

val dataModule = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    single {
        Room.databaseBuilder(
            androidContext(),
            AccountabilityDatabase::class.java,
            "accountability_os.db"
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
    }
    single { get<AccountabilityDatabase>().accountabilityDao() }
    single { SupabaseSyncService() }
    single<AccountabilityRepository> {
        AccountabilityRepositoryImpl(
            context = androidContext(),
            appScope = get(),
            dao = get(),
            supabaseSync = get(),
            validator = get(),
            rotateCaptainUseCase = get(),
            fundSettlementUseCase = get(),
            rollupUseCase = get()
        )
    }
}

val presentationModule = module {
    viewModelOf(::AccountabilityViewModel)
}

val appModules = listOf(domainModule, dataModule, presentationModule)
