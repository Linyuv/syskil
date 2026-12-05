package io.syskil.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import io.syskil.core.AppRule
import io.syskil.core.CamMode
import io.syskil.core.MicMode
import io.syskil.core.NetMode
import java.util.concurrent.ConcurrentHashMap

/** Drawable -> ImageBitmap cache; converting icons every frame is slow. */
private val iconCache = ConcurrentHashMap<String, ImageBitmap>()

@Composable
fun AppIcon(entry: AppEntry, size: Dp = 40.dp) {
    val key = entry.pkg
    var bmp = iconCache[key]
    if (bmp == null) {
        bmp = try { entry.icon?.toBitmap(96, 96)?.asImageBitmap() } catch (t: Throwable) { null }
        if (bmp != null) iconCache[key] = bmp
    }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = Modifier.size(size).clip(RoundedCornerShape(10.dp)),
        )
    } else {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Android, null, Modifier.size(size * 0.6f), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun RuleChips(rule: AppRule?) {
    if (rule == null || !rule.isEnabled) {
        AssistChip(onClick = {}, label = { Text("未管控", fontSize = 11.sp) }, enabled = false)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (rule.camera != CamMode.OFF) {
            AssistChip(onClick = {}, label = { Text("相机 ${Labels.camLabel(rule.camera)}", fontSize = 11.sp) })
        }
        if (rule.mic != MicMode.OFF) {
            AssistChip(onClick = {}, label = { Text("麦克风 ${Labels.micLabel(rule.mic)}", fontSize = 11.sp) })
        }
        if (rule.net != NetMode.OFF) {
            AssistChip(onClick = {}, label = { Text("网络 ${Labels.netLabel(rule.net)}", fontSize = 11.sp) })
        }
    }
}

/** Compact row used in the Home "正在管控" list. */
@Composable
fun ManagedRow(entry: AppEntry?, rule: AppRule, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry != null) {
            AppIcon(entry, 38.dp)
        } else {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Android, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry?.label ?: rule.pkg,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
            )
            Text(
                Labels.summary(rule),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Simple dot status. */
@Composable
fun Dot(color: androidx.compose.ui.graphics.Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

val CardGap = 10.dp

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        content = { Column(Modifier.padding(16.dp)) { content() } },
    )
}
