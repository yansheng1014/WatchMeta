package com.yansheng.clash.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.yansheng.clash.BuildConfig

/**
 * 标准 Wear OS Material 3「关于应用」主页（对齐官方规范与 WearDictionary 参考样式）：
 * 顶部居中大号圆形图标 + 应用名 + 版本号 + 设备型号，下方饱满胶囊按钮进入各独立协议页。
 */
@Composable
fun AboutScreen(
    onOpenLicense: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDisclaimer: () -> Unit,
    onBack: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 96.dp, start = 14.dp, end = 14.dp),
        edgeButton = {
            EdgeButton(onClick = onBack) {
                Text("返回")
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "关于应用",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "WatchMeta",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = BuildConfig.VERSION_NAME,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = Build.MODEL,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = onOpenLicense,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Code, contentDescription = null) },
                    label = { Text("开源许可") }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenPrivacy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Policy, contentDescription = null) },
                    label = { Text("隐私协议") }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenDisclaimer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = { Icon(Icons.Rounded.Gavel, contentDescription = null) },
                    label = { Text("用户与免责协议") }
                )
            }
        }
    }
}

/**
 * 独立长文阅读页（开源许可 / 隐私协议 / 免责声明），底部留足 92dp 滚动余量确保末行可滑至表盘中央。
 */
@Composable
fun LegalDocScreen(
    docType: String,
    onBack: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val title = when (docType) {
        "license" -> "开源许可"
        "privacy" -> "隐私协议"
        else -> "用户与免责协议"
    }

    val paragraphs = when (docType) {
        "license" -> listOf(
            "Clash Meta (mihomo) — GNU GPLv3 License",
            "AndroidX Wear Compose Material 3 — Apache 2.0",
            "OkHttp / Kotlinx Serialization — Apache 2.0",
            "NanoHTTPD — BSD 3-Clause License",
            "ZXing Core — Apache 2.0",
            "包名：${BuildConfig.APPLICATION_ID}\n版本：${BuildConfig.VERSION_NAME}"
        )
        "privacy" -> listOf(
            "1. 本地运行：本软件完全在您的手表本地运行，不收集、不上传、不共享任何个人身份信息、浏览记录或订阅配置文件。",
            "2. 存储权限：仅用于内置文件管理器读取您主动选择的本地 YAML 配置文件。",
            "3. 系统安全设置权限：仅用于在开启代理时配置本地 HTTP 代理，并在关闭、崩溃或重启时自动写回 :0 恢复直连。",
            "4. 局域网导入：扫码传配置仅在您主动开启时于局域网临时监听，离开页面立即关闭。"
        )
        else -> listOf(
            "1. 本软件仅为本地网络代理与分流调试工具，不内置、不提供、也不推荐任何代理服务器或节点订阅。",
            "2. 使用本软件时请严格遵守您所在国家或地区的法律法规，严禁用于任何违法违规用途。",
            "3. 本软件按「现状」提供，因用户自行导入的配置、第三方节点或不当使用引发的任何网络故障、数据损失或法律责任，均由用户自行承担。"
        )
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 96.dp, start = 18.dp, end = 18.dp),
        edgeButton = {
            EdgeButton(onClick = onBack) {
                Text("返回")
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(title, color = MaterialTheme.colorScheme.primary)
                }
            }

            paragraphs.forEach { text ->
                item {
                    Text(
                        text = text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * 首次打开应用弹窗页面（带充足底部滚动余量与原生 EdgeButton）。
 */
@Composable
fun FirstLaunchDisclaimerScreen(onAccept: () -> Unit) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 52.dp, bottom = 96.dp, start = 18.dp, end = 18.dp),
        edgeButton = {
            EdgeButton(onClick = onAccept) {
                Text("同意并继续")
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
                    Text("使用须知与条款")
                }
            }

            item {
                ListSubHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text("免责声明", color = MaterialTheme.colorScheme.primary)
                }
            }

            item {
                Text(
                    text = "1. 本软件仅为本地网络代理与分流调试工具，不内置、不提供任何节点或订阅服务。\n" +
                        "2. 请严格遵守当地法律法规，因使用本软件或第三方配置产生的一切责任由用户自行承担。",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                ListSubHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text("隐私协议", color = MaterialTheme.colorScheme.secondary)
                }
            }

            item {
                Text(
                    text = "1. 完全在手表本地运行，不收集、不上传任何个人信息与配置文件。\n" +
                        "2. 所需权限仅用于读取本地 YAML 与管理本机代理状态。",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Text(
                    text = "点击下方「同意并继续」即表示同意上述条款",
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyExtraSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
