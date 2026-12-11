/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.SwipeAction
import com.agupta07505.smartisland.ui.SettingsCard
import com.agupta07505.smartisland.ui.components.CollapsibleCard
import com.agupta07505.smartisland.ui.glass.Card

private data class GestureLine(val icon: ImageVector, val gesture: String, val result: String)

private data class GestureGroup(val title: String, val note: String?, val lines: List<GestureLine>)

@Composable
private fun actionText(id: String, default: SwipeAction, enabled: Boolean): String =
    if (!enabled) "Off (switched off above)" else getSwipeActionTitle(SwipeAction.fromId(id, default))

@Composable
private fun gestureGroups(settings: SmartIslandSettings): List<GestureGroup> {
    val pill = settings.enablePillSwipeActions
    val card = settings.enableSwipeActions
    val longPress = SwipeAction.fromId(settings.longPressAction, SwipeAction.TogglePill)
    val longPressTitle = getSwipeActionTitle(longPress)
    val longPressText = if (settings.enableAppShortcuts) {
        "On an icon: a vibration and soft glow tell you it is ready; lift to open your quick-launch apps (see Quick-launch window below), or swipe left or right to animate the current event again. In the middle band: $longPressTitle. " +
            "If the middle band is clear of the camera hole, press and hold anywhere on the pill to open the apps. In landscape, pressing and holding the pill always opens them."
    } else {
        "$longPressTitle, anywhere on the pill."
    }
    return listOf(
        GestureGroup(
            title = "Small pill",
            note = "Three touch areas: the icon on the left, the empty middle area over the camera spot, and the icon or value on the right. Swipes follow your finger—pull back before letting go to cancel.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap an icon (left or right)", "Expands that event. On an auto-hidden pill, it brings the pill back."),
                GestureLine(
                    Icons.Rounded.TouchApp, "Tap the middle area",
                    "Portrait, with cards active: clears every card at once. " +
                        "With only an idle widget or nothing active: brings back cards the idle timeout hid, if any. " +
                        "Landscape: tapping anywhere on the pill expands it."
                ),
                GestureLine(Icons.Rounded.Swipe, "Swipe left",
                    actionText(settings.pillSwipeLeftAction, SwipeAction.PreviousNotification, pill)),
                GestureLine(Icons.Rounded.Swipe, "Swipe right",
                    actionText(settings.pillSwipeRightAction, SwipeAction.NextNotification, pill)),
                GestureLine(Icons.Rounded.ArrowUpward, "Swipe up",
                    actionText(settings.pillSwipeUpAction, SwipeAction.DismissCurrent, pill)),
                GestureLine(Icons.Rounded.TouchApp, "Press and hold", longPressText),
            )
        ),
        GestureGroup(
            title = "Camera hole",
            note = "When the pill doesn't cover your camera hole, the hole gets its own touch spot. If the pill covers the hole, the middle area rules above apply. Notch mode covers it as well.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap the camera hole", "Does nothing so accidental taps never open or close cards."),
                GestureLine(Icons.Rounded.TouchApp, "Press and hold the camera hole", "Runs $longPressTitle (never opens quick-launch apps)."),
                GestureLine(Icons.Rounded.TouchApp, "Tap or hold the middle (when covered)", "Tap puts cards away, hold runs $longPressTitle, and icons on either side expand."),
            )
        ),
        GestureGroup(
            title = "Extra notification bubbles",
            note = "Smaller bubbles beside the main pill that show other active events.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap the second bubble", "Switches to that event and expands the island if closed."),
                GestureLine(Icons.Rounded.TouchApp, "Tap the second bubble when a card has multiple alerts", "Shows three lines and opens the list of that app's other notifications. Tap again to close."),
                GestureLine(Icons.Rounded.TouchApp, "Tap the third bubble", "Switches to that event and expands the island if closed."),
                GestureLine(Icons.Rounded.TouchApp, "Landscape: pill beside an open card", "Tap swaps to the other saved card. Supports swipes and hold like the main pill."),
            )
        ),
        GestureGroup(
            title = "Idle circle",
            note = "The small circle shown when nothing is active (mostly in landscape).",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap", "Brings back cards hidden by the idle timeout. In landscape with a card open, one tap puts all cards away."),
                GestureLine(Icons.Rounded.TouchApp, "Press and hold", "Runs $longPressTitle (hides or shows the pill by default)."),
            )
        ),
        GestureGroup(
            title = "Idle widgets (clock, weather, etc.)",
            note = "Shown on the pill when no card is active.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap the icon or value", "Opens the small widget card. Tap again to close it."),
                GestureLine(Icons.Rounded.TouchApp, "Tap the middle area", "Brings back hidden cards if any."),
                GestureLine(Icons.Rounded.TouchApp, "Tap outside the widget card", "Closes it."),
                GestureLine(Icons.Rounded.Swipe, "Swipe the widget pill", "Works even if pill swipes are turned off."),
            )
        ),
        GestureGroup(
            title = "Hidden pill",
            note = "After hiding with a long press or Auto-hide. Its spot stays tappable.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap its spot", "Brings back an auto-hidden pill, restores timed-out cards, or expands active cards."),
            )
        ),
        GestureGroup(
            title = "Expanded card",
            note = "Touch anywhere on the open card.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap the card", "Opens the app the card came from."),
                GestureLine(Icons.Rounded.TouchApp, "Tap the middle of the top edge", "Closes the card and puts it away. Press and hold there runs $longPressTitle. Side icons switch cards."),
                GestureLine(Icons.Rounded.TouchApp, "Tap outside the card", "Closes open pictures or lists first, then collapses back into the small pill."),
                GestureLine(Icons.Rounded.ArrowUpward, "Swipe up",
                    actionText(settings.swipeUpAction, SwipeAction.DismissCurrent,
                    card) + ". Inside a multi-step card it goes back one step first."),
                GestureLine(Icons.Rounded.DeleteSweep, "Hold, then swipe up",
                    actionText(settings.swipeHoldUpAction, SwipeAction.DismissAll,
                    card) + ". Hold briefly until you feel a vibration, then swipe."),
                GestureLine(Icons.Rounded.ArrowDownward, "Swipe down", "Shows full text, photos, or stickers when available."),
                GestureLine(Icons.Rounded.Swipe, "Swipe left",
                    actionText(settings.swipeLeftAction, SwipeAction.None, card)),
                GestureLine(Icons.Rounded.Swipe, "Swipe right",
                    actionText(settings.swipeRightAction, SwipeAction.None, card)),
                GestureLine(Icons.Rounded.ArrowDownward, "Pull the bottom handle", "Pull down the handle at the bottom edge to open the app in a floating window."),
            )
        ),
        GestureGroup(
            title = "Reading long messages & viewing images",
            note = "Swipe down steps through full text, preview, thumbnails, and full-size photos. Normal card swipes pause while viewing steps.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap the arrow", "Opens the next step or views a thumbnail at full size."),
                GestureLine(Icons.Rounded.ArrowDownward, "Swipe down", "Moves one step deeper into the message or photo."),
                GestureLine(Icons.Rounded.ArrowUpward, "Swipe up", "Goes back one step without dismissing the notification."),
                GestureLine(Icons.Rounded.Swipe, "Swipe left or right", "Ignored here so scrolling doesn't trigger accidental actions."),
                GestureLine(Icons.Rounded.TouchApp, "Tap a photo", "Opens the photo at full size without launching the app."),
                GestureLine(Icons.Rounded.ArrowUpward, "Scroll long text", "Scrolls the message normally without triggering swipes."),
            )
        ),
        GestureGroup(
            title = "Multiple cards from the same app",
            note = "Opened by tapping the second bubble when an app has several alerts.",
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap a row", "Switches to that notification card."),
                GestureLine(Icons.Rounded.Swipe, "Drag on the list", "Scrolls through the notifications."),
                GestureLine(Icons.Rounded.TouchApp, "Tap the second bubble again or outside", "Closes the list."),
            )
        ),
        GestureGroup(
            title = "Quick-launch window",
            note = "Opened by the long press above (App Shortcuts must be on). With no cards on the island, any drag in it belongs to the window.",
            lines = listOf(
                GestureLine(Icons.Rounded.ArrowUpward, "Swipe up or down", "Switches between your apps and the Utilities page, and loops."),
                GestureLine(Icons.Rounded.Swipe, "Swipe left or right", "Switches between Apps and Recents (when Recents is on)."),
                GestureLine(Icons.Rounded.TouchApp, "Tap an app", "Opens it full screen."),
                GestureLine(Icons.Rounded.TouchApp, "Long press an app", "App info, Floating window or Split screen. Keep dragging to move it or drop it on another app to make a folder."),
                GestureLine(Icons.Rounded.TouchApp, "Tap outside", "Closes the window."),
            )
        ),
        GestureGroup(
            title = "Utilities page",
            note = null,
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, "Tap a tile", "Runs it: flashlight, Wi-Fi, timer, stopwatch and the rest. The timer asks for a length first."),
                GestureLine(Icons.Rounded.ArrowUpward, "Swipe on a scrolling widget's edge", "A widget that scrolls up and down keeps its own swipes, so use the thin strip on its left or right edge to go back to the apps page."),
            )
        ),
    )
}

/** Full list of gestures, grouped by where they happen. */
@Composable
fun GestureReferenceCard(settings: SmartIslandSettings) {
    val groups = gestureGroups(settings)
    SettingsCard {
        Column(modifier = Modifier.padding(top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconBadge(Icons.Rounded.Gesture, size = 38)
                Column {
                    Text(
                        text = stringResource(R.string.gesture_ref_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.gesture_ref_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            groups.forEachIndexed { index, group ->
                SettingsDivider(0.25f)
                CollapsibleCard(
                    title = group.title,
                    stateKey = "gesture_ref_group_$index",
                    summary = stringResource(R.string.gesture_ref_group_count, group.lines.size),
                    initiallyExpanded = index == 0,
                    framed = false
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        group.note?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        group.lines.forEach { line ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                IconBadge(line.icon, size = 30)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = line.gesture,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = line.result,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconBadge(icon: ImageVector, size: Int) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size((size * 0.55f).dp))
    }
}

// The tour for new users: a few steps, 1 idea each

private data class TourStep(val icon: ImageVector, val title: String, val points: List<String>, val tip: String)

@Composable
private fun tourSteps(settings: SmartIslandSettings): List<TourStep> {
    val left = getSwipeActionTitle(SwipeAction.fromId(settings.pillSwipeLeftAction, SwipeAction.PreviousNotification))
    val right = getSwipeActionTitle(SwipeAction.fromId(settings.pillSwipeRightAction, SwipeAction.NextNotification))
    val up = getSwipeActionTitle(SwipeAction.fromId(settings.pillSwipeUpAction, SwipeAction.DismissCurrent))
    val cardUp = getSwipeActionTitle(SwipeAction.fromId(settings.swipeUpAction, SwipeAction.DismissCurrent))
    val cardHold = getSwipeActionTitle(SwipeAction.fromId(settings.swipeHoldUpAction, SwipeAction.DismissAll))
    return listOf(
        TourStep(
            Icons.Rounded.Gesture, "Meet your island",
            listOf(
                "Smart Island sits around your camera cutout and shows what is happening: calls, music, timers, charging, downloads and notifications.",
                "It starts small, as the pill. Everything else opens from it with a touch.",
                "It needs a few permissions to work. The Permissions screen in the app walks you through them."
            ),
            "No cards yet? Play some music or start a timer and the pill will show it."
        ),
        TourStep(
            Icons.Rounded.TouchApp, "Tap to open",
            listOf(
                "Tap an icon on the pill once to expand it into a full card with its buttons.",
                "Tap the empty middle of the pill, over the camera spot, to put the cards away. When open, tapping the same top spot closes the card.",
                "Tap the card to open the app it came from.",
                "Tap anywhere outside the card to close it again.",
                "Tap a smaller bubble beside the main pill to switch to that event."
            ),
            "On a hidden pill, one tap brings it back. Tapping the bare camera hole itself does nothing."
        ),
        TourStep(
            Icons.Rounded.Swipe, "Swipe the pill",
            listOf(
                "Swipe left: $left.",
                "Swipe right: $right.",
                "Swipe up: $up."
            ),
            "The island follows your finger. Change your mind halfway and pull back to cancel."
        ),
        TourStep(
            Icons.Rounded.TouchApp, "Long press",
            listOf(
                if (settings.enableAppShortcuts) {
                    "Long press the pill to open your quick-launch apps. Pin your favourites under App Shortcuts."
                } else {
                    "Long press the pill to hide or show it."
                },
                "Long press the camera hole itself, when it sits outside the pill, or the middle band: the normal long press action, so hide or show by default.",
                "On the small idle circle, a long press hides or shows the pill."
            ),
            "Prefer hide / show on the pill? Turn App Shortcuts off, or change the long press action."
        ),
        TourStep(
            Icons.Rounded.ArrowUpward, "On the open card",
            listOf(
                "Swipe up: $cardUp.",
                "Hold for a moment until you feel a pulse, then swipe up: $cardHold.",
                "Swipe down opens long text, pictures and stickers when the card has them, one step at a time. Swipe up goes one step back.",
                "Pull the handle at the card's bottom edge to open the app in a floating window."
            ),
            "Buttons on a card are the app's own, so Reply, Pause or Stop work just like in the shade."
        ),
        TourStep(
            Icons.Rounded.Apps, "Quick-launch and utilities",
            listOf(
                "In the quick-launch window, swipe up or down to switch between your apps and the Utilities page.",
                "Swipe left or right for Recents, when it is on.",
                "Utilities are one-tap tiles: flashlight, Wi-Fi, timer, stopwatch, screenshot and more. You can add widgets too.",
                "A widget that scrolls up and down has a thin edge strip on each side that swipes back to the apps."
            ),
            "Edit the grid under App Shortcuts."
        ),
        TourStep(
            Icons.Rounded.Tune, "Make it yours",
            listOf(
                "Every swipe action can be changed on the Gestures screen, or switched off.",
                "Too twitchy or too stiff? Set Gesture sensitivity to Low, Normal or High.",
                "Vibration strength, animation speed and colours are in Settings too."
            ),
            "You can open this tour again any time from the top of the Gestures screen."
        ),
    )
}

@Composable
fun NewUserTour(settings: SmartIslandSettings, onFinish: () -> Unit) {
    val steps = tourSteps(settings)
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index.coerceIn(0, steps.lastIndex)]
    val last = index >= steps.lastIndex
    Dialog(onDismissRequest = onFinish, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(12.dp),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Step ${index + 1} of ${steps.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!last) TextButton(onClick = onFinish) { Text("Skip") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.indices.forEach { i ->
                        Box(
                            Modifier
                                .height(4.dp)
                                .weight(1f)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (i <= index) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(step.icon, size = 48)
                    Text(step.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    step.points.forEach { point ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier
                                    .padding(top = 7.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(point, style = MaterialTheme.typography.bodyMedium, lineHeight = 20.sp,
                                modifier = Modifier.weight(1f))
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(step.tip, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (index > 0) {
                        TextButton(onClick = { index -= 1 }) { Text("Back") }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { if (last) onFinish() else index += 1 }, shape = RoundedCornerShape(14.dp)) {
                        Text(if (last) "Done" else "Next", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Card at the top of the Gestures screen that opens the tour. */
@Composable
fun NewUserTourCard(onStart: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onStart),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconBadge(Icons.Rounded.Lightbulb, size = 40)
            Column(modifier = Modifier.weight(1f)) {
                Text("New to Smart Island?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Take a one-minute tour of the gestures.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("Start", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}
