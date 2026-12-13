/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import com.agupta07505.smartisland.shizuku.ISmartIslandPrivilegedService
import com.agupta07505.smartisland.shizuku.ShizukuUserService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.ShizukuProvider
import java.io.InputStream

private const val TAG = "ShizukuManager"

/**
 * Strongly typed coordinator for Shizuku integration via an AIDL [ISmartIslandPrivilegedService]
 * hosted inside Shizuku's UserService process. Contains zero reflective shell invocations and zero
 * `sh -c` process spawning.
 */
object ShizukuManager {

    private val KNOWN_PACKAGES = listOf("moe.shizuku.privileged.api")

    @Volatile
    private var appContext: Context? = null

    @Volatile
    internal var client: ShizukuUserServiceClient = ShizukuUserServiceClient()

    fun init(context: Context) {
        appContext = quietly { context.applicationContext } ?: context
    }

    /**
     * Package that declares Shizuku's API permission, or null. Any app declaring it counts (official app, fork or
     * renamed build)
     */
    fun findPackageName(context: Context): String? = quietly {
        init(context)
        context.packageManager.getPermissionInfo(ShizukuProvider.PERMISSION, 0).packageName
    }

    fun isInstalled(context: Context): Boolean {
        init(context)
        if (findPackageName(context) != null) return true
        val byName = KNOWN_PACKAGES.any { name ->
            try {
                context.packageManager.getPackageInfo(name, 0)
                true
            } catch (_: Throwable) {
                false
            }
        }
        return byName || isBinderAvailable()
    }

    /** Catches any Throwable, including DeadObjectException and RemoteException. */
    fun isBinderAvailable(): Boolean = client.isBinderAvailable()

    fun hasPermission(): Boolean = client.hasPermission()

    fun requestPermission(requestCode: Int = 1001) {
        client.requestPermission(requestCode)
    }

    private suspend fun runTypedAction(
        context: Context? = appContext,
        call: (ISmartIslandPrivilegedService) -> String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (context != null) init(context)
        client.withService(context ?: appContext) { service ->
            val err = call(service)
            if (err != null) throw RuntimeException(err)
        }
    }

    private suspend fun <T> queryTyped(
        context: Context? = appContext,
        call: (ISmartIslandPrivilegedService) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        if (context != null) init(context)
        client.withService(context ?: appContext, call)
    }

    internal fun mergeColonSeparated(currentList: String, newEntry: String): String {
        val list = currentList.split(':').filter { it.isNotBlank() }.toMutableList()
        if (!list.contains(newEntry)) {
            list.add(newEntry)
        }
        return list.joinToString(":")
    }

    internal fun getMergedAccessibilityServices(context: Context, serviceComponent: String): String {
        val current = quietly {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.orEmpty()
        return mergeColonSeparated(current, serviceComponent)
    }

    internal fun getMergedNotificationListeners(context: Context, listenerComponent: String): String {
        val current = quietly {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.orEmpty()
        return mergeColonSeparated(current, listenerComponent)
    }

    /** How much the 1-tap setup grants: only what the island needs, or that plus every optional permission. */
    enum class SetupScope { Necessary, All }

    private const val SETUP_PREFS = "shizuku_setup"
    private const val SETUP_SCOPE_KEY = "scope"

    fun savedScope(context: Context): SetupScope? = quietly {
        val name = context.getSharedPreferences(SETUP_PREFS, Context.MODE_PRIVATE).getString(SETUP_SCOPE_KEY, null)
        SetupScope.entries.firstOrNull { it.name == name }
    }

    private fun saveScope(context: Context, scope: SetupScope) {
        try {
            context.getSharedPreferences(SETUP_PREFS, Context.MODE_PRIVATE).edit()
                .putString(SETUP_SCOPE_KEY, scope.name).apply()
        } catch (e: Exception) {
            AppLogRecorder.e(TAG, "Could not save the setup scope", e)
        }
    }

    internal fun setupCommands(
        scope: SetupScope,
        pkg: String,
        accessibilityClass: String,
        notificationClass: String,
        mergedAccessibilityServices: String,
        mergedNotificationListeners: String
    ): List<String> {
        val necessary = listOf(
            // Accessibility and notification access cannot be switched on while this is still restricted
            "appops set $pkg ACCESS_RESTRICTED_SETTINGS allow",
            "appops set $pkg SYSTEM_ALERT_WINDOW allow",
            // Modify system settings (the brightness slider on the Utilities page)
            "appops set $pkg WRITE_SETTINGS allow",
            "appops set $pkg BIND_ACCESSIBILITY_SERVICE allow",
            "appops set $pkg POST_NOTIFICATION allow",
            "appops set $pkg AUTO_START allow",
            "appops set $pkg RUN_IN_BACKGROUND allow",
            "appops set $pkg RUN_ANY_IN_BACKGROUND allow",
            "settings put secure enabled_accessibility_services $mergedAccessibilityServices",
            "settings put secure accessibility_enabled 1",
            "cmd notification allow_listener $notificationClass",
            "settings put secure enabled_notification_listeners $mergedNotificationListeners",
            "am set-standby-bucket $pkg active",
            "dumpsys deviceidle whitelist +$pkg"
        ) + runtimePermissionCommands(pkg) + sensitiveNotificationCommands(pkg)
        return if (scope == SetupScope.All) necessary + optionalCommands(pkg) else necessary
    }

    /** Permissions for optional features, separate from the required setup. */
    internal fun optionalCommands(pkg: String): List<String> = listOf(
        "appops set $pkg GET_USAGE_STATS allow",
        "cmd notification allow_dnd $pkg",
        "pm grant $pkg android.permission.ACCESS_FINE_LOCATION",
        "pm grant $pkg android.permission.ACCESS_COARSE_LOCATION"
    )

    /**
     * Repairs a stale or crashed AccessibilityService binding by switching Accessibility off and on, keeping every
     * other enabled service
     */
    suspend fun repairAccessibility(context: Context): Result<String> {
        init(context)
        val pkg = context.packageName
        val longComponent = "$pkg/${AppComponents.OVERLAY_SERVICE}"
        val shortComponent = ComponentName(pkg, AppComponents.OVERLAY_SERVICE).flattenToShortString()
        return runTypedAction(context) { service ->
            service.repairAccessibility(pkg, longComponent, shortComponent)
        }.map { "Accessibility service repaired successfully via Shizuku." }
    }

    suspend fun autoGrantNecessaryPermissions(context: Context): Result<String> = grant(context, SetupScope.Necessary)

    suspend fun autoGrantAllPermissions(context: Context): Result<String> = grant(context, SetupScope.All)

    /** Applies the scope the user chose last again (the necessary one when none yet). */
    suspend fun reapplySavedSetup(context: Context): Result<String> =
        grant(context, savedScope(context) ?: SetupScope.Necessary)

    private suspend fun grant(context: Context, scope: SetupScope): Result<String> {
        init(context)
        val pkg = context.packageName
        val accessibilityClass = "$pkg/${AppComponents.OVERLAY_SERVICE}"
        val notificationClass = "$pkg/${AppComponents.LISTENER_SERVICE}"
        val mergedAccessibility = getMergedAccessibilityServices(context, accessibilityClass)
        val mergedListeners = getMergedNotificationListeners(context, notificationClass)
        return runTypedAction(context) { service ->
            service.applySetup(
                pkg,
                accessibilityClass,
                notificationClass,
                mergedAccessibility,
                mergedListeners,
                scope == SetupScope.All
            )
        }.map {
            saveScope(context, scope)
            "Permissions auto-granted successfully via Shizuku."
        }
    }

    /**
     * Runtime permissions of the necessary setup: nearby devices (Bluetooth connect, for the Bluetooth cards) and
     * notifications
     */
    internal fun runtimePermissionCommands(pkg: String): List<String> = listOf(
        "pm grant $pkg android.permission.BLUETOOTH_CONNECT",
        "pm grant $pkg android.permission.POST_NOTIFICATIONS"
    )

    /** Permissions the necessary setup never grants, only the "all permissions" setup does (see [optionalCommands]). */
    internal val OPTIONAL_PERMISSIONS = setOf(
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION"
    )

    internal fun sensitiveNotificationCommands(pkg: String): List<String> = listOf(
        "pm grant $pkg android.permission.RECEIVE_SENSITIVE_NOTIFICATIONS",
        "appops set $pkg RECEIVE_SENSITIVE_NOTIFICATIONS allow"
    )

    /**
     * True when this app may read notifications Android marked as sensitive: the permission or the app op of the same
     * name is granted ([sensitiveNotificationCommands] sets one each, a ROM may honour only one)
     */
    fun isSensitiveNotificationAccessAllowed(context: Context): Boolean {
        val byPermission = context.checkSelfPermission("android.permission.RECEIVE_SENSITIVE_NOTIFICATIONS") ==
            PackageManager.PERMISSION_GRANTED
        if (byPermission) return true
        // The string form of the check needs Android 10, an unknown operation name throws, which here just means "not
        // allowed"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return quietly(false) {
            val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            ops.unsafeCheckOpNoThrow(
                "android:receive_sensitive_notifications",
                android.os.Process.myUid(),
                context.packageName
            ) == AppOpsManager.MODE_ALLOWED
        }
    }

    /**
     * Shell script layout preserved for test inspection; execution uses [ISmartIslandPrivilegedService.restartApplication].
     */
    internal fun restartCommands(
        pkg: String,
        launcherActivity: String,
        accessibilityComponent: String,
        notificationComponent: String,
        accessibilityWasEnabled: Boolean,
        notificationWasEnabled: Boolean,
        mergedAccessibilityServices: String
    ): List<String> = buildList {
        add("am force-stop $pkg")
        if (accessibilityWasEnabled) {
            add("settings put secure enabled_accessibility_services $mergedAccessibilityServices")
            add("settings put secure accessibility_enabled 1")
        }
        if (notificationWasEnabled) add("cmd notification allow_listener $notificationComponent")
        add("sleep 1")
        add("am start -n $pkg/$launcherActivity")
    }

    /**
     * Grants the sensitive-notification access, runs [onGranted] for UI feedback, then force-stops
     * and relaunches so the listener picks it up without manual restart.
     */
    suspend fun grantSensitiveNotificationAccessAndRestart(
        context: Context,
        onGranted: suspend () -> Unit
    ): Result<String> {
        init(context)
        val pkg = context.packageName
        val grantResult = runTypedAction(context) { it.grantSensitivePermissions(pkg) }
        if (grantResult.isFailure) {
            return Result.failure(grantResult.exceptionOrNull() ?: IllegalStateException("Grant failed"))
        }

        val accessibilityComponent = "$pkg/${AppComponents.OVERLAY_SERVICE}"
        val notificationComponent = "$pkg/${AppComponents.LISTENER_SERVICE}"
        val enabledAccessibility = quietly {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.orEmpty()
        val enabledListeners = quietly {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.orEmpty()
        val accWasEnabled = enabledAccessibility.split(':').contains(accessibilityComponent)
        val notifWasEnabled = enabledListeners.split(':').contains(notificationComponent)
        val mergedAcc = mergeColonSeparated(enabledAccessibility, accessibilityComponent)

        onGranted()

        return runTypedAction(context) { service ->
            service.restartApplication(
                pkg,
                AppComponents.MAIN_ACTIVITY,
                accessibilityComponent,
                notificationComponent,
                accWasEnabled,
                notifWasEnabled,
                mergedAcc
            )
        }.map { "Permissions auto-granted successfully via Shizuku." }
    }

    suspend fun grantOemAutostartAndKillProtection(context: Context): Result<String> {
        init(context)
        val pkg = context.packageName
        return runTypedAction(context) { service ->
            service.grantOemAutostart(pkg)
        }.map { "Permissions auto-granted successfully via Shizuku." }
    }

    suspend fun grantWriteSecureSettings(context: Context): Result<Unit> =
        runTypedAction(context) { service ->
            service.grantWriteSecureSettings(context.packageName)
        }

    suspend fun checkCapability(context: Context, method: ShizukuMethodCheck.Method): Boolean {
        init(context)
        val ordinal = when (method) {
            ShizukuMethodCheck.Method.Shell -> ShizukuUserService.CAPABILITY_SHELL
            ShizukuMethodCheck.Method.WifiData -> ShizukuUserService.CAPABILITY_WIFI_DATA
            ShizukuMethodCheck.Method.ScreenRecorder -> ShizukuUserService.CAPABILITY_SCREEN_RECORDER
            ShizukuMethodCheck.Method.TrimCache -> ShizukuUserService.CAPABILITY_TRIM_CACHE
            ShizukuMethodCheck.Method.Hotspot -> return false
        }
        return queryTyped(context) { it.checkCapability(ordinal) }.getOrDefault(false)
    }

    suspend fun getSystemSetting(table: String, key: String): String? =
        queryTyped { it.getSystemSetting(table, key) }.getOrNull()

    suspend fun applyStatusBarHide(
        iconBlacklistCsv: String,
        setEmpty: Boolean,
        hidePolicyControl: Boolean,
        disableFlags: List<String>
    ): Result<Unit> = runTypedAction { service ->
        service.applyStatusBarHide(iconBlacklistCsv, setEmpty, hidePolicyControl, disableFlags.toTypedArray())
    }

    suspend fun restoreStatusBar(): Result<Unit> = runTypedAction { it.restoreStatusBar() }

    suspend fun updateDynamicStatusBar(
        writeBlacklist: Boolean,
        deleteBlacklist: Boolean,
        blacklistValueOrEmpty: String,
        disableFlags: List<String>,
        resetFlags: Boolean
    ): Result<Unit> = runTypedAction { service ->
        service.updateDynamicStatusBar(
            writeBlacklist,
            deleteBlacklist,
            blacklistValueOrEmpty,
            disableFlags.toTypedArray(),
            resetFlags
        )
    }

    suspend fun setWifiEnabled(enable: Boolean): Result<Unit> =
        runTypedAction { it.setWifiEnabled(enable) }

    suspend fun setMobileDataEnabled(enable: Boolean): Result<Unit> =
        runTypedAction { it.setMobileDataEnabled(enable) }

    suspend fun setTetheringEnabled(enable: Boolean): Result<Unit> =
        runTypedAction { it.setTetheringEnabled(enable) }

    suspend fun trimCaches(): Result<Unit> =
        runTypedAction { it.trimCaches() }

    suspend fun setBluetoothEnabled(enable: Boolean): Result<Unit> =
        runTypedAction { it.setBluetoothEnabled(enable) }

    suspend fun setAirplaneModeEnabled(enable: Boolean): Result<Unit> =
        runTypedAction { it.setAirplaneModeEnabled(enable) }

    suspend fun setDarkModeEnabled(enable: Boolean): Result<Unit> =
        runTypedAction { it.setDarkModeEnabled(enable) }

    suspend fun setBatterySaverEnabled(enable: Boolean): Result<Unit> =
        runTypedAction { it.setBatterySaverEnabled(enable) }

    suspend fun setScreenRecording(start: Boolean): Result<Unit> =
        runTypedAction { it.setScreenRecording(start) }

    suspend fun openMediaOutputDialog(packageName: String?): Result<Unit> =
        runTypedAction { it.openMediaOutputDialog(packageName.orEmpty()) }

    suspend fun queryMediaRouterDump(): String? =
        queryTyped { it.queryMediaRouterDump() }.getOrNull()

    suspend fun queryIpNeighbours(): String? =
        queryTyped { it.queryIpNeighbours() }.getOrNull()

    suspend fun queryActivityStacks(): String? =
        queryTyped { it.queryActivityStacks() }.getOrNull()

    suspend fun queryDisplayServices(): String? =
        queryTyped { it.queryDisplayServices() }.getOrNull()

    fun readUriOrFileBytes(context: Context, uriOrPath: String, userId: Int, maxBytes: Int): ByteArray? {
        init(context)
        return client.withServiceBlocking(appContext ?: context) {
            it.readUriOrFileBytes(uriOrPath, userId, maxBytes)
        }.getOrNull()
    }

    fun readNewestAppMediaBytes(
        context: Context,
        packageName: String,
        sticker: Boolean,
        postedAtMs: Long,
        maxBytes: Int
    ): ByteArray? {
        init(context)
        return client.withServiceBlocking(appContext ?: context) {
            it.readNewestAppMediaBytes(packageName, sticker, postedAtMs, maxBytes)
        }.getOrNull()
    }

    suspend fun writeDiagnosticMarker(tag: String, markerText: String): Result<Unit> =
        runTypedAction { it.writeDiagnosticMarker(tag, markerText) }

    suspend fun dumpRecentLogcat(): Result<String> =
        queryTyped { service ->
            service.dumpRecentLogcat()
                ?: throw IllegalStateException("Unable to read logcat output via Shizuku.")
        }

    fun openFaceUnlockLogStream(filtered: Boolean): InputStream? {
        val pfd = client.withServiceBlocking(appContext) {
            it.openFaceUnlockLogStream(filtered)
        }.getOrNull() ?: return null
        return ParcelFileDescriptor.AutoCloseInputStream(pfd)
    }
}
