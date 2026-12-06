package com.ziadzero.hyperedge.xposed.actions

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.SystemClock
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect
import java.lang.ref.WeakReference

/**
 * Launches Assistant (`AssistManager` / `IVoiceInteractionManagerService`) and Circle to Search
 * (`ContextualSearchManager` + MiCTS Omni Binder cascade after a clean-screen delay).
 */
internal object AssistActions {

    private const val CIRCLE_TO_SEARCH_DELAY_MS = 90L

    @Volatile private var assistManagerRef: WeakReference<Any>? = null

    fun installHooks(registry: HookRegistry, cl: ClassLoader) {
        captureSingleton(registry, cl, "sysui.assist", "com.android.systemui.assist.AssistManager", "startAssist") {
            assistManagerRef = WeakReference(it)
        }
    }

    fun saveState(out: MutableMap<String, Any>) {
        assistManagerRef?.get()?.let { out["sysui.assist"] = it }
    }

    fun restoreState(state: Map<*, *>) {
        state["sysui.assist"]?.let { assistManagerRef = WeakReference(it) }
    }

    fun performAssistant(context: Context) {
        val am = assistManagerRef?.get()
        if (am != null && runCatching { Reflect.callMethod(am, "startAssist", Bundle()) }.isSuccess) {
            return
        }
        val voiceService = resolveVoiceInteractionService(context)
        if (voiceService != null) {
            val ok = runCatching {
                Reflect.callMethod(
                    voiceService,
                    "showSessionForActiveService",
                    Bundle(),
                    1,
                    context.attributionTag,
                    null,
                    null,
                ) as? Boolean ?: false
            }.getOrDefault(false)
            if (ok) return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun scheduleCircleToSearch(context: Context, mainHandler: Handler) {
        mainHandler.postDelayed(
            { EdgeLog.safeRun("CircleToSearch") { performCircleToSearch(context) } },
            CIRCLE_TO_SEARCH_DELAY_MS,
        )
    }

    private fun performCircleToSearch(context: Context) {
        // Android 15/16/17 native ContextualSearchManager (HyperOS 2/3/4).
        val csm = context.getSystemService("contextual_search")
        if (csm != null) {
            val started = runCatching {
                Reflect.callMethod(csm, "startContextualSearch", 1)
                true
            }.getOrDefault(false) || runCatching {
                Reflect.callMethod(csm, "startContextualSearch")
                true
            }.getOrDefault(false)
            if (started) return
        }

        // MiCTS / Google Omni Binder cascade for older builds or ROMs without contextual_search.
        val omniBundle = Bundle().apply {
            putLong("invocation_time_ms", SystemClock.elapsedRealtime())
            putInt("omni.entry_point", 1)
            putBoolean("micts_trigger", true)
        }
        val voiceService = resolveVoiceInteractionService(context)
        if (voiceService != null) {
            val fromSession7 = runCatching {
                Reflect.callMethod(
                    voiceService,
                    "showSessionFromSession",
                    null,
                    omniBundle,
                    7,
                    context.attributionTag,
                ) as? Boolean ?: false
            }.getOrDefault(false)
            if (fromSession7) return

            val fromSession3 = runCatching {
                Reflect.callMethod(
                    voiceService,
                    "showSessionFromSession",
                    null,
                    omniBundle,
                    3,
                    context.attributionTag,
                ) as? Boolean ?: false
            }.getOrDefault(false)
            if (fromSession3) return

            val activeOk = runCatching {
                Reflect.callMethod(
                    voiceService,
                    "showSessionForActiveService",
                    omniBundle,
                    3,
                    context.attributionTag,
                    null,
                    null,
                ) as? Boolean ?: false
            }.getOrDefault(false)
            if (activeOk) return
        }

        val am = assistManagerRef?.get() ?: return
        runCatching { Reflect.callMethod(am, "startAssist", omniBundle) }
    }

    private fun resolveVoiceInteractionService(context: Context): Any? = runCatching {
        val smClass = Reflect.findClass("android.os.ServiceManager", context.classLoader)
            ?: Reflect.findClass("android.os.ServiceManager", null)
            ?: return@runCatching null
        val binder = Reflect.callStaticMethod(smClass, "getService", "voiceinteraction") as? IBinder
            ?: return@runCatching null
        val stubClass = Reflect.findClass(
            "com.android.internal.app.IVoiceInteractionManagerService\$Stub",
            context.classLoader,
        ) ?: Reflect.findClass("com.android.internal.app.IVoiceInteractionManagerService\$Stub", null)
            ?: return@runCatching null
        Reflect.callStaticMethod(stubClass, "asInterface", binder)
    }.getOrNull()
}
