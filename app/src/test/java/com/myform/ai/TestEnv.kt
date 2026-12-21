package com.myform.ai

import android.content.Context
import android.graphics.Bitmap
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.myform.ai.backup.BackupArchiver
import com.myform.ai.data.local.CatalogSeeder
import com.myform.ai.data.local.MyFormDatabase
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.di.AppModule
import com.myform.ai.di.Clock
import com.myform.ai.domain.model.ActivityLevel
import com.myform.ai.domain.model.DietaryPreference
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.GoalType
import com.myform.ai.domain.model.Sex
import com.myform.ai.domain.model.TrainingLocation
import com.myform.ai.media.PhotoStore
import com.myform.ai.service.AnalyticsService
import com.myform.ai.service.BodyService
import com.myform.ai.service.OnboardingInput
import com.myform.ai.service.ProfileService
import com.myform.ai.service.ProgramService
import com.myform.ai.service.WorkoutService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.time.LocalDate

/** Mutable test clock: [advanceDays] moves both the date and the timestamp. */
class TestClock(var day: Long = LocalDate.of(2026, 1, 5).toEpochDay()) : Clock {
    var offsetMs = 0L
    override fun now(): Long = day * 86_400_000L + 10 * 3_600_000L + offsetMs
    override fun today(): Long = day
    fun advanceDays(n: Int) { day += n; offsetMs = 0 }
    fun advanceMinutes(n: Int) { offsetMs += n * 60_000L }
}

/**
 * Builds the real data and service layer on an in-memory database. Each [TestEnv] gets its own
 * DataStore file, so tests don't share state.
 */
class TestEnv(name: String = "env") : AutoCloseable {
    init { useEnglish() }
    val context: Context = ApplicationProvider.getApplicationContext()
    val clock = TestClock()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storeFile = File(context.filesDir, "test-$name-${System.nanoTime()}.preferences_pb")
    val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { storeFile })
    val json = AppModule.json()

    var db: MyFormDatabase = newDb()
        private set

    /** In-memory by default; with [fileName] an on-disk database that survives [reopen]. */
    fun newDb(fileName: String? = null): MyFormDatabase =
        (if (fileName == null) Room.inMemoryDatabaseBuilder(context, MyFormDatabase::class.java)
        else Room.databaseBuilder(context, MyFormDatabase::class.java, fileName).addMigrations(*MyFormDatabase.MIGRATIONS))
            .allowMainThreadQueries().build()

    fun useFileDb(fileName: String) { db.close(); context.deleteDatabase(fileName); db = newDb(fileName) }

    val photos = PhotoStore(context)
    val profiles get() = ProfileService(settings, db.profileDao(), db.bodyDao(), db.nutritionDao(), db.dailyDao(), clock)
    val analytics get() = AnalyticsService(db.sessionDao(), db.bodyDao(), profiles, clock)
    val workouts get() = WorkoutService(db, db.sessionDao(), db.programDao(), db.exerciseDao(), profiles, analytics, clock)
    val programs get() = ProgramService(db, db.programDao(), db.exerciseDao(), profiles, clock)
    val body get() = BodyService(db.bodyDao(), profiles, photos, clock)
    val archiver get() = BackupArchiver(db, photos, settings)
    val seeder get() = CatalogSeeder(context, db, settings, json)

    /** Seeds the catalog and creates the profile from the project brief. */
    suspend fun onboard(): String {
        seeder.ensureSeeded()
        return profiles.createFromOnboarding(
            OnboardingInput(
                name = "Test", sex = Sex.MALE, ageYears = 28, heightCm = 167.0, weightKg = 67.5,
                experience = Experience.BEGINNER, trainingDaysPerWeek = 4, location = TrainingLocation.COMMERCIAL_GYM,
                goal = GoalType.LEAN_BULK, targetWeightKg = 72.0, dietaryPreference = DietaryPreference.NONE,
                activityLevel = ActivityLevel.LIGHT, averageDailySteps = null, measurements = null,
            ),
        )
    }

    /** Simulates the app process being killed: the connection closes and a new one opens the same file. */
    fun reopen(fileName: String) { db.close(); db = newDb(fileName) }

    /** Writes a small real PNG, as the camera would. */
    fun pngFile(color: Int, name: String = "shot-${System.nanoTime()}.png"): File {
        val f = File(context.cacheDir, name)
        val bmp = Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    override fun close() {
        db.close()
        scope.cancel()
        storeFile.delete()
    }
}

/** The app starts in Arabic; tests assert the English texts unless they switch on purpose. */
fun useEnglish() { com.myform.ai.domain.i18n.I18n.language = com.myform.ai.domain.i18n.AppLanguage.ENGLISH }

/** SecureStore needs the Android Keystore, which Robolectric lacks; tests keep values in memory. */
class MemorySecureStore(context: Context) : com.myform.ai.data.prefs.SecureStore(context) {
    private val values = HashMap<String, String>()
    override fun put(name: String, value: String?) { if (value == null) values.remove(name) else values[name] = value }
    override fun get(name: String): String? = values[name]
    override fun has(name: String) = name in values
}
