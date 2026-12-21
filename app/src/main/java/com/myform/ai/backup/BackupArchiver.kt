package com.myform.ai.backup

import com.myform.ai.domain.i18n.tr
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import com.myform.ai.BuildConfig
import com.myform.ai.data.local.BackupTables
import com.myform.ai.data.local.MyFormDatabase
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.data.prefs.ThemeMode
import com.myform.ai.domain.backup.BackupFormat
import com.myform.ai.domain.backup.BackupKind
import com.myform.ai.domain.backup.BackupManifest
import com.myform.ai.domain.backup.BackupValidationException
import com.myform.ai.domain.backup.BackupValidator
import com.myform.ai.domain.backup.BlobEntry
import com.myform.ai.domain.backup.Checksums
import com.myform.ai.domain.backup.MergeAction
import com.myform.ai.domain.backup.MergePolicy
import com.myform.ai.domain.backup.RowMeta
import com.myform.ai.domain.backup.TableEntry
import com.myform.ai.media.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

enum class RestoreMode {
    /** Adds missing rows and takes a backup row only where it is newer than the local one. */
    MERGE,

    /** Makes local user data match the backup exactly (a safety copy is written first). */
    REPLACE,
}

/** Portable preferences carried in backups. Consents, tokens and account links are never restored. */
@Serializable
data class PortableSettings(
    val themeMode: String? = null,
    val restTimerVibrate: Boolean? = null,
    val backupWifiOnly: Boolean? = null,
    val autoBackupDays: Int? = null,
)

data class ExportResult(val file: File, val manifest: BackupManifest, val photoFiles: Map<String, File>)

data class TableCounts(val name: String, val incoming: Int, val local: Int)

data class BackupPreview(
    val archive: File,
    val manifest: BackupManifest,
    val tables: List<TableCounts>,
    /** True when photo files are inside the archive; false when they must be fetched from the cloud. */
    val photosEmbedded: Boolean,
)

data class RestoreReport(
    val inserted: Int,
    val replaced: Int,
    val keptLocalNewer: Int,
    val identical: Int,
    val deleted: Int,
    val skipped: List<String>,
    val photosRestored: Int,
    val photosMissing: Int,
    val safetyCopy: File?,
) {
    val summary: String
        get() = buildString {
            append(tr("$inserted added, $replaced updated, $identical already up to date", "أُضيف $inserted، حُدّث $replaced، و$identical محدّث مسبقًا"))
            if (keptLocalNewer > 0) append(tr(", $keptLocalNewer kept because this phone had newer edits", "، وأُبقي $keptLocalNewer لأن تعديلات هذا الجوال أحدث"))
            if (deleted > 0) append(tr(", $deleted removed", "، وحُذف $deleted"))
            append(tr(". Photos: $photosRestored restored", ". الصور: استُرجعت $photosRestored"))
            if (photosMissing > 0) append(tr(", $photosMissing could not be restored", "، وتعذّر استرجاع $photosMissing"))
            append('.')
            if (skipped.isNotEmpty()) append(tr(" ${skipped.size} rows were skipped (see details).", " تم تخطّي ${skipped.size} سجل (راجع التفاصيل)."))
        }
}

/**
 * Converts the database to and from the versioned backup archive. It works on raw SQL rows for
 * every table in [BackupTables.ALL], so new columns are carried automatically and unknown ones from
 * newer minor versions are ignored. Restores run in one transaction: either all rows land or none.
 */
@Singleton
class BackupArchiver @Inject constructor(
    private val db: MyFormDatabase,
    private val photos: PhotoStore,
    private val settings: SettingsRepository,
) {
    private val json = BackupFormat.json

    // ───────────────────────────── Export ─────────────────────────────

    /**
     * Writes an archive to [dir]. With [kind] FULL the photo bytes go inside the archive; with
     * CLOUD_DATA_WITH_REMOTE_BLOBS they are listed in the manifest and returned for separate upload.
     * Without [includePhotos] progress-photo records are left out entirely.
     */
    suspend fun export(dir: File, kind: BackupKind, includePhotos: Boolean, now: Long = System.currentTimeMillis()): ExportResult =
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val tables = LinkedHashMap<String, ByteArray>()
            db.runInTransaction {
                val sdb = db.openHelper.readableDatabase
                for (t in BackupTables.ALL) {
                    if (t.name == "progress_photo" && !includePhotos) continue
                    val where = t.filter?.let { " WHERE $it" } ?: ""
                    val rows = sdb.query(SimpleSQLiteQuery("SELECT * FROM ${t.name}$where")).use { readRows(it) }
                    tables[t.name] = json.encodeToString(JsonArray.serializer(), JsonArray(rows)).toByteArray()
                }
            }
            val s = settings.current()
            tables[SETTINGS_TABLE] = json.encodeToString(
                PortableSettings.serializer(),
                PortableSettings(s.themeMode.name, s.restTimerVibrate, s.backupWifiOnly, s.autoBackupDays),
            ).toByteArray()

            val photoFiles = LinkedHashMap<String, File>()
            val blobs = mutableListOf<BlobEntry>()
            if (includePhotos) {
                val rows = json.parseToJsonElement(String(tables.getValue("progress_photo"))).jsonArray
                for (r in rows) {
                    val o = r.jsonObject
                    val sha = (o["sha256"] as JsonPrimitive).content
                    val name = (o["fileName"] as JsonPrimitive).content
                    if (sha in photoFiles) continue
                    val f = photos.file(name)
                    if (!f.exists()) continue
                    photoFiles[sha] = f
                    blobs += BlobEntry(id = (o["id"] as JsonPrimitive).content, sha256 = sha, sizeBytes = f.length(), fileName = name)
                }
            }
            val manifest = BackupManifest(
                formatVersion = BackupFormat.FORMAT_VERSION,
                databaseVersion = MyFormDatabase.VERSION,
                createdAt = now,
                appVersion = BuildConfig.VERSION_NAME,
                device = "${Build.MANUFACTURER} ${Build.MODEL}",
                kind = kind,
                tables = tables.map { (name, bytes) ->
                    TableEntry(name, "${BackupFormat.DATA_DIR}$name.json", if (name == SETTINGS_TABLE) 1 else countRows(bytes), Checksums.sha256(bytes))
                },
                blobs = blobs,
            )
            val out = File(dir, BackupFormat.archiveName(now))
            ZipOutputStream(out.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(BackupFormat.MANIFEST))
                zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
                zip.closeEntry()
                for ((name, bytes) in tables) {
                    zip.putNextEntry(ZipEntry("${BackupFormat.DATA_DIR}$name.json"))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                if (kind == BackupKind.FULL) {
                    for ((sha, f) in photoFiles) {
                        zip.putNextEntry(ZipEntry("${BackupFormat.BLOB_DIR}$sha"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            ExportResult(out, manifest, photoFiles)
        }

    private fun countRows(bytes: ByteArray) = json.parseToJsonElement(String(bytes)).jsonArray.size

    private fun readRows(c: Cursor): List<JsonObject> {
        val out = ArrayList<JsonObject>(c.count.coerceAtLeast(0))
        val names = c.columnNames
        while (c.moveToNext()) {
            val m = LinkedHashMap<String, JsonElement>(names.size)
            for (i in names.indices) {
                m[names[i]] = when (c.getType(i)) {
                    Cursor.FIELD_TYPE_NULL -> JsonNull
                    Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
                    Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
                    Cursor.FIELD_TYPE_BLOB -> JsonPrimitive(BLOB_PREFIX + Base64.getEncoder().encodeToString(c.getBlob(i)))
                    else -> JsonPrimitive(c.getString(i))
                }
            }
            out += JsonObject(m)
        }
        return out
    }

    // ───────────────────────────── Read & validate ─────────────────────────────

    /** Opens an archive, checks the manifest and every table checksum, and counts rows on both sides. */
    suspend fun preview(archive: File): BackupPreview = withContext(Dispatchers.IO) {
        ZipFile(archive).use { zip ->
            val manifest = readManifest(zip)
            BackupValidator.check(manifest, MyFormDatabase.VERSION)
            val sdb = db.openHelper.readableDatabase
            val counts = manifest.tables.map { entry ->
                val bytes = zip.bytes(entry.file) ?: throw BackupValidationException(tr("Missing ${entry.file} in backup", "الملف ${entry.file} مفقود من النسخة"))
                BackupValidator.verifyTable(entry, bytes)
                val local = if (entry.name == SETTINGS_TABLE || !tableExists(sdb, entry.name)) 0 else {
                    val filter = BackupTables.ALL.firstOrNull { it.name == entry.name }?.filter?.let { " WHERE $it" } ?: ""
                    sdb.query(SimpleSQLiteQuery("SELECT COUNT(*) FROM ${entry.name}$filter")).use { it.moveToFirst(); it.getInt(0) }
                }
                TableCounts(entry.name, entry.rows, local)
            }
            BackupPreview(archive, manifest, counts, photosEmbedded = manifest.kind == BackupKind.FULL)
        }
    }

    private fun readManifest(zip: ZipFile): BackupManifest {
        val bytes = zip.bytes(BackupFormat.MANIFEST) ?: throw BackupValidationException(tr("This file is not a MyForm AI backup (no manifest).", "هذا الملف ليس نسخة احتياطية من MyForm AI (لا يوجد ملف بيان)."))
        return try {
            json.decodeFromString(BackupManifest.serializer(), String(bytes))
        } catch (e: Exception) {
            throw BackupValidationException(tr("The backup manifest is unreadable.", "ملف بيان النسخة غير قابل للقراءة."))
        }
    }

    private fun ZipFile.bytes(name: String): ByteArray? = getEntry(name)?.let { e -> getInputStream(e).use { it.readBytes() } }

    // ───────────────────────────── Restore ─────────────────────────────

    /**
     * Restores [preview]. Photo files are written (checksum-verified) before any rows change; a
     * photo row is restored only if its file is available. [fetchBlob] supplies photos that live
     * outside the archive (cloud backups). REPLACE writes a safety copy to [safetyDir] first.
     */
    suspend fun restore(
        preview: BackupPreview,
        mode: RestoreMode,
        safetyDir: File,
        fetchBlob: suspend (BlobEntry) -> InputStream? = { null },
    ): RestoreReport = withContext(Dispatchers.IO) {
        val safety = if (mode == RestoreMode.REPLACE) export(safetyDir, BackupKind.FULL, includePhotos = true).file else null

        ZipFile(preview.archive).use { zip ->
            val manifest = preview.manifest
            // 1. Photos first, so rows never point at missing files.
            var photosRestored = 0
            val available = HashSet<String>()
            for (b in manifest.blobs) {
                if (photos.exists(b.fileName) && runCatching { photos.sha256(b.fileName) == b.sha256 }.getOrDefault(false)) {
                    available += b.sha256; continue
                }
                val stream = zip.getEntry("${BackupFormat.BLOB_DIR}${b.sha256}")?.let { zip.getInputStream(it) } ?: fetchBlob(b)
                val ok = stream?.use { photos.restore(b.fileName, it, b.sha256) } ?: false
                if (ok) { available += b.sha256; photosRestored++ }
            }

            // 2. Rows, in one transaction, parents before children.
            val tables = manifest.tables.filter { it.name != SETTINGS_TABLE }.associateBy { it.name }
            var inserted = 0; var replaced = 0; var kept = 0; var identical = 0; var deleted = 0
            val skipped = mutableListOf<String>()
            var photosMissing = 0
            db.runInTransaction {
                val sdb = db.openHelper.writableDatabase
                val order = BackupTables.ALL.filter { it.name in tables }
                if (mode == RestoreMode.REPLACE) {
                    // Remove local rows that the backup does not contain, children first. Tables absent
                    // from the backup (e.g. photos when they were not included) are left untouched, and
                    // built-in catalog rows are never removed.
                    for (t in order.reversed()) {
                        val entry = tables.getValue(t.name)
                        val incomingIds = json.parseToJsonElement(String(zip.bytes(entry.file)!!)).jsonArray
                            .mapNotNullTo(HashSet()) { (it.jsonObject["id"] as? JsonPrimitive)?.content }
                        val own = when (t.name) {
                            "exercise" -> " WHERE isCustom = 1"
                            "exercise_media" -> " WHERE isUserAdded = 1"
                            "food" -> " WHERE source != 'BUILTIN'"
                            else -> ""
                        }
                        val localIds = sdb.query(SimpleSQLiteQuery("SELECT id FROM ${t.name}$own")).use { c ->
                            buildList { while (c.moveToNext()) add(c.getString(0)) }
                        }
                        for (id in localIds) if (id !in incomingIds) deleted += sdb.delete(t.name, "id = ?", arrayOf(id))
                    }
                }
                for (t in order) {
                    val entry = tables.getValue(t.name)
                    val bytes = zip.bytes(entry.file)!!
                    BackupValidator.verifyTable(entry, bytes)
                    val columns = columnsOf(sdb, t.name)
                    for (el in json.parseToJsonElement(String(bytes)).jsonArray) {
                        val row = el.jsonObject.filterKeys { it in columns }
                        val id = (row["id"] as? JsonPrimitive)?.content ?: continue
                        if (t.name == "progress_photo" && (row["sha256"] as? JsonPrimitive)?.content !in available) {
                            photosMissing++; continue
                        }
                        val incoming = RowMeta(id, (row["updatedAt"] as? JsonPrimitive)?.longOrNull ?: 0L, hash(row))
                        val local = localRow(sdb, t.name, id)?.let { RowMeta(id, (it["updatedAt"] as? JsonPrimitive)?.longOrNull ?: 0L, hash(it.filterKeys { k -> k in row })) }
                        // REPLACE keeps built-in catalog rows, so the backup copy always wins there.
                        val action = if (mode == RestoreMode.REPLACE && local != null && local.contentHash != incoming.contentHash) {
                            MergeAction.REPLACE_WITH_INCOMING
                        } else {
                            MergePolicy.decide(local, incoming)
                        }
                        try {
                            when (action) {
                                MergeAction.INSERT -> { sdb.insert(t.name, SQLiteDatabase.CONFLICT_ABORT, values(row)); inserted++ }
                                MergeAction.REPLACE_WITH_INCOMING -> {
                                    // UPDATE, never INSERT OR REPLACE: REPLACE deletes first and would cascade to children.
                                    sdb.update(t.name, SQLiteDatabase.CONFLICT_ABORT, values(row - "id"), "id = ?", arrayOf(id)); replaced++
                                }
                                MergeAction.KEEP_LOCAL_NEWER -> kept++
                                MergeAction.IDENTICAL -> identical++
                            }
                        } catch (e: SQLiteConstraintException) {
                            skipped += "${t.name}/$id: ${e.message?.substringBefore(" (code") ?: "constraint failed"}"
                        }
                    }
                }
            }
            RestoreReport(inserted, replaced, kept, identical, deleted, skipped, photosRestored, photosMissing, safety)
        }.also { applySettings(preview) }
    }

    private suspend fun applySettings(preview: BackupPreview) {
        val entry = preview.manifest.tables.firstOrNull { it.name == SETTINGS_TABLE } ?: return
        val bytes = ZipFile(preview.archive).use { it.bytes(entry.file) } ?: return
        val s = runCatching { json.decodeFromString(PortableSettings.serializer(), String(bytes)) }.getOrNull() ?: return
        s.themeMode?.let { name -> runCatching { ThemeMode.valueOf(name) }.getOrNull()?.let { settings.setTheme(it) } }
        s.restTimerVibrate?.let { settings.setRestTimerVibrate(it) }
        s.backupWifiOnly?.let { settings.setBackupWifiOnly(it) }
    }

    private fun tableExists(sdb: SupportSQLiteDatabase, name: String): Boolean =
        sdb.query(SimpleSQLiteQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(name))).use { it.moveToFirst() }

    private fun columnsOf(sdb: SupportSQLiteDatabase, table: String): Set<String> =
        sdb.query(SimpleSQLiteQuery("PRAGMA table_info($table)")).use { c ->
            val idx = c.getColumnIndexOrThrow("name")
            buildSet { while (c.moveToNext()) add(c.getString(idx)) }
        }

    private fun localRow(sdb: SupportSQLiteDatabase, table: String, id: String): JsonObject? =
        sdb.query(SimpleSQLiteQuery("SELECT * FROM $table WHERE id = ?", arrayOf(id))).use { readRows(it).firstOrNull() }

    private fun hash(row: Map<String, JsonElement>): String =
        Checksums.sha256(JsonObject(row.toSortedMap()).toString().toByteArray())

    private fun values(row: Map<String, JsonElement>): ContentValues = ContentValues(row.size).apply {
        for ((k, v) in row) {
            when {
                v is JsonNull -> putNull(k)
                v is JsonPrimitive && v.isString -> {
                    val s = v.content
                    if (s.startsWith(BLOB_PREFIX)) put(k, Base64.getDecoder().decode(s.removePrefix(BLOB_PREFIX))) else put(k, s)
                }
                v is JsonPrimitive && v.longOrNull != null -> put(k, v.longOrNull)
                v is JsonPrimitive && v.doubleOrNull != null -> put(k, v.doubleOrNull)
                v is JsonPrimitive && v.booleanOrNull != null -> put(k, if (v.booleanOrNull == true) 1L else 0L)
                else -> put(k, v.toString())
            }
        }
    }

    companion object {
        const val SETTINGS_TABLE = "app_settings"
        private const val BLOB_PREFIX = "base64:"
    }
}
