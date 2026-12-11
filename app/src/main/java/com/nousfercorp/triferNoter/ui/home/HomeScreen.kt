package com.nousfercorp.triferNoter.ui.home

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.asr.ModelState
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.RecordingStatus
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.JobKind
import com.nousfercorp.triferNoter.importer.JobState
import com.nousfercorp.triferNoter.recording.Phase
import com.nousfercorp.triferNoter.recording.RecordingController
import com.nousfercorp.triferNoter.ui.components.Pill
import com.nousfercorp.triferNoter.ui.theme.TriferTheme
import com.nousfercorp.triferNoter.util.formatDurationShort
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.nousfercorp.triferNoter.ui.components.SoonBadge

private val dateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM, HH.mm", Locale.forLanguageTag("id-ID")).withZone(ZoneId.systemDefault())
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
    onOpenAbout: () -> Unit,
    onCancelImport: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSearch: () -> Unit = {},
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

/**
 * Beranda Notula (gaya B): putih bersih, daftar berkas polos dikelompokkan per hari,
 * navigasi bawah sederhana dengan tombol rekam merah besar di tengah.
 */
@Composable
fun HomeContent(
    recordings: List<Recording>,
    jobs: Map<Long, JobState>,
    isRecording: Boolean,
    activeRecordingId: Long?,
    micDenied: Boolean,
    modelState: ModelState,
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
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            HomeBottomBar(
                isRecording = isRecording,
                onRecordClick = onRecordClick,
                onOpenAbout = onOpenAbout,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "header") {
                HomeHeader(
                    count = recordings.size,
                    totalMs = recordings.sumOf { it.durationMs },
                    onImportClick = onImportClick,
                )
            }
            if (recordings.isNotEmpty()) {
                item(key = "search") { SearchBox(onClick = onOpenSearch) }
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
            if (modelState !is ModelState.Ready) {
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
                            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                        )
                    }
                    items(list, key = { it.id }) { r ->
                        // Rekaman yang sedang berjalan tidak boleh dihapus.
                        val active = isRecording && activeRecordingId == r.id
                        val job = jobs[r.id]
                        RecordingRow(
                            rec = r,
                            deletable = !active && job == null,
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

/** Kotak cari lintas rekaman: ketuk untuk membuka layar Cari. */
@Composable
private fun SearchBox(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_cari),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            stringResource(R.string.home_search_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HomeHeader(count: Int, totalMs: Long, onImportClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.home_all_files),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (count > 0) {
                Text(
                    stringResource(R.string.home_summary, count, formatDurationShort(totalMs)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            IconButton(onClick = onImportClick) {
                Icon(
                    painterResource(R.drawable.ic_impor),
                    contentDescription = stringResource(R.string.import_action),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Navigasi bawah: Berkas — tombol rekam merah besar — Saya (Pengaturan). */
@Composable
private fun HomeBottomBar(isRecording: Boolean, onRecordClick: () -> Unit, onOpenAbout: () -> Unit) {
    val extra = TriferTheme.extra
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f, targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulseAlpha",
    )
    // Bukan Surface: Surface memotong isinya, sehingga tombol rekam yang dinaikkan terpotong di atas.
    Box(Modifier.background(MaterialTheme.colorScheme.background)) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                BottomNavItem(
                    iconRes = R.drawable.ic_penanda,
                    label = stringResource(R.string.nav_files),
                    selected = true,
                    onClick = {},
                    modifier = Modifier.weight(1f),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Cincin warna latar di sekeliling tombol menutup garis pemisah agar lingkaran tampil utuh.
                    Box(
                        modifier = Modifier
                            .offset(y = (-14).dp)
                            .size(72.dp)
                            .background(MaterialTheme.colorScheme.background, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(extra.recording)
                            .clickable(onClick = onRecordClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_rekam),
                            contentDescription = stringResource(
                                if (isRecording) R.string.home_recording_now else R.string.home_record,
                            ),
                            tint = extra.onRecording,
                            modifier = Modifier.size(28.dp).alpha(if (isRecording) pulse else 1f),
                        )
                    }
                    }
                    Text(
                        text = stringResource(if (isRecording) R.string.home_recording_now else R.string.home_record),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.offset(y = (-8).dp),
                    )
                }
                BottomNavItem(
                    iconRes = R.drawable.ic_pengaturan,
                    label = stringResource(R.string.nav_me),
                    selected = false,
                    onClick = onOpenAbout,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BottomNavItem(iconRes: Int, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(painterResource(iconRes), contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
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
                containerColor = TriferTheme.extra.recording,
                contentColor = TriferTheme.extra.onRecording,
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
        shape = MaterialTheme.shapes.medium,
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

@Composable
private fun ModelBanner(state: ModelState, onDownload: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.model_banner_title), style = MaterialTheme.typography.titleSmall)
            when (state) {
                is ModelState.Downloading -> {
                    Text(
                        stringResource(R.string.model_downloading, (state.fraction * 100).toInt()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(
                        progress = { state.fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.onBackground,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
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

/** Satu berkas rekaman: baris polos dengan garis pemisah tipis di bawahnya. */
@Composable
private fun RecordingRow(
    rec: Recording,
    deletable: Boolean,
    progress: Float?,
    @StringRes progressLabel: Int,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val recordingNow = runCatching { RecordingStatus.valueOf(rec.status) }.getOrNull() == RecordingStatus.MEREKAM
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (recordingNow) {
                        Box(Modifier.size(8.dp).background(TriferTheme.extra.recording, CircleShape))
                    }
                    Text(
                        rec.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${dateFormat.format(Instant.ofEpochMilli(rec.createdAt))} · ${formatDurationShort(rec.durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Pill(
                        text = statusLabel(rec.status),
                        container = MaterialTheme.colorScheme.surface,
                        content = if (recordingNow) TriferTheme.extra.recording
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (progress != null) {
                    Text(
                        stringResource(progressLabel, (progress * 100).toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = MaterialTheme.colorScheme.onBackground,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
            if (progress != null) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.import_cancel)) }
            }
            if (deletable) {
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_hapus),
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Kelompok tanggal: (id string bila berupa label tetap, teks bila berupa nama bulan, isi). */
private data class DateGroup(val labelRes: Int?, val labelText: String, val items: List<Recording>)

private fun groupByDate(list: List<Recording>, nowMs: Long): List<DateGroup> {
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
