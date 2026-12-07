package com.ziadzero.hyperedge.xposed

import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Manages libxposed API 102 hook registrations and supports atomic hook replacement during
 * `onHotReloaded` via stable hook IDs (`oldHandle.replaceHook(newHooker)`).
 */
internal class HookRegistry(
    private val xposed: XposedInterface,
    oldHandles: List<XposedInterface.HookHandle> = emptyList(),
) {
    private val oldById = LinkedHashMap<String, XposedInterface.HookHandle>()
    private val unkeyedOld = ArrayList<XposedInterface.HookHandle>()

    init {
        for (h in oldHandles) {
            val id = runCatching { h.id }.getOrNull()
            if (!id.isNullOrEmpty() && !oldById.containsKey(id)) {
                oldById[id] = h
            } else {
                unkeyedOld.add(h)
            }
        }
    }

    fun hook(
        id: String,
        executable: Executable,
        hooker: XposedInterface.Hooker,
    ): XposedInterface.HookHandle? {
        val old = oldById.remove(id)
        if (old != null) {
            if (old.executable == executable) {
                val replaced = runCatching { old.replaceHook(hooker) }.getOrNull()
                if (replaced != null) {
                    HostDiagnostics.recordHookSuccess(id)
                    return replaced
                }
            }
            runCatching { old.unhook() }
        }
        return runCatching {
            val handle = xposed.hook(executable)
                .setId(id)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(hooker)
            HostDiagnostics.recordHookSuccess(id)
            handle
        }.onFailure { err ->
            HostDiagnostics.recordHookFailure(id, err.message ?: err.javaClass.simpleName)
            EdgeLog.e("Failed to hook $id ($executable)", err)
        }.getOrNull()
    }

    fun hookAllMethods(
        idPrefix: String,
        clazz: Class<*>,
        methodName: String,
        hooker: XposedInterface.Hooker,
    ) {
        val methods = clazz.declaredMethods
            .filter { it.name == methodName }
            .sortedBy { it.parameterTypes.joinToString(",") { p -> p.name } }
        if (methods.isEmpty()) {
            HostDiagnostics.recordHookFailure(idPrefix, "Method $methodName not found on ${clazz.simpleName}")
            return
        }
        methods.forEachIndexed { idx, method ->
            hook("$idPrefix#$idx", method, hooker)
        }
    }

    fun hookAllConstructors(
        idPrefix: String,
        clazz: Class<*>,
        hooker: XposedInterface.Hooker,
    ) {
        val ctors = clazz.declaredConstructors
            .sortedBy { it.parameterTypes.joinToString(",") { p -> p.name } }
        if (ctors.isEmpty()) {
            HostDiagnostics.recordHookFailure(idPrefix, "Constructors not found on ${clazz.simpleName}")
            return
        }
        ctors.forEachIndexed { idx, ctor ->
            hook("$idPrefix#$idx", ctor, hooker)
        }
    }

    fun finishAndUnhookStale() {
        for (h in oldById.values) {
            runCatching { h.unhook() }
        }
        oldById.clear()
        for (h in unkeyedOld) {
            runCatching { h.unhook() }
        }
        unkeyedOld.clear()
    }
}

/**
 * Pure Java reflection helper replacing legacy `XposedHelpers` for API 102 modules.
 */
internal object Reflect {

    fun findClass(className: String, cl: ClassLoader?): Class<*>? = runCatching {
        if (cl != null) Class.forName(className, false, cl) else Class.forName(className)
    }.getOrNull()

    fun findField(clazz: Class<*>, name: String): Field? {
        var cur: Class<*>? = clazz
        while (cur != null) {
            val field = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                return field
            }
            cur = cur.superclass
        }
        return null
    }

    fun getObjectField(target: Any, name: String): Any? =
        findField(target.javaClass, name)?.get(target)

    fun getIntField(target: Any, name: String): Int =
        findField(target.javaClass, name)?.getInt(target) ?: 0

    fun setIntField(target: Any, name: String, value: Int) {
        findField(target.javaClass, name)?.setInt(target, value)
    }

    fun getBooleanField(target: Any, name: String): Boolean =
        findField(target.javaClass, name)?.getBoolean(target) ?: false

    fun getStaticObjectField(clazz: Class<*>, name: String): Any? =
        findField(clazz, name)?.get(null)

    fun callMethod(target: Any, methodName: String, vararg args: Any?): Any? {
        val method = findMethod(target.javaClass, methodName, args)
            ?: throw NoSuchMethodException("${target.javaClass.name}.$methodName(${args.size} args)")
        return method.invoke(target, *args)
    }

    fun callStaticMethod(clazz: Class<*>, methodName: String, vararg args: Any?): Any? {
        val method = findMethod(clazz, methodName, args)
            ?: throw NoSuchMethodException("${clazz.name}.$methodName(${args.size} args)")
        return method.invoke(null, *args)
    }

    fun newInstance(clazz: Class<*>, vararg args: Any?): Any {
        val ctor = findConstructor(clazz, args)
            ?: throw NoSuchMethodException("${clazz.name}.<init>(${args.size} args)")
        return ctor.newInstance(*args)
    }

    private fun findMethod(clazz: Class<*>, name: String, args: Array<out Any?>): Method? {
        var cur: Class<*>? = clazz
        while (cur != null) {
            for (m in cur.declaredMethods) {
                if (m.name == name && argsMatch(m.parameterTypes, args)) {
                    m.isAccessible = true
                    return m
                }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun findConstructor(clazz: Class<*>, args: Array<out Any?>): Constructor<*>? {
        for (c in clazz.declaredConstructors) {
            if (argsMatch(c.parameterTypes, args)) {
                c.isAccessible = true
                return c
            }
        }
        return null
    }

    private fun argsMatch(paramTypes: Array<Class<*>>, args: Array<out Any?>): Boolean {
        if (paramTypes.size != args.size) return false
        for (i in paramTypes.indices) {
            if (!isArgCompatible(paramTypes[i], args[i])) return false
        }
        return true
    }

    private fun isArgCompatible(paramType: Class<*>, arg: Any?): Boolean {
        if (arg == null) return !paramType.isPrimitive
        if (paramType.isAssignableFrom(arg.javaClass)) return true
        return when (paramType) {
            java.lang.Boolean.TYPE -> arg is Boolean
            java.lang.Byte.TYPE -> arg is Byte
            java.lang.Short.TYPE -> arg is Short || arg is Byte
            java.lang.Character.TYPE -> arg is Char
            java.lang.Integer.TYPE -> arg is Int || arg is Short || arg is Byte
            java.lang.Long.TYPE -> arg is Long || arg is Int || arg is Short || arg is Byte
            java.lang.Float.TYPE -> arg is Float || arg is Int || arg is Short || arg is Byte
            java.lang.Double.TYPE -> arg is Double || arg is Float || arg is Long || arg is Int
            else -> false
        }
    }
}
