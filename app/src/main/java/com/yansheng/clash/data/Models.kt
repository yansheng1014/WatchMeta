package com.yansheng.clash.data

import kotlinx.serialization.Serializable

@Serializable
enum class ProfileSourceType {
    BUILTIN,
    SUBSCRIPTION,
    LOCAL_FILE
}

@Serializable
data class ProxyProfile(
    val id: String,
    val name: String,
    val sourceType: ProfileSourceType,
    val subscriptionUrl: String? = null,
    val sourceFilePath: String? = null,
    val fileName: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val uploadBytes: Long? = null,
    val downloadBytes: Long? = null,
    val totalBytes: Long? = null,
    val expireTimestamp: Long? = null
)

@Serializable
data class AppSettings(
    val mixedPort: Int = 7890,
    val controllerPort: Int = 9090,
    val enableSystemProxy: Boolean = true,
    val allowLan: Boolean = false,
    val mode: String = "rule",
    val memLimitMb: Int = 48,
    val activeProfileId: String = "",
    val latencyTestUrl: String = "http://cp.cloudflare.com/generate_204",
    val proxyListTwoColumn: Boolean = false,
    val proxySortByDelay: Boolean = false,
    val disclaimerAccepted: Boolean = false
)

data class RuleInfo(
    val type: String,
    val payload: String,
    val proxy: String
)

enum class ProxyState {
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR
}

data class ProxyNodeInfo(
    val name: String,
    val type: String,
    val delayMs: Int = -1
)

data class ProxyGroupInfo(
    val name: String,
    val type: String,
    val current: String,
    val all: List<String>
)

data class TrafficStats(
    val upBytesPerSec: Long = 0L,
    val downBytesPerSec: Long = 0L,
    val memoryBytes: Long = 0L,
    val activeConnections: Int = 0
)

data class RuntimeSnapshot(
    val state: ProxyState = ProxyState.STOPPED,
    val statusMessage: String = "未运行",
    val systemProxyActive: Boolean = false,
    val hasSecureSettingsPermission: Boolean = false,
    val coreVersion: String = "",
    val activeProfileName: String = "默认配置",
    val currentGroup: String = "",
    val currentNode: String = "DIRECT",
    val currentNodeDelayMs: Int = -1,
    val mode: String = "rule",
    val traffic: TrafficStats = TrafficStats(),
    val groups: List<ProxyGroupInfo> = emptyList(),
    val nodes: Map<String, ProxyNodeInfo> = emptyMap(),
    val logs: List<String> = emptyList()
)
