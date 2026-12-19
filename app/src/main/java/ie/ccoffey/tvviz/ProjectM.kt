package ie.ccoffey.tvviz

/** Thin JNI wrapper. Everything except addPcm must be called on the GL thread. */
class ProjectM private constructor(private var handle: Long) {
    fun resize(w: Int, h: Int) = nativeResize(handle, w, h)
    fun render() = nativeRender(handle)
    fun addPcm(stereo: FloatArray, count: Int) { val h = handle; if (h != 0L) nativeAddPcm(h, stereo, count) }
    fun next(hard: Boolean = false) = nativeNext(handle, hard)
    fun previous(hard: Boolean = false) = nativePrevious(handle, hard)
    fun setLocked(locked: Boolean) = nativeSetLocked(handle, locked)
    /** Replace the playlist. [start] >= 0 jumps to that index, otherwise plays next (random if [shuffle]). */
    fun setPresets(files: List<String>, start: Int, shuffle: Boolean, hardCut: Boolean = false) =
        nativeSetPresets(handle, files.toTypedArray(), start, shuffle, hardCut)
    val currentPreset: String get() = nativeCurrentPreset(handle)
    fun destroy() { val h = handle; handle = 0; if (h != 0L) nativeDestroy(h) }

    companion object {
        init { System.loadLibrary("tvviz") }

        fun create(w: Int, h: Int, textureDir: String, presetSeconds: Double): ProjectM? =
            nativeCreate(w, h, textureDir, presetSeconds).takeIf { it != 0L }?.let { ProjectM(it) }

        @JvmStatic private external fun nativeCreate(w: Int, h: Int, textureDir: String, presetSeconds: Double): Long
        @JvmStatic private external fun nativeSetPresets(h: Long, files: Array<String>, start: Int, shuffle: Boolean, hardCut: Boolean): Int
        @JvmStatic private external fun nativeResize(h: Long, w: Int, ht: Int)
        @JvmStatic private external fun nativeAddPcm(h: Long, data: FloatArray, count: Int)
        @JvmStatic private external fun nativeRender(h: Long)
        @JvmStatic private external fun nativeNext(h: Long, hard: Boolean)
        @JvmStatic private external fun nativePrevious(h: Long, hard: Boolean)
        @JvmStatic private external fun nativeSetLocked(h: Long, locked: Boolean)
        @JvmStatic private external fun nativeCurrentPreset(h: Long): String
        @JvmStatic private external fun nativeDestroy(h: Long)
    }
}
