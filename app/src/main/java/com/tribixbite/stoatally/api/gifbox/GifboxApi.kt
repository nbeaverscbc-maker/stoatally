package com.tribixbite.stoatally.api.gifbox

import com.tribixbite.stoatally.api.STOAT_BASE
import com.tribixbite.stoatally.api.StoatAPI
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * Client for the Stoat GIF picker backend (gifbox).
 *
 * Targets the API the self-hosted `gifbox` microservice actually serves
 * (v0.15.x — verified against the running container and its own OpenAPI
 * spec at `<origin>/gifbox/scalar`):
 *
 *  - `GET /gifbox/trending?locale&limit&position` — trending GIFs.
 *    (The spec labels this route `/featured`, but the live axum router
 *    mounts it at `/trending`; `/featured` 404s.)
 *  - `GET /gifbox/search?query&locale&limit&position` — search. The
 *    parameter is `query`, and `locale` is REQUIRED on both routes.
 *  - Auth is the user's Stoat session token in `X-Session-Token`.
 *  - Responses are `{ results: [{ id, url, media_formats }], next }`,
 *    where each rendition in `media_formats` is `{ url, dimensions: [w,h] }`.
 *
 * The newer hosted API (`rpc.gifbox.me/api/stoat/v1`, with `title`,
 * `media.gif_high`, `nextCursor`, and a share beacon) is a DIFFERENT
 * generation — the web client's `gifbox.ts` targets that one, and a
 * straight port of it 404s against self-hosted deployments. This file
 * follows the self-hosted shape.
 *
 * Tapping a GIF sends its public URL (the `url` field) into the channel
 * as a plain message; the server turns known GIF links into embeds.
 */

/** One rendition of a GIF. [dimensions] is `[width, height]` in px. */
@Serializable
data class GifboxMediaObject(
    val url: String,
    val dimensions: List<Long> = emptyList(),
)

@Serializable
data class GifboxGif(
    val id: String,
    /** Public web URL for the GIF — what gets sent into the channel. */
    val url: String,
    /** Format name -> rendition. Keys vary by source (gif, tinygif, mp4, webm...). */
    @SerialName("media_formats")
    val mediaFormats: Map<String, GifboxMediaObject> = emptyMap(),
) {
    /**
     * Best small rendition for the picker grid: prefer tiny/low GIFs
     * (light and universally renderable), then any GIF-ish key, then
     * video, then anything at all. Null only if the service sent no
     * media for this GIF.
     */
    fun previewUrl(): String? {
        val formats = mediaFormats
        for (key in listOf("tinygif", "gif", "mediumgif", "gif_low_res")) {
            formats[key]?.url?.let { return it }
        }
        formats.entries.firstOrNull { it.key.contains("gif") }?.value?.url?.let { return it }
        formats.entries.firstOrNull { it.key.contains("webm") || it.key.contains("mp4") }?.value?.url
            ?.let { return it }
        return formats.values.firstOrNull()?.url
    }
}

@Serializable
data class GifboxPage(
    val results: List<GifboxGif> = emptyList(),
    /** Cursor for the next page — pass back into search/featured as `position`. */
    val next: String? = null,
)

private val gifboxHttp = HttpClient(OkHttp) {
    // Throw on 4xx/5xx so the picker surfaces the real failure (bad
    // token, instance without gifbox) instead of an empty grid.
    expectSuccess = true
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true })
    }
}

object GifboxApi {
    /**
     * Self-hosted instances proxy gifbox at `<origin>/gifbox`; the
     * reverse proxy strips the prefix before forwarding to the service.
     */
    private fun instanceBase(): String {
        val origin = STOAT_BASE.substringBefore("/api").ifBlank { STOAT_BASE }
        return "$origin/gifbox"
    }

    /** The service requires a Tenor-style locale like `en_US`. */
    private fun localeTag(): String {
        val loc = Locale.getDefault()
        return if (loc.country.isNotBlank()) "${loc.language}_${loc.country}" else loc.language
    }

    private suspend inline fun <reified T> fetch(
        path: String,
        params: Map<String, String> = emptyMap(),
    ): T = gifboxHttp.get("${instanceBase()}$path") {
        header("X-Session-Token", StoatAPI.sessionToken)
        header("Accept", "application/json")
        params.forEach { (k, v) -> parameter(k, v) }
    }.body()

    suspend fun search(query: String, limit: Int = 24, position: String? = null): GifboxPage {
        val params = mutableMapOf(
            "query" to query,
            "locale" to localeTag(),
            "limit" to limit.toString(),
        )
        position?.let { params["position"] = it }
        return fetch("/search", params)
    }

    suspend fun featured(limit: Int = 24, position: String? = null): GifboxPage {
        val params = mutableMapOf(
            "locale" to localeTag(),
            "limit" to limit.toString(),
        )
        position?.let { params["position"] = it }
        return fetch("/trending", params)
    }
}