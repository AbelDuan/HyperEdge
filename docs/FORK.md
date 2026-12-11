# HyperEdge — 我们的分支（YG）

本仓库是 [Ziadzero0/HyperEdge](https://github.com/Ziadzero0/HyperEdge) 的 fork。
上游是 HyperOS 边缘手势 LSPosed 模块（Kotlin + Jetpack Compose + libxposed API 102）。

## 我们加了什么

| 能力 | 说明 | 主要文件 |
| --- | --- | --- |
| **HyperOS 原生侧边栏动作** | 动作列表新增 `Sidebar`（`EdgeAction.SIDEBAR`），滑动即可呼出系统自带「侧边应用栏」 | `core/model/EdgeTypes.kt`、`ui/components/ActionMetadata.kt`、`xposed/actions/DockSidebarActions.kt`、`xposed/dock/DockSidebarBridge.kt` |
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
SystemUI 手势 → DockSidebarActions 写 Settings.Global.hyperedge_sidebar_request（SystemUI 持有 WRITE_SECURE_SETTINGS）
             → 安全中心内 DockSidebarBridge 的 ContentObserver
             → DockWindowManager.showSidebar()（与桌面手势走的同一条原生路径）
```

`DockSidebarBridge` 里两处 ROM 锚点在文件头部集中声明：

| 常量 | 当前值 | 含义 |
| --- | --- | --- |
| `MANAGER_CLASS` | `ub.l0` | `com.miui.dock.DockWindowManager`（R8 混淆名，逐版本可能变化） |
| `SHOW_SIDEBAR_METHOD` | `L2` | `void showSidebar()` |

查找逻辑优先按「字段类型里存在无参 `showSidebar` 方法」识别，`MANAGER_CLASS` 只是同版本内的快速命中。
HyperOS 大版本更新后若日志出现 `DockWindowManager field not found`，按下面步骤修：

```bash
# 1. 取系统安全中心
adb shell pm path com.miui.securitycenter
adb pull /product/priv-app/MIUISecurityCenter/MIUISecurityCenter.apk
# 2. 找 DockWindowManagerService，读它持有的 DockWindowManager 字段与 showSidebar 方法名
jadx --single-class com.miui.gamebooster.service.DockWindowManagerService MIUISecurityCenter.apk
```
