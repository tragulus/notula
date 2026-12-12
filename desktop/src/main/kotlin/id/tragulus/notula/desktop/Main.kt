package id.tragulus.notula.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberDialogState
import androidx.compose.ui.window.rememberWindowState
import com.nousfercorp.triferNoter.ui.theme.TriferNoterTheme
import id.tragulus.notula.core.ActionItem
import id.tragulus.notula.core.NotesFormat
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.NotulaFile
import id.tragulus.notula.desktop.engine.Export
import id.tragulus.notula.desktop.engine.JobKind
import id.tragulus.notula.desktop.engine.JobStatus
import id.tragulus.notula.desktop.engine.Jobs
import id.tragulus.notula.desktop.engine.Library
import id.tragulus.notula.desktop.engine.Log
import id.tragulus.notula.desktop.engine.MacModel
import id.tragulus.notula.desktop.engine.Notes
import id.tragulus.notula.desktop.engine.Paths
import id.tragulus.notula.desktop.engine.Player
import id.tragulus.notula.desktop.engine.Recording
import id.tragulus.notula.desktop.engine.SelfTest
import id.tragulus.notula.desktop.engine.Settings
import id.tragulus.notula.desktop.engine.Update
import kotlinx.coroutines.delay
import java.awt.FileDialog
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/**
 * Notula Mac: jendela tiga kolom (daftar berkas | transkrip + pemutar | catatan rapat).
 * Rekaman disimpan di pustaka (~/Library/Application Support/Notula), jadi tetap ada saat app dibuka lagi.
 * Transkrip, Rapikan, dan Kenali pembicara berjalan di Mac sendiri (whisper.cpp + Metal, sherpa-onnx).
 * Notula Mac 0.2.15: tema, huruf, bentuk, ikon, dan label sama dengan HP (tema disalin dari :app saat build); merah hanya
 * untuk rekam. Catatan rapat (Pembahasan, Keputusan, Tindak lanjut) bisa dibuat offline dan disunting seperti di HP.
 */

private val idLocale = Locale.forLanguageTag("id-ID")

fun main(args: Array<String>) {
    // Uji asap di CI: pustaka native termuat dan konversi audio jalan di app yang sudah dipaketkan.
    if (args.firstOrNull() == "--selftest") kotlin.system.exitProcess(SelfTest.run(args.drop(1)))
    notulaApp()
}

private fun notulaApp() = application {
    var theme by remember { mutableStateOf(Settings.theme) }
    val recordings = remember { mutableStateListOf<Recording>() }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var exportRec by remember { mutableStateOf<Recording?>(null) }
    var docTick by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<JobStatus?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var updateState by remember { mutableStateOf<String?>(null) }
    var updateAvailable by remember { mutableStateOf<Update.Result.Available?>(null) }

    remember {
        Log.write("app", "Notula Mac ${Paths.version} dibuka; ${System.getProperty("os.name")} ${System.getProperty("os.version")} ${System.getProperty("os.arch")}")
        recordings.addAll(Library.loadAll())
        selectedId = recordings.firstOrNull()?.id
        Jobs.onChanged = { SwingUtilities.invokeLater { docTick++ } }
        Jobs.resumeAfterStart(recordings.toList())
        // Periksa Apple Intelligence sekali di latar, agar tombol catatan tahu mesin yang akan dipakai.
        thread(name = "notula-apple", isDaemon = true) { Notes.appleStatus(); SwingUtilities.invokeLater { docTick++ } }
        true
    }
    LaunchedEffect(Unit) {
        while (true) {
            job = Jobs.status
            Jobs.lastError?.let { message = it; Jobs.lastError = null }
            delay(300)
        }
    }

    fun importFiles(files: List<File>) {
        val ok = files.filter { it.extension.lowercase() in Library.audioExt + NotulaFile.EXTENSION }
        if (ok.isEmpty()) return
        message = "Mengimpor ${ok.size} berkas…"
        thread(name = "notula-impor") {
            for (f in ok) {
                runCatching { Library.import(f) }
                    .onSuccess { rec ->
                        SwingUtilities.invokeLater {
                            recordings.add(0, rec)
                            selectedId = rec.id
                            message = ""
                        }
                    }
                    .onFailure { e ->
                        Log.write("impor", "gagal ${f.name}: ${e.message}")
                        SwingUtilities.invokeLater { message = "Gagal membuka ${f.name}: ${e.message}" }
                    }
            }
        }
    }

    fun checkUpdate() {
        updateState = "Memeriksa pembaruan…"
        thread(name = "notula-pembaruan") {
            val r = Update.checkLatest()
            SwingUtilities.invokeLater {
                when (r) {
                    is Update.Result.UpToDate -> { updateAvailable = null; updateState = "Notula ${Paths.version} sudah terbaru." }
                    is Update.Result.Available -> { updateAvailable = r; updateState = "Versi ${r.version} tersedia." }
                    is Update.Result.NoDmg -> { updateAvailable = null; updateState = "Versi ${r.version} ada, tetapi berkas Mac-nya belum diunggah." }
                    is Update.Result.Failed -> { updateAvailable = null; updateState = "Gagal memeriksa: ${r.message}" }
                }
            }
        }
    }

    fun installUpdate(a: Update.Result.Available) {
        updateState = "Mengunduh ${a.name}…"
        thread(name = "notula-pembaruan") {
            runCatching {
                Update.downloadAndOpen(a) { done, total ->
                    SwingUtilities.invokeLater {
                        updateState = "Mengunduh ${a.name} ${done / 1_000_000}" + (if (total > 0) "/${total / 1_000_000}" else "") + " MB…"
                    }
                    true
                }
            }.onSuccess {
                SwingUtilities.invokeLater {
                    updateState = "DMG dibuka. Tutup Notula, lalu seret Notula ke Applications (Ganti)."
                }
            }.onFailure { e -> SwingUtilities.invokeLater { updateState = "Unduhan gagal: ${e.message}" } }
        }
    }

    fun openImportDialog(window: ComposeWindow) {
        val dialog = FileDialog(window, "Impor audio", FileDialog.LOAD)
        dialog.isMultipleMode = true
        dialog.isVisible = true
        importFiles(dialog.files?.toList().orEmpty())
    }

    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val appIcon = remember {
        runCatching { BitmapPainter(ImageIO.read(SelfTest::class.java.getResourceAsStream("/notula-icon.png")).toComposeImageBitmap()) }.getOrNull()
    }
    TriferNoterTheme(darkTheme = dark) {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Notula ${Paths.version}",
            icon = appIcon,
            state = rememberWindowState(width = 1320.dp, height = 840.dp),
        ) {
            val selected = recordings.firstOrNull { it.id == selectedId }
            MenuBar {
                Menu("Berkas") {
                    Item("Impor audio…", onClick = { openImportDialog(window) })
                    Item("Ekspor…", enabled = selected != null, onClick = { exportRec = selected })
                    Item("Ekspor .notula…", enabled = selected != null, onClick = {
                        val rec = selected ?: return@Item
                        val dialog = FileDialog(window, "Ekspor rekaman", FileDialog.SAVE)
                        dialog.file = rec.doc.meta.title + ".notula"
                        dialog.isVisible = true
                        val name = dialog.file ?: return@Item
                        val out = File(dialog.directory, if (name.endsWith(".notula")) name else "$name.notula")
                        thread { runCatching { rec.export(out) }.onFailure { e -> SwingUtilities.invokeLater { message = "Ekspor gagal: ${e.message}" } } }
                    })
                    Item("Hapus rekaman", enabled = selected != null && !Jobs.isBusy(selected.id), onClick = {
                        val rec = selected ?: return@Item
                        Library.delete(rec)
                        recordings.remove(rec)
                        selectedId = recordings.firstOrNull()?.id
                    })
                    Separator()
                    Item("Keluar", onClick = ::exitApplication)
                }
                Menu("Notula") {
                    Item("Pengaturan…", onClick = { showSettings = true })
                    Item("Cek Pembaruan…", onClick = { showSettings = true; checkUpdate() })
                }
                Menu("Tampilan") {
                    Item("Tema: Ikuti sistem", onClick = { theme = "system"; Settings.theme = "system" })
                    Item("Tema: Terang", onClick = { theme = "light"; Settings.theme = "light" })
                    Item("Tema: Gelap", onClick = { theme = "dark"; Settings.theme = "dark" })
                }
            }
            remember {
                window.dropTarget = DropTarget(window, object : DropTargetAdapter() {
                    override fun drop(event: DropTargetDropEvent) {
                        event.acceptDrop(DnDConstants.ACTION_COPY)
                        val files = runCatching {
                            @Suppress("UNCHECKED_CAST")
                            event.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
                        }.getOrDefault(emptyList())
                        importFiles(files)
                        event.dropComplete(true)
                    }
                })
                true
            }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        FileListColumn(
                            recordings, selectedId, job, docTick,
                            onSelect = { selectedId = it.id },
                            onImport = { openImportDialog(window) },
                            onSettings = { showSettings = true },
                            modifier = Modifier.width(320.dp).fillMaxHeight(),
                        )
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        TranscriptColumn(selected, job, docTick, onExport = { exportRec = selected }, modifier = Modifier.weight(1f).fillMaxHeight())
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NotesColumn(selected, job, docTick, onSaved = { docTick++ }, modifier = Modifier.width(380.dp).fillMaxHeight())
                    }
                    if (notice.isNotBlank()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(notice, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                TextButton(onClick = { notice = "" }) { Text("Tutup") }
                            }
                        }
                    }
                    if (message.isNotBlank()) {
                        Surface(color = MaterialTheme.colorScheme.errorContainer) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                                TextButton(onClick = { message = "" }) { Text("Tutup") }
                            }
                        }
                    }
                }
            }
            exportRec?.let { rec ->
                ExportDialog(
                    rec,
                    onDismiss = { exportRec = null },
                    onExport = { format, withTranscript ->
                        exportRec = null
                        val dialog = FileDialog(window, "Ekspor", FileDialog.SAVE)
                        dialog.file = Export.fileName(rec.doc.meta.title, format.ext)
                        dialog.isVisible = true
                        val name = dialog.file
                        if (name != null) {
                            val out = File(dialog.directory, if (name.endsWith(".${format.ext}", ignoreCase = true)) name else "$name.${format.ext}")
                            notice = "Mengekspor ${out.name}…"
                            thread {
                                runCatching { Export.write(rec, format, withTranscript, out) }
                                    .onSuccess { SwingUtilities.invokeLater { notice = "Tersimpan: ${out.name} (di ${out.parentFile.name})" } }
                                    .onFailure { e ->
                                        Log.write("ekspor", "gagal ${format.name}: ${e.message}")
                                        SwingUtilities.invokeLater { notice = ""; message = "Ekspor gagal: ${e.message}" }
                                    }
                            }
                        }
                    },
                )
            }
            if (showSettings) {
                SettingsWindow(
                    theme = theme,
                    onTheme = { theme = it; Settings.theme = it },
                    updateState = updateState,
                    updateAvailable = updateAvailable,
                    onCheckUpdate = ::checkUpdate,
                    onInstallUpdate = ::installUpdate,
                    onClose = { showSettings = false; docTick++ },
                )
            }
        }
    }
}

/** Logo HP di petak putih (titik merah dan baris hitam tetap terbaca di mode gelap). */
@Composable
private fun LogoTile(size: androidx.compose.ui.unit.Dp) {
    Surface(shape = RoundedCornerShape(size * 0.22f), color = Color.White, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) { AppLogo(size * 1.5f) }
    }
}

@Composable
private fun FileListColumn(
    recordings: List<Recording>,
    selectedId: String?,
    job: JobStatus?,
    docTick: Int,
    onSelect: (Recording) -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoTile(26.dp)
            Spacer(Modifier.width(10.dp))
            Text("Notula", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onSettings, modifier = Modifier.size(36.dp)) {
                AppIcon("ic_pengaturan", 19.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Semua berkas", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                if (recordings.isNotEmpty()) {
                    val total = remember(recordings.size, docTick) { recordings.sumOf { it.doc.meta.durationMs } }
                    Text(
                        "${recordings.size} rekaman · ${formatDuration(total)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                IconButton(onClick = onImport) { AppIcon("ic_impor", 20.dp) }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (recordings.isEmpty()) {
            Text(
                "Seret berkas M4A, MP3, WAV, atau .notula ke jendela ini, atau tekan tombol impor.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        val dayFormat = remember { SimpleDateFormat("EEEE, d MMMM yyyy", idLocale) }
        val rowDate = remember { SimpleDateFormat("d MMM, HH.mm", idLocale) }
        val grouped = recordings.groupBy { dayFormat.format(Date(it.doc.meta.createdAtEpochMs)) }
        LazyColumn {
            grouped.forEach { (day, itemsOfDay) ->
                item(key = "h-$day") { SectionTitle(day, Modifier.padding(top = 10.dp)) }
                items(itemsOfDay, key = { it.id }) { rec ->
                    val doc = remember(rec.id, docTick) { rec.doc }
                    val running = job?.takeIf { it.recordingId == rec.id }
                    val isSel = rec.id == selectedId
                    Column(
                        Modifier.fillMaxWidth()
                            .background(if (isSel) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable { onSelect(rec) }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(doc.meta.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "${rowDate.format(Date(doc.meta.createdAtEpochMs))} · ${formatDuration(doc.meta.durationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Pill(
                                text = when {
                                    running != null -> statusLabel(running.kind)
                                    Jobs.pending.any { it.first == rec.id } -> "Menunggu"
                                    doc.segments.isEmpty() -> "Belum ditranskrip"
                                    else -> "Selesai"
                                },
                                content = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (running != null) {
                            Text("${running.kind.label} ${(running.fraction * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ThinProgress(running.fraction)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

private fun statusLabel(kind: JobKind) = when (kind) {
    JobKind.TRANSCRIBE -> "Mentranskrip"
    JobKind.REFINE -> "Merapikan"
    JobKind.SPEAKERS -> "Mengenali pembicara"
    JobKind.NOTES -> "Membuat catatan"
}

@Composable
private fun ThinProgress(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().height(4.dp),
        color = MaterialTheme.colorScheme.onBackground,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

@Composable
private fun TranscriptColumn(rec: Recording?, job: JobStatus?, docTick: Int, onExport: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 28.dp, vertical = 20.dp)) {
        if (rec == null) {
            Text("Pilih berkas di sebelah kiri.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val doc = remember(rec.id, docTick) { rec.doc }
        Text(doc.meta.title, style = MaterialTheme.typography.headlineSmall)
        Text(
            SimpleDateFormat("d MMMM yyyy, HH.mm", idLocale).format(Date(doc.meta.createdAtEpochMs)) + " · " + formatDuration(doc.meta.durationMs) +
                (if (doc.segments.isNotEmpty()) " · ${doc.segments.size} segmen" else ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(14.dp))

        val running = job?.takeIf { it.recordingId == rec.id }
        val queued = Jobs.pending.filter { it.first == rec.id }.map { it.second }
        if (running != null || queued.isNotEmpty()) {
            ProgressCard(running, queued, onCancel = { Jobs.cancel(rec.id) })
            Spacer(Modifier.height(12.dp))
        }
        val busy = running != null || queued.isNotEmpty()
        val hasAudio = rec.wav.exists()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun label(kind: JobKind, base: String): String {
                val f = Jobs.savedFraction(rec, kind)
                return if (f > 0f) "Lanjutkan ${kind.label.lowercase()} (${(f * 100).toInt()}%)" else base
            }
            Button(onClick = { Jobs.enqueue(rec, JobKind.TRANSCRIBE) }, enabled = hasAudio && !busy, shape = PillShape, modifier = Modifier.height(44.dp)) {
                Text(label(JobKind.TRANSCRIBE, if (doc.segments.isEmpty()) "Transkrip" else "Transkrip ulang"))
            }
            OutlinedButton(onClick = { Jobs.enqueue(rec, JobKind.REFINE) }, enabled = hasAudio && !busy, shape = PillShape, modifier = Modifier.height(44.dp)) {
                Text(label(JobKind.REFINE, "Rapikan"))
            }
            OutlinedButton(
                onClick = { Jobs.enqueue(rec, JobKind.SPEAKERS) },
                enabled = hasAudio && !busy && doc.segments.isNotEmpty(),
                shape = PillShape,
                modifier = Modifier.height(44.dp),
            ) { Text(label(JobKind.SPEAKERS, "Kenali pembicara")) }
            OutlinedButton(onClick = onExport, shape = PillShape, modifier = Modifier.height(44.dp)) {
                AppIcon("ic_ekspor", size = 18.dp, tint = LocalContentColor.current)
                Spacer(Modifier.width(6.dp))
                Text("Ekspor")
            }
        }
        if (!busy && doc.segments.isEmpty() && hasAudio) {
            Text(
                "Transkrip memakai Whisper medium di GPU Mac. Model (±${MacModel.FAST.approxBytes / 1_000_000} MB) diunduh saat pertama dipakai.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (!hasAudio) {
            Text("Berkas audio tidak ditemukan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(10.dp))
        SectionTitle("Transkrip")

        val player = remember(rec.id) { if (hasAudio) Player(rec.wav) else null }
        DisposableEffect(rec.id) { onDispose { player?.close() } }
        var posMs by remember(rec.id) { mutableStateOf(0L) }
        LaunchedEffect(rec.id) {
            while (true) {
                posMs = player?.positionMs ?: 0L
                delay(200)
            }
        }

        val names = doc.speakers.associate { it.id to it.name }
        val listState = rememberLazyListState()
        // 0.2.16: menit asal di catatan rapat memutar audio dari titik itu dan menggulir transkrip ke sana.
        val req = seekRequest
        LaunchedEffect(req) {
            if (req != null && req.first == rec.id) {
                player?.seek(req.second)
                if (player != null && !player.playing) player.play()
                posMs = req.second
                val idx = doc.segments.indexOfLast { it.startMs <= req.second }.coerceAtLeast(0)
                if (doc.segments.isNotEmpty()) listState.animateScrollToItem(idx)
                seekRequest = null
            }
        }
        if (doc.segments.isEmpty()) {
            Text(
                "Belum ada transkrip untuk rekaman ini.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(top = 6.dp),
            )
        } else {
            LazyColumn(Modifier.weight(1f), state = listState) {
                items(doc.segments) { seg ->
                    val active = posMs in seg.startMs until seg.endMs && player?.playing == true
                    Column(
                        Modifier.fillMaxWidth()
                            .background(if (active) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { player?.seek(seg.startMs); posMs = seg.startMs }
                            .padding(vertical = 8.dp, horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(seg.speakerId?.let { names[it] } ?: "Pembicara", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(8.dp))
                            Text(formatTimestamp(seg.startMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(seg.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PlayerBar(player, posMs) { posMs = it }
    }
}

@Composable
private fun ProgressCard(running: JobStatus?, queued: List<JobKind>, onCancel: () -> Unit) {
    AppCard(container = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(running?.phase ?: "Menunggu giliran", style = MaterialTheme.typography.titleSmall)
                    val extra = buildList {
                        running?.let { add("${(it.fraction * 100).toInt()}%") }
                        running?.etaMs?.let { add("perkiraan sisa ±${formatDuration(it)}") }
                        if (queued.isNotEmpty()) add("berikutnya: " + queued.joinToString { it.label })
                    }
                    if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onCancel, shape = PillShape) { Text("Batal") }
            }
            ThinProgress(running?.fraction ?: 0f)
            Text(
                "Kemajuan disimpan berkala. Bila dibatalkan atau Mac mati, proses dilanjutkan dari titik terakhir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlayerBar(player: Player?, posMs: Long, onSeek: (Long) -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    var dragging by remember(player) { mutableStateOf<Float?>(null) }
    var playing by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (true) { playing = player?.playing == true; delay(250) }
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = CircleShape,
            color = if (player != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(44.dp),
        ) {
            IconButton(onClick = { player?.toggle(); playing = player?.playing == true }, enabled = player != null) {
                AppIcon(if (playing) "ic_jeda" else "ic_putar", 20.dp, tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
        val dur = player?.durationMs ?: 0L
        Text(formatTimestamp(dragging?.toLong() ?: posMs), style = MaterialTheme.typography.labelMedium)
        Slider(
            value = (dragging ?: posMs.toFloat()).coerceIn(0f, dur.toFloat().coerceAtLeast(1f)),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player?.seek(it.toLong()); onSeek(it.toLong()) }; dragging = null },
            valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
            enabled = player != null,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onBackground,
                activeTrackColor = MaterialTheme.colorScheme.onBackground,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(if (player == null) "Tidak ada audio" else formatTimestamp(dur), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 0.2.16: permintaan putar dari catatan rapat ke kolom transkrip: (id rekaman, milidetik). */
private var seekRequest by mutableStateOf<Pair<String, Long>?>(null)

/** Satu tindak lanjut di form sunting (sama dengan kartu Tugas/Penanggung jawab/Tenggat di HP). */
private data class EditAction(val task: String, val owner: String, val due: String, val done: Boolean = false, val atMs: Long? = null)

private fun toEdit(a: ActionItem): EditAction {
    val x = NotesFormat.action(a)
    return EditAction(x.task, x.owner, x.due, a.done, x.atMs)
}

private fun fromEdit(e: EditAction): ActionItem {
    val p = NotesFormat.splitCite(e.task)
    return ActionItem(text = p.text + NotesFormat.cite(p.atMs ?: e.atMs), owner = e.owner.trim(), dueText = e.due.trim(), done = e.done)
}

/** Menit asal kecil yang bisa ditekan: memutar audio dari titik itu. */
@Composable
private fun CiteChip(recId: String, atMs: Long?) {
    if (atMs == null) return
    Text(
        NotesFormat.stamp(atMs),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(PillShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
            .clickable { seekRequest = recId to atMs }
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Satu butir: tanda (• atau nomor), teks, lalu menit asal. */
@Composable
private fun NoteLine(recId: String, mark: String, text: String, atMs: Long?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(mark, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(22.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (atMs != null) {
            Spacer(Modifier.width(6.dp))
            CiteChip(recId, atMs)
        }
    }
}

@Composable
private fun NoteHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
}

/** Catatan rapat tersusun rapi ala dokumen Markdown: ringkasan, pembahasan per topik, keputusan, tabel tindak lanjut. */
@Composable
private fun NotesView(rec: Recording, doc: NotulaDocument) {
    val d = NotesFormat.draftOf(doc.notes)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (d.brief.isNotBlank()) {
        NoteHeading("Ringkasan")
        Text(d.brief, style = MaterialTheme.typography.bodyMedium)
    }
    if (d.topics.isNotEmpty()) {
        NoteHeading("Pembahasan")
        d.topics.forEachIndexed { i, t ->
            Text("${i + 1}. ${t.title}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
            t.points.forEach { p -> NoteLine(rec.id, "•", p.text, p.atMs) }
        }
    }
    NoteHeading("Keputusan")
    if (d.decisions.isEmpty()) Text("Tidak ada keputusan yang tercatat.", style = MaterialTheme.typography.bodySmall, color = muted)
    d.decisions.forEachIndexed { i, p -> NoteLine(rec.id, "${i + 1}.", p.text, p.atMs) }
    NoteHeading("Tindak lanjut")
    if (d.actions.isEmpty()) Text("Tidak ada tindak lanjut yang tercatat.", style = MaterialTheme.typography.bodySmall, color = muted)
    else Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp))) {
        val w = floatArrayOf(0.46f, 0.24f, 0.18f, 0.12f)
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 6.dp)) {
            listOf("Apa", "Siapa", "Tenggat", "").forEachIndexed { i, h ->
                Text(h, style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.weight(w[i]))
            }
        }
        d.actions.forEachIndexed { i, a ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.Top) {
                Text(a.task, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(w[0]).padding(end = 6.dp))
                Text(a.owner.ifBlank { "–" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(w[1]).padding(end = 6.dp))
                Text(a.due.ifBlank { "–" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(w[2]).padding(end = 6.dp))
                Box(Modifier.weight(w[3])) { CiteChip(rec.id, a.atMs) }
            }
        }
    }
}

/** Kolom kanan: Catatan rapat. Bisa dibuat offline dari transkrip, dibaca rapi (Lihat), lalu disunting (Sunting). */
@Composable
private fun NotesColumn(rec: Recording?, job: JobStatus?, docTick: Int, onSaved: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Catatan rapat")
        if (rec == null) {
            Text("Pilih berkas untuk melihat catatannya.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val doc = remember(rec.id, docTick) { rec.doc }
        val notes = doc.notes
        val draft = remember(rec.id, docTick) { Notes.isDraft(rec) }
        val running = job?.takeIf { it.recordingId == rec.id && it.kind == JobKind.NOTES }
        val busy = Jobs.isBusy(rec.id)
        val hasNotes = notes.summary.isNotBlank() || notes.decisions.isNotEmpty() || notes.actionItems.isNotEmpty()
        var confirmReplace by remember(rec.id) { mutableStateOf(false) }
        var mode by remember(rec.id) { mutableStateOf("lihat") }

        // Mesin yang akan dipakai, dari Pengaturan dan status Apple Intelligence yang sudah diperiksa.
        val choice = Notes.Engine.of(Settings.notesEngine)
        val apple = Notes.appleStatusCached
        val engine = when (choice) {
            Notes.Engine.AUTO -> if (apple == "tersedia") Notes.Engine.APPLE else Notes.Engine.QWEN
            else -> choice
        }
        Button(
            onClick = { if (hasNotes && !draft) confirmReplace = true else Jobs.enqueue(rec, JobKind.NOTES) },
            enabled = doc.segments.isNotEmpty() && !busy,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            AppIcon("ic_catatan", 18.dp, tint = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(8.dp))
            Text(if (hasNotes) "Buat ulang catatan rapat" else "Buat catatan rapat")
        }
        Text(
            when {
                doc.segments.isEmpty() -> "Transkrip dulu. Catatan dibuat dari transkrip."
                engine == Notes.Engine.APPLE -> "Dibuat di Mac ini tanpa internet dengan Apple Intelligence."
                else -> "Dibuat di Mac ini tanpa internet dengan ${engine.label}." +
                    (engine.model?.takeIf { !it.installed }?.let { m -> " Model (±${String.format(idLocale, "%.1f", m.approxBytes / 1e9)} GB) diunduh sekali saat pertama dipakai." } ?: "")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (running != null) {
            Text(running.phase, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ThinProgress(running.fraction)
        }
        if (confirmReplace) {
            AlertDialog(
                onDismissRequest = { confirmReplace = false },
                title = { Text("Buat ulang catatan rapat?") },
                text = { Text("Catatan yang sudah Anda sunting akan diganti dengan draf baru dari transkrip.") },
                confirmButton = { TextButton(onClick = { confirmReplace = false; Jobs.enqueue(rec, JobKind.NOTES) }) { Text("Buat ulang") } },
                dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Batal") } },
            )
        }
        if (draft && hasNotes) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Draf AI", content = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "Periksa dulu. Tekan menit untuk mendengar bagian itu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Divider()
        Text(doc.meta.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            Export.dateText(doc) + " · " + Export.durationText(doc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val participants = Export.participants(doc)
        Text(
            if (participants.isEmpty()) "Peserta: belum dikenali. Tekan Kenali pembicara." else "Peserta: " + participants.joinToString(", "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (hasNotes) Segmented(listOf("lihat" to "Lihat", "sunting" to "Sunting"), mode, modifier = Modifier.padding(top = 4.dp)) { mode = it }

        if (hasNotes && mode == "lihat") {
            NotesView(rec, doc)
            return@Column
        }
        if (!hasNotes) Text(
            "Belum ada catatan. Buat dari transkrip, atau tulis sendiri di bawah.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Form sunting; kunci pada isi catatan agar draf baru dari AI langsung tampil.
        key(rec.id, notes) {
            val start = remember { NotesFormat.draftOf(notes) }
            var brief by remember { mutableStateOf(start.brief) }
            var topics by remember { mutableStateOf(NotesFormat.summaryMarkdown("", start.topics)) }
            var decisions by remember { mutableStateOf(start.decisions.joinToString("\n") { it.text + NotesFormat.cite(it.atMs) }) }
            val actions = remember { mutableStateListOf<EditAction>().apply { addAll(notes.actionItems.map(::toEdit)) } }
            var dirty by remember { mutableStateOf(false) }

            OutlinedTextField(
                value = brief, onValueChange = { brief = it; dirty = true },
                label = { Text("Ringkasan") }, minLines = 2, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = topics, onValueChange = { topics = it; dirty = true },
                label = { Text("Pembahasan") }, minLines = 4, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Tulis ### Judul topik, lalu satu poin per baris diawali -. Menit seperti [12:34] boleh di akhir.") },
            )
            OutlinedTextField(
                value = decisions, onValueChange = { decisions = it; dirty = true },
                label = { Text("Keputusan") }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Satu keputusan per baris.") },
            )
            Text("Tindak lanjut", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
            actions.forEachIndexed { i, a ->
                AppCard(container = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}.", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(8.dp))
                            CiteChip(rec.id, a.atMs)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { actions.removeAt(i); dirty = true }, modifier = Modifier.size(32.dp)) {
                                AppIcon("ic_hapus", 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        OutlinedTextField(
                            value = a.task, onValueChange = { actions[i] = a.copy(task = it); dirty = true },
                            label = { Text("Tugas") }, modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = a.owner, onValueChange = { actions[i] = a.copy(owner = it); dirty = true },
                                label = { Text("Penanggung jawab") }, singleLine = true, modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = a.due, onValueChange = { actions[i] = a.copy(due = it); dirty = true },
                                label = { Text("Tenggat") }, singleLine = true, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            OutlinedButton(onClick = { actions.add(EditAction("", "", "")); dirty = true }, shape = PillShape) { Text("Tambah tindak lanjut") }
            Button(
                onClick = {
                    val topicMd = NotesFormat.summaryMarkdown("", NotesFormat.parseSummary(topics).topics)
                    val extra = NotesFormat.parseSummary(topics).brief
                    rec.update { d ->
                        d.copy(
                            notes = d.notes.copy(
                                summary = listOf(brief.trim(), extra.trim(), topicMd).filter { it.isNotBlank() }.joinToString("\n\n"),
                                decisions = decisions.lines().map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotEmpty() },
                                actionItems = actions.filter { it.task.isNotBlank() }.map(::fromEdit),
                            ),
                        )
                    }
                    Notes.draftFlag(rec).delete()
                    Log.write("catatan", "catatan rapat disunting dan disimpan (${rec.id})")
                    dirty = false
                    mode = "lihat"
                    onSaved()
                },
                enabled = (dirty || (draft && hasNotes)) && !busy,
                shape = PillShape,
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) { Text(if (dirty || (draft && hasNotes)) "Simpan catatan" else "Tersimpan") }
        }
    }
}

/** Pengaturan, sama isinya dan gayanya dengan HP: tampilan, model, catatan rapat, ruang simpan, proses, pembaruan, tentang. */
@Composable
private fun SettingsWindow(
    theme: String,
    onTheme: (String) -> Unit,
    updateState: String?,
    updateAvailable: Update.Result.Available?,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: (Update.Result.Available) -> Unit,
    onClose: () -> Unit,
) {
    DialogWindow(onCloseRequest = onClose, title = "Pengaturan", state = rememberDialogState(size = DpSize(600.dp, 780.dp))) {
        var refineModel by remember { mutableStateOf(Settings.refineModel) }
        var notesEngine by remember { mutableStateOf(Settings.notesEngine) }
        var apple by remember { mutableStateOf(Notes.appleStatusCached) }
        var sizes by remember { mutableIntStateOf(0) }
        var downloading by remember { mutableStateOf<String?>(null) }
        var dlFrac by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            if (apple == null) thread(name = "notula-apple", isDaemon = true) {
                val s = Notes.appleStatus()
                SwingUtilities.invokeLater { apple = s }
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Pengaturan", style = MaterialTheme.typography.headlineMedium)

                SectionTitle("Tampilan")
                Text("Tema", style = MaterialTheme.typography.bodyLarge)
                Segmented(listOf("system" to "Ikuti sistem", "light" to "Terang", "dark" to "Gelap"), theme, onSelect = onTheme)
                Divider()

                SectionTitle("Model suara")
                Text("Model Rapikan", style = MaterialTheme.typography.bodyLarge)
                Hint("Di Mac keduanya berjalan di GPU. Paling teliti (Whisper large-v3-turbo) dianjurkan; Cepat (Whisper medium) sama dengan Transkrip.")
                Segmented(listOf(MacModel.FAST.id to "Cepat", MacModel.ACCURATE.id to "Paling teliti"), refineModel) {
                    refineModel = it; Settings.refineModel = it
                }
                Divider()

                SectionTitle("Catatan rapat")
                Text("Mesin catatan rapat", style = MaterialTheme.typography.bodyLarge)
                Hint("Membuat Pembahasan, Keputusan, dan Tindak lanjut dari transkrip, di Mac ini tanpa internet. Hasilnya draf yang bisa disunting.")
                Segmented(Notes.Engine.entries.map { it.id to it.label }, notesEngine) { notesEngine = it; Settings.notesEngine = it }
                Hint(
                    "Apple Intelligence: " + (apple?.let { Notes.appleReadable(it) } ?: "memeriksa…") + "\n" +
                        "Otomatis memakai Apple Intelligence bila tersedia dan mendukung bahasa Indonesia; bila tidak, Qwen3 4B (±2,5 GB, diunduh sekali). Gemma 3 4B pilihan lain dengan ukuran serupa.",
                )
                Divider()

                SectionTitle("Ruang simpan")
                key(sizes) {
                    MacModel.entries.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (m.installed) "Terpasang · ${m.sizeOnDisk / 1_000_000} MB" else "Belum diunduh (±${m.approxBytes / 1_000_000} MB)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (m.installed) {
                                TextButton(onClick = { m.delete(); sizes++ }, enabled = Jobs.status == null) { Text("Hapus") }
                            } else {
                                OutlinedButton(shape = PillShape, enabled = downloading == null, onClick = {
                                    downloading = m.id
                                    thread(name = "notula-unduh") {
                                        val r = runCatching { m.download { d, t -> dlFrac = d.toFloat() / t; true } }
                                        SwingUtilities.invokeLater { downloading = null; sizes++ }
                                        r.onFailure { Log.write("model", "unduh ${m.id} gagal: ${it.message}") }
                                    }
                                }) { Text("Unduh") }
                            }
                        }
                        if (downloading == m.id) ThinProgress(dlFrac)
                    }
                    Hint("Pustaka rekaman: ${Paths.sizeOf(Paths.library) / 1_000_000} MB di ${Paths.root.path}")
                }
                Divider()

                SectionTitle("Proses")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Jobs.cancelAllJobs() }, shape = PillShape) { Text("Hentikan semua proses") }
                    OutlinedButton(onClick = {
                        Log.write("app", "Kirim log dibuka")
                        ProcessBuilder("/usr/bin/open", "-R", Log.file.absolutePath).start()
                    }, shape = PillShape) { Text("Kirim log") }
                }
                Hint("Kirim log membuka Finder di berkas proses.log; lampirkan berkas itu ke pesan. Isinya tanpa teks transkrip.")
                Divider()

                SectionTitle("Pembaruan")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onCheckUpdate, shape = PillShape) { Text("Cek Pembaruan") }
                    updateAvailable?.let { a -> Button(onClick = { onInstallUpdate(a) }, shape = PillShape) { Text("Unduh ${a.version}") } }
                }
                updateState?.let { Hint(it) }
                Divider()

                SectionTitle("Tentang")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LogoTile(40.dp)
                    Column {
                        Text("Notula ${Paths.version}", style = MaterialTheme.typography.titleMedium)
                        Hint("untuk Mac (Apple Silicon)")
                    }
                }
                Hint(
                    "Berbasis Trifer Noter (Apache-2.0). Transkripsi: whisper.cpp (MIT) dengan Metal; pembicara: sherpa-onnx (Apache-2.0); " +
                        "catatan rapat: llama.cpp (MIT) atau model Apple di perangkat.",
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text("Tutup") }
                }
            }
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun formatTimestamp(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun formatDuration(ms: Long): String {
    val min = (ms + 30_000) / 60_000
    return if (min >= 60) "${min / 60} jam ${min % 60} menit" else if (min >= 1) "$min menit" else "${ms / 1000} detik"
}

/** Notula Mac 0.2.15: pilihan ekspor seperti di HP. */
@Composable
private fun ExportDialog(rec: Recording, onDismiss: () -> Unit, onExport: (Export.Format, Boolean) -> Unit) {
    var format by remember { mutableStateOf(Export.Format.DOCX) }
    var withTranscript by remember { mutableStateOf(false) }
    val doc = rec.doc
    val hasNotes = doc.notes.summary.isNotBlank() || doc.notes.decisions.isNotEmpty() || doc.notes.actionItems.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ekspor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(doc.meta.title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                for (f in Export.Format.entries) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { format = f }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = format == f, onClick = { format = f })
                        Text(f.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (format.transcriptOption) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { withTranscript = !withTranscript }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = withTranscript, onCheckedChange = { withTranscript = it })
                        Text("Sertakan transkrip lengkap", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                val hint = when (format) {
                    Export.Format.NOTULA -> "Berisi audio, transkrip, pembicara, dan catatan rapat. Buka di Notula HP lewat tombol Impor."
                    Export.Format.AI_MD, Export.Format.AI_ZIP -> "Prompt notulen, info rapat, catatan, dan transkrip lengkap untuk ditempel ke chat AI."
                    Export.Format.NOTES_MD -> if (hasNotes) "Catatan rapat rapi dalam Markdown: Ringkasan, Pembahasan per topik, Keputusan, tabel Tindak lanjut, menit asal. Enak dibuka di Obsidian, Notion, atau GitHub." else "Catatan rapat masih kosong; isi atau buat dulu di kolom kanan."
                    else -> if (hasNotes) "Berisi info rapat, Ringkasan, Pembahasan per topik, Keputusan, dan tabel Tindak Lanjut." else "Catatan rapat masih kosong; isi atau buat dulu di kolom kanan."
                }
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { Button(onClick = { onExport(format, withTranscript && format.transcriptOption) }, shape = PillShape) { Text("Ekspor…") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
