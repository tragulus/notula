package id.tragulus.notula.desktop

import androidx.compose.foundation.BorderStroke
import id.tragulus.notula.desktop.engine.LiveTranscript
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowScope
import id.tragulus.notula.core.NotesFormat
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.desktop.engine.Export
import id.tragulus.notula.desktop.engine.JobKind
import id.tragulus.notula.desktop.engine.JobStatus
import id.tragulus.notula.desktop.engine.Jobs
import id.tragulus.notula.desktop.engine.Player
import id.tragulus.notula.desktop.engine.Recorder
import id.tragulus.notula.desktop.engine.Platform
import id.tragulus.notula.desktop.engine.Recording
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.delay

/**
 * Notula Mac 0.2.16: kerangka jendela ala Claude Duet. Sidebar kiri yang bisa disembunyikan (sembunyikan, cari,
 * mundur/maju; Semua berkas, Proses, lalu rekaman per tanggal dengan ikon berwarna), panel kanan satu kolom dengan judul
 * dan menu tarik-turun, tab Transkrip | Catatan rapat | Ringkasan dalam kartu membulat, dan bilah bawah melayang berisi
 * impor, pemutar audio, dan tombol rekam. Ditambah pil perekam melayang dan ikon di bilah menu macOS.
 */

/** Merah rekam HP (TriferRecording); satu-satunya warna merah di app. */
val RecordRed = Color(0xFFE5484D)

/** Halaman panel kanan. */
sealed interface Page {
    data object All : Page
    data object Jobs : Page
    /** 0.2.17: transkrip live saat merekam. */
    data object Live : Page
    data class Rec(val id: String) : Page
}

// ------------------------------------------------------------------ ikon garis (digambar, tanpa berkas)

@Composable
fun Glyph(size: Dp = 18.dp, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, modifier: Modifier = Modifier, draw: DrawScope.(Color) -> Unit) {
    Canvas(modifier.size(size)) { draw(color) }
}

private fun DrawScope.stroke(c: Color) = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)

val glyphSidebar: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    drawRoundRect(c, Offset(s * 0.1f, s * 0.18f), Size(s * 0.8f, s * 0.64f), CornerRadius(s * 0.14f), style = stroke(c))
    drawLine(c, Offset(s * 0.38f, s * 0.2f), Offset(s * 0.38f, s * 0.8f), strokeWidth = s * 0.09f)
}
val glyphSearch: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    drawCircle(c, s * 0.27f, Offset(s * 0.43f, s * 0.43f), style = stroke(c))
    drawLine(c, Offset(s * 0.63f, s * 0.63f), Offset(s * 0.86f, s * 0.86f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
}
fun glyphChevron(dir: Int): DrawScope.(Color) -> Unit = { c ->
    // dir: -1 kiri, 1 kanan, 0 bawah
    val s = size.minDimension
    val w = s * 0.09f
    when (dir) {
        -1 -> { drawLine(c, Offset(s * 0.62f, s * 0.2f), Offset(s * 0.34f, s * 0.5f), w, StrokeCap.Round); drawLine(c, Offset(s * 0.34f, s * 0.5f), Offset(s * 0.62f, s * 0.8f), w, StrokeCap.Round) }
        1 -> { drawLine(c, Offset(s * 0.38f, s * 0.2f), Offset(s * 0.66f, s * 0.5f), w, StrokeCap.Round); drawLine(c, Offset(s * 0.66f, s * 0.5f), Offset(s * 0.38f, s * 0.8f), w, StrokeCap.Round) }
        else -> { drawLine(c, Offset(s * 0.25f, s * 0.38f), Offset(s * 0.5f, s * 0.64f), w, StrokeCap.Round); drawLine(c, Offset(s * 0.5f, s * 0.64f), Offset(s * 0.75f, s * 0.38f), w, StrokeCap.Round) }
    }
}
val glyphStack: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    val w = s * 0.08f
    for (i in 0..2) {
        val y = s * (0.3f + i * 0.2f)
        drawLine(c, Offset(s * 0.12f, y), Offset(s * 0.5f, y - s * 0.12f), w, StrokeCap.Round)
        drawLine(c, Offset(s * 0.5f, y - s * 0.12f), Offset(s * 0.88f, y), w, StrokeCap.Round)
    }
}
val glyphTasks: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    val w = s * 0.08f
    drawLine(c, Offset(s * 0.1f, s * 0.3f), Offset(s * 0.2f, s * 0.4f), w, StrokeCap.Round)
    drawLine(c, Offset(s * 0.2f, s * 0.4f), Offset(s * 0.36f, s * 0.18f), w, StrokeCap.Round)
    drawCircle(c, s * 0.11f, Offset(s * 0.23f, s * 0.72f), style = Stroke(w))
    drawLine(c, Offset(s * 0.5f, s * 0.3f), Offset(s * 0.9f, s * 0.3f), w, StrokeCap.Round)
    drawLine(c, Offset(s * 0.5f, s * 0.72f), Offset(s * 0.9f, s * 0.72f), w, StrokeCap.Round)
}
val glyphPlus: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    drawLine(c, Offset(s * 0.5f, s * 0.18f), Offset(s * 0.5f, s * 0.82f), s * 0.08f, StrokeCap.Round)
    drawLine(c, Offset(s * 0.18f, s * 0.5f), Offset(s * 0.82f, s * 0.5f), s * 0.08f, StrokeCap.Round)
}
val glyphWave: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    val hs = floatArrayOf(0.3f, 0.6f, 0.9f, 0.5f, 0.75f, 0.35f)
    hs.forEachIndexed { i, h ->
        val x = s * (0.14f + i * 0.144f)
        drawLine(c, Offset(x, s * (0.5f - h * 0.38f)), Offset(x, s * (0.5f + h * 0.38f)), s * 0.085f, StrokeCap.Round)
    }
}
val glyphOpen: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    val w = s * 0.08f
    drawRoundRect(c, Offset(s * 0.14f, s * 0.22f), Size(s * 0.64f, s * 0.64f), CornerRadius(s * 0.1f), style = Stroke(w))
    drawLine(c, Offset(s * 0.5f, s * 0.5f), Offset(s * 0.88f, s * 0.12f), w, StrokeCap.Round)
    drawLine(c, Offset(s * 0.62f, s * 0.12f), Offset(s * 0.88f, s * 0.12f), w, StrokeCap.Round)
    drawLine(c, Offset(s * 0.88f, s * 0.12f), Offset(s * 0.88f, s * 0.38f), w, StrokeCap.Round)
}
val glyphClose: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    drawLine(c, Offset(s * 0.25f, s * 0.25f), Offset(s * 0.75f, s * 0.75f), s * 0.09f, StrokeCap.Round)
    drawLine(c, Offset(s * 0.75f, s * 0.25f), Offset(s * 0.25f, s * 0.75f), s * 0.09f, StrokeCap.Round)
}
val glyphStop: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    drawRoundRect(c, Offset(s * 0.26f, s * 0.26f), Size(s * 0.48f, s * 0.48f), CornerRadius(s * 0.08f))
}
val glyphPause: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    drawRoundRect(c, Offset(s * 0.28f, s * 0.24f), Size(s * 0.15f, s * 0.52f), CornerRadius(s * 0.05f))
    drawRoundRect(c, Offset(s * 0.57f, s * 0.24f), Size(s * 0.15f, s * 0.52f), CornerRadius(s * 0.05f))
}
val glyphMic: DrawScope.(Color) -> Unit = { c ->
    val s = size.minDimension
    val w = s * 0.085f
    drawRoundRect(c, Offset(s * 0.37f, s * 0.12f), Size(s * 0.26f, s * 0.46f), CornerRadius(s * 0.13f))
    drawArc(c, 0f, 180f, false, Offset(s * 0.24f, s * 0.26f), Size(s * 0.52f, s * 0.46f), style = Stroke(w, cap = StrokeCap.Round))
    drawLine(c, Offset(s * 0.5f, s * 0.72f), Offset(s * 0.5f, s * 0.86f), w, StrokeCap.Round)
}

@Composable
fun GlyphButton(draw: DrawScope.(Color) -> Unit, onClick: () -> Unit, enabled: Boolean = true, size: Dp = 32.dp, glyph: Dp = 18.dp, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(size)) {
        Glyph(glyph, if (enabled) tint else tint.copy(alpha = 0.35f), draw = draw)
    }
}

/** Ikon bilah menu macOS: logo "titik dan baris"; titik merah saat merekam. 0.2.19: di Windows berpetak putih agar
 *  terbaca di bilah tugas terang maupun gelap. */
class TrayLogo(private val recording: Boolean, ink: Color, private val tile: Boolean = false) : Painter() {
    private val ink = if (tile) Color(0xFF111111) else ink
    override val intrinsicSize: Size get() = Size(22f, 22f)
    override fun DrawScope.onDraw() {
        val s = size.minDimension
        if (tile) drawRoundRect(Color.White, Offset.Zero, Size(s, s), CornerRadius(s * 0.22f))
        val h = s * 0.12f
        drawCircle(if (recording) RecordRed else ink, s * (if (recording) 0.15f else 0.11f), Offset(s * 0.2f, s * 0.28f))
        drawRoundRect(ink, Offset(s * 0.42f, s * 0.28f - h / 2), Size(s * 0.48f, h), CornerRadius(h / 2))
        drawRoundRect(ink, Offset(s * 0.1f, s * 0.52f - h / 2), Size(s * 0.8f, h), CornerRadius(h / 2))
        drawRoundRect(ink, Offset(s * 0.1f, s * 0.76f - h / 2), Size(s * 0.55f, h), CornerRadius(h / 2))
    }
}

// ------------------------------------------------------------------ sidebar

private val recPalette = listOf(Color(0xFFE0904A), Color(0xFF9B7BE0), Color(0xFFE07BB0), Color(0xFF5B9BE0), Color(0xFF4FB59A), Color(0xFFC9A93E))

/** Warna ikon rekaman (tetap per rekaman), seperti ikon berwarna channel di Duet. Bukan merah. */
fun recColor(id: String): Color = recPalette[Math.floorMod(id.hashCode(), recPalette.size)]

@Composable
private fun NavRow(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(9.dp))
            .background(if (selected) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.09f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Label hari untuk kelompok rekaman: Hari ini, Kemarin, atau tanggal. */
fun dayLabel(ms: Long): String {
    val c = Calendar.getInstance()
    val today = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    c.timeInMillis = ms
    val d = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    c.timeInMillis = System.currentTimeMillis(); c.add(Calendar.DAY_OF_YEAR, -1)
    val yest = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    return when (d) {
        today -> tr("Hari ini", "Today")
        yest -> tr("Kemarin", "Yesterday")
        else -> SimpleDateFormat(tr("EEEE, d MMMM yyyy", "EEEE, MMMM d, yyyy"), idLocale).format(Date(ms))
    }
}

/** Cocokkan pencarian ke judul dan isi transkrip. */
fun matches(rec: Recording, q: String): Boolean {
    if (q.isBlank()) return true
    val d = rec.doc
    return d.meta.title.contains(q, ignoreCase = true) || d.segments.any { it.text.contains(q, ignoreCase = true) } ||
        d.notes.summary.contains(q, ignoreCase = true)
}

@Composable
fun Sidebar(
    recordings: List<Recording>,
    page: Page,
    job: JobStatus?,
    docTick: Int,
    canBack: Boolean,
    canForward: Boolean,
    onGo: (Page) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHide: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    recording: Boolean = false,
) {
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    Column(modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)).padding(horizontal = 10.dp)) {
        Spacer(Modifier.height(if (Platform.isMac) 34.dp else 10.dp)) // tempat tombol jendela macOS (Windows: bilah judul biasa)
        Row(Modifier.fillMaxWidth().padding(start = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(glyphSidebar, onHide)
            GlyphButton(glyphSearch, { searching = !searching; if (!searching) query = "" })
            GlyphButton(glyphChevron(-1), onBack, enabled = canBack)
            GlyphButton(glyphChevron(1), onForward, enabled = canForward)
        }
        if (searching) {
            Surface(shape = RoundedCornerShape(9.dp), color = MaterialTheme.colorScheme.background, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    if (query.isEmpty()) Text(tr("Cari judul atau isi transkrip", "Search titles or transcripts"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (recording) {
            NavRow(
                page == Page.Live, tr("Sedang merekam", "Recording now"), { onGo(Page.Live) },
                { Box(Modifier.size(10.dp).clip(CircleShape).background(RecordRed)) },
            )
        }
        NavRow(page == Page.All, tr("Semua berkas", "All files"), { onGo(Page.All) }, { Glyph(18.dp, MaterialTheme.colorScheme.onSurface, draw = glyphStack) })
        val queued = Jobs.pending.size
        NavRow(
            page == Page.Jobs, tr("Proses", "Jobs"), { onGo(Page.Jobs) },
            { Glyph(18.dp, MaterialTheme.colorScheme.onSurface, draw = glyphTasks) },
            trailing = if (job != null || queued > 0) dot else null,
        )
        val shown = remember(recordings.size, docTick, query) { recordings.filter { matches(it, query) } }
        val grouped = shown.groupBy { dayLabel(it.doc.meta.createdAtEpochMs) }
        LazyColumn(Modifier.weight(1f).padding(top = 6.dp)) {
            if (shown.isEmpty()) item {
                Text(
                    if (query.isBlank()) tr("Belum ada rekaman.", "No recordings yet.") else tr("Tidak ada yang cocok.", "Nothing matches."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp),
                )
            }
            grouped.forEach { (day, list) ->
                item(key = "h-$day") {
                    Text(day, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp))
                }
                items(list, key = { it.id }) { rec ->
                    val running = job?.takeIf { it.recordingId == rec.id }
                    NavRow(
                        page == Page.Rec(rec.id), rec.doc.meta.title, { onGo(Page.Rec(rec.id)) },
                        { Glyph(18.dp, recColor(rec.id), draw = glyphWave) },
                        trailing = if (running == null) null else percent(running.fraction),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            LogoTile(24.dp, animating = job != null || recording)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Kerani", style = MaterialTheme.typography.titleSmall)
                Text(tr("${recordings.size} rekaman", "${recordings.size} recordings") + " · " + formatDuration(recordings.sumOf { it.doc.meta.durationMs }), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            IconButton(onClick = onSettings, modifier = Modifier.size(32.dp)) {
                AppIcon("ic_pengaturan", 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val dot: @Composable () -> Unit = { Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF5B9BE0))) }

private fun percent(f: Float): @Composable () -> Unit = {
    Text("${(f * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ------------------------------------------------------------------ bilah atas panel kanan

data class MenuAction(val label: String, val enabled: Boolean = true, val run: () -> Unit)

@Composable
fun TopBar(
    title: String,
    sidebarOpen: Boolean,
    actions: List<MenuAction>,
    job: JobStatus?,
    canBack: Boolean,
    canForward: Boolean,
    onShowSidebar: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    accent: Color?,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = if (sidebarOpen) 20.dp else 12.dp, end = 16.dp, top = if (Platform.isMac) 34.dp else 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!sidebarOpen) {
            GlyphButton(glyphSidebar, onShowSidebar)
            GlyphButton(glyphChevron(-1), onBack, enabled = canBack)
            GlyphButton(glyphChevron(1), onForward, enabled = canForward)
            Spacer(Modifier.width(8.dp))
        }
        if (accent != null) Glyph(20.dp, accent, draw = glyphWave) else LogoTile(22.dp, animating = job != null)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f, fill = false)) {
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = actions.isNotEmpty()) { open = true }.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (actions.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Glyph(14.dp, MaterialTheme.colorScheme.onSurfaceVariant, draw = glyphChevron(0))
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                actions.forEach { a ->
                    DropdownMenuItem(text = { Text(a.label) }, onClick = { open = false; a.run() }, enabled = a.enabled)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (job != null) {
            Text("${statusLabel(job.kind)} ${(job.fraction * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ bilah bawah melayang

@Composable
fun BottomBar(
    player: Player?,
    posMs: Long,
    onSeek: (Long) -> Unit,
    recState: Recorder.State,
    recMs: Long,
    onImport: () -> Unit,
    onRecord: () -> Unit,
    onPauseRecord: () -> Unit,
    onStopRecord: () -> Unit,
) {
    var dragging by remember(player) { mutableStateOf<Float?>(null) }
    var playing by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player) { while (true) { playing = player?.playing == true; delay(250) } }
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
        ) {
            Row(Modifier.height(56.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlyphButton(glyphPlus, onImport, size = 38.dp, glyph = 22.dp, tint = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(4.dp))
                if (recState != Recorder.State.IDLE) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (recState == Recorder.State.RECORDING) RecordRed else MaterialTheme.colorScheme.onSurfaceVariant))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        (if (recState == Recorder.State.RECORDING) tr("Merekam ", "Recording ") else tr("Dijeda ", "Paused ")) + formatTimestamp(recMs),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                    )
                    GlyphButton(if (recState == Recorder.State.RECORDING) glyphPause else glyphMic, onPauseRecord, size = 38.dp, glyph = 22.dp, tint = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(4.dp))
                    Surface(shape = CircleShape, color = RecordRed, modifier = Modifier.size(40.dp).clickable(onClick = onStopRecord)) {
                        Box(contentAlignment = Alignment.Center) { Glyph(22.dp, Color.White, draw = glyphStop) }
                    }
                } else if (player != null) {
                    IconButton(onClick = { player.toggle(); playing = player.playing }, modifier = Modifier.size(36.dp)) {
                        AppIcon(if (playing) "ic_jeda" else "ic_putar", 18.dp, tint = MaterialTheme.colorScheme.onSurface)
                    }
                    val dur = player.durationMs
                    Text(formatTimestamp(dragging?.toLong() ?: posMs), style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = (dragging ?: posMs.toFloat()).coerceIn(0f, dur.toFloat().coerceAtLeast(1f)),
                        onValueChange = { dragging = it },
                        onValueChangeFinished = { dragging?.let { player.seek(it.toLong()); onSeek(it.toLong()) }; dragging = null },
                        valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.onBackground,
                            activeTrackColor = MaterialTheme.colorScheme.onBackground,
                            inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    )
                    Text(formatTimestamp(dur), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                } else {
                    Text(
                        tr("Rekam rapat, atau seret berkas audio ke jendela ini", "Record a meeting, or drop an audio file on this window"),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                }
                if (recState == Recorder.State.IDLE) {
                    Surface(shape = CircleShape, color = RecordRed, modifier = Modifier.size(40.dp).clickable(onClick = onRecord)) {
                        Box(contentAlignment = Alignment.Center) { Glyph(22.dp, Color.White, draw = glyphMic) }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ isi halaman

/** Lebar isi ala Duet: satu kolom di tengah, paling lebar 820 dp. */
@Composable
fun CenteredColumn(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 820.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 24.dp), content = content)
    }
}

/** Halaman Semua berkas: kartu per rekaman, dikelompokkan per hari. */
@Composable
fun AllFilesPage(recordings: List<Recording>, job: JobStatus?, docTick: Int, onOpen: (Recording) -> Unit) {
    CenteredColumn {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Text(tr("Semua berkas", "All files"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
                Text(
                    tr("${recordings.size} rekaman", "${recordings.size} recordings") + " · " + formatDuration(recordings.sumOf { it.doc.meta.durationMs }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
                if (recordings.isEmpty()) Text(
                    tr("Tekan tombol merah untuk merekam rapat dari mikrofon ${Platform.device}, atau seret berkas M4A, MP3, WAV, atau .notula ke jendela ini.", "Press the red button to record a meeting from the ${Platform.device} microphone, or drop an M4A, MP3, WAV, or .notula file on this window."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
                )
            }
            recordings.groupBy { dayLabel(it.doc.meta.createdAtEpochMs) }.forEach { (day, list) ->
                item(key = "h-$day") { SectionTitle(day, Modifier.padding(top = 10.dp)) }
                items(list, key = { it.id }) { rec ->
                    val doc = remember(rec.id, docTick) { rec.doc }
                    val running = job?.takeIf { it.recordingId == rec.id }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).clickable { onOpen(rec) },
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Glyph(22.dp, recColor(rec.id), draw = glyphWave)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(doc.meta.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val brief = NotesFormat.draftOf(doc.notes).brief
                                Text(
                                    brief.ifBlank { SimpleDateFormat("HH.mm", idLocale).format(Date(doc.meta.createdAtEpochMs)) + " · " + formatDuration(doc.meta.durationMs) },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                                if (running != null) { Spacer(Modifier.height(6.dp)); ThinProgress(running.fraction) }
                            }
                            Spacer(Modifier.width(10.dp))
                            Pill(
                                text = when {
                                    running != null -> statusLabel(running.kind)
                                    Jobs.pending.any { it.first == rec.id } -> tr("Menunggu", "Waiting")
                                    doc.segments.isEmpty() -> tr("Belum ditranskrip", "Not transcribed")
                                    doc.notes.summary.isNotBlank() -> tr("Ada catatan", "Has notes")
                                    else -> tr("Selesai", "Done")
                                },
                                content = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

/** Halaman Proses: yang sedang berjalan dan antrean, dengan Batal. */
@Composable
fun JobsPage(recordings: List<Recording>, job: JobStatus?, onOpen: (Recording) -> Unit) {
    CenteredColumn {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Proses", "Jobs"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
            Text(
                tr("Transkrip, Rapikan, Kenali pembicara, dan Catatan rapat berjalan satu per satu di ${Platform.device} ini. Kemajuan disimpan; bila terhenti, dilanjutkan dari titik terakhir.", "Transcription, Refine, Speaker identification, and Meeting notes run one at a time on this ${Platform.device}. Progress is saved; if stopped, it resumes from the last point."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val byId = recordings.associateBy { it.id }
            if (job == null && Jobs.pending.isEmpty()) {
                Text(tr("Tidak ada proses berjalan.", "Nothing is running."), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
            }
            job?.let { j ->
                val rec = byId[j.recordingId]
                AppCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(rec?.doc?.meta?.title ?: tr("Rekaman", "Recording"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.clickable { rec?.let(onOpen) })
                        Text(j.phase, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ThinProgress(j.fraction)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${(j.fraction * 100).toInt()}%" + (j.etaMs?.let { tr(" · perkiraan sisa ±${formatDuration(it)}", " · about ${formatDuration(it)} left") } ?: ""),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(onClick = { Jobs.cancel(j.recordingId) }, shape = PillShape) { Text(tr("Batal", "Cancel")) }
                        }
                    }
                }
            }
            if (Jobs.pending.isNotEmpty()) {
                SectionTitle(tr("Antrean", "Queue"))
                Jobs.pending.forEach { (id, kind) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(16.dp, recColor(id), draw = glyphWave)
                        Spacer(Modifier.width(10.dp))
                        Text("${kind.label}: ${byId[id]?.doc?.meta?.title ?: id}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Tab Transkrip: gelembung per segmen ala percakapan Duet; segmen yang sedang diputar ditandai. */
@Composable
fun TranscriptPanel(rec: Recording, doc: NotulaDocument, player: Player?, posMs: Long, listState: LazyListState, onSeek: (Long) -> Unit) {
    val names = remember(doc) { doc.speakers.associate { it.id to it.name } }
    if (doc.segments.isEmpty()) {
        AppCard(Modifier.padding(top = 12.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text(tr("Belum ada transkrip", "No transcript yet"), style = MaterialTheme.typography.titleSmall)
                Text(
                    if (rec.wav.exists()) tr("Tekan Transkrip di atas. Transkrip memakai Whisper medium di ${if (Platform.isMac) "GPU Mac" else if (id.tragulus.notula.desktop.engine.NativeLibs.whisperOnGpu) "GPU PC ini" else "CPU PC ini"}; model diunduh saat pertama dipakai.", "Press Transcribe above. Transcription uses Whisper medium on ${if (Platform.isMac) "the Mac GPU" else if (id.tragulus.notula.desktop.engine.NativeLibs.whisperOnGpu) "this PC's GPU" else "this PC's CPU"}; the model downloads on first use.")
                    else tr("Berkas audio tidak ditemukan.", "Audio file not found."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        return
    }
    var renaming by remember(rec.id) { mutableStateOf<Int?>(null) }
    renaming?.let { SpeakerRenameDialog(rec, it) { renaming = null } }
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        items(doc.segments) { seg ->
            val active = player?.playing == true && posMs in seg.startMs until seg.endMs
            val sp = seg.speakerId
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, bottom = 3.dp)) {
                    // 0.3.1: nama pembicara bisa diklik untuk diganti (ikon pensil kecil sebagai petunjuk).
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .then(if (sp != null) Modifier.clickable { renaming = sp } else Modifier)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(sp?.let { recPalette[Math.floorMod(it, recPalette.size)] } ?: MaterialTheme.colorScheme.outline))
                        Spacer(Modifier.width(6.dp))
                        Text(sp?.let { names[it]?.takeIf { n -> n.isNotBlank() } ?: tr("Pembicara ${it + 1}", "Speaker ${it + 1}") } ?: tr("Pembicara", "Speaker"), style = MaterialTheme.typography.labelLarge)
                        if (sp != null) {
                            Spacer(Modifier.width(4.dp))
                            Text("\u270E", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(formatTimestamp(seg.startMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable { player?.seek(seg.startMs); onSeek(seg.startMs) },
                ) {
                    Text(seg.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

/** Tab Ringkasan: info rapat, peserta dengan lama bicara, ringkasan, dan jumlah keputusan/tindak lanjut. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewPanel(rec: Recording, doc: NotulaDocument, onOpenNotes: () -> Unit) {
    val d = remember(doc) { NotesFormat.draftOf(doc.notes) }
    var renaming by remember(rec.id) { mutableStateOf<Int?>(null) }
    renaming?.let { SpeakerRenameDialog(rec, it) { renaming = null } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(tr("Durasi", "Duration"), formatDuration(doc.meta.durationMs))
            StatCard(tr("Segmen", "Segments"), doc.segments.size.toString())
            StatCard(tr("Pembicara", "Speakers"), Export.participants(doc).size.toString())
            StatCard(tr("Keputusan", "Decisions"), d.decisions.size.toString())
            StatCard(tr("Tindak lanjut", "Action items"), d.actions.size.toString())
        }
        AppCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("Ringkasan", "Summary"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (d.brief.isBlank()) {
                    Text(tr("Belum ada ringkasan. Buat catatan rapat dari transkrip di tab Catatan rapat.", "No summary yet. Create meeting notes from the transcript in the Meeting notes tab."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onOpenNotes, shape = PillShape) { Text(tr("Buka Catatan rapat", "Open Meeting notes")) }
                } else {
                    Text(d.brief, style = MaterialTheme.typography.bodyMedium)
                    if (d.topics.isNotEmpty()) Text(
                        tr("Topik: ", "Topics: ") + d.topics.joinToString(" · ") { it.title },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        val talk = remember(doc) {
            doc.segments.filter { it.text.isNotBlank() && it.speakerId != null }.groupBy { it.speakerId!! }
                .mapValues { (_, s) -> s.sumOf { (it.endMs - it.startMs).coerceAtLeast(0) } }
                .entries.sortedByDescending { it.value }
        }
        if (talk.isNotEmpty()) AppCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Peserta dan lama bicara", "Participants and talk time"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                val total = talk.sumOf { it.value }.coerceAtLeast(1)
                Text(tr("Klik nama untuk menggantinya.", "Click a name to rename the speaker."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                talk.forEach { (id, ms) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (Export.speakerName(doc, id) ?: tr("Pembicara", "Speaker")) + " \u270E",
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(150.dp).clip(RoundedCornerShape(6.dp)).clickable { renaming = id },
                        )
                        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth((ms.toFloat() / total).coerceIn(0.02f, 1f)).clip(RoundedCornerShape(4.dp)).background(recPalette[Math.floorMod(id, recPalette.size)]))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("${formatDuration(ms)} · ${ms * 100 / total}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
                    }
                }
            }
        }
        if (d.actions.isNotEmpty()) AppCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("Tindak lanjut", "Action items"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                d.actions.forEachIndexed { i, a ->
                    Text(
                        "${i + 1}. ${a.task}" + (if (a.owner.isNotBlank()) " · ${a.owner}" else "") + (if (a.due.isNotBlank()) " · ${a.due}" else ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.widthIn(min = 120.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ pil perekam melayang

/** Isi pil perekam: tombol rekam/jeda, waktu dan gelombang (area untuk menggeser), berhenti, buka Notula, tutup. */
/** 0.2.17: transkrip langsung saat merekam, seperti layar rekam di HP. */
@Composable
fun LivePage(
    recState: Recorder.State,
    recMs: Long,
    lines: List<LiveTranscript.Line>,
    partial: String,
    status: LiveTranscript.Status,
    lagMs: Long,
    error: String?,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size, partial) {
        val last = lines.size + (if (partial.isNotBlank()) 1 else 0)
        if (last > 0) runCatching { listState.animateScrollToItem(last) }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 820.dp).fillMaxSize().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (recState == Recorder.State.RECORDING) RecordRed else MaterialTheme.colorScheme.outline))
                Spacer(Modifier.width(8.dp))
                Text(
                    when (recState) {
                        Recorder.State.RECORDING -> tr("Merekam ${formatTimestamp(recMs)}", "Recording ${formatTimestamp(recMs)}")
                        Recorder.State.PAUSED -> tr("Dijeda ${formatTimestamp(recMs)}", "Paused ${formatTimestamp(recMs)}")
                        Recorder.State.IDLE -> tr("Tidak sedang merekam", "Not recording")
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.weight(1f))
                if (status == LiveTranscript.Status.LOADING) {
                    LogoTile(20.dp, animating = true)
                    Spacer(Modifier.width(8.dp))
                }
                val hint = when (status) {
                    LiveTranscript.Status.LOADING -> tr("Memuat model transkrip…", "Loading transcription model…")
                    LiveTranscript.Status.NO_MODEL -> tr("Transkrip dibuat setelah rekaman selesai", "Transcript is made after recording")
                    LiveTranscript.Status.ERROR -> tr("Transkrip live berhenti", "Live transcript stopped")
                    LiveTranscript.Status.ACTIVE -> if (lagMs >= 8_000) tr("Mengejar ${lagMs / 1000} dtk", "Catching up ${lagMs / 1000} s") else tr("Transkrip live", "Live transcript")
                    LiveTranscript.Status.OFF -> ""
                }
                Text(hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (status == LiveTranscript.Status.NO_MODEL || status == LiveTranscript.Status.ERROR) {
                AppCard(Modifier.padding(bottom = 8.dp)) {
                    Text(
                        if (status == LiveTranscript.Status.NO_MODEL) tr(
                            "Transkrip live memakai model Cepat (Whisper medium) yang belum terpasang. Rekaman tetap berjalan; transkrip dibuat setelah Berhenti, dan model diunduh saat itu.",
                            "The live transcript uses the Fast model (Whisper medium), which isn't installed yet. Recording continues; the transcript is made after you stop, and the model downloads then.",
                        ) else tr("Transkrip live berhenti (${error ?: "galat"}). Rekaman tetap berjalan; transkrip dibuat setelah Berhenti.", "The live transcript stopped (${error ?: "error"}). Recording continues; the transcript is made after you stop."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                if (lines.isEmpty() && partial.isBlank() && status == LiveTranscript.Status.ACTIVE) item {
                    Text(tr("Mulai bicara; teks muncul di sini.", "Start speaking; text appears here."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(6.dp))
                }
                items(lines) { l ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(formatTimestamp(l.startMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, bottom = 3.dp))
                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text(l.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                        }
                    }
                }
                if (partial.isNotBlank()) item {
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 5.dp)) {
                        Text(partial, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = FontStyle.Italic, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
fun WindowScope.RecorderPill(
    state: Recorder.State,
    elapsedMs: Long,
    levels: FloatArray,
    warning: String?,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onOpenMain: () -> Unit,
    onHide: () -> Unit,
    liveText: String = "",
    liveIsPartial: Boolean = false,
) {
    Column(Modifier.fillMaxSize()) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().height(64.dp),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = CircleShape,
                color = if (state == Recorder.State.PAUSED) MaterialTheme.colorScheme.surfaceVariant else RecordRed,
                border = if (state == Recorder.State.PAUSED) BorderStroke(2.dp, RecordRed) else null,
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onToggle),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when (state) {
                        Recorder.State.RECORDING -> Glyph(20.dp, Color.White, draw = glyphPause)
                        Recorder.State.PAUSED -> Glyph(20.dp, RecordRed, draw = glyphMic)
                        Recorder.State.IDLE -> Glyph(20.dp, Color.White, draw = glyphMic)
                    }
                }
            }
            WindowDraggableArea(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(78.dp)) {
                        Text(formatTimestamp(elapsedMs), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(
                            when {
                                warning != null -> tr("Cek izin mikrofon", "Check mic permission")
                                state == Recorder.State.RECORDING -> tr("Merekam", "Recording")
                                state == Recorder.State.PAUSED -> tr("Dijeda", "Paused")
                                else -> tr("Siap merekam", "Ready")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (warning != null) RecordRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    val barColor = if (state == Recorder.State.RECORDING) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                    Canvas(Modifier.weight(1f).height(30.dp)) {
                        val n = levels.size
                        val step = size.width / n
                        for (i in 0 until n) {
                            val h = (levels[i] * size.height).coerceAtLeast(size.height * 0.08f)
                            val x = i * step + step / 2
                            drawLine(barColor, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), strokeWidth = step * 0.55f, cap = StrokeCap.Round)
                        }
                    }
                }
            }
            GlyphButton(glyphStop, onStop, enabled = state != Recorder.State.IDLE, size = 34.dp, glyph = 20.dp, tint = MaterialTheme.colorScheme.onSurface)
            GlyphButton(glyphOpen, onOpenMain, size = 34.dp, glyph = 17.dp)
            GlyphButton(glyphClose, onHide, size = 30.dp, glyph = 15.dp)
        }
    }
    // 0.2.17: kalimat terakhir transkrip live, ringkas di bawah pil.
    if (liveText.isNotBlank()) {
        Spacer(Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenMain),
        ) {
            Text(
                liveText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (liveIsPartial) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                fontStyle = if (liveIsPartial) FontStyle.Italic else FontStyle.Normal,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
    }
}

/** Ruang kosong kecil untuk tombol rekam ganda (dipakai bila perlu). */
@Composable
fun MirroredBack(content: @Composable () -> Unit) = Box(Modifier.graphicsLayer(scaleX = -1f)) { content() }

/** Garis tepi tipis untuk kotak isi. */
fun Modifier.hairline(shape: RoundedCornerShape = RoundedCornerShape(16.dp)): Modifier = this.then(Modifier.border(1.dp, Color.Gray.copy(alpha = 0.2f), shape))


/**
 * Notula 0.3.1: dialog ganti nama pembicara. Berlaku untuk semua ucapan pembicara itu, catatan rapat, ekspor, dan ikut
 * tersinkron ke HP. Nama yang pernah dipakai di rekaman lain bisa dipilih langsung; kosong = kembali ke "Pembicara N".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeakerRenameDialog(rec: Recording, speakerId: Int, onDismiss: () -> Unit) {
    val current = remember(rec.id, speakerId) { rec.doc.speakers.firstOrNull { it.id == speakerId }?.name.orEmpty() }
    var text by remember(rec.id, speakerId) {
        mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(current, androidx.compose.ui.text.TextRange(0, current.length)))
    }
    val used = remember(rec.id) {
        id.tragulus.notula.desktop.engine.SpeakerNames.used(id.tragulus.notula.desktop.engine.DeskSync.list(), exclude = rec.id)
    }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    fun save(name: String) {
        id.tragulus.notula.desktop.engine.SpeakerNames.rename(rec, speakerId, name)
        onDismiss()
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Ganti nama Pembicara ${speakerId + 1}", "Rename Speaker ${speakerId + 1}")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(tr("Nama", "Name")) },
                    placeholder = { Text(tr("Pembicara ${speakerId + 1}", "Speaker ${speakerId + 1}")) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                            (e.key == androidx.compose.ui.input.key.Key.Enter || e.key == androidx.compose.ui.input.key.Key.NumPadEnter)
                        ) { save(text.text); true } else false
                    },
                )
                val q = text.text.trim()
                val options = used.filter { q.isEmpty() || q == current || it.contains(q, ignoreCase = true) }.filter { it != q }.take(12)
                if (options.isNotEmpty()) {
                    Text(tr("Pernah dipakai", "Used before"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { n ->
                            androidx.compose.material3.SuggestionChip(onClick = { save(n) }, label = { Text(n) })
                        }
                    }
                }
                Text(
                    tr(
                        "Berlaku untuk semua ucapan pembicara ini, catatan rapat, dan ekspor, dan ikut tersinkron ke HP. Kosongkan untuk kembali ke \"Pembicara ${speakerId + 1}\".",
                        "Applies to everything this speaker said, the meeting notes and exports, and syncs to the phone. Leave empty to go back to \"Speaker ${speakerId + 1}\".",
                    ),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { save(text.text) }) { Text(tr("Simpan", "Save")) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(tr("Batal", "Cancel")) } },
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
