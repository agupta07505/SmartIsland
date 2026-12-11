/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.ui.components.SegmentedOptionBar
import com.agupta07505.smartisland.ui.components.TonalIconBadge
import com.agupta07505.smartisland.ui.glass.Card
import com.agupta07505.smartisland.ui.glass.LocalLiquidGlass
import com.agupta07505.smartisland.ui.glass.Switch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MasterPowerCard(
    enabled: Boolean,
    canEnable: Boolean,
    overlayGranted: Boolean,
    notificationGranted: Boolean,
    batteryIgnored: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onSetupPermissionsClick: () -> Unit
) {
    val isGlass = LocalLiquidGlass.current
    val semantic = MaterialTheme.semanticColors
    val containerColor = when {
        enabled -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isGlass) 0.48f else 0.55f)
        !canEnable -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = when {
        enabled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        !canEnable -> semantic.warning.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TonalIconBadge(
                    icon = Icons.Rounded.PowerSettingsNew,
                    tint = when {
                        enabled -> MaterialTheme.colorScheme.primary
                        !canEnable -> semantic.warning
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    containerColor = when {
                        enabled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        !canEnable -> semantic.warningContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    size = 46.dp,
                    iconSize = 24.dp,
                    shape = RoundedCornerShape(14.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = stringResource(R.string.master_switch_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            !canEnable -> stringResource(R.string.master_switch_missing_desc)
                            enabled -> stringResource(R.string.master_switch_active_desc)
                            else -> stringResource(R.string.master_switch_ready_desc)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = enabled,
                    enabled = canEnable || enabled,
                    onCheckedChange = onCheckedChange
                )
            }

            if (!canEnable || !batteryIgnored) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = semantic.warningContainer.copy(alpha = if (isGlass) 0.55f else 0.65f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SetupChip(
                                label = stringResource(R.string.setup_chip_accessibility),
                                granted = overlayGranted,
                                onClick = onSetupPermissionsClick
                            )
                            SetupChip(
                                label = stringResource(R.string.setup_chip_notifications),
                                granted = notificationGranted,
                                onClick = onSetupPermissionsClick
                            )
                            if (!batteryIgnored) {
                                SetupChip(
                                    label = stringResource(R.string.setup_chip_battery),
                                    granted = false,
                                    onClick = onSetupPermissionsClick
                                )
                            }
                        }

                        if (!canEnable) {
                            FilledTonalButton(
                                onClick = onSetupPermissionsClick,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.btn_grant_required_permissions),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ThemeModeSelector(selected: String, onSelected: (String) -> Unit) {
    val options = listOf(
        "system" to stringResource(R.string.theme_mode_system),
        "light" to stringResource(R.string.theme_mode_light),
        "dark" to stringResource(R.string.theme_mode_dark)
    )
    SegmentedOptionBar(
        options = options,
        selected = selected,
        onSelect = onSelected
    )
}

@Composable
private fun SetupChip(label: String, granted: Boolean, onClick: () -> Unit) {
    val semantic = MaterialTheme.semanticColors
    val tint = if (granted) semantic.onSuccessContainer else semantic.onWarningContainer
    val bg = if (granted) semantic.successContainer else semantic.warning.copy(alpha = 0.16f)
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.Check else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = tint
            )
        }
    }
}
