package com.tribixbite.stoatally.settings.providers

import com.tribixbite.stoatally.StoatApplication
import com.tribixbite.stoatally.api.StoatJson
import com.tribixbite.stoatally.persistence.KVStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * One OpenAI-compatible LLM endpoint (Ollama, vLLM, llama.cpp, Strata, or
 * any server speaking /v1/chat/completions). [apiKey] is optional and
 * stays on the device.
 */
@Serializable
data class LlmEndpoint(
    val id: String = "",
    val label: String = "",
    val backend: String = "openai",
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
)

/**
 * Device-local list of LLM endpoints (Settings -> APIs), stored as JSON in
 * the revolt_kv DataStore. Nothing calls these endpoints yet - this is the
 * configuration half of a future chat-AI integration.
 */
object LlmEndpointsStorageProvider {
    private const val PREF_KEY = "llm_…s_v1"

    private val kv = KVStorage(StoatApplication.instance)

    suspend fun getEndpoints(): List<LlmEndpoint> = runCatching {
        val raw = kv.get(PREF_KEY)
        if (raw.isNullOrBlank()) emptyList()
        else StoatJson.decodeFromString<List<LlmEndpoint>>(raw)
    }.getOrDefault(emptyList())

    suspend fun setEndpoints(endpoints: List<LlmEndpoint>) {
        if (endpoints.isEmpty()) kv.remove(PREF_KEY)
        else kv.set(PREF_KEY, StoatJson.encodeToString(endpoints))
    }
}