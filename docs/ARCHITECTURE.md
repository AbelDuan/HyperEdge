# HyperEdge Architecture

HyperEdge is a native HyperOS edge-gesture Xposed module (**libxposed API 102**, `applicationId = io.github.ziadzero0.hyperedge`, Kotlin namespace `com.ziadzero.hyperedge`) designed around clean separation between pure-Kotlin gesture logic, dual platform hosts (HyperOS 1–3 vs HyperOS 4+), action executors, and the Jetpack Compose settings app.

## Package Layout

```
com.ziadzero.hyperedge/
├── core/
│   ├── config/          # EdgeConfig, HandleConfig, AppRule, EdgeConfigResolver, EdgePrefs
│   ├── gesture/         # Pure-Kotlin GestureEngine, EdgeHitTest, StubRegionCalculator, guards
│   ├── health/          # ModuleScopePolicy, HostDiagnosticSnapshot, ModuleHealthEvaluator
│   ├── ipc/             # Authenticated control-plane contract (HostIpcContract)
│   ├── update/          # SemanticVersion & GitHub release selection logic
│   └── model/           # EdgeSide, GestureDirection, SwipeLength, EdgeAction
├── service/             # XposedServiceController, HostControlCoordinator, GitHubUpdateChecker
├── ui/
│   ├── theme/           # HyperOS-inspired Material 3 theme & custom palette tokens
│   ├── components/      # Reusable pickers, sliders, cards, banners, phone preview, icons
│   ├── MainActivity.kt  # Thin host wiring service coordinators into Compose state
│   ├── EdgeSettingsScreen.kt
│   ├── PerAppRulesScreen.kt  # Searchable app/game rules list (Launcher + Home targets)
│   ├── AppRuleEditorScreen.kt # Per-app mode (Inherit / Disable / Custom) & action overrides
│   ├── InfoScreen.kt    # LSPosed status, diagnostics entry & check-only GitHub updater
│   └── DiagnosticsScreen.kt # Live target PIDs, IPC pong telemetry, and hook error logs
└── xposed/
    ├── diagnostics/     # HostDiagnostics bounded ring buffer & hook failure tracker
    ├── ipc/             # HostIpcEndpoint (verified PING diagnostics & rootless RESTART_SELF)
    ├── host/            # EdgeGestureSessionController & event-driven ForegroundAppTracker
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

## Scope, Authenticated Rootless Restart & Diagnostics

- **Strict Static Scope (`staticScope=true`):** Declares `com.android.systemui`, `com.miui.home`, and `com.mi.android.globallauncher` so LSPosed/Vector managers lock the scope list and never surface System Framework (`system_server`).
- **Control Plane (`hyperedge_control`):** Separate from user preferences (`hyperedge_prefs`), holds a 256-bit random `ipc_secret` readable only by hooked processes via `RemotePreferences`. `HostIpcEndpoint` verifies commands in constant time for live `PING` snapshots (`HostDiagnostics` 30-event ring buffer) and rootless `RESTART_SELF` (`Process.killProcess`), with `su` fallback only if hosts have not yet loaded.
- **Prioritized Health & Check-Only Updater:** `ModuleHealthEvaluator` surfaces exact actionable failures (`ScopeIncomplete` via `XposedService.requestScope`, `UpdateReloadRequired` via `hotReloadModule`, `SystemGesturesDisabled`, or `HookDegraded`). `GitHubUpdateChecker` uses ETag-cached GitHub API checks (`INTERNET` permission only) to open release notes in the browser.

## Feature Extension Points

- **Long Swipe (`SwipeLength`):** Active across `EdgeConfig`, `GestureEngine` (screen-width percentage thresholds with 2.5% hysteresis), `EdgeGestureSessionController`, `EdgeGestureIndicatorView`, and `InteractivePhonePreview`, supporting up to 6 actions per edge on both HyperOS 1–3 and HyperOS 4+.
- **Per-App Rules (`AppRule`, `EdgeConfigResolver`, `ForegroundAppTracker`):** Event-driven foreground tracking via `ITaskStackListener` (zero polling, only active when rules exist, ignores transient `com.android.systemui`) resolves per-app `DISABLE` (shrinking stub `TouchableRegion` and hiding edge previews back to native system handling) and `CUSTOM` (edge disables, landscape override, and inherited per-direction short/long overrides).
- **Settings Backup / Restore (Planned):** `EdgeConfig.toJson()` / `fromJson()` provide a versioned JSON schema ready for user export/import.
