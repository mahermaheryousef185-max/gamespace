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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.gamespace.boost.GameBooster
import com.example.gamespace.overlay.OverlayService
import com.example.gamespace.state.OverlayState
import com.example.gamespace.state.PowerMode
import com.example.gamespace.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OverlayState.init(this)
        setContent {
            GameSpaceTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Home() }
            }
        }
    }
}

@Composable
private fun Home() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var ramUsed by remember { mutableStateOf(0L) }
    var ramTotal by remember { mutableStateOf(1L) }
    var batLevel by remember { mutableStateOf(0) }
    var batTemp by remember { mutableStateOf(0f) }
    var showPicker by remember { mutableStateOf(false) }

    val selectedGame by OverlayState.game.collectAsState()
    val customGames by OverlayState.customGames.collectAsState()
    val mode by OverlayState.mode.collectAsState()
    val crosshairOn by OverlayState.crosshairOn.collectAsState()
    val crosshairColor by OverlayState.crosshairColor.collectAsState()
    val crosshairSize by OverlayState.crosshairSize.collectAsState()
    val cleaning by OverlayState.cleaning.collectAsState()
    val cleanMsg by OverlayState.cleanMsg.collectAsState()
    val serviceRunning by OverlayState.serviceRunning.collectAsState()

    val games = remember(customGames) { GameBooster.detectGames(ctx) }
    LaunchedEffect(games) {
        if (selectedGame == null && games.isNotEmpty()) OverlayState.setGame(games.first().pkg)
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)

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
            delay(2000)
        }
    }

    fun startOverlayAndGame(launchGame: Boolean) {
        if (!overlayOk) {
            Toast.makeText(ctx, "فعّل صلاحية الظهور فوق التطبيقات ثم ارجع", Toast.LENGTH_LONG).show()
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            return
        }
        ctx.startForegroundService(Intent(ctx, OverlayService::class.java))
        if (launchGame) {
            val pkg = selectedGame ?: games.firstOrNull()?.pkg
            if (pkg != null && GameBooster.launch(ctx, pkg)) {
                scope.launch { GameBooster.cleanAndReport(ctx) }
            } else {
                Toast.makeText(ctx, "اختر لعبة مثبتة أولاً أو أضف لعبة من زر +", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val gb = 1024f * 1024f * 1024f
    val ramFrac = (ramUsed.toFloat() / ramTotal).coerceIn(0f, 1f)

    if (showPicker) GamePickerDialog { showPicker = false }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---- الترويسة ----
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("GAME SPACE", color = NeonRed, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Text("وضع الألعاب الاحترافي • شاومي", color = TextDim, fontSize = 13.sp)
            }
            val badgeCol = if (serviceRunning) NeonGreen else NeonCyan
            Text(
                if (serviceRunning) "العائم نشط ✓" else "جاهز",
                color = badgeCol, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.border(1.dp, badgeCol, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // ---- بطاقات الرام والبطارية ----
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(Modifier.weight(1f), "الذاكرة RAM",
                "${"%.1f".format(ramUsed / gb)} GB",
                "من ${"%.1f".format(ramTotal / gb)} GB", ramFrac, if (ramFrac > 0.85f) NeonRed else NeonCyan)
            StatCard(Modifier.weight(1f), "البطارية والحرارة",
                "$batLevel%", "${"%.1f".format(batTemp)}°C",
                batLevel / 100f, tempColor(batTemp, 40f, 45f))
        }

        // ---- زر تنظيف الرام السريع ----
        GameCard(accent = NeonCyan) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تنظيف الذاكرة وتخصيص الرام", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(cleanMsg ?: "إغلاق تطبيقات الخلفية غير الضرورية", color = TextDim, fontSize = 11.sp)
                }
                Button(
                    onClick = { scope.launch { GameBooster.cleanAndReport(ctx) } },
                    enabled = !cleaning,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
                ) {
                    Text(if (cleaning) "جارٍ..." else "تنظيف الآن", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // ---- مكتبة الألعاب + زر الإضافة ----
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("الألعاب (${games.size})")
            OutlinedButton(onClick = { showPicker = true }) {
                Text("+ إضافة لعبة", color = NeonCyan, fontWeight = FontWeight.Bold)
            }
        }
        if (games.isEmpty()) {
            GameCard(accent = NeonAmber) {
                Text("لم يتم العثور على نسخ ببجي. اضغط «+ إضافة لعبة» لإضافة أي لعبة مثبتة على هاتفك.", color = Color.White, fontSize = 13.sp)
            }
        } else {
            games.chunked(2).forEach { rowGames ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowGames.forEach { g ->
                        ModeChip(Modifier.weight(1f), g.label, "جاهزة للتشغيل", selectedGame == g.pkg, NeonCyan) {
                            OverlayState.setGame(g.pkg)
                        }
                    }
                    if (rowGames.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // ---- وضع الأداء ----
        SectionTitle("وضع الأداء")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeChip(Modifier.weight(1f), "متوازن", "توفير حرارة", mode == PowerMode.BALANCED, NeonCyan) {
                OverlayState.setMode(PowerMode.BALANCED)
                GameBooster.restoreRefreshRate(ctx)
            }
            ModeChip(Modifier.weight(1f), "أداء عالٍ", "120Hz", mode == PowerMode.PERFORMANCE, NeonAmber) {
                OverlayState.setMode(PowerMode.PERFORMANCE)
                if (!GameBooster.forceRefreshRate(ctx, 120f) && !GameBooster.canWriteSettings(ctx)) {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                }
            }
            ModeChip(Modifier.weight(1f), "الوحش", "120Hz + تنظيف", mode == PowerMode.DIABLO, NeonRed) {
                OverlayState.setMode(PowerMode.DIABLO)
                GameBooster.forceRefreshRate(ctx, 120f)
                scope.launch { GameBooster.cleanAndReport(ctx) }
            }
        }

        // ---- نقطة التصويب (Crosshair) ----
        SectionTitle("نقطة التصويب (Aim Crosshair)")
        GameCard(accent = NeonRed) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("إظهار نقطة التصويب", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("تظهر في منتصف الشاشة فوق اللعبة عند تشغيل الشريط العائم", color = TextDim, fontSize = 11.sp)
                }
                Switch(checked = crosshairOn, onCheckedChange = { OverlayState.crosshairOn.value = it })
            }
            Row(
                Modifier.fillMaxWidth().height(80.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CrosshairView(Color(crosshairColor), crosshairSize)
            }
            CrosshairControls()
        }

        // ---- أزرار التشغيل ----
        Button(
            onClick = { startOverlayAndGame(launchGame = false) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = NeonRed, contentColor = Color.White)
        ) {
            Text(if (serviceRunning) "الشريط العائم يعمل ✓" else "تشغيل الشريط العائم", fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = { startOverlayAndGame(launchGame = true) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
        ) {
            Text("تنظيف الرام + تشغيل اللعبة", fontWeight = FontWeight.Bold)
        }
        if (serviceRunning) {
            OutlinedButton(
                onClick = { ctx.stopService(Intent(ctx, OverlayService::class.java)) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("إيقاف الشريط العائم", color = NeonRed, fontWeight = FontWeight.Bold)
            }
        }

        Text(
            "يعمل التطبيق بدون روت: تنظيف الرام عبر النظام، تثبيت معدل التحديث (يحتاج صلاحية تعديل إعدادات النظام)، " +
                "ولوحة عائمة مع نقطة تصويب. على شاومي فعّل أيضًا «النوافذ المنبثقة أثناء العمل في الخلفية» " +
                "و«بدء التشغيل التلقائي» من إعدادات التطبيق.",
            color = TextDim, fontSize = 11.sp
        )
        Spacer(Modifier.height(24.dp))
    }
}
