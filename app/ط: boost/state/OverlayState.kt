package com.example.gamespace.state

import android.content.Context
import android.content.SharedPreferences
import com.example.gamespace.monitor.SystemStats
import kotlinx.coroutines.flow.MutableStateFlow

enum class PowerMode { BALANCED, PERFORMANCE, DIABLO }

/**package com.example.gamespace.boost

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import com.example.gamespace.state.OverlayState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class KnownGame(val pkg: String, val label: String)

val KNOWN_GAMES = listOf(
    KnownGame("com.tencent.ig", "PUBG (عالمية)"),
    KnownGame("com.pubg.krmobile", "PUBG (كورية)"),
    KnownGame("com.vng.pubgmobile", "PUBG (فيتنامية)"),
    KnownGame("com.rekoo.pubgm", "PUBG (تايوانية)"),
    KnownGame("com.pubg.imobile", "BGMI (الهند)"),
    KnownGame("com.tencent.iglite", "PUBG Lite")
)

/** عمليات تعمل بدون روت: تنظيف الرام، تثبيت معدل التحديث، تشغيل اللعبة. */
object GameBooster {

    data class CleanResult(val cleaned: Int, val freedMb: Long)

    private const val PEAK = "peak_refresh_rate"
    private const val MIN = "min_refresh_rate"

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("gamespace", Context.MODE_PRIVATE)

    // ---------- الألعاب ----------
    fun isInstalled(ctx: Context, pkg: String) =
        runCatching { ctx.packageManager.getApplicationInfo(pkg, 0); true }.getOrDefault(false)

    fun appLabel(ctx: Context, pkg: String): String = runCatching {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** الألعاب المعروفة المثبتة + الألعاب التي أضافها المستخدم. */
    fun detectGames(ctx: Context): List<KnownGame> {
        val known = KNOWN_GAMES.filter { isInstalled(ctx, it.pkg) }
        val custom = OverlayState.customGames.value
            .filter { p -> known.none { it.pkg == p } && isInstalled(ctx, p) }
            .map { KnownGame(it, appLabel(ctx, it)) }
        return known + custom
    }

    fun launch(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return true
    }

    // ---------- تنظيف الرام ----------
    fun protectedPackages(ctx: Context): Set<String> {
        val set = mutableSetOf(
            ctx.packageName, "com.android.systemui", "com.android.phone", "com.google.android.gms"
        )
        set += KNOWN_GAMES.map { it.pkg }
        set += OverlayState.customGames.value
        OverlayState.game.value?.let { set += it }
        ctx.packageManager
            .resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName?.let { set += it }
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')?.let { set += it }
        ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { set += it }
        Telephony.Sms.getDefaultSmsPackage(ctx)?.let { set += it }
        return set
    }

    /**
     * يطلب من النظام إنهاء عمليات الخلفية لتطبيقات المستخدم (killBackgroundProcesses).
     * لا يغلق التطبيقات الظاهرة ولا تطبيقات النظام، وقد يعيد النظام تشغيل بعضها.
     */
    suspend fun cleanRam(ctx: Context): CleanResult = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val am = app.getSystemService(ActivityManager::class.java)
        fun avail(): Long {
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi); return mi.availMem
        }
        val before = avail()
        val keep = protectedPackages(app)
        val sysFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        val targets = app.packageManager.getInstalledApplications(0)
            .filter { (it.flags and sysFlags) == 0 }
            .map { it.packageName }
            .filter { it !in keep }
        targets.forEach { am.killBackgroundProcesses(it) }
        delay(1500)
        CleanResult(targets.size, ((avail() - before) / (1024 * 1024)).coerceAtLeast(0))
    }

    suspend fun cleanAndReport(ctx: Context) {
        if (OverlayState.cleaning.value) return
        OverlayState.cleaning.value = true
        try {
            val r = cleanRam(ctx)
            OverlayState.cleanMsg.value = "تم تنظيف ${r.cleaned} تطبيق • الرام الحرة +${r.freedMb} MB"
        } finally {
            OverlayState.cleaning.value = false
        }
    }

    // ---------- معدل التحديث (يتطلب صلاحية «تعديل إعدادات النظام») ----------
    fun canWriteSettings(ctx: Context) = Settings.System.canWrite(ctx)

    fun forceRefreshRate(ctx: Context, hz: Float = 120f): Boolean {
        if (!Settings.System.canWrite(ctx)) return false
        val p = prefs(ctx)
        return runCatching {
            val cr = ctx.contentResolver
            if (!p.getBoolean("rr_forced", false)) {
                p.edit()
                    .putFloat("rr_peak", Settings.System.getFloat(cr, PEAK, 0f))
                    .putFloat("rr_min", Settings.System.getFloat(cr, MIN, 0f))
                    .putBoolean("rr_forced", true).apply()
            }
            Settings.System.putFloat(cr, PEAK, hz)
            Settings.System.putFloat(cr, MIN, hz)
            true
        }.getOrDefault(false)
    }

    fun restoreRefreshRate(ctx: Context) {
        val p = prefs(ctx)
        if (!p.getBoolean("rr_forced", false)) return
        runCatching {
            val cr = ctx.contentResolver
            Settings.System.putFloat(cr, PEAK, p.getFloat("rr_peak", 0f))
            Settings.System.putFloat(cr, MIN, p.getFloat("rr_min", 0f))
        }
        p.edit().putBoolean("rr_forced", false).apply()
    }
}

 * حالة مشتركة بين الشاشة الرئيسية والخدمة العائمة (نفس العملية).
 * الإعدادات الدائمة تُحفظ في SharedPreferences؛ الوضع (mode) لا يُحفظ عمدًا
 * حتى يبدأ التطبيق دائمًا بوضع «متوازن».
 */
object OverlayState {
    val mode = MutableStateFlow(PowerMode.BALANCED)
    val game = MutableStateFlow<String?>(null)
    val customGames = MutableStateFlow<Set<String>>(emptySet())

    val crosshairOn = MutableStateFlow(false)
    val crosshairColor = MutableStateFlow(0xFFFF1744.toInt())
    val crosshairSize = MutableStateFlow(28)

    val stats = MutableStateFlow(SystemStats())
    val cleaning = MutableStateFlow(false)
    val cleanMsg = MutableStateFlow<String?>(null)
    val serviceRunning = MutableStateFlow(false)

    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("gamespace", Context.MODE_PRIVATE)
        prefs = p
        game.value = p.getString("game", null)
        crosshairColor.value = p.getInt("ch_color", crosshairColor.value)
        crosshairSize.value = p.getInt("ch_size", crosshairSize.value)
        customGames.value = HashSet(p.getStringSet("custom_games", emptySet()) ?: emptySet())
    }

    fun overlayEnabled(): Boolean = prefs?.getBoolean("overlay_enabled", true) ?: true
    fun setOverlayEnabled(v: Boolean) { prefs?.edit()?.putBoolean("overlay_enabled", v)?.apply() }

    fun setMode(m: PowerMode) { mode.value = m }

    fun setGame(pkg: String?) {
        game.value = pkg
        prefs?.edit()?.putString("game", pkg)?.apply()
    }

    fun setCrosshairColor(c: Int) {
        crosshairColor.value = c
        prefs?.edit()?.putInt("ch_color", c)?.apply()
    }

    fun setCrosshairSize(s: Int) {
        crosshairSize.value = s
        prefs?.edit()?.putInt("ch_size", s)?.apply()
    }

    fun toggleCustom(pkg: String) {
        val n = customGames.value.toMutableSet()
        if (!n.add(pkg)) n.remove(pkg)
        customGames.value = n
        prefs?.edit()?.putStringSet("custom_games", HashSet(n))?.apply()
    }
}
