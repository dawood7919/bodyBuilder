package com.myform.ai

import com.myform.ai.data.prefs.SecureStore
import com.myform.ai.data.remote.CoachBackendClient
import com.myform.ai.data.remote.NetResult
import com.myform.ai.data.remote.OpenFoodFactsClient
import com.myform.ai.domain.api.ChatRequest
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** API failure handling: every failure becomes a typed result the UI can explain, never a crash. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemoteClientsTest {
    private lateinit var server: MockWebServer
    private lateinit var env: TestEnv
    private val http = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build()

    @Before fun setUp() { server = MockWebServer().apply { start() }; env = TestEnv("remote") }
    @After fun tearDown() { server.shutdown(); env.close() }

    private fun off() = OpenFoodFactsClient(http, env.json).apply { baseUrl = server.url("/").toString() }

    @Test
    fun `barcode product is parsed from per-100g values`() = runTest {
        server.enqueue(MockResponse().setBody(
            """{"status":1,"product":{"product_name":"Greek Yogurt","brands":"Acme, Other","serving_quantity":150,"serving_size":"150 g",
               "nutriments":{"energy-kcal_100g":97,"proteins_100g":9,"carbohydrates_100g":4,"fat_100g":5,"fiber_100g":0}}}""",
        ))
        val r = off().lookup("5 012345 678900")
        val food = (r as NetResult.Ok).value!!
        assertEquals("Greek Yogurt", food.name)
        assertEquals("Acme", food.brand)
        assertEquals(150.0, food.servingG, 0.0)
        assertEquals(97.0, food.kcal, 0.0)
        assertTrue(server.takeRequest().path!!.startsWith("/api/v2/product/5012345678900.json"))
    }

    @Test
    fun `energy in kJ only is converted, missing macros are rejected rather than guessed`() = runTest {
        server.enqueue(MockResponse().setBody("""{"status":1,"product":{"product_name":"Oats","nutriments":{"energy_100g":1556,"proteins_100g":13,"carbohydrates_100g":60,"fat_100g":7}}}"""))
        assertEquals(371.9, (off().lookup("12345678") as NetResult.Ok).value!!.kcal, 0.1)
        server.enqueue(MockResponse().setBody("""{"status":1,"product":{"product_name":"Mystery","nutriments":{"energy-kcal_100g":200}}}"""))
        assertNull((off().lookup("12345678") as NetResult.Ok).value)
    }

    @Test
    fun `unknown product, server error, malformed body and dropped connection are distinguished`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull((off().lookup("12345678") as NetResult.Ok).value)
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(503, (off().lookup("12345678") as NetResult.HttpError).code)
        server.enqueue(MockResponse().setBody("<html>oops</html>"))
        assertTrue(off().lookup("12345678") is NetResult.HttpError)
        val closed = MockWebServer().apply { start(); shutdown() }
        val unreachable = OpenFoodFactsClient(http, env.json).apply { baseUrl = closed.url("/").toString() }.lookup("12345678")
        assertTrue("Expected Offline, got $unreachable", unreachable is NetResult.Offline)
        assertTrue(off().lookup("12") is NetResult.HttpError)
    }

    private fun backend() = CoachBackendClient(http, env.json, env.settings, SecureStore(env.context))

    @Test
    fun `coach backend reports not configured without a URL`() = runTest {
        assertTrue(backend().health() is NetResult.NotConfigured)
        assertTrue(backend().chat(ChatRequest(messages = emptyList())) is NetResult.NotConfigured)
    }

    @Test
    fun `coach backend health maps errors and offline`() = runTest {
        env.settings.setAiBackendUrl(server.url("/").toString())
        server.enqueue(MockResponse().setBody("ok"))
        assertEquals("ok", (backend().health() as NetResult.Ok).value)
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(500, (backend().health() as NetResult.HttpError).code)
        server.shutdown()
        assertTrue(backend().health() is NetResult.Offline)
    }
}
