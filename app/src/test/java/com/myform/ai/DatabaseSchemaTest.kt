package com.myform.ai

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.myform.ai.data.local.BackupTables
import com.myform.ai.data.local.MyFormDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Schema safety on the JVM. The exported schema for the current version must exist and match the
 * compiled database (so a forgotten version bump fails here), every older version needs a migration,
 * and every table must be covered by backups. Step-by-step migration runs live in androidTest
 * (MigrationTest), where Room's MigrationTestHelper can read the schema assets.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseSchemaTest {
    private val schemaDir = File("schemas/${MyFormDatabase::class.java.name}")

    private fun schema(version: Int) =
        Json.parseToJsonElement(File(schemaDir, "$version.json").readText()).jsonObject.getValue("database").jsonObject

    @Test
    fun `exported schema matches the compiled database and every version has a migration`() {
        val versions = schemaDir.listFiles()!!.mapNotNull { it.nameWithoutExtension.toIntOrNull() }.sorted()
        assertEquals((1..MyFormDatabase.VERSION).toList(), versions)
        assertEquals("Each version bump needs exactly one migration", MyFormDatabase.VERSION - 1, MyFormDatabase.MIGRATIONS.size)

        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MyFormDatabase::class.java).allowMainThreadQueries().build()
        val hash = db.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table").use { it.moveToFirst(); it.getString(0) }
        db.close()
        assertEquals("Schema changed without bumping VERSION", schema(MyFormDatabase.VERSION).getValue("identityHash").jsonPrimitive.content, hash)
    }

    @Test
    fun `every table is covered by backups`() {
        val tables = schema(MyFormDatabase.VERSION).getValue("entities").jsonArray.map { it.jsonObject.getValue("tableName").jsonPrimitive.content }
        // Device-specific bookkeeping (downloads are re-fetched, backup history describes this phone) is excluded.
        val missing = tables.toSet() - BackupTables.ALL.map { it.name }.toSet() - setOf("downloaded_media", "cloud_backup_record")
        assertTrue("Tables missing from backups: $missing", missing.isEmpty())
    }
}
