package com.feldman.ha.widgets

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class WidgetSyncWatchdog(context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        if (!WidgetRefreshScheduler.hasWidgets(applicationContext)) return Result.success()
        return try {
            WidgetRegistry.init(applicationContext)
            WidgetRefreshScheduler.startInProcessLoop(applicationContext)
            updateFactoryWidgets(applicationContext, refreshFromApi = true)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WidgetNetworkGate.reportFailure(applicationContext, e, "watchdog")
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "WidgetSyncWatchdog"

        fun schedule(context: Context) {
            if (!WidgetRefreshScheduler.hasWidgets(context)) {
                cancel(context)
                return
            }
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WidgetSyncWatchdog>(15, TimeUnit.MINUTES).build()
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
