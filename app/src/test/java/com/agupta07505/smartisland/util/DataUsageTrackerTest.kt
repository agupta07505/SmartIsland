/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.agupta07505.smartisland.model.DailyUsage
import com.agupta07505.smartisland.model.DataUsageReading
import com.agupta07505.smartisland.model.NetUsage
import com.agupta07505.smartisland.model.TrafficBaselineSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataUsageTrackerTest {

    private inner class FakeDataUsageEnvironment : DataUsageEnvironment {
        var currentNowMs: Long = utcMillis(2026, Calendar.DECEMBER, 13, 14, 0)
        var tz: TimeZone = TimeZone.getTimeZone("UTC")
        var usageAccess: Boolean = false
        var networkStatsResult: Pair<Long, Long>? = null
        var trafficTotals = SystemTrafficTotals(totalBytes = 0L, mobileBytes = 0L, bootCount = 1)
        var snapshot = TrafficBaselineSnapshot()
        var queryCount = 0
        var trafficReadCount = 0

        override fun nowMs(): Long = currentNowMs
        override fun timeZone(): TimeZone = tz
        override fun hasUsageAccess(): Boolean = usageAccess

        override fun queryNetworkStatsToday(dayStartMs: Long, nowMs: Long): Pair<Long, Long>? {
            queryCount++
            return networkStatsResult
        }

        override fun readTrafficTotals(): SystemTrafficTotals {
            trafficReadCount++
            return trafficTotals
        }

        override fun loadSnapshot(): TrafficBaselineSnapshot = snapshot

        override fun saveSnapshot(snapshot: TrafficBaselineSnapshot) {
            this.snapshot = snapshot
        }
    }

    @Test
    fun usageAccessReturnsExactNetworkStatsAndMarksNotApproximate() = runTest {
        val env = FakeDataUsageEnvironment().apply {
            usageAccess = true
            networkStatsResult = 120_000_000L to 35_000_000L
            trafficTotals = SystemTrafficTotals(totalBytes = 500_000_000L, mobileBytes = 50_000_000L, bootCount = 4)
        }
        var latest = DataUsageReading()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tracker = DataUsageTracker(
            scope = TestScope(dispatcher),
            env = env,
            enabledProvider = { true },
            interactiveProvider = { true },
            ioDispatcher = dispatcher,
            publishState = { latest = it },
            registerGlobalListener = false
        )

        val reading = tracker.sampleAndPublish()
        assertFalse(reading.isApproximate)
        assertEquals(20261213, reading.usage.dayKey)
        assertEquals(120_000_000L, reading.usage.wifiBytes)
        assertEquals(35_000_000L, reading.usage.mobileBytes)
        assertEquals(reading, latest)
        assertEquals(1, env.queryCount)
    }

    @Test
    fun fallbackAccountsDeltasWhileCardOrServiceRunsAndLabelsApproximate() = runTest {
        val env = FakeDataUsageEnvironment().apply {
            usageAccess = false
            trafficTotals = SystemTrafficTotals(totalBytes = 100_000_000L, mobileBytes = 20_000_000L, bootCount = 7)
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        var latest = DataUsageReading()
        val tracker = DataUsageTracker(
            scope = scope,
            env = env,
            enabledProvider = { true },
            interactiveProvider = { true },
            ioDispatcher = dispatcher,
            publishState = { latest = it },
            registerGlobalListener = false,
            refreshIntervalMs = 5_000L
        )

        // Start establishes baseline without importing pre-existing multi-day OS traffic
        tracker.start()
        scope.runCurrent()
        assertTrue(latest.isApproximate)
        assertEquals(0L, latest.usage.wifiBytes)
        assertEquals(0L, latest.usage.mobileBytes)

        // Foreground traffic arrives while another card covers the pill (NetSpeed widget unmounted)
        env.trafficTotals = SystemTrafficTotals(totalBytes = 115_000_000L, mobileBytes = 25_000_000L, bootCount = 7)
        scope.advanceTimeBy(5_000L)
        scope.runCurrent()

        assertTrue(latest.isApproximate)
        assertEquals(10_000_000L, latest.usage.wifiBytes)
        assertEquals(5_000_000L, latest.usage.mobileBytes)
        tracker.stop()
    }

    @Test
    fun fallbackSurvivesScreenOffWithoutPollingAndAddsDeltaOnResume() = runTest {
        val env = FakeDataUsageEnvironment().apply {
            usageAccess = false
            trafficTotals = SystemTrafficTotals(totalBytes = 200_000_000L, mobileBytes = 10_000_000L, bootCount = 2)
        }
        var interactive = true
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        var latest = DataUsageReading()
        val tracker = DataUsageTracker(
            scope = scope,
            env = env,
            enabledProvider = { true },
            interactiveProvider = { interactive },
            ioDispatcher = dispatcher,
            publishState = { latest = it },
            registerGlobalListener = false,
            refreshIntervalMs = 5_000L
        )

        tracker.start()
        scope.runCurrent()

        // Screen turns off -> flushes once and stops polling
        interactive = false
        env.trafficTotals = SystemTrafficTotals(totalBytes = 202_000_000L, mobileBytes = 10_000_000L, bootCount = 2)
        tracker.onScreenOff()
        scope.runCurrent()
        val readsAtScreenOff = env.trafficReadCount
        assertEquals(2_000_000L, latest.usage.wifiBytes)

        // 100 MB downloaded while screen is off: zero polling happens while screen is off
        env.trafficTotals = SystemTrafficTotals(totalBytes = 302_000_000L, mobileBytes = 10_000_000L, bootCount = 2)
        scope.advanceTimeBy(60_000L)
        scope.runCurrent()
        assertEquals(readsAtScreenOff, env.trafficReadCount)

        // Screen turns back on -> adds the full 100 MB screen-off delta immediately
        interactive = true
        tracker.onScreenOn()
        scope.runCurrent()
        assertEquals(102_000_000L, latest.usage.wifiBytes)
        tracker.stop()
    }

    @Test
    fun fallbackHandlesRebootOnSameDayWithoutLosingPreRebootUsage() {
        val prev = TrafficBaselineSnapshot(
            usage = DailyUsage(dayKey = 20261213, wifiBytes = 50_000_000L, mobileBytes = 10_000_000L),
            bootCount = 11,
            lastTotalBytes = 400_000_000L,
            lastMobileBytes = 80_000_000L
        )
        // Device rebooted (bootCount 11 -> 12): kernel counters restarted from 0 and transferred 30 MB
        val next = NetUsage.stepTrafficFallback(
            previous = prev,
            todayKey = 20261213,
            bootCount = 12,
            currentTotalBytes = 30_000_000L,
            currentMobileBytes = 12_000_000L
        )
        assertEquals(68_000_000L, next.usage.wifiBytes)
        assertEquals(22_000_000L, next.usage.mobileBytes)
        assertEquals(12, next.bootCount)
        assertEquals(30_000_000L, next.lastTotalBytes)
        assertEquals(12_000_000L, next.lastMobileBytes)
    }

    @Test
    fun fallbackHandlesCounterResetWithinSameBootWithoutNegativeCorruption() {
        val afterFirst = NetUsage.stepTrafficFallback(
            previous = TrafficBaselineSnapshot(
                usage = DailyUsage(dayKey = 20261213, wifiBytes = 25_000_000L, mobileBytes = 5_000_000L),
                bootCount = 8,
                lastTotalBytes = 100_000_000L,
                lastMobileBytes = 40_000_000L
            ),
            todayKey = 20261213,
            bootCount = 8,
            currentTotalBytes = 1_000L, // interface counter reset on same boot
            currentMobileBytes = 200L
        )
        assertEquals(25_000_000L, afterFirst.usage.wifiBytes)
        assertEquals(5_000_000L, afterFirst.usage.mobileBytes)
        assertEquals(1_000L, afterFirst.lastTotalBytes)
        assertEquals(200L, afterFirst.lastMobileBytes)

        // Subsequent transfer after reset resumes counting cleanly from new baseline
        val afterRecovery = NetUsage.stepTrafficFallback(
            previous = afterFirst,
            todayKey = 20261213,
            bootCount = 8,
            currentTotalBytes = 501_000L,
            currentMobileBytes = 100_200L
        )
        assertEquals(25_400_000L, afterRecovery.usage.wifiBytes)
        assertEquals(5_100_000L, afterRecovery.usage.mobileBytes)
    }

    @Test
    fun fallbackHandlesMidnightRolloverCleanly() = runTest {
        val env = FakeDataUsageEnvironment().apply {
            usageAccess = false
            currentNowMs = utcMillis(2026, Calendar.DECEMBER, 13, 23, 59)
            snapshot = TrafficBaselineSnapshot(
                usage = DailyUsage(dayKey = 20261213, wifiBytes = 90_000_000L, mobileBytes = 15_000_000L),
                bootCount = 4,
                lastTotalBytes = 500_000_000L,
                lastMobileBytes = 100_000_000L
            )
            trafficTotals = SystemTrafficTotals(totalBytes = 504_000_000L, mobileBytes = 101_000_000L, bootCount = 4)
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tracker = DataUsageTracker(
            scope = TestScope(dispatcher),
            env = env,
            enabledProvider = { true },
            interactiveProvider = { true },
            ioDispatcher = dispatcher,
            publishState = {},
            registerGlobalListener = false
        )

        val beforeMidnight = tracker.sampleAndPublish()
        assertEquals(20261213, beforeMidnight.usage.dayKey)
        assertEquals(93_000_000L, beforeMidnight.usage.wifiBytes)
        assertEquals(16_000_000L, beforeMidnight.usage.mobileBytes)

        // Advance past midnight
        env.currentNowMs = utcMillis(2026, Calendar.DECEMBER, 14, 0, 5)
        env.trafficTotals = SystemTrafficTotals(totalBytes = 506_500_000L, mobileBytes = 101_500_000L, bootCount = 4)
        val afterMidnight = tracker.sampleAndPublish()
        assertEquals(20261214, afterMidnight.usage.dayKey)
        assertEquals(2_000_000L, afterMidnight.usage.wifiBytes)
        assertEquals(500_000L, afterMidnight.usage.mobileBytes)
    }

    @Test
    fun securityExceptionInNetworkStatsFallsBackToApproximate() = runTest {
        val env = FakeDataUsageEnvironment().apply {
            usageAccess = true
            networkStatsResult = null
            snapshot = TrafficBaselineSnapshot(
                usage = DailyUsage(dayKey = 20261213, wifiBytes = 4_000_000L, mobileBytes = 1_000_000L),
                bootCount = 2,
                lastTotalBytes = 50_000_000L,
                lastMobileBytes = 10_000_000L
            )
            trafficTotals = SystemTrafficTotals(totalBytes = 52_000_000L, mobileBytes = 10_500_000L, bootCount = 2)
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tracker = DataUsageTracker(
            scope = TestScope(dispatcher),
            env = env,
            enabledProvider = { true },
            interactiveProvider = { true },
            ioDispatcher = dispatcher,
            publishState = {},
            registerGlobalListener = false
        )

        val reading = tracker.sampleAndPublish()
        assertTrue(reading.isApproximate)
        assertEquals(5_500_000L, reading.usage.wifiBytes)
        assertEquals(1_500_000L, reading.usage.mobileBytes)
    }

    @Test
    fun disabledTrackerDoesZeroWork() = runTest {
        val env = FakeDataUsageEnvironment()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val tracker = DataUsageTracker(
            scope = scope,
            env = env,
            enabledProvider = { false },
            interactiveProvider = { true },
            ioDispatcher = dispatcher,
            publishState = {},
            registerGlobalListener = false,
            refreshIntervalMs = 5_000L
        )

        tracker.start()
        tracker.onScreenOn()
        tracker.onScreenOff()
        scope.advanceTimeBy(30_000L)
        scope.runCurrent()
        tracker.stop()

        assertEquals(0, env.queryCount)
        assertEquals(0, env.trafficReadCount)
    }

    @Test
    fun netUsageStorePersistsAndLoadsFullSnapshotInAndroidPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = NetUsageStore(context)
        val expected = TrafficBaselineSnapshot(
            usage = DailyUsage(dayKey = 20261213, wifiBytes = 123_456L, mobileBytes = 78_901L),
            bootCount = 19,
            lastTotalBytes = 999_000L,
            lastMobileBytes = 111_000L
        )
        store.saveSnapshot(expected)
        assertEquals(expected, store.loadSnapshot())
        assertEquals(expected.usage, store.load())
    }

    @Test
    fun phase3DataUsageStringsExistInAllFiveLocales() {
        val resRoot = findResDir()
        val locales = listOf("values", "values-es", "values-ja", "values-pt-rBR", "values-zh-rCN")
        val required = listOf(
            "net_island_today_approx",
            "net_cfg_usage_exact",
            "net_cfg_usage_approx",
            "net_cfg_usage_grant"
        )
        for (locale in locales) {
            val text = File(resRoot, "$locale/strings.xml").readText()
            for (key in required) {
                assertTrue(
                    "Missing <string name=\"$key\"> in $locale/strings.xml",
                    text.contains("""name="$key"""")
                )
            }
        }
    }

    private fun utcMillis(year: Int, month0: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(year, month0, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun findResDir(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val candidate = File(dir, "app/src/main/res")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile ?: return@repeat
        }
        error("Could not locate app/src/main/res")
    }
}
