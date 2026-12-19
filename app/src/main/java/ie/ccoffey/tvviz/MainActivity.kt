package ie.ccoffey.tvviz

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import java.io.File
import kotlin.random.Random

/**
 * Full-screen Milkdrop visuals driven by whatever the Shield is playing (Spotify).
 *
 * Remote: ◀ / ▶ previous/next preset, OK lock/unlock current preset, ▲ show preset name.
 * OLED-friendly: no permanent UI; the label fades in at a random spot and disappears.
 */
class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var label: TextView
    private var viz: VizView? = null
    private var projectionRequested = false
    private var locked = false
    private var presetsReady = false
    private var captureStarted = false
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        label = TextView(this).apply {
            setTextColor(Color.argb(220, 255, 255, 255)); textSize = 22f
            setShadowLayer(8f, 0f, 0f, Color.BLACK); alpha = 0f
            maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        setContentView(root)
        root.addView(label, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        flash("Preparing presets…", hold = 60_000)
        Thread {
            PresetInstaller.installIfNeeded(this) { n -> ui.post { label.text = "Unpacking presets… $n" } }
            ui.post { presetsReady = true; startVisuals() }
        }.start()
    }

    /** Create the GL view once presets are unpacked and no permission screen is in front of us. */
    private fun startVisuals() {
        if (isFinishing || isDestroyed || viz != null || !presetsReady || projectionRequested) return
        val v = VizView(this, PresetInstaller.presetDir(this).path, PresetInstaller.textureDir(this).path)
        root.addView(v, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        viz = v
        label.animate().cancel()
        label.alpha = 0f
    }

    override fun onResume() {
        super.onResume()
        viz?.onResume()
        ensureCapture()
    }

    override fun onPause() {
        viz?.let { it.release(); it.onPause() }
        super.onPause()
    }

    override fun onDestroy() {
        if (isFinishing) stopService(Intent(this, CaptureService::class.java))
        super.onDestroy()
    }

    // ---- audio capture plumbing ----

    private fun ensureCapture() {
        if (CaptureService.running || captureStarted) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO); return
        }
        if (projectionRequested) return
        projectionRequested = true
        @Suppress("DEPRECATION")
        startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), REQ_PROJECTION)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) ensureCapture()
        else { flash("Microphone permission is needed to hear the music", hold = 8000); startVisuals() }
    }

    @Deprecated("startActivityForResult is fine here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQ_PROJECTION) return
        projectionRequested = false
        if (resultCode == RESULT_OK && data != null) {
            captureStarted = true
            startForegroundService(Intent(this, CaptureService::class.java)
                .putExtra(CaptureService.EXTRA_CODE, resultCode)
                .putExtra(CaptureService.EXTRA_DATA, data))
        } else flash("Audio capture was refused", hold = 8000)
        startVisuals()
    }

    // ---- remote control ----

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val v = viz ?: return super.onKeyDown(keyCode, event)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> v.onGl { it.next(); showPresetSoon() }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> v.onGl { it.previous(); showPresetSoon() }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                locked = !locked
                val l = locked
                v.onGl { it.setLocked(l) }
                flash(if (l) "🔒 Preset locked" else "🔓 Preset unlocked")
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_INFO -> showPresetSoon()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun showPresetSoon() = ui.postDelayed({
        viz?.onGl { p ->
            val name = File(p.currentPreset).nameWithoutExtension
            val category = File(p.currentPreset).parentFile?.name ?: ""
            ui.post { flash(if (category.isNotEmpty()) "$name\n$category" else name) }
        }
    }, 50)

    /** Fade a label in at a random position, hold, fade out. Never leaves static pixels behind. */
    private fun flash(text: String, hold: Long = 3000) {
        label.animate().cancel()
        label.text = text
        root.post {
            if (root.width == 0) return@post
            // Measure now with the new text rather than trusting the last layout pass
            label.maxWidth = (root.width * 0.6f).toInt()
            label.measure(
                View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.AT_MOST))
            val margin = (root.height * 0.06f).toInt()
            val maxX = (root.width - label.measuredWidth - margin).coerceAtLeast(margin + 1)
            val maxY = (root.height - label.measuredHeight - margin).coerceAtLeast(margin + 1)
            label.x = Random.nextInt(margin, maxX).toFloat()
            label.y = Random.nextInt(margin, maxY).toFloat()
            label.animate().alpha(1f).setStartDelay(0).setDuration(300).withEndAction {
                label.animate().alpha(0f).setStartDelay(hold).setDuration(800).start()
            }.start()
        }
    }

    companion object {
        const val REQ_AUDIO = 1
        const val REQ_PROJECTION = 42
    }
}
