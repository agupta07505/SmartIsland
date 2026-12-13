/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.agupta07505.smartisland.model.TrackLyricsQuery
import com.agupta07505.smartisland.model.WeatherPrefs
import com.agupta07505.smartisland.util.GitHubApiService
import com.agupta07505.smartisland.util.IdleWeather
import com.agupta07505.smartisland.util.MusicLyricsRepository
import com.agupta07505.smartisland.util.NetworkGate
import com.agupta07505.smartisland.util.NetworkPurpose
import com.agupta07505.smartisland.util.WeatherKeyStore
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyAndNetworkGateTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        WeatherKeyStore.resetCacheForTest()
        context.getSharedPreferences(WeatherKeyStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun optInNetworkFeaturesDefaultOffWhileMasterIsOn() {
        val d = SmartIslandSettings.Default
        assertTrue(d.allowNetworkChecks)
        assertTrue(d.networkGithubEnabled)
        assertTrue(d.networkWeatherEnabled)
        assertFalse("Lyrics lookup must default opt-in (off)", d.networkLyricsEnabled)
        assertFalse("VPN location lookup must default opt-in (off)", d.networkVpnLocationEnabled)
        assertFalse(d.networkConsentPromptShown)
    }

    @Test
    fun networkGateRequiresMasterAndFeatureToggleForEveryPurpose() {
        val allOn = SmartIslandSettings.Default.copy(
            allowNetworkChecks = true,
            networkGithubEnabled = true,
            networkWeatherEnabled = true,
            networkLyricsEnabled = true,
            networkVpnLocationEnabled = true
        )
        for (purpose in NetworkPurpose.entries) {
            assertTrue("$purpose should be allowed when master & feature enabled", NetworkGate.isAllowed(allOn, purpose))
        }

        val masterOff = allOn.copy(allowNetworkChecks = false)
        for (purpose in NetworkPurpose.entries) {
            assertFalse("$purpose must be blocked when allowNetworkChecks=false", NetworkGate.isAllowed(masterOff, purpose))
        }

        assertFalse(NetworkGate.isAllowed(allOn.copy(networkGithubEnabled = false), NetworkPurpose.GitHubUpdates))
        assertFalse(NetworkGate.isAllowed(allOn.copy(networkWeatherEnabled = false), NetworkPurpose.WeatherForecast))
        assertFalse(NetworkGate.isAllowed(allOn.copy(networkLyricsEnabled = false), NetworkPurpose.MusicLyrics))
        assertFalse(NetworkGate.isAllowed(allOn.copy(networkVpnLocationEnabled = false), NetworkPurpose.VpnLocation))
    }

    @Test
    fun openConnectionBlocksWhenDisabledAndRejectsClearTextHttp() {
        assertNull(NetworkGate.openConnection("https://api.github.com/repos/agupta07505/SmartIsland", NetworkPurpose.GitHubUpdates, allowed = false))
        assertNull(NetworkGate.openConnection("http://api.github.com/repos/agupta07505/SmartIsland", NetworkPurpose.GitHubUpdates, allowed = true))
    }

    @Test
    fun clientsRefuseOutboundWorkWhenGateDisabled() = runBlocking {
        val lyrics = MusicLyricsRepository.getSyncedLyrics(
            TrackLyricsQuery(title = "Nonexistent Track 99999", artist = "Nobody"),
            networkAllowed = false
        )
        assertNull(lyrics)

        assertNull(IdleWeather.fetch(context, WeatherPrefs(), allowed = false))
        assertTrue(IdleWeather.searchCities("Tokyo", allowed = false).isEmpty())

        val githubResult = GitHubApiService.getRepoStats(allowed = false)
        assertTrue(githubResult.isFailure)
        assertTrue(githubResult.exceptionOrNull()?.message?.contains("disabled") == true)
    }

    @Test
    fun weatherKeyStorePersistsTrimmedSecretInDedicatedExcludedPrefs() {
        WeatherKeyStore.write(context, "  sk-private-key-42  ")
        WeatherKeyStore.resetCacheForTest()
        assertEquals("sk-private-key-42", WeatherKeyStore.read(context))

        val backupRules = File("src/main/res/xml/backup_rules.xml").readText()
        val dataExtraction = File("src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(backupRules.contains("smart_island_weather_secret.xml"))
        assertTrue(dataExtraction.contains("smart_island_weather_secret.xml"))
    }

    @Test
    fun legacyWeatherKeyMigratesToSecretPrefsAndIsRemovedFromDataStore() = runBlocking {
        // Seed legacy key directly into DataStore before initializing repository collection
        context.smartIslandDataStore.edit { it[SettingsKeys.WeatherCustomKey] = "legacy-secret-77" }
        WeatherKeyStore.resetCacheForTest()

        val repo = SmartIslandSettingsRepository(context)
        val loaded = repo.settings.first()
        assertEquals("legacy-secret-77", loaded.weatherCustomKey)
        assertEquals("legacy-secret-77", WeatherKeyStore.read(context))

        val rawDataStore = context.smartIslandDataStore.data.first()
        assertFalse(
            "Legacy WeatherCustomKey must be removed from DataStore after migration",
            rawDataStore.contains(SettingsKeys.WeatherCustomKey)
        )

        val json = loaded.toJson()
        assertFalse(json.contains("legacy-secret-77"))
    }

    @Test
    fun granularNetworkTogglesRoundTripThroughJson() {
        val edited = SmartIslandSettings.Default.copy(
            allowNetworkChecks = false,
            networkGithubEnabled = false,
            networkWeatherEnabled = false,
            networkLyricsEnabled = true,
            networkVpnLocationEnabled = true,
            networkConsentPromptShown = true
        )
        val restored = SmartIslandSettings.fromJson(edited.toJson())
        assertEquals(false, restored.allowNetworkChecks)
        assertEquals(false, restored.networkGithubEnabled)
        assertEquals(false, restored.networkWeatherEnabled)
        assertEquals(true, restored.networkLyricsEnabled)
        assertEquals(true, restored.networkVpnLocationEnabled)
        assertEquals(true, restored.networkConsentPromptShown)
    }

    @Test
    fun phase1PrivacyAndNetworkStringsExistInAllFiveLocales() {
        val locales = listOf("values", "values-es", "values-ja", "values-pt-rBR", "values-zh-rCN")
        val requiredKeys = listOf(
            "toggle_network_access_desc",
            "toggle_network_github_title",
            "toggle_network_github_desc",
            "toggle_network_weather_title",
            "toggle_network_weather_desc",
            "toggle_network_lyrics_title",
            "toggle_network_lyrics_desc",
            "toggle_network_vpn_location_title",
            "toggle_network_vpn_location_desc",
            "toggle_music_lyrics_needs_network",
            "event_note_vpn_network_checks",
            "privacy_shield_icon_desc",
            "privacy_shield_title",
            "privacy_shield_body",
            "network_consent_card_title",
            "network_consent_card_body",
            "network_consent_keep_off",
            "network_consent_enable_optional"
        )
        for (locale in locales) {
            val xml = File("src/main/res/$locale/strings.xml").readText()
            for (key in requiredKeys) {
                assertTrue("Missing $key in $locale/strings.xml", xml.contains("name=\"$key\""))
            }
        }
    }
}
