package com.yansheng.clash.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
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
import com.yansheng.clash.ui.WatchMetaViewModel
import java.io.File

@Composable
fun FileBrowserScreen(
    viewModel: WatchMetaViewModel,
    replaceProfileId: String? = null,
    onImportedBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val rootDir = remember { Environment.getExternalStorageDirectory() }
    val downloadDir = remember { File(rootDir, "Download") }

    var hasStoragePerm by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else true
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                hasStoragePerm = Environment.isExternalStorageManager()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var currentDir by remember {
        mutableStateOf(if (downloadDir.exists() && downloadDir.isDirectory) downloadDir else rootDir)
    }

    val entries = remember(currentDir, hasStoragePerm) {
        if (!hasStoragePerm) {
            emptyList()
        } else {
            val raw = currentDir.listFiles()?.toList().orEmpty()
                .filter { !it.name.startsWith(".") }
            val dirs = raw.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            val yamlFiles = raw.filter { it.isFile && isYamlCandidate(it.name) }
                .sortedByDescending { it.lastModified() }
            val otherFiles = raw.filter { it.isFile && !isYamlCandidate(it.name) }
                .sortedBy { it.name.lowercase() }
            yamlFiles + dirs + otherFiles
        }
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 96.dp, start = 12.dp, end = 12.dp),
        edgeButton = {
            if (!hasStoragePerm) {
                EdgeButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            runCatching {
                                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }.onFailure {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                }
                            }
                        }
                    }
                ) {
                    Text("授予文件权限")
                }
            } else {
                EdgeButton(
                    onClick = {
                        val parent = currentDir.parentFile
                        if (parent != null && currentDir.absolutePath != rootDir.absolutePath) {
                            currentDir = parent
                        } else {
                            onImportedBack()
                        }
                    }
                ) {
                    Text(if (currentDir.absolutePath == rootDir.absolutePath) "返回" else "上一级")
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
                        text = if (!hasStoragePerm) "文件访问权限" else currentDir.name.ifBlank { "内部存储" },
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        maxLines = 1
                    )
                }
            }

            if (!hasStoragePerm) {
                item {
                    Card(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                hasStoragePerm = Environment.isExternalStorageManager()
                            }
                        },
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
                                text = "需要读取手表存储权限",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "授权后可直接浏览手表内部存储并导入 .yaml 配置文件",
                                style = MaterialTheme.typography.bodyExtraSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                item {
                    FilledTonalButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                hasStoragePerm = Environment.isExternalStorageManager()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
                        icon = { Icon(Icons.Rounded.Storage, contentDescription = null) },
                        label = { Text("刷新权限状态") }
                    )
                }
            } else {
                if (currentDir.absolutePath != rootDir.absolutePath) {
                    item {
                        FilledTonalButton(
                            onClick = { currentDir = currentDir.parentFile ?: rootDir },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            icon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) },
                            label = { Text("返回上一级") },
                            secondaryLabel = { Text(currentDir.parentFile?.name ?: "根目录") }
                        )
                    }
                } else if (downloadDir.exists()) {
                    item {
                        FilledTonalButton(
                            onClick = { currentDir = downloadDir },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            icon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                            label = { Text("进入 Download") }
                        )
                    }
                }

                if (entries.isEmpty()) {
                    item {
                        Text(
                            text = "当前目录为空",
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(entries, key = { it.absolutePath }) { file ->
                        val isYaml = file.isFile && isYamlCandidate(file.name)
                        if (isYaml) {
                            Button(
                                onClick = {
                                    viewModel.importLocalFile(file, replaceProfileId) { onImportedBack() }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                icon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                label = {
                                    Text(
                                        text = file.name,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                        maxLines = 1
                                    )
                                },
                                secondaryLabel = {
                                    Text("点击导入 · ${formatFileSize(file.length())}")
                                }
                            )
                        } else {
                            FilledTonalButton(
                                onClick = {
                                    if (file.isDirectory) {
                                        currentDir = file
                                    } else {
                                        viewModel.importLocalFile(file, replaceProfileId) { onImportedBack() }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                icon = {
                                    Icon(
                                        imageVector = if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                        contentDescription = null
                                    )
                                },
                                label = {
                                    Text(
                                        text = file.name,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                        maxLines = 1
                                    )
                                },
                                secondaryLabel = {
                                    Text(if (file.isDirectory) "文件夹" else formatFileSize(file.length()))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isYamlCandidate(name: String): Boolean {
    val lower = name.lowercase()
    return lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".txt")
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}
