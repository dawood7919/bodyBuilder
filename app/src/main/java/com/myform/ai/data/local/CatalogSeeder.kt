package com.myform.ai.data.local

import android.content.Context
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.domain.model.Equipment
import com.myform.ai.domain.model.MuscleGroup
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.myform.ai.domain.i18n.I18n
import com.myform.ai.domain.i18n.tr
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class CatalogFile(val source: String, val license: String, val url: String, val exercises: List<CatalogExercise>)

@Serializable
private data class CatalogExercise(
    val id: String,
    val name: String,
    val primary: String,
    val secondary: List<String> = emptyList(),
    val equipment: String,
    val level: String,
    val mechanic: String? = null,
    val force: String? = null,
    val instructions: List<String> = emptyList(),
    val images: List<String> = emptyList(),
    val start: String? = null,
    val breathing: String,
    val mistakes: List<String> = emptyList(),
    val cv: List<String> = emptyList(),
    val safety: List<String> = emptyList(),
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val rest: Int,
    val inc: Double? = null,
    val alt: List<String> = emptyList(),
    val curated: Boolean = false,
)

/** Arabic text for curated exercises, keyed by exercise id (assets/exercises_ar.json). */
@Serializable
private data class ArabicExercise(
    val name: String,
    val start: String? = null,
    val steps: List<String> = emptyList(),
    val breathing: String? = null,
    val mistakes: List<String> = emptyList(),
    val cv: List<String> = emptyList(),
    val safety: List<String> = emptyList(),
)

/** A hand-picked YouTube demonstration (assets/exercise_videos.json), verified to exist and allow embedding. */
@Serializable
private data class CuratedVideo(val v: String, val title: String, val channel: String)

/** Arabic name and serving label of a built-in food, keyed by its English name (assets/foods_ar.json). */
@Serializable
private data class ArabicFood(val n: String, val s: String? = null)

@Serializable
private data class FoodFile(val source: String, val foods: List<FoodRow>)

@Serializable
private data class FoodRow(val name: String, val servingG: Double, val serving: String, val kcal: Double, val p: Double, val c: Double, val f: Double, val fiber: Double)

/**
 * Loads the bundled exercise catalog, food reference table and default reminders into Room.
 * Runs once per [CATALOG_VERSION]; user edits to built-in rows (for example a changed load
 * increment) survive catalog updates.
 */
@Singleton
class CatalogSeeder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MyFormDatabase,
    private val settings: SettingsRepository,
    private val json: Json,
) {
    private val mutex = Mutex()

    /**
     * Writes the built-in catalogue when it is new, its version changed or the app language changed.
     * Built-in names and texts follow the app language; user data (custom rows, favourites, edited
     * load steps) is preserved.
     */
    suspend fun ensureSeeded() = mutex.withLock {
        val s = settings.current()
        val lang = I18n.language.tag
        if (s.catalogVersion >= CATALOG_VERSION && s.catalogLanguage == lang && db.exerciseDao().builtinCount() > 0) return@withLock
        withContext(Dispatchers.IO) {
            seedExercises()
            seedFoods()
            seedReminders()
        }
        settings.setCatalogVersion(CATALOG_VERSION, lang)
    }

    /** Rewrites built-in rows, e.g. after a restore brought them back in another language. */
    suspend fun refresh() {
        settings.setCatalogVersion(0, "")
        ensureSeeded()
    }

    private inline fun <reified T> asset(name: String, serializer: kotlinx.serialization.KSerializer<T>): T? =
        runCatching { context.assets.open(name).bufferedReader().use { json.decodeFromString(serializer, it.readText()) } }.getOrNull()

    private suspend fun seedExercises() {
        val file = json.decodeFromString(CatalogFile.serializer(), context.assets.open("exercises.json").bufferedReader().use { it.readText() })
        val dao = db.exerciseDao()
        val existing = dao.all().associateBy { it.id }
        val now = System.currentTimeMillis()
        val arabic: Map<String, ArabicExercise> =
            if (I18n.isArabic) asset("exercises_ar.json", MapSerializer(String.serializer(), ArabicExercise.serializer())).orEmpty() else emptyMap()
        val exercises = file.exercises.map { e ->
            val old = existing[e.id]
            val ar = arabic[e.id]
            ExerciseEntity(
                id = e.id,
                name = ar?.name ?: e.name,
                primaryMuscle = runCatching { MuscleGroup.valueOf(e.primary) }.getOrDefault(MuscleGroup.FULL_BODY),
                secondaryMuscles = e.secondary.mapNotNull { runCatching { MuscleGroup.valueOf(it) }.getOrNull() },
                equipment = Equipment.fromDataset(e.equipment),
                level = e.level,
                mechanic = e.mechanic,
                force = e.force,
                instructions = ar?.steps?.takeIf { it.isNotEmpty() } ?: e.instructions,
                startPosition = ar?.start ?: e.start,
                breathing = ar?.breathing ?: e.breathing,
                commonMistakes = ar?.mistakes?.takeIf { it.isNotEmpty() } ?: e.mistakes,
                correctVsIncorrect = ar?.cv?.takeIf { it.isNotEmpty() } ?: e.cv,
                safetyTips = ar?.safety?.takeIf { it.isNotEmpty() } ?: e.safety,
                defaultSets = e.sets,
                defaultRepMin = e.repMin,
                defaultRepMax = e.repMax,
                defaultRestSeconds = e.rest,
                incrementKg = if (old != null && old.updatedAt > old.createdAt) old.incrementKg else e.inc,
                alternativeIds = e.alt,
                isCustom = false,
                isCurated = e.curated,
                sourceName = "free-exercise-db",
                sourceLicense = file.license,
                sourceUrl = file.url,
                createdAt = old?.createdAt ?: now,
                updatedAt = old?.updatedAt ?: now,
            )
        }
        exercises.chunked(200).forEach { dao.upsertAll(it) }
        val media = file.exercises.flatMap { e ->
            e.images.mapIndexed { i, url ->
                ExerciseMediaEntity(
                    id = "img:${e.id}:$i",
                    exerciseId = e.id,
                    type = MediaType.IMAGE,
                    role = if (i == 0) MediaRole.START else MediaRole.END,
                    url = url,
                    title = if (i == 0) tr("Starting position", "وضع البداية") else tr("End position", "وضع النهاية"),
                    sourceName = "free-exercise-db",
                    license = "Public domain (Unlicense)",
                    attributionUrl = file.url,
                    downloadAllowed = true,
                    sortOrder = i,
                    createdAt = now,
                    updatedAt = now,
                )
            }
        }
        media.chunked(300).forEach { dao.upsertMedia(it) }

        val videos = asset("exercise_videos.json", MapSerializer(String.serializer(), ListSerializer(CuratedVideo.serializer()))).orEmpty()
        val known = file.exercises.mapTo(HashSet()) { it.id }
        val videoRows = videos.filterKeys { it in known }.flatMap { (exerciseId, list) ->
            list.mapIndexed { i, v ->
                ExerciseMediaEntity(
                    id = "yt:$exerciseId:${v.v}",
                    exerciseId = exerciseId,
                    type = MediaType.YOUTUBE,
                    role = MediaRole.DEMO,
                    url = "https://www.youtube.com/watch?v=${v.v}",
                    title = v.title,
                    description = tr("Chosen demonstration", "فيديو شرح مختار"),
                    sourceName = v.channel,
                    license = YOUTUBE_LICENSE,
                    attributionUrl = "https://www.youtube.com/watch?v=${v.v}",
                    downloadAllowed = false,
                    sortOrder = 10 + i,
                    createdAt = now,
                    updatedAt = now,
                )
            }
        }
        if (videoRows.isNotEmpty()) dao.upsertMedia(videoRows)
    }

    private suspend fun seedFoods() {
        val dao = db.nutritionDao()
        val file = json.decodeFromString(FoodFile.serializer(), context.assets.open("foods.json").bufferedReader().use { it.readText() })
        val arabic: Map<String, ArabicFood> =
            if (I18n.isArabic) asset("foods_ar.json", MapSerializer(String.serializer(), ArabicFood.serializer())).orEmpty() else emptyMap()
        val existing = dao.allFoods().filter { it.source == FoodSource.BUILTIN }.associateBy { it.id }
        val now = System.currentTimeMillis()
        dao.upsertFoods(
            file.foods.mapIndexed { i, f ->
                // The id comes from the English name so it stays stable across languages.
                val id = "builtin:$i:${f.name.lowercase().filter { it.isLetterOrDigit() }.take(40)}"
                val old = existing[id]
                FoodEntity(
                    id = id,
                    name = arabic[f.name]?.n ?: f.name, brand = null,
                    servingSizeG = f.servingG, servingLabel = arabic[f.name]?.s ?: f.serving,
                    kcalPer100g = f.kcal, proteinPer100g = f.p, carbsPer100g = f.c, fatPer100g = f.f, fiberPer100g = f.fiber,
                    barcode = null, source = FoodSource.BUILTIN,
                    isFavorite = old?.isFavorite ?: false, lastUsedAt = old?.lastUsedAt,
                    createdAt = old?.createdAt ?: now, updatedAt = old?.updatedAt ?: now,
                )
            },
        )
    }

    private suspend fun seedReminders() {
        val dao = db.systemDao()
        val existing = dao.reminders().map { it.id }.toSet()
        val missing = ReminderType.entries.filter { it.name !in existing }.map {
            // Only the weekly check-ins start enabled; daily nudges are opt-in to avoid noise.
            val on = it in setOf(ReminderType.WEIGH_IN, ReminderType.MEASUREMENTS, ReminderType.PROGRESS_PHOTOS, ReminderType.WORKOUT)
            ReminderEntity(it.name, it, on, it.defaultHour, it.defaultMinute, it.defaultDays)
        }
        if (missing.isNotEmpty()) dao.upsertReminders(missing)
    }

    companion object {
        /** Bump when assets/exercises.json, exercise_videos.json, the Arabic texts or foods change. */
        const val CATALOG_VERSION = 2
        const val YOUTUBE_LICENSE = "YouTube – shown with the official YouTube player"
    }
}
