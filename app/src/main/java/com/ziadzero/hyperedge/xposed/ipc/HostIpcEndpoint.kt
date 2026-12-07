package com.ziadzero.hyperedge.xposed.ipc

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.core.ipc.HostIpcContract
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import io.github.libxposed.api.XposedInterface

/**
 * Authenticated control-plane endpoint inside injected host processes (`com.android.systemui`,
 * `com.miui.home`, `com.mi.android.globallauncher`).
 *
 * Reads the unguessable per-install [HostIpcContract.KEY_IPC_SECRET] from the dedicated
 * [HostIpcContract.CONTROL_PREFS_NAME] RemotePreferences file and handles verified `PING` (returning
 * a live [HostDiagnostics.snapshot]) and `RESTART_SELF` (rootless `Process.killProcess`) commands.
 */
internal object HostIpcEndpoint {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var controlPrefs: SharedPreferences? = null
    @Volatile private var cachedSecret: String? = null
    @Volatile private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    @Volatile private var commandReceiver: BroadcastReceiver? = null
    @Volatile private var registeredAppContext: Context? = null

    fun attach(iface: XposedInterface) {
        detachPrefsOnly()
        val prefs = runCatching { iface.getRemotePreferences(HostIpcContract.CONTROL_PREFS_NAME) }
            .onFailure { EdgeLog.e("Failed to obtain control RemotePreferences", it) }
            .getOrNull()
        controlPrefs = prefs
        if (prefs != null) {
            cachedSecret = runCatching { prefs.getString(HostIpcContract.KEY_IPC_SECRET, null) }.getOrNull()
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                if (key == null || key == HostIpcContract.KEY_IPC_SECRET) {
                    cachedSecret = runCatching { sp.getString(HostIpcContract.KEY_IPC_SECRET, null) }.getOrNull()
                }
            }
            prefListener = listener
            runCatching { prefs.registerOnSharedPreferenceChangeListener(listener) }
        }
    }

    fun register(context: Context, packageName: String) {
        if (commandReceiver != null) return
        val appCtx = context.applicationContext ?: context
        registeredAppContext = appCtx
        val filter = IntentFilter(HostIpcContract.ACTION_HOST_COMMAND)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != HostIpcContract.ACTION_HOST_COMMAND) return
                handleCommandIntent(appCtx, packageName, intent)
            }
        }
        runCatching {
            appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            commandReceiver = receiver
            HostDiagnostics.recordEvent("I", "IPC", "Control endpoint ready in $packageName")
        }.onFailure { err ->
            EdgeLog.e("Failed to register HostIpcEndpoint in $packageName", err)
        }
    }

    fun unregister(context: Context?) {
        val receiver = commandReceiver ?: return
        val ctx = context?.applicationContext ?: context ?: registeredAppContext
        if (ctx != null) {
            runCatching { ctx.unregisterReceiver(receiver) }
        }
        commandReceiver = null
        registeredAppContext = null
    }

    fun detach() {
        detachPrefsOnly()
        cachedSecret = null
    }

    private fun detachPrefsOnly() {
        val listener = prefListener
        if (listener != null) {
            runCatching { controlPrefs?.unregisterOnSharedPreferenceChangeListener(listener) }
            prefListener = null
        }
        controlPrefs = null
    }

    private fun handleCommandIntent(appCtx: Context, hostPkg: String, intent: Intent) {
        val trusted = cachedSecret
            ?: runCatching { controlPrefs?.getString(HostIpcContract.KEY_IPC_SECRET, null) }.getOrNull()
        val provided = intent.getStringExtra(HostIpcContract.EXTRA_SECRET)
        if (!HostIpcContract.constantTimeEquals(trusted, provided)) {
            return
        }

        val cmd = intent.getStringExtra(HostIpcContract.EXTRA_COMMAND) ?: return
        val nonce = intent.getStringExtra(HostIpcContract.EXTRA_NONCE)
        val replyPkg = intent.getStringExtra(HostIpcContract.EXTRA_REPLY_PACKAGE)
        val safeReplyPkg = if (replyPkg == EdgePrefs.MODULE_PACKAGE) replyPkg else EdgePrefs.MODULE_PACKAGE

        when (cmd) {
            HostIpcContract.CMD_PING -> {
                sendPong(
                    appCtx = appCtx,
                    secret = trusted!!,
                    nonce = nonce,
                    replyPkg = safeReplyPkg,
                    ack = true,
                )
            }

            HostIpcContract.CMD_RESTART_SELF -> {
                HostDiagnostics.recordEvent("I", "IPC", "Executing rootless restart in $hostPkg")
                sendPong(
                    appCtx = appCtx,
                    secret = trusted!!,
                    nonce = nonce,
                    replyPkg = safeReplyPkg,
                    ack = true,
                )
                mainHandler.postDelayed({
                    Process.killProcess(Process.myPid())
                }, 120L)
            }
        }
    }

    private fun sendPong(
        appCtx: Context,
        secret: String,
        nonce: String?,
        replyPkg: String,
        ack: Boolean,
    ) {
        runCatching {
            val pong = Intent(HostIpcContract.ACTION_HOST_PONG).apply {
                setPackage(replyPkg)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra(HostIpcContract.EXTRA_SECRET, secret)
                if (!nonce.isNullOrBlank()) {
                    putExtra(HostIpcContract.EXTRA_NONCE, nonce)
                }
                putExtra(HostIpcContract.EXTRA_ACK, ack)
                putExtra(HostIpcContract.EXTRA_SNAPSHOT_JSON, HostDiagnostics.snapshot().toJson())
            }
            appCtx.sendBroadcast(pong)
        }.onFailure { err ->
            EdgeLog.e("Failed to send pong to $replyPkg", err)
        }
    }
}
