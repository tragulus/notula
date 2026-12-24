package id.tragulus.notula.desktop.engine

import com.nousfercorp.triferNoter.asr.ChunkPlanner
import id.tragulus.notula.core.ActionItem
import id.tragulus.notula.core.MeetingNotes
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.NotulaFile
import id.tragulus.notula.core.RecordingMeta
import id.tragulus.notula.core.Speaker
import id.tragulus.notula.core.TranscriptSegment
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
        println("Kerani ${Paths.version} selftest; resources=${NativeLibs.dir}")
        // 0.2.20: di Windows varian Vulkan ikut dibundel; dimuat bila mesin punya pemuat Vulkan, selain itu varian CPU.
        if (Platform.isPc) step("whisper Vulkan") {
            if (!NativeLibs.available("notula_whisper_vk") && Platform.isLinux) return@step "tidak dibundel; CPU dipakai"
            check(NativeLibs.available("notula_whisper_vk")) { "notula_whisper_vk tidak ada di app" }
            "ada; pemuat Vulkan di mesin ini: ${if (Platform.vulkanLoader) "ada" else "tidak ada"}"
        }
        step("whisper ${Platform.libName("").substringAfterLast('.')}") { NativeLibs.loadWhisper(); "termuat (${NativeLibs.whisperVariant})" }
        step("whisper JNI") {
            // Model tidak ada: nativeInit harus mengembalikan 0 dengan rapi (bukan UnsatisfiedLinkError / crash).
            val e = runCatching { WhisperMac(File("/tmp/tidak-ada.bin").path) }.exceptionOrNull()
            check(e is IllegalStateException) { "diharapkan IllegalStateException, dapat $e" }
            "nativeInit tersambung"
        }
        step("sherpa-onnx ${Platform.libName("").substringAfterLast('.')}") { NativeLibs.load("sherpa-onnx-jni"); "termuat" }
        // Notula Mac 0.2.15: kedua pembantu catatan rapat ikut terbundel dan bisa dijalankan. Model bahasa tidak diunduh
        // di CI, jadi mutu dan kecepatan catatan tidak diuji di sini.
        step("notula-llm (llama.cpp ${if (Platform.isPc) "CPU" else "Metal"})") {
            val exe = Notes.helper("notula-llm") ?: error("tidak ada di bundel")
            check(exe.canExecute()) { "tidak bisa dijalankan" }
            // 0.2.16: sekaligus memeriksa tata bahasa GBNF catatan rapat dengan pengurai llama.cpp yang dibundel.
            val gbnf = File.createTempFile("tata", ".gbnf").apply { writeText(Notes.GRAMMAR) }
            val p = ProcessBuilder(exe.path, "--info", "-g", gbnf.path).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            gbnf.delete()
            check(p.waitFor() == 0 && out.contains("siap") && out.contains("tata bahasa catatan ok")) { "keluar ${p.exitValue()}: ${out.take(300)}" }
            out.take(300)
        }
        if (Platform.isMac) step("notula-ai (Apple Intelligence)") {
            val exe = Notes.helper("notula-ai") ?: error("tidak ada di bundel")
            check(exe.canExecute()) { "tidak bisa dijalankan" }
            Notes.appleStatus(refresh = true).also { check(it.startsWith("tersedia") || it.startsWith("tidak")) { "jawaban aneh: $it" } }
        }
        // 0.3.0: kode QR pasangan HP dari app hasil paket (ZXing ikut terbundel).
        step("kode QR pasangan") {
            val img = id.tragulus.notula.desktop.QrCode.image("notula-pair://?v=1&id=uji&port=47321")
            check(img.width > 100) { "gambar terlalu kecil" }
            "${img.width} px"
        }
        step("perbandingan versi") {
            check(Update.compare("0.3.0", "0.2.20") > 0 && Update.compare("0.2.9", "0.2.10") < 0 && Update.compare("v1.0", "1.0.0") == 0)
            // 0.3.0: kanal komputer membaca desktop-v* (dan tag lama v*), tidak pernah android-v*.
            check(Update.newestOwn(listOf("android-v0.9.0", "desktop-v0.3.1", "v0.3.0", "desktop-v0.3.10")) == "desktop-v0.3.10")
            check(Update.newestOwn(listOf("android-v0.4.0")) == null)
            "benar"
        }
        step("transkrip live (tanpa model)") {
            // 0.2.17: di mesin CI model Cepat tidak terpasang; live harus mundur dengan rapi, transkrip penuh dipakai.
            if (MacModel.FAST.installed) return@step "model terpasang, dilewati"
            LiveTranscript.start(48_000)
            check(LiveTranscript.status == LiveTranscript.Status.NO_MODEL) { "status ${LiveTranscript.status}" }
            LiveTranscript.feed(ByteArray(9_600), 9_600)
            val r = LiveTranscript.finish()
            check(!r.complete && r.segments.isEmpty()) { "hasil tak terduga" }
            "mundur ke transkrip penuh"
        }
        // 0.2.19: di Windows audio dibuka lewat notula-decode (Media Foundation); diuji langsung agar kegagalannya tidak
        // tertutupi jalan mundur WAV di Audio.convertTo16k.
        if (Platform.isWindows) args.firstOrNull()?.let { path ->
            step("notula-decode (Media Foundation)") {
                val exe = Notes.helper("notula-decode") ?: error("tidak ada di app")
                val out = File(System.getProperty("java.io.tmpdir"), "notula-selftest.mf.wav").apply { delete() }
                val p = ProcessBuilder(exe.path, File(path).absolutePath, out.path).redirectErrorStream(true).start()
                val msg = p.inputStream.bufferedReader().readText().trim()
                check(p.waitFor() == 0 && out.length() > 1000) { "keluar ${p.exitValue()}: ${msg.take(300)}" }
                out.delete()
                msg.take(200)
            }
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
        // 0.2.15: ekspor dari app hasil paket (menangkap modul Java yang lupa dimasukkan ke paket, mis. untuk PDFBox).
        step("ekspor Word/PDF/Catatan .md/Paket AI/.notula") {
            val tmp = File(System.getProperty("java.io.tmpdir"), "notula-selftest-ekspor").apply { deleteRecursively(); mkdirs() }
            val dir = File(tmp, "rek").apply { mkdirs() }
            File(System.getProperty("java.io.tmpdir"), "notula-selftest.wav").takeIf { it.exists() }?.copyTo(File(dir, "audio.wav"))
            val doc = NotulaDocument(
                meta = RecordingMeta(title = "Rapat uji: Monev & RAB", createdAtEpochMs = 1_765_500_000_000, durationMs = 65_000, sourceDevice = Platform.device),
                segments = listOf(
                    TranscriptSegment(0, 4000, "Selamat pagi, kita mulai rapat monev.", speakerId = 0),
                    TranscriptSegment(4000, 9000, "Laporan dikirim Jumat — oke 👍 ya.", speakerId = 1),
                ),
                speakers = listOf(Speaker(0, "Bu Ika"), Speaker(1, "Pak Agil")),
                notes = MeetingNotes(
                    summary = "Membahas monev dan RAB.\n\n### Monev\n- Laporan hampir selesai [00:04]",
                    decisions = listOf("Laporan dikirim Jumat. [00:04]"),
                    actionItems = listOf(ActionItem("Kirim laporan monev [00:04]", owner = "Pak Agil", dueText = "Jumat")),
                ),
            )
            val rec = Recording("uji", dir, doc)
            val sizes = Export.Format.entries.filter { it != Export.Format.NOTULA || rec.wav.exists() }.map { f ->
                val out = File(tmp, Export.fileName(doc.meta.title, f.ext))
                Export.write(rec, f, includeTranscript = true, out = out)
                check(out.length() > 100) { "${f.name} kosong" }
                if (f == Export.Format.NOTULA) {
                    val back = out.inputStream().use { NotulaFile.read(it) }
                    check(back.notes.actionItems.size == 1 && back.speakers.size == 2) { ".notula tidak utuh" }
                    check(back.notes.actionItems[0].dueText == "Jumat" && back.notes.summary.contains("### Monev")) { ".notula kehilangan tenggat atau topik" }
                }
                "${f.ext} ${out.length() / 1024} KB"
            }
            tmp.deleteRecursively()
            sizes.joinToString(", ")
        }
        println(if (failed == 0) "SELFTEST LULUS" else "SELFTEST GAGAL ($failed)")
        return if (failed == 0) 0 else 1
    }
}
