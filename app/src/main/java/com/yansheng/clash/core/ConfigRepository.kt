package com.yansheng.clash.core

import android.content.Context
import android.net.Uri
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
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 配置与订阅仓库：
 * - 支持订阅链接拉取与更新（兼容 Clash Meta YAML 订阅）
 * - 支持本地 YAML 文件导入（SAF 文件选择器 / 局域网上传）
 * - 自动将用户配置适配为手表安全运行配置（强制关闭 tun、注入 controller 与端口、保留全部 Clash Meta 协议与规则）
 */
class ConfigRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("watchmeta_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val mihomoHomeDir: File = File(context.filesDir, "mihomo").apply { mkdirs() }
    val profilesDir: File = File(context.filesDir, "profiles").apply { mkdirs() }
    val runtimeConfigFile: File = File(mihomoHomeDir, "config.yaml")

    // 订阅拉取客户端：默认直连，避免代理未启动或残留代理导致拉取失败
    private val httpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    init {
        ensureDefaultProfile()
    }

    fun getSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
    }

    fun getProfiles(): List<ProxyProfile> {
        ensureDefaultProfile()
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ProxyProfile>>(raw) }.getOrDefault(emptyList())
    }

    private fun saveProfiles(list: List<ProxyProfile>) {
        prefs.edit().putString(KEY_PROFILES, json.encodeToString(list)).apply()
    }

    fun getActiveProfile(): ProxyProfile {
        val settings = getSettings()
        val profiles = getProfiles()
        return profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.first()
    }

    fun setActiveProfile(profileId: String) {
        val current = getSettings()
        saveSettings(current.copy(activeProfileId = profileId))
    }

    fun deleteProfile(profileId: String): Boolean {
        if (profileId == BUILTIN_PROFILE_ID) return false
        val profiles = getProfiles().toMutableList()
        val target = profiles.firstOrNull { it.id == profileId } ?: return false
        File(profilesDir, target.fileName).delete()
        profiles.removeAll { it.id == profileId }
        saveProfiles(profiles)
        if (getSettings().activeProfileId == profileId) {
            setActiveProfile(BUILTIN_PROFILE_ID)
        }
        return true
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
                .header("User-Agent", "clash-verge/v2.0.0 mihomo/1.19")
                .build()

            val bodyText = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("订阅拉取失败: HTTP ${resp.code}")
                }
                resp.body?.string().orEmpty()
            }

            validateLooksLikeClashYaml(bodyText)

            val id = existingId ?: ("sub_" + UUID.randomUUID().toString().take(8))
            val fileName = "$id.yaml"
            File(profilesDir, fileName).writeText(bodyText)

            val finalName = name.trim().ifBlank { "订阅 ${id.takeLast(4)}" }
            val profile = ProxyProfile(
                id = id,
                name = finalName,
                sourceType = ProfileSourceType.SUBSCRIPTION,
                subscriptionUrl = trimmedUrl,
                fileName = fileName,
                updatedAt = System.currentTimeMillis()
            )
            upsertProfile(profile)
            setActiveProfile(profile.id)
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

    suspend fun importFromYamlContent(name: String, yamlContent: String): Result<ProxyProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateLooksLikeClashYaml(yamlContent)
                val id = "file_" + UUID.randomUUID().toString().take(8)
                val fileName = "$id.yaml"
                File(profilesDir, fileName).writeText(yamlContent)

                val finalName = name.trim().ifBlank { "导入配置 ${id.takeLast(4)}" }
                val profile = ProxyProfile(
                    id = id,
                    name = finalName,
                    sourceType = ProfileSourceType.LOCAL_FILE,
                    subscriptionUrl = null,
                    fileName = fileName,
                    updatedAt = System.currentTimeMillis()
                )
                upsertProfile(profile)
                setActiveProfile(profile.id)
                profile
            }
        }

    suspend fun importFromUri(uri: Uri, fallbackName: String = "本地导入"): Result<ProxyProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()
                    ?.use { it.readText() }
                    ?: throw IllegalStateException("无法读取所选文件")
                importFromYamlContent(fallbackName, content).getOrThrow()
            }
        }

    /**
     * 生成最终交给 libmihomo.so 运行的 config.yaml：
     * 保留用户的全部 proxies / proxy-groups / proxy-providers / rule-providers / rules，
     * 仅覆写手表运行必需的顶层安全参数（强制关闭 tun、锁定本地控制端口、关闭重型 geodata）。
     */
    fun prepareRuntimeConfig(profile: ProxyProfile = getActiveProfile(), settings: AppSettings = getSettings()): File {
        val rawFile = File(profilesDir, profile.fileName)
        val rawYaml = if (rawFile.exists()) rawFile.readText() else DEFAULT_CONFIG_YAML
        val patched = patchYamlForWatch(rawYaml, settings)
        runtimeConfigFile.writeText(patched)
        return runtimeConfigFile
    }

    private fun patchYamlForWatch(rawYaml: String, settings: AppSettings): String {
        val managedTopKeys = setOf(
            "port", "socks-port", "redir-port", "tproxy-port", "mixed-port",
            "allow-lan", "bind-address", "mode", "log-level", "ipv6",
            "external-controller", "secret", "unified-delay", "tcp-concurrent",
            "geodata-mode", "tun"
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
                // 跳过被托管的顶层块（如桌面端配置里的 tun: 子缩进块）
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
            appendLine("external-controller: 127.0.0.1:${settings.controllerPort}")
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
            "未检测到 Clash Meta 配置结构（需要包含 proxies / proxy-groups / rules 等字段）"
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

    private fun ensureDefaultProfile() {
        val defaultFile = File(profilesDir, "$BUILTIN_PROFILE_ID.yaml")
        if (!defaultFile.exists()) {
            defaultFile.writeText(DEFAULT_CONFIG_YAML)
        }
        val raw = prefs.getString(KEY_PROFILES, null)
        if (raw.isNullOrBlank()) {
            val builtin = ProxyProfile(
                id = BUILTIN_PROFILE_ID,
                name = "内置直连模板",
                sourceType = ProfileSourceType.BUILTIN,
                fileName = "$BUILTIN_PROFILE_ID.yaml"
            )
            saveProfiles(listOf(builtin))
        }
    }

    companion object {
        private const val KEY_SETTINGS = "app_settings_json"
        private const val KEY_PROFILES = "proxy_profiles_json"
        const val BUILTIN_PROFILE_ID = "builtin_default"

        private val DEFAULT_CONFIG_YAML = """
            proxies: []
            proxy-groups:
              - name: Proxy
                type: select
                proxies:
                  - DIRECT
            rules:
              - MATCH,Proxy
        """.trimIndent()
    }
}
