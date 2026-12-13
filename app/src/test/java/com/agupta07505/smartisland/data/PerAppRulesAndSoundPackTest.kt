/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.data

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.UserHandle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.service.CapturedNotificationRanking
import com.agupta07505.smartisland.service.NotificationAdmission
import com.agupta07505.smartisland.ui.expanded.clampCardHeightForNotification
import com.agupta07505.smartisland.util.AppPackageIntCodec
import com.agupta07505.smartisland.util.AppTag
import com.agupta07505.smartisland.util.AppsRules
import com.agupta07505.smartisland.util.IslandHaptics
import com.agupta07505.smartisland.util.SoundPack
import com.agupta07505.smartisland.util.SoundPlaybackPolicy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PerAppRulesAndSoundPackTest {

    private class DummyListenerService : NotificationListenerService()

    @Test
    fun appFlagsTagsAndClampingWorkAsExpected() {
        val defaults = SmartIslandSettings.Default
        assertTrue(AppsRules.flagsFor(defaults, "com.example.chat").isDefault)
        assertEquals(SoundPack.ID_OFF, defaults.soundPack)

        val settings = defaults.copy(
            mutedHapticPackages = setOf("com.example.chat"),
            appMinImportance = mapOf("com.example.chat" to NotificationManager.IMPORTANCE_HIGH),
            appCustomHeights = mapOf("com.example.chat" to 192)
        )
        val flags = AppsRules.flagsFor(settings, "com.example.chat")
        assertFalse(flags.isDefault)
        assertTrue(flags.hapticMuted)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, flags.minImportance)
        assertEquals(192, flags.customHeightDp)
        assertEquals(
            listOf(AppTag.HapticMuted, AppTag.MinImportance, AppTag.CustomHeight),
            AppsRules.tagsFor(flags)
        )

        assertEquals(AppsRules.MIN_APP_CARD_HEIGHT_DP, AppsRules.clampCustomHeightDp(20))
        assertEquals(AppsRules.MAX_APP_CARD_HEIGHT_DP, AppsRules.clampCustomHeightDp(900))
        assertEquals(164, AppsRules.clampCustomHeightDp(164))
    }

    @Test
    fun packageIntCodecValidatesAndCleansEntries() {
        val decoded = AppPackageIntCodec.decode(
            listOf(
                "com.good.app=180",
                "com.too.tall=999",
                "com.zero=0",
                "malformed_no_equals",
                "=120",
                "com.bad.val=abc"
            ),
            AppsRules::normalizeCustomHeightDp
        )
        assertEquals(
            mapOf(
                "com.good.app" to 180,
                "com.too.tall" to AppsRules.MAX_APP_CARD_HEIGHT_DP
            ),
            decoded
        )
    }

    @Test
    fun notificationAdmissionEnforcesPerAppMinimumImportance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(DummyListenerService::class.java).create()
        val service = controller.get()
        var currentSettings = SmartIslandSettings.Default.copy(
            appMinImportance = mapOf("com.example.shop" to NotificationManager.IMPORTANCE_HIGH)
        )
        val admission = NotificationAdmission(service) { currentSettings }

        val notification = Notification.Builder(context, "promo")
            .setContentTitle("Deal")
            .setContentText("20% off today")
            .build()
        val sbn = StatusBarNotification(
            "com.example.shop",
            "com.example.shop",
            1,
            null,
            1001,
            0,
            0,
            notification,
            UserHandle.getUserHandleForUid(1001),
            System.currentTimeMillis()
        )

        val lowRank = CapturedNotificationRanking(
            hasChannel = true,
            importance = NotificationManager.IMPORTANCE_DEFAULT,
            soundUri = null,
            audioAttributes = null,
            matchesInterruptionFilter = true
        )
        val reasonLow = admission.suppressionReason(sbn, capturedRanking = lowRank)
        assertNotNull(reasonLow)
        assertTrue(reasonLow!!.startsWith("below-min-importance("))

        val highRank = CapturedNotificationRanking(
            hasChannel = true,
            importance = NotificationManager.IMPORTANCE_HIGH,
            soundUri = null,
            audioAttributes = null,
            matchesInterruptionFilter = true
        )
        assertNull(admission.suppressionReason(sbn, capturedRanking = highRank))

        // Unspecified/unknown importance never silently blocks
        val unknownRank = CapturedNotificationRanking(
            hasChannel = false,
            importance = NotificationManager.IMPORTANCE_UNSPECIFIED,
            soundUri = null,
            audioAttributes = null,
            matchesInterruptionFilter = true
        )
        assertNull(admission.suppressionReason(sbn, capturedRanking = unknownRank))
    }

    @Test
    fun islandHapticsSuppressionAndCustomCardHeightClampCleanly() {
        val settings = SmartIslandSettings.Default.copy(
            mutedHapticPackages = setOf("com.muted.app"),
            appCustomHeights = mapOf(
                "com.short.app" to 40,
                "com.custom.app" to 180,
                "com.tall.app" to 600
            )
        )
        assertTrue(IslandHaptics.isMutedForPackage(settings, "com.muted.app"))
        assertFalse(IslandHaptics.isMutedForPackage(settings, "com.other.app"))

        val notifCustom = IslandNotification(
            key = "k1",
            packageName = "com.custom.app",
            appName = "Custom",
            title = "Msg",
            text = "Body",
            timeMillis = 1000L,
            mode = IslandMode.Notification
        )
        val notifTooShort = notifCustom.copy(key = "k2", packageName = "com.short.app")
        val notifTooTall = notifCustom.copy(key = "k3", packageName = "com.tall.app")
        val notifMusic = notifCustom.copy(key = "k4", packageName = "com.custom.app", mode = IslandMode.Music)

        assertEquals(180.dp, clampCardHeightForNotification(notifCustom, settings, 120.dp))
        assertEquals(
            AppsRules.MIN_APP_CARD_HEIGHT_DP.dp,
            clampCardHeightForNotification(notifTooShort, settings, 120.dp)
        )
        assertEquals(
            AppsRules.MAX_APP_CARD_HEIGHT_DP.dp,
            clampCardHeightForNotification(notifTooTall, settings, 120.dp)
        )
        // Custom height rule only alters notification cards, never music/timer cards
        assertEquals(160.dp, clampCardHeightForNotification(notifMusic, settings, 160.dp))
    }

    @Test
    fun soundPackPolicySilentInVibrateSilentDndAndWhenOff() {
        assertFalse(
            SoundPlaybackPolicy.shouldPlay(
                SoundPack.OFF,
                AudioManager.RINGER_MODE_NORMAL,
                NotificationManager.INTERRUPTION_FILTER_ALL
            )
        )
        for (pack in listOf(SoundPack.SOFT, SoundPack.GLASS, SoundPack.CLICK)) {
            assertTrue(
                SoundPlaybackPolicy.shouldPlay(
                    pack,
                    AudioManager.RINGER_MODE_NORMAL,
                    NotificationManager.INTERRUPTION_FILTER_ALL
                )
            )
            assertFalse(
                SoundPlaybackPolicy.shouldPlay(
                    pack,
                    AudioManager.RINGER_MODE_VIBRATE,
                    NotificationManager.INTERRUPTION_FILTER_ALL
                )
            )
            assertFalse(
                SoundPlaybackPolicy.shouldPlay(
                    pack,
                    AudioManager.RINGER_MODE_SILENT,
                    NotificationManager.INTERRUPTION_FILTER_ALL
                )
            )
            assertFalse(
                SoundPlaybackPolicy.shouldPlay(
                    pack,
                    AudioManager.RINGER_MODE_NORMAL,
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                )
            )
            assertFalse(
                SoundPlaybackPolicy.shouldPlay(
                    pack,
                    AudioManager.RINGER_MODE_NORMAL,
                    NotificationManager.INTERRUPTION_FILTER_NONE
                )
            )
            assertFalse(
                SoundPlaybackPolicy.shouldPlay(
                    pack,
                    AudioManager.RINGER_MODE_NORMAL,
                    NotificationManager.INTERRUPTION_FILTER_ALARMS
                )
            )
        }
    }

    @Test
    fun soundAssetsExistAndNoticeCreditsThemUnderCc0() {
        val root = findProjectRoot()
        val rawDir = File(root, "app/src/main/res/raw")
        val notice = File(root, "NOTICE.md").readText()
        assertTrue(notice.contains("CC0"))

        val expectedFiles = listOf(
            "sound_soft_expand.wav",
            "sound_soft_collapse.wav",
            "sound_glass_expand.wav",
            "sound_glass_collapse.wav",
            "sound_click_expand.wav",
            "sound_click_collapse.wav"
        )
        for (name in expectedFiles) {
            val wav = File(rawDir, name)
            assertTrue("Missing $name in res/raw", wav.isFile && wav.length() > 44L)
            assertTrue("Missing $name attribution in NOTICE.md", notice.contains(name))
        }
    }

    @Test
    fun backupRestoreRoundTripPreservesPerAppRulesAndSoundPack() {
        val original = SmartIslandSettings.Default.copy(
            mutedHapticPackages = setOf("com.alpha.app", "com.beta.app"),
            appMinImportance = mapOf(
                "com.alpha.app" to NotificationManager.IMPORTANCE_HIGH,
                "com.beta.app" to NotificationManager.IMPORTANCE_DEFAULT
            ),
            appCustomHeights = mapOf(
                "com.alpha.app" to 150,
                "com.beta.app" to 240
            ),
            soundPack = SoundPack.ID_GLASS
        )
        val json = original.toBackupJson("8.0.0")
        val restored = settingsFromJson(json)
        assertEquals(original.mutedHapticPackages, restored.mutedHapticPackages)
        assertEquals(original.appMinImportance, restored.appMinImportance)
        assertEquals(original.appCustomHeights, restored.appCustomHeights)
        assertEquals(original.soundPack, restored.soundPack)

        // Malformed / extreme values in manual JSON clamp safely
        val obj = JSONObject(json)
        val sObj = obj.getJSONObject("settings")
        sObj.put("appCustomHeights", JSONObject(mapOf("com.extreme.app" to 999)))
        sObj.put("soundPack", "invalid_pack")
        val sanitized = settingsFromJson(obj.toString())
        assertEquals(
            mapOf("com.extreme.app" to AppsRules.MAX_APP_CARD_HEIGHT_DP),
            sanitized.appCustomHeights
        )
        assertEquals(SoundPack.ID_OFF, sanitized.soundPack)
    }

    @Test
    fun repositoryPersistsAndResetsPerAppRulesAndSoundPack() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SmartIslandSettingsRepository(context)
        repo.setSoundPack(SoundPack.ID_CLICK)
        repo.setAppHapticMuted("com.test.one", true)
        repo.setAppMinImportance("com.test.one", NotificationManager.IMPORTANCE_HIGH)
        repo.setAppCustomHeightDp("com.test.one", 210)
        repo.setAppMinImportance("com.test.keep", NotificationManager.IMPORTANCE_DEFAULT)
        repo.setAppCustomHeightDp("com.test.keep", 140)

        var current = repo.settings.first()
        assertEquals(SoundPack.ID_CLICK, current.soundPack)
        assertTrue("com.test.one" in current.mutedHapticPackages)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, current.appMinImportance["com.test.one"])
        assertEquals(210, current.appCustomHeights["com.test.one"])

        // Clearing one app via resetApps removes its per-app rules without disturbing other packages
        repo.resetApps(listOf("com.test.one"))
        current = repo.settings.first()
        assertFalse("com.test.one" in current.mutedHapticPackages)
        assertNull(current.appMinImportance["com.test.one"])
        assertNull(current.appCustomHeights["com.test.one"])
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, current.appMinImportance["com.test.keep"])
        assertEquals(140, current.appCustomHeights["com.test.keep"])

        // Restore defaults cleanly so test store doesn't affect other tests
        repo.resetApps(listOf("com.test.keep"))
        repo.setSoundPack(SoundPack.ID_OFF)
    }

    @Test
    fun phase4StringsExistAcrossAllFiveLocales() {
        val root = findProjectRoot()
        val locales = listOf("values", "values-es", "values-ja", "values-pt-rBR", "values-zh-rCN")
        val required = listOf(
            "sound_pack_title",
            "sound_pack_desc",
            "sound_pack_off",
            "sound_pack_soft",
            "sound_pack_glass",
            "sound_pack_click",
            "option_app_mute_haptic",
            "option_app_mute_haptic_desc",
            "option_app_min_importance",
            "option_app_min_importance_desc",
            "app_importance_any",
            "app_importance_low",
            "app_importance_default",
            "app_importance_high",
            "option_app_custom_height",
            "option_app_custom_height_desc",
            "option_app_custom_height_auto",
            "option_app_custom_height_dp",
            "apps_tag_haptic_muted",
            "apps_tag_min_importance",
            "apps_tag_custom_height"
        )
        for (locale in locales) {
            val text = File(root, "app/src/main/res/$locale/strings.xml").readText()
            for (key in required) {
                assertTrue(
                    "Missing <string name=\"$key\"> in $locale/strings.xml",
                    text.contains("""name="$key"""")
                )
            }
        }
    }

    private fun findProjectRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "NOTICE.md").isFile && File(dir, "app/src/main/res").isDirectory) return dir
            dir = dir.parentFile ?: return@repeat
        }
        error("Could not locate project root")
    }
}
