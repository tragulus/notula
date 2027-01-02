package id.tragulus.kerani.ui.theme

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
    /** Kata yang mesin kurang yakin: garis titik-titik dan latarnya saat dipilih. */
    val doubt: Color,
    val doubtContainer: Color,
)

private val LightExtra = ExtraColors(
    recording = KeraniRecordingLight,
    onRecording = KeraniOnRecordingLight,
    recordingContainer = KeraniRecordingContainerLight,
    onRecordingContainer = KeraniOnRecordingContainerLight,
    success = KeraniSuccessLight,
    successContainer = KeraniSuccessContainerLight,
    onSuccessContainer = KeraniOnSuccessContainerLight,
    processing = KeraniProcessingLight,
    processingContainer = KeraniProcessingContainerLight,
    onProcessingContainer = KeraniOnProcessingContainerLight,
    player = KeraniPlayerLight,
    onPlayer = KeraniOnPlayerLight,
    onPlayerVariant = KeraniOnPlayerVariantLight,
    doubt = KeraniDoubtLight,
    doubtContainer = KeraniDoubtContainerLight,
)

private val DarkExtra = ExtraColors(
    recording = KeraniRecordingDark,
    onRecording = KeraniOnRecordingDark,
    recordingContainer = KeraniRecordingContainerDark,
    onRecordingContainer = KeraniOnRecordingContainerDark,
    success = KeraniSuccessDark,
    successContainer = KeraniSuccessContainerDark,
    onSuccessContainer = KeraniOnSuccessContainerDark,
    processing = KeraniProcessingDark,
    processingContainer = KeraniProcessingContainerDark,
    onProcessingContainer = KeraniOnProcessingContainerDark,
    player = KeraniPlayerDark,
    onPlayer = KeraniOnPlayerDark,
    onPlayerVariant = KeraniOnPlayerVariantDark,
    doubt = KeraniDoubtDark,
    doubtContainer = KeraniDoubtContainerDark,
)

private val LightColorScheme = lightColorScheme(
    primary = KeraniPrimaryLight,
    onPrimary = KeraniOnPrimaryLight,
    primaryContainer = KeraniPrimaryContainerLight,
    onPrimaryContainer = KeraniOnPrimaryContainerLight,
    secondary = KeraniSecondaryLight,
    onSecondary = KeraniOnSecondaryLight,
    secondaryContainer = KeraniSecondaryContainerLight,
    onSecondaryContainer = KeraniOnSecondaryContainerLight,
    background = KeraniBackgroundLight,
    onBackground = KeraniOnBackgroundLight,
    surface = KeraniSurfaceLight,
    onSurface = KeraniOnSurfaceLight,
    surfaceVariant = KeraniSurfaceVariantLight,
    onSurfaceVariant = KeraniOnSurfaceVariantLight,
    // Wadah turunan (dialog, menu, kartu). Tanpa ini Material memakai warna bawaannya yang keunguan.
    surfaceTint = KeraniSurfaceLight,
    surfaceContainerLowest = KeraniSurfaceLight,
    surfaceContainerLow = KeraniSurfaceLight,
    surfaceContainer = KeraniSurfaceLight,
    surfaceContainerHigh = KeraniSurfaceLight,
    surfaceContainerHighest = KeraniSurfaceLight,
    outline = KeraniOutlineLight,
    outlineVariant = KeraniOutlineVariantLight,
    error = KeraniErrorLight,
    onError = KeraniOnErrorLight,
    errorContainer = KeraniErrorContainerLight,
    onErrorContainer = KeraniOnErrorContainerLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = KeraniPrimaryDark,
    onPrimary = KeraniOnPrimaryDark,
    primaryContainer = KeraniPrimaryContainerDark,
    onPrimaryContainer = KeraniOnPrimaryContainerDark,
    secondary = KeraniSecondaryDark,
    onSecondary = KeraniOnSecondaryDark,
    secondaryContainer = KeraniSecondaryContainerDark,
    onSecondaryContainer = KeraniOnSecondaryContainerDark,
    background = KeraniBackgroundDark,
    onBackground = KeraniOnBackgroundDark,
    surface = KeraniSurfaceDark,
    onSurface = KeraniOnSurfaceDark,
    surfaceVariant = KeraniSurfaceVariantDark,
    onSurfaceVariant = KeraniOnSurfaceVariantDark,
    // Wadah turunan (dialog, menu, kartu). Tanpa ini Material memakai warna bawaannya yang keunguan.
    surfaceTint = KeraniSurfaceDark,
    surfaceContainerLowest = KeraniSurfaceDark,
    surfaceContainerLow = KeraniSurfaceDark,
    surfaceContainer = KeraniSurfaceDark,
    surfaceContainerHigh = KeraniSurfaceDark,
    surfaceContainerHighest = KeraniSurfaceDark,
    outline = KeraniOutlineDark,
    outlineVariant = KeraniOutlineVariantDark,
    error = KeraniErrorDark,
    onError = KeraniOnErrorDark,
    errorContainer = KeraniErrorContainerDark,
    onErrorContainer = KeraniOnErrorContainerDark,
)

/** Bentuk varian C "Kartu lembut": kartu radius 24, tombol alat/radio 20, ikon rekaman 16, sheet/pemutar 28. */
private val KeraniShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val LocalExtraColors = staticCompositionLocalOf { LightExtra }

object KeraniTheme {
    val extra: ExtraColors
        @Composable get() = LocalExtraColors.current
}

@Composable
fun KeraniAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    CompositionLocalProvider(LocalExtraColors provides if (darkTheme) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = KeraniShapes,
            content = content,
        )
    }
}
