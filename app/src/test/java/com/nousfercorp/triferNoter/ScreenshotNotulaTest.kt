package com.nousfercorp.triferNoter

import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.nousfercorp.triferNoter.ui.about.AboutScreen
import com.nousfercorp.triferNoter.ui.theme.TriferNoterTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
    fun tentangTerang() {
        capture("tentang_terang") {
            AboutScreen(onBack = {})
        }
    }
}
