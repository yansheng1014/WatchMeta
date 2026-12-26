package com.yansheng.clash.core

import com.yansheng.clash.data.ProxyGroupInfo
import com.yansheng.clash.data.ProxyNodeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.Proxy
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 与本地 Clash Meta (mihomo) External Controller (127.0.0.1:9090) 通信的客户端。
 * 强制使用 Proxy.NO_PROXY，避免受系统全局 HTTP 代理影响造成回环。
 */
class MihomoApiClient(
    private val controllerPort: Int = 9090,
    private val secret: String = ""
) {

    private val baseUrl = "http://127.0.0.1:$controllerPort"
    private val wsBaseUrl = "ws://127.0.0.1:$controllerPort"
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    companion object {
        // 共享底层 Dispatcher 与 ConnectionPool，避免频繁构建 OkHttpClient 造成手表线程池/连接泄漏
        private val sharedBaseClient: OkHttpClient = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private fun OkHttpClient.Builder.withAuth(): OkHttpClient.Builder = apply {
        if (secret.isNotBlank()) {
            addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Authorization", "Bearer $secret")
                    .build()
                chain.proceed(req)
            }
        }
    }

    private val client = sharedBaseClient.newBuilder()
        .withAuth()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // 整组并发测速专用客户端：允许更长读取超时，避免大节点组被提前掐断
    private val delayClient = sharedBaseClient.newBuilder()
        .withAuth()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val wsClient = sharedBaseClient.newBuilder()
        .withAuth()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    /**
     * Mihomo 原生热重载接口：PUT /configs?force=true
     * 无需杀进程/重新冷启 Go 运行时与 GeoDB，毫秒级完成订阅切换且不断开系统代理。
     */
    suspend fun reloadConfig(configPath: String, force: Boolean = true): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = """{"path":${json.encodeToString(kotlinx.serialization.serializer(), configPath)}}"""
                val req = Request.Builder()
                    .url("$baseUrl/configs?force=$force")
                    .put(payload.toRequestBody(jsonMedia))
                    .build()
                delayClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val msg = runCatching {
                            json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content
                        }.getOrNull()?.takeIf { it.isNotBlank() }
                        throw HotReloadHttpException(
                            code = resp.code,
                            message = msg ?: "热重载失败 HTTP ${resp.code}"
                        )
                    }
                }
            }
        }

    class HotReloadHttpException(val code: Int, message: String) : IllegalStateException(message)

    suspend fun waitUntilReady(
        timeoutMs: Long = 8000L,
        pollIntervalMs: Long = 80L,
        isProcessAlive: () -> Boolean = { true }
    ): String? = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!isProcessAlive()) return@withContext null
            val ver = getVersion()
            if (ver != null) return@withContext ver
            delay(pollIntervalMs)
        }
        null
    }

    suspend fun getVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/version").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                obj["version"]?.jsonPrimitive?.content
            }
        }.getOrNull()
    }

    suspend fun getProxies(): Result<Pair<List<ProxyGroupInfo>, Map<String, ProxyNodeInfo>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("$baseUrl/proxies").get().build()
                val body = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
                val root = json.parseToJsonElement(body).jsonObject
                val proxiesObj = root["proxies"]?.jsonObject ?: JsonObject(emptyMap())

                val groups = mutableListOf<ProxyGroupInfo>()
                val nodes = mutableMapOf<String, ProxyNodeInfo>()

                for ((name, elem) in proxiesObj) {
                    val obj = elem.jsonObject
                    val type = obj["type"]?.jsonPrimitive?.content.orEmpty()
                    val allList = obj["all"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }
                    val now = obj["now"]?.jsonPrimitive?.content.orEmpty()
                    val history = obj["history"]?.jsonArray
                    val lastDelay = history?.lastOrNull()?.jsonObject
                        ?.get("delay")?.jsonPrimitive?.intOrNull ?: -1

                    nodes[name] = ProxyNodeInfo(name = name, type = type, delayMs = lastDelay)
                    if (!allList.isNullOrEmpty() && name != "GLOBAL") {
                        groups.add(
                            ProxyGroupInfo(
                                name = name,
                                type = type,
                                current = now,
                                all = allList
                            )
                        )
                    }
                }
                // Selector 组优先展示在前面
                val sortedGroups = groups.sortedBy { if (it.type.equals("Selector", true)) 0 else 1 }
                sortedGroups to nodes
            }
        }

    suspend fun selectProxy(groupName: String, proxyName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encodedGroup = URLEncoder.encode(groupName, "UTF-8").replace("+", "%20")
                val payload = """{"name":${json.encodeToString(kotlinx.serialization.serializer(), proxyName)}}"""
                val req = Request.Builder()
                    .url("$baseUrl/proxies/$encodedGroup")
                    .put(payload.toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("切换节点失败 HTTP ${resp.code}")
                }
            }
        }

    suspend fun testDelay(proxyName: String, testUrl: String, timeoutMs: Int = 5000): Int =
        withContext(Dispatchers.IO) {
            runCatching {
                val encodedName = URLEncoder.encode(proxyName, "UTF-8").replace("+", "%20")
                val encodedUrl = URLEncoder.encode(testUrl, "UTF-8")
                val req = Request.Builder()
                    .url("$baseUrl/proxies/$encodedName/delay?timeout=$timeoutMs&url=$encodedUrl")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching 0
                    val body = resp.body?.string().orEmpty()
                    json.parseToJsonElement(body).jsonObject["delay"]?.jsonPrimitive?.intOrNull ?: 0
                }
            }.getOrDefault(0)
        }

    /**
     * 对齐 Clash Meta 官方组批量测速接口：GET /group/{groupName}/delay
     * 一次请求并发测速整组节点，大幅降低手表端协程与 Socket 开销。
     */
    suspend fun testGroupDelay(
        groupName: String,
        testUrl: String,
        timeoutMs: Int = 3000
    ): Result<Map<String, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedGroup = URLEncoder.encode(groupName, "UTF-8").replace("+", "%20")
            val encodedUrl = URLEncoder.encode(testUrl, "UTF-8")
            val req = Request.Builder()
                .url("$baseUrl/group/$encodedGroup/delay?timeout=$timeoutMs&url=$encodedUrl")
                .get()
                .build()
            val body = delayClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
            val obj = json.parseToJsonElement(body).jsonObject
            val map = mutableMapOf<String, Int>()
            for ((k, v) in obj) {
                map[k] = v.jsonPrimitive.intOrNull ?: 0
            }
            map
        }
    }

    suspend fun patchMode(mode: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/configs")
                .patch("""{"mode":"$mode"}""".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("切换模式失败 HTTP ${resp.code}")
            }
        }
    }

    /**
     * 断开当前所有活跃连接，使模式切换（规则/全局/直连）或全局节点变更立即生效。
     */
    suspend fun closeAllConnections(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/connections")
                .delete()
                .build()
            client.newCall(req).execute().use { /* 忽略非关键错误 */ }
        }
    }

    /**
     * 同步 mihomo 内置 GLOBAL 策略组指针：
     * Clash Meta 在 global 模式下所有流量均走 GLOBAL 组，默认指向 DIRECT 或首行机场信息节点会导致全网不通。
     * 此方法优先将 GLOBAL 同步为用户当前选中的有效节点/策略组，并自动跳过内置策略与机场提示节点。
     */
    suspend fun syncGlobalGroup(preferredCandidates: List<String> = emptyList()): Result<String?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("$baseUrl/proxies/GLOBAL").get().build()
                val body = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string().orEmpty()
                }
                val obj = json.parseToJsonElement(body).jsonObject
                val now = obj["now"]?.jsonPrimitive?.content.orEmpty()
                val all = obj["all"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
                if (all.isEmpty()) return@runCatching null

                val builtin = setOf("DIRECT", "REJECT", "REJECT-DROP", "PASS", "COMPATIBLE")
                val infoKeywords = listOf("流量", "到期", "官网", "订阅", "过期", "重置", "剩余", "套餐", "公告", "网址", "更新")
                fun isUsableProxy(name: String): Boolean {
                    if (name.isBlank() || name.uppercase() in builtin) return false
                    return infoKeywords.none { name.contains(it, ignoreCase = true) }
                }

                val target = preferredCandidates.firstOrNull { it in all && isUsableProxy(it) }
                    ?: now.takeIf { it in all && isUsableProxy(it) }
                    ?: all.firstOrNull { isUsableProxy(it) }
                    ?: all.firstOrNull { it.uppercase() !in builtin }
                    ?: return@runCatching null

                if (target != now) {
                    selectProxy("GLOBAL", target).getOrThrow()
                }
                target
            }
        }

    suspend fun patchAllowLan(allowLan: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/configs")
                .patch("""{"allow-lan":$allowLan}""".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("修改局域网共享失败 HTTP ${resp.code}")
            }
        }
    }

    suspend fun getActiveConnectionCount(): Int = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/connections").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching 0
                val body = resp.body?.string().orEmpty()
                json.parseToJsonElement(body).jsonObject["connections"]?.jsonArray?.size ?: 0
            }
        }.getOrDefault(0)
    }

    suspend fun getRules(): Result<List<com.yansheng.clash.data.RuleInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/rules").get().build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
            val arr = json.parseToJsonElement(body).jsonObject["rules"]?.jsonArray ?: return@runCatching emptyList()
            arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                com.yansheng.clash.data.RuleInfo(
                    type = obj["type"]?.jsonPrimitive?.content.orEmpty(),
                    payload = obj["payload"]?.jsonPrimitive?.content.orEmpty(),
                    proxy = obj["proxy"]?.jsonPrimitive?.content.orEmpty()
                )
            }
        }
    }

    /**
     * 更新 Clash Meta 内所有远程 proxy-providers 与 rule-providers（支持纯本地 YAML 中的远程订阅/规则集更新）。
     */
    suspend fun updateAllProviders(): Int = withContext(Dispatchers.IO) {
        var updatedCount = 0
        val emptyBody = ByteArray(0).toRequestBody(null)
        for (kind in listOf("proxies", "rules")) {
            runCatching {
                val listReq = Request.Builder().url("$baseUrl/providers/$kind").get().build()
                val body = client.newCall(listReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching
                    resp.body?.string().orEmpty()
                }
                val providers = json.parseToJsonElement(body).jsonObject["providers"]?.jsonObject
                    ?: return@runCatching
                for ((name, elem) in providers) {
                    val vehicle = elem.jsonObject["vehicleType"]?.jsonPrimitive?.content.orEmpty()
                    if (vehicle.equals("HTTP", ignoreCase = true) || vehicle.equals("File", ignoreCase = true)) {
                        val enc = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                        val putReq = Request.Builder()
                            .url("$baseUrl/providers/$kind/$enc")
                            .put(emptyBody)
                            .build()
                        runCatching {
                            delayClient.newCall(putReq).execute().use { r ->
                                if (r.isSuccessful) updatedCount++
                            }
                        }
                    }
                }
            }
        }
        updatedCount
    }

    fun openTrafficWebSocket(onTraffic: (up: Long, down: Long) -> Unit): WebSocket {
        val req = Request.Builder().url("$wsBaseUrl/traffic").build()
        return wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val obj = json.parseToJsonElement(text).jsonObject
                    val up = obj["up"]?.jsonPrimitive?.longOrNull ?: 0L
                    val down = obj["down"]?.jsonPrimitive?.longOrNull ?: 0L
                    onTraffic(up, down)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = Unit
        })
    }

    fun openMemoryWebSocket(onMemory: (inuse: Long) -> Unit): WebSocket {
        val req = Request.Builder().url("$wsBaseUrl/memory").build()
        return wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val obj = json.parseToJsonElement(text).jsonObject
                    val inuse = obj["inuse"]?.jsonPrimitive?.longOrNull ?: 0L
                    onMemory(inuse)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = Unit
        })
    }
}
