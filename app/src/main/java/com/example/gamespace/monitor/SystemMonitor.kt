package com.example.gamespace.monitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SystemStats(
    val fps: Int = 0,
    val cpuLoad: Int = 0,
    val cpuTemp: Float = 0f,
    val gpuTemp: Float = 0f,
    val batteryTemp: Float = 0f,
    val coreFreqsMhz: List<Int> = emptyList()
)

class SystemMonitor(private val ctx: Context) {

    private var prevTotal = 0L
    private var prevIdle = 0L
    private var layer: String? = null

    // استدعاء واحد للروت لكل العينات (أسرع من استدعاءات متعددة)
    private val script = """
        head -n1 /proc/stat
        for c in /sys/devices/system/cpu/cpu[0-9]*; do echo "F ${'$'}(cat ${'$'}c/cpufreq/scaling_cur_freq 2>/dev/null || echo 0)"; done
        for z in /sys/class/thermal/thermal_zone*; do echo "T ${'$'}(cat ${'$'}z/type 2>/dev/null) ${'$'}(cat ${'$'}z/temp 2>/dev/null)"; done
    """.trimIndent()

    suspend fun sample(gamePkg: String? = null): SystemStats = withContext(Dispatchers.IO) {
        val lines = Shell.cmd(script).exec().out
        var load = 0
        val freqs = mutableListOf<Int>()
        var cpuT = 0f
        var gpuT = 0f

        for (l in lines) when {
            l.startsWith("cpu ") -> {
                val n = l.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
                if (n.size >= 5) {
                    val idle = n[3] + n[4]
                    val total = n.sum()
                    val dT = total - prevTotal
                    val dI = idle - prevIdle
                    if (prevTotal != 0L && dT > 0) load = (100 * (dT - dI) / dT).toInt()
                    prevTotal = total; prevIdle = idle
                }
            }
            l.startsWith("F ") -> freqs += (l.removePrefix("F ").trim().toLongOrNull() ?: 0L).div(1000).toInt()
            l.startsWith("T ") -> {
                val p = l.removePrefix("T ").trim().split(" ")
                val type = p.firstOrNull() ?: continue
                val raw = p.lastOrNull()?.toFloatOrNull() ?: continue
                val t = if (raw > 1000f) raw / 1000f else raw
                if (t in 1f..150f) when {
                    type.contains("gpu") -> gpuT = maxOf(gpuT, t)
                    type.contains("cpu") -> cpuT = maxOf(cpuT, t)
                }
            }
        }

        SystemStats(if (gamePkg != null) readFps(gamePkg) else 0, load, cpuT, gpuT, batteryTemp(), freqs)
    }

    private fun batteryTemp(): Float {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
    }

    /** يعدّ الإطارات المعروضة خلال آخر ثانية من طبقة اللعبة في SurfaceFlinger. */
    private fun readFps(pkg: String): Int {
        if (layer == null) {
            layer = Shell.cmd("dumpsys SurfaceFlinger --list").exec().out
                .filter { it.contains(pkg) }
                .let { l -> l.firstOrNull { it.startsWith("SurfaceView") } ?: l.firstOrNull() }
        }
        val name = layer ?: return 0
        val out = Shell.cmd("dumpsys SurfaceFlinger --latency '$name'").exec().out
        val ts = out.drop(1).mapNotNull {
            it.trim().split(Regex("\\s+")).getOrNull(1)?.toLongOrNull()
        }.filter { it > 0 && it != Long.MAX_VALUE }
        if (ts.size < 2) { layer = null; return 0 }   // أعد البحث عن الطبقة لاحقًا
        val last = ts.max()
        return ts.count { it > last - 1_000_000_000L }
    }
}
