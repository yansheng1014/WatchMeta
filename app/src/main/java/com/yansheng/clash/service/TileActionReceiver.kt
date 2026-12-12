package com.yansheng.clash.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yansheng.clash.core.WatchMetaStateHolder
import com.yansheng.clash.data.ProxyState

class TileActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            ACTION_TOGGLE_PROXY -> {
                val state = WatchMetaStateHolder.snapshot.value.state
                if (state == ProxyState.RUNNING || state == ProxyState.STARTING) {
                    ProxyForegroundService.stopProxy(context)
                } else {
                    ProxyForegroundService.startProxy(context)
                }
            }
            ACTION_STOP_PROXY -> {
                ProxyForegroundService.stopProxy(context)
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_PROXY = "com.yansheng.clash.action.TOGGLE_PROXY"
        const val ACTION_STOP_PROXY = "com.yansheng.clash.action.STOP_PROXY"
    }
}
