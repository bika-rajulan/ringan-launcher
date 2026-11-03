package id.ringan.launcher

import android.service.dreams.DreamService

/**
 * Screensaver sistem: tampilan yang sama dengan screensaver layar utama ([BoardSaver]), saat TV dibiarkan
 * diam di aplikasi lain. Diaktifkan dari Pengaturan orang tua (lihat [SaverSettings]). Tombol apa pun
 * menutupnya.
 */
class BoardDream : DreamService() {

    private var saver: BoardSaver? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        setContentView(R.layout.view_saver)
        RinganConfig.load(this)
        saver = BoardSaver(findViewById(R.id.saver_root))
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        running = true
        saver?.start()
    }

    override fun onDreamingStopped() {
        saver?.stop()
        running = false
        super.onDreamingStopped()
    }

    companion object {
        /** Waktu screensaver tidak dihitung sebagai jam tayang anak. */
        @Volatile
        var running = false
            private set
    }
}
