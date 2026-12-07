package com.ziadzero.hyperedge.service

import android.os.Bundle
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.health.RunningTargetInfo
import com.ziadzero.hyperedge.core.health.TargetRuntimeState
import com.ziadzero.hyperedge.core.ipc.HostIpcContract
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Process-scoped coordinator wrapping `XposedServiceHelper` and `XposedService` (API 102):
 * manages RemotePreferences config sync, per-install 256-bit IPC secret provisioning,
 * live scope inspection/requests, running target enumeration, and Hot Reload orchestration.
 */
internal object XposedServiceController {

    interface Listener {
        fun onServiceBound(service: XposedService)
        fun onServiceDied()
    }

    private val registered = AtomicBoolean(false)
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<Listener>()

    @Volatile private var currentService: XposedService? = null
    @Volatile private var cachedSecret: String? = null

    val isConnected: Boolean
        get() = currentService != null

    val frameworkInfoLabel: String?
        get() = currentService?.let { "${it.frameworkName} · API ${it.apiVersion}" }

    val frameworkName: String?
        get() = currentService?.frameworkName

    val apiVersion: Int
        get() = currentService?.apiVersion ?: 0

    val ipcSecret: String?
        get() = cachedSecret ?: ensureIpcSecret(currentService)

    fun registerListener(listener: Listener) {
        listeners.add(listener)
        if (registered.compareAndSet(false, true)) {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    currentService = service
                    ensureIpcSecret(service)
                    listeners.forEach { it.onServiceBound(service) }
                }

                override fun onServiceDied(service: XposedService) {
                    currentService = null
                    listeners.forEach { it.onServiceDied() }
                }
            })
        } else {
            currentService?.let { listener.onServiceBound(it) }
        }
    }

    fun unregisterListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun readRemoteConfigJson(): String? = runCatching {
        currentService?.getRemotePreferences(EdgePrefs.PREFS_NAME)
            ?.getString(EdgePrefs.KEY_CONFIG_JSON, null)
    }.getOrNull()

    fun writeRemoteConfigJson(json: String) {
        runCatching {
            currentService?.getRemotePreferences(EdgePrefs.PREFS_NAME)
                ?.edit()
                ?.putString(EdgePrefs.KEY_CONFIG_JSON, json)
                ?.apply()
        }
    }

    fun getGrantedScopes(): List<String> = runCatching {
        currentService?.scope?.toList()
    }.getOrNull() ?: emptyList()

    fun getRunningTargets(): List<RunningTargetInfo> = runCatching {
        currentService?.runningTargets?.map { target ->
            RunningTargetInfo(
                processName = target.processName,
                pid = target.pid,
                uid = target.uid,
                state = mapTargetState(target.state),
                loadedVersionCode = target.loadedVersionCode,
            )
        }
    }.getOrNull() ?: emptyList()

    fun requestMissingScopes(
        packages: List<String>,
        onResult: (approved: List<String>, error: String?) -> Unit,
    ) {
        val service = currentService
        if (service == null || packages.isEmpty()) {
            onResult(emptyList(), "XposedService unavailable")
            return
        }
        runCatching {
            service.requestScope(
                packages,
                object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: MutableList<String>) {
                        onResult(approved.toList(), null)
                    }

                    override fun onScopeRequestFailed(message: String) {
                        onResult(emptyList(), message)
                    }
                },
            )
        }.onFailure { err ->
            onResult(emptyList(), err.message ?: err.javaClass.simpleName)
        }
    }

    fun hotReloadRunningTargets(
        onComplete: (succeeded: Int, failed: Int, message: String?) -> Unit,
    ) {
        val service = currentService
        val targets = runCatching { service?.runningTargets }.getOrNull().orEmpty()
        if (service == null || targets.isEmpty()) {
            onComplete(0, 0, null)
            return
        }

        val total = targets.size
        val remaining = AtomicInteger(total)
        val okCount = AtomicInteger(0)
        val failCount = AtomicInteger(0)
        val firstMessage = java.util.concurrent.atomic.AtomicReference<String?>(null)

        for (target in targets) {
            runCatching {
                service.hotReloadModule(
                    target,
                    Bundle.EMPTY,
                    object : XposedService.HotReloadCallback {
                        override fun onHotReloadResult(
                            t: HookedTarget,
                            result: HotReloadResult,
                        ) {
                            when (result.status()) {
                                HotReloadResult.Status.SUCCEEDED -> okCount.incrementAndGet()
                                else -> {
                                    failCount.incrementAndGet()
                                    val rawMsg: String? = result.message()
                                    val msg = rawMsg?.takeIf { it.isNotBlank() } ?: result.status().name
                                    firstMessage.compareAndSet(null, "${t.processName}: $msg")
                                }
                            }
                            if (remaining.decrementAndGet() == 0) {
                                onComplete(okCount.get(), failCount.get(), firstMessage.get())
                            }
                        }
                    },
                )
            }.onFailure { err ->
                failCount.incrementAndGet()
                firstMessage.compareAndSet(null, err.message ?: err.javaClass.simpleName)
                if (remaining.decrementAndGet() == 0) {
                    onComplete(okCount.get(), failCount.get(), firstMessage.get())
                }
            }
        }
    }

    private fun ensureIpcSecret(service: XposedService?): String? {
        if (service == null) return null
        return runCatching {
            val prefs = service.getRemotePreferences(HostIpcContract.CONTROL_PREFS_NAME)
            val existing = prefs.getString(HostIpcContract.KEY_IPC_SECRET, null)
            if (!existing.isNullOrBlank()) {
                cachedSecret = existing
                return@runCatching existing
            }
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            val generated = bytes.joinToString("") { "%02x".format(it) }
            prefs.edit().putString(HostIpcContract.KEY_IPC_SECRET, generated).apply()
            cachedSecret = generated
            generated
        }.getOrNull()
    }

    private fun mapTargetState(state: HookedTarget.State): TargetRuntimeState = when (state) {
        HookedTarget.State.UP_TO_DATE -> TargetRuntimeState.UP_TO_DATE
        HookedTarget.State.STALE -> TargetRuntimeState.STALE
        HookedTarget.State.RELOADING -> TargetRuntimeState.RELOADING
        HookedTarget.State.FAILED -> TargetRuntimeState.FAILED
    }
}
