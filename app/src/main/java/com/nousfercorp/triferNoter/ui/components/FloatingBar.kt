package com.nousfercorp.triferNoter.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.unit.sp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.ui.theme.TriferTheme

/**
 * Bilah bawah melayang varian C "Kartu lembut": pill rekam merah lebar (label
 * putih rata kiri, lingkaran mikrofon tembus putih di kanan; tombol impor tetap
 * ada sebagai lingkaran tembus putih di kiri supaya fungsinya tidak hilang).
 * Seluruh pill bisa diketuk untuk merekam. [top] (pemutar Detail) tampil di
 * atasnya sebagai kartu tinta membulat 28 dan [nav] di bawahnya. Bagian
 * belakang bilah ditutup warna latar supaya isi daftar tidak tembus di sela
 * kapsul. Dengan [showRecord] false hanya [top] yang tampil.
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
    val extra = TriferTheme.extra
    Column(
        modifier.fillMaxWidth()
            .drawBehind {
                val fade = 20.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background), startY = 0f, endY = fade))
                drawRect(background, topLeft = Offset(0f, fade), size = Size(size.width, (size.height - fade).coerceAtLeast(0f)))
            }
            .navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (top != null) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = extra.player,
                contentColor = extra.onPlayer,
                shadowElevation = 12.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 15.dp, vertical = 13.dp), content = top)
            }
        }
        if (showRecord) {
            Surface(
                shape = RoundedCornerShape(50),
                color = extra.recording,
                contentColor = extra.onRecording,
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = stringResource(R.string.home_record), onClick = onRecord),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = if (onImport != null) 8.dp else 20.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onImport != null) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f))
                                .clickable(onClickLabel = stringResource(R.string.import_action), onClick = onImport),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_tambah), contentDescription = stringResource(R.string.import_action), tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        hint,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                        color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    WaveButton(isRecording)
                }
            }
        }
        nav?.invoke()
    }
}

/** Lingkaran tembus putih bergelombang suara di ujung pill rekam; berdenyut saat sedang merekam. */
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
        Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) {
        val ink = Color.White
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

/** Kapsul navigasi bawah varian C: kartu putih membulat 28 berbayang, item terpilih berlatar abu hangat. */
@Composable
fun NavCapsule(items: List<NavItem>, selected: Int, side: NavItem) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
            modifier = Modifier.weight(1f),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEachIndexed { i, item ->
                    val sel = i == selected
                    val tint = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                            .background(if (sel) MaterialTheme.colorScheme.background else Color.Transparent)
                            .selectable(selected = sel, role = Role.Tab, onClick = item.onClick)
                            .heightIn(min = 50.dp).padding(horizontal = 4.dp, vertical = 6.dp),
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
        CircleButton(side.icon, side.label, side.onClick, size = 64.dp)
    }
}

/** Tombol bulat melayang varian C: putih berbayang halus (menu, cari, kembali, Pengaturan). */
@Composable
fun CircleButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, size: Dp = 52.dp, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
        modifier = Modifier.size(size).clip(CircleShape).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

/** Logo Notula dalam lingkaran (tengah bilah atas, kepala laci). Beranimasi kecil saat [animating]. */
@Composable
fun LogoCircle(size: Dp = 52.dp, animating: Boolean = false) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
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

/**
 * Bilah atas varian C: menu di kiri, wordmark "Kerani." (titik merah) di tengah,
 * tombol di kanan. Saat [busy] titik merahnya berdenyut.
 */
@Composable
fun FloatingTopBar(onMenu: () -> Unit, @DrawableRes rightIcon: Int, rightLabel: String, onRight: () -> Unit, modifier: Modifier = Modifier, busy: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onMenu) {
            Icon(painterResource(R.drawable.ic_menu), contentDescription = stringResource(R.string.drawer_open), tint = MaterialTheme.colorScheme.onBackground)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val dotAlpha = if (busy) {
                rememberInfiniteTransition(label = "busy").animateFloat(
                    initialValue = 1f, targetValue = 0.3f,
                    animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "busyAlpha",
                ).value
            } else 1f
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    append(stringResource(R.string.app_name))
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = TriferTheme.extra.recording.copy(alpha = dotAlpha)))
                    append(".")
                    pop()
                },
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        IconButton(onClick = onRight) {
            Icon(painterResource(rightIcon), contentDescription = rightLabel, tint = MaterialTheme.colorScheme.onBackground)
        }
    }
}
