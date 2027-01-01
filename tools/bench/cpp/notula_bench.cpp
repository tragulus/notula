// Alat ukur mesin Whisper Notula di komputer/CI (tanpa HP).
//   notula_bench synth   KELUARAN medium|turbo        model berbobot acak (hanya untuk mengukur kecepatan)
//   notula_bench requant ASAL TUJUAN q8_0|q5_0|q4_0   memakai kode yang sama dengan aplikasi (requant.cpp)
//   notula_bench speed   MODEL UTAS AUDIO_CTX FLASH [ULANG]   waktu encoder dan per token decoder
//   notula_bench wav     MODEL UTAS FLASH MARGIN BERKAS.wav...  transkripsi seperti Rapikan, keluaran TSV
//                        (BAHASA=en|ms: bahasa selain Indonesia)
//   notula_bench bahasa  MODEL UTAS BERKAS.wav...   peluang id/ms/en per klip (deteksi bahasa mode Otomatis)
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <random>
#include <string>
#include <vector>

#include "requant.h"
#include "whisper.h"
#include "whisper_run.h"

static double now_ms() {
    using namespace std::chrono;
    return duration<double, std::milli>(steady_clock::now().time_since_epoch()).count();
}

static int synth(const char *path, bool turbo) {
    FILE *f = fopen(path, "wb");
    if (!f) return 1;
    const int st = turbo ? 1280 : 1024, hd = turbo ? 20 : 16, al = turbo ? 32 : 24, tl = turbo ? 4 : 24;
    const int voc = turbo ? 51866 : 51865, mels = turbo ? 128 : 80;
    const uint32_t magic = 0x67676d6c;
    const int32_t hp[11] = {voc, 1500, st, hd, al, 448, st, hd, tl, mels, 1};
    fwrite(&magic, 4, 1, f);
    fwrite(hp, 4, 11, f);
    const int32_t mel[2] = {mels, 201};
    fwrite(mel, 4, 2, f);
    std::vector<float> filt(mels * 201, 0.005f);
    fwrite(filt.data(), 4, filt.size(), f);
    const int32_t nv = 50257;  // kosakata tiruan; beberapa entri dicari whisper.cpp menurut teksnya
    fwrite(&nv, 4, 1, f);
    for (int i = 0; i < nv; i++) {
        const std::string w = i == 0 ? " " : i == 1 ? " -" : i == 2 ? " '" : "t" + std::to_string(i);
        const uint32_t len = (uint32_t) w.size();
        fwrite(&len, 4, 1, f);
        fwrite(w.data(), 1, len, f);
    }
    std::mt19937 rng(1);
    std::normal_distribution<float> nd(0.f, 0.02f);
    std::vector<float> pool(1 << 20);
    for (auto &v : pool) v = nd(rng);
    size_t at = 0;
    auto put = [&](const std::string &name, std::vector<int32_t> ne, ggml_type t) {
        const int32_t h[3] = {(int32_t) ne.size(), (int32_t) name.size(), (int32_t) t};
        fwrite(h, 4, 3, f);
        fwrite(ne.data(), 4, ne.size(), f);
        fwrite(name.data(), 1, name.size(), f);
        size_t n = 1;
        for (int v : ne) n *= v;
        std::vector<float> d(n);
        for (auto &v : d) v = pool[(at++ * 7 + at / pool.size()) % pool.size()];
        if (t == GGML_TYPE_F32) {
            fwrite(d.data(), 4, n, f);
        } else {
            std::vector<ggml_fp16_t> h16(n);
            ggml_fp32_to_fp16_row(d.data(), h16.data(), n);
            fwrite(h16.data(), 2, n, f);
        }
    };
    const auto F = GGML_TYPE_F32, H = GGML_TYPE_F16;
    put("encoder.positional_embedding", {st, 1500}, F);
    put("encoder.conv1.weight", {3, mels, st}, H);
    put("encoder.conv1.bias", {1, st}, F);
    put("encoder.conv2.weight", {3, st, st}, H);
    put("encoder.conv2.bias", {1, st}, F);
    put("encoder.ln_post.weight", {st}, F);
    put("encoder.ln_post.bias", {st}, F);
    put("decoder.positional_embedding", {st, 448}, F);
    put("decoder.token_embedding.weight", {st, voc}, H);
    put("decoder.ln.weight", {st}, F);
    put("decoder.ln.bias", {st}, F);
    auto attn = [&](const std::string &p) {
        put(p + "_ln.weight", {st}, F);
        put(p + "_ln.bias", {st}, F);
        for (const char *k : {".query", ".key", ".value", ".out"}) {
            put(p + k + ".weight", {st, st}, H);
            if (strcmp(k, ".key") != 0) put(p + k + ".bias", {st}, F);
        }
    };
    auto mlp = [&](const std::string &p) {
        put(p + "mlp_ln.weight", {st}, F);
        put(p + "mlp_ln.bias", {st}, F);
        put(p + "mlp.0.weight", {st, 4 * st}, H);
        put(p + "mlp.0.bias", {4 * st}, F);
        put(p + "mlp.2.weight", {4 * st, st}, H);
        put(p + "mlp.2.bias", {st}, F);
    };
    for (int i = 0; i < al; i++) {
        const std::string p = "encoder.blocks." + std::to_string(i) + ".";
        attn(p + "attn");
        mlp(p);
    }
    for (int i = 0; i < tl; i++) {
        const std::string p = "decoder.blocks." + std::to_string(i) + ".";
        attn(p + "attn");
        attn(p + "cross_attn");
        mlp(p);
    }
    return fclose(f) == 0 ? 0 : 1;
}

static whisper_context *load(const char *path, bool flash) {
    whisper_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
    whisper_context_params c = whisper_context_default_params();
    c.use_gpu = false;
    c.flash_attn = flash;
    return whisper_init_from_file_with_params(path, c);
}

static int speed(const char *path, int threads, int ac, bool flash, int reps) {
    whisper_context *ctx = load(path, flash);
    if (!ctx) return 1;
    std::vector<float> pcm(16000 * 20);
    std::mt19937 rng(2);
    std::normal_distribution<float> nd(0.f, 0.05f);
    for (auto &v : pcm) v = nd(rng);
    double enc = 1e18, dec = 1e18;
    for (int r = 0; r < reps; r++) {
        whisper_full_params p = notula_whisper_params(threads, ac, nullptr);
        p.max_tokens = 1;
        p.single_segment = true;
        p.temperature_inc = 0.f;
        whisper_reset_timings(ctx);
        if (whisper_full(ctx, p, pcm.data(), (int) pcm.size()) != 0) return 2;
        whisper_timings *t = whisper_get_timings(ctx);
        enc = std::min(enc, (double) t->encode_ms);
        delete t;
        const int n = 48;
        const double t0 = now_ms();
        for (int i = 0; i < n; i++) {
            const whisper_token tok = 1000 + i;
            if (whisper_decode(ctx, &tok, 1, 4 + i, threads) != 0) return 3;
        }
        dec = std::min(dec, (now_ms() - t0) / n);
    }
    printf("enc_ms=%.0f dec_ms_per_token=%.2f\n", enc, dec);
    whisper_free(ctx);
    return 0;
}

static bool read_wav(const char *path, std::vector<float> &out) {  // PCM16 mono 16 kHz, header 44 byte
    FILE *f = fopen(path, "rb");
    if (!f) return false;
    fseek(f, 0, SEEK_END);
    const long n = (ftell(f) - 44) / 2;
    if (n <= 0) { fclose(f); return false; }
    fseek(f, 44, SEEK_SET);
    std::vector<int16_t> s(n);
    const bool ok = fread(s.data(), 2, n, f) == (size_t) n;
    fclose(f);
    out.resize(n);
    for (long i = 0; i < n; i++) out[i] = s[i] / 32768.f;
    return ok;
}

static int wav(int argc, char **argv) {
    whisper_context *ctx = load(argv[2], atoi(argv[4]) != 0);
    if (!ctx) return 1;
    for (int i = 6; i < argc; i++) {
        std::vector<float> pcm;
        if (!read_wav(argv[i], pcm)) return 2;
        const int ac = std::min(1500, (int) (pcm.size() * 50 / 16000) + atoi(argv[5]));
        whisper_reset_timings(ctx);
        const double t0 = now_ms();
        NotulaTailGuard guard;
        guard.pcm = pcm.data();
        guard.n = (int) pcm.size();
        // TANPA_PENJAGA=1: perilaku bawaan whisper.cpp (Notula <= 0.3.2)
        whisper_full_params p = notula_whisper_params(atoi(argv[3]), ac, getenv("TANPA_PENJAGA") ? nullptr : &guard);
        if (const char *lang = getenv("BAHASA")) p.language = lang;  // bawaan: id
        if (whisper_full(ctx, p, pcm.data(), (int) pcm.size()) != 0) return 3;
        const double ms = now_ms() - t0;
        std::string text;
        int tokens = 0;
        std::vector<int> keep = notula_kept_segments(ctx);
        if (getenv("TANPA_PENJAGA")) {
            keep.clear();
            for (int s = 0; s < whisper_full_n_segments(ctx); s++) keep.push_back(s);
        }
        for (int s : keep) {
            text += whisper_full_get_segment_text(ctx, s);
            tokens += whisper_full_n_tokens(ctx, s);
            if (getenv("SEGMEN"))
                fprintf(stderr, "  [%.2f-%.2f]%s\n", whisper_full_get_segment_t0(ctx, s) / 100.0,
                        whisper_full_get_segment_t1(ctx, s) / 100.0, whisper_full_get_segment_text(ctx, s));
        }
        printf("%s\t%.2f\t%.0f\t%d\t%s\n", argv[i], pcm.size() / 16000.0, ms, tokens, text.c_str());
        fflush(stdout);
    }
    whisper_free(ctx);
    return 0;
}

static int bahasa(int argc, char **argv) {
    whisper_context *ctx = load(argv[2], false);
    if (!ctx) return 1;
    for (int i = 4; i < argc; i++) {
        std::vector<float> pcm;
        if (!read_wav(argv[i], pcm)) return 2;
        const double t0 = now_ms();
        const auto p = notula_language_probs(ctx, pcm.data(), (int) pcm.size(), atoi(argv[3]), {"id", "ms", "en"});
        if (p.size() != 3) return 3;
        printf("%s\tid=%.3f\tms=%.3f\ten=%.3f\t%.0f ms\n", argv[i], p[0], p[1], p[2], now_ms() - t0);
    }
    whisper_free(ctx);
    return 0;
}

int main(int argc, char **argv) {
    const std::string cmd = argc > 1 ? argv[1] : "";
    if (cmd == "synth" && argc == 4) return synth(argv[2], !strcmp(argv[3], "turbo"));
    if (cmd == "requant" && argc == 5) {
        const std::string t = argv[4];
        const ggml_type type = t == "q8_0" ? GGML_TYPE_Q8_0 : t == "q5_0" ? GGML_TYPE_Q5_0 : GGML_TYPE_Q4_0;
        const double t0 = now_ms();
        const std::string err = notula_requant(argv[2], argv[3], type, 4, nullptr);
        if (!err.empty()) { fprintf(stderr, "%s\n", err.c_str()); return 1; }
        printf("requant %s: %.1f dtk\n", argv[4], (now_ms() - t0) / 1000);
        return 0;
    }
    if (cmd == "speed" && argc >= 6)
        return speed(argv[2], atoi(argv[3]), atoi(argv[4]), atoi(argv[5]) != 0, argc > 6 ? atoi(argv[6]) : 2);
    if (cmd == "bahasa" && argc >= 5) return bahasa(argc, argv);
    if (cmd == "wav" && argc >= 7) return wav(argc, argv);
    fprintf(stderr, "lihat komentar di awal notula_bench.cpp\n");
    return 64;
}
