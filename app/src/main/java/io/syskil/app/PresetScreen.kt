package io.syskil.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.syskil.core.AppRule
import io.syskil.core.Preset

/** "一键预设": pick a preset, then every app matching the quick filter gets it. */
@Composable
fun PresetScreen(
    rules: List<AppRule>,
    onApply: (Preset, List<String>) -> Unit,
    bottomPadding: PaddingValues,
) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = 8.dp,
            bottom = bottomPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text(
                "预设一键套用到多个已管控应用。未选中的能力保持不变。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        items(Preset.ALL.toList()) { p ->
            PresetCard(p, rules) { selected ->
                onApply(p, selected)
            }
        }
    }
}

@Composable
private fun PresetCard(preset: Preset, rules: List<AppRule>, onApply: (List<String>) -> Unit) {
    var dialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Card(
        onClick = { dialog = true },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(iconFor(preset), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(preset.description, style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "相机 ${Labels.camLabel(preset.camera)} · 麦克风 ${Labels.micLabel(preset.mic)} · 网络 ${Labels.netLabel(preset.net)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (dialog) {
        ApplyDialog(preset, rules, onDismiss = { dialog = false }, onApply = {
            dialog = false
            onApply(it)
        })
    }
}

@Composable
private fun ApplyDialog(
    preset: Preset,
    rules: List<AppRule>,
    onDismiss: () -> Unit,
    onApply: (List<String>) -> Unit,
) {
    val managed = rules.map { it.pkg }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(preset.description) },
        text = {
            Column {
                Text(
                    "将应用到 ${managed.size} 个已管控应用；如果还没有管控任何应用，会先提示去“应用”页选择。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
                Text("相机：${Labels.camLabel(preset.camera)}")
                Text("麦克风：${Labels.micLabel(preset.mic)}")
                Text("网络：${Labels.netLabel(preset.net)}")
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(managed) }, enabled = managed.isNotEmpty()) { Text("应用到全部") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun iconFor(p: Preset) = when (p.id) {
    4 -> Icons.Filled.CameraAlt
    5 -> Icons.Filled.Mic
    6, 7 -> Icons.Filled.WifiOff
    8 -> Icons.Filled.Lock
    else -> Icons.Filled.Bolt
}
