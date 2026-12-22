#include "requant.h"

#include <unistd.h>

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <thread>
#include <vector>

namespace {

constexpr uint32_t kMagic = 0x67676d6c;  // "ggml"
constexpr int kQntVersion = 2;
constexpr int kQntFactor = 1000;

ggml_ftype ftype_of(ggml_type t) {
    switch (t) {
        case GGML_TYPE_Q4_0: return GGML_FTYPE_MOSTLY_Q4_0;
        case GGML_TYPE_Q5_0: return GGML_FTYPE_MOSTLY_Q5_0;
        case GGML_TYPE_Q8_0: return GGML_FTYPE_MOSTLY_Q8_0;
        default: return GGML_FTYPE_UNKNOWN;
    }
}

struct Files {
    FILE *in = nullptr;
    FILE *out = nullptr;
    ~Files() {
        if (in) fclose(in);
        if (out) fclose(out);
    }
};

// Jalankan fn(barisAwal, barisAkhir) terbagi rata di beberapa utas.
void parallel_rows(int64_t rows, int threads, const std::function<void(int64_t, int64_t)> &fn) {
    const int n = (int) std::max<int64_t>(1, std::min<int64_t>(threads, rows));
    std::vector<std::thread> pool;
    for (int i = 1; i < n; i++) pool.emplace_back(fn, rows * i / n, rows * (i + 1) / n);
    fn(0, rows / n);
    for (auto &t : pool) t.join();
}

std::string run(const std::string &src, const std::string &dst, ggml_type target, int threads,
                const std::function<bool(float)> &progress) {
    const ggml_ftype ftype = ftype_of(target);
    if (ftype == GGML_FTYPE_UNKNOWN) return "tipe kuantisasi tidak didukung";

    Files f;
    f.in = fopen(src.c_str(), "rb");
    if (!f.in) return "model asal tidak bisa dibuka";
    fseeko(f.in, 0, SEEK_END);
    const int64_t total = ftello(f.in);
    fseeko(f.in, 0, SEEK_SET);
    f.out = fopen(dst.c_str(), "wb");
    if (!f.out) return "model baru tidak bisa ditulis";

    auto rd = [&](void *p, size_t n) { return fread(p, 1, n, f.in) == n; };
    auto wr = [&](const void *p, size_t n) { return fwrite(p, 1, n, f.out) == n; };
    const std::string short_read = "model asal terpotong atau rusak";
    const std::string short_write = "gagal menulis model baru (ruang simpan penuh?)";

    uint32_t magic = 0;
    int32_t hp[11];
    if (!rd(&magic, 4) || magic != kMagic || !rd(hp, sizeof hp)) return "berkas bukan model Whisper ggml";
    hp[10] = kQntVersion * kQntFactor + (int32_t) ftype;
    if (!wr(&magic, 4) || !wr(hp, sizeof hp)) return short_write;

    std::vector<char> buf;
    int32_t mel[2];
    if (!rd(mel, sizeof mel)) return short_read;
    if (mel[0] <= 0 || mel[1] <= 0 || mel[0] > 1024 || mel[1] > 4096) return short_read;
    buf.resize((size_t) mel[0] * mel[1] * sizeof(float));
    if (!rd(buf.data(), buf.size())) return short_read;
    if (!wr(mel, sizeof mel) || !wr(buf.data(), buf.size())) return short_write;

    int32_t n_vocab = 0;
    if (!rd(&n_vocab, 4) || n_vocab < 0 || n_vocab > 1'000'000) return short_read;
    if (!wr(&n_vocab, 4)) return short_write;
    for (int i = 0; i < n_vocab; i++) {
        uint32_t len = 0;
        if (!rd(&len, 4) || len > 65536) return short_read;
        buf.resize(len);
        if (len && !rd(buf.data(), len)) return short_read;
        if (!wr(&len, 4) || (len && !wr(buf.data(), len))) return short_write;
    }

    ggml_quantize_init(target);
    std::vector<float> f32;
    std::vector<char> qnt;
    int count = 0;
    while (true) {
        int32_t head[3];  // n_dims, panjang nama, tipe
        const size_t got = fread(head, 1, sizeof head, f.in);
        if (got == 0 && feof(f.in)) break;
        if (got != sizeof head) return short_read;
        const int32_t n_dims = head[0], name_len = head[1];
        if (n_dims < 1 || n_dims > 4 || name_len < 0 || name_len > 256 || head[2] < 0 || head[2] >= GGML_TYPE_COUNT) {
            return short_read;
        }
        const auto type = (ggml_type) head[2];
        int32_t ne[4] = {1, 1, 1, 1};
        if (!rd(ne, sizeof(int32_t) * n_dims)) return short_read;
        std::string name(name_len, '\0');
        if (!rd(&name[0], name_len)) return short_read;
        int64_t rows = 1;
        for (int i = 1; i < 4; i++) rows *= ne[i];
        if (ne[0] <= 0 || rows <= 0 || ggml_blck_size(type) == 0 || ne[0] % ggml_blck_size(type) != 0) return short_read;
        const size_t src_row = ggml_row_size(type, ne[0]);
        if ((int64_t) (src_row * rows) > total) return short_read;
        buf.resize(src_row * rows);
        if (!rd(buf.data(), buf.size())) return short_read;

        // Sama dengan aturan alat quantize whisper.cpp: hanya matriks bobot 2 dimensi, bukan posisi.
        const bool is_weight = n_dims == 2 && name.size() > 6 && name.compare(name.size() - 6, 6, "weight") == 0;
        const bool convert = is_weight && type != target && ne[0] % ggml_blck_size(target) == 0 &&
                             (type == GGML_TYPE_F32 || type == GGML_TYPE_F16 || ggml_is_quantized(type));
        head[2] = convert ? target : type;
        if (!wr(head, sizeof head) || !wr(ne, sizeof(int32_t) * n_dims) || !wr(name.data(), name_len)) return short_write;
        if (convert) {
            const size_t dst_row = ggml_row_size(target, ne[0]);
            f32.resize((size_t) ne[0] * rows);
            qnt.resize(dst_row * rows);
            const auto to_float = ggml_get_type_traits(type)->to_float;
            if (type != GGML_TYPE_F32 && !to_float) return "tipe model asal tidak didukung";
            parallel_rows(rows, threads, [&](int64_t a, int64_t b) {
                for (int64_t r = a; r < b; r++) {
                    float *row = f32.data() + r * ne[0];
                    if (type == GGML_TYPE_F32) {
                        std::copy_n((const float *) (buf.data() + r * src_row), ne[0], row);
                    } else {
                        to_float(buf.data() + r * src_row, row, ne[0]);
                    }
                }
                ggml_quantize_chunk(target, f32.data(), qnt.data(), a * ne[0], b - a, ne[0], nullptr);
            });
            if (!wr(qnt.data(), qnt.size())) return short_write;
        } else if (!wr(buf.data(), buf.size())) {
            return short_write;
        }
        count++;
        if (progress && !progress(total > 0 ? (float) ((double) ftello(f.in) / total) : 0.f)) return "dibatalkan";
    }
    if (count == 0) return short_read;
    if (fflush(f.out) != 0 || fsync(fileno(f.out)) != 0) return short_write;
    return {};
}

}  // namespace

std::string notula_requant(const std::string &src, const std::string &dst, ggml_type target, int threads,
                           const std::function<bool(float)> &progress) {
    std::string err = run(src, dst, target, threads, progress);
    if (!err.empty()) remove(dst.c_str());
    return err;
}
