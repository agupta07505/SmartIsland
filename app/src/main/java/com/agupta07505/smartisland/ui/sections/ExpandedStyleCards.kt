/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.ExpandedBlurMode
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.service.OverlayBlurWindow
import com.agupta07505.smartisland.ui.SettingsGroupCard
import com.agupta07505.smartisland.ui.SettingsGroupTitle
import com.agupta07505.smartisland.ui.SliderSettingItem
import com.agupta07505.smartisland.ui.components.SegmentedOptionBar
import com.agupta07505.smartisland.ui.glass.Switch
import com.agupta07505.smartisland.ui.search.searchAnchor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.function.Consumer

@Composable
internal fun ExpandedStyleCard(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    blurRadius: MutableFloatState,
    windowBlurRadius: MutableFloatState,
    windowBlurOpacity: MutableFloatState,
    mediaOpacity: MutableFloatState,
    mediaBlurRadius: MutableFloatState,
    gradientStrength: MutableFloatState,
    onPickColor: (String, Int, Long) -> Unit
) {
    SettingsGroupCard(spacing = 10.dp) {
        SettingsGroupTitle(text = stringResource(R.string.expanded_style_card_title))

        ExpandedThemeBlock(settings, repository, scope)

        SettingsDivider(0.2f, modifier = Modifier.padding(vertical = 2.dp))

        ExpandedBlurBlock(
            settings = settings,
            repository = repository,
            scope = scope,
            cardBlurState = blurRadius,
            windowBlurRadiusState = windowBlurRadius,
            windowBlurOpacityState = windowBlurOpacity
        )

        val backgroundBlurOnly = settings.expandedBlurMode == ExpandedBlurMode.Background
        AnimatedVisibility(visible = !backgroundBlurOnly) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsDivider(0.2f, modifier = Modifier.padding(vertical = 4.dp))

                MediaLookBlock(settings, repository, scope, mediaOpacity, mediaBlurRadius)

                SettingsDivider(0.2f, modifier = Modifier.padding(vertical = 4.dp))

                GradientBlock(settings, repository, scope, gradientStrength, onPickColor)
            }
        }
    }
}

@Composable
private fun ExpandedThemeBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.expanded_theme_title),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        HintText(stringResource(R.string.expanded_theme_desc))
        ExpandedThemeSelector(
            selected = settings.expandedTheme,
            onSelected = { scope.launch { repository.setExpandedTheme(it) } }
        )
    }
}

@Composable
private fun ColumnScope.ExpandedBlurBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    cardBlurState: MutableFloatState,
    windowBlurRadiusState: MutableFloatState,
    windowBlurOpacityState: MutableFloatState
) {
    var localBlurRadius by cardBlurState
    var localWindowBlurRadius by windowBlurRadiusState
    var localWindowBlurOpacity by windowBlurOpacityState
    val context = LocalContext.current
    val apiSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var crossWindowBlurEnabled by remember { mutableStateOf(OverlayBlurWindow.isSupported(context)) }

    if (apiSupported) {
        DisposableEffect(context) {
            val wm = context.applicationContext.getSystemService(WindowManager::class.java)
            val listener = Consumer<Boolean> { enabled -> crossWindowBlurEnabled = enabled }
            val registered = OverlayBlurWindow.registerCrossWindowBlurListener(context, wm, listener)
            crossWindowBlurEnabled = OverlayBlurWindow.queryCrossWindowBlurEnabled(wm)
            onDispose {
                if (registered) {
                    OverlayBlurWindow.unregisterCrossWindowBlurListener(wm, listener)
                }
            }
        }
    }

    val mode = settings.expandedBlurMode
    val wantsBackgroundBlur = mode == ExpandedBlurMode.Background || mode == ExpandedBlurMode.Both
    val wantsCardBlur = mode == ExpandedBlurMode.Card || mode == ExpandedBlurMode.Both

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .searchAnchor("color.blur"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .searchAnchor("color.window_blur"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.toggle_expanded_blur_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.blur_beta_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
            HintText(stringResource(R.string.toggle_expanded_blur_desc))
            Text(
                text = stringResource(R.string.blur_beta_warning),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ExpandedBlurModeSelector(
                selected = mode,
                onSelected = { chosen -> scope.launch { repository.setExpandedBlurMode(chosen) } }
            )
        }
        if (wantsBackgroundBlur && (!apiSupported || !crossWindowBlurEnabled)) {
            HintText(stringResource(R.string.window_blur_unavailable_desc))
        }
        AnimatedVisibility(visible = wantsBackgroundBlur && apiSupported) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SliderSettingItem(
                    label = stringResource(R.string.slider_window_blur_radius),
                    value = localWindowBlurRadius,
                    range = SmartIslandSettings.MIN_WINDOW_BLUR..SmartIslandSettings.MAX_WINDOW_BLUR,
                    suffix = " dp",
                    step = 2f,
                    onValueChange = { localWindowBlurRadius = it },
                    onValueChangeFinished = { scope.launch { repository.setWindowBlurRadius(localWindowBlurRadius) } }
                )
                SliderSettingItem(
                    label = stringResource(R.string.slider_window_blur_opacity),
                    value = localWindowBlurOpacity * 100f,
                    range = (SmartIslandSettings.MIN_OPACITY * 100f)..(SmartIslandSettings.MAX_OPACITY * 100f),
                    suffix = "%",
                    step = 5f,
                    onValueChange = {
                        localWindowBlurOpacity = (it / 100f)
                            .coerceIn(SmartIslandSettings.MIN_OPACITY, SmartIslandSettings.MAX_OPACITY)
                    },
                    onValueChangeFinished = { scope.launch { repository.setWindowBlurOpacity(localWindowBlurOpacity) } }
                )
            }
        }
        AnimatedVisibility(visible = wantsCardBlur) {
            SliderSettingItem(
                label = stringResource(R.string.slider_expanded_blur_radius),
                value = localBlurRadius,
                range = SmartIslandSettings.MIN_EXPANDED_BLUR..SmartIslandSettings.MAX_EXPANDED_BLUR,
                suffix = " dp",
                step = 2f,
                onValueChange = { localBlurRadius = it },
                onValueChangeFinished = { scope.launch { repository.setExpandedBlurRadius(localBlurRadius) } }
            )
        }
        if (mode == ExpandedBlurMode.Background) {
            HintText(stringResource(R.string.background_blur_only_desc))
        } else {
            SettingsDivider(0.15f, modifier = Modifier.padding(vertical = 2.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .searchAnchor("color.notification_backdrop"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.toggle_notification_backdrop_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HintText(stringResource(R.string.toggle_notification_backdrop_desc))
                }
                Switch(
                    checked = settings.enableNotificationBackdrop,
                    onCheckedChange = { checked -> scope.launch { repository.setEnableNotificationBackdrop(checked) } }
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .searchAnchor("color.music_artwork_backdrop"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.toggle_music_artwork_bg_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HintText(stringResource(R.string.toggle_music_artwork_bg_desc))
                }
                Switch(
                    checked = settings.enableMusicArtworkBackground,
                    onCheckedChange = { checked -> scope.launch { repository.setEnableMusicArtworkBackground(checked) } }
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.MediaLookBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    opacityState: MutableFloatState,
    blurRadiusState: MutableFloatState
) {
    var localMediaOpacity by opacityState
    var localMediaBlurRadius by blurRadiusState
    // The media (music) card has its own blur and opacity
    Text(
        text = stringResource(R.string.media_look_title),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
    HintText(stringResource(R.string.media_look_desc))
    SliderSettingItem(
        label = stringResource(R.string.slider_media_opacity),
        value = localMediaOpacity * 100f,
        range = (SmartIslandSettings.MIN_OPACITY * 100f)..(SmartIslandSettings.MAX_OPACITY * 100f),
        suffix = "%",
        step = 5f,
        onValueChange = { localMediaOpacity = (it / 100f).coerceIn(SmartIslandSettings.MIN_OPACITY,
            SmartIslandSettings.MAX_OPACITY) },
        onValueChangeFinished = { scope.launch { repository.setMediaOpacity(localMediaOpacity) } }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.toggle_media_blur_title),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = settings.mediaBlurEnabled,
            onCheckedChange = { checked -> scope.launch { repository.setMediaBlurEnabled(checked) } }
        )
    }
    AnimatedVisibility(visible = settings.mediaBlurEnabled) {
        SliderSettingItem(
            label = stringResource(R.string.slider_media_blur_radius),
            value = localMediaBlurRadius,
            range = SmartIslandSettings.MIN_EXPANDED_BLUR..SmartIslandSettings.MAX_EXPANDED_BLUR,
            suffix = " dp",
            step = 2f,
            onValueChange = { localMediaBlurRadius = it },
            onValueChangeFinished = { scope.launch { repository.setMediaBlurRadius(localMediaBlurRadius) } }
        )
    }
}

@Composable
private fun ColumnScope.GradientBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    strengthState: MutableFloatState,
    onPickColor: (String, Int, Long) -> Unit
) {
    var localGradientStrength by strengthState
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.toggle_expanded_gradient_title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            HintText(stringResource(R.string.toggle_expanded_gradient_desc))
        }
        Switch(
            checked = settings.expandedGradientEnabled,
            onCheckedChange = { checked -> scope.launch { repository.setExpandedGradientEnabled(checked) } }
        )
    }
    AnimatedVisibility(visible = settings.expandedGradientEnabled) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.color_expanded_gradient),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                ColorPresetRow(
                    selectedColor = settings.expandedGradientColor,
                    swatches = GRADIENT_PRESET_COLORS,
                    onColorSelected = { scope.launch { repository.setExpandedGradientColor(it) } },
                    onCustomClicked = { onPickColor("gradient", R.string.color_expanded_gradient,
                        settings.expandedGradientColor) }
                )
            }
            SliderSettingItem(
                label = stringResource(R.string.slider_expanded_gradient_strength),
                value = localGradientStrength * 100f,
                range = (SmartIslandSettings.MIN_GRADIENT_STRENGTH * 100f)..(SmartIslandSettings.MAX_GRADIENT_STRENGTH * 100f),
                suffix = "%",
                step = 5f,
                onValueChange = { localGradientStrength = (it / 100f) },
                onValueChangeFinished =
                    { scope.launch { repository.setExpandedGradientStrength(localGradientStrength) } }
            )
        }
    }
}

@Composable
private fun ExpandedThemeSelector(selected: String, onSelected: (String) -> Unit) {
    val options = listOf(
        SmartIslandSettings.EXPANDED_THEME_DARK to stringResource(R.string.expanded_theme_dark),
        SmartIslandSettings.EXPANDED_THEME_LIGHT to stringResource(R.string.expanded_theme_light),
        SmartIslandSettings.EXPANDED_THEME_SYSTEM to stringResource(R.string.expanded_theme_system)
    )
    SegmentedOptionBar(
        options = options,
        selected = selected,
        onSelect = onSelected
    )
}

@Composable
private fun ExpandedBlurModeSelector(selected: ExpandedBlurMode, onSelected: (ExpandedBlurMode) -> Unit) {
    val options = listOf(
        ExpandedBlurMode.Off to stringResource(R.string.blur_mode_off),
        ExpandedBlurMode.Background to stringResource(R.string.blur_mode_background),
        ExpandedBlurMode.Card to stringResource(R.string.blur_mode_card),
        ExpandedBlurMode.Both to stringResource(R.string.blur_mode_both)
    )
    SegmentedOptionBar(
        options = options,
        selected = selected,
        onSelect = onSelected,
        maxLines = 2
    )
}
