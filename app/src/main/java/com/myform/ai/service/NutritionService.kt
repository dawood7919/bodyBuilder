package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import androidx.room.withTransaction
import com.myform.ai.data.local.DailyNutritionEntity
import com.myform.ai.data.local.DailyNutritionTotals
import com.myform.ai.data.local.FoodEntity
import com.myform.ai.data.local.FoodSource
import com.myform.ai.data.local.MealEntryEntity
import com.myform.ai.data.local.MealPlanEntity
import com.myform.ai.data.local.MyFormDatabase
import com.myform.ai.data.local.NutritionDao
import com.myform.ai.data.local.SavedMealEntity
import com.myform.ai.data.local.SavedMealItemEntity
import com.myform.ai.data.local.SavedMealWithItems
import com.myform.ai.data.local.newId
import com.myform.ai.data.remote.NetResult
import com.myform.ai.data.remote.OpenFoodFactsClient
import com.myform.ai.di.Clock
import com.myform.ai.domain.api.FoodEstimate
import com.myform.ai.domain.model.MealType
import com.myform.ai.domain.nutrition.Budget
import com.myform.ai.domain.nutrition.FoodNutrients
import com.myform.ai.domain.nutrition.MealPlan
import com.myform.ai.domain.nutrition.MealPlanner
import com.myform.ai.domain.nutrition.foodKey
import com.myform.ai.domain.nutrition.PlannerRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

data class Nutrients(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val fiber: Double)

fun FoodEntity.forGrams(g: Double) = Nutrients(
    kcalPer100g * g / 100, proteinPer100g * g / 100, carbsPer100g * g / 100, fatPer100g * g / 100, fiberPer100g * g / 100,
)

data class CustomFoodInput(
    val name: String,
    val brand: String?,
    val servingG: Double,
    val servingLabel: String,
    /** Values per serving as printed on a label; converted to per 100 g for storage. */
    val kcalPerServing: Double,
    val proteinPerServing: Double,
    val carbsPerServing: Double,
    val fatPerServing: Double,
    val fiberPerServing: Double,
    val barcode: String? = null,
)

sealed interface BarcodeResult {
    data class Found(val food: FoodEntity, val fromCache: Boolean) : BarcodeResult
    data object NotFound : BarcodeResult
    data class Failed(val message: String) : BarcodeResult
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NutritionService @Inject constructor(
    private val db: MyFormDatabase,
    private val dao: NutritionDao,
    private val profiles: ProfileService,
    private val off: OpenFoodFactsClient,
    private val json: Json,
    private val clock: Clock,
) {
    fun search(query: String): Flow<List<FoodEntity>> = dao.search(query.trim())
    val recentFoods: Flow<List<FoodEntity>> = dao.observeRecent()
    fun food(id: String) = dao.observeFood(id)

    fun entries(day: Long): Flow<List<MealEntryEntity>> =
        profiles.activeProfileId.flatMapLatest { pid -> if (pid == null) flowOf(emptyList()) else dao.observeEntries(pid, day) }

    fun totals(day: Long): Flow<DailyNutritionTotals?> =
        profiles.activeProfileId.flatMapLatest { pid -> if (pid == null) flowOf(null) else dao.observeTotals(pid, day) }

    fun totalsBetween(from: Long, to: Long): Flow<List<DailyNutritionTotals>> =
        profiles.activeProfileId.flatMapLatest { pid -> if (pid == null) flowOf(emptyList()) else dao.observeTotalsBetween(pid, from, to) }

    fun dayStatus(day: Long): Flow<DailyNutritionEntity?> =
        profiles.activeProfileId.flatMapLatest { pid -> if (pid == null) flowOf(null) else dao.observeDayStatus(pid, day) }

    val savedMeals: Flow<List<SavedMealWithItems>> =
        profiles.activeProfileId.flatMapLatest { pid -> if (pid == null) flowOf(emptyList()) else dao.observeSavedMeals(pid) }

    // ── Logging ────────────────────────────────────────────────────────────

    suspend fun log(day: Long, meal: MealType, food: FoodEntity, grams: Double): MealEntryEntity {
        require(grams > 0 && grams < 5000) { tr("Enter a portion between 1 g and 5 kg", "أدخل كمية بين 1 جم و5 كجم") }
        val pid = profiles.requireProfileId()
        val n = food.forGrams(grams)
        val entry = MealEntryEntity(
            profileId = pid, epochDay = day, mealType = meal, foodId = food.id, foodNameSnapshot = food.name, grams = grams,
            calories = n.kcal, proteinG = n.protein, carbsG = n.carbs, fatG = n.fat, fiberG = n.fiber,
            isEstimate = food.source == FoodSource.AI_ESTIMATE, loggedAt = clock.now(),
        )
        dao.insertEntries(listOf(entry))
        dao.touch(food.id, clock.now())
        return entry
    }

    /** Logs AI photo estimates the user reviewed. They are flagged as estimates and keep no food link. */
    suspend fun logEstimates(day: Long, meal: MealType, items: List<FoodEstimate>) {
        val pid = profiles.requireProfileId()
        val now = clock.now()
        dao.insertEntries(
            items.filter { it.grams > 0 }.mapIndexed { i, it ->
                MealEntryEntity(
                    profileId = pid, epochDay = day, mealType = meal, foodId = null, foodNameSnapshot = it.name, grams = it.grams,
                    calories = it.calories, proteinG = it.proteinG, carbsG = it.carbsG, fatG = it.fatG, fiberG = it.fiberG,
                    isEstimate = true, loggedAt = now + i,
                )
            },
        )
    }

    /** Changes the portion; nutrients are recomputed from the food when it still exists, else scaled. */
    suspend fun updatePortion(entryId: String, grams: Double, meal: MealType? = null) {
        require(grams > 0 && grams < 5000)
        val e = dao.entry(entryId) ?: return
        val food = e.foodId?.let { dao.food(it) }
        val n = food?.forGrams(grams) ?: run {
            val f = if (e.grams > 0) grams / e.grams else 1.0
            Nutrients(e.calories * f, e.proteinG * f, e.carbsG * f, e.fatG * f, e.fiberG * f)
        }
        dao.updateEntry(
            e.copy(
                grams = grams, mealType = meal ?: e.mealType, calories = n.kcal, proteinG = n.protein, carbsG = n.carbs,
                fatG = n.fat, fiberG = n.fiber, updatedAt = clock.now(),
            ),
        )
    }

    suspend fun deleteEntry(id: String) = dao.deleteEntry(id)

    /** Copies a meal (or the whole day when [meal] is null) from one day to another. */
    suspend fun copy(fromDay: Long, toDay: Long, meal: MealType?): Int {
        val pid = profiles.requireProfileId()
        val now = clock.now()
        val src = dao.entries(pid, fromDay).filter { meal == null || it.mealType == meal }
        dao.insertEntries(src.mapIndexed { i, e -> e.copy(id = newId(), epochDay = toDay, loggedAt = now + i, createdAt = now, updatedAt = now) })
        return src.size
    }

    suspend fun setDayComplete(day: Long, complete: Boolean) {
        val pid = profiles.requireProfileId()
        val id = "$pid:$day"
        val existing = dao.observeDayStatus(pid, day).first()
        dao.upsertDayStatus(existing?.copy(markedComplete = complete, updatedAt = clock.now()) ?: DailyNutritionEntity(id, pid, day, complete))
    }

    // ── Foods ──────────────────────────────────────────────────────────────

    suspend fun createCustomFood(input: CustomFoodInput, existingId: String? = null): FoodEntity {
        require(input.name.isNotBlank()) { tr("Name is required", "الاسم مطلوب") }
        require(input.servingG > 0) { tr("Serving size must be above 0 g", "حجم الحصة يجب أن يكون أكبر من 0 جم") }
        val k = 100.0 / input.servingG
        val existing = existingId?.let { dao.food(it) }
        val food = FoodEntity(
            id = existing?.id ?: newId(),
            name = input.name.trim(), brand = input.brand?.trim()?.ifEmpty { null },
            servingSizeG = input.servingG, servingLabel = input.servingLabel.ifBlank { tr("${input.servingG.toInt()} g", "${input.servingG.toInt()} جم") },
            kcalPer100g = input.kcalPerServing * k, proteinPer100g = input.proteinPerServing * k, carbsPer100g = input.carbsPerServing * k,
            fatPer100g = input.fatPerServing * k, fiberPer100g = input.fiberPerServing * k,
            barcode = input.barcode, source = existing?.source?.takeIf { it != FoodSource.BUILTIN } ?: FoodSource.CUSTOM,
            isFavorite = existing?.isFavorite ?: false, lastUsedAt = existing?.lastUsedAt,
            createdAt = existing?.createdAt ?: clock.now(), updatedAt = clock.now(),
        )
        dao.upsertFood(food)
        return food
    }

    suspend fun toggleFavorite(foodId: String) {
        val f = dao.food(foodId) ?: return
        dao.upsertFood(f.copy(isFavorite = !f.isFavorite, updatedAt = clock.now()))
    }

    suspend fun deleteFood(foodId: String) = dao.deleteNonBuiltin(foodId)

    /** Local cache first, then Open Food Facts. A found product is saved so the next scan works offline. */
    suspend fun lookupBarcode(barcode: String): BarcodeResult {
        dao.byBarcode(barcode)?.let { return BarcodeResult.Found(it, fromCache = true) }
        return when (val r = off.lookup(barcode)) {
            is NetResult.Ok -> {
                val p = r.value ?: return BarcodeResult.NotFound
                val food = FoodEntity(
                    name = p.name, brand = p.brand, servingSizeG = p.servingG, servingLabel = p.servingLabel,
                    kcalPer100g = p.kcal, proteinPer100g = p.protein, carbsPer100g = p.carbs, fatPer100g = p.fat, fiberPer100g = p.fiber,
                    barcode = p.barcode, source = FoodSource.OPEN_FOOD_FACTS,
                )
                dao.upsertFood(food)
                BarcodeResult.Found(food, fromCache = false)
            }
            is NetResult.Offline -> BarcodeResult.Failed(tr("You're offline. Connect to look up new barcodes, or add the food manually.", "لا يوجد اتصال. اتصل بالإنترنت للبحث عن باركود جديد، أو أضف الطعام يدويًا."))
            is NetResult.HttpError -> BarcodeResult.Failed(r.message)
            is NetResult.NotConfigured -> BarcodeResult.Failed(tr("Barcode lookup is not available", "البحث بالباركود غير متاح"))
        }
    }

    // ── Saved meals ────────────────────────────────────────────────────────

    suspend fun saveMealFromDay(name: String, day: Long, meal: MealType): SavedMealEntity? {
        val pid = profiles.requireProfileId()
        val entries = dao.entries(pid, day).filter { it.mealType == meal && it.foodId != null }
        if (entries.isEmpty()) return null
        return saveMeal(name, entries.map { it.foodId!! to it.grams })
    }

    suspend fun saveMeal(name: String, items: List<Pair<String, Double>>): SavedMealEntity {
        val pid = profiles.requireProfileId()
        val meal = SavedMealEntity(profileId = pid, name = name.trim().ifEmpty { tr("My meal", "وجبتي") })
        db.withTransaction {
            dao.upsertSavedMeal(meal)
            dao.insertSavedMealItems(items.mapIndexed { i, (foodId, g) -> SavedMealItemEntity(mealId = meal.id, foodId = foodId, grams = g, position = i) })
        }
        return meal
    }

    suspend fun logSavedMeal(mealId: String, day: Long, mealType: MealType) {
        val m = dao.savedMeal(mealId) ?: return
        m.items.sortedBy { it.item.position }.forEach { log(day, mealType, it.food, it.item.grams) }
        dao.upsertSavedMeal(m.meal.copy(updatedAt = clock.now()))
    }

    suspend fun toggleSavedMealFavorite(mealId: String) {
        val m = dao.savedMeal(mealId) ?: return
        dao.upsertSavedMeal(m.meal.copy(isFavorite = !m.meal.isFavorite, updatedAt = clock.now()))
    }

    suspend fun deleteSavedMeal(id: String) = dao.deleteSavedMeal(id)

    // ── Meal planning ──────────────────────────────────────────────────────

    fun mealPlan(day: Long): Flow<MealPlan?> =
        profiles.activeProfileId.flatMapLatest { pid ->
            if (pid == null) flowOf(null) else dao.observeMealPlan(pid, day).map { e ->
                e?.let { runCatching { json.decodeFromString(MealPlan.serializer(), it.planJson) }.getOrNull() }
            }
        }

    suspend fun generatePlan(
        day: Long,
        budget: Budget,
        maxCookMinutes: Int,
        availableFoods: Set<String>,
        excludedFoods: Set<String>,
    ): MealPlan {
        val pid = profiles.requireProfileId()
        val profile = profiles.activeProfile.first() ?: throw NoProfileException()
        val target = profiles.observeTarget(day).first() ?: error(tr("Set up your nutrition targets first", "اضبط أهدافك الغذائية أولًا"))
        val foods = dao.allFoods().map { FoodNutrients(it.name, it.kcalPer100g, it.proteinPer100g, it.carbsPer100g, it.fatPer100g, it.fiberPer100g, it.plannerKey()) }
        val plan = MealPlanner(foods).plan(
            PlannerRequest(
                calories = target.calories, proteinG = target.proteinG, diet = profile.dietaryPreference, budget = budget,
                maxCookMinutes = maxCookMinutes, availableFoods = availableFoods.map { it.lowercase() }.toSet(),
                excludedFoods = excludedFoods.map { it.lowercase() }.toSet(), seed = day,
            ),
        )
        storePlan(pid, day, plan)
        return plan
    }

    suspend fun choosePlanMeal(day: Long, slot: MealType, templateId: String) {
        val pid = profiles.requireProfileId()
        val plan = mealPlan(day).first() ?: return
        storePlan(pid, day, plan.withChoice(slot, templateId))
    }

    /** Logs the chosen meal of a plan slot; foods are matched to the food table by name. */
    suspend fun logPlanMeal(day: Long, slot: MealType) {
        val plan = mealPlan(day).first() ?: return
        val meal = plan.slots.firstOrNull { it.slot == slot }?.chosen ?: return
        val foods = dao.allFoods()
        val byKey = foods.associateBy { foodKey(it.plannerKey()) }
        val byName = foods.associateBy { it.name.lowercase() }
        meal.items.forEach { item -> (byKey[item.key] ?: byName[item.food.lowercase()])?.let { log(day, slot, it, item.grams) } }
    }

    /** Built-in foods keep their English reference key in the id (see CatalogSeeder), whatever language the name is in. */
    private fun FoodEntity.plannerKey(): String =
        if (source == FoodSource.BUILTIN && id.startsWith("builtin:")) id.substringAfterLast(':') else name

    private suspend fun storePlan(pid: String, day: Long, plan: MealPlan) {
        dao.upsertMealPlan(
            MealPlanEntity(
                id = "$pid:$day", profileId = pid, epochDay = day, title = tr("Plan for day $day", "خطة اليوم $day"),
                planJson = json.encodeToString(MealPlan.serializer(), plan), source = "planner", updatedAt = clock.now(),
            ),
        )
    }
}
