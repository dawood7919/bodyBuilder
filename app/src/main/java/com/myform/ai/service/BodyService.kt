package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import android.net.Uri
import com.myform.ai.data.local.BodyDao
import com.myform.ai.data.local.BodyMeasurementEntity
import com.myform.ai.data.local.MilestoneEntity
import com.myform.ai.data.local.ProgressPhotoEntity
import com.myform.ai.data.local.WeightEntryEntity
import com.myform.ai.data.local.WeightSource
import com.myform.ai.di.Clock
import com.myform.ai.domain.body.BodyComposition
import com.myform.ai.domain.energy.TrendPoint
import com.myform.ai.domain.energy.WeightPoint
import com.myform.ai.domain.energy.WeightTrend
import com.myform.ai.domain.model.PhotoPose
import com.myform.ai.media.PhotoStore
import com.myform.ai.media.StoredPhoto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class WeightSeries(val raw: List<WeightEntryEntity>, val trend: List<TrendPoint>, val weeklyRateKg: Double?) {
    val latest: Double? get() = raw.lastOrNull()?.weightKg
    val latestTrend: Double? get() = trend.lastOrNull()?.trendKg
}

/** One check-in date with the photos taken that day, keyed by pose. */
data class PhotoSet(val epochDay: Long, val photos: Map<PhotoPose, ProgressPhotoEntity>, val weightKg: Double?)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class BodyService @Inject constructor(
    private val dao: BodyDao,
    private val profiles: ProfileService,
    private val photosStore: PhotoStore,
    private val clock: Clock,
) {
    val measurements: Flow<List<BodyMeasurementEntity>> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(emptyList()) else dao.observeMeasurements(it) }

    val weights: Flow<WeightSeries> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(emptyList()) else dao.observeWeights(it) }.map { list ->
            val pts = list.map { WeightPoint(it.epochDay, it.weightKg) }
            WeightSeries(list, WeightTrend.smooth(pts), WeightTrend.weeklyRateKg(pts, clock.today()))
        }

    val photos: Flow<List<ProgressPhotoEntity>> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(emptyList()) else dao.observePhotos(it) }

    val photoSets: Flow<List<PhotoSet>> = photos.map { list ->
        list.groupBy { it.epochDay }.map { (day, ps) ->
            PhotoSet(day, ps.sortedBy { it.capturedAt }.associateBy { it.pose }, ps.firstNotNullOfOrNull { it.weightKgAtCapture })
        }.sortedByDescending { it.epochDay }
    }

    val milestones: Flow<List<MilestoneEntity>> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(emptyList()) else dao.observeMilestones(it) }

    /** Body-fat estimate from the latest complete set of circumferences (U.S. Navy method). */
    val bodyFatEstimate: Flow<Double?> = combine(profiles.activeProfile, measurements) { p, ms ->
        if (p == null) return@combine null
        ms.firstNotNullOfOrNull { m ->
            m.bodyFatPct ?: BodyComposition.navyBodyFat(p.sex, p.heightCm, m.neckCm, m.waistCm, m.hipCm)
        }
    }

    fun photoFile(p: ProgressPhotoEntity): File = photosStore.file(p.fileName)

    // ── Weight ─────────────────────────────────────────────────────────────

    suspend fun logWeight(weightKg: Double, day: Long = clock.today(), source: WeightSource = WeightSource.MANUAL) {
        require(weightKg in 25.0..350.0) { tr("Enter a weight between 25 and 350 kg", "أدخل وزنًا بين 25 و350 كجم") }
        val pid = profiles.requireProfileId()
        // One entry per day and source: re-weighing the same day corrects it instead of duplicating.
        val existing = dao.weightOn(pid, day, source)
        dao.upsertWeight(
            existing?.copy(weightKg = weightKg, recordedAt = clock.now(), updatedAt = clock.now())
                ?: WeightEntryEntity(profileId = pid, epochDay = day, weightKg = weightKg, source = source, recordedAt = clock.now()),
        )
    }

    suspend fun deleteWeight(id: String) = dao.deleteWeight(id)

    // ── Measurements ───────────────────────────────────────────────────────

    suspend fun saveMeasurement(m: BodyMeasurementEntity): BodyMeasurementEntity {
        val pid = profiles.requireProfileId()
        val fields = listOf(m.weightKg, m.waistCm, m.chestCm, m.shouldersCm, m.armRightCm, m.armLeftCm, m.thighRightCm, m.thighLeftCm, m.neckCm, m.hipCm)
        require(fields.any { it != null }) { tr("Enter at least one measurement", "أدخل قياسًا واحدًا على الأقل") }
        fields.drop(1).filterNotNull().forEach { require(it in 10.0..250.0) { tr("Circumferences must be between 10 and 250 cm", "المحيطات يجب أن تكون بين 10 و250 سم") } }
        val saved = m.copy(profileId = pid, updatedAt = clock.now())
        dao.upsertMeasurement(saved)
        m.weightKg?.let { logWeight(it, m.epochDay, WeightSource.MEASUREMENT) }
        return saved
    }

    suspend fun measurement(id: String) = dao.measurement(id)
    suspend fun deleteMeasurement(id: String) = dao.deleteMeasurement(id)

    // ── Photos ─────────────────────────────────────────────────────────────

    suspend fun addPhoto(uri: Uri, pose: PhotoPose, day: Long, notes: String = ""): ProgressPhotoEntity =
        record(photosStore.importUri(uri), pose, day, notes)

    suspend fun addCapturedPhoto(file: File, pose: PhotoPose, day: Long, notes: String = ""): ProgressPhotoEntity =
        record(photosStore.importFile(file), pose, day, notes)

    private suspend fun record(stored: StoredPhoto, pose: PhotoPose, day: Long, notes: String): ProgressPhotoEntity {
        val pid = profiles.requireProfileId()
        val weight = dao.weightsSince(pid, day - 3).filter { it.epochDay <= day }.lastOrNull()?.weightKg ?: profiles.currentWeightKg(pid)
        val photo = ProgressPhotoEntity(
            profileId = pid, epochDay = day, pose = pose, fileName = stored.fileName, sha256 = stored.sha256, sizeBytes = stored.sizeBytes,
            width = stored.width, height = stored.height, weightKgAtCapture = weight, notes = notes, capturedAt = clock.now(),
        )
        dao.upsertPhoto(photo)
        return photo
    }

    suspend fun updatePhotoNotes(id: String, notes: String) {
        val p = dao.photo(id) ?: return
        dao.upsertPhoto(p.copy(notes = notes, updatedAt = clock.now()))
    }

    /** Removes the record, and the file once no other record (e.g. a duplicate import) uses it. */
    suspend fun deletePhoto(id: String) {
        val p = dao.photo(id) ?: return
        dao.deletePhoto(id)
        if (dao.allPhotos().none { it.fileName == p.fileName }) photosStore.delete(p.fileName)
    }

    /** Nearest photo set on or before [targetDay] — used for "1 month / 3 months / 1 year ago" comparisons. */
    suspend fun setNearest(targetDay: Long): PhotoSet? =
        photoSets.first().filter { it.epochDay <= targetDay }.maxByOrNull { it.epochDay }
}
