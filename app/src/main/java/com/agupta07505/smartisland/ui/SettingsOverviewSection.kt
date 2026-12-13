/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.ui.components.ClickableRowItem
import com.agupta07505.smartisland.ui.components.CollapsibleCard
import com.agupta07505.smartisland.ui.components.SectionHeaderLabel
import com.agupta07505.smartisland.ui.search.SettingsSearchEntry
import com.agupta07505.smartisland.ui.search.SettingsSearchField
import com.agupta07505.smartisland.ui.search.SettingsSearchResults
import com.agupta07505.smartisland.ui.sections.AppThemeOptions
import com.agupta07505.smartisland.ui.sections.IslandFontMixSection
import com.agupta07505.smartisland.ui.sections.IslandFontPicker
import com.agupta07505.smartisland.ui.sections.shizukuReadiness
import com.agupta07505.smartisland.ui.sections.statusBarStateLabel
import com.agupta07505.smartisland.util.StatusBarReapplier

@Composable
internal fun SettingsOverviewSection(
    settings: SmartIslandSettings,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchResults: List<SettingsSearchEntry>,
    onSearchPick: (SettingsSearchEntry) -> Unit,
    overlayGranted: Boolean,
    notificationGranted: Boolean,
    batteryIgnored: Boolean,
    onThemeModeChange: (String) -> Unit,
    onLiquidGlassChange: (Boolean) -> Unit,
    onMaterialYouChange: (Boolean) -> Unit,
    onAccentChange: (Long) -> Unit,
    onIslandFontChange: (String) -> Unit,
    onFontMixChange: (Boolean, String, String, String) -> Unit,
    onNavigateTo: (FeatureDetailSection) -> Unit
) {
    val canEnable = overlayGranted && notificationGranted

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        SettingsSearchField(
            query = searchQuery,
            onQueryChange = onSearchQueryChange
        )

        if (searchQuery.isNotBlank()) {
            SettingsSearchResults(
                query = searchQuery,
                results = searchResults,
                onPick = onSearchPick
            )
        } else {
            AppearanceGroup(
                settings = settings,
                onThemeModeChange = onThemeModeChange,
                onLiquidGlassChange = onLiquidGlassChange,
                onMaterialYouChange = onMaterialYouChange,
                onAccentChange = onAccentChange,
                onIslandFontChange = onIslandFontChange,
                onFontMixChange = onFontMixChange,
                onNavigateTo = onNavigateTo
            )
            NotificationsAndAppsGroup(
                settings = settings,
                onNavigateTo = onNavigateTo
            )
            BehaviorGroup(
                settings = settings,
                onNavigateTo = onNavigateTo
            )
            SystemGroup(
                settings = settings,
                canEnable = canEnable,
                batteryIgnored = batteryIgnored,
                onNavigateTo = onNavigateTo
            )
        }
    }
}

@Composable
private fun AppearanceGroup(
    settings: SmartIslandSettings,
    onThemeModeChange: (String) -> Unit,
    onLiquidGlassChange: (Boolean) -> Unit,
    onMaterialYouChange: (Boolean) -> Unit,
    onAccentChange: (Long) -> Unit,
    onIslandFontChange: (String) -> Unit,
    onFontMixChange: (Boolean, String, String, String) -> Unit,
    onNavigateTo: (FeatureDetailSection) -> Unit
) {
    SettingsCategoryGroup(title = stringResource(R.string.category_appearance_controls)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            ThemeModeSelector(selected = settings.themeMode, onSelected = onThemeModeChange)
        }

        GroupRowDivider()

        CollapsibleCard(
            title = stringResource(R.string.app_colors_title),
            stateKey = "settings_appearance_colors",
            summary = if (settings.materialYou) stringResource(R.string.app_colors_summary_dynamic)
            else stringResource(R.string.app_colors_summary_custom),
            infoDescription = stringResource(R.string.app_colors_info),
            icon = Icons.Rounded.Palette,
            framed = false
        ) {
            AppThemeOptions(
                settings = settings,
                onLiquidGlassChange = onLiquidGlassChange,
                onMaterialYouChange = onMaterialYouChange,
                onAccentChange = onAccentChange
            )
        }

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_color_studio_title),
            infoDescription = stringResource(R.string.card_color_studio_desc),
            icon = Icons.Rounded.Palette,
            iconTint = MaterialTheme.colorScheme.secondary,
            value = stringResource(R.string.card_color_studio_status, (settings.opacity * 100).toInt()),
            onClick = { onNavigateTo(FeatureDetailSection.ColorStudio) }
        )

        GroupRowDivider()

        CollapsibleCard(
            title = stringResource(R.string.island_font_title),
            stateKey = "settings_appearance_fonts",
            summary = stringResource(R.string.card_island_font_summary),
            infoDescription = stringResource(R.string.island_font_info),
            icon = Icons.Rounded.FontDownload,
            framed = false
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandFontPicker(selected = settings.islandFont, onSelected = onIslandFontChange)
                IslandFontMixSection(settings = settings, onChange = onFontMixChange)
            }
        }
    }
}

@Composable
private fun NotificationsAndAppsGroup(
    settings: SmartIslandSettings,
    onNavigateTo: (FeatureDetailSection) -> Unit
) {
    SettingsCategoryGroup(title = stringResource(R.string.category_notifications_apps)) {
        ClickableRowItem(
            label = stringResource(R.string.card_notifications_privacy_title),
            infoDescription = stringResource(R.string.card_notifications_privacy_desc),
            icon = Icons.Rounded.Notifications,
            iconTint = MaterialTheme.colorScheme.primary,
            value = if (settings.showOnLockScreen) stringResource(R.string.card_notifications_privacy_status_lock) else null,
            onClick = { onNavigateTo(FeatureDetailSection.NotificationRules) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_apps_title),
            infoDescription = stringResource(R.string.card_apps_subtitle),
            icon = Icons.Rounded.Apps,
            iconTint = MaterialTheme.colorScheme.secondary,
            onClick = { onNavigateTo(FeatureDetailSection.Apps) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_notification_history_title),
            infoDescription = stringResource(R.string.card_notification_history_desc),
            icon = Icons.Rounded.History,
            iconTint = MaterialTheme.colorScheme.tertiary,
            value = if (settings.enableNotificationHistory) stringResource(R.string.card_notification_history_status_active) else null,
            onClick = { onNavigateTo(FeatureDetailSection.NotificationHistory) }
        )
    }
}

@Composable
private fun BehaviorGroup(
    settings: SmartIslandSettings,
    onNavigateTo: (FeatureDetailSection) -> Unit
) {
    SettingsCategoryGroup(title = stringResource(R.string.category_behavior_island)) {
        ClickableRowItem(
            label = stringResource(R.string.card_gestures_guide_title),
            infoDescription = stringResource(R.string.card_gestures_guide_desc),
            icon = Icons.Rounded.Gesture,
            iconTint = MaterialTheme.colorScheme.primary,
            onClick = { onNavigateTo(FeatureDetailSection.GesturesGuide) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_timing_title),
            infoDescription = stringResource(R.string.card_timing_subtitle),
            icon = Icons.Rounded.Timer,
            iconTint = MaterialTheme.colorScheme.secondary,
            onClick = { onNavigateTo(FeatureDetailSection.Timing) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.idle_widgets_title),
            infoDescription = stringResource(R.string.card_idle_widgets_subtitle),
            icon = Icons.Rounded.Widgets,
            iconTint = MaterialTheme.colorScheme.tertiary,
            value = if (settings.idleWidgetsEnabled) stringResource(R.string.status_active) else null,
            onClick = { onNavigateTo(FeatureDetailSection.IdleWidgets) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_app_shortcuts_title),
            infoDescription = stringResource(R.string.card_app_shortcuts_desc),
            icon = Icons.Rounded.Tune,
            iconTint = MaterialTheme.colorScheme.primary,
            value = if (settings.enableAppShortcuts) {
                stringResource(R.string.card_app_shortcuts_status, settings.shortcutPackages.size)
            } else null,
            onClick = { onNavigateTo(FeatureDetailSection.AppShortcuts) }
        )
    }
}

@Composable
private fun SystemGroup(
    settings: SmartIslandSettings,
    canEnable: Boolean,
    batteryIgnored: Boolean,
    onNavigateTo: (FeatureDetailSection) -> Unit
) {
    val semantic = MaterialTheme.semanticColors
    val context = LocalContext.current
    val statusBarStatus = StatusBarReapplier.shared.collectAsStateWithLifecycle().value

    val (permTint, permBadgeText, permBadgeBg, permBadgeFg) = when {
        !canEnable -> QuadPerm(
            semantic.warning,
            stringResource(R.string.status_action_required),
            semantic.warningContainer,
            semantic.onWarningContainer
        )
        !batteryIgnored -> QuadPerm(
            semantic.warning,
            stringResource(R.string.status_recommended),
            semantic.warningContainer,
            semantic.onWarningContainer
        )
        else -> QuadPerm(
            semantic.success,
            null,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
    }

    SettingsCategoryGroup(title = stringResource(R.string.category_system_core)) {
        ClickableRowItem(
            label = stringResource(R.string.card_permissions_setup_title),
            infoDescription = stringResource(R.string.card_permissions_setup_desc),
            icon = Icons.Rounded.Shield,
            iconTint = permTint,
            value = permBadgeText,
            valueContainerColor = permBadgeBg,
            valueTextColor = permBadgeFg,
            onClick = { onNavigateTo(FeatureDetailSection.PermissionsCenter) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_status_bar_title),
            infoDescription = stringResource(R.string.card_status_bar_subtitle),
            icon = Icons.Rounded.VisibilityOff,
            iconTint = MaterialTheme.colorScheme.secondary,
            value = if (settings.statusBarHidden) {
                statusBarStateLabel(
                    context = context,
                    hidden = true,
                    readiness = shizukuReadiness(context),
                    status = statusBarStatus,
                    dynamic = settings.statusBarHideDynamic
                )
            } else null,
            onClick = { onNavigateTo(FeatureDetailSection.StatusBarHide) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_backup_restore_title),
            infoDescription = stringResource(R.string.backup_overview_desc),
            icon = Icons.Rounded.SettingsBackupRestore,
            iconTint = MaterialTheme.colorScheme.primary,
            onClick = { onNavigateTo(FeatureDetailSection.BackupRestore) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_updates_downloads_title),
            infoDescription = stringResource(R.string.card_updates_downloads_desc),
            icon = Icons.Rounded.Download,
            iconTint = MaterialTheme.colorScheme.tertiary,
            onClick = { onNavigateTo(FeatureDetailSection.UpdatesAndDownloads) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_developer_options_title),
            infoDescription = stringResource(R.string.card_developer_options_desc),
            icon = Icons.Rounded.Code,
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = { onNavigateTo(FeatureDetailSection.DeveloperOptions) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_support_requests_title),
            infoDescription = stringResource(R.string.card_support_requests_desc),
            icon = Icons.Rounded.People,
            iconTint = MaterialTheme.colorScheme.secondary,
            onClick = { onNavigateTo(FeatureDetailSection.SupportCommunity) }
        )

        GroupRowDivider()

        ClickableRowItem(
            label = stringResource(R.string.card_about_title),
            infoDescription = stringResource(R.string.card_about_subtitle),
            icon = Icons.Rounded.Info,
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = { onNavigateTo(FeatureDetailSection.About) }
        )
    }
}

@Composable
private fun SettingsCategoryGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionHeaderLabel(text = title)
        SettingsCard {
            content()
        }
    }
}

@Composable
private fun GroupRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
    )
}

private data class QuadPerm(
    val tint: Color,
    val badge: String?,
    val badgeBg: Color,
    val badgeFg: Color
)
