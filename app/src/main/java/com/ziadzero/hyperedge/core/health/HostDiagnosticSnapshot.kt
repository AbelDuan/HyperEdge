package com.ziadzero.hyperedge.core.health

import org.json.JSONArray
import org.json.JSONObject

enum class HostGateState(val id: String) {
    UNKNOWN("unknown"),
    HOOKED("hooked"),
    SKIPPED_3BUTTON_NAV("skipped_3button_nav"),
    INIT_FAILED("init_failed");

    companion object {
        fun fromId(raw: String?): HostGateState =
            entries.firstOrNull { it.id == raw } ?: UNKNOWN
    }
}

enum class ActiveHostKind(val id: String) {
    NONE("none"),
    LAUNCHER_STUB("launcher_stub"),
    SYSTEMUI_NATIVE("systemui_native"),
    SYSTEMUI_ACTION_ONLY("systemui_action_only");

    companion object {
        fun fromId(raw: String?): ActiveHostKind =
            entries.firstOrNull { it.id == raw } ?: NONE
    }
}

data class DiagnosticEvent(
    val timestampMs: Long,
    val level: String,
    val tag: String,
    val message: String,
) {
    fun toJsonObj(): JSONObject = JSONObject().apply {
        put("ts", timestampMs)
        put("level", level)
        put("tag", tag)
        put("msg", message)
    }

    companion object {
        fun fromJsonObj(obj: JSONObject?): DiagnosticEvent? {
            if (obj == null) return null
            val msg = obj.optString("msg", "")
            if (msg.isBlank()) return null
            return DiagnosticEvent(
                timestampMs = obj.optLong("ts", 0L),
                level = obj.optString("level", "I"),
                tag = obj.optString("tag", "HyperEdge"),
                message = msg,
            )
        }
    }
}

data class HostDiagnosticSnapshot(
    val packageName: String,
    val processName: String,
    val pid: Int,
    val moduleVersionCode: Int,
    val gateState: HostGateState = HostGateState.UNKNOWN,
    val hostKind: ActiveHostKind = ActiveHostKind.NONE,
    val hooksInstalledCount: Int = 0,
    val failedHookIds: List<String> = emptyList(),
    val leftStubAttached: Boolean = false,
    val rightStubAttached: Boolean = false,
    val windowType: Int = 0,
    val lastError: String? = null,
    val lastErrorTimeMs: Long = 0L,
    val foregroundPackage: String? = null,
    val recentEvents: List<DiagnosticEvent> = emptyList(),
) {
    fun toJson(): String = JSONObject().apply {
        put("pkg", packageName)
        put("proc", processName)
        put("pid", pid)
        put("verCode", moduleVersionCode)
        put("gateState", gateState.id)
        put("hostKind", hostKind.id)
        put("hooksInstalledCount", hooksInstalledCount)
        put("failedHookIds", JSONArray(failedHookIds))
        put("leftStubAttached", leftStubAttached)
        put("rightStubAttached", rightStubAttached)
        put("windowType", windowType)
        if (!lastError.isNullOrBlank()) {
            put("lastError", lastError)
            put("lastErrorTimeMs", lastErrorTimeMs)
        }
        if (!foregroundPackage.isNullOrBlank()) {
            put("fgPkg", foregroundPackage)
        }
        val eventsArr = JSONArray()
        for (ev in recentEvents) {
            eventsArr.put(ev.toJsonObj())
        }
        put("recentEvents", eventsArr)
    }.toString()

    companion object {
        fun fromJson(json: String?): HostDiagnosticSnapshot? {
            if (json.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(json)
                val pkg = obj.optString("pkg", "")
                if (pkg.isBlank()) return@runCatching null

                val failedHooks = ArrayList<String>()
                val failedArr = obj.optJSONArray("failedHookIds")
                if (failedArr != null) {
                    for (i in 0 until failedArr.length()) {
                        val id = failedArr.optString(i, "")
                        if (id.isNotBlank()) failedHooks.add(id)
                    }
                }

                val events = ArrayList<DiagnosticEvent>()
                val eventsArr = obj.optJSONArray("recentEvents")
                if (eventsArr != null) {
                    for (i in 0 until eventsArr.length()) {
                        DiagnosticEvent.fromJsonObj(eventsArr.optJSONObject(i))?.let { events.add(it) }
                    }
                }

                val lastErrRaw = obj.optString("lastError", "").takeIf { it.isNotBlank() }
                val fgPkgRaw = obj.optString("fgPkg", "").takeIf { it.isNotBlank() }

                HostDiagnosticSnapshot(
                    packageName = pkg,
                    processName = obj.optString("proc", pkg),
                    pid = obj.optInt("pid", 0),
                    moduleVersionCode = obj.optInt("verCode", 0),
                    gateState = HostGateState.fromId(obj.optString("gateState", "")),
                    hostKind = ActiveHostKind.fromId(obj.optString("hostKind", "")),
                    hooksInstalledCount = obj.optInt("hooksInstalledCount", 0),
                    failedHookIds = failedHooks,
                    leftStubAttached = obj.optBoolean("leftStubAttached", false),
                    rightStubAttached = obj.optBoolean("rightStubAttached", false),
                    windowType = obj.optInt("windowType", 0),
                    lastError = lastErrRaw,
                    lastErrorTimeMs = obj.optLong("lastErrorTimeMs", 0L),
                    foregroundPackage = fgPkgRaw,
                    recentEvents = events,
                )
            }.getOrNull()
        }
    }
}
