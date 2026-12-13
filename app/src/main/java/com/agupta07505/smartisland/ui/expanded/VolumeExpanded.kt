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
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.di.SmartIslandRepositories
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.model.VolumeRingerMode
import com.agupta07505.smartisland.model.VolumeStates
import com.agupta07505.smartisland.model.VolumeStream
import com.agupta07505.smartisland.ui.MorphSwap
import com.agupta07505.smartisland.ui.morphColor
import com.agupta07505.smartisland.ui.rememberMorphDirection
import com.agupta07505.smartisland.ui.ringerIconFor
import com.agupta07505.smartisland.ui.ringerTintFor
import com.agupta07505.smartisland.ui.volumeIconFor
import com.agupta07505.smartisland.util.HapticKind
import com.agupta07505.smartisland.util.HapticStrength
import com.agupta07505.smartisland.util.IslandHaptics
import com.agupta07505.smartisland.util.SystemAnimScale
import com.agupta07505.smartisland.util.VolumeActionOutcome
import com.agupta07505.smartisland.util.VolumeRingerSync
import com.agupta07505.smartisland.util.VolumeStreams
import kotlin.math.abs
import kotlin.math.roundToInt
import com.agupta07505.smartisland.ui.IslandText as Text

internal val VOLUME_EXPANDED_HEIGHT = 158.dp
private const val VOLUME_EXPANDED_FOLLOW_MS = 180

/**
 * Interactive volume control card for the expanded Smart Island. Reuses the motion, colors, and
 * circular indicator language across stream progress, separate ringer-mode control (Ring / Vibrate / Silent),
 * and DND policy access prompts when Android blocks ring-mute / silent transitions.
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
    LaunchedEffect(cardStream) {
        selectedStream = cardStream
    }

    val initialFraction = VolumeStates.fractionOf(notification)
    val maxSteps = notification.progressMax.coerceAtLeast(1)
    var currentFraction by remember(notification.key) { mutableFloatStateOf(initialFraction) }
    var currentLevel by remember(notification.key) { mutableIntStateOf(notification.progress.coerceIn(0, maxSteps)) }
    var currentMax by remember(notification.key) { mutableIntStateOf(maxSteps) }
    var currentMuted by remember(notification.key) { mutableStateOf(VolumeStates.isMuted(notification)) }
    var dragging by remember { mutableStateOf(false) }

    val ringerVersion by VolumeRingerSync.ringerVersion.collectAsState()
    val sharedDndPrompt by VolumeRingerSync.dndPromptNeeded.collectAsState()
    var ringerMode by remember(notification.key) {
        mutableStateOf(VolumeStreams.readRingerMode(context))
    }
    var showDndPrompt by remember(notification.key) { mutableStateOf(sharedDndPrompt) }

    LaunchedEffect(sharedDndPrompt) {
        showDndPrompt = sharedDndPrompt
    }

    LaunchedEffect(notification.progress, notification.progressMax, notification.category, ringerVersion) {
        if (!dragging && selectedStream == cardStream) {
            currentFraction = VolumeStates.fractionOf(notification)
            currentMax = notification.progressMax.coerceAtLeast(1)
            currentLevel = notification.progress.coerceIn(0, currentMax)
            currentMuted = VolumeStates.isMuted(notification)
        }
        ringerMode = VolumeStreams.readRingerMode(context)
    }

    fun resetCardTimer() {
        SmartIslandRepositories.notificationRepository(context).resetTimer()
    }

    fun refreshFromAudio(stream: VolumeStream) {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val snap = VolumeStreams.snapshot(am, VolumeStreams.toAndroidStream(stream)) ?: return
        val muted = snap.muted || (snap.level <= 0 && snap.min == 0)
        currentMax = snap.max.coerceAtLeast(1)
        currentLevel = if (muted) 0 else snap.level.coerceIn(0, currentMax)
        currentMuted = muted
        currentFraction = VolumeStates.fraction(currentLevel, currentMax, muted)
        ringerMode = VolumeStreams.readRingerMode(am)
    }

    fun handleOutcome(outcome: VolumeActionOutcome) {
        when (outcome) {
            VolumeActionOutcome.Applied -> showDndPrompt = false
            is VolumeActionOutcome.DndAccessRequired -> showDndPrompt = true
            VolumeActionOutcome.Unavailable -> Unit
        }
    }

    fun applyRingerMode(target: VolumeRingerMode) {
        resetCardTimer()
        IslandHaptics.play(context, HapticStrength.fromId(settings.hapticStrength), HapticKind.Swipe)
        val outcome = VolumeStreams.setRingerMode(context, target)
        handleOutcome(outcome)
        ringerMode = VolumeStreams.readRingerMode(context)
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
    val ringerTint = morphColor(ringerTintFor(ringerMode, accent))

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
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (currentMuted) 0.14f else 0.22f))
                    .border(1.5.dp, accent.copy(alpha = 0.45f), CircleShape)
                    .clickable {
                        resetCardTimer()
                        val outcome = VolumeStreams.toggleMute(context, selectedStream)
                        handleOutcome(outcome)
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
                        contentDescription = stringResource(R.string.vol_cd_toggle_mute),
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(VolumeStreams.expandedTitleRes(selectedStream)),
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (currentMuted) stringResource(R.string.vol_state_muted) else "$currentLevel / $currentMax",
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
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }

            // Visually separate circular indicator for system ringer mode (distinct from media mute).
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ringerTint.copy(alpha = if (ringerMode == VolumeRingerMode.Silent) 0.14f else 0.22f))
                    .border(1.5.dp, ringerTint.copy(alpha = 0.48f), CircleShape)
                    .clickable { applyRingerMode(ringerMode.next()) },
                contentAlignment = Alignment.Center
            ) {
                MorphSwap(
                    target = ringerMode,
                    direction = 1
                ) { shown ->
                    Icon(
                        imageVector = ringerIconFor(shown),
                        contentDescription = stringResource(
                            R.string.vol_ringer_cd_cycle,
                            stringResource(VolumeStreams.ringerLabelRes(shown))
                        ),
                        tint = ringerTint,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VolumeStepButton(
                icon = Icons.Rounded.Remove,
                description = stringResource(R.string.vol_cd_down),
                palette = palette
            ) {
                resetCardTimer()
                val target = (currentLevel - 1).coerceAtLeast(0)
                val outcome = VolumeStreams.setStreamLevel(context, selectedStream, target)
                handleOutcome(outcome)
                refreshFromAudio(selectedStream)
            }

            VolumeDragBar(
                fraction = shownFraction,
                accent = accent,
                palette = palette,
                modifier = Modifier.weight(1f),
                onDraggingChanged = { dragging = it },
                onScrub = { fraction ->
                    resetCardTimer()
                    val target = (fraction * currentMax).roundToInt().coerceIn(0, currentMax)
                    val outcome = VolumeStreams.setStreamLevel(context, selectedStream, target)
                    handleOutcome(outcome)
                    if (outcome is VolumeActionOutcome.Applied) {
                        currentFraction = fraction
                        currentLevel = target
                        currentMuted = target == 0
                    } else {
                        refreshFromAudio(selectedStream)
                    }
                },
                onScrubFinished = {
                    refreshFromAudio(selectedStream)
                }
            )

            VolumeStepButton(
                icon = Icons.Rounded.Add,
                description = stringResource(R.string.vol_cd_up),
                palette = palette
            ) {
                resetCardTimer()
                val target = (currentLevel + 1).coerceAtMost(currentMax)
                val outcome = VolumeStreams.setStreamLevel(context, selectedStream, target)
                handleOutcome(outcome)
                refreshFromAudio(selectedStream)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VolumeRingerMode.entries.forEach { mode ->
                val selected = ringerMode == mode
                val chipTint = morphColor(ringerTintFor(mode, accent))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) chipTint.copy(alpha = 0.24f)
                            else palette.tint(0.10f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) chipTint.copy(alpha = 0.55f) else palette.tint(0.18f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { applyRingerMode(mode) },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = ringerIconFor(mode),
                            contentDescription = null,
                            tint = if (selected) chipTint else palette.textMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(VolumeStreams.ringerLabelRes(mode)),
                            color = if (selected) chipTint else palette.textMuted,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = showDndPrompt) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .clickable { VolumeStreams.openNotificationPolicySettings(context) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = stringResource(R.string.vol_dnd_permission_title),
                    color = palette.text,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.vol_dnd_permission_action),
                    color = Color(0xFFEF4444),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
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
