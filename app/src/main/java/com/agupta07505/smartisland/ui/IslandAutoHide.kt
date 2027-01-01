/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.AutoHideHold
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.model.TransferState
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

@Composable
internal fun AutoHideEffects(
    expanded: Boolean,
    notifications: List<IslandNotification>,
    selectedIndex: Int,
    settings: SmartIslandSettings,
    ui: IslandInteractionState,
    /** Landscape classic: the cutout's event pulses (or waits in the gap between two pulses). */
    pulseBusy: Boolean,
    holdLayout: Boolean
) {
    // Only a genuinely new card, track/volume change, or user card switch reveals an auto-hidden pill;
    // dropping/expiring a background card while another stays must not pop the pill back out.
    val previousResetKeys = remember { mutableStateOf<List<String>?>(null) }
    val previousSelectedIndex = remember { mutableIntStateOf(selectedIndex) }
    val resetKeys = autoHideResetKeys(notifications)
    LaunchedEffect(resetKeys, selectedIndex) {
        val prevKeys = previousResetKeys.value
        val prevIndex = previousSelectedIndex.intValue
        previousResetKeys.value = resetKeys
        previousSelectedIndex.intValue = selectedIndex
        if (notifications.isEmpty()) return@LaunchedEffect
        val shouldReveal = shouldRevealAutoHiddenPill(prevKeys, resetKeys, prevIndex, selectedIndex)
        if (!shouldReveal) return@LaunchedEffect
        ui.isAutoHidden = false
        ui.touch()
    }

    val somethingRunning = preventsAutoHide(notifications)
    val holding = AutoHideHold.holds(holdLayout, pulseBusy, ui.pillTouchActive || ui.pillOpen.active)
    val heldEndedMs = remember { LongArray(1) }

    LaunchedEffect(expanded, settings.autoHidePill, settings.autoHideTimeoutSeconds, ui.userInteractionTimestamp,
        ui.widgetIslandOpen, somethingRunning, holding) {
        // An open widget island has its own close timer
        if (expanded || ui.widgetIslandOpen || !settings.autoHidePill || somethingRunning) {
            ui.isAutoHidden = false
            return@LaunchedEffect
        }
        if (holding) {
            // A hidden pill stays as it is, its own tap reveals it
            try {
                awaitCancellation()
            } finally {
                heldEndedMs[0] = System.currentTimeMillis()
            }
        }
        delay(AutoHideHold.settleLeftMs(heldEndedMs[0], System.currentTimeMillis()))
        val timeoutMs = (settings.autoHideTimeoutSeconds.coerceAtLeast(1) * 1000L)
        delay(timeoutMs)
        ui.isAutoHidden = true
    }
}

internal fun shouldRevealAutoHiddenPill(
    prevKeys: List<String>?,
    currentKeys: List<String>,
    prevSelectedIndex: Int,
    selectedIndex: Int
): Boolean {
    if (currentKeys.isEmpty()) return false
    if (prevKeys == null) return true
    if (currentKeys.any { it !in prevKeys }) return true
    return selectedIndex != prevSelectedIndex && prevKeys.all { it in currentKeys }
}

internal fun autoHideResetKeys(notifications: List<IslandNotification>): List<String> = notifications.map { n ->
    when (n.mode) {
        IslandMode.Music -> "${n.key}|${n.title}|${n.text}"
        IslandMode.Volume -> "${n.key}|${n.progress}|${n.progressMax}|${n.category}"
        else -> n.key
    }
}

internal fun keepsPillVisible(notifications: List<IslandNotification>): Boolean = notifications.any { n ->
    when (n.mode) {
        IslandMode.Timer, IslandMode.Stopwatch, IslandMode.ScreenRecording, IslandMode.AudioRecording ->
            !n.recordingPaused
        IslandMode.DownloadUpload -> n.transferState == TransferState.ACTIVE
        IslandMode.IncomingCall -> true
        // Playing media stays, a refresh or the next track must not restart the auto-hide
        IslandMode.Music -> n.mediaIsPlaying
        else -> false
    }
}

/** Whether [AutoHideEffects] must keep the pill visible instead of auto-hiding it. */
internal fun preventsAutoHide(notifications: List<IslandNotification>): Boolean =
    keepsPillVisible(notifications) || notifications.any { n ->
        n.mode == IslandMode.Hotspot ||
            n.mode == IslandMode.Flashlight ||
            n.mode == IslandMode.Navigation ||
            n.mode == IslandMode.LiveActivity
    }
