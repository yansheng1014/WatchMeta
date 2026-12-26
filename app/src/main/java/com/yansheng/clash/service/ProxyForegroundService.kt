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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.WebSocket
import java.util.Collections

/**
 * WatchMeta 核心前台保活守护服务：
 * 1. 冷启动直接拉起 libmihomo.so 并实时捕获日志（免去双进程 -t 重复加载 Go/GeoDB），确认 127.0.0.1:9090 就绪后再开启系统全局代理
 * 2. 切换订阅/更新配置优先走 mihomo 原生 PUT /configs?force=true 毫秒级热重载，不杀进程、不断网
 * 3. 常驻通知栏提醒 + Wear OS 表盘底部 OngoingActivity 指示器 + 快捷「断开代理」按钮
 * 4. 进程异常退出 / 主动关闭 / 服务销毁时立即清空系统全局代理，绝不影响正常上网
 * 5. 息屏自动暂停 WebSocket 统计推流，最大化节省手表续航
 */
class ProxyForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private lateinit var configRepo: ConfigRepository
    private lateinit var processManager: MihomoProcessManager
    private var apiClient: MihomoApiClient = MihomoApiClient(9090)

    private var wakeLock: PowerManager.WakeLock? = null
    private var trafficWs: WebSocket? = null
    private var memoryWs: WebSocket? = null
    private var statsJob: Job? = null
    private var lifecycleJob: Job? = null
    private var screenInteractive = true

    @Volatile
    private var runningMemLimitMb: Int = -1
    @Volatile
    private var runningControllerPort: Int = -1
    @Volatile
    private var runningMixedPort: Int = -1
    @Volatile
    private var isForegroundActive: Boolean = false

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
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun ensureForeground(contentText: String, isRunning: Boolean) {
        if (!isForegroundActive) {
            startForeground(NOTIFICATION_ID, buildNotification(contentText, isRunning = isRunning))
            isForegroundActive = true
        } else {
            notifyStatus(contentText, isRunning = isRunning)
        }
    }

    private fun clearForeground() {
        if (isForegroundActive) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundActive = false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                ensureForeground("正在启动内核...", isRunning = false)
                startProxyInternal()
            }
            ACTION_STOP -> {
                stopProxyInternal(stopSelfAfter = true)
            }
            ACTION_RELOAD -> {
                val forceRestart = intent.getBooleanExtra(EXTRA_FORCE_RESTART, false)
                ensureForeground("正在重载配置...", isRunning = processManager.isRunning())
                reloadProxyInternal(forceRestart)
            }
            ACTION_REFRESH_PROXIES -> {
                scope.launch { refreshProxiesAndNotify() }
            }
        }
        return START_NOT_STICKY
    }

    /**
     * 快速热重载：当内核正在运行且未变更内存上限/端口时，直接通过 PUT /configs?force=true 原子切换配置，
     * 避免杀进程与重新加载 GeoDB，通常 150~400ms 完成且系统代理全程不断流。
     */
    private fun reloadProxyInternal(forceRestart: Boolean) {
        lifecycleJob?.cancel()
        lifecycleJob = scope.launch {
            lifecycleMutex.withLock {
                if (!isActive) return@withLock
                val settings = configRepo.getSettings()
                val profile = configRepo.getActiveProfile()
                if (profile == null) {
                    handleStartFailure("请先在「配置与订阅」中导入配置")
                    return@withLock
                }

                val canHotReload = !forceRestart &&
                    processManager.isRunning() &&
                    runningMemLimitMb == settings.memLimitMb &&
                    runningControllerPort == settings.controllerPort &&
                    runningMixedPort == settings.mixedPort

                if (!canHotReload) {
                    runColdStartLocked()
                    return@withLock
                }

                val hasPerm = SystemProxyManager.hasPermission(this@ProxyForegroundService)
                WatchMetaStateHolder.updatePermission(hasPerm)
                WatchMetaStateHolder.clearProxiesForReload(profile.name)
                WatchMetaStateHolder.updateState(ProxyState.STARTING, "正在热切换配置...")
                notifyStatus("正在切换: ${profile.name}", isRunning = true)

                val stagingConfig = runCatching {
                    configRepo.prepareStagingRuntimeConfig(profile, settings)
                }.getOrElse { err ->
                    handleStartFailure("配置生成失败: ${err.message}")
                    return@withLock
                }

                if (!isActive) return@withLock

                apiClient = MihomoApiClient(settings.controllerPort, configRepo.getControllerSecret())
                val reloadRes = apiClient.reloadConfig(stagingConfig.absolutePath, force = true)
                if (!isActive) return@withLock

                if (reloadRes.isSuccess) {
                    configRepo.commitStagingRuntimeConfig()
                    val globalEnabled = if (settings.enableSystemProxy && hasPerm) {
                        if (!SystemProxyManager.isPointingToLocalProxy(this@ProxyForegroundService)) {
                            SystemProxyManager.enableGlobalProxy(
                                this@ProxyForegroundService,
                                host = "127.0.0.1",
                                port = settings.mixedPort
                            )
                        } else {
                            true
                        }
                    } else {
                        SystemProxyManager.clearGlobalProxy(this@ProxyForegroundService)
                        false
                    }

                    val version = WatchMetaStateHolder.snapshot.value.coreVersion.ifBlank {
                        apiClient.getVersion().orEmpty()
                    }
                    WatchMetaStateHolder.updateMetadata(version, profile.name, settings.mode)
                    val modeLabel = if (globalEnabled) {
                        "全局代理已开启 (:${settings.mixedPort})"
                    } else {
                        "本地代理已开启 (127.0.0.1:${settings.mixedPort})"
                    }
                    WatchMetaStateHolder.updateState(ProxyState.RUNNING, modeLabel, systemProxyActive = globalEnabled)
                    notifyStatus("${profile.name} · ${formatMode(settings.mode)}", isRunning = true)
                    WatchMetaStateHolder.appendLog("[INFO] 热切换配置成功: ${profile.name}")

                    refreshProxiesAndNotify()
                    if (screenInteractive && (trafficWs == null || memoryWs == null)) {
                        startTelemetryStreams()
                    }
                    requestTileRefresh()
                    return@withLock
                }

                val err = reloadRes.exceptionOrNull()
                if (err is MihomoApiClient.HotReloadHttpException && err.code in 400..499) {
                    // 明确的配置语法/内容错误：直接报告真实原因，无需再花几秒冷重启
                    handleStartFailure(err.message ?: "配置校验未通过")
                    return@withLock
                }

                // 其他通信异常（如内核已意外退出）：无缝降级为完整冷重启
                Log.w(TAG, "Hot reload failed (${err?.message}), falling back to cold restart")
                WatchMetaStateHolder.appendLog("[WARN] 热切换异常，降级为冷重启...")
                runColdStartLocked()
            }
        }
    }

    private fun startProxyInternal() {
        lifecycleJob?.cancel()
        lifecycleJob = scope.launch {
            lifecycleMutex.withLock {
                if (!isActive) return@withLock
                runColdStartLocked()
            }
        }
    }

    private suspend fun runColdStartLocked() {
        val settings = configRepo.getSettings()
        val profile = configRepo.getActiveProfile()
        if (profile == null) {
            handleStartFailure("请先在「配置与订阅」中导入配置")
            return
        }
        val hasPerm = SystemProxyManager.hasPermission(this@ProxyForegroundService)
        WatchMetaStateHolder.updatePermission(hasPerm)
        WatchMetaStateHolder.clearProxiesForReload(profile.name)
        WatchMetaStateHolder.updateState(ProxyState.STARTING, "正在准备配置...", systemProxyActive = false)
        requestTileRefresh()

        // 启动前先清理任何残留系统代理
        SystemProxyManager.clearGlobalProxy(this@ProxyForegroundService)
        stopTelemetryStreams()
        processManager.stop()

        if (!scope.isActive || lifecycleJob?.isCancelled == true) return

        // 1. 生成适配手表的 runtime config.yaml
        val runtimeConfig = runCatching {
            configRepo.prepareRuntimeConfig(profile, settings)
        }.getOrElse { err ->
            handleStartFailure("配置生成失败: ${err.message}")
            return
        }

        if (!scope.isActive || lifecycleJob?.isCancelled == true) return

        // 2. 直接拉起 libmihomo.so（省去独立 -t 进程二次加载 Go/GeoDB，启动提速约 50%），并捕获启动日志用于精准报错
        WatchMetaStateHolder.updateState(ProxyState.STARTING, "正在启动 Clash Meta 内核...")
        apiClient = MihomoApiClient(settings.controllerPort, configRepo.getControllerSecret())
        val startupLogs = Collections.synchronizedList(mutableListOf<String>())
        val startupPhase = java.util.concurrent.atomic.AtomicBoolean(true)

        val startRes = processManager.start(
            homeDir = configRepo.mihomoHomeDir,
            configFile = runtimeConfig,
            memLimitMb = settings.memLimitMb,
            onLog = { line ->
                if (startupPhase.get() && startupLogs.size < 60) {
                    startupLogs.add(line)
                }
                WatchMetaStateHolder.appendLog(line)
            },
            onUnexpectedExit = { code ->
                if (startupPhase.get()) {
                    // 启动阶段由 waitUntilReady 立即感知并提取精准报错，避免重复触发退出处理
                    return@start
                }
                Log.e(TAG, "Watchdog caught unexpected core exit code=$code")
                SystemProxyManager.clearGlobalProxy(this@ProxyForegroundService)
                stopTelemetryStreams()
                releaseWakeLock()
                runningMemLimitMb = -1
                WatchMetaStateHolder.updateState(
                    ProxyState.ERROR,
                    "内核异常退出 ($code)，已自动恢复直连",
                    systemProxyActive = false
                )
                notifyStatus("内核异常退出，已恢复直连", isRunning = false)
                requestTileRefresh()
                clearForeground()
                stopSelf()
            }
        )
        if (startRes.isFailure) {
            startupPhase.set(false)
            handleStartFailure(startRes.exceptionOrNull()?.message ?: "内核启动失败")
            return
        }

        // 3. 高频轮询 External Controller 就绪；若配置错误导致进程秒退，80ms 内立即中止并提取精准报错
        val version = apiClient.waitUntilReady(
            timeoutMs = 8000L,
            pollIntervalMs = 80L,
            isProcessAlive = { processManager.isRunning() }
        )
        startupPhase.set(false)

        if (lifecycleJob?.isCancelled == true) {
            processManager.stop()
            return
        }

        if (version == null || !processManager.isRunning()) {
            // 给 watchdog 线程极短时间刷完最后一行日志
            delay(60L)
            processManager.stop()
            val detail = synchronized(startupLogs) {
                if (startupLogs.isNotEmpty()) {
                    processManager.extractErrorMessage(startupLogs, "内核响应超时，请检查配置")
                } else {
                    "内核响应超时，请检查配置"
                }
            }
            handleStartFailure(detail)
            return
        }

        runningMemLimitMb = settings.memLimitMb
        runningControllerPort = settings.controllerPort
        runningMixedPort = settings.mixedPort

        // 4. 内核确认存活后，再按设置开启系统全局 HTTP 代理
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
        notifyStatus("${profile.name} · ${formatMode(settings.mode)}", isRunning = true)

        refreshProxiesAndNotify()
        if (screenInteractive) {
            startTelemetryStreams()
        }
        requestTileRefresh()
    }

    private fun handleStartFailure(reason: String) {
        SystemProxyManager.clearGlobalProxy(this)
        stopTelemetryStreams()
        processManager.stop()
        releaseWakeLock()
        runningMemLimitMb = -1
        WatchMetaStateHolder.appendLog("[ERROR] $reason")
        WatchMetaStateHolder.updateState(ProxyState.ERROR, reason, systemProxyActive = false)
        requestTileRefresh()
        clearForeground()
        stopSelf()
    }

    private fun stopProxyInternal(stopSelfAfter: Boolean) {
        lifecycleJob?.cancel()
        WatchMetaStateHolder.updateState(ProxyState.STOPPING, "正在安全断开...")
        // 第一优先级：主线程立即清除系统全局代理，保证网络瞬间恢复正常直连
        SystemProxyManager.clearGlobalProxy(this)
        stopTelemetryStreams()

        lifecycleJob = scope.launch {
            lifecycleMutex.withLock {
                // 进程等待退出放在 IO 线程，避免阻塞主线程导致手表掉帧或 ANR
                processManager.stop()
                releaseWakeLock()
                runningMemLimitMb = -1

                val settings = configRepo.getSettings()
                val profile = configRepo.getActiveProfile()
                WatchMetaStateHolder.resetOnStop(
                    hasPermission = SystemProxyManager.hasPermission(this@ProxyForegroundService),
                    profileName = profile?.name ?: "未导入配置",
                    mode = settings.mode
                )
                requestTileRefresh()
                clearForeground()
                if (stopSelfAfter) {
                    stopSelf()
                }
            }
        }
    }

    private suspend fun refreshProxiesAndNotify() {
        val settings = configRepo.getSettings()
        val profileId = settings.activeProfileId
        val preferredGroup = configRepo.getLastSelectedGroup(profileId)
        val cachedDelays = configRepo.getCachedDelays(profileId)
        apiClient.getProxies().onSuccess { (groups, nodes) ->
            WatchMetaStateHolder.updateProxies(
                groups = groups,
                nodes = nodes,
                preferredGroupName = preferredGroup,
                cachedDelays = cachedDelays
            )
            // 若当前为全局模式，启动或热切换配置后自动将 GLOBAL 指向当前有效节点/策略组，防止指向 DIRECT 或信息节点导致断网
            if (settings.mode.equals("global", ignoreCase = true)) {
                val cur = WatchMetaStateHolder.snapshot.value
                val candidates = buildList {
                    if (cur.currentNode.isNotBlank()) add(cur.currentNode)
                    if (cur.currentGroup.isNotBlank()) add(cur.currentGroup)
                    groups.forEach { g ->
                        if (g.current.isNotBlank()) add(g.current)
                        add(g.name)
                    }
                }
                apiClient.syncGlobalGroup(candidates)
            }
        }
        val snap = WatchMetaStateHolder.snapshot.value
        val detail = "${snap.currentNode} · ${formatMode(snap.mode)}"
        notifyStatus(detail, isRunning = true)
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
                notifyStatus(sub, isRunning = true)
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

    private fun notifyStatus(contentText: String, isRunning: Boolean) {
        val notif = buildNotification(contentText, isRunning)
        runCatching {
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
        const val EXTRA_FORCE_RESTART = "extra_force_restart"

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

        fun reloadProxy(context: Context, forceRestart: Boolean = false) {
            val intent = Intent(context, ProxyForegroundService::class.java).apply {
                action = ACTION_RELOAD
                putExtra(EXTRA_FORCE_RESTART, forceRestart)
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
