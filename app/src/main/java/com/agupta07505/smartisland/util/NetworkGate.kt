/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.net.Network
import com.agupta07505.smartisland.data.SmartIslandSettings
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/** Outbound network purposes gated by per-feature and master controls. */
enum class NetworkPurpose {
    GitHubUpdates,
    WeatherForecast,
    MusicLyrics,
    VpnLocation
}

/**
 * Single egress gate for all outbound network requests in Smart Island.
 *
 * Every remote lookup must pass both the master [SmartIslandSettings.allowNetworkChecks]
 * switch and the feature-specific toggle before a socket or [HttpURLConnection] is opened.
 */
object NetworkGate {
    private const val TAG = "NetworkGate"

    private val policyRef = AtomicReference(SmartIslandSettings.Default)

    fun updatePolicy(settings: SmartIslandSettings) {
        policyRef.set(settings)
    }

    fun currentPolicy(): SmartIslandSettings = policyRef.get()

    fun isAllowed(settings: SmartIslandSettings, purpose: NetworkPurpose): Boolean {
        if (!settings.allowNetworkChecks) return false
        return when (purpose) {
            NetworkPurpose.GitHubUpdates -> settings.networkGithubEnabled
            NetworkPurpose.WeatherForecast -> settings.networkWeatherEnabled
            NetworkPurpose.MusicLyrics -> settings.networkLyricsEnabled
            NetworkPurpose.VpnLocation -> settings.networkVpnLocationEnabled
        }
    }

    fun isAllowed(purpose: NetworkPurpose): Boolean = isAllowed(policyRef.get(), purpose)

    fun openConnection(
        address: String,
        purpose: NetworkPurpose,
        allowed: Boolean = isAllowed(purpose),
        network: Network? = null
    ): HttpURLConnection? {
        if (!allowed) {
            quietly { AppLogRecorder.d(TAG, "Blocked outbound $purpose request: disabled by user") }
            return null
        }
        val url = quietly { URL(address) } ?: return null
        if (!url.protocol.equals("https", ignoreCase = true)) {
            quietly { AppLogRecorder.w(TAG, "Blocked non-HTTPS request for $purpose") }
            return null
        }
        return if (network != null) {
            network.openConnection(url) as? HttpURLConnection
        } else {
            url.openConnection() as? HttpURLConnection
        }
    }
}
