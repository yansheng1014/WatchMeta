package com.yansheng.clash.core

import android.content.Context
import android.net.Uri
import android.util.Log
import com.yansheng.clash.data.AppSettings
import com.yansheng.clash.data.ProfileSourceType
import com.yansheng.clash.data.ProxyProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * 配置与订阅仓库：
 * - 自动释放 APK 内置的离线 geoip.metadb / geosite.dat，解决国内环境首次启动无法下载 MMDB 导致校验失败的问题
 * - 支持订阅链接导入与更新（Clash Meta YAML）
 * - 支持本地 YAML 文件导入（SAF 文件选择器 / 局域网 UTF-8 上传）
 * - 自动清理 BOM 并适配手表安全运行参数，完整保留用户 Clash Meta 全协议与分流规则
 */
class ConfigRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("watchmeta_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val mihomoHomeDir: File = File(context.filesDir, "mihomo").apply { mkdirs() }
    val profilesDir: File = File(context.filesDir, "profiles").apply { mkdirs() }
    val runtimeConfigFile: File = File(mihomoHomeDir, "config.yaml")
    val stagingConfigFile: File = File(mihomoHomeDir, "config.staging.yaml")

    private fun buildSubClient(useLocalProxy: Boolean, mixedPort: Int): OkHttpClient {
        val builder = sharedSubBaseClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
        if (useLocalProxy) {
            builder.proxy(Proxy(Proxy.Type.HTTP, java.net.InetSocketAddress("127.0.0.1", mixedPort)))
        } else {
            builder.proxy(Proxy.NO_PROXY)
        }
        return builder.build()
    }

    init {
        migrateRemoveLegacyBuiltin()
    }

    /**
     * 将打包在 assets/mihomo/ 中的离线规则库（支持 .gz 高压缩包与原始文件）解压释放到内核工作目录，
     * 既大幅缩减 APK 体积，又确保国内环境启动校验 100% 离线通过。
     */
    @Synchronized
    fun ensureBundledGeoAssets() {
        runCatching {
            val savedVer = prefs.getInt(KEY_GEO_ASSETS_VER, 0)
            val forceRefresh = savedVer < com.yansheng.clash.BuildConfig.VERSION_CODE
            val assetFiles = context.assets.list("mihomo") ?: return
            for (name in assetFiles) {
                val isGz = name.endsWith(".gz")
                val targetName = if (isGz) name.removeSuffix(".gz") else name
                val target = File(mihomoHomeDir, targetName)
                if (forceRefresh || !target.exists() || target.length() == 0L) {
                    context.assets.open("mihomo/$name").use { rawIn ->
                        val stream = if (isGz) GZIPInputStream(rawIn) else rawIn
                        stream.use { input ->
                            target.outputStream().use { output ->
                                input.copyTo(output, bufferSize = 32 * 1024)
                            }
                        }
                    }
                    Log.i(TAG, "Extracted bundled geo asset: $targetName (${target.length()} bytes)")
                }
            }
            if (forceRefresh) {
                prefs.edit().putInt(KEY_GEO_ASSETS_VER, com.yansheng.clash.BuildConfig.VERSION_CODE).apply()
            }
        }.onFailure {
            Log.w(TAG, "Failed extracting bundled geo assets", it)
        }
    }

    private fun migrateRemoveLegacyBuiltin() {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return
        val list = runCatching { json.decodeFromString<List<ProxyProfile>>(raw) }.getOrNull() ?: return
        if (list.any { it.id == LEGACY_BUILTIN_ID }) {
            val filtered = list.filterNot { it.id == LEGACY_BUILTIN_ID }
            File(profilesDir, "$LEGACY_BUILTIN_ID.yaml").delete()
            saveProfiles(filtered)
            val settings = getSettings()
            if (settings.activeProfileId == LEGACY_BUILTIN_ID) {
                saveSettings(settings.copy(activeProfileId = filtered.firstOrNull()?.id.orEmpty()))
            }
        }
    }

    fun getSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings(activeProfileId = "")
        return runCatching { json.decodeFromString<AppSettings>(raw) }
            .getOrDefault(AppSettings(activeProfileId = ""))
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
    }

    fun getProfiles(): List<ProxyProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ProxyProfile>>(raw) }.getOrDefault(emptyList())
    }

    private fun saveProfiles(list: List<ProxyProfile>) {
        prefs.edit().putString(KEY_PROFILES, json.encodeToString(list)).apply()
    }

    fun getActiveProfile(): ProxyProfile? {
        val settings = getSettings()
        val profiles = getProfiles()
        if (profiles.isEmpty()) return null
        return profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.first()
    }

    fun setActiveProfile(profileId: String) {
        val current = getSettings()
        saveSettings(current.copy(activeProfileId = profileId))
    }

    fun deleteProfile(profileId: String): Boolean {
        val profiles = getProfiles().toMutableList()
        val target = profiles.firstOrNull { it.id == profileId } ?: return false
        File(profilesDir, target.fileName).delete()
        profiles.removeAll { it.id == profileId }
        saveProfiles(profiles)
        prefs.edit()
            .remove("${KEY_LAST_GROUP_PREFIX}$profileId")
            .remove("${KEY_DELAY_CACHE_PREFIX}$profileId")
            .apply()
        if (getSettings().activeProfileId == profileId) {
            setActiveProfile(profiles.firstOrNull()?.id.orEmpty())
        }
        return true
    }

    fun renameProfile(profileId: String, newName: String): Result<ProxyProfile> = runCatching {
        val trimmed = newName.trim()
        require(trimmed.isNotBlank()) { "配置名称不能为空" }
        val profiles = getProfiles().toMutableList()
        val idx = profiles.indexOfFirst { it.id == profileId }
        require(idx >= 0) { "配置不存在" }
        val updated = profiles[idx].copy(name = trimmed)
        profiles[idx] = updated
        saveProfiles(profiles)
        updated
    }

    private data class SubscriptionUserInfo(
        val uploadBytes: Long? = null,
        val downloadBytes: Long? = null,
        val totalBytes: Long? = null,
        val expireTimestamp: Long? = null
    )

    private fun parseFileNameFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val extMatch = Regex("""filename\*\s*=\s*(?:[^']*'[^']*')?([^;\r\n]+)""", RegexOption.IGNORE_CASE)
            .find(header)
        val raw = if (extMatch != null) {
            extMatch.groupValues[1].trim().trim('"', '\'')
        } else {
            val stdMatch = Regex("""filename\s*=\s*"([^"]+)"|filename\s*=\s*([^;\r\n]+)""", RegexOption.IGNORE_CASE)
                .find(header) ?: return null
            (stdMatch.groupValues[1].ifBlank { stdMatch.groupValues[2] }).trim().trim('"', '\'')
        }
        if (raw.isBlank()) return null
        val decoded = runCatching {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(raw)
        val cleaned = decoded
            .replace(Regex("""\.(yaml|yml|txt)$""", RegexOption.IGNORE_CASE), "")
            .trim()
        return cleaned.takeIf { it.isNotBlank() }
    }

    private fun parseSubscriptionUserInfo(header: String?): SubscriptionUserInfo {
        if (header.isNullOrBlank()) return SubscriptionUserInfo()
        fun extract(key: String): Long? {
            return Regex("""\b$key\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(header)
                ?.groupValues?.getOrNull(1)
                ?.toLongOrNull()
        }
        return SubscriptionUserInfo(
            uploadBytes = extract("upload"),
            downloadBytes = extract("download"),
            totalBytes = extract("total"),
            expireTimestamp = extract("expire")?.takeIf { it > 0L }
        )
    }

    suspend fun importFromSubscriptionUrl(
        name: String,
        url: String,
        existingId: String? = null
    ): Result<ProxyProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedUrl = url.trim()
            require(trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) {
                "订阅链接必须以 http:// 或 https:// 开头"
            }

            val req = Request.Builder()
                .url(trimmedUrl)
                .header("User-Agent", "clash.meta/1.19.35")
                .build()

            val settings = getSettings()
            val proxyRunning = WatchMetaStateHolder.snapshot.value.state == com.yansheng.clash.data.ProxyState.RUNNING
            val attempts = if (proxyRunning) listOf(true, false) else listOf(false)

            var bodyText = ""
            var contentDisposition: String? = null
            var subUserInfoHeader: String? = null
            var lastError: Throwable? = null
            for (useProxy in attempts) {
                val res = runCatching {
                    buildSubClient(useProxy, settings.mixedPort).newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("订阅拉取失败: HTTP ${resp.code}")
                        }
                        val contentLength = resp.body?.contentLength() ?: -1L
                        if (contentLength > MAX_SUB_BYTES) {
                            throw IllegalStateException("订阅文件过大（上限 10MB）")
                        }
                        val source = resp.body?.source()
                            ?: throw IllegalStateException("订阅响应为空")
                        val buf = okio.Buffer()
                        var totalRead = 0L
                        while (true) {
                            val read = source.read(buf, 8192L)
                            if (read == -1L) break
                            totalRead += read
                            if (totalRead > MAX_SUB_BYTES) {
                                throw IllegalStateException("订阅文件过大（上限 10MB）")
                            }
                        }
                        Triple(
                            buf.readString(Charsets.UTF_8),
                            resp.header("Content-Disposition"),
                            resp.header("subscription-userinfo")
                        )
                    }
                }
                if (res.isSuccess && res.getOrThrow().first.isNotBlank()) {
                    val (body, cd, ui) = res.getOrThrow()
                    bodyText = body.removePrefix("\uFEFF")
                    contentDisposition = cd
                    subUserInfoHeader = ui
                    lastError = null
                    break
                } else {
                    lastError = res.exceptionOrNull()
                }
            }
            if (lastError != null) throw lastError

            validateLooksLikeClashYaml(bodyText)

            val old = existingId?.let { eid -> getProfiles().firstOrNull { it.id == eid } }
            val id = existingId ?: ("sub_" + UUID.randomUUID().toString().take(8))
            val fileName = "$id.yaml"
            File(profilesDir, fileName).writeText(bodyText, Charsets.UTF_8)

            val trimmedName = name.trim()
            val isPlaceholder = trimmedName.isBlank() || trimmedName == "订阅配置"
            val headerName = parseFileNameFromContentDisposition(contentDisposition)
            val hostFallback = runCatching { URI(trimmedUrl).host }.getOrNull()
                ?.removePrefix("www.")
                ?.takeIf { it.isNotBlank() }
            val finalName = when {
                existingId != null && trimmedName.isNotBlank() -> trimmedName
                !isPlaceholder -> trimmedName
                !headerName.isNullOrBlank() -> headerName
                !hostFallback.isNullOrBlank() -> hostFallback
                else -> "订阅 ${id.takeLast(4)}"
            }

            val userInfo = parseSubscriptionUserInfo(subUserInfoHeader)
            val keepOldInfo = old != null && old.subscriptionUrl == trimmedUrl
            val profile = ProxyProfile(
                id = id,
                name = finalName,
                sourceType = ProfileSourceType.SUBSCRIPTION,
                subscriptionUrl = trimmedUrl,
                sourceFilePath = old?.sourceFilePath,
                fileName = fileName,
                updatedAt = System.currentTimeMillis(),
                uploadBytes = userInfo.uploadBytes ?: if (keepOldInfo) old?.uploadBytes else null,
                downloadBytes = userInfo.downloadBytes ?: if (keepOldInfo) old?.downloadBytes else null,
                totalBytes = userInfo.totalBytes ?: if (keepOldInfo) old?.totalBytes else null,
                expireTimestamp = userInfo.expireTimestamp ?: if (keepOldInfo) old?.expireTimestamp else null
            )
            upsertProfile(profile)
            if (existingId == null) {
                setActiveProfile(profile.id)
            }
            profile
        }
    }

    suspend fun updateSubscription(profileId: String): Result<ProxyProfile> {
        val target = getProfiles().firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("配置不存在"))
        val url = target.subscriptionUrl
            ?: return Result.failure(IllegalArgumentException("该配置不是订阅链接"))
        return importFromSubscriptionUrl(target.name, url, existingId = target.id)
    }

    fun getControllerSecret(): String {
        val existing = prefs.getString(KEY_CONTROLLER_SECRET, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString(KEY_CONTROLLER_SECRET, generated).apply()
        return generated
    }

    fun getLastSelectedGroup(profileId: String): String {
        if (profileId.isBlank()) return ""
        return prefs.getString("${KEY_LAST_GROUP_PREFIX}$profileId", null).orEmpty()
    }

    fun saveLastSelectedGroup(profileId: String, groupName: String) {
        if (profileId.isBlank() || groupName.isBlank()) return
        prefs.edit().putString("${KEY_LAST_GROUP_PREFIX}$profileId", groupName).apply()
    }

    fun getCachedDelays(profileId: String): Map<String, Int> {
        if (profileId.isBlank()) return emptyMap()
        val raw = prefs.getString("${KEY_DELAY_CACHE_PREFIX}$profileId", null) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
    }

    fun mergeAndSaveCachedDelays(profileId: String, updates: Map<String, Int>) {
        if (profileId.isBlank() || updates.isEmpty()) return
        val merged = getCachedDelays(profileId).toMutableMap()
        merged.putAll(updates)
        prefs.edit().putString("${KEY_DELAY_CACHE_PREFIX}$profileId", json.encodeToString(merged)).apply()
    }

    suspend fun importFromYamlContent(
        name: String,
        yamlContent: String,
        existingId: String? = null,
        sourceFilePath: String? = null
    ): Result<ProxyProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleaned = yamlContent.removePrefix("\uFEFF")
                validateLooksLikeClashYaml(cleaned)
                val id = existingId ?: ("file_" + UUID.randomUUID().toString().take(8))
                val fileName = "$id.yaml"
                File(profilesDir, fileName).writeText(cleaned, Charsets.UTF_8)

                val old = existingId?.let { eid -> getProfiles().firstOrNull { it.id == eid } }
                val finalName = name.trim().ifBlank { old?.name ?: "配置 ${id.takeLast(4)}" }
                val profile = ProxyProfile(
                    id = id,
                    name = finalName,
                    sourceType = old?.sourceType ?: ProfileSourceType.LOCAL_FILE,
                    subscriptionUrl = old?.subscriptionUrl,
                    sourceFilePath = sourceFilePath ?: old?.sourceFilePath,
                    fileName = fileName,
                    updatedAt = System.currentTimeMillis(),
                    uploadBytes = old?.uploadBytes,
                    downloadBytes = old?.downloadBytes,
                    totalBytes = old?.totalBytes,
                    expireTimestamp = old?.expireTimestamp
                )
                upsertProfile(profile)
                if (existingId == null) {
                    setActiveProfile(profile.id)
                }
                profile
            }
        }

    suspend fun refreshLocalFileProfile(profileId: String): Result<ProxyProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val target = getProfiles().firstOrNull { it.id == profileId }
                ?: throw IllegalArgumentException("配置不存在")
            val srcPath = target.sourceFilePath
                ?: throw IllegalStateException("该配置未关联本机源文件路径")
            val srcFile = File(srcPath)
            require(srcFile.exists() && srcFile.canRead()) { "源文件不存在或无权读取" }
            val content = srcFile.readText(Charsets.UTF_8)
            importFromYamlContent(target.name, content, existingId = target.id, sourceFilePath = srcPath).getOrThrow()
        }
    }

    suspend fun bindSubscriptionUrl(profileId: String, url: String): Result<ProxyProfile> {
        val target = getProfiles().firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("配置不存在"))
        return importFromSubscriptionUrl(target.name, url, existingId = target.id)
    }

    suspend fun importFromUri(uri: Uri, fallbackName: String = "本地配置"): Result<ProxyProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: throw IllegalStateException("无法读取所选文件")
                importFromYamlContent(fallbackName, content).getOrThrow()
            }
        }

    fun prepareRuntimeConfig(profile: ProxyProfile, settings: AppSettings = getSettings()): File {
        ensureBundledGeoAssets()
        val rawFile = File(profilesDir, profile.fileName)
        require(rawFile.exists()) { "配置文件不存在，请重新导入" }
        val rawYaml = rawFile.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        val patched = patchYamlForWatch(rawYaml, settings)
        runtimeConfigFile.writeText(patched, Charsets.UTF_8)
        return runtimeConfigFile
    }

    /**
     * 为热重载生成独立暂存配置文件，避免新订阅语法异常时污染正在运行的 config.yaml。
     */
    fun prepareStagingRuntimeConfig(profile: ProxyProfile, settings: AppSettings = getSettings()): File {
        ensureBundledGeoAssets()
        val rawFile = File(profilesDir, profile.fileName)
        require(rawFile.exists()) { "配置文件不存在，请重新导入" }
        val rawYaml = rawFile.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        val patched = patchYamlForWatch(rawYaml, settings)
        stagingConfigFile.writeText(patched, Charsets.UTF_8)
        return stagingConfigFile
    }

    fun commitStagingRuntimeConfig() {
        runCatching {
            if (stagingConfigFile.exists()) {
                if (!stagingConfigFile.renameTo(runtimeConfigFile)) {
                    stagingConfigFile.copyTo(runtimeConfigFile, overwrite = true)
                    stagingConfigFile.delete()
                }
            }
        }
    }

    private fun patchYamlForWatch(rawYaml: String, settings: AppSettings): String {
        val managedTopKeys = setOf(
            "port", "socks-port", "redir-port", "tproxy-port", "mixed-port",
            "allow-lan", "bind-address", "mode", "log-level", "ipv6",
            "external-controller", "secret", "unified-delay", "tcp-concurrent",
            "geodata-mode", "geodata-loader", "geo-auto-update", "tun", "profile"
        )

        val lines = rawYaml.replace("\r\n", "\n").split("\n")
        val keptLines = ArrayList<String>(lines.size)
        var skippingBlock = false

        for (line in lines) {
            val isTopLevel = line.isNotEmpty() && !line[0].isWhitespace() && !line.trimStart().startsWith("#")
            if (isTopLevel) {
                val colonIdx = line.indexOf(':')
                val key = if (colonIdx > 0) line.substring(0, colonIdx).trim() else ""
                if (key in managedTopKeys) {
                    skippingBlock = true
                    continue
                } else {
                    skippingBlock = false
                }
            } else if (skippingBlock) {
                if (line.isBlank() || line[0].isWhitespace() || line.trimStart().startsWith("#")) {
                    continue
                } else {
                    skippingBlock = false
                }
            }
            keptLines.add(line)
        }

        val header = buildString {
            appendLine("# Generated by WatchMeta for Galaxy Watch 7 (Non-VPN Architecture)")
            appendLine("mixed-port: ${settings.mixedPort}")
            appendLine("allow-lan: ${settings.allowLan}")
            appendLine("bind-address: \"${if (settings.allowLan) "*" else "127.0.0.1"}\"")
            appendLine("mode: ${settings.mode}")
            appendLine("log-level: info")
            appendLine("ipv6: false")
            appendLine("unified-delay: true")
            appendLine("tcp-concurrent: true")
            appendLine("geodata-mode: false")
            appendLine("geodata-loader: standard")
            appendLine("geo-auto-update: false")
            appendLine("external-controller: 127.0.0.1:${settings.controllerPort}")
            appendLine("secret: \"${getControllerSecret()}\"")
            appendLine("profile:")
            appendLine("  store-selected: true")
            appendLine("  store-fake-ip: true")
            appendLine("tun:")
            appendLine("  enable: false")
            appendLine()
        }

        return header + keptLines.joinToString("\n").trimStart()
    }

    private fun validateLooksLikeClashYaml(text: String) {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "配置内容为空" }
        require(!trimmed.startsWith("<!DOCTYPE", ignoreCase = true) && !trimmed.startsWith("<html", ignoreCase = true)) {
            "返回内容为网页而非 Clash YAML 配置，请检查订阅链接"
        }
        val hasClashSection = trimmed.contains("proxies:") ||
            trimmed.contains("proxy-groups:") ||
            trimmed.contains("proxy-providers:") ||
            trimmed.contains("rules:")
        require(hasClashSection) {
            "未检测到 Clash Meta 配置结构（需包含 proxies / proxy-groups / rules）"
        }
    }

    private fun upsertProfile(profile: ProxyProfile) {
        val profiles = getProfiles().toMutableList()
        val idx = profiles.indexOfFirst { it.id == profile.id }
        if (idx >= 0) {
            profiles[idx] = profile
        } else {
            profiles.add(profile)
        }
        saveProfiles(profiles)
    }

    companion object {
        private const val TAG = "ConfigRepository"
        private const val MAX_SUB_BYTES = 10L * 1024L * 1024L
        private const val KEY_SETTINGS = "app_settings_json"
        private const val KEY_PROFILES = "proxy_profiles_json"
        private const val KEY_GEO_ASSETS_VER = "geo_assets_version_code"
        private const val KEY_CONTROLLER_SECRET = "controller_secret_token"
        private const val KEY_LAST_GROUP_PREFIX = "last_selected_group_"
        private const val KEY_DELAY_CACHE_PREFIX = "cached_delays_"
        private const val LEGACY_BUILTIN_ID = "builtin_default"

        private val sharedSubBaseClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
