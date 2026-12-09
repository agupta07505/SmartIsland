/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

data class TrackLyricsQuery(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int? = null
) {
    val cacheKey: String
        get() = listOf(
            title.trim().lowercase(),
            artist.trim().lowercase(),
            album.orEmpty().trim().lowercase(),
            durationSec ?: -1
        ).joinToString("|")

    val cleanTitle: String get() = MusicLyricsMatcher.cleanTitle(title)
    val cleanArtist: String get() = MusicLyricsMatcher.cleanArtist(artist)
    val primaryArtist: String get() = MusicLyricsMatcher.primaryArtist(cleanArtist)
}

object MusicLyricsMatcher {
    private const val MIN_SONG_DURATION_SEC = 15
    private const val MAX_SONG_DURATION_SEC = 20 * 60
    private const val MAX_DURATION_DELTA_SEC = 15

    private val TITLE_NOISE_REGEX = Regex(
        """\s*[\[(](?:official\s*(?:music\s*)?(?:video|audio|lyric(?:s)?\s*video|visualizer)|""" +
            """lyric(?:s)?(?:\s*video)?|audio|visualizer|hd|4k|hq|mv|explicit|clean|""" +
            """(?:feat|ft)\.?\s+[^)\]]+)[\])]""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_FEAT_REGEX = Regex(
        """\s+(?:feat|ft)\.?\s+.+$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_SUFFIX_REGEX = Regex(
        """\s+-\s+(?:remaster(?:ed)?(?:\s*\d{4})?|radio\s+edit|single\s+version|explicit)$""",
        RegexOption.IGNORE_CASE
    )
    private val MULTI_ARTIST_SPLIT = Regex("""\s*(?:,|&|\bx\b|\bfeat\.?\b|\bft\.?\b|;|\|)\s*""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")
    private val WHITESPACE = Regex("""\s+""")

    fun resolveTrackQuery(
        title: String?,
        artist: String?,
        album: String? = null,
        durationMs: Long? = null
    ): TrackLyricsQuery? {
        val rawTitle = title?.trim().orEmpty()
        if (rawTitle.isBlank()) return null

        val durationSec = durationMs?.takeIf { it > 0L }?.let { (it / 1000L).toInt() }
        if (durationSec != null && durationSec !in MIN_SONG_DURATION_SEC..MAX_SONG_DURATION_SEC) {
            return null
        }

        var resolvedTitle = rawTitle
        var resolvedArtist = extractArtistPart(artist?.trim().orEmpty())

        if (resolvedArtist.isBlank()) {
            val split = splitCombinedTitle(rawTitle) ?: return null
            resolvedArtist = split.first
            resolvedTitle = split.second
        }

        if (resolvedTitle.isBlank() || resolvedArtist.isBlank()) return null
        return TrackLyricsQuery(
            title = resolvedTitle,
            artist = resolvedArtist,
            album = album?.trim()?.takeIf { it.isNotBlank() },
            durationSec = durationSec
        )
    }

    internal fun cleanTitle(raw: String): String {
        var cleaned = raw.replace(TITLE_NOISE_REGEX, " ")
        cleaned = cleaned.replace(TRAILING_FEAT_REGEX, "")
        cleaned = cleaned.replace(TRAILING_SUFFIX_REGEX, "")
        cleaned = cleaned.replace(WHITESPACE, " ").trim()
        return cleaned.ifBlank { raw.trim() }
    }

    internal fun cleanArtist(raw: String): String {
        var cleaned = extractArtistPart(raw)
        if (cleaned.endsWith(" - Topic", ignoreCase = true)) {
            cleaned = cleaned.dropLast(" - Topic".length).trim()
        }
        return cleaned.replace(WHITESPACE, " ").trim().ifBlank { raw.trim() }
    }

    internal fun primaryArtist(cleanedArtist: String): String =
        MULTI_ARTIST_SPLIT.split(cleanedArtist, limit = 2).firstOrNull()?.trim()
            ?.takeIf { it.isNotBlank() } ?: cleanedArtist

    private fun extractArtistPart(rawArtist: String): String {
        if (rawArtist.isBlank()) return ""
        val bulletIdx = rawArtist.indexOfFirst { it == '•' || it == '·' }
        return (if (bulletIdx > 0) rawArtist.substring(0, bulletIdx) else rawArtist).trim()
    }

    private fun splitCombinedTitle(rawTitle: String): Pair<String, String>? {
        val idx = rawTitle.indexOf(" - ")
        if (idx <= 0 || idx + 3 >= rawTitle.length) return null
        val left = rawTitle.substring(0, idx).trim()
        val right = rawTitle.substring(idx + 3).trim()
        if (left.isBlank() || right.isBlank()) return null
        return left to right
    }

    fun parseSingleResponse(jsonBody: String): List<LyricLine>? {
        val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
        return parseRecordObject(obj)
    }

    fun pickBestCandidate(jsonBody: String, query: TrackLyricsQuery): List<LyricLine>? {
        val array = runCatching { JSONArray(jsonBody) }.getOrNull() ?: return null
        val wantedTitle = normalizeTokens(query.cleanTitle)
        val wantedArtist = normalizeTokens(query.primaryArtist)
        val targetDuration = query.durationSec

        var bestLines: List<LyricLine>? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val lines = parseRecordObject(obj) ?: continue
            val candDuration = obj.optDouble("duration", -1.0).takeIf { it > 0.0 }?.toInt()
            if (targetDuration != null && candDuration != null &&
                abs(candDuration - targetDuration) > MAX_DURATION_DELTA_SEC
            ) {
                continue
            }
            val candTitle = normalizeTokens(obj.optString("trackName"))
            val candArtist = normalizeTokens(obj.optString("artistName"))
            if (!tokensRelated(wantedTitle, candTitle)) continue
            if (wantedArtist.isNotEmpty() && !tokensRelated(wantedArtist, candArtist)) continue

            val durationPenalty = if (targetDuration != null && candDuration != null) {
                abs(candDuration - targetDuration)
            } else 8
            val exactBonus = (if (candTitle == wantedTitle) 20 else 0) +
                (if (candArtist == wantedArtist) 15 else 0)
            val score = exactBonus - durationPenalty
            if (score > bestScore) {
                bestScore = score
                bestLines = lines
            }
        }
        return bestLines
    }

    private fun parseRecordObject(obj: JSONObject): List<LyricLine>? {
        if (obj.optBoolean("instrumental", false)) return null
        val rawSynced = obj.optString("syncedLyrics", "").trim()
        if (rawSynced.isBlank()) return null
        return LrcParser.parse(rawSynced).takeIf { it.isNotEmpty() }
    }

    private fun normalizeTokens(text: String): Set<String> =
        text.lowercase()
            .replace(NON_ALNUM, " ")
            .trim()
            .split(WHITESPACE)
            .filter { it.isNotBlank() }
            .toSet()

    private fun tokensRelated(wanted: Set<String>, candidate: Set<String>): Boolean {
        if (wanted.isEmpty() || candidate.isEmpty()) return false
        return wanted.count { it in candidate } * 2 >= wanted.size
    }
}

object LrcParser {
    private val LINE_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]""")
    private val INLINE_WORD_TAG_REGEX = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")
    private val OFFSET_TAG_REGEX = Regex("""^\[offset:([+-]?\d+)\]$""", RegexOption.IGNORE_CASE)
    private val META_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*\]$""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        var offsetMs = 0L
        val rawLines = raw.lineSequence().toList()
        for (line in rawLines) {
            val match = OFFSET_TAG_REGEX.matchEntire(line.trim())
            if (match != null) {
                offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
                break
            }
        }

        val parsed = ArrayList<LyricLine>()
        for (line in rawLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val matches = LINE_TAG_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) {
                if (META_TAG_REGEX.matches(trimmed)) continue
                continue
            }
            val lyricStart = matches.last().range.last + 1
            val rawText = if (lyricStart <= trimmed.length) trimmed.substring(lyricStart) else ""
            val cleanText = rawText
                .replace(INLINE_WORD_TAG_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()

            for (m in matches) {
                val timeMs = parseTimestampMs(m) ?: continue
                parsed += LyricLine((timeMs - offsetMs).coerceAtLeast(0L), cleanText)
            }
        }

        if (parsed.none { it.text.isNotBlank() }) return emptyList()

        // Prefer non-blank text when two entries share an identical timestamp, then keep strictly non-decreasing time
        val merged = parsed
            .sortedWith(compareBy<LyricLine> { it.timeMs }.thenBy { it.text.isBlank() })
            .fold(ArrayList<LyricLine>(parsed.size)) { acc, item ->
                val last = acc.lastOrNull()
                when {
                    last == null && item.text.isBlank() -> Unit
                    last != null && last.timeMs == item.timeMs -> {
                        if (last.text.isBlank() && item.text.isNotBlank()) acc[acc.lastIndex] = item
                    }
                    last != null && last.text.isBlank() && item.text.isBlank() -> Unit
                    else -> acc += item
                }
                acc
            }
        return if (merged.any { it.text.isNotBlank() }) merged else emptyList()
    }

    private fun parseTimestampMs(match: MatchResult): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        if (seconds !in 0L..59L) return null
        val fracRaw = match.groupValues[3]
        val millis = if (fracRaw.isEmpty()) 0L else fracRaw.padEnd(3, '0').take(3).toLongOrNull() ?: return null
        return (minutes * 60L + seconds) * 1000L + millis
    }
}

object LyricsSync {
    /** Index of the active [LyricLine] at [positionMs], or `-1` before the first timestamp. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines[0].timeMs) return -1
        var low = 0
        var high = lines.lastIndex
        var ans = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }
}
