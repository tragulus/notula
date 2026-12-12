// Notula Mac M1: logika murni JVM (tanpa Android) yang dipakai bersama :app dan :desktop.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    // Notula 0.2.15: kode byte Java 11 agar :app (HP, Java 11) juga bisa memakai pembaca .notula ini. Tanpa toolchain,
    // karena Gradle menolak toolchain bersama targetCompatibility; JDK build (17) yang menyusun.
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
}
