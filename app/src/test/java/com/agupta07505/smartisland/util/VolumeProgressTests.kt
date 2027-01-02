/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.media.AudioManager
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.CollapsedPulse
import com.agupta07505.smartisland.model.IslandEvent
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.model.IslandPriority
import com.agupta07505.smartisland.model.IslandTimings
import com.agupta07505.smartisland.model.PulsePeak
import com.agupta07505.smartisland.model.VolumeDirection
import com.agupta07505.smartisland.model.VolumeStates
import com.agupta07505.smartisland.model.VolumeStream
import com.agupta07505.smartisland.ui.CollapsedPulseDriver
import com.agupta07505.smartisland.ui.autoHideResetKeys
import com.agupta07505.smartisland.ui.expanded.liveCardTextDoesNotChangeHeight
import com.agupta07505.smartisland.ui.expanded.notificationHeightSignature
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeProgressTests {

    private fun volumeCard(
        level: Int = 9,
        max: Int = 15,
        stream: VolumeStream = VolumeStream.Music,
        direction: VolumeDirection = VolumeDirection.Up,
        previousPercent: Int? = 53,
        muted: Boolean = false,
        timeMillis: Long = 1_000L
    ): IslandNotification = IslandNotification(
        key = VolumeEventTracker.KEY_VOLUME,
        packageName = "com.android.systemui",
        appName = "System",
        title = stream.pulseTitle,
        text = "${VolumeStates.levelPercent(level, max, muted)}%",
        category = VolumeStates.encodeCategory(stream, direction, previousPercent, muted),
        progress = if (muted) 0 else level,
        progressMax = max,
        mode = IslandMode.Volume,
        timeMillis = timeMillis
    )

    @Test
    fun volumeEventMappingAndDefaults() {
        val card = volumeCard()
        assertEquals(IslandEvent.VOLUME, IslandEvent.forNotification(card))
        assertFalse(SmartIslandSettings.Default.isEventAutoExpand(IslandEvent.VOLUME.id))
        assertTrue(SmartIslandSettings.Default.isEventEnabled(IslandEvent.VOLUME.id))
        assertFalse(IslandPriority.isLive(IslandMode.Volume))
        assertTrue(NotificationCooldownManager.isExemptMode(IslandMode.Volume))
    }

    @Test
    fun volumeStatesEncodingFractionAndTiers() {
        val encoded = VolumeStates.encodeCategory(
            stream = VolumeStream.Ring,
            direction = VolumeDirection.Down,
            previousPercent = 80,
            muted = false
        )
        val parsed = VolumeStates.parseCategory(encoded)
        assertNotNull(parsed)
        assertEquals(VolumeStream.Ring, parsed!!.stream)
        assertEquals(VolumeDirection.Down, parsed.direction)
        assertEquals(80, parsed.previousPercent)
        assertFalse(parsed.muted)

        assertEquals(0, VolumeStates.glyphTier(0, muted = false))
        assertEquals(0, VolumeStates.glyphTier(50, muted = true))
        assertEquals(1, VolumeStates.glyphTier(20, muted = false))
        assertEquals(2, VolumeStates.glyphTier(50, muted = false))
        assertEquals(3, VolumeStates.glyphTier(90, muted = false))

        val mutedCard = volumeCard(level = 5, max = 15, direction = VolumeDirection.Muted, muted = true)
        assertEquals(0, VolumeStates.percentOf(mutedCard))
        assertEquals(0f, VolumeStates.fractionOf(mutedCard), 0.0001f)
        assertTrue(VolumeStates.isMuted(mutedCard))
    }

    @Test
    fun pulsePeakMatchesOtherProgressEvents() {
        assertTrue(PulsePeak.hasProgressLine(IslandEvent.VOLUME))

        val audible = volumeCard(level = 10, max = 15, stream = VolumeStream.Music, direction = VolumeDirection.Up)
        val audiblePeak = PulsePeak.of(audible, nowMs = 1_000L)
        assertEquals("Volume", audiblePeak.title)
        assertEquals("67%", audiblePeak.value)
        assertEquals(PulsePeak.ValueKind.Text, audiblePeak.valueKind)
        assertEquals(10f / 15f, audiblePeak.progress!!, 0.0001f)
        assertTrue(PulsePeak.drawsLine(audible, nowMs = 1_000L))
        assertTrue(PulsePeak.hidesGlyphRing(audible, nowMs = 1_000L))

        val muted = volumeCard(level = 0, max = 15, stream = VolumeStream.Music, direction = VolumeDirection.Muted, muted = true)
        val mutedPeak = PulsePeak.of(muted, nowMs = 1_000L)
        assertEquals("0%", mutedPeak.value)
        assertEquals(0f, mutedPeak.progress!!, 0.0001f)
    }

    @Test
    fun collapsedPulseRefreshesInPlaceAcrossVolumeSteps() {
        val up1 = volumeCard(level = 7, max = 15, direction = VolumeDirection.Up, previousPercent = 40, timeMillis = 1_000L)
        val up2 = volumeCard(level = 8, max = 15, direction = VolumeDirection.Up, previousPercent = 47, timeMillis = 1_200L)
        val down = volumeCard(level = 7, max = 15, direction = VolumeDirection.Down, previousPercent = 53, timeMillis = 1_400L)

        assertTrue(CollapsedPulse.flipsInPlace(up1))
        val entry = CollapsedPulse.entryOf(up1)
        assertEquals(CollapsedPulse.Kind.Quick, entry.kind)
        assertEquals(IslandTimings.VOLUME_CARD_MS, entry.holdMs)

        var now = 1_000L
        val driver = CollapsedPulseDriver(TestScope().backgroundScope, nowMs = { now })

        driver.cardsChanged(raw = listOf(up1), visible = listOf(up1), canPulse = true, hold = { false }, openId = null)
        assertEquals(VolumeEventTracker.KEY_VOLUME, driver.state.value.pulsing?.id)
        val firstEnd = driver.state.value.pulseEndsAtMs

        now = 1_200L
        driver.cardsChanged(raw = listOf(up2), visible = listOf(up2), canPulse = true, hold = { false }, openId = null)
        assertEquals(VolumeEventTracker.KEY_VOLUME, driver.state.value.pulsing?.id)
        assertTrue(driver.state.value.pulseEndsAtMs > firstEnd)

        now = 1_400L
        driver.cardsChanged(raw = listOf(down), visible = listOf(down), canPulse = true, hold = { false }, openId = null)
        assertEquals(VolumeEventTracker.KEY_VOLUME, driver.state.value.pulsing?.id)
        assertTrue(driver.state.value.queue.isEmpty())
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun autoHideAndExpandedHeightStayStableAcrossVolumeSteps() {
        val first = volumeCard(level = 6, max = 15, timeMillis = 100L)
        val second = volumeCard(level = 7, max = 15, timeMillis = 200L)

        assertNotEquals(autoHideResetKeys(listOf(first)), autoHideResetKeys(listOf(second)))
        assertTrue(liveCardTextDoesNotChangeHeight(IslandMode.Volume))
        assertEquals(notificationHeightSignature(first), notificationHeightSignature(second))
    }

    @Test
    fun volumeTrackerSuppressesBaselineBurstsAndDetectsDirection() {
        val tracker = VolumeEventTracker()
        tracker.captureBaseline(
            listOf(
                VolumeSnapshot(AudioManager.STREAM_MUSIC, level = 5, min = 0, max = 15, muted = false),
                VolumeSnapshot(AudioManager.STREAM_RING, level = 4, min = 0, max = 7, muted = false),
                VolumeSnapshot(AudioManager.STREAM_NOTIFICATION, level = 4, min = 0, max = 7, muted = false),
                VolumeSnapshot(AudioManager.STREAM_SYSTEM, level = 4, min = 0, max = 7, muted = false)
            )
        )

        // Unchanged snapshot at startup / idle produces nothing.
        assertNull(
            tracker.onSnapshot(
                VolumeSnapshot(AudioManager.STREAM_MUSIC, level = 5, min = 0, max = 15, muted = false),
                nowMs = 1_000L
            )
        )

        // Volume up step emits Up card with progress & previous percentage.
        val steppedUp = tracker.onSnapshot(
            VolumeSnapshot(AudioManager.STREAM_MUSIC, level = 6, min = 0, max = 15, muted = false),
            nowMs = 1_100L
        )
        assertNotNull(steppedUp)
        assertEquals(6, steppedUp!!.progress)
        assertEquals(15, steppedUp.progressMax)
        assertEquals(VolumeDirection.Up, VolumeStates.directionOfCard(steppedUp))
        assertEquals(33, VolumeStates.parseCategory(steppedUp.category)!!.previousPercent)

        // Paired STREAM_SYSTEM within burst window is suppressed.
        assertNull(
            tracker.onSnapshot(
                VolumeSnapshot(AudioManager.STREAM_SYSTEM, level = 5, min = 0, max = 7, muted = false),
                nowMs = 1_150L
            )
        )

        // Ring change emits Ring card and suppresses immediate paired Notification broadcast.
        val ringChanged = tracker.onSnapshot(
            VolumeSnapshot(AudioManager.STREAM_RING, level = 5, min = 0, max = 7, muted = false),
            nowMs = 2_000L
        )
        assertNotNull(ringChanged)
        assertEquals(VolumeStream.Ring, VolumeStates.streamOf(ringChanged!!))
        assertNull(
            tracker.onSnapshot(
                VolumeSnapshot(AudioManager.STREAM_NOTIFICATION, level = 5, min = 0, max = 7, muted = false),
                nowMs = 2_050L
            )
        )

        // Volume down to 0 / muted emits Muted with 0 progress.
        val muted = tracker.onSnapshot(
            VolumeSnapshot(AudioManager.STREAM_MUSIC, level = 0, min = 0, max = 15, muted = true),
            nowMs = 3_000L
        )
        assertNotNull(muted)
        assertEquals(VolumeDirection.Muted, VolumeStates.directionOfCard(muted!!))
        assertEquals("0%", muted.text)

        // Edge key press at max emits explicit direction even if level stayed unchanged.
        tracker.noteKeyPressed(VolumeDirection.Up, nowMs = 4_000L)
        assertTrue(tracker.shouldFallbackEmitKeyEdge(nowMs = 4_085L))
        val explicitDir = tracker.consumePendingDirection(nowMs = 4_085L)
        val atMax = tracker.onSnapshot(
            VolumeSnapshot(AudioManager.STREAM_MUSIC, level = 15, min = 0, max = 15, muted = false),
            nowMs = 4_085L
        )!!
        assertEquals(VolumeDirection.Up, VolumeStates.directionOfCard(atMax))
        val clamped = tracker.onSnapshot(
            VolumeSnapshot(AudioManager.STREAM_MUSIC, level = 15, min = 0, max = 15, muted = false),
            nowMs = 4_200L,
            forceEmit = true,
            explicitDirection = VolumeDirection.Up
        )
        assertNotNull(clamped)
        assertEquals(15, clamped!!.progress)
        assertEquals(VolumeDirection.Up, explicitDir ?: VolumeStates.directionOfCard(clamped))
    }

    @Test
    fun volumeColorDefaultsAndOverridesWork() {
        val card = volumeCard()
        val base = SmartIslandSettings.Default
        assertEquals(0xFF38BDF8L, base.volumeColor)

        val customColor = 0xFFFF5500L
        val customized = base.copy(eventColors = mapOf(IslandEvent.VOLUME.id to customColor))
        val perCard = customized.forCard(card)
        assertEquals(customColor, perCard.volumeColor)
        assertEquals(customColor, perCard.cardEventColor)
    }

    @Test
    fun recentKeyPressWindowTracksHardwareVolumePresses() {
        val tracker = VolumeEventTracker()
        tracker.captureBaseline(listOf(VolumeSnapshot(AudioManager.STREAM_MUSIC, 5, 0, 15, false)))
        assertFalse(tracker.hasRecentKeyPress(1_000L))
        tracker.noteKeyPressed(VolumeDirection.Up, nowMs = 1_000L)
        assertTrue(tracker.hasRecentKeyPress(1_500L))
        assertFalse(tracker.hasRecentKeyPress(3_000L))
    }
}
