// Kerani: JNI untuk TinyASR (Apache-2.0, github.com/dkaraush/tinyasr).
// Pustaka statis libtinyasr.a dibangun dari sumber Rust untuk aarch64-linux-android
// (lihat docs/tinyasr-integrasi.md) lalu ditautkan statis ke libkerani_tinyasr.so.
#include <jni.h>
#include <string>
#include <vector>
#include "tinyasr.h"

namespace {
struct Engine {
    tinyasr_models* models = nullptr;
    tinyasr_session* session = nullptr;
    tinyasr_file* file = nullptr;
};
jstring toJava(JNIEnv* env, const char* s) { return s ? env->NewStringUTF(s) : nullptr; }
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyAsrEngine_nativeInit(
        JNIEnv* env, jobject, jstring modelPath, jstring vadPath, jstring paraPath, jint threads) {
    auto get = [&](jstring s) {
        if (!s) return std::string();
        const char* c = env->GetStringUTFChars(s, nullptr);
        std::string out(c ? c : "");
        if (c) env->ReleaseStringUTFChars(s, c);
        return out;
    };
    char err[512] = {0};
    auto* e = new Engine();
    e->models = tinyasr_load_file(get(modelPath).c_str(), get(vadPath).c_str(), err, sizeof err);
    if (!e->models) { delete e; return 0; }
    std::string para = get(paraPath);
    if (!para.empty()) tinyasr_set_para_file(e->models, para.c_str(), err, sizeof err);
    if (threads > 1) tinyasr_set_threads(e->models, (uint32_t)threads);
    return reinterpret_cast<jlong>(e);
}

JNIEXPORT jboolean JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyAsrEngine_nativeStartSession(
        JNIEnv* env, jobject, jlong ptr, jstring language, jstring contextTitle) {
    auto* e = reinterpret_cast<Engine*>(ptr);
    if (!e || !e->models) return JNI_FALSE;
    if (e->session) { tinyasr_session_free(e->session); e->session = nullptr; }
    char err[512] = {0};
    const char* lang = language ? env->GetStringUTFChars(language, nullptr) : nullptr;
    e->session = tinyasr_session_new(e->models, lang && *lang ? lang : "id", nullptr, 0, 0, err, sizeof err);
    if (lang) env->ReleaseStringUTFChars(language, lang);
    if (e->session && contextTitle) {
        const char* c = env->GetStringUTFChars(contextTitle, nullptr);
        if (c && *c) tinyasr_session_set_context(e->session, c, nullptr, nullptr, 0);
        if (c) env->ReleaseStringUTFChars(contextTitle, c);
    }
    return e->session ? JNI_TRUE : JNI_FALSE;
}

// Mengembalikan JSON peristiwa TinyASR apa adanya; diurai di Kotlin (org.json).
JNIEXPORT jstring JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyAsrEngine_nativePush(
        JNIEnv* env, jobject, jlong ptr, jfloatArray samples, jint n) {
    auto* e = reinterpret_cast<Engine*>(ptr);
    if (!e || !e->session || n <= 0) return nullptr;
    std::vector<float> buf(n);
    env->GetFloatArrayRegion(samples, 0, n, buf.data());
    return toJava(env, tinyasr_session_push(e->session, buf.data(), (size_t)n));
}

JNIEXPORT jstring JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyAsrEngine_nativeFinish(JNIEnv* env, jobject, jlong ptr) {
    auto* e = reinterpret_cast<Engine*>(ptr);
    if (!e || !e->session) return nullptr;
    jstring out = toJava(env, tinyasr_session_finish(e->session));
    tinyasr_session_free(e->session);
    e->session = nullptr;
    return out;
}

JNIEXPORT void JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyAsrEngine_nativeFree(JNIEnv*, jobject, jlong ptr) {
    auto* e = reinterpret_cast<Engine*>(ptr);
    if (!e) return;
    if (e->session) tinyasr_session_free(e->session);
    if (e->file) tinyasr_file_free(e->file);
    if (e->models) tinyasr_free(e->models);
    delete e;
}

}  // extern "C"
