package com.nousfercorp.triferNoter.ui.trash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.RecordingRepository
import com.nousfercorp.triferNoter.data.TrashRules
import com.nousfercorp.triferNoter.data.db.TrashedRecording
import com.nousfercorp.triferNoter.util.formatDurationShort
import kotlinx.coroutines.launch

/** Notula 0.3.4: isi Sampah: kembalikan, hapus permanen, atau kosongkan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(repo: RecordingRepository, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val flow = remember(repo) { repo.observeTrash() }
    val items by flow.collectAsState(initial = emptyList())
    // Yang menunggu konfirmasi hapus permanen: satu rekaman, atau semuanya.
    var forever by remember { mutableStateOf<List<TrashedRecording>>(emptyList()) }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = com.nousfercorp.triferNoter.ui.components.plainTopBarColors(),
                title = { Text(stringResource(R.string.trash_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_kembali), contentDescription = stringResource(R.string.detail_back))
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        TextButton(onClick = { forever = items }) {
                            Text(stringResource(R.string.trash_empty_all), color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    stringResource(if (items.isEmpty()) R.string.trash_none else R.string.trash_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(items, key = { it.recording.id }) { t ->
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                Column(Modifier.padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 6.dp)) {
                    Text(t.recording.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            formatDurationShort(t.recording.durationMs) + " · " +
                                stringResource(R.string.trash_days_left, TrashRules.daysLeft(t.deletedAt, System.currentTimeMillis())),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { scope.launch { repo.restore(t.recording.id) } }) { Text(stringResource(R.string.trash_restore)) }
                        TextButton(onClick = { forever = listOf(t) }) {
                            Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                }
            }
        }
    }

    if (forever.isNotEmpty()) {
        val targets = forever
        AlertDialog(
            onDismissRequest = { forever = emptyList() },
            title = { Text(stringResource(R.string.trash_forever_title)) },
            text = {
                Text(
                    if (targets.size == 1) stringResource(R.string.trash_forever_one, targets[0].recording.title)
                    else stringResource(R.string.trash_forever_many, targets.size),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    forever = emptyList()
                    scope.launch { targets.forEach { repo.deleteForever(it.recording) } }
                }) { Text(stringResource(R.string.trash_forever), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { forever = emptyList() }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
