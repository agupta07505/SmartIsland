/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.VolumeRingerMode
import com.agupta07505.smartisland.model.VolumeStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VolumeControlsRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val audioManager get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before
    fun setUp() {
        VolumeRingerSync.markDndRequired(false)
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)
    }

    @Test
    fun mediaZeroDoesNotPretendRingerModeIsSilent() {
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        VolumeStreams.setStreamLevel(context, VolumeStream.Music, 0)
        assertEquals(VolumeRingerMode.Normal, VolumeStreams.readRingerMode(context))
    }

    @Test
    fun ringMuteAndSilentRefuseSilentFailureWithoutDndAccessAndSucceedWhenGranted() {
        // Without DND policy access: ring=0, ring mute, and Silent mode report DndAccessRequired.
        val ringZeroOutcome = VolumeStreams.setStreamLevel(context, VolumeStream.Ring, 0)
        assertTrue(ringZeroOutcome is VolumeActionOutcome.DndAccessRequired)
        assertTrue(VolumeRingerSync.dndPromptNeeded.value)

        VolumeRingerSync.markDndRequired(false)
        val ringMuteOutcome = VolumeStreams.toggleMute(context, VolumeStream.Ring)
        assertTrue(ringMuteOutcome is VolumeActionOutcome.DndAccessRequired)
        assertTrue(VolumeRingerSync.dndPromptNeeded.value)

        VolumeRingerSync.markDndRequired(false)
        val silentDenied = VolumeStreams.setRingerMode(context, VolumeRingerMode.Silent)
        assertTrue(silentDenied is VolumeActionOutcome.DndAccessRequired)
        assertEquals(VolumeRingerMode.Normal, VolumeStreams.readRingerMode(context))
        assertTrue(VolumeRingerSync.dndPromptNeeded.value)

        // Vibrate does not require Silent DND policy access.
        assertEquals(VolumeActionOutcome.Applied, VolumeStreams.setRingerMode(context, VolumeRingerMode.Vibrate))
        assertEquals(VolumeRingerMode.Vibrate, VolumeStreams.readRingerMode(context))
        assertFalse(VolumeRingerSync.dndPromptNeeded.value)

        // Granting DND access unblocks Silent <-> Normal transitions cleanly.
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        assertEquals(VolumeActionOutcome.Applied, VolumeStreams.setRingerMode(context, VolumeRingerMode.Silent))
        assertEquals(VolumeRingerMode.Silent, VolumeStreams.readRingerMode(context))
        assertFalse(VolumeRingerSync.dndPromptNeeded.value)

        assertEquals(VolumeActionOutcome.Applied, VolumeStreams.setRingerMode(context, VolumeRingerMode.Normal))
        assertEquals(VolumeRingerMode.Normal, VolumeStreams.readRingerMode(context))
    }

    @Test
    fun replaceSystemVolumePanelDefaultsOffAndRoundTripsJson() {
        assertFalse(SmartIslandSettings.Default.replaceSystemVolumePanel)
        val enabled = SmartIslandSettings.Default.copy(replaceSystemVolumePanel = true)
        assertTrue(SmartIslandSettings.fromJson(enabled.toJson()).replaceSystemVolumePanel)
    }

    @Test
    fun allPhase2VolumeStringsExistInAllFiveLocales() {
        val locales = listOf("values", "values-es", "values-ja", "values-pt-rBR", "values-zh-rCN")
        val required = listOf(
            "vol_stream_music_pulse",
            "vol_stream_music_expanded",
            "vol_stream_ring_pulse",
            "vol_stream_ring_expanded",
            "vol_stream_call_pulse",
            "vol_stream_call_expanded",
            "vol_stream_alarm_pulse",
            "vol_stream_alarm_expanded",
            "vol_stream_notification_pulse",
            "vol_stream_notification_expanded",
            "vol_stream_system_pulse",
            "vol_stream_system_expanded",
            "vol_state_muted",
            "vol_cd_glyph",
            "vol_cd_toggle_mute",
            "vol_cd_down",
            "vol_cd_up",
            "vol_ringer_normal",
            "vol_ringer_vibrate",
            "vol_ringer_silent",
            "vol_ringer_cd_cycle",
            "vol_dnd_permission_title",
            "vol_dnd_permission_action",
            "vol_mute_rejected_notice",
            "toggle_replace_volume_panel_title",
            "toggle_replace_volume_panel_desc",
            "toggle_replace_volume_panel_dnd_note"
        )
        for (locale in locales) {
            val xml = File("src/main/res/$locale/strings.xml").readText()
            for (key in required) {
                assertTrue("Missing $key in $locale/strings.xml", xml.contains("name=\"$key\""))
            }
        }
    }
}
