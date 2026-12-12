package com.yansheng.clash.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * 国行 Galaxy Watch 7 免 VPN 核心方案：
 * 通过一次性授予的 WRITE_SECURE_SETTINGS 权限管理全局 HTTP 代理，
 * 并内置排除列表与防假断网清理逻辑，确保不影响正常网络与本地局域网服务。
 */
object SystemProxyManager {
    private const val TAG = "SystemProxyManager"
    private const val KEY_HOST = "global_http_proxy_host"
    private const val KEY_PORT = "global_http_proxy_port"
    private const val KEY_EXCLUSION = "global_http_proxy_exclusion_list"

    // 排除本机、局域网与常见本地地址，防止局域网导入页、ADB、手表协同通信回环或异常
    private const val DEFAULT_EXCLUSION_LIST =
        "localhost,127.0.0.1,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,*.local"

    fun hasPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun enableGlobalProxy(context: Context, host: String = "127.0.0.1", port: Int = 7890): Boolean {
        if (!hasPermission(context)) {
            Log.w(TAG, "WRITE_SECURE_SETTINGS not granted")
            return false
        }
        return try {
            val cr = context.contentResolver
            Settings.Global.putString(cr, KEY_HOST, host)
            Settings.Global.putString(cr, KEY_PORT, port.toString())
            Settings.Global.putString(cr, KEY_EXCLUSION, DEFAULT_EXCLUSION_LIST)
            Settings.Global.putString(cr, Settings.Global.HTTP_PROXY, "$host:$port")
            Log.i(TAG, "Global HTTP proxy enabled: $host:$port")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enable global HTTP proxy", e)
            false
        }
    }

    /**
     * 安全清除全局 HTTP 代理：
     * 写回 http_proxy = ":0" 与 port = "0"，确保 Android / Wear OS ConnectivityService
     * 立即广播直连状态，彻底清除各 App 缓存的代理地址，保证正常网络使用。
     */
    fun clearGlobalProxy(context: Context): Boolean {
        if (!hasPermission(context)) return false
        return try {
            val cr = context.contentResolver
            Settings.Global.putString(cr, KEY_HOST, "")
            Settings.Global.putString(cr, KEY_PORT, "0")
            Settings.Global.putString(cr, KEY_EXCLUSION, "")
            Settings.Global.putString(cr, Settings.Global.HTTP_PROXY, ":0")
            Log.i(TAG, "Global HTTP proxy reset to :0")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear global HTTP proxy", e)
            false
        }
    }

    fun isPointingToLocalProxy(context: Context): Boolean {
        return try {
            val current = Settings.Global.getString(
                context.contentResolver,
                Settings.Global.HTTP_PROXY
            ).orEmpty()
            val host = Settings.Global.getString(context.contentResolver, KEY_HOST).orEmpty()
            current.startsWith("127.0.0.1:") || host == "127.0.0.1"
        } catch (_: Exception) {
            false
        }
    }

    fun getCurrentProxySummary(context: Context): String {
        return try {
            val current = Settings.Global.getString(
                context.contentResolver,
                Settings.Global.HTTP_PROXY
            )
            if (current.isNullOrBlank() || current == ":0") "直连 (未设置)" else current
        } catch (_: Exception) {
            "未知"
        }
    }
}
