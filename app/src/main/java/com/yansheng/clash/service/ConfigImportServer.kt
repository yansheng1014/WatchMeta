package com.yansheng.clash.service

import com.yansheng.clash.core.ConfigRepository
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 内置局域网配置导入服务（默认端口 8088）：
 * 手机浏览器扫码打开手表局域网地址，即可：
 * 1. 粘贴 Clash Meta 订阅链接一键拉取导入
 * 2. 上传本地 .yaml / .yml 配置文件导入
 * 3. 直接粘贴 YAML 文本导入
 */
class ConfigImportServer(
    private val configRepo: ConfigRepository,
    port: Int = DEFAULT_PORT,
    private val onImported: (String) -> Unit
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        return when {
            session.method == Method.GET && uri == "/" -> {
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", renderPage())
            }
            session.method == Method.POST && uri == "/import-url" -> {
                handleUrlImport(session)
            }
            session.method == Method.POST && uri == "/import-file" -> {
                handleFileImport(session)
            }
            else -> {
                newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
            }
        }
    }

    private fun handleUrlImport(session: IHTTPSession): Response {
        val body = mutableMapOf<String, String>()
        return try {
            session.parseBody(body)
            val name = session.parameters["name"]?.firstOrNull().orEmpty()
            val url = session.parameters["url"]?.firstOrNull().orEmpty()
            val result = runBlocking { configRepo.importFromSubscriptionUrl(name, url) }
            if (result.isSuccess) {
                val profile = result.getOrThrow()
                onImported("已导入订阅：${profile.name}")
                newFixedLengthResponse(
                    Response.Status.OK,
                    "text/html; charset=utf-8",
                    renderPage(message = "✅ 订阅「${profile.name}」导入成功并已设为当前配置！", isError = false)
                )
            } else {
                val err = result.exceptionOrNull()?.message ?: "导入失败"
                newFixedLengthResponse(
                    Response.Status.OK,
                    "text/html; charset=utf-8",
                    renderPage(message = "❌ $err", isError = true)
                )
            }
        } catch (e: Exception) {
            newFixedLengthResponse(
                Response.Status.OK,
                "text/html; charset=utf-8",
                renderPage(message = "❌ 请求解析失败: ${e.message}", isError = true)
            )
        }
    }

    private fun handleFileImport(session: IHTTPSession): Response {
        val files = mutableMapOf<String, String>()
        return try {
            session.parseBody(files)
            val name = session.parameters["name"]?.firstOrNull().orEmpty()
            val pastedYaml = session.parameters["yaml_text"]?.firstOrNull().orEmpty()
            val uploadedTempPath = files["yaml_file"]

            val yamlContent = when {
                !uploadedTempPath.isNullOrBlank() && File(uploadedTempPath).exists() && File(uploadedTempPath).length() > 0 -> {
                    File(uploadedTempPath).readText()
                }
                pastedYaml.isNotBlank() -> pastedYaml
                else -> ""
            }

            val result = runBlocking { configRepo.importFromYamlContent(name, yamlContent) }
            if (result.isSuccess) {
                val profile = result.getOrThrow()
                onImported("已导入文件：${profile.name}")
                newFixedLengthResponse(
                    Response.Status.OK,
                    "text/html; charset=utf-8",
                    renderPage(message = "✅ 配置「${profile.name}」导入成功并已设为当前配置！", isError = false)
                )
            } else {
                val err = result.exceptionOrNull()?.message ?: "文件导入失败"
                newFixedLengthResponse(
                    Response.Status.OK,
                    "text/html; charset=utf-8",
                    renderPage(message = "❌ $err", isError = true)
                )
            }
        } catch (e: Exception) {
            newFixedLengthResponse(
                Response.Status.OK,
                "text/html; charset=utf-8",
                renderPage(message = "❌ 文件上传失败: ${e.message}", isError = true)
            )
        }
    }

    private fun renderPage(message: String? = null, isError: Boolean = false): String {
        val banner = if (message != null) {
            val bg = if (isError) "#4a1d1d" else "#163a2a"
            val fg = if (isError) "#ffb4ab" else "#8cf2c2"
            """<div style="padding:12px 14px;border-radius:12px;margin-bottom:16px;background:$bg;color:$fg;font-size:14px;">$message</div>"""
        } else ""

        return """
            <!DOCTYPE html>
            <html lang="zh-CN">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>WatchMeta 配置导入</title>
              <style>
                body { font-family: -apple-system, BlinkMacSystemFont, sans-serif; background:#0d1117; color:#e6edf3; margin:0; padding:18px; }
                .wrap { max-width:520px; margin:0 auto; }
                h2 { margin:0 0 6px; color:#7cd6ff; font-size:20px; }
                p.sub { margin:0 0 18px; color:#8b949e; font-size:13px; }
                .card { background:#161b22; border:1px solid #30363d; border-radius:16px; padding:16px; margin-bottom:16px; }
                .card h3 { margin:0 0 12px; font-size:16px; color:#fff; }
                label { display:block; font-size:13px; color:#9da7b3; margin-bottom:6px; }
                input[type=text], input[type=url], textarea { width:100%; box-sizing:border-box; padding:10px 12px; border-radius:10px; border:1px solid #30363d; background:#0d1117; color:#fff; font-size:14px; margin-bottom:12px; }
                input[type=file] { width:100%; color:#c9d1d9; margin-bottom:12px; }
                button { width:100%; padding:12px; border:none; border-radius:12px; background:#38bdf8; color:#06121c; font-weight:700; font-size:15px; cursor:pointer; }
                button:active { opacity:0.85; }
              </style>
            </head>
            <body>
              <div class="wrap">
                <h2>WatchMeta 局域网导入</h2>
                <p class="sub">Galaxy Watch 7 · 支持 Clash Meta 订阅链接与 YAML 文件</p>
                $banner
                <div class="card">
                  <h3>1. 订阅链接导入</h3>
                  <form method="POST" action="/import-url">
                    <label>配置名称（可选）</label>
                    <input type="text" name="name" placeholder="例如：主力机场" />
                    <label>Clash Meta 订阅链接</label>
                    <input type="url" name="url" required placeholder="https://example.com/sub?target=clash" />
                    <button type="submit">拉取并导入订阅</button>
                  </form>
                </div>
                <div class="card">
                  <h3>2. YAML 文件 / 文本导入</h3>
                  <form method="POST" action="/import-file" enctype="multipart/form-data">
                    <label>配置名称（可选）</label>
                    <input type="text" name="name" placeholder="例如：自建节点" />
                    <label>选择本地 .yaml / .yml 文件</label>
                    <input type="file" name="yaml_file" accept=".yaml,.yml,.txt" />
                    <label>或直接粘贴 Clash Meta YAML 内容</label>
                    <textarea name="yaml_text" rows="5" placeholder="proxies:&#10;  - name: ..."></textarea>
                    <button type="submit">上传并导入配置</button>
                  </form>
                </div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    companion object {
        const val DEFAULT_PORT = 8088

        fun getLocalIpAddress(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback) continue
                    for (addr in intf.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress
                        }
                    }
                }
                null
            }.getOrNull()
        }
    }
}
