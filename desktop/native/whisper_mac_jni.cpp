// Notula Mac 0.2.14: jembatan JNI ke whisper.cpp (Metal). Kelas Kotlin: id.tragulus.notula.desktop.engine.WhisperMac
// Antarmukanya sama dengan jembatan Android (app/src/main/cpp/whisper_jni.cpp), ditambah GPU dan status.
#include <jni.h>

#include <atomic>
#include <cstdio>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "whisper.h"

namespace {
// Notula 0.2.17: tiap model punya bendera batal sendiri, supaya transkrip live saat merekam dan antrean proses
// tidak saling membatalkan.
struct Holder {
    whisper_context *ctx = nullptr;
    std::atomic<bool> abort{false};
};

bool abort_cb(void *user) { return static_cast<Holder *>(user)->abort.load(); }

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
Java_id_tragulus_notula_desktop_engine_WhisperMac_nativeInit(JNIEnv *env, jobject, jstring modelPath, jboolean gpu) {
    const std::string path = to_std(env, modelPath);
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = gpu == JNI_TRUE;
    cparams.flash_attn = gpu == JNI_TRUE;
    whisper_context *ctx = whisper_init_from_file_with_params(path.c_str(), cparams);
    if (ctx == nullptr) {
        fprintf(stderr, "notula: gagal memuat model %s\n", path.c_str());
        return 0;
    }
    auto *h = new Holder();
    h->ctx = ctx;
    return reinterpret_cast<jlong>(h);
}

JNIEXPORT void JNICALL
Java_id_tragulus_notula_desktop_engine_WhisperMac_nativeFree(JNIEnv *, jobject, jlong ptr) {
    if (ptr == 0) return;
    auto *h = reinterpret_cast<Holder *>(ptr);
    whisper_free(h->ctx);
    delete h;
}

// Notula 0.2.20: nama GPU yang dipakai ggml (Metal di Mac, Vulkan di Windows); kosong bila hanya CPU.
JNIEXPORT jstring JNICALL
Java_id_tragulus_notula_desktop_engine_WhisperMac_nativeGpuName(JNIEnv *env, jobject) {
    for (size_t i = 0; i < ggml_backend_dev_count(); i++) {
        ggml_backend_dev_t d = ggml_backend_dev_get(i);
        if (ggml_backend_dev_type(d) == GGML_BACKEND_DEVICE_TYPE_GPU) {
            const char *desc = ggml_backend_dev_description(d);
            return env->NewStringUTF(desc ? desc : ggml_backend_dev_name(d));
        }
    }
    return env->NewStringUTF("");
}

JNIEXPORT void JNICALL
Java_id_tragulus_notula_desktop_engine_WhisperMac_nativeAbort(JNIEnv *, jobject, jlong ptr, jboolean abort) {
    if (ptr != 0) reinterpret_cast<Holder *>(ptr)->abort.store(abort == JNI_TRUE);
}

JNIEXPORT jstring JNICALL
Java_id_tragulus_notula_desktop_engine_WhisperMac_nativeSystemInfo(JNIEnv *env, jobject) {
    return env->NewStringUTF(whisper_print_system_info());
}

static thread_local std::string last_language = "id";

/** Bahasa potongan terakhir ("id" atau "en"). */
JNIEXPORT jstring JNICALL
Java_id_tragulus_notula_desktop_engine_WhisperMac_nativeLastLanguage(JNIEnv *env, jobject) {
    return env->NewStringUTF(last_language.c_str());
}

/** Sama dengan Android: larik "t0Ms|t1Ms|noSpeechProb|teks", atau null bila gagal/dibatalkan. */
JNIEXPORT jobjectArray JNICALL
Java_id_tragulus_notula_desktop_engine_WhisperMac_nativeTranscribe(
        JNIEnv *env, jobject, jlong ptr, jfloatArray samples, jint nSamples, jint threads,
        jint audioCtx, jstring prompt, jstring language) {
    auto *holder = reinterpret_cast<Holder *>(ptr);
    if (holder == nullptr || holder->ctx == nullptr) return nullptr;
    whisper_context *ctx = holder->ctx;

    const std::string promptStr = to_std(env, prompt);
    // Notula 0.2.16: "id", "en", atau "auto". Auto menebak bahasa tiap potongan (<= 20 detik), hanya Indonesia atau
    // Inggris: Melayu, Jawa, dan Sunda dihitung Indonesia, dan Inggris dipilih hanya bila jelas lebih kuat.
    std::string lang = to_std(env, language);
    if (lang.empty()) lang = "id";

    jfloat *data = env->GetFloatArrayElements(samples, nullptr);
    if (lang == "auto") {
        lang = "id";
        if (whisper_pcm_to_mel(ctx, data, nSamples, threads) == 0) {
            std::vector<float> probs(whisper_lang_max_id() + 1, 0.0f);
            if (whisper_lang_auto_detect(ctx, 0, threads, probs.data()) >= 0) {
                auto pr = [&](const char *code) { const int i = whisper_lang_id(code); return i >= 0 ? probs[i] : 0.0f; };
                const float en = pr("en");
                const float idg = pr("id") + pr("ms") + pr("jw") + pr("su");
                if (en >= 0.5f && en > idg) lang = "en";
            }
        }
    }
    last_language = lang;

    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads;
    p.language = lang.c_str();
    p.detect_language = false;
    p.translate = false;
    p.no_context = true;
    p.single_segment = false;
    p.print_special = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_timestamps = false;
    p.audio_ctx = audioCtx;
    p.suppress_blank = true;
    p.suppress_nst = true;
    p.greedy.best_of = 1;
    p.no_speech_thold = 1.0f;
    p.logprob_thold = -100.0f;
    if (!promptStr.empty()) p.initial_prompt = promptStr.c_str();
    p.abort_callback = abort_cb;
    p.abort_callback_user_data = holder;

    const int rc = whisper_full(ctx, p, data, nSamples);
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);
    if (rc != 0) return nullptr;

    const int n = whisper_full_n_segments(ctx);
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray out = env->NewObjectArray(n, strCls, nullptr);
    for (int i = 0; i < n; i++) {
        const int64_t t0 = whisper_full_get_segment_t0(ctx, i) * 10;
        const int64_t t1 = whisper_full_get_segment_t1(ctx, i) * 10;
        const float nsp = whisper_full_get_segment_no_speech_prob(ctx, i);
        const char *text = whisper_full_get_segment_text(ctx, i);
        std::string line = std::to_string(t0) + "|" + std::to_string(t1) + "|" + std::to_string(nsp) + "|" +
                           (text ? text : "");
        jstring js = env->NewStringUTF(line.c_str());
        env->SetObjectArrayElement(out, i, js);
        env->DeleteLocalRef(js);
    }
    return out;
}

}  // extern "C"
