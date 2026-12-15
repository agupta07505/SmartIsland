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

private enum class StatusBarBadgeTone { Success, Secondary, Error, Neutral }

private fun statusBarBadgeTone(
    hidden: Boolean,
    readiness: ShizukuReadiness,
    status: StatusBarReapplier.Status,
    dynamic: Boolean
): StatusBarBadgeTone = when {
    !hidden -> StatusBarBadgeTone.Neutral
    readiness != ShizukuReadiness.Ready || status == StatusBarReapplier.Status.ShizukuLost -> StatusBarBadgeTone.Error
    status == StatusBarReapplier.Status.Failed -> StatusBarBadgeTone.Error
    status == StatusBarReapplier.Status.Applied -> StatusBarBadgeTone.Success
    dynamic -> StatusBarBadgeTone.Secondary
    else -> StatusBarBadgeTone.Neutral
}

internal fun shizukuReadiness(context: Context): ShizukuReadiness = when {
    !ShizukuManager.isInstalled(context) -> ShizukuReadiness.NotInstalled
    !ShizukuManager.isBinderAvailable() -> ShizukuReadiness.NotRunning
    !ShizukuManager.hasPermission() -> ShizukuReadiness.NoPermission
    else -> ShizukuReadiness.Ready
}

internal fun statusBarSystemIconLabel(context: Context, icon: StatusBarSystemIcon): String = when (icon) {
    StatusBarSystemIcon.Battery -> context.getString(R.string.sbi_battery)
    StatusBarSystemIcon.Wifi -> context.getString(R.string.utility_wifi)
    StatusBarSystemIcon.MobileSignal -> context.getString(R.string.sbi_mobile_signal)
    StatusBarSystemIcon.MobileData -> context.getString(R.string.sbi_mobile_data)
    StatusBarSystemIcon.Bluetooth -> context.getString(R.string.utility_bluetooth)
    StatusBarSystemIcon.Alarm -> context.getString(R.string.sbi_alarm)
    StatusBarSystemIcon.Vpn -> "VPN"
    StatusBarSystemIcon.Airplane -> context.getString(R.string.sbi_airplane)
    StatusBarSystemIcon.Hotspot -> context.getString(R.string.utility_hotspot)
    StatusBarSystemIcon.Location -> context.getString(R.string.sbi_location)
    StatusBarSystemIcon.DoNotDisturb -> context.getString(R.string.sbi_dnd)
    StatusBarSystemIcon.Cast -> context.getString(R.string.sbi_cast)
    StatusBarSystemIcon.Nfc -> "NFC"
    StatusBarSystemIcon.Vibrate -> context.getString(R.string.sbi_vibrate)
    StatusBarSystemIcon.Mute -> context.getString(R.string.sbi_mute)
    StatusBarSystemIcon.Headset -> context.getString(R.string.sbi_headset)
    StatusBarSystemIcon.Privacy -> context.getString(R.string.sbi_privacy)
    StatusBarSystemIcon.Sync -> context.getString(R.string.sbi_sync)
    StatusBarSystemIcon.WorkProfile -> context.getString(R.string.sbi_work)
    StatusBarSystemIcon.AutoRotate -> context.getString(R.string.sbi_autorotate)
    StatusBarSystemIcon.Firewall -> context.getString(R.string.sbi_firewall)
    StatusBarSystemIcon.Ethernet -> "Ethernet"
    StatusBarSystemIcon.DataSaver -> context.getString(R.string.sbi_datasaver)
    StatusBarSystemIcon.CallStrength -> context.getString(R.string.sbi_callstrength)
    StatusBarSystemIcon.Roaming -> context.getString(R.string.sbi_roaming)
    StatusBarSystemIcon.HdCalling -> context.getString(R.string.sbi_hdcalling)
    StatusBarSystemIcon.WifiCalling -> context.getString(R.string.sbi_wificalling)
}

internal fun statusBarStateLabel(
    context: Context,
    hidden: Boolean,
    readiness: ShizukuReadiness,
    status: StatusBarReapplier.Status,
    dynamic: Boolean = false
): String = when {
    !hidden -> context.getString(R.string.status_bar_tile_off)
    readiness != ShizukuReadiness.Ready || status == StatusBarReapplier.Status.ShizukuLost -> context.getString(R.string.status_bar_tile_needs_shizuku)
    status == StatusBarReapplier.Status.Failed -> context.getString(R.string.status_bar_tile_failed)
    status == StatusBarReapplier.Status.Applied -> context.getString(R.string.status_bar_tile_hidden)
    dynamic -> context.getString(R.string.sb_state_standby)
    else -> context.getString(R.string.status_bar_tile_applying)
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
            ShizukuReadiness.NotInstalled -> context.showToast(context.getString(R.string.sb_install_shizuku), long = true)
            else -> context.showToast(context.getString(R.string.sb_shizuku_not_running_toast), long = true)
        }
    }

    val stateLabel = statusBarStateLabel(context, settings.statusBarHidden, readiness, status, settings.statusBarHideDynamic)
    val badgeTone = statusBarBadgeTone(settings.statusBarHidden, readiness, status, settings.statusBarHideDynamic)
    val needsShizuku = readiness != ShizukuReadiness.Ready

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusBarHeaderBlock(stateLabel = stateLabel, badgeTone = badgeTone)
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
private fun StatusBarHeaderBlock(stateLabel: String, badgeTone: StatusBarBadgeTone) {
    val semantic = MaterialTheme.semanticColors
    val (bg, fg, dot) = when (badgeTone) {
        StatusBarBadgeTone.Success -> Triple(semantic.successContainer, semantic.onSuccessContainer, semantic.success)
        StatusBarBadgeTone.Secondary -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.secondary
        )
        StatusBarBadgeTone.Error -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error
        )
        StatusBarBadgeTone.Neutral -> Triple(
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
            ShizukuReadiness.NotInstalled -> stringResource(R.string.sb_needs_install)
            ShizukuReadiness.NotRunning -> stringResource(R.string.sb_needs_start)
            else -> stringResource(R.string.sb_needs_permission)
        },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.error
    )
    if (readiness == ShizukuReadiness.NoPermission) {
        OutlinedButton(onClick = { ShizukuManager.requestPermission() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sb_grant_permission))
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
            text = stringResource(R.string.status_bar_tile_label),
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
            text = stringResource(R.string.sb_last_failed),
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
        text = stringResource(R.string.sb_what_to_hide),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    StatusBarSwitchRow(
        label = stringResource(R.string.sb_notification_icons),
        checked = settings.statusBarHideNotificationIcons,
        onChange = { value -> scope.launch { repository.setStatusBarHideNotificationIcons(value) } }
    )
    StatusBarSwitchRow(
        label = stringResource(R.string.sb_clock),
        checked = settings.statusBarHideClock,
        onChange = { value -> scope.launch { repository.setStatusBarHideClock(value) } }
    )
    StatusBarSwitchRow(
        label = stringResource(R.string.sb_system_icons),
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
        val context = LocalContext.current
        CollapsibleCard(
            title = stringResource(R.string.status_bar_choose_icons_title),
            stateKey = "status_bar_system_icons_list",
            summary = stringResource(R.string.status_bar_choose_icons_summary, selectedCount, StatusBarSystemIcon.entries.size),
            framed = false
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusBarSystemIcon.entries.forEach { icon ->
                    StatusBarSwitchRow(
                        label = statusBarSystemIconLabel(context, icon),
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
            text = stringResource(R.string.sb_nothing_selected),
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
                        context.getString(R.string.sb_turned_off_restore),
                        long = true
                    )
                } else {
                    restoring = true
                    scope.launch {
                        repository.setStatusBarHidden(false)
                        val result = StatusBarHider.restore(context)
                        restoring = false
                        context.showToast(
                            if (result.isSuccess) context.getString(R.string.sb_restored) else context.getString(R.string.sb_restore_failed),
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
