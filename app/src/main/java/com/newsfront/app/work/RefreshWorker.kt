package com.newsfront.app.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.newsfront.app.NewsFrontApp
import com.newsfront.app.R
import com.newsfront.app.analysis.TensionAnalyzer
import com.newsfront.app.data.NewsRepository
import com.newsfront.app.data.SettingsStore
import com.newsfront.app.ui.MainActivity

/**
 * Фоновое обновление ленты: загружает материалы и при наличии новых
 * (не чаще одного раза в 6 часов) присылает сводное уведомление.
 */
class RefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        val repo = NewsRepository.getInstance(applicationContext)
        val result = repo.refresh()
        maybeNotify(result.newCount, result.articles)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }

    private fun maybeNotify(newCount: Int, articles: List<com.newsfront.app.data.Article>) {
        if (newCount < 3) return
        val settings = SettingsStore(applicationContext)
        if (!settings.notificationsEnabled) return

        val now = System.currentTimeMillis()
        if (now - settings.lastNotifyAt < NOTIFY_THROTTLE_MS) return

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                applicationContext, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val assessment = TensionAnalyzer.assess(articles, now)
        val intent = Intent(applicationContext, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            applicationContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, NewsFrontApp.CHANNEL_DIGEST)
            .setSmallIcon(R.drawable.ic_feed)
            .setContentTitle("Сводка: новых материалов — $newCount")
            .setContentText(
                "Индекс напряжённости: ${assessment.index} · ${assessment.level.label}"
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFY_ID, notification)
            settings.lastNotifyAt = now
        } catch (_: SecurityException) {
            // нет разрешения — просто пропускаем
        }
    }

    companion object {
        private const val NOTIFY_THROTTLE_MS = 6L * 60 * 60 * 1000
        private const val NOTIFY_ID = 42
    }
}
