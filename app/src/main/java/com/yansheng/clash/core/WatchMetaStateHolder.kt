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

    private val builtinPolicies = setOf("DIRECT", "REJECT", "REJECT-DROP", "PASS")

    private fun resolveGroupDelay(
        name: String,
        groupMap: Map<String, ProxyGroupInfo>,
        nodes: Map<String, ProxyNodeInfo>,
        visited: MutableSet<String> = mutableSetOf()
    ): Int {
        if (name.uppercase() in builtinPolicies) return -1
        if (!visited.add(name)) return -1
        val subGroup = groupMap[name]
        if (subGroup != null) {
            val cur = subGroup.current
            if (cur.isNotBlank()) {
                val childDelay = resolveGroupDelay(cur, groupMap, nodes, visited)
                if (childDelay >= 0) return childDelay
            }
            return nodes[name]?.delayMs ?: -1
        }
        return nodes[name]?.delayMs ?: -1
    }

    private fun backfillGroupDelays(
        groups: List<ProxyGroupInfo>,
        nodes: Map<String, ProxyNodeInfo>
    ): Map<String, ProxyNodeInfo> {
        if (groups.isEmpty()) return nodes
        val groupMap = groups.associateBy { it.name }
        val result = nodes.toMutableMap()
        for (group in groups) {
            val existing = result[group.name] ?: continue
            if (group.current.uppercase() in builtinPolicies) {
                if (existing.delayMs != -1) {
                    result[group.name] = existing.copy(delayMs = -1)
                }
                continue
            }
            val resolved = resolveGroupDelay(group.name, groupMap, result)
            if (resolved >= 0 && resolved != existing.delayMs) {
                result[group.name] = existing.copy(delayMs = resolved)
            }
        }
        return result
    }

    fun updateProxies(
        groups: List<ProxyGroupInfo>,
        nodes: Map<String, ProxyNodeInfo>,
        preferredGroupName: String = "",
        cachedDelays: Map<String, Int> = emptyMap()
    ) {
        _snapshot.update { old ->
            val mergedRaw = nodes.mapValues { (name, fresh) ->
                val resolvedDelay = when {
                    name.uppercase() in builtinPolicies -> -1
                    fresh.delayMs > 0 -> fresh.delayMs
                    (old.nodes[name]?.delayMs ?: -1) >= 0 -> old.nodes[name]!!.delayMs
                    cachedDelays.containsKey(name) -> cachedDelays[name] ?: -1
                    else -> fresh.delayMs
                }
                if (resolvedDelay != fresh.delayMs) fresh.copy(delayMs = resolvedDelay) else fresh
            }
            val mergedNodes = backfillGroupDelays(groups, mergedRaw)
            val primaryGroup = groups.firstOrNull { preferredGroupName.isNotBlank() && it.name == preferredGroupName }
                ?: groups.firstOrNull { it.name == old.currentGroup }
                ?: groups.firstOrNull()
            val curNode = primaryGroup?.current ?: "DIRECT"
            val curDelay = if (curNode.uppercase() in builtinPolicies) -1 else (mergedNodes[curNode]?.delayMs ?: -1)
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
            val curDelay = if (curNode.uppercase() in builtinPolicies) -1 else (old.nodes[curNode]?.delayMs ?: -1)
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
            val rawNodes = old.nodes.toMutableMap()
            updates.forEach { (nodeName, delayMs) ->
                val existing = rawNodes[nodeName]
                if (existing != null) {
                    rawNodes[nodeName] = existing.copy(
                        delayMs = if (nodeName.uppercase() in builtinPolicies) -1 else delayMs
                    )
                }
            }
            val updatedNodes = backfillGroupDelays(old.groups, rawNodes)
            val newCurDelay = if (old.currentNode.uppercase() in builtinPolicies) {
                -1
            } else {
                updatedNodes[old.currentNode]?.delayMs ?: old.currentNodeDelayMs
            }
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
