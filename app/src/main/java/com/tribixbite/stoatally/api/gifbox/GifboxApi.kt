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
import io.ktor.client.request.post
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Client for the Stoat GIF picker backend (gifbox).
 *
 * Ported from the web client's `components/common/lib/gifbox.ts`. Base URL
 * order mirrors how self-hosted instances work: try the instance's own
 * gifbox proxy at `<origin>/gifbox` first (configured server-side via
 * secrets.env, works for every client on the server with zero setup), then
 * fall back to the public `https://rpc.gifbox.me/api/stoat/v1` (which only
 * accepts session tokens from the official instance). Sending a GIF posts
 * its share URL (`https://gifbox.me/view/<id>`) as a plain message, which
 * the server turns into an embed.
 */

@Serializable
data class GifboxMedia(
    @SerialName("gif_low") val gifLow: String? = null,
    @SerialName("gif_high") val gifHigh: String? = null,
    val mp4: String? = null,
    val webm: String? = null,
    val thumbnail: String? = null,
    val poster: String? = null,
)

@Serializable
data class GifboxGif(
    val id: String,
    val title: String? = null,
    val url: String,
    val media: GifboxMedia? = null,
)

@Serializable
data class GifboxPage(
    val results: List<GifboxGif> = emptyList(),
    @SerialName("nextCursor") val nextCursor: String? = null,
)

private val gifboxHttp = HttpClient(OkHttp) {
    // Throw on 4xx/5xx so the fallback chain below can react; without this a
    // 401 JSON error body silently parses into an empty result list.
    expectSuccess = true
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true })
    }
}

object GifboxApi {
    /** Public fallback; only accepts session tokens from the official instance. */
    private const val PUBLIC_BASE = "https://rpc.gifbox.me/api/stoat/v1"

    /** Self-hosted instances run their own gifbox proxy at `<origin>/gifbox`. */
    private fun instanceBase(): String {
        val origin = STOAT_BASE.substringBefore("/api").ifBlank { STOAT_BASE }
        return "$origin/gifbox/api/stoat/v1"
    }

    /** Try the instance's own proxy first, then the public one. */
    private suspend inline fun <reified T> fetch(path: String, params: Map<String, String> = emptyMap()): T {
        var last: Throwable? = null
        for (base in listOf(instanceBase(), PUBLIC_BASE)) {
            try {
                return gifboxHttp.get("$base$path") {
                    auth()
                    params.forEach { (k, v) -> parameter(k, v) }
                }.body()
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("gifbox request failed")
    }

    private fun io.ktor.client.request.HttpRequestBuilder.auth() {
        header("X-Session-Token", StoatAPI.sessionToken)
    }

    suspend fun search(query: String, limit: Int = 24, cursor: String? = null): GifboxPage {
        val params = mutableMapOf("q" to query, "limit" to limit.toString())
        cursor?.let { params["cursor"] = it }
        return fetch(path = "/search", params = params)
    }

    suspend fun featured(limit: Int = 24, cursor: String? = null): GifboxPage {
        val params = mutableMapOf("limit" to limit.toString())
        cursor?.let { params["cursor"] = it }
        return fetch(path = "/featured", params = params)
    }

    /** Fire-and-forget: records that this user sent this GIF. */
    suspend fun share(gifId: String) {
        runCatching {
            gifboxHttp.post("${instanceBase()}/gifs/$gifId/share") { auth() }
        }
    }
}