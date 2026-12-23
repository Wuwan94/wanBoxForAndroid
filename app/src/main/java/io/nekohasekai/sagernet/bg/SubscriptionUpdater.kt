// @author 雾晚
package io.nekohasekai.sagernet.bg

import kotlinx.coroutines.launch
import io.nekohasekai.sagernet.SagerNet
import android.content.Context
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy.UPDATE
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkerParameters
import androidx.work.multiprocess.RemoteCoroutineWorker
import androidx.work.multiprocess.RemoteListenableWorker
import androidx.work.multiprocess.RemoteWorkManager
import androidx.work.multiprocess.RemoteWorkerService
import androidx.work.Constraints
import androidx.work.NetworkType
import io.nekohasekai.sagernet.utils.awaitCancellable
import kotlinx.coroutines.CancellationException
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.group.SubscriptionUpdateHistory
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object SubscriptionUpdater {

    private const val WORK_NAME = "SubscriptionUpdater"

    // @author 雾晚: per-group failure backoff, worker memory only. A dead subscription
    // server no longer gets hammered every cycle; success resets the count.
    private data class Backoff(var consecutiveFailures: Int = 0, var notBefore: Long = 0L)
    private val backoffMap = HashMap<Long, Backoff>()
    private val backoffMutex = Mutex()

    private fun backoffDelayMs(failures: Int): Long = when {
        failures <= 1 -> 5 * 60_000L
        failures == 2 -> 15 * 60_000L
        failures == 3 -> 30 * 60_000L
        failures == 4 -> 60 * 60_000L
        else -> 2 * 60 * 60_000L
    }

    suspend fun shouldBackoff(groupId: Long): Boolean = backoffMutex.withLock {
        val b = backoffMap[groupId] ?: return false
        System.currentTimeMillis() < b.notBefore
    }

    suspend fun recordUpdateResult(groupId: Long, success: Boolean) = backoffMutex.withLock {
        if (success) {
            backoffMap.remove(groupId)
        } else {
            val b = backoffMap.getOrPut(groupId) { Backoff() }
            b.consecutiveFailures++
            b.notBefore = System.currentTimeMillis() + backoffDelayMs(b.consecutiveFailures)
            Logs.i("SubscriptionUpdater: group $groupId failed ${b.consecutiveFailures}x, backing off")
        }
    }

    /**
     * L3: groups whose subscription is usable for auto-update. The
     * subscription column is nullable in the database (legacy rows, failed
     * migrations or interrupted writes can leave it null), so scheduling and
     * the worker must go through this filter instead of dereferencing it
     * with !!. A null [SubscriptionBean.autoUpdate] counts as disabled,
     * matching [SubscriptionBean.initializeDefaultValues].
     */
    internal fun activeSubscriptions(
        groups: List<ProxyGroup>,
    ): List<Pair<ProxyGroup, SubscriptionBean>> = groups.mapNotNull { group ->
        val subscription = group.subscription ?: return@mapNotNull null
        if (subscription.autoUpdate != true) return@mapNotNull null
        group to subscription
    }

    /**
     * L3: schedule entry for [subscription]; null boxed fields fall back to
     * the [SubscriptionBean.initializeDefaultValues] defaults (1440 minutes /
     * never updated) instead of NPE-ing on unboxing.
     */
    internal fun scheduleEntry(subscription: SubscriptionBean): SubscriptionSchedule.Entry =
        SubscriptionSchedule.Entry(
            intervalMinutes = subscription.autoUpdateDelay ?: SubscriptionSchedule.DEFAULT_INTERVAL_MINUTES,
            lastUpdatedSeconds = subscription.lastUpdated ?: 0,
        )

    private suspend fun applyAutoUpdateResult(groupId: Long, outcome: GroupUpdater.UpdateOutcome) {
        when (outcome) {
            GroupUpdater.UpdateOutcome.SUCCESS -> recordUpdateResult(groupId, true)
            GroupUpdater.UpdateOutcome.FAILED -> recordUpdateResult(groupId, false)
            GroupUpdater.UpdateOutcome.SKIPPED -> Logs.d("SubscriptionUpdater: update skipped id=$groupId, backoff untouched")
        }
    }

    private suspend fun cancelUpdaterWork(workManager: RemoteWorkManager) {
        try { workManager.cancelUniqueWork(WORK_NAME).awaitCancellable() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { Logs.w("SubscriptionUpdater: cancel work failed", e) }
    }

    suspend fun reconfigureUpdater() {
        // L2: orphan sweep for "last update" history records whose group is
        // gone (a refresh racing a group deletion can rewrite one after the
        // best-effort delete). reconfigureUpdater is the lowest-frequency
        // existing hook that already runs at boot (BootReceiver) and after
        // every group mutation; the sweep is failure-isolated, does its
        // blocking group read on IO, and must never break scheduling.
        try {
            val existingGroupIds = withContext(Dispatchers.IO) {
                SagerDatabase.groupDao.allGroups().mapTo(HashSet()) { it.id }
            }
            SubscriptionUpdateHistory.sweepOrphanedRecords(existingGroupIds)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Logs.w("SubscriptionUpdater: orphan history sweep failed (${e.javaClass.simpleName})")
        }
        // B2/O5: the scheduler stays on the :bg cross-process RemoteWorkManager.
        // Moving it to the main-process WorkManager (upstream 8.6) needs a new
        // serviceState source for UpdateTask and is pending a user decision (2.4);
        // until then only the dialog (2.2) and catch-up triggers (2.3) change.
        val workManager = RemoteWorkManager.getInstance(app)
        val subscriptions = activeSubscriptions(SagerDatabase.groupDao.subscriptions())
        if (subscriptions.isEmpty()) {
            cancelUpdaterWork(workManager)
            Logs.d("SubscriptionUpdater: no auto-update subscriptions, work cancelled")
            return
        }

        // plan() is only null for an empty entry list, which the isEmpty check
        // above already excluded; still treat null as "nothing schedulable"
        // instead of force-unwrapping it.
        val plan = SubscriptionSchedule.plan(
            subscriptions.map { (_, subscription) -> scheduleEntry(subscription) },
            System.currentTimeMillis() / 1000L,
        ) ?: run {
            cancelUpdaterWork(workManager)
            Logs.d("SubscriptionUpdater: no schedulable subscriptions, work cancelled")
            return
        }
        val minDelay = plan.intervalMinutes
        val minInitDelay = plan.initialDelaySeconds

        // main process
        try {
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                UPDATE,
                PeriodicWorkRequest.Builder(UpdateTask::class.java, minDelay, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true).build())
                    .setInputData(
                        Data.Builder()
                            // Run the worker in the :bg process (RemoteWorkerService),
                            // where DataStore.serviceState is maintained by BaseService.
                            .putString(
                                RemoteListenableWorker.ARGUMENT_PACKAGE_NAME,
                                app.packageName
                            )
                            .putString(
                                RemoteListenableWorker.ARGUMENT_CLASS_NAME,
                                RemoteWorkerService::class.java.name
                            )
                            .build()
                    )
                    .apply {
                        if (minInitDelay > 0) setInitialDelay(minInitDelay, TimeUnit.SECONDS)
                    }
                    .build()
            ).awaitCancellable()
            Logs.d("SubscriptionUpdater: work enqueued")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logs.w("SubscriptionUpdater: enqueue work failed", e)
        }
    }

    /**
     * B2/O5: catch-up check for due subscriptions, called when the user enters the
     * subscription group page ([onlyIfConnected] = false) and when the proxy
     * connects ([onlyIfConnected] = true). Unlike the upstream 8.6 version, this
     * respects wanBox's per-group failure backoff: a group inside its backoff
     * window is skipped and the backoff is left untouched. Due-ness is decided by
     * [SubscriptionSchedule.isDue]; undue subscriptions are never updated early.
     * Runs on the default dispatcher; failures are logged, never thrown.
     */
    fun checkPendingUpdates(onlyIfConnected: Boolean = false) {
        SagerNet.application.applicationScope.launch(Dispatchers.Default) {
            // @author 雾晚: cancellation propagates; only real failures are logged (by class only).
            try {
                val now = System.currentTimeMillis() / 1000L
                var subscriptions = SagerDatabase.groupDao.subscriptions()
                    .filter { it.subscription?.autoUpdate == true && !it.subscription?.link.isNullOrBlank() }

                if (onlyIfConnected) {
                    // Only subscriptions that require a connection are due for a
                    // connect-time catch-up; the periodic worker covers the rest.
                    subscriptions = subscriptions.filter { it.subscription?.updateWhenConnectedOnly == true }
                } else if (!DataStore.serviceState.connected) {
                    subscriptions = subscriptions.filter { it.subscription?.updateWhenConnectedOnly != true }
                }

                for (profile in subscriptions) {
                    val subscription = profile.subscription ?: continue
                    if (!SubscriptionSchedule.isDue(scheduleEntry(subscription), now)) {
                        Logs.d("SubscriptionUpdater: not due yet id=" + profile.id)
                        continue
                    }
                    if (shouldBackoff(profile.id)) {
                        Logs.d("SubscriptionUpdater: backing off id=" + profile.id)
                        continue
                    }
                    Logs.d("SubscriptionUpdater: executing pending update id=" + profile.id)
                    val outcome = GroupUpdater.executeUpdate(profile, false)
                    applyAutoUpdateResult(profile.id, outcome)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Throwable) {
                Logs.w("SubscriptionUpdater: checkPendingUpdates failed (${e.javaClass.simpleName})")
            }
        }
    }

    class UpdateTask(
        appContext: Context, params: WorkerParameters
    ) : RemoteCoroutineWorker(appContext, params) {

        override suspend fun doRemoteWork(): Result {
            Logs.d("SubscriptionUpdater: work started, serviceState=${DataStore.serviceState}")
            var subscriptions = activeSubscriptions(SagerDatabase.groupDao.subscriptions())
            if (!DataStore.serviceState.connected) {
                Logs.d("work: not connected")
                // Only subscriptions that do not require a connection may run
                // now; a null flag counts as false (the bean default), the
                // same rule checkPendingUpdates applies.
                subscriptions = subscriptions.filter { (_, subscription) ->
                    subscription.updateWhenConnectedOnly != true
                }
            }

            for ((profile, subscription) in subscriptions) {
                val nowSeconds = System.currentTimeMillis() / 1000L
                if (!SubscriptionSchedule.isDue(scheduleEntry(subscription), nowSeconds)) {
                    Logs.d("work: not updating id=" + profile.id)
                    continue
                }
                Logs.d("work: updating id=" + profile.id)

                if (shouldBackoff(profile.id)) {
                    Logs.d("work: backing off id=" + profile.id)
                    continue
                }
                val outcome = GroupUpdater.executeUpdate(profile, false)
                applyAutoUpdateResult(profile.id, outcome)
            }
            return Result.success()
        }
    }

}
