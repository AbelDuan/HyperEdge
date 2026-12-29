# HyperEdge — 我们的分支（YG）

本仓库是 [Ziadzero0/HyperEdge](https://github.com/Ziadzero0/HyperEdge) 的 fork。
上游是 HyperOS 边缘手势 LSPosed 模块（Kotlin + Jetpack Compose + libxposed API 102）。

## 我们加了什么

| 能力 | 说明 | 主要文件 |
| --- | --- | --- |
| **HyperOS 原生侧边栏动作** | 动作列表新增 `Sidebar`（`EdgeAction.SIDEBAR`），滑动即可呼出系统自带「侧边应用栏」 | `core/model/EdgeTypes.kt`、`ui/components/ActionMetadata.kt`、`xposed/actions/DockSidebarActions.kt`、`xposed/dock/DockSidebarBridge.kt` |
| **虚拟触控板动作** | 动作列表新增 `Touchpad`（`EdgeAction.TOUCHPAD`），把边缘手势触点和所在边发给 MiniTouchpad：同侧切换开关，异侧移动触控板 | `core/model/EdgeTypes.kt`、`ui/components/ActionMetadata.kt`、`xposed/actions/TouchpadActions.kt`、`xposed/systemui/HyperActionExecutor.kt` |
| **最近任务卡片手势** | 仅长滑：立即松手切上一个应用；长滑后停住弹出最近任务卡片网格，只取由近到远的前 12 项。**竖屏是横屏整页旋转 90°**：横屏 4列×3行、竖屏 3列×4行；卡片像素尺寸、间距、标题厚度、图标与字号完全相同（横屏卡片约 564×483px，竖屏旋转后约 483×564px），缩略图内容按当前屏幕方向竖立显示；标题条始终在卡片长边（横屏顶部、竖屏左侧，图标在上、标题沿边竖排）；不绘制覆盖层全局标题与底部提示，只保留卡片（卡片 100% 不透明，带轻微边缘阴影）。「手势提示」为开关（`hideGestureIndicator`）：关闭时按默认显示 HyperOS 波形背景 + 箭头动画 + 可选动作名；打开时整个指示器与动画均隐藏，不绘制指示器。切换存活任务改用系统 Recents 同款 `IActivityTaskManager.startActivityFromRecents(taskId, options)`，直接恢复目标任务当前栈顶 Activity 与状态，不再用 `moveTaskToFront` 失败后拿 `baseIntent` 重启根 Activity（修复小米办公会议窗口只显示透明根页/底栏）；只有没有存活 Activity 的任务才用 `baseIntent` 拉起。整行卡片从下往上排满；未铺满时顶部不足一行的卡片水平居中、实际占用的行整体垂直居中（即使只有一两个应用也居中显示），右侧起手每行最新在右、左侧起手每行最新在左。选中框支持左右/上下二维滑动、灵敏度设置，长滑停驻触发卡片延迟可调（80–600 ms，默认 180 ms）；多任务卡片打开后若选中项超过「多任务超时」没有变化（1–3 秒，默认 2 秒），自动关闭卡片并吞掉本次剩余触摸直到抬手，不切换应用；无活动任务记录可通过 `baseIntent` 重新拉起；手势进入长滑候选时就预取任务列表与缩略图（长边缩到 640px 缓存），进入卡片首帧直接用本次预取结果，不再等打开后刷新 | `core/model/EdgeTypes.kt`、`core/gesture/TaskCardSelection.kt`、`xposed/overlay/TaskCardOverlayView.kt`、`xposed/tasks/TaskCards.kt`、`xposed/host/EdgeGestureSessionController.kt` |
| 安全中心宿主支持 | 模块 scope 增加 `com.miui.securitycenter`，用于在侧边栏真正的宿主进程里调用原生入口 | `META-INF/xposed/scope.list`、`xposed/HyperEdgeModule.kt` |
| 上游同步工具 | `scripts/sync-upstream.sh` + 补丁归档，上游发版后一条命令合回来 | `scripts/`、`patches/` |

## 上游同步流程（每次上游发新版时）

```bash
# 一次性配置
git remote add upstream https://github.com/Ziadzero0/HyperEdge.git
git remote add origin  git@github.com:AbelDuan/HyperEdge.git   # 或 https + PAT

# 每次同步
./scripts/sync-upstream.sh          # fetch upstream → rebase 我们的提交 → 跑单测
./gradlew assembleDebug             # 或交给 GitHub Actions
git push origin main --tags
```

`sync-upstream.sh` 做的事：

1. `git fetch upstream --tags`
2. `git rebase upstream/main`（我们的提交永远在最上面，冲突面最小）
3. `./gradlew testDebugUnitTest`（纯 JVM 单测，不需要设备）
4. 失败时保留现场：`git rebase --abort` 前会先把冲突详情打印出来

### 冲突通常在哪儿

我们的改动刻意做成了「加法」：新枚举值、新文件、`when` 分支多一行。上游改同样位置时冲突集中在这几处：

- `EdgeAction` 枚举（新增动作会和上游新动作抢同一个 `when` 分支）
- `ActionMetadata.category/icon/accentColor/actionLabel`
- `HyperActionExecutor.execute()`
- `EdgeGestureIndicatorView.shortLabel()`
- `META-INF/xposed/scope.list`

解决方式：保留上游的新增项，再把 `SIDEBAR` 那一行加回去即可。

## 依赖 ROM 内部结构的部分

侧边栏由安全中心渲染，SystemUI 没有绑定它的权限（`ACCESS_SECURITY_CENTER_PROVIDER` 只发给桌面与安全中心自己）。
因此链路是：

```
SystemUI 手势 → DockSidebarActions 写 Settings.Global.hyperedge_sidebar_request + 触点 X
             → 安全中心内 DockSidebarBridge 的 ContentObserver
             → ISidebarOverlay.K() 准备 → q7(官方锚条矩形) 展开（与桌面手势同一条调用）
```

`DockSidebarBridge` 里两处 ROM 锚点在文件头部集中声明：

| 常量 | 当前值 | 含义 |
| --- | --- | --- |
| `SERVICE_CLASS` | `com.miui.gamebooster.service.DockWindowManagerService` | 侧边栏宿主服务（`com.miui.securitycenter.remote` 进程） |
| `OVERLAY_BINDER_TYPE` | `SidebarOverlayBinder` | 服务里持有 `ISidebarOverlay` 实现的字段（按类型名匹配，不认混淆字段名） |
| `PREPARE_METHOD` | `K` | `boolean canShowNewDock()`，准备侧边栏容器 |
| `EXPAND_METHOD` | `q7` | `void showNewDockSidebar(int x, int y, int w, int h, int radius)`，展开面板 |
| `IS_SHOWN_METHOD` | `C1` | `boolean isNewDockShowing()`，展开后复核 |
| `ANCHOR_*_DP` | 13 / 16 / 35 / 105 / 5 | 官方锚条几何：贴边 13dp、宽 16dp、高 35dp、距顶 105dp、圆角 5dp |

**官方手势的真实调用**（在本机 HyperOS 3 / Android 17 上抓到的两组，density 3.28）：

```
右边缘：showNewDockFromLauncher x:1127 y:346 w:52 h:115 r:17   isLeft:false
左边缘：showNewDockFromLauncher x:45   y:351 w:52 h:115 r:17   isLeft:true
```

换算成 dp 就是上表的几何；左右由 `x < 屏宽/2` 决定（`y2.o(x, ctx)`）。
我们把手势**按下时的触点**（`ACTION_DOWN` 的 rawX/rawY）传进桥接，用它选边，因此从哪边
滑就从哪边弹。不要用抬手时的触摸坐标：长滑距离接近半屏，抬手点经常越过中线，会被
`anchorX < 屏宽 / 2` 判到对侧（fork.223 修复）。

**不要用 `DockWindowManager.showSidebar()`（`ub.l0.L2`）**：它开头就判断
`toolbox_invocation_method == SIDEBAR || dockType == 1`，侧滑手势模式（默认）下直接 return。
**也不要用 `hideOrShowSidebar()`（`L0`）**：它只切换已存在容器的可见性，效果是露出那条
"触发小白条"而不是完整面板，而且 `V0()` 为真时立刻 return。

面板的锚点矩形 `(x, y, w, h)` 取顺序：

1. `WindowManagerGlobal.mViews` 里类名含 `DockAssistant` 的窗口（侧边条本体）的屏幕坐标与尺寸；
2. `Settings.Secure.sidebar_bounds` 里记录的触摸区（`[{"l":0,"t":368,"r":6,"b":503}]`）；
3. 兜底：左边缘、纵向居中、`40dp × 屏幕高 1/4`。

`radius` 取 `min(w, h) / 4`，只影响展开动画的圆角。

查找逻辑优先按「字段类型里存在无参 `showSidebar` 方法」识别，`MANAGER_CLASS` 只是同版本内的快速命中。
HyperOS 大版本更新后若日志出现 `DockWindowManager field not found`，按下面步骤修：

```bash
# 1. 取系统安全中心
adb shell pm path com.miui.securitycenter
adb pull /product/priv-app/MIUISecurityCenter/MIUISecurityCenter.apk
# 2. 找 DockWindowManagerService，读它持有的 DockWindowManager 字段与 showSidebar 方法名
jadx --single-class com.miui.gamebooster.service.DockWindowManagerService MIUISecurityCenter.apk
```

## 构建目标

| 项 | 值 | 原因 |
| --- | --- | --- |
| `compileSdk` | 37 | 对齐本机 Android 17 |
| `minSdk` | 35 | 低于 35 的模块在本机 LSPosed 会被静默跳过 |
| `targetSdk` | 37 | 同上；低于 37 时 logcat 里连模块横幅都没有 |

这意味着本 fork 的 APK 只能装在 Android 15+ 上，与上游（minSdk 33）不同。若将来要给旧设备出包，
在这三项上做一次 `flavor` 即可，功能代码无需改动。

## 安装与生效

```bash
# 1. 安装（覆盖安装即可，签名与上游一致时保留数据）
adb install -r app-debug.apk

# 2. 让模块注入到侧边栏宿主的进程
#    staticScope=true 已把 com.miui.securitycenter 写进 scope，无需手动勾选；
#    但已在运行的安全中心进程不会自动带上 hook，需要重启这两个进程：
adb shell am force-stop com.miui.securitycenter
adb shell am force-stop com.android.systemui

# 3. 验证
adb shell logcat -d | grep -E "DockSidebarBridge|Loaded HyperEdge|Hooking SecurityCenter"
#   期望看到：Hooking SecurityCenter (native sidebar bridge)
#             DockSidebarBridge observing hyperedge_sidebar_request
```

动作列表里选 `Sidebar` 后滑动边缘即可；呼出失败时按顺序查：

1. `logcat | grep DockSidebarBridge` —— 有 `dock service not attached yet` 说明安全中心进程没被注入，
   杀死进程重试（即上面第 2 步）。
2. `DockWindowManager field not found` —— ROM 锚点变了，按上一节重新定位 `ub.l0` / `L2`。
3. `showSidebar failed` 或无日志 —— 看 `adb shell logcat | grep DockWindowManager` 中
   `showSidebar:` 后面的原因（锁屏中、解锁动画中、折叠屏小屏等系统主动拒绝的情况）。

## 补丁归档

`patches/0001-hyperos-sidebar-and-sdk37.patch` 是「上游 v1.4.0 → 我们」的完整 diff（含 SDK 37 构建目标），
可在不改 git 历史的机器上重放：

```bash
git apply patches/0001-hyperos-sidebar-and-sdk37.patch
# 或者直接：
./scripts/sync-upstream.sh
```

## 发布流程

| 项 | 值 |
| --- | --- |
| 版本号 | `app/build.gradle.kts` 的 `versionName` / `versionCode` |
| tag | `v<versionName>`（当前 `v1.4.0-fork.236`），push 后触发 `release.yml` |
| 签名 keystore | 本机 `/root/.dsh/keystore/hyperedge-release.jks`（alias `hyperedge`，口令在 ACCOUNT.md） |
| GitHub secrets | `RELEASE_KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`（已配置） |

发布动作：

```bash
# 改版本号 → 提交 → 打 tag → 推
git tag v1.4.0-fork.236
git push origin main --tags
```

`release.yml` 会跑单测、`assembleRelease`（用上面的 keystore 签名）、`apksigner verify`，
并把 `HyperEdge-v<ver>.apk` + `SHA256SUMS.txt` 挂到 GitHub Release。

上游若先发同名 tag，fork 用 `v1.5.0-yg.1` 之类的后缀区分（`git fetch upstream --tags` 遇到同名不同对象会拒绝更新，加后缀可避开）。

## 上游漂移监控

`.github/workflows/upstream-check.yml` 每周一跑一次：列出上游新增提交数与前几条 commit，
并对 `patches/0001-*.patch` 做 `git apply --check` 干跑，补丁失效会在 run summary 里告警。
看到告警就按本文件开头的同步流程 rebase，然后重新生成补丁。

## 折叠屏 / 横屏（本机实测，改动前先读）

HyperEdge 手柄在折叠屏上踩过五个坑，逐个都有窗口级证据，别再靠猜：

| 现象 | 证据 | 根因 | 现在的做法 |
| --- | --- | --- | --- |
| 展开内屏手势全废 | 只有一套 `GestureStub` 挂在启动时的 display | `DEFAULT_DISPLAY` 背后的物理屏会换 | 每块亮屏各挂一套（`attachStubsToAllDisplays`） |
| 内屏窗口宽度 1px | `mAttrs=(0,0)(1xfill)` | 内屏横屏命中默认 `disableInLandscape` | 短边 ≥500dp 按平板处理（`effectiveLandscape`） |
| 旋转后触摸丢失 | MIUI `MiuiSpecialWindowInfo` 仍是竖屏矩形 | 旋转不改物理尺寸，旧签名不触发重建 | 显示签名加入 `rotation` |
| 横屏底部滑不动 | `stub received first touch ... accepted=false` | 命中被手柄矩形限制（48% 高 / 62% 中心） | 手柄只做视觉，整条边缘可抓 |
| 内外屏距离不一致 | 内屏需 134px、外屏 93px | 触发距离 = 当前屏宽 × 百分比 | 固定 412dp 参考宽 |

判定手感时先看这两行日志，能直接分清层次：

```
stub received first touch on RIGHT (accepted=false)   → 命中/守卫层
GestureEvent.Commit / Cancel                          → 引擎的移动判定层
```

`disableInLandscape` 是上游给"手机横屏玩游戏"设计的；折叠屏内屏是平板画布，
所以 fork 用短边阈值把它区分开（外屏横屏仍然尊重该设置）。

## 内外屏独立参数（fork 新增）

折叠屏两块的宽度与密度不同，一组百分比无法在两边手感相同，因此 fork 增加了面板级覆盖：

```
EdgeConfig
├─ 全局      triggerDistancePercent / longSwipeDistancePercent / leftHandle / rightHandle
└─ 外屏覆盖  outerScreenTriggerPercent / outerScreenLongSwipePercent
             outerLeftHandle / outerRightHandle     ← null 表示沿用全局
```

`forPanel(innerPanel)` 在触摸时合成：内屏（短边 ≥500dp）用全局，外屏用覆盖值。
UI 的「外屏单独设置距离 / 外屏单独尺寸」两个开关负责写入与清除这些字段。

改这块时要留意：预览图（`InteractivePhonePreview`）与叠加指示（`EdgePreviewOverlay`）
必须传合成后的配置，并且要按"最后编辑哪一组"切换，否则会出现一边动一边不动的现象。

## 长滑与短滑的判定（v1.7.1）

| 量 | 基准 | 说明 |
| --- | --- | --- |
| `enterPx` | `swipeReference()`（412dp × density） | 越过即进入长滑并发长滑震动 |
| `exitPx` | 同 `swipeReference()` | 低于它才回落成短滑；**两者必须同基准**，否则进入后任何回落都被判短滑 |
| 抖动容忍 | `LONG_LATCH_RETREAT_DP = 20dp` | 进入长滑后，距峰值 20dp 内的回弹保持长滑 |
| 反悔 | 回拉超过 20dp | 仍会降级成短滑（上游 `longSwipe_pullBackToShort_*` 用例保护这条路径） |

改阈值时必须同时看 `GestureEngineTest` 里的 `longSwipe_*` 用例，它们固定了这三者的关系。

## 规则模板与游戏模式（v2.0.0 起）

模板是独立实体，不再需要"先配应用再另存"：

```
EdgeConfig
├─ templates: List<RuleTemplate>     ← id / name / rule，可增删改
├─ gameRule: AppRule?                ← 游戏模式独立规则
├─ appRules: Map<pkg, AppRule>       ← app 上的规则（可带 templateId 标记）
└─ customGamePackages: Set<String>   ← 用户自定义"这是游戏"
```

判定顺序（`EdgeConfigResolver`）：

```
appRules[pkg]  >  gameRule（该包是游戏时）  >  游戏模板  >  全局
```

要点：

- **套用是复制**：`applyTemplate` 把模板 rule 写进应用（附 `templateId` 标记），之后改模板不会悄悄
  改写已套用的应用。想同步就用「用当前模板覆盖此应用」（未实现，需要时再加）。
- **谁算游戏**：`系统 FLAG_IS_GAME / CATEGORY_GAME` **或** `customGamePackages`。
  列表与 host 必须用同一个来源（都读 `getApplicationInfo`），否则会出现「列表显示默认、实际按游戏模板跑」。
- **列表状态**：游戏且被游戏规则/模板接管时显示「游戏 · <名>」；规则内容与模板一致（比较前都 `sanitized()`）
  也算接管——否则模板来源那个应用会一直显示「自定义」。

## 已回滚的实验（别再重做）

- **滑动指示上的动作图标（v2.1.0–2.1.1，v2.1.2 回滚）：** 曾把 `HyperIcons` 的 `ImageVector`
  遍历成 `android.graphics.Path` 直接画到指示条。实际渲染效果不可控（徽标内图形异常），
  排查需要抓滑动瞬间的截图，而 `input motionevent` 注入到不了 overlay 窗口、用户也难以在滑动中
  截屏，定位成本过高。结论：指示条只保留文字徽标（`showActionBadge`）。
  若要重做，别走 Path 转换，改为在 App 侧把图标渲染成 PNG 资源随包分发。

## 版本号方案（v1.4.0-fork.215 起）

`versionName` = `<上游基线>-fork.<构建号>`，例如 `1.4.0-fork.215`：

| 段 | 含义 | 谁维护 |
| --- | --- | --- |
| `1.4.0` | 当前基于的上游 release tag | 合入上游新版本时改 `upstreamBase` |
| `fork.215` | 本 fork 的构建序号 | 每次发布 +1（`forkBuild`） |

为什么这么定：fork 之前用 2.x 自增，版本号永远高于上游（v1.4.0），任何"比较版本号看上游
有没有更新"的检查都会得到「已是最新」，从而漏掉上游发版。把上游版本放在前缀，纯数字比较即可
发现上游前进。

`versionCode` 由 `release.yml` 从 tag 派生：

```
MAJ*10000000 + MIN*100000 + PAT*10000 + forkBuild
1.4.0-fork.215 -> 10400215
1.5.0-fork.220 -> 10500220   （上游升级后仍然更大）
```

注意：`fork.<n>` 后缀不被识别时（早期 bug）所有版本会塌成同一个 versionCode，Android 会拒绝
升级；改动这段逻辑后务必用两个相邻 tag 验证 versionCode 递增。

包名保持 `io.github.ziadzero0.hyperedge`，与上游一致。

更新检查分两条：本模块更新看 `AbelDuan/HyperEdge`，上游看 `Ziadzero0/HyperEdge` 并与
`BuildConfig.UPSTREAM_BASE` 比较；`.github/workflows/upstream-check.yml` 每周也会比对 tag。

## 边缘带必须用触摸坐标系（v1.4.0-fork.219 修的坑）

折叠屏上 `WindowMetrics.currentWindowMetrics.bounds` 可能给出**安装方向**的尺寸：
内屏物理 1672×2364，`bounds` 却是 2364×1672，而 `MotionEvent.rawX/rawY` 在 1672 宽的空间里。

后果：右边缘带 = `[bounds.width - handleW*density, bounds.width]` = `[2320, 2364]`，
手指在 x≈1670 起手永远落在带外，判定 `accepted=false`，手势"失效"——但模块、窗口、触摸全都正常。

规则：

- 屏幕尺寸一律取 `view.resources.displayMetrics`（与触摸同空间），不要用 `WindowMetrics` 推边缘。
- 每个 stub 窗口必须问**自己 display** 的资源/尺寸，不能用 host 里某个全局 `WindowManager`。
- 排查这类问题先看拒绝日志里的 `screen=` 与 `x=`：两者坐标系不一致一眼就能识破。

## 单屏与折叠屏的配置呈现

`DisplayManager.displays.size >= 2` → 折叠屏，显示两套（默认/内屏 + 外屏覆盖）；
否则只有一套数值，外屏开关与「外屏 ·」滑块全部隐藏，提示文案改为「单屏设备：直接生效」。
`EdgeConfig.forPanel(innerPanel)` 不变：无外屏时 `outer*` 为 null，天然只走默认值。

## 侧边栏 ROM 方法名会随 HyperOS 更新变化（v1.4.0-fork.221）

`DockWindowManagerService$SidebarOverlayBinder` 的方法名是混淆过的，不同系统版本会换名字：

| 语义 | 旧名 | 新名（OS4.0.100.1.XPNCNXM，2026-12-01 补丁） |
| --- | --- | --- |
| canShowNewDock | `K()Z` | `K()Z`（未变） |
| showNewDockSidebar | `q7(IIIII)` | `x7(IIIII)` |
| isNewDockShowing | `C1()Z` | `E1()Z` |
| hideNewDock | `L0()V` | `L0()V`（未变） |

症状：手势能触发、`Sidebar prepare canShow=true`，但随后
`DockSidebarBridge: expand failed / NoSuchMethodException ...q7(int x5)`——侧边栏不出现。

规则：`DockSidebarBridge` 的方法解析按「候选名列表 + 参数签名」匹配，不要再写死单个名字。
新增系统版本时只需把新名加进 `EXPAND_METHOD_NAMES` / `IS_SHOWN_METHOD_NAMES`。
排查入口：`logcat | grep -E "Sidebar prepare|Sidebar expand|expand failed"`。

## 长滑停留延迟（v1.4.0-fork.240）

`EdgeConfig.longSwipeHoldDelayMs`（默认 300，范围 0–1500ms，0 = 关闭）。

行为（`EdgeGestureSessionController`）：

- 进入长滑区（`swipeLength == LONG`）且动作不是 `TASK_SWITCH` 时，启动一个延迟任务；
  延迟到点且仍在本轮流、未进入卡片模式 → 提交长滑动作（并在此时关掉指示器）。
- 手指在延迟期间移动超过 `LONG_HOLD_MOVE_SLOP_DP`（5dp）：取消并按新位置重新计时。
- 延迟未到就抬手：长滑动作不提交（`waitsForHold` 判据）；短滑不受影响。
- `TASK_SWITCH` 不套这层延迟，它本来就有独立的「停顿进任务卡片」机制（`taskCardTriggerDelayMs`）。

## 长滑震动时机（v1.4.0-fork.241）

震动表达「现在松手就会执行」：

- 短滑：armed（越过短滑阈值）即震，松手提交（`onHapticReady`）。
- 长滑（`longSwipeHoldDelayMs > 0`）：进入长滑区不震；停住到延迟结束才震一次
  （`tapLongHoldReady`，走 `onHapticHandUp`），松手提交长滑动作。
  延迟内移动超过 `LONG_HOLD_MOVE_SLOP_DP`（5dp）→ 重置计时 + 取消就绪，到点重新震。
  延迟未到松手 → 长滑不提交。
- `longSwipeHoldDelayMs == 0`：进入长滑区立即就绪并震，等于旧行为。
- `TASK_SWITCH`：保留进入长滑时的即时震动（随后是卡片停顿流程）。

## 长滑统一与容差（v1.4.0-fork.242）

- 多任务快捷切换（`TASK_SWITCH`）与普通长滑共用 `longSwipeHoldDelayMs`：
  延迟到点 → 震动（onHapticHandUp）→ 若是 TASK_SWITCH 立即 `enterTaskCardMode()`，否则
  置 `longHoldReady` 等松手提交。旧的 `taskCardTriggerDelayMs` 字段保留兼容但不再使用，
  UI 的「卡片触发延迟」滑块已移除。
- 停驻容差 `LONG_HOLD_MOVE_SLOP_DP` 5dp → 10dp：手指静止时的自然抖动不应重置计时。
- 震动语义不变：短滑 armed 即震；长滑只在延迟到点震一次；进入长滑区不震。

## 三档动作模型（v1.4.0-fork.243）

`SwipeLength` = `SHORT` / `LONG` / `HOLD`（长滑停顿）。`HandleConfig` 新增
`holdStraightAction` / `holdDiagonalUpAction` / `holdDiagonalDownAction`（及 App 包字段）。
每应用规则 `HandleActionOverrides` 也加了 `holdStraight` / `holdDiagonalUp` / `holdDiagonalDown`。

- 距离/角度判定完全沿用长滑（`longSwipeDistancePercent` 等），`HOLD` 只多一个停留延迟判定。
- `LONG` 槽：滑到长滑区松手即触发（无延迟）。
- `HOLD` 槽：进入长滑区后持续停住（容差 `LONG_HOLD_MOVE_SLOP_DP`，10dp）到
  `longSwipeHoldDelayMs`（默认 300）→ 震动一次 → 松手触发；若 HOLD 槽是 `TASK_LIST`，
  震动后立刻进入多任务卡片（`enterTaskCardMode`）。
- 震动：`justArmed`（短滑可触发）→ `justEnteredLong`（长滑槽有动作时，长滑可触发）→
  hold 到点（`tapLongHoldReady`，长滑停顿可触发）。
- 多任务：`TASK_SWITCH` 现在只表示「立即切上一个应用」；新的 `TASK_LIST` 只出现在 HOLD 槽，
  用于打开多任务缩略图。旧配置（LONG 槽是 `TASK_SWITCH` 且无 hold 字段）读取时自动把对应
  HOLD 槽迁移成 `TASK_LIST`。
- 动作选择器过滤：`TASK_SWITCH` 只在长滑档、`TASK_LIST` 只在长滑停顿档。

## 长滑停顿触发方式（v1.4.0-fork.244）

`EdgeConfig.longSwipeHoldAutoFire`（默认 false）：

- false：停顿到点 → 震动 → 松手触发 HOLD 槽动作（原行为）。
- true：停顿到点 → 震动 → 立即执行 HOLD 槽动作（`fireLongHoldAction`），此手势后续松手不再重复执行；
  `TASK_LIST` 两种模式都在震动后进入多任务卡片。
- UI：设置 →「长滑停留延迟」滑块下方的「长滑停顿后自动触发」开关。

## BACK 事件与系统完全一致（v1.4.0-fork.245）

反编译本机 `MiuiSystemUI.apk` 的 `com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler`：
系统注入的 BACK 键为
`new KeyEvent(now, now, action, 4, 0, 0, -1 /*deviceId*/, 0, 72 /*FLAG_FROM_SYSTEM|FLAG_VIRTUAL_HARD_KEY*/, 257 /*source*/)`。

`257 = SOURCE_KEYBOARD(0x100) | SOURCE_CLASS_BUTTON(0x1)`。模块原用 `SOURCE_KEYBOARD` 单值（0x100，
类位为 0），现改为 `SOURCE_KEYBOARD or SOURCE_CLASS_BUTTON`，其余字段本就一致。

## 滑动停住独立档（v1.4.0-fork.246）

- `EdgeConfig.holdSwipeEnabled`（默认 true）+ `holdSwipeDistancePercent`（默认 20%，4–80%），
  完全独立于 `longSwipeEnabled` / `longSwipeDistancePercent`。
- `GestureEngine` 在 `Update` 里给出 `holdEligible`（= holdSwipeEnabled && HOLD 槽有动作 &&
  effOffset ≥ holdSwipeDistancePercent 阈值）。会话层只看 `holdEligible` 启动停住计时，
  停住到点后（或自动触发时）提交 HOLD 槽动作，与当前 short/long 档无关。
- 长滑（LONG）槽为空时，越过长滑距离不再切入 LONG（仍按 SHORT）；避免「滑远一点什么都不执行」。
- 停住释放：即使引擎在 UP 返回 Cancel（未达短滑阈值），只要 hold 已就绪也提交 HOLD 槽动作。
- 设置：长滑开关+长滑距离；滑动停住开关+停住距离+停住延迟+停住后自动触发。

## 滑动停住只按时间判定（v1.4.0-fork.247）

- `holdSwipeDistancePercent` 字段、滑块与判定全部移除：`GestureEngine` 的 `holdEligible`
  只要求 `holdSwipeEnabled` 打开且该方向 HOLD 槽有动作；一旦手势激活（有滑动）即开始/维持停住计时，
  停住达到 `longSwipeHoldDelayMs` 即就绪（或自动触发），与距离/短滑/长滑阈值无关。
- 停住容差仍为 `LONG_HOLD_MOVE_SLOP_DP`（10dp）：移动超过它重置计时。
- EdgeConfig 默认值 = 2026-12-29 用户的当前配置（短滑 30.427%、长滑 56.254%、角度 29.363°、
  长滑/停住延迟 119ms + 自动触发、左右/外屏手柄几何与动作、外屏距离、游戏模板「游戏」、自定义游戏、
  任务灵敏度/卡片停留等）。HandleConfig 默认值同步为右/左手柄的当前值，
  新增 `defaultOuterRight()`；默认模板由 `defaultGameTemplate()` 提供（id tmxk2ue7h）。
