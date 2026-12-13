/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.model

import kotlin.math.roundToInt

/** Audio stream surfaced in the volume island pill and expanded card. */
enum class VolumeStream(
    val id: String,
    val pulseTitle: String,
    val expandedTitle: String
) {
    Music("music", "Volume", "Media Volume"),
    Ring("ring", "Ring Volume", "Ring Volume"),
    Call("call", "Call Volume", "In-Call Volume"),
    Alarm("alarm", "Alarm Volume", "Alarm Volume"),
    Notification("notification", "Notifications", "Notification Volume"),
    System("system", "System Volume", "System Volume");

    companion object {
        fun fromId(id: String?): VolumeStream =
            entries.firstOrNull { it.id == id } ?: Music
    }
}

/** Direction of the latest volume adjustment for morph animations. */
enum class VolumeDirection(val id: String, val sign: Int) {
    Up("up", 1),
    Down("down", -1),
    Muted("muted", -1),
    Unchanged("same", 0);

    companion object {
        fun fromId(id: String?): VolumeDirection =
            entries.firstOrNull { it.id == id } ?: Unchanged
    }
}

/** System ringer mode shown alongside volume controls (distinct from media mute). */
enum class VolumeRingerMode(val id: String, val wireCode: Int) {
    Normal("normal", 2),
    Vibrate("vibrate", 1),
    Silent("silent", 0);

    fun next(): VolumeRingerMode = when (this) {
        Normal -> Vibrate
        Vibrate -> Silent
        Silent -> Normal
    }

    companion object {
        fun fromWire(code: Int?): VolumeRingerMode = when (code) {
            0 -> Silent
            1 -> Vibrate
            else -> Normal
        }

        fun fromId(id: String?): VolumeRingerMode =
            entries.firstOrNull { it.id == id } ?: Normal
    }
}

/** Parsed volume metadata carried in [IslandNotification.category]. */
data class ParsedVolumeCategory(
    val stream: VolumeStream,
    val direction: VolumeDirection,
    val previousPercent: Int?,
    val muted: Boolean,
    val ringerMode: VolumeRingerMode? = null
)

/**
 * Pure encoding, percentage, fraction, and directional rules for system volume cards.
 *
 * Category wire format: `vol|<streamId>|<dirId>|<previousPercentOrEmpty>|<0|1 muted>[|<ringerId>]`.
 */
object VolumeStates {
    private const val PREFIX = "vol"
    private const val DELIM = '|'

    fun encodeCategory(
        stream: VolumeStream,
        direction: VolumeDirection,
        previousPercent: Int?,
        muted: Boolean,
        ringerMode: VolumeRingerMode? = null
    ): String {
        val prev = previousPercent?.coerceIn(0, 100)?.toString().orEmpty()
        val muteFlag = if (muted) "1" else "0"
        val base = "$PREFIX$DELIM${stream.id}$DELIM${direction.id}$DELIM$prev$DELIM$muteFlag"
        return if (ringerMode != null) "$base$DELIM${ringerMode.id}" else base
    }

    fun parseCategory(category: String?): ParsedVolumeCategory? {
        if (category.isNullOrBlank()) return null
        val parts = category.split(DELIM)
        if (parts.size < 5 || parts[0] != PREFIX) return null
        return ParsedVolumeCategory(
            stream = VolumeStream.fromId(parts[1]),
            direction = VolumeDirection.fromId(parts[2]),
            previousPercent = parts[3].toIntOrNull()?.coerceIn(0, 100),
            muted = parts[4] == "1",
            ringerMode = parts.getOrNull(5)?.let { VolumeRingerMode.fromId(it) }
        )
    }

    fun levelPercent(level: Int, max: Int, muted: Boolean): Int {
        if (muted || level <= 0 || max <= 0) return 0
        return ((level.coerceIn(0, max) * 100f) / max.toFloat()).roundToInt().coerceIn(0, 100)
    }

    fun fraction(level: Int, max: Int, muted: Boolean): Float {
        if (muted || level <= 0 || max <= 0) return 0f
        return (level.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    fun directionOf(
        previousLevel: Int?,
        previousMuted: Boolean?,
        nextLevel: Int,
        nextMuted: Boolean,
        requestedDirection: VolumeDirection? = null
    ): VolumeDirection {
        if (nextMuted || nextLevel <= 0) return VolumeDirection.Muted
        if (previousMuted == true || (previousLevel != null && nextLevel > previousLevel)) {
            return VolumeDirection.Up
        }
        if (previousLevel != null && nextLevel < previousLevel) {
            return VolumeDirection.Down
        }
        return requestedDirection ?: VolumeDirection.Unchanged
    }

    fun isMuted(card: IslandNotification): Boolean =
        parseCategory(card.category)?.muted == true || card.progress <= 0

    fun streamOf(card: IslandNotification): VolumeStream =
        parseCategory(card.category)?.stream ?: VolumeStream.Music

    fun ringerModeOf(card: IslandNotification): VolumeRingerMode =
        parseCategory(card.category)?.ringerMode ?: VolumeRingerMode.Normal

    fun withRingerMode(card: IslandNotification, ringerMode: VolumeRingerMode): IslandNotification {
        val parsed = parseCategory(card.category) ?: return card
        return card.copy(
            category = encodeCategory(
                stream = parsed.stream,
                direction = parsed.direction,
                previousPercent = parsed.previousPercent,
                muted = parsed.muted,
                ringerMode = ringerMode
            )
        )
    }

    fun directionOfCard(card: IslandNotification): VolumeDirection =
        parseCategory(card.category)?.direction ?: VolumeDirection.Unchanged

    fun morphDirectionOf(card: IslandNotification): Int =
        directionOfCard(card).sign

    fun percentOf(card: IslandNotification): Int =
        levelPercent(card.progress, card.progressMax, isMuted(card))

    fun fractionOf(card: IslandNotification): Float =
        fraction(card.progress, card.progressMax, isMuted(card))

    fun previousFractionOf(card: IslandNotification): Float? =
        parseCategory(card.category)?.previousPercent?.let { (it / 100f).coerceIn(0f, 1f) }

    /** Maps current volume fraction into discrete UI tiers: 0 (muted), 1 (low), 2 (medium), 3 (high). */
    fun glyphTier(percent: Int, muted: Boolean): Int = when {
        muted || percent <= 0 -> 0
        percent <= 33 -> 1
        percent <= 66 -> 2
        else -> 3
    }
}
