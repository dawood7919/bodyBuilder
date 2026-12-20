package com.myform.ai.backend.schema;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * Structured-output schemas. They are Java records because the Anthropic Java SDK derives the
 * JSON schema from the class and parses the model's answer straight into it.
 */
public final class Schemas {
    private Schemas() {}

    public record PlanSlot(
            @JsonPropertyDescription("An id copied exactly from the provided exercise catalog") String exerciseId,
            @JsonPropertyDescription("Working sets, 1-6") int sets,
            @JsonPropertyDescription("Bottom of the rep range, 3-30") int repMin,
            @JsonPropertyDescription("Top of the rep range, >= repMin, <= 30") int repMax,
            @JsonPropertyDescription("Rest between sets in seconds, 30-300") int restSeconds,
            @JsonPropertyDescription("Target reps in reserve, 0-4") int targetRir) {}

    public record PlanDay(
            String name,
            String focus,
            @JsonPropertyDescription("ISO weekday, 1 = Monday ... 7 = Sunday") int weekday,
            List<PlanSlot> slots) {}

    public record ProgramPlan(
            String name,
            String description,
            @JsonPropertyDescription("Length of the block in weeks, 4-16") int weeks,
            List<PlanDay> days,
            @JsonPropertyDescription("Why this program fits the user's data, in 3-6 sentences") String rationale) {}

    public record FoodItemEstimate(
            String name,
            @JsonPropertyDescription("Estimated edible weight in grams") double grams,
            double calories,
            double proteinG,
            double carbsG,
            double fatG,
            double fiberG,
            @JsonPropertyDescription("low, medium or high") String confidence) {}

    public record MealEstimate(
            List<FoodItemEstimate> items,
            @JsonPropertyDescription("Assumptions made, e.g. cooking oil or portion size") String notes) {}
}
