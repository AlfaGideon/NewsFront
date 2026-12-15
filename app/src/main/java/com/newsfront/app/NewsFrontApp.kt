package com.newsfront.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.newsfront.app.data.SettingsStore
import com.newsfront.app.work.WorkScheduler

class NewsFrontApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        WorkScheduler.schedule(this, SettingsStore(this).refreshIntervalMinutes)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_DIGEST,
                "Новостные сводки",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Уведомления о новых материалах и индексе напряжённости"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_DIGEST = "news_digest"
    }
}
