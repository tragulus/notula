package com.nousfercorp.triferNoter.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Warna tambahan di luar skema Material (status rekam, sukses, proses). */
@Immutable
data class ExtraColors(
    val recording: Color,
    val onRecording: Color,
    val recordingContainer: Color,
    val onRecordingContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val processing: Color,
    val processingContainer: Color,
    val onProcessingContainer: Color,
    /** Kartu pemutar melayang (Detail): tinta di terang, terangkat di gelap. */
    val player: Color,
    val onPlayer: Color,
    val onPlayerVariant: Color,
)

private val LightExtra = ExtraColors(
    recording = TriferRecordingLight,
    onRecording = TriferOnRecordingLight,
    recordingContainer = TriferRecordingContainerLight,
    onRecordingContainer = TriferOnRecordingContainerLight,
    success = TriferSuccessLight,
    successContainer = TriferSuccessContainerLight,
    onSuccessContainer = TriferOnSuccessContainerLight,
    processing = TriferProcessingLight,
    processingContainer = TriferProcessingContainerLight,
    onProcessingContainer = TriferOnProcessingContainerLight,
    player = TriferPlayerLight,
    onPlayer = TriferOnPlayerLight,
    onPlayerVariant = TriferOnPlayerVariantLight,
)

private val DarkExtra = ExtraColors(
    recording = TriferRecordingDark,
    onRecording = TriferOnRecordingDark,
    recordingContainer = TriferRecordingContainerDark,
    onRecordingContainer = TriferOnRecordingContainerDark,
    success = TriferSuccessDark,
    successContainer = TriferSuccessContainerDark,
    onSuccessContainer = TriferOnSuccessContainerDark,
    processing = TriferProcessingDark,
    processingContainer = TriferProcessingContainerDark,
    onProcessingContainer = TriferOnProcessingContainerDark,
    player = TriferPlayerDark,
    onPlayer = TriferOnPlayerDark,
    onPlayerVariant = TriferOnPlayerVariantDark,
)

private val LightColorScheme = lightColorScheme(
    primary = TriferPrimaryLight,
    onPrimary = TriferOnPrimaryLight,
    primaryContainer = TriferPrimaryContainerLight,
    onPrimaryContainer = TriferOnPrimaryContainerLight,
    secondary = TriferSecondaryLight,
    onSecondary = TriferOnSecondaryLight,
    secondaryContainer = TriferSecondaryContainerLight,
    onSecondaryContainer = TriferOnSecondaryContainerLight,
    background = TriferBackgroundLight,
    onBackground = TriferOnBackgroundLight,
    surface = TriferSurfaceLight,
    onSurface = TriferOnSurfaceLight,
    surfaceVariant = TriferSurfaceVariantLight,
    onSurfaceVariant = TriferOnSurfaceVariantLight,
    // Wadah turunan (dialog, menu, kartu). Tanpa ini Material memakai warna bawaannya yang keunguan.
    surfaceTint = TriferSurfaceLight,
    surfaceContainerLowest = TriferSurfaceLight,
    surfaceContainerLow = TriferSurfaceLight,
    surfaceContainer = TriferSurfaceLight,
    surfaceContainerHigh = TriferSurfaceLight,
    surfaceContainerHighest = TriferSurfaceLight,
    outline = TriferOutlineLight,
    outlineVariant = TriferOutlineVariantLight,
    error = TriferErrorLight,
    onError = TriferOnErrorLight,
    errorContainer = TriferErrorContainerLight,
    onErrorContainer = TriferOnErrorContainerLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = TriferPrimaryDark,
    onPrimary = TriferOnPrimaryDark,
    primaryContainer = TriferPrimaryContainerDark,
    onPrimaryContainer = TriferOnPrimaryContainerDark,
    secondary = TriferSecondaryDark,
    onSecondary = TriferOnSecondaryDark,
    secondaryContainer = TriferSecondaryContainerDark,
    onSecondaryContainer = TriferOnSecondaryContainerDark,
    background = TriferBackgroundDark,
    onBackground = TriferOnBackgroundDark,
    surface = TriferSurfaceDark,
    onSurface = TriferOnSurfaceDark,
    surfaceVariant = TriferSurfaceVariantDark,
    onSurfaceVariant = TriferOnSurfaceVariantDark,
    // Wadah turunan (dialog, menu, kartu). Tanpa ini Material memakai warna bawaannya yang keunguan.
    surfaceTint = TriferSurfaceDark,
    surfaceContainerLowest = TriferSurfaceDark,
    surfaceContainerLow = TriferSurfaceDark,
    surfaceContainer = TriferSurfaceDark,
    surfaceContainerHigh = TriferSurfaceDark,
    surfaceContainerHighest = TriferSurfaceDark,
    outline = TriferOutlineDark,
    outlineVariant = TriferOutlineVariantDark,
    error = TriferErrorDark,
    onError = TriferOnErrorDark,
    errorContainer = TriferErrorContainerDark,
    onErrorContainer = TriferOnErrorContainerDark,
)

/** Bentuk varian C "Kartu lembut": kartu radius 24, tombol alat/radio 20, ikon rekaman 16, sheet/pemutar 28. */
private val TriferShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val LocalExtraColors = staticCompositionLocalOf { LightExtra }

object TriferTheme {
    val extra: ExtraColors
        @Composable get() = LocalExtraColors.current
}

@Composable
fun TriferNoterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    CompositionLocalProvider(LocalExtraColors provides if (darkTheme) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = TriferShapes,
            content = content,
        )
    }
}
