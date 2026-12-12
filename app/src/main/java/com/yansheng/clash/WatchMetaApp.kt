package com.yansheng.clash

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.yansheng.clash.core.ConfigRepository
import com.yansheng.clash.core.SystemProxyManager
import com.yansheng.clash.core.WatchMetaStateHolder

class WatchMetaApp : Application() {

    lateinit var configRepository: ConfigRepository
        private set

    override fun onCreate() {
        super.onCreate()
        configRepository = ConfigRepository(this)
        createNotificationChannel()

        // 防止上次异常强杀残留本地系统代理导致无法上网
        if (SystemProxyManager.isPointingToLocalProxy(this)) {
            SystemProxyManager.clearGlobalProxy(this)
        }

        val settings = configRepository.getSettings()
        val profile = configRepository.getActiveProfile()
        WatchMetaStateHolder.resetOnStop(
            hasPermission = SystemProxyManager.hasPermission(this),
            profileName = profile?.name ?: "未导入配置",
            mode = settings.mode
        )

        // 后台异步预解压离线规则库，绝不阻塞手表冷启动主线程
        Thread({ configRepository.ensureBundledGeoAssets() }, "geo-extract").start()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_PROXY_STATUS,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_PROXY_STATUS = "watchmeta_proxy_status"
    }
}
