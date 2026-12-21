package com.myform.ai.domain.api

import com.myform.ai.domain.coach.CoachSnapshot
import com.myform.ai.domain.training.ProgramTemplate
import kotlinx.serialization.Serializable

/** Wire types shared by the Android client and the AI backend. */

@Serializable
data class ChatTurn(val role: String, val content: String)

@Serializable
data class ChatRequest(
    val messages: List<ChatTurn>,
    /** Null when the user has not allowed sharing their fitness data with the AI. */
    val snapshot: CoachSnapshot? = null,
)

@Serializable
data class ChatResponse(val reply: String, val model: String)

@Serializable
data class CatalogExercise(val id: String, val name: String, val primaryMuscle: String, val equipment: String)

@Serializable
data class ProgramRequest(
    val request: String,
    val snapshot: CoachSnapshot? = null,
    val catalog: List<CatalogExercise>,
)

@Serializable
data class ProgramResponse(val program: ProgramTemplate, val rationale: String, val model: String)

@Serializable
data class PhotoEstimateRequest(
    val imageBase64: String,
    val mediaType: String = "image/jpeg",
    val note: String? = null,
)

@Serializable
data class FoodEstimate(
    val name: String,
    val grams: Double,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val confidence: String,
)

@Serializable
data class PhotoEstimateResponse(val items: List<FoodEstimate>, val notes: String, val model: String)

@Serializable
data class ErrorResponse(val error: String, val message: String)

/** One YouTube video found for an exercise. Only the id is stored; playback uses YouTube's own player. */
@Serializable
data class VideoHit(val videoId: String, val title: String, val channel: String)

@Serializable
data class VideoSearchResponse(val videos: List<VideoHit>)
