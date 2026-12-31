/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.IslandNotification

/** Expires download and stale live-activity cards when the source app stops updating them. */
object TransferExpiry {
    const val DEFAULT_LIVE_ACTIVITY_STALE_MINUTES = 120
    const val DEFAULT_LIVE_ACTIVITY_DONE_LINGER_MINUTES = 2

    fun keysToExpire(
        cards: List<IslandNotification>,
        nowMs: Long,
        expiryMinutes: Int
    ): List<String> {
        if (expiryMinutes <= 0) return emptyList()
        val limitMs = expiryMinutes * 60_000L
        return cards.filter {
            it.mode == IslandMode.DownloadUpload &&
                !it.isEstimatedTransfer &&
                it.key.isNotEmpty() &&
                !DemoEvents.isDemoKey(it.key) &&
                it.lastPostedMs > 0L &&
                nowMs - it.lastPostedMs >= limitMs
        }.map { it.key }
    }

    fun liveActivityKeysToExpire(
        cards: List<IslandNotification>,
        nowMs: Long,
        staleMinutes: Int = DEFAULT_LIVE_ACTIVITY_STALE_MINUTES,
        doneLingerMinutes: Int = DEFAULT_LIVE_ACTIVITY_DONE_LINGER_MINUTES
    ): List<String> {
        val staleMs = staleMinutes * 60_000L
        val doneMs = doneLingerMinutes * 60_000L
        return cards.filter { card ->
            if (card.mode != IslandMode.LiveActivity || card.key.isEmpty() || DemoEvents.isDemoKey(card.key)) {
                return@filter false
            }
            if (card.lastPostedMs <= 0L) return@filter false
            val ageMs = nowMs - card.lastPostedMs
            val terminal = LiveActivityParser.isTerminalStatus(card.title, card.text)
            (terminal && doneMs > 0L && ageMs >= doneMs) || (staleMs > 0L && ageMs >= staleMs)
        }.map { it.key }
    }
}
