/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.ui.glass.LocalLiquidGlass

@Composable
internal fun StudioBottomNavigationBar(
    selectedTab: StudioTab,
    showDemoSection: Boolean,
    onTabSelected: (StudioTab) -> Unit
) {
    val isGlass = LocalLiquidGlass.current
    val navItems = buildList {
        add(Triple(StudioTab.Studio, Icons.Rounded.FlashOn, R.string.tab_studio))
        add(Triple(StudioTab.Position, Icons.Rounded.Tune, R.string.tab_position))
        if (showDemoSection) add(Triple(StudioTab.Demo, Icons.Rounded.Science, R.string.tab_demo))
        add(Triple(StudioTab.Settings, Icons.Rounded.Settings, R.string.tab_settings))
    }

    Column {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
        NavigationBar(
            containerColor = if (isGlass) MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
            else MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 0.dp
        ) {
            val itemColors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            )

            navItems.forEach { (tab, icon, labelRes) ->
                val selected = selectedTab == tab
                val label = stringResource(labelRes)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onTabSelected(tab) },
                    icon = { Icon(icon, contentDescription = label) },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    alwaysShowLabel = true,
                    colors = itemColors
                )
            }
        }
    }
}
