package com.yansheng.clash.core

import com.yansheng.clash.data.ProxyGroupInfo
import com.yansheng.clash.data.ProxyNodeInfo
import com.yansheng.clash.data.ProxyState
import com.yansheng.clash.data.RuntimeSnapshot
import com.yansheng.clash.data.TrafficStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 全局运行时状态中心：同步 ForegroundService、Wear Compose UI 与 Wear OS Tile 磁贴。
 */
object WatchMetaStateHolder {
    private const val MAX_LOG_LINES = 100

    private val _snapshot = MutableStateFlow(RuntimeSnapshot())
    val snapshot: StateFlow<RuntimeSnapshot> = _snapshot.asStateFlow()

    fun updateState(
        state: ProxyState,
        message: String,
        systemProxyActive: Boolean = _snapshot.value.systemProxyActive
    ) {
        _snapshot.update {
            it.copy(
                state = state,
                statusMessage = message,
                systemProxyActive = systemProxyActive
            )
        }
    }

    fun updatePermission(granted: Boolean) {
        _snapshot.update { it.copy(hasSecureSettingsPermission = granted) }
    }

    fun updateMetadata(coreVersion: String, activeProfileName: String, mode: String) {
        _snapshot.update {
            it.copy(
                coreVersion = coreVersion,
                activeProfileName = activeProfileName,
                mode = mode
            )
        }
    }

    fun clearProxiesForReload(profileName: String) {
        _snapshot.update {
            it.copy(
                activeProfileName = profileName,
                currentGroup = "",
                currentNode = "加载中...",
                currentNodeDelayMs = -1,
                groups = emptyList(),
                nodes = emptyMap()
            )
        }
    }

    fun updateProxies(
        groups: List<ProxyGroupInfo>,
        nodes: Map<String, ProxyNodeInfo>,
        preferredGroupName: String = "",
        cachedDelays: Map<String, Int> = emptyMap()
    ) {
        _snapshot.update { old ->
            val mergedNodes = nodes.mapValues { (name, fresh) ->
                val resolvedDelay = when {
                    fresh.delayMs > 0 -> fresh.delayMs
                    (old.nodes[name]?.delayMs ?: -1) >= 0 -> old.nodes[name]!!.delayMs
                    cachedDelays.containsKey(name) -> cachedDelays[name] ?: -1
                    else -> fresh.delayMs
                }
                if (resolvedDelay != fresh.delayMs) fresh.copy(delayMs = resolvedDelay) else fresh
            }
            val primaryGroup = groups.firstOrNull { preferredGroupName.isNotBlank() && it.name == preferredGroupName }
                ?: groups.firstOrNull { it.name == old.currentGroup }
                ?: groups.firstOrNull()
            val curNode = primaryGroup?.current ?: "DIRECT"
            val curDelay = mergedNodes[curNode]?.delayMs ?: -1
            old.copy(
                groups = groups,
                nodes = mergedNodes,
                currentGroup = primaryGroup?.name.orEmpty(),
                currentNode = curNode,
                currentNodeDelayMs = curDelay
            )
        }
    }

    fun setCurrentGroup(groupName: String) {
        _snapshot.update { old ->
            val target = old.groups.firstOrNull { it.name == groupName } ?: return@update old
            val curNode = target.current.ifBlank { "DIRECT" }
            val curDelay = old.nodes[curNode]?.delayMs ?: -1
            old.copy(
                currentGroup = target.name,
                currentNode = curNode,
                currentNodeDelayMs = curDelay
            )
        }
    }

    fun updateNodeDelaysBatch(updates: Map<String, Int>) {
        if (updates.isEmpty()) return
        _snapshot.update { old ->
            val updatedNodes = old.nodes.toMutableMap()
            updates.forEach { (nodeName, delayMs) ->
                val existing = updatedNodes[nodeName]
                if (existing != null) {
                    updatedNodes[nodeName] = existing.copy(delayMs = delayMs)
                }
            }
            val newCurDelay = updates[old.currentNode] ?: old.currentNodeDelayMs
            old.copy(
                nodes = updatedNodes,
                currentNodeDelayMs = newCurDelay
            )
        }
    }

    fun updateTraffic(up: Long, down: Long) {
        _snapshot.update { old ->
            old.copy(traffic = old.traffic.copy(upBytesPerSec = up, downBytesPerSec = down))
        }
    }

    fun updateMemoryAndConnections(memoryBytes: Long, activeConnections: Int) {
        _snapshot.update { old ->
            old.copy(
                traffic = old.traffic.copy(
                    memoryBytes = memoryBytes,
                    activeConnections = activeConnections
                )
            )
        }
    }

    fun updateNodeDelay(nodeName: String, delayMs: Int) {
        _snapshot.update { old ->
            val updatedNodes = old.nodes.toMutableMap()
            val existing = updatedNodes[nodeName]
            if (existing != null) {
                updatedNodes[nodeName] = existing.copy(delayMs = delayMs)
            }
            old.copy(
                nodes = updatedNodes,
                currentNodeDelayMs = if (old.currentNode == nodeName) delayMs else old.currentNodeDelayMs
            )
        }
    }

    fun appendLog(line: String) {
        _snapshot.update { old ->
            val list = (old.logs + line).takeLast(MAX_LOG_LINES)
            old.copy(logs = list)
        }
    }

    fun resetOnStop(hasPermission: Boolean, profileName: String, mode: String) {
        _snapshot.update { old ->
            old.copy(
                state = ProxyState.STOPPED,
                statusMessage = "已停止 · 网络直连",
                systemProxyActive = false,
                hasSecureSettingsPermission = hasPermission,
                activeProfileName = profileName,
                mode = mode,
                traffic = TrafficStats(),
                groups = emptyList(),
                nodes = emptyMap()
            )
        }
    }
}
