package com.yansheng.clash.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.yansheng.clash.BuildConfig

/**
 * 严格遵循 Wear OS Material 3 长文本阅读规范：
 * - 信息摘要使用短小紧凑的原生 TitleCard
 * - 免责声明与隐私条款使用原生 ListSubHeader + 纯黑 OLED 背景分段排版（大左右安全边距），
 *   彻底杜绝巨型卡片在圆形表盘四角被裁切的问题。
 */
@Composable
fun AboutDisclaimerScreen(
    requireAccept: Boolean,
    onAccept: () -> Unit = {}
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(
            top = 42.dp,
            bottom = if (requireAccept) 72.dp else 48.dp,
            start = 16.dp,
            end = 16.dp
        ),
        edgeButton = {
            if (requireAccept) {
                EdgeButton(onClick = onAccept) {
                    Text("同意并继续")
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
                    Text(if (requireAccept) "使用须知与条款" else "关于 WatchMeta")
                }
            }

            if (!requireAccept) {
                item {
                    TitleCard(
                        onClick = {},
                        title = { Text("WatchMeta v${BuildConfig.VERSION_NAME}") },
                        subtitle = { Text("${BuildConfig.APPLICATION_ID} · mihomo") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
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
                    text = "1. 本软件仅为本地网络代理与分流调试工具，不内置、不提供任何节点或订阅服务。",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Text(
                    text = "2. 使用本软件时请严格遵守您所在地区的法律法规，严禁用于任何违法违规用途。",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Text(
                    text = "3. 因用户自行导入的配置、第三方节点或不当使用引发的任何网络故障或责任，均由用户自行承担。",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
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
                    Text("隐私条款", color = MaterialTheme.colorScheme.secondary)
                }
            }

            item {
                Text(
                    text = "1. 本地运行：本软件完全在手表本地运行，不收集、不上传任何个人信息或订阅配置。",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Text(
                    text = "2. 权限说明：存储权限仅用于读取您选择的 YAML 文件；安全设置权限仅用于开关代理并恢复直连。",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Text(
                    text = "3. 局域网导入：扫码传配置仅在您主动开启时于局域网临时运行，退出页面即关闭。",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (requireAccept) {
                item {
                    Text(
                        text = "点击下方「同意并继续」即表示您已阅读并同意上述条款。",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
