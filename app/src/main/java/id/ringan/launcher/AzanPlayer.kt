package id.ringan.launcher

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Memutar rekaman azan dari folder suara/ (dikirim lewat scripts/kirim-suara.sh) seperti suara media,
 * jadi ikut volume TV. Tanpa bel dan tanpa pengumuman: azan langsung diputar.
 */
class AzanPlayer(context: Context) {

    private val recordings = context.getExternalFilesDir(null)?.let { File(it, "suara") }
    private var player: MediaPlayer? = null

    fun hasRecording(names: List<String>) = names.any { recording(it) != null }

    /** Memutar rekaman pertama yang ada dari [names] sampai habis; false kalau tidak ada satu pun. */
    fun play(names: List<String>, onEnded: () -> Unit): Boolean {
        val file = names.firstNotNullOfOrNull(::recording) ?: return false
        stop()
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            // Lewat file descriptor: pemutar media sistem belum tentu boleh membuka folder data aplikasi.
            FileInputStream(file).use { next.setDataSource(it.fd) }
        } catch (e: IOException) {
            next.release()
            return false
        } catch (e: RuntimeException) {
            next.release()
            return false
        }
        next.setOnPreparedListener { it.start() }
        next.setOnCompletionListener {
            release(it)
            onEnded()
        }
        next.setOnErrorListener { failed, _, _ ->
            release(failed)
            onEnded()
            true
        }
        player = next
        next.prepareAsync()
        return true
    }

    fun stop() {
        player?.release()
        player = null
    }

    private fun release(finished: MediaPlayer) {
        if (player === finished) player = null
        finished.release()
    }

    private fun recording(name: String): File? =
        recordings?.let { dir -> AUDIO_TYPES.map { File(dir, "$name.$it") }.firstOrNull { it.isFile } }

    private companion object {
        val AUDIO_TYPES = listOf("wav", "mp3", "ogg")
    }
}
