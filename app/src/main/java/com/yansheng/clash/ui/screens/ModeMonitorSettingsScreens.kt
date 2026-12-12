package com.yansheng.clash.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Rule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.yansheng.clash.core.SystemProxyManager
import com.yansheng.clash.ui.WatchMetaViewModel

@Composable
fun ModeScreen(
    viewModel: WatchMetaViewModel,
    onOpenRules: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val snap by viewModel.runtime.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 84.dp, start = 12.dp, end = 12.dp)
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
                ) { Text("代理分流模式") }
            }

            item {
                RadioButton(
                    selected = settings.mode == "rule",
                    onSelect = { viewModel.setProxyMode("rule") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    label = { Text("规则分流 (Rule)") },
                    secondaryLabel = { Text("按 Clash Meta 规则分流") }
                )
            }
            item {
                RadioButton(
                    selected = settings.mode == "global",
                    onSelect = { viewModel.setProxyMode("global") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    label = { Text("全局代理 (Global)") },
                    secondaryLabel = { Text("全部走选定代理节点") }
                )
            }
            item {
                RadioButton(
                    selected = settings.mode == "direct",
                    onSelect = { viewModel.setProxyMode("direct") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    label = { Text("全部直连 (Direct)") },
                    secondaryLabel = { Text("不经过代理节点") }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenRules,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Rule, contentDescription = null) },
                    label = { Text("查看分流规则") },
                    secondaryLabel = { Text("当前生效的 Meta 规则表") }
                )
            }

            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) { Text("流量接管方式") }
            }

            item {
                SwitchButton(
                    checked = settings.enableSystemProxy,
                    onCheckedChange = { viewModel.setSystemProxyEnabled(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    label = { Text("系统全局代理") },
                    secondaryLabel = {
                        Text(if (snap.hasSecureSettingsPermission) "免VPN接管系统流量" else "需先授权一次")
                    }
                )
            }

            item {
                SwitchButton(
                    checked = settings.allowLan,
                    onCheckedChange = { viewModel.setAllowLan(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    label = { Text("允许局域网连接") },
                    secondaryLabel = { Text("共享 :${settings.mixedPort} 混合端口") }
                )
            }
        }
    }
}

@Composable
fun RulesScreen(viewModel: WatchMetaViewModel) {
    val rules by viewModel.rules.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    LaunchedEffect(Unit) {
        viewModel.loadRules()
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 84.dp, start = 12.dp, end = 12.dp)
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
                ) { Text("分流规则 (${rules.size})") }
            }

            if (rules.isEmpty()) {
                item {
                    Text(
                        text = "请先开启代理以加载当前分流规则",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(rules.take(80)) { rule ->
                    Card(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = rule.payload.ifBlank { rule.type },
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                            Text(
                                text = "${rule.type} → ${rule.proxy}",
                                style = MaterialTheme.typography.bodyExtraSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MonitorScreen(viewModel: WatchMetaViewModel) {
    val snap by viewModel.runtime.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 96.dp, start = 12.dp, end = 12.dp),
        edgeButton = {
            EdgeButton(onClick = { viewModel.reloadProxy() }) {
                Text("重载内核")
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
                ) { Text("运行状态与日志") }
            }

            item {
                Card(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val memMb = snap.traffic.memoryBytes / (1024 * 1024)
                        Text(
                            text = "内核: ${snap.coreVersion.ifBlank { "mihomo (未启动)" }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "内存: ${memMb}MB / 上限 ${settings.memLimitMb}MB",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "活跃连接: ${snap.traffic.activeConnections} · 端口 :${settings.mixedPort}",
                            style = MaterialTheme.typography.bodyExtraSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) { Text("最近内核日志") }
            }

            if (snap.logs.isEmpty()) {
                item {
                    Text(
                        text = "暂无日志输出",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(snap.logs.takeLast(30).reversed()) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = if (line.contains("ERROR", true) || line.contains("fatal", true)) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    viewModel: WatchMetaViewModel,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val snap by viewModel.runtime.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val currentSysProxy = SystemProxyManager.getCurrentProxySummary(context)

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 84.dp, start = 12.dp, end = 12.dp)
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
                ) { Text("国行免 VPN 授权") }
            }

            item {
                val cmdText = "adb shell pm grant com.yansheng.clash android.permission.WRITE_SECURE_SETTINGS"
                Card(
                    onClick = {
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("adb_grant", cmdText))
                        android.widget.Toast.makeText(context, "已复制授权命令", android.widget.Toast.LENGTH_SHORT).show()
                        viewModel.refreshLocalState()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (snap.hasSecureSettingsPermission) "✓ 全局代理权限已就绪" else "⚠ 需执行一次 ADB 授权",
                            color = if (snap.hasSecureSettingsPermission) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = cmdText,
                            style = MaterialTheme.typography.bodyExtraSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "点击卡片复制命令 · 当前: $currentSysProxy",
                            style = MaterialTheme.typography.bodyExtraSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) { Text("安全与性能") }
            }

            item {
                FilledTonalButton(
                    onClick = { viewModel.emergencyClearSystemProxy() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.CleaningServices, contentDescription = null) },
                    label = { Text("一键恢复直连") },
                    secondaryLabel = { Text("立即清空系统残留代理") }
                )
            }

            item {
                FilledTonalButton(
                    onClick = {
                        val next = when (settings.memLimitMb) {
                            32 -> 48
                            48 -> 64
                            else -> 32
                        }
                        viewModel.setMemLimitMb(next)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Memory, contentDescription = null) },
                    label = { Text("内核内存上限: ${settings.memLimitMb}MB") },
                    secondaryLabel = { Text("点击切换 32 / 48 / 64MB") }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenAbout,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                    label = { Text("关于与免责声明") },
                    secondaryLabel = { Text("版本信息与隐私条款") }
                )
            }
        }
    }
}
