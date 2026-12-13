/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

/** Pure pass-through rules and down/repeat/up consistency for hardware volume keys. */
data class VolumeKeyContext(
    val enabled: Boolean,
    val volumeEventEnabled: Boolean,
    val replaceSystemVolumePanel: Boolean,
    val inCallOrRinging: Boolean,
    val lockScreenActive: Boolean,
    val screenInteractive: Boolean,
    val cameraAppInFront: Boolean,
    val talkBackActive: Boolean,
    val appExcluded: Boolean
)

object VolumeKeyRules {
    const val KEYCODE_VOLUME_UP = 24
    const val KEYCODE_VOLUME_DOWN = 25
    const val KEYCODE_VOLUME_MUTE = 164

    const val ACTION_DOWN = 0
    const val ACTION_UP = 1

    fun isVolumeKey(keyCode: Int): Boolean =
        keyCode == KEYCODE_VOLUME_UP || keyCode == KEYCODE_VOLUME_DOWN || keyCode == KEYCODE_VOLUME_MUTE

    fun directionForKey(keyCode: Int): VolumeDirection? = when (keyCode) {
        KEYCODE_VOLUME_UP -> VolumeDirection.Up
        KEYCODE_VOLUME_DOWN -> VolumeDirection.Down
        KEYCODE_VOLUME_MUTE -> VolumeDirection.Muted
        else -> null
    }

    /**
     * Intercept hardware volume keys only when Smart Island replaces the panel AND no system bypass
     * condition applies (incoming/active call, lock screen, screen off, camera app, TalkBack, or excluded app).
     */
    fun shouldIntercept(ctx: VolumeKeyContext): Boolean =
        ctx.enabled &&
            ctx.volumeEventEnabled &&
            ctx.replaceSystemVolumePanel &&
            !ctx.inCallOrRinging &&
            !ctx.lockScreenActive &&
            ctx.screenInteractive &&
            !ctx.cameraAppInFront &&
            !ctx.talkBackActive &&
            !ctx.appExcluded
}

/**
 * Tracks a single active volume key press across ACTION_DOWN, key repeats, and ACTION_UP so key
 * consumption stays paired cleanly and any exception falls back to pass-through.
 */
class VolumeKeyPressTracker {
    private var takenDownKeyCode: Int? = null

    fun onKey(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        ctx: VolumeKeyContext,
        onAdjust: (keyCode: Int, repeatCount: Int) -> Boolean
    ): Boolean {
        if (!VolumeKeyRules.isVolumeKey(keyCode)) return false
        return try {
            when (action) {
                VolumeKeyRules.ACTION_DOWN -> handleDown(keyCode, repeatCount, ctx, onAdjust)
                VolumeKeyRules.ACTION_UP -> handleUp(keyCode)
                else -> false
            }
        } catch (_: Exception) {
            takenDownKeyCode = null
            false
        }
    }

    private fun handleDown(
        keyCode: Int,
        repeatCount: Int,
        ctx: VolumeKeyContext,
        onAdjust: (keyCode: Int, repeatCount: Int) -> Boolean
    ): Boolean {
        if (repeatCount == 0) {
            if (!VolumeKeyRules.shouldIntercept(ctx)) {
                takenDownKeyCode = null
                return false
            }
            val handled = onAdjust(keyCode, 0)
            takenDownKeyCode = if (handled) keyCode else null
            return handled
        }
        if (takenDownKeyCode != keyCode) return false
        if (!VolumeKeyRules.shouldIntercept(ctx)) {
            takenDownKeyCode = null
            return false
        }
        return onAdjust(keyCode, repeatCount)
    }

    private fun handleUp(keyCode: Int): Boolean {
        val taken = takenDownKeyCode == keyCode
        if (taken) takenDownKeyCode = null
        return taken
    }

    fun reset() {
        takenDownKeyCode = null
    }
}
