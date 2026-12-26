package com.yansheng.clash.ui.screens

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.yansheng.clash.data.ProxyState
import com.yansheng.clash.service.ProxyForegroundService
import com.yansheng.clash.ui.WatchMetaViewModel

@Composable
fun HomeScreen(
    viewModel: WatchMetaViewModel,
    onOpenProxies: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenMode: () -> Unit,
    onOpenMonitor: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val snap by viewModel.runtime.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val haptic = LocalHapticFeedback.current

    val isRunning = snap.state == ProxyState.RUNNING
    val isBusy = snap.state == ProxyState.STARTING || snap.state == ProxyState.STOPPING

    val statusDotColor = when (snap.state) {
        ProxyState.RUNNING -> MaterialTheme.colorScheme.secondary
        ProxyState.STARTING -> MaterialTheme.colorScheme.primary
        ProxyState.ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 96.dp, start = 12.dp, end = 12.dp),
        edgeButton = {
            EdgeButton(
                enabled = !isBusy,
                onClick = {
                    if (!isBusy) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.toggleProxy()
                    }
                },
                colors = if (isRunning) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = when (snap.state) {
                            ProxyState.RUNNING -> "断开代理"
                            ProxyState.STARTING -> "启动中..."
                            ProxyState.STOPPING -> "断开中..."
                            else -> "开启代理"
                        }
                    )
                }
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "status_card") {
                Card(
                    onClick = onOpenMonitor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = when (snap.state) {
                                ProxyState.RUNNING -> "● 代理运行中"
                                ProxyState.STARTING -> "● 正在启动..."
                                ProxyState.STOPPING -> "○ 正在断开..."
                                ProxyState.ERROR -> "✕ 启动异常"
                                ProxyState.STOPPED -> "○ 已停止 · 直连"
                            },
                            color = statusDotColor,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(3.dp))
                        if (isRunning) {
                            val up = ProxyForegroundService.formatSpeed(snap.traffic.upBytesPerSec)
                            val down = ProxyForegroundService.formatSpeed(snap.traffic.downBytesPerSec)
                            Text(
                                text = "↑ $up/s  ↓ $down/s",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = if (snap.systemProxyActive) {
                                    "系统全局代理已接管"
                                } else {
                                    "本地混合端口 :${settings.mixedPort}"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyExtraSmall,
                                maxLines = 1
                            )
                        } else {
                            Text(
                                text = snap.statusMessage,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyExtraSmall,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item {
                val delayLabel = if (snap.currentNodeDelayMs > 0) "${snap.currentNodeDelayMs}ms" else "选择与测速"
                FilledTonalButton(
                    onClick = onOpenProxies,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Public, contentDescription = null) },
                    label = {
                        Text(
                            text = if (isRunning) snap.currentNode else "代理节点",
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "${modeLabel(snap.mode)} · $delayLabel",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenProfiles,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                    label = { Text("配置与订阅") },
                    secondaryLabel = {
                        Text(
                            text = snap.activeProfileName,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenMode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    label = { Text("模式与分流") },
                    secondaryLabel = {
                        Text(if (snap.hasSecureSettingsPermission) "全局代理已授权" else "需一次性授权")
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenMonitor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.MonitorHeart, contentDescription = null) },
                    label = { Text("状态与日志") },
                    secondaryLabel = {
                        val mb = snap.traffic.memoryBytes / (1024 * 1024)
                        Text("内存 ${mb}MB · 连接 ${snap.traffic.activeConnections}")
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("系统设置") }
                )
            }
        }
    }
}

private fun modeLabel(mode: String): String = when (mode.lowercase()) {
    "global" -> "全局模式"
    "direct" -> "直连模式"
    else -> "规则分流"
}
