/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.NotificationManager
import com.agupta07505.smartisland.data.SmartIslandSettings
import org.json.JSONObject

data class AppFlags(
    val excluded: Boolean = false,
    val muted: Boolean = false,
    /** Never opens into the big card. */
    val noCard: Boolean = false,
    val autoExpand: AppAutoExpand = AppAutoExpand.DEFAULT,
    val hiddenOnLock: Boolean = false,
    val noCooldown: Boolean = false,
    /** Stops Smart Island's own haptics when interacting with this app's cards (cannot mute the app itself). */
    val hapticMuted: Boolean = false,
    /** Minimum Android importance (`-1` = any) required for notifications from this app to enter the island. */
    val minImportance: Int = AppsRules.APP_IMPORTANCE_UNSET,
    /** Custom expanded card height in dp (`null` = automatic). */
    val customHeightDp: Int? = null
) {
    val isDefault: Boolean
        get() = !excluded && !muted && !noCard && autoExpand == AppAutoExpand.DEFAULT &&
            !hiddenOnLock && !noCooldown && !hapticMuted &&
            minImportance == AppsRules.APP_IMPORTANCE_UNSET && customHeightDp == null
}

enum class AppTag {
    Excluded,
    Muted,
    NoCard,
    AlwaysExpands,
    NoAutoExpand,
    HiddenOnLock,
    NoCooldown,
    HapticMuted,
    MinImportance,
    CustomHeight
}

enum class AppsFilter { All, Customized, Muted, Excluded, NeverExpands }

enum class BulkAppAction { Mute, Exclude, Reset }

data class VisibleTags(val shown: List<AppTag>, val overflow: Int)

/** Shared encode/decode helper for per-package integer rules in DataStore and JSON backups. */
internal object AppPackageIntCodec {
    private const val SEPARATOR = '='
    private const val MAX_PACKAGE_LENGTH = 255

    private fun validPkg(pkg: String): Boolean = pkg.isNotBlank() && pkg.length <= MAX_PACKAGE_LENGTH

    fun encode(entries: Map<String, Int>, normalize: (Int) -> Int?): Set<String> =
        clean(entries, normalize).mapTo(LinkedHashSet()) { (pkg, value) -> "$pkg$SEPARATOR$value" }

    fun decode(raw: Collection<String>?, normalize: (Int) -> Int?): Map<String, Int> {
        if (raw == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (entry in raw) {
            val idx = entry.indexOf(SEPARATOR)
            if (idx <= 0) continue
            val pkg = entry.substring(0, idx).trim()
            val value = entry.substring(idx + 1).trim().toIntOrNull() ?: continue
            val valid = normalize(value) ?: continue
            if (validPkg(pkg)) out[pkg] = valid
        }
        return out
    }

    fun clean(entries: Map<String, Int>, normalize: (Int) -> Int?): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        entries.forEach { (pkg, rawVal) ->
            val trimmed = pkg.trim()
            val valid = normalize(rawVal)
            if (validPkg(trimmed) && valid != null) out[trimmed] = valid
        }
        return out
    }

    fun toJson(entries: Map<String, Int>, normalize: (Int) -> Int?): JSONObject {
        val obj = JSONObject()
        clean(entries, normalize).forEach { (pkg, value) -> obj.put(pkg, value) }
        return obj
    }

    fun fromJson(obj: JSONObject?, normalize: (Int) -> Int?): Map<String, Int> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val pkg = keys.next().trim()
            if (!validPkg(pkg)) continue
            val raw = obj.optInt(pkg, Int.MIN_VALUE)
            if (raw == Int.MIN_VALUE) continue
            val valid = normalize(raw) ?: continue
            out[pkg] = valid
        }
        return out
    }
}

object AppsRules {

    const val MAX_TAGS_SHOWN = 2
    const val APP_IMPORTANCE_UNSET = -1
    const val MIN_APP_CARD_HEIGHT_DP = 95
    const val MAX_APP_CARD_HEIGHT_DP = 272
    const val DEFAULT_APP_CUSTOM_HEIGHT_DP = 160

    val VALID_MIN_IMPORTANCE_VALUES: Set<Int> = setOf(
        NotificationManager.IMPORTANCE_MIN,
        NotificationManager.IMPORTANCE_LOW,
        NotificationManager.IMPORTANCE_DEFAULT,
        NotificationManager.IMPORTANCE_HIGH,
        NotificationManager.IMPORTANCE_MAX
    )

    fun normalizeMinImportance(value: Int): Int? = value.takeIf { it in VALID_MIN_IMPORTANCE_VALUES }

    fun clampCustomHeightDp(value: Int): Int = value.coerceIn(MIN_APP_CARD_HEIGHT_DP, MAX_APP_CARD_HEIGHT_DP)

    /** Accepts positive integers during backup restore and clamps into valid card bounds. */
    fun normalizeCustomHeightDp(value: Int): Int? =
        if (value > 0) clampCustomHeightDp(value) else null

    fun isBelowMinimumImportance(actualImportance: Int?, minImportance: Int): Boolean {
        if (minImportance <= 0) return false
        if (actualImportance == null || actualImportance < 0) return false
        return actualImportance < minImportance
    }

    fun flagsFor(settings: SmartIslandSettings, packageName: String): AppFlags = AppFlags(
        excluded = packageName in settings.disabledNotificationPackages,
        muted = packageName in settings.disabledSoundPackages,
        noCard = packageName in settings.noExpandPackages,
        autoExpand = AppEventRules.autoExpandChoice(
            settings.noAutoExpandPackages, settings.autoExpandPackages, packageName
        ),
        hiddenOnLock = packageName in settings.hideOnLockScreenPackages,
        noCooldown = packageName in settings.notificationCooldownExcludedPackages,
        hapticMuted = packageName in settings.mutedHapticPackages,
        minImportance = settings.appMinImportance[packageName]?.let(::normalizeMinImportance) ?: APP_IMPORTANCE_UNSET,
        customHeightDp = settings.appCustomHeights[packageName]?.let(::normalizeCustomHeightDp)
    )

    fun tagsFor(flags: AppFlags): List<AppTag> = buildList {
        if (flags.excluded) add(AppTag.Excluded)
        if (flags.muted) add(AppTag.Muted)
        if (!flags.excluded && flags.noCard) add(AppTag.NoCard)
        if (!flags.excluded && !flags.noCard) {
            when (flags.autoExpand) {
                AppAutoExpand.ALWAYS -> add(AppTag.AlwaysExpands)
                AppAutoExpand.NEVER -> add(AppTag.NoAutoExpand)
                AppAutoExpand.DEFAULT -> Unit
            }
        }
        if (flags.hiddenOnLock) add(AppTag.HiddenOnLock)
        if (flags.noCooldown) add(AppTag.NoCooldown)
        if (flags.hapticMuted) add(AppTag.HapticMuted)
        if (flags.minImportance != APP_IMPORTANCE_UNSET) add(AppTag.MinImportance)
        if (flags.customHeightDp != null) add(AppTag.CustomHeight)
    }

    fun visibleTags(tags: List<AppTag>, maxShown: Int = MAX_TAGS_SHOWN): VisibleTags {
        val shown = tags.take(maxShown)
        return VisibleTags(shown, tags.size - shown.size)
    }

    fun isCustomized(flags: AppFlags): Boolean = !flags.isDefault

    fun neverExpands(flags: AppFlags): Boolean = flags.noCard || flags.autoExpand == AppAutoExpand.NEVER

    fun matches(filter: AppsFilter, flags: AppFlags): Boolean = when (filter) {
        AppsFilter.All -> true
        AppsFilter.Customized -> isCustomized(flags)
        AppsFilter.Muted -> flags.muted
        AppsFilter.Excluded -> flags.excluded
        AppsFilter.NeverExpands -> neverExpands(flags)
    }

    /** Whole list, not the search result */
    fun counts(flagsList: List<AppFlags>): Map<AppsFilter, Int> =
        AppsFilter.entries.associateWith { filter -> flagsList.count { matches(filter, it) } }

    fun matchesQuery(label: String, packageName: String, query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || label.contains(q, ignoreCase = true) || packageName.contains(q, ignoreCase = true)
    }

    /** Speaker only matters while the app may notify. */
    fun soundOn(flags: AppFlags): Boolean = !flags.excluded && !flags.muted
}
