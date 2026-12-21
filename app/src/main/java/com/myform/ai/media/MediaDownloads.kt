package com.myform.ai.media

import com.myform.ai.domain.i18n.tr
import android.content.Context
import android.os.StatFs
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.myform.ai.data.local.DownloadStatus
import com.myform.ai.data.local.DownloadedMediaEntity
import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.ExerciseMediaEntity
import com.myform.ai.data.local.MediaType
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class StorageInfo(val freeBytes: Long, val usedByMediaBytes: Long)

/**
 * Offline copies of exercise media. Only items whose licence explicitly allows a local copy
 * (`downloadAllowed`) and that are direct image/video files can be queued; YouTube and web links
 * are always streamed or opened in their official app.
 */
@Singleton
class MediaDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ExerciseDao,
) {
    val dir: File get() = File(context.filesDir, "media").apply { mkdirs() }

    val downloads: Flow<List<DownloadedMediaEntity>> = dao.observeDownloads()

    /** mediaId → local file, for media that finished downloading. */
    val offlineFiles: Flow<Map<String, File>> = dao.observeCompletedDownloads().map { list ->
        list.mapNotNull { d -> d.localPath?.let { p -> File(p).takeIf { it.exists() }?.let { d.mediaId to it } } }.toMap()
    }

    fun storage(): StorageInfo {
        val fs = StatFs(context.filesDir.path)
        return StorageInfo(fs.availableBytes, dir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
    }

    fun canDownload(m: ExerciseMediaEntity) = m.downloadAllowed && (m.type == MediaType.IMAGE || m.type == MediaType.VIDEO)

    suspend fun enqueue(media: List<ExerciseMediaEntity>): Int {
        var n = 0
        for (m in media.filter(::canDownload)) {
            val existing = dao.download(m.id)
            if (existing?.status == DownloadStatus.DONE && existing.localPath?.let { File(it).exists() } == true) continue
            dao.upsertDownload(
                (existing ?: DownloadedMediaEntity(mediaId = m.id, url = m.url, localPath = null, sizeBytes = 0, status = DownloadStatus.QUEUED))
                    .copy(status = DownloadStatus.QUEUED, error = null, updatedAt = System.currentTimeMillis()),
            )
            n++
        }
        if (n > 0) start()
        return n
    }

    suspend fun enqueueForExercises(exerciseIds: List<String>) = enqueue(dao.downloadableMediaFor(exerciseIds))
    suspend fun enqueueAll() = enqueue(dao.downloadableMedia())

    fun start(wifiOnly: Boolean = false) {
        val req = OneTimeWorkRequestBuilder<MediaDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, req)
    }

    suspend fun delete(d: DownloadedMediaEntity) = withContext(Dispatchers.IO) {
        d.localPath?.let { File(it).delete() }
        dao.deleteDownload(d.id)
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        dao.deleteAllDownloads()
    }

    companion object {
        const val WORK = "media-downloads"
    }
}

@HiltWorker
class MediaDownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: ExerciseDao,
    private val http: OkHttpClient,
) : CoroutineWorker(context, params) {

    private val dir get() = File(applicationContext.filesDir, "media").apply { mkdirs() }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val queued = dao.observeDownloads().first()
            .filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }
        var transient = false
        for ((i, d) in queued.withIndex()) {
            if (isStopped) break
            val media = dao.media(d.mediaId)
            if (media == null || !media.downloadAllowed) {
                dao.upsertDownload(d.copy(status = DownloadStatus.FAILED, error = tr("Download not permitted for this item", "التنزيل غير مسموح لهذا العنصر"), updatedAt = now()))
                continue
            }
            dao.upsertDownload(d.copy(status = DownloadStatus.DOWNLOADING, updatedAt = now()))
            setProgress(Data.Builder().putInt("done", i).putInt("total", queued.size).build())
            try {
                http.newCall(Request.Builder().url(d.url).get().build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw HttpFailure(resp.code)
                    val ext = d.url.substringAfterLast('.', "bin").substringBefore('?').take(5).lowercase()
                    val target = File(dir, "${d.mediaId.replace(Regex("[^A-Za-z0-9_.-]"), "_")}.$ext")
                    val tmp = File(dir, target.name + ".part")
                    resp.body!!.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    tmp.renameTo(target)
                    dao.upsertDownload(d.copy(status = DownloadStatus.DONE, localPath = target.path, sizeBytes = target.length(), downloadedAt = now(), error = null, updatedAt = now()))
                }
            } catch (e: HttpFailure) {
                dao.upsertDownload(d.copy(status = DownloadStatus.FAILED, error = tr("Server returned ${e.code}", "ردّ الخادم بالرمز ${e.code}"), updatedAt = now()))
            } catch (e: IOException) {
                transient = true
                dao.upsertDownload(d.copy(status = DownloadStatus.QUEUED, error = e.message, updatedAt = now()))
            }
        }
        if (transient && runAttemptCount < 5) Result.retry() else Result.success()
    }

    private fun now() = System.currentTimeMillis()
    private class HttpFailure(val code: Int) : Exception()
}
