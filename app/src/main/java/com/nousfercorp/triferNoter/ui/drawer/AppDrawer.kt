package com.nousfercorp.triferNoter.ui.drawer

import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.importer.JobState
import com.nousfercorp.triferNoter.ui.home.groupByDate
import com.nousfercorp.triferNoter.ui.theme.TriferTheme
import com.nousfercorp.triferNoter.util.formatDurationShort

/**
 * Notula 0.2.17: laci samping ala Claude Duet (sama dengan bilah samping Notula Mac): cari, Semua berkas, rekaman
 * yang sedang berjalan, daftar rekaman per tanggal, dan baris bawah dengan logo, jumlah rekaman, serta Pengaturan.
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
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        modifier = Modifier.width(300.dp),
    ) {
        Column(Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))) {
                    Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(10.dp))
                Text("Notula", style = MaterialTheme.typography.titleMedium)
            }
            // Kotak cari: membuka layar Cari.
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).height(40.dp).clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onSearch).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_cari), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_search_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (isRecording) {
                DrawerRow(
                    selected = false, label = stringResource(R.string.home_recording_now), onClick = onRecording,
                    icon = { Box(Modifier.size(10.dp).clip(CircleShape).background(TriferTheme.extra.recording)) },
                )
            }
            DrawerRow(
                selected = allSelected, label = stringResource(R.string.home_all_files), onClick = onAll,
                icon = { Icon(painterResource(R.drawable.ic_catatan), contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
            val groups = groupByDate(recordings, System.currentTimeMillis())
            LazyColumn(Modifier.weight(1f).padding(top = 4.dp)) {
                if (recordings.isEmpty()) item {
                    Text(stringResource(R.string.drawer_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(10.dp))
                }
                for (g in groups) {
                    item(key = "h-${g.labelText}") {
                        Text(
                            g.labelRes?.let { stringResource(it) } ?: g.labelText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp),
                        )
                    }
                    items(g.items, key = { it.id }) { r ->
                        val job = jobs[r.id]
                        DrawerRow(
                            selected = r.id == currentId,
                            label = r.title,
                            onClick = { onOpen(r.id) },
                            icon = { Icon(painterResource(R.drawable.ic_putar), contentDescription = null, tint = recColor(r.id), modifier = Modifier.size(16.dp)) },
                            trailing = job?.let { "${(it.fraction * 100).toInt()}%" },
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.home_summary, recordings.size, formatDurationShort(recordings.sumOf { it.durationMs })),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                IconButton(onClick = onSettings) {
                    Icon(painterResource(R.drawable.ic_pengaturan), contentDescription = stringResource(R.string.nav_me), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun DrawerRow(selected: Boolean, label: String, onClick: () -> Unit, icon: @Composable () -> Unit, trailing: String? = null) {
    Row(
        Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Warna aksen tiap rekaman (palet yang sama dengan Notula Mac). */
private val palette = listOf(
    Color(0xFF5B9BE0), Color(0xFF4FB38A), Color(0xFFE0A84F), Color(0xFFB07CD8), Color(0xFFE07A6B), Color(0xFF6BB7C9),
)

fun recColor(id: Long): Color = palette[Math.floorMod(id, palette.size.toLong()).toInt()]
