package com.myform.ai

import android.app.Application
import android.content.Context
import com.myform.ai.data.prefs.LocaleStore
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.myform.ai.backup.BackupService
import com.myform.ai.data.local.CatalogSeeder
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.notifications.Channels
import com.myform.ai.notifications.ReminderScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MyFormApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var seeder: CatalogSeeder
    @Inject lateinit var reminders: ReminderScheduler
    @Inject lateinit var backups: BackupService
    @Inject lateinit var settings: SettingsRepository

    /** Lives as long as the process; used for start-up work that must not block the UI. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(LocaleStore.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        Channels.create(this)
        appScope.launch {
            seeder.ensureSeeded()
            reminders.rescheduleAll()
            val s = settings.current()
            backups.schedule(s.autoBackup && s.backupProvider != null, s.autoBackupDays, s.backupWifiOnly)
        }
    }
}
