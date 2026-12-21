package com.myform.ai.backup

import com.myform.ai.domain.i18n.tr
import android.content.Context
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.myform.ai.R
import com.myform.ai.data.local.BackupStatus
import com.myform.ai.data.local.CloudBackupRecordEntity
import com.myform.ai.data.local.CloudProviderType
import com.myform.ai.data.local.ProfileDao
import com.myform.ai.data.local.SystemDao
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.domain.backup.BackupFormat
import com.myform.ai.domain.backup.BackupKind
import com.myform.ai.domain.backup.Checksums
import com.myform.ai.notifications.Channels
import com.myform.ai.notifications.ReminderScheduler
import com.myform.ai.service.AnalyticsService
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

sealed interface BackupOutcome {
    data class Verified(val record: CloudBackupRecordEntity) : BackupOutcome
    data class Failed(val message: String, val needsReconnect: Boolean) : BackupOutcome
}

@Singleton
class BackupService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val archiver: BackupArchiver,
    val google: GoogleDriveProvider,
    val oneDrive: OneDriveProvider,
    private val systemDao: SystemDao,
    private val profileDao: ProfileDao,
    private val settings: SettingsRepository,
    private val reminders: ReminderScheduler,
    private val analytics: AnalyticsService,
    private val seeder: com.myform.ai.data.local.CatalogSeeder,
) {
    private val lock = Mutex()
    val history: Flow<List<CloudBackupRecordEntity>> = systemDao.observeBackups()

    fun provider(type: CloudProviderType): CloudProvider = when (type) {
        CloudProviderType.GOOGLE_DRIVE -> google
        CloudProviderType.ONEDRIVE -> oneDrive
        CloudProviderType.LOCAL_FILE -> error("Local files are handled by exportTo/importFrom")
    }

    private val work get() = File(context.cacheDir, "backup").apply { mkdirs() }
    private val safetyDir get() = File(context.filesDir, "safety").apply { mkdirs() }

    /**
     * Creates a cloud backup. The record is marked VERIFIED only after the provider confirms every
     * photo blob and the archive, and the downloaded archive matches the local SHA-256.
     */
    suspend fun backupNow(type: CloudProviderType): BackupOutcome = lock.withLock {
        val p = provider(type)
        val includePhotos = settings.current().backupIncludePhotos
        var record = CloudBackupRecordEntity(
            provider = type, remoteId = null, fileName = "", sizeBytes = 0, sha256 = null, rows = 0, photos = 0, uploadedBlobs = 0,
            status = BackupStatus.IN_PROGRESS, message = tr("Preparing…", "جارٍ التحضير…"),
        )
        systemDao.upsertBackup(record)
        var archive: File? = null
        try {
            if (!p.isConnected()) throw AuthRequiredException(tr("Connect ${type.label} first.", "اربط ${type.label} أولًا."))
            val export = archiver.export(work, BackupKind.CLOUD_DATA_WITH_REMOTE_BLOBS, includePhotos)
            archive = export.file
            val sha = withContext(Dispatchers.IO) { archive.inputStream().use { Checksums.sha256(it) } }
            record = record.copy(fileName = archive.name, sizeBytes = archive.length(), sha256 = sha, rows = export.manifest.totalRows, photos = export.manifest.blobs.size, message = tr("Uploading photos…", "جارٍ رفع الصور…"))
            systemDao.upsertBackup(record)

            // Incremental media: blobs are content-addressed, so a photo is uploaded once, ever.
            val remoteBlobs = p.list(BackupFormat.BLOB_PREFIX).associateBy { it.name }
            var uploaded = 0
            for (b in export.manifest.blobs) {
                val name = BackupFormat.blobName(b.sha256)
                val f = export.photoFiles.getValue(b.sha256)
                val existing = remoteBlobs[name]
                if (existing != null && existing.size == f.length()) continue
                p.upload(name, f, "application/octet-stream")
                uploaded++
            }
            record = record.copy(uploadedBlobs = uploaded, message = tr("Uploading data…", "جارٍ رفع البيانات…"))
            systemDao.upsertBackup(record)

            val remote = p.upload(archive.name, archive, "application/zip")
            // Read it back and compare, so success is reported only for a backup we know is intact.
            val check = File(work, "verify-${archive.name}")
            try {
                p.download(remote.id, check)
                val remoteSha = withContext(Dispatchers.IO) { check.inputStream().use { Checksums.sha256(it) } }
                if (remoteSha != sha) throw CloudException(tr("The uploaded backup does not match the local copy (checksum mismatch).", "النسخة المرفوعة لا تطابق النسخة المحلية (البصمة غير متطابقة)."))
            } finally {
                check.delete()
            }
            record = record.copy(remoteId = remote.id, status = BackupStatus.VERIFIED, message = tr("Verified", "تم التحقق"), updatedAt = System.currentTimeMillis())
            systemDao.upsertBackup(record)
            prune(p)
            BackupOutcome.Verified(record)
        } catch (e: AuthRequiredException) {
            systemDao.upsertBackup(record.copy(status = BackupStatus.FAILED, message = e.message, updatedAt = System.currentTimeMillis()))
            BackupOutcome.Failed(e.message ?: tr("Sign-in required", "مطلوب تسجيل الدخول"), needsReconnect = true)
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            systemDao.upsertBackup(record.copy(status = BackupStatus.FAILED, message = msg, updatedAt = System.currentTimeMillis()))
            BackupOutcome.Failed(msg, needsReconnect = false)
        } finally {
            archive?.delete()
        }
    }

    /** Keeps the newest [KEEP] archives. Photo blobs are kept: older archives still reference them. */
    private suspend fun prune(p: CloudProvider) {
        runCatching {
            p.list(BackupFormat.ARCHIVE_PREFIX).sortedByDescending { it.createdAt }.drop(KEEP).forEach { p.delete(it.id) }
        }
    }

    suspend fun listRemote(type: CloudProviderType): List<RemoteFile> =
        provider(type).list(BackupFormat.ARCHIVE_PREFIX).sortedByDescending { it.createdAt }

    suspend fun previewRemote(type: CloudProviderType, file: RemoteFile): BackupPreview {
        val dest = File(work, "restore-${file.name}")
        provider(type).download(file.id, dest)
        return archiver.preview(dest)
    }

    suspend fun restore(preview: BackupPreview, mode: RestoreMode, from: CloudProviderType?): RestoreReport {
        val p = from?.takeIf { it != CloudProviderType.LOCAL_FILE }?.let { provider(it) }
        val remoteBlobs = p?.let { runCatching { it.list(BackupFormat.BLOB_PREFIX).associateBy { f -> f.name } }.getOrDefault(emptyMap()) }.orEmpty()
        val report = lock.withLock {
            archiver.restore(preview, mode, safetyDir) { blob ->
                val rf = remoteBlobs[BackupFormat.blobName(blob.sha256)] ?: return@restore null
                val tmp = File(work, "blob-${blob.sha256}")
                runCatching { p!!.download(rf.id, tmp); tmp.inputStream() }.getOrNull()
            }
        }
        work.listFiles()?.filter { it.name.startsWith("blob-") }?.forEach { it.delete() }
        afterRestore()
        return report
    }

    private suspend fun afterRestore() {
        // Restored built-in rows may carry names in another language; rewrite them in the current one.
        seeder.refresh()
        if (settings.current().activeProfileId.let { it == null || profileDao.get(it) == null }) {
            profileDao.all().firstOrNull()?.let { settings.setActiveProfile(it.id) }
        }
        reminders.rescheduleAll()
        analytics.refreshMilestones()
    }

    // ── Local file export / import (Storage Access Framework) ─────────────────

    suspend fun exportTo(uri: Uri, includePhotos: Boolean): CloudBackupRecordEntity = lock.withLock {
        val export = archiver.export(work, BackupKind.FULL, includePhotos)
        try {
            val sha = withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { out -> export.file.inputStream().use { it.copyTo(out) } }
                export.file.inputStream().use { Checksums.sha256(it) }
            }
            // Verify what was written by reading it back through the same URI.
            val written = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { Checksums.sha256(it) } }
            val ok = written == sha
            val rec = CloudBackupRecordEntity(
                provider = CloudProviderType.LOCAL_FILE, remoteId = uri.toString(), fileName = export.file.name, sizeBytes = export.file.length(),
                sha256 = sha, rows = export.manifest.totalRows, photos = export.manifest.blobs.size, uploadedBlobs = export.manifest.blobs.size,
                status = if (ok) BackupStatus.VERIFIED else BackupStatus.FAILED, message = if (ok) tr("Verified", "تم التحقق") else tr("Written file does not match", "الملف المكتوب غير مطابق"),
            )
            systemDao.upsertBackup(rec)
            rec
        } finally {
            export.file.delete()
        }
    }

    suspend fun previewFile(uri: Uri): BackupPreview {
        val dest = File(work, "import-${System.currentTimeMillis()}.zip")
        withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { input -> dest.outputStream().use { input.copyTo(it) } } }
        return archiver.preview(dest)
    }

    fun schedule(enabled: Boolean, days: Int, wifiOnly: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) { wm.cancelUniqueWork(BackupWorker.NAME); return }
        val req = PeriodicWorkRequestBuilder<BackupWorker>(days.coerceIn(1, 30).toLong(), TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .build()
        wm.enqueueUniquePeriodicWork(BackupWorker.NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    companion object {
        const val KEEP = 10
    }
}

@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val backups: BackupService,
    private val settings: SettingsRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = settings.current()
        val type = s.backupProvider ?: return Result.success()
        if (!s.autoBackup || type == CloudProviderType.LOCAL_FILE) return Result.success()
        return when (val r = backups.backupNow(type)) {
            is BackupOutcome.Verified -> Result.success()
            is BackupOutcome.Failed -> {
                if (r.needsReconnect || runAttemptCount >= 3) { notifyFailure(type, r.message); Result.success() } else Result.retry()
            }
        }
    }

    private fun notifyFailure(type: CloudProviderType, message: String) {
        if (!Channels.canPost(applicationContext)) return
        val n = NotificationCompat.Builder(applicationContext, Channels.BACKUP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr("${type.label} backup failed", "فشل النسخ الاحتياطي إلى ${type.label}"))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(tr("$message\nOpen Settings → Backup to retry.", "$message\nافتح الإعدادات ← النسخ الاحتياطي لإعادة المحاولة.")))
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(applicationContext).notify(2001, n) } catch (_: SecurityException) {}
    }

    companion object {
        const val NAME = "auto-backup"
    }
}
