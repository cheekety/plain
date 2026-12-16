package com.plain.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * The launcher. One screen, no gestures:
 *
 *   clock / date · battery
 *   your favourite apps (text only)
 *   [ phone ]      [ apps ]      [ camera ]   <- three on-screen buttons
 *
 * Designed around the 3-button navigation bar that HyperOS forces on third-party
 * launchers: Back closes the drawer, Home always returns to a clean home screen,
 * and the layout is padded so nothing sits under the navigation bar.
 */
class HomeActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var pal: Palette
    private lateinit var root: FrameLayout
    private lateinit var home: LinearLayout
    private lateinit var slotsColumn: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var drawer: AppListPanel
    private var batteryView: TextView? = null
    private var dialog: AlertDialog? = null

    private var builtVersion = -1
    private var builtDark = false
    private var batteryRegistered = false
    private var builtConfigKey = ""

    private val launcherApps by lazy { getSystemService(LauncherApps::class.java) }

    private val appsCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = appsChanged()
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = appsChanged()
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = appsChanged()
        override fun onPackagesAvailable(p: Array<out String>?, user: UserHandle?, replacing: Boolean) = appsChanged()
        override fun onPackagesUnavailable(p: Array<out String>?, user: UserHandle?, replacing: Boolean) = appsChanged()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = updateBattery(intent)
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        setTheme(Palette.themeRes(this, prefs))
        super.onCreate(savedInstanceState)
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        root = FrameLayout(this)
        setContentView(root)
        launcherApps.registerCallback(appsCallback, Handler(Looper.getMainLooper()))
        build()
        AppRepo.loadAsync(this) { refreshApps(it) }

        if (!prefs.hintShown) {
            prefs.hintShown = true
            Toast.makeText(this, "long-press empty space for settings", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        launcherApps.unregisterCallback(appsCallback)
        dialog?.dismiss()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        if (prefs.showBattery && !batteryRegistered) {
            val sticky = registerReceiver(
                batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED
            )
            batteryRegistered = true
            updateBattery(sticky)
        }
    }

    override fun onResume() {
        super.onResume()
        if (Palette.isDark(this, prefs) != builtDark) {
            recreate(); return
        }
        if (prefs.version != builtVersion) {
            build()
            refreshApps(AppRepo.cached())
        }
    }

    override fun onStop() {
        super.onStop()
        if (batteryRegistered) {
            unregisterReceiver(batteryReceiver)
            batteryRegistered = false
        }
        // Coming back to the launcher should always land on a clean home screen.
        closeDrawer()
        dialog?.dismiss()
    }

    /** The navigation bar's Home button while we're already in front. */
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        dialog?.dismiss()
        if (isDrawerOpen()) closeDrawer()
    }

    /** The navigation bar's Back button: closes the drawer; on home it does nothing. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (isDrawerOpen()) closeDrawer()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Palette.isDark(this, prefs) != builtDark) { recreate(); return }
        // Only redraw when something that affects our layout changed. HyperOS sends
        // configuration changes quite often; rebuilding on each one makes the screen flash.
        val key = layoutConfigKey(newConfig)
        if (key != builtConfigKey) build()
    }

    private fun layoutConfigKey(c: Configuration) =
        "${c.densityDpi}|${c.fontScale}|${c.screenWidthDp}|${c.locales}"

    // ------------------------------------------------------------------ building

    private fun build() {
        pal = Palette.of(this, prefs)
        builtDark = pal.dark
        builtVersion = prefs.version
        builtConfigKey = layoutConfigKey(resources.configuration)
        val drawerWasOpen = this::drawer.isInitialized && isDrawerOpen()

        root.removeAllViews()
        home = buildHome()
        drawer = AppListPanel(
            context = this,
            prefs = prefs,
            pal = pal,
            extras = emptyList(),
            autoLaunch = prefs.autoLaunch,
            headerAction = "settings" to { openSettings() },
            onSelect = { row, v -> launch(row.key, v) },
            onLongPress = { row -> appMenu(row) },
        )
        drawer.visibility = View.GONE
        root.addView(home, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(drawer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        Ui.setupWindow(this, root, pal, hideStatusBar = !prefs.showStatusBar)
        if (drawerWasOpen) openDrawer(showKeyboard = false)
        if (batteryView != null) {
            updateBattery(registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED))
        }
    }

    private fun buildHome(): LinearLayout {
        val side = Ui.dp(this, 32f)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = pal.gravity
            setPadding(side, Ui.dp(this@HomeActivity, 40f), side, 0)
            setOnLongClickListener { openSettings(); true }
        }

        // Clock
        if (prefs.showClock) {
            val pattern = when (prefs.clockFormat) {
                "12" -> "h:mm" to "h:mm"
                "24" -> "HH:mm" to "HH:mm"
                else -> "h:mm" to "HH:mm"
            }
            val clock = TextClock(this).apply {
                format12Hour = pattern.first
                format24Hour = pattern.second
                setTextColor(pal.fg)
                typeface = pal.typeface
                setTextSize(TypedValue.COMPLEX_UNIT_SP, pal.labelSp * 2.6f)
                includeFontPadding = false
                setOnClickListener { startSafely(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
                setOnLongClickListener { openSettings(); true }
            }
            col.addView(clock, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }

        // Date · battery
        if (prefs.showDate || prefs.showBattery) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(this@HomeActivity, 6f), 0, 0)
            }
            val small = pal.labelSp * 0.7f
            if (prefs.showDate) {
                val fmt = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM")
                val date = TextClock(this).apply {
                    format12Hour = fmt
                    format24Hour = fmt
                    setTextColor(pal.dim)
                    typeface = pal.typeface
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, small)
                    setOnClickListener { openCalendar() }
                }
                row.addView(date)
            }
            batteryView = if (prefs.showBattery) {
                Ui.text(this, pal, "", small, dim = true).also { tv ->
                    tv.setOnClickListener { startSafely(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
                    row.addView(tv)
                }
            } else null
            col.addView(row, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        } else {
            batteryView = null
        }

        col.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // Favourite apps
        slotsColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = pal.gravity
        }
        col.addView(slotsColumn, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        col.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // The three buttons
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@HomeActivity, 8f), 0, Ui.dp(this@HomeActivity, 20f))
        }
        col.addView(bottomBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        renderSlots()
        renderBottomBar()
        return col
    }

    private fun renderSlots() {
        slotsColumn.removeAllViews()
        val pad = Ui.dp(this, 9f)
        for (i in 0 until prefs.homeCount) {
            val key = prefs.slot(i)
            val label = AppRepo.labelFor(prefs, key)
            val tv = if (label != null && key != null) {
                Ui.text(this, pal, label, pal.labelSp).apply {
                    setOnClickListener { v -> launch(key, v) }
                    setOnLongClickListener { slotMenu(i, key); true }
                }
            } else {
                // Still loading the app list? Leave the row blank instead of flashing "+ add app".
                val loading = key != null && !AppRepo.isSpecial(key) && AppRepo.cached().isEmpty()
                Ui.text(this, pal, if (loading) "" else "+ add app", pal.labelSp * 0.8f, dim = true).apply {
                    setOnClickListener { pick(Prefs.slotTarget(i)) }
                    setOnLongClickListener { openSettings(); true }
                }
            }
            tv.setPadding(0, pad, 0, pad)
            tv.gravity = pal.gravity
            slotsColumn.addView(tv, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
    }

    private fun renderBottomBar() {
        bottomBar.removeAllViews()
        val size = pal.labelSp * 0.75f
        val vpad = Ui.dp(this, 14f)

        fun button(text: String, gravity: Int, onClick: (View) -> Unit, onLong: () -> Unit): TextView =
            Ui.text(this, pal, text, size).apply {
                this.gravity = gravity or Gravity.CENTER_VERTICAL
                setPadding(0, vpad, 0, vpad)
                setOnClickListener(onClick)
                setOnLongClickListener { onLong(); true }
            }

        val leftLabel = AppRepo.labelFor(prefs, prefs.leftKey).orEmpty()
        val rightLabel = AppRepo.labelFor(prefs, prefs.rightKey).orEmpty()
        val lp = { LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f) }

        bottomBar.addView(button(leftLabel, Gravity.START,
            { v -> if (leftLabel.isNotEmpty()) launch(prefs.leftKey, v) },
            { pick(Prefs.TARGET_LEFT) }), lp())
        bottomBar.addView(button("apps", Gravity.CENTER_HORIZONTAL,
            { openDrawer(showKeyboard = prefs.autoKeyboard) },
            { openSettings() }), lp())
        bottomBar.addView(button(rightLabel, Gravity.END,
            { v -> if (rightLabel.isNotEmpty()) launch(prefs.rightKey, v) },
            { pick(Prefs.TARGET_RIGHT) }), lp())
    }

    private fun refreshApps(apps: List<AppEntry>) {
        if (!this::drawer.isInitialized) return
        drawer.setApps(apps)
        renderSlots()
        renderBottomBar()
    }

    private fun appsChanged() {
        AppRepo.invalidate()
        AppRepo.loadAsync(this) { refreshApps(it) }
    }

    // ------------------------------------------------------------------ drawer

    private fun isDrawerOpen() = this::drawer.isInitialized && drawer.visibility == View.VISIBLE

    private fun openDrawer(showKeyboard: Boolean) {
        drawer.reset()
        drawer.visibility = View.VISIBLE
        home.visibility = View.INVISIBLE
        if (showKeyboard) Ui.showKeyboard(drawer.search)
    }

    private fun closeDrawer() {
        if (!this::drawer.isInitialized) return
        Ui.hideKeyboard(drawer.search)
        drawer.visibility = View.GONE
        home.visibility = View.VISIBLE
        drawer.reset()
    }

    // ------------------------------------------------------------------ actions

    private fun launch(key: String, source: View?) {
        if (!AppRepo.launch(this, key, source)) {
            Toast.makeText(this, "can't open that", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startSafely(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(this, "no app for that", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openCalendar() {
        val uri = CalendarContract.CONTENT_URI.buildUpon()
            .appendPath("time").appendPath(System.currentTimeMillis().toString()).build()
        startSafely(Intent(Intent.ACTION_VIEW, uri))
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun pick(target: String) {
        startActivity(Intent(this, AppPickerActivity::class.java).putExtra(AppPickerActivity.EXTRA_TARGET, target))
    }

    private fun updateBattery(intent: Intent?) {
        val tv = batteryView ?: return
        intent ?: return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val pct = level * 100 / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val sep = if (prefs.showDate) "  ·  " else ""
        tv.text = if (charging) "$sep$pct% charging" else "$sep$pct%"
    }

    // ------------------------------------------------------------------ menus

    private fun showMenu(title: String, items: List<Pair<String, () -> Unit>>) {
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(items.map { it.first }.toTypedArray()) { _, which -> items[which].second() }
            .show()
    }

    /** Long-press on an app in the drawer. */
    private fun appMenu(row: Row) {
        val key = row.key
        showMenu(row.label, listOf(
            "add to home" to { addToHome(key) },
            "rename" to { rename(key, row.app?.defaultLabel ?: row.label) },
            "hide" to {
                prefs.hidden = prefs.hidden + key
                drawer.setApps(AppRepo.cached())
                Toast.makeText(this, "hidden — unhide in settings", Toast.LENGTH_SHORT).show()
            },
            "app info" to { AppRepo.openAppInfo(this, key) },
            "uninstall" to { AppRepo.uninstall(this, key) },
        ))
    }

    /** Long-press on a home app. */
    private fun slotMenu(i: Int, key: String) {
        val items = mutableListOf<Pair<String, () -> Unit>>(
            "change" to { pick(Prefs.slotTarget(i)) },
            "rename" to { rename(key, AppRepo.find(key)?.defaultLabel ?: AppRepo.labelFor(prefs, key).orEmpty()) },
            "remove from home" to { prefs.setSlot(i, null); builtVersion = prefs.version; renderSlots() },
        )
        if (!AppRepo.isSpecial(key)) items += "app info" to { AppRepo.openAppInfo(this, key) }
        items += "settings" to { openSettings() }
        showMenu(AppRepo.labelFor(prefs, key).orEmpty(), items)
    }

    private fun addToHome(key: String) {
        val count = prefs.homeCount
        val free = (0 until count).firstOrNull { AppRepo.labelFor(prefs, prefs.slot(it)) == null }
        when {
            free != null -> prefs.setSlot(free, key)
            count < Prefs.MAX_HOME_APPS -> {
                prefs.homeCount = count + 1
                prefs.setSlot(count, key)
            }
            else -> {
                Toast.makeText(this, "home is full (${Prefs.MAX_HOME_APPS} apps)", Toast.LENGTH_SHORT).show()
                return
            }
        }
        builtVersion = prefs.version
        renderSlots()
        closeDrawer()
    }

    private fun rename(key: String, original: String) {
        val input = EditText(this).apply {
            setText(prefs.customLabel(key) ?: "")
            hint = original
            isSingleLine = true
            setSelection(text.length)
        }
        val box = FrameLayout(this).apply {
            val p = Ui.dp(this@HomeActivity, 20f)
            setPadding(p, Ui.dp(this@HomeActivity, 8f), p, 0)
            addView(input)
        }
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this)
            .setTitle("rename")
            .setView(box)
            .setPositiveButton("save") { _, _ -> applyRename(key, input.text.toString()) }
            .setNeutralButton("reset") { _, _ -> applyRename(key, null) }
            .setNegativeButton("cancel", null)
            .show()
        Ui.showKeyboard(input)
    }

    private fun applyRename(key: String, label: String?) {
        prefs.setCustomLabel(key, label)
        builtVersion = prefs.version
        drawer.setApps(AppRepo.cached())
        renderSlots()
        renderBottomBar()
    }
}
