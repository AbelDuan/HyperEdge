package com.ziadzero.hyperedge.xposed.systemui

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.provider.Settings
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.EdgeConfigResolver
import com.ziadzero.hyperedge.core.config.ResolvedEdgeConfig
import com.ziadzero.hyperedge.core.gesture.StubRegionCalculator
import com.ziadzero.hyperedge.core.gesture.SystemGestureGuard
import com.ziadzero.hyperedge.core.health.HostGateState
import com.ziadzero.hyperedge.core.model.EdgeAction
import com.ziadzero.hyperedge.core.model.EdgeSide
import com.ziadzero.hyperedge.xposed.ConfigBridge
import com.ziadzero.hyperedge.xposed.EdgeLog
import com.ziadzero.hyperedge.xposed.Reflect
import com.ziadzero.hyperedge.xposed.SystemHapticFeedback
import com.ziadzero.hyperedge.xposed.diagnostics.HostDiagnostics
import com.ziadzero.hyperedge.xposed.host.EdgeGestureSessionController
import com.ziadzero.hyperedge.xposed.host.ForegroundAppTracker
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Native edge gesture host inside `com.android.systemui` for **HyperOS 4+** (Android 17+), where
 * `com.miui.home` is pure Rust/Flutter with no Java DEX.
 *
 * Uses authentic `TYPE_DISPLAY_OVERLAY` (`type = 2026`, `layer = 291000`, falling back to
 * `TYPE_MAGNIFICATION_OVERLAY` `type = 2027`) windows titled `"GestureStubLeft"` /
 * `"GestureStubRight"` with `PRIVATE_FLAG_TRUSTED_OVERLAY`, dynamic `TouchableRegion`,
 * `ISystemGestureExclusionListener`, and `MiuiInputManager.requestRedirect()`—sitting natively
 * ABOVE Rust `com.miui.home`'s `type = 2027` (`layer = 281000`) stubs while preserving stock edge
 * behavior outside the configured handle bounds.
 */
internal object SystemUiGestureStubHost {

    private const val TYPE_DISPLAY_OVERLAY = 2026
    private const val TYPE_MAGNIFICATION_OVERLAY = 2027
    private const val PRIVATE_FLAG_NO_MOVE_ANIMATION = 0x00000040
    private const val PRIVATE_FLAG_TRUSTED_OVERLAY = 0x20000000
    private const val TOUCHABLE_INSETS_REGION = 3
    private const val STATIONARY_HOLD_REDIRECT_MS = 200L
    private const val EXCLUSION_DESCRIPTOR = "android.view.ISystemGestureExclusionListener"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val started = AtomicBoolean(false)
    private val loggedFirstTouch = AtomicBoolean(false)
    private val exclusionLock = Any()

    /** Inner foldable panel is a tablet canvas, not a sideways phone. */
    private const val LARGE_PANEL_MIN_DP = 500f

    @Volatile private var appContextRef: Context? = null
    @Volatile private var windowManager: WindowManager? = null
    @Volatile private var keyguardManager: KeyguardManager? = null
    @Volatile private var leftView: EdgeStubWindowView? = null
    @Volatile private var rightView: EdgeStubWindowView? = null
    @Volatile private var exclusionProxy: Any? = null
    @Volatile private var systemStateReceiver: BroadcastReceiver? = null
    @Volatile private var navObserver: ContentObserver? = null
    @Volatile private var currentForegroundPackage: String? = null
    @Volatile private var cachedGlobalConfig: EdgeConfig? = null
    @Volatile private var cachedFgKey: String? = "__unset__"
    @Volatile private var displayListener: DisplayManager.DisplayListener? = null
    @Volatile private var activeDisplaySignature: String = ""
    private var attachRetryRunnable: Runnable? = null
    private val gameFlagCache = HashMap<String, Boolean>()
    /** One stub pair per ON display, so folding never has to migrate a window between panels. */
    private val allStubViews = ArrayList<Pair<EdgeStubWindowView, EdgeStubWindowView>>()
    private var configCallbacks: ComponentCallbacks? = null
    private val stubRebuild = Runnable { rebuildStubsForActiveDisplay() }
    @Volatile private var cachedResolvedConfig: ResolvedEdgeConfig = ResolvedEdgeConfig(EdgeConfig(), false, null)

    private var activeStreamConfig: EdgeConfig = EdgeConfig()

    private val restrictedExclusion = Region()
    private val unrestrictedExclusion = Region()

    private val session = EdgeGestureSessionController(
        stationaryHoldRedirectMs = STATIONARY_HOLD_REDIRECT_MS,
        redirectOnBareTap = true,
        callbacks = object : EdgeGestureSessionController.Callbacks {
            override fun runOnOverlayThread(block: () -> Unit) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    block()
                } else {
                    mainHandler.post { EdgeLog.safeRun("SystemUiStubHost.overlay", block) }
                }
            }

            override fun runOnStreamThread(block: () -> Unit) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    block()
                } else {
                    mainHandler.post { EdgeLog.safeRun("SystemUiStubHost.stream", block) }
                }
            }

            override fun postDelayedOnStreamThread(delayMs: Long, task: Runnable) {
                mainHandler.postDelayed(task, delayMs)
            }

            override fun removeStreamCallbacks(task: Runnable) {
                mainHandler.removeCallbacks(task)
            }

            override fun onRedirect(downEvent: MotionEvent) = requestRedirect(downEvent)

            override fun onCommit(
                action: EdgeAction,
                appPackage: String?,
                anchorView: View?,
                anchorX: Float,
                anchorY: Float,
            ) {
                val ctx = appContextRef ?: anchorView?.context?.applicationContext ?: anchorView?.context ?: return
                val displayId = anchorView?.display?.displayId
                    ?: runCatching { ctx.display?.displayId }.getOrNull()
                    ?: android.view.Display.DEFAULT_DISPLAY
                HyperActionExecutor.execute(ctx, action, appPackage, anchorX, anchorY, displayId)
            }

            override fun onHapticReady(anchorView: View?) {
                val ctx = appContextRef ?: anchorView?.context ?: return
                SystemHapticFeedback.performGestureReady(ctx, anchorView)
            }

            override fun onHapticHandUp() {
                val ctx = appContextRef ?: return
                SystemHapticFeedback.performGestureHandUp(ctx)
            }
        },
    )

    fun start(appContext: Context) {
        if (!started.compareAndSet(false, true)) return
        val ctx = appContext.applicationContext ?: appContext
        appContextRef = ctx

        val runStart = Runnable {
            EdgeLog.safeRun("SystemUiGestureStubHost.start") {
                val displayCtx = activeDisplayContext(ctx)
                val wm = displayCtx?.getSystemService(WindowManager::class.java)
                    ?: ctx.getSystemService(WindowManager::class.java)
                if (wm == null) {
                    started.set(false)
                    return@safeRun
                }
                windowManager = wm
                keyguardManager = ctx.getSystemService(KeyguardManager::class.java)

                val initialGlobal = ConfigBridge.currentConfig
                ForegroundAppTracker.syncEnabled(ctx, initialGlobal.appRules.isNotEmpty(), ::handleForegroundPackageChanged)
                currentForegroundPackage = ForegroundAppTracker.currentPackage
                val initialResolved = resolveCurrent(initialGlobal).config
                session.attachOverlays(ctx, wm, initialResolved, preferDisplayOverlay = true)
                beginStubAttachment(ctx, initialResolved)
            }
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            runStart.run()
        } else {
            mainHandler.post(runStart)
        }
    }

    /**
     * SystemUI can start while every display is still OFF (for example a restart while the
     * screen is asleep). addView() for each stub is then skipped because the display loop only
     * attaches to displays in STATE_ON; without a retry the host would silently stay dead until
     * the next reboot even after the user wakes the phone. Keep retrying until a display turns on.
     */
    private fun beginStubAttachment(ctx: Context, initialResolved: EdgeConfig) {
        if (!started.get()) return
        EdgeLog.safeRun("SystemUiStubHost.start") {
            if (!attachStubsToAllDisplays(ctx)) {
                if (attachRetryRunnable == null) {
                    EdgeLog.warn("No display accepted the stub windows yet; retrying until one turns on")
                }
                val retry = Runnable { beginStubAttachment(ctx, initialResolved) }
                attachRetryRunnable = retry
                mainHandler.postDelayed(retry, 500L)
                return@safeRun
            }
            attachRetryRunnable = null
            activeDisplaySignature = displaySignature(ctx)
            registerConfigurationCallbacks(ctx)

            EdgeLog.safeRun("SystemUiStubHost.exclusionInit") { registerSystemGestureExclusion() }
            EdgeLog.safeRun("SystemUiStubHost.receiverInit") { registerSystemStateReceiver(ctx) }
            EdgeLog.safeRun("SystemUiStubHost.navObserverInit") { registerNavObserver(ctx) }
            EdgeLog.safeRun("SystemUiStubHost.displayListenerInit") { registerDisplayListener(ctx) }

            ConfigBridge.registerListener { newConfig ->
                ForegroundAppTracker.syncEnabled(ctx, newConfig.appRules.isNotEmpty(), ::handleForegroundPackageChanged)
                currentForegroundPackage = ForegroundAppTracker.currentPackage
                mainHandler.post {
                    EdgeLog.safeRun("SystemUiStubHost.configUpdate") {
                        updateActiveUi(resolveCurrent(newConfig).config)
                    }
                }
            }
            updateActiveUi(initialResolved)
            EdgeLog.i("SystemUI native GestureStub host active for HyperOS 4+")
        }
    }

    fun stop() {
        if (!started.getAndSet(false)) return
        val teardown = Runnable {
            EdgeLog.safeRun("SystemUiGestureStubHost.stop") {
                attachRetryRunnable?.let { mainHandler.removeCallbacks(it) }
                attachRetryRunnable = null
                ForegroundAppTracker.stop()
                currentForegroundPackage = null
                cachedGlobalConfig = null
                cachedFgKey = "__unset__"
                SystemHapticFeedback.release()
                unregisterSystemGestureExclusion()

                val ctx = appContextRef
                if (ctx != null) {
                    systemStateReceiver?.let { r -> runCatching { ctx.unregisterReceiver(r) } }
                    navObserver?.let { obs -> runCatching { ctx.contentResolver?.unregisterContentObserver(obs) } }
                }
                systemStateReceiver = null
                navObserver = null
                mainHandler.removeCallbacks(stubRebuild)
                displayListener?.let { l ->
                    runCatching {
                        ctx?.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(l)
                    }
                }
                displayListener = null

                configCallbacks?.let { cb -> runCatching { ctx?.unregisterComponentCallbacks(cb) } }
                configCallbacks = null
                val wm = windowManager
                detachAllStubs()
                HostDiagnostics.clearStubAttachments()
                if (wm != null) {
                    session.detachOverlays(wm, Looper.getMainLooper(), mainHandler, timeoutMs = 300L)
                }
                windowManager = null
                keyguardManager = null
                loggedFirstTouch.set(false)
                synchronized(exclusionLock) {
                    restrictedExclusion.setEmpty()
                    unrestrictedExclusion.setEmpty()
                }
            }
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardown.run()
        } else {
            val latch = CountDownLatch(1)
            mainHandler.post {
                teardown.run()
                latch.countDown()
            }
            runCatching { latch.await(300L, TimeUnit.MILLISECONDS) }
        }
    }

    /** Context of the display that is currently in front (folded cover screen vs. inner screen). */
    private fun activeDisplayContext(ctx: Context): Context? = runCatching {
        val dm = ctx.getSystemService(DisplayManager::class.java) ?: return@runCatching null
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return@runCatching null
        ctx.createDisplayContext(display)
    }.getOrNull()

    /**
     * Folding the device swaps which physical panel backs `Display.DEFAULT_DISPLAY`; a stub window
     * attached to the previous panel stops receiving touches, which is why gestures kept working on
     * the cover screen only. Rebuild the windows (and re-register the exclusion region) whenever the
     * display set changes.
     */
    private fun registerDisplayListener(ctx: Context) {
        val dm = ctx.getSystemService(DisplayManager::class.java) ?: return
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = scheduleStubRebuild()
            override fun onDisplayRemoved(displayId: Int) = scheduleStubRebuild()
            override fun onDisplayChanged(displayId: Int) {
                // Brightness / refresh-rate changes also land here; only rebuild on geometry swaps.
                val signature = displaySignature(ctx)
                if (signature.isNotEmpty() && signature != activeDisplaySignature) {
                    EdgeLog.i("Active display changed: $activeDisplaySignature -> $signature")
                    activeDisplaySignature = signature
                    scheduleStubRebuild()
                }
            }
        }
        dm.registerDisplayListener(listener, mainHandler)
        displayListener = listener
    }

    /**
     * Includes the rotation: MIUI caches each stub's touch rectangle in its special-window table,
     * and a landscape rotation does not change the physical size, so without the rotation here the
     * cached portrait rectangle kept winning and gestures died on a rotated panel.
     */
    private fun displaySignature(ctx: Context): String = runCatching {
        val dm = ctx.getSystemService(DisplayManager::class.java) ?: return@runCatching ""
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return@runCatching ""
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        "${metrics.widthPixels}x${metrics.heightPixels}@${display.rotation}"
    }.getOrDefault("")

    private fun scheduleStubRebuild() {
        if (!started.get()) return
        mainHandler.removeCallbacks(stubRebuild)
        mainHandler.postDelayed(stubRebuild, 400L)
    }

    private fun rebuildStubsForActiveDisplay() {
        val ctx = appContextRef ?: return
        if (!started.get()) return
        EdgeLog.safeRun("SystemUiStubHost.rebuild") {
            detachAllStubs()
            unregisterSystemGestureExclusion()
            if (!attachStubsToAllDisplays(ctx)) return@safeRun
            registerSystemGestureExclusion()
            updateActiveUi(resolveCurrent(ConfigBridge.currentConfig).config)
            activeDisplaySignature = displaySignature(ctx)
            HostDiagnostics.recordEvent("I", "Stub", "rebuilt for new display")
            EdgeLog.i("Stub windows rebuilt for the active display")
        }
    }

    /**
     * Attaches one stub pair to every display that is currently on. Foldables swap which panel
     * backs `Display.DEFAULT_DISPLAY`; owning a pair per panel means no gesture is ever lost during
     * the transition.
     */
    private fun attachStubsToAllDisplays(ctx: Context): Boolean {
        val dm = ctx.getSystemService(DisplayManager::class.java) ?: return false
        for (display in dm.displays) {
            if (display.state != Display.STATE_ON) continue
            val displayCtx = ctx.createDisplayContext(display)
            val wm = displayCtx.getSystemService(WindowManager::class.java) ?: continue
            val left = EdgeStubWindowView(displayCtx, EdgeSide.LEFT)
            val right = EdgeStubWindowView(displayCtx, EdgeSide.RIGHT)
            addStubWindow(wm, left)
            addStubWindow(wm, right)
            allStubViews += left to right
            EdgeLog.warn("Stub windows attached to display ${display.displayId} (${display.name})")
        }
        val first = allStubViews.firstOrNull() ?: return false
        leftView = first.first
        rightView = first.second
        windowManager = first.first.context.getSystemService(WindowManager::class.java)
        return true
    }

    private fun detachAllStubs() {
        for ((left, right) in allStubViews) {
            runCatching {
                left.context.getSystemService(WindowManager::class.java)?.let { left.detachFromWindowManager(it) }
            }
            runCatching {
                right.context.getSystemService(WindowManager::class.java)?.let { right.detachFromWindowManager(it) }
            }
        }
        allStubViews.clear()
        leftView = null
        rightView = null
    }

    /**
     * Configuration changes fire reliably on fold/unfold even when the display listener does not,
     * so they act as the primary trigger: rebuild only when the active panel geometry differs.
     */
    private fun registerConfigurationCallbacks(ctx: Context) {
        val callbacks = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                val signature = displaySignature(ctx)
                if (signature.isNotEmpty() && signature != activeDisplaySignature) {
                    EdgeLog.i("Panel geometry changed: $activeDisplaySignature -> $signature")
                    activeDisplaySignature = signature
                    scheduleStubRebuild()
                }
            }

            override fun onLowMemory() = Unit
        }
        ctx.registerComponentCallbacks(callbacks)
        configCallbacks = callbacks
    }

    private fun addStubWindow(wm: WindowManager, view: EdgeStubWindowView) {
        // Window width must use the same panel-specific handle the touch path uses, otherwise the
        // cover override never reaches the actual stub width.
        val cfg = resolveCurrent(ConfigBridge.currentConfig).config
            .forPanel(innerPanel = isLargePanel(view.resources))
        val primaryLp = buildWindowLayoutParams(view.side, cfg, view.resources, TYPE_DISPLAY_OVERLAY)
        val primaryResult = runCatching {
            wm.addView(view, primaryLp)
            TYPE_DISPLAY_OVERLAY
        }.onFailure { err ->
            val msg = "addView type=$TYPE_DISPLAY_OVERLAY failed for ${view.side} (${err.javaClass.simpleName}); falling back to $TYPE_MAGNIFICATION_OVERLAY"
            HostDiagnostics.recordEvent("W", "Stub", msg)
            EdgeLog.i(msg)
        }
        val usedType = primaryResult.getOrNull() ?: runCatching {
            val fallbackLp = buildWindowLayoutParams(view.side, cfg, view.resources, TYPE_MAGNIFICATION_OVERLAY)
            wm.addView(view, fallbackLp)
            TYPE_MAGNIFICATION_OVERLAY
        }.onFailure { err ->
            HostDiagnostics.setStubAttachment(view.side, attached = false, winType = 0)
            HostDiagnostics.setGateState(HostGateState.INIT_FAILED)
            EdgeLog.e("addView fallback type=$TYPE_MAGNIFICATION_OVERLAY also failed for ${view.side}", err)
        }.getOrNull() ?: return
        HostDiagnostics.setStubAttachment(view.side, attached = true, winType = usedType)
        EdgeLog.i("Added ${view.side} stub window type=$usedType")
    }

    private fun buildWindowLayoutParams(
        side: EdgeSide,
        config: EdgeConfig,
        res: android.content.res.Resources,
        windowType: Int = TYPE_DISPLAY_OVERLAY,
    ): WindowManager.LayoutParams {
        val widthPx = computeWindowWidthPx(side, config, res)
        return WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or if (side == EdgeSide.LEFT) Gravity.START else Gravity.END
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = if (side == EdgeSide.LEFT) "GestureStubLeft" else "GestureStubRight"
            runCatching {
                val cur = Reflect.getIntField(this, "privateFlags")
                Reflect.setIntField(
                    this,
                    "privateFlags",
                    cur or PRIVATE_FLAG_NO_MOVE_ANIMATION or PRIVATE_FLAG_TRUSTED_OVERLAY,
                )
            }
        }
    }

    /**
     * A folded-out inner panel (≈608dp) is landscape by orientation but is a tablet-sized canvas,
     * not a phone turned sideways for gaming. Treating it as "landscape" would let the default
     * `disableInLandscape` collapse the stub to 1px, which is why gestures died on the inner screen
     * while working on the cover screen.
     */
    private fun effectiveLandscape(res: android.content.res.Resources): Boolean {
        if (res.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) return false
        return !isLargePanel(res)
    }

    /** Inner foldable panel: short side ≥ 500dp means a tablet canvas, not a sideways phone. */
    private fun isLargePanel(res: android.content.res.Resources): Boolean {
        val metrics = res.displayMetrics
        return minOf(metrics.widthPixels, metrics.heightPixels) / metrics.density >= LARGE_PANEL_MIN_DP
    }

    private fun computeWindowWidthPx(
        side: EdgeSide,
        config: EdgeConfig,
        res: android.content.res.Resources,
    ): Int {
        val handle = config.handleFor(side)
        val isLandscape = effectiveLandscape(res)
        val active = !isGuardBlocked(config, isLandscape, side)
        if (!active) return 1
        return (handle.widthDp * res.displayMetrics.density).roundToInt().coerceAtLeast(1)
    }

    private fun isGuardBlocked(config: EdgeConfig, isLandscape: Boolean, side: EdgeSide): Boolean {
        val ctx = appContextRef ?: return true
        if (keyguardManager?.isKeyguardLocked == true) return true
        if (!SystemGestureGuard.isSystemGestureNavEnabled(ctx)) return true
        return !StubRegionCalculator.isHyperEdgeActiveOnSide(
            handle = config.handleFor(side),
            masterEnabled = config.masterEnabled,
            isLandscape = isLandscape,
            disableInLandscape = config.disableInLandscape,
        )
    }

    private fun isExtraBlocked(): Boolean {
        val ctx = appContextRef ?: return true
        if (keyguardManager?.isKeyguardLocked == true) return true
        return !SystemGestureGuard.isSystemGestureNavEnabled(ctx)
    }

    private fun handleForegroundPackageChanged(pkg: String?) {
        currentForegroundPackage = pkg
        mainHandler.post {
            if (started.get()) {
                EdgeLog.safeRun("SystemUiStubHost.fgUpdate") {
                    updateActiveUi(resolveCurrent(ConfigBridge.currentConfig).config)
                }
            }
        }
    }

    private fun resolveCurrent(globalConfig: EdgeConfig): ResolvedEdgeConfig {
        val fg = currentForegroundPackage
        if (globalConfig === cachedGlobalConfig && fg == cachedFgKey) {
            return cachedResolvedConfig
        }
        val next = EdgeConfigResolver.resolve(globalConfig, fg, systemIsGame = isSystemGamePackage(fg))
        cachedGlobalConfig = globalConfig
        cachedFgKey = fg
        cachedResolvedConfig = next
        return next
    }

    /** System game flag, cached per package; the game template applies to these as well. */
    private fun isSystemGamePackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        gameFlagCache[pkg]?.let { return it }
        val result = runCatching {
            val pm = appContextRef?.packageManager ?: return@runCatching false
            val ai = pm.getApplicationInfo(pkg, 0)
            (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0 ||
                ai.category == ApplicationInfo.CATEGORY_GAME
        }.getOrDefault(false)
        gameFlagCache[pkg] = result
        return result
    }

    private fun updateActiveUi(config: EdgeConfig) {
        val ctx = appContextRef ?: return
        val navEnabled = SystemGestureGuard.isSystemGestureNavEnabled(ctx)
        val unlocked = keyguardManager?.isKeyguardLocked != true
        session.updatePreview(config, visible = navEnabled && unlocked)
        for ((left, right) in allStubViews) {
            refreshStubWindow(left, config)
            refreshStubWindow(right, config)
        }
    }

    private fun refreshStubWindow(view: EdgeStubWindowView?, config: EdgeConfig) {
        if (view == null || !view.isAttachedToWindow) return
        val wm = view.context.getSystemService(WindowManager::class.java) ?: return
        val panelConfig = config.forPanel(innerPanel = isLargePanel(view.resources))
        val desiredW = computeWindowWidthPx(view.side, panelConfig, view.resources)
        val lp = view.layoutParams as? WindowManager.LayoutParams
        if (lp != null && lp.width != desiredW) {
            lp.width = desiredW
            runCatching { wm.updateViewLayout(view, lp) }
        } else {
            view.requestLayout()
            runCatching { Reflect.callMethod(view, "tryRequestTransparentRegionForParent") }
        }
    }

    private fun registerSystemGestureExclusion() {
        EdgeLog.safeRun("SystemUiStubHost.registerExclusion") {
            val wmgClass = Reflect.findClass("android.view.WindowManagerGlobal", null) ?: return
            val iwm = Reflect.callStaticMethod(wmgClass, "getWindowManagerService") ?: return
            val listenerClass =
                Reflect.findClass(EXCLUSION_DESCRIPTOR, null) ?: return

            val binder = object : Binder() {
                override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                    if (code == IBinder.FIRST_CALL_TRANSACTION) {
                        data.enforceInterface(EXCLUSION_DESCRIPTOR)
                        val displayId = data.readInt()
                        val restricted = data.readTypedObject(Region.CREATOR)
                        val unrestricted = data.readTypedObject(Region.CREATOR)
                        if (displayId == Display.DEFAULT_DISPLAY) {
                            synchronized(exclusionLock) {
                                if (restricted != null) restrictedExclusion.set(restricted)
                                else restrictedExclusion.setEmpty()
                                if (unrestricted != null) unrestrictedExclusion.set(unrestricted)
                                else unrestrictedExclusion.setEmpty()
                            }
                            mainHandler.post {
                                if (started.get()) {
                                    leftView?.requestLayout()
                                    rightView?.requestLayout()
                                }
                            }
                        }
                        return true
                    }
                    return super.onTransact(code, data, reply, flags)
                }
            }

            val proxy = Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass),
            ) { _, method, _ ->
                if (method.name == "asBinder") binder else null
            }

            Reflect.callMethod(
                iwm,
                "registerSystemGestureExclusionListener",
                proxy,
                Display.DEFAULT_DISPLAY,
            )
            exclusionProxy = proxy
        }
    }

    private fun unregisterSystemGestureExclusion() {
        val proxy = exclusionProxy ?: return
        exclusionProxy = null
        runCatching {
            val wmgClass = Reflect.findClass("android.view.WindowManagerGlobal", null) ?: return
            val iwm = Reflect.callStaticMethod(wmgClass, "getWindowManagerService") ?: return
            Reflect.callMethod(
                iwm,
                "unregisterSystemGestureExclusionListener",
                proxy,
                Display.DEFAULT_DISPLAY,
            )
        }
    }

    private fun registerSystemStateReceiver(ctx: Context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    session.abortStream(dismissIndicator = true)
                }
                mainHandler.post {
                    if (started.get()) {
                        updateActiveUi(resolveCurrent(ConfigBridge.currentConfig).config)
                    }
                }
            }
        }
        ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        systemStateReceiver = receiver
    }

    private fun registerNavObserver(ctx: Context) {
        EdgeLog.safeRun("SystemUiStubHost.navObserver") {
            val cr = ctx.contentResolver ?: return
            val obs = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    updateActiveUi(resolveCurrent(ConfigBridge.currentConfig).config)
                }
            }
            cr.registerContentObserver(
                Settings.Global.getUriFor(SystemGestureGuard.KEY_FORCE_FSG_NAV_BAR),
                false,
                obs,
            )
            navObserver = obs
        }
    }

    private fun requestRedirect(downEvent: MotionEvent) {
        EdgeLog.safeRun("SystemUiStubHost.requestRedirect") {
            val miuiInputCls = Reflect.findClass("miui.hardware.input.MiuiInputManager", null) ?: return@safeRun
            val instance = Reflect.callStaticMethod(miuiInputCls, "getInstance") ?: return@safeRun
            val ok = runCatching {
                Reflect.callMethod(instance, "requestRedirect", downEvent)
            }.isSuccess
            if (!ok) {
                val motionId = runCatching { Reflect.getIntField(downEvent, "mId") }.getOrDefault(0)
                if (motionId != 0) {
                    Reflect.callMethod(instance, "requestRedirect", motionId)
                }
            }
        }
    }

    private fun currentScreenSize(view: View): Pair<Int, Int> {
        // displayMetrics is the same coordinate space as MotionEvent.rawX/rawY. WindowMetrics is
        // not: on this foldable the inner panel reports install-orientation bounds (2364x1672) while
        // touches arrive in the 1672-wide space, which put the right-edge band at x>=2320 and made
        // every swipe near x=1670 get rejected.
        val dm = view.resources.displayMetrics
        if (dm.widthPixels > 0 && dm.heightPixels > 0) {
            return dm.widthPixels to dm.heightPixels
        }
        val bounds = view.context.getSystemService(WindowManager::class.java)
            ?.currentWindowMetrics?.bounds
        val w = bounds?.width()?.takeIf { it > 0 } ?: view.width
        val h = bounds?.height()?.takeIf { it > 0 } ?: view.height
        return w to h
    }

    private class EdgeStubWindowView(
        context: Context,
        val side: EdgeSide,
    ) : View(context) {

        private var insetsListenerProxy: Any? = null
        private val tempExclusion = Region()
        private val tempHandleRect = Rect()
        private val screenLoc = IntArray(2)

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            attachInsetsListener()
        }

        fun detachFromWindowManager(wm: WindowManager) {
            detachInsetsListener()
            runCatching { wm.removeViewImmediate(this) }
        }

        private fun attachInsetsListener() {
            if (insetsListenerProxy != null) return
            EdgeLog.safeRun("EdgeStubWindowView.attachInsets") {
                val cls = Reflect.findClass(
                    "android.view.ViewTreeObserver\$OnComputeInternalInsetsListener",
                    null,
                ) ?: return@safeRun
                val proxy = Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, method, args ->
                    if (method.name == "onComputeInternalInsets" && args != null && args.isNotEmpty()) {
                        args[0]?.let { updateInternalInsets(it) }
                    }
                    null
                }
                Reflect.callMethod(viewTreeObserver, "addOnComputeInternalInsetsListener", proxy)
                insetsListenerProxy = proxy
            }
        }

        private fun detachInsetsListener() {
            val proxy = insetsListenerProxy ?: return
            insetsListenerProxy = null
            runCatching {
                if (viewTreeObserver.isAlive) {
                    Reflect.callMethod(viewTreeObserver, "removeOnComputeInternalInsetsListener", proxy)
                }
            }
        }

        private fun updateInternalInsets(insetsInfo: Any) {
            EdgeLog.safeRun("EdgeStubWindowView.computeInsets") {
                Reflect.callMethod(insetsInfo, "setTouchableInsets", TOUCHABLE_INSETS_REGION)
                val touchableRegion =
                    Reflect.getObjectField(insetsInfo, "touchableRegion") as? Region ?: return@safeRun

                val config = resolveCurrent(ConfigBridge.currentConfig).config
                val res = resources
                val isLandscape = effectiveLandscape(res)
                if (width <= 0 || isGuardBlocked(config, isLandscape, side)) {
                    touchableRegion.setEmpty()
                    return@safeRun
                }

                val (screenW, screenH) = currentScreenSize(this)
                if (screenH <= 0) {
                    touchableRegion.setEmpty()
                    return@safeRun
                }

                val handle = config.handleFor(side)
                val (topF, bottomF) = handle.computeVerticalBoundsPx(screenH)
                val hT = topF.roundToInt().coerceIn(0, screenH)
                val hB = bottomF.roundToInt().coerceIn(hT, screenH)
                val handleW = (handle.widthDp * res.displayMetrics.density).roundToInt()
                    .coerceIn(1, width)

                if (hB <= hT) {
                    touchableRegion.setEmpty()
                    return@safeRun
                }

                if (side == EdgeSide.LEFT) {
                    tempHandleRect.set(0, hT, handleW, hB)
                } else {
                    tempHandleRect.set((width - handleW).coerceAtLeast(0), hT, width, hB)
                }
                touchableRegion.set(tempHandleRect)

                getLocationOnScreen(screenLoc)
                val offsetX = if (screenLoc[0] == 0 && side == EdgeSide.RIGHT) {
                    screenW - width
                } else {
                    screenLoc[0]
                }
                val offsetY = screenLoc[1]

                synchronized(exclusionLock) {
                    tempExclusion.set(restrictedExclusion)
                }
                if (!tempExclusion.isEmpty) {
                    tempExclusion.translate(-offsetX, -offsetY)
                    touchableRegion.op(tempExclusion, Region.Op.DIFFERENCE)
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val action = event.actionMasked
            val (screenW, screenH) = currentScreenSize(this)
            val res = resources
            val density = res.displayMetrics.density
            val isLandscape = effectiveLandscape(res)

            return when (action) {
                MotionEvent.ACTION_DOWN -> {
                    val effectiveConfig = resolveCurrent(ConfigBridge.currentConfig).config
                        .forPanel(innerPanel = isLargePanel(res))
                    activeStreamConfig = effectiveConfig
                    val accepted = session.onActionDown(
                        event = event,
                        side = side,
                        screenW = screenW,
                        screenH = screenH,
                        density = density,
                        isLandscape = isLandscape,
                        config = effectiveConfig,
                        anchorView = this,
                        extraBlocked = isExtraBlocked(),
                    )
                    if (loggedFirstTouch.compareAndSet(false, true)) {
                        EdgeLog.i("SystemUI stub received first touch on $side (accepted=$accepted)")
                    }
                    if (!accepted) {
                        // One line per rejection so a "gestures stopped working" report can be
                        // diagnosed from logcat without guessing which gate refused the touch.
                        EdgeLog.d(
                            "stub DOWN rejected side=$side x=${event.rawX} y=${event.rawY} " +
                                "screen=${screenW}x$screenH d=$density land=$isLandscape " +
                                "master=${effectiveConfig.masterEnabled} " +
                                "handleW=${side?.let { effectiveConfig.handleFor(it).widthDp }} " +
                                "handleEnabled=${side?.let { effectiveConfig.handleFor(it).enabled }} " +
                                "landBlocked=${isLandscape && effectiveConfig.disableInLandscape} " +
                                "ctxNull=${appContextRef == null} " +
                                "keyguard=${keyguardManager?.isKeyguardLocked} " +
                                "gestureNav=${appContextRef?.let { SystemGestureGuard.isSystemGestureNavEnabled(it) }}",
                        )
                        requestRedirect(event)
                    }
                    true
                }

                MotionEvent.ACTION_MOVE ->
                    session.onActionMove(event, screenW, screenH, density, isLandscape, activeStreamConfig)

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    session.onActionUpOrCancel(event, screenW, screenH, density, isLandscape, activeStreamConfig)

                else -> false
            }
        }
    }
}
