/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.expanded

import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.model.VolumeStates
import com.agupta07505.smartisland.model.VolumeStream
import com.agupta07505.smartisland.ui.MorphSwap
import com.agupta07505.smartisland.ui.morphColor
import com.agupta07505.smartisland.ui.rememberMorphDirection
import com.agupta07505.smartisland.ui.volumeIconFor
import com.agupta07505.smartisland.util.SystemAnimScale
import com.agupta07505.smartisland.util.VolumeStreams
import kotlin.math.abs
import kotlin.math.roundToInt
import com.agupta07505.smartisland.ui.IslandText as Text
import androidx.compose.ui.res.stringResource
import com.agupta07505.smartisland.R

internal val VOLUME_EXPANDED_HEIGHT = 128.dp
private const val VOLUME_EXPANDED_FOLLOW_MS = 180

/**
 * Interactive volume control card for the expanded Smart Island. Follows the card styling of [BatteryExpanded]
 * and [UtilityControls], adapting colors cleanly to dark, OLED, light, and liquid glass themes and scaling motion
 * with [SmartIslandSettings.animationSpeed] and [SystemAnimScale].
 */
@Composable
internal fun VolumeExpanded(
    notification: IslandNotification,
    bottomPadding: Dp,
    settings: SmartIslandSettings
) {
    val context = LocalContext.current
    val palette = LocalIslandPalette.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val animSpeed = settings.animationSpeed(isLandscape)
    val accent = morphColor(cardAccentColor(notification, settings))

    val cardStream = VolumeStates.streamOf(notification)
    var selectedStream by remember(notification.key) { mutableStateOf(cardStream) }
    var minLevel by remember(notification.key) {
        mutableIntStateOf(VolumeStreams.minLevel(context, cardStream))
    }
    LaunchedEffect(cardStream) {
        selectedStream = cardStream
        minLevel = VolumeStreams.minLevel(context, cardStream)
    }

    val initialFraction = VolumeStates.fractionOf(notification)
    val maxSteps = notification.progressMax.coerceAtLeast(1)
    var currentFraction by remember(notification.key) { mutableFloatStateOf(initialFraction) }
    var currentLevel by remember(notification.key) { mutableIntStateOf(notification.progress.coerceIn(0, maxSteps)) }
    var currentMax by remember(notification.key) { mutableIntStateOf(maxSteps) }
    var currentMuted by remember(notification.key) { mutableStateOf(VolumeStates.isMuted(notification)) }
    var dragging by remember { mutableStateOf(false) }

    // Keep state synchronized with incoming card updates when hardware buttons are pressed while expanded.
    LaunchedEffect(notification.progress, notification.progressMax, notification.category) {
        if (!dragging && selectedStream == cardStream) {
            currentFraction = VolumeStates.fractionOf(notification)
            currentMax = notification.progressMax.coerceAtLeast(1)
            currentLevel = notification.progress.coerceIn(0, currentMax)
            currentMuted = VolumeStates.isMuted(notification)
        }
    }

    fun refreshFromAudio(stream: VolumeStream) {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val snap = VolumeStreams.snapshot(am, VolumeStreams.toAndroidStream(stream)) ?: return
        val muted = snap.muted || (snap.level <= 0 && snap.min == 0)
        minLevel = snap.min
        currentMax = snap.max.coerceAtLeast(1)
        currentLevel = if (muted) 0 else snap.level.coerceIn(0, currentMax)
        currentMuted = muted
        currentFraction = VolumeStates.fraction(currentLevel, currentMax, muted)
    }

    val percent = VolumeStates.levelPercent(currentLevel, currentMax, currentMuted)
    val morphDirection = rememberMorphDirection(notification.category)
    val fillSpec = if (dragging || SystemAnimScale.animationsOff()) {
        snap<Float>()
    } else {
        tween(
            durationMillis = animSpeed.durationMs(VOLUME_EXPANDED_FOLLOW_MS),
            easing = FastOutSlowInEasing
        )
    }
    val shownFraction by animateFloatAsState(
        targetValue = currentFraction.coerceIn(0f, 1f),
        animationSpec = fillSpec,
        label = "ExpandedVolumeFill"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = VOLUME_EXPANDED_HEIGHT)
            .padding(start = 18.dp, top = 12.dp, end = 18.dp, bottom = bottomPadding.coerceAtLeast(12.dp)),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (currentMuted) 0.14f else 0.22f))
                    .border(1.5.dp, accent.copy(alpha = 0.45f), CircleShape)
                    .clickable {
                        VolumeStreams.toggleMute(context, selectedStream)
                        refreshFromAudio(selectedStream)
                    },
                contentAlignment = Alignment.Center
            ) {
                MorphSwap(
                    target = volumeIconFor(percent, currentMuted),
                    direction = morphDirection
                ) { icon ->
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(R.string.cd_toggle_mute),
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedStream.expandedTitle,
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = if (currentMuted) stringResource(R.string.volume_muted) else "$currentLevel / $currentMax",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }

            MorphSwap(
                target = "$percent%",
                direction = morphDirection
            ) { label ->
                Text(
                    text = label,
                    color = accent,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VolumeStepButton(
                icon = Icons.Rounded.Remove,
                description = stringResource(R.string.cd_volume_down),
                palette = palette
            ) {
                val lowerBound = minLevel.coerceIn(0, currentMax)
                val target = (currentLevel - 1).coerceAtLeast(lowerBound)
                if (target != currentLevel) {
                    VolumeStreams.setStreamLevel(context, selectedStream, target)
                    currentLevel = target
                    currentMuted = target == 0
                    currentFraction = VolumeStates.fraction(target, currentMax, currentMuted)
                }
                refreshFromAudio(selectedStream)
            }

            VolumeDragBar(
                fraction = shownFraction,
                accent = accent,
                palette = palette,
                modifier = Modifier.weight(1f),
                onDraggingChanged = { dragging = it },
                onScrub = { fraction ->
                    val lowerBound = minLevel.coerceIn(0, currentMax)
                    val target = (fraction * currentMax).roundToInt().coerceIn(lowerBound, currentMax)
                    currentFraction = if (lowerBound > 0) {
                        fraction.coerceIn(lowerBound.toFloat() / currentMax, 1f)
                    } else {
                        fraction
                    }
                    if (target != currentLevel || (target > 0 && currentMuted)) {
                        VolumeStreams.setStreamLevel(context, selectedStream, target)
                        currentLevel = target
                        currentMuted = target == 0
                    }
                },
                onScrubFinished = {
                    refreshFromAudio(selectedStream)
                }
            )

            VolumeStepButton(
                icon = Icons.Rounded.Add,
                description = stringResource(R.string.cd_volume_up),
                palette = palette
            ) {
                val target = (currentLevel + 1).coerceAtMost(currentMax)
                VolumeStreams.setStreamLevel(context, selectedStream, target)
                currentLevel = target
                currentMuted = false
                currentFraction = VolumeStates.fraction(target, currentMax, false)
                refreshFromAudio(selectedStream)
            }
        }

        Spacer(Modifier.height(0.dp))
    }
}

@Composable
private fun VolumeStepButton(
    icon: ImageVector,
    description: String,
    palette: IslandPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(palette.tint(0.16f))
            .border(1.dp, palette.tint(0.28f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = palette.text,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun VolumeDragBar(
    fraction: Float,
    accent: Color,
    palette: IslandPalette,
    modifier: Modifier = Modifier,
    onDraggingChanged: (Boolean) -> Unit,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit
) {
    var widthPx by remember { mutableIntStateOf(0) }
    val currentDragChanged by rememberUpdatedState(onDraggingChanged)
    val currentScrub by rememberUpdatedState(onScrub)
    val currentFinish by rememberUpdatedState(onScrubFinished)

    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.tint(0.14f))
            .border(1.dp, palette.tint(0.20f), RoundedCornerShape(14.dp))
            .onSizeChanged { widthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var total = Offset.Zero
                    var owned = false
                    fun fractionAt(x: Float): Float =
                        if (widthPx > 0) (x / widthPx).coerceIn(0f, 1f) else fraction
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed && !owned) break
                        if (!change.pressed) {
                            if (!owned) {
                                currentScrub(fractionAt(down.position.x))
                                currentFinish()
                                change.consume()
                            } else {
                                currentFinish()
                            }
                            break
                        }
                        total += change.position - change.previousPosition
                        if (!owned && total.getDistance() > viewConfiguration.touchSlop) {
                            if (abs(total.x) >= abs(total.y)) {
                                owned = true
                                currentDragChanged(true)
                            } else {
                                break
                            }
                        }
                        if (owned) {
                            change.consume()
                            currentScrub(fractionAt(change.position.x))
                        }
                    }
                    currentDragChanged(false)
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.85f))
        )
    }
}
