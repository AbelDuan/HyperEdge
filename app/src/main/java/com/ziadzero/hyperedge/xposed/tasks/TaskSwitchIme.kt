package com.ziadzero.hyperedge.xposed.tasks

import android.content.Context
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.Reflect
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Collapses a keyboard that outlives a task switch.
 *
 * After switching tasks from the card strip the destination window can have no text-input
 * focus while the previous window's IME is still shown. SystemUI/Launcher cancels this by
 * asking the focused window to hide its IME via IStatusBarService.hideCurrentInputMethodForBubbles
 * (the same call Bubbles uses) - but only when the new window is not in IME focus.
 *
 * The input method's own state is the source of truth: `mInputShown` tells whether the IME
 * window is visible and `curEditorInfo.inputType` is non-zero exactly when an editor is
 * connected to the IME. The dump is read over a local binder pipe on a worker thread; a
 * switch normally settles within a few hundred milliseconds, so the check runs twice.
 */
internal object TaskSwitchIme {
    private const val DUMP_LIMIT_BYTES = 512 * 1024
    private const val DUMP_TIMEOUT_JOIN_MS = 900L
    private val CHECK_DELAYS_MS = longArrayOf(320L, 650L)
    private val inputMethodShownRegex = Regex("(?m)^\\s*mInputShown=(true|false)\\s*$")
    private val inputTypeRegex = Regex("inputType=0x([0-9a-fA-F]+)")

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "HyperEdgeTaskIme").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }
    private val generation = AtomicInteger(0)

    private data class ImeState(
        val shown: Boolean,
        val editorFocused: Boolean,
    )

    /** Schedule the IME check after a card-strip task switch has been issued. */
    fun scheduleAfterTaskSwitch(context: Context, displayId: Int) {
        val appContext = context.applicationContext ?: context
        val current = generation.incrementAndGet()
        for (delay in CHECK_DELAYS_MS) {
            mainHandler.postDelayed({
                if (generation.get() != current) return@postDelayed
                worker.execute {
                    if (generation.get() == current) checkOnce(appContext, current, displayId)
                }
            }, delay)
        }
    }

    private fun checkOnce(context: Context, expectedGeneration: Int, displayId: Int) {
        val state = runCatching { readImeState(context) }.getOrElse { error ->
            EdgeLog.warn("TaskSwitchIme: 读取输入法状态失败 (${error.javaClass.simpleName})")
            null
        } ?: return
        if (!state.shown) return
        if (state.editorFocused) return
        if (generation.get() != expectedGeneration) return
        val ok = runCatching { hideCurrentInput(context, displayId) }.getOrElse { error ->
            EdgeLog.warn("TaskSwitchIme: 收起输入法失败 (${error.javaClass.simpleName}: ${error.message})")
            false
        }
        EdgeLog.i("TaskSwitchIme: 新窗口不在输入法焦点，收起输入法 display=$displayId ok=$ok")
    }

    private fun readImeState(context: Context): ImeState? {
        val serviceManager = Reflect.findClass("android.os.ServiceManager", context.classLoader)
            ?: return null
        val binder = Reflect.callStaticMethod(serviceManager, "getService", "input_method") as? IBinder
            ?: return null
        val dump = dumpService(binder) ?: return null
        val shown = inputMethodShownRegex.find(dump)?.groupValues?.get(1)?.toBoolean() ?: return null
        val editorFocused = when {
            dump.contains("curEditorInfo: null") -> false
            else -> {
                val start = dump.indexOf("curEditorInfo:")
                if (start < 0) return null
                // inputType belongs to the line directly following curEditorInfo, not to the
                // input-method list further down in the dump.
                val block = dump.substring(start, minOf(dump.length, start + 256))
                val match = inputTypeRegex.find(block) ?: return null
                (match.groupValues[1].toLongOrNull(16) ?: 0L) != 0L
            }
        }
        return ImeState(shown, editorFocused)
    }

    private fun hideCurrentInput(context: Context, displayId: Int): Boolean {
        val serviceManager = Reflect.findClass("android.os.ServiceManager", context.classLoader)
            ?: return false
        val binder = Reflect.callStaticMethod(serviceManager, "getService", "statusbar") as? IBinder
            ?: return false
        val stub = Reflect.findClass(
            "com.android.internal.statusbar.IStatusBarService\$Stub",
            context.classLoader,
        ) ?: return false
        val service = Reflect.callStaticMethod(stub, "asInterface", binder) ?: return false
        Reflect.callMethod(service, "hideCurrentInputMethodForBubbles", displayId)
        return true
    }

    private fun dumpService(binder: IBinder): String? {
        val pipe = ParcelFileDescriptor.createPipe()
        val read = pipe[0]
        val write = pipe[1]
        var output: ByteArray? = null
        var readError: Throwable? = null
        val reader = Thread({
            try {
                ParcelFileDescriptor.AutoCloseInputStream(read).use { input ->
                    val buffer = ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    var total = 0
                    while (total < DUMP_LIMIT_BYTES) {
                        val count = input.read(chunk, 0, minOf(chunk.size, DUMP_LIMIT_BYTES - total))
                        if (count < 0) break
                        buffer.write(chunk, 0, count)
                        total += count
                    }
                    output = buffer.toByteArray()
                }
            } catch (error: Throwable) {
                readError = error
            }
        }, "HyperEdgeImeDump").also {
            it.isDaemon = true
            it.start()
        }
        try {
            binder.dump(write.fileDescriptor, emptyArray<String>())
        } finally {
            runCatching { write.close() }
        }
        reader.join(DUMP_TIMEOUT_JOIN_MS)
        if (reader.isAlive) {
            runCatching { read.close() }
            EdgeLog.warn("TaskSwitchIme: 读取输入法状态超时")
            return null
        }
        readError?.let { EdgeLog.warn("TaskSwitchIme: 读取输入法 dump 失败 (${it.javaClass.simpleName})") }
        return output?.toString(Charsets.UTF_8) ?: return null
    }
}
