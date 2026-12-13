// Notula Mac 0.2.15: satu tanya-jawab dengan model GGUF lewat llama.cpp (Metal di Mac).
//   notula-llm -m model.gguf -s sistem.txt -u pengguna.txt [-c 8192] [-n 1024] [-t 0.2] [-g tata.gbnf]
//   -g (0.2.16): tata bahasa GBNF yang memaksa jawaban berbentuk JSON sesuai skema catatan rapat.
//   notula-llm --info [-g tata.gbnf]   (uji asap tanpa model; dengan -g juga memeriksa tata bahasa)
// Jawaban ditulis ke stdout. Kemajuan ke stderr sebagai baris "TOKEN <n>". Kode keluar: 0 berhasil, 2 argumen,
// 3 model gagal dimuat, 4 konteks penuh, 5 galat proses.
#include "llama.h"

#include <clocale>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif

static std::string read_file(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    std::stringstream ss;
    ss << in.rdbuf();
    return ss.str();
}

static void batch_set_tokens(llama_batch_ext *batch, const llama_token *tokens, int32_t n, llama_pos pos0) {
    llama_batch_ext_clear(batch);
    for (int32_t i = 0; i < n; ++i) {
        const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos pos = pos0 + i;
        llama_batch_ext_set_pos(batch, idx, &pos);
    }
    llama_batch_ext_set_output_logits(batch, n - 1, true);
}

int main(int argc, char **argv) {
    std::setlocale(LC_NUMERIC, "C");
#ifdef _WIN32
    // Notula 0.2.19 (Windows): keluaran UTF-8 apa adanya, tanpa \n menjadi \r\n.
    _setmode(_fileno(stdout), _O_BINARY);
#endif
    std::string model_path, sys_path, user_path, grammar_path;
    int n_ctx = 8192, n_predict = 1024, ngl = 99;
    float temp = 0.2f;
    bool info = false;
    for (int i = 1; i < argc; i++) {
        std::string a = argv[i];
        auto next = [&]() -> std::string { return i + 1 < argc ? argv[++i] : ""; };
        if (a == "-m") model_path = next();
        else if (a == "-s") sys_path = next();
        else if (a == "-u") user_path = next();
        else if (a == "-c") n_ctx = std::atoi(next().c_str());
        else if (a == "-n") n_predict = std::atoi(next().c_str());
        else if (a == "-t") temp = (float) std::atof(next().c_str());
        else if (a == "-ngl") ngl = std::atoi(next().c_str());
        else if (a == "-g") grammar_path = next();
        else if (a == "--info") info = true;
        else { fprintf(stderr, "argumen tidak dikenal: %s\n", a.c_str()); return 2; }
    }

    llama_log_set([](enum ggml_log_level level, const char *text, void *) {
        if (level >= GGML_LOG_LEVEL_ERROR) fprintf(stderr, "%s", text);
    }, nullptr);
    llama_backend_init();

    if (info) {
        // 0.2.16: --info -g tata.gbnf juga memeriksa tata bahasa catatan rapat (tanpa model; uji asap di CI).
        if (!grammar_path.empty()) {
            const std::string gbnf = read_file(grammar_path);
            llama_sampler *g = llama_sampler_init_grammar(nullptr, gbnf.c_str(), "root");
            if (!g) { fprintf(stderr, "tata bahasa gagal dibaca\n"); return 5; }
            llama_sampler_free(g);
            printf("tata bahasa catatan ok; ");
        }
        printf("notula-llm siap; %s\n", llama_print_system_info());
        return 0;
    }
    if (model_path.empty() || user_path.empty()) { fprintf(stderr, "pakai: -m model -s sistem -u pengguna\n"); return 2; }

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = ngl;
    llama_model *model = llama_model_load_from_file(model_path.c_str(), mp);
    if (!model) { fprintf(stderr, "model gagal dimuat\n"); return 3; }
    const llama_vocab *vocab = llama_model_get_vocab(model);

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = n_ctx;
    cp.n_batch = n_ctx;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) { fprintf(stderr, "konteks gagal dibuat\n"); return 3; }

    const std::string sys = sys_path.empty() ? "" : read_file(sys_path);
    const std::string user = read_file(user_path);
    std::vector<llama_chat_message> msgs;
    if (!sys.empty()) msgs.push_back({"system", sys.c_str()});
    msgs.push_back({"user", user.c_str()});
    const char *tmpl = llama_model_chat_template(model, nullptr);
    std::vector<char> buf(sys.size() + user.size() + 4096);
    int len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), buf.size());
    if (len > (int) buf.size()) {
        buf.resize(len);
        len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), buf.size());
    }
    if (len < 0) { fprintf(stderr, "templat obrolan gagal\n"); return 5; }
    const std::string prompt(buf.data(), len);

    const int n_prompt = -llama_tokenize(vocab, prompt.c_str(), prompt.size(), nullptr, 0, true, true);
    std::vector<llama_token> toks(n_prompt);
    if (llama_tokenize(vocab, prompt.c_str(), prompt.size(), toks.data(), toks.size(), true, true) < 0) {
        fprintf(stderr, "tokenisasi gagal\n");
        return 5;
    }
    if (n_prompt + 16 > n_ctx) { fprintf(stderr, "konteks penuh: %d token\n", n_prompt); return 4; }
    fprintf(stderr, "PROMPT %d\n", n_prompt);

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!grammar_path.empty()) {
        const std::string gbnf = read_file(grammar_path);
        llama_sampler *g = llama_sampler_init_grammar(vocab, gbnf.c_str(), "root");
        if (!g) { fprintf(stderr, "tata bahasa gagal dibaca\n"); return 5; }
        llama_sampler_chain_add(smpl, g);
    }
    llama_sampler_chain_add(smpl, llama_sampler_init_min_p(0.05f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(42));
    llama_batch_ext *batch = llama_batch_ext_init(ctx);

    const llama_token *cur = toks.data();
    int n_cur = (int) toks.size();
    int pos = 0, generated = 0;
    llama_token tok;
    while (generated < n_predict) {
        if (pos + n_cur > n_ctx) break;
        batch_set_tokens(batch, cur, n_cur, pos);
        if (llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) { fprintf(stderr, "decode gagal\n"); return 5; }
        pos += n_cur;
        tok = llama_sampler_sample(smpl, ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        char piece[256];
        const int n = llama_token_to_piece(vocab, tok, piece, sizeof(piece), 0, false);
        if (n > 0) { fwrite(piece, 1, n, stdout); fflush(stdout); }
        generated++;
        if (generated % 16 == 0) fprintf(stderr, "TOKEN %d\n", generated);
        cur = &tok;
        n_cur = 1;
    }
    fprintf(stderr, "SELESAI %d\n", generated);
    llama_batch_ext_free(batch);
    llama_sampler_free(smpl);
    llama_free(ctx);
    llama_model_free(model);
    return 0;
}
