/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExpandedWindowBlurRulesTest {

    @Test
    fun blurSpecOnlyEnabledWhenExpandedVisibleAndSupported() {
        fun resolve(
            expanded: Boolean = true,
            overlayVisible: Boolean = true,
            apiSupported: Boolean = true,
            crossWindowBlurEnabled: Boolean = true,
            blurEnabled: Boolean = true,
            expandProgress: Float = 1f,
            visibilityAlpha: Float = 1f,
            right: Int = 900,
            bottom: Int = 400
        ) = ExpandedWindowBlurRules.resolveBlurSpec(
            expanded = expanded,
            overlayVisible = overlayVisible,
            apiSupported = apiSupported,
            crossWindowBlurEnabled = crossWindowBlurEnabled,
            blurEnabled = blurEnabled,
            blurRadiusDp = ExpandedWindowBlurRules.DEFAULT_RADIUS_DP,
            density = 3f,
            expandProgress = expandProgress,
            visibilityAlpha = visibilityAlpha,
            windowOriginXPx = 0,
            windowOriginYPx = 36,
            boundsLeftPx = 40,
            boundsTopPx = 20,
            boundsRightPx = right,
            boundsBottomPx = bottom,
            cornerRadiusDp = 34f
        )

        assertNull(resolve(expanded = false))
        assertNull(resolve(overlayVisible = false))
        assertNull(resolve(apiSupported = false))
        assertNull(resolve(crossWindowBlurEnabled = false))
        assertNull(resolve(blurEnabled = false))
        assertNull(resolve(expandProgress = 0f))
        assertNull(resolve(visibilityAlpha = 0f))
        assertNull(resolve(right = 40))
        assertNull(resolve(bottom = 20))

        val spec = resolve()
        assertNotNull(spec)
        assertEquals(40, spec!!.leftPx)
        assertEquals(56, spec.topPx)
        assertEquals(860, spec.widthPx)
        assertEquals(380, spec.heightPx)
        assertEquals(102f, spec.cornerRadiusPx, 0.01f)
        assertEquals(120, spec.blurRadiusPx)
    }

    @Test
    fun blurRadiusAndCornersRespectBoundsAndDensity() {
        assertEquals(
            ExpandedWindowBlurRules.DEFAULT_RADIUS_DP,
            ExpandedWindowBlurRules.clampRadiusDp(Float.NaN),
            0.001f
        )
        assertEquals(
            ExpandedWindowBlurRules.MIN_RADIUS_DP,
            ExpandedWindowBlurRules.clampRadiusDp(-10f),
            0.001f
        )
        assertEquals(
            ExpandedWindowBlurRules.MAX_RADIUS_DP,
            ExpandedWindowBlurRules.clampRadiusDp(999f),
            0.001f
        )

        val smallBoxSpec = ExpandedWindowBlurRules.resolveBlurSpec(
            expanded = true,
            overlayVisible = true,
            apiSupported = true,
            crossWindowBlurEnabled = true,
            blurEnabled = true,
            blurRadiusDp = 40f,
            density = 2f,
            expandProgress = 0.5f,
            visibilityAlpha = 1f,
            windowOriginXPx = 12,
            windowOriginYPx = 24,
            boundsLeftPx = 10,
            boundsTopPx = 10,
            boundsRightPx = 50,
            boundsBottomPx = 30,
            cornerRadiusDp = 34f
        )
        assertNotNull(smallBoxSpec)
        assertEquals(22, smallBoxSpec!!.leftPx)
        assertEquals(34, smallBoxSpec.topPx)
        assertEquals(40, smallBoxSpec.widthPx)
        assertEquals(20, smallBoxSpec.heightPx)
        // Corner radius must never exceed half of the shorter box edge.
        assertEquals(10f, smallBoxSpec.cornerRadiusPx, 0.01f)
        // Half-open spring scales the 80px target blur proportionally to 40px.
        assertEquals(40, smallBoxSpec.blurRadiusPx)

        // Spring tail snaps cleanly to the exact target radius (even odd targets like 33dp * 3 = 99px).
        val springTailSpec = ExpandedWindowBlurRules.resolveBlurSpec(
            expanded = true,
            overlayVisible = true,
            apiSupported = true,
            crossWindowBlurEnabled = true,
            blurEnabled = true,
            blurRadiusDp = 33f,
            density = 3f,
            expandProgress = 0.996f,
            visibilityAlpha = 1f,
            windowOriginXPx = 0,
            windowOriginYPx = 0,
            boundsLeftPx = 0,
            boundsTopPx = 0,
            boundsRightPx = 300,
            boundsBottomPx = 200,
            cornerRadiusDp = 34f
        )
        assertNotNull(springTailSpec)
        assertEquals(99, springTailSpec!!.blurRadiusPx)

        // Mid-animation blur steps by 2px to reduce SurfaceFlinger blur-radius IPC churn (99 * 0.515 -> 51 -> 50).
        val midOddSpec = ExpandedWindowBlurRules.resolveBlurSpec(
            expanded = true,
            overlayVisible = true,
            apiSupported = true,
            crossWindowBlurEnabled = true,
            blurEnabled = true,
            blurRadiusDp = 33f,
            density = 3f,
            expandProgress = 0.515f,
            visibilityAlpha = 1f,
            windowOriginXPx = 0,
            windowOriginYPx = 0,
            boundsLeftPx = 0,
            boundsTopPx = 0,
            boundsRightPx = 300,
            boundsBottomPx = 200,
            cornerRadiusDp = 34f
        )
        assertNotNull(midOddSpec)
        assertEquals(50, midOddSpec!!.blurRadiusPx)
    }

    @Test
    fun surfaceOpacityProvidesFrostedTintAndTranslucentFallback() {
        // Collapsed pill remains untouched regardless of blur support.
        assertEquals(
            1f,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 1f,
                expandProgress = 0f,
                windowBlurEnabled = true,
                crossWindowBlurSupported = true
            ),
            0.001f
        )

        // Expanded card with active native blur reduces opaque presets so background blur shows through.
        assertEquals(
            ExpandedWindowBlurRules.ACTIVE_BLUR_MAX_SURFACE_OPACITY,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 1f,
                expandProgress = 1f,
                windowBlurEnabled = true,
                crossWindowBlurSupported = true
            ),
            0.001f
        )

        // Unsupported/disabled cross-window blur falls back to a legible translucent background.
        assertEquals(
            ExpandedWindowBlurRules.FALLBACK_TRANSLUCENT_MAX_OPACITY,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 1f,
                expandProgress = 1f,
                windowBlurEnabled = true,
                crossWindowBlurSupported = false
            ),
            0.001f
        )

        // Explicit blur surface opacity controls the expanded card directly when native blur is active.
        assertEquals(
            0.5f,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 1f,
                expandProgress = 1f,
                windowBlurEnabled = true,
                crossWindowBlurSupported = true,
                windowBlurOpacity = 0.5f
            ),
            0.001f
        )

        // Higher blur surface opacity overrides a lower collapsed pill opacity once expanded.
        assertEquals(
            0.85f,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 0.5f,
                expandProgress = 1f,
                windowBlurEnabled = true,
                crossWindowBlurSupported = true,
                windowBlurOpacity = 0.85f
            ),
            0.001f
        )

        // Fallback still preserves lower manual pill opacity when native blur is unavailable.
        assertEquals(
            0.5f,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 0.5f,
                expandProgress = 1f,
                windowBlurEnabled = true,
                crossWindowBlurSupported = false
            ),
            0.001f
        )

        // Clamp invalid/out-of-range blur surface opacity safely.
        assertEquals(
            ExpandedWindowBlurRules.ACTIVE_BLUR_MAX_SURFACE_OPACITY,
            ExpandedWindowBlurRules.clampSurfaceOpacity(Float.NaN),
            0.001f
        )
        assertEquals(
            ExpandedWindowBlurRules.MIN_SURFACE_OPACITY,
            ExpandedWindowBlurRules.clampSurfaceOpacity(0f),
            0.001f
        )
        assertEquals(1f, ExpandedWindowBlurRules.clampSurfaceOpacity(2f), 0.001f)

        // Disabling window blur leaves the configured opacity untouched.
        assertEquals(
            1f,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 1f,
                expandProgress = 1f,
                windowBlurEnabled = false,
                crossWindowBlurSupported = true
            ),
            0.001f
        )

        // Landscape split mode has no single backdrop blur window and uses the translucent fallback.
        assertEquals(
            ExpandedWindowBlurRules.FALLBACK_TRANSLUCENT_MAX_OPACITY,
            ExpandedWindowBlurRules.effectiveExpandedSurfaceOpacity(
                baseOpacity = 1f,
                expandProgress = 1f,
                windowBlurEnabled = true,
                crossWindowBlurSupported = true,
                splitLayoutActive = true
            ),
            0.001f
        )
    }

    @Test
    fun innerBackdropScrimsAndArtworkSoftenOnlyWhenNativeBlurIsActive() {
        assertEquals(
            ExpandedWindowBlurRules.ACTIVE_BLUR_SCRIM_SCALE,
            ExpandedWindowBlurRules.effectiveBackdropScrimScale(true, true),
            0.001f
        )
        assertEquals(1f, ExpandedWindowBlurRules.effectiveBackdropScrimScale(false, true), 0.001f)
        assertEquals(1f, ExpandedWindowBlurRules.effectiveBackdropScrimScale(true, false), 0.001f)
        assertEquals(1f, ExpandedWindowBlurRules.effectiveBackdropScrimScale(true, true, splitLayoutActive = true), 0.001f)

        assertEquals(
            ExpandedWindowBlurRules.ACTIVE_BLUR_NOTIFICATION_ARTWORK_ALPHA,
            ExpandedWindowBlurRules.effectiveNotificationArtworkAlpha(true, true),
            0.001f
        )
        assertEquals(
            ExpandedWindowBlurRules.DEFAULT_NOTIFICATION_ARTWORK_ALPHA,
            ExpandedWindowBlurRules.effectiveNotificationArtworkAlpha(false, true),
            0.001f
        )
        assertEquals(
            ExpandedWindowBlurRules.ACTIVE_BLUR_MUSIC_ARTWORK_ALPHA,
            ExpandedWindowBlurRules.effectiveMusicArtworkAlpha(true, true),
            0.001f
        )
        assertEquals(1f, ExpandedWindowBlurRules.effectiveMusicArtworkAlpha(true, false), 0.001f)
        assertEquals(
            ExpandedWindowBlurRules.ACTIVE_BLUR_MUSIC_SCRIM_SCALE,
            ExpandedWindowBlurRules.effectiveMusicScrimScale(true, true),
            0.001f
        )
        assertEquals(1f, ExpandedWindowBlurRules.effectiveMusicScrimScale(false, true), 0.001f)
    }

    @Test
    fun backgroundBlurOnlyModeMatchesWindowOnlySelection() {
        assertEquals(true, ExpandedWindowBlurRules.isBackgroundBlurOnly(windowBlurEnabled = true, expandedBlurEnabled = false))
        assertEquals(false, ExpandedWindowBlurRules.isBackgroundBlurOnly(windowBlurEnabled = true, expandedBlurEnabled = true))
        assertEquals(false, ExpandedWindowBlurRules.isBackgroundBlurOnly(windowBlurEnabled = false, expandedBlurEnabled = true))
        assertEquals(false, ExpandedWindowBlurRules.isBackgroundBlurOnly(windowBlurEnabled = false, expandedBlurEnabled = false))
    }

    @Test
    fun translucentShadowScaleHidesShadowUnderTranslucentSurfaces() {
        assertEquals(1f, ExpandedWindowBlurRules.translucentShadowScale(1f), 0.001f)
        assertEquals(1f, ExpandedWindowBlurRules.translucentShadowScale(0.999f), 0.001f)
        assertEquals(0f, ExpandedWindowBlurRules.translucentShadowScale(0.96f), 0.001f)
        assertEquals(0f, ExpandedWindowBlurRules.translucentShadowScale(0.88f), 0.001f)
        assertEquals(0f, ExpandedWindowBlurRules.translucentShadowScale(0.72f), 0.001f)
        assertEquals(0f, ExpandedWindowBlurRules.translucentShadowScale(0.2f), 0.001f)
        assertEquals(0f, ExpandedWindowBlurRules.translucentShadowScale(Float.NaN), 0.001f)
        val mid = ExpandedWindowBlurRules.translucentShadowScale(0.9795f)
        assertEquals(0.5f, mid, 0.01f)
    }

    @Test
    fun recommendedDefaultsApplyOnlyWhenWindowBlurTransitionsOn() {
        assertEquals(0.6f, ExpandedWindowBlurRules.ACTIVE_BLUR_MAX_SURFACE_OPACITY, 0.001f)
        assertEquals(40f, ExpandedWindowBlurRules.DEFAULT_RADIUS_DP, 0.001f)
        assertEquals(true, ExpandedWindowBlurRules.shouldApplyRecommendedWindowBlurDefaults(wasWindowBlurEnabled = false, enablesWindowBlur = true))
        assertEquals(false, ExpandedWindowBlurRules.shouldApplyRecommendedWindowBlurDefaults(wasWindowBlurEnabled = true, enablesWindowBlur = true))
        assertEquals(false, ExpandedWindowBlurRules.shouldApplyRecommendedWindowBlurDefaults(wasWindowBlurEnabled = false, enablesWindowBlur = false))
        assertEquals(false, ExpandedWindowBlurRules.shouldApplyRecommendedWindowBlurDefaults(wasWindowBlurEnabled = true, enablesWindowBlur = false))
    }
}
