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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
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
    val savedGroupName by viewModel.selectedGroupName.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val haptic = LocalHapticFeedback.current
    var showGroupPicker by remember { mutableStateOf(false) }

    val sortByDelay = settings.proxySortByDelay

    LaunchedEffect(snap.state, snap.activeProfileName) {
        if (snap.state == ProxyState.RUNNING) {
            viewModel.refreshProxiesFromCore()
        }
    }

    val groups = snap.groups
    val selectedGroupIndex = remember(groups, savedGroupName, snap.currentGroup) {
        val targetName = savedGroupName.ifBlank { snap.currentGroup }
        val idx = groups.indexOfFirst { it.name == targetName }
        if (idx >= 0) idx else 0
    }
    val activeGroup = groups.getOrNull(selectedGroupIndex)
    val displayNodes = remember(activeGroup, snap.nodes, sortByDelay) {
        val raw = activeGroup?.all.orEmpty()
        if (!sortByDelay) raw
        else raw.sortedBy { name ->
            val d = snap.nodes[name]?.delayMs ?: -1
            if (d > 0) d else Int.MAX_VALUE
        }
    }

    // 不再使用底部 EdgeButton 放置测速按钮，彻底根除进入列表首帧布局未完成时 EdgeButton 闪现的显示 Bug，
    // 并将测速与布局/排序快捷操作置于顶部触手可及的位置。
    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 52.dp, start = 10.dp, end = 10.dp)
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "header") {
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
                item(key = "stopped_hint") {
                    Text(
                        text = "请先开启代理后再查看与测速节点",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                item(key = "start_proxy_btn") {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.toggleProxy()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
                        icon = { Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null) },
                        label = { Text("开启代理") }
                    )
                }
            } else if (activeGroup == null) {
                item(key = "empty_group_hint") {
                    Text(
                        text = "当前配置无可选策略组",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                item(key = "reload_core_btn") {
                    FilledTonalButton(
                        onClick = { viewModel.reloadProxy(forceRestart = true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
                        icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        label = { Text("重载内核") }
                    )
                }
            } else {
                // 1. 顶部快捷操作栏：主测速按钮 + 标准 Wear M3 圆形 IconToggleButton（双列/排序）
                item(key = "top_action_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            enabled = !isTesting,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.testGroupDelays(activeGroup.name)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (isTesting) "测速中..." else "整组测速",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )

                        IconToggleButton(
                            checked = settings.proxyListTwoColumn,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setProxyTwoColumn(checked)
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = if (settings.proxyListTwoColumn) {
                                    Icons.Rounded.GridView
                                } else {
                                    Icons.Rounded.ViewAgenda
                                },
                                contentDescription = if (settings.proxyListTwoColumn) "切换单列" else "切换双列",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconToggleButton(
                            checked = sortByDelay,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setProxySortByDelay(checked)
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = if (sortByDelay) "恢复默认排序" else "按延迟排序",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // 2. 策略组切换（2 组直接一键切换；超过 2 组弹出原生 Wear M3 AlertDialog 快速直达）
                if (groups.size > 1) {
                    item(key = "group_switcher") {
                        FilledTonalButton(
                            onClick = {
                                if (groups.size == 2) {
                                    val nextGroup = groups[(selectedGroupIndex + 1) % groups.size]
                                    viewModel.selectGroup(nextGroup.name)
                                } else {
                                    showGroupPicker = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            icon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                            label = { Text("策略组 (${selectedGroupIndex + 1}/${groups.size})") },
                            secondaryLabel = {
                                Text(
                                    text = "${activeGroup.type} · ${activeGroup.current}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                // 3. 节点数量与排序状态副标题
                item(key = "nodes_subheader") {
                    ListSubHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec)
                    ) {
                        val sortHint = if (sortByDelay) "延迟排序" else "默认顺序"
                        Text("共 ${displayNodes.size} 个节点 · $sortHint")
                    }
                }

                // 4. 双列固定高度不堆叠布局 vs 单列标准 Wear M3 RadioButton 布局
                if (settings.proxyListTwoColumn) {
                    val rows = displayNodes.chunked(2)
                    items(
                        items = rows,
                        key = { pair -> "row_${activeGroup.name}_${pair.joinToString("|")}" }
                    ) { pair ->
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
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(56.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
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
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.Center
                                    ) {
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
                    items(
                        items = displayNodes,
                        key = { nodeName -> "node_${activeGroup.name}_$nodeName" }
                    ) { nodeName ->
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

    AlertDialog(
        visible = showGroupPicker && groups.size > 1,
        onDismissRequest = { showGroupPicker = false },
        title = {
            Text(
                text = "选择策略组",
                textAlign = TextAlign.Center
            )
        },
        edgeButton = {
            EdgeButton(onClick = { showGroupPicker = false }) {
                Text("关闭")
            }
        }
    ) {
        items(groups, key = { it.name }) { group ->
            RadioButton(
                selected = group.name == activeGroup?.name,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.selectGroup(group.name)
                    showGroupPicker = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = group.name,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        maxLines = 1
                    )
                },
                secondaryLabel = {
                    Text(
                        text = "${group.type} · ${group.current}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}
