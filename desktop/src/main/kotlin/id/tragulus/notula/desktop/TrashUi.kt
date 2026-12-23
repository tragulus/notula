package id.tragulus.notula.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import id.tragulus.notula.desktop.engine.Recording
import id.tragulus.notula.desktop.engine.Trash
import id.tragulus.notula.desktop.engine.TrashBin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Notula 0.3.4: isi Sampah: kembalikan, hapus permanen, atau kosongkan. */
@Composable
internal fun TrashWindow(onRestored: (Recording) -> Unit, onClose: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<TrashBin.Item>?>(null) }
    var error by remember { mutableStateOf("") }
    /** Yang menunggu konfirmasi hapus permanen: satu rekaman, atau semuanya. */
    var forever by remember { mutableStateOf<List<TrashBin.Item>?>(null) }
    LaunchedEffect(tick) { items = withContext(Dispatchers.IO) { Trash.list() } }

    DialogWindow(onCloseRequest = onClose, title = tr("Sampah", "Trash"), state = rememberDialogState(size = DpSize(560.dp, 600.dp))) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Sampah", "Trash"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    val all = items.orEmpty()
                    if (all.isNotEmpty()) TextButton(onClick = { forever = all }) { Text(tr("Kosongkan", "Empty"), color = MaterialTheme.colorScheme.error) }
                }
                Text(
                    tr("Rekaman di sini dihapus permanen setelah 30 hari.", "Recordings here are deleted for good after 30 days."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (error.isNotBlank()) Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                val list = items
                if (list != null && list.isEmpty()) {
                    Text(tr("Sampah kosong.", "Trash is empty."), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(list.orEmpty(), key = { it.dir.name }) { item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val left = item.daysLeft(System.currentTimeMillis())
                                Text(
                                    (item.rec?.let { formatDuration(it.doc.meta.durationMs) + " · " } ?: "") + tr("$left hari lagi", "$left days left"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(enabled = item.rec != null, onClick = {
                                runCatching { Trash.restore(item) }
                                    .onSuccess { error = ""; onRestored(it) }
                                    .onFailure { e -> error = tr("Gagal mengembalikan: ${e.message}", "Couldn't restore: ${e.message}") }
                                tick++
                            }) { Text(tr("Kembalikan", "Restore")) }
                            TextButton(onClick = { forever = listOf(item) }) { Text(tr("Hapus", "Delete"), color = MaterialTheme.colorScheme.error) }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text(tr("Tutup", "Close")) }
                }
            }
            forever?.let { targets ->
                AlertDialog(
                    onDismissRequest = { forever = null },
                    title = { Text(tr("Hapus permanen?", "Delete for good?")) },
                    text = {
                        Text(
                            if (targets.size == 1) tr("\"${targets[0].title}\" tidak bisa dikembalikan lagi.", "\"${targets[0].title}\" can't be restored after this.")
                            else tr("${targets.size} rekaman tidak bisa dikembalikan lagi.", "${targets.size} recordings can't be restored after this."),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { forever = null; targets.forEach { Trash.deleteForever(it) }; tick++ }) {
                            Text(tr("Hapus permanen", "Delete for good"), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = { TextButton(onClick = { forever = null }) { Text(tr("Batal", "Cancel")) } },
                )
            }
        }
    }
}
