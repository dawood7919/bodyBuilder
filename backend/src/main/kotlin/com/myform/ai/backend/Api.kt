package com.myform.ai.backend

import com.myform.ai.domain.api.ChatRequest
import com.myform.ai.domain.api.FoodEstimate
import com.myform.ai.domain.api.PhotoEstimateRequest
import com.myform.ai.domain.api.ProgramRequest
import com.myform.ai.domain.training.ProgramTemplate

/** What the routes need from the model provider. Lets tests run without network access. */
interface CoachEngine {
    val model: String
    suspend fun chat(request: ChatRequest): String
    suspend fun program(request: ProgramRequest): Pair<ProgramTemplate, String>
    suspend fun estimatePhoto(request: PhotoEstimateRequest): Pair<List<FoodEstimate>, String>
}

class RefusedException(message: String) : Exception(message)
class InvalidModelOutputException(message: String) : Exception(message)
