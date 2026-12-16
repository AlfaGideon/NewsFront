package com.newsfront.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Планировщик фонового обновления ленты.
 *
 * Используется KEEP при обычном запуске, чтобы не сбрасывать таймер,
 * и UPDATE при смене интервала в настройках.
 */
object WorkScheduler {

    private const val WORK_NAME = "news_refresh"
    private const val PREFS = "newsfront_settings"
    private const val KEY_SCHEDULED_INTERVAL = "scheduled_interval"

    fun schedule(context: Context, intervalMinutes: Int) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getInt(KEY_SCHEDULED_INTERVAL, -1)
        val policy =
            if (current == intervalMinutes) ExistingPeriodicWorkPolicy.KEEP
            else ExistingPeriodicWorkPolicy.UPDATE
        prefs.edit().putInt(KEY_SCHEDULED_INTERVAL, intervalMinutes).apply()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<RefreshWorker>(
            intervalMinutes.toLong().coerceAtLeast(15),
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(appContext)
            .enqueueUniquePeriodicWork(WORK_NAME, policy, request)
    }
}
