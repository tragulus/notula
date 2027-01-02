package id.tragulus.kerani.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.tragulus.kerani.R
import id.tragulus.kerani.ui.components.AppProgress
import id.tragulus.kerani.asr.ModelState
import id.tragulus.kerani.data.db.Recording
import id.tragulus.kerani.data.db.RecordingStatus
import id.tragulus.kerani.importer.ImportController
import id.tragulus.kerani.ui.components.FloatingBar
import id.tragulus.kerani.ui.components.FloatingTopBar
import id.tragulus.kerani.ui.components.NavCapsule
import id.tragulus.kerani.ui.components.NavItem
import id.tragulus.kerani.importer.JobKind
import id.tragulus.kerani.importer.JobState
import id.tragulus.kerani.recording.Phase
import id.tragulus.kerani.recording.RecordingController
import id.tragulus.kerani.ui.components.Pill
import id.tragulus.kerani.ui.theme.KeraniTheme
import id.tragulus.kerani.util.formatDurationShort
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import id.tragulus.kerani.ui.drawer.recColor

private val dateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM, HH.mm", Locale.forLanguageTag("id-ID")).withZone(ZoneId.systemDefault())
private val timeFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH.mm", Locale.forLanguageTag("id-ID")).withZone(ZoneId.systemDefault())
private val monthFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("id-ID")).withZone(ZoneId.systemDefault())

/** Pembungkus berstatus: mengambil data dari ViewModel dan pengendali, lalu menampilkan [HomeContent]. */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    micDenied: Boolean,
    onRecordClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecording: (Long) -> Unit,
    modelState: ModelState,
    onDownloadModel: () -> Unit,
    onImportClick: () -> Unit,
    /** Mesin live terpilih; kartu model Sherpa hanya tampil bila Sherpa yang dipilih. */
    liveEngine: String = "tinyasr",
    /** Penyiapan model pada pemasangan baru; kartunya hilang begitu siap. */
    starterState: ModelState = ModelState.Ready,
    onRetryStarter: () -> Unit = {},
    onOpenAbout: () -> Unit,
    onCancelImport: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSearch: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onOpenJobs: () -> Unit = {},
    onOpenGlossary: () -> Unit = {},
) {
    val recordings by viewModel.recordings.collectAsState()
    val jobs by ImportController.progress.collectAsState()
    val rec by RecordingController.state.collectAsState()
    val isRecording = rec.phase != Phase.IDLE
    var toDelete by remember { mutableStateOf<Recording?>(null) }

    HomeContent(
        recordings = recordings,
        jobs = jobs,
        isRecording = isRecording,
        activeRecordingId = rec.recordingId.takeIf { isRecording },
        micDenied = micDenied,
        modelState = modelState,
        liveEngine = liveEngine,
        starterState = starterState,
        onRetryStarter = onRetryStarter,
        onRecordClick = onRecordClick,
        onOpenSettings = onOpenSettings,
        onOpenRecording = onOpenRecording,
        onDownloadModel = onDownloadModel,
        onImportClick = onImportClick,
        onOpenAbout = onOpenAbout,
        onCancelImport = onCancelImport,
        onRequestDelete = { toDelete = it },
        modifier = modifier,
        onOpenSearch = onOpenSearch,
        onOpenDrawer = onOpenDrawer,
        onOpenJobs = onOpenJobs,
        onOpenGlossary = onOpenGlossary,
    )

    toDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target)
                    toDelete = null
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Beranda Notula: daftar berkas per tanggal, bilah atas melayang, kapsul rekam dan kapsul navigasi di bawah. */
@Composable
fun HomeContent(
    recordings: List<Recording>,
    jobs: Map<Long, JobState>,
    isRecording: Boolean,
    activeRecordingId: Long?,
    micDenied: Boolean,
    modelState: ModelState,
    liveEngine: String = "tinyasr",
    starterState: ModelState = ModelState.Ready,
    onRetryStarter: () -> Unit = {},
    onRecordClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecording: (Long) -> Unit,
    onDownloadModel: () -> Unit,
    onImportClick: () -> Unit,
    onOpenAbout: () -> Unit,
    onCancelImport: (Long) -> Unit,
    onRequestDelete: (Recording) -> Unit,
    modifier: Modifier = Modifier,
    nowMs: Long = System.currentTimeMillis(),
    onOpenSearch: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onOpenJobs: () -> Unit = {},
    onOpenGlossary: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        // Notula 0.2.18: bilah atas melayang ala Claude Duet Android: menu, logo dalam lingkaran, cari.
        topBar = {
            FloatingTopBar(
                onMenu = onOpenDrawer,
                rightIcon = R.drawable.ic_cari,
                rightLabel = stringResource(R.string.search_title),
                onRight = onOpenSearch,
                modifier = Modifier.statusBarsPadding(),
                busy = jobs.isNotEmpty() || modelState is ModelState.Downloading || starterState is ModelState.Downloading,
            )
        },
        // Notula 0.2.18: kapsul input (+, keterangan, mikrofon, tombol gelombang putih) dan kapsul navigasi bawah.
        bottomBar = {
            FloatingBar(
                isRecording = isRecording,
                onImport = onImportClick,
                onRecord = onRecordClick,
                hint = stringResource(if (isRecording) R.string.home_recording_now else R.string.bar_record_hint),
                nav = {
                    NavCapsule(
                        items = listOf(
                            NavItem(R.drawable.ic_catatan, stringResource(R.string.nav_files), onClick = {}),
                            NavItem(R.drawable.ic_proses, stringResource(R.string.jobs_title), dot = jobs.isNotEmpty(), onClick = onOpenJobs),
                            NavItem(R.drawable.ic_edit, stringResource(R.string.nav_glossary), onClick = onOpenGlossary),
                        ),
                        selected = 0,
                        side = NavItem(R.drawable.ic_pengaturan, stringResource(R.string.nav_me), onClick = onOpenAbout),
                    )
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = innerPadding.calculateTopPadding() + 4.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "header") {
                HomeHeader(count = recordings.size, totalMs = recordings.sumOf { it.durationMs })
            }
            if (micDenied) {
                item(key = "mic") {
                    NoticeBanner(
                        text = stringResource(R.string.home_mic_denied),
                        actionLabel = stringResource(R.string.home_open_settings),
                        onAction = onOpenSettings,
                    )
                }
            }
            if (starterState !is ModelState.Ready) {
                item(key = "starter") { StarterBanner(starterState, onRetryStarter) }
            }
            // Sherpa tambahan opsional: kartunya hanya untuk yang memilih Sherpa.
            // Pengguna TinyASR (bawaan) tidak disodori unduhan ±340 MB.
            if (liveEngine == "sherpa" && modelState !is ModelState.Ready) {
                item(key = "model") { ModelBanner(modelState, onDownloadModel) }
            }
            if (recordings.isEmpty()) {
                item(key = "empty") { EmptyState(onRecordClick, onImportClick) }
            } else {
                val groups = groupByDate(recordings, nowMs)
                for ((labelRes, labelText, list) in groups) {
                    item(key = "g-$labelText") {
                        Text(
                            text = labelRes?.let { stringResource(it) } ?: labelText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp, top = 24.dp, bottom = 10.dp),
                        )
                    }
                    items(list, key = { it.id }) { r ->
                        // Rekaman yang sedang berjalan tidak boleh dihapus.
                        val active = isRecording && activeRecordingId == r.id
                        val job = jobs[r.id]
                        RecordingRow(
                            rec = r,
                            deletable = !active && job == null,
                            timeOnly = labelText == "today" || labelText == "yesterday",
                            progress = job?.fraction,
                            progressLabel = when (job?.kind) {
                                JobKind.REFINE -> R.string.refine_progress
                                JobKind.SPEAKERS -> R.string.speakers_progress
                                else -> R.string.import_progress
                            },
                            onClick = { onOpenRecording(r.id) },
                            onDelete = { onRequestDelete(r) },
                            onCancel = { onCancelImport(r.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(count: Int, totalMs: Long) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            stringResource(R.string.home_all_files),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (count > 0) {
            Text(
                stringResource(R.string.home_summary, count, formatDurationShort(totalMs)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 5.dp),
            )
        }
    }
}

@Composable
private fun EmptyState(onRecordClick: () -> Unit, onImportClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 64.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.home_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onRecordClick,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = KeraniTheme.extra.recording,
                contentColor = KeraniTheme.extra.onRecording,
            ),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
        ) {
            Icon(painterResource(R.drawable.ic_rekam), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.home_empty_cta))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onImportClick) { Text(stringResource(R.string.home_empty_import)) }
    }
}

@Composable
private fun NoticeBanner(text: String, actionLabel: String, onAction: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) { Text(actionLabel) }
        }
    }
}

/** Penyiapan pertama: kemajuan unduhan, atau tombol coba lagi bila internet terputus. */
@Composable
private fun StarterBanner(state: ModelState, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.starter_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(
                    when (state) {
                        is ModelState.Failed -> R.string.starter_failed
                        ModelState.Missing -> R.string.starter_waiting
                        else -> R.string.starter_body
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state is ModelState.Downloading) {
                AppProgress(state.fraction)
                Text(
                    stringResource(R.string.starter_progress, state.doneBytes / 1_000_000, state.totalBytes / 1_000_000),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state is ModelState.Failed || state == ModelState.Missing) {
                Button(onClick = onRetry, shape = RoundedCornerShape(50)) {
                    Text(stringResource(if (state == ModelState.Missing) R.string.settings_download else R.string.model_retry))
                }
            }
        }
    }
}

@Composable
private fun ModelBanner(state: ModelState, onDownload: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.model_banner_title), style = MaterialTheme.typography.titleSmall)
            when (state) {
                is ModelState.Downloading -> {
                    Text(
                        stringResource(R.string.model_downloading, (state.fraction * 100).toInt()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AppProgress(state.fraction)
                }
                is ModelState.Failed -> {
                    Text(stringResource(R.string.model_failed, state.message), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onDownload, shape = RoundedCornerShape(50)) {
                        Text(stringResource(R.string.model_retry))
                    }
                }
                else -> {
                    Text(
                        stringResource(R.string.model_banner_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onDownload, shape = RoundedCornerShape(50)) {
                        Icon(painterResource(R.drawable.ic_unduh_model), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.model_download))
                    }
                }
            }
        }
    }
}

/** Satu berkas rekaman: ikon berwarna (sama dengan di laci), judul, waktu dan durasi. Status hanya bila perlu perhatian. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingRow(
    rec: Recording,
    deletable: Boolean,
    timeOnly: Boolean,
    progress: Float?,
    @StringRes progressLabel: Int,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val status = runCatching { RecordingStatus.valueOf(rec.status) }.getOrNull()
    val recordingNow = status == RecordingStatus.MEREKAM
    val failed = status == RecordingStatus.GAGAL || status == null
    val accent = if (recordingNow) KeraniTheme.extra.recording else recColor(rec.id)
    val created = Instant.ofEpochMilli(rec.createdAt)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
    ) {
      Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_rekam), contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(rec.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val time = (if (timeOnly) timeFormat else dateFormat).format(created)
                    Text(
                        text = if (rec.durationMs > 0) "$time · ${formatDurationShort(rec.durationMs)}" else time,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (progress == null && status != RecordingStatus.SELESAI) {
                        Pill(
                            text = statusLabel(rec.status),
                            container = if (failed || recordingNow) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                            content = if (failed || recordingNow) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (deletable) RowMenu(onDelete) else Spacer(Modifier.width(8.dp))
        }
        if (progress != null) {
            Row(
                Modifier.padding(top = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                AppProgress(progress, Modifier.weight(1f))
                Pill(
                    text = stringResource(progressLabel, (progress * 100).toInt()),
                    container = KeraniTheme.extra.recordingContainer,
                    content = KeraniTheme.extra.onRecordingContainer,
                )
                TextButton(onClick = onCancel) { Text(stringResource(R.string.import_cancel)) }
            }
        }
      }
    }
}

/** Menu titik tiga di baris rekaman; Hapus disimpan di sini supaya tidak tersentuh saat menggulir. */
@Composable
private fun RowMenu(onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                painterResource(R.drawable.ic_lainnya),
                contentDescription = stringResource(R.string.action_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_hapus), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp)) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

/** Kelompok tanggal: (id string bila berupa label tetap, teks bila berupa nama bulan, isi). */
internal data class DateGroup(val labelRes: Int?, val labelText: String, val items: List<Recording>)

internal fun groupByDate(list: List<Recording>, nowMs: Long): List<DateGroup> {
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    fun key(r: Recording): String {
        val d: LocalDate = Instant.ofEpochMilli(r.createdAt).atZone(zone).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(d, today)
        return when {
            days <= 0 -> "today"
            days == 1L -> "yesterday"
            days <= 7 -> "week"
            else -> monthFormat.format(Instant.ofEpochMilli(r.createdAt)).replaceFirstChar { it.uppercase() }
        }
    }
    val out = LinkedHashMap<String, MutableList<Recording>>()
    for (r in list) out.getOrPut(key(r)) { mutableListOf() }.add(r)
    return out.map { (k, v) ->
        when (k) {
            "today" -> DateGroup(R.string.home_group_today, k, v)
            "yesterday" -> DateGroup(R.string.home_group_yesterday, k, v)
            "week" -> DateGroup(R.string.home_group_week, k, v)
            else -> DateGroup(null, k, v)
        }
    }
}

@Composable
private fun statusLabel(status: String): String = stringResource(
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
