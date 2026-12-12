package com.yansheng.clash.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import androidx.wear.tiles.TileService
import com.yansheng.clash.MainActivity
import com.yansheng.clash.R
import com.yansheng.clash.WatchMetaApp
import com.yansheng.clash.core.ConfigRepository
import com.yansheng.clash.core.MihomoApiClient
import com.yansheng.clash.core.MihomoProcessManager
import com.yansheng.clash.core.SystemProxyManager
import com.yansheng.clash.core.WatchMetaStateHolder
import com.yansheng.clash.data.ProxyState
import com.yansheng.clash.tile.ProxyTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.WebSocket

/**
 * WatchMeta 核心前台保活守护服务：
 * 1. 先校验配置并拉起 libmihomo.so，确认 127.0.0.1:9090 就绪后再开启系统全局代理
 * 2. 常驻通知栏提醒 + Wear OS 表盘底部 OngoingActivity 指示器 + 快捷「断开代理」按钮
 * 3. 进程异常退出 / 主动关闭 / 服务销毁时立即清空系统全局代理，绝不影响正常上网
 * 4. 息屏自动暂停 WebSocket 统计推流，最大化节省手表续航
 */
class ProxyForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var configRepo: ConfigRepository
    private lateinit var processManager: MihomoProcessManager
    private var apiClient: MihomoApiClient = MihomoApiClient(9090)

    private var wakeLock: PowerManager.WakeLock? = null
    private var trafficWs: WebSocket? = null
    private var memoryWs: WebSocket? = null
    private var statsJob: Job? = null
    private var lifecycleJob: Job? = null
    private var screenInteractive = true

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive = false
                    stopTelemetryStreams()
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenInteractive = true
                    if (WatchMetaStateHolder.snapshot.value.state == ProxyState.RUNNING) {
                        startTelemetryStreams()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        configRepo = (application as WatchMetaApp).configRepository
        processManager = MihomoProcessManager(this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForeground(NOTIFICATION_ID, buildNotification("正在启动内核...", isRunning = false))
                startProxyInternal()
            }
            ACTION_STOP -> {
                stopProxyInternal(stopSelfAfter = true)
            }
            ACTION_RELOAD -> {
                startForeground(NOTIFICATION_ID, buildNotification("正在重载配置...", isRunning = false))
                startProxyInternal()
            }
            ACTION_REFRESH_PROXIES -> {
                scope.launch { refreshProxiesAndNotify() }
            }
        }
        return START_NOT_STICKY
    }

    private fun startProxyInternal() {
        lifecycleJob?.cancel()
        lifecycleJob = scope.launch {
            val settings = configRepo.getSettings()
            val profile = configRepo.getActiveProfile()
            if (profile == null) {
                handleStartFailure("请先在「配置与订阅」中导入配置")
                return@launch
            }
            val hasPerm = SystemProxyManager.hasPermission(this@ProxyForegroundService)
            WatchMetaStateHolder.updatePermission(hasPerm)
            // 切换/重载配置时立即清空旧订阅节点缓存，避免新旧节点混用或更新不及时
            WatchMetaStateHolder.clearProxiesForReload(profile.name)
            WatchMetaStateHolder.updateState(ProxyState.STARTING, "正在校验配置...", systemProxyActive = false)
            requestTileRefresh()

            // 启动前先清理任何残留系统代理
            SystemProxyManager.clearGlobalProxy(this@ProxyForegroundService)
            stopTelemetryStreams()
            processManager.stop()

            // 1. 生成适配手表的 runtime config.yaml
            val runtimeConfig = runCatching {
                configRepo.prepareRuntimeConfig(profile, settings)
            }.getOrElse { err ->
                handleStartFailure("配置生成失败: ${err.message}")
                return@launch
            }

            // 2. 启动前执行 mihomo -t 校验，记录完整诊断日志
            val testRes = processManager.testConfig(
                homeDir = configRepo.mihomoHomeDir,
                configFile = runtimeConfig,
                onLog = { line -> WatchMetaStateHolder.appendLog(line) }
            )
            if (testRes.isFailure) {
                handleStartFailure(testRes.exceptionOrNull()?.message ?: "配置校验未通过")
                return@launch
            }

            // 3. 拉起 libmihomo.so 进程
            WatchMetaStateHolder.updateState(ProxyState.STARTING, "正在启动 Clash Meta 内核...")
            apiClient = MihomoApiClient(settings.controllerPort, configRepo.getControllerSecret())
            val startRes = processManager.start(
                homeDir = configRepo.mihomoHomeDir,
                configFile = runtimeConfig,
                memLimitMb = settings.memLimitMb,
                onLog = { line -> WatchMetaStateHolder.appendLog(line) },
                onUnexpectedExit = { code ->
                    Log.e(TAG, "Watchdog caught unexpected core exit code=$code")
                    SystemProxyManager.clearGlobalProxy(this@ProxyForegroundService)
                    stopTelemetryStreams()
                    releaseWakeLock()
                    WatchMetaStateHolder.updateState(
                        ProxyState.ERROR,
                        "内核异常退出 ($code)，已自动恢复直连",
                        systemProxyActive = false
                    )
                    updateNotification("内核异常退出，已恢复直连", isRunning = false)
                    requestTileRefresh()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            )
            if (startRes.isFailure) {
                handleStartFailure(startRes.exceptionOrNull()?.message ?: "内核启动失败")
                return@launch
            }

            // 4. 等待 External Controller 就绪，确保代理端口已经监听
            val version = apiClient.waitUntilReady(8000L)
            if (version == null || !processManager.isRunning()) {
                processManager.stop()
                handleStartFailure("内核响应超时，请检查配置")
                return@launch
            }

            // 5. 内核确认存活后，再按设置开启系统全局 HTTP 代理
            val globalEnabled = if (settings.enableSystemProxy && hasPerm) {
                SystemProxyManager.enableGlobalProxy(
                    this@ProxyForegroundService,
                    host = "127.0.0.1",
                    port = settings.mixedPort
                )
            } else {
                false
            }

            acquireWakeLock()
            WatchMetaStateHolder.updateMetadata(version, profile.name, settings.mode)
            val modeLabel = if (globalEnabled) {
                "全局代理已开启 (:${settings.mixedPort})"
            } else {
                "本地代理已开启 (127.0.0.1:${settings.mixedPort})"
            }
            WatchMetaStateHolder.updateState(ProxyState.RUNNING, modeLabel, systemProxyActive = globalEnabled)
            // 立即更新前台通知栏，避免停留在“正在启动/正在重载配置...”
            updateNotification("${profile.name} · ${formatMode(settings.mode)}", isRunning = true)

            refreshProxiesAndNotify()
            if (screenInteractive) {
                startTelemetryStreams()
            }
            requestTileRefresh()
        }
    }

    private fun handleStartFailure(reason: String) {
        SystemProxyManager.clearGlobalProxy(this)
        processManager.stop()
        releaseWakeLock()
        WatchMetaStateHolder.appendLog("[ERROR] $reason")
        WatchMetaStateHolder.updateState(ProxyState.ERROR, reason, systemProxyActive = false)
        requestTileRefresh()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopProxyInternal(stopSelfAfter: Boolean) {
        lifecycleJob?.cancel()
        WatchMetaStateHolder.updateState(ProxyState.STOPPING, "正在安全断开...")
        // 第一优先级：立即清除系统全局代理，保证网络瞬间恢复正常直连
        SystemProxyManager.clearGlobalProxy(this)
        stopTelemetryStreams()
        processManager.stop()
        releaseWakeLock()

        val settings = configRepo.getSettings()
        val profile = configRepo.getActiveProfile()
        WatchMetaStateHolder.resetOnStop(
            hasPermission = SystemProxyManager.hasPermission(this),
            profileName = profile?.name ?: "未导入配置",
            mode = settings.mode
        )
        requestTileRefresh()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (stopSelfAfter) {
            stopSelf()
        }
    }

    private suspend fun refreshProxiesAndNotify() {
        val profileId = configRepo.getSettings().activeProfileId
        val preferredGroup = configRepo.getLastSelectedGroup(profileId)
        val cachedDelays = configRepo.getCachedDelays(profileId)
        apiClient.getProxies().onSuccess { (groups, nodes) ->
            WatchMetaStateHolder.updateProxies(
                groups = groups,
                nodes = nodes,
                preferredGroupName = preferredGroup,
                cachedDelays = cachedDelays
            )
        }
        val snap = WatchMetaStateHolder.snapshot.value
        val detail = "${snap.currentNode} · ${formatMode(snap.mode)}"
        updateNotification(detail, isRunning = true)
    }

    private fun startTelemetryStreams() {
        stopTelemetryStreams()
        trafficWs = apiClient.openTrafficWebSocket { up, down ->
            WatchMetaStateHolder.updateTraffic(up, down)
        }
        memoryWs = apiClient.openMemoryWebSocket { inuse ->
            val currentConn = WatchMetaStateHolder.snapshot.value.traffic.activeConnections
            WatchMetaStateHolder.updateMemoryAndConnections(inuse, currentConn)
        }
        statsJob = scope.launch {
            while (isActive && WatchMetaStateHolder.snapshot.value.state == ProxyState.RUNNING) {
                val conns = apiClient.getActiveConnectionCount()
                val snap = WatchMetaStateHolder.snapshot.value
                WatchMetaStateHolder.updateMemoryAndConnections(snap.traffic.memoryBytes, conns)
                val upText = formatSpeed(snap.traffic.upBytesPerSec)
                val downText = formatSpeed(snap.traffic.downBytesPerSec)
                val sub = "${snap.currentNode} · ↑$upText ↓$downText"
                updateNotification(sub, isRunning = true)
                delay(5000L)
            }
        }
    }

    private fun stopTelemetryStreams() {
        statsJob?.cancel()
        statsJob = null
        runCatching { trafficWs?.close(1000, "pause") }
        trafficWs = null
        runCatching { memoryWs?.close(1000, "pause") }
        memoryWs = null
    }

    private fun buildNotification(contentText: String, isRunning: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, TileActionReceiver::class.java).apply {
            action = TileActionReceiver.ACTION_STOP_PROXY
        }
        val stopPendingIntent = PendingIntent.getBroadcast(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isRunning) "WatchMeta 代理开启中" else "WatchMeta"
        val builder = NotificationCompat.Builder(this, WatchMetaApp.CHANNEL_PROXY_STATUS)
            .setSmallIcon(R.drawable.ic_watchmeta_tile)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPendingIntent)
            .addAction(0, "断开代理", stopPendingIntent)

        // 绑定 Wear OS 原生 OngoingActivity（表盘底部持续显示运行中图标）
        if (isRunning) {
            val ongoingStatus = Status.Builder()
                .addTemplate("WatchMeta · #node#")
                .addPart("node", Status.TextPart(WatchMetaStateHolder.snapshot.value.currentNode))
                .build()
            val ongoingActivity = OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
                .setStaticIcon(R.drawable.ic_watchmeta_tile)
                .setTouchIntent(openPendingIntent)
                .setStatus(ongoingStatus)
                .build()
            ongoingActivity.apply(applicationContext)
        }

        return builder.build()
    }

    private fun updateNotification(contentText: String, isRunning: Boolean) {
        val notif = buildNotification(contentText, isRunning)
        runCatching {
            startForeground(NOTIFICATION_ID, notif)
        }.onFailure {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, notif)
        }
    }

    private fun requestTileRefresh() {
        runCatching {
            TileService.getUpdater(this).requestUpdate(ProxyTileService::class.java)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WatchMeta::CoreKeepAlive").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        // 绝对兜底：服务销毁时必须清除系统全局代理并停掉内核
        SystemProxyManager.clearGlobalProxy(this)
        stopTelemetryStreams()
        processManager.stop()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun formatMode(mode: String): String = when (mode.lowercase()) {
        "global" -> "全局"
        "direct" -> "直连"
        else -> "规则"
    }

    companion object {
        private const val TAG = "ProxyForegroundService"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.yansheng.clash.service.START"
        const val ACTION_STOP = "com.yansheng.clash.service.STOP"
        const val ACTION_RELOAD = "com.yansheng.clash.service.RELOAD"
        const val ACTION_REFRESH_PROXIES = "com.yansheng.clash.service.REFRESH_PROXIES"

        fun startProxy(context: Context) {
            val intent = Intent(context, ProxyForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopProxy(context: Context) {
            val intent = Intent(context, ProxyForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun reloadProxy(context: Context) {
            val intent = Intent(context, ProxyForegroundService::class.java).apply {
                action = ACTION_RELOAD
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun formatSpeed(bytesPerSec: Long): String {
            return when {
                bytesPerSec >= 1024 * 1024 -> String.format("%.1fM", bytesPerSec / (1024.0 * 1024.0))
                bytesPerSec >= 1024 -> String.format("%dK", bytesPerSec / 1024)
                else -> "${bytesPerSec}B"
            }
        }
    }
}
