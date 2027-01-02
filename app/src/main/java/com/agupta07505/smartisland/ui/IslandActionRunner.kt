/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import android.content.Context
import androidx.compose.foundation.layout.size
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.model.SwipeAction
import com.agupta07505.smartisland.util.HapticStrength

/**
 * Runs a swipe / long-press action with the island's current callbacks, 1 place for the action logic instead of a
 * copy per gesture branch, see [executeSwipeAction]
 */
internal class IslandActionRunner(
    private val context: Context,
    private val wiring: IslandWiring
) {
    fun run(action: SwipeAction, notification: IslandNotification?) {
        executeSwipeAction(
            action = action,
            currentNotification = notification,
            context = context,
            hapticStrength = HapticStrength.fromId(wiring.view.settings.hapticStrength),
            onDismiss = wiring.actions.card.dismiss,
            onDismissAll = wiring.actions.card.dismissAll,
            onToggle = wiring.actions.expand.toggle,
            onOpenNotification = wiring.actions.card.open,
            onOpenFloatingWindow = wiring.actions.system.openFloatingWindow,
            onOpenNotificationShade = wiring.actions.system.openNotificationShade,
            onPageSelected = wiring.actions.card.selectPage,
            notificationsSize = wiring.view.notifications.size,
            currentIndex = wiring.view.selectedIndex,
            onSwitchEvent = wiring.actions.card.switchEvent,
            onSwitchNotification = wiring.actions.card.switchNotification,
            onSwitchSibling = wiring.actions.sibling.switchSibling,
            onTogglePillHidden = wiring.actions.idle.togglePillHidden
        )
    }

    /** Long press on a pill: no-op for None, always unhides a user-hidden pill, no extra haptic (hold already buzzed). */
    fun runLongPress(action: SwipeAction) {
        if (wiring.view.pillHidden) {
            wiring.actions.idle.togglePillHidden()
            return
        }
        if (action == SwipeAction.None) return
        val currentNotification = wiring.view.notifications.getOrNull(wiring.view.selectedIndex)
        executeSwipeAction(
            action = action,
            currentNotification = currentNotification,
            context = context,
            onDismiss = wiring.actions.card.dismiss,
            onDismissAll = wiring.actions.card.dismissAll,
            onToggle = wiring.actions.expand.toggle,
            onOpenNotification = wiring.actions.card.open,
            onOpenFloatingWindow = wiring.actions.system.openFloatingWindow,
            onOpenNotificationShade = wiring.actions.system.openNotificationShade,
            onPageSelected = wiring.actions.card.selectPage,
            notificationsSize = wiring.view.notifications.size,
            currentIndex = wiring.view.selectedIndex,
            onSwitchEvent = wiring.actions.card.switchEvent,
            onSwitchNotification = wiring.actions.card.switchNotification,
            onSwitchSibling = wiring.actions.sibling.switchSibling,
            onTogglePillHidden = wiring.actions.idle.togglePillHidden,
            playHaptic = false
        )
    }
}
