package ie.ccoffey.tvviz

import android.content.Context
import java.io.File
import java.util.zip.ZipInputStream

/** Unpacks assets/presets.zip (presets/ + textures/) into filesDir once per APK version. */
object PresetInstaller {
    fun presetDir(ctx: Context) = File(ctx.filesDir, "presets")
    fun textureDir(ctx: Context) = File(ctx.filesDir, "textures")

    fun installIfNeeded(ctx: Context, progress: (Int) -> Unit) {
        val stamp = File(ctx.filesDir, "presets.stamp")
        val want = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString()
        if (stamp.exists() && stamp.readText() == want && presetDir(ctx).isDirectory) return

        presetDir(ctx).deleteRecursively(); textureDir(ctx).deleteRecursively()
        val root = ctx.filesDir.canonicalPath + File.separator
        var n = 0
        ZipInputStream(ctx.assets.open("presets.zip").buffered(1 shl 16)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val out = File(ctx.filesDir, e.name)
                if (!out.canonicalPath.startsWith(root)) continue  // zip-slip guard
                if (e.isDirectory) { out.mkdirs(); continue }
                out.parentFile?.mkdirs()
                out.outputStream().use { zip.copyTo(it) }
                if (++n % 250 == 0) progress(n)
            }
        }
        stamp.writeText(want)
    }
}
