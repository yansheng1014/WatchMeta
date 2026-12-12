package com.yansheng.clash.ui.screens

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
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
    val listState = rememberTransformingLazyColumnState()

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
        edgeButton = {
            EdgeButton(
                onClick = { if (!isBusy) viewModel.toggleProxy() },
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
    ) {
        TransformingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 28.dp, bottom = 58.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 状态与实时速率卡片
            item {
                Card(
                    onClick = onOpenMonitor,
                    modifier = Modifier.fillMaxWidth()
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        if (isRunning) {
                            val up = ProxyForegroundService.formatSpeed(snap.traffic.upBytesPerSec)
                            val down = ProxyForegroundService.formatSpeed(snap.traffic.downBytesPerSec)
                            Text(
                                text = "↑ $up/s   ↓ $down/s",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = if (snap.systemProxyActive) "系统全局代理已接管" else "仅本地端口 :7890",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyExtraSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = snap.statusMessage,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyExtraSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 节点与测速入口
            item {
                val delayLabel = if (snap.currentNodeDelayMs > 0) "${snap.currentNodeDelayMs}ms" else "点击选择"
                FilledTonalButton(
                    onClick = onOpenProxies,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Public, contentDescription = null) },
                    label = {
                        Text(
                            text = if (isRunning) snap.currentNode else "代理节点",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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

            // 配置与订阅导入入口
            item {
                FilledTonalButton(
                    onClick = onOpenProfiles,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                    label = { Text("配置与订阅") },
                    secondaryLabel = {
                        Text(
                            text = snap.activeProfileName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }

            // 分流模式与代理接管策略
            item {
                FilledTonalButton(
                    onClick = onOpenMode,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    label = { Text("模式与接管") },
                    secondaryLabel = {
                        Text(if (snap.hasSecureSettingsPermission) "全局代理已授权" else "需一次性授权")
                    }
                )
            }

            // 实时监控与内核日志
            item {
                FilledTonalButton(
                    onClick = onOpenMonitor,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.MonitorHeart, contentDescription = null) },
                    label = { Text("状态与日志") },
                    secondaryLabel = {
                        val mb = snap.traffic.memoryBytes / (1024 * 1024)
                        Text("内存 ${mb}MB · 连接 ${snap.traffic.activeConnections}")
                    }
                )
            }

            // 权限向导与手表性能设置
            item {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("设置与防断网") }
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
