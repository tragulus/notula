package com.nousfercorp.triferNoter.sync

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nousfercorp.triferNoter.R
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Notula 0.3.0: bagian "Sinkron dengan komputer" di Pengaturan. */
@Composable
fun PhoneSyncSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { PhoneSync.refresh(context) }
    val st by PhoneSync.state.collectAsState()
    var paste by remember { mutableStateOf(false) }
    var confirmUnpair by remember { mutableStateOf(false) }
    val scanPrompt = stringResource(R.string.sync_scan_prompt)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { r ->
        r.contents?.let { text -> scope.launch { PhoneSync.pair(context, text) } }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.sync_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (st.paired) {
            Text(stringResource(R.string.sync_paired_with, st.deskName), style = MaterialTheme.typography.bodyLarge)
            if (st.lastSync > 0) {
                Text(
                    stringResource(R.string.sync_last, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(st.lastSync))),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (st.running) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(st.progress, style = MaterialTheme.typography.bodySmall)
        } else if (st.message.isNotBlank()) {
            Text(
                st.message, style = MaterialTheme.typography.bodySmall,
                color = if (st.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (st.paired) {
                Button(onClick = { scope.launch { PhoneSync.syncNow(context) } }, enabled = !st.running, shape = RoundedCornerShape(50)) {
                    Text(stringResource(R.string.sync_now))
                }
            }
            OutlinedButton(
                enabled = !st.running,
                shape = RoundedCornerShape(50),
                onClick = {
                    scanner.launch(
                        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(scanPrompt)
                            .setBeepEnabled(false).setOrientationLocked(false),
                    )
                },
            ) { Text(stringResource(if (st.paired) R.string.sync_rescan else R.string.sync_scan)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { paste = true }, enabled = !st.running) { Text(stringResource(R.string.sync_paste)) }
            if (st.paired) TextButton(onClick = { confirmUnpair = true }, enabled = !st.running) { Text(stringResource(R.string.sync_unpair)) }
        }
    }

    if (paste) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paste = false },
            title = { Text(stringResource(R.string.sync_paste)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sync_paste_hint), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    paste = false
                    scope.launch { PhoneSync.pair(context, text) }
                }) { Text(stringResource(R.string.sync_pair)) }
            },
            dismissButton = { TextButton(onClick = { paste = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text(stringResource(R.string.sync_unpair)) },
            text = { Text(stringResource(R.string.sync_unpair_body, st.deskName)) },
            confirmButton = { TextButton(onClick = { confirmUnpair = false; PhoneSync.unpair(context) }) { Text(stringResource(R.string.sync_unpair)) } },
            dismissButton = { TextButton(onClick = { confirmUnpair = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

/**
 * Notula 0.3.0: di layar rekaman, minta komputer yang dipasangkan menjalankan Rapikan atau Catatan rapat.
 * Notula 0.3.2: Rapikan bisa dipilih di HP atau di komputer. Sebelumnya tombol Rapikan di kartu ini selalu mengirim ke
 * komputer, sehingga saat HP terpasang Rapikan di HP tidak terlihat sebagai pilihan. [onRefineHere] null = Rapikan di
 * HP belum bisa (alasannya di [refineHereHint]).
 */
@Composable
fun ComputerProcessCard(
    recordingId: Long,
    hasAudio: Boolean,
    hasTranscript: Boolean,
    onRefineHere: (() -> Unit)? = null,
    refineHereHint: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by PhoneSync.state.collectAsState()
    LaunchedEffect(Unit) { PhoneSync.refresh(context) }
    if (!st.paired) return
    var reply by remember { mutableStateOf("") }
    val remote = remember(st.lastSync, st.running) { PhoneSync.remoteJob(context, recordingId) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sync_process_title_choice), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.sync_process_body_choice, st.deskName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.sync_process_refine), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = onRefineHere != null && hasAudio, shape = RoundedCornerShape(50),
                    onClick = { onRefineHere?.invoke() },
                ) { Text(stringResource(R.string.sync_process_on_phone)) }
                OutlinedButton(
                    enabled = !st.running && hasAudio, shape = RoundedCornerShape(50),
                    onClick = { scope.launch { reply = PhoneSync.requestJob(context, recordingId, "rapikan") } },
                ) { Text(stringResource(R.string.sync_process_on_desk, st.deskName), maxLines = 1) }
            }
            if (onRefineHere == null && hasAudio && !refineHereHint.isNullOrBlank()) {
                Text(refineHereHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(R.string.sync_process_notes), style = MaterialTheme.typography.labelLarge)
            OutlinedButton(
                enabled = !st.running && (hasTranscript || hasAudio), shape = RoundedCornerShape(50),
                onClick = { scope.launch { reply = PhoneSync.requestJob(context, recordingId, "catatan") } },
            ) { Text(stringResource(R.string.sync_process_on_desk, st.deskName), maxLines = 1) }
            if (st.running) Text(st.progress, style = MaterialTheme.typography.bodySmall)
            else (remote?.let { stringResource(R.string.sync_process_state, it) } ?: reply.takeIf { it.isNotBlank() })?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
