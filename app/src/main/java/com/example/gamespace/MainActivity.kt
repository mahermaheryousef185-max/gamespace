package com.example.gamespace

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.gamespace.overlay.OverlayService
import com.example.gamespace.root.RootManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Home() } }
    }
}

@Composable
private fun Home() {
    val ctx = LocalContext.current
    var rooted by remember { mutableStateOf<Boolean?>(null) }
    var game by remember { mutableStateOf("com.tencent.ig") }
    LaunchedEffect(Unit) { rooted = RootManager.hasRoot() }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Game Space", style = MaterialTheme.typography.headlineMedium)
        Text(when (rooted) { null -> "جارٍ فحص الروت..."; true -> "الروت: متاح ✓"; false -> "الروت: غير متاح ✗" })

        listOf("com.tencent.ig" to "PUBG Mobile (Global)", "com.pubg.imobile" to "BGMI").forEach { (pkg, label) ->
            Row(Modifier.fillMaxWidth().selectable(game == pkg) { game = pkg }) {
                RadioButton(selected = game == pkg, onClick = { game = pkg })
                Text(label, Modifier.align(androidx.compose.ui.Alignment.CenterVertically))
            }
        }

        Button(enabled = rooted == true, onClick = {
            if (!Settings.canDrawOverlays(ctx)) {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")))
            } else {
                ctx.startForegroundService(Intent(ctx, OverlayService::class.java)
                    .putExtra(OverlayService.EXTRA_GAME, game))
                ctx.packageManager.getLaunchIntentForPackage(game)?.let { ctx.startActivity(it) }
            }
        }) { Text("تفعيل وضع اللعب وتشغيل اللعبة") }
    }
}
