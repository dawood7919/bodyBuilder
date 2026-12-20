package com.myform.ai.domain

import com.myform.ai.domain.body.BodyComposition
import com.myform.ai.domain.model.DietaryPreference
import com.myform.ai.domain.model.MealType
import com.myform.ai.domain.model.Sex
import com.myform.ai.domain.nutrition.Budget
import com.myform.ai.domain.nutrition.FoodNutrients
import com.myform.ai.domain.nutrition.MealPlanner
import com.myform.ai.domain.nutrition.MealTemplates
import com.myform.ai.domain.nutrition.PlannerRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class NutritionPlanTest {
    private val foods: List<FoodNutrients> by lazy {
        val text = javaClass.classLoader.getResource("foods.json")!!.readText()
        Json.parseToJsonElement(text).jsonObject["foods"]!!.jsonArray.map {
            val o = it.jsonObject
            FoodNutrients(
                o["name"]!!.jsonPrimitive.content, o["kcal"]!!.jsonPrimitive.double, o["p"]!!.jsonPrimitive.double,
                o["c"]!!.jsonPrimitive.double, o["f"]!!.jsonPrimitive.double, o["fiber"]!!.jsonPrimitive.double,
            )
        }
    }

    @Test fun everyTemplateIngredientExistsInFoodTable() {
        val names = foods.map { it.name.lowercase() }.toSet()
        val missing = MealTemplates.ALL.flatMap { t -> t.ingredients.filter { it.food.lowercase() !in names }.map { "${t.id}: ${it.food}" } }
        assertTrue("Missing foods: $missing", missing.isEmpty())
    }

    @Test fun planHitsTargetsWithinTolerance() {
        val plan = MealPlanner(foods).plan(PlannerRequest(calories = 2600, proteinG = 128))
        assertEquals(4, plan.slots.size)
        assertTrue("kcal ${plan.kcal}", abs(plan.kcal - 2600) / 2600 < 0.10)
        assertTrue("protein ${plan.protein}", plan.protein >= 128 * 0.85)
        plan.slots.forEach { assertTrue(it.alternatives.isNotEmpty()) }
    }

    @Test fun veganPlanHasNoAnimalProducts() {
        val plan = MealPlanner(foods).plan(PlannerRequest(2400, 120, diet = DietaryPreference.VEGAN, seed = 3))
        val animal = listOf("chicken", "beef", "egg", "yogurt", "cheese", "milk, skim", "whey", "tuna", "salmon", "shrimp", "tilapia")
        plan.slots.flatMap { listOf(it.chosen) + it.alternatives }.flatMap { it.items }.forEach { item ->
            assertTrue(item.food, animal.none { item.food.lowercase().contains(it) })
        }
    }

    @Test fun filtersByTimeAndBudget() {
        val plan = MealPlanner(foods).plan(PlannerRequest(2400, 120, budget = Budget.LOW, maxCookMinutes = 10))
        plan.slots.flatMap { listOf(it.chosen) + it.alternatives }.forEach { assertTrue(it.cookMinutes <= 10) }
        assertTrue(plan.notes.any { it.contains("lunch") || it.contains("dinner") })
    }

    @Test fun rotationVariesByDay() {
        val a = MealPlanner(foods).plan(PlannerRequest(2400, 120, seed = 0)).slots.first { it.slot == MealType.LUNCH }.chosen.templateId
        val b = MealPlanner(foods).plan(PlannerRequest(2400, 120, seed = 1)).slots.first { it.slot == MealType.LUNCH }.chosen.templateId
        assertTrue(a != b)
    }

    @Test fun swapChoiceKeepsAlternatives() {
        val plan = MealPlanner(foods).plan(PlannerRequest(2400, 120))
        val lunch = plan.slots.first { it.slot == MealType.LUNCH }
        val alt = lunch.alternatives.first().templateId
        val swapped = plan.withChoice(MealType.LUNCH, alt).slots.first { it.slot == MealType.LUNCH }
        assertEquals(alt, swapped.chosen.templateId)
        assertTrue(swapped.alternatives.any { it.templateId == lunch.chosen.templateId })
    }

    @Test fun navyBodyFat() {
        val bf = BodyComposition.navyBodyFat(Sex.MALE, 167.0, 36.0, 80.0, null)
        assertNotNull(bf)
        assertTrue("bf $bf", bf!! in 12.0..18.0)
        assertNull(BodyComposition.navyBodyFat(Sex.FEMALE, 165.0, 32.0, 72.0, null))
        assertNull(BodyComposition.navyBodyFat(Sex.MALE, 167.0, 40.0, 38.0, null))
    }
}
