package com.yansheng.clash.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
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
 * Wear OS Material 卡片风格原生磁贴：
 * - 顶部：WatchMeta 品牌标题
 * - 中部：Wear Material SurfaceContainer 圆角状态卡片（运行态徽章 + 当前节点 + 实时延迟 + 分流模式，点击直达主应用）
 * - 底部：双操作胶囊栏（一键开启/断开 + 打开应用）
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
            ProxyState.RUNNING -> "● 代理运行中"
            ProxyState.STARTING -> "● 正在启动..."
            ProxyState.STOPPING -> "○ 正在断开..."
            ProxyState.ERROR -> "✕ 异常已直连"
            ProxyState.STOPPED -> "○ 已停止 · 直连"
        }
        val statusColor = when (snap.state) {
            ProxyState.RUNNING -> 0xFF5BE49B.toInt()
            ProxyState.STARTING -> 0xFF7CD6FF.toInt()
            ProxyState.ERROR -> 0xFFFFB4AB.toInt()
            else -> 0xFF94A3B8.toInt()
        }

        val modeLabel = when (snap.mode.lowercase()) {
            "global" -> "全局"
            "direct" -> "直连"
            else -> "规则"
        }
        val delayStr = if (snap.currentNodeDelayMs > 0) "${snap.currentNodeDelayMs}ms" else "--"
        val nodeLine = if (isRunning) snap.currentNode else snap.activeProfileName
        val metaLine = if (isRunning) {
            val scopeStr = if (snap.systemProxyActive) "全局接管" else "本地端口"
            "$modeLabel · $delayStr · $scopeStr"
        } else {
            "点击开启或进入主界面"
        }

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

        // 中部 Material 圆角信息卡片
        val statusCard = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(openAppClickable)
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(0xFF19212C.toInt()))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder()
                                    .setRadius(dp(18f))
                                    .build()
                            )
                            .build()
                    )
                    .setBorder(
                        ModifiersBuilders.Border.Builder()
                            .setWidth(dp(1f))
                            .setColor(argb(if (isRunning) 0xFF28556B.toInt() else 0xFF2A3442.toInt()))
                            .build()
                    )
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(dp(12f))
                            .setEnd(dp(12f))
                            .setTop(dp(10f))
                            .setBottom(dp(10f))
                            .build()
                    )
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(
                        Text.Builder(this, statusText)
                            .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                            .setColor(argb(statusColor))
                            .setMaxLines(1)
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Spacer.Builder()
                            .setHeight(dp(3f))
                            .build()
                    )
                    .addContent(
                        Text.Builder(this, nodeLine)
                            .setTypography(Typography.TYPOGRAPHY_TITLE3)
                            .setColor(argb(0xFFF1F5F9.toInt()))
                            .setMaxLines(1)
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Spacer.Builder()
                            .setHeight(dp(2f))
                            .build()
                    )
                    .addContent(
                        Text.Builder(this, metaLine)
                            .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                            .setColor(argb(0xFF94A3B8.toInt()))
                            .setMaxLines(1)
                            .build()
                    )
                    .build()
            )
            .build()

        // 底部 Material 主操作胶囊
        val primaryChip = CompactChip.Builder(
            this,
            if (isRunning) "断开代理" else "开启代理",
            toggleClickable,
            requestParams.deviceConfiguration
        )
            .setChipColors(
                ChipColors(
                    argb(if (isRunning) 0xFF5C1D1D.toInt() else 0xFF004C6A.toInt()),
                    argb(if (isRunning) 0xFFFFDAD6.toInt() else 0xFFC4E7FF.toInt())
                )
            )
            .build()

        val layout = PrimaryLayout.Builder(requestParams.deviceConfiguration)
            .setPrimaryLabelTextContent(
                Text.Builder(this, "WatchMeta")
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(0xFF7CD6FF.toInt()))
                    .build()
            )
            .setContent(statusCard)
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
            .setFreshnessIntervalMillis(30_000L)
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
        private const val RESOURCES_VERSION = "2"
        private const val CLICK_ID_TOGGLE = "toggle_proxy"
        private const val CLICK_ID_OPEN_APP = "open_app"
    }
}
