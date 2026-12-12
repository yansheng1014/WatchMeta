package com.yansheng.clash.ui.screens

import android.app.RemoteInput
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.yansheng.clash.core.ConfigRepository
import com.yansheng.clash.data.ProfileSourceType
import com.yansheng.clash.ui.WatchMetaViewModel

@Composable
fun ProfilesScreen(viewModel: WatchMetaViewModel) {
    val profiles by viewModel.profiles.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val lanUrl by viewModel.lanImportUrl.collectAsState()
    val qrBitmap by viewModel.lanQrBitmap.collectAsState()
    val listState = rememberTransformingLazyColumnState()

    // 退出配置页自动关闭局域网 HTTP 接收服务，省电又安全
    DisposableEffect(Unit) {
        onDispose { viewModel.stopLanImportServer() }
    }

    // 1. 手表本地文件选择器（导入 .yaml / .yml / .txt）
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLocalFileUri(uri)
        }
    }

    // 2. Wear OS 原生文本/语音输入（手表直接输入或从手机协同粘贴订阅链接）
    val urlInputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val input = result.data?.let { RemoteInput.getResultsFromIntent(it) }
            ?.getCharSequence("sub_url")?.toString().orEmpty()
        if (input.isNotBlank()) {
            viewModel.importSubscriptionUrl(name = "订阅配置", url = input)
        }
    }

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = {
                    if (lanUrl == null) {
                        viewModel.startLanImportServer()
                    } else {
                        viewModel.stopLanImportServer()
                    }
                }
            ) {
                Text(if (lanUrl == null) "扫码传配置" else "关闭传配置")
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
                ListHeader { Text("配置与订阅") }
            }

            // 局域网扫码导入卡片（支持订阅链接 + YAML文件上传）
            if (lanUrl != null) {
                item {
                    Card(
                        onClick = {},
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "手机扫码传订阅 / YAML",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(6.dp))
                            qrBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "局域网导入二维码",
                                    modifier = Modifier.size(116.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = lanUrl.orEmpty(),
                                style = MaterialTheme.typography.bodyExtraSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // 快捷导入方式入口
            item {
                FilledTonalButton(
                    onClick = {
                        val intent = Intent("android.support.wearable.input.action.REMOTE_INPUT").apply {
                            putExtra(
                                "android.support.wearable.input.extra.REMOTE_INPUTS",
                                arrayOf(
                                    RemoteInput.Builder("sub_url")
                                        .setLabel("输入 Clash Meta 订阅链接")
                                        .build()
                                )
                            )
                        }
                        runCatching { urlInputLauncher.launch(intent) }
                            .onFailure { viewModel.startLanImportServer() }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    label = { Text("输入订阅链接") },
                    secondaryLabel = { Text("手表直接粘贴/输入 URL") }
                )
            }

            item {
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            filePickerLauncher.launch(arrayOf("*/*"))
                        }.onFailure {
                            viewModel.startLanImportServer()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.FileUpload, contentDescription = null) },
                    label = { Text("导入本地 YAML 文件") },
                    secondaryLabel = { Text("选择手表存储中的配置") }
                )
            }

            if (lanUrl == null) {
                item {
                    FilledTonalButton(
                        onClick = { viewModel.startLanImportServer() },
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
                        label = { Text("局域网扫码导入") },
                        secondaryLabel = { Text("手机传链接或上传文件") }
                    )
                }
            }

            item {
                ListHeader { Text("已保存配置 (${profiles.size})") }
            }

            items(profiles, key = { it.id }) { profile ->
                val isSelected = profile.id == settings.activeProfileId
                val sourceLabel = when (profile.sourceType) {
                    ProfileSourceType.SUBSCRIPTION -> "订阅链接"
                    ProfileSourceType.LOCAL_FILE -> "YAML 文件"
                    ProfileSourceType.BUILTIN -> "内置模板"
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RadioButton(
                        selected = isSelected,
                        onSelect = { viewModel.selectProfile(profile.id) },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                text = profile.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = { Text(sourceLabel) }
                    )
                    if (profile.sourceType == ProfileSourceType.SUBSCRIPTION) {
                        CompactButton(
                            onClick = { viewModel.updateSubscription(profile.id) },
                            icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            label = { Text("更新「${profile.name}」") }
                        )
                    }
                    if (profile.id != ConfigRepository.BUILTIN_PROFILE_ID) {
                        CompactButton(
                            onClick = { viewModel.deleteProfile(profile.id) },
                            icon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            label = { Text("删除此配置") }
                        )
                    }
                }
            }
        }
    }
}
