/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.service

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.model.WindowBlurSurfaceSpec
import com.agupta07505.smartisland.util.AppLogRecorder
import com.agupta07505.smartisland.util.runCatchingLogged
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executor
import java.util.function.Consumer
import kotlin.math.abs

/**
 * Manages a dedicated non-touchable, non-focusable `Dialog` (`android.view.Window`) placed directly
 * beneath [SmartIslandOverlayService]'s main `islandView` in `TYPE_ACCESSIBILITY_OVERLAY` order.
 *
 * Sizing and shaping this window to match ONLY the expanded island lets Android's native
 * `Window.setBackgroundBlurRadius()` blur strictly behind the expanded island card with rounded
 * corners while keeping the rest of the screen completely clear.
 */
internal class OverlayBlurWindow(
    private val context: Context,
    private val windowManager: WindowManager
) {
    private val _crossWindowBlurSupported = MutableStateFlow(queryCrossWindowBlurEnabled(windowManager))
    val crossWindowBlurSupported: StateFlow<Boolean> = _crossWindowBlurSupported.asStateFlow()
    private val _windowAttached = MutableStateFlow(false)
    private val _blurAvailable = MutableStateFlow(false)
    val blurAvailable: StateFlow<Boolean> = _blurAvailable.asStateFlow()

    private var dialog: Dialog? = null
    private var contentView: View? = null
    private var primaryBackground: GradientDrawable? = null
    private var secondaryBackground: GradientDrawable? = null
    private var backgroundDrawable: GradientDrawable? = null
    private var blurListener: Consumer<Boolean>? = null
    private var lastSpec: WindowBlurSurfaceSpec? = null
    private var lastBlurRadiusPx: Int = 0
    private var lastCornerRadiusPx: Float = -1f

    init {
        registerBlurListener()
    }

    /**
     * Attaches the blur backing window (initially `View.GONE`, `0px` blur).
     * Must be invoked BEFORE `windowManager.addView(islandView, ...)` so this window remains below
     * the island UI in WindowManager Z-order.
     */
    fun ensureAttached() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        registerBlurListener()
        if (dialog != null) return

        val bgDrawable = roundedTransparentBackground(cornerRadiusPx = 0f)
        val altDrawable = roundedTransparentBackground(cornerRadiusPx = 0f)
        val content = View(context).apply {
            background = null
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val created = Dialog(context, R.style.Theme_SmartIsland_BlurOverlay)
        created.setCancelable(false)
        created.setCanceledOnTouchOutside(false)

        val window = created.window ?: return
        window.requestFeature(Window.FEATURE_NO_TITLE)
        window.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        window.setFormat(PixelFormat.TRANSLUCENT)
        window.setDimAmount(0f)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setWindowAnimations(0)
        window.setBackgroundDrawable(bgDrawable)
        window.addFlags(BLUR_WINDOW_FLAGS)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        created.setContentView(
            content,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        window.attributes = window.attributes.apply {
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            flags = flags or BLUR_WINDOW_FLAGS
            flags = flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            format = PixelFormat.TRANSLUCENT
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            width = 1
            height = 1
            dimAmount = 0f
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val decor = window.decorView
        clearContainerChrome(content, decor)
        decor.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val w = view.width
                val h = view.height
                if (w <= 0 || h <= 0) {
                    outline.setEmpty()
                    return
                }
                val radius = lastCornerRadiusPx.coerceIn(0f, minOf(w, h) / 2f)
                outline.setRoundRect(0, 0, w, h, radius)
            }
        }
        decor.clipToOutline = true
        decor.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Api31BlurCompat.setBackgroundBlurRadius(window, 0)
        }
        decor.visibility = View.GONE

        val shown = runCatchingLogged(TAG, "Failed to attach blur backing window") {
            created.show()
            true
        } ?: false
        if (!shown) {
            runCatching { created.dismiss() }
            return
        }

        // Dialog.show() sets DecorView visible; force back to GONE until the island expands.
        clearContainerChrome(content, decor)
        decor.visibility = View.GONE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Api31BlurCompat.setBackgroundBlurRadius(window, 0)
        }

        dialog = created
        primaryBackground = bgDrawable
        secondaryBackground = altDrawable
        backgroundDrawable = bgDrawable
        contentView = content
        lastSpec = null
        lastBlurRadiusPx = 0
        lastCornerRadiusPx = 0f
        _windowAttached.value = true
        refreshBlurAvailability()
    }

    /** Updates position, size, rounded corners, and native blur radius, or clears blur when null. */
    fun update(spec: WindowBlurSurfaceSpec?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (spec == null) {
            clearBlur()
            return
        }
        val activeDialog = dialog ?: return
        val window = activeDialog.window ?: return
        val decor = window.decorView
        val bg = backgroundDrawable ?: return
        // Same bounds, corners and radius as the frame before, and already on screen: nothing to send to the window
        if (spec == lastSpec && decor.visibility == View.VISIBLE) return

        runCatchingLogged(TAG, "Failed to update blur window") {
            val prev = lastSpec
            val sizeChanged = prev == null ||
                prev.widthPx != spec.widthPx ||
                prev.heightPx != spec.heightPx
            val boundsChanged = prev == null ||
                sizeChanged ||
                prev.leftPx != spec.leftPx ||
                prev.topPx != spec.topPx
            val cornerChanged = prev == null || abs(lastCornerRadiusPx - spec.cornerRadiusPx) > CORNER_EPSILON_PX
            if (boundsChanged) {
                val lp = window.attributes
                lp.gravity = Gravity.TOP or Gravity.START
                lp.x = spec.leftPx
                lp.y = spec.topPx
                lp.width = spec.widthPx
                lp.height = spec.heightPx
                window.attributes = lp
            }
            if (cornerChanged) {
                val nextBg = (if (bg === primaryBackground) secondaryBackground else primaryBackground)
                    ?: roundedTransparentBackground(
                        cornerRadiusPx = spec.cornerRadiusPx,
                        widthPx = spec.widthPx,
                        heightPx = spec.heightPx
                    )
                nextBg.cornerRadius = spec.cornerRadiusPx.coerceAtLeast(0f)
                nextBg.setBounds(0, 0, spec.widthPx, spec.heightPx)
                // Swapping between two drawable instances forces DecorView.updateBackgroundBlurCorners() without allocating per frame.
                window.setBackgroundDrawable(nextBg)
                backgroundDrawable = nextBg
                lastCornerRadiusPx = spec.cornerRadiusPx
                decor.invalidateOutline()
                decor.invalidate()
            } else if (sizeChanged) {
                bg.setBounds(0, 0, spec.widthPx, spec.heightPx)
                decor.invalidateOutline()
            }
            if (lastBlurRadiusPx != spec.blurRadiusPx || cornerChanged) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Api31BlurCompat.setBackgroundBlurRadius(window, spec.blurRadiusPx)
                }
                lastBlurRadiusPx = spec.blurRadiusPx
            }
            // Reveal after corner/bounds/radius updates so a newly expanded frame never flashes at stale bounds.
            if (decor.visibility != View.VISIBLE) {
                decor.visibility = View.VISIBLE
            }
            lastSpec = spec
        }
    }

    /** Disables blur immediately and hides the backing window without detaching Z-order. */
    fun clearBlur() {
        val activeDialog = dialog ?: return
        val window = activeDialog.window ?: return
        val decor = window.decorView
        if (lastSpec == null && lastBlurRadiusPx == 0 && decor.visibility == View.GONE) return
        runCatchingLogged(TAG, "Failed to clear blur window") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lastBlurRadiusPx != 0) {
                Api31BlurCompat.setBackgroundBlurRadius(window, 0)
            }
            if (decor.visibility != View.GONE) {
                decor.visibility = View.GONE
            }
        }
        lastSpec = null
        lastBlurRadiusPx = 0
        lastCornerRadiusPx = -1f
    }

    internal fun isBlurVisible(): Boolean =
        dialog?.window?.decorView?.visibility == View.VISIBLE && lastBlurRadiusPx > 0

    internal fun currentBlurRadiusPx(): Int = lastBlurRadiusPx

    internal fun currentCornerRadiusPx(): Float = lastCornerRadiusPx

    internal fun hasTransparentContentHierarchy(): Boolean {
        val content = contentView ?: return true
        val decor = dialog?.window?.decorView ?: return true
        if (content.background != null || content.elevation != 0f) return false
        var current: View? = content.parent as? View
        while (current != null && current !== decor) {
            if (current.background != null || current.elevation != 0f) return false
            current = current.parent as? View
        }
        return decor.elevation == 0f
    }

    private fun clearContainerChrome(content: View, decor: View) {
        content.background = null
        content.elevation = 0f
        var current: View? = content.parent as? View
        while (current != null && current !== decor) {
            current.background = null
            current.setPadding(0, 0, 0, 0)
            current.elevation = 0f
            current = current.parent as? View
        }
        decor.setPadding(0, 0, 0, 0)
        decor.elevation = 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            decor.isForceDarkAllowed = false
        }
    }

    private fun roundedTransparentBackground(
        cornerRadiusPx: Float,
        widthPx: Int = 0,
        heightPx: Int = 0
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(Color.TRANSPARENT)
        cornerRadius = cornerRadiusPx.coerceAtLeast(0f)
        if (widthPx > 0 && heightPx > 0) {
            setBounds(0, 0, widthPx, heightPx)
        }
    }

    /** Releases listeners and dismisses the backing window on overlay shutdown or service destroy. */
    fun destroy() {
        unregisterBlurListener()
        _windowAttached.value = false
        refreshBlurAvailability()
        val activeDialog = dialog ?: return
        dialog = null
        contentView = null
        primaryBackground = null
        secondaryBackground = null
        backgroundDrawable = null
        lastSpec = null
        lastBlurRadiusPx = 0
        lastCornerRadiusPx = -1f
        runCatchingLogged(TAG, "Failed to dismiss blur backing window") {
            val window = activeDialog.window
            if (window != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Api31BlurCompat.setBackgroundBlurRadius(window, 0)
                }
                window.decorView.visibility = View.GONE
            }
            if (activeDialog.isShowing) {
                activeDialog.dismiss()
            }
        }
    }

    private fun registerBlurListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || blurListener != null) return
        val listener = object : Consumer<Boolean> {
            override fun accept(enabled: Boolean) {
                _crossWindowBlurSupported.value = enabled
                refreshBlurAvailability()
            }
        }
        if (registerCrossWindowBlurListener(context, windowManager, listener)) {
            blurListener = listener
            _crossWindowBlurSupported.value = queryCrossWindowBlurEnabled(windowManager)
            refreshBlurAvailability()
        }
    }

    private fun refreshBlurAvailability() {
        _blurAvailable.value = _crossWindowBlurSupported.value && _windowAttached.value
    }

    private fun unregisterBlurListener() {
        val listener = blurListener ?: return
        blurListener = null
        unregisterCrossWindowBlurListener(windowManager, listener)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private object Api31BlurCompat {
        fun isCrossWindowBlurEnabled(wm: WindowManager): Boolean = wm.isCrossWindowBlurEnabled

        fun addCrossWindowBlurEnabledListener(
            wm: WindowManager,
            executor: Executor,
            listener: Consumer<Boolean>
        ) {
            wm.addCrossWindowBlurEnabledListener(executor, listener)
        }

        fun removeCrossWindowBlurEnabledListener(
            wm: WindowManager,
            listener: Consumer<Boolean>
        ) {
            wm.removeCrossWindowBlurEnabledListener(listener)
        }

        fun setBackgroundBlurRadius(window: Window, radiusPx: Int) {
            window.setBackgroundBlurRadius(radiusPx)
        }
    }

    companion object {
        private const val TAG = "OverlayBlurWindow"
        /**
         * A corner change below this is not worth a new window background: the spring's long tail moves the radius by
         * fractions of a pixel for many frames
         */
        private const val CORNER_EPSILON_PX = 0.75f
        private const val BLUR_WINDOW_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        fun queryCrossWindowBlurEnabled(windowManager: WindowManager?): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && windowManager != null) {
                return runCatching { Api31BlurCompat.isCrossWindowBlurEnabled(windowManager) }.getOrDefault(false)
            }
            return false
        }

        fun isSupported(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
            val wm = context.applicationContext.getSystemService(WindowManager::class.java)
            return queryCrossWindowBlurEnabled(wm)
        }

        fun registerCrossWindowBlurListener(
            context: Context,
            windowManager: WindowManager?,
            listener: Consumer<Boolean>
        ): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && windowManager != null) {
                val executor = ContextCompat.getMainExecutor(context)
                return runCatching {
                    Api31BlurCompat.addCrossWindowBlurEnabledListener(windowManager, executor, listener)
                    true
                }.getOrElse { error ->
                    AppLogRecorder.w(TAG, "Could not register cross-window blur listener", error)
                    false
                }
            }
            return false
        }

        fun unregisterCrossWindowBlurListener(
            windowManager: WindowManager?,
            listener: Consumer<Boolean>
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && windowManager != null) {
                runCatching { Api31BlurCompat.removeCrossWindowBlurEnabledListener(windowManager, listener) }
            }
        }
    }
}
