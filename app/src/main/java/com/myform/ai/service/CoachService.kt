package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import android.net.Uri
import android.util.Base64
import com.myform.ai.data.local.AiConversationEntity
import com.myform.ai.data.local.AiMessageEntity
import com.myform.ai.data.local.BodyDao
import com.myform.ai.data.local.CoachDao
import com.myform.ai.data.local.DailyDao
import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.ExerciseEntity
import com.myform.ai.data.local.MessageSource
import com.myform.ai.data.local.NutritionDao
import com.myform.ai.data.local.ProfileDao
import com.myform.ai.data.local.ProgramOrigin
import com.myform.ai.data.local.SessionDao
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.data.remote.CoachBackendClient
import com.myform.ai.data.remote.NetResult
import com.myform.ai.di.Clock
import com.myform.ai.domain.api.CatalogExercise
import com.myform.ai.domain.api.ChatRequest
import com.myform.ai.domain.api.ChatTurn
import com.myform.ai.domain.api.FoodEstimate
import com.myform.ai.domain.api.PhotoEstimateRequest
import com.myform.ai.domain.api.ProgramRequest
import com.myform.ai.domain.coach.AdherenceSummary
import com.myform.ai.domain.coach.CoachSnapshot
import com.myform.ai.domain.coach.ExerciseKnowledge
import com.myform.ai.domain.coach.ExerciseTrendSummary
import com.myform.ai.domain.coach.MuscleVolumeSummary
import com.myform.ai.domain.coach.OfflineCoach
import com.myform.ai.domain.coach.PlannedExercise
import com.myform.ai.domain.coach.ProfileSummary
import com.myform.ai.domain.coach.RecoverySummary
import com.myform.ai.domain.coach.SessionSummary
import com.myform.ai.domain.coach.TargetsSummary
import com.myform.ai.domain.coach.TechniqueInfo
import com.myform.ai.domain.coach.TodaySummary
import com.myform.ai.domain.coach.WeightSummary
import com.myform.ai.domain.energy.CalorieAdjustment
import com.myform.ai.domain.energy.WeightPoint
import com.myform.ai.domain.energy.WeightTrend
import com.myform.ai.domain.recovery.RecoveryAdvisor
import com.myform.ai.domain.recovery.RecoveryInput
import com.myform.ai.domain.training.ProgramTemplate
import com.myform.ai.media.PhotoStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** Exercise knowledge for the offline coach, served from the local exercise table. */
class CatalogKnowledge(private val exercises: List<ExerciseEntity>) : ExerciseKnowledge {
    private val byLower = exercises.sortedByDescending { it.name.length }.map { it.name.lowercase() to it }

    override fun findExerciseName(text: String): String? {
        val t = text.lowercase()
        byLower.firstOrNull { (n, e) -> e.isCurated && t.contains(n) }?.let { return it.second.name }
        return byLower.firstOrNull { (n, _) -> t.contains(n) }?.second?.name
    }

    override fun technique(query: String): TechniqueInfo? {
        val name = findExerciseName(query) ?: return null
        val e = exercises.first { it.name == name }
        return TechniqueInfo(e.name, listOfNotNull(e.startPosition) + e.instructions, e.breathing, e.commonMistakes, e.safetyTips)
    }
}

/**
 * Builds the [CoachSnapshot] from local data. This is the only path by which fitness data reaches
 * the AI: no photos, no notes, and the name only if the user allowed it.
 */
@Singleton
class CoachContextBuilder @Inject constructor(
    private val profiles: ProfileService,
    private val profileDao: ProfileDao,
    private val programs: ProgramService,
    private val workouts: WorkoutService,
    private val analytics: AnalyticsService,
    private val sessionDao: SessionDao,
    private val nutritionDao: NutritionDao,
    private val bodyDao: BodyDao,
    private val dailyDao: DailyDao,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    suspend fun build(includeNameOverride: Boolean? = null): CoachSnapshot? {
        val includeName = includeNameOverride ?: settings.current().aiIncludeName
        val pid = profiles.profileIdOrNull() ?: return null
        val p = profileDao.get(pid) ?: return null
        val goal = profileDao.activeGoal(pid)
        val today = clock.today()
        val target = profileDao.target(pid, today)
        val weightNow = profiles.currentWeightKg(pid) ?: 0.0

        val totals = nutritionDao.totalsBetween(pid, today, today).firstOrNull()
        val water = dailyDao.water(pid, today)
        val steps = dailyDao.activityBetween(pid, today, today).firstOrNull()?.steps
        val todayDay = programs.dayFor(today)
        val doneToday = sessionDao.completedBetween(pid, today, today).isNotEmpty()

        val plan = todayDay?.let { day ->
            programs.plannedNow(day.id).map { row ->
                val rec = workouts.recommend(row.exercise, row.planned.repMin, row.planned.repMax, row.planned.sets, row.planned.targetRir)
                PlannedExercise(row.exercise.name, row.planned.sets, row.planned.repMin, row.planned.repMax, rec.headline, rec.explanation, rec.lastSessionSummary)
            }
        }.orEmpty()

        val recent = sessionDao.completedBetween(pid, today - 27, today).sortedByDescending { it.startedAt }.take(8).map { s ->
            val prs = sessionDao.recordsForSession(s.id)
            SessionSummary(
                s.epochDay, s.nameSnapshot, s.endedAt?.let { ((it - s.startedAt) / 60_000).toInt() }, s.totalSets, s.totalVolumeKg,
                prs.map { "${it.exerciseNameSnapshot}: ${it.type.label} ${it.value}" }.distinct().take(4),
            )
        }

        val w28 = bodyDao.weightsSince(pid, today - 27)
        val pts = w28.map { WeightPoint(it.epochDay, it.weightKg) }
        val smoothed = WeightTrend.smooth(pts)
        val waist = bodyDao.measurements(pid).filter { it.waistCm != null }
        val waistNow = waist.firstOrNull()
        val waistThen = waist.lastOrNull { it.epochDay >= today - 35 && it.epochDay <= today - 21 }
        val weight = WeightSummary(
            latestKg = w28.lastOrNull()?.weightKg, trendKg = smoothed.lastOrNull()?.trendKg,
            weeklyRateKg = WeightTrend.weeklyRateKg(pts, today),
            change28DaysKg = if (smoothed.size >= 2) smoothed.last().trendKg - smoothed.first().trendKg else null,
            waistChange28DaysCm = if (waistNow != null && waistThen != null && waistNow.id != waistThen.id) waistNow.waistCm!! - waistThen.waistCm!! else null,
            weighInsLast28Days = w28.map { it.epochDay }.distinct().size,
        )

        val review = profiles.adaptiveReview()
        val trends = analytics.trends(10).map {
            ExerciseTrendSummary(it.name, it.trend.status.name, it.trend.changePercent, it.trend.explanation, it.lastSummary)
        }
        val volume = analytics.weeklyVolume(p.experience).map { MuscleVolumeSummary(it.muscle.label, it.hardSets, it.minRecommended, it.maxRecommended) }

        val rec = dailyDao.recovery(pid, today)
        val sessions14 = sessionDao.completedBetween(pid, today - 13, today).map { it.epochDay }.toSet()
        var streak = 0; var d = today
        while (d in sessions14) { streak++; d-- }
        val advice = RecoveryAdvisor.advise(
            RecoveryInput(rec?.sleepHours, rec?.energy, rec?.soreness, rec?.recoveryFeeling, sessions14.count { it > today - 7 }, streak),
        )

        val n14 = nutritionDao.totalsBetween(pid, today - 14, today - 1)
        val planned28 = programs.plannedDaysPerWeek() * 4
        val adherence = AdherenceSummary(
            workoutsLast28Days = sessionDao.completedBetween(pid, today - 27, today).map { it.epochDay }.distinct().size,
            plannedLast28Days = planned28,
            nutritionLoggedDaysLast14 = n14.count { it.mealsLogged >= 2 },
            proteinTargetHitDaysLast14 = target?.let { t -> n14.count { it.proteinG >= t.proteinG * 0.9 } } ?: 0,
        )

        return CoachSnapshot(
            epochDay = today,
            profile = ProfileSummary(
                name = if (includeName) p.name else null, sex = p.sex.name, ageYears = profiles.currentAge(p), heightCm = p.heightCm,
                weightKg = (weightNow * 10).roundToInt() / 10.0, targetWeightKg = goal?.targetWeightKg, experience = p.experience.name,
                goal = goal?.goalType?.name ?: "RECOMP", trainingDaysPerWeek = p.trainingDaysPerWeek, location = p.location.name,
                dietaryPreference = p.dietaryPreference.name,
            ),
            targets = TargetsSummary(
                target?.calories ?: 0, target?.proteinG ?: 0, target?.carbsG ?: 0, target?.fatG ?: 0, target?.waterMl ?: 0,
                target?.maintenanceEstimate, target?.source?.name ?: "NONE",
            ),
            today = TodaySummary(
                totals?.calories?.roundToInt() ?: 0, totals?.proteinG?.roundToInt() ?: 0, totals?.carbsG?.roundToInt() ?: 0,
                totals?.fatG?.roundToInt() ?: 0, water, todayDay?.name, doneToday, steps,
            ),
            todayPlan = plan,
            nextWorkoutName = programs.nextScheduled(today)?.day?.name,
            recentSessions = recent,
            weight = weight,
            calorieReview = review?.explanation,
            calorieReviewSuggestedTarget = (review as? CalorieAdjustment.Change)?.newCalories,
            exerciseTrends = trends,
            volume = volume,
            recovery = RecoverySummary(advice.score, advice.label, advice.recommendations, rec?.sleepHours),
            adherence = adherence,
        )
    }
}

sealed interface CoachAnswer {
    data class Ai(val text: String) : CoachAnswer
    data class Offline(val text: String, val reason: String) : CoachAnswer
}

sealed interface ProgramDraft {
    data class Ready(val template: ProgramTemplate, val rationale: String, val fromAi: Boolean) : ProgramDraft
    data class Failed(val message: String) : ProgramDraft
}

sealed interface PhotoEstimateResult {
    data class Ok(val items: List<FoodEstimate>, val notes: String) : PhotoEstimateResult
    data object NeedsConsent : PhotoEstimateResult
    data class Failed(val message: String) : PhotoEstimateResult
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CoachService @Inject constructor(
    private val dao: CoachDao,
    private val exerciseDao: ExerciseDao,
    private val profiles: ProfileService,
    private val programs: ProgramService,
    private val context: CoachContextBuilder,
    private val backend: CoachBackendClient,
    private val photos: PhotoStore,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    private val knowledgeCache = AtomicReference<CatalogKnowledge?>(null)

    val conversations: Flow<List<AiConversationEntity>> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(emptyList()) else dao.observeConversations(it) }

    fun messages(conversationId: String) = dao.observeMessages(conversationId)

    suspend fun aiAvailable(): Boolean = backend.isConfigured()

    suspend fun newConversation(): String {
        val c = AiConversationEntity(profileId = profiles.requireProfileId(), title = tr("New chat", "محادثة جديدة"))
        dao.upsertConversation(c)
        return c.id
    }

    suspend fun deleteConversation(id: String) = dao.deleteConversation(id)

    private suspend fun knowledge(): CatalogKnowledge =
        knowledgeCache.get() ?: CatalogKnowledge(exerciseDao.all()).also { knowledgeCache.set(it) }

    /**
     * Sends a question. The fitness snapshot is attached only with the user's data-sharing consent;
     * without the AI backend (or when it fails) the offline coach answers from the same local data.
     */
    suspend fun ask(conversationId: String, question: String): CoachAnswer {
        val text = question.trim()
        require(text.isNotEmpty())
        val conv = dao.conversation(conversationId) ?: error(tr("Conversation not found", "المحادثة غير موجودة"))
        val history = dao.messages(conversationId)
        dao.insertMessage(AiMessageEntity(conversationId = conversationId, source = MessageSource.USER, content = text, createdAt = clock.now()))
        if (history.isEmpty()) dao.upsertConversation(conv.copy(title = text.take(60), updatedAt = clock.now()))
        else dao.upsertConversation(conv.copy(updatedAt = clock.now()))

        val s = settings.current()
        val snapshot = context.build()
        val answer: CoachAnswer = if (backend.isConfigured()) {
            val turns = history.filter { it.source == MessageSource.USER || it.source == MessageSource.AI }
                .map { ChatTurn(if (it.source == MessageSource.USER) "user" else "assistant", it.content) } + ChatTurn("user", text)
            when (val r = backend.chat(ChatRequest(turns, snapshot.takeIf { s.aiShareData }))) {
                is NetResult.Ok -> CoachAnswer.Ai(r.value.reply)
                is NetResult.Offline -> offline(text, snapshot, tr("AI unavailable (offline) — answered from your data on this phone.", "الذكاء الاصطناعي غير متاح (لا يوجد اتصال) — الإجابة من بياناتك على هذا الجوال."))
                is NetResult.HttpError -> offline(text, snapshot, tr("AI service error (${r.message}) — answered from your data on this phone.", "خطأ في خدمة الذكاء الاصطناعي (${r.message}) — الإجابة من بياناتك على هذا الجوال."))
                is NetResult.NotConfigured -> offline(text, snapshot, tr("AI not configured — answered from your data on this phone.", "الذكاء الاصطناعي غير مُعدّ — الإجابة من بياناتك على هذا الجوال."))
            }
        } else {
            offline(text, snapshot, tr("Offline coach — connect an AI backend in Settings for open-ended answers.", "المدرب دون اتصال — اربط خادم الذكاء الاصطناعي من الإعدادات لإجابات مفتوحة."))
        }
        val (source, content) = when (answer) {
            is CoachAnswer.Ai -> MessageSource.AI to answer.text
            is CoachAnswer.Offline -> MessageSource.OFFLINE to answer.text
        }
        dao.insertMessage(AiMessageEntity(conversationId = conversationId, source = source, content = content, createdAt = clock.now()))
        return answer
    }

    private suspend fun offline(question: String, snapshot: CoachSnapshot?, reason: String): CoachAnswer {
        if (snapshot == null) return CoachAnswer.Offline(tr("Finish setting up your profile first, then I can coach you from your data.", "أكمل إعداد ملفك الشخصي أولًا، ثم أستطيع تدريبك بناءً على بياناتك."), reason)
        return CoachAnswer.Offline(OfflineCoach(knowledge()).answer(question, snapshot).text, reason)
    }

    /** Asks the AI for a program built only from exercises in the local catalog; validated server-side. */
    suspend fun draftProgram(request: String): ProgramDraft {
        if (!backend.isConfigured()) return ProgramDraft.Failed(tr("AI backend not configured. You can still edit your program by hand.", "خادم الذكاء الاصطناعي غير مُعدّ. يمكنك تعديل برنامجك يدويًا."))
        val catalog = exerciseDao.all().filter { it.isCurated || it.isCustom }.map {
            CatalogExercise(it.id, it.name, it.primaryMuscle.name, it.equipment.name)
        }
        val snapshot = context.build().takeIf { settings.current().aiShareData }
        return when (val r = backend.program(ProgramRequest(request, snapshot, catalog))) {
            is NetResult.Ok -> ProgramDraft.Ready(r.value.program, r.value.rationale, fromAi = true)
            is NetResult.Offline -> ProgramDraft.Failed(tr("You're offline.", "لا يوجد اتصال بالإنترنت."))
            is NetResult.HttpError -> ProgramDraft.Failed(r.message)
            is NetResult.NotConfigured -> ProgramDraft.Failed(tr("AI backend not configured.", "خادم الذكاء الاصطناعي غير مُعدّ."))
        }
    }

    /** Saves a reviewed draft as a new program; earlier programs and all workout history are kept. */
    suspend fun acceptProgram(draft: ProgramDraft.Ready): String =
        programs.createFromTemplate(draft.template, if (draft.fromAi) ProgramOrigin.AI else ProgramOrigin.TEMPLATE, activate = true)

    /** Meal photo estimate — requires the separate photo-sharing consent every time it is used. */
    suspend fun estimateMeal(uri: Uri, note: String?): PhotoEstimateResult {
        if (!settings.current().aiSharePhotos) return PhotoEstimateResult.NeedsConsent
        if (!backend.isConfigured()) return PhotoEstimateResult.Failed(tr("AI backend not configured. Log the meal manually instead.", "خادم الذكاء الاصطناعي غير مُعدّ. سجّل الوجبة يدويًا."))
        val bytes = photos.mealPhotoForUpload(uri)
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return when (val r = backend.photoEstimate(PhotoEstimateRequest(b64, "image/jpeg", note?.takeIf { it.isNotBlank() }))) {
            is NetResult.Ok -> PhotoEstimateResult.Ok(r.value.items, r.value.notes)
            is NetResult.Offline -> PhotoEstimateResult.Failed(tr("You're offline.", "لا يوجد اتصال بالإنترنت."))
            is NetResult.HttpError -> PhotoEstimateResult.Failed(r.message)
            is NetResult.NotConfigured -> PhotoEstimateResult.Failed(tr("AI backend not configured.", "خادم الذكاء الاصطناعي غير مُعدّ."))
        }
    }

    suspend fun latestConversationId(): String? = conversations.first().firstOrNull()?.id
}
