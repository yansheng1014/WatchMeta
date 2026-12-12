package com.yansheng.clash.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.yansheng.clash.data.ProxyState
import com.yansheng.clash.ui.WatchMetaViewModel

@Composable
fun ProxiesScreen(viewModel: WatchMetaViewModel) {
    val snap by viewModel.runtime.collectAsState()
    val isTesting by viewModel.isTestingDelay.collectAsState()
    val listState = rememberTransformingLazyColumnState()

    var selectedGroupIndex by remember { mutableIntStateOf(0) }
    val groups = snap.groups
    val activeGroup = groups.getOrNull(selectedGroupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0)))

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            if (activeGroup != null) {
                EdgeButton(
                    onClick = { viewModel.testGroupDelays(activeGroup.name) },
                    enabled = !isTesting
                ) {
                    Text(if (isTesting) "测速中..." else "全部测速")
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
            item {
                ListHeader {
                    Text(activeGroup?.name ?: "代理节点")
                }
            }

            if (snap.state != ProxyState.RUNNING) {
                item {
                    Text(
                        text = "请先在主界面开启代理后再选择节点",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else if (activeGroup == null) {
                item {
                    Text(
                        text = "当前配置无可选策略组",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                if (groups.size > 1) {
                    item {
                        CompactButton(
                            onClick = { selectedGroupIndex = (selectedGroupIndex + 1) % groups.size },
                            icon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                            label = { Text("切换组 (${selectedGroupIndex + 1}/${groups.size})") }
                        )
                    }
                }

                items(activeGroup.all) { nodeName ->
                    val node = snap.nodes[nodeName]
                    val delayMs = node?.delayMs ?: -1
                    val delayText = when {
                        delayMs > 0 -> "${delayMs} ms"
                        delayMs == 0 -> "超时"
                        else -> node?.type.orEmpty().ifBlank { "未测速" }
                    }
                    val delayColor = when {
                        delayMs in 1..120 -> MaterialTheme.colorScheme.secondary
                        delayMs in 121..350 -> MaterialTheme.colorScheme.tertiary
                        delayMs > 350 || delayMs == 0 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    RadioButton(
                        selected = activeGroup.current == nodeName,
                        onSelect = { viewModel.selectProxyNode(activeGroup.name, nodeName) },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                text = nodeName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = delayText,
                                color = delayColor,
                                maxLines = 1
                            )
                        }
                    )
                }
            }
        }
    }
}
