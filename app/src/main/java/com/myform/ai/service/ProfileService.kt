package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import com.myform.ai.data.local.BodyDao
import com.myform.ai.data.local.BodyMeasurementEntity
import com.myform.ai.data.local.DailyDao
import com.myform.ai.data.local.FitnessGoalEntity
import com.myform.ai.data.local.NutritionDao
import com.myform.ai.data.local.NutritionTargetEntity
import com.myform.ai.data.local.ProfileDao
import com.myform.ai.data.local.TargetSource
import com.myform.ai.data.local.UserProfileEntity
import com.myform.ai.data.local.WeightEntryEntity
import com.myform.ai.data.local.WeightSource
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.di.Clock
import com.myform.ai.domain.energy.AdaptiveTdeeEngine
import com.myform.ai.domain.energy.CalorieAdjustment
import com.myform.ai.domain.energy.DailyIntake
import com.myform.ai.domain.energy.EnergyCalculator
import com.myform.ai.domain.energy.EnergyInput
import com.myform.ai.domain.energy.WeightPoint
import com.myform.ai.domain.energy.WeightTrend
import com.myform.ai.domain.model.ActivityLevel
import com.myform.ai.domain.model.DietaryPreference
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.GoalType
import com.myform.ai.domain.model.Sex
import com.myform.ai.domain.model.TrainingLocation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

class NoProfileException : IllegalStateException(tr("No active profile", "لا يوجد ملف شخصي نشط"))

data class OnboardingInput(
    val name: String,
    val sex: Sex,
    val ageYears: Int,
    val heightCm: Double,
    val weightKg: Double,
    val experience: Experience,
    val trainingDaysPerWeek: Int,
    val location: TrainingLocation,
    val goal: GoalType,
    val targetWeightKg: Double?,
    val dietaryPreference: DietaryPreference,
    val activityLevel: ActivityLevel,
    val averageDailySteps: Int?,
    val measurements: BodyMeasurementEntity?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ProfileService @Inject constructor(
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val bodyDao: BodyDao,
    private val nutritionDao: NutritionDao,
    private val dailyDao: DailyDao,
    private val clock: Clock,
) {
    val activeProfileId: Flow<String?> = settings.activeProfileId

    val activeProfile: Flow<UserProfileEntity?> =
        settings.activeProfileId.flatMapLatest { id -> if (id == null) flowOf(null) else profileDao.observe(id) }

    val activeGoal: Flow<FitnessGoalEntity?> =
        settings.activeProfileId.flatMapLatest { id -> if (id == null) flowOf(null) else profileDao.observeActiveGoal(id) }

    fun observeTarget(day: Long): Flow<NutritionTargetEntity?> =
        settings.activeProfileId.flatMapLatest { id -> if (id == null) flowOf(null) else profileDao.observeTarget(id, day) }

    suspend fun requireProfileId(): String = settings.current().activeProfileId ?: throw NoProfileException()

    suspend fun profileIdOrNull(): String? = settings.current().activeProfileId

    suspend fun awaitProfileId(): String = settings.activeProfileId.filterNotNull().first()

    fun currentAge(p: UserProfileEntity, today: Long = clock.today()): Int = p.ageYears + ((today - p.ageSetEpochDay) / 365).toInt()

    /** Latest smoothed body weight, falling back to the last raw entry. */
    suspend fun currentWeightKg(profileId: String): Double? {
        val recent = bodyDao.weightsSince(profileId, clock.today() - 60).map { WeightPoint(it.epochDay, it.weightKg) }
        return WeightTrend.smooth(recent).lastOrNull()?.trendKg ?: bodyDao.latestWeight(profileId)?.weightKg
    }

    suspend fun createFromOnboarding(input: OnboardingInput): String {
        val today = clock.today()
        val profile = UserProfileEntity(
            name = input.name.trim().ifEmpty { tr("Athlete", "بطل") },
            sex = input.sex,
            ageYears = input.ageYears,
            ageSetEpochDay = today,
            heightCm = input.heightCm,
            activityLevel = input.activityLevel,
            experience = input.experience,
            trainingDaysPerWeek = input.trainingDaysPerWeek,
            location = input.location,
            dietaryPreference = input.dietaryPreference,
            averageDailySteps = input.averageDailySteps,
        )
        profileDao.upsert(profile)
        profileDao.upsertGoal(
            FitnessGoalEntity(
                profileId = profile.id,
                goalType = input.goal,
                targetWeightKg = input.targetWeightKg,
                weeklyRateKg = null,
                phaseName = phaseName(input.goal),
                startEpochDay = today,
            ),
        )
        bodyDao.upsertWeight(WeightEntryEntity(profileId = profile.id, epochDay = today, weightKg = input.weightKg, source = WeightSource.MANUAL))
        input.measurements?.let { bodyDao.upsertMeasurement(it.copy(profileId = profile.id, epochDay = today, weightKg = input.weightKg)) }
        settings.setActiveProfile(profile.id)
        recalculateTargets(profile.id, tr("Initial estimate from your profile", "تقدير أولي من ملفك الشخصي"))
        return profile.id
    }

    fun phaseName(goal: GoalType) = when (goal) {
        GoalType.LEAN_BULK -> tr("Lean bulk – phase 1", "تضخيم نظيف – المرحلة 1")
        GoalType.RECOMP -> tr("Recomposition", "إعادة تشكيل الجسم")
        GoalType.MAINTAIN -> tr("Maintenance", "ثبات")
        GoalType.CUT -> tr("Fat loss", "خسارة دهون")
    }

    suspend fun updateProfile(updated: UserProfileEntity) {
        profileDao.upsert(updated.copy(updatedAt = clock.now()))
        recalculateTargets(updated.id, tr("Profile updated", "حُدّث الملف الشخصي"))
    }

    suspend fun updateGoal(goalType: GoalType, targetWeightKg: Double?, weeklyRateKg: Double?) {
        val pid = requireProfileId()
        val current = profileDao.activeGoal(pid)
        if (current != null && current.goalType == goalType) {
            profileDao.upsertGoal(current.copy(targetWeightKg = targetWeightKg, weeklyRateKg = weeklyRateKg, updatedAt = clock.now()))
        } else {
            profileDao.deactivateGoals(pid)
            profileDao.upsertGoal(
                FitnessGoalEntity(
                    profileId = pid, goalType = goalType, targetWeightKg = targetWeightKg, weeklyRateKg = weeklyRateKg,
                    phaseName = phaseName(goalType), startEpochDay = clock.today(),
                ),
            )
        }
        recalculateTargets(pid, tr("Goal changed", "تغيّر الهدف"))
    }

    suspend fun energyInput(profileId: String): EnergyInput? {
        val p = profileDao.get(profileId) ?: return null
        val goal = profileDao.activeGoal(profileId)
        val weight = currentWeightKg(profileId) ?: return null
        val today = clock.today()
        val steps = dailyDao.activityBetween(profileId, today - 14, today).mapNotNull { it.steps }.takeIf { it.size >= 5 }?.average()?.roundToInt()
        return EnergyInput(
            sex = p.sex, ageYears = currentAge(p), heightCm = p.heightCm, weightKg = weight,
            activityLevel = p.activityLevel, trainingDaysPerWeek = p.trainingDaysPerWeek,
            goal = goal?.goalType ?: GoalType.LEAN_BULK, experience = p.experience,
            averageDailySteps = steps ?: p.averageDailySteps, weeklyRateKg = goal?.weeklyRateKg,
        )
    }

    /** Recomputes the calculated target from the profile and current weight (Mifflin-St Jeor). */
    suspend fun recalculateTargets(profileId: String, reason: String): NutritionTargetEntity? {
        val input = energyInput(profileId) ?: return null
        val e = EnergyCalculator.estimate(input)
        val m = EnergyCalculator.macros(e.targetCalories, input.weightKg, input.goal, input.trainingDaysPerWeek)
        val target = NutritionTargetEntity(
            profileId = profileId,
            effectiveFromEpochDay = clock.today(),
            calories = m.calories, proteinG = m.proteinG, carbsG = m.carbsG, fatG = m.fatG, fiberG = m.fiberG, waterMl = m.waterMl,
            maintenanceEstimate = e.maintenanceCalories,
            source = TargetSource.CALCULATED,
            rationale = tr("$reason. ${e.method}: BMR ${e.bmr} kcal + lifestyle ${e.lifestyleCalories} + training ${e.trainingCalories} ", "$reason. ${e.method}: الأيض الأساسي ${e.bmr} سعرة + النشاط اليومي ${e.lifestyleCalories} + التمرين ${e.trainingCalories} ") +
                tr("= maintenance ≈ ${e.maintenanceCalories} kcal; goal adjustment ${"%+d".format(e.goalAdjustment)} kcal ", "= سعرات الثبات ≈ ${e.maintenanceCalories} سعرة؛ تعديل الهدف ${"%+d".format(e.goalAdjustment)} سعرة ") +
                tr("(${"%+.2f".format(e.weeklyRateKg)} kg/week). This is an estimate until your weight trend confirms it.", "(${"%+.2f".format(e.weeklyRateKg)} كجم/أسبوع). هذا تقدير حتى يؤكده اتجاه وزنك."),
        )
        profileDao.insertTarget(target)
        return target
    }

    suspend fun setManualTargets(calories: Int, proteinG: Int, carbsG: Int, fatG: Int, waterMl: Int) {
        val pid = requireProfileId()
        val prev = profileDao.target(pid, clock.today())
        profileDao.insertTarget(
            NutritionTargetEntity(
                profileId = pid, effectiveFromEpochDay = clock.today(), calories = calories, proteinG = proteinG, carbsG = carbsG,
                fatG = fatG, fiberG = (calories / 1000.0 * 14).roundToInt(), waterMl = waterMl,
                maintenanceEstimate = prev?.maintenanceEstimate, source = TargetSource.MANUAL, rationale = tr("Set manually.", "مضبوط يدويًا."),
            ),
        )
    }

    /** Reviews the last three weeks; never changes anything by itself. */
    suspend fun adaptiveReview(): CalorieAdjustment? {
        val pid = profileIdOrNull() ?: return null
        val today = clock.today()
        val target = profileDao.target(pid, today) ?: return null
        val input = energyInput(pid) ?: return null
        val desired = input.weeklyRateKg ?: EnergyCalculator.defaultWeeklyRateKg(input.goal, input.experience, input.weightKg)
        val from = today - AdaptiveTdeeEngine.WINDOW_DAYS
        val weights = bodyDao.weightsSince(pid, from).map { WeightPoint(it.epochDay, it.weightKg) }
        val status = nutritionDao.dayStatusBetween(pid, from, today).associateBy { it.epochDay }
        val intake = nutritionDao.totalsBetween(pid, from, today - 1).map {
            // A day counts as complete when the user marked it, or it has 3+ meal slots logged.
            DailyIntake(it.epochDay, it.calories.roundToInt(), status[it.epochDay]?.markedComplete ?: (it.mealsLogged >= 3))
        }
        return AdaptiveTdeeEngine.review(today, target.calories, input.goal, desired, weights, intake)
    }

    suspend fun applyAdjustment(change: CalorieAdjustment.Change) {
        val pid = requireProfileId()
        val input = energyInput(pid) ?: return
        val m = EnergyCalculator.macros(change.newCalories, input.weightKg, input.goal, input.trainingDaysPerWeek)
        profileDao.insertTarget(
            NutritionTargetEntity(
                profileId = pid, effectiveFromEpochDay = clock.today(),
                calories = m.calories, proteinG = m.proteinG, carbsG = m.carbsG, fatG = m.fatG, fiberG = m.fiberG, waterMl = m.waterMl,
                maintenanceEstimate = change.estimatedTdee, source = TargetSource.ADAPTIVE, rationale = change.explanation,
            ),
        )
        settings.setLastAdaptiveReviewDay(clock.today())
    }
}
