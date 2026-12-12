package com.yansheng.clash.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.yansheng.clash.MainActivity
import com.yansheng.clash.core.WatchMetaStateHolder
import com.yansheng.clash.data.ProxyState
import com.yansheng.clash.service.ProxyForegroundService

/**
 * Wear OS 原生磁贴：
 * 表盘右滑即可查看代理运行状态、当前节点与延迟，并支持一键启停或点击进入主界面。
 */
class ProxyTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val clickedId = requestParams.currentState.lastClickableId
        if (clickedId == CLICK_ID_TOGGLE) {
            val current = WatchMetaStateHolder.snapshot.value.state
            if (current == ProxyState.RUNNING || current == ProxyState.STARTING) {
                ProxyForegroundService.stopProxy(applicationContext)
            } else {
                ProxyForegroundService.startProxy(applicationContext)
            }
        }

        val snap = WatchMetaStateHolder.snapshot.value
        val isRunning = snap.state == ProxyState.RUNNING || snap.state == ProxyState.STARTING
        val statusText = when (snap.state) {
            ProxyState.RUNNING -> "● 运行中"
            ProxyState.STARTING -> "● 启动中..."
            ProxyState.STOPPING -> "○ 断开中..."
            ProxyState.ERROR -> "✕ 异常已直连"
            ProxyState.STOPPED -> "○ 已停止"
        }
        val statusColor = when (snap.state) {
            ProxyState.RUNNING -> 0xFF5BE49B.toInt()
            ProxyState.STARTING -> 0xFF7CD6FF.toInt()
            ProxyState.ERROR -> 0xFFFFB4AB.toInt()
            else -> 0xFFA0AEC0.toInt()
        }

        val delayStr = if (snap.currentNodeDelayMs > 0) "${snap.currentNodeDelayMs}ms" else "--"
        val subLine = if (isRunning) "${snap.currentNode} · $delayStr" else snap.activeProfileName

        val toggleClickable = ModifiersBuilders.Clickable.Builder()
            .setId(CLICK_ID_TOGGLE)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val openAppClickable = ModifiersBuilders.Clickable.Builder()
            .setId(CLICK_ID_OPEN_APP)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .build()
                    )
                    .build()
            )
            .build()

        val centerContent = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(this, statusText)
                    .setTypography(Typography.TYPOGRAPHY_TITLE3)
                    .setColor(argb(statusColor))
                    .build()
            )
            .addContent(
                Text.Builder(this, subLine)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(0xFFE2E8F0.toInt()))
                    .setMaxLines(1)
                    .build()
            )
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(openAppClickable)
                    .build()
            )
            .build()

        val primaryChip = CompactChip.Builder(
            this,
            if (isRunning) "断开代理" else "开启代理",
            toggleClickable,
            requestParams.deviceConfiguration
        )
            .setChipColors(
                ChipColors(
                    argb(if (isRunning) 0xFF5C1D1D.toInt() else 0xFF004F6E.toInt()),
                    argb(if (isRunning) 0xFFFFDAD6.toInt() else 0xFFC5E7FF.toInt())
                )
            )
            .build()

        val layout = PrimaryLayout.Builder(requestParams.deviceConfiguration)
            .setPrimaryLabelTextContent(
                Text.Builder(this, "WatchMeta")
                    .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                    .setColor(argb(0xFF7CD6FF.toInt()))
                    .build()
            )
            .setContent(centerContent)
            .setPrimaryChipContent(primaryChip)
            .build()

        val timeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(layout).build())
                    .build()
            )
            .build()

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(60_000L)
            .setTileTimeline(timeline)
            .build()

        return Futures.immediateFuture(tile)
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> {
        return Futures.immediateFuture(
            ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build()
        )
    }

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val CLICK_ID_TOGGLE = "toggle_proxy"
        private const val CLICK_ID_OPEN_APP = "open_app"
    }
}
