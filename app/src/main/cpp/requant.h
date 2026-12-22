// Membuat ulang model Whisper (format ggml) dengan kuantisasi lain, langsung di perangkat.
// Dipisah dari JNI agar bisa diuji dan diukur di komputer (tools/bench/cpp).
#pragma once
#include <functional>
#include <string>

#include "ggml.h"

// Tulis ulang model di `src` ke `dst` dengan bobot matriks bertipe `target` (mis. GGML_TYPE_Q8_0).
// Tensor yang tidak dikuantisasi (bias, norm, conv, posisi) disalin apa adanya. Memori: satu tensor sekaligus.
// `progress` dipanggil dengan 0..1; kembalikan false untuk membatalkan.
// Mengembalikan string kosong bila berhasil, atau pesan galat. `dst` yang belum selesai dihapus.
std::string notula_requant(const std::string &src, const std::string &dst, ggml_type target, int threads,
                           const std::function<bool(float)> &progress);
