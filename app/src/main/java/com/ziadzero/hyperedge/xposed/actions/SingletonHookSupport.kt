package com.ziadzero.hyperedge.xposed.actions

import com.ziadzero.hyperedge.xposed.HookRegistry
import com.ziadzero.hyperedge.xposed.Reflect

internal fun captureSingleton(
    registry: HookRegistry,
    cl: ClassLoader,
    idBase: String,
    className: String,
    anchorMethod: String,
    onCaptured: (Any) -> Unit,
) {
    val clazz = Reflect.findClass(className, cl) ?: return
    registry.hookAllConstructors("$idBase.ctor", clazz) { chain ->
        val result = chain.proceed()
        chain.thisObject?.let(onCaptured)
        result
    }
    registry.hookAllMethods("$idBase.method", clazz, anchorMethod) { chain ->
        chain.thisObject?.let(onCaptured)
        chain.proceed()
    }
}
