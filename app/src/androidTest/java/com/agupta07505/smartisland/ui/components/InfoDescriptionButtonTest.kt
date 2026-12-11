/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.agupta07505.smartisland.ui.sections.ToggleRowItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class InfoDescriptionButtonTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun tappingInfoShowsDescriptionAndCloseDismissesIt() {
        compose.setContent {
            MaterialTheme {
                InfoDescriptionButton(
                    title = "Colors",
                    description = "Choose how Smart Island looks."
                )
            }
        }

        compose.onNodeWithContentDescription("More information about Colors").performClick()
        compose.onNodeWithText("Colors").assertExists()
        compose.onNodeWithText("Choose how Smart Island looks.").assertExists()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Choose how Smart Island looks.").assertDoesNotExist()
    }

    @Test
    fun toggleRowMovesItsDescriptionBehindTheInfoButton() {
        val toggleCount = AtomicInteger()
        compose.setContent {
            MaterialTheme {
                ToggleRowItem(
                    title = "Show notifications",
                    subtitle = "Display new alerts in Smart Island.",
                    icon = Icons.Rounded.Notifications,
                    checked = true,
                    onCheckedChange = { toggleCount.incrementAndGet() }
                )
            }
        }

        compose.onNodeWithText("Display new alerts in Smart Island.").assertDoesNotExist()
        compose.onNodeWithContentDescription("More information about Show notifications").performClick()
        assertEquals(0, toggleCount.get())
        compose.onNodeWithText("Display new alerts in Smart Island.").assertExists()
    }

    @Test
    fun clickableRowMovesItsSubtitleBehindTheInfoButton() {
        val clickCount = AtomicInteger()
        compose.setContent {
            MaterialTheme {
                ClickableRowItem(
                    label = "App shortcuts",
                    subtitle = "Open pinned apps from Smart Island.",
                    icon = Icons.Rounded.Apps,
                    onClick = { clickCount.incrementAndGet() }
                )
            }
        }

        compose.onNodeWithText("Open pinned apps from Smart Island.").assertDoesNotExist()
        compose.onNodeWithContentDescription("More information about App shortcuts").performClick()
        assertEquals(0, clickCount.get())
        compose.onNodeWithText("Open pinned apps from Smart Island.").assertExists()
    }
}
