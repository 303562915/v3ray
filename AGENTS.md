# v2rayNG agent guide

LOCAL INSTRUCTIONS - START

# 本仓库（v3ray）分发与构建规则

本仓库是 v2rayNG 的二次开发分发版。以下规则是本仓库的硬约束，与下文继承自上游的规则冲突时以本节为准。

## 1. 仓库角色

- `origin` = `https://github.com/303562915/v3ray.git`，这是唯一产品仓库，也是 App 的更新源。
- `upstream` = `https://github.com/2dust/v2rayNG.git`，只读，禁止向 upstream 推送。
- 源码基线：v2rayNG 2.4.4（上游 tag `2.4.4`）。上游 tag `2.4.0`–`2.4.4` 已存在于本仓库，但**没有对应 release**，不可当作发布版本。

## 2. 构建链只在 GitHub Actions

- 唯一构建、签名、打包、发布入口是 `.github/workflows/build.yml`。
- 禁止在本机执行 `assemble*`、`bundle*`、`publish*`、`install*` 或手动签名出包；本机只做代码编辑、静态阅读和（可选的）单元测试。
- 任何"能跑起来就行"的本地临时改法不得提交；需要验证的行为必须由 Actions 产物或单测证明。
- 触发方式：推 `master` 出 artifact；推 `v*` tag 出 artifact 并自动创建 release。

## 3. 版本与 tag

- 发布版本由 tag 决定：`git tag v2.4.5 && git push origin v2.4.5`。
- CI 把 tag 去掉前缀 `v` 注入 `-PAPP_VERSION_NAME`，`versionCode = 100000 + GITHUB_RUN_NUMBER`（`V2rayNG/app/build.gradle.kts` 的 `defaultConfig` 支持这两个属性）。
- `versionName` 必须是纯数字点分（如 `2.4.5`）。`UpdateCheckerManager.normalizeVersion()` 只认 `^\d+(\.\d+)*$`，带后缀的 tag（`dev`、`2.4.10-rc1`）会被忽略而不是解析崩溃。
- 禁止移动、重写或强推已发布 tag。

## 4. App 内更新通道

两个通道，两个来源，顺序固定：**图床 → GitHub**。

| 通道 | 谁写 | 客户端怎么读 |
|---|---|---|
| 开发版（滚动） | `push master` → `build.yml` 发 prerelease `dev` + 图床同步 + 生成 `update.json` | 先读清单（图床 `v3ray/update.json` → gh-pages 镜像），版本按 `versionCode` 比较；「检查预发布版本」开关控制是否走这条 |
| 稳定版 | 推 `v*` tag → 签名 release | `releases/latest` 的资产直链（不走图床：dev 清单复用同一 versionName，喂给稳定版会装错包） |

- 更新检查：`AppConfig.APP_API_URL` = `https://api.github.com/repos/303562915/v3ray/releases`；
  清单地址是 `AppConfig.APP_UPDATE_MANIFEST_URL`（图床）与 `APP_UPDATE_MANIFEST_MIRROR_URL`（gh-pages raw）。
- 下载安装：`handler/AppUpdateManager.kt` 下载 release APK 到 `cacheDir/update/`，经 `${applicationId}.cache` FileProvider 交给系统安装器；需要 `REQUEST_INSTALL_PACKAGES` 权限（已在 Manifest 声明）。
- **多源切换**：`UpdateCheckerManager` 返回有序 `downloadUrls`（`dto/UpdateRoute.kt`），`UpdateSourceProbe` 用 `Range: bytes=0-0` 探一次（直连 → 本地代理），把可用的源排到最前；下载中某源失败就换下一个，**不跨源续传**。
- 图床是自建 `cloudflare-imgbed`（`AppConfig.APP_IMAGEBED_BASE`，目录 `v3ray`）：读免鉴权，上传由 CI 用 `IMAGEBED_TOKEN` secret 完成；`IMAGEBED_BASE` / `IMAGEBED_UPLOAD_URL` 可用仓库 Variables 覆盖。
- release 资产名必须形如 `v3ray_<version>_<abi>.apk`，且**必须包含 ABI 名**（`arm64-v8a`、`armeabi-v7a`、`x86_64`、`x86`）或 `universal`；改名会导致更新下载 404。
- 下载页：`site/index.html` + `site/update.json` 部署到 `gh-pages`，地址 `https://303562915.github.io/v3ray/`（Pages 已用 `gh api -X POST repos/303562915/v3ray/pages` 开启，源 = `gh-pages` 分支根目录）。
- `IMAGEBED_TOKEN` secret 已配置（与 unicanta 同一图床实例、同一匿名上传 token）；`Mirror to image bed` 已在 run `47088028749` 验证通过，图床对象可直链读取。
- **图床只留当前 dev 一套**：`Mirror to image bed` 跳过 tag 构建（稳定版只走 release 资产），`Prune old image bed builds` 每次构建后用 `POST /api/delete`（表单 `uid` + `id=<folder>/<name>`，幂等，`existed:false` 不算失败）删掉前 6 个 run 号的同名对象。图床没有匿名列举接口（`/api/list` 需管理登录），**只能按自己给的命名删**，所以不要给图床对象另起名，否则清不掉。2026-12-04 手动清过一轮 run 1–127，共 303 个对象（约 9 GB）。
- 切换分发渠道只改三个常量：`AppConfig.APP_REPO_OWNER`、`APP_REPO_NAME`、`APP_REPO_BRANCH`。

## 5. 签名

- CI 需要四个 secrets：`APP_KEYSTORE_BASE64`、`APP_KEYSTORE_PASSWORD`、`APP_KEY_ALIAS`、`APP_KEY_PASSWORD`。
- 首次配置运行一次 `pwsh tools/gen-keystore.ps1 -Repo 303562915/v3ray`，证书与口令落在 `signing/`（已被 .gitignore 忽略，禁止提交）。
- 缺少 secrets 时 CI 只构建 debug 签名 APK，且**不发布 release**——这种包不能用于自动更新（证书不固定会导致安装冲突）。
- 换证书 = 已安装用户无法覆盖升级。要换必须先规划迁移路径，不可随手重生成。

## 6. 原生依赖

- `V2rayNG/app/libs/libv2ray.aar` 由 CI 按 `AndroidLibXrayLite` 子模块 gitlink 的 tag 从 `2dust/AndroidLibXrayLite` release 下载。
- `libhev-socks5-tunnel.so` / `libhevsockstun.so` 由 `compile-hevtun.sh` + NDK 30 在 CI 编译。
- 这两类产物均不得提交；本地手工放入的副本只用于 IDE 索引。

## 7. 上游同步

- 同步上游：`git fetch upstream master` 后 merge 到本地分支，冲突时保留第 1–6 节的分发改动（`AppConfig` 的 URL 段、`CheckUpdateViewModel`/`CheckUpdateActivity` 的下载流程、`AppUpdateManager`、`build.yml`、`tools/`）。
- 与上游代码同名的资源键、`BuildConfig.DISTRIBUTION` 分支、`fdroid` flavor 逻辑保持上游行为，只在确实影响本项目分发时改动。

## 8. 参考项目与 UI 方法（新会话先读这一节）

本项目的界面目标是 FlClash 的观感 + Bettbox 的页面结构。参考源码分两处（**都只读**：禁止改、禁止提交、禁止在里面跑构建）：

| 项目 | 本地路径 | 上游 | 当前快照 | 用途 |
|---|---|---|---|---|
| FlClash | `../refs/FlClash` | `chen08209/FlClash` | `main` @`deba70d`（v0.9.5） | 布局、导航 dock、主题配置结构、玻璃参数 |
| Bettbox | `../refs/Bettbox` | `appshubcc/Bettbox` | `main` @`84fa281`（浅克隆） | 代理页/配置页结构、分组条、底栏（`google_bottom_nav_bar.dart`）、图标选择 |
| unicanta | `G:\trae\unicanta`（**工作区外，不进 refs**） | `303562915/unicanta` | `master` @`5ef21162` | **纯 Kotlin/Compose 的现成实现**：卡片、设置行、页面顶栏、屏幕导航、主题。比 Flutter 代码更可直接照抄 |

> unicanta 是同一个作者的 Canta fork（Compose Multiplatform：`composeApp` + `androidApp` + `desktopApp` + `webApp` + `server`），已在本地，**不要复制进工作区、也不要动它**，直接按绝对路径读。

关键文件索引（按要抄的东西查）：

| 要抄什么 | 去哪看 |
|---|---|
| 底栏胶囊 + 玻璃（FlClash） | `refs/FlClash/lib/pages/home.dart`、`refs/FlClash/lib/views/navigation.dart` |
| 底栏 tab 顺序与图标（Bettbox） | `refs/Bettbox/lib/common/navigation.dart`（`Icons.home` / `Icons.explore` / `Icons.folder_shared`）、`refs/Bettbox/lib/widgets/google_bottom_nav_bar.dart` |
| 代理页（节点列表） | `refs/Bettbox/lib/views/proxies/proxies.dart`、`proxies/card.dart`、`proxies/list.dart`、`proxies/tab.dart` |
| 配置页（订阅列表） | `refs/Bettbox/lib/views/profiles/profiles.dart`（卡片 / 用量条 / FAB / 空态） |
| 分组条 | `refs/Bettbox/lib/widgets/group_tab_bar.dart` |
| **Compose 现成写法**（卡片 / 设置行 / 顶栏） | `unicanta\composeApp\src\commonMain\kotlin\io\github\samolego\canta\ui\component\{AppCards,SettingsItem,ScreenTopBar}.kt` |
| Compose 主题 / 屏幕导航 | `unicanta\...\ui\fl\FlTheme.kt`、`unicanta\...\ui\navigation\Screen.kt` |
| 主题色板 | `refs/FlClash/lib/common/theme.dart`、本项目 `.../ui/mobile/compose/ThemeSeed.kt` |

更新参考源码（只拉取，不改动）：

```powershell
$env:HTTP_PROXY='http://127.0.0.1:3067'; $env:HTTPS_PROXY='http://127.0.0.1:3067'
git -C G:\trae\v3ray\refs\FlClash  pull --ff-only
git -C G:\trae\v3ray\refs\Bettbox  pull --ff-only   # 浅克隆，必要时 --unshallow
# unicanta 在 G:\trae\unicanta，属于另一个工作区，本仓库不去更新它
```

### 从 FlClash 抄过来的数值

| 参数 | FlClash 原值 | 本项目实现 | 落点 |
|---|---|---|---|
| 底栏高 | `_barHeight = 62` | 62dp | `NAV_HEIGHT` |
| 左右边距 | `_edgeMargin = 21` | 21dp | `NAV_EDGE_MARGIN` |
| 图标 | `_iconSize = 28` | 26dp（Android 上更稳） | `NAV_ICON_SIZE` |
| 标签字号 | `_labelSize = 10` | 10sp | `NavItem` |
| 背景模糊 | `blur: 12` | **20dp**（Android RenderEffect 掉对比度快，加厚才看得出高斯） | `NAV_GLASS_BLUR` |
| 玻璃底色 | alpha 0.55（亮）/ 0.62（暗） | 同值 | `glassStyle` |
| 发光细边 | `hairlineWidth: 0.67` | 0.7dp | `NAV_HAIRLINE` |
| 强调色板 | `defaultPrimaryColors` | 8 色 | `ThemeSeed.kt` |

### 从 Bettbox 抄过来的结构

| 元素 | Bettbox | 本项目落点 |
|---|---|---|
| tab 顺序 | dashboard → proxies → profiles → tools | `MainTab`：Home → Nodes → Subscriptions → Settings |
| tab 名称/图标 | Proxies / Profiles；explore、folder_shared、home | `tab_proxies` / `tab_profiles` 字符串键 + `ic_explore_24dp` / `ic_folder_shared_24dp` / `ic_home_24dp` |
| 代理卡片 | 20dp 圆角、名称 + 类型 + 延迟、长按菜单 | `MainServerPager.ServerListItem`（单 `⋮` = 更多菜单） |
| 分组头卡 | 组名 + 节点数 + 测速按钮 | `MainServerPager.GroupHeaderCard` |
| 配置卡片 | 首字母块 + 名称 + 用量条 + 溢出菜单 | `SubSettingActivity.SubscriptionCard` |
| 添加入口 | FAB | `SubSettingActivity` 的 `floatingActionButton` |

代码落点：

- 底栏组件 `V2rayNG/app/src/main/java/com/v2ray/ang/ui/mobile/main/component/MainNavigationBar.kt`
- 玻璃连接条 `.../main/component/MainBottomBar.kt`
- 主题色板 `.../ui/mobile/compose/ThemeSeed.kt`
- 主题状态 `.../ui/mobile/compose/Theme.kt` 的 `ThemeManager`

### UI 实现方法（改界面前必须遵守）

1. **玻璃效果**：用的是 `io.github.kyant0:backdrop`（`libs.versions.toml` 的 `backdrop` / `kyant-shapes`），不是 haze。宿主用 `rememberLayerBackdrop()` 记录页面，内容层挂 `.layerBackdrop(backdrop)`，悬浮层用 `Modifier.drawBackdrop(backdrop, shape = { Capsule() }, effects = { vibrancy(); blur(px); lens(px, px) }, ...)`。**没有 `layerBackdrop` 的内容层，玻璃只剩底色**。仅 API 31+ 是真模糊。
2. **可内嵌页面**：新页面要能当 tab 用时，加 `embedded: Boolean = false` 参数；内嵌时通过 `AppTopBar(visible = false)` 隐藏自带顶栏，由宿主提供顶栏。宿主悬浮元素（FAB 等）与底栏重叠时，用 `fabBottomInset` 之类参数把宿主实测高度传进去。
3. **颜色**：只用 `MaterialTheme.colorScheme`，不写死色值（`colorPing` 这类语义色除外）。
4. **尺寸**：图标 24–28dp，底部标签 10sp，卡片圆角 ≥ 18dp（对齐 Bettbox 用 20dp），悬浮元素圆角用全圆胶囊。
5. **动效从简**：不做 FlClash 的 lens 放大、jelly 挤压、hover 磁吸——那是 2000 行 Flutter 自绘，Android 上收益不匹配。
6. **不复制 Flutter 实现**：FlClash 的 `navigation.dart`、Bettbox 的 `proxies/*.dart`、`profiles.dart` 只能用来取结构与数值，不能逐行翻译；要照抄 Kotlin/Compose 写法时优先看 `G:\trae\unicanta` 的 `ui/component` 与 `ui/fl`。

## 9. 已有的定制功能（不要重复实现）

- **更新通道**：`AppConfig` 的 `APP_REPO_*` → `UpdateCheckerManager`（查 release）→ `AppUpdateManager`（下载）→ `ShizukuInstaller` / 系统安装器。
- **Shizuku 静默安装**：`handler/ShizukuInstaller.kt` + `service/UserService.kt` + `aidl/com/v2ray/ang/IUserService.aidl`。`Shizuku.newProcess` 在 13.1.5 已是 private，不要再尝试。
- **主题**：8 个强调色 + 纯黑 + 动态取色，状态在 `ThemeManager`，设置项在 `SettingsScreen` 顶部 UI 组。
- **底栏**：`MainNavigationBar` 四个 tab。抽屉已移除；`MainDrawer.kt` 保留但无人调用。页面归属见下表。
- **设置页「更多」分组**：只保留系统级入口（备份恢复、日志、检查更新、关于）。

### 页面归属表（新增功能按此归位，不要往设置页堆）

| Tab | 主内容 | 顶栏入口 | 二级页面 |
|---|---|---|---|
| 节点 | 连接状态条 + 分组 tab + 节点列表 | 搜索；定位；`⋮` 批量操作（重启服务 / 全部删除 / 删除重复 / 导出全部 / 按测速排序 / 真连接测速 / 节点页设置） | 节点编辑器、代理链、分组管理、AppPicker |
| 订阅 | 订阅列表（可拖拽排序） | **`+` 导入**（二维码/剪贴板/文件/各协议/策略组/代理链）；更新全部；FAB 新建订阅 | SubEdit、订阅设置 |
| 路由 | 路由规则列表（可拖拽、域名策略） | `+` 新建规则；`⋮` 剪贴板导入导出、**用户资产**、**分应用代理** | RoutingEdit、UserAsset、UserAssetUrl |
| 设置 | 全部配置项（UI/主题/语言/VPN/DNS/核心/MUX/分片/观测器/高级/模式/root） | — | 更多分组：备份恢复、日志、检查更新、关于 |

- 节点页顶栏标题直接用 tab 名「代理」（原来复用 `title_server`＝「配置项」，读着像配置页的名字）；左侧不再放设置入口，顶栏只剩搜索、定位、`⋮`，设置统一从底栏进。
- **托管模式关着就不生成、也不显示地区组**：`SettingsManager.managedRegions()` 为空时，启动只做同步（`MainViewModel.syncManagedRegionGroups` → `ManagedRegionGroups.sync(emptySet())`），老版本自动种下的地区策略组在这一步被清掉，代理页也不出地区卡片；手写过滤的策略组不在清理范围（`planRegionGroups` 只认内置 region filter）。「自动选择」组不再自动创建，已存在的保留。

TV 端（`ui/tv/`）是独立界面，不受此表约束。

### 9.1 内存硬约束（新增功能的前置条件）

**任何新功能 / 改动都不得抬高 App 进程的内存占用。这是加功能的先决条件，不是优化项。**

1. **基线零增量**：功能落地后，`com.v2ray.ang` 进程的常驻内存（PSS、Java heap、native heap）不得比改动前更高。判断口径是「稳定态基线」，不是启动瞬间。
2. **禁止长期常驻占用**：不得新增常驻后台的轮询、定时器、心跳、长连接监听、隐藏 WebView、无上限缓存、全局静态持有（`Context`、集合、Bitmap、大对象）。功能做完必须释放干净，不用时内存要回落。
3. **允许短时间峰值**：测速、批量更新订阅、批量导入、解析大配置、生成二维码这类瞬时高占用可以，但必须满足：
   - 有明确结束点，操作完成或取消后立刻释放（取消协程 scope、关流、清 Bitmap / 缓存、置空引用）；
   - 有上限（并发数、批大小、缓存条数、解码尺寸），不做无边界 `map` / `collect` / 一次性读入整份数据；
   - 不在主线程持有大对象，不靠 GC 兜底。
4. **实现选择顺序**：能复用现有状态/缓存的不新建；能流式处理的不全量加载；能懒加载的不预加载；能 `WeakReference` / 生命周期作用域绑定的不做全局静态。
5. **验收**：交付说明里必须能回答「这个功能在空闲态占多少、峰值多少、什么时候释放」。答不出来视为未完成。

## 10. 已知问题与下一步（接手时从这里继续）

已知问题：

1. 玻璃只在 **API 31+** 是真实背景模糊（RenderEffect），低版本 `backdrop` 自动降级为半透明色块。
2. **TV 端**（`ui/tv/`）未适配新底栏和主题色，仍是旧界面。
3. 导航栏选中态是静态淡色胶囊，没有 FlClash 的滑动跟随动画。
4. 路由 tab 内嵌后，预设规则/二维码导入只在独立 `RoutingSettingActivity` 里；tab 内只有剪贴板导入导出。
5. 包名仍是 `com.v2ray.ang`，签名与官方版不同，安装前需卸载官方版。
6. **未做真机验证**：玻璃渲染性能（低端机掉帧）、Shizuku 授权→静默安装闭环。
7. `MainDrawer.kt` / `MainDrawerContent` / `MainDestination` 仍是死代码，清理前先确认没有外部引用。

下一步建议（按产品价值排序）：

1. **国家策略组首屏**：用现成的 `ProfileItem.policyGroupFilter`（正则过滤节点备注）+ `BalancerStrategyType.leastPing` 实现「日本/美国/新加坡」一键切换，零内核改动。
2. **仪表盘首页**：连接大按钮 + 当前出口国家（`IPAPIInfo` 已可解析）+ 延迟，替代现在的连接条。
3. **流量看板**：`CoreServiceManager.queryAllOutboundTrafficStats()` 已经能取每个出站的实时上下行，目前只喂给通知栏。
4. **TV 端适配**底栏与主题。

## 11. 交付节奏（用户明确要求）

- **每次改完代码都要推到 `origin master` 让 GitHub Actions 跑**，不要等用户再问；本机只做编辑与静态检查（见第 2 节，禁止本地 assemble/bundle/publish/install）。
- 推完要跟到 CI 出结果，失败就修到绿再交付。
- **每次交付必须报这次构建落在哪个开发版**：`dev` 构建的 `versionName = 检出基线 + "." + GITHUB_RUN_NUMBER`（例：`2.4.4.61`），`versionCode = 100000 + GITHUB_RUN_NUMBER`（例：`100061`）。交付说明固定写三项：提交号、run id、`versionName / versionCode`，并说明它出现在 `dev` 预发布与图床 `v3ray/update.json`（客户端开「检查预发布版本」后可见）。同一 `dev` 预发布只保留最新一版资产，后一次推送会覆盖前一次的版本号。
- 需要出可安装版本时打 tag：`git tag v<纯数字点分版本>` + `git push origin <tag>`，CI 自动建 release；下一个版本号取现有最大 tag +0.0.1。

## 12. 工作区通用流程（在 `../AGENTS.md`）

跨仓库的作业方式写在**工作区总纲** `../AGENTS.md`，进入本目录干活前按需查阅，本文件与之冲突时以本文件为准：

| 需要什么 | 去哪一节 |
|---|---|
| 铁律：构建只在 Actions、不补工具链 | `../AGENTS.md` §0 |
| 标准推进：`git status → add → commit → push → 报提交号` | §2 |
| 取 run / 取 APK（`gh run list/watch/download`） | §3 |
| 编译失败只读 `--log-failed`、不本地重建环境 | §4 |
| 提交前自检清单（locale 11 份、workflow yml、包名、versionName） | §5 |
| 发版节奏（日常推 master / 正式版 tag / 一天最多一个正式版） | §6 |
| 用户快捷词与语音转写还原、猜错即登记词表 | §7 |
| 多会话台账 `session-tasks/`、验收四条件、事件驱动汇报 | §8 |
| 依赖告警分级与 2 次 CI 试错上限 | §9 |
| 应用内更新排查（检查/下载/安装分段） | §10 |
| 图床镜像与更新分发（顺序、清单、回读校验、默认图床） | §11 |

## 13. 本轮定制台账：改了什么、在哪里、怎么用

> 2026-12-03 ～ 04 这批改动的定位索引。接手时先看这一节，再动代码。

### 13.1 设置页结构（当前形态）

```
设置 tab（2026-12-05：主页只留高频 + 三个入口 + 关于）
├── 分流与选路   分流规则 · 分应用代理 · 自动选节点 · 节点过滤
├── 外观         界面设置
├── 网络设置 →   NetworkSettingsPage：VPN 与隧道 · 本地代理 · DNS · 运行模式
├── 通用设置 →   GeneralSettingsPage：内核开关 · 托管模式 · 日志
├── 高级设置 →   AdvancedSettingsPage：内核设置 Core · 连接调优 Tuning
└── 关于         （留主页；因为关于页里带「检查更新」）
```

- 原则：主页只放**高频**（分流、外观）和三个入口，外加「关于」（更新入口在里面）；其余按用途归位——网络连接类进「网络设置」，日常但低频的进「通用设置」，深层内核/调优进「高级设置」。`SettingsPage` 枚举：`General` / `Network` / `Advanced` 三个入口；`Kernel`、`Managed` 已从枚举移除（内容就地展开）。新增键 `title_general_settings` / `title_network_settings` / `settings_group_general`（11 个 locale 已同步）。
- **通用设置页不再有子页**：三张卡片就地展开——① 内核（内核开关 / 连接后释放界面 / 自动恢复 / 电池优化）② 服务分流（17 个服务开关，`ManagedServiceSwitchCard`）③ 其他（地区分组 / 分流出口 / 禁用 QUIC / 日志，`ManagedOtherCard` 的 `extraRows` 塞日志行）。只有地区列表和出口选择两个放不下一行的选择器仍用对话框。改这里不要又拆成二级页。
- 返回时首页滚动归零：`SettingsScreen` 持有 `homeScrollState`，`LaunchedEffect(page)` 在 page 回到 null 时 `scrollTo(0)`；这样点进二级页再退出，列表不会停在中途（之前会被读成「页面自己往下滑」）。
- `SettingsPage` 枚举是页面注册表（`ui/mobile/settings/SettingsPage.kt`）：新增一页 = 加枚举项 + 在 `SettingsSectionScreen` 的 `when` 里加分支 + 在主页或三个二级索引页加一行。`SettingsSectionScreen` 带 `onPageSelected`，供二级页跳到下一级。
- 中文设置说明已全部压成一行（31 条），只有 zh-rCN / zh-rTW 改过，其它语言保留原状。

### 13.2 连接与内核行为

| 功能 | 开关位置 | 实现 |
|---|---|---|
| 连接后释放界面（保留/关闭任务/结束进程） | 内核 → 内核开关 | `PREF_RELEASE_UI_ON_CONNECT`；**只在本窗口点了连接后释放一次**，重开 App 不会退出（`MainScreen` 的 `releasePending` + `dispatchAction`） |
| 启动 / 停止内核 | 内核 → 内核开关 | 与磁贴同一条 `MSG_STATE_TOGGLE`，由 daemon 判断方向（`CoreServiceManager`） |
| 被系统结束后自动恢复内核 | 内核 → 内核开关 | `PREF_KERNEL_AUTO_RESTORE`；关 = 三个服务返回 `START_NOT_STICKY` |
| 后台保活（电池优化） | 内核 → 内核开关 | 跳 `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` |
| 快捷磁贴 | 通知栏 | `QSTileService.onClick` 只发 toggle，不再读 `qsTile.state`（避免状态滞后把「关」变成「开」） |
| 服务不随任务移除停止 | Manifest | 三个核心服务都有 `android:stopWithTask="false"` |

### 13.3 节点加密告警

Xray 26.x 移除了 `allowInsecure`，任何残留都会让配置解析失败。处理链：
`handler/InsecureCertPinner.kt`（按 GUID 现抓指纹写 `pinnedCA256`，2.5 s 上限）→ `CoreConfigManager.getV2rayConfig` 顶部调用 → `V2rayNG...V2rayConfig` 不再输出 `allowInsecure`。UI 侧告警由 `core/InsecureNodeWarning.kt` + `PREF_IGNORE_INSECURE_NODE_WARNING` 控制。

### 13.4 构建与版本

- dev 构建的 `versionName` = 检出基线 + `.` + `GITHUB_RUN_NUMBER`（例 `2.4.4.106`），`versionCode = 100000 + run`。老 dev 资产会在发布前被删掉，只保留最新一套。
- `AngApplication` 不再在 `onCreate` 初始化 WorkManager（改为 `Configuration.Provider` 惰性初始化，`SubscriptionUpdater` 里兜底），这是省内存的主要一手。

### 13.5 踩过的坑（别重复）

1. **不要用行号批量改 Kotlin**：文件常被其它会话重排，行号一偏就把结构改坏（本轮两次）。要改就 `read` 后用精确文本 `edit`，或直接 `git checkout -- <file>` 重来。
2. **`git checkout -- <file>` 是安全网**：包名、缩进、换行（工作区是 LF）不对时先恢复再重做。
3. **改字符串必须 11 个 locale 同时加 key**，否则资源合并报错；只润色中文时只动 zh-rCN / zh-rTW。
4. **`title_advanced` = 「进阶设置」**，是上游旧译名；新入口统一用 `title_advanced_settings`（高级设置），别混用。
5. 磁贴/服务类改动无法本地验证，必须真机确认「划掉任务后 VPN 是否存活」。

LOCAL INSTRUCTIONS - END

## Scope and precedence

This file applies to the entire repository. Read the applicable scoped guide before editing any
listed path, including when the agent starts at the repository root:

- Read `V2rayNG/app/src/main/java/com/v2ray/ang/service/AGENTS.md` for
  `V2rayNG/app/src/main/java/com/v2ray/ang/service/`,
  `V2rayNG/app/src/test/java/com/v2ray/ang/service/`, and these paths under
  `V2rayNG/app/src/main/java/com/v2ray/ang/`: `core/CoreServiceManager.kt`,
  `core/LauncherManager.kt`, `root/`, `contracts/ServiceControl.kt`,
  `contracts/Tun2SocksControl.kt`, `handler/NotificationManager.kt`,
  `helper/MessageHelper.kt`, and `helper/NotificationHelper.kt`.
- Read `V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md` for
  `V2rayNG/app/src/main/java/com/v2ray/ang/ui/` and
  `V2rayNG/app/src/test/java/com/v2ray/ang/ui/`.

Follow both guides in scoped paths. A scoped rule overrides a root rule only when they require
incompatible actions; every other root rule remains active.

## Requirement language

- `must`, `must not`, `only`, and `never` are mandatory. Only the current user request or linked
  acceptance criteria can state an exception; agent inference cannot.
- `Task scope` is the named files and behavior plus dependency, test, or build edits that a
  compiler or required validation proves necessary. Every other change is outside scope.
- `Changed behavior` includes direct and downstream build-time or runtime effects through callers,
  consumers, storage, IPC, and resources.
- `Supported` versions, ABIs, distributions, and locales are exactly those declared by
  `V2rayNG/app/build.gradle.kts` and `.github/workflows/build.yml` inputs.
- A behavior is `verified` only when its named check passed on branch HEAD. Otherwise list the
  exact unrun check and blocker, and do not call the behavior verified.

## Existing code is not a compliance baseline

- These guides define the target state; they do not claim that this checkout, an older commit, or
  another worktree complies. Existing code shows current behavior and is not permission to repeat
  a pattern.
- A `touched declaration` is any function, property, class, composable, resource entry, manifest
  element, or Gradle block containing an added or removed line. Inspect it and every caller or
  consumer whose contract changes against all applicable rules before editing.
- Every new declaration and changed behavior must comply. Inspect a helper or pattern before
  reusing it. Tests prove only their assertions; names, green builds, and prior approval prove
  nothing else.
- Do not repair unrelated violations. Fix a violation left on a task-changed execution path in the
  same branch; if that would change behavior outside scope, request approval first. Report any
  remaining violation that blocks required validation.

## Agent-guide synchronization and PR boundary

- `AGENTS.md` files are the only rule source. `CLAUDE.md`, `GEMINI.md`, and
  `.github/copilot-instructions.md` are routing shims and must only load or point to applicable
  `AGENTS.md` files.
- Feature, fix, and release branches use instruction files from fetched `upstream/master` as their
  baseline. If `upstream` is absent, run
  `git remote add upstream https://github.com/2dust/v2rayNG.git`; otherwise require
  `git remote get-url upstream` to print exactly that URL. Successfully run
  `git fetch upstream master` before comparison. An agent-instruction branch uses its HEAD and
  working diff as the proposal.
- At task start and after each upstream merge or rebase, synchronize canonical instructions into
  the worktree without deleting local-only text. Compare them with:

  ```sh
  git diff upstream/master -- ':(glob)**/AGENTS.md' ':(glob)**/CLAUDE.md' ':(glob)**/GEMINI.md' .github/copilot-instructions.md
  ```

  After synchronization, every displayed difference must be inside a local-only block. If a branch
  predates the files, keep copied versions untracked or unstaged; acquire tracked copies only by
  merging or rebasing their upstream commit.
- User-, machine-, worktree-, and temporary text is local-only. Put it in `AGENTS.md` between
  visible lines `LOCAL INSTRUCTIONS - START` and `LOCAL INSTRUCTIONS - END`.
  Unless the task targets agent instructions, treat every pre-existing instruction-file difference
  as local-only.
- Keep local-only text unstaged and uncommitted. Never use `git add .`, `git add -A`, or
  `git commit -a` in that worktree. Stage task paths explicitly; never delete, restore, or overwrite
  local instructions to clean the worktree.
- Before each commit, push, or PR update outside agent-instruction scope, run both commands. Both
  must print no paths; otherwise stop and remove the instruction change from the staged or branch
  diff without altering its working copy.

  ```sh
  git diff --cached --name-only -- ':(glob)**/AGENTS.md' ':(glob)**/CLAUDE.md' ':(glob)**/GEMINI.md' .github/copilot-instructions.md
  git diff --name-only upstream/master...HEAD -- ':(glob)**/AGENTS.md' ':(glob)**/CLAUDE.md' ':(glob)**/GEMINI.md' .github/copilot-instructions.md
  ```

- Commit instruction files only for a task explicitly limited to agent instructions. The branch
  and PR may contain only `AGENTS.md` and necessary routing-shim changes; name agent instructions
  in the PR title and state that exclusive scope in the body.

## Project boundaries

- The Android project is under `V2rayNG/` and uses Kotlin, Gradle Kotlin DSL, Compose, Material 3,
  coroutines, and AndroidX lifecycle. Read dependency versions from
  `V2rayNG/gradle/libs.versions.toml`, SDK levels from `V2rayNG/app/build.gradle.kts`, and CI tools
  from `.github/workflows/build.yml`; never copy those numbers into a guide.
- `AngApplication` initializes MMKV, app locales, WorkManager, defaults, and theme state. Persist
  application data through `MmkvManager` or `SettingsManager`; do not create `SharedPreferences`
  or another path for data they own.
- `core/` owns native configuration and lifecycle, `handler/` data and application operations,
  `service/` Android services, and `ui/` Compose activities, components, and ViewModels. Put new
  code in its owner unless a scoped guide names a narrower owner.
- Shared lifecycle and configuration code must retain VPN, proxy-only, and root-mode branches.
  Change one mode only when task scope names it; gate the change and preserve the other modes.
- `AndroidLibXrayLite` is native-core source. `V2rayNG/app/libs/libv2ray.aar` and the HEV libraries
  are generated inputs; do not modify or commit them unless task scope upgrades a native dependency.
  Such a PR must identify the source revision and verify every app-declared ABI.

## Build and validation

Before building a clean checkout, initialize submodules recursively and reproduce the HEV and AAR
steps in `.github/workflows/build.yml`. The AAR revision must match the `AndroidLibXrayLite` gitlink
from `git ls-tree HEAD AndroidLibXrayLite`. Take build-tool versions from that workflow and
`V2rayNG/gradle/libs.versions.toml`.

Run Gradle from `V2rayNG/`, using `gradlew.bat` in Windows PowerShell or `./gradlew` on POSIX. Use
the Play Store debug variant unless task scope names another distribution.

Apply every matching validation rule:

- Documentation only: run `git diff --check`; no Gradle task is required.
- Kotlin/Java production code: run the test class that asserts each changed behavior, then
  `:app:testPlaystoreDebugUnitTest` and `:app:compilePlaystoreDebugKotlin`.
- Resources, manifest, Gradle, dependencies, or native packaging: run
  `:app:assemblePlaystoreDebug`.
- F-Droid only: replace `Playstore` with `Fdroid`. Run both variants when shared code branches on a
  flavor, `BuildConfig.DISTRIBUTION`, or a flavor-specific resource or dependency.
- Android service lifecycle, framework callback, native interaction, permission, accessibility,
  focus, or state restoration: also run an emulator or physical-device check.

Add or update JUnit tests under `V2rayNG/app/src/test/java/` for changed deterministic logic. Report
an unavailable required check under the exact label `Not run`, with its command or scenario and
reason. A compile or assembled APK does not verify runtime behavior.

There is no enforced Kotlin formatter. Preserve local indentation and import order. Do not change
whitespace outside touched declarations or reorder imports except as the diff requires.

## Repository-wide coding rules

- Keep the diff inside task scope; exclude unrelated refactors, upgrades, generated files,
  translation cleanup, renames, and formatting-only changes.
- Use server GUIDs and group IDs for persistence, asynchronous work, and UI state. Never use a
  list index, adapter position, or paging position as server or group identity.
- Run disk, network, package-manager, native, bitmap, and CPU-intensive work off the main thread.
  Own each asynchronous operation with a named lifecycle or ViewModel scope and cancel it when the
  owner ends or newer work supersedes it.
- Put all visible and accessibility text in Android resources. Update every locale in
  `androidResources.localeFilters` for each changed key, preserving placeholders, plurals, and
  formatting tags.
- Never rename or delete a persisted, serialized, routing, import, or export field without a
  backward-compatible migration and a regression test reading the preceding released format.
  Multi-record writes must complete together or restore/remove partial writes on every failure.
- Log recoverable failures through `LogUtil`, including operation, mode/component, non-secret
  stable ID when available, and exception. Never log credentials, full proxy URLs, private keys,
  or exported configurations.
- Before adding a constant, helper, manager, repository, or state holder, search its owner. Extend
  an owner that controls the same data or lifecycle. Create a new abstraction only for different
  ownership or lifetime, and state that distinction in code or the PR.
- A platform workaround needs a comment naming its Android/API or vendor boundary, prevented
  failure, and exact removal condition.

## Deprecated, experimental, and version-gated APIs

- Introduce a deprecated API only for a supported-version fallback lacking the replacement, a
  required deprecated callback/interface member, or a documented platform/vendor defect that
  blocks acceptance criteria. The defect requires a test or linked upstream issue.
- Isolate each permitted deprecated call in one compatibility function or adapter. Comment the
  reason and an exact removal trigger. Use the stable API wherever available.
- Scope `@Suppress("DEPRECATION")` or `@SuppressLint("<IssueId>")` to the containing expression or function.
  Class scope is allowed only when every member implements the same required deprecated interface;
  file, package, and module scope is forbidden. Never suppress permission, background-execution,
  lifecycle, or security requirements.
- Guard every API above `minSdk` by SDK or extension version in the same function, or use
  `@RequiresApi` only when every entry point is guarded. Mark reusable guards
  `@ChecksSdkIntAtLeast`. Lower versions must use an
  existing API, return explicit unsupported status, or hide/disable the feature; never crash or
  report false success.
- Add or expand an experimental API only when no stable API meets named acceptance criteria, its
  dependency is pinned in `libs.versions.toml`, a project-owned stable interface contains it and
  excludes it from persisted data, IPC payloads, and public shared contracts, a regression test
  covers it, and a comment names the opt-in marker and exact reevaluation condition.
- Put `@OptIn` on the direct function/property, or on a class only when multiple members need it.
  File and module opt-ins are forbidden. Existing experimental use outside scope does not permit a
  new call site.
- A preview/canary SDK or alpha dependency is allowed in production only when the request or linked
  issue requires it. Keep a stable path for supported non-preview devices, gate by runtime API or
  feature availability, and test both paths. After an API guard, opt-in, or lint suppression, run
  `:app:lintPlaystoreDebug` and also `:app:lintFdroidDebug` when behavior differs by distribution.
