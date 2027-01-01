// Kerani: JNI untuk TinyASR (Apache-2.0, github.com/dkaraush/tinyasr).
// Pustaka statis libtinyasr.a dibangun dari sumber Rust untuk aarch64-linux-android
// (lihat docs/tinyasr-integrasi.md) lalu ditautkan statis ke libkerani_tinyasr.so.
#include <jni.h>
#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>
#include "tinyasr.h"
#include "tinylid.h"

namespace {
struct Engine {
    tinyasr_models* models = nullptr;
    tinyasr_session* session = nullptr;
    tinyasr_file* file = nullptr;
};
jstring toJava(JNIEnv* env, const char* s) { return s ? env->NewStringUTF(s) : nullptr; }
std::string fromJava(JNIEnv* env, jstring s) {
    if (!s) return std::string();
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}
std::vector<uint8_t> readFile(const std::string& path) {
    std::vector<uint8_t> out;
    FILE* f = fopen(path.c_str(), "rb");
    if (!f) return out;
    uint8_t buf[65536];
    size_t n;
    while ((n = fread(buf, 1, sizeof buf, f)) > 0) out.insert(out.end(), buf, buf + n);
    fclose(f);
    return out;
}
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

// tinylid: pendeteksi bahasa untuk mode Otomatis, dari pustaka yang sama
// (simbol tinylid_* ikut terbangun dengan --features c-api, commit terkunci
// yang sama). Model dimuat dari berkas; VAD Silero yang sama dengan TinyASR
// dipasang supaya deteksi hanya mendengar ucapan, bukan bunyi sekitar.
JNIEXPORT jlong JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyLidEngine_nativeLidInit(
        JNIEnv* env, jobject, jstring modelPath, jstring vadPath) {
    std::vector<uint8_t> model = readFile(fromJava(env, modelPath));
    if (model.empty()) return 0;
    TinylidModel* lid = tinylid_load(model.data(), model.size());
    if (!lid) return 0;
    std::vector<uint8_t> vad = readFile(fromJava(env, vadPath));
    if (!vad.empty()) tinylid_set_vad(lid, vad.data(), vad.size());
    return reinterpret_cast<jlong>(lid);
}

// Mengembalikan "kode:probabilitas" (mis. "en:0.93"), atau null bila tidak
// ada ucapan / kandidat tidak dikenal tinylid.
JNIEXPORT jstring JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyLidEngine_nativeLidDetect(
        JNIEnv* env, jobject, jlong ptr, jfloatArray samples, jint n, jstring candidates) {
    auto* lid = reinterpret_cast<TinylidModel*>(ptr);
    if (!lid || n <= 0) return nullptr;
    std::vector<float> buf(n);
    env->GetFloatArrayRegion(samples, 0, n, buf.data());
    char lang[32] = {0};
    float p = 0;
    std::string cand = fromJava(env, candidates);
    int32_t r = tinylid_detect(lid, buf.data(), (size_t)n,
                               cand.empty() ? nullptr : cand.c_str(),
                               lang, sizeof lang, &p);
    if (r != 1 || !*lang) return nullptr;
    char out[64];
    snprintf(out, sizeof out, "%s:%.4f", lang, (double)p);
    return toJava(env, out);
}

JNIEXPORT void JNICALL
Java_com_nousfercorp_triferNoter_asr_TinyLidEngine_nativeLidFree(JNIEnv*, jobject, jlong ptr) {
    tinylid_free(reinterpret_cast<TinylidModel*>(ptr));
}

}  // extern "C"
