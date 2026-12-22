/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.service.SmartIslandNotificationListenerService
import com.agupta07505.smartisland.ui.glass.LocalLiquidGlass
import com.agupta07505.smartisland.ui.search.searchAnchor
import com.agupta07505.smartisland.ui.sections.AboutSection
import com.agupta07505.smartisland.ui.sections.AppShortcutsSection
import com.agupta07505.smartisland.ui.sections.AppsSection
import com.agupta07505.smartisland.ui.sections.BackupRestoreSection
import com.agupta07505.smartisland.ui.sections.CalendarSettingsCard
import com.agupta07505.smartisland.ui.sections.CustomizationsSection
import com.agupta07505.smartisland.ui.sections.DeveloperOptionsSection
import com.agupta07505.smartisland.ui.sections.FaceIdSettingsSection
import com.agupta07505.smartisland.ui.sections.GesturesSection
import com.agupta07505.smartisland.ui.sections.IdleWidgetsSettingsSection
import com.agupta07505.smartisland.ui.sections.NetSpeedSettingsCard
import com.agupta07505.smartisland.ui.sections.NotificationHistorySection
import com.agupta07505.smartisland.ui.sections.NotificationsAndPrivacySection
import com.agupta07505.smartisland.ui.sections.PermissionsSection
import com.agupta07505.smartisland.ui.sections.StatusBarHideSection
import com.agupta07505.smartisland.ui.sections.SupportSection
import com.agupta07505.smartisland.ui.sections.TimingSection
import com.agupta07505.smartisland.ui.sections.UpdatesAndDownloadsSection
import com.agupta07505.smartisland.ui.sections.WeatherSettingsCard

@Composable
internal fun DetailScreenHost(
    section: FeatureDetailSection,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    overlayGranted: Boolean,
    notificationGranted: Boolean,
    batteryIgnored: Boolean,
    bluetoothGranted: Boolean,
    onBack: () -> Unit,
    onBluetoothClick: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onNavigateTo: (FeatureDetailSection) -> Unit = {}
) {
    val isScrollableParent = section != FeatureDetailSection.NotificationHistory &&
        section != FeatureDetailSection.Apps
    val scrollModifier = if (isScrollableParent) Modifier.verticalScroll(rememberScrollState()) else Modifier
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val horizontalPad = contentSidePadding(screenWidthDp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(scrollModifier)
            .padding(horizontal = horizontalPad, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DetailHeader(section = section, onBack = onBack)

        DetailBody(
            section = section,
            settings = settings,
            repository = repository,
            overlayGranted = overlayGranted,
            notificationGranted = notificationGranted,
            batteryIgnored = batteryIgnored,
            bluetoothGranted = bluetoothGranted,
            onBluetoothClick = onBluetoothClick,
            onRefreshPermissions = onRefreshPermissions,
            onNavigateTo = onNavigateTo
        )

        if (isScrollableParent) {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DetailHeader(
    section: FeatureDetailSection,
    onBack: () -> Unit
) {
    val isGlass = LocalLiquidGlass.current
    val title = when (section) {
        FeatureDetailSection.NotificationRules -> stringResource(R.string.detail_title_notifications_privacy)
        FeatureDetailSection.AppShortcuts -> stringResource(R.string.detail_title_app_shortcuts)
        FeatureDetailSection.NotificationHistory -> stringResource(R.string.detail_title_notification_history)
        FeatureDetailSection.ColorStudio -> stringResource(R.string.detail_title_color_studio)
        FeatureDetailSection.GesturesGuide -> stringResource(R.string.detail_title_gestures_guide)
        FeatureDetailSection.PermissionsCenter -> stringResource(R.string.detail_title_permissions_center)
        FeatureDetailSection.BackupRestore -> stringResource(R.string.detail_title_backup_restore)
        FeatureDetailSection.Diagnostics -> stringResource(R.string.detail_title_diagnostics)
        FeatureDetailSection.Timing -> stringResource(R.string.detail_title_timing)
        FeatureDetailSection.Apps -> stringResource(R.string.detail_title_apps)
        FeatureDetailSection.IdleWidgets -> stringResource(R.string.idle_widgets_title)
        FeatureDetailSection.About -> stringResource(R.string.detail_title_about)
        FeatureDetailSection.UpdatesAndDownloads -> stringResource(R.string.detail_title_updates_downloads)
        FeatureDetailSection.SupportCommunity -> stringResource(R.string.detail_title_support_community)
        FeatureDetailSection.DeveloperOptions -> stringResource(R.string.detail_title_developer_options)
        FeatureDetailSection.FaceIdSettings -> stringResource(R.string.detail_title_face_id)
        FeatureDetailSection.WeatherSettings -> stringResource(R.string.weather_cfg_title)
        FeatureDetailSection.NetSpeedSettings -> stringResource(R.string.net_cfg_title)
        FeatureDetailSection.CalendarSettings -> stringResource(R.string.cal_cfg_title)
        FeatureDetailSection.StatusBarHide -> stringResource(R.string.detail_title_status_bar)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalIconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                        alpha = if (isGlass) 0.65f else 1f
                    ),
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        )
    }
}

@Composable
private fun ColumnScope.DetailBody(
    section: FeatureDetailSection,
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository,
    overlayGranted: Boolean,
    notificationGranted: Boolean,
    batteryIgnored: Boolean,
    bluetoothGranted: Boolean,
    onBluetoothClick: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onNavigateTo: (FeatureDetailSection) -> Unit
) {
    when (section) {
        FeatureDetailSection.NotificationRules -> {
            NotificationsAndPrivacySection(
                settings = settings,
                repository = repository,
                onOpenApps = { onNavigateTo(FeatureDetailSection.Apps) }
            )
        }
        FeatureDetailSection.AppShortcuts -> {
            AppShortcutsSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.NotificationHistory -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                NotificationHistorySection(settings = settings, repository = repository)
            }
        }
        FeatureDetailSection.ColorStudio -> {
            CustomizationsSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.GesturesGuide -> {
            GesturesSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.PermissionsCenter -> {
            PermissionsDetail(
                overlayGranted = overlayGranted,
                notificationGranted = notificationGranted,
                batteryIgnored = batteryIgnored,
                bluetoothGranted = bluetoothGranted,
                onBluetoothClick = onBluetoothClick,
                onRefreshPermissions = onRefreshPermissions
            )
        }
        FeatureDetailSection.BackupRestore -> {
            BackupRestoreSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.Diagnostics -> {
            DeveloperOptionsSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.Timing -> {
            TimingSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.Apps -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                AppsSection(settings = settings, repository = repository)
            }
        }
        FeatureDetailSection.IdleWidgets -> {
            IdleWidgetsSettingsSection(
                settings = settings,
                repository = repository,
                onOpenWeatherSettings = { onNavigateTo(FeatureDetailSection.WeatherSettings) },
                onOpenNetSpeedSettings = { onNavigateTo(FeatureDetailSection.NetSpeedSettings) },
                onOpenCalendarSettings = { onNavigateTo(FeatureDetailSection.CalendarSettings) }
            )
        }
        FeatureDetailSection.About -> {
            AboutSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.UpdatesAndDownloads -> {
            UpdatesAndDownloadsSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.SupportCommunity -> {
            SupportSection()
        }
        FeatureDetailSection.DeveloperOptions -> {
            DeveloperOptionsSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.FaceIdSettings -> {
            FaceIdSettingsSection(settings = settings, repository = repository)
        }
        FeatureDetailSection.WeatherSettings -> {
            WeatherSettingsCard(
                settings = settings,
                repository = repository,
                modifier = Modifier.searchAnchor("idle.weather")
            )
        }
        FeatureDetailSection.NetSpeedSettings -> {
            NetSpeedSettingsCard(
                settings = settings,
                repository = repository,
                modifier = Modifier.searchAnchor("idle.netspeed")
            )
        }
        FeatureDetailSection.CalendarSettings -> {
            CalendarSettingsCard(modifier = Modifier.searchAnchor("idle.calendar"))
        }
        FeatureDetailSection.StatusBarHide -> {
            StatusBarHideSection(settings = settings, repository = repository)
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun PermissionsDetail(
    overlayGranted: Boolean,
    notificationGranted: Boolean,
    batteryIgnored: Boolean,
    bluetoothGranted: Boolean,
    onBluetoothClick: () -> Unit,
    onRefreshPermissions: () -> Unit
) {
    val context = LocalContext.current
    PermissionsSection(
        overlayGranted = overlayGranted,
        notificationGranted = notificationGranted,
        batteryIgnored = batteryIgnored,
        bluetoothGranted = bluetoothGranted,
        onOverlayClick = {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        },
        onNotificationClick = {
            val detailIntent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS").apply {
                val component = ComponentName(context, SmartIslandNotificationListenerService::class.java)
                putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", component.flattenToString())
            }
            runCatching {
                context.startActivity(detailIntent)
            }.onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
        },
        onBatteryClick = {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(Uri.parse("package:${context.packageName}"))
                )
            }.onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        },
        onBluetoothClick = onBluetoothClick,
        onRefreshPermissions = onRefreshPermissions
    )
}
