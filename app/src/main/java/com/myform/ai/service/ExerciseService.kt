package com.myform.ai.service

import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.ExerciseEntity
import com.myform.ai.data.local.ExerciseMediaEntity
import com.myform.ai.data.local.MediaRole
import com.myform.ai.data.local.MediaType
import com.myform.ai.di.Clock
import com.myform.ai.domain.model.Equipment
import com.myform.ai.domain.model.MuscleGroup
import kotlinx.coroutines.flow.Flow
import java.net.URI
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Exercise catalog access plus the user's own exercises and media links. */
@Singleton
class ExerciseService @Inject constructor(
    private val dao: ExerciseDao,
    private val clock: Clock,
) {
    val all: Flow<List<ExerciseEntity>> = dao.observeAll()
    fun exercise(id: String): Flow<ExerciseEntity?> = dao.observe(id)
    fun media(exerciseId: String): Flow<List<ExerciseMediaEntity>> = dao.observeMedia(exerciseId)
    suspend fun byIds(ids: List<String>): List<ExerciseEntity> = if (ids.isEmpty()) emptyList() else dao.getByIds(ids)

    /** Alternatives: curated alternatives first, then same primary muscle with similar equipment. */
    suspend fun alternatives(e: ExerciseEntity, limit: Int = 6): List<ExerciseEntity> {
        val listed = byIds(e.alternativeIds)
        if (listed.size >= limit) return listed.take(limit)
        val extra = dao.all().filter { it.id != e.id && it.primaryMuscle == e.primaryMuscle && it.id !in e.alternativeIds }
            .sortedWith(compareByDescending<ExerciseEntity> { it.isCurated }.thenBy { if (it.equipment == e.equipment) 1 else 0 })
        return (listed + extra).take(limit)
    }

    /**
     * Adds a link the user found (for example a demonstration video). The link type decides playback:
     * direct video files play in the in-app player, YouTube opens in the official YouTube app or site,
     * anything else opens in the browser. A local copy is only allowed when the user confirms the
     * source permits downloading.
     */
    suspend fun addUserMedia(
        exerciseId: String, url: String, title: String, sourceName: String, license: String, downloadAllowed: Boolean,
    ): ExerciseMediaEntity {
        val u = url.trim()
        val uri = runCatching { URI(u) }.getOrNull()
        require(uri != null && uri.scheme?.lowercase() == "https" && !uri.host.isNullOrBlank()) { "Enter a full https:// link" }
        val type = classify(u)
        val now = clock.now()
        val media = ExerciseMediaEntity(
            id = "user:" + UUID.randomUUID(),
            exerciseId = exerciseId,
            type = type,
            role = if (type == MediaType.IMAGE) MediaRole.TECHNIQUE else MediaRole.DEMO,
            url = u,
            title = title.ifBlank { if (type == MediaType.WEB_LINK) "Technique guide" else "Demonstration" }.take(80),
            sourceName = sourceName.ifBlank { uri.host.removePrefix("www.") }.take(60),
            license = license.ifBlank { "Unknown – streamed from source" }.take(80),
            attributionUrl = u,
            downloadAllowed = downloadAllowed && (type == MediaType.VIDEO || type == MediaType.IMAGE),
            sortOrder = 100,
            isUserAdded = true,
            createdAt = now,
            updatedAt = now,
        )
        dao.upsertMedia(listOf(media))
        return media
    }

    suspend fun deleteUserMedia(id: String) = dao.deleteUserMedia(id)

    suspend fun createCustom(name: String, primary: MuscleGroup, secondary: List<MuscleGroup>, equipment: Equipment, instructions: List<String>): String {
        require(name.isNotBlank()) { "Name is required" }
        val now = clock.now()
        val e = ExerciseEntity(
            id = "custom:" + UUID.randomUUID(),
            name = name.trim().take(60),
            primaryMuscle = primary,
            secondaryMuscles = secondary.filter { it != primary },
            equipment = equipment,
            level = "custom",
            mechanic = null,
            force = null,
            instructions = instructions.filter { it.isNotBlank() },
            startPosition = null,
            breathing = "Exhale during the effort, inhale on the return.",
            commonMistakes = emptyList(),
            correctVsIncorrect = emptyList(),
            safetyTips = listOf("Use a load you can control through the full range of motion."),
            defaultSets = 3, defaultRepMin = 8, defaultRepMax = 12, defaultRestSeconds = 90,
            incrementKg = equipment.defaultIncrementKg.takeIf { it > 0 },
            alternativeIds = emptyList(),
            isCustom = true,
            isCurated = false,
            sourceName = "You",
            sourceLicense = "Personal",
            sourceUrl = null,
            createdAt = now,
            updatedAt = now,
        )
        dao.upsert(e)
        return e.id
    }

    suspend fun deleteCustom(id: String) = dao.deleteCustom(id)

    /** Smallest load jump the progression engine may suggest (e.g. 1 kg dumbbells at your gym). */
    suspend fun setIncrement(id: String, kg: Double?) {
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(incrementKg = kg?.coerceIn(0.25, 20.0), updatedAt = clock.now()))
    }

    companion object {
        fun classify(url: String): MediaType {
            val lower = url.lowercase()
            val host = runCatching { URI(url).host?.lowercase() }.getOrNull().orEmpty()
            val path = lower.substringBefore('?')
            return when {
                host.endsWith("youtube.com") || host == "youtu.be" -> MediaType.YOUTUBE
                listOf(".mp4", ".webm", ".m3u8", ".mov").any { path.endsWith(it) } -> MediaType.VIDEO
                listOf(".jpg", ".jpeg", ".png", ".webp", ".gif").any { path.endsWith(it) } -> MediaType.IMAGE
                else -> MediaType.WEB_LINK
            }
        }
    }
}
