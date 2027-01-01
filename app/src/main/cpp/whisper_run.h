// Pengaturan whisper_full untuk Rapikan, dipakai bersama oleh JNI dan alat ukur (tools/bench/cpp).
#pragma once
#include <algorithm>
#include <cctype>
#include <cmath>
#include <string>
#include <vector>

#include "whisper.h"

// Potongan Rapikan (≤20 dtk) selalu muat dalam satu jendela Whisper. Namun stempel waktu terakhir Whisper sering jatuh
// lebih awal daripada akhir audio, lalu whisper_full menjalankan encoder sekali lagi (biaya penuh) hanya untuk ekornya,
// dan di ekor pendek itu Whisper mengulang kalimat atau menulis "Terima kasih.". Penjaga ini hanya mengizinkan jendela
// tambahan bila di ekor masih ada ucapan berarti (>= kMinTailFrames), ambang yang sama dengan ChunkPlanner.findGaps.
struct NotulaTailGuard {
    const float *pcm = nullptr;
    int n = 0;
    int windows = 0;
    int skipped = 0;

    static constexpr int kFrame = 320;  // 20 ms
    static constexpr int kMinTailFrames = 75;  // 1,5 dtk bersuara

    bool allow(whisper_state *state) {
        if (windows++ == 0) return true;
        const int segs = whisper_full_n_segments_from_state(state);
        const int64_t t1 = segs > 0 ? whisper_full_get_segment_t1_from_state(state, segs - 1) : 0;  // 10 ms
        const int from = (int) std::min<int64_t>(n, std::max<int64_t>(0, t1) * 160);
        std::vector<float> db(n / kFrame);
        for (size_t f = 0; f < db.size(); f++) {
            double acc = 0;
            for (int i = 0; i < kFrame; i++) acc += (double) pcm[f * kFrame + i] * pcm[f * kFrame + i];
            db[f] = (float) (20.0 * std::log10(std::sqrt(acc / kFrame) + 1e-6));
        }
        if (db.empty()) return false;
        std::vector<float> sorted(db);
        std::sort(sorted.begin(), sorted.end());
        const float thr = std::max(-62.f, sorted[(sorted.size() - 1) * 9 / 10] - 24.f);
        int voiced = 0;
        for (size_t f = from / kFrame; f < db.size(); f++) voiced += db[f] > thr;
        if (voiced >= kMinTailFrames) return true;
        skipped++;
        return false;
    }
};

// `guard` harus hidup selama whisper_full berjalan; nullptr = perilaku bawaan whisper.cpp.
inline whisper_full_params notula_whisper_params(int threads, int audio_ctx, NotulaTailGuard *guard) {
    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads;
    p.language = "id";
    p.detect_language = false;
    p.translate = false;
    p.no_context = true;
    p.single_segment = false;
    p.print_special = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_timestamps = false;
    p.audio_ctx = audio_ctx;  // 0 = penuh (30 dtk); lebih kecil = lebih cepat untuk potongan pendek
    p.suppress_blank = true;
    p.suppress_nst = true;
    p.greedy.best_of = 1;
    // Satu pass saja: tanpa fallback temperatur, potongan repetitif tidak didekode ulang
    // pada temperatur lebih tinggi (penyaring pengulangan ada di sisi Kotlin).
    p.temperature_inc = 0.0f;
    // Whisper melompati seluruh jendela bila menduga "tidak ada ucapan", dan sering keliru pada audio nyata
    // (terukur: ±21 dtk ucapan dilewati). Penilaian ada di sisi Kotlin berdasarkan energi audio.
    p.no_speech_thold = 1.0f;
    p.logprob_thold = -100.0f;
    if (guard) {
        p.encoder_begin_callback = [](whisper_context *, whisper_state *state, void *user) {
            return static_cast<NotulaTailGuard *>(user)->allow(state);
        };
        p.encoder_begin_callback_user_data = guard;
    }
    return p;
}

// Peluang tiap bahasa di `ids` untuk ucapan di `pcm` (<= 30 dtk), satu kali encoder. Kosong bila gagal.
inline std::vector<float> notula_language_probs(whisper_context *ctx, const float *pcm, int n, int threads,
                                                const std::vector<std::string> &ids) {
    if (!whisper_is_multilingual(ctx) || whisper_pcm_to_mel(ctx, pcm, n, threads) != 0) return {};
    std::vector<float> all(whisper_lang_max_id() + 1, 0.f);
    if (whisper_lang_auto_detect(ctx, 0, threads, all.data()) < 0) return {};
    std::vector<float> out;
    for (const auto &id : ids) {
        const int i = whisper_lang_id(id.c_str());
        out.push_back(i < 0 ? 0.f : all[i]);
    }
    return out;
}

// Model turbo dengan jendela encoder pendek kadang menutup potongan dengan mengulang kalimat yang baru ditulisnya, dalam
// sisa waktu yang mustahil (mis. 14 kata dalam 1,2 dtk). true bila segmen `idx` adalah pengulangan seperti itu:
// >= 80% katanya sudah ada di satu segmen sebelumnya DAN lebih cepat dari 4,5 kata/dtk. Kalimat yang memang diucapkan
// dua kali dengan tempo wajar tetap lolos.
inline std::vector<std::string> notula_words(const char *text) {
    std::vector<std::string> out;
    std::string w;
    for (const char *c = text; c && *c; c++) {
        const unsigned char u = (unsigned char) *c;
        if (u >= 128 || std::isalnum(u)) {
            w += (char) std::tolower(u);
        } else if (!w.empty()) {
            out.push_back(w);
            w.clear();
        }
    }
    if (!w.empty()) out.push_back(w);
    return out;
}

inline bool notula_is_repeat(const std::vector<std::string> &words, int64_t dur_ms,
                             const std::vector<std::vector<std::string>> &earlier) {
    if (words.size() < 4 || (double) words.size() * 1000.0 <= 4.5 * (double) std::max<int64_t>(dur_ms, 1)) return false;
    for (const auto &e : earlier) {
        size_t hit = 0;
        for (const auto &w : words) hit += std::find(e.begin(), e.end(), w) != e.end();
        if (hit * 10 >= words.size() * 8) return true;
    }
    return false;
}

// Indeks segmen hasil whisper_full yang layak dipakai (tanpa pengulangan).
inline std::vector<int> notula_kept_segments(whisper_context *ctx) {
    std::vector<int> keep;
    std::vector<std::vector<std::string>> earlier;
    for (int i = 0; i < whisper_full_n_segments(ctx); i++) {
        auto words = notula_words(whisper_full_get_segment_text(ctx, i));
        const int64_t dur = (whisper_full_get_segment_t1(ctx, i) - whisper_full_get_segment_t0(ctx, i)) * 10;
        if (notula_is_repeat(words, dur, earlier)) continue;
        earlier.push_back(std::move(words));
        keep.push_back(i);
    }
    return keep;
}
