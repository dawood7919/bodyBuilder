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

    suspend fun ensureSeeded() = mutex.withLock {
        if (settings.current().catalogVersion >= CATALOG_VERSION && db.exerciseDao().builtinCount() > 0) return@withLock
        withContext(Dispatchers.IO) {
            seedExercises()
            seedFoods()
            seedReminders()
        }
        settings.setCatalogVersion(CATALOG_VERSION)
    }

    private suspend fun seedExercises() {
        val file = json.decodeFromString(CatalogFile.serializer(), context.assets.open("exercises.json").bufferedReader().use { it.readText() })
        val dao = db.exerciseDao()
        val existing = dao.all().associateBy { it.id }
        val now = System.currentTimeMillis()
        val exercises = file.exercises.map { e ->
            val old = existing[e.id]
            ExerciseEntity(
                id = e.id,
                name = e.name,
                primaryMuscle = runCatching { MuscleGroup.valueOf(e.primary) }.getOrDefault(MuscleGroup.FULL_BODY),
                secondaryMuscles = e.secondary.mapNotNull { runCatching { MuscleGroup.valueOf(it) }.getOrNull() },
                equipment = Equipment.fromDataset(e.equipment),
                level = e.level,
                mechanic = e.mechanic,
                force = e.force,
                instructions = e.instructions,
                startPosition = e.start,
                breathing = e.breathing,
                commonMistakes = e.mistakes,
                correctVsIncorrect = e.cv,
                safetyTips = e.safety,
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
                    title = if (i == 0) "Starting position" else "End position",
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
    }

    private suspend fun seedFoods() {
        val dao = db.nutritionDao()
        if (dao.builtinCount() > 0) return
        val file = json.decodeFromString(FoodFile.serializer(), context.assets.open("foods.json").bufferedReader().use { it.readText() })
        dao.upsertFoods(
            file.foods.mapIndexed { i, f ->
                FoodEntity(
                    id = "builtin:$i:${f.name.lowercase().filter { it.isLetterOrDigit() }.take(40)}",
                    name = f.name, brand = null,
                    servingSizeG = f.servingG, servingLabel = f.serving,
                    kcalPer100g = f.kcal, proteinPer100g = f.p, carbsPer100g = f.c, fatPer100g = f.f, fiberPer100g = f.fiber,
                    barcode = null, source = FoodSource.BUILTIN,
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
        const val CATALOG_VERSION = 1
    }
}
