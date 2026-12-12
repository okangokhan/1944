package com.finanskokpit

import android.app.Application
import android.content.Context
import com.finanskokpit.core.time.AppClock
import com.finanskokpit.core.time.SystemAppClock
import com.finanskokpit.data.local.BackupManager
import com.finanskokpit.data.local.JsonStorage
import com.finanskokpit.data.repository.FinanceRepository
import com.finanskokpit.notification.Notifications
import com.finanskokpit.notification.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val clock: AppClock = SystemAppClock()
    val storage = JsonStorage(appContext.filesDir)
    val backups = BackupManager(storage)
    val repository = FinanceRepository(storage, backups, clock)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

class FinansKokpitApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannel(this)
        container.scope.launch {
            container.repository.ensureLoaded()
            val s = container.repository.data.value?.core?.settings
            if (s == null || s.reminderEnabled) {
                ReminderScheduler.schedule(this@FinansKokpitApplication, s?.reminderHour ?: 9, replace = false)
            }
        }
    }
}
