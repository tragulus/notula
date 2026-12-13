package com.nousfercorp.triferNoter.ui.jobs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.JobKind
import com.nousfercorp.triferNoter.ui.components.CircleButton

/**
 * Notula 0.2.18: layar Proses (ikon tengah kapsul navigasi bawah). Menampilkan semua proses yang sedang berjalan
 * (transkripsi, Rapikan, Kenali pembicara) dengan kemajuannya, tombol Batal yang menyimpan titik lanjut, dan tombol
 * Mode proses.
 */
@Composable
fun JobsScreen(
    recordings: List<Recording>,
    onBack: () -> Unit,
    onOpenRecording: (Long) -> Unit,
    onCancel: (Long, JobKind) -> Unit,
    onProcessMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val jobs by ImportController.progress.collectAsState()
    val titles = recordings.associate { it.id to it.title }
    Scaffold(modifier = modifier, containerColor = MaterialTheme.colorScheme.background) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = inner.calculateTopPadding(), bottom = inner.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "top") {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(R.drawable.ic_kembali, stringResource(R.string.detail_back), onBack)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(stringResource(R.string.jobs_title), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            stringResource(R.string.jobs_subtitle, jobs.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (jobs.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.jobs_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            } else {
                items(jobs.entries.toList(), key = { it.key }) { (id, job) ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onOpenRecording(id) }
                            .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            titles[id] ?: "#$id",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 10.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(
                                    when (job.kind) {
                                        JobKind.REFINE -> R.string.refine_progress
                                        JobKind.SPEAKERS -> R.string.speakers_progress
                                        else -> R.string.import_progress
                                    },
                                    (job.fraction * 100).toInt(),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onCancel(id, job.kind) }) { Text(stringResource(R.string.import_cancel)) }
                        }
                        LinearProgressIndicator(
                            progress = { job.fraction },
                            modifier = Modifier.fillMaxWidth().padding(end = 10.dp).height(4.dp),
                            color = MaterialTheme.colorScheme.onBackground,
                            trackColor = MaterialTheme.colorScheme.surface,
                        )
                    }
                }
                item(key = "mode") {
                    OutlinedButton(onClick = onProcessMode, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(stringResource(R.string.process_mode_button))
                    }
                    Text(
                        stringResource(R.string.process_mode_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}
