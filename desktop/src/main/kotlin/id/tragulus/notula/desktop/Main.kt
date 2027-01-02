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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberDialogState
import androidx.compose.ui.window.rememberWindowState
import id.tragulus.kerani.ui.theme.KeraniAppTheme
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
import id.tragulus.notula.desktop.engine.Platform
import id.tragulus.notula.desktop.engine.Player
import id.tragulus.notula.desktop.engine.LiveTranscript
import id.tragulus.notula.desktop.engine.Recorder
import id.tragulus.notula.desktop.engine.Recording
import id.tragulus.notula.desktop.engine.SelfTest
import id.tragulus.notula.desktop.engine.NativeLibs
import id.tragulus.notula.desktop.engine.DeskSync
import id.tragulus.notula.desktop.engine.Settings
import id.tragulus.notula.desktop.engine.Trash
import id.tragulus.notula.desktop.engine.WhisperMac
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
 * Notula Mac. Sejak 0.2.16 berbentuk ala Claude Duet (sidebar, tab, bilah bawah melayang), dengan pil perekam dan ikon di
 * bilah menu (lihat Shell.kt), dan dua bahasa antarmuka (I18n.kt).
 * Rekaman disimpan di pustaka (~/Library/Application Support/Notula), jadi tetap ada saat app dibuka lagi.
 * Transkrip, Rapikan, dan Kenali pembicara berjalan di Mac sendiri (whisper.cpp + Metal, sherpa-onnx).
 * Notula Mac 0.2.15: tema, huruf, bentuk, ikon, dan label sama dengan HP (tema disalin dari :app saat build); merah hanya
 * untuk rekam. Catatan rapat (Pembahasan, Keputusan, Tindak lanjut) bisa dibuat offline dan disunting seperti di HP.
 */

internal val idLocale: Locale get() = Lang.locale

fun main(args: Array<String>) {
    // Uji asap di CI: pustaka native termuat dan konversi audio jalan di app yang sudah dipaketkan.
    if (args.firstOrNull() == "--selftest") kotlin.system.exitProcess(SelfTest.run(args.drop(1)))
    notulaApp()
}

private fun notulaApp() = application {
    var theme by remember { mutableStateOf(Settings.theme) }
    val recordings = remember { mutableStateListOf<Recording>() }
    var openRequest by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var exportRec by remember { mutableStateOf<Recording?>(null) }
    var docTick by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<JobStatus?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showTrash by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Recording?>(null) }
    var updateState by remember { mutableStateOf<String?>(null) }
    var updateAvailable by remember { mutableStateOf<Update.Result.Available?>(null) }

    remember {
        Log.write("app", "Kerani ${Platform.label} ${Paths.version} dibuka; ${System.getProperty("os.name")} ${System.getProperty("os.version")} ${System.getProperty("os.arch")}")
        recordings.addAll(Library.loadAll())
        // Kerani 0.3.7: Notula lama tidak tertimpa karena nama aplikasinya berbeda; beri tahu bahwa boleh dihapus.
        Platform.oldApp?.let { old ->
            Log.write("app", "Notula lama masih terpasang: ${old.path}")
            notice = if (Platform.isWindows) tr(
                "Notula sekarang bernama Kerani dan semua rekaman sudah pindah ke sini. Notula lama boleh dicopot lewat Pengaturan Windows > Aplikasi.",
                "Notula is now Kerani and all recordings have moved here. You can uninstall the old Notula in Windows Settings > Apps.",
            ) else tr(
                "Notula sekarang bernama Kerani dan semua rekaman tetap ada di sini. Notula lama di folder Applications boleh dihapus.",
                "Notula is now Kerani and all recordings are still here. You can delete the old Notula from the Applications folder.",
            )
        }
        // Notula 0.3.4: isi Sampah yang lewat 30 hari dihapus permanen.
        thread(name = "notula-sampah", isDaemon = true) { runCatching { Trash.purge() } }
        Jobs.onChanged = { SwingUtilities.invokeLater { docTick++ } }
        Jobs.resumeAfterStart(recordings.toList())
        // Notula 0.3.0: sinkron Wi-Fi dengan HP. Perubahan dari HP masuk ke daftar rekaman di layar.
        DeskSync.list = { recordings.toList() }
        DeskSync.onAdded = { r -> SwingUtilities.invokeAndWait { if (recordings.none { it.id == r.id }) recordings.add(0, r); docTick++ } }
        DeskSync.onRemoved = { id -> SwingUtilities.invokeAndWait { recordings.removeAll { it.id == id }; docTick++ } }
        DeskSync.onChanged = { _ -> SwingUtilities.invokeLater { docTick++ } }
        DeskSync.onEvent = { m -> if (m.isNotBlank()) SwingUtilities.invokeLater { notice = m } }
        DeskSync.startIfPaired()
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
                            openRequest = rec.id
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
                    is Update.Result.UpToDate -> { updateAvailable = null; updateState = "Kerani ${Paths.version} sudah terbaru." }
                    is Update.Result.Available -> { updateAvailable = r; updateState = "Versi ${r.version} tersedia." }
                    is Update.Result.NoDmg -> { updateAvailable = null; updateState = "Versi ${r.version} ada, tetapi berkas ${Platform.label}-nya belum diunggah." }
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
                    updateState = when {
                        Platform.isWindows -> "Penginstal dibuka. Kerani ditutup agar pembaruan bisa dipasang."
                        Platform.isLinux && a.name.endsWith(".AppImage") -> "Pembaruan terpasang. Tutup dan buka lagi Kerani."
                        Platform.isLinux -> "Paket .deb dibuka di pemasang aplikasi. Pasang, lalu buka lagi Kerani."
                        else -> "DMG dibuka. Tutup Kerani, lalu seret Kerani ke Applications (Ganti)."
                    }
                }
                // Notula 0.2.19 (Windows): penginstal tidak bisa mengganti berkas yang sedang dipakai, jadi Notula
                // menutup diri setelah penginstal terbuka. Rekaman yang berjalan disimpan dulu oleh closeForExit.
                if (Platform.isWindows) {
                    Thread.sleep(1500)
                    runCatching { Recorder.closeForExit() }
                    kotlin.system.exitProcess(0)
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
    // 0.2.16: perekam mikrofon Mac (pil melayang + ikon bilah menu), kerangka ala Duet, dan bahasa antarmuka.
    var page by remember { mutableStateOf<Page>(if (recordings.isEmpty()) Page.All else Page.Rec(recordings.first().id)) }
    val backStack = remember { mutableStateListOf<Page>() }
    val fwdStack = remember { mutableStateListOf<Page>() }
    fun go(p: Page) { if (p != page) { backStack.add(page); fwdStack.clear(); page = p } }
    fun goBack() { backStack.removeLastOrNull()?.let { fwdStack.add(page); page = it } }
    fun goForward() { fwdStack.removeLastOrNull()?.let { backStack.add(page); page = it } }
    var tab by remember { mutableStateOf(0) }
    LaunchedEffect(openRequest) { openRequest?.let { go(Page.Rec(it)); tab = 0; openRequest = null } }
    var sidebarOpen by remember { mutableStateOf(true) }
    var mainVisible by remember { mutableStateOf(true) }
    var pillVisible by remember { mutableStateOf(false) }
    var recState by remember { mutableStateOf(Recorder.State.IDLE) }
    var recMs by remember { mutableStateOf(0L) }
    var recLevels by remember { mutableStateOf(FloatArray(40)) }
    var recWarning by remember { mutableStateOf<String?>(null) }
    // 0.2.17: transkrip live saat merekam.
    var liveVersion by remember { mutableStateOf(-1) }
    var liveLines by remember { mutableStateOf<List<LiveTranscript.Line>>(emptyList()) }
    var livePartial by remember { mutableStateOf("") }
    var liveStatus by remember { mutableStateOf(LiveTranscript.Status.OFF) }
    var liveLag by remember { mutableStateOf(0L) }
    val traySupported = remember { runCatching { androidx.compose.ui.window.isTraySupported }.getOrDefault(false) }
    LaunchedEffect(Unit) {
        while (true) {
            recState = Recorder.state
            recMs = Recorder.elapsedMs
            recWarning = Recorder.warning
            if (recState != Recorder.State.IDLE) recLevels = Recorder.levels()
            if (LiveTranscript.version != liveVersion) {
                liveVersion = LiveTranscript.version
                liveLines = LiveTranscript.lines.toList()
                livePartial = LiveTranscript.partial
                liveStatus = LiveTranscript.status
            }
            liveLag = LiveTranscript.lagMs
            delay(if (recState == Recorder.State.IDLE) 400 else 80)
        }
    }
    // Rekaman yang tertinggal (Notula tertutup saat merekam) diimpor saat dibuka.
    remember {
        thread(name = "notula-rekam-sisa", isDaemon = true) {
            val left = runCatching { Recorder.recoverLeftovers() }.getOrDefault(emptyList())
            for (wav in left) {
                runCatching { Library.import(wav) }.onSuccess { rec ->
                    wav.delete()
                    SwingUtilities.invokeLater {
                        recordings.add(0, rec)
                        notice = tr("Rekaman yang belum tersimpan dipulihkan: ${rec.doc.meta.title}", "Recovered an unsaved recording: ${rec.doc.meta.title}")
                    }
                }
            }
        }
        true
    }

    fun startRecording() {
        runCatching { Recorder.start() }
            .onSuccess { pillVisible = true; recState = Recorder.state; go(Page.Live) }
            .onFailure { e ->
                Log.write("rekam", "gagal mulai: ${e.message}")
                message = tr(
                    "Mikrofon tidak bisa dibuka: ${e.message}. Izinkan Kerani di Pengaturan Sistem > Privasi & Keamanan > Mikrofon.",
                    "Couldn't open the microphone: ${e.message}. Allow Kerani in System Settings > Privacy & Security > Microphone.",
                )
            }
    }

    fun stopRecording() {
        val wav = runCatching { Recorder.stop() }.onFailure { e -> message = tr("Rekaman gagal disimpan: ${e.message}", "Couldn't save the recording: ${e.message}") }.getOrNull()
        recState = Recorder.State.IDLE
        pillVisible = false
        if (wav == null) return
        notice = tr("Menyimpan rekaman dan menyelesaikan transkrip live…", "Saving the recording and finishing the live transcript…")
        thread(name = "notula-rekam-simpan") {
            // 0.2.17: sisa antrean transkrip live dituntaskan dulu; hasilnya jadi transkrip rekaman seperti di HP.
            val live = runCatching { LiveTranscript.finish() }.getOrElse { LiveTranscript.Result(emptyList(), false) }
            runCatching { Library.import(wav) }
                .onSuccess { rec ->
                    wav.delete()
                    if (live.segments.isNotEmpty()) runCatching { rec.update { it.copy(segments = live.segments) } }
                    SwingUtilities.invokeLater {
                        recordings.add(0, rec)
                        go(Page.Rec(rec.id)); tab = 0
                        backStack.removeAll { it == Page.Live }
                        mainVisible = true
                        docTick++
                        if (live.complete) {
                            notice = tr("Rekaman dan transkrip live tersimpan.", "Recording and live transcript saved.")
                        } else {
                            notice = tr("Rekaman tersimpan. Transkrip dimulai.", "Recording saved. Transcription started.")
                            Jobs.enqueue(rec, JobKind.TRANSCRIBE)
                        }
                    }
                }
                .onFailure { e -> SwingUtilities.invokeLater { notice = ""; message = tr("Rekaman gagal diimpor: ${e.message}", "Couldn't import the recording: ${e.message}") } }
        }
    }

    fun pauseOrResume() {
        when (Recorder.state) {
            Recorder.State.IDLE -> startRecording()
            else -> runCatching { Recorder.toggle() }
        }
        recState = Recorder.state
    }

    fun quit() {
        runCatching { Recorder.closeForExit() }
        exitApplication()
    }

    KeraniAppTheme(darkTheme = dark) {
        val selectedId = (page as? Page.Rec)?.id
        val selected = recordings.firstOrNull { it.id == selectedId }
        var mainWindow by remember { mutableStateOf<ComposeWindow?>(null) }

        // Ikon di bilah menu macOS (Windows: system tray, 0.2.19).
        if (traySupported) {
            val ink = if (dark) Color.White else Color.Black
            Tray(
                icon = remember(recState, dark) { TrayLogo(recState == Recorder.State.RECORDING, ink, tile = Platform.isPc) },
                tooltip = if (recState != Recorder.State.IDLE) tr("Kerani merekam ${formatTimestamp(recMs)}", "Kerani recording ${formatTimestamp(recMs)}") else "Kerani",
                onAction = { mainVisible = true; mainWindow?.toFront() },
                menu = {
                    if (recState == Recorder.State.IDLE) {
                        Item(tr("Mulai merekam", "Start recording"), onClick = ::startRecording)
                    } else {
                        Item(tr("Merekam ${formatTimestamp(recMs)}", "Recording ${formatTimestamp(recMs)}"), enabled = false, onClick = {})
                        Item(if (recState == Recorder.State.RECORDING) tr("Jeda", "Pause") else tr("Lanjutkan merekam", "Resume recording"), onClick = ::pauseOrResume)
                        Item(tr("Berhenti dan simpan", "Stop and save"), onClick = ::stopRecording)
                    }
                    Item(if (pillVisible) tr("Sembunyikan pil perekam", "Hide recorder pill") else tr("Tampilkan pil perekam", "Show recorder pill"), onClick = { pillVisible = !pillVisible })
                    Separator()
                    job?.let { j ->
                        Item("${statusLabel(j.kind)} ${(j.fraction * 100).toInt()}%: " + (recordings.firstOrNull { it.id == j.recordingId }?.doc?.meta?.title ?: ""), enabled = false, onClick = {})
                    }
                    if (Jobs.pending.isNotEmpty()) Item(tr("${Jobs.pending.size} proses menunggu", "${Jobs.pending.size} jobs waiting"), enabled = false, onClick = {})
                    if (recordings.isNotEmpty()) Menu(tr("Rekaman terakhir", "Recent recordings")) {
                        recordings.take(8).forEach { r ->
                            Item(r.doc.meta.title, onClick = { go(Page.Rec(r.id)); mainVisible = true; mainWindow?.toFront() })
                        }
                    }
                    Separator()
                    Item(tr("Buka Kerani", "Open Kerani"), onClick = { mainVisible = true; mainWindow?.toFront() })
                    Item(tr("Impor audio…", "Import audio…"), onClick = { mainVisible = true; mainWindow?.let { openImportDialog(it) } })
                    Item(tr("Pengaturan…", "Settings…"), onClick = { showSettings = true })
                    Separator()
                    Item(tr("Keluar Kerani", "Quit Kerani"), onClick = ::quit)
                },
            )
        }

        // Pil perekam melayang: kecil, selalu di atas, bisa digeser.
        if (pillVisible) {
            val screen = remember { java.awt.Toolkit.getDefaultToolkit().screenSize }
            val pillState = rememberWindowState(
                width = 400.dp, height = 64.dp,
                position = WindowPosition((screen.width - 440).dp, 44.dp),
            )
            val pillHasText = livePartial.isNotBlank() || liveLines.isNotEmpty()
            LaunchedEffect(pillHasText) { pillState.size = DpSize(400.dp, if (pillHasText) 128.dp else 64.dp) }
            Window(
                onCloseRequest = { pillVisible = false },
                state = pillState,
                title = tr("Perekam Kerani", "Kerani recorder"),
                undecorated = true,
                transparent = true,
                alwaysOnTop = true,
                resizable = false,
                focusable = true,
            ) {
                RecorderPill(
                    state = recState, elapsedMs = recMs, levels = recLevels, warning = recWarning,
                    onToggle = ::pauseOrResume,
                    onStop = ::stopRecording,
                    onOpenMain = { mainVisible = true; mainWindow?.toFront() },
                    onHide = { pillVisible = false },
                    liveText = livePartial.ifBlank { liveLines.lastOrNull()?.text.orEmpty() },
                    liveIsPartial = livePartial.isNotBlank(),
                )
            }
        }

        Window(
            onCloseRequest = { if (traySupported) mainVisible = false else quit() },
            visible = mainVisible,
            title = "Kerani",
            icon = appIcon,
            state = rememberWindowState(width = 1240.dp, height = 820.dp),
        ) {
            remember {
                mainWindow = window
                window.minimumSize = java.awt.Dimension(720, 520)
                // Bilah judul transparan: isi jendela sampai ke atas, seperti Claude Duet.
                window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
                window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
                window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
                // Klik ikon di Dock menampilkan jendela lagi setelah ditutup.
                runCatching {
                    java.awt.Desktop.getDesktop().addAppEventListener(java.awt.desktop.AppReopenedListener { SwingUtilities.invokeLater { mainVisible = true } })
                }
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
            val openPlayer = remember { arrayOfNulls<Player>(1) }
            fun deleteSelected() {
                val rec = selected ?: return
                if (!Jobs.isBusy(rec.id)) confirmDelete = rec
            }
            // Notula 0.3.4: pindah ke Sampah setelah dikonfirmasi; bisa dikembalikan selama 30 hari.
            fun moveToTrash(rec: Recording) {
                if (Jobs.isBusy(rec.id) || rec !in recordings) return
                openPlayer[0]?.close()
                runCatching { Trash.put(rec) }.onFailure { e ->
                    Log.write("sampah", "gagal memindah ${rec.id}: ${e.message}")
                    message = tr("Rekaman tidak bisa dihapus: ${e.message}", "Couldn't delete the recording: ${e.message}")
                    return
                }
                recordings.remove(rec)
                notice = tr("Dipindah ke Sampah: ${rec.doc.meta.title}. Buka lewat menu Berkas > Sampah.", "Moved to Trash: ${rec.doc.meta.title}. Open it from File > Trash.")
                backStack.removeAll { it == Page.Rec(rec.id) }
                fwdStack.removeAll { it == Page.Rec(rec.id) }
                page = Page.All
            }
            fun exportNotula() {
                val rec = selected ?: return
                val dialog = FileDialog(window, tr("Ekspor rekaman", "Export recording"), FileDialog.SAVE)
                dialog.file = rec.doc.meta.title + ".notula"
                dialog.isVisible = true
                val name = dialog.file ?: return
                val out = File(dialog.directory, if (name.endsWith(".notula")) name else "$name.notula")
                thread { runCatching { rec.export(out) }.onFailure { e -> SwingUtilities.invokeLater { message = tr("Ekspor gagal: ${e.message}", "Export failed: ${e.message}") } } }
            }
            MenuBar {
                Menu(tr("Berkas", "File")) {
                    Item(tr("Rekam baru", "New recording"), enabled = recState == Recorder.State.IDLE, onClick = ::startRecording)
                    Item(tr("Impor audio…", "Import audio…"), onClick = { openImportDialog(window) })
                    Item(tr("Ekspor…", "Export…"), enabled = selected != null, onClick = { exportRec = selected })
                    Item(tr("Ekspor .notula…", "Export .notula…"), enabled = selected != null, onClick = ::exportNotula)
                    Item(tr("Hapus rekaman…", "Delete recording…"), enabled = selected != null && !Jobs.isBusy(selected.id), onClick = ::deleteSelected)
                    Item(tr("Sampah…", "Trash…"), onClick = { showTrash = true })
                    Separator()
                    Item(tr("Keluar", "Quit"), onClick = ::quit)
                }
                Menu("Kerani") {
                    Item(tr("Pengaturan…", "Settings…"), onClick = { showSettings = true })
                    Item(tr("Cek Pembaruan…", "Check for Updates…"), onClick = { showSettings = true; checkUpdate() })
                }
                Menu(tr("Tampilan", "View")) {
                    Item(if (sidebarOpen) tr("Sembunyikan sidebar", "Hide sidebar") else tr("Tampilkan sidebar", "Show sidebar"), onClick = { sidebarOpen = !sidebarOpen })
                    Item(if (pillVisible) tr("Sembunyikan pil perekam", "Hide recorder pill") else tr("Tampilkan pil perekam", "Show recorder pill"), onClick = { pillVisible = !pillVisible })
                    Separator()
                    Item(tr("Tema: Ikuti sistem", "Theme: System"), onClick = { theme = "system"; Settings.theme = "system" })
                    Item(tr("Tema: Terang", "Theme: Light"), onClick = { theme = "light"; Settings.theme = "light" })
                    Item(tr("Tema: Gelap", "Theme: Dark"), onClick = { theme = "dark"; Settings.theme = "dark" })
                }
            }

            // Pemutar audio untuk rekaman yang dibuka, dipakai bersama oleh transkrip dan bilah bawah.
            val player = remember(selected?.id) { selected?.takeIf { it.wav.exists() }?.let { Player(it.wav) } }
            openPlayer[0] = player
            DisposableEffect(selected?.id) { onDispose { player?.close() } }
            var posMs by remember(selected?.id) { mutableStateOf(0L) }
            LaunchedEffect(selected?.id) { while (true) { posMs = player?.positionMs ?: 0L; delay(200) } }
            val listState = remember(selected?.id) { androidx.compose.foundation.lazy.LazyListState() }
            val req = seekRequest
            LaunchedEffect(req) {
                if (req != null && selected != null && req.first == selected.id) {
                    tab = 0
                    player?.seek(req.second)
                    if (player != null && !player.playing) player.play()
                    posMs = req.second
                    val idx = selected.doc.segments.indexOfLast { it.startMs <= req.second }.coerceAtLeast(0)
                    if (selected.doc.segments.isNotEmpty()) runCatching { listState.animateScrollToItem(idx) }
                    seekRequest = null
                }
            }

            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    val narrow = maxWidth < 880.dp
                    val showSidebar = sidebarOpen && !(narrow && page is Page.Rec && maxWidth < 760.dp)
                    Row(Modifier.fillMaxSize()) {
                        if (showSidebar) {
                            Sidebar(
                                recordings = recordings, page = page, job = job, docTick = docTick,
                                canBack = backStack.isNotEmpty(), canForward = fwdStack.isNotEmpty(),
                                onGo = { go(it); if (it is Page.Rec) tab = 0 },
                                onBack = ::goBack, onForward = ::goForward,
                                onHide = { sidebarOpen = false },
                                onSettings = { showSettings = true },
                                modifier = Modifier.width(if (narrow) 230.dp else 272.dp).fillMaxHeight(),
                                recording = recState != Recorder.State.IDLE,
                            )
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            val doc = remember(selected?.id, docTick) { selected?.doc }
                            val actions = if (selected != null && doc != null) {
                                val busy = Jobs.isBusy(selected.id)
                                val audio = selected.wav.exists()
                                listOf(
                                    MenuAction(if (doc.segments.isEmpty()) tr("Transkrip", "Transcribe") else tr("Transkrip ulang", "Transcribe again"), audio && !busy) { Jobs.enqueue(selected, JobKind.TRANSCRIBE) },
                                    MenuAction(tr("Rapikan", "Refine"), audio && !busy) { Jobs.enqueue(selected, JobKind.REFINE) },
                                    MenuAction(tr("Kenali pembicara", "Identify speakers"), audio && !busy && doc.segments.isNotEmpty()) { Jobs.enqueue(selected, JobKind.SPEAKERS) },
                                    MenuAction(tr("Buat catatan rapat", "Create meeting notes"), !busy && doc.segments.isNotEmpty()) { tab = 1; Jobs.enqueue(selected, JobKind.NOTES) },
                                    MenuAction(tr("Ekspor…", "Export…")) { exportRec = selected },
                                    MenuAction(tr("Ekspor .notula…", "Export .notula…")) { exportNotula() },
                                    MenuAction(tr("Hapus rekaman…", "Delete recording…"), !busy) { deleteSelected() },
                                )
                            } else emptyList()
                            TopBar(
                                title = when (page) {
                                    Page.All -> tr("Semua berkas", "All files")
                                    Page.Jobs -> tr("Proses", "Jobs")
                                    Page.Live -> tr("Rekaman baru", "New recording")
                                    is Page.Rec -> doc?.meta?.title ?: ""
                                },
                                sidebarOpen = showSidebar,
                                actions = actions,
                                job = job?.takeIf { it.recordingId == selected?.id },
                                canBack = backStack.isNotEmpty(), canForward = fwdStack.isNotEmpty(),
                                onShowSidebar = { sidebarOpen = true },
                                onBack = ::goBack, onForward = ::goForward,
                                accent = selected?.let { recColor(it.id) },
                            )
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when (val p = page) {
                                    Page.All -> AllFilesPage(recordings, job, docTick) { go(Page.Rec(it.id)); tab = 0 }
                                    Page.Jobs -> JobsPage(recordings, job) { go(Page.Rec(it.id)); tab = 0 }
                                    Page.Live -> LivePage(recState, recMs, liveLines, livePartial, liveStatus, liveLag, LiveTranscript.error)
                                    is Page.Rec -> if (selected == null || doc == null) {
                                        CenteredColumn { Text(tr("Rekaman tidak ditemukan.", "Recording not found."), modifier = Modifier.padding(top = 12.dp)) }
                                    } else {
                                        RecordingPage(selected, doc, job, docTick, tab, { tab = it }, player, posMs, { posMs = it }, listState, onExport = { exportRec = selected }, onSaved = { docTick++ })
                                    }
                                }
                            }
                            BottomBar(
                                player = player, posMs = posMs, onSeek = { posMs = it },
                                recState = recState, recMs = recMs,
                                onImport = { openImportDialog(window) },
                                onRecord = ::startRecording,
                                onPauseRecord = ::pauseOrResume,
                                onStopRecord = ::stopRecording,
                            )
                            if (notice.isNotBlank()) {
                                Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(notice, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { notice = "" }) { Text(tr("Tutup", "Close")) }
                                    }
                                }
                            }
                            if (message.isNotBlank()) {
                                Surface(color = MaterialTheme.colorScheme.errorContainer) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { message = "" }) { Text(tr("Tutup", "Close")) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            confirmDelete?.let { rec ->
                AlertDialog(
                    onDismissRequest = { confirmDelete = null },
                    title = { Text(tr("Hapus rekaman?", "Delete recording?")) },
                    text = {
                        Text(
                            tr(
                                "\"${rec.doc.meta.title}\" dipindah ke Sampah dan dihapus permanen setelah 30 hari.",
                                "\"${rec.doc.meta.title}\" moves to Trash and is deleted for good after 30 days.",
                            ) + if (DeskSync.book.peers().isEmpty()) "" else tr(
                                " Setelah sinkron, rekaman ini juga dihapus di HP yang terpasang.",
                                " After syncing, it is also deleted on the paired phone.",
                            ),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { confirmDelete = null; moveToTrash(rec) }) {
                            Text(tr("Hapus", "Delete"), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr("Batal", "Cancel")) } },
                )
            }
            exportRec?.let { rec ->
                ExportDialog(
                    rec,
                    onDismiss = { exportRec = null },
                    onExport = { format, withTranscript ->
                        exportRec = null
                        val dialog = FileDialog(window, tr("Ekspor", "Export"), FileDialog.SAVE)
                        dialog.file = Export.fileName(rec.doc.meta.title, format.ext)
                        dialog.isVisible = true
                        val name = dialog.file
                        if (name != null) {
                            val out = File(dialog.directory, if (name.endsWith(".${format.ext}", ignoreCase = true)) name else "$name.${format.ext}")
                            notice = tr("Mengekspor ${out.name}…", "Exporting ${out.name}…")
                            thread {
                                runCatching { Export.write(rec, format, withTranscript, out) }
                                    .onSuccess { SwingUtilities.invokeLater { notice = tr("Tersimpan: ${out.name} (di ${out.parentFile.name})", "Saved: ${out.name} (in ${out.parentFile.name})") } }
                                    .onFailure { e ->
                                        Log.write("ekspor", "gagal ${format.name}: ${e.message}")
                                        SwingUtilities.invokeLater { notice = ""; message = tr("Ekspor gagal: ${e.message}", "Export failed: ${e.message}") }
                                    }
                            }
                        }
                    },
                )
            }
        }
        if (showTrash) {
            TrashWindow(
                onRestored = { r -> if (recordings.none { it.id == r.id }) recordings.add(0, r); go(Page.Rec(r.id)); docTick++ },
                onClose = { showTrash = false },
            )
        }
        if (showSettings) {
            SettingsWindow(
                onOpenTrash = { showTrash = true },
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

/** Halaman satu rekaman: info, tab Transkrip | Catatan rapat | Ringkasan, isi dalam kartu membulat. */
@Composable
private fun RecordingPage(
    rec: Recording,
    doc: NotulaDocument,
    job: JobStatus?,
    docTick: Int,
    tab: Int,
    onTab: (Int) -> Unit,
    player: Player?,
    posMs: Long,
    onPos: (Long) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onExport: () -> Unit,
    onSaved: () -> Unit,
) {
    CenteredColumn {
        Column(Modifier.fillMaxSize()) {
            Text(
                SimpleDateFormat(tr("d MMMM yyyy, HH.mm", "MMMM d, yyyy, h:mm a"), idLocale).format(Date(doc.meta.createdAtEpochMs)) + " · " + formatDuration(doc.meta.durationMs) +
                    (if (doc.segments.isNotEmpty()) tr(" · ${doc.segments.size} segmen", " · ${doc.segments.size} segments") else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
            )
            TabRow(
                selectedTabIndex = tab,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
            ) {
                listOf(tr("Transkrip", "Transcript"), tr("Catatan rapat", "Meeting notes"), tr("Ringkasan", "Overview")).forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { onTab(i) }, text = { Text(label, maxLines = 1, softWrap = false) })
                }
            }
            Spacer(Modifier.height(10.dp))
            val running = job?.takeIf { it.recordingId == rec.id }
            val queued = Jobs.pending.filter { it.first == rec.id }.map { it.second }
            if (running != null || queued.isNotEmpty()) {
                ProgressCard(running, queued, onCancel = { Jobs.cancel(rec.id) })
                Spacer(Modifier.height(10.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> Column(Modifier.fillMaxSize()) {
                        TranscriptActions(rec, doc, busy = running != null || queued.isNotEmpty(), onExport = onExport)
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.weight(1f)) { TranscriptPanel(rec, doc, player, posMs, listState, onPos) }
                    }
                    1 -> NotesColumn(rec, job, docTick, onSaved = onSaved, modifier = Modifier.fillMaxSize())
                    else -> OverviewPanel(rec, doc, onOpenNotes = { onTab(1) })
                }
            }
        }
    }
}

/** Tombol kecil di atas transkrip; membungkus ke baris baru bila jendela sempit (tidak ada teks tegak). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TranscriptActions(rec: Recording, doc: NotulaDocument, busy: Boolean, onExport: () -> Unit) {
    val hasAudio = rec.wav.exists()
    fun label(kind: JobKind, base: String): String {
        val f = Jobs.savedFraction(rec, kind)
        return if (f > 0f) tr("Lanjutkan ${kind.label.lowercase()} (${(f * 100).toInt()}%)", "Resume ${jobName(kind).lowercase()} (${(f * 100).toInt()}%)") else base
    }
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { Jobs.enqueue(rec, JobKind.TRANSCRIBE) }, enabled = hasAudio && !busy, shape = PillShape, modifier = Modifier.height(38.dp)) {
            Text(label(JobKind.TRANSCRIBE, if (doc.segments.isEmpty()) tr("Transkrip", "Transcribe") else tr("Transkrip ulang", "Transcribe again")), maxLines = 1, softWrap = false)
        }
        OutlinedButton(onClick = { Jobs.enqueue(rec, JobKind.REFINE) }, enabled = hasAudio && !busy, shape = PillShape, modifier = Modifier.height(38.dp)) {
            Text(label(JobKind.REFINE, tr("Rapikan", "Refine")), maxLines = 1, softWrap = false)
        }
        OutlinedButton(onClick = { Jobs.enqueue(rec, JobKind.SPEAKERS) }, enabled = hasAudio && !busy && doc.segments.isNotEmpty(), shape = PillShape, modifier = Modifier.height(38.dp)) {
            Text(label(JobKind.SPEAKERS, tr("Kenali pembicara", "Identify speakers")), maxLines = 1, softWrap = false)
        }
        OutlinedButton(onClick = onExport, shape = PillShape, modifier = Modifier.height(38.dp)) {
            AppIcon("ic_ekspor", size = 16.dp, tint = LocalContentColor.current)
            Spacer(Modifier.width(6.dp))
            Text(tr("Ekspor", "Export"), maxLines = 1, softWrap = false)
        }
    }
}

/** Nama proses dalam bahasa antarmuka. */
internal fun jobName(kind: JobKind): String = when (kind) {
    JobKind.TRANSCRIBE -> tr("Transkrip", "Transcription")
    JobKind.REFINE -> tr("Rapikan", "Refine")
    JobKind.SPEAKERS -> tr("Kenali pembicara", "Speaker identification")
    JobKind.NOTES -> tr("Catatan rapat", "Meeting notes")
}

/** Logo HP di petak putih (titik merah dan baris hitam tetap terbaca di mode gelap). */
@Composable
internal fun LogoTile(size: androidx.compose.ui.unit.Dp, animating: Boolean = false) {
    Surface(shape = RoundedCornerShape(size * 0.22f), color = Color.White, modifier = Modifier.size(size)) {
        // Notula 0.2.18: logo digambar ulang agar bisa beranimasi saat memuat atau memproses.
        Box(contentAlignment = Alignment.Center) { LogoMark(size * 0.66f, animating) }
    }
}

internal fun statusLabel(kind: JobKind) = when (kind) {
    JobKind.TRANSCRIBE -> tr("Mentranskrip", "Transcribing")
    JobKind.REFINE -> tr("Merapikan", "Refining")
    JobKind.SPEAKERS -> tr("Mengenali pembicara", "Identifying speakers")
    JobKind.NOTES -> tr("Membuat catatan", "Writing notes")
}

@Composable
internal fun ThinProgress(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().height(4.dp),
        color = MaterialTheme.colorScheme.onBackground,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

@Composable
private fun ProgressCard(running: JobStatus?, queued: List<JobKind>, onCancel: () -> Unit) {
    AppCard(container = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(running?.phase ?: tr("Menunggu giliran", "Waiting in line"), style = MaterialTheme.typography.titleSmall)
                    val extra = buildList {
                        running?.let { add("${(it.fraction * 100).toInt()}%") }
                        running?.etaMs?.let { add(tr("perkiraan sisa ±${formatDuration(it)}", "about ${formatDuration(it)} left")) }
                        if (queued.isNotEmpty()) add(tr("berikutnya: ", "next: ") + queued.joinToString { it.label })
                    }
                    if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onCancel, shape = PillShape) { Text(tr("Batal", "Cancel")) }
            }
            ThinProgress(running?.fraction ?: 0f)
            Text(
                tr("Kemajuan disimpan berkala. Bila dibatalkan atau ${Platform.device} mati, proses dilanjutkan dari titik terakhir.", "Progress is saved regularly. If cancelled or the ${Platform.device} shuts down, it resumes from the last point."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
        NoteHeading(tr("Ringkasan", "Summary"))
        Text(d.brief, style = MaterialTheme.typography.bodyMedium)
    }
    if (d.topics.isNotEmpty()) {
        NoteHeading(tr("Pembahasan", "Discussion"))
        d.topics.forEachIndexed { i, t ->
            Text("${i + 1}. ${t.title}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
            t.points.forEach { p -> NoteLine(rec.id, "•", p.text, p.atMs) }
        }
    }
    NoteHeading(tr("Keputusan", "Decisions"))
    if (d.decisions.isEmpty()) Text(tr("Tidak ada keputusan yang tercatat.", "No decisions recorded."), style = MaterialTheme.typography.bodySmall, color = muted)
    d.decisions.forEachIndexed { i, p -> NoteLine(rec.id, "${i + 1}.", p.text, p.atMs) }
    NoteHeading(tr("Tindak lanjut", "Action items"))
    if (d.actions.isEmpty()) Text(tr("Tidak ada tindak lanjut yang tercatat.", "No action items recorded."), style = MaterialTheme.typography.bodySmall, color = muted)
    else Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp))) {
        val w = floatArrayOf(0.46f, 0.24f, 0.18f, 0.12f)
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 6.dp)) {
            listOf(tr("Apa", "What"), tr("Siapa", "Who"), tr("Tenggat", "Due"), "").forEachIndexed { i, h ->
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
        SectionTitle(tr("Catatan rapat", "Meeting notes"))
        if (rec == null) {
            Text(tr("Pilih berkas untuk melihat catatannya.", "Pick a file to see its notes."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Text(if (hasNotes) tr("Buat ulang catatan rapat", "Recreate meeting notes") else tr("Buat catatan rapat", "Create meeting notes"))
        }
        // 0.2.16: bahasa catatan rapat dipilih langsung di sini (juga ada di Pengaturan).
        var notesLang by remember { mutableStateOf(Settings.notesLanguage) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Bahasa catatan", "Notes language"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp))
            Segmented(listOf("auto" to tr("Otomatis", "Automatic"), "id" to "Indonesia", "en" to "English"), notesLang) { notesLang = it; Settings.notesLanguage = it }
        }
        if (notesLang == "auto" && doc.segments.isNotEmpty()) {
            val detected = remember(doc) { id.tragulus.notula.desktop.engine.NotesLanguage.detect(doc) }
            Text(
                tr("Otomatis: catatan dibuat dalam bahasa ${if (detected == "en") "Inggris" else "Indonesia"}, bahasa yang paling banyak dipakai di rapat ini.",
                    "Automatic: notes will be in ${if (detected == "en") "English" else "Indonesian"}, the language used most in this meeting."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            when {
                doc.segments.isEmpty() -> tr("Transkrip dulu. Catatan dibuat dari transkrip.", "Transcribe first. Notes are made from the transcript.")
                engine == Notes.Engine.APPLE -> tr("Dibuat di Mac ini tanpa internet dengan Apple Intelligence.", "Made on this Mac without internet using Apple Intelligence.")
                else -> tr("Dibuat di ${Platform.device} ini tanpa internet dengan ${engine.label}.", "Made on this ${Platform.device} without internet using ${engine.label}.") +
                    (engine.model?.takeIf { !it.installed }?.let { m -> tr(" Model (±${String.format(idLocale, "%.1f", m.approxBytes / 1e9)} GB) diunduh sekali saat pertama dipakai.", " The model (±${String.format(idLocale, "%.1f", m.approxBytes / 1e9)} GB) downloads once on first use.") } ?: "")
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
                title = { Text(tr("Buat ulang catatan rapat?", "Recreate meeting notes?")) },
                text = { Text(tr("Catatan yang sudah Anda sunting akan diganti dengan draf baru dari transkrip.", "Notes you edited will be replaced with a new draft from the transcript.")) },
                confirmButton = { TextButton(onClick = { confirmReplace = false; Jobs.enqueue(rec, JobKind.NOTES) }) { Text(tr("Buat ulang", "Recreate")) } },
                dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text(tr("Batal", "Cancel")) } },
            )
        }
        if (draft && hasNotes) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(tr("Draf AI", "AI draft"), content = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    tr("Periksa dulu. Tekan menit untuk mendengar bagian itu.", "Check it first. Press a minute to hear that part."),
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
            if (participants.isEmpty()) tr("Peserta: belum dikenali. Tekan Kenali pembicara.", "Participants: not identified yet. Press Identify speakers.") else tr("Peserta: ", "Participants: ") + participants.joinToString(", "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (hasNotes) Segmented(listOf("lihat" to tr("Lihat", "View"), "sunting" to tr("Sunting", "Edit")), mode, modifier = Modifier.padding(top = 4.dp)) { mode = it }

        if (hasNotes && mode == "lihat") {
            NotesView(rec, doc)
            return@Column
        }
        if (!hasNotes) Text(
            tr("Belum ada catatan. Buat dari transkrip, atau tulis sendiri di bawah.", "No notes yet. Create them from the transcript, or write your own below."),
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
                label = { Text(tr("Ringkasan", "Summary")) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = topics, onValueChange = { topics = it; dirty = true },
                label = { Text(tr("Pembahasan", "Discussion")) }, minLines = 4, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(tr("Tulis ### Judul topik, lalu satu poin per baris diawali -. Menit seperti [12:34] boleh di akhir.", "Write ### Topic title, then one point per line starting with -. A minute like [12:34] may go at the end.")) },
            )
            OutlinedTextField(
                value = decisions, onValueChange = { decisions = it; dirty = true },
                label = { Text(tr("Keputusan", "Decisions")) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(tr("Satu keputusan per baris.", "One decision per line.")) },
            )
            Text(tr("Tindak lanjut", "Action items"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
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
                            label = { Text(tr("Tugas", "Task")) }, modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = a.owner, onValueChange = { actions[i] = a.copy(owner = it); dirty = true },
                                label = { Text(tr("Penanggung jawab", "Owner")) }, singleLine = true, modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = a.due, onValueChange = { actions[i] = a.copy(due = it); dirty = true },
                                label = { Text(tr("Tenggat", "Due")) }, singleLine = true, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            OutlinedButton(onClick = { actions.add(EditAction("", "", "")); dirty = true }, shape = PillShape) { Text(tr("Tambah tindak lanjut", "Add action item")) }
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
            ) { Text(if (dirty || (draft && hasNotes)) tr("Simpan catatan", "Save notes") else tr("Tersimpan", "Saved")) }
        }
    }
}

/** Pengaturan, sama isinya dan gayanya dengan HP: tampilan, model, catatan rapat, ruang simpan, proses, pembaruan, tentang. */
@Composable
private fun SettingsWindow(
    onOpenTrash: () -> Unit,
    theme: String,
    onTheme: (String) -> Unit,
    updateState: String?,
    updateAvailable: Update.Result.Available?,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: (Update.Result.Available) -> Unit,
    onClose: () -> Unit,
) {
    DialogWindow(onCloseRequest = onClose, title = tr("Pengaturan", "Settings"), state = rememberDialogState(size = DpSize(600.dp, 780.dp))) {
        var refineModel by remember { mutableStateOf(Settings.refineModel) }
        var gpuOn by remember { mutableStateOf(Settings.gpuEnabled) }
        var notesEngine by remember { mutableStateOf(Settings.notesEngine) }
        var uiLang by remember { mutableStateOf(Settings.uiLanguage) }
        var notesLang by remember { mutableStateOf(Settings.notesLanguage) }
        var transcriptLang by remember { mutableStateOf(Settings.transcriptLanguage) }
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
                Text(tr("Pengaturan", "Settings"), style = MaterialTheme.typography.headlineMedium)

                SectionTitle(tr("Tampilan", "Appearance"))
                Text(tr("Tema", "Theme"), style = MaterialTheme.typography.bodyLarge)
                Segmented(listOf("system" to tr("Ikuti sistem", "System"), "light" to tr("Terang", "Light"), "dark" to tr("Gelap", "Dark")), theme, onSelect = onTheme)
                Text(tr("Bahasa", "Language"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                Segmented(listOf("system" to tr("Ikuti sistem", "System"), "id" to "Indonesia", "en" to "English"), uiLang) { uiLang = it; Lang.set(it) }
                Divider()

                SectionTitle(tr("Model suara", "Speech models"))
                Text(tr("Model Rapikan", "Refine model"), style = MaterialTheme.typography.bodyLarge)
                Hint(if (Platform.isPc && NativeLibs.whisperOnGpu) tr("Di PC ini keduanya berjalan di GPU (Vulkan). Paling teliti (Whisper large-v3-turbo) dianjurkan bila kartu grafis punya memori ±2 GB; Cepat (Whisper medium) sama dengan Transkrip.", "On this PC both run on the GPU (Vulkan). Most accurate (Whisper large-v3-turbo) is recommended if the graphics card has ±2 GB of memory; Fast (Whisper medium) is the same as Transcribe.") else if (Platform.isPc) tr("Di PC ini keduanya berjalan di CPU. Cepat (Whisper medium) dianjurkan; Paling teliti (Whisper large-v3-turbo) lebih lambat.", "On this PC both run on the CPU. Fast (Whisper medium) is recommended; Most accurate (Whisper large-v3-turbo) is slower.") else tr("Di Mac keduanya berjalan di GPU. Paling teliti (Whisper large-v3-turbo) dianjurkan; Cepat (Whisper medium) sama dengan Transkrip.", "On the Mac both run on the GPU. Most accurate (Whisper large-v3-turbo) is recommended; Fast (Whisper medium) is the same as Transcribe."))
                Segmented(listOf(MacModel.FAST.id to tr("Cepat", "Fast"), MacModel.ACCURATE.id to tr("Paling teliti", "Most accurate")), refineModel) {
                    refineModel = it; Settings.refineModel = it
                }
                if (Platform.isPc) {
                    Text(tr("Akselerasi GPU", "GPU acceleration"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                    Hint(gpuStatusText(gpuOn))
                    Segmented(listOf("on" to tr("Pakai GPU (Vulkan)", "Use GPU (Vulkan)"), "off" to tr("Hanya CPU", "CPU only")), if (gpuOn) "on" else "off") {
                        gpuOn = it == "on"; Settings.gpuEnabled = gpuOn
                    }
                }
                Text(tr("Bahasa rapat", "Meeting language"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                Hint(tr(
                    "Otomatis: tiap potongan ±20 detik dikenali sebagai bahasa Indonesia atau Inggris, cocok untuk rapat campuran. Pilih satu bahasa bila rapat seluruhnya berbahasa itu.",
                    "Automatic: each ±20-second piece is recognised as Indonesian or English, good for mixed meetings. Pick one language if the whole meeting is in it.",
                ))
                Segmented(listOf("auto" to tr("Otomatis (ID/EN)", "Automatic (ID/EN)"), "id" to "Indonesia", "en" to "English"), transcriptLang) { transcriptLang = it; Settings.transcriptLanguage = it }
                Divider()

                SectionTitle(tr("Catatan rapat", "Meeting notes"))
                Text(tr("Mesin catatan rapat", "Meeting notes engine"), style = MaterialTheme.typography.bodyLarge)
                Hint(tr("Membuat Pembahasan, Keputusan, dan Tindak lanjut dari transkrip, di ${Platform.device} ini tanpa internet. Hasilnya draf yang bisa disunting.", "Makes Discussion, Decisions, and Action items from the transcript, on this ${Platform.device} without internet. The result is an editable draft."))
                Segmented(Notes.Engine.entries.filter { it != Notes.Engine.APPLE || Platform.isMac }.map { it.id to it.label }, notesEngine) { notesEngine = it; Settings.notesEngine = it }
                Text(tr("Bahasa catatan rapat", "Meeting notes language"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                Hint(tr("Otomatis: mengikuti bahasa yang paling banyak dipakai di rapat itu.", "Automatic: follows the language used most in that meeting."))
                Segmented(listOf("auto" to tr("Otomatis", "Automatic"), "id" to "Indonesia", "en" to "English"), notesLang) { notesLang = it; Settings.notesLanguage = it }
                if (Platform.isPc) Hint(tr("Otomatis memakai Qwen3 4B (±2,5 GB, diunduh sekali). Gemma 3 4B pilihan lain dengan ukuran serupa. Keduanya berjalan di CPU.", "Automatic uses Qwen3 4B (±2.5 GB, downloaded once). Gemma 3 4B is another option of similar size. Both run on the CPU."))
                else Hint(
                    "Apple Intelligence: " + (apple?.let { Notes.appleReadable(it) } ?: tr("memeriksa…", "checking…")) + "\n" +
                        tr("Otomatis memakai Apple Intelligence bila tersedia dan mendukung bahasa Indonesia; bila tidak, Qwen3 4B (±2,5 GB, diunduh sekali). Gemma 3 4B pilihan lain dengan ukuran serupa.", "Automatic uses Apple Intelligence when available and it supports Indonesian; otherwise Qwen3 4B (±2.5 GB, downloaded once). Gemma 3 4B is another option of similar size."),
                )
                Divider()

                PhoneSyncSection()
                Divider()

                SectionTitle(tr("Ruang simpan", "Storage"))
                key(sizes) {
                    MacModel.entries.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (m.installed) tr("Terpasang · ${m.sizeOnDisk / 1_000_000} MB", "Installed · ${m.sizeOnDisk / 1_000_000} MB") else tr("Belum diunduh (±${m.approxBytes / 1_000_000} MB)", "Not downloaded (±${m.approxBytes / 1_000_000} MB)"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (m.installed) {
                                TextButton(onClick = { m.delete(); sizes++ }, enabled = Jobs.status == null) { Text(tr("Hapus", "Delete")) }
                            } else {
                                OutlinedButton(shape = PillShape, enabled = downloading == null, onClick = {
                                    downloading = m.id
                                    thread(name = "notula-unduh") {
                                        val r = runCatching { m.download { d, t -> dlFrac = d.toFloat() / t; true } }
                                        SwingUtilities.invokeLater { downloading = null; sizes++ }
                                        r.onFailure { Log.write("model", "unduh ${m.id} gagal: ${it.message}") }
                                    }
                                }) { Text(tr("Unduh", "Download")) }
                            }
                        }
                        if (downloading == m.id) ThinProgress(dlFrac)
                    }
                    Hint(tr("Pustaka rekaman: ${Paths.sizeOf(Paths.library) / 1_000_000} MB di ${Paths.root.path}", "Recording library: ${Paths.sizeOf(Paths.library) / 1_000_000} MB in ${Paths.root.path}"))
                }
                OutlinedButton(onClick = onOpenTrash, shape = PillShape) { Text(tr("Buka Sampah", "Open Trash")) }
                Divider()

                SectionTitle(tr("Proses", "Jobs"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Jobs.cancelAllJobs() }, shape = PillShape) { Text(tr("Hentikan semua proses", "Stop all jobs")) }
                    OutlinedButton(onClick = {
                        Log.write("app", "Kirim log dibuka")
                        Platform.reveal(Log.file)
                    }, shape = PillShape) { Text(tr("Kirim log", "Send log")) }
                }
                Hint(tr("Kirim log membuka Finder di berkas proses.log; lampirkan berkas itu ke pesan. Isinya tanpa teks transkrip.", "Send log opens Finder at proses.log; attach that file to a message. It has no transcript text."))
                Divider()

                SectionTitle(tr("Pembaruan", "Updates"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onCheckUpdate, shape = PillShape) { Text(tr("Cek Pembaruan", "Check for Updates")) }
                    updateAvailable?.let { a -> Button(onClick = { onInstallUpdate(a) }, shape = PillShape) { Text(tr("Unduh ${a.version}", "Download ${a.version}")) } }
                }
                updateState?.let { Hint(it) }
                Divider()

                SectionTitle(tr("Tentang", "About"))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LogoTile(40.dp)
                    Column {
                        Text("Kerani ${Paths.version}", style = MaterialTheme.typography.titleMedium)
                        Hint(if (Platform.isWindows) tr("untuk Windows (x64)", "for Windows (x64)") else if (Platform.isLinux) tr("untuk Linux (x64)", "for Linux (x64)") else tr("untuk Mac (Apple Silicon)", "for Mac (Apple Silicon)"))
                    }
                }
                Hint(
                    tr(
                        "Kerani berarti juru tulis: pegawai yang mencatat, mengetik, dan mengurus surat. Kata ini masuk ke bahasa Indonesia dari bahasa Melayu, berkerabat dengan karānī dalam bahasa Hindi, dan berakar pada kata Sanskerta karaṇa." +
                            " Aplikasi ini kerani untuk rapat Anda: mendengarkan, lalu menuliskannya.",
                        "Kerani is the Indonesian word for an office clerk or scribe, someone who takes notes, types and handles letters. It came into Indonesian from Malay, is related to Hindi karānī, and goes back to Sanskrit karaṇa." +
                            " This app is a kerani for your meetings: it listens, then writes it down.",
                    ),
                )
                Hint(tr("Dibuat oleh Tragulus Workshop.", "Made by Tragulus Workshop."))
                Hint(
                    tr("Berbasis Trifer Noter (Apache-2.0). Transkripsi: whisper.cpp (MIT)${if (Platform.isMac) " dengan Metal" else " dengan Vulkan atau CPU"}; pembicara: sherpa-onnx (Apache-2.0); " +
                        "catatan rapat: llama.cpp (MIT) atau model Apple di perangkat. " +
                        "Model: Whisper oleh OpenAI (MIT); pyannote segmentation 3.0 oleh Hervé Bredin dan pyannote, CNRS (MIT); WeSpeaker CAM++ dengan data VoxCeleb (CC BY 4.0); Qwen3 4B oleh Qwen (Apache-2.0); Gemma 3 4B oleh Google DeepMind (Gemma Terms of Use, ai.google.dev/gemma/terms).", "Based on Trifer Noter (Apache-2.0). Transcription: whisper.cpp (MIT)${if (Platform.isMac) " with Metal" else " with Vulkan or CPU"}; speakers: sherpa-onnx (Apache-2.0); " +
                        "meeting notes: llama.cpp (MIT) or the on-device Apple model. " +
                        "Models: Whisper by OpenAI (MIT); pyannote segmentation 3.0 by Hervé Bredin and pyannote, CNRS (MIT); WeSpeaker CAM++ trained on VoxCeleb (CC BY 4.0); Qwen3 4B by Qwen (Apache-2.0); Gemma 3 4B by Google DeepMind (Gemma Terms of Use, ai.google.dev/gemma/terms)."),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text(tr("Tutup", "Close")) }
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

internal fun formatTimestamp(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

internal fun formatDuration(ms: Long): String {
    val min = (ms + 30_000) / 60_000
    return if (min >= 60) tr("${min / 60} jam ${min % 60} menit", "${min / 60} h ${min % 60} min") else if (min >= 1) tr("$min menit", "$min min") else tr("${ms / 1000} detik", "${ms / 1000} s")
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
        title = { Text(tr("Ekspor", "Export")) },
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
                        Text(tr("Sertakan transkrip lengkap", "Include the full transcript"), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                val empty = tr("Catatan rapat masih kosong; isi atau buat dulu di tab Catatan rapat.", "Meeting notes are empty; write or create them first in the Meeting notes tab.")
                val hint = when (format) {
                    Export.Format.NOTULA -> tr("Berisi audio, transkrip, pembicara, dan catatan rapat. Buka di Kerani HP lewat tombol Impor.", "Holds audio, transcript, speakers, and meeting notes. Open it in Kerani on the phone with Import.")
                    Export.Format.AI_MD, Export.Format.AI_ZIP -> tr("Prompt notulen, info rapat, catatan, dan transkrip lengkap untuk ditempel ke chat AI.", "A minutes prompt, meeting info, notes, and full transcript to paste into an AI chat.")
                    Export.Format.NOTES_MD -> if (hasNotes) tr("Catatan rapat rapi dalam Markdown: Ringkasan, Pembahasan per topik, Keputusan, tabel Tindak lanjut, menit asal. Enak dibuka di Obsidian, Notion, atau GitHub.", "Neat meeting notes in Markdown: Summary, Discussion by topic, Decisions, an Action items table, source minutes. Opens well in Obsidian, Notion, or GitHub.") else empty
                    else -> if (hasNotes) tr("Berisi info rapat, Ringkasan, Pembahasan per topik, Keputusan, dan tabel Tindak Lanjut.", "Holds meeting info, Summary, Discussion by topic, Decisions, and an Action items table.") else empty
                }
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { Button(onClick = { onExport(format, withTranscript && format.transcriptOption) }, shape = PillShape) { Text(tr("Ekspor…", "Export…")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Batal", "Cancel")) } },
    )
}

/** Notula 0.2.20 (Windows): keadaan GPU untuk Pengaturan. */
private fun gpuStatusText(on: Boolean): String {
    val now = when (NativeLibs.whisperVariant) {
        "vulkan" -> WhisperMac.gpuName?.let { g ->
            if (g.isBlank()) tr("Sekarang: Vulkan ada, tetapi tidak ada GPU yang cocok, jadi memakai CPU.", "Now: Vulkan is present but no suitable GPU was found, so the CPU is used.")
            else tr("Sekarang memakai GPU: $g.", "Now using the GPU: $g.")
        } ?: tr("Sekarang: Vulkan siap, GPU dipilih saat transkripsi pertama.", "Now: Vulkan is ready; the GPU is picked at the first transcription.")
        "cpu" -> tr("Sekarang memakai CPU.", "Now using the CPU.")
        else -> if (Platform.vulkanLoader) tr("Driver Vulkan terpasang di PC ini.", "A Vulkan driver is installed on this PC.")
        else tr("Driver Vulkan tidak ditemukan di PC ini, jadi CPU yang dipakai.", "No Vulkan driver was found on this PC, so the CPU is used.")
    }
    val changed = NativeLibs.whisperVariant.isNotEmpty() && on != (NativeLibs.whisperVariant == "vulkan") && (on.not() || Platform.vulkanLoader)
    return tr(
        "Transkrip, Rapikan, dan transkrip live memakai kartu grafis bila ada, dan kembali ke CPU bila tidak. ",
        "Transcription, Refine, and live transcript use the graphics card when there is one, and fall back to the CPU otherwise. ",
    ) + now + if (changed) tr(" Perubahan berlaku setelah Kerani dibuka ulang.", " The change applies after Kerani is reopened.") else ""
}
