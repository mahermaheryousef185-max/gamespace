package com.example.gamespace.overlay

import android.app.*
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.gamespace.boost.GameBooster
import com.example.gamespace.state.OverlayState
import com.example.gamespace.state.PowerMode
import com.example.gamespace.ui.*
import kotlinx.coroutines.*

class OverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    companion object {
        private const val CHANNEL = "gamespace"
    }

    private val registry = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var wm: WindowManager
    private lateinit var panelLp: WindowManager.LayoutParams
    private var panel: ComposeView? = null
    private var cross: ComposeView? = null
    private var started = false

    override fun onCreate() {
        super.onCreate()
        OverlayState.init(this)
        ssc.performAttach()
        ssc.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (started) return START_NOT_STICKY
        started = true
        OverlayState.serviceRunning.value = true

        createChannel()
        ServiceCompat.startForeground(
            this, 1, buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        registry.currentState = Lifecycle.State.RESUMED
        addPanel()
        addCrosshairWindow()
        return START_NOT_STICKY
    }

    private fun newComposeView() = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@OverlayService)
        setViewTreeSavedStateRegistryOwner(this@OverlayService)
        setViewTreeViewModelStoreOwner(this@OverlayService)
    }

    private fun baseParams(w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT
    )

    private fun addPanel() {
        panelLp = baseParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT, true
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 16; y = 140 }

        val view = newComposeView()
        view.setContent {
            var expanded by remember { mutableStateOf(false) }
            val mode by OverlayState.mode.collectAsState()
            val chOn by OverlayState.crosshairOn.collectAsState()
            val cleaning by OverlayState.cleaning.collectAsState()
            var temp by remember { mutableStateOf(0f) }

            LaunchedEffect(Unit) {
                while (true) {
                    val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
                    delay(2000)
                }
            }

            if (!expanded) {
                // أيقونة عائمة صغيرة قابلة للسحب
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(Color(0xE614141C))
                        .border(2.dp, NeonRed, CircleShape)
                        .pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                panelLp.x += drag.x.toInt()
                                panelLp.y += drag.y.toInt()
                                wm.updateViewLayout(view, panelLp)
                            }
                        }
                        .clickable { expanded = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text("GS", color = NeonRed, fontWeight = FontWeight.Black, fontSize = 14.sp)
                }
            } else {
                // لوحة التحكم الجانبية
                Column(
                    Modifier.width(240.dp).clip(RoundedCornerShape(16.dp))
                        .background(Color(0xF2121218)).border(1.5.dp, NeonRed, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("GAME SPACE", color = NeonRed, fontWeight = FontWeight.Black, fontSize = 14.sp)
                        Text("${"%.1f".format(temp)}°C", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("✕", color = Color.White, fontSize = 16.sp, modifier = Modifier.clickable { expanded = false }.padding(4.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ModeChip(Modifier.weight(1f), "متوازن", "عادي", mode == PowerMode.BALANCED, NeonCyan) {
                            OverlayState.setMode(PowerMode.BALANCED)
                            GameBooster.restoreRefreshRate(this@OverlayService)
                        }
                        ModeChip(Modifier.weight(1f), "أداء", "120Hz", mode == PowerMode.PERFORMANCE, NeonAmber) {
                            OverlayState.setMode(PowerMode.PERFORMANCE)
                            GameBooster.forceRefreshRate(this@OverlayService, 120f)
                        }
                        ModeChip(Modifier.weight(1f), "الوحش", "Max", mode == PowerMode.DIABLO, NeonRed) {
                            OverlayState.setMode(PowerMode.DIABLO)
                            GameBooster.forceRefreshRate(this@OverlayService, 120f)
                        }
                    }

                    Button(
                        onClick = { scope.launch { GameBooster.cleanAndReport(this@OverlayService) } },
                        enabled = !cleaning, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
                    ) {
                        Text(if (cleaning) "جارٍ التنظيف..." else "تنظيف الرام الآن", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Row(Modifier.fillMaxWidth().clickable { OverlayState.crosshairOn.value = !chOn },
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("نقطة التصويب", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(if (chOn) "مفعّلة ✓" else "مطفأة", color = if (chOn) NeonGreen else TextDim, fontSize = 12.sp)
                    }
                    if (chOn) CrosshairControls()

                    Text("إغلاق الشريط العائم", color = NeonRed, fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).clickable { stopSelf() }.padding(top = 4.dp))
                }
            }
        }
        panel = view
        wm.addView(view, panelLp)
    }

    private fun addCrosshairWindow() {
        val v = newComposeView()
        v.setContent {
            val on by OverlayState.crosshairOn.collectAsState()
            val col by OverlayState.crosshairColor.collectAsState()
            val sz by OverlayState.crosshairSize.collectAsState()
            if (on) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CrosshairView(Color(col), sz)
                }
            }
        }
        wm.addView(v, baseParams(180, 180, false).apply { gravity = Gravity.CENTER })
        cross = v
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Game Space", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification =
