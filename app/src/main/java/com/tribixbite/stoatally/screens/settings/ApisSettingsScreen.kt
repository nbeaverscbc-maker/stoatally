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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.StoatJson
import com.tribixbite.stoatally.composables.generic.ListHeader
import com.tribixbite.stoatally.settings.providers.GiphyKeyStorageProvider
import com.tribixbite.stoatally.settings.providers.LlmEndpoint
import com.tribixbite.stoatally.settings.providers.LlmEndpointsStorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

private val TestOkGreen = Color(0xFF2E7D32)
private val TestErrRed = Color(0xFFB3261E)
private val UnsavedAmber = Color(0xFF9A6700)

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
 * Giphy: key for the GIF picker's Giphy tab (see GifPickerSheet); saved
 * as you type. LLM endpoints: named OpenAI-compatible servers (Ollama,
 * vLLM, llama.cpp, Strata, other). The list edits a local draft;
 * "Save endpoints" persists it and confirms. "Test connection" does a
 * GET /v1/models against the draft values so you can verify before
 * saving. Everything is stored device-local only; keys are never
 * uploaded.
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
                    "(8000), llama-server (8080), Strata, or any other. Use " +
                    "\"Test connection\" to verify an endpoint, then \"Save " +
                    "endpoints\". Stored on this device only; keys are never " +
                    "uploaded.",
                modifier = Modifier
                    .padding(vertical = 8.dp, horizontal = 16.dp),
            )

            for (endpoint in viewModel.draft) {
                LlmEndpointCard(
                    endpoint = endpoint,
                    testResult = viewModel.testResults[endpoint.id],
                    testing = viewModel.testingIds[endpoint.id] == true,
                    onLabelChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(label = v) } },
                    onBackendChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(backend = v) } },
                    onUrlChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(baseUrl = v) } },
                    onKeyChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(apiKey = v) } },
                    onModelChange = { v -> viewModel.updateEndpoint(endpoint.id) { it.copy(model = v) } },
                    onTest = { viewModel.testEndpoint(endpoint) },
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Button(
                    onClick = { viewModel.saveDraft() },
                    enabled = viewModel.dirty,
                ) {
                    Text("Save endpoints")
                }
                Spacer(Modifier.width(12.dp))
                when {
                    viewModel.dirty -> Text("Unsaved changes", color = UnsavedAmber)
                    viewModel.savedFlag -> Text("Saved ✓", color = TestOkGreen)
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun LlmEndpointCard(
    endpoint: LlmEndpoint,
    testResult: String?,
    testing: Boolean,
    onLabelChange: (String) -> Unit,
    onBackendChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onTest: () -> Unit,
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

        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onTest, enabled = !testing) {
                Text(if (testing) "Testing..." else "Test connection")
            }
            val result = testResult
            if (result != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    result,
                    color = if (result.startsWith("✓")) TestOkGreen else TestErrRed,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

class ApisSettingsScreenViewModel : ViewModel() {
    // BYO Giphy API key (device-local). Blank => the GIF picker's Giphy tab
    // stays hidden; gifbox is unaffected. Saved as you type.
    var giphyKey by mutableStateOf("")
        private set

    // Saved LLM endpoints (persisted) and the editable draft copy.
    var endpoints by mutableStateOf<List<LlmEndpoint>>(emptyList())
        private set
    var draft by mutableStateOf<List<LlmEndpoint>>(emptyList())
        private set

    var savedFlag by mutableStateOf(false)
        private set

    // Per-endpoint test state: result text and in-flight flag.
    val testResults = mutableStateMapOf<String, String>()
    val testingIds = mutableStateMapOf<String, Boolean>()

    val dirty: Boolean
        get() = draft != endpoints

    init {
        viewModelScope.launch {
            giphyKey = GiphyKeyStorageProvider.getSavedKey().orEmpty()
            endpoints = LlmEndpointsStorageProvider.getEndpoints()
            draft = endpoints
        }
    }

    fun updateGiphyKey(next: String) {
        // API keys never contain whitespace; strip paste artifacts.
        val cleaned = next.replace(Regex("\\s+"), "")
        giphyKey = cleaned
        viewModelScope.launch { GiphyKeyStorageProvider.setKey(cleaned) }
    }

    private fun mutateDraft(transform: (List<LlmEndpoint>) -> List<LlmEndpoint>) {
        draft = transform(draft)
        savedFlag = false
    }

    fun addEndpoint() {
        val id = "${System.currentTimeMillis()}-${draft.size}"
        mutateDraft { it + LlmEndpoint(id = id) }
    }

    fun updateEndpoint(id: String, transform: (LlmEndpoint) -> LlmEndpoint) {
        mutateDraft { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    fun removeEndpoint(id: String) {
        mutateDraft { list -> list.filterNot { it.id == id } }
    }

    fun saveDraft() {
        val next = draft
        endpoints = next
        viewModelScope.launch { LlmEndpointsStorageProvider.setEndpoints(next) }
        savedFlag = true
    }

    /** GET {base}/v1/models; tries Bearer then X-API-Key (Strata); reports models, latency or the error. */
    fun testEndpoint(endpoint: LlmEndpoint) {
        val url = modelsUrl(endpoint.baseUrl)
        if (url == null) {
            testResults[endpoint.id] = "✗ Enter a base URL first"
            return
        }
        testingIds[endpoint.id] = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val t0 = System.currentTimeMillis()
                    val client = OkHttpClient()
                    var lastCode = 0
                    for (headers in authVariants(endpoint)) {
                        val request = Request.Builder().url(url).apply {
                            headers.forEach { (k, v) -> header(k, v) }
                        }.build()
                        val resp = client.newCall(request).execute()
                        val ms = System.currentTimeMillis() - t0
                        resp.use {
                            if (it.isSuccessful) {
                                val models: List<String> = runCatching {
                                    StoatJson.parseToJsonElement(it.body?.string().orEmpty())
                                        .jsonObject["data"]?.jsonArray
                                        ?.mapNotNull { entry ->
                                            entry.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                                        }
                                        .orEmpty()
                                }.getOrDefault(emptyList())
                                val names = if (models.isEmpty()) {
                                    ""
                                } else {
                                    ": " + models.take(3).joinToString(", ") +
                                        if (models.size > 3) " +${models.size - 3} more" else ""
                                }
                                return@withContext "✓ ${models.size} model${if (models.size == 1) "" else "s"}$names · ${ms} ms"
                            }
                            if (it.code != 401 && it.code != 403) {
                                return@withContext "✗ HTTP ${it.code} · ${ms} ms"
                            }
                            lastCode = it.code
                        }
                    }
                    "✗ HTTP $lastCode - key rejected (tried Bearer and X-API-Key) · ${System.currentTimeMillis() - t0} ms"
                } catch (e: Exception) {
                    "✗ ${e.message ?: e.javaClass.simpleName}"
                }
            }
            testResults[endpoint.id] = result
            testingIds[endpoint.id] = false
        }
    }

    companion object {
        /** Normalise a base URL to a /v1/models URL; null when blank. */
        fun modelsUrl(base: String): String? {
            var b = base.trim().trimEnd('/')
            if (b.isEmpty()) return null
            if (!b.endsWith("/v1")) b += "/v1"
            return "$b/models"
        }

        /** Auth header variants to try, most likely first; Strata uses X-API-Key. */
        fun authVariants(endpoint: LlmEndpoint): List<Map<String, String>> {
            if (endpoint.apiKey.isBlank()) return listOf(emptyMap())
            val bearer = mapOf("Authorization" to "Bearer ${endpoint.apiKey}")
            val xKey = mapOf("X-API-Key" to endpoint.apiKey)
            return if (endpoint.backend == "strata") listOf(xKey, bearer) else listOf(bearer, xKey)
        }
    }
}