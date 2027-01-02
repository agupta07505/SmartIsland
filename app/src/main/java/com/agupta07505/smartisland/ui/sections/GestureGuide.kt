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
    if (!enabled) stringResource(R.string.gg_000) else getSwipeActionTitle(SwipeAction.fromId(id, default))

@Composable
private fun gestureGroups(settings: SmartIslandSettings): List<GestureGroup> {
    val pill = settings.enablePillSwipeActions
    val card = settings.enableSwipeActions
    val longPress = SwipeAction.fromId(settings.longPressAction, SwipeAction.TogglePill)
    val longPressTitle = getSwipeActionTitle(longPress)
    val longPressText = if (settings.enableAppShortcuts) {
        stringResource(R.string.gg_001, longPressTitle)
    } else {
        stringResource(R.string.gg_002, longPressTitle)
    }
    return listOf(
        GestureGroup(
            title = stringResource(R.string.gg_003),
            note = stringResource(R.string.gg_004),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_005),
                    actionText(settings.pillTapAction, SwipeAction.Expand, true)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.pill_double_tap_title),
                    actionText(settings.pillDoubleTapAction, SwipeAction.None, true)),
                GestureLine(
                    Icons.Rounded.TouchApp, stringResource(R.string.gg_007),
                    stringResource(R.string.gg_008)
                ),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_009),
                    actionText(settings.pillSwipeLeftAction, SwipeAction.PreviousNotification, pill)),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_010),
                    actionText(settings.pillSwipeRightAction, SwipeAction.NextNotification, pill)),
                GestureLine(Icons.Rounded.ArrowUpward, stringResource(R.string.gg_011),
                    actionText(settings.pillSwipeUpAction, SwipeAction.DismissCurrent, pill)),
                GestureLine(Icons.Rounded.ArrowDownward, stringResource(R.string.pill_swipe_down_title),
                    actionText(settings.pillSwipeDownAction, SwipeAction.Expand, pill)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_012), longPressText),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_013),
            note = stringResource(R.string.gg_014),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_015), stringResource(R.string.gg_016)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_017), stringResource(R.string.gg_018, longPressTitle)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_019), stringResource(R.string.gg_020, longPressTitle)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_021),
            note = stringResource(R.string.gg_022),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_023), stringResource(R.string.gg_024)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_025), stringResource(R.string.gg_026)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_027), stringResource(R.string.gg_028)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_029), stringResource(R.string.gg_030)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_031),
            note = stringResource(R.string.gg_032),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_033), stringResource(R.string.gg_034)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_035), stringResource(R.string.gg_036, longPressTitle)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_037),
            note = stringResource(R.string.gg_038),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_039), stringResource(R.string.gg_040)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_041), stringResource(R.string.gg_042)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_043), stringResource(R.string.gg_044)),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_045), stringResource(R.string.gg_046)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_047),
            note = stringResource(R.string.gg_048),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_049), stringResource(R.string.gg_050)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_051),
            note = stringResource(R.string.gg_052),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_053), stringResource(R.string.gg_054)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_055), stringResource(R.string.gg_056, longPressTitle)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_057), stringResource(R.string.gg_058)),
                GestureLine(Icons.Rounded.ArrowUpward, stringResource(R.string.gg_059),
                    actionText(settings.swipeUpAction, SwipeAction.DismissCurrent,
                    card) + stringResource(R.string.gg_060)),
                GestureLine(Icons.Rounded.DeleteSweep, stringResource(R.string.gg_061),
                    actionText(settings.swipeHoldUpAction, SwipeAction.DismissAll,
                    card) + stringResource(R.string.gg_062)),
                GestureLine(Icons.Rounded.ArrowDownward, stringResource(R.string.gg_063), stringResource(R.string.gg_064)),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_065),
                    actionText(settings.swipeLeftAction, SwipeAction.None, card)),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_066),
                    actionText(settings.swipeRightAction, SwipeAction.None, card)),
                GestureLine(Icons.Rounded.ArrowDownward, stringResource(R.string.gg_067), stringResource(R.string.gg_068)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_069),
            note = stringResource(R.string.gg_070),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_071), stringResource(R.string.gg_072)),
                GestureLine(Icons.Rounded.ArrowDownward, stringResource(R.string.gg_073), stringResource(R.string.gg_074)),
                GestureLine(Icons.Rounded.ArrowUpward, stringResource(R.string.gg_075), stringResource(R.string.gg_076)),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_077), stringResource(R.string.gg_078)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_079), stringResource(R.string.gg_080)),
                GestureLine(Icons.Rounded.ArrowUpward, stringResource(R.string.gg_081), stringResource(R.string.gg_082)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_083),
            note = stringResource(R.string.gg_084),
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_085), stringResource(R.string.gg_086)),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_087), stringResource(R.string.gg_088)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_089), stringResource(R.string.gg_090)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_091),
            note = stringResource(R.string.gg_092),
            lines = listOf(
                GestureLine(Icons.Rounded.ArrowUpward, stringResource(R.string.gg_093), stringResource(R.string.gg_094)),
                GestureLine(Icons.Rounded.Swipe, stringResource(R.string.gg_095), stringResource(R.string.gg_096)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_097), stringResource(R.string.gg_098)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_099), stringResource(R.string.gg_100)),
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_101), stringResource(R.string.gg_102)),
            )
        ),
        GestureGroup(
            title = stringResource(R.string.gg_103),
            note = null,
            lines = listOf(
                GestureLine(Icons.Rounded.TouchApp, stringResource(R.string.gg_104), stringResource(R.string.gg_105)),
                GestureLine(Icons.Rounded.ArrowUpward, stringResource(R.string.gg_106), stringResource(R.string.gg_107)),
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
            Icons.Rounded.Gesture, stringResource(R.string.gg_108),
            listOf(
                stringResource(R.string.gg_109),
                stringResource(R.string.gg_110),
                stringResource(R.string.gg_111)
            ),
            stringResource(R.string.gg_112)
        ),
        TourStep(
            Icons.Rounded.TouchApp, stringResource(R.string.gg_113),
            listOf(
                stringResource(R.string.gg_114),
                stringResource(R.string.gg_115),
                stringResource(R.string.gg_116),
                stringResource(R.string.gg_117),
                stringResource(R.string.gg_118)
            ),
            stringResource(R.string.gg_119)
        ),
        TourStep(
            Icons.Rounded.Swipe, stringResource(R.string.gg_120),
            listOf(
                stringResource(R.string.gg_121, left),
                stringResource(R.string.gg_122, right),
                stringResource(R.string.gg_123, up)
            ),
            stringResource(R.string.gg_124)
        ),
        TourStep(
            Icons.Rounded.TouchApp, stringResource(R.string.gg_125),
            listOf(
                if (settings.enableAppShortcuts) {
                    stringResource(R.string.gg_126)
                } else {
                    stringResource(R.string.gg_127)
                },
                stringResource(R.string.gg_128),
                stringResource(R.string.gg_129)
            ),
            stringResource(R.string.gg_130)
        ),
        TourStep(
            Icons.Rounded.ArrowUpward, stringResource(R.string.gg_131),
            listOf(
                stringResource(R.string.gg_132, cardUp),
                stringResource(R.string.gg_133, cardHold),
                stringResource(R.string.gg_134),
                stringResource(R.string.gg_135)
            ),
            stringResource(R.string.gg_136)
        ),
        TourStep(
            Icons.Rounded.Apps, stringResource(R.string.gg_137),
            listOf(
                stringResource(R.string.gg_138),
                stringResource(R.string.gg_139),
                stringResource(R.string.gg_140),
                stringResource(R.string.gg_141)
            ),
            stringResource(R.string.gg_142)
        ),
        TourStep(
            Icons.Rounded.Tune, stringResource(R.string.gg_143),
            listOf(
                stringResource(R.string.gg_144),
                stringResource(R.string.gg_145),
                stringResource(R.string.gg_146)
            ),
            stringResource(R.string.gg_147)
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
                        stringResource(R.string.gg_148, index + 1, steps.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!last) TextButton(onClick = onFinish) { Text(stringResource(R.string.gg_149)) }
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
                        TextButton(onClick = { index -= 1 }) { Text(stringResource(R.string.gg_150)) }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { if (last) onFinish() else index += 1 }, shape = RoundedCornerShape(14.dp)) {
                        Text(if (last) stringResource(R.string.gg_151) else stringResource(R.string.gg_152), fontWeight = FontWeight.Bold)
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
                Text(stringResource(R.string.gg_153), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.gg_154),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(stringResource(R.string.gg_155), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}
