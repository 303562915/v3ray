# v3ray

基于 [v2rayNG](https://github.com/2dust/v2rayNG) 的 Android 客户端二次开发分发版，内核使用 [Xray core](https://github.com/XTLS/Xray-core)（兼容 v2fly core）。

An Android V2Ray client, forked from [v2rayNG](https://github.com/2dust/v2rayNG) and distributed from this repository.

[![API](https://img.shields.io/badge/API-24%2B-yellow.svg?style=flat)](https://developer.android.com/about/versions/lollipop)
[![GitHub Releases](https://img.shields.io/github/downloads/303562915/v3ray/latest/total?logo=github)](https://github.com/303562915/v3ray/releases)
[![Build](https://github.com/303562915/v3ray/actions/workflows/build.yml/badge.svg)](https://github.com/303562915/v3ray/actions/workflows/build.yml)

---

## Download / 下载

**下载页 / Download page**

https://303562915.github.io/v3ray/

页面会自动列出可用下载源（图床镜像 → GitHub），并逐个探测可用性。

**GitHub Releases**

https://github.com/303562915/v3ray/releases

两个通道：

| 通道 | 来源 | 说明 |
|---|---|---|
| 稳定版 | 推 `v*` tag 生成的 release | 建议日常使用；走 GitHub release 资产直链 |
| 开发版（滚动） | `master` 每次构建产生的 `dev` 预发布 | 含最新改动，可能有回归；需在 App 内打开「检查预发布版本」 |

资产命名固定为 `v3ray_<version>_<abi>.apk`，ABI 为 `arm64-v8a` / `armeabi-v7a` / `x86_64` / `x86`，另有 `universal` 整包。

开发版版本号是「基线版本 + 构建号」（例如 `2.4.4.512`），每次构建都不同，客户端靠它判断有没有新构建；同一个 `dev` 预发布只保留最新一版资产。

> [!IMPORTANT]
> 包名与官方版相同（`com.v2ray.ang`），但签名证书不同。**安装前请先卸载官方 v2rayNG**，否则会提示签名冲突。覆盖升级只在本项目的包之间成立。
>
> Same package name as the official build with a different signing certificate. Uninstall the official v2rayNG first; in-place upgrades only work between v3ray builds.

---

## 与原版的差异 / What's different

- **应用内更新**：自带更新通道（图床清单 → GitHub），多源探测、失败自动切换；稳定版与开发版互不串包。
- **Shizuku 静默安装**：检测到 Shizuku 授权时走静默安装，否则交系统安装器。
- **首页仪表盘**：连接开关、当前节点与运行时长、实时上下行，以及测当前节点 / 全部测速 / 更新订阅 / 分应用代理四个快捷入口。
- **界面重做**：Compose + 悬浮底栏（首页 / 节点 / 订阅 / 设置四个 tab）、8 个强调色 + 纯黑 + 动态取色主题。参考 FlClash 的移动端观感。玻璃透视底栏默认关闭，在「设置 → 界面」里开启；真实背景模糊需要 API 31 及以上，低版本降级为半透明色块。
- **路由与策略**：路由规则移入「设置 → 高级」，支持分组策略（策略组 / 代理链 / 分应用代理）。
- **分发**：更新源、图床镜像、下载页全部指向本仓库，不依赖上游发布。

其余功能与上游一致：订阅、分组、测速、分应用代理、DNS、MUX、分片、观测器等。

上游变更说明见 [2dust/v2rayNG](https://github.com/2dust/v2rayNG)。

---

### Geoip and Geosite

- geoip.dat 与 geosite.dat 位于 `Android/data/com.v2ray.ang/files/assets`（部分设备路径不同）
- App 内「下载」获取该 [仓库](https://github.com/Loyalsoldier/v2ray-rules-dat) 的增强版本（需要一个可用代理）
- 最新官方 [域名列表](https://github.com/Loyalsoldier/v2ray-rules-dat) 与 [IP 列表](https://github.com/Loyalsoldier/geoip) 可手动导入
- 同目录可放第三方 dat 文件，例如 [h2y](https://guide.v2fly.org/routing/sitedata.html#%E5%A4%96%E7%BD%AE%E7%9A%84%E5%9F%9F%E5%90%8D%E6%96%87%E4%BB%B6)

---

## 构建 / Build

**出包只在 GitHub Actions**，唯一入口 `.github/workflows/build.yml`：

- 推 `master` → 构建未签名产物（artifact）+ 同步图床 + 生成 `update.json` + 更新 `dev` 预发布；`dev` 版本号取检出中的基线版本追加构建号（如 `2.4.4.512`），上传前清空上一版资产
- 推 `v<纯数字点分>` tag → 构建、签名并自动创建 release；`versionName` 取 tag 去掉 `v` 前缀

签名需要四个 secrets：`APP_KEYSTORE_BASE64`、`APP_KEYSTORE_PASSWORD`、`APP_KEY_ALIAS`、`APP_KEY_PASSWORD`。缺少时只出 debug 签名包且不发布。

本机不做 `assemble*` / `bundle*` / `publish*` / `install*`，不手工签名，不安装或修补 JDK / Android SDK / NDK / Gradle 工具链。本地只做源码编辑与静态检查。

原生依赖：

- `V2rayNG/app/libs/libv2ray.aar` 由 CI 按 `AndroidLibXrayLite` 子模块 gitlink 的 tag，从 [2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite) release 下载，不提交
- `libhev-socks5-tunnel.so` / `libhevsockstun.so` 由 `compile-hevtun.sh` + NDK 在 CI 编译，不提交

在模拟器上运行需要给 VPN 权限：`appops set com.v2ray.ang ACTIVATE_VPN allow`（WSA 同理）。

---

## 更新分发 / Update distribution

客户端更新链路（`AppConfig` → `UpdateCheckerManager` → `AppUpdateManager`）：

1. 稳定版：`releases/latest` 的资产直链
2. 开发版：读 `update.json` 清单，按 `versionCode` 比较；清单地址 `APP_UPDATE_MANIFEST_URL`（图床）→ `APP_UPDATE_MANIFEST_MIRROR_URL`（gh-pages raw）
3. 下载前用 `Range: bytes=0-0` 逐源探测，可用的排到最前；单个源失败换下一个，不跨源续传

GitHub 始终是权威源，图床（自建 `cloudflare-imgbed`，目录 `v3ray`）只是镜像：上传失败只告警，不阻断构建。图床对象名固定，靠覆盖更新，所以老版本地址会失效——客户端必须保留多源回退。

---

## 上游与许可 / Upstream & license

- 上游：https://github.com/2dust/v2rayNG
- 本项目 `origin`：https://github.com/303562915/v3ray
- 许可证沿用上游（GPL-3.0）

---

## 社区 / Community

以下为上游社区，与本站分发无关：

- Telegram 群组：https://t.me/v2rayN
- Telegram 频道：https://t.me/github_2dust
