/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.NotificationManager
import android.content.Context
import com.agupta07505.smartisland.model.DndModes

/** Whether Do Not Disturb or a mode is on, for system events posted without a context at hand. */
object DoNotDisturbState {
    @Volatile private var notificationManager: NotificationManager? = null

    fun init(context: Context) {
        notificationManager = context.applicationContext.getSystemService(NotificationManager::class.java)
    }

    fun isOn(): Boolean {
        val manager = notificationManager ?: return false
        val filter = quietly { manager.currentInterruptionFilter } ?: return false
        return DndModes.filterActive(filter)
    }
}
