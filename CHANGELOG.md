# Changelog

All notable changes to **WatchMeta** will be documented in this file.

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
