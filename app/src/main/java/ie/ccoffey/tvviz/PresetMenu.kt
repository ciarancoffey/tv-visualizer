package ie.ccoffey.tvviz

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.NumberFormat

/**
 * Left-hand browser over the preset library: Categories → Styles → Presets.
 * Each level starts with a "Shuffle …" row. D-pad: ▲▼ move, OK/▶ select, ◀/Back up a level.
 */
class PresetMenu(
    ctx: Context,
    private val library: PresetLibrary,
    /** Current selection: a folder scope ("", "Dancer", "Dancer/Whirl") or a preset path ("Dancer/Whirl/x.milk"). */
    private val current: () -> String,
    private val onShuffle: (scope: String) -> Unit,
    private val onPreset: (relativePath: String) -> Unit,
) : LinearLayout(ctx) {

    private sealed class Row(val label: String, val detail: String, val key: String) {
        class Shuffle(label: String, detail: String, val scope: String) : Row(label, detail, scope)
        class Folder(label: String, detail: String, val path: String) : Row(label, detail, "")
        class Preset(label: String, val path: String) : Row(label, "", path)
    }

    /** "" = categories, "Dancer" = styles of Dancer, "Dancer/Whirl" = presets of that style. */
    private var level = ""
    private var rows: List<Row> = emptyList()
    private val nf = NumberFormat.getIntegerInstance()

    private val header = TextView(ctx).apply {
        setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        maxLines = 1; ellipsize = TextUtils.TruncateAt.START
        setPadding(dp(24), dp(28), dp(24), dp(12))
    }
    private val hint = TextView(ctx).apply {
        setTextColor(Color.argb(150, 255, 255, 255)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(dp(24), dp(8), dp(24), dp(20))
        text = "OK select  ·  ◀ back"
    }
    private val adapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
            val row = (convert as? LinearLayout) ?: rowView()
            val r = rows[i]
            val title = row.getChildAt(0) as TextView
            val detail = row.getChildAt(1) as TextView
            val cur = current()
            val active = when (r) {
                is Row.Shuffle -> r.scope == cur
                is Row.Preset -> r.path == cur
                is Row.Folder -> isUnder(cur, r.path)
            }
            title.text = (if (active) "●  " else "") + r.label
            title.setTextColor(if (r is Row.Shuffle) Color.rgb(120, 220, 255) else Color.WHITE)
            detail.text = r.detail
            return row
        }
    }
    private val list = ListView(ctx).apply {
        adapter = this@PresetMenu.adapter
        divider = null
        selector = ColorDrawable(Color.argb(70, 255, 255, 255))
        isVerticalScrollBarEnabled = false
        itemsCanFocus = false
        setOnItemClickListener { _, _, pos, _ -> activate(rows[pos]) }
    }

    init {
        orientation = VERTICAL
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.argb(240, 0, 0, 0), Color.argb(235, 0, 0, 0), Color.argb(225, 0, 0, 0),
                Color.argb(210, 0, 0, 0), Color.argb(0, 0, 0, 0)))
        setPadding(0, 0, dp(48), 0)
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        visibility = GONE
    }

    val isOpen get() = visibility == VISIBLE

    /** Open at the level holding the current selection, with it highlighted. */
    fun open() {
        val cur = current()
        // A preset opens its style's list; a shuffle scope opens inside that folder on its "Shuffle" row.
        level = if (cur.endsWith(".milk")) cur.substringBeforeLast('/', "") else cur
        show(focusKey = cur)
        visibility = VISIBLE
        list.requestFocus()
    }

    fun close() { visibility = GONE }

    /** ◀ / Back: up a level, or close at the top. */
    fun back() {
        if (level.isEmpty()) { close(); return }
        val from = level
        level = level.substringBeforeLast('/', "")
        show(focusFolder = from)
    }

    /** ▶: enter the highlighted folder (does nothing on other rows). */
    fun enter() { (list.selectedItem as? Row.Folder)?.let { activate(it) } }

    private fun activate(r: Row) {
        when (r) {
            is Row.Folder -> { level = r.path; show() }
            is Row.Shuffle -> { close(); onShuffle(r.scope) }
            is Row.Preset -> { onPreset(r.path); adapter.notifyDataSetChanged() }
        }
    }

    private fun show(focusKey: String? = null, focusFolder: String? = null) {
        val parts = level.split('/').filter { it.isNotEmpty() }
        header.text = (listOf("Presets") + parts.map { it.ifEmpty { "(misc)" } }).joinToString("  ›  ")
        rows = when (parts.size) {
            0 -> listOf<Row>(Row.Shuffle("Shuffle everything", nf.format(library.count), "")) +
                library.categories.map { Row.Folder(it.name, "${nf.format(it.count)}  ›", it.name) }
            1 -> library.category(parts[0])?.let { c ->
                listOf<Row>(Row.Shuffle("Shuffle all ${c.name}", nf.format(c.count), c.name)) +
                    c.styles.map { Row.Folder(it.name.ifEmpty { "(misc)" }, "${nf.format(it.presets.size)}  ›", it.path) }
            }.orEmpty()
            else -> library.style(parts[0], parts[1])?.let { s ->
                listOf<Row>(Row.Shuffle("Shuffle ${s.name.ifEmpty { s.category }}", nf.format(s.presets.size), s.path)) +
                    s.presets.map { Row.Preset(it.nameWithoutExtension, library.relative(it)) }
            }.orEmpty()
        }
        adapter.notifyDataSetChanged()
        val idx = rows.indexOfFirst { r ->
            focusKey != null && (r is Row.Shuffle && r.scope == focusKey || r is Row.Preset && r.path == focusKey ||
                r is Row.Folder && isUnder(focusKey, r.path)) ||
                focusFolder != null && r is Row.Folder && r.path == focusFolder
        }.coerceAtLeast(0)
        list.setSelection(idx)
    }

    private fun isUnder(path: String, folder: String) = path == folder || path.startsWith("$folder/")

    private fun rowView() = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(24), dp(10), dp(24), dp(10))
        addView(TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(Color.argb(150, 255, 255, 255))
            setPadding(dp(12), 0, 0, 0)
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
