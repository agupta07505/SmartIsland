/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.shizuku

import android.content.Context
import android.os.DeadObjectException
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.agupta07505.smartisland.util.ShizukuBinderBackend
import com.agupta07505.smartisland.util.ShizukuManager
import com.agupta07505.smartisland.util.ShizukuPermissionException
import com.agupta07505.smartisland.util.ShizukuUnavailableException
import com.agupta07505.smartisland.util.ShizukuUserServiceClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShizukuUserServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeBackend(
        var binderAvailable: Boolean = false,
        var permissionGranted: Boolean = false,
        var onBind: (attempt: Int) -> ISmartIslandPrivilegedService? = { null }
    ) : ShizukuBinderBackend {
        var bindCalls = 0
        var unbindCalls = 0

        override fun isBinderAvailable(): Boolean = binderAvailable
        override fun hasPermission(): Boolean = binderAvailable && permissionGranted
        override fun requestPermission(requestCode: Int) = Unit

        override suspend fun bindService(context: Context): ISmartIslandPrivilegedService? {
            bindCalls++
            return onBind(bindCalls)
        }

        override fun unbindService(context: Context, service: ISmartIslandPrivilegedService?) {
            unbindCalls++
        }
    }

    private open class FakePrivilegedService : ISmartIslandPrivilegedService.Stub() {
        override fun destroy() = Unit
        override fun ping(): Boolean = true
        override fun checkCapability(capabilityOrdinal: Int): Boolean = true
        override fun applySetup(
            packageName: String?,
            accessibilityComponent: String?,
            notificationComponent: String?,
            mergedAccessibilityServices: String?,
            mergedNotificationListeners: String?,
            includeOptional: Boolean
        ): String? = null
        override fun repairAccessibility(packageName: String?, longComponent: String?, shortComponent: String?): String? = null
        override fun grantSensitivePermissions(packageName: String?): String? = null
        override fun restartApplication(
            packageName: String?,
            launcherActivity: String?,
            accessibilityComponent: String?,
            notificationComponent: String?,
            accessibilityWasEnabled: Boolean,
            notificationWasEnabled: Boolean,
            mergedAccessibilityServices: String?
        ): String? = null
        override fun grantOemAutostart(packageName: String?): String? = null
        override fun grantWriteSecureSettings(packageName: String?): String? = null
        override fun getSystemSetting(table: String?, key: String?): String? = "clock,battery"
        override fun applyStatusBarHide(
            iconBlacklistCsv: String?,
            setEmpty: Boolean,
            hidePolicyControl: Boolean,
            disableFlags: Array<out String>?
        ): String? = null
        override fun restoreStatusBar(): String? = null
        override fun updateDynamicStatusBar(
            writeBlacklist: Boolean,
            deleteBlacklist: Boolean,
            blacklistValueOrEmpty: String?,
            disableFlags: Array<out String>?,
            resetFlags: Boolean
        ): String? = null
        override fun setWifiEnabled(enable: Boolean): String? = null
        override fun setMobileDataEnabled(enable: Boolean): String? = null
        override fun setTetheringEnabled(enable: Boolean): String? = null
        override fun trimCaches(): String? = null
        override fun openMediaOutputDialog(targetPackageOrEmpty: String?): String? = null
        override fun queryMediaRouterDump(): String? = "media_router ok"
        override fun queryIpNeighbours(): String? = "192.168.43.2 dev wlan0 lladdr aa:bb:cc:dd:ee:ff REACHABLE"
        override fun queryActivityStacks(): String? = "taskId=1: com.pkg/com.pkg.Main"
        override fun queryDisplayServices(): String? = ""
        override fun readUriOrFileBytes(uriOrPath: String?, userId: Int, maxBytes: Int): ByteArray? = byteArrayOf(1, 2, 3)
        override fun readNewestAppMediaBytes(packageName: String?, sticker: Boolean, postedAtMs: Long, maxBytes: Int): ByteArray? = null
        override fun writeDiagnosticMarker(tag: String?, markerText: String?): String? = null
        override fun dumpRecentLogcat(): String? = "logcat ok"
        override fun openFaceUnlockLogStream(filtered: Boolean): ParcelFileDescriptor? = null
        override fun setBluetoothEnabled(enable: Boolean): String? = null
        override fun setAirplaneModeEnabled(enable: Boolean): String? = null
        override fun setDarkModeEnabled(enable: Boolean): String? = null
        override fun setBatterySaverEnabled(enable: Boolean): String? = null
        override fun setScreenRecording(start: Boolean): String? = null
    }

    @Test
    fun noReflectiveShellRemainsInShizukuSourceFiles() {
        val root = findProjectRoot()
        val files = listOf(
            File(root, "app/src/main/java/com/agupta07505/smartisland/util/ShizukuManager.kt"),
            File(root, "app/src/main/java/com/agupta07505/smartisland/util/ShizukuUserServiceClient.kt"),
            File(root, "app/src/main/java/com/agupta07505/smartisland/shizuku/ShizukuUserService.kt")
        )
        for (f in files) {
            val text = f.readText()
            assertFalse("Reflection found in ${f.name}", text.contains("getDeclaredMethod"))
            assertFalse("newProcess found in ${f.name}", text.contains("newProcess"))
            assertFalse("sh -c invocation found in ${f.name}", text.contains("\"sh\", \"-c\""))
        }
    }

    @Test
    fun userServiceRejectsUntrustedOrInjectionInputsBeforeRunningAnything() {
        val service = ShizukuUserService()
        assertNotNull(service.applySetup("com.bad; rm -rf /", "com.ok/.A", "com.ok/.N", "", "", false))
        assertNotNull(service.repairAccessibility("com.ok", "bad comp; id", "com.ok/.A"))
        assertNotNull(service.openMediaOutputDialog("com.bad && reboot"))
        assertNotNull(service.applyStatusBarHide("clock", false, false, arrayOf("bad;flag")))
        assertNotNull(service.writeDiagnosticMarker("bad tag!", "hello"))
        assertNull(service.getSystemSetting("secure", "android_id")) // not in allowlist
        assertNull(service.getSystemSetting("bad_table", "icon_blacklist"))
        assertNull(service.readUriOrFileBytes("/etc/../secret", 0, 1024))
        assertFalse(ShizukuUserService.isValidContentUri("content://a\n;rm -rf /"))
        assertTrue(ShizukuUserService.isValidContentUri("content://com.whatsapp.provider.media/item/42"))
    }

    @Test
    fun readUriOrFileBytesReadsBoundedFileAndRejectsOversizedOrTraversal() {
        val service = ShizukuUserService()
        val sample = tempFolder.newFile("media.bin")
        val payload = ByteArray(128) { (it % 127).toByte() }
        sample.writeBytes(payload)

        val read = service.readUriOrFileBytes(sample.absolutePath, 0, 1024)
        assertArrayEquals(payload, read)

        // Exceeding maxBytes returns null safely
        assertNull(service.readUriOrFileBytes(sample.absolutePath, 0, 64))
        // Traversal rejected
        assertNull(service.readUriOrFileBytes("${tempFolder.root.absolutePath}/../media.bin", 0, 1024))
    }

    @Test
    fun clientHandlesShizukuAbsentWithoutBindingOrCrashing() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val backend = FakeBackend(binderAvailable = false, permissionGranted = false)
        val client = ShizukuUserServiceClient(backend)

        val result = client.withService(context) { it.ping() }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShizukuUnavailableException)
        assertEquals(0, backend.bindCalls)
    }

    @Test
    fun clientHandlesPermissionDeniedWithoutBindingOrCrashing() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val backend = FakeBackend(binderAvailable = true, permissionGranted = false)
        val client = ShizukuUserServiceClient(backend)

        val result = client.withService(context) { it.ping() }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ShizukuPermissionException)
        assertEquals(0, backend.bindCalls)
    }

    @Test
    fun clientExecutesTypedRpcWhenGranted() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fake = object : FakePrivilegedService() {
            var lastWifi: Boolean? = null
            override fun setWifiEnabled(enable: Boolean): String? {
                lastWifi = enable
                return null
            }
        }
        val backend = FakeBackend(
            binderAvailable = true,
            permissionGranted = true,
            onBind = { fake }
        )
        val client = ShizukuUserServiceClient(backend)

        val res = client.withService(context) { it.setWifiEnabled(true) }
        assertTrue(res.isSuccess)
        assertNull(res.getOrNull())
        assertEquals(true, fake.lastWifi)
        assertEquals(1, backend.bindCalls)
    }

    @Test
    fun clientUnbindsAndRetriesOnceWhenBinderDiesMidCallThenRecovers() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deadService = object : FakePrivilegedService() {
            override fun queryIpNeighbours(): String? {
                throw DeadObjectException("UserService died mid-call")
            }
        }
        val healthyService = FakePrivilegedService()
        val backend = FakeBackend(
            binderAvailable = true,
            permissionGranted = true,
            onBind = { attempt -> if (attempt == 1) deadService else healthyService }
        )
        val client = ShizukuUserServiceClient(backend)

        val res = client.withService(context) { it.queryIpNeighbours() }
        assertTrue(res.isSuccess)
        assertTrue(res.getOrNull()!!.contains("REACHABLE"))
        assertEquals(2, backend.bindCalls)
        assertEquals(1, backend.unbindCalls)
    }

    @Test
    fun clientFailsGracefullyWhenShizukuDiesPermanentlyMidCall() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        lateinit var backend: FakeBackend
        val dyingService = object : FakePrivilegedService() {
            override fun restoreStatusBar(): String? {
                backend.binderAvailable = false
                backend.permissionGranted = false
                throw DeadObjectException("Shizuku daemon killed mid-call")
            }
        }
        backend = FakeBackend(
            binderAvailable = true,
            permissionGranted = true,
            onBind = { dyingService }
        )
        val client = ShizukuUserServiceClient(backend)

        val res = client.withService(context) { it.restoreStatusBar() }
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is DeadObjectException)
        assertEquals(1, backend.bindCalls)
        assertEquals(1, backend.unbindCalls)
    }

    @Test
    fun blockingCallRefusesMainThreadWithoutDeadlocking() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val backend = FakeBackend(binderAvailable = true, permissionGranted = true)
        val client = ShizukuUserServiceClient(backend)

        val res = client.withServiceBlocking(context) { it.ping() }
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is IllegalStateException)
        assertEquals(0, backend.bindCalls)
    }

    @Test
    fun shizukuManagerIntegratesWithInjectedClientAcrossStates() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val originalClient = ShizukuManager.client
        try {
            val fake = FakePrivilegedService()
            val backend = FakeBackend(
                binderAvailable = true,
                permissionGranted = true,
                onBind = { fake }
            )
            ShizukuManager.client = ShizukuUserServiceClient(backend)
            assertTrue(ShizukuManager.hasPermission())
            assertEquals("clock,battery", ShizukuManager.getSystemSetting("secure", "icon_blacklist"))
            assertTrue(ShizukuManager.applyStatusBarHide("clock,battery", false, false, emptyList()).isSuccess)
            assertTrue(ShizukuManager.trimCaches().isSuccess)
            assertTrue(ShizukuManager.setWifiEnabled(true).isSuccess)
        } finally {
            ShizukuManager.client = originalClient
        }
    }

    private fun findProjectRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/aidl").isDirectory) return dir
            dir = dir.parentFile ?: return@repeat
        }
        error("Could not locate project root")
    }
}
