<p align="center">
  <img src="docs/assets/banner.png" alt="HyperEdge" width="100%">
</p>

<p align="center">
  Swipe from the left or right edge of your HyperOS screen to run quick actions in 3 directions.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/libxposed-API%20102-0D84FF?style=flat-square" alt="libxposed API 102">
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

- **3 Directions per Edge:** Assign separate actions to **Straight**, **Swipe Up**, and **Swipe Down** on both Left and Right edges.
- **19 Built-in Actions:** Back, Home, Recents, Previous App, Open Any App (searchable app picker), Notifications, Control Center, Floating Window, One-Handed Mode, Split Screen, Lock Screen, Screenshot, Flashlight, Play/Pause, Next & Previous Track, Volume Panel, Sound Mode, and Auto-Rotate.
- **Built for HyperOS:** Native HyperOS edge wave & arrow animations, respects HyperOS Sidebar, docked Floating Windows, and Lock Screen, and automatically collapses an open Notification Shade or Control Center before navigation/app actions.
- **Gesture Safety Guard:** Automatically pauses hooks if you switch back to 3-button navigation and alerts you in the app.
- **Live Preview & Controls:** Adjust handle width, height, position, opacity, swipe distance, angle, vibration, and swipe labels with live preview.

---

## Download & Setup

[![Download Latest APK](https://img.shields.io/github/v/release/Ziadzero0/HyperEdge?style=flat-square&label=Download&color=16A34A)](https://github.com/Ziadzero0/HyperEdge/releases/latest)

1. Download and install the latest APK from [Releases](https://github.com/Ziadzero0/HyperEdge/releases/latest).
2. Enable **HyperEdge** in your **libxposed API 102** manager (e.g. [**Vector**](https://github.com/JingMatrix/Vector) or modern LSPosed) and select:
   - **System UI** (`com.android.systemui`)
   - **System Launcher / POCO Launcher** (`com.miui.home` / `com.mi.android.globallauncher`)
3. Restart **System UI & Launcher** once using the top-bar restart button (or reboot). Updates support `autoHotReload`.

*Requires Android **13+** running **HyperOS** (tested on HyperOS 3 / Android 16).*

---

<details>
<summary>Technical Notes &amp; Building</summary>

- **libxposed API 102 module (`HyperEdgeModule`):** Configured via `META-INF/xposed/*` (`minApiVersion=102`, `exceptionMode=protective`, `autoHotReload=true`) with `RemotePreferences` for cross-process live config sync and `SystemGestureGuard` to skip hook injection when 3-button navigation is enabled.
- **Native `GestureStubView` host:** Gesture capture, composite `TouchableRegion` sizing, and 120Hz bezel visuals run inside HyperOS / POCO Launcher's `GestureStubView` (below `DockAssistantView` and `MiuiBubbles`, with zero global SPY input monitors and zero `system_server` hooks).
- **Lightweight SystemUI executor:** `com.android.systemui` only receives committed non-Back actions via foreground broadcast to invoke native system controllers and auto-collapse open shades cleanly.
- **Signing:** Release builds sign with `RELEASE_KEYSTORE_*` environment variables (CI) or `~/.signing/hyperedge-signing.properties` (local), falling back to the debug keystore if unconfigured.

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

</details>

## License

[MIT License](LICENSE) · Developed by [**ziadzero**](https://github.com/Ziadzero0)
