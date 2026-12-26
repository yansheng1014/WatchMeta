# Changelog

All notable changes to **WatchMeta** will be documented in this file.

## [v1.0.16] - 2026-12-26
### Fixed
- **节点列表测速按钮闪现 Bug**：移除 `ProxiesScreen` 底部 `EdgeButton`，彻底根除进入页面首帧列表未测量完时底部测速按钮瞬间弹出的问题。
- **双列卡片重叠与顶部栏挤压**：移除顶部操作栏 `Row` 与双列节点 `Row` 上与内部固定高度卡片冲突的 `transformedHeight()`，调整圆屏间距与按钮高度，修复边缘卡片重叠。
- **全局模式（Global）断网与三模式切换**：新增 `GLOBAL` 策略组自动同步逻辑（自动跳过 `DIRECT`、`REJECT` 及机场流量/到期信息节点），切换模式或全局模式下选节点时立即清理存量连接（`DELETE /connections`），确保规则 / 全局 / 直连三模式均可正常使用与秒切。
- **GeoSite `gfw` 缺失启动异常**：恢复打包完整版 `geosite.dat` 与 `geoip.metadb`，修复含 `gfw` 规则或 `fallback-filter.geosite` 订阅在校验/启动时报错退出的问题。
- **严重 Bug 审查与稳定性加固**：
  - 修复 `MihomoProcessManager` 共用 `intentionalStop` 导致的 watchdog 退出误杀新进程竞态，改为每进程独立 `stopFlag` + 进程实例校验；
  - `WatchMetaViewModel` / `MihomoApiClient` / `ConfigRepository` 共享 `OkHttpClient` 连接池与缓存实例，消除线程池与连接泄漏，并为订阅拉取增加 `10MB` 上限防 OOM；
  - `ProxyForegroundService` 引入 `Mutex` 串行化启停/重载、异步停止进程防主线程 ANR、补齐 Android 14 `RECEIVER_NOT_EXPORTED` 标志，并规范 `NotificationManager.notify` 与前台状态管理；
  - 切换配置/停用代理时取消在途测速并校验 `activeProfileId` 防串台；删除活跃配置时自动切换或安全断开并清理残留缓存；
  - 修复首页状态卡片硬编码 `:7890` 端口问题，`EdgeButton` 在启停中禁用防连点；文件管理器返回 `ON_RESUME` 时自动刷新存储权限。
### Changed
- **订阅热重载与冷启动提速**：切换订阅优先走 mihomo 原生 `PUT /configs?force=true` 毫秒级热重载（配合 `config.staging.yaml` 原子替换防坏配置污染）；冷启动移除重复 `-t` 双进程启动，轮询间隔优化至 `80ms`；点击当前已激活配置跳过冗余重载。
- **Wear OS M3 标准化 UI 升级**：
  - 节点页顶部新增快捷操作栏（「测速」主按钮 + 圆形 `IconToggleButton` 单/双列与延迟排序），策略组超过 2 个时弹出原生 `AlertDialog` 直达选择，并补充 `ListSubHeader` 计数与稳定 `key`；
  - 监控页新增 Wear M3 `LinearProgressIndicator` 内存占用进度条，底部按钮调整为显式「重启内核」。
- **APK 体积优化（30.4 MB → 25.2 MB）**：移除冗余 `Country.mmdb`，开启 `dex.useLegacyPackaging` 压缩 `classes.dex`，限制语言资源为 `zh/en`，剔除无用 `META-INF` / `kotlin_builtins` 及 Go `buildid`。

## [v1.0.13] - 2026-12-19
### Added
- **订阅响应头解析**：自动读取 `Content-Disposition`（兼容 RFC 5987 `filename*=UTF-8''` 与常规 `filename`）作为订阅配置名称（未命名时回退 URL 域名），并解析 `subscription-userinfo` 在配置卡片展示已用/总流量及到期日期。
- **配置重命名与本地文件单条刷新**：配置长按菜单新增「重命名」（Wear `RemoteInput` 输入）；绑定源文件路径的本地 YAML 支持单条「刷新本地文件」；覆盖更新文件时保留原配置名称。
### Fixed
- **嵌套策略组测速延迟递归解析**：整组测速时对嵌套子策略组递归解析其 `current` 节点的实测延迟，并对 `DIRECT` / `REJECT` / `REJECT-DROP` / `PASS` 保持未测速状态（不误标超时）；刷新 `/proxies` 时同步回填子组有效延迟。
### Changed
- **全应用 Wear OS M3 底部 `EdgeButton` 布局统一 & 去重**：
  - 「配置与订阅」页保留底部「扫码传配置 / 关闭传配置」，移除列表中重复的「局域网扫码导入」按钮；
  - 「代理节点」「模式」「规则」「设置」「关于应用」「法律协议」页统一补齐底部标准 `EdgeButton` 与 `96.dp` 底部安全留白，移除列表内重复主操作按钮。

## [v1.0.12] - 2026-12-12
### Fixed
- **CI 内核版本锁定修复**：为 GitHub Actions 拉取 `MetaCubeX/mihomo` 最新 tag 增加 `GITHUB_TOKEN` 鉴权，并将兜底版本升级至 `v1.19.35`，修复匿名 API 限流导致意外降级到 `v1.19.2`（不支持 `anytls` 协议）的问题。

## [v1.0.11] - 2026-12-12
### Added
- **内核级选中节点持久化**：在运行时配置中强制启用 `profile: { store-selected: true, store-fake-ip: true }`，跨重启保留所有策略组的选中节点。
- **全链路 UI 状态持久化**：按配置 ID 持久化上次查看/操作的策略组、整组测速延迟与超时缓存，以及「延迟序/默认序」排序状态，避免返回重进节点页后重置或丢失测速结果。
### Changed
- **监控页完整日志**：移除内核日志 4 行省略截断，支持多行完整展示报错原因。

## [v1.0.10] - 2026-12-12
### Added
- **统一配置更新**：内置文件管理器导入的本地 YAML 记录磁盘源路径，「更新全部配置」同步支持更新远程订阅、重新读取本地磁盘文件，以及刷新内核 `proxy-providers` / `rule-providers`。
### Security
- 本地 External Controller（`127.0.0.1:9090`）新增随机 `secret` 与 `Bearer` 鉴权。
- `BootCleanupReceiver` 增加系统广播 Action 白名单校验。
- 局域网导入服务端增加 `10MB` 上传体积上限保护，防止畸形大包引发 OOM。
### Changed
- 精简设置页布局，已授予全局代理权限后隐藏冗余授权卡片。

## [v1.0.9] - 2026-12-12
### Added
- 对齐 Clash Meta 标准测速（`http://cp.cloudflare.com/generate_204` + `5000ms` 超时）与标准 `clash.meta/1.19.35` UA 代理优先订阅拉取。
- 切换订阅配置时即时清空旧节点缓存并自动同步最新 `/proxies`。
- 本地 YAML 长按菜单新增「覆盖更新文件」与「绑定订阅链接」。
### Fixed
- 修复代理启动/重载后常驻通知栏偶发停留在「正在重载配置...」的问题。
- 全应用统一圆屏安全上下留白（`52dp / 84dp–96dp`），重塑标准 Wear OS Material 3「关于应用」页与独立协议阅读页。

## [v1.0.7] - 2026-12-12
### Fixed
- 为 `mihomo` 子进程注入 Android 系统 `SSL_CERT_DIR`，修复 DoH、HTTPS 与 TLS 节点测速证书校验问题。
- 整组并发测速专用客户端放宽读取超时至 `30s`，优化双列节点布局与 Wear OS Tile 磁贴交互。

## [v1.0.6] - 2026-12-12
### Changed
- 启用 R8 代码与资源瘦身、按 ABI 拆分 APK（`armeabi-v7a` / `arm64-v8a`）、`gzip -9` 压缩内置离线 Geo 数据库并异步冷启动解压。
