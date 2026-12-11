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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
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
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.ui.SettingsGroupTitle
import com.agupta07505.smartisland.ui.components.InfoDescriptionButton
import com.agupta07505.smartisland.ui.components.CollapsibleCard
import com.agupta07505.smartisland.ui.components.StatusBadgePill
import com.agupta07505.smartisland.ui.glass.Card
import com.agupta07505.smartisland.ui.glass.Switch
import com.agupta07505.smartisland.ui.semanticColors
import com.agupta07505.smartisland.util.ShizukuManager
import com.agupta07505.smartisland.util.StatusBarHider
import com.agupta07505.smartisland.util.StatusBarReapplier
import com.agupta07505.smartisland.util.StatusBarSwitch
import com.agupta07505.smartisland.util.StatusBarSystemIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shizuku readiness, in the order the user has to fix it. */
internal enum class ShizukuReadiness { NotInstalled, NotRunning, NoPermission, Ready }

internal fun shizukuReadiness(context: Context): ShizukuReadiness = when {
    !ShizukuManager.isInstalled(context) -> ShizukuReadiness.NotInstalled
    !ShizukuManager.isBinderAvailable() -> ShizukuReadiness.NotRunning
    !ShizukuManager.hasPermission() -> ShizukuReadiness.NoPermission
    else -> ShizukuReadiness.Ready
}

internal fun statusBarSystemIconLabel(icon: StatusBarSystemIcon): String = when (icon) {
    StatusBarSystemIcon.Battery -> "Battery"
    StatusBarSystemIcon.Wifi -> "Wi-Fi"
    StatusBarSystemIcon.MobileSignal -> "Mobile signal"
    StatusBarSystemIcon.MobileData -> "Mobile data type (4G, 5G)"
    StatusBarSystemIcon.Bluetooth -> "Bluetooth"
    StatusBarSystemIcon.Alarm -> "Alarm"
    StatusBarSystemIcon.Vpn -> "VPN"
    StatusBarSystemIcon.Airplane -> "Airplane mode"
    StatusBarSystemIcon.Hotspot -> "Hotspot"
    StatusBarSystemIcon.Location -> "Location"
    StatusBarSystemIcon.DoNotDisturb -> "Do not disturb"
    StatusBarSystemIcon.Cast -> "Cast"
    StatusBarSystemIcon.Nfc -> "NFC"
    StatusBarSystemIcon.Vibrate -> "Vibrate"
    StatusBarSystemIcon.Mute -> "Mute"
    StatusBarSystemIcon.Headset -> "Headset"
    StatusBarSystemIcon.Privacy -> "Microphone and camera"
    StatusBarSystemIcon.Sync -> "Sync"
    StatusBarSystemIcon.WorkProfile -> "Work profile"
    StatusBarSystemIcon.AutoRotate -> "Auto-rotate screen"
    StatusBarSystemIcon.Firewall -> "Firewall"
    StatusBarSystemIcon.Ethernet -> "Ethernet"
    StatusBarSystemIcon.DataSaver -> "Data saver"
    StatusBarSystemIcon.CallStrength -> "Call strength"
    StatusBarSystemIcon.Roaming -> "Roaming indicator"
    StatusBarSystemIcon.HdCalling -> "HD calling (VoLTE/VoNR)"
    StatusBarSystemIcon.WifiCalling -> "Wi-Fi calling (VoWiFi)"
}

internal fun statusBarStateLabel(
    hidden: Boolean,
    readiness: ShizukuReadiness,
    status: StatusBarReapplier.Status,
    dynamic: Boolean = false
): String = when {
    !hidden -> "Off"
    readiness != ShizukuReadiness.Ready || status == StatusBarReapplier.Status.ShizukuLost -> "Needs Shizuku"
    status == StatusBarReapplier.Status.Failed -> "Failed"
    status == StatusBarReapplier.Status.Applied -> "Hidden"
    dynamic -> "Standby"
    else -> "Applying…"
}

@Composable
fun StatusBarHideSection(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by StatusBarReapplier.shared.collectAsState()

    // Shizuku can start or stop while this screen is open
    var readiness by remember { mutableStateOf(shizukuReadiness(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            readiness = shizukuReadiness(context)
            delay(1_500L)
        }
    }
    val restoringState = remember { mutableStateOf(false) }

    fun explainShizuku() {
        when (readiness) {
            ShizukuReadiness.NoPermission -> ShizukuManager.requestPermission()
            ShizukuReadiness.NotInstalled -> context.showToast("Install Shizuku and start it first.", long = true)
            else -> context.showToast("Shizuku is not running. Start it, then try again.", long = true)
        }
    }

    val stateLabel = statusBarStateLabel(settings.statusBarHidden, readiness, status, settings.statusBarHideDynamic)
    val needsShizuku = readiness != ShizukuReadiness.Ready

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusBarHeaderBlock(stateLabel = stateLabel)
            if (needsShizuku) {
                ShizukuNeededBlock(readiness = readiness)
            }
            HideSwitchBlock(
                settings = settings,
                repository = repository,
                scope = scope,
                status = status,
                needsShizuku = needsShizuku,
                context = context,
                explainShizuku = { explainShizuku() }
            )
            DynamicHideBlock(settings = settings, repository = repository, scope = scope)
            WhatToHideBlock(settings = settings, repository = repository, scope = scope)
            KeepAfterRebootBlock(settings = settings, repository = repository, scope = scope)
            RestoreBlock(
                repository = repository,
                scope = scope,
                context = context,
                needsShizuku = needsShizuku,
                restoringState = restoringState
            )
        }
    }
}

@Composable
private fun StatusBarHeaderBlock(stateLabel: String) {
    val semantic = MaterialTheme.semanticColors
    val (bg, fg, dot) = when (stateLabel) {
        "Hidden" -> Triple(semantic.successContainer, semantic.onSuccessContainer, semantic.success)
        "Standby" -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.secondary
        )
        "Failed", "Needs Shizuku" -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outline
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsGroupTitle(
            text = stringResource(R.string.status_bar_hide_title),
            description = stringResource(R.string.status_bar_hide_desc)
        )
        StatusBadgePill(
            text = stateLabel,
            containerColor = bg,
            contentColor = fg,
            dotColor = dot
        )
    }
}

@Composable
private fun ShizukuNeededBlock(readiness: ShizukuReadiness) {
    Text(
        text = when (readiness) {
            ShizukuReadiness.NotInstalled -> "Shizuku is not installed. This feature needs it."
            ShizukuReadiness.NotRunning -> "Shizuku is installed but not running. Start it to use this feature."
            else -> "Shizuku is running but has not been given permission to Smart Island."
        },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.error
    )
    if (readiness == ShizukuReadiness.NoPermission) {
        OutlinedButton(onClick = { ShizukuManager.requestPermission() }, modifier = Modifier.fillMaxWidth()) {
            Text("Grant Shizuku permission")
        }
    }
}

@Composable
private fun HideSwitchBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    status: StatusBarReapplier.Status,
    needsShizuku: Boolean,
    context: Context,
    explainShizuku: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Hide status bar",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Switch(
            checked = settings.statusBarHidden,
            onCheckedChange = { value ->
                if (value && needsShizuku) {
                    explainShizuku()
                } else {
                    scope.launch { StatusBarSwitch.set(repository, value, "settings", context) }
                }
            }
        )
    }
    if (settings.statusBarHidden && status == StatusBarReapplier.Status.Failed) {
        Text(
            text = "The last attempt failed. It is retried on the next screen on and every 30 seconds.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun DynamicHideBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.status_bar_dynamic_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.status_bar_dynamic_beta_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    InfoDescriptionButton(
                        title = stringResource(R.string.status_bar_dynamic_title),
                        description = stringResource(R.string.status_bar_dynamic_desc)
                    )
                }
            }
            Switch(
                checked = settings.statusBarHideDynamic,
                onCheckedChange = { value -> scope.launch { repository.setStatusBarHideDynamic(value) } }
            )
        }
        Text(
            text = stringResource(R.string.status_bar_dynamic_beta_warning),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WhatToHideBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope
) {
    Text(
        text = "What to hide",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    StatusBarSwitchRow(
        label = "Notification icons",
        checked = settings.statusBarHideNotificationIcons,
        onChange = { value -> scope.launch { repository.setStatusBarHideNotificationIcons(value) } }
    )
    StatusBarSwitchRow(
        label = "Clock",
        checked = settings.statusBarHideClock,
        onChange = { value -> scope.launch { repository.setStatusBarHideClock(value) } }
    )
    StatusBarSwitchRow(
        label = "System icons",
        checked = settings.statusBarHideAllSystemIcons,
        infoDescription = stringResource(R.string.status_bar_all_system_icons_note),
        onChange = { value ->
            scope.launch {
                // Turning "all" off starts from every icon hidden
                if (!value && settings.statusBarHiddenSystemIcons.isEmpty()) {
                    repository.setStatusBarHiddenSystemIcons(StatusBarSystemIcon.entries.map { it.key }.toSet())
                }
                repository.setStatusBarHideAllSystemIcons(value)
            }
        }
    )
    if (!settings.statusBarHideAllSystemIcons) {
        val selectedCount = StatusBarSystemIcon.entries.count { it.key in settings.statusBarHiddenSystemIcons }
        CollapsibleCard(
            title = stringResource(R.string.status_bar_choose_icons_title),
            stateKey = "status_bar_system_icons_list",
            summary = stringResource(R.string.status_bar_choose_icons_summary, selectedCount, StatusBarSystemIcon.entries.size),
            framed = false
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusBarSystemIcon.entries.forEach { icon ->
                    StatusBarSwitchRow(
                        label = statusBarSystemIconLabel(icon),
                        checked = icon.key in settings.statusBarHiddenSystemIcons,
                        onChange = { value -> scope.launch { repository.setStatusBarSystemIconHidden(icon.key, value) } },
                        compact = true
                    )
                }
            }
        }
    }
    if (settings.statusBarHidden && settings.statusBarPlan().isEmpty) {
        Text(
            text = "Nothing is selected, so the status bar is left as it is.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun KeepAfterRebootBlock(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope
) {
    val title = stringResource(R.string.status_bar_keep_after_reboot_title)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        InfoDescriptionButton(
            title = title,
            description = stringResource(R.string.status_bar_keep_after_reboot_desc)
        )
        Switch(
            checked = settings.statusBarHidePersistent,
            onCheckedChange = { value -> scope.launch { repository.setStatusBarHidePersistent(value) } }
        )
    }
}

@Composable
private fun RestoreBlock(
    repository: SmartIslandSettingsRepository,
    scope: CoroutineScope,
    context: Context,
    needsShizuku: Boolean,
    restoringState: MutableState<Boolean>
) {
    var restoring by restoringState
    val restoreTitle = stringResource(R.string.status_bar_restore_title)
    val title = if (restoring) stringResource(R.string.status_bar_restore_progress) else restoreTitle
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = {
                if (needsShizuku) {
                    // Switch the setting off anyway
                    scope.launch { repository.setStatusBarHidden(false) }
                    context.showToast(
                        "Turned off. The status bar is restored as soon as Shizuku is available.",
                        long = true
                    )
                } else {
                    restoring = true
                    scope.launch {
                        repository.setStatusBarHidden(false)
                        val result = StatusBarHider.restore(context)
                        restoring = false
                        context.showToast(
                            if (result.isSuccess) "Status bar restored to the system default." else "Restore failed. Try again.",
                            long = true
                        )
                    }
                }
            },
            enabled = !restoring,
            modifier = Modifier.weight(1f)
        ) {
            Text(title)
        }
        InfoDescriptionButton(
            title = restoreTitle,
            description = stringResource(R.string.status_bar_restore_desc)
        )
    }
}

@Composable
private fun StatusBarSwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    compact: Boolean = false,
    infoDescription: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
            fontWeight = if (compact) FontWeight.Normal else FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (!infoDescription.isNullOrBlank()) {
            InfoDescriptionButton(title = label, description = infoDescription)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
