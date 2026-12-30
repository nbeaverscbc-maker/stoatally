package com.tribixbite.stoatally.screens.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.composables.generic.ListHeader
import com.tribixbite.stoatally.settings.providers.GiphyKeyStorageProvider
import com.tribixbite.stoatally.settings.providers.LlmEndpoint
import com.tribixbite.stoatally.settings.providers.LlmEndpointsStorageProvider
import kotlinx.coroutines.launch

/** Backend options for LLM endpoints; all speak /v1/chat/completions. */
private val LLM_BACKENDS = listOf(
    "ollama" to "Ollama",
    "vllm" to "vLLM",
    "llamacpp" to "llama.cpp",
    "strata" to "Strata",
    "openai" to "OpenAI-compatible",
)

/**
 * Settings -> APIs: bring-your-own API keys and LLM endpoints.
 *
 * Giphy: key for the GIF picker's Giphy tab (see GifPickerSheet).
 * LLM endpoints: named OpenAI-compatible servers (Ollama, vLLM,
 * llama.cpp, Strata, other) for future chat-AI features. Both are stored
 * device-local only; nothing calls an endpoint yet - this is the
 * configuration half of the integration.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApisSettingsScreen(
    navController: NavController,
    viewModel: ApisSettingsScreenViewModel = viewModel()
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Text(
                        text = "APIs",
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        navController.popBackStack()
                    }) {
                        Icon(
                            painter = painterResource(R.drawable.icn_arrow_back_24dp),
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
            )
        },
    ) { pv ->
        val scrollState = rememberScrollState()
        Column(
            Modifier
                .padding(pv)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            ListHeader {
                Text(text = "Giphy")
            }

            Text(
                "Paste your Giphy Android SDK key to enable the Giphy tab in the " +
                    "GIF picker. Free keys at developers.giphy.com. Stored on this " +
                    "device only.",
                modifier = Modifier
                    .padding(vertical = 8.dp, horizontal = 16.dp),
            )

            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                OutlinedTextField(
                    value = viewModel.giphyKey,
                    onValueChange = { viewModel.updateGiphyKey(it) },
                    label = { Text("Giphy API key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ListHeader {
                Text(text = "LLM endpoints")
            }

            Text(
                "Add OpenAI-compatible LLM servers - Ollama (port 11434), vLLM " +
                    "(8000), llama-server (8080), Strata, or any other. Stored on " +
                    "this device only; keys are never uploaded. Nothing calls " +
                    "these yet - chat AI features will use them when they land.",
                modifier = Modifier
                    .padding(vertical = 8.dp, horizontal = 16.dp),
            )

            for (endpoint in viewModel.endpoints) {
                LlmEndpointCard(
                    endpoint = endpoint,
                    onLabelChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(label = v) } },
                    onBackendChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(backend = v) } },
                    onUrlChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(baseUrl = v) } },
                    onKeyChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(apiKey = v) } },
                    onModelChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(model = v) } },
                    onRemove = { viewModel.removeEndpoint(endpoint.id) },
                )
            }

            Button(
                onClick = { viewModel.addEndpoint() },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.icn_add_24dp),
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                Text("Add endpoint")
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun LlmEndpointCard(
    endpoint: LlmEndpoint,
    onLabelChange: (String) -> Unit,
    onBackendChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = endpoint.label,
                onValueChange = onLabelChange,
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onRemove) {
                Icon(
                    painter = painterResource(R.drawable.icn_delete_24dp),
                    contentDescription = "Remove endpoint",
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((key, label) in LLM_BACKENDS) {
                FilterChip(
                    selected = endpoint.backend == key,
                    onClick = { onBackendChange(key) },
                    label = { Text(label) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = endpoint.baseUrl,
            onValueChange = onUrlChange,
            label = { Text("Base URL") },
            placeholder = { Text("http://host:port/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = endpoint.apiKey,
            onValueChange = onKeyChange,
            label = { Text("API key (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = endpoint.model,
            onValueChange = onModelChange,
            label = { Text("Model (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

class ApisSettingsScreenViewModel : ViewModel() {
    // BYO Giphy API key (device-local). Blank => the GIF picker's Giphy tab
    // stays hidden; gifbox is unaffected.
    var giphyKey by mutableStateOf("")
        private set

    // Device-local LLM endpoints (Settings -> APIs).
    var endpoints by mutableStateOf<List<LlmEndpoint>>(emptyList())
        private set

    init {
        viewModelScope.launch {
            giphyKey = GiphyKeyStorageProvider.getSavedKey().orEmpty()
            endpoints = LlmEndpointsStorageProvider.getEndpoints()
        }
    }

    fun updateGiphyKey(next: String) {
        // API keys never contain whitespace; strip paste artifacts.
        val cleaned = next.replace(Regex("\\s+"), "")
        giphyKey = cleaned
        viewModelScope.launch { GiphyKeyStorageProvider.setKey(cleaned) }
    }

    fun addEndpoint() {
        val id = "${System.currentTimeMillis()}-${endpoints.size}"
        val next = endpoints + LlmEndpoint(id = id)
        endpoints = next
        viewModelScope.launch { LlmEndpointsStorageProvider.setEndpoints(next) }
    }

    fun updateEndpoint(id: String, transform: (LlmEndpoint) -> LlmEndpoint) {
        val next = endpoints.map { if (it.id == id) transform(it) else it }
        endpoints = next
        viewModelScope.launch { LlmEndpointsStorageProvider.setEndpoints(next) }
    }

    fun removeEndpoint(id: String) {
        val next = endpoints.filterNot { it.id == id }
        endpoints = next
        viewModelScope.launch { LlmEndpointsStorageProvider.setEndpoints(next) }
    }
}