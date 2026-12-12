// Notula Mac M1: logika murni JVM (tanpa Android) yang dipakai bersama :app dan :desktop.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
}
