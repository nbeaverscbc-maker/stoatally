package com.tribixbite.stoatally.screens.aichat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.compose.material3.ExperimentalMaterial3Api
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.StoatJson
import com.tribixbite.stoatally.settings.providers.LlmEndpoint
import com.tribixbite.stoatally.settings.providers.LlmEndpointsStorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private const val SYSTEM_PROMPT =
    "You are a helpful assistant built into the user's Stoat app. " +
        "Answer concisely and plainly. If you are unsure, say so."

/** How many past messages are sent to the model per request. */
private const val HISTORY_LIMIT = 40

@Serializable
private data class ApiMsg(val role: String, val content: String)

@Serializable
private data class ChatRequest(
    val model: String,
    val messages: List<ApiMsg>,
    val stream: Boolean = false,
)

@Serializable
private data class ChatResponse(
    val choices: List<ChatChoice>? = null,
    val error: ChatError? = null,
)

@Serializable
private data class ChatChoice(val message: ApiMsg? = null)

@Serializable
private data class ChatError(val message: String? = null, val type: String? = null)

/**
 * Local AI chat: talks directly to the LLM endpoints configured in
 * Settings > APIs. Conversations are device-local; only the prompt is sent to
 * the chosen endpoint. Auth tries Bearer first, then X-API-Key (Strata).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(navController: NavController) {
    val scope = rememberCoroutineScope()
    var endpoints by remember { mutableStateOf<List<LlmEndpoint>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<AiChatMessage>() }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        endpoints = LlmEndpointsStorageProvider.getEndpoints()
        messages.addAll(AiChatStorageProvider.getMessages())
        selectedId = endpoints.firstOrNull()?.id
        loaded = true
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    val endpoint = endpoints.firstOrNull { it.id == selectedId } ?: endpoints.firstOrNull()

    fun send() {
        val text = input.trim()
        val ep = endpoint ?: return
        if (text.isEmpty() || busy) return
        input = ""
        messages.add(AiChatMessage(role = "user", content = text, ts = System.currentTimeMillis()))
        busy = true
        val history = messages.toList()
        scope.launch {
            val (content, error) = withContext(Dispatchers.IO) { askLlm(ep, history) }
            val reply = if (content != null) {
                AiChatMessage(role = "assistant", content = content, ts = System.currentTimeMillis())
            } else {
                AiChatMessage(
                    role = "assistant",
                    content = "⚠ $error",
                    ts = System.currentTimeMillis(),
                )
            }
            messages.add(reply)
            busy = false
            AiChatStorageProvider.setMessages(messages.toList())
        }
        scope.launch { AiChatStorageProvider.setMessages(messages.toList()) }
    }

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text("AI Chat") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            painter = painterResource(R.drawable.icn_arrow_back_24dp),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            messages.clear()
                            scope.launch { AiChatStorageProvider.clear() }
                        },
                        enabled = messages.isNotEmpty(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.icn_delete_24dp),
                            contentDescription = "Clear chat",
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!loaded) {
                // Initial load; nothing to show yet.
            } else if (endpoints.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "No LLM endpoints configured yet.",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Add one in Settings > APIs (Strata, Ollama, vLLM, llama.cpp or " +
                            "any OpenAI-compatible server), then come back here to chat.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                    )
                    Button(onClick = { navController.navigate("settings/apis") }) {
                        Text("Open API settings")
                    }
                }
            } else {
                if (endpoints.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        endpoints.forEach { ep ->
                            FilterChip(
                                selected = ep.id == endpoint?.id,
                                onClick = { selectedId = ep.id },
                                label = { Text(ep.label.ifBlank { ep.backend }) },
                            )
                        }
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        vertical = 8.dp,
                    ),
                ) {
                    items(messages.size) { i ->
                        Bubble(messages[i])
                    }
                    if (busy) {
                        item {
                            Text(
                                text = "Thinking…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Message the AI…") },
                        enabled = !busy && endpoint != null,
                        maxLines = 4,
                    )
                    IconButton(
                        onClick = { send() },
                        enabled = !busy && input.isNotBlank() && endpoint != null,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.icn_send_24dp),
                            contentDescription = "Send",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Bubble(message: AiChatMessage) {
    val isUser = message.role == "user"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/** Normalise a base URL to a /chat/completions URL; null when blank. */
private fun chatUrl(base: String): String? {
    var b = base.trim().trimEnd('/')
    if (b.isEmpty()) return null
    if (!b.endsWith("/v1")) b += "/v1"
    return "$b/chat/completions"
}

/** Auth header variants to try, most likely first; Strata uses X-API-Key. */
private fun authVariants(endpoint: LlmEndpoint): List<Map<String, String>> {
    if (endpoint.apiKey.isBlank()) return listOf(emptyMap())
    val bearer = mapOf("Authorization" to "Bearer ${endpoint.apiKey}")
    val xKey = mapOf("X-API-Key" to endpoint.apiKey)
    return if (endpoint.backend == "strata") listOf(xKey, bearer) else listOf(bearer, xKey)
}

/**
 * One chat completion against [endpoint]. Returns (content, error): exactly
 * one side is non-null. Never logs or throws with key material.
 */
private fun askLlm(endpoint: LlmEndpoint, history: List<AiChatMessage>): Pair<String?, String> {
    if (endpoint.model.isBlank()) {
        return null to "No model set on this endpoint - add one in Settings > APIs"
    }
    val url = chatUrl(endpoint.baseUrl) ?: return null to "No base URL set on this endpoint"
    val apiMessages = buildList {
        add(ApiMsg(role = "system", content = SYSTEM_PROMPT))
        history.takeLast(HISTORY_LIMIT).forEach { add(ApiMsg(role = it.role, content = it.content)) }
    }
    val body = StoatJson.encodeToString(ChatRequest(model = endpoint.model, messages = apiMessages))
        .toRequestBody("application/json".toMediaType())
    val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    var lastAuthError = "no response"
    for (headers in authVariants(endpoint)) {
        val request = Request.Builder().url(url).post(body).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        val resp = client.newCall(request).execute()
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