package com.finanskokpit.notification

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
import com.finanskokpit.FinansKokpitApplication
import com.finanskokpit.MainActivity
import com.finanskokpit.R
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.time.ISTANBUL
import com.finanskokpit.domain.Ledger
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object Notifications {
    const val CHANNEL_ID = "vade_hatirlatma"
    const val NOTIFICATION_ID = 4401
    private const val PREFS = "kokpit_prefs"
    private const val KEY_LAST_SHOWN = "last_reminder_date"
    const val KEY_PERMISSION_ASKED = "notif_permission_asked"

    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Vade Hatırlatmaları", NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = "Vadesi gelen ve geçen ödemeler"
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun lastShown(context: Context): String? = prefs(context).getString(KEY_LAST_SHOWN, null)
    fun markShown(context: Context, date: String) = prefs(context).edit().putString(KEY_LAST_SHOWN, date).apply()
}

object ReminderScheduler {
    private const val WORK_NAME = "due_reminder"

    fun schedule(context: Context, hour: Int, replace: Boolean) {
        val now = ZonedDateTime.now(ISTANBUL)
        var next = now.withHour(hour.coerceIn(0, 23)).withMinute(0).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = Duration.between(now, next).toMillis()
        val request = PeriodicWorkRequestBuilder<DueReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}

class DueReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val app = applicationContext as FinansKokpitApplication
        val repo = app.container.repository
        repo.ensureLoaded()
        val data = repo.data.value ?: return Result.success()
        val ledger = Ledger(data)
        val s = ledger.settings
        if (!s.reminderEnabled) return Result.success()
        if (!Notifications.hasPermission(applicationContext)) return Result.success()
        val today = app.container.clock.today()
        if (Notifications.lastShown(applicationContext) == today.toString()) return Result.success()

        val open = ledger.expenses.filter { it.remaining > 0 }
        val overdue = open.filter { (it.dueDate ?: it.date) < today }
        val dueToday = open.filter { (it.dueDate ?: it.date) == today }
        val upcomingEnd = today.plusDays(s.reminderDaysBefore.toLong())
        val upcoming = if (s.reminderDaysBefore > 0) open.filter { val d = it.dueDate ?: it.date; d > today && d <= upcomingEnd } else emptyList()
        if (overdue.isEmpty() && dueToday.isEmpty() && upcoming.isEmpty()) return Result.success()

        val lines = mutableListOf<String>()
        if (dueToday.isNotEmpty()) lines += "Bugün vadesi dolan: ${dueToday.size} ödeme — ${Fmt.money(dueToday.sumOf { it.remaining })}"
        if (overdue.isNotEmpty()) lines += "Vadesi geçmiş: ${overdue.size} ödeme — ${Fmt.money(overdue.sumOf { it.remaining })}"
        if (upcoming.isNotEmpty()) {
            val label = if (s.reminderDaysBefore == 1) "Yarın" else "${s.reminderDaysBefore} gün içinde"
            lines += "$label: ${upcoming.size} ödeme — ${Fmt.money(upcoming.sumOf { it.remaining })}"
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_SCREEN, "calendar")
        }
        val pi = PendingIntent.getActivity(
            applicationContext, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val style = NotificationCompat.InboxStyle()
        lines.forEach { style.addLine(it) }
        val notification = NotificationCompat.Builder(applicationContext, Notifications.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_kokpit)
            .setContentTitle("Ödeme hatırlatması")
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(Notifications.NOTIFICATION_ID, notification)
        Notifications.markShown(applicationContext, today.toString())
        return Result.success()
    }
}
