package com.myform.ai.data.remote

import com.myform.ai.data.prefs.SecureStore
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.domain.api.ChatRequest
import com.myform.ai.domain.api.ChatResponse
import com.myform.ai.domain.api.ErrorResponse
import com.myform.ai.domain.api.PhotoEstimateRequest
import com.myform.ai.domain.api.PhotoEstimateResponse
import com.myform.ai.domain.api.ProgramRequest
import com.myform.ai.domain.api.ProgramResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Outcome of a network call, with failures the UI can explain instead of crash on. */
sealed interface NetResult<out T> {
    data class Ok<T>(val value: T) : NetResult<T>
    data class NotConfigured(val what: String) : NetResult<Nothing>
    data class Offline(val cause: String) : NetResult<Nothing>
    data class HttpError(val code: Int, val message: String) : NetResult<Nothing>
}

// ───────────────────────────── Open Food Facts ─────────────────────────────

@Serializable
data class OffResponse(val status: Int = 0, val product: OffProduct? = null)

@Serializable
data class OffProduct(
    @SerialName("product_name") val name: String? = null,
    val brands: String? = null,
    @SerialName("serving_quantity") val servingQuantity: Double? = null,
    @SerialName("serving_size") val servingSize: String? = null,
    val nutriments: OffNutriments? = null,
)

@Serializable
data class OffNutriments(
    @SerialName("energy-kcal_100g") val kcal: Double? = null,
    @SerialName("energy_100g") val kj: Double? = null,
    @SerialName("proteins_100g") val protein: Double? = null,
    @SerialName("carbohydrates_100g") val carbs: Double? = null,
    @SerialName("fat_100g") val fat: Double? = null,
    @SerialName("fiber_100g") val fiber: Double? = null,
)

data class BarcodeFood(
    val barcode: String,
    val name: String,
    val brand: String?,
    val servingG: Double,
    val servingLabel: String,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double,
)

/**
 * Barcode lookups against the public Open Food Facts API (ODbL data, no key). Only the barcode is
 * sent. Products without per-100 g energy and macros are rejected rather than guessed.
 */
@Singleton
class OpenFoodFactsClient @Inject constructor(private val http: OkHttpClient, private val json: Json) {
    var baseUrl: String = "https://world.openfoodfacts.org/"

    suspend fun lookup(barcode: String): NetResult<BarcodeFood?> = withContext(Dispatchers.IO) {
        val code = barcode.filter { it.isDigit() }
        if (code.length !in 6..14) return@withContext NetResult.HttpError(400, "Not a product barcode")
        val url = "${baseUrl}api/v2/product/$code.json?fields=product_name,brands,serving_quantity,serving_size,nutriments"
        try {
            http.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (resp.code == 404) return@use NetResult.Ok(null)
                if (!resp.isSuccessful) return@use NetResult.HttpError(resp.code, "Open Food Facts returned ${resp.code}")
                val body = json.decodeFromString(OffResponse.serializer(), resp.body!!.string())
                NetResult.Ok(body.product?.takeIf { body.status == 1 }?.let { toFood(code, it) })
            }
        } catch (e: IOException) {
            NetResult.Offline(e.message ?: "Network unavailable")
        } catch (e: kotlinx.serialization.SerializationException) {
            NetResult.HttpError(0, "Unexpected response from Open Food Facts")
        }
    }

    internal fun toFood(code: String, p: OffProduct): BarcodeFood? {
        val n = p.nutriments ?: return null
        val kcal = n.kcal ?: n.kj?.div(4.184) ?: return null
        val protein = n.protein ?: return null
        val carbs = n.carbs ?: return null
        val fat = n.fat ?: return null
        val name = p.name?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
        val serving = p.servingQuantity?.takeIf { it > 0 } ?: 100.0
        return BarcodeFood(
            barcode = code, name = name, brand = p.brands?.split(',')?.firstOrNull()?.trim(),
            servingG = serving, servingLabel = p.servingSize ?: "${serving.toInt()} g",
            kcal = kcal, protein = protein, carbs = carbs, fat = fat, fiber = n.fiber ?: 0.0,
        )
    }
}

// ───────────────────────────── MyForm AI backend ─────────────────────────────

/**
 * Client for the self-hosted MyForm AI backend. The Anthropic key lives only on that server; the
 * app holds a per-device token (stored encrypted) that the backend checks.
 */
@Singleton
class CoachBackendClient @Inject constructor(
    baseHttp: OkHttpClient,
    private val json: Json,
    private val settings: SettingsRepository,
    private val secure: SecureStore,
) {
    private val http = baseHttp.newBuilder().readTimeout(180, TimeUnit.SECONDS).callTimeout(200, TimeUnit.SECONDS).build()

    suspend fun isConfigured(): Boolean =
        settings.current().aiBackendUrl.toHttpUrlOrNull() != null && !secure.get(SecureStore.AI_DEVICE_TOKEN).isNullOrBlank()

    suspend fun health(): NetResult<String> = withContext(Dispatchers.IO) {
        val base = settings.current().aiBackendUrl.trimEnd('/')
        if (base.toHttpUrlOrNull() == null) return@withContext NetResult.NotConfigured("AI backend URL")
        try {
            http.newCall(Request.Builder().url("$base/health").get().build()).execute().use {
                if (it.isSuccessful) NetResult.Ok(it.body?.string().orEmpty()) else NetResult.HttpError(it.code, "Backend returned ${it.code}")
            }
        } catch (e: IOException) {
            NetResult.Offline(e.message ?: "Network unavailable")
        }
    }

    suspend fun chat(req: ChatRequest) = post("v1/coach/chat", req, ChatRequest.serializer(), ChatResponse.serializer())
    suspend fun program(req: ProgramRequest) = post("v1/coach/program", req, ProgramRequest.serializer(), ProgramResponse.serializer())
    suspend fun photoEstimate(req: PhotoEstimateRequest) =
        post("v1/nutrition/photo-estimate", req, PhotoEstimateRequest.serializer(), PhotoEstimateResponse.serializer())

    private suspend fun <I, O> post(path: String, body: I, inS: KSerializer<I>, outS: KSerializer<O>): NetResult<O> = withContext(Dispatchers.IO) {
        val base = settings.current().aiBackendUrl.trimEnd('/')
        if (base.toHttpUrlOrNull() == null) return@withContext NetResult.NotConfigured("AI backend URL")
        val token = secure.get(SecureStore.AI_DEVICE_TOKEN)
        if (token.isNullOrBlank()) return@withContext NetResult.NotConfigured("AI device token")
        val request = Request.Builder()
            .url("$base/$path")
            .header("Authorization", "Bearer $token")
            .post(json.encodeToString(inS, body).toRequestBody(JSON))
            .build()
        try {
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    NetResult.Ok(json.decodeFromString(outS, text))
                } else {
                    val msg = runCatching { json.decodeFromString(ErrorResponse.serializer(), text).message }.getOrNull()
                    NetResult.HttpError(resp.code, msg ?: "AI service returned ${resp.code}")
                }
            }
        } catch (e: IOException) {
            NetResult.Offline(e.message ?: "Network unavailable")
        } catch (e: kotlinx.serialization.SerializationException) {
            NetResult.HttpError(0, "Unexpected response from AI service")
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
