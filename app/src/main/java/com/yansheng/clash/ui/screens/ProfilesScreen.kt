package com.yansheng.clash.ui.screens

import android.app.RemoteInput
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.yansheng.clash.data.ProfileSourceType
import com.yansheng.clash.data.ProxyProfile
import com.yansheng.clash.ui.WatchMetaViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatSubBytes(bytes: Long): String {
    val gb = 1024.0 * 1024.0 * 1024.0
    val mb = 1024.0 * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.1fGB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.0fMB", bytes / mb)
        bytes >= 1024L -> String.format(Locale.US, "%.0fKB", bytes / 1024.0)
        else -> "${bytes}B"
    }
}

private fun buildProfileSubtitle(profile: ProxyProfile): String {
    if (profile.sourceType == ProfileSourceType.SUBSCRIPTION) {
        val parts = mutableListOf<String>()
        val used = (profile.uploadBytes ?: 0L) + (profile.downloadBytes ?: 0L)
        val total = profile.totalBytes
        when {
            total != null && total > 0L -> parts.add("${formatSubBytes(used)}/${formatSubBytes(total)}")
            used > 0L -> parts.add("已用 ${formatSubBytes(used)}")
        }
        profile.expireTimestamp?.takeIf { it > 0L }?.let { raw ->
            val millis = if (raw > 10_000_000_000L) raw else raw * 1000L
            val dateStr = runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(millis))
            }.getOrNull()
            if (!dateStr.isNullOrBlank()) parts.add(dateStr)
        }
        return if (parts.isNotEmpty()) parts.joinToString(" · ") else "订阅链接 · 长按管理"
    }
    return when (profile.sourceType) {
        ProfileSourceType.LOCAL_FILE -> {
            if (!profile.sourceFilePath.isNullOrBlank()) "本地文件(可刷新) · 长按" else "YAML 文件 · 长按管理"
        }
        ProfileSourceType.BUILTIN -> "配置 · 长按管理"
        else -> "配置 · 长按管理"
    }
}

@Composable
fun ProfilesScreen(
    viewModel: WatchMetaViewModel,
    onOpenFileBrowser: (replaceProfileId: String?) -> Unit
) {
    val profiles by viewModel.profiles.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val lanUrl by viewModel.lanImportUrl.collectAsState()
    val qrBitmap by viewModel.lanQrBitmap.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val haptic = LocalHapticFeedback.current

    var actionProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var bindUrlTargetId by remember { mutableStateOf<String?>(null) }
    var renameTargetId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopLanImportServer() }
    }

    LaunchedEffect(lanUrl) {
        if (lanUrl != null) {
            listState.animateScrollToItem(index = 1)
        }
    }

    val urlInputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val input = result.data?.let { RemoteInput.getResultsFromIntent(it) }
            ?.getCharSequence("sub_url")?.toString().orEmpty()
        val bindId = bindUrlTargetId
        bindUrlTargetId = null
        if (input.isNotBlank()) {
            if (bindId != null) {
                viewModel.bindSubscriptionUrl(bindId, input)
            } else {
                viewModel.importSubscriptionUrl(name = "", url = input)
            }
        }
    }

    val renameInputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val input = result.data?.let { RemoteInput.getResultsFromIntent(it) }
            ?.getCharSequence("profile_name")?.toString().orEmpty()
        val targetId = renameTargetId
        renameTargetId = null
        if (targetId != null && input.isNotBlank()) {
            viewModel.renameProfile(targetId, input)
        }
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 96.dp, start = 12.dp, end = 12.dp),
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
                    Text("配置与订阅")
                }
            }

            if (lanUrl != null) {
                item {
                    Card(
                        onClick = {},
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

            if (profiles.isEmpty()) {
                item {
                    Card(
                        onClick = { viewModel.startLanImportServer() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "暂无配置文件",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "请通过下方扫码、本机文件或链接导入",
                                style = MaterialTheme.typography.bodyExtraSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(profiles, key = { it.id }) { profile ->
                    val isSelected = profile.id == settings.activeProfileId
                    val sourceLabel = buildProfileSubtitle(profile)

                    Card(
                        onClick = { viewModel.selectProfile(profile.id) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            actionProfile = profile
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.name,
                                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1
                                )
                                Text(
                                    text = sourceLabel,
                                    style = MaterialTheme.typography.bodyExtraSmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (isSelected) {
                                    Icons.Rounded.RadioButtonChecked
                                } else {
                                    Icons.Rounded.RadioButtonUnchecked
                                },
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text("导入与更新")
                }
            }

            item {
                FilledTonalButton(
                    onClick = { viewModel.updateAllSubscriptions() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    label = { Text("更新全部配置") },
                    secondaryLabel = { Text("订阅 / 本地源文件 / 规则集") }
                )
            }

            item {
                FilledTonalButton(
                    onClick = { onOpenFileBrowser(null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                    label = { Text("本机文件管理器") },
                    secondaryLabel = { Text("浏览手表内 YAML 文件") }
                )
            }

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
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    label = { Text("输入订阅链接") },
                    secondaryLabel = { Text("直接粘贴或输入 URL") }
                )
            }
        }
    }

    val target = actionProfile
    AlertDialog(
        visible = target != null,
        onDismissRequest = { actionProfile = null },
        title = {
            Text(
                text = target?.name.orEmpty(),
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Text(
                text = "选择操作",
                textAlign = TextAlign.Center
            )
        },
        edgeButton = {
            EdgeButton(onClick = { actionProfile = null }) {
                Text("取消")
            }
        }
    ) {
        if (target?.sourceType == ProfileSourceType.SUBSCRIPTION && !target.subscriptionUrl.isNullOrBlank()) {
            item {
                FilledTonalButton(
                    onClick = {
                        viewModel.updateProfile(target.id)
                        actionProfile = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    label = { Text("联网更新订阅") }
                )
            }
        } else if (target != null) {
            if (!target.sourceFilePath.isNullOrBlank()) {
                item {
                    FilledTonalButton(
                        onClick = {
                            viewModel.updateProfile(target.id)
                            actionProfile = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        label = { Text("刷新本地文件") }
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = {
                        val id = target.id
                        actionProfile = null
                        onOpenFileBrowser(id)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                    label = { Text("覆盖更新文件") }
                )
            }
            item {
                FilledTonalButton(
                    onClick = {
                        bindUrlTargetId = target.id
                        actionProfile = null
                        val intent = Intent("android.support.wearable.input.action.REMOTE_INPUT").apply {
                            putExtra(
                                "android.support.wearable.input.extra.REMOTE_INPUTS",
                                arrayOf(
                                    RemoteInput.Builder("sub_url")
                                        .setLabel("绑定订阅链接以支持自动更新")
                                        .build()
                                )
                            )
                        }
                        runCatching { urlInputLauncher.launch(intent) }
                            .onFailure { viewModel.startLanImportServer() }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    label = { Text("绑定订阅链接") }
                )
            }
        }
        if (target != null) {
            item {
                FilledTonalButton(
                    onClick = {
                        val id = target.id
                        val curName = target.name
                        renameTargetId = id
                        actionProfile = null
                        val intent = Intent("android.support.wearable.input.action.REMOTE_INPUT").apply {
                            putExtra(
                                "android.support.wearable.input.extra.REMOTE_INPUTS",
                                arrayOf(
                                    RemoteInput.Builder("profile_name")
                                        .setLabel("重命名（当前：$curName）")
                                        .build()
                                )
                            )
                        }
                        runCatching { renameInputLauncher.launch(intent) }
                            .onFailure {
                                renameTargetId = null
                                viewModel.startLanImportServer()
                            }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    label = { Text("重命名") }
                )
            }
        }
        item {
            Button(
                onClick = {
                    if (target != null) viewModel.deleteProfile(target.id)
                    actionProfile = null
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                icon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                label = { Text("删除配置") }
            )
        }
    }
}
