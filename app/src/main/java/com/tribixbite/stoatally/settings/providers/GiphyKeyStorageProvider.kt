package com.tribixbite.stoatally.settings.providers

import com.tribixbite.stoatally.BuildConfig
import com.tribixbite.stoatally.StoatApplication
import com.tribixbite.stoatally.persistence.KVStorage

/**
 * Bring-your-own Giphy API key, stored device-local in the revolt_kv DataStore.
 *
 * The Giphy SDK needs a key. Instead of baking a personal one into the APK we
 * let the user paste their own (Settings -> Chat -> Giphy API key). A key
 * baked at build time (stoatbuild.properties, git-ignored) still works as a
 * fallback for local builds, but shipped builds carry no key at all.
 */
object GiphyKeyStorageProvider {
    private const val PREF_KEY = "giph…Key"

    private val kv = KVStorage(StoatApplication.instance)

    /** The user-entered key only (what the settings field shows/saves). */
    suspend fun getSavedKey(): String? = kv.get(PREF_KEY)?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Effective key for the SDK: the user's saved key wins; otherwise a
     * build-time key (empty in shipped builds). Null/blank => Giphy disabled.
     */
    suspend fun getEffectiveKey(): String? {
        getSavedKey()?.let { return it }
        return BuildConfig.GIPHY_API_KEY?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** Saves the user key; blank removes it (disables the Giphy tab). */
    suspend fun setKey(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) kv.remove(PREF_KEY) else kv.set(PREF_KEY, trimmed)
    }
}