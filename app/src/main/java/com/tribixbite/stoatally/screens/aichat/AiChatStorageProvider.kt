package com.tribixbite.stoatally.screens.aichat

import com.tribixbite.stoatally.StoatApplication
import com.tribixbite.stoatally.api.StoatJson
import com.tribixbite.stoatally.persistence.KVStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * One message in the local AI chat conversation. The history never leaves the
 * device except as the prompt sent to the user's configured LLM endpoint.
 */
@Serializable
data class AiChatMessage(
    val role: String, // "user" | "assistant"
    val content: String,
    val ts: Long = 0L,
)

/**
 * Device-local AI chat history. Stored as JSON in the revolt_kv DataStore and
 * capped at [MAX_MESSAGES] messages.
 */
object AiChatStorageProvider {
    private const val PREF_KEY = "ai_chat_m…s_v1"
    const val MAX_MESSAGES = 200

    private val kv = KVStorage(StoatApplication.instance)

    suspend fun getMessages(): List<AiChatMessage> = runCatching {
        val raw = kv.get(PREF_KEY)
        if (raw.isNullOrBlank()) emptyList()
        else StoatJson.decodeFromString<List<AiChatMessage>>(raw)
    }.getOrDefault(emptyList())

    suspend fun setMessages(messages: List<AiChatMessage>) {
        val capped = messages.takeLast(MAX_MESSAGES)
        if (capped.isEmpty()) kv.remove(PREF_KEY)
        else kv.set(PREF_KEY, StoatJson.encodeToString(capped))
    }

    suspend fun clear() {
        kv.remove(PREF_KEY)
    }
}