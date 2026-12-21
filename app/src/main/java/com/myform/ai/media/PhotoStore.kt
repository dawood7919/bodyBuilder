package com.myform.ai.media

import com.myform.ai.domain.i18n.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.myform.ai.domain.backup.Checksums
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class StoredPhoto(val fileName: String, val sha256: String, val sizeBytes: Long, val width: Int, val height: Int)

/**
 * Keeps progress photos in app-private storage (`files/photos`), which other apps cannot read and
 * which is excluded from Android auto-backup. Bytes are copied exactly as captured/picked — never
 * re-encoded, resized or altered. Thumbnails for lists are decoded on the fly by Coil.
 */
@Singleton
class PhotoStore @Inject constructor(@ApplicationContext private val context: Context) {
    val dir: File get() = File(context.filesDir, "photos").apply { mkdirs() }

    fun file(fileName: String) = File(dir, fileName)

    suspend fun importUri(uri: Uri): StoredPhoto = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: error(tr("Could not open the selected image", "تعذّر فتح الصورة المختارة"))
        input.use { store(it) }
    }

    suspend fun importFile(src: File, deleteSource: Boolean = true): StoredPhoto = withContext(Dispatchers.IO) {
        val stored = src.inputStream().use { store(it) }
        if (deleteSource) src.delete()
        stored
    }

    /** Writes a blob restored from a backup after verifying its checksum. */
    suspend fun restore(fileName: String, bytes: InputStream, expectedSha256: String): Boolean = withContext(Dispatchers.IO) {
        val tmp = File(dir, "$fileName.part")
        val md = MessageDigest.getInstance("SHA-256")
        tmp.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = bytes.read(buf); if (n < 0) break
                md.update(buf, 0, n); out.write(buf, 0, n)
            }
        }
        val actual = md.digest().joinToString("") { "%02x".format(it) }
        if (actual != expectedSha256) { tmp.delete(); return@withContext false }
        tmp.renameTo(File(dir, fileName))
    }

    fun delete(fileName: String) { File(dir, fileName).delete() }

    fun exists(fileName: String) = File(dir, fileName).exists()

    fun sha256(fileName: String): String = File(dir, fileName).inputStream().use { Checksums.sha256(it) }

    /** Downscaled JPEG used only for AI meal estimates (meal photos are never stored as progress photos). */
    suspend fun mealPhotoForUpload(uri: Uri, maxSide: Int = 1280): ByteArray = withContext(Dispatchers.IO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error(tr("Unsupported image", "صورة غير مدعومة"))
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it); bmp.recycle() }.toByteArray()
    }

    private fun store(input: InputStream): StoredPhoto {
        val tmp = File.createTempFile("import", ".tmp", dir)
        val md = MessageDigest.getInstance("SHA-256")
        var size = 0L
        tmp.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf); if (n < 0) break
                md.update(buf, 0, n); out.write(buf, 0, n); size += n
            }
        }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tmp.path, opts)
        if (opts.outWidth <= 0) { tmp.delete(); error(tr("The selected file is not a supported image", "الملف المختار ليس صورة مدعومة")) }
        val ext = when (opts.outMimeType) { "image/png" -> "png"; "image/webp" -> "webp"; "image/heic", "image/heif" -> "heic"; else -> "jpg" }
        val name = "$sha.$ext"
        val target = File(dir, name)
        if (target.exists()) tmp.delete() else tmp.renameTo(target)
        return StoredPhoto(name, sha, size, opts.outWidth, opts.outHeight)
    }
}
