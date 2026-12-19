package ie.ccoffey.tvviz

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Captures what other apps (Spotify) are playing via AudioPlaybackCapture.
 * Needs a MediaProjection token, which needs a foreground service.
 */
class CaptureService : Service() {
    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null
    private var thread: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        if (running) return START_NOT_STICKY
        val code = intent?.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (code != Activity.RESULT_OK || data == null) {
            setStatus("No projection token"); stopSelf(); return START_NOT_STICKY
        }
        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val mp = mpm.getMediaProjection(code, data) ?: error("getMediaProjection returned null")
            projection = mp
            startCapture(mp)
        } catch (e: Throwable) {
            Log.e(TAG, "capture failed", e)
            setStatus("Capture failed: ${e.javaClass.simpleName}: ${e.message}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startCapture(mp: MediaProjection) {
        val config = AudioPlaybackCaptureConfiguration.Builder(mp)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        val rec = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBuf, CHUNK_FRAMES * 2 * 4 * 8))
            .setAudioPlaybackCaptureConfig(config)
            .build()
        record = rec
        rec.startRecording()
        running = true
        setStatus("Playback capture running · ${SAMPLE_RATE / 1000}kHz float stereo")
        thread = Thread({ loop(rec) }, "capture").apply { start() }
    }

    private fun loop(rec: AudioRecord) {
        val buf = FloatArray(CHUNK_FRAMES * 2)   // ~10ms of stereo at 48kHz
        while (running) {
            val r = rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
            if (r < 0) { setStatus("AudioRecord.read error $r"); break }
            if (r > 0) AudioBus.sink?.onPcm(buf, r)
        }
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Audio capture", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("TV Visualizer")
            .setContentText("Listening to playback")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
    }

    private fun setStatus(text: String) { AudioBus.status = text; Log.i(TAG, text) }

    override fun onDestroy() {
        running = false
        thread?.join(500)
        record?.run { try { stop() } catch (_: Throwable) {}; release() }
        projection?.stop()
        setStatus("Capture stopped")
        super.onDestroy()
    }

    companion object {
        const val TAG = "TvViz"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val SAMPLE_RATE = 48000
        const val CHUNK_FRAMES = 480
        @Volatile var running = false
            private set
        private const val CHANNEL = "capture"
    }
}
