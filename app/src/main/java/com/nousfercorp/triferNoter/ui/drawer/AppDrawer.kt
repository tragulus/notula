package com.nousfercorp.triferNoter.ui.drawer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.importer.JobState
import com.nousfercorp.triferNoter.ui.components.CircleButton
import com.nousfercorp.triferNoter.ui.home.groupByDate
import com.nousfercorp.triferNoter.ui.theme.TriferTheme
import com.nousfercorp.triferNoter.util.formatDurationShort

/**
 * Notula 0.2.18: laci samping persis gaya Claude Duet Android: logo dan nama di atas dengan garis pemisah, kapsul
 * "Semua berkas" dengan keterangan, rekaman per tanggal sebagai anak bergaris sudut dengan ikon berwarna dan titik
 * merah bila sedang diproses, "+ Rekaman baru", dan tombol bulat Pengaturan di pojok kiri bawah.
 */
@Composable
fun AppDrawer(
    recordings: List<Recording>,
    jobs: Map<Long, JobState>,
    currentId: Long?,
    allSelected: Boolean,
    isRecording: Boolean,
    onAll: () -> Unit,
    onSearch: () -> Unit,
    onOpen: (Long) -> Unit,
    onRecording: () -> Unit,
    onSettings: () -> Unit,
    onNewRecording: () -> Unit = onRecording,
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.background,
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
        modifier = Modifier.width(310.dp),
    ) {
        Column(Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape)) {
                    Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(12.dp))
                Text("Notula", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onSearch) {
                    Icon(painterResource(R.drawable.ic_cari), contentDescription = stringResource(R.string.search_title), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(14.dp))
            // Kapsul utama "Semua berkas" dengan keterangan jumlah dan durasi.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(if (allSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp))
                    .clickable(onClick = onAll).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_catatan), contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.home_all_files), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.home_summary, recordings.size, formatDurationShort(recordings.sumOf { it.durationMs })),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                if (jobs.isNotEmpty()) Box(Modifier.size(9.dp).clip(CircleShape).background(TriferTheme.extra.recording))
            }
            val groups = groupByDate(recordings, System.currentTimeMillis())
            LazyColumn(Modifier.weight(1f).padding(top = 6.dp)) {
                if (isRecording) item(key = "rec") {
                    ChildRow(
                        title = stringResource(R.string.home_recording_now), subtitle = null, selected = false, last = false,
                        color = TriferTheme.extra.recording, dot = true, onClick = onRecording,
                    )
                }
                if (recordings.isEmpty()) item {
                    Text(stringResource(R.string.drawer_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 36.dp, top = 10.dp))
                }
                for (g in groups) {
                    item(key = "h-${g.labelText}") {
                        Text(
                            g.labelRes?.let { stringResource(it) } ?: g.labelText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp),
                        )
                    }
                    items(g.items, key = { it.id }) { r ->
                        val job = jobs[r.id]
                        ChildRow(
                            title = r.title,
                            subtitle = if (job != null) "${stringResource(R.string.drawer_running)} · ${(job.fraction * 100).toInt()}%" else formatDurationShort(r.durationMs),
                            selected = r.id == currentId,
                            last = r == g.items.last(),
                            color = recColor(r.id),
                            dot = job != null,
                            onClick = { onOpen(r.id) },
                        )
                    }
                }
                item(key = "new") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp).clip(RoundedCornerShape(22.dp))
                            .clickable(onClick = onNewRecording).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_tambah), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.drawer_new_recording), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleButton(R.drawable.ic_pengaturan, stringResource(R.string.nav_me), onSettings, size = 48.dp)
            }
        }
    }
}

/** Anak di bawah "Semua berkas": garis sudut (└), ikon berwarna, judul dan keterangan, titik merah bila diproses. */
@Composable
private fun ChildRow(title: String, subtitle: String?, selected: Boolean, last: Boolean, color: Color, dot: Boolean, onClick: () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().height(if (subtitle != null) 56.dp else 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(30.dp).fillMaxHeight()) {
            val x = 18.dp.toPx()
            val w = 1.5.dp.toPx()
            val mid = size.height / 2
            drawLine(line, Offset(x, 0f), Offset(x, if (last) mid else size.height), strokeWidth = w)
            drawLine(line, Offset(x, mid), Offset(size.width, mid), strokeWidth = w)
        }
        Row(
            Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp).clip(RoundedCornerShape(18.dp))
                .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .clickable(onClick = onClick).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_rekam), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (dot) Box(Modifier.size(8.dp).clip(CircleShape).background(TriferTheme.extra.recording))
        }
    }
}

/** Warna aksen tiap rekaman (palet yang sama dengan Notula Mac). */
private val palette = listOf(
    Color(0xFF5B9BE0), Color(0xFF4FB38A), Color(0xFFE0A84F), Color(0xFFB07CD8), Color(0xFFE07A6B), Color(0xFF6BB7C9),
)

fun recColor(id: Long): Color = palette[Math.floorMod(id, palette.size.toLong()).toInt()]
