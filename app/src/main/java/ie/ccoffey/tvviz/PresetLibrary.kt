package ie.ccoffey.tvviz

import java.io.File

/**
 * The unpacked preset tree: presets/<Category>/<Style>/<name>.milk (Cream of the Crop layout).
 * Presets sitting directly in a category folder are grouped under a style with an empty name.
 */
class PresetLibrary private constructor(val root: File, val categories: List<Category>) {
    data class Style(val category: String, val name: String, val presets: List<File>) {
        val path get() = if (name.isEmpty()) category else "$category/$name"
    }
    data class Category(val name: String, val styles: List<Style>) {
        val count get() = styles.sumOf { it.presets.size }
    }

    val count get() = categories.sumOf { it.count }

    fun category(name: String) = categories.firstOrNull { it.name == name }
    fun style(category: String, style: String) = category(category)?.styles?.firstOrNull { it.name == style }

    /** All preset files under a relative scope ("" = everything, "Dancer", "Dancer/Whirl"). */
    fun presetsIn(scope: String): List<File> {
        val parts = scope.split('/').filter { it.isNotEmpty() }
        return when (parts.size) {
            0 -> categories.flatMap { c -> c.styles.flatMap { it.presets } }
            1 -> category(parts[0])?.styles?.flatMap { it.presets }.orEmpty()
            else -> style(parts[0], parts[1])?.presets.orEmpty()
        }
    }

    fun relative(f: File): String = f.relativeTo(root).path

    companion object {
        private val byName = compareBy<File, String>(String.CASE_INSENSITIVE_ORDER) { it.name }

        fun scan(root: File): PresetLibrary {
            fun milk(dir: File) = dir.listFiles { f -> f.isFile && f.name.endsWith(".milk", true) }
                ?.sortedWith(byName).orEmpty()
            fun dirs(dir: File) = dir.listFiles { f -> f.isDirectory }?.sortedWith(byName).orEmpty()

            val cats = dirs(root).map { cat ->
                val styles = dirs(cat).map { st -> Style(cat.name, st.name, milk(st)) }.toMutableList()
                milk(cat).takeIf { it.isNotEmpty() }?.let { styles.add(0, Style(cat.name, "", it)) }
                Category(cat.name, styles.filter { it.presets.isNotEmpty() })
            }.filter { it.styles.isNotEmpty() }
            return PresetLibrary(root, cats)
        }
    }
}
