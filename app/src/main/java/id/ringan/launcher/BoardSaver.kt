package id.ringan.launcher

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/** Cuaca dan penerbangan terakhir yang diambil layar utama, supaya screensaver tidak mengambil ulang. */
object BoardData {
    @Volatile
    var weather: WeatherNow? = null

    @Volatile
    var flights: FlightBoards? = null
}

/**
 * Screensaver Ringan (view_saver.xml): jam besar, tanggal, cuaca, sholat berikutnya, dan tiga
 * penerbangan terdekat. Dipakai layar utama saat diam dan oleh [BoardDream]. Hemat dan aman untuk
 * layar: diperbarui sekali semenit, isinya bergeser sedikit tiap menit supaya tidak membekas, dan
 * selama jam tidur hanya jam redup yang tampil.
 */
class BoardSaver(root: View) {

    private val context = root.context
    private val handler = Handler(Looper.getMainLooper())
    private val content: View = root.findViewById(R.id.saver_content)
    private val clock: TextView = root.findViewById(R.id.saver_clock)
    private val date: TextView = root.findViewById(R.id.saver_date)
    private val info: View = root.findViewById(R.id.saver_info)
    private val weatherIcon: WeatherView = root.findViewById(R.id.saver_weather_icon)
    private val weatherText: TextView = root.findViewById(R.id.saver_weather)
    private val prayerText: TextView = root.findViewById(R.id.saver_prayer)
    private val flightsBox: View = root.findViewById(R.id.saver_flights)
    private val flightsTitle: TextView = root.findViewById(R.id.saver_flights_title)
    private val flightRows: List<TextView> = listOf(
        root.findViewById(R.id.saver_flight_1),
        root.findViewById(R.id.saver_flight_2),
        root.findViewById(R.id.saver_flight_3),
    )
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
    private var running = false

    private val minuteTick = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, untilNextMinute())
        }
    }

    init {
        // Animasi cuaca 20 fps semalaman tidak sepadan; ikon diam sudah cukup di screensaver.
        weatherIcon.animated = false
    }

    fun start() {
        if (running) return
        running = true
        update()
        handler.postDelayed(minuteTick, untilNextMinute())
        if (BoardData.weather == null) fetchWeather()
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
    }

    /** Screensaver sistem bisa berjalan sebelum papan sempat mengambil cuaca. */
    private fun fetchWeather() {
        val config = RinganConfig.current
        Thread {
            val weather = Weather.fetchOrNull(config.latitude, config.longitude) ?: return@Thread
            BoardData.weather = weather
            handler.post { if (running) update() }
        }.start()
    }

    private fun update() {
        val now = Calendar.getInstance()
        val config = RinganConfig.current
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        clock.text = clockFormat.format(now.time)
        date.text = dateFormat.format(now.time)

        val night = isNight(config, minute)
        val dayInfo = if (night) View.GONE else View.VISIBLE
        date.visibility = dayInfo
        info.visibility = dayInfo
        content.alpha = if (night) NIGHT_ALPHA else DAY_ALPHA
        if (night) {
            flightsBox.visibility = View.GONE
        } else {
            showWeather()
            showPrayer(config, now, minute)
            showFlights(config, minute)
        }

        val density = context.resources.displayMetrics.density
        content.translationX = Random.nextInt(-SHIFT_X_DP, SHIFT_X_DP + 1) * density
        content.translationY = Random.nextInt(-SHIFT_Y_DP, SHIFT_Y_DP + 1) * density
    }

    private fun showWeather() {
        val weather = BoardData.weather
        weatherIcon.visibility = if (weather == null) View.GONE else View.VISIBLE
        weatherText.visibility = weatherIcon.visibility
        weather ?: return
        weatherIcon.setWeather(
            Weather.scene(weather.code, weather.isDay),
            weather.windKmh,
            Weather.intensity(weather.code, weather.precipitationMm),
        )
        weatherText.text = context.getString(
            R.string.saver_weather,
            context.getString(R.string.temperature, weather.temperature),
            context.getString(Weather.describe(weather.code)),
        )
    }

    private fun showPrayer(config: RinganConfig, now: Calendar, minute: Int) {
        prayerText.visibility = if (config.prayerEnabled) View.VISIBLE else View.GONE
        if (!config.prayerEnabled) return
        val prayers = PrayerTimes.forDay(now, config.latitude, config.longitude, config.prayerIhtiyat)
            .filter { it.prayer != PrayerTimes.Prayer.SUNRISE }
        val next = prayers.firstOrNull { it.minutes > minute } ?: prayers.first()
        prayerText.text = context.getString(
            R.string.prayer_next,
            context.getString(next.prayer.label),
            String.format(Locale.US, "%02d:%02d", next.minutes / 60 % 24, next.minutes % 60),
        )
    }

    /** Tiga penerbangan terdekat, bergantian keberangkatan dan kedatangan tiap menit. */
    private fun showFlights(config: RinganConfig, minute: Int) {
        val boards = BoardData.flights
        val arrivals = minute % 2 == 1
        val rows = (if (arrivals) boards?.arrivals else boards?.departures).orEmpty().take(flightRows.size)
        flightsBox.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        if (rows.isEmpty()) return
        flightsTitle.text = context.getString(
            if (arrivals) R.string.flights_title_arrivals else R.string.flights_title_departures,
            config.airport,
        )
        flightRows.forEachIndexed { index, view ->
            val flight = rows.getOrNull(index)
            view.visibility = if (flight == null) View.GONE else View.VISIBLE
            flight ?: return@forEachIndexed
            view.text = String.format(
                Locale.US, "%-5s  %-13s %-8s %s",
                flight.time, flight.city.uppercase(Locale.getDefault()).take(13), flight.number, flight.status.orEmpty(),
            ).trimEnd()
            view.setTextColor(context.colorOf(if (flight.status == null) R.color.text_primary else flight.tone.color))
        }
    }

    /** Malam = jam tidur jam tayang anak; tanpa jam tayang, 21:00 sampai 05:00. */
    private fun isNight(config: RinganConfig, minute: Int): Boolean {
        val rules = config.parental
        val bed = rules?.bedtimeMinute ?: if (rules == null) DEFAULT_NIGHT_START else return false
        val wake = rules?.wakeupMinute ?: DEFAULT_NIGHT_END
        return if (bed < wake) minute in bed until wake else minute >= bed || minute < wake
    }

    private fun untilNextMinute(): Long {
        val now = System.currentTimeMillis()
        return MINUTE_MS - now % MINUTE_MS + 50
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val DAY_ALPHA = 0.8f
        const val NIGHT_ALPHA = 0.35f
        const val SHIFT_X_DP = 40
        const val SHIFT_Y_DP = 24
        const val DEFAULT_NIGHT_START = 21 * 60
        const val DEFAULT_NIGHT_END = 5 * 60
    }
}

/**
 * Pengaturan screensaver: lama layar utama diam sebelum screensaver muncul, dan screensaver sistem
 * ([BoardDream]) saat TV diam di aplikasi lain. Google TV tidak punya menu untuk memilih screensaver
 * aplikasi lain, jadi Ringan menulis pengaturannya sendiri; butuh izin WRITE_SECURE_SETTINGS yang
 * sama dengan DNS bebas iklan. Nilai sebelumnya disimpan dan dipulihkan saat dimatikan.
 */
object SaverSettings {

    val CHOICES = listOf(0, 5, 10, 15, 30)

    /** Menit diam sebelum screensaver muncul di layar utama; 0 = mati. */
    fun minutes(context: Context): Int = prefs(context).getInt(KEY_MINUTES, DEFAULT_MINUTES)

    fun setMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_MINUTES, minutes).apply()
        // Screensaver sistem ikut mulai setelah selang yang sama.
        if (systemEnabled(context) && minutes > 0) writeTimeout(context, minutes)
    }

    fun systemEnabled(context: Context): Boolean {
        val resolver = context.contentResolver
        return Settings.Secure.getInt(resolver, KEY_ENABLED, 0) == 1 &&
            Settings.Secure.getString(resolver, KEY_COMPONENTS) == component(context)
    }

    enum class Result { ON, ON_TIMEOUT_UNCHANGED, OFF }

    /** Hanya dipanggil kalau [PrivateDns.canChange] (izin yang sama). */
    fun setSystem(context: Context, enabled: Boolean): Result {
        val resolver = context.contentResolver
        val prefs = prefs(context)
        if (!enabled) {
            Settings.Secure.putString(resolver, KEY_COMPONENTS, prefs.getString(KEY_PREV_COMPONENTS, null))
            Settings.Secure.putInt(resolver, KEY_ENABLED, prefs.getInt(KEY_PREV_ENABLED, 0))
            Settings.Secure.putInt(resolver, KEY_ON_SLEEP, prefs.getInt(KEY_PREV_ON_SLEEP, 0))
            if (prefs.contains(KEY_PREV_TIMEOUT)) writeSystemTimeout(context, prefs.getInt(KEY_PREV_TIMEOUT, DEFAULT_TIMEOUT_MS))
            return Result.OFF
        }
        if (!systemEnabled(context)) {
            prefs.edit()
                .putString(KEY_PREV_COMPONENTS, Settings.Secure.getString(resolver, KEY_COMPONENTS))
                .putInt(KEY_PREV_ENABLED, Settings.Secure.getInt(resolver, KEY_ENABLED, 0))
                .putInt(KEY_PREV_ON_SLEEP, Settings.Secure.getInt(resolver, KEY_ON_SLEEP, 0))
                .putInt(KEY_PREV_TIMEOUT, Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, DEFAULT_TIMEOUT_MS))
                .apply()
        }
        Settings.Secure.putString(resolver, KEY_COMPONENTS, component(context))
        Settings.Secure.putInt(resolver, KEY_ENABLED, 1)
        Settings.Secure.putInt(resolver, KEY_ON_SLEEP, 1)
        val minutes = minutes(context).takeIf { it > 0 } ?: DEFAULT_MINUTES
        return if (writeTimeout(context, minutes)) Result.ON else Result.ON_TIMEOUT_UNCHANGED
    }

    /** Android memulai screensaver sistem setelah layar dibiarkan selama SCREEN_OFF_TIMEOUT. */
    private fun writeTimeout(context: Context, minutes: Int) = writeSystemTimeout(context, minutes * 60_000)

    private fun writeSystemTimeout(context: Context, ms: Int): Boolean = try {
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
    } catch (e: SecurityException) {
        // Pengaturan System butuh izin terpisah di sebagian TV; screensaver tetap aktif dengan waktu TV.
        false
    } catch (e: IllegalArgumentException) {
        false
    }

    private fun component(context: Context) = ComponentName(context, BoardDream::class.java).flattenToString()

    private fun prefs(context: Context) = context.getSharedPreferences("saver", Context.MODE_PRIVATE)

    private const val DEFAULT_MINUTES = 10
    private const val DEFAULT_TIMEOUT_MS = 60 * 60_000
    private const val KEY_MINUTES = "minutes"
    private const val KEY_PREV_COMPONENTS = "prev_components"
    private const val KEY_PREV_ENABLED = "prev_enabled"
    private const val KEY_PREV_ON_SLEEP = "prev_on_sleep"
    private const val KEY_PREV_TIMEOUT = "prev_timeout"

    // Nama kolom Settings.Secure untuk screensaver (konstantanya tersembunyi di SDK).
    private const val KEY_ENABLED = "screensaver_enabled"
    private const val KEY_COMPONENTS = "screensaver_components"
    private const val KEY_ON_SLEEP = "screensaver_activate_on_sleep"
}
