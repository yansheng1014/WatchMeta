package com.yansheng.clash.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.yansheng.clash.core.SystemProxyManager

/**
 * 开机与关机防假断网守护（仅响应系统白名单广播）：
 * 如果手表曾因电量耗尽或系统重启导致代理进程中止，开机或关机瞬间立即写回 :0 清空残留代理，
 * 100% 保障正常网络使用不受影响。
 */
class BootCleanupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_SHUTDOWN
        ) {
            return
        }
        Log.i("BootCleanupReceiver", "Received $action, checking stale local proxy...")
        if (SystemProxyManager.isPointingToLocalProxy(context)) {
            SystemProxyManager.clearGlobalProxy(context)
            Log.i("BootCleanupReceiver", "Reset stale local HTTP proxy to :0")
        }
    }
}
