package com.nousfercorp.triferNoter

import androidx.compose.runtime.Composable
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

    private fun capture(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        captureRoboImage("$name.png") {
            TriferNoterTheme(darkTheme = dark) { content() }
        }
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
