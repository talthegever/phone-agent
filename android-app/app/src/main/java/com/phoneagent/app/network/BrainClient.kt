package com.phoneagent.app.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * The server answered, but with an error (e.g. 503 because its model
 * provider rejected the API key). Distinct from a plain IOException, which
 * means the server couldn't be reached at all.
 */
class BrainServerException(message: String) : IOException(message)

/**
 * Talks to the PC brain server's single endpoint. This class only moves
 * text back and forth - it never interprets the response. IntentMapper does
 * that, deterministically, once this returns.
 */
class BrainClient(private val host: String, private val port: Int) {

    /**
     * Returns the server's raw JSON response body. Throws
     * [BrainServerException] if the server answered with an error, or a
     * plain IOException if it couldn't be reached.
     */
    fun parseIntent(text: String): String {
        val url = "http://$host:$port/parse-intent"
        // The phone's clock is what "in 20 minutes" is measured from. Whole
        // seconds: sub-second digits only give the model noise to carry.
        val now = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString()
        val body = json.encodeToString(ParseRequest.serializer(), ParseRequest(text, now))
            .toRequestBody("application/json".toMediaType())

        val request = Request.Builder().url(url).post(body).build()

        sharedClient.newCall(request).execute().use { response ->
            val responseBody = response.body?.string()
            if (!response.isSuccessful) {
                throw BrainServerException(
                    responseBody?.let(::errorDetail) ?: "brain server returned ${response.code}",
                )
            }
            return responseBody ?: throw IOException("empty response body")
        }
    }

    @Serializable
    private data class ParseRequest(val text: String, val now: String)

    @Serializable
    private data class ErrorBody(val detail: String)

    companion object {
        // OkHttpClient owns its own connection/thread pools and is meant to
        // be a shared singleton - a fresh one per request (MainActivity
        // builds a new BrainClient per command) would spin up new pools
        // every time and lose connection reuse.
        private val sharedClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            // Only bounds a server that hangs: a healthy one answers in a
            // few seconds with the hosted model, and gives up on its own
            // (503) within ~30s if the model API doesn't respond. The
            // headroom above that is for the optional local Ollama model,
            // which has taken up to ~47s on this PC.
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * The human-readable reason from a server error body
         * (`{"detail": "..."}`), or null if the body isn't that shape.
         */
        internal fun errorDetail(body: String): String? = try {
            json.decodeFromString(ErrorBody.serializer(), body).detail.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }
}
