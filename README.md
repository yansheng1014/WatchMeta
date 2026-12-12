# WatchMeta (`com.yansheng.clash`)

专为 **三星 Galaxy Watch 7 国行版（Wear OS 5 / One UI 6 Watch）** 设计的 **Clash Meta (mihomo)** 原生代理客户端，采用 **Wear OS Material 3 (Wear Compose M3)** 规范开发，彻底解决国行手表阉割系统 VPN 后的代理痛点。

## 核心特性

- **免 VPN 优雅接管**：内置编译好的 `libmihomo.so` 由 App 前台服务原生拉起，告别每次连接电脑 ADB 启进程；通过一次性 `WRITE_SECURE_SETTINGS` 权限自动管理全局 HTTP 代理（重启不失效），同时支持零权限本地 Mixed 端口 (`127.0.0.1:7890`)。
- **防假断网守护**：启动前执行 `mihomo -t` 校验配置，确认内核就绪后再开启系统代理；关闭、崩溃、关机或开机自检均自动清空残留系统代理，不影响正常网络使用。
- **完整 Clash Meta 协议支持**：原生 mihomo 内核，支持 VLESS/Reality、VMess、Trojan、Shadowsocks、Hysteria2、TUIC、WireGuard、AnyTLS 等全部 Clash Meta 协议与规则分流。
- **多方式配置导入**：支持**局域网扫码导入**（手机浏览器传订阅链接或上传 `.yaml` 文件）、**手表本机文件选择导入**、以及**手表直接输入订阅链接**。
- **Wear OS 原生体验**：Wear Compose Material 3 (`AppScaffold` / `ScreenScaffold` / `TransformingLazyColumn` / `EdgeButton`) + **Wear OS 磁贴（Tile）一键开关** + **常驻通知栏提醒与表盘 OngoingActivity 指示器**。
- **手表续航与内存优化**：默认 `GOMEMLIMIT=48MiB`、`GOGC=30`、息屏自动暂停 WebSocket 统计推流。

## 首次使用（仅需一次授权）

安装 Releases 中的签名 APK（固定证书签名，后续版本可直接覆盖安装）：

```bash
adb install -r WatchMeta-v1.0.x-release.apk
adb shell pm grant com.yansheng.clash android.permission.WRITE_SECURE_SETTINGS
```
