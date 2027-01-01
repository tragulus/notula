// Jembatan JNI tipis ke whisper.cpp untuk fitur "Rapikan".
// Kelas Kotlin: com.nousfercorp.triferNoter.asr.WhisperEngine
#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cstdlib>
#include <string>
#include <vector>

#include "requant.h"
#include "whisper.h"
#include "whisper_run.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "TriferWhisper", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "TriferWhisper", __VA_ARGS__)

namespace {
std::atomic<bool> g_abort{false};

bool abort_cb(void *) { return g_abort.load(); }

std::string to_std(JNIEnv *env, jstring s) {
    if (s == nullptr) return {};
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_nousfercorp_triferNoter_asr_WhisperEngine_nativeInit(JNIEnv *env, jobject, jstring modelPath) {
    const std::string path = to_std(env, modelPath);
    // Kernel SME (HP terbaru) belum pernah diuji di Notula; pakai jalur i8mm yang sudah diukur.
    setenv("GGML_KLEIDIAI_SME", "0", 1);
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    whisper_context *ctx = whisper_init_from_file_with_params(path.c_str(), cparams);
    if (ctx == nullptr) LOGE("gagal memuat model: %s", path.c_str());
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT void JNICALL
Java_com_nousfercorp_triferNoter_asr_WhisperEngine_nativeFree(JNIEnv *, jobject, jlong ptr) {
    if (ptr != 0) whisper_free(reinterpret_cast<whisper_context *>(ptr));
}

JNIEXPORT void JNICALL
Java_com_nousfercorp_triferNoter_asr_WhisperEngine_nativeAbort(JNIEnv *, jobject, jboolean abort) {
    g_abort.store(abort == JNI_TRUE);
}

/**
 * Transkripsi satu potongan audio (PCM float 16 kHz, idealnya <= 30 detik).
 * Mengembalikan larik string berformat "t0Ms|t1Ms|noSpeechProb|teks", atau null bila gagal/dibatalkan.
 */
JNIEXPORT jobjectArray JNICALL
Java_com_nousfercorp_triferNoter_asr_WhisperEngine_nativeTranscribe(
        JNIEnv *env, jobject, jlong ptr, jfloatArray samples, jint nSamples, jint threads,
        jint audioCtx, jstring prompt, jstring language) {
    auto *ctx = reinterpret_cast<whisper_context *>(ptr);
    if (ctx == nullptr) return nullptr;

    const std::string promptStr = to_std(env, prompt);
    const std::string lang = to_std(env, language);

    NotulaTailGuard guard;
    whisper_full_params p = notula_whisper_params(threads, audioCtx, &guard);
    if (whisper_lang_id(lang.c_str()) >= 0) p.language = lang.c_str();
    if (!promptStr.empty()) p.initial_prompt = promptStr.c_str();
    p.abort_callback = abort_cb;
    p.abort_callback_user_data = nullptr;

    jfloat *data = env->GetFloatArrayElements(samples, nullptr);
    guard.pcm = data;
    guard.n = nSamples;
    const int rc = whisper_full(ctx, p, data, nSamples);
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);
    if (rc != 0) {
        if (!g_abort.load()) LOGE("whisper_full gagal: %d", rc);
        return nullptr;
    }

    const std::vector<int> keep = notula_kept_segments(ctx);
    const int n = (int) keep.size();
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray out = env->NewObjectArray(n, strCls, nullptr);
    for (int k = 0; k < n; k++) {
        const int i = keep[k];
        const int64_t t0 = whisper_full_get_segment_t0(ctx, i) * 10;  // satuan 10 ms -> ms
        const int64_t t1 = whisper_full_get_segment_t1(ctx, i) * 10;
        const float nsp = whisper_full_get_segment_no_speech_prob(ctx, i);
        const char *text = whisper_full_get_segment_text(ctx, i);
        std::string line = std::to_string(t0) + "|" + std::to_string(t1) + "|" + std::to_string(nsp) + "|" +
                           (text ? text : "");
        jstring js = env->NewStringUTF(line.c_str());
        env->SetObjectArrayElement(out, k, js);
        env->DeleteLocalRef(js);
    }
    return out;
}

/** Peluang tiap bahasa di [ids] untuk satu potongan audio (<= 30 detik), urutannya sama. null bila gagal. */
JNIEXPORT jfloatArray JNICALL
Java_com_nousfercorp_triferNoter_asr_WhisperEngine_nativeLanguageProbs(
        JNIEnv *env, jobject, jlong ptr, jfloatArray samples, jint nSamples, jint threads, jobjectArray ids) {
    auto *ctx = reinterpret_cast<whisper_context *>(ptr);
    if (ctx == nullptr) return nullptr;
    std::vector<std::string> langs;
    for (jsize i = 0; i < env->GetArrayLength(ids); i++) {
        auto s = static_cast<jstring>(env->GetObjectArrayElement(ids, i));
        langs.push_back(to_std(env, s));
        env->DeleteLocalRef(s);
    }
    jfloat *data = env->GetFloatArrayElements(samples, nullptr);
    const std::vector<float> probs = notula_language_probs(ctx, data, nSamples, threads, langs);
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);
    if (probs.empty()) return nullptr;
    jfloatArray out = env->NewFloatArray((jsize) probs.size());
    env->SetFloatArrayRegion(out, 0, (jsize) probs.size(), probs.data());
    return out;
}

/** Buat ulang model dengan kuantisasi lain (lihat requant.h). [type] = nilai ggml_type. null bila berhasil. */
JNIEXPORT jstring JNICALL
Java_com_nousfercorp_triferNoter_asr_WhisperRequant_nativeRequant(
        JNIEnv *env, jobject self, jstring src, jstring dst, jint type, jint threads) {
    jclass cls = env->GetObjectClass(self);
    jmethodID onProgress = env->GetMethodID(cls, "onProgress", "(F)Z");
    if (onProgress == nullptr) return nullptr;  // NoSuchMethodError sudah tertunda
    const std::string err = notula_requant(
            to_std(env, src), to_std(env, dst), static_cast<ggml_type>(type), threads, [&](float p) {
                const jboolean go = env->CallBooleanMethod(self, onProgress, static_cast<jfloat>(p));
                return !env->ExceptionCheck() && go == JNI_TRUE;
            });
    if (env->ExceptionCheck()) return nullptr;
    return err.empty() ? nullptr : env->NewStringUTF(err.c_str());
}

}  // extern "C"
