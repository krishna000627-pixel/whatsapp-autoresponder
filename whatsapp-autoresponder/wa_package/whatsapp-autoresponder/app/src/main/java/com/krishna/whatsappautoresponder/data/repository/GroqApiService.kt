package com.krishna.whatsappautoresponder.data.repository

import com.krishna.whatsappautoresponder.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

interface GroqApi {
    @POST("chat/completions")
    suspend fun chatCompletion(
        @Header("Authorization") authHeader: String,
        @Body request: GroqRequest
    ): GroqResponse
}

@Singleton
class GroqApiService @Inject constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        })
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl("https://api.groq.com/openai/v1/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    private val api = retrofit.create(GroqApi::class.java)

    /**
     * Sends a message to Groq and returns the reply text.
     * Returns null if Groq decides to SKIP replying.
     * Throws on network/API error.
     */
    suspend fun getReply(
        apiKey: String,
        model: String,
        systemPrompt: String,
        senderName: String,
        incomingMessage: String
    ): String? = withContext(Dispatchers.IO) {

        val messages = listOf(
            GroqMessage("system", systemPrompt),
            GroqMessage(
                "user",
                "Message from $senderName: $incomingMessage"
            )
        )

        val request = GroqRequest(
            model = model,
            messages = messages
        )

        val response = api.chatCompletion("Bearer $apiKey", request)
        val replyText = response.choices.firstOrNull()?.message?.content?.trim() ?: return@withContext null

        // Groq signals "don't reply now" by returning SKIP
        if (replyText.equals("SKIP", ignoreCase = true) ||
            replyText.startsWith("SKIP", ignoreCase = true)
        ) {
            return@withContext null
        }

        replyText
    }
}
