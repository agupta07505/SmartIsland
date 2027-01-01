/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.Notification
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.service.notification.StatusBarNotification
import com.agupta07505.smartisland.model.CallActionRole
import com.agupta07505.smartisland.model.IslandMode
import com.agupta07505.smartisland.model.TransferKind
import com.agupta07505.smartisland.model.VoipCallDetector

object NotificationFilter {
    private const val OWN_PACKAGE = "com.agupta07505.smartisland"

    private val SYSTEM_LEVEL_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.bluetooth",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        OWN_PACKAGE
    )

    private val TRANSFER_ALLOWED_SYSTEM_PACKAGES = setOf("com.android.bluetooth")

    fun shouldSuppressFromIsland(
        sbn: StatusBarNotification,
        packageManager: PackageManager,
        liveActivitiesEnabled: Boolean = true,
        navigationEnabled: Boolean = true,
        disabledNotificationPackages: Set<String> = emptySet(),
        deviceType: String? = null
    ): Boolean = suppressionReason(
        sbn, packageManager, liveActivitiesEnabled, navigationEnabled, disabledNotificationPackages, deviceType
    ) != null

    /**
     * Rule that keeps a notification off the island, null when it may be shown. Same rules and order as
     * [shouldSuppressFromIsland], the name goes into the diagnostic log
     */
    fun suppressionReason(
        sbn: StatusBarNotification,
        packageManager: PackageManager,
        liveActivitiesEnabled: Boolean = true,
        navigationEnabled: Boolean = true,
        disabledNotificationPackages: Set<String> = emptySet(),
        deviceType: String? = null
    ): String? {
        val packageName = sbn.packageName
        val notification = sbn.notification
        val mode = notification.toIslandMode(sbn, liveActivitiesEnabled, navigationEnabled, deviceType)

        // Hotspot, Screen Recording, Timer and Stopwatch notifications are allowed even from system / OEM frameworks
        if (mode == IslandMode.Hotspot || mode == IslandMode.ScreenRecording || mode == IslandMode.AudioRecording
            || mode == IslandMode.IncomingCall || mode == IslandMode.Timer || mode == IslandMode.Stopwatch) {
            if (packageName == OWN_PACKAGE) return "own-package"
            if (packageName in disabledNotificationPackages) return "app-disabled-in-settings"
        } else {
            // Transfers (downloads, backups, file operations) often come from foreground services with the SERVICE or
            // STATUS category, and Bluetooth file transfers from the Bluetooth stack itself, so those 2 checks are
            // relaxed for them
            val isTransfer = mode == IslandMode.DownloadUpload
            val transferFromAllowedSystem = isTransfer && packageName in TRANSFER_ALLOWED_SYSTEM_PACKAGES
            val ownDemo = packageName == OWN_PACKAGE && DemoNotification.isDemo(sbn)
            if (packageName in SYSTEM_LEVEL_PACKAGES && !transferFromAllowedSystem && !ownDemo) {
                return "system-level-package-list"
            }
            if (packageName in disabledNotificationPackages) return "app-disabled-in-settings"
            if (mode != IslandMode.Music && isSystemLevelCategory(notification,
                isTransfer)) return "system-level-category(${notification.category})"
            if (!transferFromAllowedSystem && !ownDemo && isSystemLevelPackage(
                packageName, packageManager
            )) return "system-level-package"
        }

        // Group summaries are handled in the service: cancelled from the shade, never shown in the island.
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        // WhatsApp posts its ringing / ongoing call as a CallStyle notification that carries the group-summary flag
        if (isGroupSummary && !isCallNotification(notification)) return "group-summary"

        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()
            ?: notification.tickerText?.toString()
        // Chat and inbox styles can leave title/text empty and keep their content in other extras
        val hasPlainContent = !title.isNullOrBlank() || !text.isNullOrBlank()
        val hasStyledContent = !hasPlainContent && extras != null && (
            !extras.getCharSequence(Notification.EXTRA_TITLE_BIG).isNullOrBlank() ||
                !extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).isNullOrBlank() ||
                !extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT).isNullOrBlank() ||
                (extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.isNotEmpty() == true) ||
                (extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.isNotEmpty() == true)
            )
        // A CallStyle call keeps the caller in its person extra and may leave title and text empty
        val isCallWithPerson = mode == IslandMode.IncomingCall && CallStyleExtras.callerName(notification) != null
        if (!hasStyledContent && !isCallWithPerson && title.isNullOrBlank() && text.isNullOrBlank()
            && mode != IslandMode.Stopwatch && mode != IslandMode.Timer && mode != IslandMode.ScreenRecording
            && mode != IslandMode.AudioRecording && mode != IslandMode.Music) return "empty-title-and-text"

        // The island manages the torch itself through CameraManager.TorchCallback
        val titleText = "$title $text".lowercase()
        val isTorchNotification = listOf("flashlight", "torch", "flash light").any { titleText.contains(it) }
        if (isTorchNotification && packageName != OWN_PACKAGE) {
            return "torch-notification"
        }

        val isOngoing = (notification.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0

        // A backup that says "backup in progress" is a transfer card (decided by toIslandMode), not a message poll
        val isMessageSync = isMessageSyncNotification(titleText) && mode != IslandMode.DownloadUpload
        if (isMessageSync) {
            return "message-sync-text"
        }

        val wearableText = listOfNotNull(
            title,
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            quietly { extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString() },
            notification.tickerText?.toString()
        ).joinToString(" ").lowercase()
        if (isWearableConnectionNotification(packageName, wearableText)) {
            return "wearable-connection"
        }

        if (isOngoing) {
            val isProgressNotification = !isMessageSync && (
                notification.category == Notification.CATEGORY_PROGRESS ||
                (notification.extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0) > 0
            )
            val isAlarmNotification = TimerStopwatchParser.isAlarm(notification, packageName)
            if (!isProgressNotification && !isAlarmNotification && mode != IslandMode.IncomingCall
                && mode != IslandMode.Music && mode != IslandMode.LiveActivity && mode != IslandMode.Navigation
                && mode != IslandMode.DownloadUpload && mode != IslandMode.Hotspot && mode != IslandMode.ScreenRecording
                && mode != IslandMode.AudioRecording && mode != IslandMode.Timer && mode != IslandMode.Stopwatch) {
                return "ongoing-not-a-live-card"
            }
        }

        return null
    }

    /** Is true for a call notification: category "call" or a CallStyle template, which may carry the group-summary flag. */
    fun isCallNotification(notification: Notification): Boolean =
        notification.category == Notification.CATEGORY_CALL ||
            notification.extras?.getString(Notification.EXTRA_TEMPLATE)?.endsWith("CallStyle") == true

    /** Is true for a user-installed app, decides whether a group summary is cancelled from the shade. */
    fun isThirdPartyApp(packageName: String, packageManager: PackageManager): Boolean {
        return !isSystemLevelPackage(packageName, packageManager)
    }

    /** False for system-level packages and sensitive settings such as com.android.settings. */
    fun isAppEligibleForIsland(packageName: String, packageManager: PackageManager): Boolean {
        if (packageName in SYSTEM_LEVEL_PACKAGES) return false
        return !isSystemLevelPackage(packageName, packageManager)
    }

    /** True for a connection or sync status notification from a wearable companion app or Bluetooth sync. */
    fun isWearableConnectionNotification(packageName: String, titleText: String): Boolean {
        val isWearablePackage = packageName.startsWith("com.samsung.android.app.watchmanager") ||
            packageName.startsWith("com.samsung.accessory") ||
            packageName.startsWith("com.samsung.android.gear") ||
            packageName.startsWith("com.samsung.android.waterplugin") ||
            packageName.startsWith("com.google.android.wearable") ||
            packageName.contains("watchmanager") ||
            packageName.contains("gearplugin")

        val connectionPhrases = listOf(
            "connected", "connecting", "disconnected", "disconnecting", "paired",
            "syncing", "sync complete", "bluetooth connection"
        )

        if (isWearablePackage && connectionPhrases.any { titleText.contains(it) }) {
            return true
        }

        val watchConnectionPhrases = listOf(
            "watch connected", "connected to watch", "watch disconnected", "disconnected from watch",
            "connected via bluetooth", "connected to galaxy watch", "galaxy watch connected",
            "pixel watch connected", "connected to your watch", "watch is connected",
            "wearable connected", "connected to wearable", "device connected via bluetooth"
        )

        return watchConnectionPhrases.any { titleText.contains(it) }
    }

    private fun isSystemLevelCategory(notification: Notification, isTransfer: Boolean = false): Boolean {
        if (notification.category == Notification.CATEGORY_SYSTEM ||
            notification.category == Notification.CATEGORY_ERROR
        ) {
            return true
        }
        if (isTransfer) return false
        return notification.category == Notification.CATEGORY_STATUS ||
            notification.category == Notification.CATEGORY_SERVICE
    }

    private fun isSystemLevelPackage(packageName: String, packageManager: PackageManager): Boolean {
        if (packageName in SYSTEM_LEVEL_PACKAGES) return true

        // user-facing apps (Chrome, DownloadManager, Play Store) are not internal OS components
        if (packageName == "com.android.chrome" ||
            packageName == "com.android.providers.downloads" ||
            packageName == "com.android.vending"
        ) {
            return false
        }

        val flags = runCatchingLogged("NotificationFilter", "Failed to get flags for package $packageName") {
            packageManager.getApplicationInfo(packageName, 0).flags
        } ?: 0
        val isSystemFlag = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
        if (!isSystemFlag) return false

        // system-level packages are internal OS frameworks & UI, not browser or user apps
        return packageName == "android" ||
            packageName.startsWith("com.android.systemui") ||
            packageName.startsWith("com.android.settings") ||
            packageName.startsWith("com.android.keyguard") ||
            packageName.startsWith("com.android.permissioncontroller") ||
            packageName.startsWith("com.android.shell")
    }
}

private val OEM_MEDIA_PACKAGES = setOf(
    "com.sec.android.app.music",
    "com.samsung.android.app.music"
)

fun Notification.toIslandMode(
    sbn: StatusBarNotification? = null,
    liveActivitiesEnabled: Boolean = true,
    navigationEnabled: Boolean = true,
    deviceType: String? = null
): IslandMode {
    val packageName = sbn?.packageName.orEmpty()
    val effectiveDevice = OemDeviceRules.resolveEffectiveDevice(deviceType)

    val titleText = "${extras?.getCharSequence(Notification.EXTRA_TITLE)} ${extras?.getCharSequence(Notification.EXTRA_TEXT)} ${extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)}".lowercase()

    val clockKey = sbn?.let { TimerStopwatchParser.clockKey(it) }
    if (TimerStopwatchParser.isStopwatch(this, packageName, clockKey)) {
        return IslandMode.Stopwatch
    }
    if (TimerStopwatchParser.isTimer(this, packageName, clockKey)) {
        return IslandMode.Timer
    }

    // A voice recorder's cloud backup would read as a recording in progress, so it is classified as a transfer first
    val recorderHasProgress = (extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0) > 0
    if (TransferClassifier.isRecorderTransfer(packageName, titleText, recorderHasProgress)) {
        return IslandMode.DownloadUpload
    }

    val recordingKeywords = OemDeviceRules.keywordsTrusted(this)
    if (OemDeviceRules.isAudioRecording(packageName, titleText, recordingKeywords) && !isScreenRecordingComplete()) {
        return IslandMode.AudioRecording
    }
    val isRecordingPackageOrKeyword = OemDeviceRules.isScreenRecording(packageName, titleText, effectiveDevice, recordingKeywords)
    val isScreenRecordingActive = isRecordingPackageOrKeyword && !isScreenRecordingComplete()
    if (isScreenRecordingActive) {
        return IslandMode.ScreenRecording
    }

    val isHotspot = OemDeviceRules.isHotspot(packageName, titleText)
    if (isHotspot) {
        return IslandMode.Hotspot
    }

    val isCallStyle = CallStyleExtras.isCallTemplate(this)
    val actionLabels = actions.orEmpty().map { it.title?.toString()?.lowercase().orEmpty() }
    val roles = actionLabels.map { VoipCallDetector.classifyCallAction(it) }
    // The answer side matches whole words, so "Retake" or "Mistake" do not read as "take"
    val hasIncomingCallActionPair = CallActionRole.Answer in roles &&
        actionLabels.any {
            it.contains("decline") ||
                it.contains("reject") ||
                it.contains("hang up") ||
                it.contains("dismiss")
        }
    val isInCallApp = OemDeviceRules.isInCallPackage(packageName, effectiveDevice)
    // While the system is in a VoIP call (audio mode), an ongoing notification that looks like a call (mute / hang-up
    // buttons, chronometer, call wording) is that call's card even with no call category
    val isVoipCall = VoipCallSignal.active && sbn != null &&
        VoipCallDetector.isVoipCall(toVoipFacts(packageName))
    // Answer + hang-up buttons in any supported language. Only trusted with a call signal, words like "accept" or
    // "responder" also label invites and replies
    val hasLocalizedCallPair = CallActionRole.Answer in roles && CallActionRole.HangUp in roles &&
        (category == Notification.CATEGORY_CALL || isCallStyle || fullScreenIntent != null)
    // A call-named channel (voip_notification, incoming_calls ...) marks a VoIP app's call notification when it sets
    // neither a call category nor CallStyle
    val isCallChannel = CallStyleExtras.channelLooksLikeCall(this) &&
        (fullScreenIntent != null || CallStyleExtras.looksRinging(this) || roles.any { it != CallActionRole.Other } ||
            VoipCallDetector.textLooksLikeCall(titleText))
    val isCallEvent = (category == Notification.CATEGORY_CALL || isCallStyle || hasIncomingCallActionPair
        || hasLocalizedCallPair ||
        isCallChannel || (isInCallApp && hasIncomingCallActionPair) || isVoipCall) && !isCallEnded()
    if (isCallEvent) {
        return IslandMode.IncomingCall
    }

    if (navigationEnabled && sbn != null) {
        if (NavigationParser.parse(sbn) != null) {
            return IslandMode.Navigation
        }
    }

    if (liveActivitiesEnabled && sbn != null) {
        if (LiveActivityParser.parse(sbn) != null) {
            return IslandMode.LiveActivity
        }
    }

    // A media player wins over transfer scoring: video and popup players keep a progress bar plus Pause / Stop buttons
    // that would read as "Downloading"
    val template = extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
    val isMediaStyle = template.endsWith("MediaStyle") ||
        template.endsWith("DecoratedMediaCustomViewStyle")
    val isMediaPlayer = category == Notification.CATEGORY_TRANSPORT ||
        extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true ||
        isMediaStyle ||
        MediaTransportDetector.hasTransportButtons(actions.orEmpty().map { it.title?.toString().orEmpty() })
    if (isMediaPlayer) {
        return IslandMode.Music
    }

    // TransferDetector scores bar, category, Android 16 progress style, wording, speed/size/ETA text, channels, apps
    // and buttons
    val progressMax = extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0
    val isMessageSync = isMessageSyncNotification(titleText) && progressMax <= 0 && !titleText.contains("backup")
    if (TransferDetector.evaluate(TransferInput.fromNotification(this, packageName, isMessageSync)).isTransfer) {
        return IslandMode.DownloadUpload
    }

    val hasMediaSession = extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
    val isOngoingOemMedia = (flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0 &&
        packageName.lowercase() in OEM_MEDIA_PACKAGES && progressMax <= 0
    if (category == Notification.CATEGORY_TRANSPORT || hasMediaSession || isOngoingOemMedia) {
        return IslandMode.Music
    }

    return IslandMode.Notification
}

fun Notification.isDownloadComplete(): Boolean {
    val extras = extras ?: return false
    val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
    val progressCurrent = extras.getInt(Notification.EXTRA_PROGRESS, 0)
    val isIndeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)

    if (progressMax > 0 && progressCurrent >= progressMax) return true

    val titleText = "${extras.getCharSequence(Notification.EXTRA_TITLE)} ${extras.getCharSequence(Notification.EXTRA_TEXT)} ${extras.getCharSequence(Notification.EXTRA_BIG_TEXT)}".lowercase()
    val completionKeywords = listOf(
        "complete", "completed", "finished", "downloaded", "uploaded", "exported",
        "saved", "successful", "successfully", "done", "tap to open", "tap to view",
        "file saved", "sent successfully"
    )
    if (completionKeywords.any { titleText.contains(it) }) return true
    if (TransferClassifier.COMPLETE_WORDS_I18N.any { titleText.contains(it) }) return true
    // Past-tense words also appear in running counters ("3 of 10 backed up"), so they count only once the progress bar
    // is gone
    val stillRunning = (progressMax > 0 && progressCurrent < progressMax) || isIndeterminate
    val pastTenseKeywords = listOf("backed up", "synced", "copied", "moved", "deleted", "installed", "restored")
    if (!stillRunning && pastTenseKeywords.any { titleText.contains(it) }) return true

    // No bar (Android 16 progress style, or an app that writes "45% - 2 MB/s" in the text): a speed, an ETA or a
    // percentage below 100 means still running, 100% means done
    val facts = TransferTextAnalyzer.analyze(titleText)
    if (progressMax == 0 && !isIndeterminate) {
        val percentNow = facts.percent
        if (percentNow != null && percentNow >= 100) return true
        if (facts.speed != null || facts.eta != null || (percentNow != null && percentNow < 100)) return false
    }

    // No progress bar (progressMax == 0 && !isIndeterminate) and no "downloading/uploading" in the text means it is
    // complete
    val isCurrentlyActiveText =
        (TransferClassifier.ACTIVE_WORDS + TransferClassifier.ACTIVE_WORDS_I18N + listOf("saving", "fetching"))
        .any { titleText.contains(it) }
    if (progressMax == 0 && !isIndeterminate && !isCurrentlyActiveText) {
        return true
    }

    return false
}

fun Notification.transferKind(packageName: String): TransferKind {
    val extras = extras ?: return TransferKind.DOWNLOAD
    val text = "${extras.getCharSequence(Notification.EXTRA_TITLE)} ${extras.getCharSequence(Notification.EXTRA_TEXT)} ${extras.getCharSequence(Notification.EXTRA_BIG_TEXT)}"
    return TransferClassifier.classify(packageName, text)
}

fun Notification.isScreenRecordingComplete(): Boolean {
    val extras = extras ?: return false
    val titleText = "${extras.getCharSequence(Notification.EXTRA_TITLE)} ${extras.getCharSequence(Notification.EXTRA_TEXT)} ${extras.getCharSequence(Notification.EXTRA_BIG_TEXT)}".lowercase()
    return OemDeviceRules.isScreenRecordingComplete(this, titleText)
}

fun Notification.isCallEnded(): Boolean {
    val extras = extras ?: return false
    val titleText = "${extras.getCharSequence(Notification.EXTRA_TITLE)} ${extras.getCharSequence(Notification.EXTRA_TEXT)} ${extras.getCharSequence(Notification.EXTRA_BIG_TEXT)}".lowercase()
    val isOngoing = (flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0

    val callEndedKeywords = listOf(
        "call ended", "call finished", "call declined", "call rejected",
        "missed call", "missed video call", "missed voice call", "missed group call", "call disconnected", "hung up",
        "call duration"
    )
    if (callEndedKeywords.any { titleText.contains(it) }) return true
    // "ended" only as a whole word, so "extended" or "attended" do not end a call
    if (Regex("""(?<![\p{L}])ended(?![\p{L}])""").containsMatchIn(titleText)) return true

    // A ringing call (WhatsApp, Telegram, Signal ...) is usually a heads-up / full-screen notification not flagged
    // ongoing, so "not ongoing" must not mean "ended"
    if (CallStyleExtras.looksRinging(this)) return false
    // A running call timer is a live call even if the app does not flag it ongoing, the card must not be dropped as
    // "ended"
    if (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) return false
    if (!isOngoing && category == Notification.CATEGORY_CALL) return true

    return false
}

fun isMessageSyncNotification(text: String): Boolean {
    val syncPhrases = listOf(
        "syncing messages", "syncing message", "checking for messages", "checking for new messages",
        "syncing chats", "syncing chat", "updating messages", "updating chat", "updating chats",
        "waiting for messages", "waiting for message", "looking for messages", "looking for new messages",
        "connecting to chat", "connecting to messages", "refreshing messages", "refreshing chats",
        "sync in progress", "message sync", "chat sync", "syncing...", "checking messages",
        "checking message", "syncing snaps", "checking snaps", "syncing snapchat", "synchronizing messages",
        "synchronizing chats", "synchronizing...", "backup in progress", "syncing backup",
        "checking for updates", "checking for chats", "connecting..."
    )
    return syncPhrases.any { text.contains(it) }
}
