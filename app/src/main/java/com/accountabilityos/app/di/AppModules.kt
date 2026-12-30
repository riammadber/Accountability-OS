package com.accountabilityos.app.di

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.accountabilityos.app.data.local.AccountabilityDatabase
import com.accountabilityos.app.data.remote.SupabaseSyncService
import com.accountabilityos.app.data.repository.AccountabilityRepositoryImpl
import com.accountabilityos.app.data.update.AppUpdateManager
import com.accountabilityos.app.presentation.AccountabilityViewModel
import com.accountabilityos.domain.repository.AccountabilityRepository
import com.accountabilityos.domain.usecase.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val domainModule = module {
    factory { CalculateMonthlyFundSettlementUseCase() }
    factory { EvaluateCompletionScoreUseCase() }
    factory { EvaluateGoalFlowProgressUseCase() }
    factory { EvaluateFeatureAccessUseCase() }
    factory { ValidateGoalAndHabitRulesUseCase() }
    factory { RotateMonthlyCaptainUseCase() }
    factory { GoalTimelineCalculator() }
    factory { CalculateGoalHierarchyRollupUseCase(get()) }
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

private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE goals ADD COLUMN startDateIso TEXT NOT NULL DEFAULT ''")
        db.execSQL(
            "UPDATE goals SET startDateIso = date('now', 'localtime') WHERE isDefaultSeed = 0 AND startDateIso = ''"
        )
    }
}

private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Clean up any accidental overflow entries (e.g. 50,000 entered on a 400 weekly goal)
        db.execSQL(
            """
            DELETE FROM daily_progress_logs
            WHERE id IN (
                SELECT l.id FROM daily_progress_logs l
                INNER JOIN goals g ON g.id = l.weeklyGoalId
                WHERE l.completedUnits > g.targetValue
            )
            """.trimIndent()
        )
    }
}

private val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val tables = listOf("goals", "daily_tasks", "habits")
        val legacyToCurrent = mapOf(
            "SPIRITUALITY" to "SPIRITUAL",
            "FINANCE" to "FINANCIAL",
            "HEALTH_WELLBEING" to "HEALTH",
            "ACADEMIC_SKILL_CAREER" to "ACADEMIC_JOB",
            "PERSONAL_DEVELOPMENT" to "SELF_GROWTH",
            "RELATIONSHIP" to "PERSONAL_GOALS"
        )
        tables.forEach { table ->
            legacyToCurrent.forEach { (oldVal, newVal) ->
                db.execSQL("UPDATE $table SET lifePriority = '$newVal' WHERE lifePriority = '$oldVal'")
            }
        }
    }
}

private val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Recreate goals with REAL columns for targetValue & currentValue (decimal support)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `goals_new` (
                `id` TEXT NOT NULL,
                `userId` TEXT NOT NULL,
                `groupId` TEXT,
                `parentGoalId` TEXT,
                `parentGoalTitle` TEXT,
                `horizon` TEXT NOT NULL,
                `lifePriority` TEXT NOT NULL,
                `priorityRank` TEXT NOT NULL,
                `periodLabel` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `measurableMetric` TEXT NOT NULL,
                `targetValue` REAL NOT NULL,
                `currentValue` REAL NOT NULL,
                `unit` TEXT NOT NULL,
                `startDateIso` TEXT NOT NULL,
                `dueDateIso` TEXT NOT NULL,
                `whyImportant` TEXT NOT NULL,
                `isDefaultSeed` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `goals_new` (
                `id`, `userId`, `groupId`, `parentGoalId`, `parentGoalTitle`,
                `horizon`, `lifePriority`, `priorityRank`, `periodLabel`, `title`,
                `measurableMetric`, `targetValue`, `currentValue`, `unit`,
                `startDateIso`, `dueDateIso`, `whyImportant`, `isDefaultSeed`
            )
            SELECT
                `id`, `userId`, `groupId`, `parentGoalId`, `parentGoalTitle`,
                `horizon`, `lifePriority`, `priorityRank`, `periodLabel`, `title`,
                `measurableMetric`, CAST(`targetValue` AS REAL), CAST(`currentValue` AS REAL), `unit`,
                `startDateIso`, `dueDateIso`, `whyImportant`, `isDefaultSeed`
            FROM `goals`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `goals`")
        db.execSQL("ALTER TABLE `goals_new` RENAME TO `goals`")

        // Recreate daily_progress_logs with REAL column for completedUnits (decimal support)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_progress_logs_new` (
                `id` TEXT NOT NULL,
                `userId` TEXT NOT NULL,
                `groupId` TEXT,
                `scheduleSlotId` TEXT,
                `scheduleSlotTitle` TEXT NOT NULL,
                `weeklyGoalId` TEXT NOT NULL,
                `logDateIso` TEXT NOT NULL,
                `makeupForDateIso` TEXT,
                `completedUnits` REAL NOT NULL,
                `unitLabel` TEXT NOT NULL,
                `note` TEXT NOT NULL,
                `isDefaultSeed` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `daily_progress_logs_new` (
                `id`, `userId`, `groupId`, `scheduleSlotId`, `scheduleSlotTitle`,
                `weeklyGoalId`, `logDateIso`, `makeupForDateIso`,
                `completedUnits`, `unitLabel`, `note`, `isDefaultSeed`
            )
            SELECT
                `id`, `userId`, `groupId`, `scheduleSlotId`, `scheduleSlotTitle`,
                `weeklyGoalId`, `logDateIso`, `makeupForDateIso`,
                CAST(`completedUnits` AS REAL), `unitLabel`, `note`, `isDefaultSeed`
            FROM `daily_progress_logs`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `daily_progress_logs`")
        db.execSQL("ALTER TABLE `daily_progress_logs_new` RENAME TO `daily_progress_logs`")
    }
}

private val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_time_logs` (
                `dateIso` TEXT NOT NULL,
                `plannedMinutes` INTEGER NOT NULL,
                `actualMinutes` INTEGER NOT NULL,
                `note` TEXT NOT NULL,
                `isDefaultSeed` INTEGER NOT NULL,
                PRIMARY KEY(`dateIso`)
            )
            """.trimIndent()
        )
    }
}

private val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `habits` ADD COLUMN `scheduledDaysCsv` TEXT NOT NULL DEFAULT ''"
        )
    }
}

private val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `habits` ADD COLUMN `completedDatesCsv` TEXT NOT NULL DEFAULT ''"
        )
    }
}

private val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `fund_entries` ADD COLUMN `isDefaultSeed` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            """
            UPDATE `fund_entries`
            SET `isDefaultSeed` = 1
            WHERE `id` IN (
                '00000000-0000-4000-8000-000000000602',
                '00000000-0000-4000-8000-000000000603',
                '00000000-0000-4000-8000-000000000604',
                '00000000-0000-4000-8000-000000000605',
                '00000000-0000-4000-8000-000000000606'
            ) OR (`id` = '00000000-0000-4000-8000-000000000601' AND `monthDisplayLabel` LIKE 'Jan%')
            """.trimIndent()
        )
        db.execSQL(
            "ALTER TABLE `sadaqah_disbursements` ADD COLUMN `isDefaultSeed` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "UPDATE `sadaqah_disbursements` SET `isDefaultSeed` = 1 WHERE `id` = '00000000-0000-4000-8000-000000000701'"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `deletion_requests` (
                `id` TEXT NOT NULL,
                `groupId` TEXT NOT NULL,
                `requesterUserId` TEXT NOT NULL,
                `requesterName` TEXT NOT NULL,
                `targetType` TEXT NOT NULL,
                `targetId` TEXT NOT NULL,
                `targetTitle` TEXT NOT NULL,
                `targetMeta` TEXT NOT NULL,
                `reason` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `createdDateIso` TEXT NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
    }
}

private val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `group_members` ADD COLUMN `weeklyCompletionPercent` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_outbox` (
                `id` TEXT NOT NULL,
                `entityType` TEXT NOT NULL,
                `entityId` TEXT NOT NULL,
                `operation` TEXT NOT NULL,
                `payloadJson` TEXT NOT NULL,
                `createdAtEpochMs` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
    }
}

private val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `measurementMode` TEXT NOT NULL DEFAULT 'CHECKBOX'")
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `dailyTargetValue` REAL NOT NULL DEFAULT 1.0")
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `unit` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `dailyLoggedUnitsJson` TEXT NOT NULL DEFAULT '{}'")
        db.execSQL("ALTER TABLE `group_members` ADD COLUMN `trialStartDateIso` TEXT")
        db.execSQL("ALTER TABLE `group_members` ADD COLUMN `trialEndDateIso` TEXT")
        db.execSQL("ALTER TABLE `group_members` ADD COLUMN `programStartDateIso` TEXT")
    }
}

private val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `sadaqah_disbursements` ADD COLUMN `monthKey` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `sadaqah_disbursements` ADD COLUMN `creditedAchieverMemberIdsCsv` TEXT NOT NULL DEFAULT ''")
    }
}

private val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_time_logs_new` (
                `userId` TEXT NOT NULL,
                `dateIso` TEXT NOT NULL,
                `plannedMinutes` INTEGER NOT NULL,
                `actualMinutes` INTEGER NOT NULL,
                `note` TEXT NOT NULL,
                `isDefaultSeed` INTEGER NOT NULL,
                PRIMARY KEY(`userId`, `dateIso`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT OR REPLACE INTO `daily_time_logs_new` (
                `userId`, `dateIso`, `plannedMinutes`, `actualMinutes`, `note`, `isDefaultSeed`
            )
            SELECT '', `dateIso`, `plannedMinutes`, `actualMinutes`, `note`, `isDefaultSeed`
            FROM `daily_time_logs`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `daily_time_logs`")
        db.execSQL("ALTER TABLE `daily_time_logs_new` RENAME TO `daily_time_logs`")
    }
}

private val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_goals_userId` ON `goals` (`userId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_goals_parentGoalId` ON `goals` (`parentGoalId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_goals_horizon` ON `goals` (`horizon`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_daily_tasks_scheduledDateIso` ON `daily_tasks` (`scheduledDateIso`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_daily_tasks_user_date` ON `daily_tasks` (`userId`, `scheduledDateIso`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_daily_tasks_weeklyGoalId` ON `daily_tasks` (`weeklyGoalId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_habits_userId` ON `habits` (`userId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_group_members_group_status` ON `group_members` (`groupId`, `status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_group_members_userId` ON `group_members` (`userId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_weekly_submissions_groupId` ON `weekly_submissions` (`groupId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_fund_entries_monthKey` ON `fund_entries` (`monthKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_sadaqah_groupId` ON `sadaqah_disbursements` (`groupId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_deletion_requests_group_status` ON `deletion_requests` (`groupId`, `status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_deletion_requests_target` ON `deletion_requests` (`targetType`, `targetId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_slots_weeklyGoalId` ON `weekly_schedule_slots` (`weeklyGoalId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_slots_userId` ON `weekly_schedule_slots` (`userId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_logs_goal_date` ON `daily_progress_logs` (`weeklyGoalId`, `logDateIso`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_logs_user_date` ON `daily_progress_logs` (`userId`, `logDateIso`)")
    }
}

private val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `group_invitations` (
                `id` TEXT NOT NULL,
                `groupId` TEXT NOT NULL,
                `groupName` TEXT NOT NULL,
                `subTeamId` TEXT,
                `invitedUserId` TEXT NOT NULL,
                `invitedEmail` TEXT NOT NULL,
                `invitedUserName` TEXT NOT NULL,
                `invitedByUserId` TEXT NOT NULL,
                `invitedByName` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `isIncoming` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_group_invitations_incoming` ON `group_invitations` (`isIncoming`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_group_invitations_groupId` ON `group_invitations` (`groupId`)")
    }
}

private val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `group_members` ADD COLUMN `goalCompletionPercent` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `group_members` ADD COLUMN `habitCompletionPercent` INTEGER NOT NULL DEFAULT 0")
    }
}

private val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `goals` ADD COLUMN `deletedAtIso` TEXT")
        db.execSQL("ALTER TABLE `goals` ADD COLUMN `deletedByUserId` TEXT")
        db.execSQL("ALTER TABLE `goals` ADD COLUMN `deleteReason` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `group_members` ADD COLUMN `visibleMonthlyIncomeBdt` INTEGER")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `goal_restore_requests` (
                `id` TEXT NOT NULL,
                `groupId` TEXT NOT NULL,
                `goalId` TEXT NOT NULL,
                `goalTitle` TEXT NOT NULL,
                `goalHorizon` TEXT NOT NULL,
                `targetUserId` TEXT NOT NULL,
                `requestedByUserId` TEXT NOT NULL,
                `requestedByName` TEXT NOT NULL,
                `reason` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `createdAtIso` TEXT NOT NULL,
                `isIncoming` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_goal_restore_incoming` ON `goal_restore_requests` (`isIncoming`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_goal_restore_groupId` ON `goal_restore_requests` (`groupId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_goal_restore_goalId` ON `goal_restore_requests` (`goalId`)")
    }
}

val dataModule = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    single {
        Room.databaseBuilder(
            androidContext(),
            AccountabilityDatabase::class.java,
            "accountability_os.db"
        ).addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19
        ).build()
    }
    single { get<AccountabilityDatabase>().accountabilityDao() }
    single { SupabaseSyncService() }
    single { AppUpdateManager(androidContext()) }
    single<AccountabilityRepository> {
        AccountabilityRepositoryImpl(
            context = androidContext(),
            appScope = get(),
            database = get(),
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
    viewModel {
        AccountabilityViewModel(
            repository = get(),
            evaluateScore = get(),
            evaluateFeatureAccess = get(),
            calculateFundSettlement = get(),
            evaluateGoalFlowProgress = get(),
            computationDispatcher = Dispatchers.Default,
            appUpdateManager = get()
        )
    }
}

val appModules = listOf(domainModule, dataModule, presentationModule)
