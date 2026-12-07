package com.ziadzero.hyperedge.xposed.diagnostics

import android.os.Process
import com.ziadzero.hyperedge.core.health.ActiveHostKind
import com.ziadzero.hyperedge.core.health.DiagnosticEvent
import com.ziadzero.hyperedge.core.health.HostDiagnosticSnapshot
import com.ziadzero.hyperedge.core.health.HostGateState
import com.ziadzero.hyperedge.core.model.EdgeSide
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight, bounded runtime diagnostics recorder shared by injected hooks inside `SystemUI` and
 * Launchers. Strictly avoids allocations on touch hot paths; records lifecycle milestones, hook
 * installation success/failure counts, stub attachment state, and errors into a 30-entry ring buffer.
 */
internal object HostDiagnostics {

    private const val MAX_EVENTS = 30
    private val lock = Any()

    @Volatile private var packageName: String = ""
    @Volatile private var processName: String = ""
    @Volatile private var moduleVersionCode: Int = 0
    @Volatile private var gateState: HostGateState = HostGateState.UNKNOWN
    @Volatile private var hostKind: ActiveHostKind = ActiveHostKind.NONE

    private val hooksInstalled = AtomicInteger(0)
    private val failedHookIds = LinkedHashSet<String>()
    private val events = ArrayDeque<DiagnosticEvent>(MAX_EVENTS)

    @Volatile private var leftStubAttached: Boolean = false
    @Volatile private var rightStubAttached: Boolean = false
    @Volatile private var windowType: Int = 0
    @Volatile private var lastError: String? = null
    @Volatile private var lastErrorTimeMs: Long = 0L
    @Volatile private var foregroundPackage: String? = null

    fun initProcess(pkg: String, proc: String, versionCode: Int) {
        synchronized(lock) {
            packageName = pkg
            processName = proc
            moduleVersionCode = versionCode
            recordEventLocked("I", "Module", "Loaded vCode=$versionCode in $proc")
        }
    }

    fun setTargetPackage(pkg: String) {
        synchronized(lock) {
            packageName = pkg
        }
    }

    fun resetForHotReload() {
        synchronized(lock) {
            hooksInstalled.set(0)
            failedHookIds.clear()
            leftStubAttached = false
            rightStubAttached = false
            windowType = 0
            gateState = HostGateState.UNKNOWN
            recordEventLocked("I", "HotReload", "Re-installing hooks")
        }
    }

    fun setGateState(state: HostGateState) {
        gateState = state
        recordEvent("I", "Gate", "State -> ${state.id}")
    }

    fun setHostKind(kind: ActiveHostKind) {
        hostKind = kind
        recordEvent("I", "Host", "Kind -> ${kind.id}")
    }

    fun recordHookSuccess(hookId: String) {
        hooksInstalled.incrementAndGet()
        synchronized(lock) {
            failedHookIds.remove(hookId)
        }
    }

    fun recordHookFailure(hookId: String, reason: String) {
        synchronized(lock) {
            failedHookIds.add(hookId)
            val msg = "$hookId: $reason"
            lastError = msg
            lastErrorTimeMs = System.currentTimeMillis()
            recordEventLocked("E", "Hook", msg)
        }
    }

    fun setStubAttachment(side: EdgeSide, attached: Boolean, winType: Int = 0) {
        synchronized(lock) {
            when (side) {
                EdgeSide.LEFT -> leftStubAttached = attached
                EdgeSide.RIGHT -> rightStubAttached = attached
            }
            if (attached && winType > 0) {
                windowType = winType
            } else if (!leftStubAttached && !rightStubAttached) {
                windowType = 0
            }
            recordEventLocked("I", "Stub", "$side attached=$attached type=$winType")
        }
    }

    fun clearStubAttachments() {
        synchronized(lock) {
            leftStubAttached = false
            rightStubAttached = false
            windowType = 0
        }
    }

    fun setForegroundPackage(pkg: String?) {
        foregroundPackage = pkg
    }

    fun recordEvent(level: String, tag: String, message: String) {
        synchronized(lock) {
            recordEventLocked(level, tag, message)
        }
    }

    fun recordError(tag: String, message: String, t: Throwable? = null) {
        val detail = buildString {
            append(message)
            val errMsg = t?.let { "${it.javaClass.simpleName}: ${it.message.orEmpty()}" }
            if (!errMsg.isNullOrBlank()) {
                append(" (").append(errMsg).append(')')
            }
        }
        synchronized(lock) {
            lastError = detail
            lastErrorTimeMs = System.currentTimeMillis()
            recordEventLocked("E", tag, detail)
        }
    }

    fun snapshot(): HostDiagnosticSnapshot = synchronized(lock) {
        val pkg = packageName.ifBlank { processName.substringBefore(':') }
        HostDiagnosticSnapshot(
            packageName = pkg,
            processName = processName.ifBlank { pkg },
            pid = Process.myPid(),
            moduleVersionCode = moduleVersionCode,
            gateState = gateState,
            hostKind = hostKind,
            hooksInstalledCount = hooksInstalled.get(),
            failedHookIds = failedHookIds.toList(),
            leftStubAttached = leftStubAttached,
            rightStubAttached = rightStubAttached,
            windowType = windowType,
            lastError = lastError,
            lastErrorTimeMs = lastErrorTimeMs,
            foregroundPackage = foregroundPackage,
            recentEvents = events.toList(),
        )
    }

    private fun recordEventLocked(level: String, tag: String, message: String) {
        if (events.size >= MAX_EVENTS) {
            events.removeFirst()
        }
        events.addLast(
            DiagnosticEvent(
                timestampMs = System.currentTimeMillis(),
                level = level,
                tag = tag,
                message = message.take(240),
            )
        )
    }
}
