package com.accountabilityos.app.data.repository

import com.accountabilityos.app.data.remote.*
import com.accountabilityos.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudSnapshotHydratorTest {

    private val monthlyGoalDto = RemoteGoalDto(
        id = "g-monthly",
        userId = "u1",
        groupId = "grp1",
        parentGoalId = null,
        horizon = "MONTHLY",
        lifePriority = "SPIRITUAL",
        priorityRank = "PRIMARY_MUST_DO",
        periodLabel = "Month 1",
        title = "Complete Quran Tafsir",
        measurableMetric = "200 pages",
        targetValue = 200.0,
        currentValue = 50.0,
        unit = "পৃষ্ঠা",
        startDate = "2026-12-01",
        dueDate = "2026-12-31"
    )

    private val weeklyGoalDto = RemoteGoalDto(
        id = "g-weekly",
        userId = "u1",
        groupId = "grp1",
        parentGoalId = "g-monthly",
        horizon = "WEEKLY",
        lifePriority = "SPIRITUAL",
        priorityRank = "PRIMARY_MUST_DO",
        periodLabel = "Week 1",
        title = "Read 50 Tafsir Pages",
        measurableMetric = "50 pages",
        targetValue = 50.0,
        currentValue = 10.0,
        unit = "পৃষ্ঠা",
        startDate = "2026-12-01",
        dueDate = "2026-12-07"
    )

    @Test
    fun `hydrates parentGoalTitle across pulled goal hierarchy`() {
        val goals = CloudSnapshotHydrator.hydrateGoals(
            remoteGoals = listOf(monthlyGoalDto, weeklyGoalDto),
            existingLocalGoalsById = emptyMap()
        )
        val byId = goals.associateBy { it.id }

        assertNull(byId.getValue("g-monthly").parentGoalTitle)
        assertEquals("Complete Quran Tafsir", byId.getValue("g-weekly").parentGoalTitle)
    }

    @Test
    fun `hydrates weeklyGoalTitle on pulled schedule slots from goals`() {
        val goalsById = CloudSnapshotHydrator.hydrateGoals(
            listOf(monthlyGoalDto, weeklyGoalDto),
            emptyMap()
        ).associateBy { it.id }

        val slotDto = RemoteScheduleSlotDto(
            id = "slot-1",
            userId = "u1",
            groupId = "grp1",
            weeklyGoalId = "g-weekly",
            title = "Fajr Tafsir Study",
            slotType = "FIXED_TIME",
            timeLabel = "5:30 AM - 6:15 AM",
            daysOfWeek = listOf("SAT", "SUN"),
            priorityRank = "PRIMARY_MUST_DO"
        )

        val hydrated = CloudSnapshotHydrator.hydrateScheduleSlot(
            remote = slotDto,
            goalsById = goalsById,
            existingLocalSlot = null
        )

        assertEquals("Week 1: Read 50 Tafsir Pages", hydrated.weeklyGoalTitle)
    }

    @Test
    fun `hydrates scheduleSlotTitle and goal unitLabel on pulled progress logs instead of hardcoded default`() {
        val goalsById = CloudSnapshotHydrator.hydrateGoals(
            listOf(monthlyGoalDto, weeklyGoalDto),
            emptyMap()
        ).associateBy { it.id }

        val slot = CloudSnapshotHydrator.hydrateScheduleSlot(
            remote = RemoteScheduleSlotDto(
                id = "slot-1",
                userId = "u1",
                groupId = "grp1",
                weeklyGoalId = "g-weekly",
                title = "Fajr Tafsir Study",
                slotType = "FIXED_TIME",
                timeLabel = "5:30 AM",
                daysOfWeek = listOf("SAT"),
                priorityRank = "PRIMARY_MUST_DO"
            ),
            goalsById = goalsById,
            existingLocalSlot = null
        )

        val logWithSlot = CloudSnapshotHydrator.hydrateProgressLog(
            remote = RemoteDailyProgressLogDto(
                id = "log-1",
                userId = "u1",
                groupId = "grp1",
                scheduleSlotId = "slot-1",
                weeklyGoalId = "g-weekly",
                logDate = "2026-12-02",
                completedUnits = 15.0
            ),
            goalsById = goalsById,
            slotsById = mapOf(slot.id to slot),
            existingLocalLog = null
        )

        assertEquals("Fajr Tafsir Study (5:30 AM)", logWithSlot.scheduleSlotTitle)
        assertEquals("পৃষ্ঠা", logWithSlot.unitLabel)

        val directLogWithoutSlot = CloudSnapshotHydrator.hydrateProgressLog(
            remote = RemoteDailyProgressLogDto(
                id = "log-2",
                userId = "u1",
                groupId = "grp1",
                scheduleSlotId = null,
                weeklyGoalId = "g-weekly",
                logDate = "2026-12-03",
                completedUnits = 10.0
            ),
            goalsById = goalsById,
            slotsById = emptyMap(),
            existingLocalLog = null
        )

        assertEquals("Week 1", directLogWithoutSlot.scheduleSlotTitle)
        assertEquals("পৃষ্ঠা", directLogWithoutSlot.unitLabel)
    }

    @Test
    fun `hydrates weeklyGoalTitle and lifePriority on pulled daily tasks and falls back cleanly for standalone tasks`() {
        val goalsById = CloudSnapshotHydrator.hydrateGoals(
            listOf(monthlyGoalDto, weeklyGoalDto),
            emptyMap()
        ).associateBy { it.id }

        val linkedTask = CloudSnapshotHydrator.hydrateDailyTask(
            remote = RemoteDailyTaskDto(
                id = "task-1",
                userId = "u1",
                groupId = "grp1",
                weeklyGoalId = "g-weekly",
                scheduledDate = "2026-12-02",
                title = "Summarize Surah Al-Kahf notes",
                priorityRank = "PRIMARY_MUST_DO",
                isCompleted = false
            ),
            goalsById = goalsById,
            existingLocalTask = null
        )

        assertEquals("Read 50 Tafsir Pages", linkedTask.weeklyGoalTitle)
        assertEquals(LifePriority.SPIRITUAL, linkedTask.lifePriority)

        val standaloneTask = CloudSnapshotHydrator.hydrateDailyTask(
            remote = RemoteDailyTaskDto(
                id = "task-2",
                userId = "u1",
                groupId = "grp1",
                weeklyGoalId = null,
                scheduledDate = "2026-12-02",
                title = "Buy notebook",
                priorityRank = "SECONDARY_IMPORTANT",
                isCompleted = true
            ),
            goalsById = goalsById,
            existingLocalTask = null
        )

        assertEquals("", standaloneTask.weeklyGoalTitle)
        assertEquals(LifePriority.SELF_GROWTH, standaloneTask.lifePriority)
    }

    @Test
    fun `hydrates fund entry and sadaqah disbursement with member names and deterministic uuids`() {
        val idA = CloudSnapshotHydrator.deterministicFundEntryId("m1", "2026-12")
        val idB = CloudSnapshotHydrator.deterministicFundEntryId("m1", "2026-12")
        assertEquals(idA, idB)
        assertEquals(idA, java.util.UUID.fromString(idA).toString())

        val remoteEntry = RemoteMonthlyFundEntryDto(
            id = idA,
            groupId = "grp1",
            groupMemberId = "m1",
            monthKey = "2026-12",
            monthNumberInCycle = 2,
            isOpeningDeposit = false,
            completionPercentage = 75,
            pledgeRatePercent = 10,
            amountBdt = 3000.0,
            destination = "SADAQAH_FUND"
        )
        val entry = CloudSnapshotHydrator.hydrateFundEntry(remoteEntry, existingLocalEntry = null)
        assertEquals(3000L, entry.amountBdt)
        assertEquals(FundDestination.SADAQAH_FUND, entry.destination)
        assertEquals("মাস 2 • Dec 2026", entry.monthDisplayLabel)

        val remoteSadaqah = RemoteSadaqahDisbursementDto(
            id = CloudSnapshotHydrator.deterministicSadaqahId("grp1", "2026-12"),
            groupId = "grp1",
            monthKey = "2026-12",
            totalSadaqahBdt = 6000.0,
            welfareProjectTitle = "Masjid Complex",
            receiptUrl = "verified://manager",
            creditedAchieverMemberIds = listOf("m2", "m3"),
            publishedBy = "u1"
        )
        val membersById = mapOf(
            "m2" to RemoteGroupMemberDto("m2", "grp1", null, "u2", "Sadia (Squad A)", "SK", "MEMBER", "ACTIVE"),
            "m3" to RemoteGroupMemberDto("m3", "grp1", null, "u3", "Nirob", "AN", "MEMBER", "ACTIVE")
        )
        val sadaqah = CloudSnapshotHydrator.hydrateSadaqahDisbursement(remoteSadaqah, membersById, null)
        assertEquals(6000L, sadaqah.totalSadaqahBdt)
        assertEquals(listOf("Sadia", "Nirob"), sadaqah.creditedAchieverNames)
        assertEquals("2026-12", sadaqah.monthKey)
        assertEquals(true, sadaqah.isReceiptVerified)
    }
}
