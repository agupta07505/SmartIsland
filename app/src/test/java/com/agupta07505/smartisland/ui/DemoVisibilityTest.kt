/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui

import com.agupta07505.smartisland.ui.search.SearchTarget
import com.agupta07505.smartisland.ui.search.buildSettingsSearchIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoVisibilityTest {
    @Test
    fun hiddenDemoTabFallsBackToStudio() {
        assertEquals(StudioTab.Studio, StudioTab.Demo.visibleTab(showDemoSection = false))
        assertEquals(StudioTab.Demo, StudioTab.Demo.visibleTab(showDemoSection = true))
        assertEquals(StudioTab.Position, StudioTab.Position.visibleTab(showDemoSection = false))
    }

    @Test
    fun demoIsOnlySearchableWhenEnabled() {
        val stringFor = { id: Int -> "string-$id" }

        assertFalse(
            buildSettingsSearchIndex(showDemoSection = false, str = stringFor)
                .any { it.target == SearchTarget.Tab(StudioTab.Demo) }
        )
        assertTrue(
            buildSettingsSearchIndex(showDemoSection = true, str = stringFor)
                .any { it.target == SearchTarget.Tab(StudioTab.Demo) }
        )
    }
}
