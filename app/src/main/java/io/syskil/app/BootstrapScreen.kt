package io.syskil.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class Step(val title: String, val body: String)

private val steps = listOf(
    Step(
        "1 · 解锁并获取 Root",
        "Syskil 通过 Root 写入规则库（/data/local/tmp/syskil/rules.bin），这一步是必须的。\n" +
            "Magisk / KernelSU / APatch 任选其一，在 Root 管理器中给 Syskil 授权。首次点“刷新状态”时会弹出授权框。",
    ),
    Step(
        "2 · 刷入 Xposed 框架",
        "拦截逻辑运行在目标应用进程内部，需要 Xposed 框架：\n" +
            "· Magisk 设备：刷入 LSPosed（Zygisk 版）\n" +
            "· KernelSU 设备：刷入 LSPosed（Zygisk 版）\n" +
            "· 其他：LSPosed（Riru 版）\n" +
            "重启后在桌面会出现 LSPosed 管理器。",
    ),
    Step(
        "3 · 安装 Syskil 模块",
        "把构建出的 syskil-1.0.0.zip 用 Magisk/KernelSU 刷入（里面附带同一个 APK），\n" +
            "或者在 LSPosed 管理器“模块”页里直接安装 APK。\n" +
            "模块包里 module.prop、META-INF/xposed 都已生成，刷入后即可被 LSPosed 识别。",
    ),
    Step(
        "4 · 在 LSPosed 中启用",
        "LSPosed 管理器 → 模块 → Syskil → 打开开关，作用域勾选你要管控的应用：\n" +
            "· 建议至少勾选“系统框架”（android），部分系统服务也会访问摄像头\n" +
            "· 勾选目标应用后，从最近任务里划掉该应用再打开\n" +
            "Syskil 每次保存规则会自动重写作用域文件，LSPosed 在下次启动时读取。",
    ),
    Step(
        "5 · 验证生效",
        "打开一个被管控的应用尝试使用相机/麦克风：\n" +
            "· 相机黑屏 / 麦克风无声 → 生效\n" +
            "· 应用没有任何变化 → 先确认 LSPosed 里作用域有没有勾上，再划掉应用重开\n" +
            "日志：adb logcat -s Syskil 可以看到每个进程加载了哪条规则。",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BootstrapScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("激活步骤") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFFF59E0B).copy(alpha = 0.12f),
                ),
            ) {
                Column(Modifier.padding(14.dp)) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Info, null, Modifier.size(18.dp), tint = Color(0xFFF59E0B))
                        Spacer(Modifier.width(8.dp))
                        Text("Root + Xposed 属于系统级改动", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "请只在你自己完全拥有的设备上操作。刷机有风险，部分厂商的完整性校验（银行、支付类应用）会检测 Root 与 Xposed。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            steps.forEach { s ->
                SectionCard(s.title) {
                    Text(
                        s.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
