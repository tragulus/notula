package id.tragulus.kerani

import id.tragulus.kerani.importer.PendingJobs
import id.tragulus.kerani.importer.JobKind
import id.tragulus.kerani.util.ProcessLog
import id.tragulus.kerani.importer.Jobs
import android.app.Application
import android.net.ConnectivityManager
import id.tragulus.kerani.asr.LiveModel
import id.tragulus.kerani.asr.ModelStore
import id.tragulus.kerani.asr.StarterModels
import id.tragulus.kerani.asr.TinyCatalog
import id.tragulus.kerani.asr.TinyLanguage
import id.tragulus.kerani.asr.TinyLidStore
import id.tragulus.kerani.asr.TinyModelStore
import id.tragulus.kerani.asr.WhisperModelStore
import id.tragulus.kerani.asr.WhisperVariant
import id.tragulus.kerani.data.NotulaRepository
import id.tragulus.kerani.data.RecordingRepository
import id.tragulus.kerani.speakers.SpeakerModelStore
import id.tragulus.kerani.data.db.AppDatabase
import id.tragulus.kerani.recording.RecordingRecovery
import id.tragulus.kerani.settings.AppSettings
import java.io.File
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
        RecordingRepository(database, onDeleted = { id -> JobKind.entries.forEach { PendingJobs.discard(app, id, it) } }) { id -> Jobs.cancelFor(app, id) }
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

    /** Model yang ditawarkan pada pemasangan baru. */
    val starterModels: StarterModels by lazy {
        fun tiny(language: TinyLanguage) = tinyModelStore(language).let { store ->
            StarterModels.Part("TinyASR ${language.label}", language.approxDownloadBytes, store::isInstalled) { store.download(it) }
        }
        StarterModels(
            // Di luar cadangan Android: model tidak ikut dicadangkan, jadi tandanya juga tidak.
            File(app.noBackupFilesDir, "penyiapan"),
            listOf(
                tiny(TinyLanguage.INDONESIA),
                StarterModels.Part("model pembicara", SpeakerModelStore.APPROX_BYTES, speakerModels::isInstalled) { speakerModels.download(it) },
                tiny(TinyLanguage.INGGRIS),
            ),
        ) { ProcessLog.log("app", it) }
    }

    /** Jaringan berbayar menurut kuota (paket data atau tethering). */
    fun onMeteredNetwork(): Boolean =
        runCatching { app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }.getOrNull() ?: true

    suspend fun openStarterModels() = starterModels.open(
        fresh = { listOf("models", "recordings").none { d -> File(app.filesDir, d).walkTopDown().any { it.isFile } } },
        metered = ::onMeteredNetwork,
    )
}

class KeraniApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ProcessLog.init(this)
        // Pulihkan rekaman yang terputus bila proses sebelumnya dimatikan sistem.
        appScope.launch {
            RecordingRecovery.run(this@KeraniApp, container.database)
            // Sekali saja: transkrip rekaman langsung yang tersimpan dobel sampai uji.153.
            val once = getSharedPreferences("perbaikan", MODE_PRIVATE)
            if (!once.getBoolean("transkrip_dobel", false)) {
                runCatching { container.recordings.removeLiveReplays() }
                    .onSuccess {
                        once.edit().putBoolean("transkrip_dobel", true).apply()
                        ProcessLog.log("app", "salinan transkrip dobel dibuang: $it")
                    }
            }
            // Notula 0.3.4: isi Sampah yang lewat 30 hari dihapus permanen.
            runCatching { container.recordings.purgeTrash() }
                .onSuccess { n -> if (n > 0) ProcessLog.log("app", "Sampah: $n rekaman dihapus permanen") }
        }
    }

    // Notula 0.2.12: catat tekanan memori; sistem bisa menghentikan proses tak lama setelahnya.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ProcessLog.log("app", "onTrimMemory level=$level")
        // Notula 0.3.5: di bawah UI_HIDDEN = memori HP menipis saat tampil; di atasnya = Notula lama ditinggal.
        if (level >= TRIM_MEMORY_RUNNING_LOW && level != TRIM_MEMORY_UI_HIDDEN) LiveModel.release("memori, level=$level")
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ProcessLog.log("app", "onLowMemory")
        LiveModel.release("memori HP habis")
    }
}
