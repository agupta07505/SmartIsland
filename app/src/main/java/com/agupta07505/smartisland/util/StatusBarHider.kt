/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StatusBarHider {

    private const val TAG = "StatusBarHider"
    private const val DEMO_EXIT = "am broadcast -a com.android.systemui.demo -e command exit"
    private val TABLES = listOf("secure", "system", "global")
    private const val DYNAMIC_BACKUP_PREFS = "status_bar_dynamic_backup"
    private const val KEY_ACTIVE = "active"
    private const val KEY_BLACKLIST = "secure_icon_blacklist"
    private const val KEY_USED_DISABLE_FLAGS = "used_disable_flags"
    @Volatile private var writeSecureGrantAttempted = false

    internal fun parseBlacklistSlots(blacklist: String?): List<String> =
        blacklist?.trim().orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "null" }
            .distinct()

    internal fun mergeBlacklistSlots(existing: String?, additions: List<String>): String =
        (parseBlacklistSlots(existing) + additions).distinct().joinToString(",")

    internal fun dynamicHideCommands(
        plan: StatusBarPlan,
        existingBlacklist: String?,
        writeBlacklistViaShell: Boolean = true
    ): List<String> = buildList {
        if (plan.disableFlags.isNotEmpty()) {
            add("cmd statusbar send-disable-flag ${plan.disableFlags.joinToString(" ")}")
        }
        if (writeBlacklistViaShell && plan.iconBlacklist.isNotEmpty()) {
            val merged = mergeBlacklistSlots(existingBlacklist, plan.iconBlacklist)
            add("settings put secure icon_blacklist \"$merged\"")
        }
    }

    internal fun dynamicRestoreCommands(
        savedBlacklist: String?,
        resetDisableFlags: Boolean,
        writeBlacklistViaShell: Boolean = true
    ): List<String> = buildList {
        if (writeBlacklistViaShell) {
            val savedSlots = parseBlacklistSlots(savedBlacklist)
            if (savedSlots.isEmpty()) {
                add("settings put secure icon_blacklist \"\"")
                add("settings delete secure icon_blacklist")
            } else {
                add("settings put secure icon_blacklist \"${savedSlots.joinToString(",")}\"")
            }
        }
        if (resetDisableFlags) {
            add("cmd statusbar send-disable-flag none")
        }
    }

    internal fun hideCommands(plan: StatusBarPlan): List<String> = buildList {
        add(DEMO_EXIT)
        add("cmd statusbar send-disable-flag none")
        if (plan.disableFlags.isNotEmpty()) add("cmd statusbar send-disable-flag ${plan.disableFlags.joinToString(" ")}")
        if (plan.immersive) {
            add("settings put global policy_control immersive.status=*")
        } else {
            add("settings delete global policy_control")
        }
        val slots = plan.iconBlacklist
        if (slots.isEmpty()) {
            TABLES.forEach { add("settings put $it icon_blacklist \"\"") }
            TABLES.forEach { add("settings delete $it icon_blacklist") }
        } else {
            TABLES.forEach { add("settings put $it icon_blacklist \"${slots.joinToString(",")}\"") }
        }
    }

    suspend fun hide(plan: StatusBarPlan = StatusBarPlan.Everything): Result<Unit> {
        if (!ShizukuManager.hasPermission()) return Result.failure(IllegalStateException("Shizuku permission not granted"))
        return ShizukuManager.runShellForOutput(hideCommands(plan).joinToString("; ")).map { }
            .onFailure { AppLogRecorder.w(TAG, "hide failed", it) }
    }

    /** Puts every flag and setting back to the system default. */
    suspend fun restore(context: Context? = null): Result<Unit> {
        if (!ShizukuManager.hasPermission()) return Result.failure(IllegalStateException("Shizuku permission not granted"))
        if (context != null) clearDynamicSnapshot(context)
        val commands = buildList {
            add("settings put global policy_control \"\"")
            add("settings delete global policy_control")
            // An empty value first wakes the ContentObservers, then the key is deleted
            TABLES.forEach { add("settings put $it icon_blacklist \"\"") }
            TABLES.forEach { add("settings delete $it icon_blacklist") }
            add("cmd statusbar send-disable-flag none")
            add("cmd statusbar send-disable-flag-2 none")
            add(DEMO_EXIT)
        }
        return ShizukuManager.runShellForOutput(commands.joinToString("; ")).map { }
            .onFailure { AppLogRecorder.w(TAG, "restore failed", it) }
    }

    /**
     * Dynamically hides only the requested icons while preserving pre-existing `icon_blacklist` entries and avoiding
     * `policy_control` layout jumps. Uses `WRITE_SECURE_SETTINGS` in-process when permitted to reduce latency.
     */
    suspend fun hideDynamic(context: Context, plan: StatusBarPlan): Result<Unit> = withContext(Dispatchers.IO) {
        if (plan.isEmpty) return@withContext Result.success(Unit)
        val canDirectWrite = ensureWriteSecureSettings(context)
        if (!canDirectWrite && !ShizukuManager.hasPermission()) {
            return@withContext Result.failure(IllegalStateException("Shizuku permission not granted"))
        }
        if (plan.disableFlags.isNotEmpty() && !ShizukuManager.hasPermission()) {
            return@withContext Result.failure(IllegalStateException("Shizuku permission not granted"))
        }

        val prefs = context.getSharedPreferences(DYNAMIC_BACKUP_PREFS, Context.MODE_PRIVATE)
        val alreadyActive = prefs.getBoolean(KEY_ACTIVE, false)
        val savedBlacklist = if (alreadyActive) {
            prefs.getString(KEY_BLACKLIST, null)
        } else {
            val current = readSecureBlacklist(context)
            prefs.edit()
                .putString(KEY_BLACKLIST, current)
                .putBoolean(KEY_ACTIVE, true)
                .commit()
            current
        }

        if (plan.disableFlags.isNotEmpty()) {
            prefs.edit().putBoolean(KEY_USED_DISABLE_FLAGS, true).commit()
        }

        val mergedBlacklist = mergeBlacklistSlots(savedBlacklist, plan.iconBlacklist)
        var directOk = false
        if (canDirectWrite && plan.iconBlacklist.isNotEmpty()) {
            directOk = runCatchingLogged(TAG, "Direct icon_blacklist write failed") {
                Settings.Secure.putString(context.contentResolver, "icon_blacklist", mergedBlacklist)
            } == true
        }

        val shellCmds = dynamicHideCommands(
            plan = plan,
            existingBlacklist = savedBlacklist,
            writeBlacklistViaShell = !directOk
        )
        if (shellCmds.isEmpty()) return@withContext Result.success(Unit)
        ShizukuManager.runShellForOutput(shellCmds.joinToString("; ")).map { }
            .onFailure { AppLogRecorder.w(TAG, "dynamic hide failed", it) }
    }

    /** Restores icons modified by [hideDynamic] back to their pre-hide snapshot. */
    suspend fun restoreDynamic(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(DYNAMIC_BACKUP_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return@withContext Result.success(Unit)
        val savedBlacklist = prefs.getString(KEY_BLACKLIST, null)
        val resetDisableFlags = prefs.getBoolean(KEY_USED_DISABLE_FLAGS, false)

        val canDirectWrite = ensureWriteSecureSettings(context)
        if (!canDirectWrite && !ShizukuManager.hasPermission()) {
            return@withContext Result.failure(IllegalStateException("Shizuku permission not granted"))
        }
        if (resetDisableFlags && !ShizukuManager.hasPermission()) {
            return@withContext Result.failure(IllegalStateException("Shizuku permission not granted"))
        }

        var directOk = false
        if (canDirectWrite) {
            directOk = runCatchingLogged(TAG, "Direct icon_blacklist restore failed") {
                val savedSlots = parseBlacklistSlots(savedBlacklist)
                val cr = context.contentResolver
                if (savedSlots.isEmpty()) {
                    Settings.Secure.putString(cr, "icon_blacklist", "")
                    Settings.Secure.putString(cr, "icon_blacklist", null)
                } else {
                    Settings.Secure.putString(cr, "icon_blacklist", savedSlots.joinToString(","))
                }
            } == true
        }

        val shellCmds = dynamicRestoreCommands(
            savedBlacklist = savedBlacklist,
            resetDisableFlags = resetDisableFlags,
            writeBlacklistViaShell = !directOk
        )
        val shellResult = if (shellCmds.isEmpty()) {
            Result.success(Unit)
        } else {
            ShizukuManager.runShellForOutput(shellCmds.joinToString("; ")).map { }
                .onFailure { AppLogRecorder.w(TAG, "dynamic restore failed", it) }
        }
        if (shellResult.isSuccess) clearDynamicSnapshot(context)
        shellResult
    }

    fun clearDynamicSnapshot(context: Context) {
        quietly {
            context.getSharedPreferences(DYNAMIC_BACKUP_PREFS, Context.MODE_PRIVATE)
                .edit().clear().apply()
        }
    }

    private suspend fun ensureWriteSecureSettings(context: Context): Boolean {
        if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) {
            return true
        }
        if (writeSecureGrantAttempted || !ShizukuManager.hasPermission()) return false
        writeSecureGrantAttempted = true
        ShizukuManager.runShellForOutput(
            "pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}"
        )
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    }

    private suspend fun readSecureBlacklist(context: Context): String? {
        val local = quietly { Settings.Secure.getString(context.contentResolver, "icon_blacklist") }
        if (local != null) return local.takeIf { it.isNotBlank() && it != "null" }
        return ShizukuManager.runShellForOutput("settings get secure icon_blacklist").getOrNull()
            ?.trim()?.takeIf { it.isNotBlank() && it != "null" }
    }

    internal fun matches(plan: StatusBarPlan, policy: String?, blacklist: String?): Boolean {
        if (plan.isEmpty) return true
        val slots = blacklist?.trim().orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }
            .toSet()
        if (plan.immersive) {
            val hasPolicy = !policy.isNullOrEmpty() && policy.contains("immersive.status")
            return hasPolicy || ("clock" in slots && "battery" in slots)
        }
        val wanted = plan.iconBlacklist
        return wanted.isEmpty() || slots.containsAll(wanted)
    }

    /** Device itself reports the hide of [plan]. */
    suspend fun isHidden(plan: StatusBarPlan = StatusBarPlan.Everything): Boolean? {
        if (!ShizukuManager.hasPermission()) return null
        val policy = ShizukuManager.runShellForOutput("settings get global policy_control").getOrNull()?.trim()
        val blacklist = ShizukuManager.runShellForOutput("settings get secure icon_blacklist").getOrNull()?.trim()
        if (policy == null && blacklist == null) return null
        return matches(plan, policy, blacklist)
    }
}
