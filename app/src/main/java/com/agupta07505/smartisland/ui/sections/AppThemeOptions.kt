/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import com.agupta07505.smartisland.ui.localizedLabel
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.ui.components.AppSwitchRow

// Liquid glass switch, Material You and the Material color picker

private val MaterialAccentSwatches = listOf(
    0xFFF44336L to "Red",
    0xFFE91E63L to "Pink",
    0xFF9C27B0L to "Purple",
    0xFF673AB7L to "Deep purple",
    0xFF3F51B5L to "Indigo",
    0xFF2196F3L to "Blue",
    0xFF03A9F4L to "Light blue",
    0xFF00BCD4L to "Cyan",
    0xFF009688L to "Teal",
    0xFF4CAF50L to "Green",
    0xFF8BC34AL to "Light green",
    0xFFCDDC39L to "Lime",
    0xFFFFC107L to "Amber",
    0xFFFF9800L to "Orange",
    0xFFFF5722L to "Deep orange",
    0xFF795548L to "Brown",
    0xFF607D8BL to "Blue grey",
    0xFF4A8CFFL to "Azure"
)

private const val SWATCHES_PER_ROW = 6

private fun Long.toComposeColor(): Color = Color(this.toInt())

private fun Color.toArgbLong(): Long = this.toArgb().toLong() and 0xFFFFFFFFL

private fun hueOf(argb: Long): Float {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb.toInt(), hsv)
    return hsv[0]
}

/** Inside the Appearance card, below ThemeModeSelector. */
@Composable
fun AppThemeOptions(
    settings: SmartIslandSettings,
    onLiquidGlassChange: (Boolean) -> Unit,
    onMaterialYouChange: (Boolean) -> Unit,
    onAccentChange: (Long) -> Unit
) {
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val usingDynamic = settings.materialYou && dynamicAvailable

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppSwitchRow(
            title = stringResource(R.string.theme_liquid_glass_title),
            subtitle = stringResource(R.string.theme_liquid_glass_desc),
            checked = settings.liquidGlassTheme,
            onCheckedChange = onLiquidGlassChange,
            contentPadding = PaddingValues(vertical = 4.dp)
        )

        if (dynamicAvailable) {
            SettingsDivider(0.3f)
            AppSwitchRow(
                title = stringResource(R.string.theme_material_you_title),
                subtitle = stringResource(R.string.theme_material_you_desc),
                checked = settings.materialYou,
                onCheckedChange = onMaterialYouChange,
                contentPadding = PaddingValues(vertical = 4.dp)
            )
        }

        SettingsDivider(0.3f)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .alpha(if (usingDynamic) 0.45f else 1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.theme_accent_color_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (usingDynamic) stringResource(R.string.theme_accent_color_desc_disabled)
                    else stringResource(R.string.theme_accent_color_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val selected = settings.accentColor
            MaterialAccentSwatches.chunked(SWATCHES_PER_ROW).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    row.forEach { (argb, name) ->
                        AccentSwatch(
                            color = argb.toComposeColor(),
                            name = localizedLabel(name),
                            selected = selected == argb,
                            enabled = !usingDynamic,
                            onClick = { onAccentChange(argb) }
                        )
                    }
                }
            }

            CustomHueSlider(accent = selected, enabled = !usingDynamic, onAccentChange = onAccentChange)
        }
    }
}

@Composable
private fun AccentSwatch(
    color: Color,
    name: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val ring = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(BorderStroke(2.dp, ring), CircleShape) else Modifier)
            .padding(3.5.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.cd_accent_selected, name),
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CustomHueSlider(accent: Long, enabled: Boolean, onAccentChange: (Long) -> Unit) {
    var hue by remember(accent) { mutableFloatStateOf(hueOf(accent)) }
    val rainbow = remember { (0..12).map { Color.hsv(it * 30f, 0.80f, 0.95f) } }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(R.string.theme_custom_hue_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(rainbow))
            )
            Slider(
                value = hue,
                onValueChange = { hue = it },
                onValueChangeFinished = { onAccentChange(Color.hsv(hue, 0.72f, 0.95f).toArgbLong()) },
                valueRange = 0f..360f,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                    disabledActiveTrackColor = Color.Transparent,
                    disabledInactiveTrackColor = Color.Transparent,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                    thumbColor = MaterialTheme.colorScheme.surface,
                    disabledThumbColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    }
}
