package com.nousfercorp.triferNoter.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.ui.theme.TriferTheme

/**
 * Notula 0.2.18: bilah bawah melayang persis gaya Claude Duet Android: kapsul besar berisi tombol impor (+), keterangan,
 * ikon mikrofon, dan tombol bulat putih bergelombang suara untuk mulai merekam. [top] (mis. pemutar) tampil di dalam
 * kapsul di atas baris itu, dan [nav] (kapsul navigasi) di bawahnya.
 */
@Composable
fun FloatingBar(
    isRecording: Boolean,
    onImport: (() -> Unit)?,
    onRecord: () -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    top: (@Composable ColumnScope.() -> Unit)? = null,
    nav: (@Composable () -> Unit)? = null,
) {
    val extra = TriferTheme.extra
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f, targetValue = 0.4f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulseAlpha",
    )
    Column(modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(8.dp)) {
                if (top != null) {
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), content = top)
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onImport != null) {
                        IconButton(onClick = onImport) {
                            Icon(painterResource(R.drawable.ic_tambah), contentDescription = stringResource(R.string.import_action), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isRecording) extra.recording else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                    IconButton(onClick = onRecord) {
                        Icon(painterResource(R.drawable.ic_rekam), contentDescription = stringResource(R.string.home_record), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .background(if (isRecording) extra.recording else MaterialTheme.colorScheme.onBackground)
                            .clickable(onClick = onRecord),
                        contentAlignment = Alignment.Center,
                    ) {
                        val ink = if (isRecording) extra.onRecording else MaterialTheme.colorScheme.background
                        Canvas(Modifier.size(22.dp).alpha(if (isRecording) pulse else 1f)) {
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
            }
        }
        if (nav != null) {
            Spacer(Modifier.height(10.dp))
            nav()
        }
    }
}

/** Satu tombol kapsul navigasi bawah. */
data class NavItem(@DrawableRes val icon: Int, val label: String, val dot: Boolean = false, val onClick: () -> Unit)

/**
 * Kapsul navigasi bawah ala Claude Duet: tiga ikon (yang terpilih berbingkai kapsul) dan satu tombol bulat terpisah
 * di kanan.
 */
@Composable
fun NavCapsule(items: List<NavItem>, selected: Int, side: NavItem) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.weight(1f).height(64.dp)) {
            Row(Modifier.fillMaxSize().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEachIndexed { i, item ->
                    val sel = i == selected
                    Box(
                        Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(26.dp))
                            .then(if (sel) Modifier.background(MaterialTheme.colorScheme.surface).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(26.dp)) else Modifier)
                            .clickable(onClick = item.onClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(item.icon), contentDescription = item.label, tint = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                        if (item.dot) Box(Modifier.align(Alignment.Center).padding(start = 26.dp, bottom = 26.dp).size(8.dp).clip(CircleShape).background(TriferTheme.extra.recording))
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        CircleButton(side.icon, side.label, side.onClick, size = 64.dp)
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

/** Logo Notula dalam lingkaran (tengah bilah atas, kepala laci). */
@Composable
fun LogoCircle(size: Dp = 52.dp) {
    Box(Modifier.size(size).clip(CircleShape)) {
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.fillMaxSize())
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

/** Bilah atas melayang: menu di kiri, logo di tengah, tombol bulat di kanan. */
@Composable
fun FloatingTopBar(onMenu: () -> Unit, @DrawableRes rightIcon: Int, rightLabel: String, onRight: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircleButton(R.drawable.ic_menu, stringResource(R.string.drawer_open), onMenu)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LogoCircle(56.dp) }
        CircleButton(rightIcon, rightLabel, onRight)
    }
}
