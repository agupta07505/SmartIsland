/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import com.agupta07505.smartisland.BuildConfig
import com.agupta07505.smartisland.shizuku.ISmartIslandPrivilegedService
import com.agupta07505.smartisland.shizuku.ShizukuUserService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

internal class ShizukuUnavailableException(message: String) : IllegalStateException(message)

internal class ShizukuPermissionException(message: String) : SecurityException(message)

internal interface ShizukuBinderBackend {
    fun isBinderAvailable(): Boolean
    fun hasPermission(): Boolean
    fun requestPermission(requestCode: Int)
    suspend fun bindService(context: Context): ISmartIslandPrivilegedService?
    fun unbindService(context: Context, service: ISmartIslandPrivilegedService?)
}

internal class AndroidShizukuBinderBackend : ShizukuBinderBackend {
    private val connectionLock = Any()
    private var activeConnection: ServiceConnection? = null
    private var activeArgs: Shizuku.UserServiceArgs? = null
    private var activeService: ISmartIslandPrivilegedService? = null
    private var deathListenerRegistered = false

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        clearCachedConnection()
    }

    override fun isBinderAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    override fun hasPermission(): Boolean {
        if (!isBinderAvailable()) return false
        return try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    override fun requestPermission(requestCode: Int) {
        if (!isBinderAvailable()) return
        try {
            Shizuku.requestPermission(requestCode)
        } catch (t: Throwable) {
            AppLogRecorder.e(TAG, "Shizuku permission request failed", t)
        }
    }

    override suspend fun bindService(context: Context): ISmartIslandPrivilegedService? {
        ensureDeathListener()
        synchronized(connectionLock) {
            val cached = activeService
            if (cached != null && isAlive(cached)) return cached
            activeService = null
        }

        val deferred = CompletableDeferred<ISmartIslandPrivilegedService?>()
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.applicationContext, ShizukuUserService::class.java)
        )
            .daemon(false)
            .processNameSuffix("shizuku_service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val iface = service?.let { ISmartIslandPrivilegedService.Stub.asInterface(it) }
                synchronized(connectionLock) {
                    activeService = iface
                }
                if (!deferred.isCompleted) deferred.complete(iface)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                synchronized(connectionLock) {
                    activeService = null
                }
                if (!deferred.isCompleted) deferred.complete(null)
            }

            override fun onBindingDied(name: ComponentName?) {
                synchronized(connectionLock) {
                    activeService = null
                    activeConnection = null
                }
                if (!deferred.isCompleted) deferred.complete(null)
            }

            override fun onNullBinding(name: ComponentName?) {
                synchronized(connectionLock) {
                    activeService = null
                    activeConnection = null
                }
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }

        synchronized(connectionLock) {
            activeConnection = connection
            activeArgs = args
        }

        return try {
            Shizuku.bindUserService(args, connection)
            val bound = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
            if (bound == null) {
                unbindQuietly(args, connection)
            }
            bound
        } catch (_: Throwable) {
            unbindQuietly(args, connection)
            null
        }
    }

    override fun unbindService(context: Context, service: ISmartIslandPrivilegedService?) {
        val connToUnbind: ServiceConnection?
        val argsToUnbind: Shizuku.UserServiceArgs?
        synchronized(connectionLock) {
            if (service != null && activeService !== service && activeService != null) return
            activeService = null
            connToUnbind = activeConnection
            argsToUnbind = activeArgs
            activeConnection = null
            activeArgs = null
        }
        if (connToUnbind != null && argsToUnbind != null) {
            unbindQuietly(argsToUnbind, connToUnbind)
        }
    }

    private fun clearCachedConnection() {
        synchronized(connectionLock) {
            activeService = null
            activeConnection = null
            activeArgs = null
        }
    }

    private fun ensureDeathListener() {
        synchronized(connectionLock) {
            if (deathListenerRegistered) return
            deathListenerRegistered = runCatching {
                Shizuku.addBinderDeadListener(binderDeadListener)
                true
            }.getOrDefault(false)
        }
    }

    private fun isAlive(service: ISmartIslandPrivilegedService): Boolean = try {
        service.asBinder().pingBinder() && service.ping()
    } catch (_: Throwable) {
        false
    }

    private fun unbindQuietly(args: Shizuku.UserServiceArgs, connection: ServiceConnection) {
        runCatching { Shizuku.unbindUserService(args, connection, true) }
    }

    private companion object {
        const val TAG = "ShizukuBinderBackend"
        const val BIND_TIMEOUT_MS = 5_000L
    }
}

/**
 * Manages UserService connection lifecycle, graceful permission/binder gating, and single-retry
 * recovery when Shizuku's UserService binder dies mid-call.
 */
internal class ShizukuUserServiceClient(
    private val backend: ShizukuBinderBackend = AndroidShizukuBinderBackend()
) {
    private val callMutex = Mutex()

    fun isBinderAvailable(): Boolean = backend.isBinderAvailable()

    fun hasPermission(): Boolean = backend.hasPermission()

    fun requestPermission(requestCode: Int = 1001) = backend.requestPermission(requestCode)

    suspend fun <T> withService(
        context: Context?,
        block: (ISmartIslandPrivilegedService) -> T
    ): Result<T> {
        val ctx = context?.applicationContext
            ?: return Result.failure(ShizukuUnavailableException("Application context is not initialized."))
        if (!backend.isBinderAvailable()) {
            return Result.failure(ShizukuUnavailableException("Shizuku service binder is offline."))
        }
        if (!backend.hasPermission()) {
            return Result.failure(ShizukuPermissionException("Shizuku permission is not granted."))
        }

        return callMutex.withLock {
            attemptOnce(ctx, block) ?: retryAfterRebind(ctx, block)
        }
    }

    fun <T> withServiceBlocking(
        context: Context?,
        block: (ISmartIslandPrivilegedService) -> T
    ): Result<T> {
        // Binding callbacks arrive on the main looper; refusing blocking waits on main prevents deadlocks.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return Result.failure(IllegalStateException("Cannot execute blocking Shizuku call on main thread."))
        }
        return runBlocking { withService(context, block) }
    }

    private suspend fun <T> attemptOnce(
        context: Context,
        block: (ISmartIslandPrivilegedService) -> T
    ): Result<T>? {
        val service = backend.bindService(context)
            ?: return Result.failure(ShizukuUnavailableException("Unable to bind Shizuku UserService."))
        return try {
            Result.success(block(service))
        } catch (dead: DeadObjectException) {
            backend.unbindService(context, service)
            null
        } catch (remote: RemoteException) {
            backend.unbindService(context, service)
            Result.failure(remote)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun <T> retryAfterRebind(
        context: Context,
        block: (ISmartIslandPrivilegedService) -> T
    ): Result<T> {
        if (!backend.isBinderAvailable() || !backend.hasPermission()) {
            return Result.failure(DeadObjectException("Shizuku UserService binder died mid-call."))
        }
        val rebound = backend.bindService(context)
            ?: return Result.failure(DeadObjectException("Shizuku UserService could not rebind after binder death."))
        return try {
            Result.success(block(rebound))
        } catch (dead: DeadObjectException) {
            backend.unbindService(context, rebound)
            Result.failure(dead)
        } catch (remote: RemoteException) {
            backend.unbindService(context, rebound)
            Result.failure(remote)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
