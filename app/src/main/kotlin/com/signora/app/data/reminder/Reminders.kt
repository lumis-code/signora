package com.signora.app.data.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.signora.app.MainActivity
import com.signora.app.R
import com.signora.app.SignoraApp
import com.signora.app.domain.plan.ChapterGate
import com.signora.app.domain.profile.ReminderTime
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Ежедневное напоминание заниматься. Работает на телефоне через WorkManager,
 * без сервера и бесплатно. Время — местное.
 */
class Reminders(private val context: Context) {

    fun schedule(time: ReminderTime?) {
        val wm = WorkManager.getInstance(context)
        if (time == null) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayUntil(time, LocalDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    companion object {
        private const val WORK_NAME = "daily-reminder"
        const val CHANNEL_ID = "reminders"

        /** Сколько ждать до ближайшего наступления времени [time]. */
        fun delayUntil(time: ReminderTime, now: LocalDateTime): Duration {
            var next = now.withHour(time.hour).withMinute(time.minute).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next)
        }

        fun canNotify(context: Context): Boolean =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    // Разрешение на уведомления проверяет Reminders.canNotify в первой строке; lint не видит проверку внутри другой функции.
    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        if (!Reminders.canNotify(applicationContext)) return Result.success()
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(Reminders.CHANNEL_ID, applicationContext.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            applicationContext, 0,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, Reminders.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(applicationContext.getString(R.string.reminder_title))
            .setContentText(applicationContext.getString(reminderText()))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(applicationContext).notify(1, notification) }
        return Result.success()
    }

    /** Глава 2 только что открылась — зовём сказать «привет». Иначе обычный текст. */
    private suspend fun reminderText(): Int {
        val completed = runCatching {
            (applicationContext as SignoraApp).container.attemptLog.summary("rsl").first().completedLessonIds
        }.getOrDefault(emptySet())
        return if (ChapterGate.justUnlocked(completed)) R.string.reminder_text_words else R.string.reminder_text
    }
}
