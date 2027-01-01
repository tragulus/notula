package com.nousfercorp.triferNoter.ui.record

import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.recording.LiveStatus
import com.nousfercorp.triferNoter.recording.Phase
import com.nousfercorp.triferNoter.recording.RecState
import com.nousfercorp.triferNoter.recording.RecordingController
import com.nousfercorp.triferNoter.recording.RecordingLimits
import com.nousfercorp.triferNoter.recording.RecordingService
import com.nousfercorp.triferNoter.ui.theme.TriferTheme
import com.nousfercorp.triferNoter.util.formatClock
import kotlin.math.sqrt
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow

/** Jumlah batang gelombang yang ditampilkan (≈ beberapa detik terakhir). */
const val WAVE_BARS = 48

/** Pembungkus berstatus: mengambil keadaan dari pengendali rekam dan meneruskan perintah ke layanan. */
@Composable
fun RecordScreen(
    onFinished: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by RecordingController.state.collectAsState()

    // Selesai merekam (atau gagal): tampilkan galat bila ada, lalu serahkan id rekaman yang jadi (null bila gagal).
    LaunchedEffect(state.lastFinishedId, state.error, state.phase) {
        if (state.phase == Phase.IDLE && (state.lastFinishedId != null || state.error != null)) {
            state.error?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            val finishedId = state.lastFinishedId
            RecordingController.consumeFinished()
            RecordingController.consumeError()
            onFinished(finishedId)
        }
    }

    // Riwayat level untuk gelombang: satu batang per pembaruan tampilan, hanya saat benar-benar merekam.
    val history = remember { mutableStateListOf<Float>() }
    LaunchedEffect(state.elapsedMs) {
        if (state.phase == Phase.RECORDING) {
            history.add(sqrt(state.level).coerceIn(0f, 1f))
            while (history.size > WAVE_BARS) history.removeAt(0)
        }
    }

    val paused = state.phase == Phase.PAUSED
    // Notula mode lapangan: foto, lokasi, dan catatan menempel pada menit rekaman yang sedang berjalan.
    val app = context.applicationContext as com.nousfercorp.triferNoter.NoterApp
    val field = com.nousfercorp.triferNoter.ui.field.rememberFieldActions(
        recordingId = { RecordingController.state.value.recordingId },
        currentTimeMs = { RecordingController.state.value.elapsedMs },
        onAdd = { note -> app.container.appScope.launch { app.container.notula.addFieldNote(note) } },
    )
    // Notula 0.2.7: transkrip dibaca dari basis data (sumber utama), jadi saat aplikasi dibuka lagi setelah layar
    // terkunci, semua kalimat yang ditulis selama layar mati langsung tampil, tidak hanya 300 baris terakhir.
    val recId = state.recordingId
    val saved by androidx.compose.runtime.remember(recId) {
        if (recId > 0) app.container.database.segmentDao().observeByRecording(recId)
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    // Jeda sebentar tidak membuat baris baru, sama seperti di layar Detail.
    val lines = remember(saved, if (saved.isEmpty()) state.liveLines else null) {
        if (saved.isEmpty()) state.liveLines
        else com.nousfercorp.triferNoter.export.TranscriptParagraphs.merge(saved).map { it.text }
    }
    RecordContent(
        state = state,
        lines = lines,
        levels = history,
        onPhoto = field.takePhoto,
        onLocation = field.addLocation,
        onNote = field.addNote,
        onBookmark = { RecordingService.send(context, RecordingService.ACTION_BOOKMARK) },
        onPauseResume = {
            RecordingService.send(context, if (paused) RecordingService.ACTION_RESUME else RecordingService.ACTION_PAUSE)
        },
        // Notula 0.3.4: rekaman langsung dihentikan dan disimpan, lalu MainActivity menanyakan Simpan atau Buang.
        onStop = {
            RecordingController.askKeep(state.recordingId)
            RecordingService.send(context, RecordingService.ACTION_STOP)
        },
        modifier = modifier,
    )
}

/** Tampilan layar rekam tanpa ketergantungan pada pengendali/layanan, sehingga bisa dirender dengan data contoh. */
@Composable
fun RecordContent(
    state: RecState,
    levels: List<Float>,
    lines: List<String> = state.liveLines,
    onBookmark: () -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    onPhoto: (() -> Unit)? = null,
    onLocation: (() -> Unit)? = null,
    onNote: (() -> Unit)? = null,
) {
    val extra = TriferTheme.extra
    val recording = state.phase == Phase.RECORDING
    val paused = state.phase == Phase.PAUSED
    val accent = if (recording) extra.recording else MaterialTheme.colorScheme.outline
    val pulse by rememberInfiniteTransition(label = "dot").animateFloat(
        initialValue = 1f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dotAlpha",
    )

    val active = recording || paused

    val status: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(9.dp).alpha(if (recording) pulse else 1f).background(accent, CircleShape))
            Text(
                text = when (state.phase) {
                    Phase.RECORDING -> stringResource(R.string.record_state_recording)
                    Phase.PAUSED -> stringResource(R.string.record_state_paused)
                    Phase.FINALIZING -> stringResource(R.string.record_state_finalizing)
                    Phase.IDLE -> stringResource(R.string.record_starting)
                }.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold),
                color = if (recording) extra.recording else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val clock: @Composable (Boolean) -> Unit = { small ->
        Text(
            text = formatClock(state.elapsedMs),
            fontSize = if (small) 38.sp else 50.sp,
            lineHeight = if (small) 44.sp else 56.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            // Angka selebar sama supaya timer tidak bergoyang tiap detik.
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum", letterSpacing = (-1.5).sp),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.record_remaining, formatClock(RecordingLimits.remainingMs(state.elapsedMs))),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val wave: @Composable (Dp) -> Unit = { h ->
        Waveform(levels = levels, active = recording, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxWidth().height(h))
    }
    val notices: @Composable () -> Unit = {
        if (state.nearLimit) {
            NoticeCard(
                text = stringResource(R.string.record_near_limit, (RecordingLimits.remainingMs(state.elapsedMs) / 60_000).toInt()),
                container = extra.processingContainer,
                content = extra.onProcessingContainer,
            )
        }
        if (paused && state.pausedBySystem) {
            NoticeCard(
                text = stringResource(R.string.record_paused_system),
                container = MaterialTheme.colorScheme.secondaryContainer,
                content = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        if (state.micSilenced && active) {
            NoticeCard(
                text = stringResource(R.string.record_mic_silenced),
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
    // Alat saat merekam: mode lapangan (foto, lokasi, catatan) dan penanda.
    val tools: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolButton(R.drawable.ic_foto, stringResource(R.string.record_tool_photo), active && onPhoto != null, { onPhoto?.invoke() }, Modifier.weight(1f))
            ToolButton(R.drawable.ic_lokasi, stringResource(R.string.record_tool_location), active && onLocation != null, { onLocation?.invoke() }, Modifier.weight(1f))
            ToolButton(R.drawable.ic_catatan, stringResource(R.string.record_tool_note), active && onNote != null, { onNote?.invoke() }, Modifier.weight(1f))
            ToolButton(R.drawable.ic_penanda, stringResource(R.string.record_bookmark), active, onBookmark, Modifier.weight(1f), count = state.bookmarkCount)
        }
    }
    // Merah hanya untuk merekam: tombol jeda netral, dan berubah merah saat dijeda (ketuk untuk lanjut merekam).
    val controls: @Composable (Dp) -> Unit = { size ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(
                onClick = onPauseResume,
                enabled = active,
                modifier = Modifier.size(size).shadow(2.dp, CircleShape),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (paused) extra.recording else MaterialTheme.colorScheme.surface,
                    contentColor = if (paused) extra.onRecording else MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(
                    painterResource(if (paused) R.drawable.ic_rekam else R.drawable.ic_jeda),
                    contentDescription = stringResource(if (paused) R.string.record_resume else R.string.record_pause),
                    modifier = Modifier.size(26.dp),
                )
            }
            Button(
                onClick = onStop,
                enabled = active,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background,
                ),
                modifier = Modifier.weight(1f).height(size),
            ) {
                Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.record_stop_recording), maxLines = 1, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp))
            }
        }
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (maxWidth > maxHeight && maxHeight < 480.dp) {
                // HP dimiringkan: kendali di kiri, transkrip di kanan, supaya tombol tidak terjepit.
                Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(0.45f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            status()
                            clock(true)
                            wave(32.dp)
                            tools()
                        }
                        Spacer(Modifier.height(8.dp))
                        controls(52.dp)
                    }
                    Column(Modifier.weight(0.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        notices()
                        LiveTranscriptCard(state = state, lines = lines, modifier = Modifier.fillMaxWidth().weight(1f))
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(8.dp))
                    status()
                    Spacer(Modifier.height(8.dp))
                    clock(false)
                    Spacer(Modifier.height(14.dp))
                    wave(54.dp)
                    Spacer(Modifier.height(16.dp))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) { notices() }
                    LiveTranscriptCard(state = state, lines = lines, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).weight(1f))
                    Spacer(Modifier.height(12.dp))
                    tools()
                    Spacer(Modifier.height(12.dp))
                    controls(60.dp)
                }
            }
        }
    }
}

/** Gelombang suara: batang-batang bulat dari riwayat level, yang terbaru di kanan. Saat jeda tampil redup dan datar. */
@Composable
fun Waveform(levels: List<Float>, active: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val n = WAVE_BARS
        val gap = 4.dp.toPx()
        val barW = (size.width - gap * (n - 1)) / n
        val shown = levels.takeLast(n)
        val padded = List(n - shown.size) { 0f } + shown
        padded.forEachIndexed { i, v ->
            val h = (size.height * (0.10f + 0.90f * v.coerceIn(0f, 1f))).coerceAtMost(size.height)
            // Batang yang lebih baru sedikit lebih terang, memberi kesan bergerak.
            val a = if (active) 0.45f + 0.55f * (i + 1) / n else 0.25f
            drawRoundRect(
                color = color.copy(alpha = a),
                topLeft = Offset(i * (barW + gap), (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
}

@Composable
private fun LiveTranscriptCard(state: RecState, lines: List<String>, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val hasPartial = state.livePartial.isNotEmpty()
    val total = lines.size + if (hasPartial) 1 else 0

    // Selalu gulir ke teks terbaru; sampai ujung bawahnya, karena satu paragraf bisa lebih tinggi dari kartu.
    LaunchedEffect(total, lines.lastOrNull(), state.livePartial) {
        if (total > 0) listState.scrollToItem(total - 1, Int.MAX_VALUE)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxSize().padding(17.dp)) {
            if (state.liveLagMs > 3_000) {
                Text(
                    stringResource(R.string.live_catching_up, (state.liveLagMs / 1000).toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = TriferTheme.extra.processing,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            val message: String? = when {
                state.liveStatus == LiveStatus.OFF_NO_MODEL -> stringResource(R.string.live_no_model)
                state.liveStatus == LiveStatus.ERROR && total == 0 ->
                    stringResource(R.string.live_error, state.liveError ?: "")
                state.liveStatus == LiveStatus.LOADING && total == 0 -> stringResource(R.string.live_loading)
                state.liveStatus == LiveStatus.DETECTING && total == 0 -> stringResource(R.string.live_detecting)
                total == 0 -> stringResource(R.string.live_waiting)
                else -> null
            }
            if (message != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(lines.size) { i ->
                        Text(lines[i], style = MaterialTheme.typography.bodyLarge)
                    }
                    if (hasPartial) {
                        item {
                            val cursor = TriferTheme.extra.recording
                            Text(
                                androidx.compose.ui.text.buildAnnotatedString {
                                    append(state.livePartial)
                                    pushStyle(androidx.compose.ui.text.SpanStyle(color = cursor))
                                    append(" ▍")
                                    pop()
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontStyle = FontStyle.Italic,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Tombol alat varian C: kartu putih membulat 20 berbayang; [count] jadi lencana tinta di sudut ikon. */
@Composable
private fun ToolButton(
    icon: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = modifier.heightIn(min = 66.dp).clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box {
                Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                if (count > 0) {
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-7).dp)
                            .size(20.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.background,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun NoticeCard(text: String, container: Color, content: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = container,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = content,
        )
    }
}
