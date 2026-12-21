package com.myform.ai.backend

import com.myform.ai.domain.api.ChatRequest
import com.myform.ai.domain.api.ChatResponse
import com.myform.ai.domain.api.ProgramRequest
import com.myform.ai.domain.api.ProgramResponse
import com.myform.ai.domain.api.PhotoEstimateRequest
import com.myform.ai.domain.api.PhotoEstimateResponse
import com.myform.ai.domain.api.ErrorResponse
import com.myform.ai.domain.api.VideoSearchResponse
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

private val log = LoggerFactory.getLogger("MyFormBackend")

/**
 * Environment:
 *  ANTHROPIC_API_KEY  – required, read by the SDK
 *  DEVICE_TOKENS      – required, comma-separated secrets; each installed app sends one as a Bearer token
 *  PORT               – default 8080
 *  CLAUDE_MODEL       – default claude-opus-5-5
 *  REQUESTS_PER_HOUR  – per device token, default 120
 *  YOUTUBE_API_KEY    – optional; enables exercise video search (YouTube Data API v3)
 */
fun main() {
    val tokens = System.getenv("DEVICE_TOKENS").orEmpty().split(',').map { it.trim() }.filter { it.length >= 24 }.toSet()
    if (tokens.isEmpty()) {
        log.error("DEVICE_TOKENS is empty or every token is shorter than 24 characters. Refusing to start.")
        kotlin.system.exitProcess(1)
    }
    val model = System.getenv("CLAUDE_MODEL")?.takeIf { it.isNotBlank() } ?: "claude-opus-5-5"
    val engine = AnthropicCoachEngine(AnthropicOkHttpClient.fromEnv(), model)
    val limit = System.getenv("REQUESTS_PER_HOUR")?.toIntOrNull() ?: 120
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    val videos = System.getenv("YOUTUBE_API_KEY")?.takeIf { it.isNotBlank() }?.let { YouTubeSearcher(it) }
    if (videos == null) log.warn("YOUTUBE_API_KEY is not set: /v1/videos/search will answer 503.")
    embeddedServer(Netty, port = port, host = "0.0.0.0") { module(engine, tokens, RateLimiter(limit), videos) }.start(wait = true)
}

class RateLimiter(private val perHour: Int, private val clock: () -> Long = System::currentTimeMillis) {
    private val windows = ConcurrentHashMap<String, MutableList<Long>>()
    fun allow(key: String): Boolean {
        val now = clock()
        val list = windows.computeIfAbsent(key) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > 3_600_000 }
            if (list.size >= perHour) return false
            list += now
            return true
        }
    }
}

const val MAX_IMAGE_BASE64_CHARS = 8_000_000 // ≈ 6 MB image

fun Application.module(engine: CoachEngine, deviceTokens: Set<String>, limiter: RateLimiter, videos: VideoSearcher? = null) {
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }) }
    install(StatusPages) {
        exception<SerializationException> { call, e -> call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", e.message ?: "Malformed JSON")) }
        exception<io.ktor.server.plugins.BadRequestException> { call, e -> call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", e.message ?: "Malformed request")) }
        exception<RefusedException> { call, e -> call.respond(HttpStatusCode.UnprocessableEntity, ErrorResponse("refused", e.message ?: "Refused")) }
        exception<InvalidModelOutputException> { call, e -> call.respond(HttpStatusCode.BadGateway, ErrorResponse("invalid_output", e.message ?: "Invalid model output")) }
        exception<VideoSearchUnavailableException> { call, e ->
            log.warn("Video search failed: {}", e.message)
            call.respond(HttpStatusCode.BadGateway, ErrorResponse("upstream_error", "Video search is unavailable right now."))
        }
        exception<RateLimitException> { call, _ -> call.respond(HttpStatusCode.TooManyRequests, ErrorResponse("upstream_rate_limited", "The AI service is busy. Try again in a minute.")) }
        exception<AnthropicServiceException> { call, e ->
            log.warn("Upstream error {}", e.statusCode())
            call.respond(HttpStatusCode.BadGateway, ErrorResponse("upstream_error", "The AI service returned an error."))
        }
        exception<Throwable> { call, e ->
            log.error("Unhandled", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("internal", "Unexpected server error"))
        }
    }
    val digests = deviceTokens.map { sha(it) }

    suspend fun ApplicationCall.authorized(): Boolean {
        val header = request.headers["Authorization"].orEmpty()
        val token = header.removePrefix("Bearer ").trim()
        val ok = token.isNotEmpty() && digests.any { MessageDigest.isEqual(it, sha(token)) }
        if (!ok) {
            respond(HttpStatusCode.Unauthorized, ErrorResponse("unauthorized", "Missing or invalid device token"))
            return false
        }
        if (!limiter.allow(token)) {
            respond(HttpStatusCode.TooManyRequests, ErrorResponse("rate_limited", "Hourly request limit reached"))
            return false
        }
        return true
    }

    routing {
        get("/health") { call.respond(mapOf("status" to "ok", "model" to engine.model, "videos" to (videos != null).toString())) }

        get("/v1/videos/search") {
            if (!call.authorized()) return@get
            val q = call.request.queryParameters["q"].orEmpty().trim()
            if (q.isEmpty() || q.length > 120) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Query must be 1–120 characters"))
                return@get
            }
            if (videos == null) {
                call.respond(HttpStatusCode.ServiceUnavailable, ErrorResponse("not_configured", "YOUTUBE_API_KEY is not set on the server"))
                return@get
            }
            call.respond(VideoSearchResponse(videos.search(q)))
        }

        post("/v1/coach/chat") {
            if (!call.authorized()) return@post
            val req = call.receive<ChatRequest>()
            if (req.messages.none { it.role == "user" && it.content.isNotBlank() }) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "No user message"))
                return@post
            }
            if (req.messages.sumOf { it.content.length } > 60_000) {
                call.respond(HttpStatusCode.PayloadTooLarge, ErrorResponse("too_large", "Conversation too long"))
                return@post
            }
            call.respond(ChatResponse(engine.chat(req), engine.model))
        }

        post("/v1/coach/program") {
            if (!call.authorized()) return@post
            val req = call.receive<ProgramRequest>()
            if (req.catalog.isEmpty() || req.catalog.size > 400) {
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Catalog must have 1–400 exercises"))
                return@post
            }
            val (program, rationale) = engine.program(req)
            call.respond(ProgramResponse(program, rationale, engine.model))
        }

        post("/v1/nutrition/photo-estimate") {
            if (!call.authorized()) return@post
            val req = call.receive<PhotoEstimateRequest>()
            if (req.imageBase64.isBlank() || req.imageBase64.length > MAX_IMAGE_BASE64_CHARS) {
                call.respond(HttpStatusCode.PayloadTooLarge, ErrorResponse("too_large", "Image missing or larger than 6 MB"))
                return@post
            }
            val (items, notes) = engine.estimatePhoto(req)
            call.respond(PhotoEstimateResponse(items, notes, engine.model))
        }
    }
}

private fun sha(s: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
