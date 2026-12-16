package com.plain.launcher

import android.content.Context
import android.content.SharedPreferences

/**
 * All user settings. Every change bumps [version] so screens that are already
 * open (the home screen) know to redraw themselves when they come back.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("plain_prefs", Context.MODE_PRIVATE)

    val version: Int get() = sp.getInt(K_VERSION, 0)

    private inline fun edit(block: SharedPreferences.Editor.() -> Unit) {
        sp.edit().apply(block).putInt(K_VERSION, version + 1).apply()
    }

    // ---- look ----
    /** "dark", "light" or "system". */
    var theme: String
        get() = sp.getString("theme", "dark") ?: "dark"
        set(v) = edit { putString("theme", v) }

    /** "left", "center" or "right". */
    var align: String
        get() = sp.getString("align", "left") ?: "left"
        set(v) = edit { putString("align", v) }

    /** Index into [TEXT_SIZES]. */
    var textSize: Int
        get() = sp.getInt("text_size", 2).coerceIn(0, TEXT_SIZES.lastIndex)
        set(v) = edit { putInt("text_size", v) }

    /** "light", "sans", "condensed", "serif" or "mono". */
    var font: String
        get() = sp.getString("font", "light") ?: "light"
        set(v) = edit { putString("font", v) }

    var showClock: Boolean
        get() = sp.getBoolean("show_clock", true)
        set(v) = edit { putBoolean("show_clock", v) }

    var showDate: Boolean
        get() = sp.getBoolean("show_date", true)
        set(v) = edit { putBoolean("show_date", v) }

    var showBattery: Boolean
        get() = sp.getBoolean("show_battery", true)
        set(v) = edit { putBoolean("show_battery", v) }

    var showStatusBar: Boolean
        get() = sp.getBoolean("show_status_bar", true)
        set(v) = edit { putBoolean("show_status_bar", v) }

    /** "system", "12" or "24". */
    var clockFormat: String
        get() = sp.getString("clock_format", "system") ?: "system"
        set(v) = edit { putString("clock_format", v) }

    // ---- home ----
    var homeCount: Int
        get() = sp.getInt("home_count", 4).coerceIn(0, MAX_HOME_APPS)
        set(v) = edit { putInt("home_count", v.coerceIn(0, MAX_HOME_APPS)) }

    fun slot(i: Int): String? = sp.getString("slot_$i", null)
    fun setSlot(i: Int, key: String?) = edit {
        if (key == null) remove("slot_$i") else putString("slot_$i", key)
    }

    /** The three on-screen buttons at the bottom of home: [leftKey] · apps · [rightKey]. */
    var leftKey: String
        get() = sp.getString("left_key", KEY_DIAL) ?: KEY_DIAL
        set(v) = edit { putString("left_key", v) }

    var rightKey: String
        get() = sp.getString("right_key", KEY_CAMERA) ?: KEY_CAMERA
        set(v) = edit { putString("right_key", v) }

    /** Saves [key] into a picker target: "slot:N", "left" or "right". */
    fun setTarget(target: String, key: String) {
        when {
            target == TARGET_LEFT -> leftKey = key
            target == TARGET_RIGHT -> rightKey = key
            target.startsWith("slot:") -> {
                val i = target.removePrefix("slot:").toIntOrNull() ?: return
                setSlot(i, if (key == KEY_NONE) null else key)
            }
        }
    }

    // ---- drawer ----
    var autoKeyboard: Boolean
        get() = sp.getBoolean("auto_keyboard", true)
        set(v) = edit { putBoolean("auto_keyboard", v) }

    var autoLaunch: Boolean
        get() = sp.getBoolean("auto_launch", true)
        set(v) = edit { putBoolean("auto_launch", v) }

    var hidden: Set<String>
        get() = sp.getStringSet("hidden", emptySet())?.toSet() ?: emptySet()
        set(v) = edit { putStringSet("hidden", v.toSet()) }

    fun customLabel(key: String): String? = sp.getString("label_$key", null)
    fun setCustomLabel(key: String, label: String?) = edit {
        if (label.isNullOrBlank()) remove("label_$key") else putString("label_$key", label.trim())
    }

    var hintShown: Boolean
        get() = sp.getBoolean("hint_shown", false)
        set(v) = sp.edit().putBoolean("hint_shown", v).apply()

    companion object {
        private const val K_VERSION = "version"
        const val MAX_HOME_APPS = 8
        val TEXT_SIZES = floatArrayOf(18f, 21f, 24f, 28f, 32f)
        val TEXT_SIZE_NAMES = arrayOf("smallest", "small", "medium", "large", "largest")

        const val KEY_DIAL = "special:dial"
        const val KEY_CAMERA = "special:camera"
        const val KEY_NONE = "special:none"

        const val TARGET_LEFT = "left"
        const val TARGET_RIGHT = "right"
        fun slotTarget(i: Int) = "slot:$i"
    }
}
