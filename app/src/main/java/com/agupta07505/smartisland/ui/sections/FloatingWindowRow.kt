/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.model.FloatingWindowMode
import com.agupta07505.smartisland.ui.components.InfoDescriptionButton
import com.agupta07505.smartisland.ui.components.AppSwitchRow
import com.agupta07505.smartisland.ui.components.SegmentedOptionBar
import com.agupta07505.smartisland.ui.search.searchAnchor
import kotlinx.coroutines.launch

/**
 * Switch for the white pull handle (off removes the pill, its swipe animation and the Floating window swipe action),
 * and System / LMO Freeform for what opens the window
 */
@Composable
fun FloatingWindowRow(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository
) {
    val scope = rememberCoroutineScope()
    val selected = FloatingWindowMode.fromId(settings.floatingWindowMode).id
    val options = listOf(
        FloatingWindowMode.ID_SYSTEM to stringResource(R.string.floating_window_mode_system),
        FloatingWindowMode.ID_LMO to stringResource(R.string.floating_window_mode_lmo)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .searchAnchor("gestures.floating_window")
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppSwitchRow(
            title = stringResource(R.string.floating_window_title),
            subtitle = stringResource(R.string.floating_window_desc),
            checked = settings.floatingWindowEnabled,
            onCheckedChange = { scope.launch { repository.setFloatingWindowEnabled(it) } },
            contentPadding = PaddingValues(0.dp)
        )
        if (settings.floatingWindowEnabled) {
            val modeTitle = stringResource(R.string.floating_window_mode_title)
            val modeDescription = stringResource(
                if (selected == FloatingWindowMode.ID_LMO) {
                    R.string.floating_window_mode_lmo_desc
                } else {
                    R.string.floating_window_mode_system_desc
                }
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = modeTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                InfoDescriptionButton(title = modeTitle, description = modeDescription)
            }
            SegmentedOptionBar(
                options = options,
                selected = selected,
                onSelect = { id -> scope.launch { repository.setFloatingWindowMode(id) } }
            )
        }
    }
}
