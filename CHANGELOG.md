# Changelog

## v1.4.0-fork.223

### 侧边栏方向修复
- **从哪边滑出，就从哪边呼出**：`Sidebar` 动作传给 `DockSidebarBridge` 的锚点，之前取的是
  最后一帧触摸位置（`lastTouchRawX/Y`）。长滑需要拖到约 49.9% 参考宽度，抬手点经常越过
  屏幕中线；桥接按 `anchorX < 屏宽 / 2` 选边时就会选成对侧。
- 现在 `GestureEngine` 把 **ACTION_DOWN 的落指点**作为 `anchorX / anchorY` 随
  `GestureEvent.Commit` 带出，会话控制器传给 `HyperActionExecutor`，侧边栏锚条按起手边
  与起手高度定位。左右边缘、内外屏都在按下瞬间定边，不受拖到哪里松手影响。
- `Touchpad` 动作共用同一锚点，行为一并改为起手边/起手位置。
- Launcher 宿主（HyperOS 1–3）经广播转发动作时补带 `anchor_x` / `anchor_y` extra，
  SystemUI 动作接收端读取后传给 `HyperActionExecutor`。

## v1.4.0-fork.222

### New Features
- **Virtual Touchpad action (`TOUCHPAD`):** sends a `com.mitp.pad.action.CONTROL` broadcast to
  MiniTouchpad with the current edge touch anchor X/Y. Same side toggles the pad off, the
  opposite side moves it there; first invocation while off opens it at the touch position.
- Coordinates come from the existing `lastTouchRawX/lastTouchRawY`; no extra permission or
  polling is added.

## v1.4.0

### New Features
- **Per-App Rules (Disable & Smart Inheritance Overrides):**
  - Event-driven foreground app tracker (`ITaskStackListener` via `ActivityTaskManager`, zero polling, zero user-app hooks, activated only when rules exist and ignores transient `com.android.systemui` shades).
  - Supports **Disable** mode (yields edge touch windows back to the system/app and hides edge previews automatically) and **Custom** mode with independent Left/Right edge toggles, Landscape overrides (`Inherit` / `Disable` / `Always on`), and partial Short/Long action overrides that inherit everything else from global settings.
  - Searchable Per-App list with **All / Games / Configured** filters (including Home Screen launchers via manifest `CATEGORY_HOME` query).
- **Rootless Restart & Live Hot Reload:** Added an authenticated control plane (`hyperedge_control` with a per-install 256-bit `ipc_secret`) allowing `SystemUI` and `Launcher` to restart themselves cleanly without root once hooks are loaded (`su` kept as first-activation fallback), plus 1-tap flicker-free **Hot Reload** (`XposedService.hotReloadModule`).
- **Actionable Health Checks & Diagnostics Screen:** Replaced silent failures with prioritized status banners (missing scope with 1-tap `requestScope()`, restart needed, stale hooks after update, 3-button nav shortcut, and hook failure summaries) alongside a dedicated **Diagnostics** screen showing live IPC Ping-Pong telemetry, target PIDs, stub attachment/window type (`2026`/`2027`), active foreground package, bounded error history, and **Copy report**.
- **Check-Only GitHub Update Checker:** Added a lightweight `ETag`-cached update checker (`INTERNET` permission only, no in-app installer) with automatic 12-hour checks, manual check in Info, optional Beta prerelease toggle, version skip, and direct browser link to GitHub Releases.

### Fixes
- **Fixed System Framework Appearing in Scope:** Switched `META-INF/xposed/module.prop` to `staticScope=true` so LSPosed and Vector lock the scope strictly to `System UI` and `System / POCO Launcher` without listing `System Framework`.
- **Fixed Silent Hook / Init Failures & Transient Error Banner Noise:** Hook registration and window attachment failures are now captured by `HostDiagnostics` and surfaced in Diagnostics, while transient runtime errors no longer leave healthy status banners stuck in a warning state.
- **Fixed Custom Per-App Mode Resetting When Empty:** Kept `Custom` rule mode selectable locally inside `AppRuleEditorScreen` until overrides are added, while pruning empty no-op rules cleanly on save.

## v1.3.0

- **Package ID Migration (`io.github.ziadzero0.hyperedge`):** Changed `applicationId` from `com.ziadzero.hyperedge` to `io.github.ziadzero0.hyperedge` for official LSPosed Modules Repo compatibility. If upgrading from `v1.2.0` or earlier, uninstall the old package first, install `v1.3.0`, and re-enable HyperEdge in LSPosed / Vector.
- **Long Swipe (Up to 6 Actions per Edge):** Added independent Short and Long swipe actions across all 3 directions on both Left and Right edges, complete with a violet Long swipe indicator, live phone preview toggle, and independent haptic tick.
- **Screen-Width Percentage Distances & Wide Diagonal Angles:** Replaced hardcoded `dp` trigger thresholds with screen-width `%` sliders (`8%–45%` short, `20%–80%` long) with automatic JSON migration from legacy configs, widened diagonal angle support to `15°–65°`, added density-independent fast-flick detection, and restored direct 1:1 physical-edge live preview overlays.
- **2 New Actions & Native HyperOS Haptics:** Added **Assistant** and **Circle to Search** (21 total actions) alongside authentic HyperOS back-gesture haptic feedback (`SystemHapticPolicy` / `SystemHapticFeedback`).
- **Architecture Refactoring & Experimental HyperOS 4 Host:** Unified shared `EdgeHitTest` and `EdgeGestureSessionController`, modularized `xposed/actions/`, added live active host diagnostics to Info, and introduced experimental native SystemUI gesture hosting (`TYPE_DISPLAY_OVERLAY` / `type=2026`, falling back to `2027`) for HyperOS 4+.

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

## v1.4.0-fork.221 (fork)

### 侧边栏呼出修复（HyperOS 更新后 ROM 方法改名）
- 本机系统升级后 `ISidebarOverlay` 的混淆方法换了名字：`showNewDockSidebar` 从 `q7(IIIII)`
  变成 `x7(IIIII)`，`isNewDockShowing` 从 `C1()Z` 变成 `E1()Z`。旧名字找不到 → 抛
  `NoSuchMethodException`，表现为「手势能触发、准备成功（canShow=true），但侧边栏弹不出来」。
- 修复：`DockSidebarBridge` 改为按**方法名候选列表 + 签名**匹配（`q7`/`x7`、`C1`/`E1`），
  这样 ROM 下次再改名只需在候选表里加一个名字，不用改逻辑。

## v1.4.0-fork.214 (fork)

### 版本号改成「上游基线 + fork 构建号」
- 之前 fork 用 2.x 自增，版本号永远高于上游（v1.4.0），任何按版本号比对上游的检查都会得出
  「已是最新」，因此发现不了上游发版。现在 `versionName` 是 `1.4.0-fork.214`：
  **前缀 = 当前基于的上游版本**，`fork.N` 是本 fork 的构建序号。
- `build.gradle.kts` 里 `upstreamBase` 与 `forkBuild` 两个属性分别控制这两段；合入上游新版本时
  只需把 `upstreamBase` 改成新 tag、`forkBuild` 递增，版本号即自动反映"已合入到哪一版"。
- 更新检查拆分：本模块更新看 `AbelDuan/HyperEdge`，**上游更新**看 `Ziadzero0/HyperEdge`
  并与 `UPSTREAM_BASE` 比较，落后时给出可合入的 tag。
- 关于页显示「基于上游 1.4.0」。
- `upstream-check.yml` 增加 tag 对比：上游 release tag 与 `upstreamBase` 不一致时告警。
- 包名保持 `io.github.ziadzero0.hyperedge` 不变，与上游一致（LSPosed 作用域、模块识别不受影响）。

## v2.1.2 (fork)

- **回滚「显示动作图标」：** 指示条上的图标渲染效果不稳定，按需求移除该选项及其绘制路径，
  滑动指示恢复为纯文字徽标（「显示动作名称」保持不变）。相关配置字段、界面开关与矢量转路径
  代码一并删除，避免留下无用分支。

## v2.1.1 (fork)

- **「显示动作图标」选项补上：** 2.1.0 的界面插入没有落地，设置页里看不到开关。
- **改用模块自带矢量图标：** 不再用文字符号，而是把 `HyperIcons`（动作选择器里同一套图标）
  的 `ImageVector` 遍历成 `Path` 后再绘制，所以指示条上的图标与选择器里的图标完全一致，
  也不需要额外的 drawable 或图标字体。

## v2.1.0 (fork)

### 滑动指示支持动作图标
- 新增「显示动作图标」开关（与「显示动作名称」并列）。开启后，滑动时指示条上会画出该动作的
  图形标记：返回 ←、桌面 ⌂、最近任务 ▭、通知 🔔、控制中心 ⚙、小窗 ▣、分屏 ◫、侧边栏 ◨、
  截屏 ⛶、手电 🔦、上一首 ⏮ / 下一首 ⏭ / 播放暂停 ⏯ 等。
- 两个开关可以同时开：图标 + 名称一起显示；也可以只开图标，得到纯图形提示。

## v2.0.2 (fork)

- **外屏单独尺寸真正生效：** `addStubWindow` / `refreshStubWindow` 一直用全局手柄算窗口宽度，
  外屏覆盖只影响了命中判定、没影响窗口本身，所以调「外屏 · 宽度」看着没反应。现在建窗与刷新
  都先按面板合成配置。
- **设置页说明当前屏幕：** 灵敏度区顶部会写明「内外屏共用」还是「只作用于内屏」，
  并提示你在内屏还是外屏；开启外屏覆盖后，全局滑块标签追加「· 内屏」，避免误以为默认值管外屏。

## v2.0.1 (fork)

- **图效与实际阈值不一致：** 手机预览与全屏叠加指示都把「百分比」按当前屏幕宽度画，
  而引擎是按固定的 412dp 基准算实际触发距离。于是设 20% 时，图上看起来比真正需要的滑动
  长约 1.4 倍（内屏更明显）。两处绘制现在与引擎用同一个参考宽度，预览 = 实际。

## v2.0.0 (fork)

### 模板改成独立实体
- 分应用页右上角「模板」进入**模板管理页**：直接「新建模板」→ 命名 → 进入规则编辑器配置
  （边缘开关、横屏策略、动作覆盖都在内）→ 保存。不再需要先配某个应用再另存。
- 模板可随时再点开编辑、删除；删除只清掉应用上的模板标记，不影响应用规则。
- 应用到应用：分应用列表长按多选 → 模板面板里点模板名，即批量套用。

### 游戏模式独立成项
- 模板管理页顶部固定一个「游戏模式」条目，点进去就是一套独立规则
  （`EdgeConfig.gameRule`），不需要先做模板。
- 判定顺序：应用专属规则 → 游戏模式规则 → 游戏模板 → 全局设置。

## v1.9.3 (fork)

- **谁算游戏，两边统一：** 列表原先用启动器返回的 `ApplicationInfo` 判断游戏标记，
  而被 hook 的进程用 `getApplicationInfo()`，两者对同一包可能给出不同结果——
  于是出现「列表显示默认，实际却按游戏模板跑」。现在两侧都读包记录。
- **模板覆盖比较规范化：** 把手写规则与模板规则都 `sanitized()` 后再比较，作为模板来源的应用
  不再因未规范化的字段被判成「自定义」。
- **编辑页模式文案：** 被游戏模板接管时，第一个模式按钮显示「跟随游戏模板」，
  并且默认就选中它，不再看起来像用户已经选过「自定义」。

## v1.9.2 (fork)

- **模板来源应用也显示游戏模板：** 作为游戏模板来源的应用存的是手写规则（没有模板标记），
  列表里一直显示「自定义」。现在内容与游戏模板一致时也算被模板覆盖，显示「游戏 · <模板名>」。
- **编辑页提示：** 打开被游戏模板接管的游戏，顶部会显示「当前由游戏模板「X」接管」，
  并说明选「自定义」会覆盖模板，避免"点进去全是默认、不知道到底生效没"。

## v1.9.1 (fork)

- **模板可命名：** 创建模板时弹出命名框，不再统一叫「我的模板」。
- **游戏应用显示实际规则：** 被游戏模板接管的游戏，行状态从「默认」变为
  「游戏 · <模板名>」，一眼能看出它跑的是哪套规则；有专属规则的应用仍显示自己的状态。

## v1.9.0 (fork)

### 游戏模式可以有独立手势了
- 模板面板里每个模板多了「**用作游戏规则**」开关：指定后，所有被判为游戏的应用
  （系统标记 **或** 你手动标记）在没有专属规则时都会套用这套模板。
- 优先级：**应用专属规则 > 游戏模板 > 全局设置**。
- 系统游戏标记在 host 侧按包名缓存，不额外增加每帧开销。

### 用法
1. 分应用页 → 长按一个已配置的应用 → 模板面板 →「把选中的应用规则存为模板」
2. 同一个面板里给这个模板点「用作游戏规则」
3. 之后所有游戏都按它走；单个游戏想例外，就给它配专属规则，优先级更高

## v1.8.1 (fork)

- **修复：标记为游戏不生效。** 应用列表只在 `appRules` 变化时重建，而游戏标记存在
  `customGamePackages`，因此徽章和「游戏」筛选都不会刷新。列表现在同时以它作为依赖，
  并在渲染时解析「系统标记 或 用户标记」。

## v1.8.0 (fork)

### 分应用规则：模板化
- **规则模板：** 一套规则（禁用 / 边缘开关 / 横屏策略 / 动作覆盖）可存为模板，
  在分应用页长按进入多选，选中多个应用后一键套用。
- **套用是复制：** 模板内容会被复制进各应用，之后改模板不会悄悄改写已套用的应用。
- **创建方式：** 选中一个已配置的应用，即可把它的规则存成模板；模板可删除，
  删除时只清掉应用上的模板标记，规则本身保留。
- **长按多选：** 分应用列表支持长按进入多选，顶部显示已选数量，可一键取消。

### 游戏识别：可自定义
- 游戏判定从「只看系统 `FLAG_IS_GAME` / `CATEGORY_GAME`」改为
  「系统标记 **或** 用户自行标记」，多选后可直接"标记为游戏"。
- 这样启动器没打标记的游戏也能进「游戏」筛选，并被游戏规则命中。

## v1.7.1 (fork)

- **长滑震动了却执行短滑动作：** 两个原因叠加。其一，长滑的"退出阈值"仍按当前屏幕宽度
  （1672–2364px）换算，而"进入阈值"已改为 412dp 基准，两者基准不一致，进入后任何回落都会
  立刻被判成短滑；其二，松手前手指轻微回弹会重新计算长度。现在两个阈值共用同一基准，
  且进入长滑后 20dp 以内的抖动保持长滑（明确的大幅回拉仍可反悔成短滑）。

## v1.7.0 (fork)

折叠屏正式版：内外屏各自的手势判定、手柄几何与预览全部对齐，界面中文化。

### 折叠屏 / 横屏
- **每块亮屏各挂一套触摸窗：** 展开内屏后 `Display.DEFAULT_DISPLAY` 背后的物理屏会换，
  原来只在启动时挂一次，内屏等于没有触摸窗。
- **平板不再当作横屏手机：** 内屏命中默认开启的 `disableInLandscape`，窗口宽度被压成 1px；
  短边 ≥500dp 现按平板处理，窗口宽度、命中判定、触摸回调三处判定统一。
- **旋转即重建：** MIUI 在 special-window 表里缓存 stub 的触摸矩形，旋转不改物理尺寸所以
  签名不变；显示签名加入 `rotation`。
- **整条边缘可抓：** 命中原被手柄矩形限制（高度 48%、中心 62%），横屏只剩 636–1438px，
  从底部起滑直接落到范围外（`accepted=false`）。手柄改为纯视觉锚点。
- **距离不再随屏走：** 触发距离改为固定 412dp 参考宽，短滑/长滑分界在四块屏上一致。

### 内外屏独立参数
- 外屏可单独设置：触发距离、长滑距离、手柄宽度/高度/位置（左右两侧各自保存）。
- 预览图与叠加指示跟随"最后编辑的那一组"，拨动外屏开关时自动切换视角。

### 界面
- 简体中文（189 条）随系统语言切换。
- 分组展开状态、左右侧与长短滑选择改用 `rememberSaveable`，折叠/展开不再复位。

### 构建
- release 不再跑 `lintVital`（依赖 Maven Central 的 groovy，偶发 429 会整包失败）。

## v1.6.5 (fork)

- **预览跟随当前编辑的面板：** 1.6.3 让预览固定读外屏配置，结果调内屏滑块时动画不动。
  现在记录"最后编辑的是哪一组"：动全局滑块显示内屏，动外屏滑块显示外屏，拨动两个外屏开关
  时也会切到对应视角。

## v1.6.4 (fork)

- **折叠/展开不再收起面板：** 各设置分组的展开状态、当前左右侧与长短滑选择此前是普通
  `remember`，折叠屏切换会重建 Activity 并全部复位。现改用 `rememberSaveable` 保持。
- **外屏参数规范化：** 外屏距离与手柄参数现在和全局值走同一套取值范围约束。

## v1.6.3 (fork)

- **预览跟随外屏设置：** 手机预览图与滑动距离/手柄尺寸的叠加指示此前仍读全局配置，
  拖动外屏滑块时画面不动。启用任意外屏覆盖后，预览改用合成后的外屏配置渲染，
  尺寸摘要也显示外屏数值。

## v1.6.2 (fork)

- **外屏单独尺寸：** 除距离外，手柄的宽度、高度、位置现在也能为外屏单独设置（尺寸与位置区新增开关，
  左右两侧各自保存）。
- **外屏滑块显示预览：** 调整外屏触发/长滑距离时，界面上的手机预览会画出对应的滑动距离指示。

## v1.6.1 (fork)

- **外屏独立距离设置：** 内屏与外屏宽度、密度不同，同一组百分比在两边手感不一致
  （内屏刚好、外屏全部被判成长滑）。灵敏度区新增「外屏单独设置距离」，可为外屏单独指定
  触发距离与长滑距离；未开启时沿用全局值。
- **构建：** release 不再跑 `lintVital`（它依赖 Maven Central 的 groovy，偶发 429 会整包失败）。

## v1.6.0 (fork)

首个面向折叠屏的正式版：内屏、外屏、横屏、竖屏现在共用同一套手势判定。

### Fixes — foldable panels
- **内屏完全失效：** 展开后 `Display.DEFAULT_DISPLAY` 背后的物理屏会换，但 stub 窗口只在启动时挂一次。
  现在每块亮屏各挂一套触摸窗，切换不再搬窗口。
- **横屏被误判为"横屏游戏"：** 内屏是 2364×1672 的平板画布，却命中上游默认开启的 `disableInLandscape`，
  窗口宽度被压成 1px（`mAttrs=(0,0)(1xfill)`），触摸窗等于不存在。短边 ≥500dp 现在按平板处理，
  且窗口宽度、命中判定、触摸回调三处统一走同一个判定。
- **旋转后触摸矩形不刷新：** MIUI 在 special-window 表里缓存每个 stub 的触摸矩形（旋转不改变物理尺寸，
  所以旧签名不触发重建）。显示签名现在包含 rotation，旋转即重建。
- **横屏边缘下段是盲区：** 命中判定原被手柄矩形限制（高度 48%、中心 62%），横屏只剩 636–1438px，
  从底部起滑直接落在范围外（`accepted=false`）。手柄改为纯视觉锚点，整条边缘都可抓。
- **各处距离不一致：** 触发距离原按当前屏宽百分比计算（内屏 134px / 外屏 93px）。
  改为固定 412dp 参考宽，短滑与长滑的分界在四块屏上统一。

### New Features
- **简体中文界面：** 全部 189 条文案本地化（`values-zh-rCN`），随系统语言自动切换。

## v1.5.5 (fork)

### New Features
- **简体中文界面：** 新增 `values-zh-rCN/strings.xml`，全部 189 条文案已本地化（动作名、健康检查、
  诊断、分应用规则、更新提示等），随系统语言自动切换；仓库信息指向本 fork。

### Fixes (foldable / landscape)
- 展开内屏后手势失效：内屏按横屏处理，命中上游默认的 `disableInLandscape`，触摸窗被压成 1px；
  现在短边 ≥500dp 的面板视为平板，不套用横屏禁用。
- 横屏手势"时好时坏"：触发距离原按屏幕宽度百分比计算（横屏 2364 宽 → 需滑 189px，竖屏仅 134px），
  改为按短边计算，横竖手感一致。
- 折叠屏切换时手势丢失：现在每块亮屏各挂一套触摸窗，切换不再搬窗口。

## v1.5.1 (fork)

### Fixes
- **Foldable screens:** gestures now keep working after unfolding. `Display.DEFAULT_DISPLAY`
  is backed by the cover screen while folded and by the inner panel once unfolded, but the edge
  stub windows were attached once at startup, so the inner screen silently fell back to the stock
  gestures. A `DisplayManager` listener now rebuilds the stub windows (and re-registers the
  gesture exclusion region) on the active display whenever the panel geometry changes.

## v1.5.0 (fork)

### New Features
- **Native HyperOS Sidebar action (`Sidebar`):** a swipe can now summon the system
  "侧边应用栏" (GlobalDock) instead of only coexisting with it. The request travels from
  SystemUI through a private `Settings.Global` counter into the security-center process, where
  `DockSidebarBridge` calls the same `DockWindowManager.showSidebar()` entry point the launcher
  uses, so no gesture is faked and no permission is bypassed.
- **Security center host scope:** `com.miui.securitycenter` (all of its processes) is now part of
  the module scope so the bridge can live where the sidebar is actually rendered.

### Fixes (fork, after device verification)
- **Panel placement:** the action now expands the real sidebar panel with the geometry the stock
  launcher uses (16dp × 35dp bar, 13dp inset, 105dp from top, 5dp radius) on the edge the gesture
  came from, instead of a hardcoded 6×135 box. `showSidebar()` and `hideOrShowSidebar()` are both
  unsuitable: the first bails out in swipe-gesture summon mode, the second only reveals the small
  trigger bar.

### Fork Maintenance
- **Built against Android 17 (SDK 37):** `compileSdk 37`, `minSdk 35`, `targetSdk 37` — older APK
  targets are silently skipped by LSPosed on HyperOS 3.
- `scripts/sync-upstream.sh` rebases this fork onto `upstream/main` and runs the JVM test suite.
- `docs/FORK.md` documents the conflict map and the ROM-specific obfuscated anchors
  (`ub.l0` / `L2`) that a HyperOS update may require.
