# Changelog

## v1.2.0

- **Modern libxposed API 102 Migration:** Replaced legacy Xposed (`xposed_init` / `MODE_WORLD_READABLE`) with official `io.github.libxposed:api:102.0.0` and `service:102.0.0`, `META-INF/xposed/*` metadata, `XposedService` + `RemotePreferences` live sync, protective exception mode, live framework status in Info, and `autoHotReload=true` (`onHotReloading` / `onHotReloaded` with atomic hook replacement).
- **Smart Shade Auto-Collapse:** Automatically collapses an open Notification Shade or Control Center before navigation, window, and app actions, smoothly cross-switches between Notifications and Control Center, and keeps quick utility actions (Lock Screen, Screenshot, Flashlight, Media, Volume, Ringer, Auto-Rotate) working directly on top.
- **System Gesture Navigation Safety Guard:** Skips injecting all SystemUI and Launcher hooks when system full-screen gestures are disabled (3-button navigation) and displays a clear warning banner inside HyperEdge.
- **8 New Actions & Custom App Launcher:** Added Custom App Launcher (`LAUNCH_APP`) with a searchable installed-app picker, plus Flashlight, Play/Pause, Next Track, Previous Track, Volume Panel, Ringer Mode, and Auto-Rotate (19 total actions).

## v1.1.0

- Migrated edge gesture capture and 120Hz bezel visuals from SystemUI's global SPY monitor directly into HyperOS / POCO Launcher's native `GestureStubView`.
- Inherits native HyperOS WindowManager Z-order so docked Floating Windows (`MiuiBubbles`) and HyperOS Sidebar (`DockAssistantView`) always take priority automatically.
- Inherits native `SystemGestureExclusionListener`, lockscreen/status-bar blocking, and `libmiinputflinger` tap, long-press, and vertical scroll passthrough.
- Added composite `TouchableRegion` sizing (`StubRegionCalculator`) so custom handle width and vertical placement merge cleanly with stock back gestures.
- Simplified `SystemUiHook` to a lightweight foreground action receiver and executed Back natively via `GestureStubView.injectBackKeyEvent`.

## v1.0.0

- Initial public release of HyperEdge (`com.ziadzero.hyperedge`).
- 3-direction edge gestures (Straight, Swipe Up, Swipe Down) on both Left and Right edges.
- Native HyperOS bezel wave & arrow visuals with real-time angle rotation and pull-back cancellation.
- 12 built-in actions including Back, Home, Recents, Previous App, Notifications, Control Center, Floating Window, One-Handed Mode, Split Screen, Lock Screen, and Screenshot.
- Automatic priority yielding for HyperOS Sidebar (`sidebar_bounds`) and command-triggered Recents touch delay fix.
- HyperOS 3 settings UI with live interactive preview, capsule sliders, and quick SystemUI / Launcher restart.
