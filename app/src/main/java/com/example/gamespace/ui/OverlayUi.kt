package com.example.gamespace.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gamespace.monitor.SystemStats
import com.example.gamespace.root.PowerMode

private val Bg = Color(0xE6101418)

@Composable
fun OverlayPanel(
    s: SystemStats,
    mode: PowerMode,
    crosshair: Boolean,
    onMode: (PowerMode) -> Unit,
    onCrosshair: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onStop: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val drag = Modifier.pointerInput(Unit) {
        detectDragGestures { change, d -> change.consume(); onDrag(d.x, d.y) }
    }

    if (!expanded) {
        Box(
            Modifier.then(drag).clip(RoundedCornerShape(12.dp)).background(Bg)
                .clickable { expanded = true }.padding(horizontal = 10.dp, vertical = 6.dp)
        ) { Text("${s.fps} FPS", color = Color(0xFF4CFF7A), fontSize = 12.sp) }
        return
    }

    Column(
        Modifier.width(220.dp).clip(RoundedCornerShape(16.dp)).background(Bg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.then(drag).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Game Space", color = Color.White, fontSize = 13.sp)
            Text("▾", color = Color.White, modifier = Modifier.clickable { expanded = false })
        }
        Stat("FPS", "${s.fps}", Color(0xFF4CFF7A))
        Stat("CPU", "${s.cpuLoad}%  ${"%.0f".format(s.cpuTemp)}°C", tempColor(s.cpuTemp, 80f, 90f))
        Stat("GPU", "${"%.0f".format(s.gpuTemp)}°C", tempColor(s.gpuTemp, 80f, 90f))
        Stat("BAT", "${"%.1f".format(s.batteryTemp)}°C", tempColor(s.batteryTemp, 40f, 45f))
        s.coreFreqsMhz.chunked(4).forEach { row ->
            Text(row.joinToString("  ") { "$it" }, color = Color(0xFFB0BEC5), fontSize = 10.sp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(PowerMode.BALANCED to "متوازن", PowerMode.PERFORMANCE to "أداء", PowerMode.DIABLO to "Diablo")
                .forEach { (m, label) ->
                    Button(
                        onClick = { onMode(m) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (m == mode) Color(0xFFE53935) else Color(0xFF37474F)
                        )
                    ) { Text(label, fontSize = 11.sp, maxLines = 1) }
                }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("نقطة التصويب", color = Color.White, fontSize = 12.sp)
            Switch(checked = crosshair, onCheckedChange = { onCrosshair() })
        }
        TextButton(onClick = onStop, modifier = Modifier.align(Alignment.End)) {
            Text("إيقاف", color = Color(0xFFFF8A80), fontSize = 12.sp)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color(0xFF90A4AE), fontSize = 12.sp)
        Text(value, color = color, fontSize = 12.sp)
    }
}

private fun tempColor(t: Float, warn: Float, hot: Float) = when {
    t >= hot -> Color(0xFFFF5252)
    t >= warn -> Color(0xFFFFC107)
    else -> Color(0xFF4CFF7A)
}
