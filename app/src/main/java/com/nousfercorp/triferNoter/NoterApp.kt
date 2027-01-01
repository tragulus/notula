package com.nousfercorp.triferNoter

import android.app.Application
import com.nousfercorp.triferNoter.asr.LiveModel
import com.nousfercorp.triferNoter.asr.ModelStore
import com.nousfercorp.triferNoter.asr.TinyCatalog
import com.nousfercorp.triferNoter.asr.TinyLanguage
import com.nousfercorp.triferNoter.asr.TinyLidStore
import com.nousfercorp.triferNoter.asr.TinyModelStore
import com.nousfercorp.triferNoter.asr.WhisperModelStore
import com.nousfercorp.triferNoter.asr.WhisperVariant
import com.nousfercorp.triferNoter.data.NotulaRepository
import com.nousfercorp.triferNoter.data.RecordingRepository
import com.nousfercorp.triferNoter.speakers.SpeakerModelStore
import com.nousfercorp.triferNoter.data.db.AppDatabase
import com.nousfercorp.triferNoter.recording.RecordingRecovery
import com.nousfercorp.triferNoter.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Kontainer dependensi sederhana (tanpa framework DI). */
class AppContainer(private val app: Application) {
    /** Lingkup proses untuk pekerjaan yang harus selamat dari perpindahan layar (mis. unduh model). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: AppDatabase by lazy { AppDatabase.build(app) }
    val recordings: RecordingRepository by lazy {
        RecordingRepository(database) { id -> com.nousfercorp.triferNoter.importer.Jobs.cancelFor(app, id) }
    }
    val modelStore: ModelStore by lazy { ModelStore(app) }
    /** Prototipe TinyASR: model live alternatif per bahasa, diunduh saat pertama dipakai. */
    private val tinyStores = mutableMapOf<TinyLanguage, TinyModelStore>()
    fun tinyModelStore(language: TinyLanguage): TinyModelStore =
        tinyStores.getOrPut(language) { TinyModelStore(app, language) }

    /** Model pendeteksi bahasa tinylid untuk mode Otomatis, diunduh saat pertama dipilih/dipakai. */
    val tinyLidStore: TinyLidStore by lazy { TinyLidStore(app) }

    /** Kode bahasa katalog yang paketnya sudah terunduh (untuk status di Pengaturan). */
    fun tinyInstalledIds(): Set<String> =
        TinyCatalog.languages.filter { tinyModelStore(it).isInstalled() }.map { it.id }.toSet()

    /**
     * Unduh model yang dibutuhkan pilihan bahasa ini — baru sekarang, karena
     * bahasa ini dipilih (on-demand, bukan semua bahasa di depan). Mode
     * Otomatis butuh tinylid + paket semua kandidat deteksi. Panggil dari IO;
     * kegagalan dibiarkan ke pemanggil (rekaman pertama akan mencoba lagi).
     */
    fun downloadTinySelection(selectionId: String) {
        if (TinyCatalog.isAuto(selectionId)) {
            if (!tinyLidStore.isInstalled()) tinyLidStore.download()
            for (language in TinyCatalog.autoCandidates) {
                val store = tinyModelStore(language)
                if (!store.isInstalled()) store.download()
            }
        } else {
            val store = tinyModelStore(TinyLanguage.fromId(selectionId))
            if (!store.isInstalled()) store.download()
        }
    }
    /** Notula: preferensi layar Pengaturan (tema, pengingat izin). */
    val settings: AppSettings by lazy { AppSettings(app) }
    val whisperMedium: WhisperModelStore by lazy { WhisperModelStore(app, WhisperVariant.MEDIUM) }
    val whisperTurbo: WhisperModelStore by lazy { WhisperModelStore(app, WhisperVariant.TURBO) }

    /** Notula 0.2.1: model Rapikan yang dipilih di Pengaturan. */
    fun whisperFor(id: String): WhisperModelStore =
        if (WhisperVariant.fromId(id) == WhisperVariant.TURBO) whisperTurbo else whisperMedium
    val whisperModel: WhisperModelStore get() = whisperFor(settings.refineModel.value)
    /** Notula 0.2.0: kamus, pencarian, catatan rapat, mode lapangan, pembicara. */
    val notula: NotulaRepository by lazy { NotulaRepository(database) }
    val speakerModels: SpeakerModelStore by lazy { SpeakerModelStore(app) }
}

class NoterApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        com.nousfercorp.triferNoter.util.ProcessLog.init(this)
        // Pulihkan rekaman yang terputus bila proses sebelumnya dimatikan sistem.
        appScope.launch {
            RecordingRecovery.run(this@NoterApp, container.database)
            // Sekali saja: transkrip rekaman langsung yang tersimpan dobel sampai uji.153.
            val once = getSharedPreferences("perbaikan", MODE_PRIVATE)
            if (!once.getBoolean("transkrip_dobel", false)) {
                runCatching { container.recordings.removeLiveReplays() }
                    .onSuccess {
                        once.edit().putBoolean("transkrip_dobel", true).apply()
                        com.nousfercorp.triferNoter.util.ProcessLog.log("app", "salinan transkrip dobel dibuang: $it")
                    }
            }
            // Notula 0.3.4: isi Sampah yang lewat 30 hari dihapus permanen.
            runCatching { container.recordings.purgeTrash() }
                .onSuccess { n -> if (n > 0) com.nousfercorp.triferNoter.util.ProcessLog.log("app", "Sampah: $n rekaman dihapus permanen") }
        }
    }

    // Notula 0.2.12: catat tekanan memori; sistem bisa menghentikan proses tak lama setelahnya.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.nousfercorp.triferNoter.util.ProcessLog.log("app", "onTrimMemory level=$level")
        // Notula 0.3.5: di bawah UI_HIDDEN = memori HP menipis saat tampil; di atasnya = Notula lama ditinggal.
        if (level >= TRIM_MEMORY_RUNNING_LOW && level != TRIM_MEMORY_UI_HIDDEN) LiveModel.release("memori, level=$level")
    }

    override fun onLowMemory() {
        super.onLowMemory()
        com.nousfercorp.triferNoter.util.ProcessLog.log("app", "onLowMemory")
        LiveModel.release("memori HP habis")
    }
}
