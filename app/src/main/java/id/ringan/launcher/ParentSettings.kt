package id.ringan.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import java.util.Locale

/**
 * Aturan nonton anak yang diubah langsung di TV, tanpa laptop. Disimpan di TV dan mengalahkan bagian
 * "parental" di config.json, supaya config.json yang dikirim ulang (misalnya untuk API key) tidak
 * menghapusnya. "Pakai lagi nilai dari config.json" menghapus semuanya.
 */
object ParentSettings {

    fun apply(context: Context, base: ParentalRules?): ParentalRules? {
        val prefs = prefs(context)
        val pin = prefs.getString(KEY_PIN, null) ?: base?.pin ?: return null
        val from = base ?: ParentalRules.DEFAULT
        return from.copy(
            pin = pin,
            limitMinutes = prefs.getInt(KEY_LIMIT, from.limitMinutes),
            bedtimeMinute = if (prefs.contains(KEY_BEDTIME)) {
                prefs.getInt(KEY_BEDTIME, NO_BEDTIME).takeIf { it != NO_BEDTIME }
            } else {
                from.bedtimeMinute
            },
            wakeupMinute = prefs.getInt(KEY_WAKEUP, from.wakeupMinute),
            unlockMinutes = prefs.getInt(KEY_UNLOCK, from.unlockMinutes),
        )
    }

    fun hasOverrides(context: Context) = prefs(context).all.isNotEmpty()

    fun reset(context: Context) = prefs(context).edit().clear().apply()

    private fun save(context: Context, key: String, value: Int) = prefs(context).edit().putInt(key, value).apply()

    private fun savePin(context: Context, pin: String) = prefs(context).edit().putString(KEY_PIN, pin).apply()

    private fun prefs(context: Context) = context.getSharedPreferences("parent_settings", Context.MODE_PRIVATE)

    /**
     * Menu pengaturan. Kalau belum ada PIN, orang tua membuat PIN dulu. Dalam mode orang tua menu
     * langsung terbuka; selain itu PIN diminta. [onChanged] dipanggil setiap ada yang tersimpan.
     */
    fun open(activity: Activity, onChanged: () -> Unit) {
        val rules = RinganConfig.load(activity).parental
        when {
            rules == null -> activity.askNewPin(onCancel = null) {
                savePin(activity, it)
                onChanged()
                showMenu(activity, onChanged)
            }
            Viewers.current(activity) == Viewer.PARENT -> showMenu(activity, onChanged)
            else -> activity.askParentPin(rules) { showMenu(activity, onChanged) }
        }
    }

    private fun showMenu(activity: Activity, onChanged: () -> Unit) {
        val rules = RinganConfig.load(activity).parental ?: return
        val back = { showMenu(activity, onChanged) }
        val reopen = {
            onChanged()
            back()
        }
        val items = mutableListOf<Pair<String, () -> Unit>>(
            activity.getString(R.string.settings_limit, activity.minutesText(rules.limitMinutes)) to {
                activity.askMinutes(R.string.settings_limit_title, LIMIT_CHOICES, rules.limitMinutes, back) {
                    save(activity, KEY_LIMIT, it)
                    reopen()
                }
            },
            activity.getString(R.string.settings_bedtime, rules.bedtimeMinute?.let(::clockOfDay) ?: activity.getString(R.string.value_none)) to {
                activity.askClock(R.string.settings_bedtime_title, rules.bedtimeMinute, allowNone = true, back) {
                    save(activity, KEY_BEDTIME, it ?: NO_BEDTIME)
                    reopen()
                }
            },
            activity.getString(R.string.settings_wakeup, clockOfDay(rules.wakeupMinute)) to {
                activity.askClock(R.string.settings_wakeup_title, rules.wakeupMinute, allowNone = false, back) {
                    if (it != null) save(activity, KEY_WAKEUP, it)
                    reopen()
                }
            },
            activity.getString(R.string.settings_unlock, activity.minutesText(rules.unlockMinutes)) to {
                activity.askMinutes(R.string.settings_unlock_title, UNLOCK_CHOICES, rules.unlockMinutes, back) {
                    save(activity, KEY_UNLOCK, it)
                    reopen()
                }
            },
            activity.getString(R.string.settings_pin) to {
                activity.askNewPin(back) {
                    savePin(activity, it)
                    activity.toast(R.string.pin_changed)
                    reopen()
                }
            },
            activity.getString(R.string.settings_dns, activity.dnsText()) to { activity.chooseDns { showMenu(activity, onChanged) } },
            activity.getString(R.string.settings_saver, activity.saverText(SaverSettings.minutes(activity))) to {
                activity.askSaverMinutes(back) {
                    SaverSettings.setMinutes(activity, it)
                    back()
                }
            },
            activity.getString(
                R.string.settings_saver_system,
                activity.getString(if (SaverSettings.systemEnabled(activity)) R.string.value_on else R.string.value_off),
            ) to { activity.toggleSystemSaver(back) },
            activity.getString(R.string.settings_saver_preview) to {
                activity.startActivity(Intent(activity, MainActivity::class.java).putExtra(MainActivity.EXTRA_SHOW_SAVER, true))
            },
        )
        if (hasOverrides(activity)) {
            items += activity.getString(R.string.settings_reset) to {
                reset(activity)
                activity.toast(R.string.settings_reset_done)
                onChanged()
                // Tanpa PIN di config.json, jam tayang ikut mati dan menunya tidak perlu dibuka lagi.
                if (RinganConfig.load(activity).parental != null) showMenu(activity, onChanged)
            }
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.settings_title)
            .setItems(items.map { it.first }.toTypedArray()) { _, which -> items[which].second() }
            .setNegativeButton(R.string.settings_close, null)
            .show()
    }

    private fun Activity.minutesText(minutes: Int): String = when {
        minutes == 0 -> getString(R.string.value_unlimited)
        minutes % 60 == 0 -> getString(R.string.unlock_hours, minutes / 60)
        else -> getString(R.string.unlock_minutes, minutes)
    }

    /** Satu roda menit; nilai sekarang ikut dimasukkan kalau tidak ada di daftar pilihan. */
    private fun Activity.askMinutes(title: Int, choices: List<Int>, current: Int, onCancel: () -> Unit, onPick: (Int) -> Unit) {
        val values = (choices + current).distinct().sorted()
        askWheels(
            getString(title),
            getString(R.string.wheel_hint),
            listOf(Wheel(values.map { minutesText(it) }, values.indexOf(current))),
            R.string.settings_save,
            onCancel = onCancel,
        ) { onPick(values[it[0]]) }
    }

    /** Roda jam dan menit (kelipatan 5); dengan [allowNone], jam "--" berarti tidak dipakai. */
    private fun Activity.askClock(title: Int, current: Int?, allowNone: Boolean, onCancel: () -> Unit, onPick: (Int?) -> Unit) {
        val hours = (if (allowNone) listOf(-1) else emptyList()) + (0..23).toList()
        val minutes = ((0..55 step 5).toList() + (current?.rem(60) ?: 0)).distinct().sorted()
        askWheels(
            getString(title),
            getString(if (allowNone) R.string.wheel_hint_clock_none else R.string.wheel_hint),
            listOf(
                Wheel(hours.map { if (it < 0) "--" else String.format(Locale.US, "%02d", it) }, hours.indexOf(current?.div(60) ?: -1).coerceAtLeast(0)),
                Wheel(minutes.map { String.format(Locale.US, "%02d", it) }, minutes.indexOf(current?.rem(60) ?: 0)),
            ),
            R.string.settings_save,
            separator = ":",
            onCancel = onCancel,
        ) { (hour, minute) -> onPick(hours[hour].takeIf { it >= 0 }?.let { it * 60 + minutes[minute] }) }
    }

    /** PIN baru 4 angka, dimasukkan dua kali supaya tidak salah ketik. */
    private fun Activity.askNewPin(onCancel: (() -> Unit)?, onPin: (String) -> Unit) {
        askPin(getString(R.string.pin_new_title), PIN_LENGTH, onCancel = onCancel) { first ->
            askPin(getString(R.string.pin_confirm_title), PIN_LENGTH, onCancel = onCancel) { second ->
                if (first == second) {
                    onPin(first)
                } else {
                    toast(R.string.pin_mismatch)
                    onCancel?.invoke()
                }
            }
        }
    }

    private fun Activity.saverText(minutes: Int): String =
        if (minutes == 0) getString(R.string.value_off) else getString(R.string.saver_after, minutes)

    private fun Activity.askSaverMinutes(onCancel: () -> Unit, onPick: (Int) -> Unit) {
        val values = SaverSettings.CHOICES
        askWheels(
            getString(R.string.settings_saver_title),
            getString(R.string.wheel_hint),
            listOf(Wheel(values.map { saverText(it) }, values.indexOf(SaverSettings.minutes(this)).coerceAtLeast(0))),
            R.string.settings_save,
            onCancel = onCancel,
        ) { onPick(values[it[0]]) }
    }

    private fun Activity.toggleSystemSaver(onDone: () -> Unit) {
        if (!PrivateDns.canChange(this)) {
            showPermissionNeeded(onDone)
            return
        }
        val message = when (SaverSettings.setSystem(this, !SaverSettings.systemEnabled(this))) {
            SaverSettings.Result.ON -> getString(R.string.saver_system_on, SaverSettings.minutes(this).takeIf { it > 0 } ?: 10)
            SaverSettings.Result.ON_TIMEOUT_UNCHANGED -> getString(R.string.saver_system_on_timeout)
            SaverSettings.Result.OFF -> getString(R.string.saver_system_off)
        }
        toast(message)
        onDone()
    }

    private fun Activity.showPermissionNeeded(onDone: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setMessage(if (PrivateDns.supported()) R.string.system_permission_needed else R.string.dns_unsupported)
            .setPositiveButton(android.R.string.ok) { _, _ -> onDone() }
            .setOnCancelListener { onDone() }
            .show()
    }

    private fun Activity.dnsText(): String {
        if (!PrivateDns.supported()) return getString(R.string.dns_unsupported_short)
        val host = PrivateDns.currentHost(this) ?: return getString(R.string.dns_off_short)
        return PrivateDns.PROVIDERS.firstOrNull { it.host == host }?.let { getString(it.shortLabel) } ?: host
    }

    private fun Activity.chooseDns(onDone: () -> Unit) {
        if (!PrivateDns.canChange(this)) {
            showPermissionNeeded(onDone)
            return
        }
        val current = PrivateDns.currentHost(this)
        val providers = PrivateDns.PROVIDERS
        AlertDialog.Builder(this)
            .setTitle(R.string.dns_title)
            .setSingleChoiceItems(
                providers.map { getString(it.label) }.toTypedArray(),
                providers.indexOfFirst { it.host == current },
            ) { dialog, which ->
                dialog.dismiss()
                val provider = providers[which]
                if (provider.host == current) {
                    onDone()
                    return@setSingleChoiceItems
                }
                val name = getString(provider.shortLabel)
                if (provider.host != null) toast(getString(R.string.dns_checking, name))
                PrivateDns.change(this, provider.host) { ok ->
                    toast(
                        when {
                            !ok -> getString(R.string.dns_failed, name)
                            provider.host == null -> getString(R.string.dns_off_done)
                            else -> getString(R.string.dns_on, name)
                        }
                    )
                    if (!isFinishing) onDone()
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onDone() }
            .setOnCancelListener { onDone() }
            .show()
    }

    private fun clockOfDay(minute: Int) = String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60)

    private const val KEY_PIN = "pin"
    private const val KEY_LIMIT = "limit_minutes"
    private const val KEY_BEDTIME = "bedtime_minute"
    private const val KEY_WAKEUP = "wakeup_minute"
    private const val KEY_UNLOCK = "unlock_minutes"
    private const val NO_BEDTIME = -1
    private const val PIN_LENGTH = 4

    private val LIMIT_CHOICES = listOf(0, 15, 30, 45, 60, 90, 120, 150, 180, 240)
    private val UNLOCK_CHOICES = listOf(15, 30, 45, 60, 90, 120)
}
