/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.shizuku

import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import com.agupta07505.smartisland.util.MediaOutputSwitcher
import com.agupta07505.smartisland.util.MiuiAppLockLog
import com.agupta07505.smartisland.util.PictureFolderPick
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Typed privileged service executed inside Shizuku's UserService process.
 *
 * Security invariants:
 * - Never invokes `sh -c` or any shell interpreter.
 * - Executes fixed binaries via explicit `ProcessBuilder(argv)` arrays or direct Java/NIO file APIs.
 * - Validates every package name, component name, setting table/key, URI, tag, and path against
 *   strict allowlists before acting.
 */
@Keep
class ShizukuUserService : ISmartIslandPrivilegedService.Stub {

    @Keep
    constructor() : super()

    @Keep
    @Suppress("UNUSED_PARAMETER")
    constructor(context: android.content.Context) : super()

    @Volatile
    private var screenRecordProcess: Process? = null

    override fun destroy() {
        runCatching { screenRecordProcess?.destroy() }
        exitProcess(0)
    }

    override fun ping(): Boolean = true

    override fun checkCapability(capabilityOrdinal: Int): Boolean = when (capabilityOrdinal) {
        CAPABILITY_SHELL -> execArgv("id").exitCode == 0
        CAPABILITY_WIFI_DATA -> hasBinary("svc") || hasBinary("cmd")
        CAPABILITY_SCREEN_RECORDER -> hasBinary("screenrecord")
        CAPABILITY_TRIM_CACHE -> {
            val res = execArgv("pm", "help")
            (res.stdout + "\n" + res.stderr).contains("trim-caches")
        }
        else -> false
    }

    override fun applySetup(
        packageName: String?,
        accessibilityComponent: String?,
        notificationComponent: String?,
        mergedAccessibilityServices: String?,
        mergedNotificationListeners: String?,
        includeOptional: Boolean
    ): String? {
        val pkg = requireValidPackage(packageName) ?: return "Invalid package name"
        val accComp = requireValidComponent(accessibilityComponent) ?: return "Invalid accessibility component"
        val notifComp = requireValidComponent(notificationComponent) ?: return "Invalid notification component"
        val accList = sanitizeColonList(mergedAccessibilityServices, accComp)
        val notifList = sanitizeColonList(mergedNotificationListeners, notifComp)

        val steps = buildList {
            add(listOf("appops", "set", pkg, "ACCESS_RESTRICTED_SETTINGS", "allow"))
            add(listOf("appops", "set", pkg, "SYSTEM_ALERT_WINDOW", "allow"))
            add(listOf("appops", "set", pkg, "WRITE_SETTINGS", "allow"))
            add(listOf("appops", "set", pkg, "BIND_ACCESSIBILITY_SERVICE", "allow"))
            add(listOf("appops", "set", pkg, "POST_NOTIFICATION", "allow"))
            add(listOf("appops", "set", pkg, "AUTO_START", "allow"))
            add(listOf("appops", "set", pkg, "RUN_IN_BACKGROUND", "allow"))
            add(listOf("appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", "allow"))
            add(listOf("settings", "put", "secure", "enabled_accessibility_services", accList))
            add(listOf("settings", "put", "secure", "accessibility_enabled", "1"))
            add(listOf("cmd", "notification", "allow_listener", notifComp))
            add(listOf("settings", "put", "secure", "enabled_notification_listeners", notifList))
            add(listOf("am", "set-standby-bucket", pkg, "active"))
            add(listOf("dumpsys", "deviceidle", "whitelist", "+$pkg"))
            add(listOf("pm", "grant", pkg, "android.permission.BLUETOOTH_CONNECT"))
            add(listOf("pm", "grant", pkg, "android.permission.POST_NOTIFICATIONS"))
            add(listOf("pm", "grant", pkg, "android.permission.RECEIVE_SENSITIVE_NOTIFICATIONS"))
            add(listOf("appops", "set", pkg, "RECEIVE_SENSITIVE_NOTIFICATIONS", "allow"))
            if (includeOptional) {
                add(listOf("appops", "set", pkg, "GET_USAGE_STATS", "allow"))
                add(listOf("cmd", "notification", "allow_dnd", pkg))
                add(listOf("pm", "grant", pkg, "android.permission.ACCESS_FINE_LOCATION"))
                add(listOf("pm", "grant", pkg, "android.permission.ACCESS_COARSE_LOCATION"))
            }
        }
        return runBatch(steps)
    }

    override fun repairAccessibility(
        packageName: String?,
        longComponent: String?,
        shortComponent: String?
    ): String? {
        if (requireValidPackage(packageName) == null) return "Invalid package name"
        val longComp = requireValidComponent(longComponent) ?: return "Invalid component"
        val shortComp = requireValidComponent(shortComponent) ?: return "Invalid component"

        val currentRaw = execArgv("settings", "get", "secure", "enabled_accessibility_services")
            .stdout.trim().takeIf { it.isNotEmpty() && it != "null" }.orEmpty()

        val disableStep = execArgv("settings", "put", "secure", "accessibility_enabled", "0")
        if (disableStep.exitCode != 0) return formatError(disableStep)

        val filtered = currentRaw.split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != longComp && it != shortComp && it != "null" }

        val stripStep = if (filtered.isNotEmpty()) {
            execArgv("settings", "put", "secure", "enabled_accessibility_services", filtered.joinToString(":"))
        } else {
            execArgv("settings", "delete", "secure", "enabled_accessibility_services")
        }
        if (stripStep.exitCode != 0) return formatError(stripStep)

        Thread.sleep(2_000L)

        val currentAfter = execArgv("settings", "get", "secure", "enabled_accessibility_services")
            .stdout.trim().takeIf { it.isNotEmpty() && it != "null" }
        val restored = sanitizeColonList(currentAfter, shortComp)
        val restoreErr = runBatch(
            listOf(
                listOf("settings", "put", "secure", "enabled_accessibility_services", restored),
                listOf("settings", "put", "secure", "accessibility_enabled", "1")
            )
        )
        return restoreErr
    }

    override fun grantSensitivePermissions(packageName: String?): String? {
        val pkg = requireValidPackage(packageName) ?: return "Invalid package name"
        return runBatch(
            listOf(
                listOf("pm", "grant", pkg, "android.permission.RECEIVE_SENSITIVE_NOTIFICATIONS"),
                listOf("appops", "set", pkg, "RECEIVE_SENSITIVE_NOTIFICATIONS", "allow")
            )
        )
    }

    override fun restartApplication(
        packageName: String?,
        launcherActivity: String?,
        accessibilityComponent: String?,
        notificationComponent: String?,
        accessibilityWasEnabled: Boolean,
        notificationWasEnabled: Boolean,
        mergedAccessibilityServices: String?
    ): String? {
        val pkg = requireValidPackage(packageName) ?: return "Invalid package name"
        val activityCls = requireValidClassName(launcherActivity) ?: return "Invalid launcher activity"
        val accComp = requireValidComponent(accessibilityComponent) ?: return "Invalid accessibility component"
        val notifComp = requireValidComponent(notificationComponent) ?: return "Invalid notification component"
        val mergedAcc = sanitizeColonList(mergedAccessibilityServices, accComp)

        val stopRes = execArgv("am", "force-stop", pkg)
        if (stopRes.exitCode != 0) return formatError(stopRes)

        val restoreSteps = buildList {
            if (accessibilityWasEnabled) {
                add(listOf("settings", "put", "secure", "enabled_accessibility_services", mergedAcc))
                add(listOf("settings", "put", "secure", "accessibility_enabled", "1"))
            }
            if (notificationWasEnabled) {
                add(listOf("cmd", "notification", "allow_listener", notifComp))
            }
        }
        if (restoreSteps.isNotEmpty()) {
            runBatch(restoreSteps)?.let { return it }
        }
        Thread.sleep(1_000L)
        val startRes = execArgv("am", "start", "-n", "$pkg/$activityCls")
        return if (startRes.exitCode == 0) null else formatError(startRes)
    }

    override fun grantOemAutostart(packageName: String?): String? {
        val pkg = requireValidPackage(packageName) ?: return "Invalid package name"
        return runBatch(
            listOf(
                listOf("appops", "set", pkg, "AUTO_START", "allow"),
                listOf("appops", "set", pkg, "RUN_IN_BACKGROUND", "allow"),
                listOf("appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", "allow"),
                listOf("am", "set-standby-bucket", pkg, "active"),
                listOf("dumpsys", "deviceidle", "whitelist", "+$pkg")
            )
        )
    }

    override fun grantWriteSecureSettings(packageName: String?): String? {
        val pkg = requireValidPackage(packageName) ?: return "Invalid package name"
        val res = execArgv("pm", "grant", pkg, "android.permission.WRITE_SECURE_SETTINGS")
        return if (res.exitCode == 0) null else formatError(res)
    }

    override fun getSystemSetting(table: String?, key: String?): String? {
        val validTable = table?.takeIf { it in ALLOWED_SETTING_TABLES } ?: return null
        val validKey = key?.takeIf { it in ALLOWED_SETTING_KEYS } ?: return null
        val res = execArgv("settings", "get", validTable, validKey)
        return if (res.exitCode == 0) res.stdout else null
    }

    override fun applyStatusBarHide(
        iconBlacklistCsv: String?,
        setEmpty: Boolean,
        hidePolicyControl: Boolean,
        disableFlags: Array<out String>?
    ): String? {
        val validatedFlags = validateDisableFlags(disableFlags) ?: return "Invalid disable flags"
        val slots = sanitizeBlacklistCsv(iconBlacklistCsv)
        val steps = buildList {
            add(listOf("am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", "exit"))
            add(listOf("cmd", "statusbar", "send-disable-flag", "none"))
            if (validatedFlags.isNotEmpty()) {
                add(listOf("cmd", "statusbar", "send-disable-flag") + validatedFlags)
            }
            if (hidePolicyControl) {
                add(listOf("settings", "put", "global", "policy_control", "immersive.status=*"))
            } else {
                add(listOf("settings", "delete", "global", "policy_control"))
            }
            if (setEmpty || slots.isEmpty()) {
                ALLOWED_SETTING_TABLES.forEach { add(listOf("settings", "put", it, "icon_blacklist", "")) }
                ALLOWED_SETTING_TABLES.forEach { add(listOf("settings", "delete", it, "icon_blacklist")) }
            } else {
                ALLOWED_SETTING_TABLES.forEach { add(listOf("settings", "put", it, "icon_blacklist", slots)) }
            }
        }
        return runBatch(steps)
    }

    override fun restoreStatusBar(): String? {
        val steps = buildList {
            add(listOf("settings", "put", "global", "policy_control", ""))
            add(listOf("settings", "delete", "global", "policy_control"))
            ALLOWED_SETTING_TABLES.forEach { add(listOf("settings", "put", it, "icon_blacklist", "")) }
            ALLOWED_SETTING_TABLES.forEach { add(listOf("settings", "delete", it, "icon_blacklist")) }
            add(listOf("cmd", "statusbar", "send-disable-flag", "none"))
            add(listOf("cmd", "statusbar", "send-disable-flag-2", "none"))
            add(listOf("am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", "exit"))
        }
        return runBatch(steps)
    }

    override fun updateDynamicStatusBar(
        writeBlacklist: Boolean,
        deleteBlacklist: Boolean,
        blacklistValueOrEmpty: String?,
        disableFlags: Array<out String>?,
        resetFlags: Boolean
    ): String? {
        val validatedFlags = validateDisableFlags(disableFlags) ?: return "Invalid disable flags"
        val steps = buildList {
            if (validatedFlags.isNotEmpty()) {
                add(listOf("cmd", "statusbar", "send-disable-flag") + validatedFlags)
            }
            if (writeBlacklist) {
                val safeCsv = sanitizeBlacklistCsv(blacklistValueOrEmpty)
                if (deleteBlacklist || safeCsv.isEmpty()) {
                    add(listOf("settings", "put", "secure", "icon_blacklist", ""))
                    add(listOf("settings", "delete", "secure", "icon_blacklist"))
                } else {
                    add(listOf("settings", "put", "secure", "icon_blacklist", safeCsv))
                }
            }
            if (resetFlags) {
                add(listOf("cmd", "statusbar", "send-disable-flag", "none"))
            }
        }
        return runBatch(steps)
    }

    override fun setWifiEnabled(enable: Boolean): String? {
        val verb = if (enable) "enable" else "disable"
        val res = execArgv("svc", "wifi", verb)
        return if (res.exitCode == 0) null else formatError(res)
    }

    override fun setMobileDataEnabled(enable: Boolean): String? {
        val verb = if (enable) "enable" else "disable"
        val primary = execArgv("svc", "data", verb)
        if (primary.exitCode == 0) return null
        val fallback = execArgv("cmd", "phone", "data", verb)
        return if (fallback.exitCode == 0) null else formatError(fallback)
    }

    override fun setTetheringEnabled(enable: Boolean): String? {
        val tx = if (enable) "4" else "5"
        val args = if (enable) {
            listOf("service", "call", "tethering", tx, "null", "s16", "random")
        } else {
            listOf("service", "call", "tethering", tx, "s16", "random")
        }
        val res = execArgv(*args.toTypedArray())
        return if (res.exitCode == 0) null else formatError(res)
    }

    override fun trimCaches(): String? {
        val res = execArgv("pm", "trim-caches", "999G")
        return if (res.exitCode == 0) null else formatError(res)
    }

    override fun openMediaOutputDialog(targetPackageOrEmpty: String?): String? {
        val pkg = targetPackageOrEmpty?.takeIf { it.isNotBlank() }?.let { requireValidPackage(it) ?: return "Invalid package name" }
        val args = buildList {
            add("am")
            add("broadcast")
            add("-a")
            add(
                if (pkg != null) {
                    "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
                } else {
                    "com.android.systemui.action.LAUNCH_SYSTEM_MEDIA_OUTPUT_DIALOG"
                }
            )
            add("-p")
            add("com.android.systemui")
            if (pkg != null) {
                add("--es")
                add("package_name")
                add(pkg)
            }
        }
        val res = execArgv(*args.toTypedArray())
        val combined = (res.stdout + "\n" + res.stderr).trim()
        return if (res.exitCode == 0 && MediaOutputSwitcher.broadcastSucceeded(combined)) {
            null
        } else {
            combined.ifEmpty { "Broadcast failed (exit ${res.exitCode})" }
        }
    }

    override fun queryMediaRouterDump(): String? {
        val res = execArgv("dumpsys", "media_router")
        return if (res.exitCode == 0) res.stdout else null
    }

    override fun queryIpNeighbours(): String? {
        val res = execArgv("ip", "neigh", "show")
        return if (res.exitCode == 0) res.stdout else null
    }

    override fun queryActivityStacks(): String? {
        val primary = execArgv("am", "stack", "list")
        if (primary.exitCode == 0 && primary.stdout.isNotBlank()) return primary.stdout
        val fallback = execArgv("cmd", "activity", "stack", "list")
        return if (fallback.exitCode == 0) fallback.stdout else null
    }

    override fun queryDisplayServices(): String? {
        val res = execArgv("dumpsys", "display")
        return if (res.exitCode == 0) res.stdout else null
    }

    override fun readUriOrFileBytes(uriOrPath: String?, userId: Int, maxBytes: Int): ByteArray? {
        if (uriOrPath.isNullOrBlank() || maxBytes < 0 || maxBytes > MAX_ALLOWED_READ_BYTES) return null
        return when {
            uriOrPath.startsWith("content://") -> {
                if (!isValidContentUri(uriOrPath) || userId < 0) return null
                readProcessStdoutBounded(
                    listOf("content", "read", "--user", userId.toString(), "--uri", uriOrPath),
                    maxBytes
                )
            }
            uriOrPath.startsWith("file://") || uriOrPath.startsWith("/") -> {
                val rawPath = if (uriOrPath.startsWith("file://")) Uri.parse(uriOrPath).path else uriOrPath
                if (rawPath.isNullOrBlank() || !isSafeReadablePath(rawPath)) return null
                readFileBounded(File(rawPath), maxBytes)
            }
            else -> null
        }
    }

    override fun readNewestAppMediaBytes(
        packageName: String?,
        sticker: Boolean,
        postedAtMs: Long,
        maxBytes: Int
    ): ByteArray? {
        val pkg = requireValidPackage(packageName) ?: return null
        if (maxBytes < 0 || maxBytes > MAX_ALLOWED_READ_BYTES) return null

        val nowMs = System.currentTimeMillis()
        val ageWindowMs = ((nowMs - postedAtMs).coerceIn(0L, 120L * 60_000L)) + 180_000L
        val cutoffMs = nowMs - ageWindowMs

        val roots = buildList {
            add(File("/storage/emulated/0/Android/media/$pkg"))
            add(File("/storage/emulated/0/Android/data/$pkg/files"))
            add(File("/storage/emulated/0/Android/data/$pkg/cache"))
            if (pkg == "com.whatsapp") add(File("/storage/emulated/0/WhatsApp"))
            if (pkg == "com.whatsapp.w4b") add(File("/storage/emulated/0/WhatsApp Business"))
        }

        val candidates = ArrayList<PictureFolderPick.Candidate>()
        for (root in roots) {
            if (!root.isDirectory) continue
            root.walkTopDown().maxDepth(8).forEach { file ->
                if (!file.isFile) return@forEach
                val name = file.name.lowercase()
                val sizeOk = if (sticker) {
                    name.contains("sticker") && file.length() > 0L
                } else {
                    (name.endsWith(".jpg") || name.endsWith(".jpeg") ||
                        name.endsWith(".png") || name.endsWith(".webp") || name.endsWith(".gif")) &&
                        file.length() > 2048L && file.lastModified() >= cutoffMs
                }
                if (!sizeOk) return@forEach
                candidates.add(readTimesAsCandidate(file, sticker))
            }
        }
        val picked = PictureFolderPick.pickCandidates(candidates, postedAtMs, sticker) ?: return null
        return readFileBounded(File(picked.path), maxBytes)
    }

    override fun writeDiagnosticMarker(tag: String?, markerText: String?): String? {
        val safeTag = tag?.takeIf { LOG_TAG_REGEX.matches(it) } ?: return "Invalid log tag"
        val safeMsg = sanitizeLogMarker(markerText) ?: return "Invalid marker"
        val res = execArgv("log", "-t", safeTag, safeMsg)
        return if (res.exitCode == 0) null else formatError(res)
    }

    override fun dumpRecentLogcat(): String? {
        val res = execArgv("logcat", "-d", "-v", "threadtime", "-b", "main,system", "-t", "30000")
        return if (res.exitCode == 0) res.stdout else null
    }

    override fun openFaceUnlockLogStream(filtered: Boolean): ParcelFileDescriptor? {
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: return null
        val readEnd = pipe[0]
        val writeEnd = pipe[1]
        val cmd = buildList {
            add("logcat")
            add("-v")
            add("brief")
            add("-b")
            add("main,system")
            add("-T")
            add("1")
            if (filtered) {
                add("-e")
                add(FACE_UNLOCK_LOGCAT_PATTERN)
            }
        }
        val process = runCatching { ProcessBuilder(cmd).redirectErrorStream(true).start() }.getOrElse {
            runCatching { readEnd.close() }
            runCatching { writeEnd.close() }
            return null
        }
        thread(name = "Shizuku-logcat-pipe", isDaemon = true) {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                    process.inputStream.use { input ->
                        val buf = ByteArray(8 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            out.flush()
                        }
                    }
                }
            } catch (_: Throwable) {
                // Pipe closed by consumer or binder disconnected
            } finally {
                runCatching { process.destroy() }
            }
        }
        return readEnd
    }

    override fun setBluetoothEnabled(enable: Boolean): String? {
        val verb = if (enable) "enable" else "disable"
        val primary = execArgv("svc", "bluetooth", verb)
        if (primary.exitCode == 0) return null
        val fallback = execArgv("cmd", "bluetooth_manager", verb)
        return if (fallback.exitCode == 0) null else formatError(fallback)
    }

    override fun setAirplaneModeEnabled(enable: Boolean): String? {
        val verb = if (enable) "enable" else "disable"
        val primary = execArgv("cmd", "connectivity", "airplane-mode", verb)
        if (primary.exitCode == 0) return null
        val value = if (enable) "1" else "0"
        return runBatch(
            listOf(
                listOf("settings", "put", "global", "airplane_mode_on", value),
                listOf("am", "broadcast", "-a", "android.intent.action.AIRPLANE_MODE", "--ez", "state", enable.toString())
            )
        )
    }

    override fun setDarkModeEnabled(enable: Boolean): String? {
        val res = execArgv("cmd", "uimode", "night", if (enable) "yes" else "no")
        return if (res.exitCode == 0) null else formatError(res)
    }

    override fun setBatterySaverEnabled(enable: Boolean): String? {
        val value = if (enable) "1" else "0"
        return runBatch(
            listOf(
                listOf("cmd", "power", "set-mode", value),
                listOf("settings", "put", "global", "low_power_sticky", value),
                listOf("settings", "put", "global", "low_power", value)
            )
        )
    }

    override fun setScreenRecording(start: Boolean): String? {
        if (!start) {
            val res = execArgv("pkill", "-2", "screenrecord")
            runCatching { screenRecordProcess?.destroy() }
            screenRecordProcess = null
            return if (res.exitCode == 0) null else formatError(res)
        }
        return try {
            @Suppress("DEPRECATION")
            val moviesDir = File(Environment.getExternalStorageDirectory(), "Movies")
            moviesDir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(moviesDir, "SmartIsland_$stamp.mp4")
            val devNull = File("/dev/null")
            screenRecordProcess = ProcessBuilder("screenrecord", "--time-limit", "180", outFile.absolutePath)
                .redirectOutput(devNull)
                .redirectError(devNull)
                .start()
            null
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        }
    }

    private fun readTimesAsCandidate(file: File, sticker: Boolean): PictureFolderPick.Candidate {
        return try {
            val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
            val m = attrs.lastModifiedTime().toMillis() / 1000L
            val a = attrs.lastAccessTime().toMillis() / 1000L
            val c = attrs.creationTime().toMillis() / 1000L
            val sec = if (sticker) maxOf(m, a, c) else m
            PictureFolderPick.Candidate(sec, file.absolutePath, m)
        } catch (_: Throwable) {
            val m = file.lastModified() / 1000L
            PictureFolderPick.Candidate(m, file.absolutePath, m)
        }
    }

    private fun readFileBounded(file: File, maxBytes: Int): ByteArray? {
        if (!file.isFile || !file.canRead()) return null
        val len = file.length()
        if (len > maxBytes.toLong()) return null
        return try {
            FileInputStream(file).use { input ->
                readStreamBounded(input, maxBytes)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readProcessStdoutBounded(argv: List<String>, maxBytes: Int): ByteArray? {
        val process = try {
            ProcessBuilder(argv).start()
        } catch (_: Throwable) {
            return null
        }
        val stderrDrain = CompletableFuture.runAsync {
            runCatching { process.errorStream.use { it.copyTo(ByteArrayOutputStream()) } }
        }
        return try {
            val bytes = process.inputStream.use { input -> readStreamBounded(input, maxBytes) }
            if (bytes == null) {
                process.destroy()
            }
            val exitCode = process.waitFor()
            runCatching { stderrDrain.get() }
            if (bytes != null && exitCode == 0) bytes else null
        } catch (_: Throwable) {
            runCatching { process.destroy() }
            null
        }
    }

    private fun readStreamBounded(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size().toLong() + n > maxBytes.toLong()) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun runBatch(commands: List<List<String>>): String? {
        for (argv in commands) {
            val res = execArgv(*argv.toTypedArray())
            if (res.exitCode != 0) return formatError(res)
        }
        return null
    }

    private fun execArgv(vararg args: String): ExecOutput {
        return try {
            val process = ProcessBuilder(*args).start()
            val stdoutFuture = CompletableFuture.supplyAsync {
                process.inputStream.bufferedReader().use { it.readText() }
            }
            val stderrFuture = CompletableFuture.supplyAsync {
                process.errorStream.bufferedReader().use { it.readText() }
            }
            val exitCode = process.waitFor()
            ExecOutput(stdoutFuture.get(), stderrFuture.get(), exitCode)
        } catch (t: Throwable) {
            ExecOutput("", t.message ?: t.javaClass.simpleName, 1)
        }
    }

    private fun hasBinary(name: String): Boolean =
        BINARY_DIRS.any { dir ->
            val file = File(dir, name)
            file.isFile && file.canExecute()
        }

    private fun formatError(res: ExecOutput): String {
        val detail = listOf(res.stderr, res.stdout)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        return if (detail.isNotEmpty()) {
            "Privileged operation failed (exit ${res.exitCode}): $detail"
        } else {
            "Privileged operation failed (exit ${res.exitCode})"
        }
    }

    private data class ExecOutput(val stdout: String, val stderr: String, val exitCode: Int)

    companion object {
        const val CAPABILITY_SHELL = 0
        const val CAPABILITY_WIFI_DATA = 1
        const val CAPABILITY_SCREEN_RECORDER = 2
        const val CAPABILITY_TRIM_CACHE = 3

        private const val MAX_ALLOWED_READ_BYTES = 16 * 1024 * 1024
        private val BINARY_DIRS = listOf("/system/bin", "/system/xbin", "/vendor/bin", "/apex/com.android.runtime/bin")
        private val ALLOWED_SETTING_TABLES = setOf("secure", "system", "global")
        private val ALLOWED_SETTING_KEYS = setOf("icon_blacklist", "policy_control")

        private val PACKAGE_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        private val COMPONENT_REGEX = Regex("^[A-Za-z0-9_.$]+/[A-Za-z0-9_.$]+$")
        private val CLASS_REGEX = Regex("^[A-Za-z0-9_.$]+$")
        private val SLOT_REGEX = Regex("^[A-Za-z0-9_]+$")
        private val DISABLE_FLAG_REGEX = Regex("^[A-Za-z0-9_-]{1,32}$")
        private val LOG_TAG_REGEX = Regex("^[A-Za-z0-9_.-]{1,64}$")

        private val FACE_UNLOCK_LOGCAT_PATTERN =
            "[Ff][Aa][Cc][Ee]|biometricSourceType|onAuthenticated.true|on_device_unlocked|" +
                "PRIMARY_BOUNCER|unlockPackage|requireUnlock = true|onSystemEvent: 1|onDismissed: 3|" +
                "unlock keyguard by fp|${MiuiAppLockLog.FILTER}"

        internal fun requireValidPackage(value: String?): String? =
            value?.trim()?.takeIf { it.length <= 255 && PACKAGE_REGEX.matches(it) }

        internal fun requireValidComponent(value: String?): String? =
            value?.trim()?.takeIf { it.length <= 255 && COMPONENT_REGEX.matches(it) }

        internal fun requireValidClassName(value: String?): String? =
            value?.trim()?.takeIf { it.length <= 255 && CLASS_REGEX.matches(it) }

        internal fun sanitizeColonList(csv: String?, fallbackEntry: String): String {
            val parts = csv.orEmpty().split(':')
                .mapNotNull { requireValidComponent(it) }
                .distinct()
                .toMutableList()
            if (fallbackEntry !in parts) parts.add(fallbackEntry)
            return parts.joinToString(":")
        }

        internal fun sanitizeBlacklistCsv(csv: String?): String =
            csv.orEmpty().split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && SLOT_REGEX.matches(it) }
                .distinct()
                .joinToString(",")

        internal fun validateDisableFlags(flags: Array<out String>?): List<String>? {
            if (flags == null) return emptyList()
            val cleaned = ArrayList<String>(flags.size)
            for (flag in flags) {
                val trimmed = flag.trim()
                if (trimmed.isEmpty()) continue
                if (!DISABLE_FLAG_REGEX.matches(trimmed)) return null
                cleaned.add(trimmed)
            }
            return cleaned
        }

        internal fun sanitizeLogMarker(text: String?): String? {
            if (text.isNullOrBlank()) return null
            val cleaned = text.replace('\n', ' ').replace('\r', ' ').replace('\u0000', ' ').trim()
            return cleaned.take(128).takeIf { it.isNotEmpty() }
        }

        internal fun isValidContentUri(uri: String): Boolean =
            uri.startsWith("content://") && uri.length <= 2048 &&
                uri.none { it.isWhitespace() || it.code < 32 }

        internal fun isSafeReadablePath(path: String): Boolean =
            path.startsWith("/") && !path.contains('\u0000') && !path.split('/').contains("..") &&
                path.length <= 1024
    }
}
