/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.AppShortcutProvider
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.model.NetSpeedRules
import com.agupta07505.smartisland.ui.SettingsCard
import com.agupta07505.smartisland.ui.SettingsDescription
import com.agupta07505.smartisland.ui.SettingsGroupTitle
import com.agupta07505.smartisland.ui.components.InfoDescriptionButton
import com.agupta07505.smartisland.ui.components.SegmentedOptionBar
import com.agupta07505.smartisland.util.DataUsageState
import com.agupta07505.smartisland.util.safeStartActivity
import kotlinx.coroutines.launch

/** Speed the busier direction must reach before the widget takes a turn (Off, 50 KB/s, 200 KB/s, 1 MB/s). */
@Composable
internal fun NetSpeedSettingsCard(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasUsageAccess by remember { mutableStateOf(AppShortcutProvider.hasUsageAccess(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasUsageAccess = AppShortcutProvider.hasUsageAccess(context)
                DataUsageState.requestRefresh(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val selected = NetSpeedRules.normalize(settings.netSpeedThresholdKbps)
    val options = listOf(
        NetSpeedRules.OFF to stringResource(R.string.net_cfg_off),
        NetSpeedRules.KBPS_50 to stringResource(R.string.net_cfg_50k),
        NetSpeedRules.KBPS_200 to stringResource(R.string.net_cfg_200k),
        NetSpeedRules.KBPS_1000 to stringResource(R.string.net_cfg_1m)
    )
    val connection = NetSpeedRules.normalizeConnection(settings.netSpeedConnection)
    val connectionOptions = listOf(
        NetSpeedRules.CONN_ANY to stringResource(R.string.net_cfg_conn_any),
        NetSpeedRules.CONN_WIFI to stringResource(R.string.net_cfg_conn_wifi),
        NetSpeedRules.CONN_MOBILE to stringResource(R.string.net_cfg_conn_mobile)
    )
    SettingsCard(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsGroupTitle(
                text = stringResource(R.string.net_cfg_title),
                description = stringResource(R.string.net_cfg_intro)
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val thresholdTitle = stringResource(R.string.net_cfg_threshold_title)
                val thresholdNote = stringResource(
                    if (selected == NetSpeedRules.OFF) R.string.net_cfg_note_off else R.string.net_cfg_note_on
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = thresholdTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    InfoDescriptionButton(title = thresholdTitle, description = thresholdNote)
                }
                SegmentedOptionBar(
                    options = options,
                    selected = selected,
                    maxLines = 2,
                    onSelect = { kbps -> scope.launch { repository.setNetSpeedThresholdKbps(kbps) } }
                )
            }

            // Any, Wi-Fi only or mobile data only (data-saver view)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val connectionTitle = stringResource(R.string.net_cfg_conn_title)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = connectionTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    InfoDescriptionButton(
                        title = connectionTitle,
                        description = stringResource(R.string.net_cfg_conn_note)
                    )
                }
                SegmentedOptionBar(
                    options = connectionOptions,
                    selected = connection,
                    maxLines = 2,
                    onSelect = { mode -> scope.launch { repository.setNetSpeedConnection(mode) } }
                )
            }

            SettingsDescription(
                text = stringResource(
                    if (hasUsageAccess) R.string.net_cfg_usage_exact else R.string.net_cfg_usage_approx
                )
            )
            if (!hasUsageAccess) {
                OutlinedButton(
                    onClick = {
                        context.safeStartActivity(
                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                            "Cannot open Usage Access settings."
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.net_cfg_usage_grant),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
