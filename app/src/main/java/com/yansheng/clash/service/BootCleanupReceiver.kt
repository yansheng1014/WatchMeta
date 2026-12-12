package com.yansheng.clash.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.yansheng.clash.core.SystemProxyManager

/**
 * 开机与关机防假断网守护：
 * 如果手表曾因电量耗尽或系统重启导致代理进程中止，开机或关机瞬间立即清空残留的 127.0.0.1 系统代理，
 * 100% 保障正常网络使用不受影响。
 */
class BootCleanupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.i("BootCleanupReceiver", "Received $action, checking stale local proxy...")
        if (SystemProxyManager.isPointingToLocalProxy(context)) {
            SystemProxyManager.clearGlobalProxy(context)
            Log.i("BootCleanupReceiver", "Cleared stale local HTTP proxy cleanly")
        }
    }
}
