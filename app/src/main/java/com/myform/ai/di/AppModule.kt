package com.myform.ai.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.work.WorkManager
import com.myform.ai.BuildConfig
import com.myform.ai.data.local.MyFormDatabase
import com.myform.ai.data.prefs.settingsStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/** Source of "now" so engines and tests agree on dates. */
interface Clock {
    fun now(): Long
    fun today(): Long
}

object SystemClock : Clock {
    override fun now(): Long = System.currentTimeMillis()
    override fun today(): Long = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): MyFormDatabase =
        Room.databaseBuilder(context, MyFormDatabase::class.java, MyFormDatabase.NAME)
            .addMigrations(*MyFormDatabase.MIGRATIONS)
            .build()

    @Provides fun profileDao(db: MyFormDatabase) = db.profileDao()
    @Provides fun exerciseDao(db: MyFormDatabase) = db.exerciseDao()
    @Provides fun programDao(db: MyFormDatabase) = db.programDao()
    @Provides fun sessionDao(db: MyFormDatabase) = db.sessionDao()
    @Provides fun nutritionDao(db: MyFormDatabase) = db.nutritionDao()
    @Provides fun bodyDao(db: MyFormDatabase) = db.bodyDao()
    @Provides fun dailyDao(db: MyFormDatabase) = db.dailyDao()
    @Provides fun coachDao(db: MyFormDatabase) = db.coachDao()
    @Provides fun systemDao(db: MyFormDatabase) = db.systemDao()

    @Provides
    @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> = context.settingsStore

    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "MyFormAI-Android/${BuildConfig.VERSION_NAME}").build())
        }
        .apply {
            if (BuildConfig.DEBUG) {
                // Headers are redacted so tokens never appear in logcat.
                addInterceptor(HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                    redactHeader("Authorization")
                })
            }
        }
        .build()

    @Provides
    @Singleton
    fun clock(): Clock = SystemClock

    @Provides
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
