package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.ExerciseEntity
import com.myform.ai.data.local.ExerciseMediaEntity
import com.myform.ai.data.local.MediaRole
import com.myform.ai.data.local.MediaType
import com.myform.ai.di.Clock
import com.myform.ai.data.local.CatalogSeeder.Companion.YOUTUBE_LICENSE
import com.myform.ai.data.remote.CoachBackendClient
import com.myform.ai.data.remote.NetResult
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
    private val backend: CoachBackendClient,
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
        require(uri != null && uri.scheme?.lowercase() == "https" && !uri.host.isNullOrBlank()) { tr("Enter a full https:// link", "أدخل رابطًا كاملًا يبدأ بـ https://") }
        val type = classify(u)
        val now = clock.now()
        val media = ExerciseMediaEntity(
            id = "user:" + UUID.randomUUID(),
            exerciseId = exerciseId,
            type = type,
            role = if (type == MediaType.IMAGE) MediaRole.TECHNIQUE else MediaRole.DEMO,
            url = u,
            title = title.ifBlank { if (type == MediaType.WEB_LINK) tr("Technique guide", "شرح الأداء") else tr("Demonstration", "عرض توضيحي") }.take(80),
            sourceName = sourceName.ifBlank { uri.host.removePrefix("www.") }.take(60),
            license = license.ifBlank { tr("Unknown – streamed from source", "غير معروف – يُعرض من المصدر") }.take(80),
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

    /** True when the app can ask the backend for more videos. */
    suspend fun canSearchVideos(): Boolean = backend.isConfigured()

    /**
     * Asks the backend for embeddable YouTube videos of [e] and stores the new ones, so they are
     * there offline next time and travel with backups. Only video ids, titles and channel names are
     * kept: playback always goes through YouTube's own player. Returns how many were added.
     */
    suspend fun findVideos(e: ExerciseEntity): NetResult<Int> {
        val query = searchName(e) + " exercise proper form"
        return when (val r = backend.searchVideos(query)) {
            is NetResult.Ok -> {
                val current = dao.mediaFor(e.id)
                val existing = current.mapNotNullTo(HashSet()) { youtubeId(it.url) }
                val now = clock.now()
                val base = current.maxOfOrNull { it.sortOrder }?.coerceAtLeast(50) ?: 50
                val rows = r.value.videos.filter { it.videoId !in existing }.mapIndexed { i, v ->
                    val url = "https://www.youtube.com/watch?v=${v.videoId}"
                    ExerciseMediaEntity(
                        id = "yt:${e.id}:${v.videoId}",
                        exerciseId = e.id,
                        type = MediaType.YOUTUBE,
                        role = MediaRole.DEMO,
                        url = url,
                        title = v.title.take(120),
                        description = tr("Found by YouTube search", "من البحث في يوتيوب"),
                        sourceName = v.channel.take(60),
                        license = YOUTUBE_LICENSE,
                        attributionUrl = url,
                        downloadAllowed = false,
                        sortOrder = base + 1 + i,
                        isUserAdded = true,
                        createdAt = now,
                        updatedAt = now,
                    )
                }
                if (rows.isNotEmpty()) dao.upsertMedia(rows)
                NetResult.Ok(rows.size)
            }
            is NetResult.NotConfigured -> r
            is NetResult.Offline -> r
            is NetResult.HttpError -> r
        }
    }

    suspend fun createCustom(name: String, primary: MuscleGroup, secondary: List<MuscleGroup>, equipment: Equipment, instructions: List<String>): String {
        require(name.isNotBlank()) { tr("Name is required", "الاسم مطلوب") }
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
            breathing = tr("Exhale during the effort, inhale on the return.", "ازفر أثناء الجهد، واستنشق أثناء العودة."),
            commonMistakes = emptyList(),
            correctVsIncorrect = emptyList(),
            safetyTips = listOf(tr("Use a load you can control through the full range of motion.", "استخدم وزنًا تتحكم به خلال المدى الكامل للحركة.")),
            defaultSets = 3, defaultRepMin = 8, defaultRepMax = 12, defaultRestSeconds = 90,
            incrementKg = equipment.defaultIncrementKg.takeIf { it > 0 },
            alternativeIds = emptyList(),
            isCustom = true,
            isCurated = false,
            sourceName = tr("You", "أنت"),
            sourceLicense = tr("Personal", "شخصي"),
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
        /**
         * English search words for [e]. Catalog ids are the English names, so this works the same when
         * the screen shows the Arabic name; YouTube has far more English technique videos.
         */
        fun searchName(e: ExerciseEntity): String =
            if (e.isCustom) e.name else e.id.replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ").trim()

        /** The 11-character video id of a YouTube link, or null. */
        fun youtubeId(url: String): String? {
            val m = Regex("(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|embed/|live/)|youtu\\.be/)([A-Za-z0-9_-]{11})").find(url)
            return m?.groupValues?.get(1)
        }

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
