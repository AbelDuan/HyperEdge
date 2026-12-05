# HyperEdge

LSPosed module that adds 3-direction edge swipe gestures (straight, up, down) to HyperOS while keeping HyperOS's native edge look, cancel behavior, and Sidebar priority intact.

## Features
- **3 directions per edge:** independent Left and Right handles with Straight, Swipe Up, and Swipe Down actions.
- **Native HyperOS look & feel:** uses HyperOS's own edge wave & arrow visuals with real-time angle rotation and native pull-back cancel.
- **HyperOS actions:** Back, Home, Recents, Previous App, Notifications, Control Center, Floating Window, One-Handed Mode, Split Screen, Lock Screen, Screenshot.
- **Built-in compatibility fixes:**
  - Keeps HyperOS's overlay shield active so swipes never leak touches or hide the keyboard prematurely.
  - Yields automatically to HyperOS's Sidebar (`sidebar_bounds`) region.
  - Eliminates the Recents touch-input delay after opening Recents via commands.
  - No `system_server` hooks.

## Requirements
- HyperOS (tested on HyperOS 3 / Android 16)
- LSPosed Framework
- Scopes in LSPosed Manager:
  - `com.android.systemui`
  - `com.miui.home` and/or `com.mi.android.globallauncher`

## Build
```bash
# Unit tests
gradle :app:testDebugUnitTest

# Release APK (R8 shrunk, ~1.9 MB)
gradle :app:assembleRelease
```

Release builds automatically sign with `HYPEREDGE_SIGNING_FILE` (or `~/.signing/hyperedge-signing.properties`) when present, and fall back to the debug key otherwise.

## Developer
- **ziadzero** — https://github.com/Ziadzero0/HyperEdge
