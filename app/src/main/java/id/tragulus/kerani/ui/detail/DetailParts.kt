package id.tragulus.kerani.ui.detail

import id.tragulus.kerani.ui.theme.KeraniTheme
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.Role
import id.tragulus.kerani.R
import id.tragulus.kerani.ui.components.AppProgress
import id.tragulus.kerani.asr.ModelState
import id.tragulus.kerani.data.db.ActionItem
import id.tragulus.kerani.data.db.FieldKind
import id.tragulus.kerani.data.db.FieldNote
import id.tragulus.kerani.data.db.MeetingNote
import id.tragulus.kerani.export.ExportFormat
import id.tragulus.kerani.export.PdfWriter
import id.tragulus.kerani.export.locationText
import id.tragulus.kerani.ui.components.AppCard
import id.tragulus.kerani.ui.components.SectionTitle
import id.tragulus.kerani.util.formatClock
import id.tragulus.kerani.util.formatDurationShort
import id.tragulus.kerani.speakers.SpeakerRow
import id.tragulus.kerani.ui.drawer.recColor
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Baris catatan lapangan di linimasa transkrip: ikon, menit, isi, dan foto kecil. */
@Composable
fun FieldNoteRow(note: FieldNote, onSeek: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val kind = runCatching { FieldKind.valueOf(note.kind) }.getOrNull()
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 15.dp, end = 4.dp, top = 13.dp, bottom = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            formatClock(note.timeMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp).clickable(onClick = onSeek).padding(top = 3.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    painterResource(
                        when (kind) {
                            FieldKind.FOTO -> R.drawable.ic_foto
                            FieldKind.LOKASI -> R.drawable.ic_lokasi
                            else -> R.drawable.ic_catatan
                        },
                    ),
                    contentDescription = null,
                    tint = KeraniTheme.extra.recording,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    stringResource(
                        when (kind) {
                            FieldKind.FOTO -> R.string.record_tool_photo
                            FieldKind.LOKASI -> R.string.record_tool_location
                            else -> R.string.record_tool_note
                        },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (kind) {
                FieldKind.FOTO -> note.photoPath?.let { path ->
                    val bmp by produceState<android.graphics.Bitmap?>(null, path) {
                        value = withContext(Dispatchers.IO) { PdfWriter.decode(File(path), 720) }
                    }
                    bmp?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(16.dp)),
                        )
                    }
                }
                FieldKind.LOKASI -> Text(
                    note.locationText() + if (note.text.isNotBlank()) " (${note.text})" else "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable {
                        val lat = note.latitude ?: return@clickable
                        val lon = note.longitude ?: return@clickable
                        val geo = String.format(Locale.US, "geo:%f,%f?q=%f,%f", lat, lon, lat, lon)
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(geo))) }
                    },
                )
                else -> {}
            }
            if (kind != FieldKind.LOKASI && note.text.isNotBlank()) {
                Text(note.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(
                painterResource(R.drawable.ic_hapus),
                contentDescription = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    }
}

/** Alat di tab Transkrip yang membuka kartu sendiri. */
enum class DetailTool { REFINE, SPEAKERS, COMPUTER }

/** Satu baris alat yang bisa digeser: Rapikan, Komputer (bila dipasangkan), Pembicara, lalu alat lapangan. */
@Composable
fun DetailToolRow(
    open: DetailTool?,
    onOpen: (DetailTool) -> Unit,
    refine: Boolean,
    speakers: Boolean,
    computer: Boolean,
    onPhoto: () -> Unit,
    onLocation: () -> Unit,
    onNote: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (refine) ToolChip(R.drawable.ic_proses, stringResource(R.string.sync_process_refine), open == DetailTool.REFINE) { onOpen(DetailTool.REFINE) }
        if (computer) ToolChip(R.drawable.ic_kirim_ke_ai, stringResource(R.string.detail_tool_computer), open == DetailTool.COMPUTER) { onOpen(DetailTool.COMPUTER) }
        if (speakers) ToolChip(R.drawable.ic_rekam, stringResource(R.string.speakers_title), open == DetailTool.SPEAKERS) { onOpen(DetailTool.SPEAKERS) }
        ToolChip(R.drawable.ic_foto, stringResource(R.string.record_tool_photo), onClick = onPhoto)
        ToolChip(R.drawable.ic_lokasi, stringResource(R.string.record_tool_location), onClick = onLocation)
        ToolChip(R.drawable.ic_catatan, stringResource(R.string.record_tool_note), onClick = onNote)
    }
}

/** Chip alat varian C: putih berbayang halus; tinta saat [selected] (kartunya sedang terbuka). */
@Composable
fun ToolChip(icon: Int, label: String, selected: Boolean = false, onClick: () -> Unit) {
    val ink = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(17.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, softWrap = false)
        }
    }
}

/** Kartu "Kenali pembicara": unduh model sekali, lalu proses di latar. */
@Composable
fun SpeakerCard(
    state: ModelState,
    hasLabels: Boolean,
    canRun: Boolean,
    onDownload: () -> Unit,
    onRun: () -> Unit,
    rows: List<SpeakerRow> = emptyList(),
    label: (Int) -> String = { "" },
    playing: Int? = null,
    canListen: Boolean = false,
    onListen: (SpeakerRow) -> Unit = {},
    onRename: (Int) -> Unit = {},
    onMerge: (Set<Int>) -> Unit = {},
    merged: String? = null,
    onUndo: () -> Unit = {},
) {
    var picked by remember(rows.map { it.speaker }.toSet()) { mutableStateOf(emptySet<Int>()) }
    AppCard() {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.speakers_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(if (hasLabels) R.string.speakers_body_done else R.string.speakers_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (rows.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.forEach { r ->
                    SpeakerPickRow(
                        name = label(r.speaker),
                        row = r,
                        picked = r.speaker in picked,
                        playing = playing == r.speaker,
                        canListen = canListen,
                        onPick = { picked = if (r.speaker in picked) picked - r.speaker else picked + r.speaker },
                        onRename = { onRename(r.speaker) },
                        onListen = { onListen(r) },
                    )
                }
            }
            if (merged != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.speakers_merged, merged), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onUndo, enabled = canRun) { Text(stringResource(R.string.action_undo)) }
            }
            if (picked.size >= 2) Button(onClick = { onMerge(picked) }, enabled = canRun, shape = RoundedCornerShape(50), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.speakers_merge, picked.size))
            }
            when (state) {
                is ModelState.Ready -> if (hasLabels) OutlinedButton(onClick = onRun, enabled = canRun, shape = RoundedCornerShape(50)) {
                    Text(stringResource(R.string.speakers_rerun))
                } else Button(onClick = onRun, enabled = canRun, shape = RoundedCornerShape(50)) {
                    Text(stringResource(R.string.speakers_run))
                }
                is ModelState.Downloading -> {
                    Text(
                        stringResource(R.string.refine_model_downloading, (state.fraction * 100).toInt()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    AppProgress(state.fraction)
                }
                is ModelState.Failed -> {
                    Text(stringResource(R.string.model_failed, state.message), color = MaterialTheme.colorScheme.error)
                    Button(onClick = onDownload, shape = RoundedCornerShape(50)) { Text(stringResource(R.string.model_retry)) }
                }
                else -> Button(onClick = onDownload, shape = RoundedCornerShape(50)) {
                    Text(stringResource(R.string.speakers_download))
                }
            }
        }
    }
}

@Composable
private fun SpeakerPickRow(
    name: String,
    row: SpeakerRow,
    picked: Boolean,
    playing: Boolean,
    canListen: Boolean,
    onPick: () -> Unit,
    onRename: () -> Unit,
    onListen: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (picked) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = picked,
            onCheckedChange = { onPick() },
            modifier = Modifier.semantics { contentDescription = name },
        )
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onRename),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.size(10.dp).clip(CircleShape).background(recColor(row.speaker.toLong())))
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(formatDurationShort(row.talkMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        IconButton(onClick = onListen, enabled = canListen) {
            Icon(
                painterResource(if (playing) R.drawable.ic_jeda else R.drawable.ic_putar),
                contentDescription = stringResource(if (playing) R.string.speakers_sample_stop else R.string.speakers_sample, name),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Ganti nama pembicara; opsional simpan sidik suaranya sebagai profil. */
@Composable
fun SpeakerDialog(current: String, onDismiss: () -> Unit, onSave: (String, Boolean) -> Unit) {
    var name by remember(current) { mutableStateOf(current) }
    var save by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.speaker_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { save = !save }) {
                    Checkbox(checked = save, onCheckedChange = { save = it })
                    Text(stringResource(R.string.speaker_save_profile), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, save) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Pilih format ekspor. */
@Composable
fun ExportDialog(hasPhotos: Boolean, hasAudio: Boolean, busy: Boolean, onDismiss: () -> Unit, onExport: (ExportFormat, Boolean) -> Unit) {
    var format by remember { mutableStateOf(ExportFormat.DOCX) }
    var transcript by remember { mutableStateOf(true) }
    val options = buildList {
        add(ExportFormat.DOCX to R.string.export_docx)
        add(ExportFormat.PDF to R.string.export_pdf)
        if (hasAudio) add(ExportFormat.AUDIO to R.string.export_audio)
        add(ExportFormat.AI_MD to R.string.export_ai_md)
        if (hasPhotos) add(ExportFormat.AI_ZIP to R.string.export_ai_zip)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { (f, label) ->
                    val isSelected = format == f
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.surface,
                            )
                            .border(
                                if (isSelected) 1.5.dp else 1.dp,
                                if (isSelected) MaterialTheme.colorScheme.onBackground
                                else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(20.dp),
                            )
                            .clickable { format = f }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        RadioButton(selected = isSelected, onClick = { format = f })
                        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (format == ExportFormat.DOCX || format == ExportFormat.PDF) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { transcript = !transcript }.padding(top = 4.dp),
                    ) {
                        Checkbox(checked = transcript, onCheckedChange = { transcript = it })
                        Text(stringResource(R.string.export_with_transcript), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { onExport(format, transcript) }) { Text(stringResource(R.string.export_share)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Tab Catatan: formulir notulen (tempat, peserta, pembahasan, keputusan, tindak lanjut, hal terbuka). */
@Composable
fun MeetingNotesForm(
    recordingId: Long,
    note: MeetingNote?,
    actions: List<ActionItem>,
    onSave: (MeetingNote, List<ActionItem>) -> Unit,
) {
    var place by remember(note) { mutableStateOf(note?.place.orEmpty()) }
    var participants by remember(note) { mutableStateOf(note?.participants.orEmpty()) }
    var discussion by remember(note) { mutableStateOf(note?.discussion.orEmpty()) }
    var decisions by remember(note) { mutableStateOf(note?.decisions.orEmpty()) }
    var openIssues by remember(note) { mutableStateOf(note?.openIssues.orEmpty()) }
    val items = remember { mutableStateListOf<ActionItem>() }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(actions) {
        if (!loaded || items.isEmpty()) {
            items.clear()
            items.addAll(actions)
            loaded = true
        }
    }
    var dirty by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.notes_title))
        @Composable
        fun field(label: Int, value: String, lines: Int, onChange: (String) -> Unit) {
            OutlinedTextField(
                value = value,
                onValueChange = { onChange(it); dirty = true },
                label = { Text(stringResource(label)) },
                minLines = lines,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        field(R.string.notes_place, place, 1) { place = it }
        field(R.string.notes_participants, participants, 1) { participants = it }
        field(R.string.notes_discussion, discussion, 3) { discussion = it }
        field(R.string.notes_decisions, decisions, 2) { decisions = it }

        Text(
            stringResource(R.string.notes_actions),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 6.dp),
        )
        items.forEachIndexed { i, a ->
            AppCard() {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}.", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { items.removeAt(i); dirty = true }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                painterResource(R.drawable.ic_hapus),
                                contentDescription = stringResource(R.string.action_delete),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = a.task, onValueChange = { items[i] = a.copy(task = it); dirty = true },
                        label = { Text(stringResource(R.string.notes_action_task)) }, modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = a.owner, onValueChange = { items[i] = a.copy(owner = it); dirty = true },
                            label = { Text(stringResource(R.string.notes_action_owner)) }, singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = a.due, onValueChange = { items[i] = a.copy(due = it); dirty = true },
                            label = { Text(stringResource(R.string.notes_action_due)) }, singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        OutlinedButton(
            onClick = { items.add(ActionItem(recordingId = recordingId, task = "")); dirty = true },
            shape = RoundedCornerShape(50),
        ) { Text(stringResource(R.string.notes_action_add)) }

        field(R.string.notes_open, openIssues, 2) { openIssues = it }

        Button(
            onClick = {
                onSave(
                    MeetingNote(recordingId, place, participants, discussion, decisions, openIssues),
                    items.toList(),
                )
                dirty = false
            },
            enabled = dirty,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(if (dirty) R.string.notes_save else R.string.notes_saved)) }
    }
}
