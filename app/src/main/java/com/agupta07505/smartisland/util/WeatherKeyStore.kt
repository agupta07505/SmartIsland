/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.content.Context
import com.agupta07505.smartisland.model.WeatherConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Stores the user's custom weather API key in a dedicated private preferences file
 * (`smart_island_weather_secret.xml`) that is excluded from Android Auto Backup and
 * device-to-device transfer rules, as well as JSON settings backups.
 */
object WeatherKeyStore {
    const val PREFS_NAME = "smart_island_weather_secret"
    private const val KEY_WEATHER_CUSTOM = "weather_custom_key"

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    @Volatile
    private var cachedKey: String? = null

    fun read(context: Context): String {
        cachedKey?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val normalized = WeatherConfig.normalizeKey(prefs.getString(KEY_WEATHER_CUSTOM, "").orEmpty())
        cachedKey = normalized
        return normalized
    }

    fun write(context: Context, rawKey: String) {
        val normalized = WeatherConfig.normalizeKey(rawKey)
        val editor = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (normalized.isEmpty()) {
            editor.remove(KEY_WEATHER_CUSTOM)
        } else {
            editor.putString(KEY_WEATHER_CUSTOM, normalized)
        }
        editor.apply()
        cachedKey = normalized
        _version.update { it + 1 }
    }

    fun migrateIfNeeded(context: Context, legacyKey: String) {
        val normalized = WeatherConfig.normalizeKey(legacyKey)
        if (normalized.isNotEmpty() && read(context).isEmpty()) {
            write(context, normalized)
        }
    }

    internal fun resetCacheForTest() {
        cachedKey = null
        _version.update { it + 1 }
    }
}
