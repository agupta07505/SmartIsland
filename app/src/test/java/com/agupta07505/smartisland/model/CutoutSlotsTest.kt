/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CutoutSlotsTest {

    private fun card(key: String, pkg: String) = IslandNotification(
        key = key, packageName = pkg, appName = pkg, title = key, text = "", timeMillis = 0L,
        mode = IslandMode.Notification
    )

    private val a = card("a", "app.one")
    private val b = card("b", "app.two")
    private val c = card("c", "app.three")
    private val d = card("d", "app.four")

    @Test
    fun firstPickFollowsTheList() {
        val bubbleFirst = CutoutSlotPlan.pick(listOf(a, b, c), 0, previous = null)
        assertEquals(1, bubbleFirst.bubbleIndex)
        assertEquals(2, bubbleFirst.pillIndex)
        assertEquals(CutoutSlots("a", "b", "c"), bubbleFirst.slots)

        // the edge layout: the collapsed bubble's event glides onto the pill's spot
        val pillFirst = CutoutSlotPlan.pick(listOf(a, b, c), 0, previous = null, pillFirst = true)
        assertEquals(2, pillFirst.bubbleIndex)
        assertEquals(1, pillFirst.pillIndex)

        // 1 other event: only the first of the 2 is filled
        val lone = CutoutSlotPlan.pick(listOf(a, b), 0, previous = null, pillFirst = true)
        assertEquals(-1, lone.bubbleIndex)
        assertEquals(1, lone.pillIndex)

        assertEquals(CutoutSlotPlan.NONE, CutoutSlotPlan.pick(listOf(a, b), 5, previous = null))
        assertEquals(CutoutSlotPlan.NONE, CutoutSlotPlan.pick(emptyList(), 0, previous = null))
    }

    @Test
    fun cutoutsKeepTheirEventsWhileOpen() {
        val held = CutoutSlots("a", "b", "c")
        // a new card at the front does not push the bubble's event out
        val withNew = CutoutSlotPlan.pick(listOf(d, a, b, c), 1, held)
        assertEquals(2, withNew.bubbleIndex)
        assertEquals(3, withNew.pillIndex)
        // the list in another order: same events on the same cutouts
        val reordered = CutoutSlotPlan.pick(listOf(c, b, a), 2, held)
        assertEquals(1, reordered.bubbleIndex)
        assertEquals(0, reordered.pillIndex)
    }

    @Test
    fun outgoingCardLandsOnTheTappedCutout() {
        val cards = listOf(a, b, c)
        val start = CutoutSlots("a", "b", "c")
        // tap on the pill (c): a lands on the pill's spot, the bubble keeps b
        val pillTap = CutoutSlotPlan.pick(cards, 2, start, CutoutSpot.Pill)
        assertEquals(1, pillTap.bubbleIndex)
        assertEquals(0, pillTap.pillIndex)
        assertEquals(CutoutSlots("c", "b", "a"), pillTap.slots)
        // the swap turned around: everything is back where it was
        val back = CutoutSlotPlan.pick(cards, 0, pillTap.slots, CutoutSpot.Pill)
        assertEquals(1, back.bubbleIndex)
        assertEquals(2, back.pillIndex)
        assertEquals(start, back.slots)

        // tap on the bubble (b): a lands on the bubble's spot, the pill keeps c
        val bubbleTap = CutoutSlotPlan.pick(cards, 1, start, CutoutSpot.Bubble)
        assertEquals(0, bubbleTap.bubbleIndex)
        assertEquals(2, bubbleTap.pillIndex)
    }

    @Test
    fun withoutSwapTheCardTakesTheCutoutThatEmptied() {
        val cards = listOf(a, b, c)
        val start = CutoutSlots("a", "b", "c")
        val toPillCard = CutoutSlotPlan.pick(cards, 2, start)
        assertEquals(1, toPillCard.bubbleIndex)
        assertEquals(0, toPillCard.pillIndex)
        val toBubbleCard = CutoutSlotPlan.pick(cards, 1, start)
        assertEquals(0, toBubbleCard.bubbleIndex)
        assertEquals(2, toBubbleCard.pillIndex)
    }

    @Test
    fun pulseOverThePillOpensTheBubbleCard() {
        // the pulse stands on the pill's spot and opens b, which the bubble held: a lands on the pill, c moves over
        val picked = CutoutSlotPlan.pick(listOf(a, b, c), 1, CutoutSlots("a", "b", "c"), CutoutSpot.Pill)
        assertEquals(2, picked.bubbleIndex)
        assertEquals(0, picked.pillIndex)
    }

    @Test
    fun cardFromNeitherCutoutLeavesThemAlone() {
        val picked = CutoutSlotPlan.pick(listOf(a, b, c, d), 3, CutoutSlots("a", "b", "c"))
        assertEquals(1, picked.bubbleIndex)
        assertEquals(2, picked.pillIndex)
        assertEquals(CutoutSlots("d", "b", "c"), picked.slots)
    }

    @Test
    fun goneCardIsReplaced() {
        // b was dismissed: the pill keeps c, the bubble takes the next event that is on neither
        val picked = CutoutSlotPlan.pick(listOf(a, c, d), 0, CutoutSlots("a", "b", "c"))
        assertEquals(2, picked.bubbleIndex)
        assertEquals(1, picked.pillIndex)
    }

    @Test
    fun pickerHoldsTheBubbleSpot() {
        val a2 = card("a2", "app.one")
        // nothing remembered: the pill takes the first other event, as it did before
        val fresh = CutoutSlotPlan.pick(listOf(a, a2, b, c), 0, previous = null, bubbleShown = false)
        assertEquals(-1, fresh.bubbleIndex)
        assertEquals(2, fresh.pillIndex)
        assertNull(fresh.slots?.bubbleKey)

        // from 2 cutouts onto a card with siblings: a lands on the tapped pill, the bubble's event waits behind the
        // picker and is back once the picker has gone
        val c2 = card("c2", "app.three")
        val cards = listOf(a, b, c, c2)
        val onto = CutoutSlotPlan.pick(cards, 2, CutoutSlots("a", "b", "c"), CutoutSpot.Pill, bubbleShown = false)
        assertEquals(0, onto.pillIndex)
        assertEquals(CutoutSlots("c", "b", "a"), onto.slots)
        val backAgain = CutoutSlotPlan.pick(cards, 0, onto.slots, CutoutSpot.Pill)
        assertEquals(1, backAgain.bubbleIndex)
        assertEquals(2, backAgain.pillIndex)
    }

    @Test
    fun neverTwoCutoutsOfOneApp() {
        val b2 = card("b2", "app.two")
        val picked = CutoutSlotPlan.pick(listOf(a, b, b2, c), 0, CutoutSlots("a", "b", "b2"))
        assertEquals(3, picked.bubbleIndex)
        assertEquals(2, picked.pillIndex)
        // and never a card of the open card's app
        val a2 = card("a2", "app.one")
        val sibling = CutoutSlotPlan.pick(listOf(a, a2, b, c), 0, CutoutSlots("a", "a2", "b"))
        assertEquals(3, sibling.bubbleIndex)
        assertEquals(2, sibling.pillIndex)
    }

    @Test
    fun tappedCutoutSpots() {
        assertEquals(CutoutSpot.Bubble, CutoutSlotPlan.spotOf(TapSwap.CUTOUT_SECONDARY))
        assertEquals(CutoutSpot.Pill, CutoutSlotPlan.spotOf(TapSwap.CUTOUT_PILL_SPOT))
        assertEquals(CutoutSpot.Bubble, CutoutSlotPlan.spotOf(TapSwap.CUTOUT_EDGE_EAR))
        assertEquals(CutoutSpot.Bubble, CutoutSlotPlan.spotOf(TapSwap.CUTOUT_EDGE_THIRD))
        assertEquals(CutoutSpot.Pill, CutoutSlotPlan.spotOf(TapSwap.CUTOUT_EDGE_PILL))
        assertEquals(CutoutSpot.None, CutoutSlotPlan.spotOf(0))
    }

    @Test
    fun edgePlanKeepsItsCutouts() {
        val cards = listOf(a, b, c)
        val open = notchCompanionPick(cards, 0, expanded = true, previous = null)
        assertTrue(open.plan.pillStays)
        assertEquals(1, open.plan.pillCardIndex)
        assertEquals(NotchEarContent.OtherEvent, open.plan.earContent)
        assertEquals(2, open.plan.earCardIndex)
        assertEquals(CutoutSlots("a", "c", "b"), open.slots)

        // tap on the bubble (c): a lands on the bubble, the pill keeps b
        val bubbleTap = notchCompanionPick(cards, 2, expanded = true, previous = open.slots, landing = CutoutSpot.Bubble)
        assertEquals(1, bubbleTap.plan.pillCardIndex)
        assertEquals(0, bubbleTap.plan.earCardIndex)

        // tap on the pill (b): a lands on the pill, the bubble keeps c
        val pillTap = notchCompanionPick(cards, 1, expanded = true, previous = open.slots, landing = CutoutSpot.Pill)
        assertEquals(0, pillTap.plan.pillCardIndex)
        assertEquals(2, pillTap.plan.earCardIndex)

        // closed: nothing is kept, the bubble holds the next event again
        val closed = notchCompanionPick(cards, 1, expanded = false, previous = pillTap.slots)
        assertNull(closed.slots)
        assertEquals(NotchCompanionPlan(false, -1, NotchEarContent.OtherEvent, 0), closed.plan)
    }
}
