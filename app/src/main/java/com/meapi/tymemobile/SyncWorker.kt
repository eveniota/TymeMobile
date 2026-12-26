package com.meapi.tymemobile

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val serverUrl = prefs.getString(KEY_SERVER_URL, "").orEmpty().trim()
        val apiKey = prefs.getString(KEY_API_KEY, "").orEmpty().trim()

        if (serverUrl.isEmpty() || !UsageCollector.hasUsagePermission(applicationContext)) {
            return Result.success()
        }

        val logs = UsageCollector.collectTodayHourlyLogs(applicationContext)
        val res = ApiClient.uploadMobileLogs(serverUrl, apiKey, logs)
        val timeStr = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

        prefs.edit().putString(KEY_LAST_SYNC, "$timeStr — ${res.message}").apply()
        return if (res.ok) Result.success() else Result.retry()
    }

    companion object {
        const val PREFS_NAME = "tyme_prefs"
        const val KEY_SERVER_URL = "server_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_LAST_SYNC = "last_sync"
        private const val WORK_NAME = "tyme_hourly_sync"

        fun scheduleHourlySync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
