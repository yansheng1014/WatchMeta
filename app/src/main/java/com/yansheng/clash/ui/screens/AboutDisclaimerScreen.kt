package com.yansheng.clash.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.yansheng.clash.BuildConfig

/**
 * 标准 Wear OS Material 3「关于 / 免责声明与隐私条款」页面：
 * - 首次打开应用时（requireAccept = true）展示底部「同意并继续」EdgeButton
 * - 从「设置 → 关于」进入时（requireAccept = false）展示完整版本信息、免责声明与隐私条款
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
            bottom = if (requireAccept) 68.dp else 40.dp,
            start = 12.dp,
            end = 12.dp
        ),
        edgeButton = if (requireAccept) {
            {
                EdgeButton(onClick = onAccept) {
                    Text("同意并继续")
                }
            }
        } else null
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
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "WatchMeta v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "包名：${BuildConfig.APPLICATION_ID}",
                                style = MaterialTheme.typography.bodyExtraSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "内核：Clash Meta (mihomo) · Wear OS Material 3",
                                style = MaterialTheme.typography.bodyExtraSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "免责声明",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "1. 本软件仅为本地网络代理与分流调试工具，不内置、不提供、也不推荐任何代理服务器或节点订阅。\n" +
                                "2. 使用本软件时请严格遵守您所在国家或地区的法律法规，严禁将本软件用于任何违法违规用途。\n" +
                                "3. 本软件按「现状」提供，因用户自行导入的配置、第三方节点或不当使用引发的任何网络故障、数据损失或法律责任，均由用户自行承担。",
                            style = MaterialTheme.typography.bodyExtraSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Card(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "隐私条款",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = "1. 本地运行：本软件完全在您的手表本地运行，不收集、不上传、不共享任何个人身份信息、浏览记录或订阅配置文件。\n" +
                                "2. 权限用途：存储权限仅用于本机文件管理器读取您主动选择的 YAML 配置；安全设置权限仅用于开关系统 HTTP 代理并在关闭时恢复直连。\n" +
                                "3. 局域网导入：扫码传配置仅在您主动开启时于当前局域网临时运行，离开页面立即关闭。",
                            style = MaterialTheme.typography.bodyExtraSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (requireAccept) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "点击下方「同意并继续」即表示您已阅读并同意上述免责声明与隐私条款。",
                        style = MaterialTheme.typography.bodyExtraSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
