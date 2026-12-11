/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.model.LandscapeLayoutStyle
import com.agupta07505.smartisland.ui.SettingsCard
import com.agupta07505.smartisland.ui.SettingsDescription
import com.agupta07505.smartisland.ui.SettingsGroupTitle
import com.agupta07505.smartisland.ui.SliderSettingItem
import com.agupta07505.smartisland.ui.components.AppSwitchRow
import com.agupta07505.smartisland.ui.components.CollapsibleCard
import com.agupta07505.smartisland.ui.components.SegmentedOptionBar
import com.agupta07505.smartisland.ui.search.searchAnchor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Landscape profile editor: master toggle, style chooser, edge pill / classic geometry, exempt apps. */
@Composable
fun LandscapeSection(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Height of the screen in landscape is its short side
    val configuration = LocalConfiguration.current
    val landscapeHeightDp = minOf(configuration.screenWidthDp, configuration.screenHeightDp).toFloat()
    // Half the landscape width (the long side)
    val landscapeHalfWidthDp = maxOf(configuration.screenWidthDp, configuration.screenHeightDp) / 2f
    val circleYRange = (landscapeHeightDp / 2f).coerceIn(60f, SmartIslandSettings.MAX_LANDSCAPE_Y_OFFSET)

    val edgeLayout = LandscapeLayoutStyle.isEdge(settings.landscapeLayoutStyle)
    val edgeTuningState = remember(settings.edgePill) { mutableStateOf(settings.edgePill) }

    val circleSizeState = remember(settings.landscapeCircleSize) { mutableFloatStateOf(settings.landscapeCircleSize) }
    val circleOpacityState =
        remember(settings.landscapeCircleOpacity) { mutableFloatStateOf(settings.landscapeCircleOpacity) }
    val circleInsetState =
        remember(settings.landscapeCircleEdgeInset) { mutableFloatStateOf(settings.landscapeCircleEdgeInset) }

    val circleXAdjustState =
        remember(settings.landscapeCircleXAdjust) { mutableFloatStateOf(settings.landscapeCircleXAdjust) }
    val circleYAdjustState =
        remember(settings.landscapeCircleYAdjust) { mutableFloatStateOf(settings.landscapeCircleYAdjust) }

    val pillWidthState = remember(settings.landscapeWidth) { mutableFloatStateOf(settings.landscapeWidth) }
    val contentPercentState =
        remember(settings.contentPillWidthPercentLandscape) {
            mutableFloatStateOf(settings.contentPillWidthPercentLandscape)
        }
    val pillHeightState = remember(settings.landscapeHeight) { mutableFloatStateOf(settings.landscapeHeight) }
    val pillXState = remember(settings.landscapeXOffset) { mutableFloatStateOf(settings.landscapeXOffset) }
    val pillYState = remember(settings.landscapeYOffset) { mutableFloatStateOf(settings.landscapeYOffset) }
    val pillOpacityState = remember(settings.landscapeOpacity) { mutableFloatStateOf(settings.landscapeOpacity) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ShowInLandscapeCard(settings = settings, repository = repository, scope = scope)

        AnimatedVisibility(
            visible = settings.showInLandscape,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LayoutStyleCard(settings = settings, repository = repository, scope = scope)

                if (edgeLayout) {
                    EdgePillCard(
                        edgeTuningState = edgeTuningState,
                        settings = settings,
                        repository = repository,
                        scope = scope,
                        context = context,
                        landscapeHeightDp = landscapeHeightDp
                    )

                    EdgeFallbackCard(
                        circleInsetState = circleInsetState,
                        circleSizeState = circleSizeState,
                        circleOpacityState = circleOpacityState,
                        circleXAdjustState = circleXAdjustState,
                        circleYAdjustState = circleYAdjustState,
                        pillWidthState = pillWidthState,
                        contentPercentState = contentPercentState,
                        pillHeightState = pillHeightState,
                        pillXState = pillXState,
                        pillYState = pillYState,
                        pillOpacityState = pillOpacityState,
                        settings = settings,
                        repository = repository,
                        scope = scope,
                        landscapeHeightDp = landscapeHeightDp,
                        landscapeHalfWidthDp = landscapeHalfWidthDp,
                        circleYRange = circleYRange
                    )
                } else {
                    IdleCutoutCard(
                        circleInsetState = circleInsetState,
                        circleSizeState = circleSizeState,
                        circleOpacityState = circleOpacityState,
                        circleXAdjustState = circleXAdjustState,
                        circleYAdjustState = circleYAdjustState,
                        repository = repository,
                        scope = scope,
                        landscapeHalfWidthDp = landscapeHalfWidthDp,
                        circleYRange = circleYRange
                    )

                    ContentPillCard(
                        pillWidthState = pillWidthState,
                        contentPercentState = contentPercentState,
                        pillHeightState = pillHeightState,
                        pillXState = pillXState,
                        pillYState = pillYState,
                        pillOpacityState = pillOpacityState,
                        settings = settings,
                        repository = repository,
                        scope = scope,
                        edgeLayout = false,
                        landscapeHeightDp = landscapeHeightDp,
                        landscapeHalfWidthDp = landscapeHalfWidthDp
                    )
                }

                val exemptCount = settings.islandExemptAppsLandscape.size
                CollapsibleCard(
                    title = stringResource(R.string.land_exempt_apps_title),
                    stateKey = "land_exempt_apps",
                    modifier = Modifier.searchAnchor("layout.exclude_landscape"),
                    summary = if (exemptCount == 0) stringResource(R.string.land_exempt_none)
                    else stringResource(R.string.land_exempt_count, exemptCount),
                    icon = Icons.Rounded.VisibilityOff,
                    initiallyExpanded = false,
                    searchKeyPrefix = "layout.exclude_landscape"
                ) {
                    ExemptAppsCard(settings = settings, repository = repository, landscape = true)
                }
            }
        }
    }
}

@Composable
private fun ShowInLandscapeCard(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope
) {
    SettingsCard(modifier = Modifier.searchAnchor("layout.show_landscape")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppSwitchRow(
                title = stringResource(R.string.toggle_show_in_landscape_title),
                subtitle = stringResource(R.string.toggle_show_in_landscape_desc),
                icon = Icons.Rounded.FitScreen,
                checked = settings.showInLandscape,
                onCheckedChange = { scope.launch { repository.setShowInLandscape(it) } },
                contentPadding = PaddingValues(vertical = 2.dp)
            )
            if (!settings.showInLandscape) {
                SettingsDescription(stringResource(R.string.landscape_off_hint))
            }
        }
    }
}

@Composable
private fun LayoutStyleCard(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope
) {
    LandscapeCard {
        SettingsGroupTitle(
            stringResource(R.string.landscape_layout_style_title),
            description = stringResource(R.string.landscape_layout_style_desc)
        )
        SegmentedOptionBar(
            options = listOf(
                LandscapeLayoutStyle.CLASSIC to stringResource(R.string.landscape_layout_style_classic),
                LandscapeLayoutStyle.EDGE to stringResource(R.string.landscape_layout_style_edge)
            ),
            selected = settings.landscapeLayoutStyle,
            onSelect = { scope.launch { repository.setLandscapeLayoutStyle(it) } }
        )
    }
}

@Composable
private fun EdgeFallbackCard(
    circleInsetState: MutableFloatState,
    circleSizeState: MutableFloatState,
    circleOpacityState: MutableFloatState,
    circleXAdjustState: MutableFloatState,
    circleYAdjustState: MutableFloatState,
    pillWidthState: MutableFloatState,
    contentPercentState: MutableFloatState,
    pillHeightState: MutableFloatState,
    pillXState: MutableFloatState,
    pillYState: MutableFloatState,
    pillOpacityState: MutableFloatState,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    landscapeHeightDp: Float,
    landscapeHalfWidthDp: Float,
    circleYRange: Float
) {
    val circleInset by circleInsetState
    val circleSize by circleSizeState
    CollapsibleCard(
        title = stringResource(R.string.land_idle_fallback_title),
        stateKey = "land_fallback_bar",
        summary = stringResource(R.string.land_idle_summary, circleSize.toInt(), circleInset.toInt()),
        infoDescription = stringResource(R.string.land_idle_fallback_desc),
        icon = Icons.Rounded.Tune,
        searchKeyPrefix = "layout.edge_inset",
        initiallyExpanded = false
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EdgeInsetSliderBlock(
                circleInsetState = circleInsetState,
                repository = repository,
                scope = scope,
                edgeLayout = true
            )

            GroupDivider()

            CollapsibleCard(
                title = stringResource(R.string.land_idle_cutout_title),
                stateKey = "land_fallback_idle_circle",
                infoDescription = stringResource(R.string.land_idle_cutout_desc),
                initiallyExpanded = false,
                framed = false
            ) {
                IdleCutoutBody(
                    circleSizeState = circleSizeState,
                    circleOpacityState = circleOpacityState,
                    circleXAdjustState = circleXAdjustState,
                    circleYAdjustState = circleYAdjustState,
                    repository = repository,
                    scope = scope,
                    landscapeHalfWidthDp = landscapeHalfWidthDp,
                    circleYRange = circleYRange
                )
            }

            GroupDivider()

            CollapsibleCard(
                title = stringResource(R.string.land_content_pill_title),
                stateKey = "land_fallback_content_pill",
                initiallyExpanded = false,
                framed = false
            ) {
                ContentPillBody(
                    pillWidthState = pillWidthState,
                    contentPercentState = contentPercentState,
                    pillHeightState = pillHeightState,
                    pillXState = pillXState,
                    pillYState = pillYState,
                    pillOpacityState = pillOpacityState,
                    settings = settings,
                    repository = repository,
                    scope = scope,
                    edgeLayout = true,
                    landscapeHeightDp = landscapeHeightDp,
                    landscapeHalfWidthDp = landscapeHalfWidthDp
                )
            }
        }
    }
}

@Composable
private fun EdgeInsetSliderBlock(
    circleInsetState: MutableFloatState,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    edgeLayout: Boolean
) {
    var circleInset by circleInsetState
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .searchAnchor("layout.edge_inset"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        GroupLabel(
            if (edgeLayout) stringResource(R.string.land_edge_inset_edge_title)
            else stringResource(R.string.landscape_edge_inset_title)
        )
        SliderSettingItem(
            label = stringResource(R.string.landscape_edge_inset_label),
            value = circleInset,
            range = SmartIslandSettings.MIN_CIRCLE_EDGE_INSET..SmartIslandSettings.MAX_CIRCLE_EDGE_INSET,
            onValueChange = { circleInset = it },
            onValueChangeFinished = { scope.launch { repository.setLandscapeCircleEdgeInset(circleInset) } },
            infoDescription = stringResource(R.string.landscape_edge_inset_desc)
        )
    }
}

@Composable
private fun IdleCutoutCard(
    circleInsetState: MutableFloatState,
    circleSizeState: MutableFloatState,
    circleOpacityState: MutableFloatState,
    circleXAdjustState: MutableFloatState,
    circleYAdjustState: MutableFloatState,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    landscapeHalfWidthDp: Float,
    circleYRange: Float
) {
    val circleSize by circleSizeState
    val circleInset by circleInsetState
    CollapsibleCard(
        title = stringResource(R.string.land_idle_cutout_title),
        stateKey = "land_idle",
        summary = stringResource(R.string.land_idle_summary, circleSize.toInt(), circleInset.toInt()),
        infoDescription = stringResource(R.string.land_idle_cutout_desc),
        icon = Icons.Rounded.CenterFocusStrong,
        searchKeyPrefix = "layout.edge_inset",
        initiallyExpanded = false
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EdgeInsetSliderBlock(
                circleInsetState = circleInsetState,
                repository = repository,
                scope = scope,
                edgeLayout = false
            )
            GroupDivider()
            IdleCutoutBody(
                circleSizeState = circleSizeState,
                circleOpacityState = circleOpacityState,
                circleXAdjustState = circleXAdjustState,
                circleYAdjustState = circleYAdjustState,
                repository = repository,
                scope = scope,
                landscapeHalfWidthDp = landscapeHalfWidthDp,
                circleYRange = circleYRange
            )
        }
    }
}

@Composable
private fun IdleCutoutBody(
    circleSizeState: MutableFloatState,
    circleOpacityState: MutableFloatState,
    circleXAdjustState: MutableFloatState,
    circleYAdjustState: MutableFloatState,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    landscapeHalfWidthDp: Float,
    circleYRange: Float
) {
    var circleSize by circleSizeState
    var circleOpacity by circleOpacityState
    var circleXAdjust by circleXAdjustState
    var circleYAdjust by circleYAdjustState
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GroupLabel(stringResource(R.string.land_size_look_title))
        SliderSettingItem(
            label = stringResource(R.string.land_size_label),
            value = circleSize,
            range = SmartIslandSettings.MIN_CIRCLE_SIZE..SmartIslandSettings.MAX_CIRCLE_SIZE,
            onValueChange = { circleSize = it },
            onValueChangeFinished = { scope.launch { repository.setLandscapeCircleSize(circleSize) } }
        )
        SliderSettingItem(
            label = stringResource(R.string.land_opacity_label),
            value = circleOpacity * 100f,
            range = (SmartIslandSettings.MIN_CIRCLE_OPACITY * 100f)..(SmartIslandSettings.MAX_OPACITY * 100f),
            suffix = "%",
            step = 5f,
            onValueChange = {
                circleOpacity = (it / 100f).coerceIn(
                    SmartIslandSettings.MIN_CIRCLE_OPACITY,
                    SmartIslandSettings.MAX_OPACITY
                )
            },
            onValueChangeFinished = { scope.launch { repository.setLandscapeCircleOpacity(circleOpacity) } }
        )

        GroupDivider()
        GroupLabel(stringResource(R.string.land_fine_tuning_title))
        SliderSettingItem(
            label = stringResource(R.string.slider_horizontal_offset),
            value = circleXAdjust.coerceIn(-landscapeHalfWidthDp, landscapeHalfWidthDp),
            range = -landscapeHalfWidthDp..landscapeHalfWidthDp,
            onValueChange = { circleXAdjust = it },
            onValueChangeFinished = { scope.launch { repository.setLandscapeCircleXAdjust(circleXAdjust) } }
        )
        SliderSettingItem(
            label = stringResource(R.string.land_circle_y_label),
            value = circleYAdjust.coerceIn(-circleYRange, circleYRange),
            range = -circleYRange..circleYRange,
            onValueChange = { circleYAdjust = it },
            onValueChangeFinished = { scope.launch { repository.setLandscapeCircleYAdjust(circleYAdjust) } }
        )
    }
}

@Composable
private fun ContentPillCard(
    pillWidthState: MutableFloatState,
    contentPercentState: MutableFloatState,
    pillHeightState: MutableFloatState,
    pillXState: MutableFloatState,
    pillYState: MutableFloatState,
    pillOpacityState: MutableFloatState,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    edgeLayout: Boolean,
    landscapeHeightDp: Float,
    landscapeHalfWidthDp: Float
) {
    val pillWidth by pillWidthState
    val pillHeight by pillHeightState
    val posLabel = when (settings.landscapePillPosition) {
        SmartIslandSettings.LANDSCAPE_POSITION_LEFT -> stringResource(R.string.cutout_style_left)
        SmartIslandSettings.LANDSCAPE_POSITION_RIGHT -> stringResource(R.string.cutout_style_right)
        else -> stringResource(R.string.land_pos_top_middle)
    }
    CollapsibleCard(
        title = stringResource(R.string.land_content_pill_title),
        stateKey = "land_content",
        summary = stringResource(R.string.land_content_summary, pillWidth.toInt(), pillHeight.toInt(), posLabel),
        icon = Icons.Rounded.OpenInFull,
        initiallyExpanded = false
    ) {
        ContentPillBody(
            pillWidthState = pillWidthState,
            contentPercentState = contentPercentState,
            pillHeightState = pillHeightState,
            pillXState = pillXState,
            pillYState = pillYState,
            pillOpacityState = pillOpacityState,
            settings = settings,
            repository = repository,
            scope = scope,
            edgeLayout = edgeLayout,
            landscapeHeightDp = landscapeHeightDp,
            landscapeHalfWidthDp = landscapeHalfWidthDp
        )
    }
}

@Composable
private fun ContentPillBody(
    pillWidthState: MutableFloatState,
    contentPercentState: MutableFloatState,
    pillHeightState: MutableFloatState,
    pillXState: MutableFloatState,
    pillYState: MutableFloatState,
    pillOpacityState: MutableFloatState,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    edgeLayout: Boolean,
    landscapeHeightDp: Float,
    landscapeHalfWidthDp: Float
) {
    var pillWidth by pillWidthState
    var contentPercent by contentPercentState
    var pillHeight by pillHeightState
    var pillX by pillXState
    var pillY by pillYState
    var pillOpacity by pillOpacityState

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val positionTitle = stringResource(R.string.land_position_label)
        if (edgeLayout) {
            GroupLabel(positionTitle)
        } else {
            SettingsGroupTitle(
                text = positionTitle,
                description = stringResource(R.string.land_position_note)
            )
        }
        ChoiceRow(
            options = listOf(
                SmartIslandSettings.LANDSCAPE_POSITION_LEFT to stringResource(R.string.cutout_style_left),
                SmartIslandSettings.LANDSCAPE_POSITION_MIDDLE to stringResource(R.string.land_pos_top_middle),
                SmartIslandSettings.LANDSCAPE_POSITION_RIGHT to stringResource(R.string.cutout_style_right)
            ),
            selected = settings.landscapePillPosition.takeIf {
                it == SmartIslandSettings.LANDSCAPE_POSITION_LEFT ||
                    it == SmartIslandSettings.LANDSCAPE_POSITION_RIGHT
            } ?: SmartIslandSettings.LANDSCAPE_POSITION_MIDDLE,
            onSelect = { scope.launch { repository.setLandscapePillPosition(it) } }
        )

        GroupDivider()
        GroupLabel(stringResource(R.string.land_size_label))
        SliderSettingItem(
            label = stringResource(R.string.land_width_label),
            value = pillWidth,
            range = SmartIslandSettings.MIN_WIDTH..SmartIslandSettings.MAX_WIDTH,
            onValueChange = { pillWidth = it },
            onValueChangeFinished = {
                scope.launch {
                    repository.setLandscapePillGeometry(
                        pillWidth, settings.landscapeHeight, settings.landscapeXOffset, settings.landscapeYOffset
                    )
                }
            }
        )
        SliderSettingItem(
            label = stringResource(R.string.land_height_label),
            value = pillHeight,
            range = SmartIslandSettings.MIN_HEIGHT..SmartIslandSettings.MAX_HEIGHT,
            onValueChange = { pillHeight = it },
            onValueChangeFinished = {
                scope.launch {
                    repository.setLandscapePillGeometry(
                        settings.landscapeWidth, pillHeight, settings.landscapeXOffset, settings.landscapeYOffset
                    )
                }
            }
        )

        if (!edgeLayout) {
            GroupDivider()
            AppSwitchRow(
                title = stringResource(R.string.content_pill_same_title),
                subtitle = stringResource(R.string.land_card_size_note),
                checked = settings.contentPillSameAsIdleLandscape,
                onCheckedChange = { scope.launch { repository.setContentPillSameAsIdle(true, it) } },
                contentPadding = PaddingValues(vertical = 2.dp)
            )
            if (!settings.contentPillSameAsIdleLandscape) {
                SliderSettingItem(
                    label = stringResource(R.string.slider_content_pill_width),
                    value = contentPercent,
                    range = SmartIslandSettings.MIN_CONTENT_PILL_PERCENT..SmartIslandSettings.MAX_CONTENT_PILL_PERCENT,
                    suffix = "%",
                    step = 5f,
                    onValueChange = { contentPercent = it },
                    onValueChangeFinished = {
                        scope.launch { repository.setContentPillWidthPercent(true, contentPercent) }
                    }
                )
            }
        }

        GroupDivider()
        GroupLabel(stringResource(R.string.land_fine_tuning_title))
        SliderSettingItem(
            label = stringResource(R.string.slider_horizontal_offset),
            value = pillX.coerceIn(-landscapeHalfWidthDp, landscapeHalfWidthDp),
            range = -landscapeHalfWidthDp..landscapeHalfWidthDp,
            onValueChange = { pillX = it },
            onValueChangeFinished = {
                scope.launch {
                    repository.setLandscapePillGeometry(
                        settings.landscapeWidth, settings.landscapeHeight, pillX, settings.landscapeYOffset
                    )
                }
            }
        )
        SliderSettingItem(
            label = stringResource(R.string.slider_vertical_offset),
            value = pillY,
            range = SmartIslandSettings.MIN_Y_OFFSET..SmartIslandSettings.MAX_LANDSCAPE_Y_OFFSET,
            onValueChange = { pillY = it },
            onValueChangeFinished = {
                scope.launch {
                    repository.setLandscapePillGeometry(
                        settings.landscapeWidth, settings.landscapeHeight, settings.landscapeXOffset, pillY
                    )
                }
            }
        )
        if (settings.landscapePillPosition == SmartIslandSettings.LANDSCAPE_POSITION_LEFT ||
            settings.landscapePillPosition == SmartIslandSettings.LANDSCAPE_POSITION_RIGHT
        ) {
            OutlinedButton(
                onClick = {
                    pillY = (landscapeHeightDp / 2f - settings.landscapeHeight / 2f)
                        .coerceIn(SmartIslandSettings.MIN_Y_OFFSET, SmartIslandSettings.MAX_LANDSCAPE_Y_OFFSET)
                    scope.launch {
                        repository.setLandscapePillGeometry(
                            settings.landscapeWidth, settings.landscapeHeight, settings.landscapeXOffset, pillY
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.land_center_side_edge))
            }
        }

        GroupDivider()
        GroupLabel(stringResource(R.string.land_look_title))
        SliderSettingItem(
            label = stringResource(R.string.land_opacity_label),
            value = pillOpacity * 100f,
            range = (SmartIslandSettings.MIN_OPACITY * 100f)..(SmartIslandSettings.MAX_OPACITY * 100f),
            suffix = "%",
            step = 5f,
            onValueChange = {
                pillOpacity = (it / 100f).coerceIn(SmartIslandSettings.MIN_OPACITY, SmartIslandSettings.MAX_OPACITY)
            },
            onValueChangeFinished = { scope.launch { repository.setLandscapeOpacity(pillOpacity) } }
        )
    }
}
