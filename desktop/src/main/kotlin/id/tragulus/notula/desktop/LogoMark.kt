package id.tragulus.notula.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/**
 * Notula 0.2.18: logo "titik dan baris" yang digambar langsung, dengan animasi kecil saat memuat atau memproses:
 * titik merah berdenyut pelan dan tiga baris muncul berurutan, sekitar 1,2 detik, berulang. Tanpa animasi bila
 * "Kurangi gerakan" di Pengaturan Sistem macOS menyala.
 */
@Composable
fun LogoMark(size: Dp, animating: Boolean, modifier: Modifier = Modifier) {
    val t = if (animating && !ReduceMotion.on) {
        rememberInfiniteTransition(label = "logo").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "t",
        ).value
    } else -1f
    Canvas(modifier.size(size)) {
        // Koordinat logo asli 108×108; bagian yang terlihat 33..76, jadi diperbesar agar mengisi kotak.
        val s = this.size.width / 46f
        fun x(v: Float) = (v - 31f) * s
        fun y(v: Float) = (v - 31f) * s
        val red = Color(0xFFE5484D)
        val ink = Color(0xFF111111)
        // Titik: denyut skala 1 → 1,22 → 1 dan sedikit memudar di puncak.
        val pulse = if (t < 0f) 0f else kotlin.math.sin(t * Math.PI).toFloat()
        drawCircle(red.copy(alpha = 1f - 0.25f * pulse), radius = 6.4f * s * (1f + 0.22f * pulse), center = Offset(x(39.6f), y(42.8f)))
        // Baris: tumbuh dari kiri satu per satu.
        val bars = listOf(Triple(50.8f, 39.6f, 74.8f), Triple(33.2f, 54f, 74.8f), Triple(33.2f, 66.8f, 62f))
        bars.forEachIndexed { i, (l, top, r) ->
            val p = if (t < 0f) 1f else ((t - i * 0.18f) / 0.4f).coerceIn(0f, 1f)
            val w = 6.4f + (r - l - 6.4f) * p
            drawRoundRect(ink, topLeft = Offset(x(l), y(top)), size = Size(w * s, 6.4f * s), cornerRadius = CornerRadius(3.2f * s))
        }
    }
}

/** Setelan "Kurangi gerakan" macOS, dibaca sekali. */
object ReduceMotion {
    val on: Boolean by lazy {
        runCatching {
            val p = ProcessBuilder("defaults", "read", "com.apple.universalaccess", "reduceMotion").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            p.waitFor()
            out == "1"
        }.getOrDefault(false)
    }
}
