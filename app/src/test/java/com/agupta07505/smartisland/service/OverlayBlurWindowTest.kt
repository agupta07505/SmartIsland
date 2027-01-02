/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.service

import android.app.Application
import android.content.Context
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.agupta07505.smartisland.model.WindowBlurSurfaceSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.function.Consumer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OverlayBlurWindowTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun reactsToCrossWindowBlurStateChangesAndUnregistersOnDestroy() {
        val listenerSlot = slot<Consumer<Boolean>>()
        val removedSlot = slot<Consumer<Boolean>>()
        val mockWm = mockk<WindowManager>(relaxed = true)
        every { mockWm.isCrossWindowBlurEnabled } returns true
        every { mockWm.addCrossWindowBlurEnabledListener(any(), capture(listenerSlot)) } returns Unit
        every { mockWm.removeCrossWindowBlurEnabledListener(capture(removedSlot)) } returns Unit

        val blurWindow = OverlayBlurWindow(context, mockWm)
        assertTrue(blurWindow.crossWindowBlurSupported.value)
        assertFalse(blurWindow.blurAvailable.value)

        blurWindow.ensureAttached()
        assertTrue(blurWindow.blurAvailable.value)

        listenerSlot.captured.accept(false)
        assertFalse(blurWindow.crossWindowBlurSupported.value)
        assertFalse(blurWindow.blurAvailable.value)

        listenerSlot.captured.accept(true)
        assertTrue(blurWindow.crossWindowBlurSupported.value)
        assertTrue(blurWindow.blurAvailable.value)

        blurWindow.destroy()
        assertFalse(blurWindow.blurAvailable.value)
        verify(exactly = 1) { mockWm.removeCrossWindowBlurEnabledListener(any()) }
        assertSame(listenerSlot.captured, removedSlot.captured)
    }

    @Test
    fun attachUpdateAndClearLifecycleTransitionsCleanly() {
        val wm = context.getSystemService(WindowManager::class.java)
        val blurWindow = OverlayBlurWindow(context, wm)

        assertFalse(blurWindow.isBlurVisible())
        blurWindow.ensureAttached()
        assertFalse(blurWindow.isBlurVisible())
        assertTrue(blurWindow.hasTransparentContentHierarchy())
        assertEquals(0, blurWindow.currentBlurRadiusPx())

        blurWindow.update(
            WindowBlurSurfaceSpec(
                leftPx = 30,
                topPx = 48,
                widthPx = 960,
                heightPx = 420,
                cornerRadiusPx = 96f,
                blurRadiusPx = 120
            )
        )
        assertTrue(blurWindow.isBlurVisible())
        assertEquals(120, blurWindow.currentBlurRadiusPx())
        assertEquals(96f, blurWindow.currentCornerRadiusPx(), 0.01f)

        // Identical spec is a no-op; pure translation keeps corners/blur intact; corner changes update cleanly.
        blurWindow.update(
            WindowBlurSurfaceSpec(
                leftPx = 30,
                topPx = 48,
                widthPx = 960,
                heightPx = 420,
                cornerRadiusPx = 96f,
                blurRadiusPx = 120
            )
        )
        blurWindow.update(
            WindowBlurSurfaceSpec(
                leftPx = 45,
                topPx = 52,
                widthPx = 960,
                heightPx = 420,
                cornerRadiusPx = 96f,
                blurRadiusPx = 120
            )
        )
        assertEquals(96f, blurWindow.currentCornerRadiusPx(), 0.01f)
        blurWindow.update(
            WindowBlurSurfaceSpec(
                leftPx = 45,
                topPx = 52,
                widthPx = 960,
                heightPx = 420,
                cornerRadiusPx = 72f,
                blurRadiusPx = 100
            )
        )
        assertEquals(72f, blurWindow.currentCornerRadiusPx(), 0.01f)
        assertEquals(100, blurWindow.currentBlurRadiusPx())

        blurWindow.clearBlur()
        assertFalse(blurWindow.isBlurVisible())
        assertEquals(0, blurWindow.currentBlurRadiusPx())
        assertEquals(-1f, blurWindow.currentCornerRadiusPx(), 0.01f)

        blurWindow.update(null)
        assertFalse(blurWindow.isBlurVisible())

        blurWindow.destroy()
        assertFalse(blurWindow.blurAvailable.value)
        assertFalse(blurWindow.isBlurVisible())

        // Re-attaching after overlay stop cleanly restores blur availability and remains collapsed until updated.
        blurWindow.ensureAttached()
        assertFalse(blurWindow.isBlurVisible())
        blurWindow.destroy()
        assertFalse(blurWindow.blurAvailable.value)
    }
}
