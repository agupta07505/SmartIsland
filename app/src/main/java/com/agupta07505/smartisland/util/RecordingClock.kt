/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.Notification
import com.agupta07505.smartisland.model.lowercaseForMatch
import kotlin.math.abs

object RecordingClock {
    /** [startMillis] is `now - elapsed` while running, [frozenMs] is non-null while paused / finished. */
    data class State(val startMillis: Long, val frozenMs: Long?) {
        fun elapsedMs(nowMillis: Long): Long = (frozenMs ?: (nowMillis - startMillis)).coerceAtLeast(0L)
    }

    private val TIME = Regex("""(?<![\d:])(?:(\d{1,2}):)?([0-5]?\d):([0-5]\d)(?![\d:])""")
    private const val JITTER_MS = 1_500L

    private val RESUME_WORDS = listOf(
        "resume", "continue", "unpause", "reanudar", "reprendre", "weiter", "riprendi", "continuar",
        "继续", "再開", "возобновить", "devam", "sürdür", "başlat"
    )
    private val PAUSE_WORDS = listOf("pause", "pausa", "pausar", "pausieren", "暂停", "一時停止", "пауза", "duraklat")
    private val PAUSED_TEXT = listOf(
        "paused", "pausado", "pausada", "en pause", "pausiert", "in pausa", "已暂停", "一時停止中", "приостановлен", "duraklat"
    )

    /** First "mm:ss" or "h:mm:ss" found in the given texts, in milliseconds. */
    fun parseElapsedMs(vararg texts: String?): Long? {
        for (text in texts) {
            if (text == null) continue
            val match = TIME.find(text) ?: continue
            val hours = match.groupValues[1].toLongOrNull() ?: 0L
            val minutes = match.groupValues[2].toLong()
            val seconds = match.groupValues[3].toLong()
            return ((hours * 60 + minutes) * 60 + seconds) * 1000L
        }
        return null
    }

    fun withoutPostAge(readingMs: Long?, ageMs: Long): Long? =
        readingMs?.minus(ageMs.coerceAtLeast(0L))?.takeIf { it > 0L }

    fun frozenReading(paused: Boolean, shownMs: Long?, parsedMs: Long?): Long? =
        if (paused && shownMs != null && shownMs > 0L) shownMs else parsedMs

    /** Paused when a "Resume" button is offered (and no "Pause" one), or the text says "paused". */
    fun isPaused(actionTitles: List<String>, text: String): Boolean {
        val titles = actionTitles.map { it.lowercaseForMatch() }
        val offersPause = titles.any { t -> PAUSE_WORDS.any { t.contains(it) } }
        val offersResume = titles.any { t -> RESUME_WORDS.any { t.contains(it) } }
        if (offersResume && !offersPause) return true
        if (offersPause) return false
        val lower = text.lowercaseForMatch()
        return PAUSED_TEXT.any { lower.contains(it) }
    }

    /**
     * State a post continues from: the card's own, or for a paused post the app's last one. A running post never
     * borrows another card's clock
     */
    fun continuation(own: State?, lastForApp: State?, paused: Boolean): State? =
        own ?: lastForApp?.takeIf { paused }

    /**
     * Paused state that survives a clock app's cancel-and-repost (the new post may show neither "Resume" nor "paused").
     * Running again only once the app offers "Pause"
     */
    fun resolvePaused(detected: Boolean, lastForApp: State?, actionTitles: List<String>): Boolean {
        if (detected) return true
        if (lastForApp?.frozenMs == null) return false
        val offersPause = actionTitles.any { t -> PAUSE_WORDS.any { t.lowercaseForMatch().contains(it) } }
        return !offersPause
    }

    /**
     * Next clock state. [exactFrozenMs] ([TimerClock.elapsedFromChronometer]) wins while paused, [exactStart] means
     * [chronometerBaseMs] is exact so the start is not smoothed towards the previous one
     */
    fun next(
        previous: State?,
        nowMillis: Long,
        paused: Boolean,
        finished: Boolean,
        parsedMs: Long?,
        chronometerBaseMs: Long?,
        fallbackFrozenMs: Long? = null,
        exactFrozenMs: Long? = null,
        exactStart: Boolean = false
    ): State {
        val previousElapsed = previous?.elapsedMs(nowMillis)
        if (paused && !finished && exactFrozenMs != null && exactFrozenMs >= 0L) {
            return State(startMillis = nowMillis - exactFrozenMs, frozenMs = exactFrozenMs)
        }
        if (paused && !finished && previous?.frozenMs != null &&
            (previous.frozenMs > 0L || ((parsedMs ?: 0L) <= 0L && (fallbackFrozenMs ?: 0L) <= 0L))
        ) {
            return previous
        }
        if (paused || finished) {
            // A paused post often prints 00:00
            val frozen = parsedMs?.takeIf { it > 0L }
                ?: previousElapsed?.takeIf { it > 0L }
                ?: fallbackFrozenMs?.takeIf { it > 0L }
                ?: parsedMs
                ?: previousElapsed
                ?: 0L
            return State(startMillis = nowMillis - frozen, frozenMs = frozen)
        }
        val elapsed = parsedMs
            ?: chronometerBaseMs?.let { nowMillis - it }?.takeIf { it >= 0 }
            ?: previousElapsed
            ?: 0L
        val candidateStart = nowMillis - elapsed
        // keep the old start unless it moved beyond whole-second jitter
        val start = if (!exactStart && previous != null && previous.frozenMs == null &&
            abs(previous.startMillis - candidateStart) <= JITTER_MS
        ) previous.startMillis else candidateStart
        return State(startMillis = start, frozenMs = null)
    }

    fun looksPaused(n: Notification): Boolean {
        val titles = quietly(emptyList()) { n.actions.orEmpty().map { it.title?.toString().orEmpty() } }
        val ex = n.extras
        val text = quietly("") {
            "${ex?.getCharSequence(Notification.EXTRA_TITLE)} ${ex?.getCharSequence(Notification.EXTRA_TEXT)} " +
                "${ex?.getCharSequence(Notification.EXTRA_BIG_TEXT)}"
        }
        return isPaused(titles, text)
    }
}
