package id.tragulus.kerani.ui.detail

import androidx.compose.ui.layout.onSizeChanged
import id.tragulus.kerani.ui.process.ProcessModeActivity
import android.os.SystemClock
import androidx.compose.runtime.produceState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import id.tragulus.kerani.importer.Jobs
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import id.tragulus.kerani.export.TranscriptParagraphs
import id.tragulus.kerani.export.TranscriptParagraph
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import id.tragulus.kerani.sync.ComputerProcessCard
import id.tragulus.kerani.sync.PhoneSync
import id.tragulus.kerani.ui.drawer.recColor
import id.tragulus.kerani.ui.components.CircleButton
import id.tragulus.kerani.ui.components.FloatingBar
import id.tragulus.kerani.data.db.MeetingNote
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.RangeSlider
import id.tragulus.kerani.refine.RefineChoice
import id.tragulus.kerani.refine.RefineRange
import id.tragulus.kerani.refine.RefineSpeed
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.tragulus.kerani.R
import id.tragulus.kerani.ui.components.AppProgress
import id.tragulus.kerani.asr.ModelState
import id.tragulus.kerani.asr.WhisperSupport
import id.tragulus.kerani.data.db.Recording
import id.tragulus.kerani.data.db.RecordingStatus
import id.tragulus.kerani.data.db.Segment
import id.tragulus.kerani.importer.ImportController
import id.tragulus.kerani.importer.ImportService
import id.tragulus.kerani.importer.JobEta
import id.tragulus.kerani.importer.JobKind
import id.tragulus.kerani.importer.JobStage
import id.tragulus.kerani.recording.Phase
import id.tragulus.kerani.recording.RecordingController
import id.tragulus.kerani.refine.RefineService
import id.tragulus.kerani.ui.components.AppCard
import id.tragulus.kerani.ui.components.Pill
import id.tragulus.kerani.util.formatClock
import id.tragulus.kerani.util.formatDurationShort
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import id.tragulus.kerani.data.db.FieldNote
import id.tragulus.kerani.export.ExportDocument
import id.tragulus.kerani.export.Exporter
import id.tragulus.kerani.export.ExportFormat
import id.tragulus.kerani.export.MeetingData
import id.tragulus.kerani.export.Sharing
import id.tragulus.kerani.speakers.SpeakerMerge
import id.tragulus.kerani.speakers.SpeakerRow
import id.tragulus.kerani.speakers.SpeakerService
import id.tragulus.kerani.ui.field.rememberFieldActions
import android.widget.Toast
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.unit.sp
import id.tragulus.kerani.ui.theme.KeraniTheme
import androidx.compose.material3.HorizontalDivider

private val dateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm", Locale.forLanguageTag("id-ID")).withZone(ZoneId.systemDefault())

/**
 * Detail rekaman Notula (gaya B): judul besar polos, tombol utama hitam berbentuk pil,
 * tab yang menempel saat digulir, satu baris alat, lalu transkrip.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    onBack: () -> Unit,
    whisperState: ModelState,
    onDownloadWhisper: () -> Unit,
    /** Argumen: model yang dijalankan, bisa berbeda dari Pengaturan (RefineChoice). */
    onRefine: (String) -> Unit,
    onSendToAi: () -> Unit,
    modifier: Modifier = Modifier,
    initialSeekMs: Long = -1L,
    /** Dibuka tepat setelah merekam: kartu untuk memproses rekaman langsung terbuka. */
    justRecorded: Boolean = false,
    speakerModelState: ModelState = ModelState.Missing,
    onDownloadSpeakerModel: () -> Unit = {},
    onLabelSpeakers: () -> Unit = {},
    /** Rapikan dinyalakan di Pengaturan. */
    refineEnabled: Boolean = false,
    refineModel: String = "medium",
    onRefineModelChange: (String) -> Unit = {},
    onContinueTranscript: () -> Unit = {},
    onRefineRange: (RefineRange, String) -> Unit = { _, _ -> },
    refineLanguage: String = "id",
    onOpenDrawer: () -> Unit = {},
    onRecordClick: () -> Unit = {},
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
    var editing by remember { mutableStateOf<TranscriptParagraph?>(null) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    var exportOpen by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    // Pencarian dalam rekaman ini saja (tab Transkrip): kata/frasa disorot, lompat antar-hasil.
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeHit by remember { mutableIntStateOf(0) }
    // Kata yang mesin kurang yakin: baris "Perlu dicek" melompat antarkata, ketuk kata membuka lembar pembetulan.
    var doubtBarOpen by rememberSaveable { mutableStateOf(true) }
    var doubtAt by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var fixing by remember { mutableStateOf<Pair<TranscriptParagraph, TranscriptParagraph.Doubt>?>(null) }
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
            // Di layar ini bilah bawah hanya pemutar, supaya transkrip dapat tempat. Baris rekam tampil bila sedang merekam.
            FloatingBar(
                isRecording = recState.phase != Phase.IDLE,
                onImport = null,
                onRecord = onRecordClick,
                hint = stringResource(R.string.home_recording_now),
                showRecord = recState.phase != Phase.IDLE,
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
                // Judul lengkap ada di isi layar; di bilah atas baru muncul setelah judul itu tergulir.
                val titleHidden by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
                Text(
                    if (titleHidden) current?.title.orEmpty() else "",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                CircleButton(
                    R.drawable.ic_cari, stringResource(R.string.detail_search_hint),
                    { tab = 0; searchOpen = !searchOpen },
                    size = 46.dp,
                    tint = if (searchOpen) KeraniTheme.extra.recording else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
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
        // Segmen berurutan dari suara yang sama tampil sebagai satu paragraf; jeda bicara tidak memotong baris.
        val paragraphs = remember(segments) { TranscriptParagraphs.group(segments) }
        val timeline = remember(paragraphs, fieldNotes) {
            (paragraphs.map { it.merged.startMs to (it as Any) } + fieldNotes.map { it.timeMs to (it as Any) })
                .sortedBy { it.first }
                .map { it.second }
        }
        val transcriptSource = remember(current.id, segments.size, current.status, importing) {
            context.getSharedPreferences(
                RefineService.SOURCE_PREFS,
                android.content.Context.MODE_PRIVATE,
            ).getString(current.id.toString(), null)
        }
        val refineWith = RefineChoice.effective(refineModel, transcriptSource)
        val job = importProgress[current.id]
        val canContinue = job == null && current.audioPath != null &&
            (current.status == RecordingStatus.TERHENTI.name || current.status == RecordingStatus.GAGAL.name)
        val sync by PhoneSync.state.collectAsState()
        // Alat transkrip yang sedang dibuka. Tertutup saat layar dibuka, kecuali tepat setelah merekam: kartu Komputer
        // bila dipasangkan, kalau tidak kartu Rapikan bila dinyalakan di Pengaturan.
        var openTool by rememberSaveable { mutableStateOf<DetailTool?>(null) }
        var toolOffered by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            PhoneSync.refresh(context)
            if (justRecorded && !toolOffered) {
                toolOffered = true
                openTool = when {
                    PhoneSync.state.value.paired -> DetailTool.COMPUTER
                    refineEnabled -> DetailTool.REFINE
                    else -> null
                }
            }
        }
        // Cuplikan suara di daftar pembicara berhenti sendiri, kecuali pengguna sudah memutar bagian lain.
        val mergeUndo by viewModel.mergeUndo.collectAsState()
        val speakerRows = remember(segments) { SpeakerMerge.rows(segments) }
        var sampling by remember { mutableStateOf<SpeakerRow?>(null) }
        LaunchedEffect(sampling) {
            val s = sampling ?: return@LaunchedEffect
            snapshotFlow { player.positionMs to player.isPlaying }
                .first { (at, on) -> !on || at >= s.sampleEndMs || at < s.sampleStartMs - 1_000 }
            if (player.isPlaying && player.positionMs in s.sampleEndMs..s.sampleEndMs + 1_500) player.toggle()
            sampling = null
        }
        val showTool = when (openTool) {
            DetailTool.SPEAKERS -> segments.isNotEmpty() && current.audioPath != null
            DetailTool.COMPUTER -> sync.paired
            DetailTool.REFINE -> refineEnabled
            null -> false
        }

        // Jumlah item sebelum baris transkrip pertama; harus sama dengan susunan LazyColumn di bawah.
        // Tetap: kepala, tombol, tab, baris alat.
        val headerItems = 4 + listOf(canContinue, job != null, player.error, showTool, bookmarks.isNotEmpty(), segments.isNotEmpty() && transcriptSource != null).count { it }
        // Tab menempel di atas saat digulir, jadi hasil Cari digeser setinggi tab supaya tidak tertutup.
        // Tingginya diukur: kolom cari ikut menempel, dan ukuran huruf HP mengubah keduanya.
        val density = LocalDensity.current
        var stickyHeight by remember { mutableIntStateOf(with(density) { 64.dp.roundToPx() }) }
        val hitGap = with(density) { 8.dp.roundToPx() }

        // Kalimat yang sedang diputar disorot. derivedStateOf: daftar hanya digambar ulang saat kalimatnya berganti.
        val playingId by remember(segments) {
            derivedStateOf { segments.lastOrNull { it.startMs <= player.positionMs }?.id }
        }

        // Hasil pencarian dalam rekaman: kemunculan kata/frasa pada segmen transkrip rekaman ini.
        val searchHits = remember(paragraphs, searchQuery, searchOpen) {
            if (searchOpen && searchQuery.isNotBlank()) {
                TranscriptSearch.find(paragraphs.map { it.merged.text }, searchQuery)
            } else {
                emptyList()
            }
        }
        val hitsBySegment = remember(searchHits, paragraphs) {
            searchHits.groupBy { it.segmentIndex }.mapKeys { (i, _) -> paragraphs.getOrNull(i)?.merged?.id }
        }
        fun scrollToHit(index: Int) {
            val hit = searchHits.getOrNull(index) ?: return
            val target = paragraphs.getOrNull(hit.segmentIndex) ?: return
            val idx = timeline.indexOf(target)
            if (idx >= 0) scope.launch { listState.animateScrollToItem(headerItems + idx, -(stickyHeight + hitGap)) }
        }
        fun stepHit(delta: Int) {
            if (searchHits.isEmpty()) return
            activeHit = (activeHit + delta).mod(searchHits.size)
            scrollToHit(activeHit)
        }
        // Dicatat sebagai segmen dan posisi, bukan nomor urut: kata yang selesai dicek hilang dan nomor lainnya bergeser.
        val doubts = remember(paragraphs) { paragraphs.flatMap { p -> p.doubts.map { p to it } } }
        fun isAt(d: TranscriptParagraph.Doubt) = doubtAt == (d.part.id to d.start)
        val doubtIndex = doubts.indexOfFirst { isAt(it.second) }
        fun stepDoubt(delta: Int) {
            if (doubts.isEmpty()) return
            val next = if (doubtIndex >= 0) {
                (doubtIndex + delta).mod(doubts.size)
            } else {
                // Belum memilih, atau kata tadi baru dibetulkan: lanjut dari tempat itu.
                val from = doubtAt?.let { at -> segments.firstOrNull { it.id == at.first }?.startMs } ?: 0L
                val after = doubts.indexOfFirst { it.second.part.startMs >= from }.let { if (it < 0) 0 else it }
                if (delta > 0) after else (after - 1).mod(doubts.size)
            }
            val (para, d) = doubts[next]
            doubtAt = d.part.id to d.start
            val idx = timeline.indexOf(para)
            if (idx >= 0) scope.launch { listState.animateScrollToItem(headerItems + idx, -(stickyHeight + hitGap)) }
        }
        // Mengetik langsung menandai dan melompat ke hasil pertama; daftar tidak disaring, konteks tetap utuh.
        LaunchedEffect(searchQuery, searchOpen) {
            activeHit = 0
            if (searchOpen && searchQuery.isNotBlank()) scrollToHit(0)
        }

        // Dibuka dari hasil Cari: putar dari menit itu dan gulir ke segmennya.
        var seekDone by remember { mutableStateOf(false) }
        LaunchedEffect(initialSeekMs, timeline.isNotEmpty()) {
            if (!seekDone && initialSeekMs >= 0 && timeline.isNotEmpty()) {
                seekDone = true
                player.seekTo(initialSeekMs)
                val idx = timeline.indexOfLast { it is TranscriptParagraph && it.merged.startMs <= initialSeekMs }.coerceAtLeast(0)
                listState.scrollToItem(headerItems + idx, -(stickyHeight + hitGap))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = inner.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { DetailHeader(current) }

            // Notula 0.2.13: transkripsi pertama yang terhenti (rekaman atau impor) bisa dilanjutkan dari titik terakhir.
            if (canContinue) {
                val doneMs = segments.maxOfOrNull { it.endMs } ?: 0L
                val pct = if (current.durationMs > 0) (doneMs * 100 / current.durationMs).toInt().coerceIn(0, 99) else 0
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.transcript_continue_text, pct),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Button(onClick = onContinueTranscript, shape = RoundedCornerShape(50)) {
                                Text(stringResource(R.string.transcript_continue_button))
                            }
                        }
                    }
                }
            }

            job?.let { job ->
                val p = job.fraction
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(
                                    when (job.kind) {
                                        JobKind.REFINE -> R.string.refine_progress
                                        JobKind.SPEAKERS -> R.string.speakers_progress
                                        // Pipeline satu pass: label mengikuti tahap yang benar-benar berjalan.
                                        else -> if (job.stage == JobStage.DECODING) {
                                            R.string.import_progress_decoding
                                        } else {
                                            R.string.import_progress
                                        }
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
                            AppProgress(p)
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
                            // ETA per tahap: laju tahap berjalan saja. Dulu persen tahap dekode (bobot 5%)
                            // diekstrapolasi seolah persen total, menghasilkan perkiraan berjam-jam yang palsu.
                            val stageElapsed = (SystemClock.elapsedRealtime() - job.stageStartedAt) / 1000
                            val leftMin = JobEta.leftMinutes(stageElapsed, job.stageStartFraction, p)
                            if (leftMin != null) {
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
                                TextButton(onClick = { ProcessModeActivity.open(context) }) {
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
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_kirim_ke_ai), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.detail_send_ai))
                    }
                    OutlinedButton(
                        onClick = { exportOpen = true },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.height(50.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_ekspor), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.detail_export))
                    }
                }
            }

            // Tab menempel di atas supaya mudah pindah walau transkripnya panjang.
            stickyHeader {
                Column(
                    Modifier.fillMaxWidth().onSizeChanged { stickyHeight = it.height }
                        .background(MaterialTheme.colorScheme.background).padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DetailTabs(selected = tab, onSelect = { tab = it })
                    // Pencarian hanya untuk tab Transkrip; pindah tab menyembunyikannya, kueri tetap tersimpan.
                    if (searchOpen && tab == 0) {
                        DetailSearchBar(
                            query = searchQuery,
                            onQuery = { searchQuery = it },
                            hitCount = searchHits.size,
                            activeHit = activeHit,
                            onPrev = { stepHit(-1) },
                            onNext = { stepHit(1) },
                            onClose = { searchOpen = false; searchQuery = "" },
                        )
                    } else if (tab == 0 && doubtBarOpen && doubts.isNotEmpty()) {
                        DoubtBar(
                            count = doubts.size,
                            active = doubtIndex,
                            onPrev = { stepDoubt(-1) },
                            onNext = { stepDoubt(1) },
                            onClose = { doubtBarOpen = false; doubtAt = null },
                        )
                    }
                }
            }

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
                // Semua alat dalam satu baris; kartu Rapikan, Pembicara, dan Komputer terbuka saat diketuk.
                item {
                    DetailToolRow(
                        open = openTool.takeIf { showTool },
                        onOpen = { openTool = if (openTool == it) null else it },
                        refine = refineEnabled,
                        speakers = segments.isNotEmpty() && current.audioPath != null,
                        computer = sync.paired,
                        onPhoto = field.takePhoto,
                        onLocation = field.addLocation,
                        onNote = field.addNote,
                    )
                }
                if (showTool) {
                    item(key = "tool") {
                        val startRefine = { openTool = null; onRefine(refineWith) }
                        when (openTool) {
                            DetailTool.SPEAKERS -> SpeakerCard(
                                state = speakerModelState,
                                hasLabels = segments.any { it.speaker != null },
                                canRun = idle,
                                onDownload = onDownloadSpeakerModel,
                                onRun = { openTool = null; viewModel.forgetMerge(); onLabelSpeakers() },
                                rows = speakerRows,
                                label = { speakerLabel(it).orEmpty() },
                                playing = sampling?.speaker.takeIf { player.isPlaying },
                                canListen = current.audioPath != null && !player.error,
                                onListen = { row ->
                                    if (player.isPlaying && sampling == row) player.toggle()
                                    else { sampling = row; player.playFrom(row.sampleStartMs) }
                                },
                                onRename = { renaming = it },
                                onMerge = { viewModel.mergeSpeakers(it) },
                                merged = mergeUndo?.let { speakerLabel(it.target) },
                                onUndo = { viewModel.undoMerge() },
                            )
                            // Notula 0.3.0: minta komputer yang dipasangkan memproses rekaman ini.
                            DetailTool.COMPUTER -> ComputerProcessCard(
                                recordingId = current.id,
                                hasAudio = current.audioPath != null,
                                hasTranscript = segments.isNotEmpty(),
                                // Notula 0.3.2: Rapikan juga bisa dipilih di HP dari kartu ini, tidak selalu ke komputer.
                                onRefineHere = startRefine.takeIf {
                                    refineEnabled && canRefine && (refineWith == RefineChoice.TINYASR || WhisperSupport.isSupported && whisperState is ModelState.Ready)
                                },
                                refineHereHint = when {
                                    !refineEnabled -> null
                                    refineWith != RefineChoice.TINYASR && !WhisperSupport.isSupported -> stringResource(R.string.sync_refine_here_unsupported)
                                    !canRefine -> stringResource(R.string.sync_refine_here_busy)
                                    refineWith == RefineChoice.TINYASR -> null
                                    whisperState !is ModelState.Ready -> stringResource(R.string.sync_refine_here_need_model)
                                    else -> null
                                },
                            )
                            else -> if (canRefine) {
                                RefineCard(
                                    state = whisperState,
                                    durationMs = current.durationMs,
                                    onDownload = onDownloadWhisper,
                                    onRefine = startRefine,
                                    onRefineRange = { openTool = null; onRefineRange(it, refineWith) },
                                    model = refineWith,
                                    onModelChange = onRefineModelChange,
                                    source = transcriptSource,
                                    language = refineLanguage,
                                )
                            } else {
                                AppCard() {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.refine_title), style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            stringResource(if (current.audioPath == null) R.string.refine_error_no_audio else R.string.sync_refine_here_busy),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (!WhisperSupport.isSupported) {
                                            Text(stringResource(R.string.sync_refine_here_unsupported), style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (bookmarks.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(bookmarks, key = { it.id }) { b ->
                                ToolChip(R.drawable.ic_penanda, formatClock(b.timeMs), onClick = { player.seekTo(b.timeMs) })
                            }
                        }
                    }
                }

                // Penanda sumber: hasil cepat TinyASR dibedakan dari hasil akhir Whisper.
            if (segments.isNotEmpty() && transcriptSource != null) {
                item {
                    Text(
                        stringResource(
                            if (transcriptSource == "tinyasr") R.string.detail_transcript_source_tinyasr
                            else R.string.detail_transcript_source_whisper,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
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
                    items(timeline, key = { if (it is TranscriptParagraph) "s${it.merged.id}" else "f${(it as FieldNote).id}" }) { entry ->
                        when (entry) {
                            is TranscriptParagraph -> SegmentRow(
                                p = entry,
                                speaker = speakerLabel(entry.merged.speaker),
                                playingId = playingId.takeIf { player.isPlaying && entry.parts.any { p -> p.id == it } },
                                highlighted = !player.isPlaying && initialSeekMs >= 0 &&
                                    entry.merged.startMs <= initialSeekMs && initialSeekMs < entry.merged.endMs,
                                onSeek = { player.playFrom(it) },
                                searchHits = hitsBySegment[entry.merged.id].orEmpty(),
                                activeHit = searchHits.getOrNull(activeHit)?.takeIf { paragraphs.getOrNull(it.segmentIndex) === entry },
                                activeDoubt = entry.doubts.firstOrNull { isAt(it) },
                                onDoubt = { d ->
                                    doubtAt = d.part.id to d.start
                                    fixing = entry to d
                                },
                                onEdit = { editing = entry },
                                onSpeaker = { entry.merged.speaker?.let { renaming = it } },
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

    editing?.let { para ->
        var draft by remember(para) { mutableStateOf(para.merged.text) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.detail_edit_title)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 12,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        viewModel.editParagraph(para, draft)
                        editing = null
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    fixing?.let { (para, d) ->
        DoubtSheet(
            heard = para.merged.text.substring(d.start, d.end),
            canListen = current?.audioPath != null && !player.error,
            onListen = { player.playFrom(d.part.startMs) },
            onCorrect = { viewModel.confirmDoubt(para, d); fixing = null },
            onSave = { text, remember -> viewModel.fixDoubt(para, d, text, remember); fixing = null },
            onDismiss = { fixing = null },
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
            hasAudio = current.audioPath != null && !importing,
            busy = exporting,
            onDismiss = { if (!exporting) exportOpen = false },
            onExport = { format, withTranscript ->
                exporting = true
                scope.launch {
                    val result = runCatching {
                        val data = viewModel.exportData()
                            ?: MeetingData(current, note, actions, fieldNotes, segments, speakerNames)
                        Exporter.export(context, data, format, withTranscript)
                    }
                    exporting = false
                    exportOpen = false
                    result.onSuccess { 
                        val name = if (format == ExportFormat.AUDIO) ExportDocument.fileName(current.title, it.extension) else it.name
                        Sharing.share(context, it, Exporter.mime(format), name)
                    }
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

/**
 * Kolom pencarian dalam rekaman (varian C): kartu lembut menempel di bawah tab, penghitung
 * "x dari y hasil", tombol naik/turun melompat antar-hasil, tutup mengembalikan daftar utuh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    hitCount: Int,
    activeHit: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_cari),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = { Text(stringResource(R.string.detail_search_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onNext() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                if (query.isNotBlank()) {
                    Text(
                        if (hitCount > 0) stringResource(R.string.detail_search_count, activeHit + 1, hitCount)
                        else stringResource(R.string.search_none),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                IconButton(onClick = onPrev, enabled = hitCount > 0, modifier = Modifier.size(40.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_atas),
                        contentDescription = stringResource(R.string.detail_search_prev),
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onNext, enabled = hitCount > 0, modifier = Modifier.size(40.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_bawah),
                        contentDescription = stringResource(R.string.detail_search_next),
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_tutup),
                        contentDescription = stringResource(R.string.detail_search_close),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (query.isNotBlank() && hitCount == 0) {
                Text(
                    stringResource(R.string.detail_search_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 32.dp, bottom = 4.dp),
                )
            }
        }
    }
}

/** Tab varian C: teks dengan garis bawah tinta pada tab terpilih (Transkrip | Catatan rapat | Ringkasan). */
@Composable
private fun DetailTabs(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf(R.string.detail_tab_source, R.string.detail_tab_notes, R.string.detail_tab_summary)
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            labels.forEachIndexed { index, labelRes ->
                val isSelected = index == selected
                Column(
                    Modifier.width(IntrinsicSize.Max)
                        .clip(RoundedCornerShape(8.dp)).clickable { onSelect(index) }
                        .padding(horizontal = 1.dp),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(top = 10.dp, bottom = 11.dp),
                    )
                    Box(
                        Modifier.fillMaxWidth().height(2.5.dp).clip(RoundedCornerShape(50))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.onBackground
                                else Color.Transparent,
                            ),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Notula 0.2.17: pemutar ringkas di bilah bawah melayang: putar/jeda, penggeser, dan waktu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.BarPlayer(player: AudioPlayerState) {
    val extra = KeraniTheme.extra
    FilledIconButton(
        onClick = { player.toggle() },
        enabled = !player.error,
        modifier = Modifier.size(46.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = extra.onPlayer,
            contentColor = extra.player,
        ),
    ) {
        Icon(
            painterResource(if (player.isPlaying) R.drawable.ic_jeda else R.drawable.ic_putar),
            contentDescription = stringResource(if (player.isPlaying) R.string.record_pause else R.string.detail_play),
            modifier = Modifier.size(18.dp),
        )
    }
    val total = maxOf(player.durationMs, 1L)
    PlayerTime(player.positionMs)
    Slider(
        value = player.positionMs.toFloat().coerceIn(0f, total.toFloat()),
        onValueChange = { player.seekTo(it.toLong()) },
        valueRange = 0f..total.toFloat(),
        enabled = !player.error,
        modifier = Modifier.weight(1f).height(40.dp),
        thumb = { Box(Modifier.size(16.dp).clip(CircleShape).background(extra.onPlayer)) },
        track = {
            val done = (player.positionMs.toFloat() / total).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(extra.onPlayer.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(done).height(4.dp).background(extra.recording))
            }
        },
    )
    PlayerTime(player.durationMs)
}

@Composable
private fun PlayerTime(ms: Long) {
    Text(
        formatClock(ms),
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = KeraniTheme.extra.onPlayerVariant,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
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
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 16.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp), maxLines = 1)
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun SummaryCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/**
 * Satu kalimat transkrip: menit dan nama pembicara di baris kecil, teks selebar layar di bawahnya. Ketuk teks untuk
 * memutar dari sana, ketuk nama untuk menggantinya.
 */
@Composable
private fun SegmentRow(
    p: TranscriptParagraph,
    speaker: String?,
    /** Id segmen yang sedang diputar bila ada di paragraf ini; kalimat lainnya diredupkan. */
    playingId: Long?,
    highlighted: Boolean,
    onSeek: (Long) -> Unit,
    searchHits: List<TranscriptSearch.Hit> = emptyList(),
    activeHit: TranscriptSearch.Hit? = null,
    activeDoubt: TranscriptParagraph.Doubt? = null,
    onDoubt: (TranscriptParagraph.Doubt) -> Unit = {},
    onEdit: () -> Unit,
    onSpeaker: () -> Unit,
) {
    val s = p.merged
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (highlighted || playingId != null) KeraniTheme.extra.recordingContainer else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable { onSeek(s.startMs) },
    ) {
        Column(Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    if (speaker != null) {
                        Row(
                            Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp)).clickable(onClick = onSpeaker).padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(recColor((s.speaker ?: 0).toLong())))
                            Spacer(Modifier.width(6.dp))
                            Text(speaker, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        formatClock(s.startMs) + if (s.edited) " · ${stringResource(R.string.detail_edited)}" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.detail_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            val extra = KeraniTheme.extra
            val dim = LocalContentColor.current.copy(alpha = 0.6f)
            val annotated = remember(p, searchHits, activeHit, activeDoubt, playingId, dim, extra) {
                buildAnnotatedString {
                    append(s.text)
                    if (playingId != null && p.parts.size > 1) {
                        p.parts.forEachIndexed { i, part ->
                            val end = p.offsets.getOrNull(i + 1) ?: s.text.length
                            if (part.id != playingId) addStyle(SpanStyle(color = dim), p.offsets[i], end)
                        }
                    }
                    activeDoubt?.let { addStyle(SpanStyle(background = extra.doubtContainer), it.start, it.end) }
                    for (hit in searchHits) {
                        val isActive = hit == activeHit
                        addStyle(
                            SpanStyle(
                                background = if (isActive) extra.recording else extra.recordingContainer,
                                color = if (isActive) extra.onRecording else extra.onRecordingContainer,
                                fontWeight = if (isActive) FontWeight.Bold else null,
                            ),
                            hit.start.coerceIn(0, s.text.length),
                            hit.end.coerceIn(0, s.text.length),
                        )
                    }
                }
            }
            // Ketuk kalimat di tengah paragraf memutar dari kalimat itu, bukan dari awal paragraf.
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            val seek by rememberUpdatedState(onSeek)
            val doubt by rememberUpdatedState(onDoubt)
            Text(
                annotated,
                style = MaterialTheme.typography.bodyLarge,
                onTextLayout = { layout = it },
                modifier = Modifier.padding(end = 10.dp).drawBehind {
                    layout?.let { l -> p.doubts.forEach { dottedUnderline(l, it.start, it.end, extra.doubt) } }
                }.pointerInput(p) {
                    detectTapGestures { pos ->
                        val at = layout?.getOffsetForPosition(pos)
                        val d = at?.let { o -> p.doubts.firstOrNull { o >= it.start && o <= it.end } }
                        if (d != null) doubt(d) else seek(at?.let { p.partAt(it).startMs } ?: s.startMs)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefineCard(
    state: ModelState,
    durationMs: Long,
    onDownload: () -> Unit,
    onRefine: () -> Unit,
    onRefineRange: (RefineRange) -> Unit,
    /** Model yang akan dijalankan (RefineChoice.effective). */
    model: String,
    onModelChange: (String) -> Unit,
    /** Mesin asal transkrip sekarang; null bila tidak tercatat. */
    source: String?,
    /** Pilihan bahasa di Pengaturan: "auto", "id", "ms", "en". */
    language: String,
) {
    val ctx = LocalContext.current
    AppCard() {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.refine_title), style = MaterialTheme.typography.titleSmall)
            // Varian C (dipilih 2 Jan 2027 dari mockup): tiap model satu baris dengan perkiraan waktunya, supaya lamanya
            // terlihat sebelum memilih. Model yang percuma untuk transkrip ini tetap tampil, redup, dengan alasannya.
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RefineChoice.MODELS.forEach { id ->
                    val enabled = RefineChoice.available(id, source)
                    val factor = remember(id) { RefineChoice.factor(id, RefineSpeed.get(ctx, id)) }
                    RefineModelRow(
                        name = stringResource(
                            when (id) {
                                RefineChoice.TINYASR -> R.string.settings_refine_tinyasr
                                RefineChoice.TURBO -> R.string.settings_refine_turbo
                                else -> R.string.settings_refine_medium
                            },
                        ),
                        time = factor?.takeIf { enabled }?.let {
                            stringResource(R.string.refine_row_time, durationText(RefineChoice.minutes(durationMs, it)))
                        },
                        hint = stringResource(
                            when {
                                !enabled -> R.string.refine_row_tinyasr_used
                                id == RefineChoice.TINYASR -> R.string.refine_row_tinyasr
                                id == RefineChoice.TURBO -> R.string.refine_row_turbo
                                else -> R.string.refine_row_medium
                            },
                        ),
                        selected = id == model,
                        enabled = enabled,
                        onClick = { onModelChange(id) },
                    )
                }
            }
            Text(
                stringResource(
                    R.string.refine_language_note,
                    stringResource(
                        when (language) {
                            "auto" -> R.string.settings_tiny_auto
                            "ms" -> R.string.settings_lang_ms
                            "en" -> R.string.settings_lang_en
                            else -> R.string.settings_lang_id
                        },
                    ),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                model != RefineChoice.TINYASR && !WhisperSupport.isSupported -> Text(
                    stringResource(R.string.sync_refine_here_unsupported),
                    style = MaterialTheme.typography.bodyMedium,
                )
                model == RefineChoice.TINYASR || state is ModelState.Ready -> {
                    var pickPart by remember { mutableStateOf(false) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRefine, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 16.dp)) {
                            Text(stringResource(R.string.refine_start))
                        }
                        OutlinedButton(onClick = { pickPart = true }, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 16.dp)) {
                            Text(stringResource(R.string.refine_part_button))
                        }
                    }
                    if (pickPart) {
                        RefinePartDialog(
                            durationMs = durationMs,
                            factor = RefineChoice.factor(model, RefineSpeed.get(ctx, model)),
                            onDismiss = { pickPart = false },
                            onConfirm = {
                                pickPart = false
                                onRefineRange(it)
                            },
                        )
                    }
                }
                state is ModelState.Downloading -> {
                    Text(
                        stringResource(R.string.refine_model_downloading, (state.fraction * 100).toInt()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    AppProgress(state.fraction)
                }
                state is ModelState.Failed -> {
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

/** Satu model di kartu Rapikan: tombol radio, nama, perkiraan waktu, dan keterangan singkat. */
@Composable
private fun RefineModelRow(
    name: String, time: String?, hint: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strong = if (enabled) colors.onSurface else colors.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.surfaceVariant else Color.Transparent)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(20.dp)
                .border(if (selected) 6.dp else 2.dp, if (selected) colors.onSurface else colors.outline, CircleShape),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = strong, modifier = Modifier.weight(1f))
                if (time != null) Text(time, style = MaterialTheme.typography.titleMedium, color = strong)
            }
            Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** Kepala detail: judul, waktu dan durasi, serta status bila belum selesai. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHeader(rec: Recording) {
    // Notula 0.2.9: label status mengikuti proses yang sedang berjalan (mis. Mengenali pembicara), bukan "Selesai".
    val jobs by ImportController.progress.collectAsState()
    val running = jobs[rec.id]?.kind
    val status = runCatching { RecordingStatus.valueOf(rec.status) }.getOrNull()
    val alert = running == null && (status == RecordingStatus.MEREKAM || status == RecordingStatus.GAGAL || status == null)
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            rec.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${dateFormat.format(Instant.ofEpochMilli(rec.createdAt))} · ${formatDurationShort(rec.durationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (running != null || status != RecordingStatus.SELESAI) {
                Pill(
                    text = when (running) {
                        JobKind.SPEAKERS -> stringResource(R.string.status_speakers)
                        JobKind.REFINE -> stringResource(R.string.status_refining)
                        JobKind.TRANSCRIBE -> stringResource(R.string.status_transcribing)
                        null -> statusText(rec.status)
                    },
                    container = if (alert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                    content = if (alert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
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
    /** Waktu proses per menit audio; null = belum diketahui, perkiraan tidak ditampilkan. */
    factor: Float?,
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
                if (factor != null) Text(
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
