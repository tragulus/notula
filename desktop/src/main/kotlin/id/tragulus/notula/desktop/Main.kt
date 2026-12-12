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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.NotulaFile
import id.tragulus.notula.core.RecordingMeta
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
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip

/**
 * Notula Mac Tahap M1 (langkah awal): jendela tiga kolom gaya B.
 * Daftar berkas per hari | transkrip + pemutar | panel Peserta/Keputusan/Tindak lanjut.
 * Impor WAV/M4A/MP3/.notula lewat menu Buka atau seret-lepas.
 * Mesin transkripsi Mac (sherpa-onnx/whisper) menyusul; berkas audio tanpa transkrip
 * ditandai "Belum ditranskrip" dan tombol prosesnya belum aktif.
 */

private val RecordRed = Color(0xFFE5484D)

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

data class DesktopRecording(
    val file: File,
    val document: NotulaDocument,
    val audioFile: File?,
)

fun main() = application {
    var theme by remember { mutableStateOf(ThemeChoice.SYSTEM) }
    val recordings = remember { mutableStateListOf<DesktopRecording>() }
    var selected by remember { mutableStateOf<DesktopRecording?>(null) }
    var status by remember { mutableStateOf("") }

    fun importFiles(files: List<File>) {
        for (f in files) {
            runCatching { importOne(f) }
                .onSuccess { rec ->
                    recordings.removeAll { it.file.absolutePath == rec.file.absolutePath }
                    recordings.add(0, rec)
                    selected = rec
                    status = ""
                }
                .onFailure { status = "Gagal membuka ${f.name}: ${it.message}" }
        }
    }

    val dark = when (theme) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Notula",
            state = rememberWindowState(width = 1280.dp, height = 820.dp),
        ) {
            MenuBar {
                Menu("Berkas") {
                    Item("Buka…", onClick = {
                        val dialog = FileDialog(window as ComposeWindow, "Buka rekaman", FileDialog.LOAD)
                        dialog.isMultipleMode = true
                        dialog.setFilenameFilter { _, name ->
                            name.substringAfterLast('.', "").lowercase() in
                                setOf("wav", "m4a", "mp3", "notula")
                        }
                        dialog.isVisible = true
                        importFiles(dialog.files?.toList().orEmpty())
                    })
                    Separator()
                    Item("Keluar", onClick = ::exitApplication)
                }
                Menu("Tampilan") {
                    Item("Tema: Ikuti sistem", onClick = { theme = ThemeChoice.SYSTEM })
                    Item("Tema: Terang", onClick = { theme = ThemeChoice.LIGHT })
                    Item("Tema: Gelap", onClick = { theme = ThemeChoice.DARK })
                }
            }
            // Seret-lepas berkas ke jendela (AWT, stabil di Compose Desktop).
            remember {
                window.dropTarget = DropTarget(window, object : DropTargetAdapter() {
                    override fun drop(event: DropTargetDropEvent) {
                        event.acceptDrop(DnDConstants.ACTION_COPY)
                        val files = runCatching {
                            @Suppress("UNCHECKED_CAST")
                            event.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
                        }.getOrDefault(emptyList())
                        importFiles(files.filter {
                            it.extension.lowercase() in setOf("wav", "m4a", "mp3", "notula")
                        })
                        event.dropComplete(true)
                    }
                })
                true
            }
            Surface(Modifier.fillMaxSize()) {
                Column {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        FileListColumn(
                            recordings = recordings,
                            selected = selected,
                            onSelect = { selected = it },
                            modifier = Modifier.width(300.dp).fillMaxHeight(),
                        )
                        VerticalDivider()
                        TranscriptColumn(
                            recording = selected,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        VerticalDivider()
                        SidePanelColumn(
                            recording = selected,
                            modifier = Modifier.width(320.dp).fillMaxHeight(),
                        )
                    }
                    if (status.isNotBlank()) {
                        HorizontalDivider()
                        Text(status, color = RecordRed, modifier = Modifier.padding(12.dp))
                    }
                }
            }
        }
    }
}

private fun importOne(file: File): DesktopRecording {
    return if (file.extension.equals(NotulaFile.EXTENSION, ignoreCase = true)) {
        val doc = file.inputStream().use { NotulaFile.read(it) }
        val audio = File(
            System.getProperty("java.io.tmpdir"),
            "notula-mac/${file.nameWithoutExtension}-${doc.meta.audioEntry}",
        )
        val hasAudio = file.inputStream().use { NotulaFile.extractAudio(it, doc.meta.audioEntry, audio) }
        DesktopRecording(file, doc, if (hasAudio) audio else null)
    } else {
        // Audio mentah dari HP/Zoom: transkrip dibuat mesin Mac (menyusul di M1).
        val durationMs = wavDurationMs(file)
        DesktopRecording(
            file = file,
            document = NotulaDocument(
                meta = RecordingMeta(
                    title = file.nameWithoutExtension,
                    createdAtEpochMs = file.lastModified(),
                    durationMs = durationMs,
                    sourceDevice = "Impor",
                    audioEntry = file.name,
                ),
            ),
            audioFile = file,
        )
    }
}

private fun wavDurationMs(file: File): Long {
    if (!file.extension.equals("wav", ignoreCase = true)) return 0L
    return runCatching {
        AudioSystem.getAudioInputStream(file).use { stream ->
            val format = stream.format
            if (format.frameRate > 0) (stream.frameLength * 1000 / format.frameRate).toLong() else 0L
        }
    }.getOrDefault(0L)
}

@Composable
private fun FileListColumn(
    recordings: List<DesktopRecording>,
    selected: DesktopRecording?,
    onSelect: (DesktopRecording) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(16.dp)) {
        Text("Semua berkas", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        if (recordings.isEmpty()) {
            Text(
                "Seret berkas WAV, M4A, MP3, atau .notula ke jendela ini, " +
                    "atau buka lewat menu Berkas > Buka.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val dayFormat = remember { SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID")) }
        val grouped = recordings.groupBy { dayFormat.format(Date(it.document.meta.createdAtEpochMs)) }
        LazyColumn {
            grouped.forEach { (day, itemsOfDay) ->
                item {
                    Text(
                        day.uppercase(),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(itemsOfDay) { rec ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { onSelect(rec) }
                            .padding(vertical = 8.dp),
                    ) {
                        Text(
                            rec.document.meta.title,
                            fontWeight = if (rec == selected) FontWeight.Bold else FontWeight.Normal,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (rec.document.segments.isEmpty()) {
                                Box(
                                    Modifier.size(7.dp).background(RecordRed, CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                if (rec.document.segments.isEmpty()) "Belum ditranskrip"
                                else "${rec.document.segments.size} baris transkrip",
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
private fun TranscriptColumn(recording: DesktopRecording?, modifier: Modifier = Modifier) {
    Column(modifier.padding(20.dp)) {
        if (recording == null) {
            Text("Pilih berkas di sebelah kiri.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val doc = recording.document
        Text(doc.meta.title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text(
            SimpleDateFormat("d MMMM yyyy, HH.mm", Locale("id", "ID"))
                .format(Date(doc.meta.createdAtEpochMs)),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(16.dp))
        if (doc.segments.isEmpty()) {
            Text("Belum ada transkrip. Mesin transkripsi Mac menyusul di Tahap M1.")
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {},
                    enabled = false,
                    colors = ButtonDefaults.buttonColors(containerColor = RecordRed),
                ) { Text("Transkrip") }
                OutlinedButton(onClick = {}, enabled = false) { Text("Rapikan") }
                OutlinedButton(onClick = {}, enabled = false) { Text("Kenali pembicara") }
            }
        } else {
            val names = doc.speakers.associate { it.id to it.name }
            LazyColumn(Modifier.weight(1f)) {
                items(doc.segments) { seg ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row {
                            Text(
                                names[seg.speakerId] ?: "Pembicara",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                formatTimestamp(seg.startMs),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(seg.text)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PlayerBar(recording.audioFile)
    }
}

@Composable
private fun PlayerBar(audioFile: File?) {
    var clip by remember(audioFile) { mutableStateOf<Clip?>(null) }
    var playing by remember(audioFile) { mutableStateOf(false) }
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = {
                if (audioFile == null) return@Button
                val current = clip
                if (current == null) {
                    runCatching {
                        val stream = AudioSystem.getAudioInputStream(audioFile)
                        val newClip = AudioSystem.getClip()
                        newClip.open(stream)
                        newClip.start()
                        clip = newClip
                        playing = true
                    }
                } else if (playing) {
                    current.stop(); playing = false
                } else {
                    current.start(); playing = true
                }
            },
            enabled = audioFile != null &&
                audioFile.extension.equals("wav", ignoreCase = true),
        ) { Text(if (playing) "Jeda" else "Putar") }
        Text(
            when {
                audioFile == null -> "Tidak ada audio"
                audioFile.extension.equals("wav", ignoreCase = true) -> audioFile.name
                else -> "${audioFile.name} (pemutar M4A/MP3 menyusul bersama konversi 16 kHz)"
            },
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SidePanelColumn(recording: DesktopRecording?, modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp)) {
        val doc = recording?.document
        PanelTitle("Peserta")
        val participants = doc?.speakingParticipants.orEmpty()
        if (participants.isEmpty()) {
            PanelEmpty("Belum ada peserta yang bicara.")
        } else {
            participants.forEach { Text(it.name, Modifier.padding(vertical = 2.dp)) }
        }
        Spacer(Modifier.height(20.dp))
        PanelTitle("Keputusan")
        val decisions = doc?.notes?.decisions.orEmpty()
        if (decisions.isEmpty()) PanelEmpty("Belum ada keputusan tercatat.")
        else decisions.forEach { Text("• $it", Modifier.padding(vertical = 2.dp)) }
        Spacer(Modifier.height(20.dp))
        PanelTitle("Tindak lanjut")
        val actions = doc?.notes?.actionItems.orEmpty()
        if (actions.isEmpty()) {
            PanelEmpty("Belum ada tindak lanjut.")
        } else {
            actions.forEach { item ->
                Text(
                    "• ${item.text}" + if (item.owner.isNotBlank()) " (${item.owner})" else "",
                    Modifier.padding(vertical = 2.dp),
                )
            }
        }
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
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
