<p align="center">
  <img src="docs/assets/banner.png" alt="HyperEdge" width="100%">
</p>

<p align="center">
  Swipe from the left or right edge of your HyperOS screen to run quick actions in 3 directions.
</p>

> **YG fork:** this repository tracks [Ziadzero0/HyperEdge](https://github.com/Ziadzero0/HyperEdge) and adds a native
> HyperOS Sidebar action plus an upstream rebase workflow — see [docs/FORK.md](docs/FORK.md).

<p align="center">
  <img src="https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/libxposed-API%20102-0D84FF?style=flat-square" alt="libxposed API 102">
  <a href="https://modules.lsposed.org/module/io.github.ziadzero0.hyperedge/"><img src="https://img.shields.io/badge/LSPosed%20Repo-Official-7B61FF?style=flat-square" alt="LSPosed Modules Repo"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-4285F4?style=flat-square" alt="MIT License"></a>
  <a href="https://github.com/Ziadzero0/HyperEdge/releases"><img src="https://img.shields.io/badge/Release-Latest-16A34A?style=flat-square" alt="Latest Release"></a>
</p>

---

## See It in Action

<p align="center">
  <table>
    <tr>
      <td align="center" width="50%">
        <img src="docs/assets/demo-gestures.webp" alt="3-direction edge swipe demo" width="340">
        <br>
        <sub><b>3-direction swipe &amp; pull-back cancel</b></sub>
      </td>
      <td align="center" width="50%">
        <img src="docs/assets/demo-sidebar.webp" alt="HyperOS Sidebar compatibility demo" width="340">
        <br>
        <sub><b>Works naturally with HyperOS Sidebar</b></sub>
      </td>
    </tr>
  </table>
</p>

## Screenshots

<p align="center">
  <img src="docs/assets/screenshots.png" alt="HyperEdge screenshots showcase" width="100%">
</p>

## Features

- **Short & Long Swipe (Up to 6 Actions per Edge):** Assign separate Short and Long swipe actions to **Straight**, **Swipe Up**, and **Swipe Down** on both Left and Right edges.
- **Per-App Rules (Disable & Smart Overrides):** Disable HyperEdge completely inside games or drawing apps (yielding full edge touch windows back to the app), disable Left or Right edge independently, override landscape behavior, or customize specific short/long actions while inheriting everything else from global settings — with **All / Games / Configured** filters, zero polling (`ITaskStackListener`), and zero user-app hooks.
- **22 Built-in Actions:** Back, Home, Recents, Previous App, Assistant, Circle to Search, Open Any App (searchable app picker), Notifications, Control Center, Floating Window, One-Handed Mode, Split Screen, **Sidebar**, Lock Screen, Screenshot, Flashlight, Play/Pause, Next & Previous Track, Volume Panel, Sound Mode, and Auto-Rotate.
- **Native HyperOS Sidebar action (this fork):** one swipe now *summons* the system "侧边应用栏" (GlobalDock) instead of only staying out of its way. See [docs/FORK.md](docs/FORK.md) for the call path and the two ROM anchors it depends on.
- **Built for HyperOS:** Native HyperOS edge wave & arrow animations with authentic HyperOS haptic feedback, respects HyperOS Sidebar, docked Floating Windows, and Lock Screen, and automatically collapses an open Notification Shade or Control Center before navigation/app actions.
- **Live Diagnostics, Rootless Restart & Strict Scope:** Actionable health banners explain missing scopes (with 1-tap `requestScope`), pending restarts, stale updates (with flicker-free **Hot Reload**), or 3-button nav blockers; active `SystemUI` & `Launcher` processes support rootless restart, strict `staticScope=true` (never touches `System Framework`), and a copyable Diagnostics screen.
- **Live 1:1 Edge Preview & Update Checker:** Adjust handle width, height, position, opacity, screen-width `%` swipe distances (`8%–45%` / `20%–80%`), `15°–65°` diagonal angle, vibration, and swipe labels with direct edge preview, plus a lightweight check-only GitHub release notifier (with optional Beta channel).

---

## Download & Setup

[![Download Latest APK](https://img.shields.io/github/v/release/Ziadzero0/HyperEdge?style=flat-square&label=Download&color=16A34A)](https://github.com/Ziadzero0/HyperEdge/releases/latest)

1. Download and install the latest APK from [GitHub Releases](https://github.com/Ziadzero0/HyperEdge/releases/latest) or directly inside **Vector / LSPosed Store** via the official [LSPosed Modules Repo](https://modules.lsposed.org/module/io.github.ziadzero0.hyperedge/). *(If upgrading from v1.2.0 or earlier, uninstall `com.ziadzero.hyperedge` first since the package ID changed to `io.github.ziadzero0.hyperedge`.)*
2. Enable **HyperEdge** in your **libxposed API 102** manager (e.g. [**Vector**](https://github.com/JingMatrix/Vector) or modern LSPosed) and verify its static scope targets:
   - **System UI** (`com.android.systemui`)
   - **System Launcher / POCO Launcher** (`com.miui.home` / `com.mi.android.globallauncher`)
3. Restart **System UI & Launcher** once (future restarts and `autoHotReload` updates work without root).

*Requires Android **13+** running **HyperOS** (tested on HyperOS 1–3; includes experimental native SystemUI host support for HyperOS 4+).*

---

<details>
<summary>Technical Notes &amp; Building</summary>

- **libxposed API 102 module (`HyperEdgeModule`):** Package ID `io.github.ziadzero0.hyperedge`, configured via `META-INF/xposed/*` (`minApiVersion=102`, `staticScope=true`, `exceptionMode=protective`, `autoHotReload=true`) with `RemotePreferences` for cross-process config sync and a separate authenticated control plane (`hyperedge_control`) for live IPC diagnostics and rootless process restart.
- **Dual Host & Event-Driven Foreground Tracking (see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)):** Runs inside HyperOS / POCO Launcher's native `GestureStubView` on HyperOS 1–3, and falls back to native SystemUI `TYPE_DISPLAY_OVERLAY` gesture stub windows (`type=2026` / `2027`) on HyperOS 4+. When Per-App rules are active, `ForegroundAppTracker` listens to `ITaskStackListener` events on a background thread (zero polling, zero hooks in third-party apps).
- **Modular SystemUI Executor:** `com.android.systemui` receives committed non-Back actions via foreground broadcast to invoke native system controllers and auto-collapse open shades cleanly.
- **Signing:** Release builds sign with `RELEASE_KEYSTORE_*` environment variables (CI) or `~/.signing/hyperedge-signing.properties` (local), falling back to the debug keystore if unconfigured.

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

</details>

## License

[MIT License](LICENSE) · Developed by [**ziadzero**](https://github.com/Ziadzero0)
