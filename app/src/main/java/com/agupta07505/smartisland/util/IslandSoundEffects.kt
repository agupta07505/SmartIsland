/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.model.StableId
import com.agupta07505.smartisland.model.enumById

/** Optional CC0 micro-sound packs for expand / collapse feedback. */
enum class SoundPack(override val id: String) : StableId {
    OFF("off"),
    SOFT("soft"),
    GLASS("glass"),
    CLICK("click");

    fun rawResFor(expanded: Boolean): Int? = when (this) {
        OFF -> null
        SOFT -> if (expanded) R.raw.sound_soft_expand else R.raw.sound_soft_collapse
        GLASS -> if (expanded) R.raw.sound_glass_expand else R.raw.sound_glass_collapse
        CLICK -> if (expanded) R.raw.sound_click_expand else R.raw.sound_click_collapse
    }

    companion object {
        const val ID_OFF = "off"
        const val ID_SOFT = "soft"
        const val ID_GLASS = "glass"
        const val ID_CLICK = "click"

        val VALID_IDS: Set<String> = entries.map { it.id }.toSet()

        fun fromId(id: String?): SoundPack = enumById(id, OFF)
    }
}

/** Pure playback rules tested without audio hardware: never audible in vibrate, silent, or DND modes. */
object SoundPlaybackPolicy {
    fun shouldPlay(pack: SoundPack, ringerMode: Int, interruptionFilter: Int): Boolean {
        if (pack == SoundPack.OFF) return false
        if (ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        if (interruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return false
        return true
    }
}

/**
 * Lazy `SoundPool` micro-sound player. Allocates zero native/audio resources when [SoundPack.OFF].
 */
object IslandSoundEffects {
    private const val STREAM_VOLUME = 0.55f

    private val lock = Any()
    private var pool: SoundPool? = null
    private val sampleIds = LinkedHashMap<Pair<SoundPack, Boolean>, Int>()
    private val loadedSampleIds = HashSet<Int>()
    private var pendingSampleId: Int = 0

    fun playExpandCollapse(context: Context, packId: String, expanded: Boolean) {
        val pack = SoundPack.fromId(packId)
        if (pack == SoundPack.OFF) {
            release()
            return
        }
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!SoundPlaybackPolicy.shouldPlay(pack, am.ringerMode, nm.currentInterruptionFilter)) {
            return
        }
        val resId = pack.rawResFor(expanded) ?: return
        playResource(appContext, pack, expanded, resId)
    }

    fun playPreview(context: Context, packId: String) {
        playExpandCollapse(context, packId, expanded = true)
    }

    fun release() {
        synchronized(lock) {
            pool?.release()
            pool = null
            sampleIds.clear()
            loadedSampleIds.clear()
            pendingSampleId = 0
        }
    }

    private fun playResource(context: Context, pack: SoundPack, expanded: Boolean, resId: Int) {
        runCatchingLogged("IslandSoundEffects", "Micro-sound playback failed") {
            synchronized(lock) {
                val activePool = pool ?: SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .build()
                    .also { created ->
                        created.setOnLoadCompleteListener { loadedPool, sampleId, status ->
                            synchronized(lock) {
                                if (pool !== loadedPool || status != 0) return@synchronized
                                loadedSampleIds.add(sampleId)
                                if (pendingSampleId == sampleId) {
                                    pendingSampleId = 0
                                    loadedPool.play(sampleId, STREAM_VOLUME, STREAM_VOLUME, 1, 0, 1f)
                                }
                            }
                        }
                        pool = created
                    }

                val key = pack to expanded
                val existingId = sampleIds[key]
                if (existingId != null) {
                    if (existingId in loadedSampleIds) {
                        activePool.play(existingId, STREAM_VOLUME, STREAM_VOLUME, 1, 0, 1f)
                    } else {
                        pendingSampleId = existingId
                    }
                } else {
                    val sampleId = activePool.load(context, resId, 1)
                    if (sampleId != 0) {
                        sampleIds[key] = sampleId
                        pendingSampleId = sampleId
                    }
                }
            }
        }
    }
}
