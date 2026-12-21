package com.myform.ai.backend

import com.myform.ai.domain.api.ChatRequest
import com.myform.ai.domain.api.FoodEstimate
import com.myform.ai.domain.api.PhotoEstimateRequest
import com.myform.ai.domain.api.ProgramRequest
import com.myform.ai.domain.api.VideoHit
import com.myform.ai.domain.training.ProgramTemplate
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSearchTest {
    private val token = "test-device-token-0123456789abcdef"
    private val fakeEngine = object : CoachEngine {
        override val model = "fake"
        override suspend fun chat(request: ChatRequest) = ""
        override suspend fun program(request: ProgramRequest): Pair<ProgramTemplate, String> = error("unused")
        override suspend fun estimatePhoto(request: PhotoEstimateRequest): Pair<List<FoodEstimate>, String> = error("unused")
    }
    private val searcher = object : VideoSearcher {
        var last = ""
        override suspend fun search(query: String): List<VideoHit> { last = query; return listOf(VideoHit("abcdefghijk", "Bench press technique", "Coach")) }
    }

    @Test
    fun searchNeedsTokenAndReturnsHits() = testApplication {
        application { module(fakeEngine, setOf(token), RateLimiter(10), searcher) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/videos/search?q=bench").status)
        val r = client.get("/v1/videos/search?q=bench%20press") { header("Authorization", "Bearer $token") }
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.bodyAsText().contains("abcdefghijk"))
        assertEquals("bench press", searcher.last)
        assertEquals(HttpStatusCode.BadRequest, client.get("/v1/videos/search?q=") { header("Authorization", "Bearer $token") }.status)
    }

    @Test
    fun searchWithoutKeyIsServiceUnavailable() = testApplication {
        application { module(fakeEngine, setOf(token), RateLimiter(10)) }
        val r = client.get("/v1/videos/search?q=squat") { header("Authorization", "Bearer $token") }
        assertEquals(HttpStatusCode.ServiceUnavailable, r.status)
        assertTrue(r.bodyAsText().contains("not_configured"))
    }

    @Test
    fun parsesYouTubeSearchResponse() {
        val body = """{"items":[
            {"id":{"kind":"youtube#video","videoId":"rT7DgCr-3pg"},"snippet":{"title":"How To Bench Press &amp; Not Get Hurt","channelTitle":"Some &quot;Coach&quot;"}},
            {"id":{"kind":"youtube#channel","channelId":"UC123"},"snippet":{"title":"x","channelTitle":"y"}},
            {"id":{"videoId":"bad id"},"snippet":{"title":"x","channelTitle":"y"}}
        ]}"""
        val hits = YouTubeSearcher("k").parse(body)
        assertEquals(1, hits.size)
        assertEquals(VideoHit("rT7DgCr-3pg", "How To Bench Press & Not Get Hurt", "Some \"Coach\""), hits[0])
    }
}
