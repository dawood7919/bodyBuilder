package com.myform.ai.domain.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.security.MessageDigest

/**
 * Versioned backup format.
 *
 * A backup is a zip archive:
 * ```
 * manifest.json            BackupManifest
 * data/<table>.json        JSON array of rows, one file per table
 * blobs/<sha256>           photo files (full backups and local exports only)
 * ```
 * Cloud backups upload photos once as separate content-addressed blobs (`blob-<sha256>.jpg`) and the
 * archive lists them, so later backups only upload new photos (incremental media).
 */
object BackupFormat {
    /** Bump when the layout of the archive itself changes. */
    const val FORMAT_VERSION = 1
    const val MANIFEST = "manifest.json"
    const val DATA_DIR = "data/"
    const val BLOB_DIR = "blobs/"
    const val ARCHIVE_PREFIX = "myform-backup-"
    const val BLOB_PREFIX = "blob-"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        prettyPrint = false
    }

    fun archiveName(createdAtMillis: Long) = "$ARCHIVE_PREFIX$createdAtMillis.zip"
    fun blobName(sha256: String) = "$BLOB_PREFIX$sha256"
}

@Serializable
enum class BackupKind { FULL, CLOUD_DATA_WITH_REMOTE_BLOBS }

@Serializable
data class TableEntry(val name: String, val file: String, val rows: Int, val sha256: String)

@Serializable
data class BlobEntry(val id: String, val sha256: String, val sizeBytes: Long, val kind: String = "photo", val fileName: String)

@Serializable
data class BackupManifest(
    val formatVersion: Int,
    /** Room schema version of the database that produced the rows. */
    val databaseVersion: Int,
    val createdAt: Long,
    val appVersion: String,
    val device: String,
    val kind: BackupKind,
    val tables: List<TableEntry>,
    val blobs: List<BlobEntry>,
) {
    val totalRows: Int get() = tables.sumOf { it.rows }
    fun rowsOf(name: String): Int = tables.firstOrNull { it.name == name }?.rows ?: 0
}

object Checksums {
    private val HEX = "0123456789abcdef".toCharArray()

    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun sha256(stream: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
        return hex(md.digest())
    }

    fun hex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        bytes.forEachIndexed { i, b ->
            val v = b.toInt() and 0xff
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0f]
        }
        return String(out)
    }
}

/** Identity and freshness of one row, enough to decide a merge without touching its content. */
data class RowMeta(val id: String, val updatedAt: Long, val contentHash: String)

enum class MergeAction { INSERT, REPLACE_WITH_INCOMING, KEEP_LOCAL_NEWER, IDENTICAL }

/**
 * Restore never silently overwrites newer data:
 * * row missing locally → insert
 * * same content → nothing
 * * incoming strictly newer → replace
 * * local newer or same age with different content → keep local
 */
object MergePolicy {
    fun decide(local: RowMeta?, incoming: RowMeta): MergeAction = when {
        local == null -> MergeAction.INSERT
        local.contentHash == incoming.contentHash -> MergeAction.IDENTICAL
        incoming.updatedAt > local.updatedAt -> MergeAction.REPLACE_WITH_INCOMING
        else -> MergeAction.KEEP_LOCAL_NEWER
    }
}

class BackupValidationException(message: String) : Exception(message)

object BackupValidator {
    /** Checks that a manifest can be restored by this app version. */
    fun check(manifest: BackupManifest, currentDatabaseVersion: Int) {
        if (manifest.formatVersion > BackupFormat.FORMAT_VERSION) {
            throw BackupValidationException(
                "This backup was made by a newer version of MyForm AI (format ${manifest.formatVersion}). Update the app to restore it.",
            )
        }
        if (manifest.databaseVersion > currentDatabaseVersion) {
            throw BackupValidationException(
                "This backup comes from a newer database (v${manifest.databaseVersion}, this app has v$currentDatabaseVersion). Update the app to restore it.",
            )
        }
    }

    fun verifyTable(entry: TableEntry, bytes: ByteArray) {
        val actual = Checksums.sha256(bytes)
        if (actual != entry.sha256) throw BackupValidationException("Table ${entry.name} is corrupted (checksum mismatch).")
    }
}
