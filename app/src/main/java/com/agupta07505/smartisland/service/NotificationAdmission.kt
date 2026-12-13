/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.IslandEvent
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.TransferKind
import com.agupta07505.smartisland.util.AppsRules
import com.agupta07505.smartisland.util.CallStyleExtras
import com.agupta07505.smartisland.util.NotificationFilter
import com.agupta07505.smartisland.util.runCatchingLogged
import com.agupta07505.smartisland.util.toIslandMode
import com.agupta07505.smartisland.util.transferKind

/**
 * Whether a notification may reach the island and whether it leaves the system shade: the disabled-event and
 * package rules, the silent check, the island-only rule. Decides and changes nothing, cancelling,
 * tracing and scheduling stay with the listener service, which hands in the live [settings]
 */
internal class NotificationAdmission(
    private val service: NotificationListenerService,
    private val settings: () -> SmartIslandSettings
) {
    fun isBlockedByDoNotDisturb(
        sbn: StatusBarNotification,
        rankingMap: RankingMap? = null,
        filterOverride: Int? = null,
        capturedRanking: CapturedNotificationRanking? = null
    ): Boolean = NotificationDndPolicy.isBlocked(service, settings(), sbn, rankingMap, filterOverride, capturedRanking)

    fun importanceOf(
        sbn: StatusBarNotification,
        rankingMap: RankingMap? = null,
        capturedRanking: CapturedNotificationRanking? = null
    ): Int? {
        if (capturedRanking != null) return capturedRanking.importance
        val rMap = rankingMap ?: runCatchingLogged(TAG, "Failed to get current ranking") { service.currentRanking }
            ?: return null
        val ranking = Ranking()
        return if (rMap.getRanking(sbn.key, ranking)) ranking.importance else null
    }

    fun isSilent(
        sbn: StatusBarNotification,
        rankingMap: RankingMap? = null,
        capturedRanking: CapturedNotificationRanking? = null
    ): Boolean = importanceOf(sbn, rankingMap, capturedRanking)?.let(NotificationModeRules::isSilentImportance) ?: false

    fun shouldSuppress(
        sbn: StatusBarNotification,
        rankingMap: RankingMap? = null,
        filterOverride: Int? = null,
        capturedRanking: CapturedNotificationRanking? = null
    ): Boolean = suppressionReason(sbn, rankingMap, filterOverride, capturedRanking) != null

    /** Rule that keeps [sbn] off the island, or null when it may be shown. */
    fun suppressionReason(
        sbn: StatusBarNotification,
        rankingMap: RankingMap? = null,
        filterOverride: Int? = null,
        capturedRanking: CapturedNotificationRanking? = null
    ): String? {
        val current = settings()
        val pm = service.packageManager
        val disabled = current.disabledEvents
        val minImportance = current.appMinImportance[sbn.packageName]
        val mode = if (disabled.isNotEmpty() || minImportance != null) {
            sbn.notification.toIslandMode(
                sbn,
                current.liveActivitiesEnabled,
                current.navigationEnabled,
                current.deviceType
            )
        } else null
        if (mode != null && disabled.isNotEmpty()) {
            val event = listenerEventFor(sbn.notification, mode, sbn.packageName)
            if (event != null && current.isEventDisabledEverywhere(event.id)) {
                return "event-disabled-everywhere(${event.id})"
            }
        }
        if (mode == IslandMode.Notification && minImportance != null) {
            val actualImportance = importanceOf(sbn, rankingMap, capturedRanking)
            if (AppsRules.isBelowMinimumImportance(actualImportance, minImportance)) {
                return "below-min-importance($actualImportance<$minImportance)"
            }
        }
        return NotificationFilter.suppressionReason(
            sbn,
            pm,
            current.liveActivitiesEnabled,
            current.navigationEnabled,
            current.disabledNotificationPackages,
            current.deviceType
        )
    }

    fun listenerEventFor(notification: Notification, mode: IslandMode, packageName: String): IslandEvent? =
        IslandEvent.forListenerMode(
            mode,
            transferKind = if (mode == IslandMode.DownloadUpload) {
                notification.transferKind(packageName)
            } else {
                TransferKind.DOWNLOAD
            }
        )

    fun shouldBeIslandOnly(notification: Notification, mode: IslandMode): Boolean =
        NotificationModeRules.isIslandOnly(mode) { CallStyleExtras.isRinging(notification) }

    fun shouldHideFromShade(notification: Notification, mode: IslandMode, packageName: String): Boolean {
        if (!shouldBeIslandOnly(notification, mode)) return false
        val event = listenerEventFor(notification, mode, packageName) ?: return true
        return !settings().isEventDisabledSomewhere(event.id)
    }

    private companion object {
        const val TAG = "SmartIslandNotificationListener"
    }
}
