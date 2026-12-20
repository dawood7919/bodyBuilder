package com.myform.ai.backend

import com.myform.ai.domain.api.ChatTurn
import com.myform.ai.domain.api.ChatRequest
import com.myform.ai.domain.api.ProgramRequest
import com.myform.ai.domain.api.PhotoEstimateRequest
import com.myform.ai.domain.api.FoodEstimate
import com.myform.ai.backend.schema.Schemas
import com.myform.ai.domain.training.DayTemplate
import com.myform.ai.domain.training.ProgramTemplate
import com.myform.ai.domain.training.SlotTemplate
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendTest {
    private val token = "test-device-token-0123456789abcdef"

    private val fake = object : CoachEngine {
        override val model = "fake-model"
        var lastChat: ChatRequest? = null
        override suspend fun chat(request: ChatRequest): String { lastChat = request; return "Train Upper Body A today." }
        override suspend fun program(request: ProgramRequest) =
            ProgramTemplate("P", "D", "AI_CUSTOM", 8, listOf(DayTemplate("Upper", "f", 1, listOf(SlotTemplate("Pullups", 3, 6, 10, 120))))) to "why"
        override suspend fun estimatePhoto(request: PhotoEstimateRequest) =
            listOf(FoodEstimate("Rice", 150.0, 195.0, 4.0, 42.0, 0.4, 0.6, "medium")) to "assumed plain rice"
    }

    private fun app(block: suspend io.ktor.server.testing.ApplicationTestBuilder.() -> Unit) = testApplication {
        application { module(fake, setOf(token), RateLimiter(3)) }
        block()
    }

    @Test
    fun rejectsMissingAndWrongTokens() = app {
        val body = """{"messages":[{"role":"user","content":"hi"}]}"""
        assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/coach/chat") { contentType(ContentType.Application.Json); setBody(body) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/coach/chat") {
            header("Authorization", "Bearer nope"); contentType(ContentType.Application.Json); setBody(body)
        }.status)
    }

    @Test
    fun chatWorksAndIsRateLimited() = app {
        val body = """{"messages":[{"role":"user","content":"What should I train today?"}]}"""
        repeat(3) {
            val r = client.post("/v1/coach/chat") { header("Authorization", "Bearer $token"); contentType(ContentType.Application.Json); setBody(body) }
            assertEquals(HttpStatusCode.OK, r.status)
            assertTrue(r.bodyAsText().contains("Upper Body A"))
        }
        val limited = client.post("/v1/coach/chat") { header("Authorization", "Bearer $token"); contentType(ContentType.Application.Json); setBody(body) }
        assertEquals(HttpStatusCode.TooManyRequests, limited.status)
    }

    @Test
    fun malformedJsonIsABadRequest() = app {
        val r = client.post("/v1/coach/chat") { header("Authorization", "Bearer $token"); contentType(ContentType.Application.Json); setBody("{nope") }
        assertEquals(HttpStatusCode.BadRequest, r.status)
    }

    @Test
    fun photoEstimateReturnsItems() = app {
        val r = client.post("/v1/nutrition/photo-estimate") {
            header("Authorization", "Bearer $token"); contentType(ContentType.Application.Json); setBody("""{"imageBase64":"AAAA"}""")
        }
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.bodyAsText().contains("Rice"))
    }

    @Test
    fun turnsAreNormalized() {
        val t = AnthropicCoachEngine.normalizeTurns(
            listOf(ChatTurn("assistant", "hello"), ChatTurn("user", "a"), ChatTurn("user", "b"), ChatTurn("assistant", "c"), ChatTurn("user", " ")),
        )
        assertEquals(listOf("user", "assistant"), t.map { it.role })
        assertEquals("a\n\nb", t[0].content)
    }

    @Test
    fun programValidatorDropsUnknownExercisesAndClamps() {
        val plan = Schemas.ProgramPlan(
            "Plan", "Desc", 40,
            listOf(
                Schemas.PlanDay("Upper", "focus", 1, listOf(Schemas.PlanSlot("Pullups", 12, 1, 99, 5, 9), Schemas.PlanSlot("Made_Up", 3, 8, 12, 90, 2))),
                Schemas.PlanDay("Empty", "focus", 2, listOf(Schemas.PlanSlot("Fake", 3, 8, 12, 90, 2))),
            ),
            "because",
        )
        val t = ProgramValidator.toTemplate(plan, setOf("Pullups"))
        assertEquals(1, t.days.size)
        val s = t.days[0].slots.single()
        assertEquals(6, s.sets); assertEquals(3, s.repMin); assertEquals(30, s.repMax); assertEquals(30, s.restSeconds); assertEquals(4, s.targetRir)
        assertEquals(16, t.weeks)
    }
}
