<p align="center">
  <img src="docs/assets/banner.png" alt="HyperEdge" width="100%">
</p>

<p align="center">
  3-direction edge swipe gestures integrated natively into HyperOS's GestureStubView with native bezel visuals and zero <code>system_server</code> hooks.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/libxposed-API%20102-0D84FF?style=flat-square" alt="libxposed API 102">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-4285F4?style=flat-square" alt="MIT License"></a>
  <a href="https://github.com/Ziadzero0/HyperEdge/releases"><img src="https://img.shields.io/badge/Release-Stable-16A34A?style=flat-square" alt="Stable"></a>
</p>

---

## What It Does

- **3 Directions per Edge:** Configure independent **Left** and **Right** handles with **Straight**, **Swipe Up**, and **Swipe Down** actions.
- **Native HyperOS Visuals & Feel:** Uses HyperOS's own edge wave and arrow graphics with smooth directional rotation and pull-back cancellation.
- **19 Quick Actions:** Back, Home, Recents, Previous App, Custom App Launcher (with searchable app picker), Notifications, Control Center, Floating Window, One-Handed Mode, Split Screen, Lock Screen, Screenshot, Flashlight, Play/Pause, Next Track, Previous Track, Volume Panel, Ringer Mode, and Auto-Rotate.
- **Smart Shade Handling:** Automatically collapses an open Notification Shade or Control Center before navigation, window, and app actions, smoothly cross-switches between Notifications and Control Center, and keeps quick toggles and media controls working on top.
- **System Gesture Safety Guard:** Automatically skips hook injection when system full-screen gestures are disabled (3-button navigation) and alerts you in the app.
- **Modern libxposed API 102:** Built on `io.github.libxposed:api:102.0.0` with `RemotePreferences` live sync, protective exception mode, live framework info, and `autoHotReload` support.
- **Native HyperOS Integration:** Hooks directly into Launcher's `GestureStubView` so docked Floating Windows, HyperOS Sidebar, app gesture-exclusion zones, lockscreen, keyboard edges, taps, and vertical edge scrolling behave identically to stock HyperOS—plus a fix for the Recents touch delay.
- **Live Settings & Preview:** Interactive edge & angle preview, HyperOS-style sliders with one-tap default reset, and quick SystemUI/Launcher restart from the top bar.

---

## Download

[![Download Latest APK](https://img.shields.io/github/v/release/Ziadzero0/HyperEdge?style=flat-square&label=Download&color=16A34A)](https://github.com/Ziadzero0/HyperEdge/releases/latest)

Get the latest APK from [Releases](https://github.com/Ziadzero0/HyperEdge/releases/latest).

## Requirements

- Android **13+** running **HyperOS** (tested on HyperOS 3 / Android 16)
- A **libxposed API 102** framework (e.g. [**Vector**](https://github.com/JingMatrix/Vector) or modern LSPosed) activated on:
  - `com.android.systemui`
  - `com.miui.home` and/or `com.mi.android.globallauncher`

---

<details>
<summary>Technical Notes &amp; Building</summary>

- **libxposed API 102 module (`HyperEdgeModule`):** Configured via `META-INF/xposed/*` with `RemotePreferences` for cross-process live config sync, `autoHotReload=true` via atomic hook replacement, and `SystemGestureGuard` to skip hooks when 3-button navigation is enabled.
- **Native `GestureStubView` host:** Gesture capture, composite `TouchableRegion` sizing, and 120Hz bezel visuals run inside HyperOS / POCO Launcher's `GestureStubView` (below `DockAssistantView` and `MiuiBubbles`, with zero global SPY input monitors and zero `system_server` hooks).
- **Lightweight SystemUI executor:** `com.android.systemui` only receives committed non-Back actions via foreground broadcast to invoke native system controllers.
- **Signing:** Release builds sign with `RELEASE_KEYSTORE_*` environment variables (CI) or `~/.signing/hyperedge-signing.properties` (local), falling back to the debug keystore if unconfigured.

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

</details>

## License

[MIT License](LICENSE) · Developed by [**ziadzero**](https://github.com/Ziadzero0)
