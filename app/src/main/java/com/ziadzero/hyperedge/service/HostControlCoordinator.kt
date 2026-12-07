package com.ziadzero.hyperedge.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import com.ziadzero.hyperedge.core.health.HostDiagnosticSnapshot
import com.ziadzero.hyperedge.core.health.ModuleScopePolicy
import com.ziadzero.hyperedge.core.health.RunningTargetInfo
import com.ziadzero.hyperedge.core.ipc.HostIpcContract
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates authenticated live health probes (`PING` -> `PONG`) and rootless-first process
 * restarts across `SystemUI` and Launchers, falling back cleanly to `su` only for targets whose
 * hooks are not yet active in memory.
 */
internal object HostControlCoordinator {

    sealed class RestartOutcome {
        data class RestartedRootless(val packages: List<String>) : RestartOutcome()
        data class RestartedWithRoot(val packages: List<String>) : RestartOutcome()
        data class NeedsManualRestart(val packages: List<String>) : RestartOutcome()
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    fun queryLiveDiagnostics(
        context: Context,
        targetPackages: List<String>,
        ipcSecret: String?,
        timeoutMs: Long = 500L,
        onComplete: (Map<String, HostDiagnosticSnapshot>) -> Unit,
    ) {
        if (ipcSecret.isNullOrBlank() || targetPackages.isEmpty()) {
            mainHandler.post { onComplete(emptyMap()) }
            return
        }

        val appCtx = context.applicationContext ?: context
        val nonce = UUID.randomUUID().toString()
        val snapshots = ConcurrentHashMap<String, HostDiagnosticSnapshot>()
        val expectedSet = targetPackages.distinct().toHashSet()
        val finished = AtomicBoolean(false)

        var receiver: BroadcastReceiver? = null
        val finishNow = {
            if (finished.compareAndSet(false, true)) {
                receiver?.let { r -> runCatching { appCtx.unregisterReceiver(r) } }
                val resultCopy = LinkedHashMap<String, HostDiagnosticSnapshot>(snapshots)
                mainHandler.post { onComplete(resultCopy) }
            }
        }

        val timeoutTask = Runnable { finishNow() }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != HostIpcContract.ACTION_HOST_PONG) return
                val secret = intent.getStringExtra(HostIpcContract.EXTRA_SECRET)
                if (!HostIpcContract.constantTimeEquals(ipcSecret, secret)) return
                if (intent.getStringExtra(HostIpcContract.EXTRA_NONCE) != nonce) return

                val json = intent.getStringExtra(HostIpcContract.EXTRA_SNAPSHOT_JSON)
                val snap = HostDiagnosticSnapshot.fromJson(json) ?: return
                snapshots[snap.packageName] = snap

                if (expectedSet.all { it in snapshots.keys }) {
                    mainHandler.removeCallbacks(timeoutTask)
                    finishNow()
                }
            }
        }

        runCatching {
            appCtx.registerReceiver(receiver, IntentFilter(HostIpcContract.ACTION_HOST_PONG), Context.RECEIVER_EXPORTED)
        }.onFailure {
            mainHandler.post { onComplete(emptyMap()) }
            return
        }

        mainHandler.postDelayed(timeoutTask, timeoutMs)

        for (pkg in expectedSet) {
            sendHostCommand(
                context = appCtx,
                targetPkg = pkg,
                secret = ipcSecret,
                command = HostIpcContract.CMD_PING,
                nonce = nonce,
            )
        }
    }

    fun restartHosts(
        context: Context,
        requiredPackages: List<String>,
        runningTargets: List<RunningTargetInfo>,
        ipcSecret: String?,
        onResult: (RestartOutcome) -> Unit,
    ) {
        val targets = requiredPackages.distinct()
        if (targets.isEmpty()) {
            mainHandler.post { onResult(RestartOutcome.NeedsManualRestart(emptyList())) }
            return
        }

        val reachableByIpc = if (!ipcSecret.isNullOrBlank()) {
            targets.filter { pkg ->
                runningTargets.any { rt -> ModuleScopePolicy.matchesTargetProcess(pkg, rt.processName) }
            }
        } else {
            emptyList()
        }

        if (reachableByIpc.isEmpty()) {
            tryRootRestart(targets, alreadyAcked = emptyList(), onResult = onResult)
            return
        }

        val appCtx = context.applicationContext ?: context
        val nonce = UUID.randomUUID().toString()
        val ackedPackages = ConcurrentHashMap.newKeySet<String>()
        val reachableSet = reachableByIpc.toHashSet()
        val completedIpc = AtomicBoolean(false)

        var receiver: BroadcastReceiver? = null
        val finishIpcPhase = {
            if (completedIpc.compareAndSet(false, true)) {
                receiver?.let { r -> runCatching { appCtx.unregisterReceiver(r) } }
                val remaining = targets.filter { it !in ackedPackages }
                if (remaining.isEmpty()) {
                    mainHandler.post {
                        onResult(RestartOutcome.RestartedRootless(ackedPackages.toList()))
                    }
                } else {
                    tryRootRestart(remaining, ackedPackages.toList(), onResult)
                }
            }
        }

        val timeoutTask = Runnable { finishIpcPhase() }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != HostIpcContract.ACTION_HOST_PONG) return
                val secret = intent.getStringExtra(HostIpcContract.EXTRA_SECRET)
                if (!HostIpcContract.constantTimeEquals(ipcSecret, secret)) return
                if (intent.getStringExtra(HostIpcContract.EXTRA_NONCE) != nonce) return
                if (!intent.getBooleanExtra(HostIpcContract.EXTRA_ACK, false)) return

                val snap = HostDiagnosticSnapshot.fromJson(intent.getStringExtra(HostIpcContract.EXTRA_SNAPSHOT_JSON))
                    ?: return
                ackedPackages.add(snap.packageName)

                if (reachableSet.all { it in ackedPackages }) {
                    mainHandler.removeCallbacks(timeoutTask)
                    finishIpcPhase()
                }
            }
        }

        val regOk = runCatching {
            appCtx.registerReceiver(receiver, IntentFilter(HostIpcContract.ACTION_HOST_PONG), Context.RECEIVER_EXPORTED)
            true
        }.getOrDefault(false)

        if (!regOk) {
            tryRootRestart(targets, alreadyAcked = emptyList(), onResult = onResult)
            return
        }

        mainHandler.postDelayed(timeoutTask, 380L)
        for (pkg in reachableByIpc) {
            sendHostCommand(
                context = appCtx,
                targetPkg = pkg,
                secret = ipcSecret!!,
                command = HostIpcContract.CMD_RESTART_SELF,
                nonce = nonce,
            )
        }
    }

    private fun tryRootRestart(
        packagesToKill: List<String>,
        alreadyAcked: List<String>,
        onResult: (RestartOutcome) -> Unit,
    ) {
        Thread {
            val cmd = buildString {
                for (pkg in packagesToKill) {
                    if (pkg == ModuleScopePolicy.PKG_SYSTEMUI) {
                        append("killall com.android.systemui 2>/dev/null; ")
                    } else {
                        append("am force-stop ").append(pkg).append(" 2>/dev/null; ")
                    }
                }
                append("true")
            }
            val rootOk = runCatching {
                val proc = ProcessBuilder("su", "-c", cmd).start()
                proc.waitFor() == 0
            }.getOrDefault(false)

            val outcome = if (rootOk) {
                RestartOutcome.RestartedWithRoot((alreadyAcked + packagesToKill).distinct())
            } else {
                RestartOutcome.NeedsManualRestart(packagesToKill)
            }
            mainHandler.post { onResult(outcome) }
        }.start()
    }

    private fun sendHostCommand(
        context: Context,
        targetPkg: String,
        secret: String,
        command: String,
        nonce: String,
    ) {
        runCatching {
            val intent = Intent(HostIpcContract.ACTION_HOST_COMMAND).apply {
                setPackage(targetPkg)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra(HostIpcContract.EXTRA_SECRET, secret)
                putExtra(HostIpcContract.EXTRA_COMMAND, command)
                putExtra(HostIpcContract.EXTRA_NONCE, nonce)
                putExtra(HostIpcContract.EXTRA_REPLY_PACKAGE, context.packageName)
            }
            context.sendBroadcast(intent)
        }
    }
}
