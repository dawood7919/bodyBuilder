package com.myform.ai.domain.nutrition

import com.myform.ai.domain.model.DietaryPreference
import com.myform.ai.domain.model.MealType
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/** Nutrients per 100 g, looked up by food name from the app's food table. */
@Serializable
data class FoodNutrients(val name: String, val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val fiber: Double = 0.0)

enum class Role { PROTEIN, CARB, FAT, VEG, FRUIT }

enum class FoodTag { POULTRY, RED_MEAT, PORK, FISH, DAIRY, EGG, GLUTEN, NUTS }

enum class Budget(val maxTier: Int) { LOW(1), MEDIUM(2), HIGH(3) }

data class Ingredient(val food: String, val grams: Double, val role: Role, val tags: Set<FoodTag> = emptySet())

data class MealTemplate(
    val id: String,
    val title: String,
    val slot: MealType,
    val ingredients: List<Ingredient>,
    val cookMinutes: Int,
    val costTier: Int,
    val method: String,
) {
    val tags: Set<FoodTag> get() = ingredients.flatMapTo(HashSet()) { it.tags }
}

data class PlannerRequest(
    val calories: Int,
    val proteinG: Int,
    val diet: DietaryPreference = DietaryPreference.NONE,
    val budget: Budget = Budget.MEDIUM,
    val maxCookMinutes: Int = 30,
    /** Lower-cased food names the user has at home; empty means "anything". */
    val availableFoods: Set<String> = emptySet(),
    /** Lower-cased food names to avoid (dislikes, allergies). */
    val excludedFoods: Set<String> = emptySet(),
    val seed: Long = 0,
)

@Serializable
data class PlannedItem(val food: String, val grams: Double, val kcal: Double, val protein: Double, val carbs: Double, val fat: Double)

@Serializable
data class PlannedMeal(
    val templateId: String,
    val slot: MealType,
    val title: String,
    val method: String,
    val cookMinutes: Int,
    val items: List<PlannedItem>,
) {
    val kcal get() = items.sumOf { it.kcal }
    val protein get() = items.sumOf { it.protein }
    val carbs get() = items.sumOf { it.carbs }
    val fat get() = items.sumOf { it.fat }
}

@Serializable
data class PlanSlot(val slot: MealType, val chosen: PlannedMeal, val alternatives: List<PlannedMeal>)

@Serializable
data class MealPlan(val slots: List<PlanSlot>, val targetKcal: Int, val targetProtein: Int, val notes: List<String>) {
    val kcal get() = slots.sumOf { it.chosen.kcal }
    val protein get() = slots.sumOf { it.chosen.protein }
    fun withChoice(slot: MealType, templateId: String): MealPlan = copy(
        slots = slots.map { s ->
            if (s.slot != slot) s else {
                val all = listOf(s.chosen) + s.alternatives
                val pick = all.firstOrNull { it.templateId == templateId } ?: return@map s
                PlanSlot(slot, pick, all - pick)
            }
        },
    )
}

/**
 * Builds a one-day meal plan from simple whole-food templates. Each meal is scaled with two factors
 * (protein foods and everything else) so that it hits its share of calories and protein; portions are
 * clamped to sensible ranges, so the totals are close to — not exactly — the targets, and the plan says so.
 */
class MealPlanner(foods: List<FoodNutrients>, private val templates: List<MealTemplate> = MealTemplates.ALL) {
    private val table = foods.associateBy { it.name.lowercase() }

    fun plan(req: PlannerRequest): MealPlan {
        val notes = mutableListOf<String>()
        val slots = SHARES.mapNotNull { (slot, share) ->
            val candidates = templates
                .filter { it.slot == slot && fits(it, req) && it.ingredients.all { i -> table.containsKey(i.food.lowercase()) } }
                .let { rotate(it, req.seed + slot.ordinal) }
            if (candidates.isEmpty()) {
                notes += "No ${slot.label.lowercase()} template matches your filters — try relaxing cooking time, budget or ingredients."
                return@mapNotNull null
            }
            val kcal = req.calories * share
            val protein = req.proteinG * share
            val scaled = candidates.take(3).map { scale(it, kcal, protein) }
            PlanSlot(slot, scaled.first(), scaled.drop(1))
        }
        if (slots.isNotEmpty()) {
            val total = slots.sumOf { it.chosen.kcal }
            val prot = slots.sumOf { it.chosen.protein }
            if (abs(total - req.calories) > req.calories * 0.07) {
                notes += "Portions were capped to realistic sizes, so this plan gives ${total.roundToInt()} kcal versus your ${req.calories} kcal target. Adjust a portion or add a snack."
            }
            if (prot < req.proteinG * 0.9) {
                notes += "Protein lands at ${prot.roundToInt()} g versus ${req.proteinG} g. A serving of Greek yogurt, cottage cheese or a protein shake closes the gap."
            }
        }
        notes += "Nutrition values are estimates from reference data; weigh food for accuracy."
        return MealPlan(slots, req.calories, req.proteinG, notes)
    }

    private fun fits(t: MealTemplate, req: PlannerRequest): Boolean {
        if (t.cookMinutes > req.maxCookMinutes) return false
        if (t.costTier > req.budget.maxTier) return false
        if (t.ingredients.any { it.food.lowercase() in req.excludedFoods }) return false
        if (req.availableFoods.isNotEmpty() &&
            !t.ingredients.filter { it.role == Role.PROTEIN || it.role == Role.CARB }.all { it.food.lowercase() in req.availableFoods }
        ) return false
        val tags = t.tags
        return when (req.diet) {
            DietaryPreference.NONE -> true
            DietaryPreference.LACTOSE_FREE -> FoodTag.DAIRY !in tags
            DietaryPreference.GLUTEN_FREE -> FoodTag.GLUTEN !in tags
            DietaryPreference.VEGETARIAN -> tags.none { it in MEAT_FISH }
            DietaryPreference.VEGAN -> tags.none { it in MEAT_FISH || it == FoodTag.DAIRY || it == FoodTag.EGG }
            DietaryPreference.PESCATARIAN -> tags.none { it == FoodTag.POULTRY || it == FoodTag.RED_MEAT || it == FoodTag.PORK }
            DietaryPreference.HALAL -> FoodTag.PORK !in tags
        }
    }

    private fun <T> rotate(list: List<T>, seed: Long): List<T> {
        if (list.size < 2) return list
        val k = Math.floorMod(seed, list.size.toLong()).toInt()
        return list.drop(k) + list.take(k)
    }

    internal fun scale(t: MealTemplate, targetKcal: Double, targetProtein: Double): PlannedMeal {
        fun sum(items: List<Ingredient>, f: (FoodNutrients) -> Double) = items.sumOf { f(table.getValue(it.food.lowercase())) * it.grams / 100.0 }
        val p = t.ingredients.filter { it.role == Role.PROTEIN }
        val o = t.ingredients.filter { it.role != Role.PROTEIN }
        val pP = sum(p) { it.protein }; val kP = sum(p) { it.kcal }
        val pO = sum(o) { it.protein }; val kO = sum(o) { it.kcal }
        var sP: Double
        var sO: Double
        val det = pP * kO - pO * kP
        if (p.isNotEmpty() && o.isNotEmpty() && abs(det) > 1e-6) {
            sP = (targetProtein * kO - pO * targetKcal) / det
            sO = (pP * targetKcal - kP * targetProtein) / det
        } else {
            val s = targetKcal / (kP + kO).coerceAtLeast(1.0)
            sP = s; sO = s
        }
        sP = sP.coerceIn(MIN_SCALE, MAX_SCALE)
        // Re-fit the non-protein part to the calorie target once protein portions are fixed.
        sO = if (kO > 0) ((targetKcal - kP * sP) / kO).coerceIn(MIN_SCALE, MAX_SCALE) else sO.coerceIn(MIN_SCALE, MAX_SCALE)
        val items = t.ingredients.map { ing ->
            val s = if (ing.role == Role.PROTEIN) sP else sO
            val step = if (ing.role == Role.FAT) 1.0 else 5.0
            val g = (ing.grams * s / step).roundToInt().coerceAtLeast(1) * step
            val n = table.getValue(ing.food.lowercase())
            PlannedItem(n.name, g, n.kcal * g / 100, n.protein * g / 100, n.carbs * g / 100, n.fat * g / 100)
        }
        return PlannedMeal(t.id, t.slot, t.title, t.method, t.cookMinutes, items)
    }

    companion object {
        const val MIN_SCALE = 0.5
        const val MAX_SCALE = 2.5
        private val MEAT_FISH = setOf(FoodTag.POULTRY, FoodTag.RED_MEAT, FoodTag.PORK, FoodTag.FISH)
        val SHARES = listOf(MealType.BREAKFAST to 0.25, MealType.LUNCH to 0.32, MealType.DINNER to 0.30, MealType.SNACK to 0.13)
    }
}

/** Built-in meal ideas. Food names must match the bundled food table exactly. */
object MealTemplates {
    private fun i(food: String, g: Double, role: Role, vararg tags: FoodTag) = Ingredient(food, g, role, tags.toSet())
    private val B = MealType.BREAKFAST
    private val L = MealType.LUNCH
    private val D = MealType.DINNER
    private val S = MealType.SNACK
    private const val OATS = "Oats, rolled, dry"
    private const val GY = "Greek yogurt, plain, nonfat"
    private const val EGG = "Egg, whole"
    private const val CHICKEN = "Chicken breast, cooked, skinless"
    private const val RICE = "White rice, cooked"
    private const val OIL = "Olive oil"

    val ALL: List<MealTemplate> = listOf(
        MealTemplate("b_oats_yogurt", "Protein oats with banana", B, listOf(
            i(OATS, 60.0, Role.CARB, FoodTag.GLUTEN), i(GY, 170.0, Role.PROTEIN, FoodTag.DAIRY),
            i("Banana", 100.0, Role.FRUIT), i("Peanut butter", 15.0, Role.FAT, FoodTag.NUTS),
        ), 5, 1, "Cook the oats in water, top with yogurt, sliced banana and peanut butter."),
        MealTemplate("b_eggs_toast", "Eggs on whole wheat toast", B, listOf(
            i(EGG, 150.0, Role.PROTEIN, FoodTag.EGG), i("Egg white", 100.0, Role.PROTEIN, FoodTag.EGG),
            i("Whole wheat bread", 70.0, Role.CARB, FoodTag.GLUTEN), i("Tomato", 100.0, Role.VEG), i(OIL, 5.0, Role.FAT),
        ), 10, 1, "Scramble the eggs and whites in the oil; serve on toast with sliced tomato."),
        MealTemplate("b_ful", "Ful medames with eggs and pita", B, listOf(
            i("Fava beans (ful medames), cooked", 200.0, Role.CARB), i(EGG, 100.0, Role.PROTEIN, FoodTag.EGG),
            i("Pita bread, whole wheat", 60.0, Role.CARB, FoodTag.GLUTEN), i(OIL, 7.0, Role.FAT), i("Cucumber", 100.0, Role.VEG),
        ), 10, 1, "Warm and mash the beans with lemon, cumin and olive oil; serve with boiled eggs, pita and cucumber."),
        MealTemplate("b_cottage_fruit", "Cottage cheese, berries and oats", B, listOf(
            i("Cottage cheese, 2%", 200.0, Role.PROTEIN, FoodTag.DAIRY), i("Blueberries", 100.0, Role.FRUIT),
            i(OATS, 40.0, Role.CARB, FoodTag.GLUTEN), i("Walnuts", 10.0, Role.FAT, FoodTag.NUTS),
        ), 3, 2, "Bowl of cottage cheese topped with berries, dry oats and chopped walnuts."),
        MealTemplate("b_tofu_scramble", "Tofu scramble with toast", B, listOf(
            i("Tofu, firm", 200.0, Role.PROTEIN), i("Spinach, raw", 60.0, Role.VEG), i("Mushrooms", 80.0, Role.VEG),
            i("Whole wheat bread", 70.0, Role.CARB, FoodTag.GLUTEN), i(OIL, 7.0, Role.FAT),
        ), 12, 1, "Crumble tofu into hot oil with mushrooms and spinach, season with turmeric; serve with toast."),
        MealTemplate("b_soy_oats", "Soy milk oats with chia", B, listOf(
            i(OATS, 70.0, Role.CARB, FoodTag.GLUTEN), i("Soy milk, unsweetened", 300.0, Role.PROTEIN),
            i("Chia seeds", 10.0, Role.FAT), i("Strawberries", 100.0, Role.FRUIT),
        ), 5, 1, "Cook oats in soy milk; stir in chia and top with strawberries."),

        MealTemplate("l_chicken_rice", "Chicken, rice and broccoli", L, listOf(
            i(CHICKEN, 150.0, Role.PROTEIN, FoodTag.POULTRY), i(RICE, 200.0, Role.CARB),
            i("Broccoli, cooked", 150.0, Role.VEG), i(OIL, 7.0, Role.FAT),
        ), 25, 1, "Grill or pan-cook the chicken, steam the broccoli and serve over rice with a drizzle of oil."),
        MealTemplate("l_tuna_pasta", "Tuna pasta salad", L, listOf(
            i("Tuna, canned in water, drained", 120.0, Role.PROTEIN, FoodTag.FISH), i("Pasta, cooked", 200.0, Role.CARB, FoodTag.GLUTEN),
            i("Bell pepper, red", 80.0, Role.VEG), i("Cucumber", 80.0, Role.VEG), i(OIL, 8.0, Role.FAT),
        ), 15, 1, "Toss cooked pasta with tuna, chopped vegetables, olive oil and lemon."),
        MealTemplate("l_beef_potato", "Lean beef with potatoes and green beans", L, listOf(
            i("Beef, ground 90% lean, cooked", 130.0, Role.PROTEIN, FoodTag.RED_MEAT), i("Potato, boiled", 250.0, Role.CARB),
            i("Green beans, cooked", 150.0, Role.VEG),
        ), 25, 2, "Brown the beef with onion and spices; serve with boiled potatoes and green beans."),
        MealTemplate("l_lentil_bowl", "Lentil, rice and egg bowl", L, listOf(
            i("Lentils, cooked", 200.0, Role.CARB), i(RICE, 120.0, Role.CARB), i(EGG, 100.0, Role.PROTEIN, FoodTag.EGG),
            i("Onion", 50.0, Role.VEG), i(OIL, 8.0, Role.FAT),
        ), 25, 1, "Koshari-style: lentils and rice with caramelised onion, topped with boiled eggs."),
        MealTemplate("l_chickpea_tofu", "Chickpea and tofu quinoa bowl", L, listOf(
            i("Tofu, firm", 150.0, Role.PROTEIN), i("Chickpeas, cooked", 120.0, Role.CARB), i("Quinoa, cooked", 150.0, Role.CARB),
            i("Spinach, raw", 60.0, Role.VEG), i("Tahini", 12.0, Role.FAT),
        ), 20, 2, "Roast cubed tofu and chickpeas; serve over quinoa and spinach with tahini-lemon dressing."),
        MealTemplate("l_salmon_quinoa", "Salmon with quinoa and greens", L, listOf(
            i("Salmon, Atlantic, cooked", 130.0, Role.PROTEIN, FoodTag.FISH), i("Quinoa, cooked", 180.0, Role.CARB),
            i("Lettuce, mixed greens", 80.0, Role.VEG), i("Tomato", 80.0, Role.VEG),
        ), 20, 3, "Bake the salmon at 200 °C for 12–15 min; serve with quinoa and a green salad."),

        MealTemplate("d_chicken_sweetpotato", "Chicken thighs with sweet potato", D, listOf(
            i("Chicken thigh, cooked, skinless", 150.0, Role.PROTEIN, FoodTag.POULTRY), i("Sweet potato, baked", 250.0, Role.CARB),
            i("Zucchini", 150.0, Role.VEG), i(OIL, 5.0, Role.FAT),
        ), 30, 1, "Roast chicken thighs, sweet potato wedges and zucchini on one tray."),
        MealTemplate("d_fish_couscous", "White fish with couscous and vegetables", D, listOf(
            i("Tilapia, cooked", 180.0, Role.PROTEIN, FoodTag.FISH), i("Couscous, cooked", 200.0, Role.CARB),
            i("Carrot, raw", 80.0, Role.VEG), i("Bell pepper, red", 80.0, Role.VEG), i(OIL, 8.0, Role.FAT),
        ), 20, 2, "Pan-sear the fish; steam couscous and toss with sautéed carrot and pepper."),
        MealTemplate("d_steak_rice", "Sirloin steak, rice and mushrooms", D, listOf(
            i("Beef sirloin steak, lean, grilled", 150.0, Role.PROTEIN, FoodTag.RED_MEAT), i(RICE, 200.0, Role.CARB),
            i("Mushrooms", 120.0, Role.VEG), i(OIL, 5.0, Role.FAT),
        ), 20, 3, "Grill the steak to taste; sauté mushrooms and serve with rice."),
        MealTemplate("d_bean_chili", "Black bean and egg-white chili", D, listOf(
            i("Black beans, cooked", 200.0, Role.CARB), i("Egg white", 150.0, Role.PROTEIN, FoodTag.EGG),
            i("Tomato", 150.0, Role.VEG), i("Onion", 60.0, Role.VEG), i(RICE, 120.0, Role.CARB), i(OIL, 7.0, Role.FAT),
        ), 25, 1, "Simmer beans with tomato, onion and chili spices; stir in egg whites to set; serve with rice."),
        MealTemplate("d_tofu_stirfry", "Tofu and edamame stir-fry", D, listOf(
            i("Tofu, firm", 180.0, Role.PROTEIN), i("Edamame, cooked", 100.0, Role.PROTEIN), i("Brown rice, cooked", 180.0, Role.CARB),
            i("Broccoli, cooked", 120.0, Role.VEG), i(OIL, 8.0, Role.FAT),
        ), 20, 2, "Stir-fry tofu, edamame and broccoli with soy sauce and garlic; serve with brown rice."),
        MealTemplate("d_shrimp_pasta", "Shrimp pasta with tomato", D, listOf(
            i("Shrimp, cooked", 150.0, Role.PROTEIN, FoodTag.FISH), i("Pasta, cooked", 200.0, Role.CARB, FoodTag.GLUTEN),
            i("Tomato", 150.0, Role.VEG), i(OIL, 8.0, Role.FAT),
        ), 20, 3, "Sauté shrimp with garlic and chopped tomato; toss with pasta."),

        MealTemplate("s_yogurt_fruit", "Greek yogurt with fruit", S, listOf(
            i(GY, 200.0, Role.PROTEIN, FoodTag.DAIRY), i("Apple", 120.0, Role.FRUIT), i("Almonds", 10.0, Role.FAT, FoodTag.NUTS),
        ), 2, 1, "Yogurt with a chopped apple and a few almonds."),
        MealTemplate("s_shake", "Protein shake and banana", S, listOf(
            i("Whey protein powder (typical)", 30.0, Role.PROTEIN, FoodTag.DAIRY), i("Milk, skim", 250.0, Role.PROTEIN, FoodTag.DAIRY),
            i("Banana", 100.0, Role.FRUIT),
        ), 2, 2, "Blend whey with milk; eat the banana alongside."),
        MealTemplate("s_hummus_veg", "Hummus, pita and vegetables", S, listOf(
            i("Hummus", 80.0, Role.PROTEIN), i("Pita bread, whole wheat", 40.0, Role.CARB, FoodTag.GLUTEN),
            i("Carrot, raw", 80.0, Role.VEG), i("Cucumber", 80.0, Role.VEG),
        ), 3, 1, "Dip pita and vegetable sticks in hummus."),
        MealTemplate("s_eggs_fruit", "Boiled eggs and an orange", S, listOf(
            i(EGG, 100.0, Role.PROTEIN, FoodTag.EGG), i("Orange", 150.0, Role.FRUIT),
        ), 10, 1, "Two hard-boiled eggs with an orange."),
        MealTemplate("s_edamame", "Edamame and dates", S, listOf(
            i("Edamame, cooked", 150.0, Role.PROTEIN), i("Dates, Medjool", 30.0, Role.FRUIT),
        ), 5, 2, "Steamed edamame with sea salt, two dates for something sweet."),
    )
}
