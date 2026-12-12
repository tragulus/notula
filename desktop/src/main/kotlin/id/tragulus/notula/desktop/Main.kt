package id.tragulus.notula.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberDialogState
import androidx.compose.ui.window.rememberWindowState
import id.tragulus.notula.core.NotulaFile
import id.tragulus.notula.desktop.engine.JobKind
import id.tragulus.notula.desktop.engine.JobStatus
import id.tragulus.notula.desktop.engine.Jobs
import id.tragulus.notula.desktop.engine.Library
import id.tragulus.notula.desktop.engine.Log
import id.tragulus.notula.desktop.engine.MacModel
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
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/**
 * Notula Mac 0.2.14: jendela tiga kolom gaya B (daftar berkas | transkrip + pemutar | Peserta/Keputusan/Tindak lanjut).
 * Rekaman disimpan di pustaka (~/Library/Application Support/Notula), jadi tetap ada saat app dibuka lagi.
 * Transkrip, Rapikan, dan Kenali pembicara berjalan di Mac sendiri (whisper.cpp + Metal, sherpa-onnx).
 */

private val RecordRed = Color(0xFFE5484D)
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

    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Notula ${Paths.version}",
            state = rememberWindowState(width = 1280.dp, height = 820.dp),
        ) {
            val selected = recordings.firstOrNull { it.id == selectedId }
            MenuBar {
                Menu("Berkas") {
                    Item("Buka…", onClick = {
                        val dialog = FileDialog(window as ComposeWindow, "Buka rekaman", FileDialog.LOAD)
                        dialog.isMultipleMode = true
                        dialog.isVisible = true
                        importFiles(dialog.files?.toList().orEmpty())
                    })
                    Item("Ekspor .notula…", enabled = selected != null, onClick = {
                        val rec = selected ?: return@Item
                        val dialog = FileDialog(window as ComposeWindow, "Ekspor rekaman", FileDialog.SAVE)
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
            Surface(Modifier.fillMaxSize()) {
                Column {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        FileListColumn(recordings, selectedId, job, docTick, { selectedId = it.id }, Modifier.width(300.dp).fillMaxHeight())
                        VerticalDivider()
                        TranscriptColumn(selected, job, docTick, Modifier.weight(1f).fillMaxHeight())
                        VerticalDivider()
                        SidePanelColumn(selected, docTick, Modifier.width(320.dp).fillMaxHeight())
                    }
                    if (message.isNotBlank()) {
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(message, color = RecordRed, modifier = Modifier.weight(1f))
                            TextButton(onClick = { message = "" }) { Text("Tutup") }
                        }
                    }
                }
            }
            if (showSettings) {
                SettingsWindow(
                    theme = theme,
                    onTheme = { theme = it; Settings.theme = it },
                    updateState = updateState,
                    updateAvailable = updateAvailable,
                    onCheckUpdate = ::checkUpdate,
                    onInstallUpdate = ::installUpdate,
                    onClose = { showSettings = false },
                )
            }
        }
    }
}

@Composable
private fun FileListColumn(
    recordings: List<Recording>,
    selectedId: String?,
    job: JobStatus?,
    docTick: Int,
    onSelect: (Recording) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(16.dp)) {
        Text("Semua berkas", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        if (recordings.isEmpty()) {
            Text(
                "Seret berkas M4A, MP3, WAV, atau .notula ke jendela ini, atau buka lewat menu Berkas > Buka.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val dayFormat = remember { SimpleDateFormat("EEEE, d MMMM yyyy", idLocale) }
        val grouped = recordings.groupBy { dayFormat.format(Date(it.doc.meta.createdAtEpochMs)) }
        LazyColumn {
            grouped.forEach { (day, itemsOfDay) ->
                item(key = "h-$day") {
                    Text(day.uppercase(), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                }
                items(itemsOfDay, key = { it.id }) { rec ->
                    val doc = remember(rec.id, docTick) { rec.doc }
                    Column(Modifier.fillMaxWidth().clickable { onSelect(rec) }.padding(vertical = 8.dp)) {
                        Text(doc.meta.title, fontWeight = if (rec.id == selectedId) FontWeight.Bold else FontWeight.Normal)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val running = job?.takeIf { it.recordingId == rec.id }
                            if (doc.segments.isEmpty() && running == null) {
                                Box(Modifier.size(7.dp).background(RecordRed, CircleShape))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                when {
                                    running != null -> "${running.kind.label} ${(running.fraction * 100).toInt()}%"
                                    doc.segments.isEmpty() -> "Belum ditranskrip · ${formatDuration(doc.meta.durationMs)}"
                                    else -> "${formatDuration(doc.meta.durationMs)} · ${doc.segments.size} baris"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun TranscriptColumn(rec: Recording?, job: JobStatus?, docTick: Int, modifier: Modifier = Modifier) {
    Column(modifier.padding(20.dp)) {
        if (rec == null) {
            Text("Pilih berkas di sebelah kiri.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val doc = remember(rec.id, docTick) { rec.doc }
        Text(doc.meta.title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text(
            SimpleDateFormat("d MMMM yyyy, HH.mm", idLocale).format(Date(doc.meta.createdAtEpochMs)) + " · " + formatDuration(doc.meta.durationMs),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(12.dp))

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
            Button(
                onClick = { Jobs.enqueue(rec, JobKind.TRANSCRIBE) },
                enabled = hasAudio && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = RecordRed),
            ) { Text(label(JobKind.TRANSCRIBE, if (doc.segments.isEmpty()) "Transkrip" else "Transkrip ulang")) }
            OutlinedButton(onClick = { Jobs.enqueue(rec, JobKind.REFINE) }, enabled = hasAudio && !busy) {
                Text(label(JobKind.REFINE, "Rapikan"))
            }
            OutlinedButton(onClick = { Jobs.enqueue(rec, JobKind.SPEAKERS) }, enabled = hasAudio && !busy && doc.segments.isNotEmpty()) {
                Text(label(JobKind.SPEAKERS, "Kenali pembicara"))
            }
        }
        if (!busy && doc.segments.isEmpty() && hasAudio) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Transkrip memakai Whisper medium di GPU Mac. Model (±${MacModel.FAST.approxBytes / 1_000_000} MB) diunduh saat pertama dipakai.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))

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
        LazyColumn(Modifier.weight(1f)) {
            items(doc.segments) { seg ->
                val active = posMs in seg.startMs until seg.endMs && player?.playing == true
                Column(
                    Modifier.fillMaxWidth()
                        .background(if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable { player?.seek(seg.startMs); posMs = seg.startMs }
                        .padding(vertical = 6.dp, horizontal = 6.dp),
                ) {
                    Row {
                        Text(seg.speakerId?.let { names[it] } ?: "Pembicara", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(formatTimestamp(seg.startMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(seg.text)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PlayerBar(player, posMs) { posMs = it }
    }
}

@Composable
private fun ProgressCard(running: JobStatus?, queued: List<JobKind>, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(running?.phase ?: "Menunggu giliran", fontWeight = FontWeight.SemiBold)
                    val extra = buildList {
                        running?.let { add("${(it.fraction * 100).toInt()}%") }
                        running?.etaMs?.let { add("perkiraan sisa ±${formatDuration(it)}") }
                        if (queued.isNotEmpty()) add("berikutnya: " + queued.joinToString { it.label })
                    }
                    if (extra.isNotEmpty()) Text(extra.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onCancel) { Text("Batal") }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { running?.fraction ?: 0f }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Text("Kemajuan disimpan berkala. Bila dibatalkan atau Mac mati, proses dilanjutkan dari titik terakhir.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlayerBar(player: Player?, posMs: Long, onSeek: (Long) -> Unit) {
    HorizontalDivider()
    var dragging by remember(player) { mutableStateOf<Float?>(null) }
    var playing by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (true) { playing = player?.playing == true; delay(250) }
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { player?.toggle(); playing = player?.playing == true }, enabled = player != null) {
            Text(if (playing) "Jeda" else "Putar")
        }
        val dur = player?.durationMs ?: 0L
        Text(formatTimestamp(dragging?.toLong() ?: posMs), fontSize = 12.sp)
        Slider(
            value = (dragging ?: posMs.toFloat()).coerceIn(0f, dur.toFloat().coerceAtLeast(1f)),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player?.seek(it.toLong()); onSeek(it.toLong()) }; dragging = null },
            valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
            enabled = player != null,
            modifier = Modifier.weight(1f),
        )
        Text(if (player == null) "Tidak ada audio" else formatTimestamp(dur), fontSize = 12.sp)
    }
}

@Composable
private fun SidePanelColumn(rec: Recording?, docTick: Int, modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp)) {
        val doc = remember(rec?.id, docTick) { rec?.doc }
        PanelTitle("Peserta")
        val participants = doc?.speakingParticipants.orEmpty()
        if (participants.isEmpty()) PanelEmpty("Belum ada peserta yang bicara.")
        else participants.forEach { Text(it.name, Modifier.padding(vertical = 2.dp)) }
        Spacer(Modifier.height(20.dp))
        PanelTitle("Keputusan")
        val decisions = doc?.notes?.decisions.orEmpty()
        if (decisions.isEmpty()) PanelEmpty("Belum ada keputusan tercatat.")
        else decisions.forEach { Text("• $it", Modifier.padding(vertical = 2.dp)) }
        Spacer(Modifier.height(20.dp))
        PanelTitle("Tindak lanjut")
        val actions = doc?.notes?.actionItems.orEmpty()
        if (actions.isEmpty()) PanelEmpty("Belum ada tindak lanjut.")
        else actions.forEach { item ->
            Text("• ${item.text}" + if (item.owner.isNotBlank()) " (${item.owner})" else "", Modifier.padding(vertical = 2.dp))
        }
    }
}

/** Pengaturan, sama isinya dengan HP: tema, model Rapikan, ruang simpan, proses, pembaruan, tentang. */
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
    DialogWindow(onCloseRequest = onClose, title = "Pengaturan", state = rememberDialogState(size = DpSize(560.dp, 720.dp))) {
        var refineModel by remember { mutableStateOf(Settings.refineModel) }
        var sizes by remember { mutableIntStateOf(0) }
        var downloading by remember { mutableStateOf<String?>(null) }
        var dlFrac by remember { mutableFloatStateOf(0f) }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                PanelTitle("Tema")
                listOf("system" to "Ikuti sistem", "light" to "Terang", "dark" to "Gelap").forEach { (v, l) ->
                    RadioRow(l, theme == v) { onTheme(v) }
                }
                Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))

                PanelTitle("Model Rapikan")
                RadioRow("Paling teliti (Whisper large-v3-turbo, ±${MacModel.ACCURATE.approxBytes / 1_000_000} MB)", refineModel == MacModel.ACCURATE.id) {
                    refineModel = MacModel.ACCURATE.id; Settings.refineModel = refineModel
                }
                RadioRow("Cepat (Whisper medium, ±${MacModel.FAST.approxBytes / 1_000_000} MB, sama dengan Transkrip)", refineModel == MacModel.FAST.id) {
                    refineModel = MacModel.FAST.id; Settings.refineModel = refineModel
                }
                PanelEmpty("Di Mac keduanya berjalan di GPU. Paling teliti dianjurkan.")
                Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))

                PanelTitle("Ruang simpan")
                key(sizes) {
                    MacModel.entries.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.label, fontSize = 14.sp)
                                Text(
                                    if (m.installed) "Terpasang · ${m.sizeOnDisk / 1_000_000} MB" else "Belum diunduh (±${m.approxBytes / 1_000_000} MB)",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (m.installed) {
                                TextButton(onClick = { m.delete(); sizes++ }, enabled = Jobs.status == null) { Text("Hapus") }
                            } else {
                                TextButton(enabled = downloading == null, onClick = {
                                    downloading = m.id
                                    thread(name = "notula-unduh") {
                                        val r = runCatching { m.download { d, t -> dlFrac = d.toFloat() / t; true } }
                                        SwingUtilities.invokeLater { downloading = null; sizes++ }
                                        r.onFailure { Log.write("model", "unduh ${m.id} gagal: ${it.message}") }
                                    }
                                }) { Text("Unduh") }
                            }
                        }
                        if (downloading == m.id) LinearProgressIndicator(progress = { dlFrac }, modifier = Modifier.fillMaxWidth())
                    }
                    PanelEmpty("Pustaka rekaman: ${Paths.sizeOf(Paths.library) / 1_000_000} MB di ${Paths.root.path}")
                }
                Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))

                PanelTitle("Proses")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Jobs.cancelAllJobs() }) { Text("Hentikan semua proses") }
                    OutlinedButton(onClick = {
                        Log.write("app", "Kirim log dibuka")
                        ProcessBuilder("/usr/bin/open", "-R", Log.file.absolutePath).start()
                    }) { Text("Kirim log") }
                }
                PanelEmpty("Kirim log membuka Finder di berkas proses.log; lampirkan berkas itu ke pesan. Isinya tanpa teks transkrip.")
                Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))

                PanelTitle("Pembaruan")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onCheckUpdate) { Text("Cek Pembaruan") }
                    updateAvailable?.let { a -> Button(onClick = { onInstallUpdate(a) }) { Text("Unduh ${a.version}") } }
                }
                updateState?.let { PanelEmpty(it) }
                Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))

                PanelTitle("Tentang")
                Text("Notula ${Paths.version} untuk Mac (Apple Silicon)")
                PanelEmpty("Berbasis Trifer Noter (Apache-2.0). Transkripsi: whisper.cpp (MIT) dengan Metal; pembicara: sherpa-onnx (Apache-2.0).")
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text("Tutup") }
                }
            }
        }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, fontSize = 14.sp)
    }
}

@Composable
private fun PanelTitle(text: String) {
    Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun PanelEmpty(text: String) {
    Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun formatTimestamp(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun formatDuration(ms: Long): String {
    val min = (ms + 30_000) / 60_000
    return if (min >= 60) "${min / 60} jam ${min % 60} menit" else if (min >= 1) "$min menit" else "${ms / 1000} detik"
}
