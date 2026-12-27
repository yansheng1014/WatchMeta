# WatchMeta

<p align="center">
  <strong>专为国行 Wear OS 智能手表打造的原生 Clash Meta (mihomo) 代理客户端</strong>
</p>

<p align="center">
  <a href="https://github.com/yansheng1014/WatchMeta/releases/latest">
    <img src="https://img.shields.io/github/v/release/yansheng1014/WatchMeta?style=flat-square&logo=github" alt="Latest Release" />
  </a>
  <a href="https://github.com/yansheng1014/WatchMeta/actions/workflows/build.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/yansheng1014/WatchMeta/build.yml?branch=main&style=flat-square&label=CI%20Build" alt="Build Status" />
  </a>
  <img src="https://img.shields.io/badge/Wear%20OS-Material%203-4285F4?style=flat-square&logo=wearos&logoColor=white" alt="Wear OS Material 3" />
  <img src="https://img.shields.io/badge/Core-mihomo%20(Clash%20Meta)-00A86B?style=flat-square" alt="mihomo Core" />
  <a href="./LICENSE">
    <img src="https://img.shields.io/github/license/yansheng1014/WatchMeta?style=flat-square" alt="License GPL-3.0" />
  </a>
</p>

**WatchMeta**（包名：`com.yansheng.clash`）是一款面向 **三星 Galaxy Watch 7 国行版（Wear OS 5 / One UI 6 Watch）** 及其他 Wear OS 圆屏手表深度适配的 **Clash Meta (`mihomo`)** 原生客户端。

针对国行手表系统阉割 `VpnService` 授权界面导致传统代理软件无法使用的痛点，WatchMeta 采用 **内置原生内核 + 免 VPN 全局 HTTP 代理** 架构，结合 **Wear Compose Material 3** 圆屏交互规范，在手表端实现开箱即用、低功耗、防假断网的完整代理体验。

---

## 核心特性

### 1. 完整 Clash Meta (`mihomo`) 内核能力
- **全协议无裁剪**：内置上游原版 `mihomo` 内核，完整支持 **VLESS（Reality / Vision / gRPC / WS / XHTTP）、VMess、Trojan、Shadowsocks / SS-2022、Hysteria / Hysteria2、TUIC v4/v5、WireGuard、AnyTLS、Snell、Mieru、SSH、HTTP/SOCKS5** 等全部协议。
- **离线规则库内置**：APK 内置完整 `geoip.metadb` 与 `geosite.dat`（移除冗余 `Country.mmdb`），首次冷启动自动释放，国内直连环境 100% 离线兼容 `gfw` 等完整规则集。
- **标准操作对齐**：
  - 采用 Clash Meta 标准 `http://cp.cloudflare.com/generate_204` + `5000ms` 整组并发测速（`GET /group/{group}/delay`）。
  - 订阅拉取采用标准 `User-Agent: clash.meta/1.19.35`，代理运行中优先走本地代理通道并支持直连回退。
  - 原生开启 `profile: { store-selected: true, store-fake-ip: true }`，跨重启持久记住所有策略组的选中节点。
  - 切换订阅优先走 `PUT /configs?force=true` 原子热重载（`config.staging.yaml`），毫秒级切换不断网；全局/规则/直连切换自动同步 `GLOBAL` 指针并清理存量连接。

### 2. 免 VPN 架构与防假断网守护
- **一次授权，永久免电脑**：通过一次 `WRITE_SECURE_SETTINGS` 授权即可自动管理全局系统 HTTP 代理（重启手表不失效）；同时支持无授权纯本地 Mixed 端口（`127.0.0.1:7890`）。
- **四重防假断网保障**：
  1. 冷启动单进程直拉内核并实时捕获启动日志，确认端口就绪后才接管系统代理；异常退出瞬间中止并精准提取报错；
  2. 手动停止、异常退出、服务销毁时立即写回 `http_proxy = :0` 恢复直连；
  3. 监听系统 `BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED` / `ACTION_SHUTDOWN` 广播自动清理残留代理；
  4. 内置局域网与回环地址排除列表，并在设置页提供「一键恢复直连」紧急按钮。

### 3. 专为 Wear OS 圆屏打磨的交互与持久化
- **Wear Compose Material 3 原生规范**：全面使用 `AppScaffold`、`ScreenScaffold`、`TransformingLazyColumn`、`SurfaceTransformation`、`EdgeButton` 与圆屏安全留白，彻底消除表盘时间遮挡与底部裁切。
- **全链路状态持久化**：按配置 ID 独立记住上次查看/操作的策略组、节点测速延迟与超时状态、单/双列视图与「延迟序/默认序」排序状态。
- **多方式配置管理**：
  - **局域网扫码导入**：内置临时 HTTP 服务 + 二维码，手机浏览器直传订阅链接或上传 `.yaml` 文件（离开页面自动关闭，内置 10MB 防 OOM 保护）；
  - **本机文件管理器**：直接浏览手表存储导入或覆盖更新本地 YAML；
  - **手表输入订阅链接**：支持为本地 YAML 绑定远程订阅链接；
  - **统一更新**：一键更新全部远程订阅、本地磁盘源文件及内核 `proxy-providers` / `rule-providers`。
- **表盘磁贴与低功耗常驻**：提供独立 Wear OS Tile 磁贴一键启停；前台通知栏集成 `OngoingActivity` 实时状态；息屏自动暂停 WebSocket 流量推流与通知刷新，可调节 `32 / 48 / 64MB` 内存上限。

### 4. 安全加固
- 本地 External Controller（`127.0.0.1:9090`）默认生成随机 `secret` 并强制 `Bearer` 鉴权，防止第三方应用越权操作内核。
- `BootCleanupReceiver` 严格校对系统广播白名单；局域网上传接口强制大小上限校验。

---

## 安装与首次使用

### 1. 选择正确的 APK 架构
前往 [Releases](https://github.com/yansheng1014/WatchMeta/releases/latest) 下载对应版本（固定证书签名，后续版本可直接覆盖安装保留全部配置）：

| APK 文件 | 适用设备 |
|---|---|
| `WatchMeta-v1.0.x-armeabi-v7a-release.apk` | **三星 Galaxy Watch 7 国行版（SM-L3150 / SM-L300 等 32 位用户态 Wear OS）** |
| `WatchMeta-v1.0.x-arm64-v8a-release.apk` | 64 位用户态 Wear OS 设备 |

### 2. 通过 ADB 安装并一次性授权
在手表开启「开发者选项 → 无线调试」后执行：

```bash
adb connect <手表IP:端口>
adb install -r WatchMeta-v1.0.x-armeabi-v7a-release.apk

# 授予免 VPN 全局 HTTP 代理权限（仅需一次，重启手表永久有效）
adb shell pm grant com.yansheng.clash android.permission.WRITE_SECURE_SETTINGS

# 【强烈推荐 / One UI 9 Watch 必做】加入系统电池白名单，防止划掉最近任务时后台被杀导致假断网
adb shell dumpsys deviceidle whitelist +com.yansheng.clash

# （可选）授予本机文件管理器访问所有文件权限，便于直接导入手表本地 YAML
adb shell appops set com.yansheng.clash MANAGE_EXTERNAL_STORAGE allow
```

> [!IMPORTANT]
> **One UI 9 Watch（Wear OS 7）后台保活必看提醒**：
> 升级 One UI 9 Watch 后，系统后台查杀策略更严格。若未加入电池白名单，在最近任务中划掉 WatchMeta 卡片可能导致内核进程被强杀、同时残留 `127.0.0.1:7890` 系统代理引发全表无法联网（`Failed to connect to /127.0.0.1:7890`）。
> 请务必执行一次以下命令将 WatchMeta 加入系统电池白名单（或在手表「设置 → 应用程序 → WatchMeta → 电池」设为**不受限制**）：
> ```bash
> adb shell dumpsys deviceidle whitelist +com.yansheng.clash
> ```

---

## 项目结构

```text
WatchMeta/
├── .github/workflows/build.yml        # 自动编译 mihomo + 离线规则库 + 签名 APK 并发布 Release
├── app/src/main/java/com/yansheng/clash/
│   ├── MainActivity.kt                # Wear OS SwipeDismissableNavHost 导航入口
│   ├── WatchMetaApp.kt                # Application 单例与配置仓库初始化
│   ├── core/
│   │   ├── ConfigRepository.kt        # 订阅/文件配置管理、YAML 适配补丁、持久化缓存与离线 Geo 释放
│   │   ├── MihomoApiClient.kt         # External Controller REST / WebSocket 客户端（Bearer 鉴权）
│   │   ├── MihomoProcessManager.kt    # libmihomo.so 进程守护、SSL_CERT_DIR 注入与内存限制
│   │   ├── SystemProxyManager.kt      # Settings.Global 免 VPN 全局 HTTP 代理接管与清理
│   │   └── WatchMetaStateHolder.kt    # 全局响应式运行时状态中心
│   ├── data/
│   │   └── Models.kt                  # 配置、设置、节点、策略组与运行快照数据模型
│   ├── service/
│   │   ├── ProxyForegroundService.kt  # 前台常驻服务、OngoingActivity、息屏省电调度
│   │   ├── ConfigImportServer.kt      # 局域网扫码上传配置临时 Web 服务（NanoHTTPD）
│   │   ├── BootCleanupReceiver.kt     # 开关机残留代理自检清理广播接收器
│   │   ├── TileActionReceiver.kt      # 表盘磁贴一键开关接收器
│   │   └── QrCodeGenerator.kt         # 本地二维码生成（ZXing）
│   ├── tile/
│   │   └── ProxyTileService.kt        # Wear OS 独立表盘磁贴
│   └── ui/
│       ├── WatchMetaViewModel.kt      # UI 状态与业务逻辑协调层
│       ├── theme/Theme.kt             # Wear Material 3 深色 AMOLED 主题
│       └── screens/                   # 首页 / 节点 / 配置 / 文件浏览 / 模式规则 / 监控日志 / 设置 / 关于协议
├── CHANGELOG.md
└── LICENSE
```

---

## 云端自动构建（GitHub Actions）

本仓库通过 [.github/workflows/build.yml](.github/workflows/build.yml) 实现全自动构建：
1. 自动拉取 `MetaCubeX/mihomo` 最新稳定版源码并静态交叉编译 `arm64-v8a` 与 `armeabi-v7a` 的 `libmihomo.so`；
2. 自动下载最新 `MetaCubeX/meta-rules-dat` 完整 `geoip.metadb` 与 `geosite.dat`（移除冗余 `Country.mmdb`）并打包进 APK；
3. 使用仓库 Secrets 中的固定签名证书编译 R8 瘦身 + DEX 压缩 Release APK、执行 `apksigner` 验签并自动发布 GitHub Release。

如需 Fork 后自建，请在仓库 `Settings → Secrets and variables → Actions` 配置以下 4 个 Secret：
- `SIGNING_KEYSTORE_BASE64`：Base64 编码的 `.p12` / `.jks` 签名证书
- `SIGNING_STORE_PASS`：Keystore 密码
- `SIGNING_KEY_ALIAS`：密钥别名
- `SIGNING_KEY_PASS`：密钥密码

支持在 Actions 页面通过 `workflow_dispatch` 手动指定任意 `mihomo_version` 标签进行编译。

---

## 与手机版 Clash Meta 的客观差异

- **代理接管方式**：受限于国行三星手表系统未开放 VPN 授权弹窗，WatchMeta 使用系统全局 HTTP 代理接管流量。绝大多数应用均可正常代理，极少数完全忽略系统代理或依赖纯裸 UDP 的程序无法像 TUN 模式一样接管，也不提供分应用代理开关。
- **手表轻量化取舍**：为适配圆屏与小内存环境，移除了手机端手写 YAML 编辑器与全量抓包连接列表，保留节点测速排序、策略组切换、模式与规则查看、实时速率与完整内核日志等高频核心能力。

---

## 致谢与开源许可

- 核心引擎：[MetaCubeX/mihomo](https://github.com/MetaCubeX/mihomo)（GPL-3.0）
- 规则数据：[MetaCubeX/meta-rules-dat](https://github.com/MetaCubeX/meta-rules-dat)
- 开源组件：AndroidX Wear Compose Material 3、OkHttp、Kotlinx Serialization、NanoHTTPD、ZXing

本项目遵循 [GNU General Public License v3.0](./LICENSE) 开源协议发布。本软件仅作为网络调试与代理工具提供，不包含任何代理节点或订阅服务，请遵守当地法律法规合法使用。
