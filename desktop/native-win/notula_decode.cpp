// Notula 0.2.19 (Windows): pengubah audio kecil di atas Media Foundation bawaan Windows. Membaca berkas audio/video
// apa pun yang didukung Windows (M4A/AAC, MP3, WAV, WMA, MP4, ...) dan menulis WAV PCM 16-bit pada laju sampel dan
// jumlah kanal aslinya. Aplikasi lalu mengubahnya ke 16 kHz mono (Audio.toMono16k), sama dengan Mac.
//   notula-decode <masukan> <keluaran.wav>
// Kode keluar: 0 berhasil, 2 argumen salah, 3 tidak bisa dibuka, 4 gagal menulis.
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mfreadwrite.h>
#include <mferror.h>

#include <cstdio>
#include <cstdint>
#include <string>

#pragma comment(lib, "mfplat.lib")
#pragma comment(lib, "mfreadwrite.lib")
#pragma comment(lib, "mfuuid.lib")
#pragma comment(lib, "ole32.lib")

template <class T> void release(T *&p) { if (p) { p->Release(); p = nullptr; } }

static void put32(FILE *f, uint32_t v) { fwrite(&v, 4, 1, f); }
static void put16(FILE *f, uint16_t v) { fwrite(&v, 2, 1, f); }

static void header(FILE *f, uint32_t rate, uint16_t ch, uint32_t dataLen) {
    fwrite("RIFF", 1, 4, f); put32(f, 36 + dataLen); fwrite("WAVE", 1, 4, f);
    fwrite("fmt ", 1, 4, f); put32(f, 16); put16(f, 1); put16(f, ch); put32(f, rate); put32(f, rate * ch * 2);
    put16(f, (uint16_t)(ch * 2)); put16(f, 16);
    fwrite("data", 1, 4, f); put32(f, dataLen);
}

int wmain(int argc, wchar_t **argv) {
    if (argc < 3) { fprintf(stderr, "pemakaian: notula-decode <masukan> <keluaran.wav>\n"); return 2; }
    HRESULT hr = CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    if (FAILED(hr)) { fprintf(stderr, "CoInitializeEx 0x%08lx\n", hr); return 3; }
    hr = MFStartup(MF_VERSION, MFSTARTUP_LITE);
    if (FAILED(hr)) { fprintf(stderr, "Media Foundation tidak tersedia (Windows N tanpa Media Feature Pack?) 0x%08lx\n", hr); return 3; }

    int rc = 0;
    IMFSourceReader *reader = nullptr;
    IMFMediaType *partial = nullptr, *actual = nullptr, *native = nullptr;
    FILE *out = nullptr;
    uint32_t rate = 0, channels = 0;
    uint64_t written = 0;

    do {
        hr = MFCreateSourceReaderFromURL(argv[1], nullptr, &reader);
        if (FAILED(hr)) { fprintf(stderr, "Berkas tidak dapat dibuka 0x%08lx\n", hr); rc = 3; break; }
        reader->SetStreamSelection((DWORD)MF_SOURCE_READER_ALL_STREAMS, FALSE);
        hr = reader->SetStreamSelection((DWORD)MF_SOURCE_READER_FIRST_AUDIO_STREAM, TRUE);
        if (FAILED(hr)) { fprintf(stderr, "Tidak ada jalur audio 0x%08lx\n", hr); rc = 3; break; }

        // Laju dan kanal asli; keluaran PCM 16-bit dengan laju/kanal yang sama (dekoder langsung, tanpa penyesuai).
        hr = reader->GetNativeMediaType((DWORD)MF_SOURCE_READER_FIRST_AUDIO_STREAM, 0, &native);
        if (FAILED(hr)) { fprintf(stderr, "Jenis audio tidak terbaca 0x%08lx\n", hr); rc = 3; break; }
        UINT32 nr = 0, nc = 0;
        native->GetUINT32(MF_MT_AUDIO_SAMPLES_PER_SECOND, &nr);
        native->GetUINT32(MF_MT_AUDIO_NUM_CHANNELS, &nc);

        MFCreateMediaType(&partial);
        partial->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Audio);
        partial->SetGUID(MF_MT_SUBTYPE, MFAudioFormat_PCM);
        partial->SetUINT32(MF_MT_AUDIO_BITS_PER_SAMPLE, 16);
        if (nr) partial->SetUINT32(MF_MT_AUDIO_SAMPLES_PER_SECOND, nr);
        if (nc) partial->SetUINT32(MF_MT_AUDIO_NUM_CHANNELS, nc > 2 ? 2 : nc);
        hr = reader->SetCurrentMediaType((DWORD)MF_SOURCE_READER_FIRST_AUDIO_STREAM, nullptr, partial);
        if (FAILED(hr)) {
            // Cadangan: hanya minta PCM 16-bit, laju/kanal dipilih dekoder.
            release(partial);
            MFCreateMediaType(&partial);
            partial->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Audio);
            partial->SetGUID(MF_MT_SUBTYPE, MFAudioFormat_PCM);
            partial->SetUINT32(MF_MT_AUDIO_BITS_PER_SAMPLE, 16);
            hr = reader->SetCurrentMediaType((DWORD)MF_SOURCE_READER_FIRST_AUDIO_STREAM, nullptr, partial);
        }
        if (FAILED(hr)) { fprintf(stderr, "Dekoder audio tidak tersedia 0x%08lx\n", hr); rc = 3; break; }
        hr = reader->GetCurrentMediaType((DWORD)MF_SOURCE_READER_FIRST_AUDIO_STREAM, &actual);
        if (FAILED(hr)) { rc = 3; break; }
        actual->GetUINT32(MF_MT_AUDIO_SAMPLES_PER_SECOND, &rate);
        actual->GetUINT32(MF_MT_AUDIO_NUM_CHANNELS, &channels);
        UINT32 bits = 0;
        actual->GetUINT32(MF_MT_AUDIO_BITS_PER_SAMPLE, &bits);
        if (!rate || !channels || bits != 16) { fprintf(stderr, "Format keluaran tak terduga %u Hz %u kanal %u bit\n", rate, channels, bits); rc = 3; break; }

        if (_wfopen_s(&out, argv[2], L"wb") != 0 || !out) { fprintf(stderr, "Tidak bisa menulis keluaran\n"); rc = 4; break; }
        header(out, rate, (uint16_t)channels, 0);

        for (;;) {
            DWORD flags = 0;
            IMFSample *sample = nullptr;
            hr = reader->ReadSample((DWORD)MF_SOURCE_READER_FIRST_AUDIO_STREAM, 0, nullptr, &flags, nullptr, &sample);
            if (FAILED(hr)) { fprintf(stderr, "Gagal membaca audio 0x%08lx\n", hr); rc = 3; break; }
            if (flags & MF_SOURCE_READERF_CURRENTMEDIATYPECHANGED) { fprintf(stderr, "Format audio berubah di tengah berkas\n"); release(sample); rc = 3; break; }
            if (sample) {
                IMFMediaBuffer *buf = nullptr;
                if (SUCCEEDED(sample->ConvertToContiguousBuffer(&buf))) {
                    BYTE *data = nullptr; DWORD len = 0;
                    if (SUCCEEDED(buf->Lock(&data, nullptr, &len))) {
                        if (fwrite(data, 1, len, out) != len) rc = 4;
                        written += len;
                        buf->Unlock();
                    }
                    release(buf);
                }
                release(sample);
                if (rc) break;
            }
            if (flags & MF_SOURCE_READERF_ENDOFSTREAM) break;
        }
        if (rc) break;
        if (written > 0xFFFFFFF0ull) { fprintf(stderr, "Audio terlalu panjang untuk WAV\n"); rc = 4; break; }
        fseek(out, 0, SEEK_SET);
        header(out, rate, (uint16_t)channels, (uint32_t)written);
    } while (false);

    if (out) fclose(out);
    if (rc && argc >= 3) _wremove(argv[2]);
    release(actual); release(partial); release(native); release(reader);
    MFShutdown();
    CoUninitialize();
    if (rc == 0) fprintf(stderr, "ok %u Hz %u kanal %llu byte\n", rate, channels, (unsigned long long)written);
    return rc;
}
