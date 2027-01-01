package com.nousfercorp.triferNoter.asr

import org.json.JSONArray
import java.io.File

/**
 * Mesin live alternatif: TinyASR (Apache-2.0), model id-ms ±30 MB terunduh, ±100 MB RAM.
 * Antarmuka sama dengan [StreamingAsr]: accept PCM16 -> peristiwa Partial/Final,
 * jadi LiveTranscriber tidak perlu berubah selain memilih mesin.
 * Kelebihan atas sherpa-onnx sekarang: model 10x lebih kecil, tanda baca + kapital
 * bawaan, timestamp per kata, endpoint/end-of-turn bawaan, dan context biasing
 * (judul/istilah) yang bisa diisi kamus istilah pribadi.
 * Tidak thread-safe; panggil dari satu thread.
 */
class TinyAsrEngine(private val store: TinyModelStore, threads: Int = 2) : AutoCloseable {
    private var ptr: Long
    private var lastPartial = ""

    init {
        System.loadLibrary("kerani_tinyasr")
        val para = File(store.dir, TinyModelStore.PARA).takeIf { it.exists() }?.path
        ptr = nativeInit(
            File(store.dir, store.language.modelFile).path,
            File(store.dir, TinyModelStore.VAD).path,
            para, threads,
        )
        check(ptr != 0L) { "Gagal memuat model TinyASR" }
    }

    /** Mulai sesi baru; [contextTitle] = judul rapat / istilah kamus untuk biasing. */
    fun start(contextTitle: String = "") {
        check(nativeStartSession(ptr, store.language.id, contextTitle)) { "Gagal memulai sesi TinyASR" }
        lastPartial = ""
    }

    fun accept(samples: ShortArray, n: Int): List<AsrEvent> {
        val floats = FloatArray(n) { samples[it] / 32768f }
        return parse(nativePush(ptr, floats, n))
    }

    fun finish(): List<AsrEvent> = parse(nativeFinish(ptr))

    // ------------------------------------------------------------ file pass (Rapikan cepat)

    /**
     * Mulai file pass atas audio tersimpan: full-context beam bawaan (4),
     * bahasa dikunci ke bahasa store ini. [contextTitle]/[contextDescription]
     * = judul/deskripsi rekaman untuk context biasing ejaan nama/istilah.
     */
    fun fileStart(contextTitle: String = "", contextDescription: String = "") {
        check(nativeFileStart(ptr, store.language.id, contextTitle, contextDescription)) {
            "Gagal memulai file pass TinyASR"
        }
    }

    /** Umpankan PCM16 16 kHz mono berikutnya; panggil [fileNext] sesudahnya untuk menguras potongan jadi. */
    fun filePush(samples: ShortArray, n: Int) {
        val floats = FloatArray(n) { samples[it] / 32768f }
        nativeFilePush(ptr, floats, n)
    }

    /** Potongan yang sudah jadi sejak panggilan terakhir; kosong bila butuh audio lagi. */
    fun fileNext(): List<TinyPiece> = parsePieces(nativeFileNext(ptr))

    /** Tandai audio habis; sesudah ini kuras [fileNext] sampai kosong. */
    fun fileFinish() = nativeFileFinish(ptr)

    /** 0..1 dari audio yang sudah diumpankan; -1 bila tidak ada sesi file. */
    fun fileProgress(): Float = nativeFileProgress(ptr)

    /** Posisi terdekode (detik relatif awal umpan); -1 bila tidak ada sesi file. */
    fun filePositionSec(): Float = nativeFilePosition(ptr)

    fun fileFree() = nativeFileFree(ptr)

    private fun parsePieces(json: String?): List<TinyPiece> {
        if (json.isNullOrEmpty()) return emptyList()
        val arr = JSONArray(json)
        val out = ArrayList<TinyPiece>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val text = o.optString("text").trim()
            if (text.isEmpty()) continue
            out += TinyPiece(
                text = text,
                startMs = (o.optDouble("start") * 1000).toLong().coerceAtLeast(0),
                endMs = (o.optDouble("end") * 1000).toLong().coerceAtLeast(0),
            )
        }
        return out
    }

    override fun close() {
        if (ptr != 0L) { nativeFree(ptr); ptr = 0 }
    }

    /**
     * JSON TinyASR: commit = final, partial.open+tail = sementara. "replace" (saat finish) mengirim ulang seluruh teks
     * sesi dalam bentuk paragraf; semua katanya sudah tersimpan lewat commit, jadi diabaikan agar tidak dobel.
     */
    private fun parse(json: String?): List<AsrEvent> {
        if (json.isNullOrEmpty()) return emptyList()
        val events = ArrayList<AsrEvent>(2)
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val ev = arr.getJSONObject(i)
            when (ev.optString("type")) {
                "commit" -> words(ev.optJSONArray("words"))?.let { (text, start, end) ->
                    if (text.isNotEmpty()) events += AsrEvent.Final(text, start, end)
                }
                "partial" -> {
                    val open = words(ev.optJSONArray("open"))?.first.orEmpty()
                    val tail = words(ev.optJSONArray("tail"))?.first.orEmpty()
                    val text = listOf(open, tail).filter { it.isNotEmpty() }.joinToString(" ")
                    if (text != lastPartial) { lastPartial = text; events += AsrEvent.Partial(text) }
                }
            }
        }
        return events
    }

    private fun words(arr: JSONArray?): Triple<String, Long, Long>? {
        if (arr == null || arr.length() == 0) return null
        val sb = StringBuilder()
        var start = Long.MAX_VALUE
        var end = 0L
        for (i in 0 until arr.length()) {
            val w = arr.getJSONObject(i)
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(w.optString("text"))
            start = minOf(start, (w.optDouble("start") * 1000).toLong())
            end = maxOf(end, (w.optDouble("end") * 1000).toLong())
        }
        return Triple(sb.toString().trim(), if (start == Long.MAX_VALUE) 0 else start, end)
    }

    private external fun nativeInit(modelPath: String, vadPath: String, paraPath: String?, threads: Int): Long
    private external fun nativeStartSession(ptr: Long, language: String, contextTitle: String): Boolean
    private external fun nativePush(ptr: Long, samples: FloatArray, n: Int): String?
    private external fun nativeFinish(ptr: Long): String?
    private external fun nativeFileStart(ptr: Long, language: String, title: String, description: String): Boolean
    private external fun nativeFilePush(ptr: Long, samples: FloatArray, n: Int)
    private external fun nativeFileNext(ptr: Long): String?
    private external fun nativeFileFinish(ptr: Long)
    private external fun nativeFileProgress(ptr: Long): Float
    private external fun nativeFilePosition(ptr: Long): Float
    private external fun nativeFileFree(ptr: Long)
    private external fun nativeFree(ptr: Long)
}

/** Satu potongan jadi file pass TinyASR; waktu relatif awal umpan sesi file. */
data class TinyPiece(val text: String, val startMs: Long, val endMs: Long)

/**
 * Pendeteksi bahasa tinylid (model ±4 MB, bagian dari pustaka TinyASR yang
 * sama) untuk mode Otomatis: mendengar beberapa detik ucapan pertama lalu
 * memilih satu bahasa dari kandidat. Dipakai sekali di awal rekaman, lalu
 * ditutup supaya RAM-nya (±31 MB) bebas lagi. Tidak thread-safe.
 */
class TinyLidEngine(lidStore: TinyLidStore, vadPath: String) : AutoCloseable {
    private var ptr: Long

    init {
        System.loadLibrary("kerani_tinyasr")
        ptr = nativeLidInit(lidStore.modelFile.path, vadPath)
        check(ptr != 0L) { "Gagal memuat model tinylid" }
    }

    /**
     * Deteksi bahasa dari PCM16 16 kHz; [candidates] mis. "id,en".
     * Mengembalikan kode bahasa + probabilitasnya di antara kandidat,
     * atau null bila tidak ada ucapan yang terdengar.
     */
    fun detect(samples: ShortArray, n: Int, candidates: String): Pair<String, Float>? {
        val floats = FloatArray(n) { samples[it] / 32768f }
        val out = nativeLidDetect(ptr, floats, n, candidates) ?: return null
        val sep = out.lastIndexOf(':')
        if (sep <= 0) return null
        return out.substring(0, sep) to (out.substring(sep + 1).toFloatOrNull() ?: 0f)
    }

    override fun close() {
        if (ptr != 0L) { nativeLidFree(ptr); ptr = 0 }
    }

    private external fun nativeLidInit(modelPath: String, vadPath: String): Long
    private external fun nativeLidDetect(ptr: Long, samples: FloatArray, n: Int, candidates: String): String?
    private external fun nativeLidFree(ptr: Long)
}

/** Antarmuka bersama mesin live (sherpa/TinyASR) untuk LiveTranscriber. */
interface LiveEngine : AutoCloseable {
    fun accept(samples: ShortArray, n: Int): List<AsrEvent>
    fun finish(): List<AsrEvent>
}

fun StreamingAsr.asLiveEngine(): LiveEngine = object : LiveEngine {
    override fun accept(samples: ShortArray, n: Int) = this@asLiveEngine.accept(samples, n)
    override fun finish() = this@asLiveEngine.finish()
    override fun close() = this@asLiveEngine.close()
}

fun TinyAsrEngine.asLiveEngine(): LiveEngine = object : LiveEngine {
    override fun accept(samples: ShortArray, n: Int) = this@asLiveEngine.accept(samples, n)
    override fun finish() = this@asLiveEngine.finish()
    override fun close() = this@asLiveEngine.close()
}
