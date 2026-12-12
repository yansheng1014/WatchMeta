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
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.yansheng.clash.data.ProxyState
import com.yansheng.clash.ui.WatchMetaViewModel

@Composable
fun ProxiesScreen(viewModel: WatchMetaViewModel) {
    val snap by viewModel.runtime.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val isTesting by viewModel.isTestingDelay.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val haptic = LocalHapticFeedback.current

    var selectedGroupIndex by remember { mutableIntStateOf(0) }
    var sortByDelay by remember { mutableStateOf(false) }

    val groups = snap.groups
    val activeGroup = groups.getOrNull(selectedGroupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0)))
    val displayNodes = remember(activeGroup, snap.nodes, sortByDelay) {
        val raw = activeGroup?.all.orEmpty()
        if (!sortByDelay) raw
        else raw.sortedBy { name ->
            val d = snap.nodes[name]?.delayMs ?: -1
            if (d > 0) d else Int.MAX_VALUE
        }
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 42.dp, bottom = 68.dp, start = 10.dp, end = 10.dp),
        edgeButton = {
            if (activeGroup != null) {
                EdgeButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.testGroupDelays(activeGroup.name)
                    },
                    enabled = !isTesting
                ) {
                    Text(if (isTesting) "测速中..." else "整组测速")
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
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        text = activeGroup?.name ?: "代理节点",
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        maxLines = 1
                    )
                }
            }

            if (snap.state != ProxyState.RUNNING) {
                item {
                    Text(
                        text = "请先开启代理后再查看与测速节点",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else if (activeGroup == null) {
                item {
                    Text(
                        text = "当前配置无可选策略组",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                // 策略组切换
                if (groups.size > 1) {
                    item {
                        FilledTonalButton(
                            onClick = { selectedGroupIndex = (selectedGroupIndex + 1) % groups.size },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            icon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                            label = { Text("切换组 (${selectedGroupIndex + 1}/${groups.size})") },
                            secondaryLabel = { Text("${activeGroup.type} · ${activeGroup.all.size} 节点") }
                        )
                    }
                }

                // 布局切换（单列 / 双列）与按延迟排序工具条
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        CompactButton(
                            onClick = { viewModel.setProxyTwoColumn(!settings.proxyListTwoColumn) },
                            icon = {
                                Icon(
                                    imageVector = if (settings.proxyListTwoColumn) {
                                        Icons.Rounded.ViewAgenda
                                    } else {
                                        Icons.Rounded.GridView
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (settings.proxyListTwoColumn) "单列" else "双列") }
                        )
                        CompactButton(
                            onClick = { sortByDelay = !sortByDelay },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Sort,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (sortByDelay) "默认序" else "延迟序") }
                        )
                    }
                }

                // 双列卡片布局 vs 单列原生 RadioButton 布局
                if (settings.proxyListTwoColumn) {
                    val rows = displayNodes.chunked(2)
                    items(rows) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pair.forEach { nodeName ->
                                val node = snap.nodes[nodeName]
                                val isSelected = activeGroup.current == nodeName
                                val delayMs = node?.delayMs ?: -1
                                val delayLabel = when {
                                    delayMs > 0 -> "${delayMs}ms"
                                    delayMs == 0 -> "超时"
                                    else -> node?.type.orEmpty().ifBlank { "--" }
                                }
                                val delayColor = when {
                                    delayMs in 1..150 -> MaterialTheme.colorScheme.secondary
                                    delayMs in 151..400 -> MaterialTheme.colorScheme.tertiary
                                    delayMs > 400 || delayMs == 0 -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }

                                Card(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.selectProxyNode(activeGroup.name, nodeName)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    colors = if (isSelected) {
                                        CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    } else {
                                        CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                                        )
                                    }
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = nodeName,
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = delayLabel,
                                            color = delayColor,
                                            style = MaterialTheme.typography.bodyExtraSmall,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(displayNodes) { nodeName ->
                        val node = snap.nodes[nodeName]
                        val delayMs = node?.delayMs ?: -1
                        val proto = node?.type.orEmpty()
                        val delayText = when {
                            delayMs > 0 -> "${proto.ifBlank { "节点" }} · ${delayMs}ms"
                            delayMs == 0 -> "${proto.ifBlank { "节点" }} · 超时"
                            else -> proto.ifBlank { "未测速" }
                        }
                        val delayColor = when {
                            delayMs in 1..150 -> MaterialTheme.colorScheme.secondary
                            delayMs in 151..400 -> MaterialTheme.colorScheme.tertiary
                            delayMs > 400 || delayMs == 0 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        RadioButton(
                            selected = activeGroup.current == nodeName,
                            onSelect = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.selectProxyNode(activeGroup.name, nodeName)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            label = {
                                Text(
                                    text = nodeName,
                                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                    maxLines = 1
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
}
