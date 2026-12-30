package com.tribixbite.stoatally.screens.aichat

import com.tribixbite.stoatally.api.StoatJson
import com.tribixbite.stoatally.settings.providers.LlmEndpoint
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** How many past messages are sent per AI Chat request. */
const val HISTORY_LIMIT = 40

const val SYSTEM_PROMPT =
    "You are a helpful assistant built into the user's Stoat app. " +
        "Answer concisely and plainly. If you are unsure, say so."

@Serializable
data class ApiMsg(val role: String, val content: String)

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ApiMsg>,
    val stream: Boolean = false,
)

@Serializable
data class ChatResponse(
    val choices: List<ChatChoice>? = null,
    val error: ChatError? = null,
)

@Serializable
data class ChatChoice(val message: ApiMsg? = null)

@Serializable
data class ChatError(val message: String? = null, val type: String? = null)

@Serializable
data class ModelsResponse(val data: List<ModelEntry>? = null)

@Serializable
data class ModelEntry(val id: String? = null)

/**
 * Minimal OpenAI-compatible chat client shared by the AI Chat screen and the
 * channel history Q&A. Auth tries Bearer first, then X-API-Key (Strata's
 * scheme); Strata-preset endpoints try X-API-Key first. Never logs key material.
 */
object LlmClient {

    /** Normalise a base URL to a /chat/completions URL; null when blank. */
    fun chatUrl(base: String): String? {
        var b = base.trim().trimEnd('/')
        if (b.isEmpty()) return null
        if (!b.endsWith("/v1")) b += "/v1"
        return "$b/chat/completions"
    }

    /** Auth header variants to try, most likely first; Strata uses X-API-Key. */
    fun authVariants(endpoint: LlmEndpoint): List<Map<String, String>> {
        if (endpoint.apiKey.isBlank()) return listOf(emptyMap())
        val bearer = mapOf("Authorization" to "Bearer ${endpoint.apiKey}")
        val xKey = mapOf("X-API-Key" to endpoint.apiKey)
        return if (endpoint.backend == "strata") listOf(xKey, bearer) else listOf(bearer, xKey)
    }

    /**
     * If the endpoint has no model configured, ask the server which models it
     * serves and use the first one (Strata, Ollama, vLLM and llama.cpp all
     * list theirs at /models). Returns null when the server lists none or is
     * unreachable. Never logs key material.
     */
    fun resolveModel(endpoint: LlmEndpoint): String? {
        val base = endpoint.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return null
        val modelsUrl = if (base.endsWith("/v1")) "$base/models" else "$base/v1/models"
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        for (headers in authVariants(endpoint)) {
            val req = Request.Builder()
                .url(modelsUrl)
                .get()
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            val resp = runCatching { client.newCall(req).execute() }.getOrNull() ?: continue
            resp.use { r ->
                if (r.isSuccessful) {
                    val text = r.body?.string().orEmpty()
                    val parsed = runCatching {
                        StoatJson.decodeFromString<ModelsResponse>(text)
                    }.getOrNull()
                    val first = parsed?.data?.firstOrNull()?.id
                    if (!first.isNullOrBlank()) return first.trim()
                }
            }
        }
        return null
    }

    /** AI Chat variant: fixed system prompt + the last [HISTORY_LIMIT] messages. */
    fun askChat(endpoint: LlmEndpoint, history: List<AiChatMessage>): Pair<String?, String> {
        val msgs = buildList {
            add(ApiMsg(role = "system", content = SYSTEM_PROMPT))
            history.takeLast(HISTORY_LIMIT).forEach {
                add(ApiMsg(role = it.role, content = it.content))
            }
        }
        return request(endpoint, msgs)
    }

    /**
     * One multi-turn chat completion. Returns (content, error): exactly one
     * side is non-null. Errors never contain key material.
     */
    fun request(endpoint: LlmEndpoint, apiMessages: List<ApiMsg>): Pair<String?, String> {
        val url = chatUrl(endpoint.baseUrl)
            ?: return null to "No base URL set on this endpoint"
        var model = endpoint.model.trim()
        if (model.isEmpty()) {
            model = resolveModel(endpoint).orEmpty()
        }
        if (model.isEmpty()) {
            return null to "No model set on this endpoint and the server listed none - add one in Settings > APIs"
        }
        val body = StoatJson.encodeToString(
            ChatRequest(model = model, messages = apiMessages)
        ).toRequestBody("application/json".toMediaType())
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
        var lastAuthError = "no response"
        for (headers in authVariants(endpoint)) {
            val req = Request.Builder()
                .url(url)
                .post(body)
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            val resp = client.newCall(req).execute()
            resp.use {
                val text = it.body?.string().orEmpty()
                if (it.isSuccessful) {
                    return runCatching {
                        val parsed = StoatJson.decodeFromString<ChatResponse>(text)
                        val content = parsed.choices?.firstOrNull()?.message?.content
                        if (content.isNullOrBlank()) {
                            null to "Empty response from the model"
                        } else {
                            content to ""
                        }
                    }.getOrElse { null to "Unreadable response: ${it.message}" }
                }
                if (it.code == 401 || it.code == 403) {
                    lastAuthError = "HTTP ${it.code} - key rejected"
                } else {
                    val serverMsg = runCatching {
                        StoatJson.decodeFromString<ChatResponse>(text).error?.message
                    }.getOrNull()
                    return null to "HTTP ${it.code}" + if (serverMsg != null) ": $serverMsg" else ""
                }
            }
        }
        return null to "$lastAuthError (tried Bearer and X-API-Key)"
    }
}