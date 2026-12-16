package com.plain.launcher

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout

/** Pick what goes into a home slot or one of the two side buttons. */
class AppPickerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = Prefs(this)
        setTheme(Palette.themeRes(this, prefs))
        super.onCreate(savedInstanceState)
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val target = intent.getStringExtra(EXTRA_TARGET)
        if (target == null) { finish(); return }
        val pal = Palette.of(this, prefs)

        val isButton = target == Prefs.TARGET_LEFT || target == Prefs.TARGET_RIGHT
        val extras = buildList {
            add(Row(Prefs.KEY_DIAL, "phone (default dialer)", null))
            add(Row(Prefs.KEY_CAMERA, "camera (default camera)", null))
            if (isButton) add(Row(Prefs.KEY_NONE, "nothing (empty button)", null))
        }
        val title = when (target) {
            Prefs.TARGET_LEFT -> "left button"
            Prefs.TARGET_RIGHT -> "right button"
            else -> "home app ${target.removePrefix("slot:").toIntOrNull()?.plus(1) ?: ""}"
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val side = Ui.dp(this, 28f)
        root.addView(Ui.text(this, pal, title, pal.labelSp * 0.7f, dim = true).apply {
            setPadding(side, Ui.dp(this@AppPickerActivity, 24f), side, 0)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val panel = AppListPanel(
            context = this,
            prefs = prefs,
            pal = pal,
            extras = extras,
            autoLaunch = false,
            headerAction = null,
            onSelect = { row, _ ->
                prefs.setTarget(target, row.key)
                finish()
            },
            onLongPress = null,
        )
        root.addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        Ui.setupWindow(this, root, pal, hideStatusBar = !prefs.showStatusBar)

        panel.setApps(AppRepo.cached())
        AppRepo.loadAsync(this) { panel.setApps(it) }
        if (prefs.autoKeyboard) Ui.showKeyboard(panel.search)
    }

    companion object {
        const val EXTRA_TARGET = "target"
    }
}
