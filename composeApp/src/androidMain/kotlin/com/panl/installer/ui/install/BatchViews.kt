package com.panl.installer.ui.install

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.panl.installer.ui.components.MarqueeText
import com.panl.pui.PuiButton
import com.panl.pui.PuiButtonStyle
import com.panl.pui.PuiDivider
import com.panl.installer.i18n.tr

/**
 * 批量安装的界面，浮窗版和全屏版共用（`compact` 只影响间距和字号）。
 *
 * 三个阶段共用一张列表：准备中（正在逐个读取）→ 待确认 → 逐个安装。
 * 每一项自己带状态，装完一项就把这一行标绿/标红，不打断整体流程。
 */
@Composable
fun BatchBody(
    st: InstallUiState.Batch,
    controller: InstallController,
    onClose: () -> Unit,
    compact: Boolean
) {
    val scheme = MaterialTheme.colorScheme

    Column(
        Modifier
            .fillMaxSize()
            // 浮窗里卡片顶边就在屏幕上方，标题直接贴着上沿会和拖拽条挤在一起（用户截图就是这样）；
            // 全屏模式上面有系统栏留白，不需要额外顶距
            .padding(
                start = if (compact) 18.dp else 30.dp,
                end = if (compact) 18.dp else 30.dp,
                top = if (compact) 18.dp else 0.dp
            )
    ) {
        Text(
            tr("批量安装", "Batch install"),
            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            batchSubtitle(st),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant
        )

        Spacer(Modifier.height(if (compact) 10.dp else 18.dp))

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            st.items.forEachIndexed { index, item ->
                BatchRow(
                    item = item,
                    index = index,
                    compact = compact,
                    onPickSplits = { controller.openSplitPicker(index) },
                    onToggleMode = { controller.toggleBatchModuleMode(index) }
                )
                if (index != st.items.lastIndex) PuiDivider(startIndent = 32.dp)
            }
        }

        Spacer(Modifier.height(10.dp))

        when (st.phase) {
            BatchPhase.Preparing -> {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PuiButton(
                        text = tr("取消", "Cancel"),
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                        style = PuiButtonStyle.Ghost
                    )
                    PuiButton(
                        text = tr("正在读取…", "Reading…"),
                        onClick = {},
                        modifier = Modifier.weight(1f),
                        enabled = false
                    )
                }
            }

            BatchPhase.Ready -> {
                // 一个能装的都没有（典型：小布甩过来一堆 split 分片，没有主包）：
                // 别让用户点了「全部安装」再看着 6 项全跳过
                val installable = st.items.count {
                    it.status == BatchStatus.Pending && it.kind != BatchKind.Unknown
                }
                if (installable == 0) {
                    Text(
                        tr(
                            "这一批里没有可单独安装的包（分片需要和主包一起装）",
                            "Nothing here can be installed on its own — splits need their base package"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PuiButton(
                        text = if (installable == 0) tr("关闭", "Close") else tr("取消", "Cancel"),
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                        style = PuiButtonStyle.Ghost
                    )
                    PuiButton(
                        text = tr("全部安装", "Install all"),
                        onClick = { controller.runBatch() },
                        enabled = installable > 0,
                        modifier = Modifier.weight(1.4f)
                    )
                }
            }

            BatchPhase.Running -> {
                val done = st.items.count { it.status != BatchStatus.Pending && it.status != BatchStatus.Running }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PuiButton(
                        text = tr("停止", "Stop"),
                        onClick = { controller.stopBatch() },
                        modifier = Modifier.weight(1f),
                        style = PuiButtonStyle.Ghost
                    )
                    PuiButton(
                        text = tr("安装中 $done/${st.items.size}", "Installing $done/${st.items.size}"),
                        onClick = {},
                        modifier = Modifier.weight(1.4f),
                        enabled = false
                    )
                }
            }

            BatchPhase.Done -> {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PuiButton(
                        text = tr("关闭", "Close"),
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                        style = PuiButtonStyle.Ghost
                    )
                    PuiButton(
                        text = if (st.failed == 0) {
                            tr("全部完成", "All done")
                        } else {
                            tr("完成（${st.failed} 项失败）", "Done (${st.failed} failed)")
                        },
                        onClick = onClose,
                        modifier = Modifier.weight(1.4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun batchSubtitle(st: InstallUiState.Batch): String = when (st.phase) {
    BatchPhase.Preparing -> tr(
        "正在读取第 ${st.preparing}/${st.items.size} 个文件…",
        "Reading file ${st.preparing}/${st.items.size}…"
    )
    BatchPhase.Ready -> tr(
        "共 ${st.items.size} 项，将按顺序逐个安装",
        "${st.items.size} items — installed one by one"
    )
    BatchPhase.Running -> tr(
        "共 ${st.items.size} 项 · 成功 ${st.ok} · 失败 ${st.failed}",
        "${st.items.size} items · ${st.ok} done · ${st.failed} failed"
    )
    BatchPhase.Done -> tr(
        "共 ${st.items.size} 项 · 成功 ${st.ok} · 失败 ${st.failed}",
        "${st.items.size} items · ${st.ok} done · ${st.failed} failed"
    )
}

@Composable
private fun BatchRow(
    item: BatchItem,
    index: Int,
    compact: Boolean,
    onPickSplits: () -> Unit = {},
    onToggleMode: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val accent = when (item.status) {
        BatchStatus.Pending -> scheme.onSurfaceVariant
        BatchStatus.Running -> scheme.primary
        BatchStatus.Done -> scheme.primary
        BatchStatus.Failed -> scheme.error
        BatchStatus.Skipped -> scheme.outline
    }
    val statusText = when (item.status) {
        BatchStatus.Pending -> tr("等待", "Waiting")
        BatchStatus.Running -> tr("安装中…", "Installing…")
        BatchStatus.Done -> tr("完成", "Done")
        BatchStatus.Failed -> tr("失败", "Failed")
        BatchStatus.Skipped -> tr("已跳过", "Skipped")
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (item.status == BatchStatus.Running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = scheme.primary
                )
            } else {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
        }
        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            MarqueeText(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface
            )
            itemDetail(item)?.let { detail ->
                MarqueeText(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.status == BatchStatus.Failed) scheme.error else scheme.onSurfaceVariant
                )
            }
            val apk = item.apk
            if (apk != null && apk.splits.isNotEmpty()) {
                val picked = apk.splits.count { it.absolutePath in apk.selectedSplits } + 1
                val total = apk.splits.size + 1
                MarqueeText(
                    text = tr("组件 $picked / $total · 点此选择", "Components $picked / $total · tap to choose"),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onPickSplits)
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                )
            }
            // 「APK 即模块」：允许逐项切换装应用 / 当 Zygisk 模块刷
            if (item.embeddedModule != null) {
                MarqueeText(
                    text = if (item.installAsModule) {
                        tr(
                            "安装方式：Zygisk 模块（${item.embeddedModule.id}）· 点此改回装应用",
                            "Mode: Zygisk module (${item.embeddedModule.id}) · tap to install as app"
                        )
                    } else {
                        tr(
                            "安装方式：应用 · 点此改成 Zygisk 模块",
                            "Mode: app · tap to flash as Zygisk module"
                        )
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.installAsModule) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onToggleMode)
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(Modifier.width(8.dp))
        Text(
            statusText,
            style = MaterialTheme.typography.labelMedium,
            color = accent
        )
    }
}

/** 副标题：安装包给版本，模块给模块版本 + 作者，读不出来的给原因。 */
private fun itemDetail(item: BatchItem): String? {
    item.module?.let { module ->
        return listOf(tr("模块", "Module"), module.version, module.author)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }
    item.apk?.let { info ->
        val kind = when {
            info.splits.isNotEmpty() -> tr("拆分包", "Split bundle")
            item.name.endsWith(".apk.1", ignoreCase = true) -> tr("APK", "APK")
            else -> tr("APK", "APK")
        }
        return "$kind · ${info.versionName} (${info.versionCode})"
    }
    return item.note
}
