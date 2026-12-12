package id.tragulus.notula.desktop.engine

import com.nousfercorp.triferNoter.asr.ChunkPlanner
import java.io.File

/**
 * Notula Mac 0.2.14: uji asap yang dijalankan CI pada Notula.app hasil paket (`Notula --selftest <audio.m4a>`).
 * Memastikan pustaka whisper.cpp Metal dan sherpa-onnx termuat dari bundel, fungsi JNI tersambung, dan audio M4A
 * diubah ke WAV 16 kHz. Model tidak diunduh di CI, jadi kecepatan transkripsi tidak diukur di sini.
 */
object SelfTest {
    fun run(args: List<String>): Int {
        var failed = 0
        fun step(name: String, block: () -> String) {
            val r = runCatching(block)
            if (r.isSuccess) println("OK   $name: ${r.getOrNull()}")
            else { failed++; println("GAGAL $name: ${r.exceptionOrNull()}") }
        }
        println("Notula ${Paths.version} selftest; resources=${NativeLibs.dir}")
        step("whisper dylib") { NativeLibs.load("notula_whisper"); "termuat" }
        step("whisper JNI") {
            // Model tidak ada: nativeInit harus mengembalikan 0 dengan rapi (bukan UnsatisfiedLinkError / crash).
            val e = runCatching { WhisperMac(File("/tmp/tidak-ada.bin").path) }.exceptionOrNull()
            check(e is IllegalStateException) { "diharapkan IllegalStateException, dapat $e" }
            "nativeInit tersambung"
        }
        step("sherpa-onnx dylib") { NativeLibs.load("sherpa-onnx-jni"); "termuat" }
        // Notula Mac 0.2.15: kedua pembantu catatan rapat ikut terbundel dan bisa dijalankan. Model bahasa tidak diunduh
        // di CI, jadi mutu dan kecepatan catatan tidak diuji di sini.
        step("notula-llm (llama.cpp Metal)") {
            val exe = Notes.helper("notula-llm") ?: error("tidak ada di bundel")
            check(exe.canExecute()) { "tidak bisa dijalankan" }
            val p = ProcessBuilder(exe.path, "--info").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            check(p.waitFor() == 0 && out.contains("siap")) { "keluar ${p.exitValue()}: ${out.take(300)}" }
            out.take(300)
        }
        step("notula-ai (Apple Intelligence)") {
            val exe = Notes.helper("notula-ai") ?: error("tidak ada di bundel")
            check(exe.canExecute()) { "tidak bisa dijalankan" }
            Notes.appleStatus(refresh = true).also { check(it.startsWith("tersedia") || it.startsWith("tidak")) { "jawaban aneh: $it" } }
        }
        step("perbandingan versi") {
            check(Update.compare("0.2.15", "0.2.14") > 0 && Update.compare("0.2.9", "0.2.10") < 0 && Update.compare("v1.0", "1.0.0") == 0)
            "benar"
        }
        args.firstOrNull()?.let { path ->
            step("konversi ${File(path).extension}") {
                val out = File(System.getProperty("java.io.tmpdir"), "notula-selftest.wav")
                val t0 = System.currentTimeMillis()
                Audio.convertTo16k(File(path), out)
                val ms = Audio.durationMs(out)
                check(ms > 500) { "durasi $ms ms" }
                val chunks = ChunkPlanner.plan(ChunkPlanner.frameDbFromWav(out))
                "${ms} ms audio, ${chunks.size} potongan, ${System.currentTimeMillis() - t0} ms"
            }
        }
        println(if (failed == 0) "SELFTEST LULUS" else "SELFTEST GAGAL ($failed)")
        return if (failed == 0) 0 else 1
    }
}
