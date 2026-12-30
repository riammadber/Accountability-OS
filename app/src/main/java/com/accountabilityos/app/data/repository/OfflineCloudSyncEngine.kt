package com.accountabilityos.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.accountabilityos.app.data.local.*
import com.accountabilityos.app.data.remote.*
import com.accountabilityos.app.worker.CloudSyncWorker
import com.accountabilityos.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates Offline-First Outbox Push + Remote Delta Pull between local Room DB and Supabase.
 * - Never uploads default seed data (`isDefaultSeed = true`).
 * - Resolves group RPCs (`CREATE_GROUP`, `JOIN_GROUP_CODE`) first, then normalizes `groupId`
 *   strictly to the user's `ACTIVE` cloud `group_id` (or `null` when Solo / Pending Approval)
 *   so seed/offline group IDs never trigger PostgreSQL FK violations.
 * - Uploads Goal hierarchies top-down (`SIX_MONTH` -> `QUARTERLY` -> `MONTHLY` -> `WEEKLY`).
 * - Automatically retries via `CloudSyncWorker` (`NetworkType.CONNECTED`) whenever internet returns.
 */
internal data class LiveMemberProgressMetrics(
    val weeklyOverallPercent: Int,
    val monthlyOverallPercent: Int,
    val goalCompletionPercent: Int,
    val habitCompletionPercent: Int
)

internal class OfflineCloudSyncEngine(
    private val context: Context,
    private val appScope: CoroutineScope,
    private val database: AccountabilityDatabase,
    private val dao: AccountabilityDao,
    private val supabaseSync: SupabaseSyncService,
    private val triggerImmediateCloudSync: suspend () -> Unit
) {
    private val syncMutex = Mutex()
    @Volatile private var lastSnapshotFingerprint: String? = null
    @Volatile private var lastSnapshotUserId: String? = null
    @Volatile private var lastPushedProgressKey: String? = null

    fun resetSnapshotCache() {
        lastSnapshotFingerprint = null
        lastSnapshotUserId = null
        lastPushedProgressKey = null
    }

    suspend fun queueOutboxAndTriggerSync(
        entityType: String,
        entityId: String,
        operation: String,
        payloadJson: String = ""
    ) {
        dao.upsertOutboxItem(
            SyncOutboxEntity(
                id = "${entityType}_${entityId}",
                entityType = entityType,
                entityId = entityId,
                operation = operation,
                payloadJson = payloadJson,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
        CloudSyncWorker.enqueueWhenConnected(context)
        if (supabaseSync.isConfigured) {
            appScope.launch {
                try {
                    triggerImmediateCloudSync()
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                    // WorkManager will automatically retry when network recovers
                }
            }
        }
    }

    suspend fun executeFullSync(
        computeFreshProgressPercentages: suspend () -> LiveMemberProgressMetrics,
        pushProgressOnlyIfGrouped: Boolean = true,
        onProfileSynced: suspend (
            fullName: String,
            isSuperAdmin: Boolean,
            remoteIncomeBdt: Long?,
            trialStartIso: String?,
            trialEndIso: String?,
            programStartIso: String?,
            hasPendingScheduleUpdate: Boolean
        ) -> Unit,
        onGroupSynced: suspend (
            groupId: String,
            groupName: String,
            inviteCode: String,
            managerUserId: String,
            enabledFeatures: Set<String>,
            hasPendingFeaturesUpdate: Boolean
        ) -> Unit,
        onSubTeamsSynced: suspend (
            subTeams: List<RemoteSubTeamDto>,
            members: List<RemoteGroupMemberDto>,
            hasPendingCaptainUpdate: Boolean
        ) -> Unit = { _, _, _ -> },
        onNoActiveGroup: suspend (hasPendingJoinMembership: Boolean) -> Unit
    ): Result<Int> = syncMutex.withLock {
        if (!supabaseSync.isConfigured) return Result.success(0)
        val authUid = supabaseSync.awaitAuthUserId() ?: return Result.success(0)

        var processedCount = 0
        var firstTransientError: Throwable? = null
        val allPending = dao.getPendingOutboxItems()

        // 1. Execute group/membership RPCs FIRST so newly created/joined/exited groups resolve before entity pushes
        val groupRpcTypes = setOf(
            "CREATE_GROUP",
            "JOIN_GROUP_CODE",
            "LEAVE_GROUP",
            "STEP_DOWN_MANAGER",
            "REMOVE_MEMBER",
            "RESOLVE_JOIN",
            "RESOLVE_DELETION",
            "SET_MANAGER_ROLE",
            "UPDATE_GROUP_FEATURES",
            "SET_MEMBER_OVERRIDE",
            "UPDATE_SCHEDULE"
        )
        val membershipBlockingTypes = setOf("CREATE_GROUP", "LEAVE_GROUP", "REMOVE_MEMBER", "STEP_DOWN_MANAGER")
        val groupRpcItems = allPending.filter { it.entityType in groupRpcTypes }
        for (item in groupRpcItems) {
            val res: Result<Unit> = when (item.entityType) {
                "CREATE_GROUP" -> {
                    supabaseSync.createAccountabilityGroup(item.payloadJson, "").map { json ->
                        val gId = json["group_id"]?.toString()?.trim('"').orEmpty()
                        val code = json["invite_code"]?.toString()?.trim('"').orEmpty()
                        if (gId.isNotBlank()) {
                            onGroupSynced(
                                gId,
                                item.payloadJson,
                                code,
                                authUid,
                                UnlockableFeature.entries.filter { it.defaultEnabled }.map { it.name }.toSet(),
                                false
                            )
                        }
                    }
                }
                "JOIN_GROUP_CODE" -> supabaseSync.requestJoinGroupByCode(item.payloadJson).map { }
                "LEAVE_GROUP" -> supabaseSync.leaveAccountabilityGroup(item.entityId)
                "STEP_DOWN_MANAGER" -> supabaseSync.stepDownAsManager(item.entityId)
                "REMOVE_MEMBER" -> supabaseSync.removeGroupMember(item.entityId)
                "RESOLVE_JOIN" -> supabaseSync.resolveGroupJoinRequest(item.entityId, item.payloadJson == "true")
                "RESOLVE_DELETION" -> supabaseSync.resolveItemDeletionRequest(item.entityId, item.payloadJson == "true")
                "SET_MANAGER_ROLE" -> supabaseSync.setMemberManagerRole(item.entityId, item.payloadJson == "true")
                "UPDATE_GROUP_FEATURES" -> {
                    val features = item.payloadJson.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
                    supabaseSync.updateGroupEnabledFeatures(item.entityId, features)
                }
                "SET_MEMBER_OVERRIDE" -> {
                    val memberId = item.entityId.substringBefore("|")
                    val parts = item.payloadJson.split("|")
                    val feature = parts.getOrNull(0)?.let { name ->
                        UnlockableFeature.entries.firstOrNull { it.name == name }
                    }
                    val unlocked: Boolean? = when (parts.getOrNull(1)) {
                        "true" -> true
                        "false" -> false
                        else -> null
                    }
                    if (feature == null) Result.success(Unit)
                    else supabaseSync.syncMemberFeatureOverride(
                        memberId = memberId,
                        feature = feature,
                        unlocked = unlocked,
                        managerUserId = authUid
                    )
                }
                "UPDATE_SCHEDULE" -> {
                    val parts = item.payloadJson.split("|")
                    supabaseSync.updateMyProgramSchedule(
                        trialStartIso = parts.getOrNull(0)?.takeIf { it.isNotBlank() },
                        trialEndIso = parts.getOrNull(1)?.takeIf { it.isNotBlank() },
                        programStartIso = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                    )
                }
                else -> Result.success(Unit)
            }
            if (res.isSuccess) {
                dao.deleteOutboxItemById(item.id)
                processedCount++
            } else {
                val err = res.exceptionOrNull()
                if (isPermanentClientError(err)) {
                    dao.deleteOutboxItemById(item.id)
                } else {
                    if (firstTransientError == null) firstTransientError = err
                    // Never pull stale group state over a pending Leave/Create/Kick/Step-Down!
                    if (item.entityType in membershipBlockingTypes) {
                        return Result.failure(err ?: IllegalStateException("Group membership sync failed"))
                    }
                }
            }
        }

        // 2. Resolve true ACTIVE cloud group_id ONLY when we have pending entity uploads or first sync
        val entityItems = dao.getPendingOutboxItems().filterNot { it.entityType in groupRpcTypes }
        val activeCloudGroupId: String? = if (entityItems.isNotEmpty() || groupRpcItems.isNotEmpty() || lastSnapshotUserId != authUid) {
            val activeGroupRes = supabaseSync.fetchActiveCloudGroupId(authUid)
            if (activeGroupRes.isFailure) {
                return Result.failure(activeGroupRes.exceptionOrNull() ?: firstTransientError ?: IllegalStateException("Group lookup failed"))
            }
            activeGroupRes.getOrNull()
        } else {
            null
        }

        // 3. Push entity outbox items — batch upserts per table (OPT-02) with safe item-by-item fallback!
        val batchedOutboxIds = HashSet<String>()
        suspend fun <T> tryBatchOutboxUpsert(
            items: List<SyncOutboxEntity>,
            resolve: suspend (SyncOutboxEntity) -> T?,
            uploadBatch: suspend (List<T>) -> Result<Unit>
        ) {
            if (items.size < 2) return
            val validPairs = ArrayList<Pair<SyncOutboxEntity, T>>(items.size)
            val skippable = ArrayList<SyncOutboxEntity>()
            for (it in items) {
                val resolved = resolve(it)
                if (resolved == null) skippable.add(it) else validPairs.add(it to resolved)
            }
            if (validPairs.isEmpty()) {
                skippable.forEach { dao.deleteOutboxItemById(it.id); batchedOutboxIds.add(it.id); processedCount++ }
                return
            }
            val batchRes = uploadBatch(validPairs.map { it.second })
            if (batchRes.isSuccess) {
                skippable.forEach { dao.deleteOutboxItemById(it.id); batchedOutboxIds.add(it.id); processedCount++ }
                validPairs.forEach { (item, _) ->
                    dao.deleteOutboxItemById(item.id)
                    batchedOutboxIds.add(item.id)
                    processedCount++
                }
            }
            // On batch failure, leave items in batchedOutboxIds=false so the sequential loop retries individually
        }

        if (entityItems.size >= 2) {
            // Goals batched per horizon order (6M -> 3M -> 1M -> 1W) so parent FKs always land first
            val goalUpserts = entityItems.filter {
                it.entityType == "GOAL" && it.operation !in setOf("DELETE", "SELF_DELETE", "MANAGER_DELETE")
            }
            val loadedGoals = goalUpserts.mapNotNull { item ->
                dao.getGoalById(item.entityId)?.toDomain()?.let { g -> item to g }
            }
            loadedGoals.groupBy { it.second.horizon.orderIndex }.toSortedMap().values.forEach { horizonGroup ->
                tryBatchOutboxUpsert(
                    items = horizonGroup.map { it.first },
                    resolve = { item ->
                        horizonGroup.firstOrNull { it.first.id == item.id }?.second
                            ?.takeUnless { it.isDefaultSeed }
                            ?.copy(userId = authUid, groupId = activeCloudGroupId)
                    },
                    uploadBatch = { supabaseSync.upsertGoalsBatch(it) }
                )
            }

            tryBatchOutboxUpsert(
                items = entityItems.filter { it.entityType == "SCHEDULE_SLOT" && it.operation != "DELETE" },
                resolve = { item ->
                    dao.getScheduleSlotById(item.entityId)?.toDomain()
                        ?.takeUnless { it.isDefaultSeed }
                        ?.copy(userId = authUid, groupId = activeCloudGroupId)
                },
                uploadBatch = { supabaseSync.syncScheduleSlotsBatch(it) }
            )

            tryBatchOutboxUpsert(
                items = entityItems.filter { it.entityType == "PROGRESS_LOG" && it.operation != "DELETE_DATE" },
                resolve = { item ->
                    dao.getProgressLogById(item.entityId)?.toDomain()
                        ?.takeUnless { it.isDefaultSeed }
                        ?.copy(userId = authUid, groupId = activeCloudGroupId)
                },
                uploadBatch = { supabaseSync.syncDailyProgressLogsBatch(it) }
            )

            tryBatchOutboxUpsert(
                items = entityItems.filter {
                    it.entityType == "HABIT" && it.operation !in setOf("DELETE", "SELF_DELETE", "MANAGER_DELETE")
                },
                resolve = { item ->
                    dao.getHabitById(item.entityId)?.toDomain()
                        ?.takeUnless { it.isDefaultSeed }
                        ?.copy(userId = authUid, groupId = activeCloudGroupId)
                },
                uploadBatch = { supabaseSync.upsertHabitsBatch(it) }
            )

            tryBatchOutboxUpsert(
                items = entityItems.filter { it.entityType == "DAILY_TASK" && it.operation != "DELETE" },
                resolve = { item ->
                    dao.getDailyTaskById(item.entityId)?.toDomain()
                        ?.takeUnless { it.isDefaultSeed }
                        ?.copy(userId = authUid, groupId = activeCloudGroupId)
                },
                uploadBatch = { supabaseSync.syncDailyTasksBatch(it) }
            )
        }

        val remainingEntityItems = entityItems.filterNot { it.id in batchedOutboxIds }
        val goalHorizonById = if (remainingEntityItems.any { it.entityType == "GOAL" }) {
            dao.observeGoals().first().associate { g ->
                g.id to (runCatching { GoalHorizon.valueOf(g.horizon).orderIndex }.getOrDefault(99))
            }
        } else emptyMap()
        val orderedEntityItems = remainingEntityItems.sortedWith(
            compareBy<SyncOutboxEntity>(
                { item ->
                    when (item.entityType) {
                        "GOAL" -> 0
                        "SCHEDULE_SLOT" -> 1
                        "PROGRESS_LOG" -> 2
                        "HABIT" -> 3
                        "DAILY_TASK" -> 4
                        "TIME_LOG" -> 5
                        "PRIVATE_INCOME" -> 6
                        "DELETION_REQUEST" -> 7
                        "WEEKLY_SUBMISSION" -> 8
                        "FUND_ENTRY" -> 9
                        "SADAQAH_DISBURSEMENT" -> 10
                        else -> 11
                    }
                },
                { item -> if (item.entityType == "GOAL") goalHorizonById[item.entityId] ?: 99 else 0 },
                { item -> item.createdAtEpochMs }
            )
        )

        for (item in orderedEntityItems) {
            val res: Result<Unit> = when (item.entityType) {
                "GOAL" -> {
                    when (item.operation) {
                        "MANAGER_DELETE" -> supabaseSync.managerDirectDeleteItem("GOAL", item.entityId)
                        "SELF_DELETE", "DELETE" -> {
                            val rpcRes = supabaseSync.selfDeleteUnlockedItem("GOAL", item.entityId)
                            if (rpcRes.isFailure && activeCloudGroupId == null) {
                                val msg = rpcRes.exceptionOrNull()?.message.orEmpty()
                                if (msg.contains("PGRST202", ignoreCase = true) ||
                                    msg.contains("does not exist", ignoreCase = true)
                                ) {
                                    supabaseSync.deleteGoal(item.entityId)
                                } else rpcRes
                            } else rpcRes
                        }
                        else -> {
                            val g = dao.getGoalById(item.entityId)?.toDomain()
                            if (g == null || g.isDefaultSeed) Result.success(Unit)
                            else supabaseSync.upsertGoal(g.copy(userId = authUid, groupId = activeCloudGroupId))
                        }
                    }
                }
                "SCHEDULE_SLOT" -> {
                    val slot = dao.getScheduleSlotById(item.entityId)?.toDomain()
                    if (slot == null || slot.isDefaultSeed) Result.success(Unit)
                    else supabaseSync.syncScheduleSlot(slot.copy(userId = authUid, groupId = activeCloudGroupId))
                }
                "PROGRESS_LOG" -> {
                    if (item.operation == "DELETE_DATE") {
                        val parts = item.payloadJson.split("|")
                        if (parts.size == 2) supabaseSync.deleteProgressLogsForGoalDate(parts[0], parts[1])
                        else Result.success(Unit)
                    } else {
                        val log = dao.getProgressLogById(item.entityId)?.toDomain()
                        if (log == null || log.isDefaultSeed) Result.success(Unit)
                        else supabaseSync.syncDailyProgressLog(log.copy(userId = authUid, groupId = activeCloudGroupId))
                    }
                }
                "HABIT" -> {
                    when (item.operation) {
                        "MANAGER_DELETE" -> supabaseSync.managerDirectDeleteItem("HABIT", item.entityId)
                        "SELF_DELETE" -> {
                            if (activeCloudGroupId == null) supabaseSync.deleteHabit(item.entityId)
                            else supabaseSync.selfDeleteUnlockedItem("HABIT", item.entityId)
                        }
                        "DELETE" -> {
                            if (activeCloudGroupId == null) supabaseSync.deleteHabit(item.entityId)
                            else supabaseSync.selfDeleteUnlockedItem("HABIT", item.entityId)
                        }
                        else -> {
                            val h = dao.getHabitById(item.entityId)?.toDomain()
                            if (h == null || h.isDefaultSeed) Result.success(Unit)
                            else supabaseSync.upsertHabit(h.copy(userId = authUid, groupId = activeCloudGroupId))
                        }
                    }
                }
                "DAILY_TASK" -> {
                    if (item.operation == "DELETE") {
                        supabaseSync.deleteDailyTask(item.entityId)
                    } else {
                        val t = dao.getDailyTaskById(item.entityId)?.toDomain()
                        if (t == null || t.isDefaultSeed) Result.success(Unit)
                        else supabaseSync.syncDailyTask(t.copy(userId = authUid, groupId = activeCloudGroupId))
                    }
                }
                "TIME_LOG" -> {
                    val tl = dao.observeTimeLogs().first()
                        .firstOrNull { it.dateIso == item.entityId && (it.userId == authUid || it.userId.isBlank()) }
                        ?.toDomain()
                    if (tl == null || tl.isDefaultSeed) Result.success(Unit)
                    else supabaseSync.upsertDailyTimeLog(authUid, tl)
                }
                "PRIVATE_INCOME" -> {
                    val income = item.payloadJson.toLongOrNull()
                    if (income == null) Result.success(Unit)
                    else supabaseSync.upsertPrivateIncome(authUid, income)
                }
                "DELETION_REQUEST" -> {
                    val req = dao.getDeletionRequestById(item.entityId)?.toDomain()
                    if (req == null || activeCloudGroupId == null) Result.success(Unit)
                    else supabaseSync.upsertDeletionRequest(
                        req.copy(groupId = activeCloudGroupId, requesterUserId = authUid)
                    )
                }
                "WEEKLY_SUBMISSION" -> {
                    val sub = dao.getSubmissionById(item.entityId)?.toDomain()
                    if (sub == null || activeCloudGroupId == null) Result.success(Unit)
                    else {
                        val myMemberId = dao.observeActiveMembers().first()
                            .firstOrNull { it.userId == authUid && it.groupId == activeCloudGroupId }
                            ?.id ?: sub.memberId
                        supabaseSync.syncWeeklySubmission(
                            sub.copy(groupId = activeCloudGroupId, memberId = myMemberId)
                        )
                    }
                }
                "SET_CAPTAIN" -> {
                    if (activeCloudGroupId == null) Result.success(Unit)
                    else supabaseSync.setSubTeamCaptain(
                        subTeamId = item.entityId,
                        memberId = item.payloadJson.takeIf { it.isNotBlank() }
                    )
                }
                "FUND_ENTRY" -> {
                    val entry = dao.getFundEntryById(item.entityId)?.toDomain()
                    if (entry == null || entry.isDefaultSeed || activeCloudGroupId == null) {
                        Result.success(Unit)
                    } else {
                        val myMemberId = dao.observeActiveMembers().first()
                            .firstOrNull { it.userId == authUid && it.groupId == activeCloudGroupId }
                            ?.id ?: entry.memberId
                        val safeId = runCatching { java.util.UUID.fromString(entry.id) }
                            .map { entry.id }
                            .getOrElse { CloudSnapshotHydrator.deterministicFundEntryId(myMemberId, entry.monthKey) }
                        supabaseSync.syncMonthlyFundEntry(
                            entry.copy(id = safeId, groupId = activeCloudGroupId, memberId = myMemberId)
                        )
                    }
                }
                "SADAQAH_DISBURSEMENT" -> {
                    val disb = dao.getSadaqahDisbursementById(item.entityId)?.toDomain()
                    if (disb == null || disb.isDefaultSeed || activeCloudGroupId == null) {
                        Result.success(Unit)
                    } else {
                        val safeMonthKey = disb.monthKey.ifBlank { java.time.YearMonth.now().toString() }
                        val safeId = runCatching { java.util.UUID.fromString(disb.id) }
                            .map { disb.id }
                            .getOrElse { CloudSnapshotHydrator.deterministicSadaqahId(activeCloudGroupId, safeMonthKey) }
                        supabaseSync.syncSadaqahDisbursement(
                            disbursement = disb.copy(id = safeId, groupId = activeCloudGroupId, monthKey = safeMonthKey),
                            publishedByUserId = authUid
                        )
                    }
                }
                else -> Result.success(Unit)
            }

            if (res.isSuccess) {
                dao.deleteOutboxItemById(item.id)
                processedCount++
            } else {
                val err = res.exceptionOrNull()
                if (isPermanentClientError(err)) {
                    // Drop permanently invalid outbox item (e.g., deleted parent FK or RLS locked),
                    // AND invalidate fingerprint cache so Step 5 ALWAYS pulls true server state
                    // (eliminating silent "ghost deletes" where local disappears but cloud retains the row!).
                    dao.deleteOutboxItemById(item.id)
                    lastSnapshotFingerprint = null
                    processedCount++
                } else {
                    if (firstTransientError == null) firstTransientError = err
                }
            }
        }

        // 4. Catch-up attachment (batched per table — OPT-02): if user is in an ACTIVE cloud group,
        //    ensure pre-group local non-seed Goals/Habits/Logs get stamped with `activeCloudGroupId`.
        if (activeCloudGroupId != null) {
            val unattachedGoals = dao.observeGoals().first()
                .filter { !it.isDefaultSeed && it.userId == authUid && it.groupId != activeCloudGroupId }
                .sortedBy { runCatching { GoalHorizon.valueOf(it.horizon).orderIndex }.getOrDefault(99) }
            val unattachedHabits = dao.observeHabits().first()
                .filter { !it.isDefaultSeed && it.userId == authUid && it.groupId != activeCloudGroupId }
            val unattachedLogs = dao.observeDailyProgressLogs().first()
                .filter { !it.isDefaultSeed && it.userId == authUid && it.groupId != activeCloudGroupId }

            unattachedGoals.groupBy { runCatching { GoalHorizon.valueOf(it.horizon).orderIndex }.getOrDefault(99) }
                .toSortedMap().values.forEach { horizonBatch ->
                    val updatedBatch = horizonBatch.map { it.copy(groupId = activeCloudGroupId) }
                    if (supabaseSync.upsertGoalsBatch(updatedBatch.map { it.toDomain() }).isSuccess) {
                        dao.upsertGoals(updatedBatch)
                        processedCount += updatedBatch.size
                    } else {
                        for (updated in updatedBatch) {
                            if (supabaseSync.upsertGoal(updated.toDomain()).isSuccess) {
                                dao.upsertGoal(updated)
                                processedCount++
                            }
                        }
                    }
                }
            if (unattachedHabits.isNotEmpty()) {
                val updatedBatch = unattachedHabits.map { it.copy(groupId = activeCloudGroupId) }
                if (supabaseSync.upsertHabitsBatch(updatedBatch.map { it.toDomain() }).isSuccess) {
                    dao.upsertHabits(updatedBatch)
                    processedCount += updatedBatch.size
                } else {
                    for (updated in updatedBatch) {
                        if (supabaseSync.upsertHabit(updated.toDomain()).isSuccess) {
                            dao.upsertHabit(updated)
                            processedCount++
                        }
                    }
                }
            }
            if (unattachedLogs.isNotEmpty()) {
                val updatedBatch = unattachedLogs.map { it.copy(groupId = activeCloudGroupId) }
                if (supabaseSync.syncDailyProgressLogsBatch(updatedBatch.map { it.toDomain() }).isSuccess) {
                    dao.upsertProgressLogs(updatedBatch)
                    processedCount += updatedBatch.size
                } else {
                    for (updated in updatedBatch) {
                        if (supabaseSync.syncDailyProgressLog(updated.toDomain()).isSuccess) {
                            dao.upsertProgressLog(updated)
                            processedCount++
                        }
                    }
                }
            }
        }

        // 5. Pull latest state from Supabase (1-RPC snapshot with fingerprint delta skip — OPT-01 & OPT-03)
        val knownFingerprint = if (processedCount == 0 && lastSnapshotUserId == authUid) {
            lastSnapshotFingerprint
        } else {
            null
        }
        val pullResult = supabaseSync.pullCloudSnapshot(authUid, knownFingerprint)
        if (pullResult.isFailure) {
            return Result.failure(pullResult.exceptionOrNull() ?: firstTransientError ?: IllegalStateException("Sync pull failed"))
        }
        val snap = pullResult.getOrThrow()
        lastSnapshotUserId = authUid
        if (!snap.fingerprint.isNullOrBlank()) {
            lastSnapshotFingerprint = snap.fingerprint
        }

        if (snap.unchanged) {
            // Server snapshot is byte-for-byte identical to what's already in Room: 0 disk writes!
            if (pushProgressOnlyIfGrouped) {
                val localGroupId = dao.observeVisibleGroupMembers().first()
                    .firstOrNull { it.userId == authUid && it.status == MemberStatus.ACTIVE.name }
                    ?.groupId
                if (localGroupId != null) {
                    val metrics = computeFreshProgressPercentages()
                    val progressKey = "$localGroupId|${metrics.weeklyOverallPercent}|${metrics.monthlyOverallPercent}|${metrics.goalCompletionPercent}|${metrics.habitCompletionPercent}"
                    if (progressKey != lastPushedProgressKey) {
                        if (supabaseSync.syncMyProgressPercentages(
                                groupId = localGroupId,
                                weeklyPct = metrics.weeklyOverallPercent,
                                monthlyPct = metrics.monthlyOverallPercent,
                                goalPct = metrics.goalCompletionPercent,
                                habitPct = metrics.habitCompletionPercent
                            ).isSuccess
                        ) {
                            lastPushedProgressKey = progressKey
                            lastSnapshotFingerprint = null // next pull sees updated %
                        }
                    }
                }
            }
            return firstTransientError?.let { Result.failure(it) } ?: Result.success(processedCount)
        }

        val remainingOutbox = dao.getPendingOutboxItems()
        val remainingOutboxIds = remainingOutbox.map { it.entityId }.toSet()
        val remainingOutboxTypes = remainingOutbox.map { it.entityType }.toSet()
        val pendingOverrideMemberIds = remainingOutbox
            .filter { it.entityType == "SET_MEMBER_OVERRIDE" }
            .map { it.entityId.substringBefore("|") }
            .toSet()

        snap.profile?.let { prof ->
            onProfileSynced(
                prof.fullName,
                prof.isSuperAdmin,
                snap.myPrivateFinance?.monthlyIncomeBdt?.toLong(),
                prof.trialStartDate,
                prof.trialEndDate,
                prof.programStartDate,
                "UPDATE_SCHEDULE" in remainingOutboxTypes
            )
        }

        if (snap.group != null) {
            onGroupSynced(
                snap.group.id,
                snap.group.name,
                snap.group.inviteCode,
                snap.group.managerId,
                snap.group.enabledFeatures.toSet(),
                "UPDATE_GROUP_FEATURES" in remainingOutboxTypes
            )
            onSubTeamsSynced(snap.subTeams, snap.members, "SET_CAPTAIN" in remainingOutboxTypes)
        } else {
            onNoActiveGroup(snap.hasPendingJoinMembership)
        }

        val overridesByMember = snap.featureOverrides.groupBy { it.groupMemberId }
        val incomesByUserId = snap.memberIncomes.associate { it.userId to it.monthlyIncomeBdt.toLong() }
        val existingMembersById = dao.observeVisibleGroupMembers().first().associateBy { it.id }

        // Build ancestor-aware blocked goal IDs so transient delete of a root goal does NOT resurrect children
        val remoteGoalParentById = snap.myGoals.associate { it.id to it.parentGoalId }
        fun isGoalOrAncestorPendingDelete(goalId: String): Boolean {
            var cur: String? = goalId
            val visited = HashSet<String>()
            while (cur != null && visited.add(cur)) {
                if (cur in remainingOutboxIds) return true
                cur = remoteGoalParentById[cur]
            }
            return false
        }

        database.withTransaction {
            if (snap.group != null && snap.members.isNotEmpty()) {
                val mappedMembers = snap.members.map { rm ->
                    val prev = existingMembersById[rm.id]
                    val ovMap = if (rm.id in pendingOverrideMemberIds && prev != null) {
                        prev.toDomain().featureOverrides
                    } else {
                        overridesByMember[rm.id].orEmpty().mapNotNull { ov ->
                            UnlockableFeature.entries.firstOrNull { it.name == ov.featureKey }
                                ?.let { it to ov.isUnlocked }
                        }.toMap()
                    }
                    GroupMember(
                        id = rm.id,
                        groupId = rm.groupId,
                        subTeamId = rm.subTeamId,
                        userId = rm.userId,
                        fullName = rm.fullName,
                        avatarInitials = rm.avatarInitials,
                        role = runCatching { MemberRole.valueOf(rm.role) }.getOrDefault(MemberRole.MEMBER),
                        status = runCatching { MemberStatus.valueOf(rm.status) }.getOrDefault(MemberStatus.ACTIVE),
                        currentMonthCompletionPercent = rm.monthlyCompletionPercent,
                        weeklyCompletionPercent = rm.weeklyCompletionPercent,
                        goalCompletionPercent = rm.goalCompletionPercent,
                        habitCompletionPercent = rm.habitCompletionPercent,
                        todayTasksCompleted = prev?.todayTasksCompleted ?: 0,
                        todayTasksTotal = prev?.todayTasksTotal ?: 0,
                        featureOverrides = ovMap,
                        trialStartDateIso = rm.trialStartDate,
                        trialEndDateIso = rm.trialEndDate,
                        programStartDateIso = rm.programStartDate,
                        visibleMonthlyIncomeBdt = incomesByUserId[rm.userId]
                    ).toEntity()
                }
                dao.deleteAllMembers()
                dao.upsertMembers(mappedMembers)
            } else if (snap.group == null) {
                dao.deleteAllMembers()
                dao.deleteAllSubmissions()
                dao.deleteAllDeletionRequests()
                dao.observeSadaqahDisbursements().first()
                    .filter { !it.isDefaultSeed && it.id !in remainingOutboxIds }
                    .forEach { stale -> dao.deleteSadaqahDisbursementById(stale.id) }
                dao.clearGroupIdOnGoals(authUid)
                dao.clearGroupIdOnHabits(authUid)
                dao.clearGroupIdOnProgressLogs(authUid)
                dao.clearGroupIdOnScheduleSlots(authUid)
            }

            // Reconcile Goals (active + archived soft-deleted goals; keep logs for archived goals so Undo restores progress!)
            val existingLocalGoals = dao.getAllGoalsRaw().map { it.toDomain() }
            val existingLocalGoalsById = existingLocalGoals.associateBy { it.id }
            val remoteGoalIds = snap.myGoals.map { it.id }.toSet()
            existingLocalGoals
                .filter { !it.isDefaultSeed && it.userId == authUid && it.id !in remoteGoalIds && it.id !in remainingOutboxIds }
                .forEach { stale ->
                    dao.deleteProgressLogsForGoal(stale.id)
                    dao.deleteScheduleSlotsForGoal(stale.id)
                    dao.deleteGoalById(stale.id)
                }
            val hydratedRemoteGoals = CloudSnapshotHydrator.hydrateGoals(
                remoteGoals = snap.myGoals.filter { !isGoalOrAncestorPendingDelete(it.id) },
                existingLocalGoalsById = existingLocalGoalsById
            ).sortedBy { it.horizon.orderIndex }
            if (hydratedRemoteGoals.isNotEmpty()) {
                dao.upsertGoals(hydratedRemoteGoals.map { it.toEntity() })
            }

            // Build combined goals lookup (fresh remote + preserved local outbox goals) for hydrating slots, logs, tasks
            val allGoalsById = LinkedHashMap<String, SmartGoal>(existingLocalGoalsById.size + hydratedRemoteGoals.size)
            existingLocalGoalsById.values.filter { it.id in remainingOutboxIds || it.id in remoteGoalIds }
                .forEach { allGoalsById[it.id] = it }
            hydratedRemoteGoals.forEach { allGoalsById[it.id] = it }

            // Reconcile Schedule Slots (hydrate weeklyGoalTitle from goals)
            val existingLocalSlots = dao.observeScheduleSlots().first().map { it.toDomain() }
            val existingLocalSlotsById = existingLocalSlots.associateBy { it.id }
            val remoteSlotIds = snap.myScheduleSlots.map { it.id }.toSet()
            existingLocalSlots
                .filter { !it.isDefaultSeed && it.userId == authUid && it.id !in remoteSlotIds && it.id !in remainingOutboxIds }
                .forEach { stale -> dao.deleteScheduleSlotById(stale.id) }
            val hydratedRemoteSlots = snap.myScheduleSlots
                .filter { it.id !in remainingOutboxIds }
                .map { rs ->
                    CloudSnapshotHydrator.hydrateScheduleSlot(
                        remote = rs,
                        goalsById = allGoalsById,
                        existingLocalSlot = existingLocalSlotsById[rs.id]
                    )
                }
            if (hydratedRemoteSlots.isNotEmpty()) {
                dao.upsertScheduleSlots(hydratedRemoteSlots.map { it.toEntity() })
            }

            val allSlotsById = LinkedHashMap<String, WeeklyScheduleSlot>(existingLocalSlotsById.size + hydratedRemoteSlots.size)
            existingLocalSlotsById.values.filter { it.id in remainingOutboxIds || it.id in remoteSlotIds }
                .forEach { allSlotsById[it.id] = it }
            hydratedRemoteSlots.forEach { allSlotsById[it.id] = it }

            // Reconcile Progress Logs (hydrate scheduleSlotTitle & real goal unitLabel)
            val existingLocalLogs = dao.observeDailyProgressLogs().first().map { it.toDomain() }
            val existingLocalLogsById = existingLocalLogs.associateBy { it.id }
            val remoteLogIds = snap.myProgressLogs.map { it.id }.toSet()
            existingLocalLogs
                .filter { !it.isDefaultSeed && it.userId == authUid && it.id !in remoteLogIds && it.id !in remainingOutboxIds }
                .forEach { stale -> dao.deleteProgressLogById(stale.id) }
            val hydratedRemoteLogs = snap.myProgressLogs
                .filter { it.id !in remainingOutboxIds }
                .map { rl ->
                    CloudSnapshotHydrator.hydrateProgressLog(
                        remote = rl,
                        goalsById = allGoalsById,
                        slotsById = allSlotsById,
                        existingLocalLog = existingLocalLogsById[rl.id]
                    ).toEntity()
                }
            if (hydratedRemoteLogs.isNotEmpty()) dao.upsertProgressLogs(hydratedRemoteLogs)

            // Reconcile Habits (upsert remote + prune habits deleted remotely by Manager/another device)
            val remoteHabitIds = snap.myHabits.map { it.id }.toSet()
            dao.observeHabits().first()
                .filter { !it.isDefaultSeed && it.userId == authUid && it.id !in remoteHabitIds && it.id !in remainingOutboxIds }
                .forEach { stale -> dao.deleteHabitById(stale.id) }
            val remoteHabits = snap.myHabits
                .filter { it.id !in remainingOutboxIds }
                .map { rh -> rh.toDomainHabit().toEntity() }
            if (remoteHabits.isNotEmpty()) dao.upsertHabits(remoteHabits)

            // Reconcile Daily Tasks (hydrate weeklyGoalTitle & real lifePriority from linked goal)
            val existingLocalTasks = dao.observeDailyTasks().first().map { it.toDomain() }
            val existingLocalTasksById = existingLocalTasks.associateBy { it.id }
            val remoteTaskIds = snap.myDailyTasks.map { it.id }.toSet()
            existingLocalTasks
                .filter { !it.isDefaultSeed && it.userId == authUid && it.id !in remoteTaskIds && it.id !in remainingOutboxIds }
                .forEach { stale -> dao.deleteDailyTaskById(stale.id) }
            val hydratedRemoteTasks = snap.myDailyTasks
                .filter { it.id !in remainingOutboxIds }
                .map { rt ->
                    CloudSnapshotHydrator.hydrateDailyTask(
                        remote = rt,
                        goalsById = allGoalsById,
                        existingLocalTask = existingLocalTasksById[rt.id]
                    ).toEntity()
                }
            if (hydratedRemoteTasks.isNotEmpty()) dao.upsertDailyTasks(hydratedRemoteTasks)

            // Reconcile Daily Time Logs (user-scoped PK + prune remote deletions)
            val remoteTimeDates = snap.myTimeLogs.map { it.dateIso }.toSet()
            dao.observeTimeLogs().first()
                .filter { !it.isDefaultSeed && (it.userId == authUid || it.userId.isBlank()) && it.dateIso !in remoteTimeDates && it.dateIso !in remainingOutboxIds }
                .forEach { stale -> dao.deleteTimeLog(stale.userId, stale.dateIso) }
            snap.myTimeLogs
                .filter { it.dateIso !in remainingOutboxIds }
                .forEach { tl ->
                    dao.deleteTimeLog("", tl.dateIso)
                    dao.upsertTimeLog(
                        DailyTimeLog(
                            dateIso = tl.dateIso,
                            plannedMinutes = tl.plannedMinutes,
                            actualMinutes = tl.actualMinutes,
                            note = tl.note,
                            isDefaultSeed = false,
                            userId = tl.userId.ifBlank { authUid }
                        ).toEntity()
                    )
                }

            if (snap.group != null) {
                val pendingSubs = dao.observeWeeklySubmissions().first().filter { it.id in remainingOutboxIds }
                val memberById = snap.members.associateBy { it.id }
                val mappedSubs = snap.weeklySubmissions
                    .filter { it.id !in remainingOutboxIds }
                    .map { ws ->
                        val author = memberById[ws.groupMemberId]
                        WeeklySubmission(
                            id = ws.id,
                            groupId = ws.groupId,
                            subTeamId = ws.subTeamId,
                            memberId = ws.groupMemberId,
                            memberName = author?.fullName ?: "Member",
                            memberInitials = author?.avatarInitials ?: "AO",
                            weekLabel = ws.weekLabel,
                            weeklyTarget = ws.weeklyTarget,
                            completedSummary = ws.completedSummary,
                            completionPercentage = ws.completionPercentage,
                            isTargetMet = ws.isTargetMet,
                            whyNotMet = ws.whyNotMet,
                            nextWeekImprovement = ws.nextWeekImprovement,
                            encouragementsCount = ws.encouragementsCount,
                            captainVerified = ws.captainVerified,
                            submittedTimeLabel = ""
                        ).toEntity()
                    }
                dao.deleteAllSubmissions()
                if (mappedSubs.isNotEmpty()) dao.upsertSubmissions(mappedSubs)
                if (pendingSubs.isNotEmpty()) dao.upsertSubmissions(pendingSubs)

                val pendingDels = dao.observeDeletionRequests().first().filter { it.id in remainingOutboxIds }
                val remoteDeletions = snap.deletionRequests.map { dr ->
                    DeletionRequest(
                        id = dr.id,
                        groupId = dr.groupId,
                        requesterUserId = dr.requesterUserId,
                        requesterName = dr.requesterName,
                        targetType = runCatching { DeletionTargetType.valueOf(dr.targetType) }
                            .getOrDefault(DeletionTargetType.GOAL),
                        targetId = dr.targetId,
                        targetTitle = dr.targetTitle,
                        targetMeta = dr.targetMeta,
                        reason = dr.reason,
                        status = runCatching { DeletionRequestStatus.valueOf(dr.status) }
                            .getOrDefault(DeletionRequestStatus.PENDING),
                        createdDateIso = dr.createdDateIso
                    ).toEntity()
                }
                dao.deleteAllDeletionRequests()
                if (remoteDeletions.isNotEmpty()) {
                    dao.upsertDeletionRequests(remoteDeletions)
                    snap.deletionRequests
                        .filter { it.status == "APPROVED" }
                        .forEach { approved ->
                            if (approved.targetType == "GOAL") dao.deleteGoalById(approved.targetId)
                            else if (approved.targetType == "HABIT") dao.deleteHabitById(approved.targetId)
                        }
                }
                if (pendingDels.isNotEmpty()) dao.upsertDeletionRequests(pendingDels)

                // Reconcile My Monthly Fund Entries (strictly own member rows; preserve pending outbox & current active draft)
                val existingLocalFundEntries = dao.observeFundEntries().first().map { it.toDomain() }
                val existingFundById = existingLocalFundEntries.associateBy { it.id }
                val existingFundByMonthKey = existingLocalFundEntries
                    .filter { !it.isDefaultSeed }
                    .associateBy { it.monthKey }
                val hydratedFundEntries = snap.myFundEntries
                    .filter { it.id !in remainingOutboxIds }
                    .map { rf ->
                        CloudSnapshotHydrator.hydrateFundEntry(
                            remote = rf,
                            existingLocalEntry = existingFundById[rf.id] ?: existingFundByMonthKey[rf.monthKey]
                        ).toEntity()
                    }
                if (hydratedFundEntries.isNotEmpty()) {
                    // Remove default seed fund entries once real cloud fund history arrives
                    dao.deleteAllDefaultFundEntries()
                    val remoteFundMonthKeys = snap.myFundEntries.map { it.monthKey }.toSet()
                    val remoteFundIds = snap.myFundEntries.map { it.id }.toSet()
                    existingLocalFundEntries
                        .filter {
                            !it.isDefaultSeed &&
                                it.id !in remainingOutboxIds &&
                                it.id !in remoteFundIds &&
                                it.monthKey in remoteFundMonthKeys
                        }
                        .forEach { dup -> dao.deleteFundEntryById(dup.id) }
                    dao.upsertFundEntries(hydratedFundEntries)
                }

                // Reconcile Group Sadaqah Disbursements (shared across all active group members)
                val existingLocalSadaqah = dao.observeSadaqahDisbursements().first().map { it.toDomain() }
                val existingSadaqahById = existingLocalSadaqah.associateBy { it.id }
                val existingSadaqahByMonth = existingLocalSadaqah
                    .filter { !it.isDefaultSeed && it.monthKey.isNotBlank() }
                    .associateBy { it.monthKey }
                val remoteSadaqahIds = snap.sadaqahDisbursements.map { it.id }.toSet()
                existingLocalSadaqah
                    .filter { !it.isDefaultSeed && it.id !in remoteSadaqahIds && it.id !in remainingOutboxIds }
                    .forEach { stale -> dao.deleteSadaqahDisbursementById(stale.id) }
                val hydratedSadaqah = snap.sadaqahDisbursements
                    .filter { it.id !in remainingOutboxIds }
                    .map { rs ->
                        CloudSnapshotHydrator.hydrateSadaqahDisbursement(
                            remote = rs,
                            membersById = memberById,
                            existingLocal = existingSadaqahById[rs.id] ?: existingSadaqahByMonth[rs.monthKey]
                        ).toEntity()
                    }
                if (hydratedSadaqah.isNotEmpty()) {
                    dao.deleteAllDefaultSadaqahDisbursements()
                    dao.upsertSadaqahDisbursements(hydratedSadaqah)
                }
            }

            // Reconcile Pending Group Invitations (incoming for ANY user + outgoing for active Group Managers)
            val incomingEntities = snap.incomingInvitations
                .filter { it.status == "PENDING" }
                .map { ri ->
                    GroupInvitation(
                        id = ri.id,
                        groupId = ri.groupId,
                        groupName = ri.groupName,
                        subTeamId = ri.subTeamId,
                        invitedUserId = ri.invitedUserId,
                        invitedEmail = ri.invitedEmail,
                        invitedUserName = ri.invitedUserName,
                        invitedByUserId = ri.invitedByUserId,
                        invitedByName = ri.invitedByName,
                        status = ri.status,
                        isIncoming = true
                    ).toEntity()
                }
            val sentEntities = snap.sentInvitations
                .filter { it.status == "PENDING" && it.invitedUserId != authUid }
                .map { rs ->
                    GroupInvitation(
                        id = rs.id,
                        groupId = rs.groupId,
                        groupName = rs.groupName,
                        subTeamId = rs.subTeamId,
                        invitedUserId = rs.invitedUserId,
                        invitedEmail = rs.invitedEmail,
                        invitedUserName = rs.invitedUserName,
                        invitedByUserId = rs.invitedByUserId,
                        invitedByName = rs.invitedByName,
                        status = rs.status,
                        isIncoming = false
                    ).toEntity()
                }
            dao.deleteAllGroupInvitations()
            val allInvitations = incomingEntities + sentEntities
            if (allInvitations.isNotEmpty()) {
                dao.upsertGroupInvitations(allInvitations)
            }

            // Reconcile Pending Goal Restore (Undo) Requests
            val incomingRestoreEntities = snap.incomingRestoreRequests
                .filter { it.status == "PENDING" }
                .map { rr ->
                    GoalRestoreRequest(
                        id = rr.id,
                        groupId = rr.groupId,
                        goalId = rr.goalId,
                        goalTitle = rr.goalTitle,
                        goalHorizon = runCatching { GoalHorizon.valueOf(rr.goalHorizon) }.getOrDefault(GoalHorizon.WEEKLY),
                        targetUserId = rr.targetUserId,
                        requestedByUserId = rr.requestedByUserId,
                        requestedByName = rr.requestedByName,
                        reason = rr.reason,
                        status = rr.status,
                        createdAtIso = rr.createdAt,
                        isIncoming = true
                    ).toEntity()
                }
            val sentRestoreEntities = snap.sentRestoreRequests
                .filter { it.status == "PENDING" && it.targetUserId != authUid }
                .map { rr ->
                    GoalRestoreRequest(
                        id = rr.id,
                        groupId = rr.groupId,
                        goalId = rr.goalId,
                        goalTitle = rr.goalTitle,
                        goalHorizon = runCatching { GoalHorizon.valueOf(rr.goalHorizon) }.getOrDefault(GoalHorizon.WEEKLY),
                        targetUserId = rr.targetUserId,
                        requestedByUserId = rr.requestedByUserId,
                        requestedByName = rr.requestedByName,
                        reason = rr.reason,
                        status = rr.status,
                        createdAtIso = rr.createdAt,
                        isIncoming = false
                    ).toEntity()
                }
            dao.deleteAllGoalRestoreRequests()
            val allRestoreRequests = incomingRestoreEntities + sentRestoreEntities
            if (allRestoreRequests.isNotEmpty()) {
                dao.upsertGoalRestoreRequests(allRestoreRequests)
            }
        }

        // 6. Compute & push TRUE post-reconciliation Weekly %, Monthly %, Goal % & Habit % (only if changed!)
        if (snap.group != null && pushProgressOnlyIfGrouped) {
            val metrics = computeFreshProgressPercentages()
            val progressKey = "${snap.group.id}|${metrics.weeklyOverallPercent}|${metrics.monthlyOverallPercent}|${metrics.goalCompletionPercent}|${metrics.habitCompletionPercent}"
            val remoteMe = snap.members.firstOrNull { it.userId == authUid }
            val remoteMatches = remoteMe != null &&
                remoteMe.weeklyCompletionPercent == metrics.weeklyOverallPercent &&
                remoteMe.monthlyCompletionPercent == metrics.monthlyOverallPercent &&
                remoteMe.goalCompletionPercent == metrics.goalCompletionPercent &&
                remoteMe.habitCompletionPercent == metrics.habitCompletionPercent
            if (!remoteMatches && progressKey != lastPushedProgressKey) {
                if (supabaseSync.syncMyProgressPercentages(
                        groupId = snap.group.id,
                        weeklyPct = metrics.weeklyOverallPercent,
                        monthlyPct = metrics.monthlyOverallPercent,
                        goalPct = metrics.goalCompletionPercent,
                        habitPct = metrics.habitCompletionPercent
                    ).isSuccess
                ) {
                    lastPushedProgressKey = progressKey
                    lastSnapshotFingerprint = null
                }
            } else if (remoteMatches) {
                lastPushedProgressKey = progressKey
            }
            dao.observeVisibleGroupMembers().first()
                .firstOrNull { it.userId == authUid }
                ?.let { me ->
                    if (me.weeklyCompletionPercent != metrics.weeklyOverallPercent ||
                        me.currentMonthCompletionPercent != metrics.monthlyOverallPercent ||
                        me.goalCompletionPercent != metrics.goalCompletionPercent ||
                        me.habitCompletionPercent != metrics.habitCompletionPercent
                    ) {
                        dao.upsertMember(
                            me.copy(
                                weeklyCompletionPercent = metrics.weeklyOverallPercent,
                                currentMonthCompletionPercent = metrics.monthlyOverallPercent,
                                goalCompletionPercent = metrics.goalCompletionPercent,
                                habitCompletionPercent = metrics.habitCompletionPercent
                            )
                        )
                    }
                }
        }

        return firstTransientError?.let { Result.failure(it) } ?: Result.success(processedCount)
    }

    private fun isPermanentClientError(err: Throwable?): Boolean {
        if (err == null) return false
        // Never classify network/transport I/O failures as permanent client errors!
        if (err is java.io.IOException || err.cause is java.io.IOException) return false
        val msg = err.message.orEmpty().lowercase()
        if (msg.isBlank()) return false
        if (msg.contains("unable to resolve host") ||
            msg.contains("failed to connect") ||
            msg.contains("timeout") ||
            msg.contains("socket") ||
            msg.contains("network")
        ) return false
        return msg.contains("row-level security") ||
            msg.contains("violates foreign key") ||
            msg.contains("violates check constraint") ||
            msg.contains("violates not-null") ||
            msg.contains("authorization required") ||
            msg.contains("invalid group invite code") ||
            msg.contains("declined") ||
            msg.contains("no longer pending") ||
            msg.contains("cannot remove") ||
            msg.contains("cannot demote") ||
            msg.contains("locked by group manager") ||
            msg.contains("not currently an active manager") ||
            msg.contains("only manager") ||
            msg.contains("cannot detach") ||
            msg.contains("pgrst116") ||
            msg.contains("permission denied")
    }
}

internal fun RemoteGoalDto.toDomainGoal(): SmartGoal = SmartGoal(
    id = id,
    userId = userId,
    groupId = groupId,
    parentGoalId = parentGoalId,
    horizon = runCatching { GoalHorizon.valueOf(horizon) }.getOrDefault(GoalHorizon.WEEKLY),
    lifePriority = LifePriority.fromStored(lifePriority),
    priorityRank = runCatching { GoalPriorityRank.valueOf(priorityRank) }
        .getOrDefault(GoalPriorityRank.PRIMARY_MUST_DO),
    periodLabel = periodLabel,
    title = title,
    measurableMetric = measurableMetric,
    targetValue = targetValue,
    currentValue = currentValue,
    unit = unit,
    startDateIso = startDate,
    dueDateIso = dueDate.orEmpty(),
    reflection = GoalReflection(whyImportant = whyImportant),
    isDefaultSeed = false,
    deletedAtIso = deletedAt,
    deletedByUserId = deletedBy,
    deleteReason = deleteReason
)

internal fun RemoteScheduleSlotDto.toDomainSlot(): WeeklyScheduleSlot {
    val parsedDays = daysOfWeek.mapNotNull { raw ->
        RoutineDay.entries.firstOrNull {
            it.shortEn.equals(raw.trim(), ignoreCase = true) || it.name.equals(raw.trim(), ignoreCase = true)
        }
    }.toSet().ifEmpty { setOf(RoutineDay.entries.first()) }
    return WeeklyScheduleSlot(
        id = id,
        userId = userId,
        groupId = groupId,
        weeklyGoalId = weeklyGoalId,
        weeklyGoalTitle = "",
        title = title,
        slotType = runCatching { ScheduleSlotType.valueOf(slotType) }.getOrDefault(ScheduleSlotType.FIXED_TIME),
        timeLabel = timeLabel,
        daysOfWeek = parsedDays,
        priorityRank = runCatching { GoalPriorityRank.valueOf(priorityRank) }
            .getOrDefault(GoalPriorityRank.PRIMARY_MUST_DO),
        isDefaultSeed = false
    )
}

internal fun RemoteHabitDto.toDomainHabit(): Habit {
    val parsedDays = scheduledDaysCsv.split(",")
        .mapNotNull { raw -> RoutineDay.entries.firstOrNull { it.name == raw.trim() } }
        .toSet()
        .ifEmpty { RoutineDay.entries.take(targetDaysPerWeek.coerceIn(1, 7)).toSet() }
    val parsedDates = completedDatesCsv.split(",")
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toSet()
    val weekFlags = completedDaysCsv.split(",")
        .map { it.trim().equals("true", ignoreCase = true) }
        .let { if (it.size == 7) it else List(7) { false } }
    val parsedMode = runCatching { HabitMeasurementMode.valueOf(measurementMode) }
        .getOrDefault(HabitMeasurementMode.CHECKBOX)
    val parsedUnits: Map<String, Double> = runCatching {
        kotlinx.serialization.json.Json.decodeFromString<Map<String, Double>>(dailyLoggedUnitsJson)
    }.getOrDefault(emptyMap())
    return Habit(
        id = id,
        userId = userId,
        groupId = groupId,
        lifePriority = LifePriority.fromStored(lifePriority),
        tier = runCatching { HabitTier.valueOf(tier) }.getOrDefault(HabitTier.FIRST_MUST_DO),
        title = title,
        targetDaysPerWeek = parsedDays.size,
        completedDaysThisWeek = weekFlags,
        scheduledDays = parsedDays,
        completedDates = parsedDates,
        currentStreakDays = currentStreakDays,
        isDefaultSeed = false,
        measurementMode = parsedMode,
        dailyTargetValue = if (dailyTargetValue > 0.0) dailyTargetValue else 1.0,
        unit = unit,
        dailyLoggedUnits = parsedUnits
    )
}
