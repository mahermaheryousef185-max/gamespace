package com.example.gamespace.root

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PowerMode { BALANCED, PERFORMANCE, DIABLO }

/**
 * كل أوامر الروت في مكان واحد. كل تعديل يحفظ القيمة الأصلية أولًا
 * لتتم استعادتها بدقة عند الخروج.
 */
object RootManager {

    private const val CPU_GOV_GLOB = "/sys/devices/system/cpu/cpu[0-9]*/cpufreq/scaling_governor"
    private const val KGSL = "/sys/class/kgsl/kgsl-3d0"                       // Qualcomm فقط
    private const val THERMAL_SCONFIG = "/sys/class/thermal/thermal_message/sconfig" // Xiaomi/MIUI
    private const val LMK_MINFREE = "/sys/module/lowmemorykiller/parameters/minfree" // أندرويد قديم

    private val hwSaved = LinkedHashMap<String, String>()        // CPU / GPU / Thermal
    private val memSaved = LinkedHashMap<String, String>()       // الذاكرة
    private val settingsSaved = LinkedHashMap<String, String>()  // إعدادات النظام

    @Volatile var active = false
        private set

    // ---------- أدوات مساعدة ----------
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun sh(vararg cmds: String): Shell.Result = Shell.cmd(*cmds).exec()

    private fun read(path: String): String? {
        val r = sh("cat $path 2>/dev/null")
        return if (r.isSuccess) r.out.joinToString("\n").trim().ifEmpty { null } else null
    }

    private fun write(path: String, value: String, store: MutableMap<String, String>) {
        if (path !in store) read(path)?.let { store[path] = it }
        sh("echo $value > $path")
    }

    private fun restore(store: MutableMap<String, String>) {
        store.entries.toList().asReversed().forEach { (path, v) -> sh("echo $v > $path") }
        store.clear()
    }

    // ---------- الروت ----------
    suspend fun hasRoot(): Boolean = io { Shell.getShell().isRoot }

    // ---------- CPU ----------
    private fun setCpuGovernor(gov: String) {
        sh("ls -d $CPU_GOV_GLOB").out.filter { it.isNotBlank() }.forEach { write(it.trim(), gov, hwSaved) }
    }

    // ---------- GPU (Qualcomm) ----------
    private fun boostGpu(extreme: Boolean) {
        val freqs = read("$KGSL/devfreq/available_frequencies")
            ?.split(" ")?.mapNotNull { it.toLongOrNull() } ?: return   // ليس Qualcomm: تجاهل
        if (freqs.isEmpty()) return
        val max = freqs.max()
        write("$KGSL/devfreq/governor", "performance", hwSaved)
        write("$KGSL/devfreq/max_freq", max.toString(), hwSaved)
        write("$KGSL/devfreq/min_freq", max.toString(), hwSaved)
        if (extreme) {
            listOf("force_clk_on", "force_bus_on", "force_rail_on", "force_no_nap")
                .forEach { write("$KGSL/$it", "1", hwSaved) }
        }
    }

    // ---------- Thermal override (Xiaomi) ----------
    private fun thermalGameProfile() {
        if (read(THERMAL_SCONFIG) != null) write(THERMAL_SCONFIG, "10", hwSaved)
    }

    suspend fun applyMode(mode: PowerMode) = io {
        restore(hwSaved)                       // ابدأ من الحالة الأصلية دائمًا
        when (mode) {
            PowerMode.BALANCED -> Unit
            PowerMode.PERFORMANCE -> { setCpuGovernor("performance"); boostGpu(false) }
            PowerMode.DIABLO -> { setCpuGovernor("performance"); boostGpu(true); thermalGameProfile() }
        }
    }

    // ---------- RAM والعمليات ----------
    fun protectedPackages(ctx: Context, game: String): Set<String> {
        val set = mutableSetOf(game, ctx.packageName, "com.android.systemui",
            "com.android.phone", "com.google.android.gms")
        ctx.packageManager
            .resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName?.let { set.add(it) }
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')?.let { set.add(it) }
        ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { set.add(it) }
        Telephony.Sms.getDefaultSmsPackage(ctx)?.let { set.add(it) }
        return set
    }

    /** يغلق تطبيقات المستخدم فقط (-3) ويترك تطبيقات النظام والمحمية. */
    suspend fun killBackgroundApps(protected: Set<String>): Int = io {
        val pkgs = sh("pm list packages -3").out
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() && it !in protected }
        if (pkgs.isNotEmpty()) Shell.cmd(*pkgs.map { "am force-stop $it" }.toTypedArray()).exec()
        pkgs.size
    }

    suspend fun dropCaches() = io { sh("sync", "echo 3 > /proc/sys/vm/drop_caches") }

    /** تعديل minfree يعمل فقط على الأنوية القديمة؛ في الحديث يتم تجاهله. */
    suspend fun tuneLowMemoryKiller() = io {
        if (read(LMK_MINFREE) != null) write(LMK_MINFREE, "18432,23040,27648,32256,55296,80640", memSaved)
    }

    /** يجعل النظام يتجنب قتل عمليات اللعبة. استدعها بعد تشغيل اللعبة بثوانٍ. */
    suspend fun protectGameProcess(pkg: String) = io {
        sh("pidof $pkg").out.firstOrNull()?.trim()?.split(" ")?.filter { it.isNotEmpty() }
            ?.forEach { pid -> sh("echo -900 > /proc/$pid/oom_score_adj") }
    }

    // ---------- معدل التحديث ----------
    suspend fun forceRefreshRate(hz: Float = 120f) = io {
        listOf("peak_refresh_rate", "min_refresh_rate").forEach { key ->
            if (key !in settingsSaved)
                settingsSaved[key] = sh("settings get system $key").out.firstOrNull()?.trim() ?: "null"
            sh("settings put system $key $hz")
        }
    }

    private fun restoreRefreshRate() {
        settingsSaved.forEach { (k, v) ->
            if (v == "null") sh("settings delete system $k") else sh("settings put system $k $v")
        }
        settingsSaved.clear()
    }

    // ---------- الدخول والخروج ----------
    suspend fun enterGameMode(ctx: Context, game: String, mode: PowerMode): Boolean {
        if (!hasRoot()) return false
        killBackgroundApps(protectedPackages(ctx, game))
        dropCaches()
        tuneLowMemoryKiller()
        forceRefreshRate(120f)
        applyMode(mode)
        active = true
        return true
    }

    suspend fun exitGameMode() = io {
        restore(hwSaved)
        restore(memSaved)
        restoreRefreshRate()
        active = false
    }
}
