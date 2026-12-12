package com.yansheng.clash.service

import com.yansheng.clash.core.ConfigRepository
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLDecoder

/**
 * 内置局域网配置导入服务（端口 8088）：
 * 全程使用纯 UTF-8 JSON / 原始请求体传输（彻底规避 NanoHTTPD multipart 表单中文乱码问题），
 * 支持订阅链接拉取、本地 .yaml 文件上传与 YAML 文本粘贴。
 */
class ConfigImportServer(
    private val configRepo: ConfigRepository,
    port: Int = DEFAULT_PORT,
    private val onImported: (String) -> Unit
) : NanoHTTPD(port) {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class UrlImportReq(val name: String = "", val url: String = "")

    @Serializable
    private data class ApiResp(val ok: Boolean, val message: String)

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        return when {
            session.method == Method.GET && uri == "/" -> {
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", renderPage())
            }
            session.method == Method.POST && uri == "/api/import-url" -> {
                handleApiUrlImport(session)
            }
            session.method == Method.POST && uri == "/api/import-yaml" -> {
                handleApiYamlImport(session)
            }
            else -> {
                newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
            }
        }
    }

    private fun readRawUtf8Body(session: IHTTPSession): String {
        val contentLength = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (contentLength <= 0) return ""
        require(contentLength <= MAX_UPLOAD_BYTES) { "配置文件过大（上限 10MB）" }
        val buf = ByteArray(contentLength)
        var readTotal = 0
        val input = session.inputStream
        while (readTotal < contentLength) {
            val n = input.read(buf, readTotal, contentLength - readTotal)
            if (n <= 0) break
            readTotal += n
        }
        return String(buf, 0, readTotal, Charsets.UTF_8)
    }

    private fun jsonResp(ok: Boolean, msg: String): Response {
        val body = json.encodeToString(ApiResp.serializer(), ApiResp(ok, msg))
        return newFixedLengthResponse(
            if (ok) Response.Status.OK else Response.Status.BAD_REQUEST,
            "application/json; charset=utf-8",
            body
        )
    }

    private fun handleApiUrlImport(session: IHTTPSession): Response {
        return try {
            val raw = readRawUtf8Body(session)
            val req = json.decodeFromString<UrlImportReq>(raw)
            val result = runBlocking { configRepo.importFromSubscriptionUrl(req.name, req.url) }
            if (result.isSuccess) {
                val profile = result.getOrThrow()
                onImported("已导入订阅：${profile.name}")
                jsonResp(true, "订阅「${profile.name}」导入成功并已激活！")
            } else {
                jsonResp(false, result.exceptionOrNull()?.message ?: "订阅导入失败")
            }
        } catch (e: Exception) {
            jsonResp(false, "解析失败: ${e.message}")
        }
    }

    private fun handleApiYamlImport(session: IHTTPSession): Response {
        return try {
            val encodedName = session.headers["x-profile-name"].orEmpty()
            val name = runCatching { URLDecoder.decode(encodedName, "UTF-8") }.getOrDefault(encodedName)
            val yamlContent = readRawUtf8Body(session)
            val result = runBlocking { configRepo.importFromYamlContent(name, yamlContent) }
            if (result.isSuccess) {
                val profile = result.getOrThrow()
                onImported("已导入配置：${profile.name}")
                jsonResp(true, "配置「${profile.name}」导入成功并已激活！")
            } else {
                jsonResp(false, result.exceptionOrNull()?.message ?: "YAML 导入失败")
            }
        } catch (e: Exception) {
            jsonResp(false, "上传失败: ${e.message}")
        }
    }

    private fun renderPage(): String = """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
          <meta charset="UTF-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <title>WatchMeta 配置导入</title>
          <style>
            * { box-sizing: border-box; }
            body { font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", sans-serif; background:#0b0f14; color:#eef2f6; margin:0; padding:18px; }
            .wrap { max-width:520px; margin:0 auto; }
            h2 { margin:0 0 4px; color:#7cd6ff; font-size:21px; }
            p.sub { margin:0 0 16px; color:#8b949e; font-size:13px; }
            #msg { display:none; padding:12px 14px; border-radius:12px; margin-bottom:14px; font-size:14px; line-height:1.4; }
            #msg.ok { display:block; background:#123826; color:#8cf2c2; border:1px solid #1f5c3e; }
            #msg.err { display:block; background:#471a1a; color:#ffb4ab; border:1px solid #752929; }
            .card { background:#151b23; border:1px solid #283240; border-radius:16px; padding:16px; margin-bottom:14px; }
            .card h3 { margin:0 0 12px; font-size:15px; color:#fff; }
            label { display:block; font-size:12px; color:#9da7b3; margin-bottom:6px; }
            input[type=text], input[type=url], textarea { width:100%; padding:10px 12px; border-radius:10px; border:1px solid #303b4a; background:#0b0f14; color:#fff; font-size:14px; margin-bottom:12px; }
            input[type=file] { width:100%; color:#c9d1d9; margin-bottom:12px; font-size:13px; }
            button { width:100%; padding:12px; border:none; border-radius:12px; background:#7cd6ff; color:#002638; font-weight:700; font-size:14px; cursor:pointer; }
            button:disabled { opacity:0.5; }
          </style>
        </head>
        <body>
          <div class="wrap">
            <h2>WatchMeta 配置导入</h2>
            <p class="sub">Galaxy Watch 7 · UTF-8 无损传输，支持 Clash Meta 订阅链接与 YAML</p>
            <div id="msg"></div>

            <div class="card">
              <h3>1. 订阅链接导入</h3>
              <label>配置名称（支持中文）</label>
              <input id="subName" type="text" placeholder="例如：主力机场" />
              <label>Clash Meta 订阅链接</label>
              <input id="subUrl" type="url" placeholder="https://example.com/sub?target=clash" />
              <button id="btnSub" onclick="importUrl()">拉取并导入订阅</button>
            </div>

            <div class="card">
              <h3>2. YAML 文件 / 文本导入</h3>
              <label>配置名称（留空自动取文件名）</label>
              <input id="fileName" type="text" placeholder="例如：自建节点" />
              <label>选择本地 .yaml / .yml 文件</label>
              <input id="fileInput" type="file" accept=".yaml,.yml,.txt" />
              <label>或直接粘贴 Clash Meta YAML 文本</label>
              <textarea id="yamlText" rows="5" placeholder="proxies:&#10;  - name: ..."></textarea>
              <button id="btnFile" onclick="importYaml()">上传并导入配置</button>
            </div>
          </div>

          <script>
            function showMsg(ok, text) {
              const el = document.getElementById('msg');
              el.className = ok ? 'ok' : 'err';
              el.textContent = (ok ? '✅ ' : '❌ ') + text;
              window.scrollTo({ top: 0, behavior: 'smooth' });
            }

            async function importUrl() {
              const name = document.getElementById('subName').value.trim();
              const url = document.getElementById('subUrl').value.trim();
              if (!url) return showMsg(false, '请输入订阅链接');
              const btn = document.getElementById('btnSub');
              btn.disabled = true; btn.textContent = '正在拉取...';
              try {
                const res = await fetch('/api/import-url', {
                  method: 'POST',
                  headers: { 'Content-Type': 'application/json; charset=utf-8' },
                  body: JSON.stringify({ name, url })
                });
                const data = await res.json();
                showMsg(data.ok, data.message);
              } catch (e) {
                showMsg(false, '网络请求失败: ' + e.message);
              } finally {
                btn.disabled = false; btn.textContent = '拉取并导入订阅';
              }
            }

            async function importYaml() {
              const fileInput = document.getElementById('fileInput');
              let name = document.getElementById('fileName').value.trim();
              let content = document.getElementById('yamlText').value;
              if (fileInput.files && fileInput.files.length > 0) {
                const f = fileInput.files[0];
                if (!name) name = f.name.replace(/\.(yaml|yml|txt)$/i, '');
                content = await f.text();
              }
              if (!content || !content.trim()) return showMsg(false, '请选择 YAML 文件或粘贴配置文本');
              const btn = document.getElementById('btnFile');
              btn.disabled = true; btn.textContent = '正在上传...';
              try {
                const res = await fetch('/api/import-yaml', {
                  method: 'POST',
                  headers: {
                    'Content-Type': 'text/plain; charset=utf-8',
                    'X-Profile-Name': encodeURIComponent(name)
                  },
                  body: content
                });
                const data = await res.json();
                showMsg(data.ok, data.message);
              } catch (e) {
                showMsg(false, '上传失败: ' + e.message);
              } finally {
                btn.disabled = false; btn.textContent = '上传并导入配置';
              }
            }
          </script>
        </body>
        </html>
    """.trimIndent()

    companion object {
        const val DEFAULT_PORT = 8088
        private const val MAX_UPLOAD_BYTES = 10 * 1024 * 1024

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
