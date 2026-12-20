package com.myform.ai

import android.graphics.Color
import com.myform.ai.backup.RestoreMode
import com.myform.ai.data.local.BodyMeasurementEntity
import com.myform.ai.domain.backup.BackupKind
import com.myform.ai.domain.model.PhotoPose
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Critical scenarios 3–8: a week of measurements and photos, a workout, a full backup, deleting all
 * local data, restoring, and checking that history and photos are back byte for byte.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRestoreTest {
    private lateinit var env: TestEnv
    private lateinit var out: File

    @Before fun setUp() {
        env = TestEnv("backup")
        out = File(env.context.cacheDir, "backup-test").apply { deleteRecursively(); mkdirs() }
    }

    @After fun tearDown() = env.close()

    private suspend fun populate(): String {
        val pid = env.onboard()
        repeat(7) { i ->
            env.body.logWeight(67.5 + i * 0.05)
            if (i == 0) env.body.saveMeasurement(BodyMeasurementEntity(profileId = pid, epochDay = env.clock.today(), waistCm = 78.0, chestCm = 94.0, armRightCm = 31.0))
            env.clock.advanceDays(1)
        }
        env.body.addCapturedPhoto(env.pngFile(Color.RED), PhotoPose.FRONT, env.clock.today(), "week 1")
        env.body.addCapturedPhoto(env.pngFile(Color.BLUE), PhotoPose.SIDE, env.clock.today())
        val programId = env.programs.createDefaultProgram()
        val dayId = env.db.programDao().days(programId).minBy { it.dayOrder }.id
        val sid = env.workouts.startFromDay(dayId)
        val se = env.db.sessionDao().sessionExercises(sid).minBy { it.position }
        env.workouts.logSet(se.id, 20.0, 10, 2, false)
        env.workouts.logSet(se.id, 20.0, 9, 1, false)
        env.workouts.finish(sid, 7, "")
        return pid
    }

    /** Deletes every row and every photo file, as an uninstall or a new phone would. */
    private suspend fun wipeLocal() {
        val photoFiles = env.db.bodyDao().allPhotos().map { env.photos.file(it.fileName) }
        env.db.clearAllTables()
        photoFiles.forEach { it.delete() }
        env.seeder.ensureSeeded()
    }

    @Test
    fun `full backup restores all history and identical photos after local data is deleted`() = runTest {
        val pid = populate()
        val photosBefore = env.db.bodyDao().photos(pid).associate { it.pose to env.photos.file(it.fileName).readBytes() }
        val weightsBefore = env.db.bodyDao().weightsSince(pid, 0).size
        val setsBefore = env.db.sessionDao().completedDays(pid).size

        val export = env.archiver.export(out, BackupKind.FULL, includePhotos = true)
        assertEquals(2, export.manifest.blobs.size)

        wipeLocal()
        assertTrue(env.db.bodyDao().allPhotos().isEmpty())

        val preview = env.archiver.preview(export.file)
        val incomingSessions = preview.tables.first { it.name == "workout_session" }
        assertEquals(1, incomingSessions.incoming)
        assertEquals(0, incomingSessions.local)

        val report = env.archiver.restore(preview, RestoreMode.MERGE, File(out, "safety"))
        assertTrue(report.skipped.toString(), report.skipped.isEmpty())
        assertEquals(2, report.photosRestored)
        assertEquals(0, report.photosMissing)

        env.settings.setActiveProfile(pid)
        assertEquals(weightsBefore, env.db.bodyDao().weightsSince(pid, 0).size)
        assertEquals(setsBefore, env.db.sessionDao().completedDays(pid).size)
        assertEquals(78.0, env.db.bodyDao().measurements(pid).single().waistCm!!, 0.0)
        val photosAfter = env.db.bodyDao().photos(pid)
        assertEquals(2, photosAfter.size)
        for (p in photosAfter) assertTrue("Photo ${p.pose} must be byte-identical", photosBefore.getValue(p.pose).contentEquals(env.photos.file(p.fileName).readBytes()))
        assertNotNull(env.profiles.activeProfile.first())
    }

    @Test
    fun `merge keeps newer local edits and restoring twice creates no duplicates`() = runTest {
        val pid = populate()
        val export = env.archiver.export(out, BackupKind.FULL, includePhotos = true)

        // Edit a measurement after the backup was made.
        val m = env.db.bodyDao().measurements(pid).single()
        env.clock.advanceDays(1)
        env.body.saveMeasurement(m.copy(waistCm = 77.0))

        val first = env.archiver.restore(env.archiver.preview(export.file), RestoreMode.MERGE, File(out, "s1"))
        assertTrue(first.keptLocalNewer >= 1)
        assertEquals(77.0, env.db.bodyDao().measurements(pid).single().waistCm!!, 0.0)

        val countBefore = env.db.bodyDao().weightsSince(pid, 0).size
        val second = env.archiver.restore(env.archiver.preview(export.file), RestoreMode.MERGE, File(out, "s2"))
        assertEquals(0, second.inserted)
        assertEquals(countBefore, env.db.bodyDao().weightsSince(pid, 0).size)
    }

    @Test
    fun `replace writes a safety copy and removes rows that are not in the backup`() = runTest {
        val pid = populate()
        val export = env.archiver.export(out, BackupKind.FULL, includePhotos = true)
        env.clock.advanceDays(1)
        env.body.logWeight(70.0)
        val withExtra = env.db.bodyDao().weightsSince(pid, 0).size

        val report = env.archiver.restore(env.archiver.preview(export.file), RestoreMode.REPLACE, File(out, "safety"))
        assertNotNull(report.safetyCopy)
        assertTrue(report.safetyCopy!!.length() > 0)
        assertEquals(withExtra - 1, env.db.bodyDao().weightsSince(pid, 0).size)

        // The safety copy itself restores the weigh-in that REPLACE removed.
        env.archiver.restore(env.archiver.preview(report.safetyCopy!!), RestoreMode.MERGE, File(out, "s3"))
        assertEquals(withExtra, env.db.bodyDao().weightsSince(pid, 0).size)
    }

    @Test
    fun `photos are left out unless the user opted in`() = runTest {
        populate()
        val export = env.archiver.export(out, BackupKind.FULL, includePhotos = false)
        assertTrue(export.manifest.blobs.isEmpty())
        assertTrue(export.manifest.tables.none { it.name == "progress_photo" })
    }

    @Test
    fun `tampered archive is rejected before any data changes`() = runTest {
        val pid = populate()
        val export = env.archiver.export(out, BackupKind.FULL, includePhotos = false)
        val tampered = File(out, "tampered.zip")
        ZipFile(export.file).use { zin ->
            ZipOutputStream(tampered.outputStream()).use { zout ->
                for (e in zin.entries()) {
                    var bytes = zin.getInputStream(e).readBytes()
                    if (e.name.contains("weight_entry")) bytes = String(bytes).replace("67.5", "99.9").toByteArray()
                    zout.putNextEntry(ZipEntry(e.name)); zout.write(bytes); zout.closeEntry()
                }
            }
        }
        val before = env.db.bodyDao().weightsSince(pid, 0).map { it.weightKg }
        assertThrows(Exception::class.java) {
            kotlinx.coroutines.runBlocking {
                env.archiver.restore(env.archiver.preview(tampered), RestoreMode.REPLACE, File(out, "safety"))
            }
        }
        assertEquals(before, env.db.bodyDao().weightsSince(pid, 0).map { it.weightKg })
    }
}
