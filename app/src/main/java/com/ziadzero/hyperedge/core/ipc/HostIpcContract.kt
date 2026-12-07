package com.ziadzero.hyperedge.core.ipc

import com.ziadzero.hyperedge.core.config.EdgePrefs
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Authenticated control-plane contract shared between the HyperEdge settings app (`MainActivity` /
 * service coordinators) and injected host processes (`com.android.systemui`, Launchers).
 *
 * Kept strictly separate from user settings ([EdgePrefs.PREFS_NAME]) using its own
 * [CONTROL_PREFS_NAME] RemotePreferences file holding an unguessable per-install 256-bit
 * [KEY_IPC_SECRET].
 */
object HostIpcContract {
    const val CONTROL_PREFS_NAME = "hyperedge_control"
    const val KEY_IPC_SECRET = "ipc_secret"

    const val ACTION_HOST_COMMAND = "${EdgePrefs.MODULE_PACKAGE}.ACTION_HOST_COMMAND"
    const val ACTION_HOST_PONG = "${EdgePrefs.MODULE_PACKAGE}.ACTION_HOST_PONG"

    const val EXTRA_SECRET = "secret"
    const val EXTRA_COMMAND = "command"
    const val EXTRA_NONCE = "nonce"
    const val EXTRA_REPLY_PACKAGE = "reply_package"
    const val EXTRA_SNAPSHOT_JSON = "snapshot_json"
    const val EXTRA_ACK = "ack"

    const val CMD_PING = "PING"
    const val CMD_RESTART_SELF = "RESTART_SELF"

    fun constantTimeEquals(expected: String?, candidate: String?): Boolean {
        if (expected.isNullOrBlank() || candidate.isNullOrBlank()) return false
        val a = expected.toByteArray(StandardCharsets.UTF_8)
        val b = candidate.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(a, b)
    }
}
