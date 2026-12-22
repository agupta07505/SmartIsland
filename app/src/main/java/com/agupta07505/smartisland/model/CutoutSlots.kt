/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

/** A cutout beside the open card: the round bubble, or the pill on the collapsed pill's spot. */
enum class CutoutSpot { None, Bubble, Pill }

/** The open card and the cards its 2 cutouts held when they were last picked (keys). */
data class CutoutSlots(val currentKey: String, val bubbleKey: String?, val pillKey: String?)

/**
 * Which event sits on which of the 2 cutouts beside an open card. The first pick follows the list's order; after that
 * each cutout keeps its event for as long as the island stays open, and a card that leaves the island lands on the
 * cutout that was tapped (a tap swap dips its shell there), so the cutout shows what just landed on it
 */
object CutoutSlotPlan {
    /** Indices into the card list (-1 = none), and what to hand to the next pick. */
    data class Picked(val bubbleIndex: Int, val pillIndex: Int, val slots: CutoutSlots?)

    val NONE = Picked(-1, -1, null)

    /** Spot of a tapped cutout ([TapSwap] ids); the edge layout's ears are its bubbles. */
    fun spotOf(cutoutId: Int): CutoutSpot = when (cutoutId) {
        TapSwap.CUTOUT_SECONDARY, TapSwap.CUTOUT_EDGE_EAR, TapSwap.CUTOUT_EDGE_THIRD -> CutoutSpot.Bubble
        TapSwap.CUTOUT_PILL_SPOT, TapSwap.CUTOUT_EDGE_PILL -> CutoutSpot.Pill
        else -> CutoutSpot.None
    }

    /**
     * [previous] is what the last pick returned while the island was open (null on the first one). [landing] is the
     * cutout a running tap swap lands the outgoing card on. With [bubbleShown] false the bubble's spot holds no event
     * (the sibling picker sits there): only the pill is filled, the bubble's last event is kept for when it is back.
     * [pillFirst]: with nothing remembered the first other event takes the pill (the edge layout, where the collapsed
     * bubble glides onto the pill's spot) instead of the bubble (it stays where it was while collapsed)
     */
    fun pick(
        cards: List<IslandNotification>,
        currentIndex: Int,
        previous: CutoutSlots?,
        landing: CutoutSpot = CutoutSpot.None,
        bubbleShown: Boolean = true,
        pillFirst: Boolean = false
    ): Picked {
        val current = cards.getOrNull(currentIndex) ?: return NONE
        val groups = cards.map { appGroupKey(it) }
        val currentGroup = groups[currentIndex]
        fun indexOfKey(key: String?): Int = if (key == null) -1 else cards.indexOfFirst { it.key == key }
        // a cutout never holds a card of the open card's app (those are the sibling picker's)
        fun free(index: Int): Boolean = index >= 0 && groups[index] != currentGroup
        fun firstOther(taken: Int): Int {
            val takenGroup = groups.getOrNull(taken)
            return groups.indexOfFirst { it != currentGroup && it != takenGroup }
        }

        var bubble = indexOfKey(previous?.bubbleKey)
        var pill = indexOfKey(previous?.pillKey)
        var spot = CutoutSpot.None
        if (previous != null && previous.currentKey != current.key) {
            // The card that is open now leaves its cutout
            val fromBubble = bubble >= 0 && groups[bubble] == currentGroup
            val fromPill = pill >= 0 && groups[pill] == currentGroup
            if (fromBubble) bubble = -1
            if (fromPill) pill = -1
            spot = when {
                landing != CutoutSpot.None -> landing
                fromBubble -> CutoutSpot.Bubble
                fromPill -> CutoutSpot.Pill
                else -> CutoutSpot.None
            }
            val outgoing = indexOfKey(previous.currentKey)
            if (free(outgoing)) {
                // The card that was open lands on that cutout; what it pushes off takes the other one if it is empty
                when (spot) {
                    CutoutSpot.Pill -> {
                        val displaced = pill
                        pill = outgoing
                        if (bubble < 0) bubble = displaced
                    }
                    CutoutSpot.Bubble -> {
                        val displaced = bubble
                        bubble = outgoing
                        if (pill < 0) pill = displaced
                    }
                    CutoutSpot.None -> Unit
                }
            }
        }
        if (!free(bubble)) bubble = -1
        if (!free(pill)) pill = -1
        // never 2 cutouts of 1 app
        if (bubble >= 0 && pill >= 0 && groups[bubble] == groups[pill]) {
            if (spot == CutoutSpot.Bubble) pill = -1 else bubble = -1
        }
        if (!bubbleShown) {
            if (pill < 0) pill = firstOther(-1)
            if (bubble >= 0 && pill >= 0 && groups[bubble] == groups[pill]) bubble = -1
        } else if (pillFirst) {
            if (pill < 0) pill = firstOther(bubble)
            if (bubble < 0) bubble = firstOther(pill)
        } else {
            if (bubble < 0) bubble = firstOther(pill)
            if (pill < 0) pill = firstOther(bubble)
        }
        return Picked(
            bubbleIndex = bubble,
            pillIndex = pill,
            slots = CutoutSlots(current.key, cards.getOrNull(bubble)?.key, cards.getOrNull(pill)?.key)
        )
    }
}
