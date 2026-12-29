# Changelog

## v1.4.0-fork.247

### 滑动停住：只看时间，不看距离
- 去掉停住距离（`holdSwipeDistancePercent` 及其滑块/字段）：只要滑动进入了激活状态（有滑动），
  松手前停住达到停住延迟即可触发；是否触发只看「滑动 + 停住时间」。
- 默认配置改为你现在使用的配置：短滑 30.43%、长滑 56.25%、角度 29.36°、停住延迟 119ms +
  自动触发、`disableInLandscape=false`、左右/外屏手柄尺寸位置与动作、外屏距离（24.8% / 38.2%）、
  游戏模板「游戏」、自定义游戏（com.tencent.jkchess / com.droiddeck.launcher）、任务灵敏度 99.9%/
  卡片停留 1691ms 等，均成为代码里的默认值（新装或重置默认时即此配置）。

## v1.4.0-fork.246

### 滑动停住独立设置
- 「滑动停住」从长滑里完全拆出：独立开关（`holdSwipeEnabled`）、独立距离（`holdSwipeDistancePercent`，
  默认 20%，可调 4–80%）、停住延迟与「停住后自动触发」都只属于这一档；与长滑距离/启用无关。
- 角度/方向分类沿用同一套（直、上斜、下斜三个槽），只是距离阈值各自独立。
- 长滑槽为空时，滑过长滑距离也按短滑处理（之前会落入空的长滑档 → 什么都不执行）。
- 设置页重组：「长滑动作」（开关 + 长滑距离）和「滑动停住」（开关 + 停住距离 + 停住延迟 +
  自动触发）两块；任务灵敏度 / 卡片停留跟随两者任一个开启。
- 文案：「长滑停顿」→「滑动停住」。

## v1.4.0-fork.245

### 返回键事件与系统完全对齐
- 反编译本机 MiuiSystemUI 的 `EdgeBackGestureHandler`：系统注入的 BACK 键 `source = 257`（`SOURCE_KEYBOARD | SOURCE_CLASS_BUTTON`，0x101），
  而模块之前用的是 `SOURCE_KEYBOARD`（0x100，按钮类位为 0），事件与系统并不完全一致。
  已改为与系统同值，其余字段（flags 0x48、deviceId -1、scancode 0、displayId）本就一致。

## v1.4.0-fork.244

### 长滑停顿：松手触发 / 到点自动触发 开关
- 新增配置 `longSwipeHoldAutoFire`（默认关）：长滑停顿到点震动后，关＝松手再触发；开＝震动后立即执行，不用再松手。
- 设置里「长滑停留延迟」滑块下方新增「长滑停顿后自动触发」开关。
- 自动触发后同一次手势松手不会重复执行；多任务列表（TASK_LIST）两种模式都在震动后进卡片。

## v1.4.0-fork.243

### 三档动作：短滑 / 长滑 / 长滑停顿
- 动作模型新增第三档「长滑停顿」（`SwipeLength.HOLD`，每侧三个方向各一个槽）。它和长滑用同一
  角度与距离判定，只是多一个「停住到延迟结束」的条件；动作选择器与每应用规则编辑器都支持三档。
- 「长滑」恢复为即时触发：滑到长滑区松手 → 触发长滑槽动作，不再需要停顿。
- 「长滑停顿」：进入长滑区后停住到长滑停留延迟（默认 300ms）→ 震动一次 → 松手触发停顿槽动作。
- 多任务：`TASK_SWITCH`（长滑槽）＝立即切换上一个应用；新增 `TASK_LIST`（长滑停顿槽）＝停顿后
  出现多任务缩略图并选择。旧的把 `TASK_SWITCH` 放长滑槽的配置会自动迁移（停顿槽补 `TASK_LIST`）。
- 震动：短滑越过阈值震一次；进入长滑震一次（长滑槽有动作时）；停顿到点再震一次（长滑停顿槽有动作时）。

## v1.4.0-fork.242

### 长滑统一（含多任务快捷切换）
- 「任务切换」（长滑进多任务卡片）并入长滑停留延迟：进入长滑区后停住到延迟结束 → 震动 →
  出现多任务缩略图；不再使用独立的「卡片触发延迟」。该项滑块已移除，统一用「长滑停留延迟」。
- 长滑停留容差 5dp → 10dp，避免静止时手指微抖导致计时反复重置（长滑「停留异常」/侧边栏不触发的常见原因）。
- 震动回调统一：进入长滑区不再即时震动；只有延迟到点震动一次。短滑保持 armed 即震。
- 修复：长滑（含侧边栏）在延迟未到时松手不触发；到点震动后松手即可触发。

## v1.4.0-fork.241

### 震动改为「现在可以触发」的提示
- 短滑：到达短滑阈值立即震动，松手触发短滑动作（不变）。
- 长滑：进入长滑区时不再震动。停住到延迟（默认 300ms）结束才震一次（等于"可以松手了"），
  此时松手触发长滑动作；延迟未到就松手不触发；期间移动超过 5dp 会重置计时并重新等待。
- 长滑延迟设为 0 时，进入长滑区即视为可触发并震动。
- 任务切换（长滑进卡片）保留原即时震动，不受此改动影响。

## v1.4.0-fork.240

### 长滑停留延迟（防误触）
- 新增配置「长滑停留延迟」（`EdgeConfig.longSwipeHoldDelayMs`，默认 **300ms**，0 = 关闭）：
  手指进入长滑区后必须在原位附近（容差 5dp）保持不动到延迟结束，长滑动作才触发。
- 期间移动超过容差：计时重置；延迟未到就抬手：长滑动作**不触发**（不再误触）。
- 「任务切换」长滑保持它自己的停顿进卡片流程，不受此延迟影响。
- 设置 → 灵敏度里，长滑距离下方新增滑块（0–1500ms）。

## v1.4.0-fork.239

### 多任务卡片与系统最近任务的显示逻辑对齐
- 任务列表更贴近系统最近任务：优先使用 `ActivityManager.getRecentTasks` 的系统过滤结果；回退到
  `IActivityTaskManager.getTasks` 时改为 `filterOnlyVisibleRecents=true`，不再把整表 root task
  当最近任务。
- 与系统 Recents 一致地排除：`FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS` 任务、桌面/Launcher 任务以及
  系统界面任务。
- 隐藏系统「搜索」任务：`com.android.quicksearchbox`（全局搜索透明页）与 `SearchActivityTransparent`
  不再出现在快捷切换卡片里；系统最近任务没有搜索入口，切换过去也没有意义。

### 快捷多任务缩略图实时更新
- 缩略图统一读取系统 `TaskSnapshotManager`（系统最近任务同一来源）：
  - 当前前台任务的缓存缩略图只在它离开前台时才会生成，所以长时间停留在同一应用时卡片
    缩略图一直不更新。现在对前台任务先调用 `takeTaskSnapshot(taskId, updateCache=true, lowResolution=true)`
    让系统实时抓取并刷新系统自己的快照缓存；不可见任务再读取系统缓存快照。
  - 后台任务直接使用 `getTaskSnapshot` 返回的系统缓存缩略图；仅在系统没有缓存时才回退到
    `takeTaskSnapshot(updateCache=false)`。
- 结果：每次呼出卡片时前台应用缩略图是刚抓取的最新画面，其余任务使用系统离开前台时保存的
  快照，不再长期停在旧画面。

### 多任务切换后收起遗留输入法
- 卡片松手切换任务后，短暂等待窗口焦点稳定，再读取输入法服务状态：若输入法仍显示而新的前台
  窗口没有编辑器焦点（`curEditorInfo.inputType == 0`），通过 `IStatusBarService.hideCurrentInputMethodForBubbles`
  （与气泡相同的系统入口）按手势所在屏幕收起输入法。
- 新前台窗口本身处于输入法焦点时保持输入法不动；切换两次的判定会在约 0.3s / 0.65s 各做一次，
  避免过渡动画期间读到旧窗口状态。

## v1.4.0-fork.237

### 返回手势与系统展开一致
- 注入 BACK / HOME 键时改用与系统 `EdgeBackGestureHandler` 相同的键事件（`FLAG_FROM_SYSTEM | FLAG_VIRTUAL_HARD_KEY`、`SOURCE_KEYBOARD`），并显式写入手势所在屏幕的 `displayId`。折叠屏在非默认屏上不会再出现「有触感但没执行」——之前缺少 `displayId`，按键落到了默认屏。
- SystemUI 原生手势与 Launcher 广播都会把起手屏幕的 `displayId` 带到动作执行层。
- 从通知等入口直接打开的页面若在任务栈里没有上一级（页面自己就是任务根），返回同样按系统行为退出到上一个任务或桌面；返回手势不额外造返回栈。

### 侧边栏不再被重复展示重置
- 面板已经显示时跳过重复的 prepare / expand，避免把已有应用列表重新初始化。
- 去掉每次打开固定等待 260ms 再 expand 的延迟：`K()` 把准备动作投递到主线程后，直接在同一队列投递展开，展开排在其后；验证等待改为 600ms，减少刚展开就被第二次 expand 重置列表、需要再等一轮的情况。

## v1.4.0-fork.236

### 多任务卡片未铺满时居中
- 多任务卡片不再固定缩在长滑起手那一侧的底角：满行时仍从下往上排满，未铺满时实际占用的行整体垂直居中。
- 顶部不足一行的卡片行水平居中，不再贴左/贴右；只有一两个应用时也显示在屏幕中间。
- 选择框移动按居中后的实际行列计算，左右和上下选卡不会错位；整页满 12 张时布局与原来一致。
- 横竖屏（横屏 4 列、竖屏旋转后 3 列）共用同一套居中规则。

## v1.4.0-fork.235

### 多任务卡片进入前预取缩略图
- 长滑手势刚进入边缘判定、且该方向的长滑动作是 `TASK_SWITCH` 时，就提前读取最近任务并预热全部卡片缩略图，不再等卡片界面打开后才逐个加载。
- 预取结果带手势代次缓存：进入卡片时如果本次预取已完成，首帧直接绑定完整任务列表和缩略图，不再先显示「正在载入最近任务…」或占位图后刷新。
- 预取仍在进行时，新到的缩略图继续回填当前卡片；上一次手势的旧预取不会覆盖当前手势数据。
- 缩略图按卡片用途缩小到长边 640px 再缓存（原先是整屏原图），显著降低内存和每帧缩放成本，选择卡片时更跟手。
- 预取使用独立单线程调度和 3 个缩略图工作线程，不阻塞触摸线程；卡片界面仍由宿主原有 overlay 线程绘制。

## v1.4.0-fork.234

### 多任务卡片空闲超时自动退出
- 新增设置「多任务超时」：范围 **1.0–3.0 秒，默认 2.0 秒**（`taskCardIdleTimeoutMs`，JSON 与滑块的毫秒值夹在 1000–3000）。
- 长滑进入多任务卡片并加载完任务后开始计时；选中项发生变化就重置计时。
- 选中项超过设定时间没有变化（光标停在同一应用）时，自动取消并关闭卡片界面，不切换任务；本次仍按住的手指剩余移动与抬手会被吞掉，不会误触发动作。
- 只有选中项变化会重置计时，同一卡片内的抖动和顶住边界的无效移动不算移动。
- 两个手势宿主都补齐流线程定时回调；Launcher 宿主也获得了延迟回调实现。

## v1.4.0-fork.233

### 修复多窗口/会议任务切回时只显示底栏
- 小米办公（Miwork Pro）会议中会同时存在聊天主页任务和独立会议任务；会议任务包含
  `MeetingRootActivityAffinity` 与 `ByteRTCMeetingActivityAffinity` 两层 Activity。
- 旧流程在 `moveTaskToFront` 后用一次 `getRunningTasks(1)` 校验，校验失败便拿 `baseIntent`
  重启根 Activity，结果会议被切到透明的根页，只露出底栏、其余仍是桌面。
- 存活任务现已改用系统 Recents 相同的 `IActivityTaskManager.startActivityFromRecents(taskId, options)`，
  直接恢复目标任务当前栈顶 Activity 和保存状态；`moveTaskToFront` 只作为接口不可用时的退路。
- `baseIntent` 只用于确实没有存活 Activity 的最近任务。
- 存活判断改为 `taskId in running || task.numActivities > 0`，有活动记录的任务不再误判为死任务。

## v1.4.0-fork.232

### 「手势提示」改为显示/隐藏开关
- 「手势提示」由三档改为开关（配置 `hideGestureIndicator`，默认关闭）：
  - 关闭：按默认显示手势提示（波形背景 + 箭头动画 + 可选动作名）。
  - 打开：直接隐藏整个手势提示，不绘制指示器也不运行动画。
- 旧配置 `gestureIndicatorMode=hidden` 迁移为打开开关；其它旧三档值迁移为关闭。
- 设置页「显示动作名称」下方保留短名称「手势提示」，副标题「关闭时显示，打开时隐藏」。
- 移除不再使用的三档枚举、选择组件与文案；单测覆盖开关往返和旧配置迁移。

## v1.4.0-fork.231

### 手势箭头动画可精简或隐藏
- 新设置 **「手势提示」**（英文 `Gesture hint`，配置 `gestureIndicatorMode`），在
  「显示动作名称」下方，三档：**完整 / 仅箭头 / 隐藏**。
- 完整：维持现有 HyperOS 波形背景 + 箭头动画 + 可选动作名徽标。
- 仅箭头：隐藏波形背景与动作名徽标，只保留箭头的出现、旋转和位移动画。
- 隐藏：不显示整个手势指示器，也不运行相关动画。
- 配置 JSON 往返与未知值回退到「完整」已加单测。

## v1.4.0-fork.230

### 去掉全局标题和底部提示，只保留不透明卡片
- 移除顶部「最近任务」标题与底部「滑动选择 · 松手切换」文字（横竖屏均不再绘制）；
  加载中的短暂居中提示保留到卡片出现为止。
- 卡片网格改为在屏幕内居中；卡片尺寸、图标、应用名、缩略图及整页旋转关系保持 229 不变。
- 所有卡片不透明度改为 **100%**（原未选中 80%），卡片底色、缩略图、图标和文字均不再半透明。
- 每张卡片外缘增加一层很淡的圆角边缘阴影（约 3dp 渐变、略向下偏移），让不透明卡片有轻微
  立体感，同时不挤占相邻卡片空间。

## v1.4.0-fork.229

### 竖屏改为横屏整页 90° 旋转，卡片尺寸完全一致
- 以横屏版式为唯一基准：横屏 4 列×3 行；竖屏将整页旋转 90° 成 **3 列×4 行**，仍为最近的
  12 张卡片。不是重新排版缩尺寸。
- 卡片像素尺寸、列/行间距、标题栏厚度、图标与文字字号全部与横屏相同，只是跟着页面旋转：
  横屏卡片约 564×483px，竖屏约 483×564px；缩略图区域约 564×399px ↔ 399×564px。
  只有缩略图里的应用画面按当前屏幕方向保持竖立，其余（布局、图标位置、文字相对方向）一致。
- 竖屏时覆盖层标题「最近任务」与底部提示也随整页旋转到左右两侧长边，竖向显示。
- 修正 228 竖屏卡片缩小、上下大块留白的问题；横屏几何保持 227 不变。
- 选择模型与网格支持竖屏 3×4（每向 12 张）固定行列；单测保留可见数量与固定行边界覆盖。

## v1.4.0-fork.228

### 横竖屏统一 4 列 × 3 行，竖屏标题沿长边竖排
- 横屏与竖屏使用**同一套网格**：固定 4 列 ×3 行、展示系统最近任务里由近到远的 12 张卡
  片（竖屏由原来的 3×3/9 张改为 4×3/12 张），两向均存在距离上限 12。
- 横屏卡片与图标尺寸保持 227 不变（标题条在卡片上长边）。
- 竖屏卡片改为横屏卡片旋转后的比例：标题条放到卡片**左侧长边**，应用图标在上，
  应用名旋转 90° 沿长边向下显示并在空间不足时省略；缩略图区域保留竖屏比例、居中裁剪，
  与横屏旋转对称。
- 选择模型支持显式固定三行（`rows` 参数）：任务不足 12 张时仍按 3 行底部锚定，
  空行/残缺行正确跳过并夹紧边界。
- 竖屏 4 列受宽度限制，卡片会比 227 的 3×3 小一些；网格在竖屏可用区域内垂直居中。
- 单测更新为两向可见数量均为 12，并补充固定三行空行跳过测试。

## v1.4.0-fork.227

### 横屏卡片改为三行，尺寸保持不变
- 横屏可见任务由 8 张（4×2）增加到 **12 张（4×3）**，仍取系统最近任务里由近到远的
  前 12 项；单卡、缩略图和图标尺寸与 226 保持一致（内屏 2364×1672 下卡宽约 563px）。
- 为在不缩小卡片的前提下容纳第三行，横屏只压缩纵向留白：上/下保留区 56/34dp → 52/30dp，
  行距 11dp → 8dp；列距和左右边距不动。标题与底部提示仍留在网格外。
- 竖屏继续 3 行 ×3 列共 9 张（当前尺寸下已正好占满可用高度；再加一行需缩小约 25%，
  与“卡片尺寸不变”冲突），竖屏几何参数保持不变。
- 单测更新横屏可见上限断言为 12。

## v1.4.0-fork.226

### 最近任务卡片精简为最近的大卡片
- 只展示**由近到远**的一部分任务：横屏最多 8 张（≤2 行，8 张时 4×2）、竖屏最多 9 张
  （≤3 行，9 张时 3×3）。不再把 20 个任务全塞进网格，当前任务仍锚定在起手侧底角，
  其余最近任务逐张向外、向上铺放。
- 网格强制行数上限（横屏 2 行 / 竖屏 3 行），任务较少时自适应列数；在 2364×1672 内屏
  上，横屏单卡宽约从 410px 增至约 564px，竖屏从约 309px 增至约 452px，缩略图更大。
- 同步放大卡片头部：图标上限 22→26dp、应用名上限 13.5→15.5sp、选中描边 2.8→3.2dp，
  未选中卡片透明度 0.78→0.80，远看和触控选择都更清楚。
- 底部提示改为「滑动选择 · 松手切换」。
- 单测补充朝向对应可见数量的断言。

## v1.4.0-fork.225

### 长滑停驻触发卡片延迟可调
- 新增配置 `taskCardTriggerDelayMs`（80–600 ms，默认 **180 ms**，比原来的 260 ms 更短）：
  长滑进入候选后，手指保持不动达到该时长才弹出最近任务卡片；继续移动会重新计时。
- 立即松手仍走「上一个应用」；调整滑杆只影响停驻触发卡片所需的等待时间，不影响长滑距离。
- 设置 → 尺寸与位置 → 长滑动作下新增「卡片触发延迟」滑杆（与「卡片切换灵敏度」并列），
  以毫秒显示当前值。
- 单测补充延迟配置的 JSON 往返与 80..600 夹取。

## v1.4.0-fork.224

### 最近任务卡片手势（长滑专属）
- 新增动作 **最近任务卡片**（`TASK_SWITCH`），只能在长滑档位选择；短滑槽位即使旧配置里写了
  该动作也会被引擎忽略，不会显示徽标或提交。
- 长滑达到阈值后**立即松手**：沿用现有「上一个应用」逻辑切换。
- 长滑后**停住约 260ms**：弹出最近任务卡片网格；继续按住滑动可移动选中框，松手切到该任务。
  - 手势从右侧边缘起手：按系统顺序排列，最新的任务固定锚定在**右下角**；从左侧起手时
    整体镜像，最新任务固定在**左下角**。数据始终来自系统最近任务顺序，不自造排序。
  - 自适应多行网格，最多载入 20 个任务；卡片数越多自动增加行数并缩小卡片，短列表不会
    被拉成巨型卡片。选中框支持左右（同一行内）和上下（同列换行）二维移动，越界夹紧，
    残缺顶行自动贴着起手侧对齐。
  - 卡片按当前屏幕方向自适应：横屏用横屏卡片、竖屏用竖屏卡片，缩略图区域与屏幕同比例
    并居中裁剪，不再出现大块黑边；卡片显示应用图标、名称、任务缩略图。
  - 缩略图/图标后台读取、缩略图 3 线程并行补齐；列表先出现。
  - 对系统 Recents 里仍保留记录但活动已销毁的任务（如被清理后的抖音），
    `moveTaskToFront` 无法显示内容，改为按其 `baseIntent` 重新拉起；存活任务先移动并
    校验是否真的到前台，失败时同样回退拉起。
  - 新设置项「卡片切换灵敏度」（`taskSwitchSensitivityPercent`，默认 100%，范围 40%–300%），
    100% 时每张卡片约需 32dp 滑动距离，数值越高切卡越快。
- SystemUI 宿主启动时若所有屏幕都处于熄屏状态，原逻辑会永久放弃挂载 stub；现在会每
  500ms 重试直到有屏幕亮起，避免熄屏重启 SystemUI 后手势整轮失效。
- 单测：`TaskCardSelectionTest` 覆盖二维移动、残缺顶行、左右起手镜像、累计位移和灵敏度；
  `GestureEngineTest` 覆盖短滑屏蔽与长滑提交；`EdgeConfigTest` 覆盖灵敏度配置往返/夹取。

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
