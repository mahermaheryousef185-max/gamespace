package com.example.gamespace.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.gamespace.monitor.SystemMonitor
import com.example.gamespace.monitor.SystemStats
import com.example.gamespace.root.PowerMode
import com.example.gamespace.root.RootManager
import com.example.gamespace.ui.OverlayPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * الـ Service لا يملك Lifecycle خاصًا بـ Compose، لذلك ننفّذ
 * LifecycleOwner + SavedStateRegistryOwner + ViewModelStoreOwner يدويًا.
 */
class OverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    companion object {
        const val EXTRA_GAME = "game"
        const val EXTRA_MODE = "mode"
        private const val CHANNEL = "gamespace"
        private const val TEMP_CPU_LIMIT = 90f   // حد الأمان: يرجع للتوازن تلقائيًا
        private const val TEMP_BAT_LIMIT = 46f
    }

    private val registry = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val stats = MutableStateFlow(SystemStats())
    private val mode = MutableStateFlow(PowerMode.PERFORMANCE)
    private val crosshairOn = MutableStateFlow(false)

    private lateinit var wm: WindowManager
    private lateinit var monitor: SystemMonitor
    private lateinit var panelLp: WindowManager.LayoutParams
    private var panel: ComposeView? = null
    private var cross: ComposeView? = null
    private var game = "com.tencent.ig"
    private var started = false

    override fun onCreate() {
        super.onCreate()
        ssc.performAttach()
        ssc.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        monitor = SystemMonitor(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (started) return START_NOT_STICKY
        started = true
        game = intent?.getStringExtra(EXTRA_GAME) ?: game
        intent?.getStringExtra(EXTRA_MODE)
            ?.let { runCatching { PowerMode.valueOf(it) }.getOrNull() }
            ?.let { mode.value = it }

        createChannel()
        ServiceCompat.startForeground(
            this, 1, buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        registry.currentState = Lifecycle.State.RESUMED
        addPanel()

        scope.launch {
            if (!RootManager.enterGameMode(applicationContext, game, mode.value)) {
                stopSelf(); return@launch
            }
            delay(6000)                       // انتظر تشغيل اللعبة ثم احمِ عملياتها
            RootManager.protectGameProcess(game)
            while (isActive) {
                val s = monitor.sample(game)
                stats.value = s
                if ((s.cpuTemp >= TEMP_CPU_LIMIT || s.batteryTemp >= TEMP_BAT_LIMIT)
                    && mode.value != PowerMode.BALANCED
                ) setMode(PowerMode.BALANCED)
                delay(1000)
            }
        }
        return START_NOT_STICKY
    }

    private fun setMode(m: PowerMode) {
        mode.value = m
        scope.launch { RootManager.applyMode(m) }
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
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 24; y = 120 }

        val view = newComposeView()
        view.setContent {
            val s by stats.collectAsState()
            val m by mode.collectAsState()
            val c by crosshairOn.collectAsState()
            OverlayPanel(
                s = s, mode = m, crosshair = c,
                onMode = ::setMode,
                onCrosshair = ::toggleCrosshair,
                onDrag = { dx, dy ->
                    panelLp.x += dx.toInt(); panelLp.y += dy.toInt()
                    wm.updateViewLayout(view, panelLp)
                },
                onStop = { stopSelf() }
            )
        }
        panel = view
        wm.addView(view, panelLp)
    }

    /** نقطة تصويب في منتصف الشاشة لا تعترض اللمس (FLAG_NOT_TOUCHABLE). */
    private fun toggleCrosshair() {
        val existing = cross
        if (existing == null) {
            val v = newComposeView()
            v.setContent {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2, size.height / 2)
                    drawCircle(Color.Red, radius = 4f, center = c)
                    drawCircle(Color.Red, radius = 14f, center = c, style = Stroke(2f))
                }
            }
            wm.addView(v, baseParams(120, 120, false).apply { gravity = Gravity.CENTER })
            cross = v
            crosshairOn.value = true
        } else {
            wm.removeView(existing); cross = null; crosshairOn.value = false
        }
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Game Space", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Game Space")
            .setContentText("وضع اللعب مفعّل")
            .build()

    override fun onDestroy() {
        scope.cancel()
        panel?.let { wm.removeView(it) }
        cross?.let { wm.removeView(it) }
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
        // استعادة الإعدادات الأصلية خارج نطاق الـ scope الملغى
        CoroutineScope(Dispatchers.IO).launch { RootManager.exitGameMode() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
