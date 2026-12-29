package com.tribixbite.stoatally.composables.gif

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.giphy.sdk.core.models.Media
import com.giphy.sdk.ui.GPHContentType
import com.giphy.sdk.ui.Giphy
import com.giphy.sdk.ui.GPHSettings
import com.giphy.sdk.ui.themes.GPHTheme
import com.giphy.sdk.ui.views.dialogview.GiphyDialogView
import com.giphy.sdk.ui.views.dialogview.setup
import com.tribixbite.stoatally.R
import com.tribixbite.stoatally.api.gifbox.GifboxApi
import com.tribixbite.stoatally.api.gifbox.GifboxGif
import com.tribixbite.stoatally.composables.generic.RemoteImage
import com.tribixbite.stoatally.settings.providers.GiphyKeyStorageProvider
import kotlinx.coroutines.delay

/** Which GIF backend the picker is currently showing. */
private enum class GifSource { Gifbox, Giphy }

/**
 * GIF picker sheet.
 *
 * Two sources share this sheet: the self-hosted gifbox service (default) and
 * Giphy (the official Giphy SDK picker, embedded as a plain View). Tapping a
 * GIF sends its public URL into the channel as a plain message — the server
 * embeds it. The self-hosted gifbox service has no share-beacon route, so
 * there is no tracking call there; Giphy handles attribution via the SDK.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GifPickerSheet(
    onSendGif: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // BYO key (Settings -> Chat) wins; a build-time key (empty in shipped
    // builds) is the fallback. No key anywhere => Giphy tab hidden so we never
    // show a dead picker. gifbox always works.
    var giphyKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        giphyKey = GiphyKeyStorageProvider.getEffectiveKey()
    }
    val giphyEnabled = !giphyKey.isNullOrBlank()

    var source by remember { mutableStateOf(GifSource.Gifbox) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GifboxGif>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query, source) {
        if (source != GifSource.Gifbox) return@LaunchedEffect
        // Debounce typing so we don't hit the API per keystroke.
        delay(350)
        loading = true
        val outcome = runCatching {
            (if (query.isBlank()) GifboxApi.featured() else GifboxApi.search(query)).results
        }
        results = outcome.getOrDefault(emptyList())
        // Show the real failure (auth, DNS, parse) instead of a silent
        // "no GIFs" — that masking is what made the picker look dead.
        error = outcome.exceptionOrNull()?.let { e ->
            (e.message ?: e::class.simpleName)?.take(180)
        }
        loading = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            if (giphyEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = source == GifSource.Gifbox,
                        onClick = { source = GifSource.Gifbox },
                        label = { Text("Gifbox") },
                    )
                    FilterChip(
                        selected = source == GifSource.Giphy,
                        onClick = { source = GifSource.Giphy },
                        label = { Text("Giphy") },
                    )
                }
            }

            if (source == GifSource.Gifbox) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.gif_picker_search)) },
                    singleLine = true,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                ) {
                    val err = error
                    when {
                        loading -> CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                        )

                        err != null -> Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                        )

                        results.isEmpty() -> Text(
                            text = stringResource(R.string.gif_picker_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        else -> LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(results, key = { it.id }) { gif ->
                                RemoteImage(
                                    url = gif.previewUrl() ?: gif.url,
                                    description = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.5f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSendGif(gif.url) },
                                    allowAnimation = false,
                                )
                            }
                        }
                    }
                }
            } else {
                // Giphy: the official SDK's own search + grid, embedded as a
                // plain View. Selecting a GIF sends its URL and dismisses.
                AndroidView(
                    factory = { ctx ->
                        // BYO flow: shipped builds configure nothing at startup,
                        // so (re)configure the SDK with the effective key before
                        // building the dialog view.
                        val key = giphyKey
                        if (!key.isNullOrBlank()) {
                            runCatching { Giphy.configure(ctx, key, true) }
                        }
                        val settings = GPHSettings(
                            theme = GPHTheme.Automatic,
                            stickerColumnCount = 3,
                        )
                        GiphyDialogView(ctx).apply {
                            setup(settings)
                            listener = object : GiphyDialogView.Listener {
                                override fun onGifSelected(
                                    media: Media,
                                    searchTerm: String?,
                                    selectedContentType: GPHContentType,
                                ) {
                                    // Prefer a direct .gif rendition so Stoat
                                    // renders it inline (same as gifbox); fall
                                    // back to the canonical giphy.com link.
                                    val sendUrl = media.images?.original?.gifUrl
                                        ?.takeIf { it.isNotBlank() }
                                        ?: media.images?.downsized?.gifUrl
                                            ?.takeIf { it.isNotBlank() }
                                        ?: media.url
                                    if (!sendUrl.isNullOrBlank()) {
                                        onSendGif(sendUrl)
                                    }
                                    onDismiss()
                                }

                                override fun onClosed(selectedContentType: GPHContentType) {}

                                override fun didSearchTerm(term: String) {}

                                override fun onFocusSearch() {}
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(520.dp),
                )
            }
        }
    }
}