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
    const val ACTIVE_BLUR_MAX_SURFACE_OPACITY = 0.6f

    /** Maximum surface alpha when native blur is requested/unavailable so the card stays translucent. */
    const val FALLBACK_TRANSLUCENT_MAX_OPACITY = 0.88f

    /** Minimum allowed surface opacity when native window blur is active. */
    const val MIN_SURFACE_OPACITY = 0.2f

    /** Opacity below which native RenderNode shadows are hidden so they cannot bleed under a translucent card. */
    const val SHADOW_FADE_START_OPACITY = 0.96f

    /** Full shadow opacity threshold matching opaque surface rendering. */
    const val SHADOW_FULL_OPACITY = 0.999f

    /** Scales drop shadow strength down to zero for translucent expanded surfaces to avoid inner shadow artifacts. */
    fun translucentShadowScale(surfaceOpacity: Float): Float {
        if (!surfaceOpacity.isFinite()) return 0f
        if (surfaceOpacity >= SHADOW_FULL_OPACITY) return 1f
        if (surfaceOpacity <= SHADOW_FADE_START_OPACITY) return 0f
        return ((surfaceOpacity - SHADOW_FADE_START_OPACITY) / (SHADOW_FULL_OPACITY - SHADOW_FADE_START_OPACITY))
            .coerceIn(0f, 1f)
    }

    /** Inner notification card scrim multiplier when native window blur is active so live blur shows through. */
    const val ACTIVE_BLUR_SCRIM_SCALE = 0.28f

    /** Inner notification artwork alpha when native window blur is active. */
    const val ACTIVE_BLUR_NOTIFICATION_ARTWORK_ALPHA = 0.22f

    /** Default inner notification artwork alpha when native window blur is inactive. */
    const val DEFAULT_NOTIFICATION_ARTWORK_ALPHA = 0.38f

    /** Inner music artwork alpha when native window blur is active so live blur shows through. */
    const val ACTIVE_BLUR_MUSIC_ARTWORK_ALPHA = 0.42f

    /** Inner music scrim multiplier when native window blur is active. */
    const val ACTIVE_BLUR_MUSIC_SCRIM_SCALE = 0.32f

    fun clampRadiusDp(radiusDp: Float): Float =
        if (!radiusDp.isFinite()) DEFAULT_RADIUS_DP else radiusDp.coerceIn(MIN_RADIUS_DP, MAX_RADIUS_DP)

    fun clampSurfaceOpacity(opacity: Float): Float =
        if (!opacity.isFinite()) ACTIVE_BLUR_MAX_SURFACE_OPACITY else opacity.coerceIn(MIN_SURFACE_OPACITY, 1f)

    /** True when enabling native background blur from a disabled state should apply recommended defaults. */
    fun shouldApplyRecommendedWindowBlurDefaults(
        wasWindowBlurEnabled: Boolean,
        enablesWindowBlur: Boolean
    ): Boolean = !wasWindowBlurEnabled && enablesWindowBlur

    /**
     * True when native background blur is enabled without card artwork blur (`ExpandedBlurMode.Background`).
     * In this mode, inner card artwork, radial glows, scrims, and gradients are hidden so only the
     * native frosted window blur is visible behind the expanded island.
     */
    fun isBackgroundBlurOnly(
        windowBlurEnabled: Boolean,
        expandedBlurEnabled: Boolean
    ): Boolean = windowBlurEnabled && !expandedBlurEnabled

    /**
     * Resolves expanded surface opacity without altering collapsed pill opacity (`expandProgress == 0f`).
     *
     * When native window blur is active, the expanded card eases toward [windowBlurOpacity] (default
     * [ACTIVE_BLUR_MAX_SURFACE_OPACITY]) so the user can dial how see-through the frosted surface is.
     * When native blur is unsupported (API < 31 or `isCrossWindowBlurEnabled == false`) or inactive
     * in split layout, it falls back to at most [FALLBACK_TRANSLUCENT_MAX_OPACITY]. Users who turn
     * window blur off keep their configured [baseOpacity].
     */
    fun effectiveExpandedSurfaceOpacity(
        baseOpacity: Float,
        expandProgress: Float,
        windowBlurEnabled: Boolean,
        crossWindowBlurSupported: Boolean,
        splitLayoutActive: Boolean = false,
        windowBlurOpacity: Float = ACTIVE_BLUR_MAX_SURFACE_OPACITY
    ): Float {
        val clampedBase = baseOpacity.coerceIn(0f, 1f)
        if (!windowBlurEnabled) return clampedBase
        val progress = expandProgress.coerceIn(0f, 1f)
        if (progress <= 0f) return clampedBase
        val expandedTarget = if (crossWindowBlurSupported && !splitLayoutActive) {
            clampSurfaceOpacity(windowBlurOpacity)
        } else {
            minOf(clampedBase, FALLBACK_TRANSLUCENT_MAX_OPACITY)
        }
        return clampedBase + (expandedTarget - clampedBase) * progress
    }

    /** Scales the inner notification backdrop dark scrim down while live window blur is rendering. */
    fun effectiveBackdropScrimScale(
        windowBlurEnabled: Boolean,
        crossWindowBlurSupported: Boolean,
        splitLayoutActive: Boolean = false
    ): Float = if (windowBlurEnabled && crossWindowBlurSupported && !splitLayoutActive) {
        ACTIVE_BLUR_SCRIM_SCALE
    } else {
        1f
    }

    /** Softens the inner notification artwork image alpha while live window blur is rendering. */
    fun effectiveNotificationArtworkAlpha(
        windowBlurEnabled: Boolean,
        crossWindowBlurSupported: Boolean,
        splitLayoutActive: Boolean = false
    ): Float = if (windowBlurEnabled && crossWindowBlurSupported && !splitLayoutActive) {
        ACTIVE_BLUR_NOTIFICATION_ARTWORK_ALPHA
    } else {
        DEFAULT_NOTIFICATION_ARTWORK_ALPHA
    }

    /** Softens the open music card's album artwork alpha while live window blur is rendering. */
    fun effectiveMusicArtworkAlpha(
        windowBlurEnabled: Boolean,
        crossWindowBlurSupported: Boolean,
        splitLayoutActive: Boolean = false
    ): Float = if (windowBlurEnabled && crossWindowBlurSupported && !splitLayoutActive) {
        ACTIVE_BLUR_MUSIC_ARTWORK_ALPHA
    } else {
        1f
    }

    /** Softens the open music card's vertical dark scrim while live window blur is rendering. */
    fun effectiveMusicScrimScale(
        windowBlurEnabled: Boolean,
        crossWindowBlurSupported: Boolean,
        splitLayoutActive: Boolean = false
    ): Float = if (windowBlurEnabled && crossWindowBlurSupported && !splitLayoutActive) {
        ACTIVE_BLUR_MUSIC_SCRIM_SCALE
    } else {
        1f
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
        val rawFactor = progress * alpha
        if (rawFactor <= 0.01f) return null
        // Snap the spring tail to exact target blur so the final frames stop triggering blur-radius updates.
        val factor = if (rawFactor >= 0.995f) 1f else rawFactor

        val targetBlurPx = clampRadiusDp(blurRadiusDp) * density
        val rawBlurPx = (targetBlurPx * factor).roundToInt().coerceAtLeast(0)
        if (rawBlurPx <= 0) return null
        // Step by 2px mid-animation to cut SurfaceFlinger blur-radius IPC churn while landing on the exact target.
        val blurRadiusPx = if (factor < 1f && rawBlurPx >= 2) rawBlurPx and 1.inv() else rawBlurPx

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
