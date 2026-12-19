// JNI bridge between the Kotlin app and libprojectM.
// All projectM calls happen on the GL thread; the capture thread only touches
// the PCM queue below.
#include <jni.h>
#include <android/log.h>
#include <GLES3/gl3.h>
#include <projectM-4/projectM.h>
#include <projectM-4/playlist.h>
#include <mutex>
#include <string>
#include <vector>

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "TvVizNative", __VA_ARGS__)

namespace {
struct Viz {
    projectm_handle pm = nullptr;
    projectm_playlist_handle playlist = nullptr;
    std::mutex pcmLock;
    std::vector<float> pcm;          // interleaved stereo, filled by capture thread
    std::vector<float> scratch;
    std::mutex nameLock;
    std::string currentPreset;
};

Viz* self(jlong h) { return reinterpret_cast<Viz*>(h); }

void onPresetSwitched(bool, unsigned int index, void* user) {
    auto* v = static_cast<Viz*>(user);
    char* item = projectm_playlist_item(v->playlist, index);
    if (item) {
        std::lock_guard<std::mutex> g(v->nameLock);
        v->currentPreset = item;
        projectm_playlist_free_string(item);
    }
}

std::string str(JNIEnv* env, jstring s) {
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeCreate(JNIEnv* env, jclass, jint w, jint h,
                                             jstring textureDir, jdouble presetSeconds) {
    auto* v = new Viz();
    v->pm = projectm_create();
    if (!v->pm) { LOG("projectm_create failed (no GL context?)"); delete v; return 0; }

    std::string tex = str(env, textureDir);
    const char* paths[] = {tex.c_str()};
    projectm_set_texture_search_paths(v->pm, paths, 1);
    projectm_set_window_size(v->pm, w, h);
    projectm_set_fps(v->pm, 60);
    projectm_set_mesh_size(v->pm, 64, 48);
    projectm_set_preset_duration(v->pm, presetSeconds);
    projectm_set_soft_cut_duration(v->pm, 4.0);
    projectm_set_hard_cut_enabled(v->pm, false);
    projectm_set_aspect_correction(v->pm, true);

    v->playlist = projectm_playlist_create(v->pm);
    projectm_playlist_set_preset_switched_event_callback(v->playlist, onPresetSwitched, v);
    projectm_playlist_set_retry_count(v->playlist, 10);
    char* version = projectm_get_version_string();
    LOG("projectM %s ready, %dx%d", version, w, h);
    projectm_free_string(version);
    return reinterpret_cast<jlong>(v);
}

// Replace the playlist. start >= 0 jumps to that preset, otherwise plays the next (random if shuffling).
JNIEXPORT jint JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeSetPresets(JNIEnv* env, jclass, jlong h, jobjectArray files,
                                                 jint start, jboolean shuffle, jboolean hardCut) {
    auto* v = self(h);
    jsize n = env->GetArrayLength(files);
    std::vector<std::string> paths;
    paths.reserve(n);
    for (jsize i = 0; i < n; i++) {
        auto js = static_cast<jstring>(env->GetObjectArrayElement(files, i));
        paths.push_back(str(env, js));
        env->DeleteLocalRef(js);
    }
    std::vector<const char*> ptrs;
    ptrs.reserve(n);
    for (auto& p : paths) ptrs.push_back(p.c_str());

    projectm_playlist_clear(v->playlist);
    uint32_t added = projectm_playlist_add_presets(v->playlist, ptrs.data(), ptrs.size(), false);
    projectm_playlist_set_shuffle(v->playlist, shuffle);
    if (added == 0) return 0;
    if (start >= 0 && static_cast<uint32_t>(start) < added) projectm_playlist_set_position(v->playlist, start, hardCut);
    else projectm_playlist_play_next(v->playlist, hardCut);
    LOG("playlist: %u presets, start=%d, shuffle=%d", added, start, shuffle);
    return static_cast<jint>(added);
}

JNIEXPORT void JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeResize(JNIEnv*, jclass, jlong h, jint w, jint ht) {
    projectm_set_window_size(self(h)->pm, w, ht);
}

JNIEXPORT void JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeAddPcm(JNIEnv* env, jclass, jlong h, jfloatArray data, jint count) {
    auto* v = self(h);
    std::lock_guard<std::mutex> g(v->pcmLock);
    size_t old = v->pcm.size();
    // Don't let the queue grow without bound if rendering stalls (~0.25s max)
    if (old > 48000 / 2) { v->pcm.clear(); old = 0; }
    v->pcm.resize(old + count);
    env->GetFloatArrayRegion(data, 0, count, v->pcm.data() + old);
}

JNIEXPORT void JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeRender(JNIEnv*, jclass, jlong h) {
    auto* v = self(h);
    {
        std::lock_guard<std::mutex> g(v->pcmLock);
        v->scratch.swap(v->pcm);
        v->pcm.clear();
    }
    if (!v->scratch.empty()) {
        projectm_pcm_add_float(v->pm, v->scratch.data(), v->scratch.size() / 2, PROJECTM_STEREO);
    }
    glClearColor(0, 0, 0, 1);
    glClear(GL_COLOR_BUFFER_BIT);
    projectm_opengl_render_frame(v->pm);
}

JNIEXPORT void JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeNext(JNIEnv*, jclass, jlong h, jboolean hard) {
    projectm_playlist_play_next(self(h)->playlist, hard);
}

JNIEXPORT void JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativePrevious(JNIEnv*, jclass, jlong h, jboolean hard) {
    projectm_playlist_play_previous(self(h)->playlist, hard);
}

JNIEXPORT void JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeSetLocked(JNIEnv*, jclass, jlong h, jboolean locked) {
    projectm_set_preset_locked(self(h)->pm, locked);
}

JNIEXPORT jstring JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeCurrentPreset(JNIEnv* env, jclass, jlong h) {
    auto* v = self(h);
    std::lock_guard<std::mutex> g(v->nameLock);
    return env->NewStringUTF(v->currentPreset.c_str());
}

JNIEXPORT void JNICALL
Java_ie_ccoffey_tvviz_ProjectM_nativeDestroy(JNIEnv*, jclass, jlong h) {
    auto* v = self(h);
    if (v->playlist) projectm_playlist_destroy(v->playlist);
    if (v->pm) projectm_destroy(v->pm);
    delete v;
}

}  // extern "C"
