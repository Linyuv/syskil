package io.syskil.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.syskil.app.SyskilRepository.Environment
import io.syskil.core.AppRule

@Composable
fun HomeScreen(
    env: Environment?,
    rules: List<AppRule>,
    apps: Map<String, AppEntry>,
    busy: Boolean,
    onRefresh: () -> Unit,
    onOpenApp: (AppRule) -> Unit,
    onPickApps: () -> Unit,
    onOpenBootstrap: () -> Unit,
    onOpenPresets: () -> Unit,
    bottomPadding: androidx.compose.foundation.layout.PaddingValues,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
            .padding(bottom = bottomPadding.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HeroHeader(env)

        // ---- status of the root + xposed chain ------------------------------
        SectionCard(
            title = "运行链路",
            subtitle = "Syskil 的拦截发生在每一个目标进程内部，需要 Root + Xposed 框架",
        ) {
            StatusLine(
                ok = env?.root == true,
                icon = Icons.Filled.Security,
                title = "Root 授权",
                detail = if (env?.root == true) "已获得 su 权限（Magisk / KernelSU）" else "未获得 root，无法写入规则库",
            )
            Spacer(Modifier.height(10.dp))
            StatusLine(
                ok = env?.moduleInstalled == true,
                icon = Icons.Filled.Block,
                title = "Syskil 已声明为 Xposed 模块",
                detail = if (env?.moduleInstalled == true) "本 APK 带有 xposedmodule 标记" else "清单缺少模块标记，安装包可能损坏",
            )
            Spacer(Modifier.height(10.dp))
            StatusLine(
                ok = (env?.ruleCount ?: 0) > 0,
                icon = Icons.Filled.CheckCircle,
                title = "规则库",
                detail = run {
                    val count = env?.ruleCount ?: 0
                    val mtime = env?.dbMtime.orEmpty()
                    if (count == 0) "还没有管控任何应用"
                    else "$count 个应用被管控" + (if (mtime.isNotEmpty()) " · 更新于 $mtime" else "")
                },
            )
            if (env != null && !env.lsposedManager) {
                Spacer(Modifier.height(10.dp))
                StatusLine(
                    ok = false,
                    icon = Icons.Filled.Info,
                    title = "未检测到 LSPosed 管理器",
                    detail = "请先刷入 LSPosed（Zygisk / Riru 版）并在管理器里启用 Syskil 模块",
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpenBootstrap, modifier = Modifier.weight(1f)) {
                    Text("激活步骤")
                }
                OutlinedButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (busy) "刷新中…" else "刷新状态")
                }
            }
        }

        // ---- quick action ----------------------------------------------------
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction(
                icon = Icons.Filled.CameraAlt,
                title = "选择应用",
                subtitle = "逐个分配权限",
                modifier = Modifier.weight(1f),
                onClick = onPickApps,
            )
            QuickAction(
                icon = Icons.Filled.WifiOff,
                title = "一键预设",
                subtitle = "批量套用",
                modifier = Modifier.weight(1f),
                onClick = onOpenPresets,
            )
        }

        // ---- managed list preview -------------------------------------------
        SectionCard(
            title = "正在管控",
            subtitle = "点开任意应用即可调整相机 / 麦克风 / 网络",
        ) {
            if (rules.isEmpty()) {
                EmptyState()
            } else {
                rules.take(6).forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ManagedRow(entry = apps[r.pkg], rule = r, onClick = { onOpenApp(r) })
                }
            }
        }

        SectionCard("说明") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BulletText("相机 / 麦克风 / 网络 的拦截在目标应用进程内部完成，因此应用自己无法检测或绕过（如无 root 的另一套网络栈被单独处理）。")
                BulletText("相机“黑屏”是让应用拿到全黑帧，“静默拒绝”是让相机打不开，应用不会崩溃。")
                BulletText("“开机即拦”会在应用启动的第一时间切断对应能力，避免防偷拍场景下的抢跑。")
                BulletText("规则改动后，已在运行的目标应用需要被重启才会生效（多任务里划掉再打开）。")
            }
        }
    }
}

@Composable
private fun HeroHeader(env: Environment?) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Syskil", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "系统级 摄像头 · 麦克风 · 网络 管控",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InfoPill(env)
    }
}

@Composable
private fun InfoPill(env: Environment?) {
    val (text, color) = when {
        env == null -> "检测中" to Color(0xFF94A3B8)
        env.root && env.moduleInstalled -> "已就绪" to Color(0xFF4FD1C5)
        env.root -> "缺 Xposed" to Color(0xFFF59E0B)
        else -> "无 Root" to Color(0xFFF87171)
    }
    Row(
        Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(99.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(color, 8.dp)
        Spacer(Modifier.width(6.dp))
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StatusLine(ok: Boolean, icon: ImageVector, title: String, detail: String) {
    val color = if (ok) Color(0xFF4FD1C5) else Color(0xFFF87171)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    androidx.compose.material3.Card(
        onClick = onClick,
        modifier = modifier,
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Mic, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(8.dp))
        Text("还没有被管控的应用", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "去“应用”页选中要掐掉摄像头/麦克风/联网的软件",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BulletText(text: String) {
    Row {
        Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

