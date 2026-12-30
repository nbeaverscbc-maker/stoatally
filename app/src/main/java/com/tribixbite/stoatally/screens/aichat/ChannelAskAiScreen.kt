package com.tribixbite.stoatally.screens.aichat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.routes.channel.fetchMessagesFromChannel
import com.tribixbite.stoatally.settings.providers.LlmEndpoint
import com.tribixbite.stoatally.settings.providers.LlmEndpointsStorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val QA_SYSTEM =
    "You are answering questions about a chat history exported from the user's " +
        "Stoat messaging app. The history is given as 'username: message' lines, " +
        "oldest first. Answer using only this history; if the answer is not in " +
        "the history, say so plainly. Be concise."

/** How many recent channel messages are offered as context. */
const val QA_HISTORY_LIMIT = 100

/** Safety cap on how much history text is sent (rough token budget). */
private const val QA_CONTEXT_CHARS = 24000

/**
 * Full-screen history Q&A: ask a question about the recent messages of one
 * channel. Fetches the last [QA_HISTORY_LIMIT] messages, sends them with the
 * question to the user's configured LLM endpoint, and shows the answer.
 * Nothing is posted to the channel; the history only goes to the endpoint.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelAskAiScreen(channelId: String, navController: NavController) {
    val scope = rememberCoroutineScope()
    var endpoints by remember { mutableStateOf<List<LlmEndpoint>>(emptyList()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var question by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<String?>(null) }
    var answerError by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        endpoints = LlmEndpointsStorageProvider.getEndpoints()
        selectedId = endpoints.firstOrNull()?.id
        loaded = true
    }

    val endpoint = endpoints.firstOrNull { it.id == selectedId } ?: endpoints.firstOrNull()

    fun ask() {
        val q = question.trim()
        val ep = endpoint ?: return
        if (q.isEmpty() || busy) return
        busy = true
        answer = null
        answerError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val mic = fetchMessagesFromChannel(
                        channelId = channelId,
                        limit = QA_HISTORY_LIMIT,
                        includeUsers = true,
                        sort = "asc",
                    )
                    val names = (mic.users ?: emptyList()).associate { u ->
                        u.id to (u.displayName ?: u.username ?: "unknown")
                    }
                    val lines = (mic.messages ?: emptyList())
                        .filter { it.system == null && !it.content.isNullOrBlank() }
                        .sortedBy { it.id ?: "" } // ULIDs sort chronologically
                        .map { m ->
                            val who = names[m.author] ?: m.masquerade?.name ?: "someone"
                            "$who: ${m.content}"
                        }
                    val historyText = lines.joinToString("\n")
                        .let { if (it.length > QA_CONTEXT_CHARS) it.takeLast(QA_CONTEXT_CHARS) else it }
                    if (historyText.isBlank()) {
                        null to "No recent messages in this channel to ask about."
                    } else {
                        val context = "Chat history (most recent ${lines.size} messages):\n\n" +
                            "$historyText\n\nQuestion: $q"
                        LlmClient.request(
                            ep,
                            listOf(
                                ApiMsg(role = "system", content = QA_SYSTEM),
                                ApiMsg(role = "user", content = context),
                            ),
                        )
                    }
                } catch (e: Exception) {
                    null to "Could not load channel history: ${e.message ?: e.javaClass.simpleName}"
                }
            }
            answer = result.first
            answerError = result.second.ifBlank { null }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text("Ask AI about this channel") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            painter = painterResource(R.drawable.icn_close_24dp),
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!loaded) {
                Text("Loading…", style = MaterialTheme.typography.bodyMedium)
            } else if (endpoints.isEmpty()) {
                Text(
                    text = "No LLM endpoints configured. Add one in Settings > APIs first.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                if (endpoints.size > 1) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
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
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("e.g. What did we decide about the farm visit?") },
                    enabled = !busy,
                    maxLines = 3,
                )
                Button(
                    onClick = { ask() },
                    enabled = !busy && question.isNotBlank() && endpoint != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (busy) "Asking…" else "Ask")
                }
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val shown = answer ?: answerError
                if (shown != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (answerError == null) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (answerError == null) shown else "⚠ $shown",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                Text(
                    text = "The last $QA_HISTORY_LIMIT messages are sent to your LLM " +
                        "endpoint to answer. Nothing is posted to the channel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}