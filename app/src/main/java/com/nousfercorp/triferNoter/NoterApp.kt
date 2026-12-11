package com.nousfercorp.triferNoter

import android.app.Application
import com.nousfercorp.triferNoter.asr.ModelStore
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
class AppContainer(app: Application) {
    /** Lingkup proses untuk pekerjaan yang harus selamat dari perpindahan layar (mis. unduh model). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: AppDatabase by lazy { AppDatabase.build(app) }
    val recordings: RecordingRepository by lazy { RecordingRepository(database) }
    val modelStore: ModelStore by lazy { ModelStore(app) }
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
        // Pulihkan rekaman yang terputus bila proses sebelumnya dimatikan sistem.
        appScope.launch { RecordingRecovery.run(container.database) }
    }
}
