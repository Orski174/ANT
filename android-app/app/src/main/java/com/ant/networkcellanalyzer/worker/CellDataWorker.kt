package com.ant.networkcellanalyzer.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.ant.networkcellanalyzer.data.local.CellDataCollector
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Background worker that collects cell data every 10 seconds and sends it to the server.
 *
 * WorkManager's minimum interval is 15 minutes for [PeriodicWorkRequest].
 * For a 10-second cadence we use a [OneTimeWorkRequest] that re-enqueues itself on completion.
 *
 * Note: In a real production app you might use a foreground service + coroutine loop for
 *       sub-minute intervals instead.
 */
@HiltWorker
class CellDataWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repository: CellDataRepository,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val collector = CellDataCollector(applicationContext)
        val measurement = collector.collect() ?: return Result.success() // nothing to report

        return when (repository.submitMeasurement(measurement).isSuccess) {
            true -> {
                // Re-enqueue the next iteration so collection repeats every ~10 seconds
                schedule(applicationContext)
                Result.success()
            }
            false -> Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "cell_data_collection"
        private const val REPEAT_INTERVAL_SECONDS = 10L

        /**
         * Schedules a repeating one-shot worker chain that approximates a 10-second interval.
         * The first run is enqueued immediately; each run re-enqueues itself on success.
         */
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<CellDataWorker>()
                .setConstraints(constraints)
                .setInitialDelay(REPEAT_INTERVAL_SECONDS, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
