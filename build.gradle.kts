// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    // Notula Mac M1: modul :core dan :desktop.
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    // Screenshot UI Notula untuk dokumentasi/website (Roborazzi di :app).
    alias(libs.plugins.roborazzi) apply false
}