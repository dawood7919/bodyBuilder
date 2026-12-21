package com.myform.ai.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.myform.ai.BuildConfig
import com.myform.ai.data.local.CloudProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class ThemeMode(private val en: String, private val ar: String) {
    DARK("Dark", "داكن"), LIGHT("Light", "فاتح"), SYSTEM("System", "حسب النظام");
    val label: String get() = com.myform.ai.domain.i18n.tr(en, ar)
}

data class AppSettings(
    val activeProfileId: String? = null,
    val catalogVersion: Int = 0,
    /** Language the built-in catalogue (exercise and food names) was last written in. */
    val catalogLanguage: String = "",
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Base URL of the MyForm AI backend; empty = AI not configured (offline coach only). */
    val aiBackendUrl: String = "",
    /** Consent: send the structured fitness summary (no photos) to the AI backend. */
    val aiShareData: Boolean = false,
    /** Consent: send meal photos to the AI backend for nutrition estimates. */
    val aiSharePhotos: Boolean = false,
    val aiIncludeName: Boolean = false,
    val backupProvider: CloudProviderType? = null,
    val autoBackup: Boolean = false,
    val autoBackupDays: Int = 1,
    val backupWifiOnly: Boolean = true,
    /** Consent: include progress photos in cloud backups. */
    val backupIncludePhotos: Boolean = false,
    val googleConnected: Boolean = false,
    val healthConnectEnabled: Boolean = false,
    val restTimerVibrate: Boolean = true,
    val lastAdaptiveReviewDay: Long = 0,
    val lastHealthSyncDay: Long = 0,
)

@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {

    private object K {
        val profile = stringPreferencesKey("active_profile_id")
        val catalog = intPreferencesKey("catalog_version")
        val catalogLang = stringPreferencesKey("catalog_language")
        val theme = stringPreferencesKey("theme_mode")
        val aiUrl = stringPreferencesKey("ai_backend_url")
        val aiData = booleanPreferencesKey("ai_share_data")
        val aiPhotos = booleanPreferencesKey("ai_share_photos")
        val aiName = booleanPreferencesKey("ai_include_name")
        val provider = stringPreferencesKey("backup_provider")
        val auto = booleanPreferencesKey("auto_backup")
        val autoDays = intPreferencesKey("auto_backup_days")
        val wifi = booleanPreferencesKey("backup_wifi_only")
        val photos = booleanPreferencesKey("backup_include_photos")
        val google = booleanPreferencesKey("google_connected")
        val health = booleanPreferencesKey("health_connect_enabled")
        val vibrate = booleanPreferencesKey("rest_timer_vibrate")
        val review = longPreferencesKey("last_adaptive_review_day")
        val healthSync = longPreferencesKey("last_health_sync_day")
    }

    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            activeProfileId = p[K.profile],
            catalogVersion = p[K.catalog] ?: 0,
            catalogLanguage = p[K.catalogLang] ?: "",
            themeMode = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            aiBackendUrl = p[K.aiUrl] ?: BuildConfig.DEFAULT_AI_BACKEND_URL,
            aiShareData = p[K.aiData] ?: false,
            aiSharePhotos = p[K.aiPhotos] ?: false,
            aiIncludeName = p[K.aiName] ?: false,
            backupProvider = p[K.provider]?.let { runCatching { CloudProviderType.valueOf(it) }.getOrNull() },
            autoBackup = p[K.auto] ?: false,
            autoBackupDays = p[K.autoDays] ?: 1,
            backupWifiOnly = p[K.wifi] ?: true,
            backupIncludePhotos = p[K.photos] ?: false,
            googleConnected = p[K.google] ?: false,
            healthConnectEnabled = p[K.health] ?: false,
            restTimerVibrate = p[K.vibrate] ?: true,
            lastAdaptiveReviewDay = p[K.review] ?: 0,
            lastHealthSyncDay = p[K.healthSync] ?: 0,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    val activeProfileId: Flow<String?> = settings.map { it.activeProfileId }

    suspend fun setActiveProfile(id: String?) = store.edit { if (id == null) it.remove(K.profile) else it[K.profile] = id }
    suspend fun setCatalogVersion(v: Int, language: String) = store.edit { it[K.catalog] = v; it[K.catalogLang] = language }
    suspend fun setTheme(mode: ThemeMode) = store.edit { it[K.theme] = mode.name }
    suspend fun setAiBackendUrl(url: String) = store.edit { it[K.aiUrl] = url.trim() }
    suspend fun setAiShareData(v: Boolean) = store.edit { it[K.aiData] = v }
    suspend fun setAiSharePhotos(v: Boolean) = store.edit { it[K.aiPhotos] = v }
    suspend fun setAiIncludeName(v: Boolean) = store.edit { it[K.aiName] = v }
    suspend fun setBackupProvider(p: CloudProviderType?) = store.edit { if (p == null) it.remove(K.provider) else it[K.provider] = p.name }
    suspend fun setAutoBackup(enabled: Boolean, days: Int) = store.edit { it[K.auto] = enabled; it[K.autoDays] = days }
    suspend fun setBackupWifiOnly(v: Boolean) = store.edit { it[K.wifi] = v }
    suspend fun setBackupIncludePhotos(v: Boolean) = store.edit { it[K.photos] = v }
    suspend fun setGoogleConnected(v: Boolean) = store.edit { it[K.google] = v }
    suspend fun setHealthConnectEnabled(v: Boolean) = store.edit { it[K.health] = v }
    suspend fun setRestTimerVibrate(v: Boolean) = store.edit { it[K.vibrate] = v }
    suspend fun setLastAdaptiveReviewDay(d: Long) = store.edit { it[K.review] = d }
    suspend fun setLastHealthSyncDay(d: Long) = store.edit { it[K.healthSync] = d }

    /** Back to first-run state: no profile, no consents, no connections, catalog re-seeded on next start. */
    suspend fun resetAll() = store.edit { it.clear() }
}
