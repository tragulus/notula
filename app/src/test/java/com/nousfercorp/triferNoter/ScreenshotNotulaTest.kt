package com.nousfercorp.triferNoter

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.nousfercorp.triferNoter.asr.ModelState
import com.nousfercorp.triferNoter.data.NotulaRepository
import com.nousfercorp.triferNoter.data.RecordingRepository
import com.nousfercorp.triferNoter.data.db.AppDatabase
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.recording.LiveStatus
import com.nousfercorp.triferNoter.recording.Phase
import com.nousfercorp.triferNoter.recording.RecState
import com.nousfercorp.triferNoter.settings.ThemeMode
import com.nousfercorp.triferNoter.ui.about.AboutScreen
import com.nousfercorp.triferNoter.ui.detail.DetailScreen
import com.nousfercorp.triferNoter.ui.detail.DetailViewModel
import com.nousfercorp.triferNoter.ui.home.HomeContent
import com.nousfercorp.triferNoter.ui.record.RecordContent
import com.nousfercorp.triferNoter.ui.settings.ModelEntry
import com.nousfercorp.triferNoter.ui.settings.SettingsScreen
import com.nousfercorp.triferNoter.ui.theme.TriferNoterTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.sin

/**
 * Screenshot UI Notula untuk dokumentasi dan website, dirender Roborazzi
 * (Robolectric Native Graphics) dari composable asli dengan data contoh.
 * Jalankan: ./gradlew :app:recordRoborazziDebug
 * Hasil: app/build/outputs/roborazzi/*.png
 *
 * SDK 35 karena CI memakai JDK 17 (SDK 36+ di Robolectric butuh JDK 21).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-xxhdpi")
class ScreenshotNotulaTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TriferNoterTheme(darkTheme = dark) { content() }
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onRoot().captureRoboImage("$name.png")
    }

    @Test
    fun berandaTerang() {
        val now = 1_765_000_000_000L
        val recordings = listOf(
            Recording(
                id = 3, title = "Rapat koordinasi program", createdAt = now - 3_600_000,
                durationMs = 3_754_000, status = RecordingStatus.SELESAI.name,
            ),
            Recording(
                id = 2, title = "Wawancara lapangan", createdAt = now - 7_200_000,
                durationMs = 1_845_000, status = RecordingStatus.SELESAI.name,
            ),
            Recording(
                id = 1, title = "Kuliah umum konservasi", createdAt = now - 86_400_000,
                durationMs = 5_412_000, status = RecordingStatus.SELESAI.name,
            ),
        )
        capture("beranda_terang") {
            HomeContent(
                recordings = recordings,
                jobs = emptyMap(),
                isRecording = false,
                activeRecordingId = null,
                micDenied = false,
                modelState = ModelState.Ready,
                onRecordClick = {},
                onOpenSettings = {},
                onOpenRecording = {},
                onDownloadModel = {},
                onImportClick = {},
                onOpenAbout = {},
                onCancelImport = {},
                onRequestDelete = {},
                nowMs = now,
            )
        }
    }

    @Test
    fun rekamGelap() {
        val state = RecState(
            phase = Phase.RECORDING,
            recordingId = 1,
            elapsedMs = 754_000,
            level = 0.6f,
            liveStatus = LiveStatus.ACTIVE,
            liveLines = listOf(
                "Selamat pagi, rapat koordinasi kita mulai.",
                "Agenda pertama, laporan kegiatan bulan ini.",
                "Baik, saya sampaikan ringkasannya.",
            ),
            livePartial = "Kemudian kita lanjut ke pembahasan berikutnya",
        )
        val levels = (0 until 48).map { i -> (0.35f + 0.3f * sin(i * 0.7f)).coerceIn(0.05f, 1f) }
        capture("rekam_gelap", dark = true) {
            RecordContent(
                state = state,
                levels = levels,
                onBookmark = {},
                onPauseResume = {},
                onStop = {},
                onPhoto = {},
                onLocation = {},
                onNote = {},
            )
        }
    }

    @Test
    fun detailTerang() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val id = runBlocking {
            val recId = db.recordingDao().insert(
                Recording(
                    title = "Rapat koordinasi program",
                    createdAt = 1_765_000_000_000L,
                    durationMs = 3_754_000,
                    status = RecordingStatus.SELESAI.name,
                ),
            )
            db.segmentDao().insertAll(
                listOf(
                    Segment(
                        recordingId = recId, startMs = 0, endMs = 12_000,
                        text = "Selamat pagi, rapat koordinasi kita mulai.", speaker = 0,
                    ),
                    Segment(
                        recordingId = recId, startMs = 12_000, endMs = 28_000,
                        text = "Agenda pertama, laporan kegiatan bulan ini.", speaker = 0,
                    ),
                    Segment(
                        recordingId = recId, startMs = 28_000, endMs = 55_000,
                        text = "Baik, saya sampaikan ringkasannya. Kegiatan lapangan berjalan sesuai jadwal.",
                        speaker = 1,
                    ),
                    Segment(
                        recordingId = recId, startMs = 55_000, endMs = 80_000,
                        text = "Terima kasih. Kemudian kita lanjut ke pembahasan berikutnya.", speaker = 0,
                    ),
                ),
            )
            recId
        }
        val viewModel = DetailViewModel(RecordingRepository(db), id, NotulaRepository(db))
        capture("detail_terang") {
            DetailScreen(
                viewModel = viewModel,
                onBack = {},
                whisperState = ModelState.Ready,
                onDownloadWhisper = {},
                onRefine = {},
                onSendToAi = {},
                speakerModelState = ModelState.Ready,
            )
        }
        db.close()
    }

    @Test
    fun pengaturanTerang() {
        capture("pengaturan_terang") {
            SettingsScreen(
                theme = ThemeMode.LIGHT,
                onThemeChange = {},
                models = listOf(
                    ModelEntry(
                        title = "Model suara",
                        approxSize = "±340 MB",
                        state = ModelState.Ready,
                        onDownload = {},
                        onDelete = {},
                    ),
                ),
                canDeleteModels = true,
                consentReminder = true,
                onConsentReminderChange = {},
                onOpenAbout = {},
                onOpenAppPermissions = {},
                onBack = {},
            )
        }
    }

    @Test
    fun tentangTerang() {
        capture("tentang_terang") {
            AboutScreen(onBack = {})
        }
    }
}
