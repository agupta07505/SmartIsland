/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.model.EdgePillTuning
import com.agupta07505.smartisland.ui.SliderSettingItem
import com.agupta07505.smartisland.ui.components.AppSwitchRow
import com.agupta07505.smartisland.ui.components.CollapsibleCard
import com.agupta07505.smartisland.ui.components.InfoDescriptionButton
import com.agupta07505.smartisland.ui.components.SegmentedOptionBar
import com.agupta07505.smartisland.util.CameraCutoutDetector
import com.agupta07505.smartisland.util.EdgePillFitReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun EdgePillCard(
    edgeTuningState: MutableState<EdgePillTuning>,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    context: Context,
    landscapeHeightDp: Float
) {
    var edgeTuning by edgeTuningState
    val save = { scope.launch { repository.setEdgePill(edgeTuning) }; Unit }
    val lookTag = stringResource(
        if (edgeTuning.flatEdge) R.string.land_edge_flat_short else R.string.land_edge_rounded_short
    )
    val summary = stringResource(
        R.string.land_edge_pill_summary,
        edgeTuning.widthDp.toInt(),
        edgeTuning.heightDp.toInt(),
        lookTag
    )

    CollapsibleCard(
        title = stringResource(R.string.land_edge_pill_title),
        stateKey = "land_edge_pill",
        summary = summary,
        icon = Icons.Rounded.FitScreen,
        initiallyExpanded = false
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CollapsibleCard(
                title = stringResource(R.string.land_size_look_title),
                stateKey = "land_edge_size_look",
                initiallyExpanded = true,
                framed = false
            ) {
                EdgePillSizeAndLookGroup(
                    edgeTuningState = edgeTuningState,
                    settings = settings,
                    repository = repository,
                    scope = scope,
                    context = context,
                    save = save
                )
            }

            GroupDivider()

            CollapsibleCard(
                title = stringResource(R.string.land_edge_pos_bubble_title),
                stateKey = "land_edge_pos_bubble",
                initiallyExpanded = false,
                framed = false
            ) {
                EdgePillPositionAndBubbleGroup(
                    edgeTuningState = edgeTuningState,
                    repository = repository,
                    scope = scope,
                    save = save
                )
            }

            GroupDivider()

            CollapsibleCard(
                title = stringResource(R.string.cutout_style_title),
                stateKey = "land_edge_camera",
                initiallyExpanded = false,
                framed = false
            ) {
                EdgePillCameraGroup(
                    edgeTuningState = edgeTuningState,
                    settings = settings,
                    repository = repository,
                    scope = scope,
                    context = context,
                    landscapeHeightDp = landscapeHeightDp,
                    save = save
                )
            }

            GroupDivider()

            OutlinedButton(
                onClick = {
                    edgeTuning = EdgePillTuning()
                    scope.launch { repository.setEdgePill(edgeTuning) }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.land_edge_reset))
            }
        }
    }
}

@Composable
private fun EdgePillSizeAndLookGroup(
    edgeTuningState: MutableState<EdgePillTuning>,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    context: Context,
    save: () -> Unit
) {
    val t = EdgePillTuning
    var edgeTuning by edgeTuningState
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SliderSettingItem(
            label = stringResource(R.string.land_width_label),
            value = edgeTuning.widthDp,
            range = t.WIDTH,
            onValueChange = { edgeTuning = edgeTuning.copy(widthDp = it) },
            onValueChangeFinished = save
        )
        SliderSettingItem(
            label = stringResource(R.string.land_height_label),
            value = edgeTuning.heightDp,
            range = t.HEIGHT,
            onValueChange = { edgeTuning = edgeTuning.copy(heightDp = it) },
            onValueChangeFinished = save
        )
        AppSwitchRow(
            title = stringResource(R.string.content_pill_same_title),
            subtitle = stringResource(R.string.edge_content_pill_same_desc),
            checked = edgeTuning.contentSameSize,
            onCheckedChange = {
                edgeTuning = edgeTuning.copy(contentSameSize = it)
                scope.launch { repository.setEdgePill(edgeTuning) }
            },
            contentPadding = PaddingValues(vertical = 2.dp)
        )
        if (!edgeTuning.contentSameSize) {
            SliderSettingItem(
                label = stringResource(R.string.slider_content_pill_width),
                value = edgeTuning.contentPercent,
                range = t.CONTENT_PERCENT,
                suffix = "%",
                step = 5f,
                onValueChange = { edgeTuning = edgeTuning.copy(contentPercent = it) },
                onValueChangeFinished = save
            )
        }
        SliderSettingItem(
            label = stringResource(R.string.slider_corner_radius),
            value = edgeTuning.cornerRadiusDp,
            range = t.RADIUS,
            onValueChange = { edgeTuning = edgeTuning.copy(cornerRadiusDp = it) },
            onValueChangeFinished = save
        )
        AppSwitchRow(
            title = stringResource(R.string.land_edge_flat_edge_title),
            subtitle = stringResource(R.string.land_edge_flat_edge_desc),
            checked = edgeTuning.flatEdge,
            onCheckedChange = { toFlat ->
                val now = edgeTuning
                val firstVisit = if (now.cameraManual) null else
                    EdgePillFitReader.fitted(context, now.copy(flatEdge = toFlat), settings)
                scope.launch { edgeTuning = repository.switchEdgeLook(now, toFlat, firstVisit) }
            },
            contentPadding = PaddingValues(vertical = 2.dp)
        )
        SliderSettingItem(
            label = stringResource(R.string.land_opacity_label),
            value = edgeTuning.opacity * 100f,
            range = (t.OPACITY.start * 100f)..(t.OPACITY.endInclusive * 100f),
            suffix = "%",
            step = 5f,
            onValueChange = { edgeTuning = edgeTuning.copy(opacity = it / 100f) },
            onValueChangeFinished = save
        )
    }
}

@Composable
private fun EdgePillPositionAndBubbleGroup(
    edgeTuningState: MutableState<EdgePillTuning>,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    save: () -> Unit
) {
    val t = EdgePillTuning
    var edgeTuning by edgeTuningState
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!edgeTuning.flatEdge) {
            SliderSettingItem(
                label = stringResource(R.string.landscape_edge_inset_title),
                value = edgeTuning.xOffsetDp,
                range = t.X_OFFSET,
                onValueChange = { edgeTuning = edgeTuning.copy(xOffsetDp = it) },
                onValueChangeFinished = save
            )
        }
        SliderSettingItem(
            label = stringResource(
                if (edgeTuning.flatEdge) R.string.land_edge_y_center else R.string.land_edge_y_camera
            ),
            value = edgeTuning.yOffsetDp,
            range = t.Y_OFFSET,
            onValueChange = { edgeTuning = edgeTuning.copy(yOffsetDp = it) },
            onValueChangeFinished = save
        )

        GroupDivider()

        val bubblePositionTitle = stringResource(R.string.land_edge_bubble_pos_title)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = bubblePositionTitle,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            InfoDescriptionButton(
                title = bubblePositionTitle,
                description = stringResource(R.string.land_edge_bubble_pos_desc)
            )
        }
        SegmentedOptionBar(
            options = listOf(
                t.BUBBLE_AUTO to stringResource(R.string.cutout_style_auto),
                t.BUBBLE_ABOVE to stringResource(R.string.land_bubble_top),
                t.BUBBLE_BELOW to stringResource(R.string.land_bubble_bottom)
            ),
            selected = edgeTuning.bubblePos,
            onSelect = { pos ->
                edgeTuning = edgeTuning.copy(bubblePos = pos)
                scope.launch { repository.setEdgePill(edgeTuning) }
            }
        )
        SliderSettingItem(
            label = stringResource(R.string.land_edge_bubble_gap),
            value = edgeTuning.bubbleGapDp,
            range = t.BUBBLE_GAP,
            onValueChange = { edgeTuning = edgeTuning.copy(bubbleGapDp = it) },
            onValueChangeFinished = save
        )
        SliderSettingItem(
            label = stringResource(R.string.land_edge_card_gap),
            value = edgeTuning.cardGapDp,
            range = t.CARD_GAP,
            onValueChange = { edgeTuning = edgeTuning.copy(cardGapDp = it) },
            onValueChangeFinished = save
        )
    }
}

@Composable
private fun EdgePillCameraGroup(
    edgeTuningState: MutableState<EdgePillTuning>,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    context: Context,
    landscapeHeightDp: Float,
    save: () -> Unit
) {
    val t = EdgePillTuning
    var edgeTuning by edgeTuningState
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SegmentedOptionBar(
                modifier = Modifier.weight(1f),
                options = listOf(
                    false to stringResource(R.string.land_camera_auto),
                    true to stringResource(R.string.land_camera_manual)
                ),
                selected = edgeTuning.cameraManual,
                onSelect = { manual ->
                    edgeTuning = edgeTuning.copy(cameraManual = manual)
                    scope.launch { repository.setEdgePill(edgeTuning) }
                }
            )
            if (edgeTuning.cameraManual) {
                InfoDescriptionButton(
                    title = stringResource(R.string.land_camera_manual),
                    description = stringResource(R.string.land_edge_camera_mirror_note)
                )
            }
        }
        if (edgeTuning.cameraManual) {
            val cornerY = t.DEFAULT_CAMERA_Y
            val presetOf = when {
                abs(edgeTuning.cameraYDp - cornerY) < 1f -> "top"
                abs(edgeTuning.cameraYDp - landscapeHeightDp / 2f) < 1f -> "mid"
                abs(edgeTuning.cameraYDp - (landscapeHeightDp - cornerY)) < 1f -> "bottom"
                else -> ""
            }
            SegmentedOptionBar(
                options = listOf(
                    "top" to stringResource(R.string.land_camera_top),
                    "mid" to stringResource(R.string.land_camera_mid),
                    "bottom" to stringResource(R.string.land_camera_bottom)
                ),
                selected = presetOf,
                onSelect = { side ->
                    val y = when (side) {
                        "top" -> cornerY
                        "mid" -> landscapeHeightDp / 2f
                        else -> landscapeHeightDp - cornerY
                    }
                    edgeTuning = edgeTuning.copy(cameraYDp = y)
                    scope.launch { repository.setEdgePill(edgeTuning) }
                }
            )
            SliderSettingItem(
                label = stringResource(R.string.land_edge_camera_y),
                value = edgeTuning.cameraYDp,
                range = 0f..landscapeHeightDp,
                onValueChange = { edgeTuning = edgeTuning.copy(cameraYDp = it) },
                onValueChangeFinished = save
            )
            SliderSettingItem(
                label = stringResource(R.string.land_edge_camera_len),
                value = edgeTuning.cameraLengthDp,
                range = t.CAMERA_LENGTH,
                onValueChange = { edgeTuning = edgeTuning.copy(cameraLengthDp = it) },
                onValueChangeFinished = save
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    val teardrop = CameraCutoutDetector.isTeardrop(context)
                    val fitted = EdgePillFitReader.fitted(context, edgeTuning.copy(flatEdge = teardrop), settings)
                    if (fitted == null) {
                        context.showToast(context.getString(R.string.toast_redetect_none))
                    } else {
                        val now = edgeTuning
                        scope.launch {
                            if (now.flatEdge != teardrop) repository.switchEdgeLook(now, teardrop, fitted)
                            edgeTuning = fitted.copy(cameraManual = false)
                            repository.setEdgePill(edgeTuning)
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.redetect_cutout))
            }
            InfoDescriptionButton(
                title = stringResource(R.string.redetect_cutout),
                description = stringResource(R.string.land_edge_camera_fit_note)
            )
        }
    }
}
