/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLyricsTests {

    @Test
    fun parsesStandardAndMultiTimestampLrc() {
        val raw = """
            [ti:Sample Song]
            [ar:Sample Artist]
            [00:12.34] First line
            [00:20.5][01:05.125] Chorus line
            [00:45:20] Colon fraction line
            [01:00] Whole second line
        """.trimIndent()

        val lines = LrcParser.parse(raw)
        assertEquals(
            listOf(
                LyricLine(12_340L, "First line"),
                LyricLine(20_500L, "Chorus line"),
                LyricLine(45_200L, "Colon fraction line"),
                LyricLine(60_000L, "Whole second line"),
                LyricLine(65_125L, "Chorus line")
            ),
            lines
        )
    }

    @Test
    fun stripsEnhancedWordTimestampsAndAppliesOffset() {
        val raw = """
            [offset:500]
            [00:10.00] <00:10.00>Hello <00:10.50>world
        """.trimIndent()

        val lines = LrcParser.parse(raw)
        assertEquals(listOf(LyricLine(9_500L, "Hello world")), lines)
    }

    @Test
    fun preservesInterludeGapsBetweenVerses() {
        val raw = """
            [00:05.00]
            [00:10.00] Verse one
            [00:20.00]
            [00:25.00]
            [00:30.00] Verse two
        """.trimIndent()

        val lines = LrcParser.parse(raw)
        assertEquals(
            listOf(
                LyricLine(10_000L, "Verse one"),
                LyricLine(20_000L, ""),
                LyricLine(30_000L, "Verse two")
            ),
            lines
        )
    }

    @Test
    fun ignoresMetadataOnlyOrEmptyLrc() {
        assertTrue(LrcParser.parse("[ti:Only Meta]\n[ar:Nobody]").isEmpty())
        assertTrue(LrcParser.parse("[00:10.00]   ").isEmpty())
    }

    @Test
    fun syncFindsActiveIndexAcrossPlaybackAndSeeks() {
        val lines = listOf(
            LyricLine(5_000L, "Line 1"),
            LyricLine(12_500L, "Line 2"),
            LyricLine(20_000L, ""),
            LyricLine(30_000L, "Line 3")
        )
        assertEquals(-1, LyricsSync.activeIndex(lines, 0L))
        assertEquals(-1, LyricsSync.activeIndex(lines, 4_999L))
        assertEquals(0, LyricsSync.activeIndex(lines, 5_000L))
        assertEquals(0, LyricsSync.activeIndex(lines, 12_499L))
        assertEquals(1, LyricsSync.activeIndex(lines, 12_500L))
        assertEquals(2, LyricsSync.activeIndex(lines, 24_000L))
        assertEquals(3, LyricsSync.activeIndex(lines, 99_000L))
        assertEquals(-1, LyricsSync.activeIndex(emptyList(), 5_000L))
    }

    @Test
    fun resolvesAndCleansStreamingTrackMetadata() {
        val yt = MusicLyricsMatcher.resolveTrackQuery(
            title = "Midnight City (Official Video) [HD]",
            artist = "M83 - Topic",
            durationMs = 243_000L
        )
        assertNotNull(yt)
        assertEquals("Midnight City", yt!!.cleanTitle)
        assertEquals("M83", yt.cleanArtist)

        val split = MusicLyricsMatcher.resolveTrackQuery(
            title = "Daft Punk - Instant Crush (feat. Julian Casablancas)",
            artist = "",
            durationMs = 337_000L
        )
        assertNotNull(split)
        assertEquals("Daft Punk", split!!.artist)
        assertEquals("Instant Crush", split.cleanTitle)

        val bulletArtist = MusicLyricsMatcher.resolveTrackQuery(
            title = "Time",
            artist = "Hans Zimmer • Inception",
            durationMs = 275_000L
        )
        assertEquals("Hans Zimmer", bulletArtist!!.artist)

        assertNull(MusicLyricsMatcher.resolveTrackQuery("Two Hour Podcast", "Host", durationMs = 7_200_000L))
        assertNull(MusicLyricsMatcher.resolveTrackQuery("No Artist Clip", "", durationMs = 180_000L))
    }

    @Test
    fun searchPickerSelectsClosestSyncedNonInstrumentalMatch() {
        val query = TrackLyricsQuery("Midnight City", "M83", durationSec = 243)
        val payload = """
            [
              {
                "trackName": "Midnight City",
                "artistName": "M83",
                "duration": 244,
                "instrumental": true,
                "syncedLyrics": "[00:10.00] Fake"
              },
              {
                "trackName": "Midnight City (Live)",
                "artistName": "M83",
                "duration": 290,
                "instrumental": false,
                "syncedLyrics": "[00:10.00] Too long"
              },
              {
                "trackName": "Midnight City",
                "artistName": "M83",
                "duration": 243,
                "instrumental": false,
                "syncedLyrics": "[00:34.12] Waiting in a car"
              }
            ]
        """.trimIndent()

        val picked = MusicLyricsMatcher.pickBestCandidate(payload, query)
        assertNotNull(picked)
        assertEquals("Waiting in a car", picked!!.single().text)
    }
}
