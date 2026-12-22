package com.nousfercorp.triferNoter.ui.detail

import android.os.SystemClock
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import com.nousfercorp.triferNoter.importer.Jobs
import androidx.compose.foundation.background
import com.nousfercorp.triferNoter.ui.components.CircleButton
import com.nousfercorp.triferNoter.ui.components.FloatingBar
import com.nousfercorp.triferNoter.data.db.MeetingNote
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.RangeSlider
import com.nousfercorp.triferNoter.refine.RefineRange
import com.nousfercorp.triferNoter.refine.RefineSpeed
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.asr.ModelState
import com.nousfercorp.triferNoter.asr.WhisperSupport
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.ImportService
import com.nousfercorp.triferNoter.importer.JobKind
import com.nousfercorp.triferNoter.recording.Phase
import com.nousfercorp.triferNoter.recording.RecordingController
import com.nousfercorp.triferNoter.refine.RefineService
import com.nousfercorp.triferNoter.ui.components.AppCard
import com.nousfercorp.triferNoter.ui.components.Pill
import com.nousfercorp.triferNoter.ui.components.SectionTitle
import com.nousfercorp.triferNoter.ui.theme.TriferTheme
import com.nousfercorp.triferNoter.util.formatClock
import com.nousfercorp.triferNoter.util.formatDurationShort
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.nousfercorp.triferNoter.data.db.FieldNote
import com.nousfercorp.triferNoter.export.Exporter
import com.nousfercorp.triferNoter.export.MeetingData
import com.nousfercorp.triferNoter.export.Sharing
import com.nousfercorp.triferNoter.speakers.SpeakerService
import com.nousfercorp.triferNoter.ui.field.rememberFieldActions
import android.widget.Toast
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

private val dateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm", Locale.forLanguageTag("id-ID")).withZone(ZoneId.systemDefault())

/**
 * Detail rekaman Notula (gaya B): judul besar polos, tombol utama hitam berbentuk pil,
 * tab Sumber/Catatan bergaris bawah, transkrip polos dengan cap waktu kecil abu-abu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    onBack: () -> Unit,
    whisperState: ModelState,
    onDownloadWhisper: () -> Unit,
    onRefine: () -> Unit,
    onSendToAi: () -> Unit,
    modifier: Modifier = Modifier,
    initialSeekMs: Long = -1L,
    speakerModelState: ModelState = ModelState.Missing,
    onDownloadSpeakerModel: () -> Unit = {},
    onLabelSpeakers: () -> Unit = {},
    refineModel: String = "medium",
    installedRefineModels: Set<String> = emptySet(),
    onRefineModelChange: (String) -> Unit = {},
    onContinueTranscript: () -> Unit = {},
    onRefineRange: (RefineRange) -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onRecordClick: () -> Unit = {},
    onImportClick: () -> Unit = {},
) {
    val rec by viewModel.recording.collectAsState()
    val segments by viewModel.segments.collectAsState()
    val bookmarks by viewModel.bookmarks.collectAsState()
    val note by viewModel.note.collectAsState()
    val actions by viewModel.actions.collectAsState()
    val fieldNotes by viewModel.fieldNotes.collectAsState()
    val speakerNames by viewModel.speakerNames.collectAsState()
    val suggestion by viewModel.suggestion.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Segment?>(null) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    var exportOpen by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    val current = rec
    val importProgress by ImportController.progress.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importing = current != null && importProgress.containsKey(current.id)
    val recState by RecordingController.state.collectAsState()
    val listState = rememberLazyListState()
    val defaultSpeaker = stringResource(R.string.speaker_default, 0).substringBefore("0").trim()

    fun speakerLabel(s: Int?): String? =
        s?.let { idx -> speakerNames.firstOrNull { it.speaker == idx }?.name ?: "$defaultSpeaker ${idx + 1}" }

    // Notula 0.2.17: pemutar dipindah ke bilah bawah melayang (ala Claude Duet), jadi dibuat di luar isi layar.
    val player = rememberAudioPlayer(current?.audioPath, current?.durationMs ?: 0L)

    val playerTop: (@Composable ColumnScope.() -> Unit)? =
        if (current?.audioPath != null) {
            { Row(verticalAlignment = Alignment.CenterVertically) { BarPlayer(player) } }
        } else null

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            // Notula 0.2.18: pemutar di dalam kapsul input ala Claude Duet, di atas baris +, mikrofon, dan tombol rekam.
            FloatingBar(
                isRecording = recState.phase != Phase.IDLE,
                onImport = onImportClick,
                onRecord = onRecordClick,
                hint = stringResource(if (recState.phase != Phase.IDLE) R.string.home_recording_now else R.string.bar_record_hint),
                top = playerTop,
            )
        },
        // Notula 0.2.18: bilah atas dengan tombol bulat melayang (menu, kembali, judul, hapus) ala Claude Duet.
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleButton(R.drawable.ic_menu, stringResource(R.string.drawer_open), onOpenDrawer, size = 46.dp)
                Spacer(Modifier.width(8.dp))
                CircleButton(R.drawable.ic_kembali, stringResource(R.string.detail_back), onBack, size = 46.dp)
                Text(
                    current?.title.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                CircleButton(
                    R.drawable.ic_hapus, stringResource(R.string.action_delete),
                    { if (current != null && !importing) confirmDelete = true },
                    size = 46.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) { inner ->
        if (current == null) return@Scaffold
        val idle = importProgress[current.id] == null &&
            !ImportController.hasAny() &&
            recState.phase == Phase.IDLE &&
            current.audioPath != null &&
            (current.status == RecordingStatus.SELESAI.name || current.status == RecordingStatus.TERHENTI.name)
        val canRefine = idle

        val field = rememberFieldActions(
            recordingId = { current.id },
            currentTimeMs = { player.positionMs },
            onAdd = { viewModel.addFieldNote(it) },
        )

        // Linimasa Sumber: segmen transkrip dan catatan lapangan diurutkan menurut menit.
        val timeline = remember(segments, fieldNotes) {
            (segments.map { it.startMs to (it as Any) } + fieldNotes.map { it.timeMs to (it as Any) })
                .sortedBy { it.first }
                .map { it.second }
        }
        val headerItems = 1 + (if (importProgress[current.id] != null) 1 else 0) + 1 + 1 + 1 + 1 + 1 + 1 +
            (if (bookmarks.isNotEmpty()) 1 else 0) + 1

        // Dibuka dari hasil Cari: putar dari menit itu dan gulir ke segmennya.
        var seekDone by remember { mutableStateOf(false) }
        LaunchedEffect(initialSeekMs, timeline.isNotEmpty()) {
            if (!seekDone && initialSeekMs >= 0 && timeline.isNotEmpty()) {
                seekDone = true
                player.seekTo(initialSeekMs)
                val idx = timeline.indexOfFirst { it is Segment && it.startMs >= initialSeekMs }.coerceAtLeast(0)
                listState.scrollToItem(headerItems + idx)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { DetailHeader(current) }

            // Notula 0.2.13: transkripsi pertama yang terhenti (rekaman atau impor) bisa dilanjutkan dari titik terakhir.
            if (importProgress[current.id] == null && current.audioPath != null &&
                (current.status == RecordingStatus.TERHENTI.name || current.status == RecordingStatus.GAGAL.name)
            ) {
                val doneMs = segments.maxOfOrNull { it.endMs } ?: 0L
                val pct = if (current.durationMs > 0) (doneMs * 100 / current.durationMs).toInt().coerceIn(0, 99) else 0
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.transcript_continue_text, pct),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            FilledTonalButton(onClick = onContinueTranscript) {
                                Text(stringResource(R.string.transcript_continue_button))
                            }
                        }
                    }
                }
            }

            importProgress[current.id]?.let { job ->
                val p = job.fraction
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(
                                    when (job.kind) {
                                        JobKind.REFINE -> R.string.refine_progress
                                        JobKind.SPEAKERS -> R.string.speakers_progress
                                        else -> R.string.import_progress
                                    },
                                    (p * 100).toInt(),
                                ),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            // Notula 0.2.13: proses yang melanjutkan titik simpan, bukan mulai dari 0.
                            if (job.resumedFrom > 0f) {
                                Text(
                                    stringResource(R.string.job_resumed_from, (job.resumedFrom * 100).toInt()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { p },
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.onBackground,
                                trackColor = MaterialTheme.colorScheme.outlineVariant,
                            )
                            // Notula 0.2.6: lama berjalan, agar terlihat bahwa proses masih hidup walau persen belum naik.
                            val elapsed by produceState(0L, job.startedAt) {
                                while (true) {
                                    value = (SystemClock.elapsedRealtime() - job.startedAt) / 1000
                                    delay(1_000)
                                }
                            }
                            Text(
                                stringResource(R.string.job_elapsed, elapsed / 60, elapsed % 60),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // Notula 0.2.14: perkiraan sisa dari kecepatan sesi ini (setelah ≥2 menit dan ≥1% maju).
                            val gained = p - job.resumedFrom
                            if (elapsed >= 120 && gained >= 0.01f) {
                                val leftMin = (elapsed / 60f * (1f - p) / gained).toInt().coerceAtLeast(1)
                                Text(
                                    stringResource(R.string.job_eta, durationText(leftMin)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                stringResource(R.string.job_keep_open),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // Notula 0.2.13: Batal menanyakan apakah kemajuan disimpan.
                            var askCancel by remember { mutableStateOf(false) }
                            if (askCancel) {
                                CancelJobDialog(
                                    kind = job.kind,
                                    percent = (p * 100).toInt(),
                                    onKeep = {
                                        askCancel = false
                                        Jobs.cancel(context, current.id, job.kind, keepProgress = true)
                                    },
                                    onDiscard = {
                                        askCancel = false
                                        Jobs.cancel(context, current.id, job.kind, keepProgress = false)
                                    },
                                    onBack = { askCancel = false },
                                )
                            }
                            androidx.compose.foundation.layout.Row {
                                TextButton(onClick = { askCancel = true }) {
                                    Text(stringResource(R.string.import_cancel))
                                }
                                // Notula 0.2.12: layar gelap yang tetap menyala, agar HP tidak menghentikan proses.
                                TextButton(onClick = { com.nousfercorp.triferNoter.ui.process.ProcessModeActivity.open(context) }) {
                                    Text(stringResource(R.string.process_mode_button))
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onSendToAi,
                        enabled = segments.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_kirim_ke_ai), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.detail_send_ai))
                    }
                    OutlinedButton(
                        onClick = { exportOpen = true },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_ekspor), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.detail_export))
                    }
                }
            }

            // Notula 0.3.0: minta komputer yang dipasangkan memproses rekaman ini (tampil bila HP sudah dipasangkan).
            item {
                com.nousfercorp.triferNoter.sync.ComputerProcessCard(
                    recordingId = current.id,
                    hasAudio = current.audioPath != null,
                    hasTranscript = segments.isNotEmpty(),
                    // Notula 0.3.2: Rapikan juga bisa dipilih di HP dari kartu ini, tidak selalu ke komputer.
                    onRefineHere = onRefine.takeIf { canRefine && WhisperSupport.isSupported && whisperState is ModelState.Ready },
                    refineHereHint = when {
                        !WhisperSupport.isSupported -> stringResource(R.string.sync_refine_here_unsupported)
                        !canRefine -> stringResource(R.string.sync_refine_here_busy)
                        whisperState !is ModelState.Ready -> stringResource(R.string.sync_refine_here_need_model)
                        else -> null
                    },
                )
            }

            item { DetailTabs(selected = tab, onSelect = { tab = it }) }

            if (tab == 0) {
                if (player.error) {
                    item {
                        Text(
                            stringResource(R.string.detail_audio_missing),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                item { FieldToolRow(onPhoto = field.takePhoto, onLocation = field.addLocation, onNote = field.addNote) }
                item {
                    if (segments.isNotEmpty() && current.audioPath != null) {
                        SpeakerCard(
                            state = speakerModelState,
                            hasLabels = segments.any { it.speaker != null },
                            canRun = idle,
                            onDownload = onDownloadSpeakerModel,
                            onRun = onLabelSpeakers,
                        )
                    }
                }
                // Notula 0.2.2: kartu Rapikan dipindah ke tab Sumber agar selalu terlihat.
                if (canRefine) {
                    item {
                        RefineCard(
                            supported = WhisperSupport.isSupported,
                            state = whisperState,
                            durationMs = current.durationMs,
                            onDownload = onDownloadWhisper,
                            onRefine = onRefine,
                            onRefineRange = onRefineRange,
                            model = refineModel,
                            installed = installedRefineModels,
                            onModelChange = onRefineModelChange,
                        )
                    }
                } else {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle(stringResource(R.string.refine_title))
                            Text(
                                stringResource(R.string.refine_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (bookmarks.isNotEmpty()) {
                    item {
                        Column {
                            SectionTitle(stringResource(R.string.detail_bookmarks))
                            LazyRow(
                                modifier = Modifier.padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(bookmarks, key = { it.id }) { b ->
                                    AssistChip(
                                        onClick = { player.seekTo(b.timeMs) },
                                        label = { Text(formatClock(b.timeMs)) },
                                        leadingIcon = {
                                            Icon(painterResource(R.drawable.ic_penanda), contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle(stringResource(R.string.detail_transcript), Modifier.weight(1f))
                        if (segments.isNotEmpty()) {
                            Text(
                                stringResource(R.string.detail_segment_count, segments.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }

                if (timeline.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.detail_no_transcript),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(timeline, key = { if (it is Segment) "s${it.id}" else "f${(it as FieldNote).id}" }) { entry ->
                        when (entry) {
                            is Segment -> SegmentRow(
                                s = entry,
                                speaker = speakerLabel(entry.speaker),
                                highlighted = initialSeekMs >= 0 && entry.startMs <= initialSeekMs && initialSeekMs < entry.endMs,
                                onSeek = { player.playFrom(entry.startMs) },
                                onEdit = { editing = entry },
                                onSpeaker = { entry.speaker?.let { renaming = it } },
                            )
                            is FieldNote -> FieldNoteRow(
                                note = entry,
                                onSeek = { player.playFrom(entry.timeMs) },
                                onDelete = { viewModel.deleteFieldNote(entry) },
                            )
                        }
                    }
                }
            } else if (tab == 2) {
                item {
                    SummaryTab(
                        rec = current,
                        segments = segments,
                        speakerLabel = { speakerLabel(it) ?: "" },
                        note = note,
                        actionCount = actions.size,
                        onOpenNotes = { tab = 1 },
                    )
                }
            } else {
                item {
                    MeetingNotesForm(
                        recordingId = current.id,
                        note = note,
                        actions = actions,
                        onSave = { n, a ->
                            viewModel.saveNote(n, a) {
                                Toast.makeText(context, R.string.notes_saved_toast, Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }
        }
    }

    editing?.let { seg ->
        var draft by remember(seg.id) { mutableStateOf(seg.text) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.detail_edit_title)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        viewModel.editSegment(seg.id, draft)
                        editing = null
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    // Notula: tawarkan menyimpan koreksi ke kamus istilah.
    suggestion?.let { s ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissSuggestion() },
            title = { Text(stringResource(R.string.glossary_offer_title)) },
            text = { Text(stringResource(R.string.glossary_offer_body, s.wrong, s.right)) },
            confirmButton = {
                TextButton(onClick = { viewModel.acceptSuggestion(s) }) { Text(stringResource(R.string.glossary_offer_yes)) }
            },
            dismissButton = { TextButton(onClick = { viewModel.dismissSuggestion() }) { Text(stringResource(R.string.glossary_offer_no)) } },
        )
    }

    renaming?.let { idx ->
        SpeakerDialog(
            current = speakerLabel(idx).orEmpty(),
            onDismiss = { renaming = null },
            onSave = { name, save ->
                viewModel.renameSpeaker(idx, name, save)
                renaming = null
            },
        )
    }

    if (exportOpen && current != null) {
        ExportDialog(
            hasPhotos = fieldNotes.any { it.photoPath != null },
            busy = exporting,
            onDismiss = { if (!exporting) exportOpen = false },
            onExport = { format, withTranscript ->
                exporting = true
                val data = MeetingData(current, note, actions, fieldNotes, segments, speakerNames)
                scope.launch {
                    val result = runCatching { Exporter.export(context, data, format, withTranscript) }
                    exporting = false
                    exportOpen = false
                    result.onSuccess { Sharing.share(context, it, Exporter.mime(format), it.name) }
                        .onFailure {
                            Toast.makeText(context, context.getString(R.string.export_failed, it.message ?: ""), Toast.LENGTH_LONG).show()
                        }
                }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(onDone = onBack)
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Notula 0.2.17: tab ala Claude Duet: Transkrip | Catatan rapat | Ringkasan dalam wadah membulat. */
@Composable
private fun DetailTabs(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf(R.string.detail_tab_source, R.string.detail_tab_notes, R.string.detail_tab_summary)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
    ) {
        labels.forEachIndexed { index, labelRes ->
            val isSelected = index == selected
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Notula 0.2.17: pemutar ringkas di bilah bawah melayang: putar/jeda, penggeser, dan waktu. */
@Composable
private fun RowScope.BarPlayer(player: AudioPlayerState) {
    FilledIconButton(
        onClick = { player.toggle() },
        enabled = !player.error,
        modifier = Modifier.size(40.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
        ),
    ) {
        Icon(
            painterResource(if (player.isPlaying) R.drawable.ic_jeda else R.drawable.ic_putar),
            contentDescription = stringResource(if (player.isPlaying) R.string.record_pause else R.string.detail_play),
            modifier = Modifier.size(18.dp),
        )
    }
    Spacer(Modifier.width(6.dp))
    Column(Modifier.weight(1f)) {
        val total = maxOf(player.durationMs, 1L)
        Slider(
            value = player.positionMs.toFloat().coerceIn(0f, total.toFloat()),
            onValueChange = { player.seekTo(it.toLong()) },
            valueRange = 0f..total.toFloat(),
            modifier = Modifier.height(26.dp),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onBackground,
                activeTrackColor = MaterialTheme.colorScheme.onBackground,
                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
        Text(
            "${formatClock(player.positionMs)} / ${formatClock(player.durationMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** Notula 0.2.17: tab Ringkasan: angka rapat, lama bicara tiap pembicara, dan isi pembahasan/keputusan. */
@Composable
private fun SummaryTab(
    rec: Recording,
    segments: List<Segment>,
    speakerLabel: (Int?) -> String,
    note: MeetingNote?,
    actionCount: Int,
    onOpenNotes: () -> Unit,
) {
    val talk = remember(segments) {
        segments.filter { it.speaker != null }.groupBy { it.speaker }
            .mapValues { (_, l) -> l.sumOf { (it.endMs - it.startMs).coerceAtLeast(0) } }
            .entries.sortedByDescending { it.value }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(stringResource(R.string.summary_duration), formatDurationShort(rec.durationMs), Modifier.weight(1f))
            StatCard(stringResource(R.string.summary_speakers), if (talk.isEmpty()) "–" else talk.size.toString(), Modifier.weight(1f))
            StatCard(stringResource(R.string.summary_actions), actionCount.toString(), Modifier.weight(1f))
        }
        val discussion = note?.discussion.orEmpty().trim()
        val decisions = note?.decisions.orEmpty().trim()
        SummaryCard {
            Text(stringResource(R.string.summary_title), style = MaterialTheme.typography.titleSmall)
            if (discussion.isEmpty() && decisions.isEmpty()) {
                Text(stringResource(R.string.summary_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                if (discussion.isNotEmpty()) Text(discussion.take(1200), style = MaterialTheme.typography.bodyMedium)
                if (decisions.isNotEmpty()) {
                    Text(stringResource(R.string.summary_decisions), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                    Text(decisions.take(800), style = MaterialTheme.typography.bodyMedium)
                }
            }
            OutlinedButton(onClick = onOpenNotes, shape = RoundedCornerShape(50)) { Text(stringResource(R.string.summary_open_notes)) }
        }
        if (talk.isNotEmpty()) {
            val totalTalk = talk.sumOf { it.value }.coerceAtLeast(1)
            SummaryCard {
                Text(stringResource(R.string.summary_talk_time), style = MaterialTheme.typography.titleSmall)
                for ((sp, ms) in talk) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(speakerLabel(sp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(110.dp))
                        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.outlineVariant)) {
                            Box(Modifier.fillMaxWidth(ms.toFloat() / totalTalk).height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.onBackground))
                        }
                        Text(formatDurationShort(ms), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun SummaryCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Satu baris transkrip: cap waktu (ketuk untuk memutar dari sana), nama pembicara, teks, tombol ubah. */
@Composable
private fun SegmentRow(
    s: Segment,
    speaker: String?,
    highlighted: Boolean,
    onSeek: () -> Unit,
    onEdit: () -> Unit,
    onSpeaker: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSeek)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.width(52.dp).padding(top = 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = formatClock(s.startMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (s.edited) {
                Text(
                    stringResource(R.string.detail_edited),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (speaker != null) {
                Text(
                    speaker,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onSpeaker),
                )
            }
            // Notula 0.2.17: teks dalam gelembung membulat (ala Claude Duet dan Notula Mac).
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (highlighted) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(s.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
            Icon(
                painterResource(R.drawable.ic_edit),
                contentDescription = stringResource(R.string.detail_edit),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefineCard(
    supported: Boolean,
    state: ModelState,
    durationMs: Long,
    onDownload: () -> Unit,
    onRefine: () -> Unit,
    onRefineRange: (RefineRange) -> Unit = {},
    model: String = "medium",
    installed: Set<String> = emptySet(),
    onModelChange: (String) -> Unit = {},
) {
    if (!supported) return
    AppCard(container = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.refine_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.refine_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Notula 0.2.8: pilihan model sebagai tombol bersegmen selebar sama. Yang dipilih terisi gelap (terang di
            // mode gelap) dengan satu tanda centang; yang tidak dipilih polos. Status unduhan dibaca dari tombol di bawah.
            val choices = listOf(
                "medium" to R.string.settings_refine_medium,
                "turbo" to R.string.settings_refine_turbo,
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                choices.forEachIndexed { i, (id, label) ->
                    SegmentedButton(
                        selected = model == id,
                        onClick = { onModelChange(id) },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = choices.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.onBackground,
                            activeContentColor = MaterialTheme.colorScheme.background,
                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                    ) { Text(stringResource(label), maxLines = 1) }
                }
            }
            Text(
                stringResource(if (model == "turbo") R.string.refine_model_hint_slow else R.string.refine_model_hint_fast),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (state) {
                is ModelState.Ready -> {
                    // Notula 0.2.8: Medium dengan jendela encoder sebanding (RTF ±0,5) + pengisian celah; large-v3-turbo
                    // q8_0 hasil buat ulang dengan jendela penuh ±2x waktu Medium (docs/benchmark.md §9).
                    // Notula 0.2.14: kecepatan terukur di HP ini (bila sudah pernah Rapikan ≥5 menit audio) lebih jujur.
                    val ctx = LocalContext.current
                    val measured = remember(model) { RefineSpeed.get(ctx, model) }
                    val factor = measured ?: if (model == "turbo") 1.0f else 0.5f
                    val minutes = ((durationMs / 60_000f) * factor).toInt().coerceAtLeast(1)
                    Text(
                        if (measured != null) stringResource(R.string.refine_estimate_measured, durationText(minutes))
                        else stringResource(R.string.refine_estimate, minutes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    var pickPart by remember { mutableStateOf(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onRefine, shape = RoundedCornerShape(50)) {
                            Text(stringResource(R.string.refine_start))
                        }
                        OutlinedButton(onClick = { pickPart = true }, shape = RoundedCornerShape(50)) {
                            Text(stringResource(R.string.refine_part_button))
                        }
                    }
                    if (pickPart) {
                        RefinePartDialog(
                            durationMs = durationMs,
                            factor = factor,
                            onDismiss = { pickPart = false },
                            onConfirm = {
                                pickPart = false
                                onRefineRange(it)
                            },
                        )
                    }
                }
                is ModelState.Downloading -> {
                    Text(
                        stringResource(R.string.refine_model_downloading, (state.fraction * 100).toInt()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LinearProgressIndicator(
                        progress = { state.fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.onBackground,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                is ModelState.Failed -> {
                    Text(stringResource(R.string.model_failed, state.message), color = MaterialTheme.colorScheme.error)
                    Button(onClick = onDownload, shape = RoundedCornerShape(50)) {
                        Text(stringResource(R.string.model_retry))
                    }
                }
                else -> {
                    Text(stringResource(R.string.refine_model_needed), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onDownload, shape = RoundedCornerShape(50)) {
                        Text(stringResource(R.string.refine_model_download))
                    }
                }
            }
        }
    }
}

/** Kepala detail polos: judul besar, keterangan abu-abu, label status kecil. */
@Composable
private fun DetailHeader(rec: Recording) {
    val recordingNow = runCatching { RecordingStatus.valueOf(rec.status) }.getOrNull() == RecordingStatus.MEREKAM
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            rec.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${dateFormat.format(Instant.ofEpochMilli(rec.createdAt))} · ${formatDurationShort(rec.durationMs)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Notula 0.2.9: label status mengikuti proses yang sedang berjalan (mis. Mengenali pembicara), bukan "Selesai".
        val jobs by ImportController.progress.collectAsState()
        val running = jobs[rec.id]?.kind
        Pill(
            text = when (running) {
                JobKind.SPEAKERS -> stringResource(R.string.status_speakers)
                JobKind.REFINE -> stringResource(R.string.status_refining)
                JobKind.TRANSCRIBE -> stringResource(R.string.status_transcribing)
                null -> statusText(rec.status)
            },
            container = MaterialTheme.colorScheme.surface,
            content = if (recordingNow) TriferTheme.extra.recording
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        rec.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun statusText(status: String): String = stringResource(
    when (runCatching { RecordingStatus.valueOf(status) }.getOrNull()) {
        RecordingStatus.MEREKAM -> R.string.status_recording
        RecordingStatus.MENTRANSKRIP -> R.string.status_transcribing
        RecordingStatus.FINALISASI -> R.string.status_finalizing
        RecordingStatus.SELESAI -> R.string.status_done
        RecordingStatus.MERAPIKAN -> R.string.status_refining
        RecordingStatus.TERHENTI -> R.string.status_stopped
        RecordingStatus.GAGAL, null -> R.string.status_failed
    },
)

/** Notula 0.2.13: konfirmasi Batal. Rapikan/Kenali pembicara: simpan atau buang kemajuan. Transkripsi: teks tetap. */
@Composable
private fun CancelJobDialog(
    kind: JobKind,
    percent: Int,
    onKeep: () -> Unit,
    onDiscard: () -> Unit,
    onBack: () -> Unit,
) {
    val transcribe = kind == JobKind.TRANSCRIBE
    AlertDialog(
        onDismissRequest = onBack,
        title = { Text(stringResource(R.string.cancel_job_title)) },
        text = {
            Text(
                if (transcribe) stringResource(R.string.cancel_job_text_transcribe)
                else stringResource(R.string.cancel_job_text, percent),
            )
        },
        confirmButton = {
            TextButton(onClick = onKeep) {
                Text(stringResource(if (transcribe) R.string.cancel_job_stop else R.string.cancel_job_keep))
            }
        },
        dismissButton = {
            Row {
                if (!transcribe) {
                    TextButton(onClick = onDiscard) { Text(stringResource(R.string.cancel_job_discard)) }
                }
                TextButton(onClick = onBack) { Text(stringResource(R.string.cancel_job_back)) }
            }
        },
    )
}

/** Notula 0.2.14: "12 menit" atau "2 jam 5 menit". */
@Composable
private fun durationText(minutes: Int): String =
    if (minutes < 60) stringResource(R.string.duration_minutes, minutes)
    else stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60)

/** Notula 0.2.14: pilih bagian rekaman (menit) untuk Rapikan sebagian. */
@Composable
private fun RefinePartDialog(
    durationMs: Long,
    factor: Float,
    onDismiss: () -> Unit,
    onConfirm: (RefineRange) -> Unit,
) {
    val totalMin = ((durationMs + 59_999) / 60_000).toInt().coerceAtLeast(1)
    var range by remember { mutableStateOf(0f..minOf(10, totalMin).toFloat()) }
    val from = range.start.toInt()
    val to = range.endInclusive.toInt().coerceAtLeast(from + 1).coerceAtMost(totalMin)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.refine_part_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.refine_part_text), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.refine_part_range, from, to), style = MaterialTheme.typography.titleSmall)
                RangeSlider(
                    value = range,
                    onValueChange = { range = it },
                    valueRange = 0f..totalMin.toFloat(),
                    steps = (totalMin - 1).coerceIn(0, 300),
                )
                Text(
                    stringResource(R.string.refine_part_estimate, durationText(((to - from) * factor).toInt().coerceAtLeast(1))),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(RefineRange(from * 60_000L, minOf(to * 60_000L, durationMs))) }) {
                Text(stringResource(R.string.refine_part_start))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.refine_part_cancel)) } },
    )
}
