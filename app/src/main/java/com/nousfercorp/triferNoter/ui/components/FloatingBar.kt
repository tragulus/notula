package com.nousfercorp.triferNoter.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.ui.theme.TriferTheme

/**
 * Bilah bawah melayang gaya Claude Duet: satu kapsul rekam (+ untuk impor, keterangan, tombol gelombang). Seluruh
 * kapsul bisa diketuk untuk merekam. [top] (mis. pemutar) tampil di atas baris itu dan [nav] di bawahnya. Bagian
 * belakang bilah ditutup warna latar supaya isi daftar tidak tembus di sela kapsul. Dengan [showRecord] false hanya
 * [top] yang tampil.
 */
@Composable
fun FloatingBar(
    isRecording: Boolean,
    onImport: (() -> Unit)?,
    onRecord: () -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    showRecord: Boolean = true,
    top: (@Composable ColumnScope.() -> Unit)? = null,
    nav: (@Composable () -> Unit)? = null,
) {
    val background = MaterialTheme.colorScheme.background
    Column(
        modifier.fillMaxWidth()
            .drawBehind {
                val fade = 20.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background), startY = 0f, endY = fade))
                drawRect(background, topLeft = Offset(0f, fade), size = Size(size.width, (size.height - fade).coerceAtLeast(0f)))
            }
            .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (top != null) {
            Capsule { Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), content = top) }
        }
        if (showRecord) {
            Capsule(Modifier.clip(RoundedCornerShape(32.dp)).clickable(onClickLabel = stringResource(R.string.home_record), onClick = onRecord)) {
                Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onImport != null) {
                        IconButton(onClick = onImport) {
                            Icon(painterResource(R.drawable.ic_tambah), contentDescription = stringResource(R.string.import_action), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Text(
                        hint,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = if (onImport != null) 6.dp else 14.dp),
                    )
                    WaveButton(isRecording)
                }
            }
        }
        nav?.invoke()
    }
}

@Composable
private fun Capsule(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
        content = content,
    )
}

/** Lingkaran bergelombang suara di ujung kapsul rekam: merah dan berdenyut saat sedang merekam. */
@Composable
private fun WaveButton(isRecording: Boolean) {
    val extra = TriferTheme.extra
    val alpha = if (isRecording) {
        rememberInfiniteTransition(label = "pulse").animateFloat(
            initialValue = 1f, targetValue = 0.4f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulseAlpha",
        ).value
    } else 1f
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (isRecording) extra.recording else MaterialTheme.colorScheme.onBackground),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (isRecording) extra.onRecording else MaterialTheme.colorScheme.background
        Canvas(Modifier.size(22.dp).alpha(alpha)) {
            val hs = listOf(0.3f, 0.65f, 1f, 0.65f, 0.3f)
            val step = size.width / hs.size
            hs.forEachIndexed { i, h ->
                val x = step * i + step / 2
                val len = size.height * h
                drawLine(ink, Offset(x, (size.height - len) / 2), Offset(x, (size.height + len) / 2), strokeWidth = step * 0.4f, cap = StrokeCap.Round)
            }
        }
    }
}

/** Satu tombol kapsul navigasi bawah. */
data class NavItem(@DrawableRes val icon: Int, val label: String, val dot: Boolean = false, val onClick: () -> Unit)

/** Kapsul navigasi bawah ala Claude Duet: ikon berlabel (yang terpilih berlatar) dan satu tombol bulat di kanan. */
@Composable
fun NavCapsule(items: List<NavItem>, selected: Int, side: NavItem) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f),
        ) {
            Row(Modifier.fillMaxWidth().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEachIndexed { i, item ->
                    val sel = i == selected
                    val tint = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(27.dp))
                            .background(if (sel) MaterialTheme.colorScheme.outlineVariant else Color.Transparent)
                            .selectable(selected = sel, role = Role.Tab, onClick = item.onClick)
                            .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box {
                            Icon(painterResource(item.icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                            if (item.dot) Box(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-2).dp).size(8.dp).clip(CircleShape).background(TriferTheme.extra.recording))
                        }
                        Text(item.label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        CircleButton(side.icon, side.label, side.onClick, size = 58.dp)
    }
}

/** Tombol bulat melayang (menu, cari, kembali, Pengaturan). */
@Composable
fun CircleButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, size: Dp = 52.dp, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(size).clip(CircleShape).clickable(onClick = onClick)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

/** Logo Notula dalam lingkaran (tengah bilah atas, kepala laci). Beranimasi kecil saat [animating]. */
@Composable
fun LogoCircle(size: Dp = 52.dp, animating: Boolean = false) {
    Box(Modifier.size(size).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
        LogoMark(size * 0.6f, animating)
    }
}

/**
 * Notula 0.2.18: logo "titik dan baris" digambar langsung agar bisa beranimasi saat memuat atau memproses: titik
 * merah berdenyut pelan dan tiga baris muncul berurutan, sekitar 1,2 detik, berulang. Diam bila animasi sistem
 * dimatikan (Opsi pengembang atau setelan aksesibilitas hapus animasi).
 */
@Composable
fun LogoMark(size: Dp, animating: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val motionOff = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    val t = if (animating && !motionOff) {
        rememberInfiniteTransition(label = "logo").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "t",
        ).value
    } else -1f
    Canvas(modifier.size(size)) {
        // Koordinat logo asli 108×108; bagian yang terlihat 33..76, jadi diperbesar agar mengisi kotak.
        val s = this.size.width / 46f
        fun x(v: Float) = (v - 31f) * s
        val red = Color(0xFFE5484D)
        val ink = Color(0xFF111111)
        val pulse = if (t < 0f) 0f else sin(t * PI).toFloat()
        drawCircle(red.copy(alpha = 1f - 0.25f * pulse), radius = 6.4f * s * (1f + 0.22f * pulse), center = Offset(x(39.6f), x(42.8f)))
        val bars = listOf(Triple(50.8f, 39.6f, 74.8f), Triple(33.2f, 54f, 74.8f), Triple(33.2f, 66.8f, 62f))
        bars.forEachIndexed { i, (l, top, r) ->
            val p = if (t < 0f) 1f else ((t - i * 0.18f) / 0.4f).coerceIn(0f, 1f)
            val w = 6.4f + (r - l - 6.4f) * p
            drawRoundRect(ink, topLeft = Offset(x(l), x(top)), size = Size(w * s, 6.4f * s), cornerRadius = CornerRadius(3.2f * s))
        }
    }
}

/** Bilah atas melayang: menu di kiri, logo di tengah, tombol bulat di kanan. */
@Composable
fun FloatingTopBar(onMenu: () -> Unit, @DrawableRes rightIcon: Int, rightLabel: String, onRight: () -> Unit, modifier: Modifier = Modifier, busy: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircleButton(R.drawable.ic_menu, stringResource(R.string.drawer_open), onMenu)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LogoCircle(56.dp, animating = busy) }
        CircleButton(rightIcon, rightLabel, onRight)
    }
}
