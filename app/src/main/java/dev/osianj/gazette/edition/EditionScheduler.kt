package dev.osianj.gazette.edition

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.osianj.gazette.GazetteApp
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Schedules the overnight edition once a day at the chosen time (or as close as Android allows). */
class EditionScheduler(private val context: Context) {

    /** [reset] after the time changes; otherwise an existing schedule is left alone. */
    fun schedule(time: LocalTime, reset: Boolean = false) {
        val request = PeriodicWorkRequestBuilder<EditionWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayUntil(ZonedDateTime.now(), time).toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            if (reset) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        const val WORK_NAME = "overnight-edition"

        /** Time from [now] to the next [time] of day: later today, or tomorrow if it has passed. */
        fun delayUntil(now: ZonedDateTime, time: LocalTime): Duration {
            var next = now.with(time).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next)
        }
    }
}

class EditionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as GazetteApp
        val config = PageCapacity.layoutConfig(applicationContext.resources.configuration)
        return try {
            val result = app.container.editionBuilder.generate(Instant.now(), config)
            // Clean copies for the reader, so the morning paper reads offline (Wi-Fi only).
            // Best effort: a story without a clean copy is fetched when it's opened instead.
            if (result is GenerateResult.Printed) {
                val _ = runCatching { app.container.reader.prefetch(result.editionId) }
            }
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
