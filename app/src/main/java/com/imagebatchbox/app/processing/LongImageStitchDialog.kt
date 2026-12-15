package com.imagebatchbox.app.processing

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LongImageStitchDialog(
    uris: List<Uri>,
    onPick: () -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
    onStitch: suspend (StitchDirection, Int, Int) -> StitchResult,
    onShare: (Uri) -> Unit
) {
    var direction by remember { mutableStateOf(StitchDirection.VERTICAL) }
    var spacing by remember { mutableStateOf(0f) }
    var background by remember { mutableStateOf(0xFFFFFFFF.toInt()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var savedResult by remember { mutableStateOf<StitchResult?>(null) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("长图拼接工作站", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("选择 2–30 张图片，调整顺序后拼接。原图只读，结果另存为 JPEG。", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = direction == StitchDirection.VERTICAL,
                        onClick = { direction = StitchDirection.VERTICAL; savedResult = null; status = "" },
                        label = { Text("纵向长图") })
                    FilterChip(selected = direction == StitchDirection.HORIZONTAL,
                        onClick = { direction = StitchDirection.HORIZONTAL; savedResult = null; status = "" },
                        label = { Text("横向长图") })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("图片顺序 · ${uris.size}/30", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { savedResult = null; status = ""; onPick() },
                        enabled = !busy && uris.size < 30) { Text("添加图片") }
                }
                if (uris.isEmpty()) {
                    Text("还没有选择图片。", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                } else {
                    Card(modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                        Column(Modifier.padding(8.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            uris.forEachIndexed { index, uri ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}.", fontSize = 12.sp)
                                    Text(uri.lastPathSegment?.takeLast(28) ?: "图片 ${index + 1}",
                                        modifier = Modifier.weight(1f), fontSize = 11.sp, maxLines = 1)
                                    TextButton(onClick = { savedResult = null; status = ""; if (index > 0) onMove(index, index - 1) },
                                        enabled = !busy && index > 0) { Text("↑") }
                                    TextButton(onClick = { savedResult = null; status = ""; if (index < uris.lastIndex) onMove(index, index + 1) },
                                        enabled = !busy && index < uris.lastIndex) { Text("↓") }
                                    TextButton(onClick = { onRemove(index); savedResult = null; status = "" },
                                        enabled = !busy) { Text("移除") }
                                }
                            }
                        }
                    }
                }
                Text("图片间距：${spacing.toInt()} px", fontSize = 12.sp)
                Slider(value = spacing, onValueChange = { spacing = it; savedResult = null; status = "" },
                    valueRange = 0f..80f, enabled = !busy)
                Text("背景颜色", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = background == 0xFFFFFFFF.toInt(),
                        onClick = { background = 0xFFFFFFFF.toInt(); savedResult = null; status = "" }, label = { Text("白色") })
                    FilterChip(selected = background == 0xFF202020.toInt(),
                        onClick = { background = 0xFF202020.toInt(); savedResult = null; status = "" }, label = { Text("深灰") })
                    FilterChip(selected = background == 0xFFE8E8E8.toInt(),
                        onClick = { background = 0xFFE8E8E8.toInt(); savedResult = null; status = "" }, label = { Text("浅灰") })
                }
                if (busy) Text("正在逐张解码并拼接，请保持应用打开…", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                if (status.isNotBlank()) Text(status, fontSize = 12.sp,
                    color = if (savedResult == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                savedResult?.let { result ->
                    Text("已保存：${result.width} × ${result.height} · ${formatBytes(result.bytes)}",
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Pictures/ImageBatchBox/Composed", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { onShare(result.uri) }, modifier = Modifier.fillMaxWidth()) { Text("分享拼接结果") }
                }
                Button(onClick = {
                    scope.launch {
                        busy = true; status = ""; savedResult = null
                        try {
                            val result = onStitch(direction, spacing.toInt(), background)
                            savedResult = result
                            status = "拼接完成，已写入本地图片库。"
                        } catch (error: Exception) {
                            status = error.message ?: "拼接失败，请检查图片文件。"
                        } finally { busy = false }
                    }
                }, enabled = !busy && uris.size in 2..30, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "正在拼接…" else "生成并保存长图")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") }
                    Spacer(Modifier.width(8.dp))
                    Text("内存限制：自动缩放超大输出", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 0L) return "大小未知"
    if (bytes < 1024L) return "$bytes B"
    if (bytes < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
}
