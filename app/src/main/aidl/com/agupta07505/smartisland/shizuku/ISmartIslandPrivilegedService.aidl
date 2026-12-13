/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.shizuku;

import android.os.ParcelFileDescriptor;

/**
 * Strongly typed privileged interface hosted inside Shizuku's UserService process.
 * Every operation validates inputs against strict allowlists and executes discrete binaries or
 * direct filesystem operations without invoking `sh -c`.
 */
interface ISmartIslandPrivilegedService {
    void destroy() = 16777114;

    boolean ping() = 1;

    boolean checkCapability(int capabilityOrdinal) = 2;

    String applySetup(
        String packageName,
        String accessibilityComponent,
        String notificationComponent,
        String mergedAccessibilityServices,
        String mergedNotificationListeners,
        boolean includeOptional
    ) = 3;

    String repairAccessibility(
        String packageName,
        String longComponent,
        String shortComponent
    ) = 4;

    String grantSensitivePermissions(String packageName) = 5;

    String restartApplication(
        String packageName,
        String launcherActivity,
        String accessibilityComponent,
        String notificationComponent,
        boolean accessibilityWasEnabled,
        boolean notificationWasEnabled,
        String mergedAccessibilityServices
    ) = 26;

    String grantOemAutostart(String packageName) = 6;

    String grantWriteSecureSettings(String packageName) = 7;

    String getSystemSetting(String table, String key) = 8;

    String applyStatusBarHide(
        String iconBlacklistCsv,
        boolean setEmpty,
        boolean hidePolicyControl,
        in String[] disableFlags
    ) = 9;

    String restoreStatusBar() = 10;

    String updateDynamicStatusBar(
        boolean writeBlacklist,
        boolean deleteBlacklist,
        String blacklistValueOrEmpty,
        in String[] disableFlags,
        boolean resetFlags
    ) = 11;

    String setWifiEnabled(boolean enable) = 12;

    String setMobileDataEnabled(boolean enable) = 13;

    String setTetheringEnabled(boolean enable) = 14;

    String trimCaches() = 15;

    String openMediaOutputDialog(String targetPackageOrEmpty) = 16;

    String queryMediaRouterDump() = 17;

    String queryIpNeighbours() = 18;

    String queryActivityStacks() = 19;

    String queryDisplayServices() = 20;

    byte[] readUriOrFileBytes(String uriOrPath, int userId, int maxBytes) = 21;

    byte[] readNewestAppMediaBytes(
        String packageName,
        boolean sticker,
        long postedAtMs,
        int maxBytes
    ) = 22;

    String writeDiagnosticMarker(String tag, String markerText) = 23;

    String dumpRecentLogcat() = 24;

    ParcelFileDescriptor openFaceUnlockLogStream(boolean filtered) = 25;

    String setBluetoothEnabled(boolean enable) = 27;

    String setAirplaneModeEnabled(boolean enable) = 28;

    String setDarkModeEnabled(boolean enable) = 29;

    String setBatterySaverEnabled(boolean enable) = 30;

    String setScreenRecording(boolean start) = 31;
}
