package id.ringan.launcher

import android.content.Context
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Aturan nonton anak dari config.json bagian "parental", ditimpa pengaturan yang diubah di TV
 * (lihat [ParentSettings]).
 */
data class ParentalRules(
    val pin: String,
    /** Jatah nonton anak per hari (dihitung sejak jam bangun); 0 = tanpa batas. Setelah habis, lanjut hanya dengan PIN. */
    val limitMinutes: Int,
    /** Menit sejak tengah malam; null kalau tidak memakai jam tidur. */
    val bedtimeMinute: Int?,
    val wakeupMinute: Int,
    /** Pilihan pertama lama lanjut nonton setelah PIN. */
    val unlockMinutes: Int,
) {
    companion object {
        /** Nilai bawaan untuk kolom yang tidak diisi; PIN tetap wajib. */
        val DEFAULT = ParentalRules(
            pin = "",
            limitMinutes = 60,
            bedtimeMinute = 20 * 60 + 30,
            wakeupMinute = 6 * 60,
            unlockMinutes = 30,
        )
    }
}

enum class LockReason { LIMIT, BEDTIME }

/** Siapa yang sedang menonton. Ditanyakan setiap kali TV dinyalakan (lihat RemoteKeyService). */
enum class Viewer { NONE, PARENT, CHILD }

object Viewers {

    @Volatile
    private var cached: Viewer? = null

    fun current(context: Context): Viewer = cached ?: load(context)

    /** Untuk tempat tanpa context, misalnya [SettingsGuard]; NONE kalau belum pernah dibaca. */
    val currentOrNone: Viewer
        get() = cached ?: Viewer.NONE

    fun set(context: Context, viewer: Viewer) {
        cached = viewer
        prefs(context).edit().putString(KEY_VIEWER, viewer.name).apply()
    }

    private fun load(context: Context): Viewer {
        val name = prefs(context).getString(KEY_VIEWER, null)
        return (Viewer.values().firstOrNull { it.name == name } ?: Viewer.NONE).also { cached = it }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("viewer", Context.MODE_PRIVATE)

    private const val KEY_VIEWER = "current"
}

/**
 * Jam nonton anak. Yang dihitung hanya waktu anak menonton: layar menyala, Ringan tidak tampil, dan
 * bukan mode orang tua. Penghitungnya RemoteKeyService, karena hanya layanan itu yang terus hidup dan
 * boleh membawa Ringan ke depan. "Hari" anak dimulai pada jam bangun. Setelah jatah habis atau masuk
 * jam tidur, anak hanya bisa lanjut kalau orang tua memasukkan PIN; selama itu waktunya tidak dihitung.
 */
object Parental {

    /** Diisi MainActivity dan AllAppsActivity: true selama layar Ringan tampil. */
    @Volatile
    var boardVisible = false

    /** Dipanggil tiap 30 detik. Mengembalikan alasan kunci kalau anak sedang menonton saat waktunya habis. */
    fun tick(context: Context, rules: ParentalRules, elapsedMs: Long, interactive: Boolean): LockReason? {
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        val day = dayKey(now, rules.wakeupMinute)
        var used = if (prefs.getString(KEY_DAY, null) != day) 0L else prefs.getLong(KEY_USED, 0L)
        val watching = interactive && !boardVisible && Viewers.current(context) != Viewer.PARENT
        if (watching && now >= prefs.getLong(KEY_UNLOCK_UNTIL, 0L)) used += elapsedMs
        prefs.edit()
            .putString(KEY_DAY, day)
            .putLong(KEY_USED, used)
            .apply()
        return if (watching) lockReason(context, rules, now) else null
    }

    /** Alasan anak tidak boleh menonton sekarang, atau null (termasuk mode orang tua dan saat lanjut dengan PIN). */
    fun lockReason(context: Context, rules: ParentalRules?, now: Long = System.currentTimeMillis()): LockReason? {
        if (rules == null || Viewers.current(context) == Viewer.PARENT) return null
        val prefs = prefs(context)
        if (now < prefs.getLong(KEY_UNLOCK_UNTIL, 0L)) return null
        val today = prefs.getString(KEY_DAY, null) == dayKey(now, rules.wakeupMinute)
        return when {
            inBedtime(now, rules) -> LockReason.BEDTIME
            rules.limitMinutes > 0 && today && prefs.getLong(KEY_USED, 0L) >= rules.limitMinutes * MINUTE_MS ->
                LockReason.LIMIT
            else -> null
        }
    }

    fun usedTodayMinutes(context: Context, rules: ParentalRules): Int {
        val prefs = prefs(context)
        if (prefs.getString(KEY_DAY, null) != dayKey(System.currentTimeMillis(), rules.wakeupMinute)) return 0
        return (prefs.getLong(KEY_USED, 0L) / MINUTE_MS).toInt()
    }

    /** PIN benar: anak boleh lanjut sampai [until]; selama itu waktunya tidak dihitung. */
    fun unlock(context: Context, until: Long) {
        prefs(context).edit().putLong(KEY_UNLOCK_UNTIL, until).apply()
    }

    /** Sampai kapan anak boleh lanjut setelah PIN; 0 kalau tidak sedang dibuka. */
    fun unlockedUntil(context: Context): Long =
        prefs(context).getLong(KEY_UNLOCK_UNTIL, 0L).takeIf { it > System.currentTimeMillis() } ?: 0L

    /** Jam bangun berikutnya: jatah baru dimulai, dan pilihan "lanjut sampai jam bangun". */
    fun nextWakeup(rules: ParentalRules): Long = nextMinuteOfDay(rules.wakeupMinute)

    /**
     * Menit sampai anak terkunci sendiri: sisa jatah hari ini atau waktu sampai jam tidur, mana yang
     * lebih dulu. Jatah hanya berkurang selama menonton. Null kalau tidak ada batas, mode orang tua,
     * sedang lanjut dengan PIN, atau sudah terkunci.
     */
    fun minutesUntilLock(context: Context, rules: ParentalRules, now: Long = System.currentTimeMillis()): Int? {
        if (lockReason(context, rules, now) != null || Viewers.current(context) == Viewer.PARENT) return null
        val prefs = prefs(context)
        if (now < prefs.getLong(KEY_UNLOCK_UNTIL, 0L)) return null
        val today = prefs.getString(KEY_DAY, null) == dayKey(now, rules.wakeupMinute)
        val left = mutableListOf<Long>()
        if (rules.limitMinutes > 0) {
            left += rules.limitMinutes * MINUTE_MS - if (today) prefs.getLong(KEY_USED, 0L) else 0L
        }
        rules.bedtimeMinute?.let { left += nextMinuteOfDay(it) - now }
        val ms = left.minOrNull() ?: return null
        return ((ms + MINUTE_MS - 1) / MINUTE_MS).toInt().coerceAtLeast(0)
    }

    /**
     * Sisa menit kalau tanda "waktu nonton hampir habis" perlu muncul sekarang, atau null. Tiap kunci
     * hanya diperingatkan sekali; jeda singkat di layar utama tidak memicu peringatan ulang.
     */
    fun lockWarningDue(context: Context, rules: ParentalRules): Int? {
        val minutes = minutesUntilLock(context, rules) ?: return null
        if (minutes !in 1..WARN_MINUTES) return null
        val lockAt = System.currentTimeMillis() + minutes * MINUTE_MS
        val prefs = prefs(context)
        if (kotlin.math.abs(lockAt - prefs.getLong(KEY_WARNED_LOCK, 0L)) < SAME_LOCK_MS) return null
        prefs.edit().putLong(KEY_WARNED_LOCK, lockAt).apply()
        return minutes
    }

    private fun inBedtime(now: Long, rules: ParentalRules): Boolean {
        val bed = rules.bedtimeMinute ?: return false
        val wake = rules.wakeupMinute
        val minute = minuteOfDay(now)
        return if (bed < wake) minute in bed until wake else minute >= bed || minute < wake
    }

    private fun minuteOfDay(millis: Long): Int = Calendar.getInstance().run {
        timeInMillis = millis
        get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE)
    }

    private fun nextMinuteOfDay(minute: Int): Long = Calendar.getInstance().run {
        val now = timeInMillis
        set(Calendar.HOUR_OF_DAY, minute / 60)
        set(Calendar.MINUTE, minute % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= now) add(Calendar.DAY_OF_MONTH, 1)
        timeInMillis
    }

    /** Tanggal "hari anak": dimulai pada jam bangun, bukan tengah malam. */
    private fun dayKey(now: Long, wakeupMinute: Int): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now - wakeupMinute * MINUTE_MS))

    private fun prefs(context: Context) = context.getSharedPreferences("parental", Context.MODE_PRIVATE)

    private const val MINUTE_MS = 60_000L
    private const val WARN_MINUTES = 5
    private const val SAME_LOCK_MS = 3 * MINUTE_MS
    private const val KEY_WARNED_LOCK = "warned_landing"
    private const val KEY_DAY = "day"
    private const val KEY_USED = "used_ms"
    private const val KEY_UNLOCK_UNTIL = "unlock_until"
}

/**
 * Setelan Android hanya bisa dibuka dengan PIN orang tua, karena dari situ layanan "Ringan: tombol
 * remote" bisa dimatikan dan semua kunci ikut lepas. Dalam mode orang tua tidak perlu PIN lagi; di luar
 * itu, PIN yang benar membuka Setelan selama [PASS_MS]. Tanpa PIN orang tua, Setelan terbuka seperti biasa.
 */
object SettingsGuard {

    val PACKAGES = setOf("com.android.tv.settings", "com.android.settings")

    @Volatile
    private var passUntil = 0L

    fun needsPin(): Boolean = RinganConfig.current.parental != null &&
        Viewers.currentOrNone != Viewer.PARENT &&
        SystemClock.elapsedRealtime() >= passUntil

    fun grant() {
        passUntil = SystemClock.elapsedRealtime() + PASS_MS
    }

    /** TV dimatikan: izin Setelan ikut berakhir. */
    fun revoke() {
        passUntil = 0L
    }

    private const val PASS_MS = 15 * 60_000L
}
