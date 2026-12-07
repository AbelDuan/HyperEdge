package com.ziadzero.hyperedge.xposed.host

import android.app.ActivityManager
import android.content.Context
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import com.ziadzero.hyperedge.core.health.ModuleScopePolicy
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.Reflect
import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import java.lang.reflect.Proxy

/**
 * Event-driven foreground app tracker shared by both gesture hosts (`LauncherGestureStubHook`
 * and `SystemUiGestureStubHost`).
 *
 * Zero polling: attaches an `ITaskStackListener` Binder proxy to `ActivityTaskManager` only while
 * at least one Per-App rule is configured, resolves task changes on a background `HandlerThread`
 * with a 40ms debounce, ignores `com.android.systemui` transient shades/overlays, and exposes an
 * O(1) `@Volatile` [currentPackage] for the touch thread.
 */
internal object ForegroundAppTracker {

    private const val TASK_STACK_DESCRIPTOR = "android.app.ITaskStackListener"
    private const val TASK_STACK_STUB = "android.app.ITaskStackListener\$Stub"
    private const val DEBOUNCE_MS = 40L

    private val lock = Any()

    @Volatile
    var currentPackage: String? = null
        private set

    private var active = false
    private var appContextRef: Context? = null
    private var callbackRef: ((String?) -> Unit)? = null
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var listenerProxy: Any? = null
    private var refreshRunnable: Runnable? = null

    fun syncEnabled(
        context: Context,
        enabled: Boolean,
        onChanged: (String?) -> Unit,
    ) {
        if (enabled) {
            start(context, onChanged)
        } else {
            stop()
        }
    }

    fun start(
        context: Context,
        onChanged: (String?) -> Unit,
    ) {
        val appCtx = context.applicationContext ?: context
        synchronized(lock) {
            callbackRef = onChanged
            appContextRef = appCtx
            if (active) return
            active = true

            val thread = HandlerThread("HyperEdge-FgTracker", Process.THREAD_PRIORITY_BACKGROUND).apply {
                start()
            }
            val handler = Handler(thread.looper)
            val task = Runnable { pollForegroundPackageLocked(appCtx) }

            workerThread = thread
            workerHandler = handler
            refreshRunnable = task

            val registered = registerTaskStackListenerLocked(handler, task)
            HostDiagnostics.recordEvent(
                "I",
                "FgTracker",
                if (registered) "ITaskStackListener active" else "ITaskStackListener unavailable",
            )
            handler.post(task)
        }
    }

    fun stop() {
        val proxyToUnregister: Any?
        val threadToQuit: HandlerThread?
        val handlerToClear: Handler?
        val runnableToRemove: Runnable?

        synchronized(lock) {
            if (!active) {
                currentPackage = null
                HostDiagnostics.setForegroundPackage(null)
                callbackRef = null
                appContextRef = null
                return
            }
            active = false
            proxyToUnregister = listenerProxy
            threadToQuit = workerThread
            handlerToClear = workerHandler
            runnableToRemove = refreshRunnable

            listenerProxy = null
            workerThread = null
            workerHandler = null
            refreshRunnable = null
            callbackRef = null
            appContextRef = null
            currentPackage = null
            HostDiagnostics.setForegroundPackage(null)
        }

        if (handlerToClear != null && runnableToRemove != null) {
            handlerToClear.removeCallbacks(runnableToRemove)
        }
        if (proxyToUnregister != null) {
            unregisterTaskStackListener(proxyToUnregister)
        }
        threadToQuit?.quitSafely()
    }

    private fun registerTaskStackListenerLocked(
        handler: Handler,
        refreshTask: Runnable,
    ): Boolean {
        return runCatching {
            val atmCls = Reflect.findClass("android.app.ActivityTaskManager", null) ?: return false
            val atmService = Reflect.callStaticMethod(atmCls, "getService") ?: return false
            val listenerCls = Reflect.findClass(TASK_STACK_DESCRIPTOR, null) ?: return false
            val stubCls = Reflect.findClass(TASK_STACK_STUB, null)

            val txIds = resolveWatchedTransactions(stubCls)
            val binder = object : Binder() {
                override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                    if (code in txIds) {
                        data.enforceInterface(TASK_STACK_DESCRIPTOR)
                        if ((flags and IBinder.FLAG_ONEWAY) == 0) {
                            reply?.writeNoException()
                        }
                        if (active) {
                            handler.removeCallbacks(refreshTask)
                            handler.postDelayed(refreshTask, DEBOUNCE_MS)
                        }
                        return true
                    }
                    return super.onTransact(code, data, reply, flags)
                }
            }

            val proxy = Proxy.newProxyInstance(
                listenerCls.classLoader,
                arrayOf(listenerCls),
            ) { _, method, _ ->
                if (method.name == "asBinder") binder else null
            }

            Reflect.callMethod(atmService, "registerTaskStackListener", proxy)
            listenerProxy = proxy
            true
        }.onFailure { err ->
            EdgeLog.e("Failed to register ITaskStackListener", err)
        }.getOrDefault(false)
    }

    private fun unregisterTaskStackListener(proxy: Any) {
        runCatching {
            val atmCls = Reflect.findClass("android.app.ActivityTaskManager", null) ?: return
            val atmService = Reflect.callStaticMethod(atmCls, "getService") ?: return
            Reflect.callMethod(atmService, "unregisterTaskStackListener", proxy)
        }
    }

    private fun resolveWatchedTransactions(stubCls: Class<*>?): Set<Int> {
        val defaults = HashSet<Int>()
        if (stubCls == null) return defaults
        val fieldNames = listOf(
            "TRANSACTION_onTaskStackChanged",
            "TRANSACTION_onTaskMovedToFront",
            "TRANSACTION_onTaskFocusChanged",
        )
        for (name in fieldNames) {
            val code = runCatching {
                val field = stubCls.getDeclaredField(name).apply { isAccessible = true }
                field.getInt(null)
            }.getOrNull()
            if (code != null && code > 0) {
                defaults.add(code)
            }
        }
        return defaults
    }

    private fun pollForegroundPackageLocked(context: Context) {
        if (!active) return
        val detected = queryTopNonSystemUiPackage(context) ?: return
        val cb: ((String?) -> Unit)?
        synchronized(lock) {
            if (!active || detected == currentPackage) return
            currentPackage = detected
            HostDiagnostics.setForegroundPackage(detected)
            cb = callbackRef
        }
        cb?.invoke(detected)
    }

    @Suppress("DEPRECATION")
    private fun queryTopNonSystemUiPackage(context: Context): String? {
        val atmTasks = runCatching {
            val atmCls = Reflect.findClass("android.app.ActivityTaskManager", null) ?: return@runCatching null
            val atmService = Reflect.callStaticMethod(atmCls, "getService") ?: return@runCatching null
            @Suppress("UNCHECKED_CAST")
            Reflect.callMethod(atmService, "getTasks", 6) as? List<ActivityManager.RunningTaskInfo>
        }.getOrNull()

        val tasks = atmTasks ?: runCatching {
            val am = context.getSystemService(ActivityManager::class.java) ?: return@runCatching null
            am.getRunningTasks(6)
        }.getOrNull() ?: return null

        for (info in tasks) {
            val pkg = info.topActivity?.packageName?.trim()
            if (!pkg.isNullOrEmpty() && pkg != ModuleScopePolicy.PKG_SYSTEMUI) {
                return pkg
            }
        }
        return null
    }
}
