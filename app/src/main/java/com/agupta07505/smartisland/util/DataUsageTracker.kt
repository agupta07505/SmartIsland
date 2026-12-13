/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.RemoteException
import android.provider.Settings
import com.agupta07505.smartisland.data.AppShortcutProvider
import com.agupta07505.smartisland.model.DailyUsage
import com.agupta07505.smartisland.model.DataUsageReading
import com.agupta07505.smartisland.model.NetUsage
import com.agupta07505.smartisland.model.TrafficBaselineSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.TimeZone

internal data class SystemTrafficTotals(
    val totalBytes: Long,
    val mobileBytes: Long,
    val bootCount: Int
)

internal interface DataUsageEnvironment {
    fun nowMs(): Long = System.currentTimeMillis()
    fun timeZone(): TimeZone = TimeZone.getDefault()
    fun hasUsageAccess(): Boolean
    fun queryNetworkStatsToday(dayStartMs: Long, nowMs: Long): Pair<Long, Long>?
    fun readTrafficTotals(): SystemTrafficTotals
    fun loadSnapshot(): TrafficBaselineSnapshot
    fun saveSnapshot(snapshot: TrafficBaselineSnapshot)
}

internal class AndroidDataUsageEnvironment(context: Context) : DataUsageEnvironment {
    private val appContext = context.applicationContext
    private val store = NetUsageStore(appContext)

    override fun hasUsageAccess(): Boolean = AppShortcutProvider.hasUsageAccess(appContext)

    @Suppress("DEPRECATION")
    override fun queryNetworkStatsToday(dayStartMs: Long, nowMs: Long): Pair<Long, Long>? {
        if (nowMs <= dayStartMs) return 0L to 0L
        val statsManager = appContext.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
            ?: return null
        return try {
            val wifiBucket = statsManager.querySummaryForDevice(
                ConnectivityManager.TYPE_WIFI,
                null,
                dayStartMs,
                nowMs
            )
            val mobileBucket = statsManager.querySummaryForDevice(
                ConnectivityManager.TYPE_MOBILE,
                null,
                dayStartMs,
                nowMs
            )
            val wifiBytes = (wifiBucket?.rxBytes ?: 0L).coerceAtLeast(0L) +
                (wifiBucket?.txBytes ?: 0L).coerceAtLeast(0L)
            val mobileBytes = (mobileBucket?.rxBytes ?: 0L).coerceAtLeast(0L) +
                (mobileBucket?.txBytes ?: 0L).coerceAtLeast(0L)
            wifiBytes to mobileBytes
        } catch (_: SecurityException) {
            null
        } catch (_: RemoteException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    override fun readTrafficTotals(): SystemTrafficTotals {
        val totalRx = TrafficStats.getTotalRxBytes()
        val totalTx = TrafficStats.getTotalTxBytes()
        val totalBytes = if (
            totalRx == TrafficStats.UNSUPPORTED.toLong() ||
            totalTx == TrafficStats.UNSUPPORTED.toLong() ||
            totalRx < 0L || totalTx < 0L
        ) {
            -1L
        } else {
            totalRx + totalTx
        }

        val mobileRx = TrafficStats.getMobileRxBytes()
        val mobileTx = TrafficStats.getMobileTxBytes()
        val mobileBytes = if (
            mobileRx == TrafficStats.UNSUPPORTED.toLong() ||
            mobileTx == TrafficStats.UNSUPPORTED.toLong() ||
            mobileRx < 0L || mobileTx < 0L
        ) {
            -1L
        } else {
            mobileRx + mobileTx
        }

        val bootCount = quietly(-1) {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }
        return SystemTrafficTotals(
            totalBytes = totalBytes,
            mobileBytes = mobileBytes,
            bootCount = bootCount
        )
    }

    override fun loadSnapshot(): TrafficBaselineSnapshot = store.loadSnapshot()

    override fun saveSnapshot(snapshot: TrafficBaselineSnapshot) {
        store.saveSnapshot(snapshot)
    }
}

/**
 * Shared process-level daily usage state observed by the net-speed idle widget composable.
 * Accounting happens exclusively inside service-owned [DataUsageTracker] (or single-shot IO reads
 * when previewing without the overlay service running).
 */
internal object DataUsageState {
    private val _reading = MutableStateFlow(DataUsageReading())
    val reading: StateFlow<DataUsageReading> = _reading.asStateFlow()

    private val lock = Any()
    private var refreshListener: (() -> Boolean)? = null
    private val previewScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun setRefreshListener(listener: (() -> Boolean)?) {
        synchronized(lock) {
            refreshListener = listener
        }
    }

    fun update(reading: DataUsageReading) {
        _reading.value = reading
    }

    fun requestRefresh(context: Context) {
        val listener = synchronized(lock) { refreshListener }
        if (listener != null && listener.invoke()) {
            return
        }
        val appContext = context.applicationContext
        previewScope.launch {
            val env = AndroidDataUsageEnvironment(appContext)
            _reading.value = DataUsageTracker.sampleOnce(env)
        }
    }
}

/**
 * Service-owned daily data usage counter.
 *
 * - With Usage Access (`PACKAGE_USAGE_STATS`), queries `NetworkStatsManager.querySummaryForDevice`
 *   for today's local-midnight-to-now Wi-Fi and Mobile buckets so screen-off downloads and overlay
 *   card sessions are exact (`isApproximate = false`).
 * - Without Usage Access, persists the accumulated daily totals alongside the last kernel
 *   `TrafficStats` snapshot and `BOOT_COUNT` in [NetUsageStore], applies deltas on service start,
 *   periodic interactive ticks, screen-off flush, screen-on resume, and reboots, and marks the
 *   reading approximate (`isApproximate = true`).
 * - Never performs I/O on the main thread and never polls while the screen is off.
 */
internal class DataUsageTracker(
    private val scope: CoroutineScope,
    private val env: DataUsageEnvironment,
    private val enabledProvider: () -> Boolean,
    private val interactiveProvider: () -> Boolean = { true },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val publishState: (DataUsageReading) -> Unit = { DataUsageState.update(it) },
    private val registerGlobalListener: Boolean = true,
    private val refreshIntervalMs: Long = REFRESH_INTERVAL_MS
) {
    private val sampleMutex = Mutex()
    private var tickerJob: Job? = null
    @Volatile
    private var running = false

    fun start() {
        running = true
        if (registerGlobalListener) {
            DataUsageState.setRefreshListener {
                if (running && enabledProvider()) {
                    launchSample()
                    true
                } else {
                    false
                }
            }
        }
        syncLoopState(sampleImmediately = enabledProvider())
    }

    fun onSettingsChanged() {
        if (!running) return
        syncLoopState(sampleImmediately = enabledProvider())
    }

    fun onScreenOn() {
        if (!running || !enabledProvider()) return
        launchSample()
        startTicker()
    }

    fun onScreenOff() {
        stopTicker()
        if (!running || !enabledProvider()) return
        launchSample()
    }

    fun stop() {
        running = false
        if (registerGlobalListener) {
            DataUsageState.setRefreshListener(null)
        }
        stopTicker()
        if (enabledProvider()) {
            val targetScope = if (scope.isActive) scope else CoroutineScope(SupervisorJob() + ioDispatcher)
            targetScope.launch(ioDispatcher) {
                sampleAndPublish()
            }
        }
    }

    suspend fun sampleAndPublish(): DataUsageReading = withContext(ioDispatcher) {
        sampleMutex.withLock {
            val next = sampleOnce(env)
            publishState(next)
            next
        }
    }

    private fun syncLoopState(sampleImmediately: Boolean) {
        if (!enabledProvider()) {
            stopTicker()
            return
        }
        if (sampleImmediately) {
            launchSample()
        }
        if (interactiveProvider()) {
            startTicker()
        } else {
            stopTicker()
        }
    }

    private fun launchSample() {
        if (!scope.isActive) return
        scope.launch(ioDispatcher) {
            sampleAndPublish()
        }
    }

    private fun startTicker() {
        if (!running || !enabledProvider() || !interactiveProvider()) return
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch(ioDispatcher) {
            while (isActive && running && enabledProvider() && interactiveProvider()) {
                delay(refreshIntervalMs)
                if (running && enabledProvider() && interactiveProvider()) {
                    sampleAndPublish()
                }
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    companion object {
        const val REFRESH_INTERVAL_MS = 10_000L

        fun sampleOnce(env: DataUsageEnvironment): DataUsageReading {
            val nowMs = env.nowMs()
            val tz = env.timeZone()
            val todayKey = NetUsage.dayKeyAt(nowMs, tz)
            val dayStartMs = NetUsage.startOfDayMillis(nowMs, tz)
            val previous = env.loadSnapshot()
            val totals = env.readTrafficTotals()
            val stepped = NetUsage.stepTrafficFallback(
                previous = previous,
                todayKey = todayKey,
                bootCount = totals.bootCount,
                currentTotalBytes = totals.totalBytes,
                currentMobileBytes = totals.mobileBytes
            )

            if (env.hasUsageAccess()) {
                val stats = env.queryNetworkStatsToday(dayStartMs, nowMs)
                if (stats != null) {
                    val exactUsage = DailyUsage(
                        dayKey = todayKey,
                        wifiBytes = stats.first,
                        mobileBytes = stats.second
                    )
                    env.saveSnapshot(stepped.copy(usage = exactUsage))
                    return DataUsageReading(usage = exactUsage, isApproximate = false)
                }
            }

            env.saveSnapshot(stepped)
            return DataUsageReading(usage = stepped.usage, isApproximate = true)
        }
    }
}
