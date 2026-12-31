/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.service

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.util.AppEventRules
import com.agupta07505.smartisland.util.AppLogRecorder
import com.agupta07505.smartisland.util.runCatchingLogged
import com.agupta07505.smartisland.util.runSuspendCatchingLogged
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "SmartIslandNotificationListener"
private const val KEY_SOUND_DEBOUNCE_MS = 600L
private const val APP_SOUND_DEBOUNCE_MS = 250L
private const val MAX_CONCURRENT_PLAYERS = 4

internal data class CapturedNotificationRanking(
    val hasChannel: Boolean,
    val importance: Int,
    val soundUri: Uri?,
    val audioAttributes: AudioAttributes?,
    val matchesInterruptionFilter: Boolean,
    val shouldVibrate: Boolean = false
)

internal data class AndroidResourceRef(
    val packageName: String,
    val type: String?,
    val nameOrId: String
)

internal object NotificationSoundRules {
    const val DEFAULT_SYSTEM_SOUND = "smartisland:default_notification"
    private val USER_SCOPED_AUTHORITY = Regex("""^\d+@(.+)$""")
    private val DEFAULT_NOTIFICATION_URI_STR = "content://settings/system/notification_sound"

    fun selectSoundUriString(
        hasChannel: Boolean,
        channelImportance: Int,
        channelSoundUri: String?,
        payloadSoundUri: String?,
        payloadDefaults: Int,
        onlyAlertOnce: Boolean
    ): String? {
        if (hasChannel) {
            if (channelImportance < NotificationManager.IMPORTANCE_DEFAULT) return null
            val clean = channelSoundUri?.trim().orEmpty()
            return clean.takeIf { it.isNotEmpty() }
        }

        val cleanPayload = payloadSoundUri?.trim().orEmpty()
        if (cleanPayload.isNotEmpty()) return cleanPayload
        if ((payloadDefaults and Notification.DEFAULT_SOUND) != 0) return DEFAULT_SYSTEM_SOUND
        // Ranking missing on some OEMs/immediate-cancel: alert with system default only if not quiet
        return if (!onlyAlertOnce) DEFAULT_SYSTEM_SOUND else null
    }

    fun isSystemDefaultSoundUri(uri: String): Boolean {
        if (uri == DEFAULT_SYSTEM_SOUND) return true
        val stripped = stripUserPrefix(uri)
        return uri == DEFAULT_NOTIFICATION_URI_STR || stripped == DEFAULT_NOTIFICATION_URI_STR
    }

    fun candidateUriStrings(rawUri: String): List<String> = buildList {
        val clean = rawUri.trim()
        if (clean.isEmpty()) return@buildList
        add(clean)
        val unprefixed = stripUserPrefix(clean)
        if (unprefixed != clean) add(unprefixed)
    }

    fun parseAndroidResourceUri(uri: String): AndroidResourceRef? {
        if (!uri.startsWith("android.resource://")) return null
        val rest = uri.removePrefix("android.resource://")
        val segments = rest.split('/').filter { it.isNotEmpty() }
        return when (segments.size) {
            2 -> AndroidResourceRef(packageName = segments[0], type = null, nameOrId = segments[1])
            3 -> AndroidResourceRef(packageName = segments[0], type = segments[1], nameOrId = segments[2])
            else -> null
        }
    }

    private fun stripUserPrefix(uri: String): String {
        val schemeIdx = uri.indexOf("://")
        if (schemeIdx < 0) return uri
        val scheme = uri.substring(0, schemeIdx)
        val afterScheme = uri.substring(schemeIdx + 3)
        val slashIdx = afterScheme.indexOf('/')
        val authority = if (slashIdx >= 0) afterScheme.substring(0, slashIdx) else afterScheme
        val path = if (slashIdx >= 0) afterScheme.substring(slashIdx) else ""
        val match = USER_SCOPED_AUTHORITY.matchEntire(authority) ?: return uri
        return "$scheme://${match.groupValues[1]}$path"
    }
}

internal class NotificationSoundPlayer(
    private val context: Context,
    private val settings: () -> SmartIslandSettings,
    private val ranking: () -> RankingMap?,
    private val blockedByDoNotDisturb: (StatusBarNotification, CapturedNotificationRanking?) -> Boolean
) {
    private val playExceptionHandler = CoroutineExceptionHandler { _, error ->
        AppLogRecorder.e(TAG, "Unhandled sound playback failure", error)
    }

    private val playScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1) + playExceptionHandler)
    private val lastPlayedByKey = ConcurrentHashMap<String, Long>()
    private val lastPlayedByApp = ConcurrentHashMap<String, Long>()
    private val activePlayers: MutableSet<MediaPlayer> = Collections.synchronizedSet(LinkedHashSet())
    private val activeRingtones: MutableSet<Ringtone> = Collections.synchronizedSet(LinkedHashSet())

    fun reset() {
        lastPlayedByKey.clear()
        lastPlayedByApp.clear()
        synchronized(activePlayers) {
            activePlayers.toList().forEach { releasePlayer(it) }
            activePlayers.clear()
        }
        synchronized(activeRingtones) {
            activeRingtones.toList().forEach { quietlyStopRingtone(it) }
            activeRingtones.clear()
        }
    }

    fun play(sbn: StatusBarNotification, captured: CapturedNotificationRanking? = null) {
        if (!AppEventRules.maySound(settings().disabledSoundPackages, sbn.packageName)) return
        val resolvedCaptured = captured?.takeIf { it.hasChannel } ?: captureRanking(sbn.key, null, ranking()) ?: captured
        if (blockedByDoNotDisturb(sbn, resolvedCaptured)) {
            AppLogRecorder.d(TAG, "sound skipped (DND) for ${sbn.packageName}")
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (!claimSoundSlot(sbn.key, sbn.packageName, now)) return

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val ringerMode = audioManager.ringerMode
        if (ringerMode == AudioManager.RINGER_MODE_SILENT) {
            AppLogRecorder.d(TAG, "sound skipped (silent ringer) for ${sbn.packageName}")
            return
        }

        val notification = sbn.notification
        val onlyAlertOnce = (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
        @Suppress("DEPRECATION")
        val payloadSoundUri = notification.sound?.toString()
        @Suppress("DEPRECATION")
        val payloadDefaults = notification.defaults
        @Suppress("DEPRECATION")
        val payloadVibrate = notification.vibrate
        val audioAttributes = resolvedCaptured?.audioAttributes ?: notification.audioAttributes

        val shouldVibrate = if (resolvedCaptured?.hasChannel == true) {
            resolvedCaptured.importance >= NotificationManager.IMPORTANCE_DEFAULT &&
                resolvedCaptured.shouldVibrate && !onlyAlertOnce
        } else {
            !onlyAlertOnce && ((payloadDefaults and Notification.DEFAULT_VIBRATE) != 0 || payloadVibrate != null)
        }
        if (shouldVibrate) {
            replayVibration(audioAttributes)
        }
        if (ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            AppLogRecorder.d(TAG, "sound skipped (vibrate ringer) for ${sbn.packageName}")
            return
        }

        val targetUriString = NotificationSoundRules.selectSoundUriString(
            hasChannel = resolvedCaptured?.hasChannel == true,
            channelImportance = resolvedCaptured?.importance ?: NotificationManager.IMPORTANCE_DEFAULT,
            channelSoundUri = resolvedCaptured?.soundUri?.toString(),
            payloadSoundUri = payloadSoundUri,
            payloadDefaults = payloadDefaults,
            onlyAlertOnce = onlyAlertOnce
        )
        if (targetUriString == null) {
            AppLogRecorder.d(
                TAG,
                "sound skipped (no sound URI) pkg=${sbn.packageName} hasChannel=${resolvedCaptured?.hasChannel == true} " +
                    "imp=${resolvedCaptured?.importance}"
            )
            return
        }

        playScope.launch {
            runSuspendCatchingLogged(TAG, "Failed to play notification sound for ${sbn.packageName}") {
                playResolvedSound(targetUriString, audioAttributes)
            }
        }
    }

    private fun replayVibration(explicitAttrs: AudioAttributes?) {
        runCatchingLogged(TAG, "Notification vibration replay failed") {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return@runCatchingLogged
            if (!vibrator.hasVibrator()) return@runCatchingLogged
            val attrs = explicitAttrs ?: AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(180L, attrs)
            }
        }
    }

    private fun claimSoundSlot(key: String, packageName: String, now: Long): Boolean {
        val lastKey = lastPlayedByKey[key] ?: 0L
        if (now - lastKey < KEY_SOUND_DEBOUNCE_MS) return false
        val lastApp = lastPlayedByApp[packageName] ?: 0L
        if (now - lastApp < APP_SOUND_DEBOUNCE_MS) return false
        if (lastPlayedByKey.size > 64) lastPlayedByKey.clear()
        if (lastPlayedByApp.size > 64) lastPlayedByApp.clear()
        lastPlayedByKey[key] = now
        lastPlayedByApp[packageName] = now
        return true
    }

    private fun playResolvedSound(targetUriString: String, explicitAttrs: AudioAttributes?) {
        val attrs = explicitAttrs ?: AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()

        if (NotificationSoundRules.isSystemDefaultSoundUri(targetUriString)) {
            playDefaultNotificationSound(attrs)
            return
        }

        for (candidate in NotificationSoundRules.candidateUriStrings(targetUriString)) {
            if (tryPlayUri(candidate, attrs)) return
        }

        AppLogRecorder.w(TAG, "Custom notification sound unavailable ($targetUriString), falling back to default")
        playDefaultNotificationSound(attrs)
    }

    private fun playDefaultNotificationSound(attrs: AudioAttributes) {
        val actualDefault = runCatchingLogged(TAG, "Actual default notification URI lookup failed") {
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION)
        }
        val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: Settings.System.DEFAULT_NOTIFICATION_URI
        val candidates = listOfNotNull(actualDefault?.toString(), fallbackUri?.toString()).distinct()
        for (candidate in candidates) {
            if (tryPlayViaMediaPlayer(candidate, attrs)) return
            if (tryPlayViaRingtone(candidate, attrs)) return
        }
        AppLogRecorder.w(TAG, "Every default notification sound attempt failed for $candidates")
    }

    private fun tryPlayUri(uriString: String, attrs: AudioAttributes): Boolean {
        val resRef = NotificationSoundRules.parseAndroidResourceUri(uriString)
        if (resRef != null && tryPlayAndroidResource(resRef, attrs)) return true
        if (tryPlayViaMediaPlayer(uriString, attrs)) return true
        return tryPlayViaRingtone(uriString, attrs)
    }

    private fun tryPlayAndroidResource(ref: AndroidResourceRef, attrs: AudioAttributes): Boolean {
        return try {
            val pkgContext = if (ref.packageName == context.packageName) context
            else context.createPackageContext(ref.packageName, 0)
            val res = pkgContext.resources
            val resId = ref.nameOrId.toIntOrNull()
                ?: res.getIdentifier(ref.nameOrId, ref.type ?: "raw", ref.packageName)
            if (resId == 0) return false
            val afd = res.openRawResourceFd(resId) ?: return false
            try {
                playMediaPlayer(attrs) { mp ->
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
            } finally {
                runCatching { afd.close() }
            }
        } catch (e: Exception) {
            AppLogRecorder.w(TAG, "Android resource sound failed for ${ref.packageName}/${ref.nameOrId}", e)
            false
        }
    }

    private fun tryPlayViaMediaPlayer(uriString: String, attrs: AudioAttributes): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        if (tryPlayMediaPlayerWithUri(uri, attrs)) return true
        if (uri.scheme == "content") {
            val fdSuccess = try {
                val afd = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return false
                try {
                    playMediaPlayer(attrs) { mp ->
                        mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    }
                } finally {
                    runCatching { afd.close() }
                }
            } catch (_: Exception) {
                false
            }
            if (fdSuccess) return true
        } else if (uri.scheme == "file") {
            val path = uri.path ?: return false
            val file = File(path)
            if (file.canRead()) {
                return try {
                    FileInputStream(file).use { fis ->
                        playMediaPlayer(attrs) { mp -> mp.setDataSource(fis.fd) }
                    }
                } catch (_: Exception) {
                    false
                }
            }
        }
        return false
    }

    private fun tryPlayMediaPlayerWithUri(uri: Uri, attrs: AudioAttributes): Boolean = try {
        playMediaPlayer(attrs) { mp -> mp.setDataSource(context, uri) }
    } catch (_: Exception) {
        false
    }

    private fun playMediaPlayer(attrs: AudioAttributes, configureDataSource: (MediaPlayer) -> Unit): Boolean {
        trimPlayersIfFull()
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(attrs)
            configureDataSource(mp)
            mp.prepare()
            activePlayers.add(mp)
            mp.setOnCompletionListener { releasePlayer(it) }
            mp.setOnErrorListener { player, _, _ ->
                releasePlayer(player)
                true
            }
            mp.start()
            true
        } catch (e: Exception) {
            AppLogRecorder.w(TAG, "MediaPlayer sound failed", e)
            releasePlayer(mp)
            false
        }
    }

    private fun tryPlayViaRingtone(uriString: String, attrs: AudioAttributes): Boolean {
        return try {
            val uri = Uri.parse(uriString)
            val ringtone = RingtoneManager.getRingtone(context, uri) ?: return false
            ringtone.audioAttributes = attrs
            synchronized(activeRingtones) {
                while (activeRingtones.size >= MAX_CONCURRENT_PLAYERS) {
                    val oldest = activeRingtones.firstOrNull() ?: break
                    activeRingtones.remove(oldest)
                    quietlyStopRingtone(oldest)
                }
                activeRingtones.add(ringtone)
            }
            ringtone.play()
            true
        } catch (e: Exception) {
            AppLogRecorder.w(TAG, "Ringtone sound failed for $uriString", e)
            false
        }
    }

    private fun trimPlayersIfFull() {
        synchronized(activePlayers) {
            while (activePlayers.size >= MAX_CONCURRENT_PLAYERS) {
                val oldest = activePlayers.firstOrNull() ?: break
                releasePlayer(oldest)
            }
        }
    }

    private fun releasePlayer(mp: MediaPlayer) {
        activePlayers.remove(mp)
        runCatching {
            if (mp.isPlaying) mp.stop()
        }
        runCatching { mp.reset() }
        runCatching { mp.release() }
    }

    private fun quietlyStopRingtone(ringtone: Ringtone) {
        runCatching {
            if (ringtone.isPlaying) ringtone.stop()
        }
    }

    companion object {
        fun captureRanking(
            key: String,
            rankingMap: RankingMap?,
            fallbackRanking: RankingMap?
        ): CapturedNotificationRanking? {
            val rank = Ranking()
            val found = (rankingMap?.getRanking(key, rank) == true) ||
                (fallbackRanking?.getRanking(key, rank) == true)
            if (!found) return null
            val channel = rank.channel
            return CapturedNotificationRanking(
                hasChannel = channel != null,
                importance = channel?.importance ?: rank.importance,
                soundUri = channel?.sound,
                audioAttributes = channel?.audioAttributes,
                matchesInterruptionFilter = rank.matchesInterruptionFilter(),
                shouldVibrate = channel?.shouldVibrate() == true
            )
        }
    }
}
