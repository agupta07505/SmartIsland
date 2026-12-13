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
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.data.INotificationRepository
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.model.IslandEvent
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.IslandNotification
import com.agupta07505.smartisland.model.IslandTimings
import com.agupta07505.smartisland.model.VolumeDirection
import com.agupta07505.smartisland.model.VolumeKeyRules
import com.agupta07505.smartisland.model.VolumeRingerMode
import com.agupta07505.smartisland.model.VolumeStates
import com.agupta07505.smartisland.model.VolumeStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Snapshot of one Android audio stream's current level and mute state. */
data class VolumeSnapshot(
    val streamType: Int,
    val level: Int,
    val min: Int,
    val max: Int,
    val muted: Boolean
)

/** Result of a volume or ringer-mode change request against Android [AudioManager]. */
sealed interface VolumeActionOutcome {
    data object Applied : VolumeActionOutcome
    data class DndAccessRequired(val attemptedAction: String) : VolumeActionOutcome
    data object Unavailable : VolumeActionOutcome
}

/** Shared signal hub for ringer-mode updates and DND policy access prompts inside the overlay UI. */
object VolumeRingerSync {
    private val _ringerVersion = MutableStateFlow(0)
    val ringerVersion: StateFlow<Int> = _ringerVersion.asStateFlow()

    private val _dndPromptNeeded = MutableStateFlow(false)
    val dndPromptNeeded: StateFlow<Boolean> = _dndPromptNeeded.asStateFlow()

    @Volatile
    private var monitorRefreshHook: ((VolumeRingerMode) -> Unit)? = null

    internal fun attachMonitor(hook: (VolumeRingerMode) -> Unit) {
        monitorRefreshHook = hook
    }

    internal fun detachMonitor() {
        monitorRefreshHook = null
    }

    fun markDndRequired(needed: Boolean) {
        _dndPromptNeeded.value = needed
    }

    fun notifyRingerChanged(mode: VolumeRingerMode) {
        _ringerVersion.update { it + 1 }
        _dndPromptNeeded.value = false
        monitorRefreshHook?.invoke(mode)
    }
}

/** Abstraction over [AudioManager] stream reads so volume tracking can be unit-tested without Android framework mocks. */
internal interface VolumeAudioSource {
    fun snapshot(streamType: Int): VolumeSnapshot?
    fun activeStreamType(): Int
    fun ringerMode(): VolumeRingerMode = VolumeRingerMode.Normal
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

    @StringRes
    fun pulseTitleRes(stream: VolumeStream): Int = when (stream) {
        VolumeStream.Music -> R.string.vol_stream_music_pulse
        VolumeStream.Ring -> R.string.vol_stream_ring_pulse
        VolumeStream.Call -> R.string.vol_stream_call_pulse
        VolumeStream.Alarm -> R.string.vol_stream_alarm_pulse
        VolumeStream.Notification -> R.string.vol_stream_notification_pulse
        VolumeStream.System -> R.string.vol_stream_system_pulse
    }

    @StringRes
    fun expandedTitleRes(stream: VolumeStream): Int = when (stream) {
        VolumeStream.Music -> R.string.vol_stream_music_expanded
        VolumeStream.Ring -> R.string.vol_stream_ring_expanded
        VolumeStream.Call -> R.string.vol_stream_call_expanded
        VolumeStream.Alarm -> R.string.vol_stream_alarm_expanded
        VolumeStream.Notification -> R.string.vol_stream_notification_expanded
        VolumeStream.System -> R.string.vol_stream_system_expanded
    }

    @StringRes
    fun ringerLabelRes(mode: VolumeRingerMode): Int = when (mode) {
        VolumeRingerMode.Normal -> R.string.vol_ringer_normal
        VolumeRingerMode.Vibrate -> R.string.vol_ringer_vibrate
        VolumeRingerMode.Silent -> R.string.vol_ringer_silent
    }

    fun pulseTitle(context: Context, stream: VolumeStream): String = context.getString(pulseTitleRes(stream))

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

    fun readRingerMode(audioManager: AudioManager?): VolumeRingerMode =
        VolumeRingerMode.fromWire(audioManager?.ringerMode)

    fun readRingerMode(context: Context): VolumeRingerMode {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        return readRingerMode(am)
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

    fun setStreamLevel(context: Context, stream: VolumeStream, level: Int): VolumeActionOutcome {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return VolumeActionOutcome.Unavailable
        val streamType = toAndroidStream(stream)
        val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            am.getStreamMinVolume(streamType).coerceIn(0, max)
        } else {
            0
        }
        val clamped = level.coerceIn(min, max)
        if ((stream == VolumeStream.Ring || stream == VolumeStream.Notification) &&
            clamped == 0 && !DndModeReader.hasPolicyAccess(context)
        ) {
            VolumeRingerSync.markDndRequired(true)
            return VolumeActionOutcome.DndAccessRequired("ring_zero")
        }
        return try {
            if (clamped > 0 && am.isStreamMute(streamType)) {
                am.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, 0)
            }
            if (am.getStreamVolume(streamType) != clamped) {
                am.setStreamVolume(streamType, clamped, 0)
            }
            if ((stream == VolumeStream.Ring || stream == VolumeStream.Notification) &&
                clamped == 0 && am.getStreamVolume(streamType) > 0 && !DndModeReader.hasPolicyAccess(context)
            ) {
                VolumeRingerSync.markDndRequired(true)
                VolumeActionOutcome.DndAccessRequired("ring_zero")
            } else {
                VolumeRingerSync.markDndRequired(false)
                VolumeRingerSync.notifyRingerChanged(readRingerMode(am))
                VolumeActionOutcome.Applied
            }
        } catch (_: SecurityException) {
            AppLogRecorder.w(TAG, "DND policy access required to set ${stream.id} to $clamped")
            VolumeRingerSync.markDndRequired(true)
            VolumeActionOutcome.DndAccessRequired("ring_zero")
        } catch (e: Exception) {
            AppLogRecorder.e(TAG, "Could not change ${stream.id} volume", e)
            VolumeActionOutcome.Unavailable
        }
    }

    fun toggleMute(context: Context, stream: VolumeStream): VolumeActionOutcome {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return VolumeActionOutcome.Unavailable
        val streamType = toAndroidStream(stream)
        val wasMuted = am.isStreamMute(streamType) || am.getStreamVolume(streamType) <= 0
        val direction = if (wasMuted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE
        if (!wasMuted && (stream == VolumeStream.Ring || stream == VolumeStream.Notification) &&
            !DndModeReader.hasPolicyAccess(context)
        ) {
            VolumeRingerSync.markDndRequired(true)
            return VolumeActionOutcome.DndAccessRequired("mute_${stream.id}")
        }
        return try {
            am.adjustStreamVolume(streamType, direction, 0)
            val nowMuted = am.isStreamMute(streamType) || am.getStreamVolume(streamType) <= 0
            if (nowMuted == wasMuted && (stream == VolumeStream.Ring || stream == VolumeStream.Notification) &&
                !DndModeReader.hasPolicyAccess(context)
            ) {
                VolumeRingerSync.markDndRequired(true)
                VolumeActionOutcome.DndAccessRequired("mute_${stream.id}")
            } else {
                VolumeRingerSync.markDndRequired(false)
                VolumeRingerSync.notifyRingerChanged(readRingerMode(am))
                VolumeActionOutcome.Applied
            }
        } catch (_: SecurityException) {
            AppLogRecorder.w(TAG, "DND policy access required to mute ${stream.id}")
            VolumeRingerSync.markDndRequired(true)
            VolumeActionOutcome.DndAccessRequired("mute_${stream.id}")
        } catch (e: Exception) {
            AppLogRecorder.e(TAG, "Could not toggle mute on ${stream.id}", e)
            VolumeActionOutcome.Unavailable
        }
    }

    fun setRingerMode(context: Context, target: VolumeRingerMode): VolumeActionOutcome {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return VolumeActionOutcome.Unavailable
        val current = readRingerMode(am)
        if (current == target) {
            VolumeRingerSync.markDndRequired(false)
            return VolumeActionOutcome.Applied
        }
        if ((target == VolumeRingerMode.Silent || current == VolumeRingerMode.Silent) &&
            !DndModeReader.hasPolicyAccess(context)
        ) {
            VolumeRingerSync.markDndRequired(true)
            return VolumeActionOutcome.DndAccessRequired("ringer_${target.id}")
        }
        return try {
            am.ringerMode = target.wireCode
            val confirmed = readRingerMode(am)
            if (confirmed == target) {
                VolumeRingerSync.notifyRingerChanged(confirmed)
                VolumeActionOutcome.Applied
            } else if (!DndModeReader.hasPolicyAccess(context)) {
                VolumeRingerSync.markDndRequired(true)
                VolumeActionOutcome.DndAccessRequired("ringer_${target.id}")
            } else {
                VolumeActionOutcome.Unavailable
            }
        } catch (_: SecurityException) {
            AppLogRecorder.w(TAG, "DND policy access required for ringer mode ${target.id}")
            VolumeRingerSync.markDndRequired(true)
            VolumeActionOutcome.DndAccessRequired("ringer_${target.id}")
        } catch (e: Exception) {
            AppLogRecorder.e(TAG, "Could not change ringer mode to ${target.id}", e)
            VolumeActionOutcome.Unavailable
        }
    }

    fun cycleRingerMode(context: Context): Pair<VolumeRingerMode, VolumeActionOutcome> {
        val current = readRingerMode(context)
        val target = current.next()
        val outcome = setRingerMode(context, target)
        return readRingerMode(context) to outcome
    }

    fun openNotificationPolicySettings(context: Context) {
        runCatchingLogged(TAG, "Could not open DND policy settings") {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private const val TAG = "VolumeStreams"
}

private class AndroidVolumeAudioSource(private val audioManager: AudioManager) : VolumeAudioSource {
    override fun snapshot(streamType: Int): VolumeSnapshot? = VolumeStreams.snapshot(audioManager, streamType)

    override fun activeStreamType(): Int =
        if (audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
        ) AudioManager.STREAM_VOICE_CALL
        else AudioManager.STREAM_MUSIC

    override fun ringerMode(): VolumeRingerMode = VolumeStreams.readRingerMode(audioManager)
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

    @Synchronized
    fun captureBaseline(initial: List<VolumeSnapshot>) {
        snapshots.clear()
        initial.forEach { snapshots[it.streamType] = it }
        lastPrimaryChangeMs = 0L
        lastRingChangeMs = 0L
        lastPostedMs = 0L
        pendingDirection = null
        pendingKeyMs = 0L
    }

    @Synchronized
    fun noteKeyPressed(direction: VolumeDirection, nowMs: Long) {
        pendingDirection = direction
        pendingKeyMs = nowMs
    }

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
        explicitDirection: VolumeDirection? = null,
        ringerMode: VolumeRingerMode = VolumeRingerMode.Normal,
        titleOverride: String? = null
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
            title = titleOverride ?: volumeStream.pulseTitle,
            text = "$nextPercent%",
            category = VolumeStates.encodeCategory(
                stream = volumeStream,
                direction = direction,
                previousPercent = prevPercent,
                muted = effectiveMuted,
                ringerMode = ringerMode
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
                val action = intent?.action ?: return
                when (action) {
                    ACTION_VOLUME_CHANGED,
                    ACTION_STREAM_MUTE_CHANGED -> {
                        val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                        if (stream !in VolumeStreams.TRACKED) return
                        val now = System.currentTimeMillis()
                        val snap = audioSource.snapshot(stream) ?: return
                        postSnapshot(snap, now)
                    }
                    ACTION_MASTER_MUTE_CHANGED -> {
                        val now = System.currentTimeMillis()
                        val stream = tracker.preferredStream(audioSource.activeStreamType(), now)
                        val snap = audioSource.snapshot(stream) ?: return
                        postSnapshot(snap, now, forceEmit = true)
                    }
                    AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                        refreshActiveVolumeCardForRinger(audioSource.ringerMode())
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_VOLUME_CHANGED)
            addAction(ACTION_STREAM_MUTE_CHANGED)
            addAction(ACTION_MASTER_MUTE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        try {
            ContextCompat.registerReceiver(context, r, filter, ContextCompat.RECEIVER_EXPORTED)
        } catch (e: Exception) {
            AppLogRecorder.e(TAG, "register volume receiver failed", e)
        }
        receiver = r
        VolumeRingerSync.attachMonitor { mode -> refreshActiveVolumeCardForRinger(mode) }

        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                val segment = uri?.lastPathSegment
                if (segment != null && !segment.startsWith("volume_")) return
                observerPollJob?.cancel()
                observerPollJob = scope.launch {
                    delay(OBSERVER_SETTLE_MS)
                    pollFallbackChanges()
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
        VolumeRingerSync.detachMonitor()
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

    /**
     * Adjusts the active stream directly with `flags = 0` when hardware volume panel replacement is enabled,
     * updating the Smart Island progress card immediately for initial presses and key repeats.
     */
    fun adjustReplacedVolumeKey(keyCode: Int): Boolean {
        val am = audioManager ?: return false
        val source = audioSource ?: return false
        val adjustDir = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            KeyEvent.KEYCODE_VOLUME_MUTE -> AudioManager.ADJUST_TOGGLE_MUTE
            else -> return false
        }
        val direction = VolumeKeyRules.directionForKey(keyCode) ?: return false
        val now = System.currentTimeMillis()
        val stream = tracker.preferredStream(source.activeStreamType(), now)
        return try {
            am.adjustStreamVolume(stream, adjustDir, 0)
            val snap = source.snapshot(stream) ?: return false
            val streamEnum = VolumeStreams.toVolumeStream(snap.streamType)
            tracker.onSnapshot(
                snapshot = snap,
                nowMs = now,
                forceEmit = true,
                explicitDirection = direction,
                ringerMode = source.ringerMode(),
                titleOverride = VolumeStreams.pulseTitle(context, streamEnum)
            )?.let(::postCard)
            true
        } catch (_: SecurityException) {
            false
        } catch (e: Exception) {
            AppLogRecorder.w(TAG, "Replacing system volume step failed, falling back to system handler", e)
            false
        }
    }

    /** Records a hardware volume key press so clamping at 0% or 100% still surfaces the volume pulse. */
    fun onVolumeKeyPressed(keyCode: Int) {
        val source = audioSource ?: return
        val direction = VolumeKeyRules.directionForKey(keyCode) ?: return
        val now = System.currentTimeMillis()
        tracker.noteKeyPressed(direction, now)
        keyEdgeJob?.cancel()
        keyEdgeJob = scope.launch {
            delay(KEY_EDGE_CONFIRM_MS)
            val checkNow = System.currentTimeMillis()
            if (!tracker.shouldFallbackEmitKeyEdge(checkNow)) return@launch
            val stream = tracker.preferredStream(source.activeStreamType(), checkNow)
            val snap = source.snapshot(stream) ?: return@launch
            val explicitDir = tracker.consumePendingDirection(checkNow)
            postSnapshot(snap, checkNow, forceEmit = true, explicitDirection = explicitDir)
        }
    }

    private fun refreshActiveVolumeCardForRinger(mode: VolumeRingerMode) {
        val hasVolume = repository.notifications.value.any { it.key == VolumeEventTracker.KEY_VOLUME }
        if (!hasVolume) return
        repository.updateNotification(VolumeEventTracker.KEY_VOLUME) { VolumeStates.withRingerMode(it, mode) }
        scheduleDismiss()
    }

    private fun postSnapshot(
        snap: VolumeSnapshot,
        nowMs: Long,
        forceEmit: Boolean = false,
        explicitDirection: VolumeDirection? = null
    ) {
        val source = audioSource ?: return
        val streamEnum = VolumeStreams.toVolumeStream(snap.streamType)
        tracker.onSnapshot(
            snapshot = snap,
            nowMs = nowMs,
            forceEmit = forceEmit,
            explicitDirection = explicitDirection,
            ringerMode = source.ringerMode(),
            titleOverride = VolumeStreams.pulseTitle(context, streamEnum)
        )?.let(::postCard)
    }

    private fun pollFallbackChanges() {
        val source = audioSource ?: return
        val now = System.currentTimeMillis()
        if (tracker.hasRecentBroadcast(now)) return
        for (stream in VolumeStreams.TRACKED) {
            val snap = source.snapshot(stream) ?: continue
            val streamEnum = VolumeStreams.toVolumeStream(snap.streamType)
            val card = tracker.onSnapshot(
                snapshot = snap,
                nowMs = now,
                ringerMode = source.ringerMode(),
                titleOverride = VolumeStreams.pulseTitle(context, streamEnum)
            )
            if (card != null) {
                postCard(card)
                break
            }
        }
    }

    private fun postCard(card: IslandNotification) {
        val settings = settingsProvider()
        if (!settings.enabled || !settings.isEventEnabled(IslandEvent.VOLUME.id)) return
        if (shadeOpen?.value == true && settings.hideInShade) return
        repository.postSystemEvent(card, IslandEvent.VOLUME.id, settings)
        scheduleDismiss()
    }

    private fun scheduleDismiss() {
        dismissJob?.cancel()
        dismissJob = scope.launch {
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
