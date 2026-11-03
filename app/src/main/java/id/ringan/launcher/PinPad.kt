package id.ringan.launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.Dialog
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * PIN gaya iPhone: titik-titik di atas, tombol angka bulat 3x4 di bawahnya, menutupi seluruh layar.
 * Tombol dipilih dengan panah remote lalu OK; tombol angka di remote (kalau ada) langsung mengetik.
 * PIN dicek begitu semua angka terisi. Kalau [accept] menolak, titiknya bergetar lalu kosong lagi dan
 * layar ini tetap terbuka. [onCancel] dipanggil saat Batal atau Kembali ditekan.
 */
fun Activity.askPin(
    title: String,
    length: Int,
    accept: (String) -> Boolean = { true },
    onCancel: (() -> Unit)? = null,
    onDone: (String) -> Unit,
) {
    val dialog = Dialog(this, R.style.Theme_Ringan_PinPad)
    dialog.setContentView(R.layout.dialog_pin)
    dialog.findViewById<TextView>(R.id.pin_title).text = title
    val hint = dialog.findViewById<TextView>(R.id.pin_hint)
    val dots = dialog.findViewById<LinearLayout>(R.id.pin_dots)
    val keys = dialog.findViewById<LinearLayout>(R.id.pin_keys)
    val density = resources.displayMetrics.density
    val entered = StringBuilder()
    var checking = false

    repeat(length) {
        dots.addView(View(this).apply { setBackgroundResource(R.drawable.pin_dot) },
            LinearLayout.LayoutParams((DOT_DP * density).toInt(), (DOT_DP * density).toInt()).apply {
                val gap = (DOT_GAP_DP * density / 2).toInt()
                setMargins(gap, 0, gap, 0)
            })
    }
    val showDots = { (0 until dots.childCount).forEach { dots.getChildAt(it).isActivated = it < entered.length } }

    val type = { digit: Char ->
        if (!checking && entered.length < length) {
            entered.append(digit)
            showDots()
            hint.setText(R.string.pin_pad_hint)
            hint.setTextColor(colorOf(R.color.text_secondary))
            if (entered.length == length) {
                checking = true
                // Titik terakhir sempat terlihat terisi sebelum PIN dicek, seperti di iPhone.
                dots.postDelayed({
                    val pin = entered.toString()
                    if (accept(pin)) {
                        dialog.dismiss()
                        onDone(pin)
                    } else {
                        hint.setText(R.string.pin_wrong)
                        hint.setTextColor(colorOf(R.color.status_bad))
                        shake(dots) {
                            entered.clear()
                            showDots()
                            checking = false
                        }
                    }
                }, CHECK_DELAY_MS)
            }
        }
    }
    val erase = {
        if (!checking && entered.isNotEmpty()) {
            entered.deleteCharAt(entered.lastIndex)
            showDots()
        }
    }

    val gap = (KEY_GAP_DP * density).toInt()
    var first: View? = null
    KEYS.forEachIndexed { r, row ->
        val line = LinearLayout(this).apply { clipChildren = false }
        keys.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { if (r > 0) topMargin = gap * 3 / 4 })
        row.forEachIndexed { c, key ->
            val view = when (key) {
                CANCEL -> TextView(this).apply {
                    setText(R.string.pin_cancel)
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setTextColor(colorsOf(R.color.pill_text))
                    setBackgroundResource(R.drawable.pin_key_plain_bg)
                    isFocusable = true
                    setOnClickListener { dialog.cancel() }
                }
                ERASE -> ImageView(this).apply {
                    setImageResource(R.drawable.ic_backspace)
                    imageTintList = colorsOf(R.color.pill_text)
                    scaleType = ImageView.ScaleType.CENTER
                    contentDescription = getString(R.string.pin_delete)
                    setBackgroundResource(R.drawable.pin_key_plain_bg)
                    isFocusable = true
                    setOnClickListener { erase() }
                }
                else -> layoutInflater.inflate(R.layout.item_pin_key, line, false).apply {
                    findViewById<TextView>(R.id.pin_digit).text = key.take(1)
                    findViewById<TextView>(R.id.pin_letters).text = key.drop(1)
                    contentDescription = key.take(1)
                    setOnClickListener { type(key[0]) }
                }
            }
            val size = resources.getDimensionPixelSize(R.dimen.pin_key)
            line.addView(view, LinearLayout.LayoutParams(size, size).apply { if (c > 0) marginStart = gap })
            view.setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) KEY_SCALE else 1f).scaleY(if (hasFocus) KEY_SCALE else 1f)
                    .setDuration(KEY_ANIM_MS).start()
            }
            if (first == null) first = view
        }
    }

    dialog.setOnKeyListener { _, keyCode, event ->
        val digit = when (keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (keyCode - KeyEvent.KEYCODE_0)
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> '0' + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)
            else -> null
        }
        when {
            digit != null -> {
                if (event.action == KeyEvent.ACTION_DOWN) type(digit)
                true
            }
            keyCode == KeyEvent.KEYCODE_DEL -> {
                if (event.action == KeyEvent.ACTION_DOWN) erase()
                true
            }
            else -> false
        }
    }
    dialog.setOnCancelListener { onCancel?.invoke() }
    dialog.show()
    first?.requestFocus()
}

private fun shake(view: View, onEnd: () -> Unit) {
    val distance = 14 * view.resources.displayMetrics.density
    ObjectAnimator.ofFloat(view, View.TRANSLATION_X, 0f, distance, -distance, distance * 0.7f, -distance * 0.7f, distance * 0.3f, 0f)
        .setDuration(SHAKE_MS)
        .apply {
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = onEnd()
            })
        }
        .start()
}

private const val CANCEL = "batal"
private const val ERASE = "hapus"

/** Angka diikuti huruf di bawahnya, seperti papan angka telepon. */
private val KEYS = listOf(
    listOf("1", "2ABC", "3DEF"),
    listOf("4GHI", "5JKL", "6MNO"),
    listOf("7PQRS", "8TUV", "9WXYZ"),
    listOf(CANCEL, "0", ERASE),
)

private const val DOT_DP = 13
private const val DOT_GAP_DP = 22
private const val KEY_GAP_DP = 24
private const val KEY_SCALE = 1.1f
private const val KEY_ANIM_MS = 120L
private const val CHECK_DELAY_MS = 150L
private const val SHAKE_MS = 400L
