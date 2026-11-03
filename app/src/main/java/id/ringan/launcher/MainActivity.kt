package id.ringan.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Layar Home bergaya Apple TV: jam, sholat berikutnya, cuaca, dan penerbangan bandara di bagian atas,
 * lalu tile aplikasi. Setiap kali TV dinyalakan, layar ini bertanya siapa yang menonton: orang tua
 * (dengan PIN, bebas sampai TV dimatikan) atau anak (dengan jatah nonton). Saat jatah anak habis atau
 * masuk jam tidur, layar terkunci menutupinya sampai orang tua memasukkan PIN.
 */
class MainActivity : Activity() {

    private sealed class HomeItem(val key: String) {
        class App(val app: AppEntry) : HomeItem(app.packageName)
        class Karaoke(val index: Int) : HomeItem(LauncherPrefs.karaokeKey(index))
        object AllApps : HomeItem(ALL_APPS_KEY)
        object Menu : HomeItem(MENU_KEY)
    }

    private lateinit var prefs: LauncherPrefs
    private lateinit var scroll: ScrollView
    private lateinit var homeContent: ViewGroup
    private lateinit var rows: LinearLayout
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var prayerView: TextView
    private lateinit var viewerChip: TextView
    private lateinit var timeLeft: TextView
    private lateinit var weatherIcon: WeatherView
    private lateinit var weatherTemp: TextView
    private lateinit var weatherDesc: TextView
    private lateinit var weatherPlace: TextView
    private lateinit var weatherHourly: LinearLayout
    private lateinit var flightsIcon: ImageView
    private lateinit var flightsTitle: TextView
    private lateinit var flightsSource: TextView
    private lateinit var flightsHint: TextView
    private lateinit var flightsRows: LinearLayout
    private lateinit var lockScreen: View
    private lateinit var lockIcon: ImageView
    private lateinit var lockTitle: TextView
    private lateinit var lockMessage: TextView
    private lateinit var lockContinue: View
    private lateinit var whoScreen: View
    private lateinit var whoChild: View
    private lateinit var whoChildHint: TextView
    private lateinit var saverView: View
    private lateinit var boardSaver: BoardSaver
    private lateinit var photo: ImageView
    private lateinit var photoScrim: View
    /** Ukuran dan waktu ubah latar.jpg yang sedang tampil; fotonya hanya dibaca ulang kalau berubah. */
    private var photoStamp: String? = null
    private var lastInteraction = 0L
    private var showSaverOnResume = false

    private val appLoader = Executors.newSingleThreadExecutor()
    private val network = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var loadToken = 0
    private var apps: List<AppEntry>? = null
    private var renderedBoard: List<String>? = null

    private var config = RinganConfig.DEFAULT
    private var weather: WeatherNow? = null
    private var weatherFetchedAt = 0L
    private var refreshing = false
    private var flights: FlightBoards? = null
    /**
     * True kalau key FlightAware diisi. Lisensi AeroAPI Personal melarang datanya dicampur dengan
     * penyedia data penerbangan lain, jadi dalam mode ini AeroDataBox tidak dipakai sama sekali.
     */
    private var flightsLive = false
    private var airlineLogos: Map<String, Bitmap> = emptyMap()
    /** Hanya dipakai dari thread [network]. */
    private val logoLoader by lazy { AirlineLogos(applicationContext) }
    private var showingArrivals = false
    private var prayerDay: String? = null
    private var prayerToday: List<PrayerTimes.Time> = emptyList()

    private val clockFormat by lazy { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    private val dateFormat by lazy { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()) }
    private val dayKeyFormat by lazy { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    private val billingMonthFormat by lazy {
        SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = loadApps()
    }
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = updateClock()
    }

    /** Selama layar terlihat: penerbangan disaring ulang tiap 30 detik, cuaca tiap 30 menit. */
    private val refreshTask = object : Runnable {
        override fun run() {
            refreshOnlineInfo()
            mainHandler.postDelayed(this, REFRESH_MS)
        }
    }

    /** Kartu penerbangan bergantian antara keberangkatan dan kedatangan. */
    private val rotateFlightsTask = object : Runnable {
        override fun run() {
            if (flights != null) {
                showingArrivals = !showingArrivals
                showFlights()
            }
            mainHandler.postDelayed(this, FLIGHTS_ROTATE_MS)
        }
    }

    /** Screensaver muncul setelah layar utama dibiarkan diam selama [SaverSettings.minutes]. */
    private val idleCheck = object : Runnable {
        override fun run() {
            val minutes = SaverSettings.minutes(this@MainActivity)
            if (minutes > 0 && SystemClock.elapsedRealtime() - lastInteraction >= minutes * 60_000L) showSaver()
            mainHandler.postDelayed(this, IDLE_CHECK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        prefs = LauncherPrefs(this)
        config = RinganConfig.load(this)
        prefs.addKaraokeRowsOnce(config.karaoke.size)
        scroll = findViewById(R.id.scroll)
        homeContent = findViewById(R.id.home_content)
        rows = findViewById(R.id.rows)
        photo = findViewById(R.id.home_photo)
        photoScrim = findViewById(R.id.home_photo_scrim)
        clock = findViewById(R.id.clock)
        date = findViewById(R.id.date)
        prayerView = findViewById(R.id.prayer_next)
        viewerChip = findViewById(R.id.viewer_chip)
        timeLeft = findViewById(R.id.time_left)
        weatherIcon = findViewById(R.id.weather_icon)
        weatherTemp = findViewById(R.id.weather_temp)
        weatherDesc = findViewById(R.id.weather_desc)
        weatherPlace = findViewById(R.id.weather_place)
        weatherHourly = findViewById(R.id.weather_hourly)
        flightsIcon = findViewById(R.id.flights_icon)
        flightsTitle = findViewById(R.id.flights_title)
        flightsSource = findViewById(R.id.flights_source)
        flightsHint = findViewById(R.id.flights_hint)
        flightsRows = findViewById(R.id.flights_rows)
        lockScreen = findViewById(R.id.lock_screen)
        lockIcon = findViewById(R.id.lock_icon)
        lockTitle = findViewById(R.id.lock_title)
        lockMessage = findViewById(R.id.lock_message)
        lockContinue = findViewById(R.id.lock_continue)
        whoScreen = findViewById(R.id.who_screen)
        whoChild = findViewById(R.id.who_child)
        whoChildHint = findViewById(R.id.who_child_hint)
        saverView = findViewById(R.id.saver)
        boardSaver = BoardSaver(saverView)

        lockContinue.setOnClickListener { config.parental?.let { rules -> unlockWithPin(rules) { updateGate() } } }
        findViewById<View>(R.id.lock_parent).setOnClickListener { chooseParent() }
        val whoParent = findViewById<View>(R.id.who_parent)
        whoParent.setOnClickListener { chooseParent() }
        whoChild.setOnClickListener {
            Viewers.set(this, Viewer.CHILD)
            updateGate()
        }
        // Avatar yang difokus membesar, seperti pilihan pengguna di Apple TV.
        liftOnFocus(whoParent, findViewById(R.id.who_parent_avatar))
        liftOnFocus(whoChild, findViewById(R.id.who_child_avatar))
        weatherPlace.text = config.city

        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })

        // Launcher tidak boleh tertutup oleh tombol Back; Back cukup kembali ke tile pertama.
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                OnBackInvokedCallback { goToTop() },
            )
        }

        loadApps()
        if (intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) openAndroidSettings()
    }

    override fun onResume() {
        super.onResume()
        Parental.boardVisible = true
        reloadConfig()
        loadPhoto()
        registerReceiver(timeReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        updateClock()
        if (apps != null && prefs.board != renderedBoard) render()
        mainHandler.post(refreshTask)
        mainHandler.postDelayed(rotateFlightsTask, FLIGHTS_ROTATE_MS)
        if (showSaverOnResume) {
            showSaverOnResume = false
            showSaver()
        } else {
            hideSaver()
        }
        mainHandler.postDelayed(idleCheck, IDLE_CHECK_MS)
    }

    override fun onPause() {
        Parental.boardVisible = false
        unregisterReceiver(timeReceiver)
        mainHandler.removeCallbacks(refreshTask)
        mainHandler.removeCallbacks(rotateFlightsTask)
        mainHandler.removeCallbacks(idleCheck)
        hideSaver()
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        appLoader.shutdownNow()
        network.shutdownNow()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when {
            intent.getBooleanExtra(EXTRA_SHOW_SAVER, false) -> {
                // Pratinjau dari Pengaturan orang tua; onResume menyusul dan tidak boleh menutupnya.
                showSaverOnResume = true
                showSaver()
            }
            // Dibawa ke depan oleh RemoteKeyService: Setelan Android dibuka tanpa PIN.
            intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) -> openAndroidSettings()
            // Dibawa ke depan oleh RemoteKeyService: TV baru dinyalakan, atau waktu nonton anak habis.
            intent.getBooleanExtra(EXTRA_CHOOSE_VIEWER, false) || intent.getBooleanExtra(EXTRA_LOCKED, false) ->
                updateGate()
            // Tombol Home ditekan saat sudah di launcher.
            else -> goToTop()
        }
    }

    // Hanya terpanggil di bawah Android 13; versi baru memakai OnBackInvokedCallback di onCreate.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Hanya dipakai di bawah Android 13")
    @Suppress("DEPRECATION")
    override fun onBackPressed() = goToTop()

    override fun onUserInteraction() {
        lastInteraction = SystemClock.elapsedRealtime()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Tombol pertama hanya menutup screensaver, tidak ikut membuka aplikasi.
        if (saverView.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_UP) hideSaver()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU && !gateShown()) {
            val item = currentFocus?.tag as? HomeItem
            if (item != null) showTileMenu(item) else showLauncherMenu()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun showSaver() {
        if (saverView.visibility == View.VISIBLE) return
        saverView.visibility = View.VISIBLE
        // Ikon cuaca tertutup screensaver; animasinya tidak perlu jalan di belakang.
        weatherIcon.animated = false
        boardSaver.start()
    }

    private fun hideSaver() {
        lastInteraction = SystemClock.elapsedRealtime()
        if (saverView.visibility != View.VISIBLE) return
        saverView.visibility = View.GONE
        boardSaver.stop()
        weatherIcon.animated = true
    }

    /**
     * Foto latar pilihan sendiri, dikirim ke files/latar.jpg dengan scripts/kirim-latar.sh. Foto pribadi
     * sengaja tidak dimasukkan ke APK karena repo ini publik. Tanpa foto, latar gradasi yang dipakai.
     */
    private fun loadPhoto() {
        val file = File(getExternalFilesDir(null) ?: filesDir, PHOTO_FILE)
        val stamp = if (file.isFile) "${file.length()}-${file.lastModified()}" else null
        if (stamp == photoStamp) return
        photoStamp = stamp
        if (stamp == null) {
            showPhoto(null)
            return
        }
        val screen = resources.displayMetrics
        appLoader.execute {
            val bitmap = decodePhoto(file, screen.widthPixels, screen.heightPixels)
            runOnUiThread { if (!isDestroyed) showPhoto(bitmap) }
        }
    }

    private fun showPhoto(bitmap: Bitmap?) {
        photo.setImageBitmap(bitmap)
        val visibility = if (bitmap != null) View.VISIBLE else View.GONE
        photo.visibility = visibility
        photoScrim.visibility = visibility
        // Di atas foto, kartu kacanya lebih gelap; pilihan penonton memakai foto yang sama, lebih redup.
        val card = if (bitmap != null) R.drawable.glass_card_dark else R.drawable.glass_card
        findViewById<View>(R.id.weather_card).setBackgroundResource(card)
        findViewById<View>(R.id.flights_card).setBackgroundResource(card)
        whoScreen.setBackgroundResource(if (bitmap != null) R.color.who_scrim else R.drawable.home_bg)
    }

    private fun updateClock() {
        val now = Date()
        clock.text = clockFormat.format(now)
        date.text = dateFormat.format(now)
        updatePrayer()
        updateGate()
    }

    /**
     * Pilihan penonton (belum dipilih sejak TV dinyalakan) atau layar terkunci (waktu nonton anak habis)
     * menutupi layar utama; tile di belakangnya tidak bisa difokus.
     */
    private fun updateGate() {
        val rules = config.parental
        val choosing = rules != null && Viewers.current(this) == Viewer.NONE
        val reason = if (rules != null && !choosing) Parental.lockReason(this, rules) else null

        if (choosing) {
            whoChildHint.text = rules?.limitMinutes?.takeIf { it > 0 }
                ?.let { getString(R.string.who_child_hint, minutesText(it)) }
                ?: getString(R.string.who_child_hint_free)
        }
        if (reason != null && rules != null) {
            lockIcon.setImageResource(if (reason == LockReason.BEDTIME) R.drawable.ic_moon else R.drawable.ic_hourglass)
            lockTitle.setText(if (reason == LockReason.BEDTIME) R.string.lock_bedtime_title else R.string.lock_limit_title)
            lockMessage.text = if (reason == LockReason.BEDTIME) {
                getString(R.string.lock_bedtime_message, clockFormat.format(Date(Parental.nextWakeup(rules))))
            } else {
                getString(R.string.lock_limit_message, minutesText(rules.limitMinutes))
            }
        }
        val wasShown = gateShown()
        setOverlay(whoScreen, choosing, whoChild)
        setOverlay(lockScreen, !choosing && reason != null, lockContinue)
        val shown = gateShown()
        // Pilihan penonton hanya menampilkan foto latar di belakangnya, tanpa jam dan tile.
        scroll.visibility = if (whoScreen.visibility == View.VISIBLE) View.INVISIBLE else View.VISIBLE
        homeContent.descendantFocusability =
            if (shown) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (wasShown && !shown) goToTop()
        updateStatus()
    }

    private fun gateShown() = whoScreen.visibility == View.VISIBLE || lockScreen.visibility == View.VISIBLE

    private fun setOverlay(overlay: View, show: Boolean, focus: View) {
        if (show && overlay.visibility != View.VISIBLE) {
            overlay.visibility = View.VISIBLE
            focus.requestFocus()
        } else if (!show && overlay.visibility == View.VISIBLE) {
            overlay.visibility = View.GONE
        }
    }

    /** Orang tua masuk dengan PIN dan bebas sampai TV dimatikan. */
    private fun chooseParent() {
        val rules = config.parental ?: return
        askParentPin(rules) {
            Viewers.set(this, Viewer.PARENT)
            toast(R.string.viewer_parent_on)
            updateGate()
        }
    }

    /** Siapa yang menonton dan sisa waktunya, di bawah jadwal sholat. */
    private fun updateStatus() {
        val rules = config.parental
        val viewer = Viewers.current(this)
        if (rules == null || viewer == Viewer.NONE) {
            viewerChip.visibility = View.GONE
            timeLeft.visibility = View.GONE
            return
        }
        val parent = viewer == Viewer.PARENT
        viewerChip.text = getString(if (parent) R.string.viewer_parent else R.string.viewer_child)
        val size = (16 * resources.displayMetrics.density).toInt()
        viewerChip.setCompoundDrawablesRelative(
            getDrawable(if (parent) R.drawable.ic_person else R.drawable.ic_face)?.apply { setBounds(0, 0, size, size) },
            null, null, null,
        )
        viewerChip.visibility = View.VISIBLE

        val until = Parental.unlockedUntil(this)
        val left = Parental.minutesUntilLock(this, rules)
        val text = when {
            parent -> getString(R.string.time_parent)
            until > 0 -> getString(R.string.time_unlocked, clockFormat.format(Date(until)))
            left == null -> null
            left < 60 -> getString(R.string.time_left_minutes, left)
            else -> getString(R.string.time_left_hours, left / 60, left % 60)
        }
        timeLeft.text = text
        timeLeft.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun minutesText(minutes: Int): String =
        if (minutes % 60 == 0) getString(R.string.unlock_hours, minutes / 60) else getString(R.string.unlock_minutes, minutes)

    /** Waktu sholat berikutnya di bagian atas. Azannya diurus [PrayerCall]. */
    private fun updatePrayer() {
        if (!config.prayerEnabled) {
            prayerView.visibility = View.GONE
            return
        }
        prayerView.visibility = View.VISIBLE
        val now = Calendar.getInstance()
        val today = dayKeyFormat.format(now.time)
        if (prayerDay != today) {
            prayerToday = PrayerTimes.forDay(now, config.latitude, config.longitude, config.prayerIhtiyat)
            prayerDay = today
        }
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val prayers = prayerToday.filter { it.prayer != PrayerTimes.Prayer.SUNRISE }

        // Setelah Isya, yang berikutnya Subuh besok (selisih harian beberapa detik saja).
        val next = prayers.firstOrNull { it.minutes > minute } ?: prayers.first()
        val wait = (next.minutes - minute).let { if (it <= 0) it + 24 * 60 else it }
        val head = getString(R.string.prayer_next, getString(next.prayer.label), clockText(next.minutes))
        val tail = if (wait < 60) getString(R.string.prayer_in_minutes, wait)
        else getString(R.string.prayer_in_hours, wait / 60, wait % 60)
        prayerView.text = SpannableStringBuilder(head).apply {
            val start = length
            append(tail)
            setSpan(ForegroundColorSpan(colorOf(R.color.text_secondary)), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun clockText(minutes: Int) = String.format(Locale.US, "%02d:%02d", minutes / 60 % 24, minutes % 60)

    private fun showPrayerSchedule() {
        val now = Calendar.getInstance()
        val times = PrayerTimes.forDay(now, config.latitude, config.longitude, config.prayerIhtiyat)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.prayer_schedule_title, config.city))
            .setItems(times.map { "${getString(it.prayer.label)}   ${clockText(it.minutes)}" }.toTypedArray(), null)
            .show()
    }

    /**
     * config.json dibaca ulang tiap layar utama dibuka, karena kirim-config.sh sengaja tidak
     * menutup paksa Ringan (itu ikut mematikan layanan aksesibilitasnya).
     */
    private fun reloadConfig() = applyConfig(RinganConfig.load(this))

    private fun applyConfig(loaded: RinganConfig) {
        val karaokeChanged = loaded.karaoke != config.karaoke
        val prayerChanged = loaded.latitude != config.latitude || loaded.longitude != config.longitude ||
            loaded.prayerIhtiyat != config.prayerIhtiyat
        config = loaded
        if (prayerChanged) prayerDay = null
        if (karaokeChanged && apps != null) render()
    }

    private fun loadApps() {
        val token = ++loadToken
        appLoader.execute {
            val loaded = AppLoader.load(applicationContext)
            mainHandler.post {
                if (token == loadToken && !isDestroyed) {
                    apps = loaded
                    render()
                }
            }
        }
    }

    private fun homeItems(): List<HomeItem> {
        val installed = apps.orEmpty().associateBy { it.packageName }
        val items = prefs.board.mapNotNull { key ->
            val karaoke = LauncherPrefs.karaokeIndex(key)
            when {
                karaoke != null -> HomeItem.Karaoke(karaoke).takeIf { karaoke < config.karaoke.size }
                else -> installed[key]?.let { HomeItem.App(it) }
            }
        }
        return items + HomeItem.AllApps + HomeItem.Menu
    }

    /** Tile disusun lima per baris; tile yang difokus sebelumnya tetap difokus. */
    private fun render(focusKey: String? = (currentFocus?.tag as? HomeItem)?.key) {
        renderedBoard = prefs.board
        rows.removeAllViews()
        val gap = resources.getDimensionPixelSize(R.dimen.home_tile_gap)
        var row: LinearLayout? = null
        homeItems().forEachIndexed { index, item ->
            val column = index % COLUMNS
            val current = row.takeIf { column > 0 } ?: LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                rows.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { if (index > 0) topMargin = gap / 2 })
            }
            row = current
            val tile = layoutInflater.inflate(R.layout.item_home_tile, current, false)
            bindTile(tile, item)
            current.addView(tile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { if (column > 0) marginStart = gap })
        }
        if (gateShown()) return
        val target = focusKey?.let { key -> cards().firstOrNull { (it.tag as HomeItem).key == key } }
        (target ?: cards().firstOrNull())?.requestFocus()
    }

    private fun bindTile(tile: View, item: HomeItem) {
        val card = tile.findViewById<View>(R.id.tile_card)
        val banner = tile.findViewById<ImageView>(R.id.tile_banner)
        val icon = tile.findViewById<ImageView>(R.id.tile_icon)
        val caption = tile.findViewById<TextView>(R.id.tile_caption)
        val name = tile.findViewById<TextView>(R.id.tile_label)
        // Kartu bersudut membulat; banner aplikasi ikut terpotong di sudutnya.
        card.clipToOutline = true
        name.text = label(item)
        val showCaption = { text: String ->
            caption.text = text
            caption.visibility = View.VISIBLE
            // Namanya sudah tertulis di dalam kartu; nama di bawah kartu tidak perlu ikut muncul.
            name.visibility = View.INVISIBLE
        }
        when (item) {
            is HomeItem.App -> {
                val art = item.app.banner
                if (art != null) {
                    banner.setImageDrawable(art)
                    banner.visibility = View.VISIBLE
                } else {
                    icon.setImageDrawable(item.app.icon)
                    icon.visibility = View.VISIBLE
                }
            }
            is HomeItem.Karaoke -> {
                card.setBackgroundResource(KARAOKE_TILES[item.index % KARAOKE_TILES.size])
                icon.setImageResource(R.drawable.ic_mic)
                icon.visibility = View.VISIBLE
                showCaption(label(item))
            }
            HomeItem.AllApps, HomeItem.Menu -> {
                card.setBackgroundResource(R.drawable.tile_special)
                icon.setImageResource(if (item == HomeItem.Menu) R.drawable.ic_settings else R.drawable.ic_apps)
                icon.visibility = View.VISIBLE
                showCaption(label(item))
            }
        }
        card.tag = item
        card.contentDescription = label(item)
        card.setOnClickListener { open(item) }
        card.setOnLongClickListener {
            showTileMenu(item)
            true
        }
        val lift = resources.getDimension(R.dimen.focus_lift)
        card.setOnFocusChangeListener { view, hasFocus ->
            view.animate()
                .scaleX(if (hasFocus) FOCUS_SCALE else 1f)
                .scaleY(if (hasFocus) FOCUS_SCALE else 1f)
                .translationZ(if (hasFocus) lift else 0f)
                .setDuration(FOCUS_ANIM_MS)
                .start()
            name.animate().alpha(if (hasFocus) 1f else 0f).setDuration(FOCUS_ANIM_MS).start()
            if (hasFocus) reveal(tile)
        }
    }

    /**
     * ScrollView hanya menggulir sampai kartunya terlihat, padahal nama tile ada di bawah kartu. Baris
     * pertama memperlihatkan seluruh bagian atas; baris lain digulir sampai namanya ikut terlihat.
     */
    private fun reveal(tile: View) {
        if (tile.parent === rows.getChildAt(0)) {
            scroll.smoothScrollTo(0, 0)
            return
        }
        val rect = Rect(0, 0, tile.width, tile.height)
        scroll.offsetDescendantRectToMyCoords(tile, rect)
        val overflow = rect.bottom + homeContent.paddingBottom - scroll.scrollY - scroll.height
        if (overflow > 0) scroll.smoothScrollBy(0, overflow)
    }

    /** Membesar saat difokus, untuk avatar di pilihan penonton. */
    private fun liftOnFocus(target: View, grow: View) {
        target.setOnFocusChangeListener { _, hasFocus ->
            grow.animate()
                .scaleX(if (hasFocus) AVATAR_SCALE else 1f)
                .scaleY(if (hasFocus) AVATAR_SCALE else 1f)
                .alpha(if (hasFocus) 1f else AVATAR_DIM)
                .setDuration(FOCUS_ANIM_MS)
                .start()
        }
        grow.alpha = AVATAR_DIM
    }

    private fun cards(): List<View> = (0 until rows.childCount).flatMap { r ->
        val row = rows.getChildAt(r) as ViewGroup
        (0 until row.childCount).map { row.getChildAt(it).findViewById<View>(R.id.tile_card) }
    }

    private fun label(item: HomeItem): String = when (item) {
        is HomeItem.App -> item.app.label
        is HomeItem.Karaoke -> config.karaoke[item.index].name
        HomeItem.AllApps -> getString(R.string.all_apps_tile)
        HomeItem.Menu -> getString(R.string.menu_tile)
    }

    private fun open(item: HomeItem) {
        when (item) {
            HomeItem.AllApps -> startActivity(Intent(this, AllAppsActivity::class.java))
            HomeItem.Menu -> showLauncherMenu()
            is HomeItem.App -> withParentalUnlock { launchApp(item.app) }
            is HomeItem.Karaoke -> withParentalUnlock { openKaraoke(config.karaoke[item.index].query, item.key) }
        }
    }

    private fun showTileMenu(item: HomeItem) {
        if (item == HomeItem.AllApps || item == HomeItem.Menu) {
            showLauncherMenu()
            return
        }
        // Simpan hanya yang tampil, supaya paket yang sudah dicopot tidak mengganggu urutan.
        val board = homeItems().filter { it is HomeItem.App || it is HomeItem.Karaoke }.map { it.key }.toMutableList()
        val index = board.indexOf(item.key)
        val actions = mutableListOf<Pair<Int, () -> Unit>>()
        if (index > 0) actions += R.string.move_left to { moveTile(board, index, index - 1) }
        if (index in 0 until board.lastIndex) actions += R.string.move_right to { moveTile(board, index, index + 1) }
        actions += R.string.remove_from_board to {
            board.removeAt(index)
            prefs.board = board
            render(focusKey = board.getOrNull(index) ?: board.lastOrNull())
        }
        if (item is HomeItem.App) actions += R.string.app_info to { openAppInfo(item.app.packageName) }

        AlertDialog.Builder(this)
            .setTitle(label(item))
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun moveTile(board: MutableList<String>, from: Int, to: Int) {
        board.add(to, board.removeAt(from))
        prefs.board = board
        render()
    }

    private fun showLauncherMenu() {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        config.parental?.let {
            actions += getString(R.string.menu_switch_viewer) to {
                Viewers.set(this, Viewer.NONE)
                updateGate()
            }
        }
        actions += getString(R.string.parent_settings_menu) to {
            ParentSettings.open(this) {
                reloadConfig()
                updateGate()
            }
        }
        if (config.prayerEnabled) {
            actions += getString(R.string.prayer_schedule) to { showPrayerSchedule() }
            actions += getString(R.string.azan_test_menu) to { PrayerCall.test(this, config) }
        }
        actions += getString(R.string.all_apps) to { startActivity(Intent(this, AllAppsActivity::class.java)) }
        actions += getString(R.string.android_settings) to { openAndroidSettings() }
        config.karaoke.forEachIndexed { index, channel ->
            val key = LauncherPrefs.karaokeKey(index)
            if (key !in prefs.board) {
                actions += getString(R.string.add_karaoke, channel.name) to {
                    prefs.board = prefs.board + key
                    render(focusKey = key)
                }
            }
        }
        val labels = actions.map { it.first }.toMutableList()
        // Baris informasi (nonton anak, FlightAware); memilihnya hanya menutup menu.
        config.parental?.let { labels += getString(R.string.child_usage, Parental.usedTodayMinutes(this, it)) }
        flightAwareUsage()?.let { labels += it }
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setItems(labels.toTypedArray()) { _, which -> actions.getOrNull(which)?.second?.invoke() }
            .show()
    }

    /** Kenapa status FlightAware belum tampil: batas biaya, key ditolak, atau gagal mengambil. */
    private fun flightAwareHint(): String {
        val month = billingMonthFormat.format(Date())
        val maxCalls = config.flightAwareBudgetUsd * FlightAware.CALLS_PER_USD
        val error = prefs.flightAwareError
        return when {
            prefs.flightAwareCalls(month) + FlightAware.CALLS_PER_REFRESH > maxCalls -> getString(
                R.string.flightaware_budget_reached,
                String.format(Locale.getDefault(), "%.2f", config.flightAwareBudgetUsd),
            )
            error in 401..403 -> getString(R.string.flightaware_key_rejected, error)
            else -> getString(R.string.flightaware_unavailable)
        }
    }

    private fun flightAwareUsage(): String? {
        if (config.flightAwareKey == null) return null
        val month = billingMonthFormat.format(Date())
        val usd = { value: Double -> String.format(Locale.getDefault(), "%.2f", value) }
        val usage = getString(
            R.string.flightaware_usage,
            usd(prefs.flightAwareCalls(month).toDouble() / FlightAware.CALLS_PER_USD),
            usd(config.flightAwareBudgetUsd),
        )
        val error = prefs.flightAwareError
        return if (error > 0) getString(R.string.flightaware_usage_error, usage, error) else usage
    }

    private fun goToTop() {
        if (gateShown()) return
        scroll.smoothScrollTo(0, 0)
        cards().firstOrNull()?.requestFocus()
    }

    private fun refreshOnlineInfo() {
        if (refreshing) return
        refreshing = true
        val needWeather = weather == null || SystemClock.elapsedRealtime() - weatherFetchedAt > WEATHER_REFRESH_MS
        network.execute {
            // Jadwal penerbangan biasanya dari cache, jadi tampilkan dulu; cuaca menyusul.
            val loaded = RinganConfig.load(applicationContext)
            val live = loaded.flightAwareKey != null
            val boards = if (live) loadLiveFlights(loaded) else loadFlights(loaded)
            val logos = boards?.let { b ->
                logoLoader.load((b.departures + b.arrivals).map { it.airlineCode }.toSet())
            }.orEmpty()
            mainHandler.post {
                if (isDestroyed) return@post
                applyConfig(loaded)
                flights = boards
                BoardData.flights = boards
                flightsLive = live
                airlineLogos = logos
                showFlights()
            }

            val newWeather = if (needWeather) Weather.fetchOrNull(loaded.latitude, loaded.longitude) else null
            mainHandler.post {
                refreshing = false
                if (isDestroyed) return@post
                if (newWeather != null) {
                    weather = newWeather
                    BoardData.weather = newWeather
                    weatherFetchedAt = SystemClock.elapsedRealtime()
                }
                if (needWeather || newWeather != null) showWeather()
            }
        }
    }

    private fun showWeather() {
        val now = weather
        if (now == null) {
            weatherTemp.setText(R.string.weather_no_temp)
            weatherDesc.setText(R.string.weather_unavailable)
            weatherPlace.text = config.city
            weatherIcon.setWeather(WeatherView.Scene.CLOUD, windKmh = 0f, intensity = 0f)
            return
        }
        weatherTemp.text = getString(R.string.temperature, now.temperature)
        weatherDesc.setText(Weather.describe(now.code))
        weatherPlace.text = getString(R.string.weather_place, config.city, now.min, now.max)
        weatherIcon.setWeather(
            Weather.scene(now.code, now.isDay),
            now.windKmh,
            Weather.intensity(now.code, now.precipitationMm),
        )
        showHourly(now.hourly)
    }

    private fun showHourly(hours: List<HourForecast>) {
        weatherHourly.visibility = if (hours.isEmpty()) View.GONE else View.VISIBLE
        while (weatherHourly.childCount > hours.size) weatherHourly.removeViewAt(weatherHourly.childCount - 1)
        while (weatherHourly.childCount < hours.size) {
            weatherHourly.addView(layoutInflater.inflate(R.layout.item_hour, weatherHourly, false))
        }
        hours.forEachIndexed { index, hour ->
            val cell = weatherHourly.getChildAt(index)
            cell.findViewById<TextView>(R.id.hour).text = hour.hour
            cell.findViewById<WeatherView>(R.id.hour_icon).apply {
                animated = false
                setWeather(Weather.scene(hour.code, hour.isDay), windKmh = 0f, intensity = Weather.intensity(hour.code, 0f))
            }
            cell.findViewById<TextView>(R.id.hour_temp).text = getString(R.string.temperature, hour.temperature)
        }
    }

    /**
     * Jalankan di thread latar. Jadwal disimpan di file dan hanya diambil ulang setelah
     * flightsRefreshMinutes, karena launcher sering ditutup sistem saat aplikasi lain berjalan.
     * Mengembalikan null kalau API key belum diisi atau data belum pernah berhasil diambil.
     */
    private fun loadFlights(config: RinganConfig): FlightBoards? {
        if (config.flightsApiKey == null) return null
        val cacheFile = File(getExternalFilesDir(null) ?: filesDir, FLIGHTS_CACHE)
        val now = System.currentTimeMillis()
        var cache = readJson(cacheFile)
            ?.takeIf { it.optString("airport") == config.airport && it.optString("kind") == FLIGHTS_CACHE_KIND }

        val stale = cache == null || now - cache.optLong("fetchedAt") > config.flightsRefreshMinutes * 60_000L
        // Jeda hanya berlaku setelah percobaan gagal. Pengaturan yang baru diganti (misalnya API key)
        // juga boleh langsung dicoba.
        val attemptConfig = "${config.airport}|${config.flightsProvider}|${config.flightsApiKey.hashCode()}"
        val mayRetry = prefs.flightsError == 0 ||
            prefs.flightsAttemptConfig != attemptConfig ||
            now - prefs.flightsAttemptAt > FLIGHTS_RETRY_MS
        if (stale && mayRetry) {
            prefs.flightsAttemptAt = now
            prefs.flightsAttemptConfig = attemptConfig
            try {
                cache = JSONObject()
                    .put("airport", config.airport)
                    .put("kind", FLIGHTS_CACHE_KIND)
                    .put("fetchedAt", now)
                    .put("data", JSONObject(Flights.fetch(config)))
                cacheFile.writeText(cache.toString())
                prefs.flightsError = 0
            } catch (e: HttpStatusException) {
                prefs.flightsError = e.code
            } catch (e: IOException) {
                // Tetap pakai jadwal lama kalau ada.
                prefs.flightsError = -1
            } catch (e: JSONException) {
                // Jawaban server bukan JSON; sama, pakai jadwal lama.
                prefs.flightsError = -1
            }
        }
        val data = cache?.optJSONObject("data") ?: return null
        return Flights.parse(applicationContext, data, now, MAX_FLIGHTS)
    }

    /**
     * Jalankan di thread latar. Status langsung FlightAware, diambil paling sering tiap
     * flightAwareRefreshMinutes dan berhenti begitu biaya bulan ini mencapai flightAwareBudgetUsd.
     * Null kalau datanya belum ada atau sudah terlalu lama; kartu lalu menampilkan keterangan,
     * bukan jadwal dari penyedia lain.
     */
    private fun loadLiveFlights(config: RinganConfig): FlightBoards? {
        if (config.flightAwareKey == null) return null
        val cacheFile = File(getExternalFilesDir(null) ?: filesDir, LIVE_CACHE)
        val now = System.currentTimeMillis()
        var cache = readJson(cacheFile)?.takeIf { it.optString("airport") == config.flightAwareAirport }
        val refreshMs = config.flightAwareRefreshMinutes * 60_000L

        val stale = cache == null || now - cache.optLong("fetchedAt") > refreshMs
        val month = billingMonthFormat.format(Date(now))
        val maxCalls = config.flightAwareBudgetUsd * FlightAware.CALLS_PER_USD
        val withinBudget = prefs.flightAwareCalls(month) + FlightAware.CALLS_PER_REFRESH <= maxCalls
        val mayRetry = prefs.flightAwareError == 0 || now - prefs.flightAwareAttemptAt > FLIGHTS_RETRY_MS
        if (stale && withinBudget && mayRetry) {
            prefs.flightAwareAttemptAt = now
            try {
                val data = FlightAware.fetch(config, now) { prefs.addFlightAwareCalls(month, 1) }
                cache = JSONObject()
                    .put("airport", config.flightAwareAirport)
                    .put("fetchedAt", now)
                    .put("data", data)
                cacheFile.writeText(cache.toString())
                prefs.flightAwareError = 0
            } catch (e: HttpStatusException) {
                prefs.flightAwareError = e.code
            } catch (e: IOException) {
                prefs.flightAwareError = -1
            } catch (e: JSONException) {
                prefs.flightAwareError = -1
            }
        }
        // Status yang sudah lama menyesatkan; lebih baik tampilkan keterangan saja.
        if (cache == null || now - cache.optLong("fetchedAt") > refreshMs * 2) return null
        val data = cache.optJSONObject("data") ?: return null
        return FlightAware.parse(applicationContext, data, now, MAX_FLIGHTS)
    }

    private fun readJson(file: File): JSONObject? = try {
        JSONObject(file.readText())
    } catch (e: IOException) {
        null
    } catch (e: JSONException) {
        null
    }

    private fun showFlights() {
        val arrivals = showingArrivals
        flightsIcon.setImageResource(if (arrivals) R.drawable.ic_plane_landing else R.drawable.ic_plane)
        flightsTitle.text = getString(
            if (arrivals) R.string.flights_title_arrivals else R.string.flights_title_departures,
            config.airport,
        )
        flightsSource.setText(if (flightsLive) R.string.flights_source_live else R.string.flights_attribution)
        val list = flights?.let { if (arrivals) it.arrivals else it.departures }
        val hint = when {
            list == null && flightsLive -> flightAwareHint()
            list == null && config.flightsApiKey == null -> getString(R.string.flights_not_configured)
            list == null && prefs.flightsError in 401..403 ->
                getString(R.string.flights_key_rejected, prefs.flightsError)
            list == null -> getString(R.string.flights_unavailable)
            list.isEmpty() -> getString(if (arrivals) R.string.flights_none_arrivals else R.string.flights_none_departures)
            else -> null
        }
        flightsHint.text = hint
        flightsHint.visibility = if (hint == null) View.GONE else View.VISIBLE

        val rows = list.orEmpty()
        while (flightsRows.childCount > rows.size) flightsRows.removeViewAt(flightsRows.childCount - 1)
        while (flightsRows.childCount < rows.size) {
            flightsRows.addView(layoutInflater.inflate(R.layout.item_shelf_flight, flightsRows, false))
        }
        rows.forEachIndexed { index, flight ->
            val row = flightsRows.getChildAt(index)
            row.findViewById<TextView>(R.id.time).text = flight.time
            row.findViewById<TextView>(R.id.city).text = flight.city
            // Tanpa logo, kode maskapai tampil di kotaknya dan namanya ikut di samping nomor.
            val logo = airlineLogos[flight.airlineCode]
            row.findViewById<ImageView>(R.id.logo).apply {
                setImageBitmap(logo)
                contentDescription = flight.airlineName
                visibility = if (logo != null) View.VISIBLE else View.GONE
            }
            row.findViewById<TextView>(R.id.logo_code).apply {
                text = flight.airlineCode.ifEmpty { "?" }
                visibility = if (logo == null) View.VISIBLE else View.GONE
            }
            row.findViewById<TextView>(R.id.flight).text = flight.number
            row.findViewById<TextView>(R.id.status).apply {
                text = flight.status
                visibility = if (flight.status == null) View.GONE else View.VISIBLE
                setTextColor(colorOf(flight.tone.color))
            }
        }
    }

    companion object {
        /** Dari RemoteKeyService: waktu nonton anak habis saat sedang menonton. */
        const val EXTRA_LOCKED = "id.ringan.launcher.LOCKED"
        /** Dari RemoteKeyService: TV baru dinyalakan, tanyakan siapa yang menonton. */
        const val EXTRA_CHOOSE_VIEWER = "id.ringan.launcher.CHOOSE_VIEWER"
        /** Dari RemoteKeyService: Setelan Android dibuka tanpa PIN, minta PIN lalu buka lagi. */
        const val EXTRA_OPEN_SETTINGS = "id.ringan.launcher.OPEN_SETTINGS"
        /** Dari Pengaturan orang tua: tampilkan screensaver sekarang. */
        const val EXTRA_SHOW_SAVER = "id.ringan.launcher.SHOW_SAVER"

        private val KARAOKE_TILES = intArrayOf(
            R.drawable.tile_karaoke_1,
            R.drawable.tile_karaoke_2,
            R.drawable.tile_karaoke_3,
        )
        private const val ALL_APPS_KEY = "ringan:all-apps"
        private const val MENU_KEY = "ringan:menu"
        private const val COLUMNS = 5
        private const val FOCUS_SCALE = 1.12f
        private const val AVATAR_SCALE = 1.12f
        private const val AVATAR_DIM = 0.6f
        private const val FOCUS_ANIM_MS = 150L
        private const val IDLE_CHECK_MS = 30_000L
        private const val REFRESH_MS = 30_000L
        private const val WEATHER_REFRESH_MS = 30 * 60_000L
        private const val MAX_FLIGHTS = 3
        private const val PHOTO_FILE = "latar.jpg"
        private const val FLIGHTS_CACHE = "flights-cache.json"
        private const val LIVE_CACHE = "flights-live-cache.json"
        /** Cache lama yang hanya berisi keberangkatan dianggap kedaluwarsa. */
        private const val FLIGHTS_CACHE_KIND = "both"
        private const val FLIGHTS_ROTATE_MS = 10_000L
        // Permintaan yang gagal tidak memotong kuota, jadi cukup diberi jeda singkat.
        private const val FLIGHTS_RETRY_MS = 5 * 60_000L
    }
}

/**
 * Foto latar diperkecil secukupnya untuk layar (RGB_565, setengah memori ARGB) dan diputar sesuai
 * EXIF, karena foto ponsel sering disimpan miring dengan tanda putar saja. ExifInterface bawaan Android
 * cukup untuk membaca tanda putar, jadi tidak perlu library AndroidX.
 */
@SuppressLint("ExifInterface")
private fun decodePhoto(file: File, width: Int, height: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }) ?: return null
    val degrees = try {
        when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (e: IOException) {
        0f
    }
    if (degrees == 0f) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
}
