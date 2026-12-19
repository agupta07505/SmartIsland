/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

import kotlin.math.roundToInt

/**
 * Window-space geometry and blur radius resolved for the native `Window.setBackgroundBlurRadius()`
 * layer positioned behind the expanded island.
 */
internal data class WindowBlurSurfaceSpec(
    val leftPx: Int,
    val topPx: Int,
    val widthPx: Int,
    val heightPx: Int,
    val cornerRadiusPx: Float,
    val blurRadiusPx: Int
)

/** Pure rules for expanded-only native background blur and its translucent fallback. */
internal object ExpandedWindowBlurRules {
    const val DEFAULT_RADIUS_DP = 40f
    const val MIN_RADIUS_DP = 4f
    const val MAX_RADIUS_DP = 60f

    /** Maximum surface alpha when native blur is actively rendering beneath the expanded island. */
    const val ACTIVE_BLUR_MAX_SURFACE_OPACITY = 0.72f

    /** Maximum surface alpha when native blur is requested/unavailable so the card stays translucent. */
    const val FALLBACK_TRANSLUCENT_MAX_OPACITY = 0.88f

    fun clampRadiusDp(radiusDp: Float): Float =
        if (!radiusDp.isFinite()) DEFAULT_RADIUS_DP else radiusDp.coerceIn(MIN_RADIUS_DP, MAX_RADIUS_DP)

    /**
     * Resolves expanded surface opacity without altering collapsed pill opacity (`expandProgress == 0f`).
     *
     * When native window blur is active, opaque presets ease down to [ACTIVE_BLUR_MAX_SURFACE_OPACITY]
     * so live blurred content remains visible through the island. When native blur is unsupported
     * (API < 31 or `isCrossWindowBlurEnabled == false`) or inactive in split layout, it falls back
     * to [FALLBACK_TRANSLUCENT_MAX_OPACITY]. Users who turn window blur off or pick a lower manual
     * opacity keep their configured value.
     */
    fun effectiveExpandedSurfaceOpacity(
        baseOpacity: Float,
        expandProgress: Float,
        windowBlurEnabled: Boolean,
        crossWindowBlurSupported: Boolean,
        splitLayoutActive: Boolean = false
    ): Float {
        val clampedBase = baseOpacity.coerceIn(0f, 1f)
        if (!windowBlurEnabled) return clampedBase
        val progress = expandProgress.coerceIn(0f, 1f)
        if (progress <= 0f) return clampedBase
        val targetCap = if (crossWindowBlurSupported && !splitLayoutActive) {
            ACTIVE_BLUR_MAX_SURFACE_OPACITY
        } else {
            FALLBACK_TRANSLUCENT_MAX_OPACITY
        }
        val expandedTarget = minOf(clampedBase, targetCap)
        return clampedBase + (expandedTarget - clampedBase) * progress
    }

    /**
     * Computes exact screen-coordinate bounds, corner radius, and blur radius in pixels,
     * returning `null` whenever blur must be disabled (collapsed, hidden, unsupported, or zero-sized).
     */
    fun resolveBlurSpec(
        expanded: Boolean,
        overlayVisible: Boolean,
        apiSupported: Boolean,
        crossWindowBlurEnabled: Boolean,
        blurEnabled: Boolean,
        blurRadiusDp: Float,
        density: Float,
        expandProgress: Float,
        visibilityAlpha: Float,
        windowOriginXPx: Int,
        windowOriginYPx: Int,
        boundsLeftPx: Int,
        boundsTopPx: Int,
        boundsRightPx: Int,
        boundsBottomPx: Int,
        cornerRadiusDp: Float
    ): WindowBlurSurfaceSpec? {
        if (!expanded || !overlayVisible || !apiSupported || !crossWindowBlurEnabled || !blurEnabled) {
            return null
        }
        if (density <= 0f || !density.isFinite()) return null
        val widthPx = boundsRightPx - boundsLeftPx
        val heightPx = boundsBottomPx - boundsTopPx
        if (widthPx <= 0 || heightPx <= 0) return null

        val progress = expandProgress.coerceIn(0f, 1f)
        val alpha = visibilityAlpha.coerceIn(0f, 1f)
        val factor = progress * alpha
        if (factor <= 0.01f) return null

        val targetBlurPx = clampRadiusDp(blurRadiusDp) * density
        val blurRadiusPx = (targetBlurPx * factor).roundToInt().coerceAtLeast(0)
        if (blurRadiusPx <= 0) return null

        val maxCornerPx = minOf(widthPx, heightPx) / 2f
        val rawCornerPx = if (cornerRadiusDp.isFinite()) cornerRadiusDp.coerceAtLeast(0f) * density else 0f
        val cornerRadiusPx = rawCornerPx.coerceAtMost(maxCornerPx)

        return WindowBlurSurfaceSpec(
            leftPx = windowOriginXPx + boundsLeftPx,
            topPx = windowOriginYPx + boundsTopPx,
            widthPx = widthPx,
            heightPx = heightPx,
            cornerRadiusPx = cornerRadiusPx,
            blurRadiusPx = blurRadiusPx
        )
    }
}
