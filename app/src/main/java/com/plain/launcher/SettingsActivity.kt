package com.plain.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** Every option on one scrolling page: tap a row to change it. */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var pal: Palette
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout
    private var builtDark = false

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        setTheme(Palette.themeRes(this, prefs))
        super.onCreate(savedInstanceState)
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        pal = Palette.of(this, prefs)
        builtDark = pal.dark
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val side = Ui.dp(this@SettingsActivity, 28f)
            setPadding(side, Ui.dp(this@SettingsActivity, 24f), side, Ui.dp(this@SettingsActivity, 32f))
        }
        scroll.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(scroll)
        Ui.setupWindow(this, scroll, pal, hideStatusBar = !prefs.showStatusBar)
        AppRepo.loadAsync(this) { render() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        render()
    }

    /** Re-reads every value; also re-themes the screen if the theme changed. */
    private fun changed() {
        if (Palette.isDark(this, prefs) != builtDark) { recreate(); return }
        val y = scroll.scrollY
        pal = Palette.of(this, prefs)
        Ui.setupWindow(this, scroll, pal, hideStatusBar = !prefs.showStatusBar)
        render()
        scroll.post { scroll.scrollTo(0, y) }
    }

    // ------------------------------------------------------------------ rows

    private fun render() {
        list.removeAllViews()

        list.addView(Ui.text(this, pal, "settings", pal.labelSp * 1.3f).apply {
            setPadding(0, 0, 0, Ui.dp(this@SettingsActivity, 8f))
        })

        if (!isDefaultLauncher()) {
            row("make default", "tap to set") { requestDefault() }
        }

        section("home")
        row("apps on home", prefs.homeCount.toString()) {
            choose("apps on home", (0..Prefs.MAX_HOME_APPS).map { it.toString() }, prefs.homeCount) {
                prefs.homeCount = it
            }
        }
        for (i in 0 until prefs.homeCount) {
            val label = AppRepo.labelFor(prefs, prefs.slot(i)) ?: "empty"
            row("  app ${i + 1}", label) { pick(Prefs.slotTarget(i)) }
        }
        row("alignment", prefs.align) {
            choose("alignment", listOf("left", "center", "right"), prefs.align) { prefs.align = it }
        }
        row("text size", Prefs.TEXT_SIZE_NAMES[prefs.textSize]) {
            choose("text size", Prefs.TEXT_SIZE_NAMES.toList(), prefs.textSize) { prefs.textSize = it }
        }
        row("font", prefs.font) {
            choose("font", listOf("light", "sans", "condensed", "serif", "mono"), prefs.font) { prefs.font = it }
        }
        row("theme", prefs.theme) {
            choose("theme", listOf("dark", "light", "system"), prefs.theme) { prefs.theme = it }
        }
        toggle("clock", prefs.showClock) { prefs.showClock = it }
        row("clock format", when (prefs.clockFormat) { "12" -> "12-hour"; "24" -> "24-hour"; else -> "system" }) {
            choose("clock format", listOf("system", "12", "24"), prefs.clockFormat) { prefs.clockFormat = it }
        }
        toggle("date", prefs.showDate) { prefs.showDate = it }
        toggle("battery", prefs.showBattery) { prefs.showBattery = it }
        toggle("status bar", prefs.showStatusBar) { prefs.showStatusBar = it }

        section("bottom buttons")
        row("left", AppRepo.labelFor(prefs, prefs.leftKey) ?: "nothing") { pick(Prefs.TARGET_LEFT) }
        row("middle", "apps (fixed)") {}
        row("right", AppRepo.labelFor(prefs, prefs.rightKey) ?: "nothing") { pick(Prefs.TARGET_RIGHT) }

        section("app list")
        toggle("open keyboard automatically", prefs.autoKeyboard) { prefs.autoKeyboard = it }
        toggle("open app when only one matches", prefs.autoLaunch) { prefs.autoLaunch = it }
        val hiddenCount = prefs.hidden.size
        row("hidden apps", if (hiddenCount == 0) "none" else hiddenCount.toString()) { editHidden() }

        section("system")
        row("default launcher", if (isDefaultLauncher()) "plain" else "another launcher") {
            startSafely(Intent(Settings.ACTION_HOME_SETTINGS))
        }
        row("navigation", "uses the 3-button bar") {
            Toast.makeText(
                this,
                "HyperOS only allows gesture navigation with the stock launcher. " +
                    "Plain is built for the 3-button bar: back closes the app list, home returns here.",
                Toast.LENGTH_LONG
            ).show()
        }
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }
        row("version", version ?: "?") {}
    }

    private fun section(title: String) {
        list.addView(Ui.text(this, pal, title, pal.labelSp * 0.6f, dim = true).apply {
            setPadding(0, Ui.dp(this@SettingsActivity, 28f), 0, Ui.dp(this@SettingsActivity, 4f))
            isAllCaps = true
            letterSpacing = 0.1f
        })
    }

    private fun row(title: String, value: String, onClick: () -> Unit) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val v = Ui.dp(this@SettingsActivity, 12f)
            setPadding(0, v, 0, v)
            setOnClickListener { onClick() }
        }
        r.addView(Ui.text(this, pal, title, pal.labelSp * 0.75f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        r.addView(Ui.text(this, pal, value, pal.labelSp * 0.75f, dim = true).apply {
            setPadding(Ui.dp(this@SettingsActivity, 12f), 0, 0, 0)
        })
        list.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun toggle(title: String, value: Boolean, set: (Boolean) -> Unit) {
        row(title, if (value) "on" else "off") { set(!value); changed() }
    }

    private fun choose(title: String, options: List<String>, current: Int, set: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(options.toTypedArray(), current) { d, which ->
                d.dismiss(); set(which); changed()
            }
            .show()
    }

    private fun choose(title: String, options: List<String>, current: String, set: (String) -> Unit) =
        choose(title, options, options.indexOf(current)) { set(options[it]) }

    private fun pick(target: String) {
        startActivity(Intent(this, AppPickerActivity::class.java).putExtra(AppPickerActivity.EXTRA_TARGET, target))
    }

    private fun editHidden() {
        val hidden = prefs.hidden.toList()
        if (hidden.isEmpty()) {
            Toast.makeText(this, "long-press an app in the list and choose hide", Toast.LENGTH_LONG).show()
            return
        }
        val labels = hidden.map { key -> AppRepo.find(key)?.let { AppRepo.displayLabel(prefs, it) } ?: key }
        val checked = BooleanArray(hidden.size) { true }
        AlertDialog.Builder(this)
            .setTitle("hidden apps (untick to show)")
            .setMultiChoiceItems(labels.toTypedArray(), checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("save") { _, _ ->
                prefs.hidden = hidden.filterIndexed { i, _ -> checked[i] }.toSet()
                changed()
            }
            .setNegativeButton("cancel", null)
            .show()
    }

    // ------------------------------------------------------------------ default launcher

    private fun isDefaultLauncher(): Boolean {
        val rm = getSystemService(RoleManager::class.java)
        return rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && rm.isRoleHeld(RoleManager.ROLE_HOME)
    }

    private fun requestDefault() {
        val rm = getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_ROLE)
                return
            } catch (e: Exception) { /* fall through */ }
        }
        // HyperOS sometimes hides the role dialog; its "Default apps" page always works.
        startSafely(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    private fun startSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    companion object {
        private const val REQ_ROLE = 7
    }
}
