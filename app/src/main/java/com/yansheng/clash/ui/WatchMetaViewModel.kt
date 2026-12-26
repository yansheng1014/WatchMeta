package com.yansheng.clash.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yansheng.clash.WatchMetaApp
import com.yansheng.clash.core.MihomoApiClient
import com.yansheng.clash.core.SystemProxyManager
import com.yansheng.clash.core.WatchMetaStateHolder
import com.yansheng.clash.data.AppSettings
import com.yansheng.clash.data.ProxyProfile
import com.yansheng.clash.data.ProxyState
import com.yansheng.clash.service.ConfigImportServer
import com.yansheng.clash.service.ProxyForegroundService
import com.yansheng.clash.service.QrCodeGenerator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class WatchMetaViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as WatchMetaApp
    private val configRepo = app.configRepository

    val runtime = WatchMetaStateHolder.snapshot

    private val _settings = MutableStateFlow(configRepo.getSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _profiles = MutableStateFlow(configRepo.getProfiles())
    val profiles: StateFlow<List<ProxyProfile>> = _profiles.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _isTestingDelay = MutableStateFlow(false)
    val isTestingDelay: StateFlow<Boolean> = _isTestingDelay.asStateFlow()

    private val _lanImportUrl = MutableStateFlow<String?>(null)
    val lanImportUrl: StateFlow<String?> = _lanImportUrl.asStateFlow()

    private val _lanQrBitmap = MutableStateFlow<Bitmap?>(null)
    val lanQrBitmap: StateFlow<Bitmap?> = _lanQrBitmap.asStateFlow()

    private val _rules = MutableStateFlow<List<com.yansheng.clash.data.RuleInfo>>(emptyList())
    val rules: StateFlow<List<com.yansheng.clash.data.RuleInfo>> = _rules.asStateFlow()

    private val _selectedGroupName = MutableStateFlow(
        configRepo.getLastSelectedGroup(_settings.value.activeProfileId)
    )
    val selectedGroupName: StateFlow<String> = _selectedGroupName.asStateFlow()

    private var importServer: ConfigImportServer? = null
    private var cachedApiClient: MihomoApiClient? = null
    private var cachedApiKey: Pair<Int, String>? = null
    private var delayTestJob: kotlinx.coroutines.Job? = null

    private fun apiClient(): MihomoApiClient {
        val port = _settings.value.controllerPort
        val secret = configRepo.getControllerSecret()
        val key = port to secret
        val existing = cachedApiClient
        if (existing != null && cachedApiKey == key) return existing
        return MihomoApiClient(port, secret).also {
            cachedApiClient = it
            cachedApiKey = key
        }
    }

    fun setProxyTwoColumn(twoColumn: Boolean) {
        val updated = _settings.value.copy(proxyListTwoColumn = twoColumn)
        configRepo.saveSettings(updated)
        _settings.value = updated
    }

    fun setProxySortByDelay(sort: Boolean) {
        val updated = _settings.value.copy(proxySortByDelay = sort)
        configRepo.saveSettings(updated)
        _settings.value = updated
    }

    fun selectGroup(groupName: String) {
        if (groupName.isBlank()) return
        _selectedGroupName.value = groupName
        val profileId = _settings.value.activeProfileId
        configRepo.saveLastSelectedGroup(profileId, groupName)
        WatchMetaStateHolder.setCurrentGroup(groupName)
    }

    fun acceptDisclaimer() {
        val updated = _settings.value.copy(disclaimerAccepted = true)
        configRepo.saveSettings(updated)
        _settings.value = updated
    }

    fun loadRules() {
        if (runtime.value.state != ProxyState.RUNNING) {
            _rules.value = emptyList()
            return
        }
        viewModelScope.launch {
            apiClient().getRules()
                .onSuccess { _rules.value = it }
        }
    }

    fun refreshLocalState() {
        val currentSettings = configRepo.getSettings()
        _settings.value = currentSettings
        _profiles.value = configRepo.getProfiles()
        _selectedGroupName.value = configRepo.getLastSelectedGroup(currentSettings.activeProfileId)
        val activeName = configRepo.getActiveProfile()?.name ?: "未导入配置"
        WatchMetaStateHolder.updatePermission(SystemProxyManager.hasPermission(app))
        WatchMetaStateHolder.updateMetadata(
            coreVersion = runtime.value.coreVersion,
            activeProfileName = activeName,
            mode = currentSettings.mode
        )
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun toggleProxy() {
        val cur = runtime.value.state
        if (cur == ProxyState.RUNNING || cur == ProxyState.STARTING) {
            cancelInFlightDelayTest()
            ProxyForegroundService.stopProxy(app)
        } else {
            ProxyForegroundService.startProxy(app)
        }
    }

    fun reloadProxy(forceRestart: Boolean = false) {
        cancelInFlightDelayTest()
        ProxyForegroundService.reloadProxy(app, forceRestart = forceRestart)
    }

    private fun cancelInFlightDelayTest() {
        delayTestJob?.cancel()
        delayTestJob = null
        _isTestingDelay.value = false
    }

    fun emergencyClearSystemProxy() {
        val cleared = SystemProxyManager.clearGlobalProxy(app)
        _toastMessage.value = if (cleared) "已清空系统代理并恢复直连" else "未授予安全设置权限或已直连"
    }

    fun selectProxyNode(groupName: String, nodeName: String) {
        selectGroup(groupName)
        val profileId = _settings.value.activeProfileId
        val isGlobalMode = _settings.value.mode.equals("global", ignoreCase = true)
        viewModelScope.launch {
            val api = apiClient()
            api.selectProxy(groupName, nodeName).onSuccess {
                if (_settings.value.activeProfileId != profileId) return@onSuccess
                if (isGlobalMode && !groupName.equals("GLOBAL", ignoreCase = true)) {
                    api.syncGlobalGroup(listOf(nodeName, groupName))
                    api.closeAllConnections()
                }
                val cachedDelays = configRepo.getCachedDelays(profileId)
                api.getProxies().onSuccess { (groups, nodes) ->
                    if (_settings.value.activeProfileId != profileId) return@onSuccess
                    WatchMetaStateHolder.updateProxies(
                        groups = groups,
                        nodes = nodes,
                        preferredGroupName = groupName,
                        cachedDelays = cachedDelays
                    )
                }
                _toastMessage.value = "已切换: $nodeName"
            }.onFailure {
                _toastMessage.value = it.message ?: "切换失败"
            }
        }
    }

    fun refreshProxiesFromCore() {
        if (runtime.value.state != ProxyState.RUNNING) return
        val profileId = _settings.value.activeProfileId
        viewModelScope.launch {
            val api = apiClient()
            val preferredGroup = _selectedGroupName.value.ifBlank {
                configRepo.getLastSelectedGroup(profileId)
            }
            val cachedDelays = configRepo.getCachedDelays(profileId)
            api.getProxies().onSuccess { (groups, nodes) ->
                if (_settings.value.activeProfileId != profileId) return@onSuccess
                WatchMetaStateHolder.updateProxies(
                    groups = groups,
                    nodes = nodes,
                    preferredGroupName = preferredGroup,
                    cachedDelays = cachedDelays
                )
            }
        }
    }

    private val builtinPolicies = setOf("DIRECT", "REJECT", "REJECT-DROP", "PASS")

    private fun resolveEffectiveDelay(
        name: String,
        groupMap: Map<String, com.yansheng.clash.data.ProxyGroupInfo>,
        directDelays: Map<String, Int>,
        fallbackDelays: Map<String, Int>,
        visited: MutableSet<String> = mutableSetOf()
    ): Int {
        if (name.uppercase() in builtinPolicies) return -1
        directDelays[name]?.takeIf { it > 0 }?.let { return it }
        if (!visited.add(name)) return -1
        val subGroup = groupMap[name]
        if (subGroup != null) {
            val cur = subGroup.current
            if (cur.isNotBlank()) {
                val childDelay = resolveEffectiveDelay(cur, groupMap, directDelays, fallbackDelays, visited)
                if (childDelay >= 0) return childDelay
            }
            return directDelays[name] ?: fallbackDelays[name] ?: -1
        }
        return directDelays[name] ?: fallbackDelays[name] ?: -1
    }

    fun testGroupDelays(groupName: String) {
        if (_isTestingDelay.value) return
        val group = runtime.value.groups.firstOrNull { it.name == groupName } ?: return
        val profileId = _settings.value.activeProfileId
        delayTestJob = viewModelScope.launch {
            _isTestingDelay.value = true
            try {
                val api = apiClient()
                // 对齐 Clash Meta 标准：使用 Cloudflare 全球 Anycast 204 + 5000ms 超时，降低冷握手误超时
                val url = "http://cp.cloudflare.com/generate_204"
                val groupResult = api.testGroupDelay(groupName, url, timeoutMs = 5000)
                if (_settings.value.activeProfileId != profileId) return@launch
                if (groupResult.isSuccess) {
                    val delays = groupResult.getOrThrow()
                    // 先拉取最新 /proxies 以获取自动选择/故障转移子策略组最新的 current 指针
                    val latestPair = api.getProxies().getOrNull()
                    if (_settings.value.activeProfileId != profileId) return@launch
                    val latestGroups = latestPair?.first ?: runtime.value.groups
                    val latestNodes = latestPair?.second ?: runtime.value.nodes
                    val groupMap = latestGroups.associateBy { it.name }
                    val fallbackDelays = latestNodes.mapValues { it.value.delayMs }

                    val resultMap = group.all.associateWith { nodeName ->
                        when {
                            nodeName.uppercase() in builtinPolicies -> -1
                            groupMap.containsKey(nodeName) -> {
                                resolveEffectiveDelay(nodeName, groupMap, delays, fallbackDelays)
                            }
                            else -> delays[nodeName] ?: 0
                        }
                    }
                    WatchMetaStateHolder.updateNodeDelaysBatch(resultMap)
                    val cacheable = resultMap.filterValues { it >= 0 }
                    configRepo.mergeAndSaveCachedDelays(profileId, cacheable)
                    val cachedDelays = configRepo.getCachedDelays(profileId)
                    WatchMetaStateHolder.updateProxies(
                        groups = latestGroups,
                        nodes = latestNodes,
                        preferredGroupName = groupName,
                        cachedDelays = cachedDelays
                    )
                    val testableCount = group.all.count { it.uppercase() !in builtinPolicies }
                    val okCount = resultMap.values.count { it > 0 }
                    _toastMessage.value = "测速完成 ($okCount/$testableCount 可用)"
                } else {
                    val collected = java.util.concurrent.ConcurrentHashMap<String, Int>()
                    val testableNodes = group.all.filter { it.uppercase() !in builtinPolicies }
                    testableNodes.chunked(8).forEach { batch ->
                        if (_settings.value.activeProfileId != profileId) return@launch
                        batch.map { nodeName ->
                            async {
                                val delay = api.testDelay(nodeName, url, timeoutMs = 5000)
                                if (_settings.value.activeProfileId == profileId) {
                                    collected[nodeName] = delay
                                    WatchMetaStateHolder.updateNodeDelay(nodeName, delay)
                                }
                            }
                        }.awaitAll()
                    }
                    if (_settings.value.activeProfileId != profileId) return@launch
                    configRepo.mergeAndSaveCachedDelays(profileId, collected)
                    val okCount = collected.values.count { it > 0 }
                    _toastMessage.value = "测速完成 ($okCount/${testableNodes.size} 可用)"
                }
            } finally {
                _isTestingDelay.value = false
            }
        }
    }

    fun setProxyMode(mode: String) {
        val normalized = mode.lowercase()
        val updated = _settings.value.copy(mode = normalized)
        configRepo.saveSettings(updated)
        _settings.value = updated
        if (runtime.value.state == ProxyState.RUNNING) {
            viewModelScope.launch {
                val api = apiClient()
                api.patchMode(normalized).onSuccess {
                    var globalTarget: String? = null
                    if (normalized == "global") {
                        val snap = runtime.value
                        val candidates = buildList {
                            if (snap.currentNode.isNotBlank()) add(snap.currentNode)
                            if (snap.currentGroup.isNotBlank()) add(snap.currentGroup)
                            snap.groups.forEach { g ->
                                if (g.current.isNotBlank()) add(g.current)
                                add(g.name)
                            }
                        }
                        globalTarget = api.syncGlobalGroup(candidates).getOrNull()
                    }
                    // 立即关闭存量连接，让新分流模式（规则/全局/直连）瞬间生效
                    api.closeAllConnections()
                    WatchMetaStateHolder.updateMetadata(
                        runtime.value.coreVersion,
                        runtime.value.activeProfileName,
                        normalized
                    )
                    _toastMessage.value = when (normalized) {
                        "global" -> if (!globalTarget.isNullOrBlank()) "全局模式 · $globalTarget" else "已切换全局模式"
                        "direct" -> "已切换全部直连"
                        else -> "已切换规则分流"
                    }
                }.onFailure {
                    _toastMessage.value = it.message ?: "切换模式失败"
                }
            }
        }
    }

    fun setSystemProxyEnabled(enabled: Boolean) {
        val updated = _settings.value.copy(enableSystemProxy = enabled)
        configRepo.saveSettings(updated)
        _settings.value = updated
        if (runtime.value.state == ProxyState.RUNNING) {
            if (enabled && SystemProxyManager.hasPermission(app)) {
                val ok = SystemProxyManager.enableGlobalProxy(app, "127.0.0.1", updated.mixedPort)
                WatchMetaStateHolder.updateState(
                    ProxyState.RUNNING,
                    if (ok) "全局代理已开启 (:${updated.mixedPort})" else "本地代理已开启",
                    systemProxyActive = ok
                )
            } else {
                SystemProxyManager.clearGlobalProxy(app)
                WatchMetaStateHolder.updateState(
                    ProxyState.RUNNING,
                    "仅本地端口 (127.0.0.1:${updated.mixedPort})",
                    systemProxyActive = false
                )
            }
        }
    }

    fun setAllowLan(allow: Boolean) {
        val updated = _settings.value.copy(allowLan = allow)
        configRepo.saveSettings(updated)
        _settings.value = updated
        if (runtime.value.state == ProxyState.RUNNING) {
            viewModelScope.launch {
                apiClient().patchAllowLan(allow)
            }
        }
    }

    fun setMemLimitMb(mb: Int) {
        val updated = _settings.value.copy(memLimitMb = mb)
        configRepo.saveSettings(updated)
        _settings.value = updated
        _toastMessage.value = "内存上限已设为 ${mb}MB，重载后生效"
    }

    fun selectProfile(profileId: String) {
        if (_settings.value.activeProfileId == profileId) return
        cancelInFlightDelayTest()
        configRepo.setActiveProfile(profileId)
        refreshLocalState()
        val curState = runtime.value.state
        if (curState == ProxyState.RUNNING || curState == ProxyState.STARTING) {
            // 优先走 mihomo 原生热重载，毫秒级完成订阅切换
            ProxyForegroundService.reloadProxy(app, forceRestart = false)
            _toastMessage.value = "正在极速切换配置..."
        } else {
            _toastMessage.value = "已切换配置"
        }
    }

    fun renameProfile(profileId: String, newName: String) {
        configRepo.renameProfile(profileId, newName)
            .onSuccess {
                refreshLocalState()
                _toastMessage.value = "已重命名为: ${it.name}"
            }
            .onFailure {
                _toastMessage.value = it.message ?: "重命名失败"
            }
    }

    fun deleteProfile(profileId: String) {
        val wasActive = _settings.value.activeProfileId == profileId
        if (configRepo.deleteProfile(profileId)) {
            refreshLocalState()
            if (wasActive && (runtime.value.state == ProxyState.RUNNING || runtime.value.state == ProxyState.STARTING)) {
                cancelInFlightDelayTest()
                if (_profiles.value.isNotEmpty()) {
                    ProxyForegroundService.reloadProxy(app, forceRestart = false)
                    _toastMessage.value = "已删除并自动切换至下一个配置"
                } else {
                    ProxyForegroundService.stopProxy(app)
                    _toastMessage.value = "已删除全部配置并断开代理"
                }
            } else {
                _toastMessage.value = "配置已删除"
            }
        }
    }

    fun importSubscriptionUrl(name: String, url: String) {
        viewModelScope.launch {
            _toastMessage.value = "正在拉取订阅..."
            configRepo.importFromSubscriptionUrl(name, url)
                .onSuccess {
                    refreshLocalState()
                    _toastMessage.value = "已导入: ${it.name}"
                }
                .onFailure {
                    _toastMessage.value = it.message ?: "订阅导入失败"
                }
        }
    }

    fun updateAllSubscriptions() {
        val allProfiles = _profiles.value
        if (allProfiles.isEmpty()) {
            _toastMessage.value = "请先导入配置"
            return
        }
        viewModelScope.launch {
            _toastMessage.value = "正在更新配置与规则集..."
            var subOk = 0
            var fileOk = 0
            allProfiles.forEach { p ->
                when {
                    !p.subscriptionUrl.isNullOrBlank() -> {
                        if (configRepo.updateSubscription(p.id).isSuccess) subOk++
                    }
                    !p.sourceFilePath.isNullOrBlank() -> {
                        if (configRepo.refreshLocalFileProfile(p.id).isSuccess) fileOk++
                    }
                }
            }
            var providerOk = 0
            if (runtime.value.state == ProxyState.RUNNING) {
                providerOk = apiClient().updateAllProviders()
                refreshProxiesFromCore()
            }
            refreshLocalState()
            if ((subOk + fileOk) > 0 && runtime.value.state == ProxyState.RUNNING) {
                ProxyForegroundService.reloadProxy(app)
            }
            val total = subOk + fileOk + providerOk
            _toastMessage.value = when {
                total > 0 -> "更新完成（订阅 $subOk · 文件 $fileOk · 集 $providerOk）"
                runtime.value.state == ProxyState.RUNNING -> {
                    ProxyForegroundService.reloadProxy(app)
                    "已重载当前配置（纯本地文件可长按覆盖或绑定链接）"
                }
                else -> "纯本地 YAML 请长按配置选择「覆盖更新」或「绑定订阅链接」"
            }
        }
    }

    fun updateProfile(profileId: String) {
        val target = _profiles.value.firstOrNull { it.id == profileId }
        if (target == null) {
            _toastMessage.value = "配置不存在"
            return
        }
        viewModelScope.launch {
            when {
                !target.subscriptionUrl.isNullOrBlank() -> {
                    _toastMessage.value = "正在更新订阅..."
                    configRepo.updateSubscription(profileId)
                        .onSuccess {
                            val providerOk = if (runtime.value.state == ProxyState.RUNNING) {
                                apiClient().updateAllProviders()
                            } else 0
                            refreshLocalState()
                            if (runtime.value.state == ProxyState.RUNNING && _settings.value.activeProfileId == profileId) {
                                ProxyForegroundService.reloadProxy(app)
                            }
                            _toastMessage.value = if (providerOk > 0) "订阅已更新（含 $providerOk 个集）" else "订阅已更新"
                        }
                        .onFailure {
                            _toastMessage.value = it.message ?: "更新失败"
                        }
                }
                !target.sourceFilePath.isNullOrBlank() -> {
                    _toastMessage.value = "正在刷新本地文件..."
                    configRepo.refreshLocalFileProfile(profileId)
                        .onSuccess {
                            val providerOk = if (runtime.value.state == ProxyState.RUNNING) {
                                apiClient().updateAllProviders()
                            } else 0
                            refreshLocalState()
                            if (runtime.value.state == ProxyState.RUNNING && _settings.value.activeProfileId == profileId) {
                                ProxyForegroundService.reloadProxy(app)
                            }
                            _toastMessage.value = if (providerOk > 0) "本地文件已刷新（含 $providerOk 个集）" else "本地文件已刷新"
                        }
                        .onFailure {
                            _toastMessage.value = it.message ?: "本地源文件读取失败，可覆盖更新"
                        }
                }
                else -> {
                    if (runtime.value.state == ProxyState.RUNNING) {
                        val providerOk = apiClient().updateAllProviders()
                        refreshProxiesFromCore()
                        if (_settings.value.activeProfileId == profileId) {
                            ProxyForegroundService.reloadProxy(app)
                        }
                        _toastMessage.value = if (providerOk > 0) {
                            "已刷新 $providerOk 个集（未关联源文件可覆盖/绑定链接）"
                        } else {
                            "未关联源文件路径，请使用「覆盖更新文件」或「绑定订阅链接」"
                        }
                    } else {
                        _toastMessage.value = "未关联源文件路径，请使用「覆盖更新文件」或「绑定订阅链接」"
                    }
                }
            }
        }
    }

    fun updateSubscription(profileId: String) {
        updateProfile(profileId)
    }

    fun bindSubscriptionUrl(profileId: String, url: String) {
        viewModelScope.launch {
            _toastMessage.value = "正在绑定并拉取订阅..."
            configRepo.bindSubscriptionUrl(profileId, url)
                .onSuccess {
                    refreshLocalState()
                    if (runtime.value.state == ProxyState.RUNNING && _settings.value.activeProfileId == profileId) {
                        ProxyForegroundService.reloadProxy(app)
                    }
                    _toastMessage.value = "已绑定并更新: ${it.name}"
                }
                .onFailure {
                    _toastMessage.value = it.message ?: "绑定订阅失败"
                }
        }
    }

    fun importLocalFile(file: java.io.File, replaceProfileId: String? = null, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                val content = file.readText(Charsets.UTF_8)
                val name = if (replaceProfileId != null) {
                    ""
                } else {
                    file.name.replace(Regex("\\.(yaml|yml|txt)$", RegexOption.IGNORE_CASE), "")
                }
                configRepo.importFromYamlContent(
                    name = name,
                    yamlContent = content,
                    existingId = replaceProfileId,
                    sourceFilePath = file.absolutePath
                ).getOrThrow()
            }.onSuccess {
                refreshLocalState()
                if (replaceProfileId != null && runtime.value.state == ProxyState.RUNNING &&
                    _settings.value.activeProfileId == replaceProfileId
                ) {
                    ProxyForegroundService.reloadProxy(app)
                }
                _toastMessage.value = if (replaceProfileId != null) "已覆盖更新: ${it.name}" else "已导入: ${it.name}"
                onSuccess()
            }.onFailure {
                _toastMessage.value = it.message ?: "文件导入失败"
            }
        }
    }

    fun importLocalFileUri(uri: Uri) {
        viewModelScope.launch {
            configRepo.importFromUri(uri, fallbackName = "本地文件配置")
                .onSuccess {
                    refreshLocalState()
                    _toastMessage.value = "已导入: ${it.name}"
                }
                .onFailure {
                    _toastMessage.value = it.message ?: "文件导入失败"
                }
        }
    }

    fun startLanImportServer() {
        stopLanImportServer()
        val ip = ConfigImportServer.getLocalIpAddress()
        if (ip == null) {
            _toastMessage.value = "请先让手表连接 Wi-Fi"
            return
        }
        val url = "http://$ip:${ConfigImportServer.DEFAULT_PORT}"
        val server = ConfigImportServer(configRepo, ConfigImportServer.DEFAULT_PORT) { msg ->
            viewModelScope.launch {
                refreshLocalState()
                _toastMessage.value = msg
            }
        }
        runCatching {
            server.start()
            importServer = server
            _lanImportUrl.value = url
            _lanQrBitmap.value = QrCodeGenerator.generate(url, 220)
        }.onFailure {
            _toastMessage.value = "局域网服务启动失败: ${it.message}"
        }
    }

    fun stopLanImportServer() {
        runCatching { importServer?.stop() }
        importServer = null
        _lanImportUrl.value = null
        _lanQrBitmap.value = null
    }

    override fun onCleared() {
        stopLanImportServer()
        super.onCleared()
    }
}
