package com.plain.launcher

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import kotlin.math.max

/** Resolved colours, font and sizes for the current settings. */
class Palette(
    val dark: Boolean,
    val bg: Int,
    val fg: Int,
    val dim: Int,
    val typeface: Typeface,
    val labelSp: Float,
    val gravity: Int,
) {
    companion object {
        fun isDark(context: Context, prefs: Prefs): Boolean = when (prefs.theme) {
            "light" -> false
            "system" -> (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            else -> true
        }

        fun themeRes(context: Context, prefs: Prefs): Int =
            if (isDark(context, prefs)) R.style.Theme_Plain else R.style.Theme_Plain_Light

        fun of(context: Context, prefs: Prefs): Palette {
            val dark = isDark(context, prefs)
            val typeface = when (prefs.font) {
                "sans" -> Typeface.create("sans-serif", Typeface.NORMAL)
                "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                "serif" -> Typeface.SERIF
                "mono" -> Typeface.MONOSPACE
                else -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            }
            val gravity = when (prefs.align) {
                "center" -> Gravity.CENTER_HORIZONTAL
                "right" -> Gravity.END
                else -> Gravity.START
            }
            return Palette(
                dark = dark,
                bg = if (dark) Color.BLACK else Color.WHITE,
                fg = if (dark) Color.WHITE else Color.BLACK,
                dim = if (dark) 0xFF8A8A8A.toInt() else 0xFF6B6B6B.toInt(),
                typeface = typeface,
                labelSp = Prefs.TEXT_SIZES[prefs.textSize],
                gravity = gravity,
            )
        }
    }
}

object Ui {
    fun dp(context: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics).toInt()

    fun text(context: Context, pal: Palette, text: CharSequence, sizeSp: Float, dim: Boolean = false): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(if (dim) pal.dim else pal.fg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            typeface = pal.typeface
            includeFontPadding = true
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

    fun styleSearch(context: Context, pal: Palette, et: EditText) {
        et.background = null
        et.setTextColor(pal.fg)
        et.setHintTextColor(pal.dim)
        et.typeface = pal.typeface
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, pal.labelSp * 0.85f)
        et.textCursorDrawable = GradientDrawable().apply {
            setColor(pal.fg)
            setSize(dp(context, 2f), dp(context, 24f))
        }
    }

    /**
     * Draws edge to edge with a solid background and pads [root] so content never sits
     * under the status bar, the 3-button navigation bar or the keyboard.
     */
    fun setupWindow(activity: Activity, root: View, pal: Palette, hideStatusBar: Boolean) {
        val window = activity.window
        window.setDecorFitsSystemWindows(false)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = pal.bg
        }
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
        window.decorView.setBackgroundColor(pal.bg)
        root.setBackgroundColor(pal.bg)

        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, max(bars.bottom, ime.bottom))
            WindowInsets.CONSUMED
        }
        root.requestApplyInsets()

        window.decorView.post {
            val c = window.insetsController ?: return@post
            val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            c.setSystemBarsAppearance(if (pal.dark) 0 else lightMask, lightMask)
            if (hideStatusBar) {
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                c.hide(WindowInsets.Type.statusBars())
            } else {
                c.show(WindowInsets.Type.statusBars())
            }
        }
    }

    fun showKeyboard(view: EditText) {
        view.requestFocus()
        view.post {
            view.windowInsetsController?.show(WindowInsets.Type.ime())
            // Some OEM builds ignore the insets controller; IMM is the reliable fallback.
            val imm = view.context.getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun hideKeyboard(view: View) {
        val imm = view.context.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
    }
}
