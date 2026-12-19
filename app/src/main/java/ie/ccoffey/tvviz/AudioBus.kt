package ie.ccoffey.tvviz

/** Hand-off point between the capture thread and the renderer. */
object AudioBus {
    fun interface PcmSink {
        /** Interleaved stereo floats; called on the capture thread. */
        fun onPcm(stereo: FloatArray, count: Int)
    }
    @Volatile var sink: PcmSink? = null
    @Volatile var status: String = "Idle"
}
