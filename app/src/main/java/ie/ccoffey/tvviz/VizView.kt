package ie.ccoffey.tvviz

import android.content.Context
import android.opengl.GLSurfaceView
import android.util.Log
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** GLSurfaceView hosting projectM. PCM arrives from AudioBus on the capture thread. */
class VizView(
    ctx: Context,
    private val textureDir: String,
    /** Called on the GL thread each time projectM is (re)created, to load the playlist. */
    private val onCreated: (ProjectM) -> Unit,
) :
    GLSurfaceView(ctx), GLSurfaceView.Renderer {

    @Volatile var pm: ProjectM? = null
        private set
    private var frames = 0
    private var fpsStart = 0L

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        setRenderer(this)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        pm?.destroy()
        pm = null
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        val p = pm
        if (p == null) {
            pm = ProjectM.create(w, h, textureDir, PRESET_SECONDS)
            pm?.let(onCreated) ?: Log.e(TAG, "projectM init failed")
            AudioBus.sink = AudioBus.PcmSink { s, n -> pm?.addPcm(s, n) }
        } else p.resize(w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        pm?.render()
        frames++
        val now = System.nanoTime()
        if (now - fpsStart > 10_000_000_000L) {
            if (fpsStart != 0L) Log.i(TAG, "fps=%.1f preset=%s".format(frames * 1e9 / (now - fpsStart), pm?.currentPreset))
            fpsStart = now; frames = 0
        }
    }

    /** Run on the GL thread, then destroy projectM before the context goes away. */
    fun release() {
        AudioBus.sink = null
        queueEvent { pm?.destroy(); pm = null }
    }

    fun onGl(block: (ProjectM) -> Unit) = queueEvent { pm?.let(block) }

    companion object {
        const val TAG = "TvViz"
        const val PRESET_SECONDS = 30.0
    }
}
