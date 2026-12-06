# HyperEdge Architecture

HyperEdge is a native HyperOS edge-gesture Xposed module (**libxposed API 102**, `applicationId = io.github.ziadzero0.hyperedge`, Kotlin namespace `com.ziadzero.hyperedge`) designed around clean separation between pure-Kotlin gesture logic, dual platform hosts (HyperOS 1–3 vs HyperOS 4+), action executors, and the Jetpack Compose settings app.

## Package Layout

```
com.ziadzero.hyperedge/
├── core/
│   ├── config/          # EdgeConfig, HandleConfig, EdgePrefs (JSON serialization & defaults)
│   ├── gesture/         # Pure-Kotlin GestureEngine, EdgeHitTest, StubRegionCalculator, guards
│   └── model/           # EdgeSide, GestureDirection, SwipeLength, EdgeAction
├── ui/
│   ├── theme/           # HyperOS-inspired Material 3 theme & custom palette tokens
│   ├── components/      # Reusable pickers, sliders, cards, banners, phone preview, icons
│   ├── MainActivity.kt  # XposedService binding & RemotePreferences sync
│   ├── EdgeSettingsScreen.kt
│   └── InfoScreen.kt    # Live LSPosed/Vector API status & active host diagnostics
└── xposed/
    ├── host/            # EdgeGestureSessionController (shared stream, haptics & overlays)
    ├── launcher/        # HyperOS 1–3 Launcher GestureStubView + Recents fixes
    ├── systemui/        # SystemUiHook, SystemUiGestureStubHost (HyperOS 4+), HyperActionExecutor
    ├── actions/         # Domain modules: PanelController, NavigationWindowActions,
    │                    # AssistActions, MediaAndToolActions, SingletonHookSupport
    └── overlay/         # Native EdgeGestureIndicatorView & EdgeHandlePreviewView
```

## Dual Host Architecture

`HyperOsHostMode.shouldHostInSystemUi()` selects the gesture host dynamically at runtime:

- **HyperOS 1–3 (`LauncherGestureStubHook`):** Hooks `GestureStubView` and `GesturesBackTouchProcessor` inside `com.miui.home` / `com.mi.android.globallauncher`. Unmatched touches fall through or redirect via `RedirectionHelper`; committed actions run natively (`BACK`) or dispatch to `SystemUI` via foreground broadcast.
- **HyperOS 4+ (`SystemUiGestureStubHost`):** `com.miui.home` on HyperOS 4+ has no Java DEX, so `com.android.systemui` natively hosts `TYPE_DISPLAY_OVERLAY` (`type = 2026`, `layer = 291000`, falling back to `2027`) `"GestureStubLeft"` / `"GestureStubRight"` windows with dynamic `TouchableRegion`, `ISystemGestureExclusionListener`, 200ms stationary hold redirection, and `MiuiInputManager.requestRedirect()`.

Both hosts delegate touch-stream processing, single-tick HyperOS haptic gating (`SystemHapticFeedback`), and overlay rendering to **`EdgeGestureSessionController`** and **`EdgeHitTest`**, eliminating duplicated gesture logic.

## libxposed API 102 & Hot Reload Lifecycle

- Hooks register via `HookRegistry` with deterministic hook IDs (`launcher.stub.*`, `sysui.*`).
- On **`onHotReloading`**: captured `SystemUI` controller references (`PanelController`, `NavigationWindowActions`, `AssistActions`) and `Launcher` context/looper/stub refs are saved to `savedInstanceState`; overlays detach cleanly and `HookRegistry` prepares handles for transfer.
- On **`onHotReloaded`**: existing hooks are atomically swapped in place via `HookHandle.replaceHook(hooker)`, stale handles are unhooked via `finishAndUnhookStale()`, and hosts resume immediately without restarting `SystemUI` or `Launcher`.

## Feature Extension Points

- **Long Swipe (`SwipeLength`):** Active across `EdgeConfig`, `GestureEngine` (screen-width percentage thresholds with 2.5% hysteresis), `EdgeGestureSessionController`, `EdgeGestureIndicatorView`, and `InteractivePhonePreview`, supporting up to 6 actions per edge on both HyperOS 1–3 and HyperOS 4+.
- **Per-App Blacklist & Overrides (Planned):** `EdgeHitTest.isPointInActiveHandle(..., extraBlocked)` and `EdgeGestureSessionController.onActionDown(..., extraBlocked)` provide a single choke point to evaluate foreground package rules.
- **Settings Backup / Restore (Planned):** `EdgeConfig.toJson()` / `fromJson()` provide a versioned JSON schema ready for user export/import.
