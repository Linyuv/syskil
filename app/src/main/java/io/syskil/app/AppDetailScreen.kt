package io.syskil.app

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.syskil.core.AppRule
import io.syskil.core.CamMode
import io.syskil.core.MicMode
import io.syskil.core.NetMode
import io.syskil.core.Preset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    entry: AppEntry?,
    pkg: String,
    initial: AppRule?,
    busy: Boolean,
    onBack: () -> Unit,
    onSave: (AppRule) -> Unit,
    onDelete: () -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
    var rule by remember { mutableStateOf(initial ?: AppRule.defaults(pkg, now)) }
    var showMode by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(entry?.label ?: pkg, maxLines = 1, fontSize = 18.sp)
                        Text(
                            pkg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") }
                },
                actions = {
                    if (initial != null) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.Delete, "移除管控", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // enabled switch
            SectionCard("管控开关", subtitle = "关闭后该应用完全不受限制（规则会被删除）") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(
                        checked = rule.isEnabled,
                        onCheckedChange = { rule = rule.withFlag(AppRule.FLAG_ENABLED, it) },
                    )
                }
            }

            // presets
            SectionCard("套用预设", subtitle = "选择后三组模式一起切换") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { showMode = true }) {
                        Icon(Icons.Filled.Tune, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("选择预设")
                    }
                    val current = Preset.byId(rule.preset)
                    if (current != null) {
                        Text(
                            Labels.presetName(current),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }
                DropdownMenu(expanded = showMode, onDismissRequest = { showMode = false }) {
                    Preset.ALL.forEach { p ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(p.description)
                                    Text(
                                        presetSummary(p),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            onClick = {
                                rule = p.applyTo(pkg, System.currentTimeMillis())
                                    .withFlag(AppRule.FLAG_ENABLED, true)
                                showMode = false
                            },
                        )
                    }
                }
            }

            ModeSection(
                icon = Icons.Filled.CameraAlt,
                title = "摄像头",
                labels = Labels.camera,
                hints = Labels.cameraHint,
                selected = CamMode.labelIndex(rule.camera),
                onSelect = { rule = rule.withCamera(indexToCam(it)) },
            )
            ModeSection(
                icon = Icons.Filled.Mic,
                title = "麦克风",
                labels = Labels.mic,
                hints = Labels.micHint,
                selected = MicMode.labelIndex(rule.mic),
                onSelect = { rule = rule.withMic(indexToMic(it)) },
            )
            ModeSection(
                icon = Icons.Filled.Wifi,
                title = "网络",
                labels = Labels.net,
                hints = Labels.netHint,
                selected = NetMode.labelIndex(rule.net),
                onSelect = { rule = rule.withNet(indexToNet(it)) },
            )

            SectionCard("高级") {
                ToggleRow(
                    title = "开机即拦截",
                    subtitle = "进程一启动就生效，抢占应用自己的摄像头/麦克风初始化",
                    checked = rule.has(AppRule.FLAG_KILL_ON_START),
                    onChange = { rule = rule.withFlag(AppRule.FLAG_KILL_ON_START, it) },
                )
                ToggleRow(
                    title = "阻断 WebView 加载",
                    subtitle = "网页类界面全部空白；已打开的页面不受影响",
                    checked = rule.has(AppRule.FLAG_BLOCK_WEBVIEW),
                    onChange = { rule = rule.withFlag(AppRule.FLAG_BLOCK_WEBVIEW, it) },
                )
                ToggleRow(
                    title = "隐藏摄像头",
                    subtitle = "让应用检测不到任何摄像头设备（部分系统拦截需要系统级权限）",
                    checked = rule.has(AppRule.FLAG_HIDE_CAMERA),
                    onChange = { rule = rule.withFlag(AppRule.FLAG_HIDE_CAMERA, it) },
                )
                ToggleRow(
                    title = "只拦 DNS",
                    subtitle = "允许已解析 IP 的连接，单独拦截域名解析",
                    checked = rule.has(AppRule.FLAG_BLOCK_DNS),
                    onChange = { rule = rule.withFlag(AppRule.FLAG_BLOCK_DNS, it) },
                )
            }

            SectionCard(
                "Root 应用加固",
                subtitle = "被管控的应用如果自己有 Root 权限，普通拦截会被它绕过；打开下面两项后，它拿 Root 做的事也会被拒绝",
            ) {
                ToggleRow(
                    title = "拦截 Root 网络命令",
                    subtitle = "它用 su 跑 curl / wget / ping / iptables 之类的联网命令时直接失败",
                    checked = rule.has(AppRule.FLAG_BLOCK_NET_AS_ROOT),
                    onChange = { rule = rule.withFlag(AppRule.FLAG_BLOCK_NET_AS_ROOT, it) },
                )
                ToggleRow(
                    title = "拒绝它申请 Root",
                    subtitle = "它向 Root 管理器申请 su 时被直接拒绝（不影响其它应用的 Root）",
                    checked = rule.has(AppRule.FLAG_HIDE_SU),
                    onChange = { rule = rule.withFlag(AppRule.FLAG_HIDE_SU, it) },
                )
                Hint("注意：真正的 Root 应用仍能通过内核级手段绕过，这两项只能封住常见做法，不能做到绝对。")
            }

            Button(
                onClick = { onSave(rule.touch(System.currentTimeMillis())) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(Icons.Filled.RestartAlt, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (busy) "保存中…" else "保存并应用")
            }
            OutlinedButton(
                onClick = { onSave(rule.withFlag(AppRule.FLAG_ENABLED, false)) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("解除该应用的管控") }

            Text(
                "保存后，若该应用正在后台运行，需要把它从最近任务中划掉再重新打开，规则才会作用到新进程。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun ModeSection(
    icon: ImageVector,
    title: String,
    labels: List<String>,
    hints: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    SectionCard(title) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                labels.forEachIndexed { i, label ->
                    val active = i == selected
                    androidx.compose.material3.FilterChip(
                        selected = active,
                        onClick = { onSelect(i) },
                        label = { Text(label, fontSize = 11.sp) },
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            hints.getOrElse(selected) { "" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun presetSummary(p: Preset): String = buildString {
    append("相机·").append(Labels.camLabel(p.camera))
    append(" · 麦克风·").append(Labels.micLabel(p.mic))
    append(" · 网络·").append(Labels.netLabel(p.net))
}

fun indexToCam(i: Int): Int = when (i) {
    0 -> CamMode.OFF; 1 -> CamMode.BLACK; 2 -> CamMode.DENY; 3 -> CamMode.THROW
    4 -> CamMode.REPLACE; 5 -> AppRule.LEVEL_ALWAYS; else -> AppRule.LEVEL_NEVER
}

fun indexToMic(i: Int): Int = when (i) {
    0 -> MicMode.OFF; 1 -> MicMode.SILENCE; 2 -> MicMode.DENY; 3 -> MicMode.THROW
    4 -> MicMode.REPLACE; 5 -> AppRule.LEVEL_ALWAYS; else -> AppRule.LEVEL_NEVER
}

fun indexToNet(i: Int): Int = when (i) {
    0 -> NetMode.OFF; 1 -> NetMode.BLOCK; 2 -> NetMode.WHITELIST_LAN; 3 -> NetMode.LOCALHOST
    4 -> NetMode.DNS_ONLY; 5 -> AppRule.LEVEL_ALWAYS; else -> AppRule.LEVEL_NEVER
}
