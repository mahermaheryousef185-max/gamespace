package com.example.gamespace

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.gamespace.monitor.SystemMonitor
import com.example.gamespace.monitor.SystemStats
import com.example.gamespace.overlay.OverlayService
import com.example.gamespace.root.PowerMode
import com.example.gamespace.root.RootManager
import com.example.gamespace.ui.*
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GameSpaceTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Home() }
            }
        }
    }
}

private data class Game(val pkg: String, val label: String)
private val GAMES = listOf(Game("com.tencent.ig", "PUBG Mobile"), Game("com.pubg.imobile", "BGMI"))

@Composable
private fun Home() {
    val ctx = LocalContext.current
    val monitor = remember { SystemMonitor(ctx.applicationContext) }

    var rooted by remember { mutableStateOf<Boolean?>(null) }
    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var stats by remember { mutableStateOf(SystemStats()) }
    var ramUsed by remember { mutableStateOf(0L) }
    var ramTotal by remember { mutableStateOf(1L) }
    var batLevel by remember { mutableStateOf(0) }
    var batTemp by remember { mutableStateOf(0f) }
    var game by remember { mutableStateOf(GAMES[0].pkg) }
    var mode by remember { mutableStateOf(PowerMode.PERFORMANCE) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        rooted = RootManager.hasRoot()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // تحديث حي كل ثانيتين
    LaunchedEffect(rooted) {
        while (true) {
            overlayOk = Settings.canDrawOverlays(ctx)
            val mi = ActivityManager.MemoryInfo()
            ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
            ramTotal = mi.totalMem.coerceAtLeast(1L)
            ramUsed = mi.totalMem - mi.availMem
            val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            batLevel = (b?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0) * 100 / scale.coerceAtLeast(1)
            batTemp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            if (rooted == true) stats = monitor.sample()
            delay(2000)
        }
    }

    fun start(launchGame: Boolean) {
        if (!overlayOk) {
            Toast.makeText(ctx, "فعّل صلاحية العرض فوق التطبيقات ثم ارجع", Toast.LENGTH_LONG).show()
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            return
        }
        ctx.startForegroundService(
            Intent(ctx, OverlayService::class.java)
                .putExtra(OverlayService.EXTRA_GAME, game)
                .putExtra(OverlayService.EXTRA_MODE, mode.name)
        )
        if (launchGame) {
            val i = ctx.packageManager.getLaunchIntentForPackage(game)
            if (i != null) ctx.startActivity(i)
            else Toast.makeText(ctx, "اللعبة غير مثبتة", Toast.LENGTH_SHORT).show()
        }
    }

    val gb = 1024f * 1024f * 1024f
    val ramFrac = (ramUsed.toFloat() / ramTotal).coerceIn(0f, 1f)
    val maxGhz = (stats.coreFreqsMhz.maxOrNull() ?: 0) / 1000f

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---- الترويسة ----
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("GAME SPACE", color = NeonRed, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Text("مركز تحسين الأداء", color = TextDim, fontSize = 13.sp)
            }
            val (txt, col) = when (rooted) {
                null -> "جارٍ الفحص" to NeonAmber
                true -> "ROOT ✓" to NeonGreen
                false -> "ROOT ✗" to NeonRed
            }
            Text(txt, color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.border(1.dp, col, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp))
        }

        if (rooted == false) {
            GameCard(accent = NeonRed) {
                Text("لم يتم منح صلاحية الروت. افتح تطبيق Magisk أو KernelSU وامنح Game Space الصلاحية ثم أعد فتح التطبيق.",
                    color = Color.White, fontSize = 13.sp)
            }
        }

        // ---- بطاقات الحالة ----
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(Modifier.weight(1f), "المعالج CPU",
                if (rooted == true) "${stats.cpuLoad}%" else "—",
                if (rooted == true) "${"%.0f".format(stats.cpuTemp)}°C  •  ${"%.2f".format(maxGhz)} GHz" else "يتطلب روت",
                (stats.cpuLoad / 100f).coerceIn(0f, 1f), NeonCyan)
            StatCard(Modifier.weight(1f), "الذاكرة RAM",
                "${"%.1f".format(ramUsed / gb)} GB",
                "من ${"%.1f".format(ramTotal / gb)} GB", ramFrac, if (ramFrac > 0.85f) NeonRed else NeonCyan)
        }
        StatCard(Modifier.fillMaxWidth(), "البطارية",
            "$batLevel%", "الحرارة ${"%.1f".format(batTemp)}°C",
            batLevel / 100f, tempColor(batTemp, 40f, 45f))

        // ---- اختيار اللعبة ----
        SectionTitle("اللعبة")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GAMES.forEach { g ->
                val installed = ctx.packageManager.getLaunchIntentForPackage(g.pkg) != null
                ModeChip(Modifier.weight(1f), g.label, if (installed) "مثبّتة" else "غير مثبّتة",
                    game == g.pkg, NeonCyan) { game = g.pkg }
            }
        }

        // ---- وضع الأداء ----
        SectionTitle("وضع الأداء")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeChip(Modifier.weight(1f), "متوازن", "توفير حرارة", mode == PowerMode.BALANCED, NeonCyan) { mode = PowerMode.BALANCED }
            ModeChip(Modifier.weight(1f), "أداء عالٍ", "CPU + GPU", mode == PowerMode.PERFORMANCE, NeonAmber) { mode = PowerMode.PERFORMANCE }
            ModeChip(Modifier.weight(1f), "الوحش", "Diablo", mode == PowerMode.DIABLO, NeonRed) { mode = PowerMode.DIABLO }
        }

        if (!overlayOk) {
            GameCard(accent = NeonAmber) {
                Text("صلاحية «العرض فوق التطبيقات» غير مفعّلة. اضغط زر التشغيل لفتح الإعدادات.", color = Color.White, fontSize = 13.sp)
            }
        }

        // ---- أزرار التشغيل ----
        Button(
            onClick = { start(true) }, enabled = rooted == true,
            modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonRed, contentColor = Color.White,
                disabledContainerColor = Color(0xFF3A3A44), disabledContentColor = TextDim)
        ) { Text("تشغيل اللعبة + الشريط العائم", fontSize = 16.sp, fontWeight = FontWeight.Bold) }

        OutlinedButton(
            onClick = { start(false) }, enabled = rooted == true,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.5.dp, if (rooted == true) NeonCyan else CardBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan, disabledContentColor = TextDim)
        ) { Text("تشغيل الشريط العائم فقط", fontSize = 15.sp) }

        TextButton(onClick = { ctx.stopService(Intent(ctx, OverlayService::class.java)) },
            modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("إيقاف وضع اللعب واستعادة الإعدادات", color = NeonRed)
        }
    }
}

// ================== مكونات مساعدة ==================

@Composable
private fun GameCard(modifier: Modifier = Modifier, accent: Color = NeonCyan, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(CardBg)
            .border(1.dp, accent.copy(alpha = 0.45f), shape).padding(14.dp),
        content = content
    )
}

@Composable
private fun StatCard(modifier: Modifier, title: String, value: String, sub: String, progress: Float, accent: Color) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(CardBg).border(1.dp, accent.copy(alpha = 0.45f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = TextDim, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = accent, trackColor = Color(0xFF2A2A33)
        )
        Text(sub, color = accent, fontSize = 12.sp)
    }
}

@Composable
private fun ModeChip(modifier: Modifier, title: String, sub: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) accent.copy(alpha = 0.18f) else CardBg)
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else CardBorder, shape)
            .clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = if (selected) accent else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(sub, color = TextDim, fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)

private fun tempColor(t: Float, warn: Float, hot: Float) = when {
    t >= hot -> NeonRed
    t >= warn -> NeonAmber
    else -> NeonCyan
}
