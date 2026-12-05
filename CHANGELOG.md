# Changelog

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
