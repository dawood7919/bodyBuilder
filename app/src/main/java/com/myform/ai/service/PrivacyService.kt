package com.myform.ai.service

import android.content.Context
import androidx.work.WorkManager
import com.myform.ai.backup.BackupService
import com.myform.ai.data.local.CatalogSeeder
import com.myform.ai.data.local.CloudProviderType
import com.myform.ai.data.local.MyFormDatabase
import com.myform.ai.data.prefs.SecureStore
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.domain.backup.BackupFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class WipeReport(val cloudFilesDeleted: Int, val cloudErrors: List<String>)

/**
 * "Delete my data": removes every record, photo, downloaded file, token and consent from this
 * phone, and optionally the app's backups in connected cloud storage. The bundled exercise and food
 * catalog is re-seeded afterwards so the app is usable for a fresh start.
 */
@Singleton
class PrivacyService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MyFormDatabase,
    private val settings: SettingsRepository,
    private val secure: SecureStore,
    private val backups: BackupService,
    private val seeder: CatalogSeeder,
) {
    suspend fun connectedProviders(): List<CloudProviderType> = buildList {
        if (backups.google.isConnected()) add(CloudProviderType.GOOGLE_DRIVE)
        if (backups.oneDrive.isConfigured && backups.oneDrive.isConnected()) add(CloudProviderType.ONEDRIVE)
    }

    /** Deletes only the backups this app created in the provider's private app folder. */
    suspend fun deleteCloudBackups(type: CloudProviderType): Int {
        val p = backups.provider(type)
        val files = p.list(BackupFormat.ARCHIVE_PREFIX) + p.list(BackupFormat.BLOB_PREFIX)
        files.distinctBy { it.id }.forEach { p.delete(it.id) }
        return files.size
    }

    suspend fun deleteEverything(alsoCloud: Boolean): WipeReport {
        var deleted = 0
        val errors = mutableListOf<String>()
        if (alsoCloud) {
            for (t in connectedProviders()) {
                runCatching { deleted += deleteCloudBackups(t) }.onFailure { errors += "${t.label}: ${it.message}" }
            }
        }
        for (t in connectedProviders()) runCatching { backups.provider(t).disconnect() }

        WorkManager.getInstance(context).cancelAllWork()
        withContext(Dispatchers.IO) {
            db.clearAllTables()
            listOf("photos", "media", "safety").forEach { File(context.filesDir, it).deleteRecursively() }
            listOf("capture", "backup", "exports").forEach { File(context.cacheDir, it).deleteRecursively() }
        }
        secure.put(SecureStore.AI_DEVICE_TOKEN, null)
        secure.put(SecureStore.ONEDRIVE_AUTH_STATE, null)
        settings.resetAll()
        seeder.ensureSeeded()
        return WipeReport(deleted, errors)
    }
}
