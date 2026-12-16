package com.plain.launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.Collator
import java.text.Normalizer

/** A row in the list: an app, or one of the built-in shortcuts (phone, camera, none). */
class Row(val key: String, val label: String, val app: AppEntry?) {
    val norm: String = normalize(label)
    val initials: String = norm.split(' ', '-', '.', '_').filter { it.isNotEmpty() }.joinToString("") { it.take(1) }

    companion object {
        private val MARKS = Regex("\\p{Mn}+")
        fun normalize(s: CharSequence): String =
            MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase().trim()
    }
}

/**
 * Search box + alphabetical list. No gestures needed: type to filter, tap to open,
 * long-press for options. Enter opens the first match.
 */
class AppListPanel(
    context: Context,
    private val prefs: Prefs,
    private val pal: Palette,
    private val extras: List<Row>,
    private val autoLaunch: Boolean,
    headerAction: Pair<String, () -> Unit>?,
    private val onSelect: (Row, View) -> Unit,
    private val onLongPress: ((Row) -> Unit)?,
) : LinearLayout(context) {

    val search = EditText(context)
    private val list = ListView(context)
    private var all: List<Row> = emptyList()
    private var shown: List<Row> = emptyList()
    private var lastQueryLength = 0

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: Ui.text(context, pal, "", pal.labelSp * 0.85f).apply {
                val v = Ui.dp(context, 11f)
                setPadding(0, v, 0, v)
                gravity = pal.gravity or android.view.Gravity.CENTER_VERTICAL
                layoutParams = AbsListView.LayoutParams(
                    AbsListView.LayoutParams.MATCH_PARENT, AbsListView.LayoutParams.WRAP_CONTENT
                )
            }
            val row = shown[position]
            tv.text = row.label
            tv.setTextColor(if (row.app == null) pal.dim else pal.fg)
            return tv
        }
    }

    init {
        orientation = VERTICAL
        val side = Ui.dp(context, 28f)
        setPadding(side, Ui.dp(context, 16f), side, 0)
        setBackgroundColor(pal.bg)

        // Header: search box (+ optional "settings" link, so nothing needs a gesture).
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        Ui.styleSearch(context, pal, search)
        search.hint = "search"
        search.isSingleLine = true
        search.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        search.imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        search.setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 8f))
        header.addView(search, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        if (headerAction != null) {
            val link = Ui.text(context, pal, headerAction.first, pal.labelSp * 0.6f, dim = true).apply {
                setPadding(Ui.dp(context, 16f), Ui.dp(context, 12f), 0, Ui.dp(context, 12f))
                setOnClickListener { headerAction.second() }
            }
            header.addView(link)
        }
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(View(context).apply { setBackgroundColor(pal.dim) },
            LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 1f).coerceAtLeast(1)))

        list.divider = null
        list.selector = ColorDrawable(Color.TRANSPARENT)
        list.isVerticalScrollBarEnabled = false
        list.isFastScrollEnabled = true
        list.overScrollMode = OVER_SCROLL_NEVER
        list.clipToPadding = false
        list.setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 8f))
        list.adapter = adapter
        list.setOnItemClickListener { _, view, position, _ -> onSelect(shown[position], view) }
        if (onLongPress != null) {
            list.setOnItemLongClickListener { _, _, position, _ ->
                val row = shown[position]
                if (row.app != null) { onLongPress.invoke(row); true } else false
            }
        }
        // Scrolling the list puts the keyboard away so you can see the whole list.
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, state: Int) {
                if (state == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) Ui.hideKeyboard(search)
            }
            override fun onScroll(v: AbsListView?, first: Int, visible: Int, total: Int) {}
        })
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = filter(s?.toString().orEmpty())
        })
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_NULL) {
                shown.firstOrNull()?.let { onSelect(it, search) }
                true
            } else false
        }
    }

    fun setApps(apps: List<AppEntry>) {
        val hidden = prefs.hidden
        val collator = Collator.getInstance()
        all = apps.asSequence()
            .filter { it.key !in hidden }
            .map { Row(it.key, AppRepo.displayLabel(prefs, it), it) }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
            .toList()
        lastQueryLength = Int.MAX_VALUE // never auto-launch because of a refresh
        filter(search.text?.toString().orEmpty())
    }

    fun reset() {
        search.setText("")
        list.setSelection(0)
    }

    private fun filter(query: String) {
        val q = Row.normalize(query)
        shown = if (q.isEmpty()) {
            extras + all
        } else {
            (extras + all).mapNotNull { r ->
                val rank = when {
                    r.norm.startsWith(q) -> 0
                    r.norm.contains(" $q") -> 1
                    r.initials.startsWith(q.replace(" ", "")) && q.length > 1 -> 2
                    r.norm.contains(q) -> 3
                    r.app != null && r.app.component.packageName.contains(q) -> 4
                    else -> -1
                }
                if (rank < 0) null else rank to r
            }.sortedBy { it.first }.map { it.second }
        }
        adapter.notifyDataSetChanged()
        val grew = q.length > lastQueryLength
        lastQueryLength = q.length
        if (autoLaunch && grew && shown.size == 1 && shown[0].app != null) {
            onSelect(shown[0], list)
        }
    }
}
