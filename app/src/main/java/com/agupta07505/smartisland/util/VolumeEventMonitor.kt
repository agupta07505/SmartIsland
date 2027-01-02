/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.agupta07505.smartisland.data.INotificationRepository
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.IslandEvent
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.model.IslandTimings
import com.agupta07505.smartisland.model.VolumeDirection
import com.agupta07505.smartisland.model.VolumeStates
import com.agupta07505.smartisland.model.VolumeStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Snapshot of one Android audio stream's current level and mute state. */
data class VolumeSnapshot(
    val streamType: Int,
    val level: Int,
    val min: Int,
    val max: Int,
    val muted: Boolean
)

/** Abstraction over [AudioManager] stream reads so volume tracking can be unit-tested without Android framework mocks. */
internal interface VolumeAudioSource {
    fun snapshot(streamType: Int): VolumeSnapshot?
    fun activeStreamType(): Int
}

internal object VolumeStreams {
    val TRACKED: List<Int> = listOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_ALARM,
        AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_SYSTEM
    )

    fun toVolumeStream(streamType: Int): VolumeStream = when (streamType) {
        AudioManager.STREAM_MUSIC -> VolumeStream.Music
        AudioManager.STREAM_RING -> VolumeStream.Ring
        AudioManager.STREAM_VOICE_CALL -> VolumeStream.Call
        AudioManager.STREAM_ALARM -> VolumeStream.Alarm
        AudioManager.STREAM_NOTIFICATION -> VolumeStream.Notification
        AudioManager.STREAM_SYSTEM -> VolumeStream.System
        else -> VolumeStream.Music
    }

    fun toAndroidStream(stream: VolumeStream): Int = when (stream) {
        VolumeStream.Music -> AudioManager.STREAM_MUSIC
        VolumeStream.Ring -> AudioManager.STREAM_RING
        VolumeStream.Call -> AudioManager.STREAM_VOICE_CALL
        VolumeStream.Alarm -> AudioManager.STREAM_ALARM
        VolumeStream.Notification -> AudioManager.STREAM_NOTIFICATION
        VolumeStream.System -> AudioManager.STREAM_SYSTEM
    }

    fun snapshot(audioManager: AudioManager, streamType: Int): VolumeSnapshot? = try {
        val max = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            audioManager.getStreamMinVolume(streamType).coerceIn(0, max)
        } else {
            0
        }
        val level = audioManager.getStreamVolume(streamType).coerceIn(0, max)
        val muted = audioManager.isStreamMute(streamType) || (level <= 0 && min == 0)
        VolumeSnapshot(streamType, level, min, max, muted)
    } catch (_: Exception) {
        null
    }

    fun minLevel(context: Context, stream: VolumeStream): Int = quietly(0) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@quietly 0
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@quietly 0
        val streamType = toAndroidStream(stream)
        val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        am.getStreamMinVolume(streamType).coerceIn(0, max)
    }

    fun setStreamLevel(context: Context, stream: VolumeStream, level: Int) {
        runCatchingLogged(TAG, "Could not change ${stream.id} volume") {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val streamType = toAndroidStream(stream)
            val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
            val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                am.getStreamMinVolume(streamType).coerceIn(0, max)
            } else {
                0
            }
            val clamped = level.coerceIn(min, max)
            if (clamped > 0 && am.isStreamMute(streamType)) {
                am.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, 0)
            }
            if (am.getStreamVolume(streamType) != clamped) {
                am.setStreamVolume(streamType, clamped, 0)
            }
        }
    }

    fun toggleMute(context: Context, stream: VolumeStream) {
        runCatchingLogged(TAG, "Could not toggle mute on ${stream.id}") {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val streamType = toAndroidStream(stream)
            val direction = if (am.isStreamMute(streamType) || am.getStreamVolume(streamType) <= 0) {
                AudioManager.ADJUST_UNMUTE
            } else {
                AudioManager.ADJUST_MUTE
            }
            am.adjustStreamVolume(streamType, direction, 0)
        }
    }

    private const val TAG = "VolumeStreams"
}

private class AndroidVolumeAudioSource(private val audioManager: AudioManager) : VolumeAudioSource {
    override fun snapshot(streamType: Int): VolumeSnapshot? = VolumeStreams.snapshot(audioManager, streamType)

    override fun activeStreamType(): Int = quietly(AudioManager.STREAM_MUSIC) {
        when {
            audioManager.mode == AudioManager.MODE_IN_CALL ||
                audioManager.mode == AudioManager.MODE_IN_COMMUNICATION -> AudioManager.STREAM_VOICE_CALL
            audioManager.isMusicActive -> AudioManager.STREAM_MUSIC
            else -> AudioManager.STREAM_MUSIC
        }
    }
}

/**
 * Stateful, Android-free tracker for system volume changes. Handles baseline snapshots, linked-stream burst
 * deduplication (e.g. Ring emitting Notification/System in the same millisecond), direction calculation, and
 * edge-clamped hardware key presses (Vol+ at 100% / Vol- at 0%).
 */
internal class VolumeEventTracker(
    private val key: String = KEY_VOLUME
) {
    private val snapshots = mutableMapOf<Int, VolumeSnapshot>()
    private var lastPrimaryChangeMs = 0L
    private var lastRingChangeMs = 0L
    private var lastPostedMs = 0L
    private var lastStreamType: Int = AudioManager.STREAM_MUSIC
    private var pendingDirection: VolumeDirection? = null
    private var pendingKeyMs = 0L
    private var lastKeyPressMs = 0L

    @Synchronized
    fun captureBaseline(initial: List<VolumeSnapshot>) {
        snapshots.clear()
        initial.forEach { snapshots[it.streamType] = it }
        lastPrimaryChangeMs = 0L
        lastRingChangeMs = 0L
        lastPostedMs = 0L
        pendingDirection = null
        pendingKeyMs = 0L
        lastKeyPressMs = 0L
    }

    @Synchronized
    fun noteKeyPressed(direction: VolumeDirection, nowMs: Long) {
        pendingDirection = direction
        pendingKeyMs = nowMs
        lastKeyPressMs = nowMs
    }

    @Synchronized
    fun hasRecentKeyPress(nowMs: Long, windowMs: Long = KEY_TRIGGER_WINDOW_MS): Boolean =
        lastKeyPressMs > 0L && nowMs - lastKeyPressMs in 0..windowMs

    @Synchronized
    fun shouldFallbackEmitKeyEdge(nowMs: Long): Boolean {
        val dir = pendingDirection ?: return false
        if (nowMs - pendingKeyMs > KEY_EDGE_WINDOW_MS) return false
        return lastPostedMs < pendingKeyMs && (dir == VolumeDirection.Up || dir == VolumeDirection.Down || dir == VolumeDirection.Muted)
    }

    @Synchronized
    fun consumePendingDirection(nowMs: Long): VolumeDirection? {
        val dir = pendingDirection
        return if (dir != null && nowMs - pendingKeyMs <= KEY_EDGE_WINDOW_MS) {
            pendingDirection = null
            dir
        } else {
            pendingDirection = null
            null
        }
    }

    @Synchronized
    fun preferredStream(fallbackActiveStream: Int, nowMs: Long): Int =
        if (lastPostedMs > 0L && nowMs - lastPostedMs <= STICKY_STREAM_WINDOW_MS) lastStreamType
        else fallbackActiveStream

    @Synchronized
    fun onSnapshot(
        snapshot: VolumeSnapshot,
        nowMs: Long,
        forceEmit: Boolean = false,
        explicitDirection: VolumeDirection? = null
    ): IslandNotification? {
        if (snapshot.streamType !in VolumeStreams.TRACKED) return null
        val prev = snapshots[snapshot.streamType]
        val changed = prev == null ||
            prev.level != snapshot.level ||
            prev.muted != snapshot.muted ||
            prev.max != snapshot.max

        snapshots[snapshot.streamType] = snapshot
        if (!changed && !forceEmit) return null

        // Some ROMs emit paired SYSTEM / NOTIFICATION broadcasts right after adjusting RING or MEDIA.
        if (!forceEmit) {
            if (snapshot.streamType == AudioManager.STREAM_SYSTEM &&
                nowMs - lastPrimaryChangeMs < BURST_WINDOW_MS
            ) {
                return null
            }
            if (snapshot.streamType == AudioManager.STREAM_NOTIFICATION &&
                nowMs - lastRingChangeMs < BURST_WINDOW_MS
            ) {
                return null
            }
        }

        if (snapshot.streamType != AudioManager.STREAM_SYSTEM) {
            lastPrimaryChangeMs = nowMs
        }
        if (snapshot.streamType == AudioManager.STREAM_RING) {
            lastRingChangeMs = nowMs
        }
        lastPostedMs = nowMs
        lastStreamType = snapshot.streamType

        val reqDir = explicitDirection ?: consumePendingDirection(nowMs)
        val volumeStream = VolumeStreams.toVolumeStream(snapshot.streamType)
        val effectiveMuted = snapshot.muted || (snapshot.level <= 0 && snapshot.min == 0)
        val effectiveLevel = if (effectiveMuted) 0 else snapshot.level.coerceIn(0, snapshot.max)
        val prevEffectiveLevel = prev?.let { if (it.muted) 0 else it.level }
        val prevPercent = prev?.let { VolumeStates.levelPercent(it.level, it.max, it.muted) }
        val nextPercent = VolumeStates.levelPercent(snapshot.level, snapshot.max, effectiveMuted)
        val direction = VolumeStates.directionOf(
            previousLevel = prevEffectiveLevel,
            previousMuted = prev?.muted,
            nextLevel = effectiveLevel,
            nextMuted = effectiveMuted,
            requestedDirection = reqDir
        )

        return IslandNotification(
            key = key,
            packageName = "com.android.systemui",
            appName = "System",
            title = volumeStream.pulseTitle,
            text = "$nextPercent%",
            category = VolumeStates.encodeCategory(
                stream = volumeStream,
                direction = direction,
                previousPercent = prevPercent,
                muted = effectiveMuted
            ),
            progress = effectiveLevel,
            progressMax = snapshot.max.coerceAtLeast(1),
            mode = IslandMode.Volume,
            timeMillis = nowMs
        )
    }

    @Synchronized
    fun hasRecentBroadcast(nowMs: Long, windowMs: Long = OBSERVER_DEDUP_MS): Boolean =
        nowMs - lastPostedMs < windowMs

    companion object {
        const val KEY_VOLUME = "system_volume"
        const val BURST_WINDOW_MS = 220L
        const val KEY_EDGE_WINDOW_MS = 450L
        const val KEY_TRIGGER_WINDOW_MS = 1_500L
        const val STICKY_STREAM_WINDOW_MS = 4_000L
        const val OBSERVER_DEDUP_MS = 180L
    }
}

/**
 * Monitors system volume changes via [VOLUME_CHANGED_ACTION], mute broadcasts, a [Settings.System] fallback observer,
 * and optional hardware volume key hints (for edge presses at 0% or 100%). Updates the volume island card in-place
 * while active and keeps it alive until interaction in the expanded card stops.
 */
class VolumeEventMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repository: INotificationRepository,
    private val settingsProvider: () -> SmartIslandSettings,
    private val shadeOpen: StateFlow<Boolean>? = null,
    private val isVolumeCardExpanded: () -> Boolean = { false }
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val audioSource: VolumeAudioSource? = audioManager?.let(::AndroidVolumeAudioSource)
    private val tracker = VolumeEventTracker()

    private var receiver: BroadcastReceiver? = null
    private var settingsObserver: ContentObserver? = null
    private var dismissJob: Job? = null
    private var observerPollJob: Job? = null
    private var keyEdgeJob: Job? = null

    fun start() {
        if (receiver != null || audioSource == null) return
        tracker.captureBaseline(VolumeStreams.TRACKED.mapNotNull { audioSource.snapshot(it) })

        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                runCatchingLogged(TAG, "Volume broadcast handling failed") {
                    val action = intent?.action ?: return@runCatchingLogged
                    when (action) {
                        ACTION_VOLUME_CHANGED,
                        ACTION_STREAM_MUTE_CHANGED -> {
                            val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                            if (stream !in VolumeStreams.TRACKED) return@runCatchingLogged
                            val now = System.currentTimeMillis()
                            val snap = audioSource.snapshot(stream) ?: return@runCatchingLogged
                            tracker.onSnapshot(snap, now)?.let(::postCard)
                        }
                        ACTION_MASTER_MUTE_CHANGED -> {
                            val now = System.currentTimeMillis()
                            val stream = tracker.preferredStream(audioSource.activeStreamType(), now)
                            val snap = audioSource.snapshot(stream) ?: return@runCatchingLogged
                            tracker.onSnapshot(snap, now, forceEmit = true)?.let(::postCard)
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_VOLUME_CHANGED)
            addAction(ACTION_STREAM_MUTE_CHANGED)
            addAction(ACTION_MASTER_MUTE_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(context, r, filter, ContextCompat.RECEIVER_EXPORTED)
            receiver = r
        } catch (e: Exception) {
            AppLogRecorder.e(TAG, "register volume receiver failed", e)
        }

        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                runCatchingLogged(TAG, "Volume observer handling failed") {
                    val settings = settingsProvider()
                    if (!settings.enabled || !settings.isEventEnabled(IslandEvent.VOLUME.id)) {
                        return@runCatchingLogged
                    }
                    val segment = uri?.lastPathSegment
                    if (segment != null && !segment.startsWith("volume_")) return@runCatchingLogged
                    observerPollJob?.cancel()
                    observerPollJob = scope.launch {
                        runSuspendCatchingLogged(TAG, "Volume fallback poll failed") {
                            delay(OBSERVER_SETTLE_MS)
                            pollFallbackChanges()
                        }
                    }
                }
            }
        }
        runCatchingLogged(TAG, "register volume settings observer failed") {
            context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, obs)
            settingsObserver = obs
        }
    }

    fun stop() {
        receiver?.let { r ->
            runCatchingLogged(TAG, "unregister volume receiver failed") { context.unregisterReceiver(r) }
        }
        receiver = null
        settingsObserver?.let { obs ->
            runCatchingLogged(TAG, "unregister volume observer failed") {
                context.contentResolver.unregisterContentObserver(obs)
            }
        }
        settingsObserver = null
        dismissJob?.cancel()
        dismissJob = null
        observerPollJob?.cancel()
        observerPollJob = null
        keyEdgeJob?.cancel()
        keyEdgeJob = null
        repository.removeNotification(VolumeEventTracker.KEY_VOLUME)
    }

    /** Records a hardware volume key press so clamping at 0% or 100% still surfaces the volume pulse. */
    fun onVolumeKeyPressed(keyCode: Int) {
        val source = audioSource ?: return
        val settings = settingsProvider()
        if (!settings.enabled || !settings.isEventEnabled(IslandEvent.VOLUME.id)) return
        val direction = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> VolumeDirection.Up
            KeyEvent.KEYCODE_VOLUME_DOWN -> VolumeDirection.Down
            KeyEvent.KEYCODE_VOLUME_MUTE -> VolumeDirection.Muted
            else -> return
        }
        val now = System.currentTimeMillis()
        tracker.noteKeyPressed(direction, now)
        keyEdgeJob?.cancel()
        keyEdgeJob = scope.launch {
            runSuspendCatchingLogged(TAG, "Volume key edge check failed") {
                delay(KEY_EDGE_CONFIRM_MS)
                val checkNow = System.currentTimeMillis()
                if (!tracker.shouldFallbackEmitKeyEdge(checkNow)) return@runSuspendCatchingLogged
                val stream = tracker.preferredStream(source.activeStreamType(), checkNow)
                val snap = source.snapshot(stream) ?: return@runSuspendCatchingLogged
                val explicitDir = tracker.consumePendingDirection(checkNow)
                tracker.onSnapshot(snap, checkNow, forceEmit = true, explicitDirection = explicitDir)
                    ?.let { postCard(it, fromKeyFallback = true) }
            }
        }
    }

    private fun pollFallbackChanges() {
        val source = audioSource ?: return
        val now = System.currentTimeMillis()
        if (tracker.hasRecentBroadcast(now)) return
        for (stream in VolumeStreams.TRACKED) {
            val snap = source.snapshot(stream) ?: continue
            val card = tracker.onSnapshot(snap, now)
            if (card != null) {
                postCard(card)
                break
            }
        }
    }

    private fun postCard(card: IslandNotification, fromKeyFallback: Boolean = false) {
        val settings = settingsProvider()
        if (!settings.enabled || !settings.isEventEnabled(IslandEvent.VOLUME.id)) return
        if (settings.volumeOnlyOnKeyPress && !fromKeyFallback && !tracker.hasRecentKeyPress(System.currentTimeMillis())) {
            return
        }
        if (shadeOpen?.value == true && settings.hideInShade) return
        repository.postSystemEvent(card, IslandEvent.VOLUME.id, settings)
        scheduleDismiss()
    }

    private fun scheduleDismiss() {
        dismissJob?.cancel()
        dismissJob = scope.launch {
            runSuspendCatchingLogged(TAG, "Volume card auto-dismiss failed") {
                while (true) {
                    while (isVolumeCardExpanded()) {
                        delay(EXPANDED_RECHECK_MS)
                    }
                    delay(IslandTimings.VOLUME_CARD_MS)
                    if (!isVolumeCardExpanded()) break
                }
                repository.removeNotification(VolumeEventTracker.KEY_VOLUME)
            }
        }
    }

    private companion object {
        const val TAG = "VolumeEventMonitor"
        const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        const val ACTION_STREAM_MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"
        const val ACTION_MASTER_MUTE_CHANGED = "android.media.MASTER_MUTE_CHANGED_ACTION"
        const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val OBSERVER_SETTLE_MS = 45L
        const val KEY_EDGE_CONFIRM_MS = 85L
        const val EXPANDED_RECHECK_MS = 250L
    }
}
