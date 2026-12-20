package com.myform.ai.backend

import com.myform.ai.domain.api.ChatTurn
import com.myform.ai.domain.api.ChatRequest
import com.myform.ai.domain.api.ProgramRequest
import com.myform.ai.domain.api.PhotoEstimateRequest
import com.myform.ai.domain.api.FoodEstimate
import com.anthropic.client.AnthropicClient
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.messages.Base64ImageSource
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.ImageBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.myform.ai.backend.schema.Schemas
import com.myform.ai.domain.coach.CoachSnapshot
import com.myform.ai.domain.training.DayTemplate
import com.myform.ai.domain.training.ProgramTemplate
import com.myform.ai.domain.training.SlotTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.anthropic.models.beta.messages.MessageCreateParams as BetaMessageCreateParams

/**
 * Talks to the Claude API with the official Java SDK. The SDK client is blocking, so calls run on
 * the IO dispatcher. The SDK retries transient errors (429/5xx) itself.
 */
class AnthropicCoachEngine(
    private val client: AnthropicClient,
    override val model: String,
) : CoachEngine {

    private val json = Json { encodeDefaults = false; explicitNulls = false }

    override suspend fun chat(request: ChatRequest): String = withContext(Dispatchers.IO) {
        val system = mutableListOf(
            BetaTextBlockParam.builder()
                .text(Prompts.COACH_SYSTEM)
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .build(),
        )
        system += BetaTextBlockParam.builder().text(dataBlock(request.snapshot)).build()

        val builder = BetaMessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .systemOfBetaTextBlockParams(system)
            .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
            // If a safety classifier declines, the server retries on a suitable fallback model.
            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            .fallbacksDefault()
        // The conversation must start with a user turn and alternate; the app guarantees this, we enforce it.
        normalizeTurns(request.messages).forEach { turn ->
            if (turn.role == "assistant") builder.addAssistantMessage(turn.content) else builder.addUserMessage(turn.content)
        }
        val message = client.beta().messages().create(builder.build())
        if (message.stopReason().orElse(null) == BetaStopReason.REFUSAL) {
            throw RefusedException("The AI declined to answer this request.")
        }
        message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("\n").trim()
            .ifEmpty { throw InvalidModelOutputException("Empty reply") }
    }

    override suspend fun program(request: ProgramRequest): Pair<ProgramTemplate, String> = withContext(Dispatchers.IO) {
        val catalogText = request.catalog.joinToString("\n") { "${it.id} | ${it.name} | ${it.primaryMuscle} | ${it.equipment}" }
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .outputConfig(Schemas.ProgramPlan::class.java)
            .systemOfTextBlockParams(
                listOf(
                    TextBlockParam.builder().text(Prompts.PROGRAM_SYSTEM).build(),
                    TextBlockParam.builder().text(dataBlock(request.snapshot)).build(),
                ),
            )
            .addUserMessage("EXERCISE CATALOG (id | name | primary muscle | equipment):\n$catalogText\n\nREQUEST:\n${request.request}")
            .build()
        val response = client.messages().create(params)
        if (response.stopReason().orElse(null) == StopReason.REFUSAL) throw RefusedException("The AI declined to design this program.")
        val plan = response.content().firstNotNullOfOrNull { it.text().orElse(null)?.text() }
            ?: throw InvalidModelOutputException("No program in the reply")
        ProgramValidator.toTemplate(plan, request.catalog.map { it.id }.toSet()) to plan.rationale()
    }

    override suspend fun estimatePhoto(request: PhotoEstimateRequest): Pair<List<FoodEstimate>, String> = withContext(Dispatchers.IO) {
        val mediaType = when (request.mediaType.lowercase()) {
            "image/png" -> Base64ImageSource.MediaType.IMAGE_PNG
            "image/webp" -> Base64ImageSource.MediaType.IMAGE_WEBP
            else -> Base64ImageSource.MediaType.IMAGE_JPEG
        }
        val image = ContentBlockParam.ofImage(
            ImageBlockParam.builder()
                .source(Base64ImageSource.builder().data(request.imageBase64).mediaType(mediaType).build())
                .build(),
        )
        val text = ContentBlockParam.ofText(
            TextBlockParam.builder().text("Estimate this meal." + (request.note?.let { " User note: $it" } ?: "")).build(),
        )
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(8000L)
            .outputConfig(Schemas.MealEstimate::class.java)
            .system(Prompts.PHOTO_SYSTEM)
            .addUserMessageOfContentBlockParams(listOf(image, text))
            .build()
        val response = client.messages().create(params)
        if (response.stopReason().orElse(null) == StopReason.REFUSAL) throw RefusedException("The AI declined to analyse this photo.")
        val estimate = response.content().firstNotNullOfOrNull { it.text().orElse(null)?.text() }
            ?: throw InvalidModelOutputException("No estimate in the reply")
        estimate.items().map {
            FoodEstimate(it.name(), it.grams(), it.calories(), it.proteinG(), it.carbsG(), it.fatG(), it.fiberG(), it.confidence())
        } to estimate.notes()
    }

    private fun dataBlock(snapshot: CoachSnapshot?): String =
        if (snapshot == null) {
            "CURRENT DATA: the user has not allowed sharing their fitness data. Give general guidance and say that " +
                "personalised advice needs data sharing enabled in Settings → AI coach."
        } else {
            "CURRENT DATA (JSON, from the app's local database; epochDay = days since 1970-01-01):\n" +
                json.encodeToString(CoachSnapshot.serializer(), snapshot)
        }

    companion object {
        /** Drops leading assistant turns, merges consecutive same-role turns and keeps the last 24. */
        fun normalizeTurns(turns: List<ChatTurn>): List<ChatTurn> {
            val cleaned = turns.filter { it.content.isNotBlank() }.map { it.copy(role = if (it.role == "assistant") "assistant" else "user") }
            val merged = mutableListOf<ChatTurn>()
            for (t in cleaned) {
                if (merged.isEmpty() && t.role == "assistant") continue
                val last = merged.lastOrNull()
                if (last != null && last.role == t.role) merged[merged.size - 1] = last.copy(content = last.content + "\n\n" + t.content)
                else merged += t
            }
            val tail = merged.takeLast(24)
            return if (tail.firstOrNull()?.role == "assistant") tail.drop(1) else tail
        }
    }
}

object ProgramValidator {
    fun toTemplate(plan: Schemas.ProgramPlan, catalogIds: Set<String>): ProgramTemplate {
        val days = plan.days().map { d ->
            val slots = d.slots().filter { it.exerciseId() in catalogIds }.map { s ->
                val lo = s.repMin().coerceIn(3, 30)
                SlotTemplate(
                    exerciseId = s.exerciseId(),
                    sets = s.sets().coerceIn(1, 6),
                    repMin = lo,
                    repMax = s.repMax().coerceIn(lo, 30),
                    restSeconds = s.restSeconds().coerceIn(30, 300),
                    targetRir = s.targetRir().coerceIn(0, 4),
                )
            }
            DayTemplate(d.name().take(60), d.focus().take(200), d.weekday().coerceIn(1, 7), slots)
        }.filter { it.slots.isNotEmpty() }
        if (days.isEmpty()) throw InvalidModelOutputException("The generated program used no valid exercises.")
        return ProgramTemplate(
            name = plan.name().take(80),
            description = plan.description().take(600),
            splitType = "AI_CUSTOM",
            weeks = plan.weeks().coerceIn(4, 16),
            days = days.distinctBy { it.weekday },
        )
    }
}
