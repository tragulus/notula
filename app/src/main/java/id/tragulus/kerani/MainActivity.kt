package id.tragulus.kerani

import id.tragulus.kerani.util.ProcessLog
import id.tragulus.kerani.util.AppLanguage
import id.tragulus.kerani.sync.PhoneSync
import id.tragulus.kerani.importer.Jobs
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.compose.currentBackStackEntryAsState
import id.tragulus.kerani.ui.drawer.AppDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import id.tragulus.kerani.ui.detail.DetailScreen
import id.tragulus.kerani.ui.detail.DetailViewModel
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import id.tragulus.kerani.ai.AiPrefs
import id.tragulus.kerani.asr.LiveModel
import id.tragulus.kerani.asr.ModelState
import id.tragulus.kerani.ui.send.SendToAiScreen
import id.tragulus.kerani.importer.ImportController
import id.tragulus.kerani.importer.ImportService
import id.tragulus.kerani.importer.PendingJobs
import id.tragulus.kerani.importer.JobKind
import id.tragulus.kerani.importer.NotulaImport
import id.tragulus.kerani.refine.RefineService
import id.tragulus.kerani.recording.Phase
import id.tragulus.kerani.recording.RecordingController
import id.tragulus.kerani.recording.RecordingService
import id.tragulus.kerani.recording.BackgroundRun
import id.tragulus.kerani.ui.about.AboutScreen
import id.tragulus.kerani.ui.home.HomeScreen
import id.tragulus.kerani.ui.home.HomeViewModel
import id.tragulus.kerani.ui.record.RecordScreen
import id.tragulus.kerani.ui.theme.KeraniAppTheme
import id.tragulus.kerani.settings.ThemeMode
import id.tragulus.kerani.ui.settings.ModelEntry
import id.tragulus.kerani.ui.settings.SettingsScreen
import id.tragulus.kerani.speakers.SpeakerService
import id.tragulus.kerani.ui.glossary.GlossaryScreen
import id.tragulus.kerani.ui.jobs.JobsScreen
import id.tragulus.kerani.ui.process.ProcessModeActivity
import id.tragulus.kerani.ui.search.SearchScreen
import id.tragulus.kerani.ui.speakers.VoiceProfilesScreen
import id.tragulus.kerani.ui.trash.TrashScreen

class MainActivity : ComponentActivity() {
    // Notula 0.2.16: bahasa antarmuka pilihan untuk Android 12 ke bawah (13+ diatur Android sendiri).
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as KeraniApp).container
        // Notula 0.2.11: lanjutkan Rapikan/Kenali pembicara yang terputus karena aplikasi dimatikan sistem.
        // Ditunda sebentar agar pemulihan status saat aplikasi mulai (RecordingRecovery) selesai lebih dulu.
        window.decorView.postDelayed({ Jobs.resumePending(this) }, 1_500)
        // Pemasangan baru: tawarkan unduhan model Indonesia, pembicara, dan Inggris; dilanjutkan di sini bila terputus.
        container.appScope.launch { container.openStarterModels() }
        container.appScope.launch {
            runCatching {
                PendingJobs.sweepImportSources(applicationContext) { container.database.recordingDao().allIds().toSet() }
            }
        }
        // Notula 0.3.0: sinkron Wi-Fi dengan komputer saat app tampil, lalu tiap 5 menit selama tetap tampil.
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                while (true) {
                    kotlinx.coroutines.delay(2_000)
                    PhoneSync.syncNow(applicationContext, quiet = true)
                    kotlinx.coroutines.delay(5 * 60_000L)
                }
            }
        }
        // Notula 0.3.5: siapkan model live saat app tampil dan tidak ada proses lain, supaya teks cepat muncul
        // ketika mulai merekam. Dilepas 2 menit setelah app ditinggalkan.
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                LiveModel.cancelLateRelease()
                try {
                    // Preload Sherpa hanya bila Sherpa mesin live terpilih; pengguna
                    // TinyASR tidak perlu model ±340 MB dimuat di latar.
                    combine(
                        container.modelStore.state,
                        ImportController.progress,
                        container.settings.liveEngine,
                    ) { m, jobs, engine ->
                        engine == "sherpa" && m is ModelState.Ready && jobs.isEmpty()
                    }.distinctUntilChanged().collect { ready ->
                        if (ready) LiveModel.preload(applicationContext, container.modelStore)
                    }
                } finally {
                    LiveModel.releaseLater()
                }
            }
        }
        setContent {
            // Notula: tema mengikuti pilihan di layar Pengaturan.
            val themeMode by container.settings.theme.collectAsState()
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            KeraniAppTheme(darkTheme = dark) {
                // Notula 0.2.8: selama Rapikan/Kenali pembicara/Impor berjalan dan aplikasi tampil, layar dibiarkan
                // menyala. Cadangan untuk HP yang tetap menahan proses di latar walau baterai sudah diatur.
                val runningJobs by ImportController.progress.collectAsState()
                val keepOn = runningJobs.isNotEmpty()
                androidx.compose.runtime.LaunchedEffect(keepOn) {
                    if (keepOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                val navController = rememberNavController()
                val aiPrefs = remember { AiPrefs(applicationContext) }
                var micDenied by remember { mutableStateOf(false) }
                var askConsent by remember { mutableStateOf(false) }
                var askBattery by remember { mutableStateOf(false) }
                val consentReminder by container.settings.consentReminder.collectAsState()
                val modelState by container.modelStore.state.collectAsState()
                val refineEnabled by container.settings.refineEnabled.collectAsState()
                val refineModel by container.settings.refineModel.collectAsState()
                val liveEngine by container.settings.liveEngine.collectAsState()
                val tinyLanguage by container.settings.tinyLanguage.collectAsState()
                var tinyInstalled by remember { mutableStateOf(container.tinyInstalledIds()) }
                var tinyDownloading by remember { mutableStateOf<String?>(null) }
                val starterState by container.starterModels.state.collectAsState()
                androidx.compose.runtime.LaunchedEffect(starterState::class) { tinyInstalled = container.tinyInstalledIds() }
                val activeWhisper = container.whisperFor(refineModel)
                val whisperState by activeWhisper.state.collectAsState()
                val mediumState by container.whisperMedium.state.collectAsState()
                val turboState by container.whisperTurbo.state.collectAsState()
                val speakerState by container.speakerModels.state.collectAsState()

                fun startAndOpen(skipConsent: Boolean = false) {
                    micDenied = false
                    // Notula: pengingat minta izin sebelum mulai merekam (bisa dimatikan di Pengaturan).
                    if (!skipConsent && consentReminder && RecordingController.state.value.phase == Phase.IDLE) {
                        askConsent = true
                        return
                    }
                    if (RecordingController.state.value.phase == Phase.IDLE) {
                        // Sisa rekaman sebelumnya (mis. dihentikan lewat notifikasi) jangan ikut membuka layarnya.
                        RecordingController.consumeFinished()
                        RecordingController.consumeError()
                        RecordingService.send(this@MainActivity, RecordingService.ACTION_START)
                        // Notula 0.2.7: tawarkan pengecualian penghemat baterai agar transkrip jalan saat layar terkunci.
                        if (!BackgroundRun.askedThisRun && !BackgroundRun.isExempt(this@MainActivity)) {
                            BackgroundRun.askedThisRun = true
                            askBattery = true
                        }
                    }
                    navController.navigate(ROUTE_RECORD) { launchSingleTop = true }
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) { result ->
                    // Izin notifikasi boleh ditolak; mikrofon wajib.
                    if (result[Manifest.permission.RECORD_AUDIO] == true || hasMic()) startAndOpen() else micDenied = true
                }

                val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        // Simpan izin baca selama mungkin (bila penyedia berkas mendukung); abaikan bila tidak.
                        runCatching {
                            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        if (NotulaImport.isNotula(this@MainActivity, uri)) {
                            // Notula 0.2.15: berkas .notula (mis. dari Notula Mac) dibuka langsung, tanpa transkripsi ulang.
                            val ctx = this@MainActivity
                            container.appScope.launch {
                                val result = runCatching { NotulaImport.import(ctx, container.database, uri) }
                                runOnUiThread {
                                    result.onSuccess { id ->
                                        Toast.makeText(ctx, R.string.import_notula_done, Toast.LENGTH_SHORT).show()
                                        navController.navigate("$ROUTE_DETAIL/$id")
                                    }.onFailure { e ->
                                        Toast.makeText(ctx, getString(R.string.import_notula_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        } else {
                            ImportService.enqueue(this@MainActivity, uri)
                            Toast.makeText(this@MainActivity, R.string.import_started, Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                fun recordClick() {
                    when {
                        RecordingController.state.value.phase != Phase.IDLE ->
                            navController.navigate(ROUTE_RECORD) { launchSingleTop = true }
                        hasMic() -> startAndOpen()
                        else -> permissionLauncher.launch(requiredPermissions())
                    }
                }
                fun importClick() {
                    // Impor memakai TinyASR (bawaan) tanpa model Sherpa; gerbang
                    // unduhan Sherpa hanya bila Sherpa dipilih sebagai tambahan.
                    if (liveEngine != "sherpa" || modelState is ModelState.Ready) {
                        importLauncher.launch(arrayOf("audio/*", "video/*", "application/ogg", "application/octet-stream", "application/zip"))
                    } else {
                        Toast.makeText(this@MainActivity, R.string.import_need_model, Toast.LENGTH_LONG).show()
                    }
                }

                /** Rekaman yang baru dipilih Buang, supaya layarnya tidak dibuka. */
                var discardedId by remember { mutableStateOf<Long?>(null) }

                // Notula 0.2.17: laci samping ala Claude Duet (daftar berkas per tanggal), dibuka dengan geser atau tombol menu.
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                val drawerScope = rememberCoroutineScope()
                val backEntry by navController.currentBackStackEntryAsState()
                val route = backEntry?.destination?.route
                val currentDetailId = if (route?.startsWith(ROUTE_DETAIL) == true) backEntry?.arguments?.getLong("id") else null
                val drawerVm: HomeViewModel = viewModel(key = "drawer", factory = HomeViewModel.Factory(container.recordings))
                val drawerRecs by drawerVm.recordings.collectAsState()
                val drawerJobs by ImportController.progress.collectAsState()
                val drawerRec by RecordingController.state.collectAsState()
                fun openDrawer() { drawerScope.launch { drawerState.open() } }
                fun fromDrawer(block: () -> Unit) { drawerScope.launch { drawerState.close() }; block() }

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = drawerState.isOpen || route == ROUTE_HOME,
                    drawerContent = {
                        AppDrawer(
                            recordings = drawerRecs,
                            jobs = drawerJobs,
                            currentId = currentDetailId,
                            allSelected = route == ROUTE_HOME,
                            isRecording = drawerRec.phase != Phase.IDLE,
                            onAll = { fromDrawer { navController.popBackStack(ROUTE_HOME, inclusive = false) } },
                            onSearch = { fromDrawer { navController.navigate(ROUTE_SEARCH) { launchSingleTop = true } } },
                            onOpen = { id ->
                                fromDrawer {
                                    navController.navigate("$ROUTE_DETAIL/$id") { popUpTo(ROUTE_HOME) }
                                }
                            },
                            onRecording = { fromDrawer { navController.navigate(ROUTE_RECORD) { launchSingleTop = true } } },
                            onSettings = { fromDrawer { navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true } } },
                            onNewRecording = { fromDrawer { recordClick() } },
                        )
                    },
                ) {
                NavHost(navController = navController, startDestination = ROUTE_HOME) {
                    composable(ROUTE_HOME) {
                        val vm: HomeViewModel = viewModel(
                            factory = HomeViewModel.Factory(container.recordings),
                        )
                        HomeScreen(
                            viewModel = vm,
                            micDenied = micDenied,
                            onOpenRecording = { id -> navController.navigate("$ROUTE_DETAIL/$id") },
                            modelState = modelState,
                            liveEngine = liveEngine,
                            starterState = starterState,
                            onRetryStarter = { container.appScope.launch { container.starterModels.start() } },
                            onImportClick = ::importClick,
                            onCancelImport = { id ->
                                Jobs.cancel(this@MainActivity, id, ImportController.progress.value[id]?.kind ?: JobKind.TRANSCRIBE)
                            },
                            onDownloadModel = { container.appScope.launch { container.modelStore.download() } },
                            onRecordClick = ::recordClick,
                            onOpenDrawer = ::openDrawer,
                            onOpenAbout = { navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true } },
                            onOpenSettings = { openAppPermissions() },
                            onOpenSearch = { navController.navigate(ROUTE_SEARCH) { launchSingleTop = true } },
                            onOpenJobs = { navController.navigate(ROUTE_JOBS) { launchSingleTop = true } },
                            onOpenGlossary = { navController.navigate(ROUTE_GLOSSARY) { launchSingleTop = true } },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    // Notula 0.2.18: layar Proses dari kapsul navigasi bawah.
                    composable(ROUTE_JOBS) {
                        JobsScreen(
                            recordings = drawerRecs,
                            onBack = { navController.popBackStack() },
                            onOpenRecording = { id -> navController.navigate("$ROUTE_DETAIL/$id") },
                            onCancel = { id, kind -> Jobs.cancel(this@MainActivity, id, kind) },
                            onProcessMode = { ProcessModeActivity.open(this@MainActivity) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    composable(
                        route = "$ROUTE_DETAIL/{id}?t={t}&new={new}",
                        arguments = listOf(
                            navArgument("id") { type = NavType.LongType },
                            navArgument("t") { type = NavType.LongType; defaultValue = -1L },
                            navArgument("new") { type = NavType.BoolType; defaultValue = false },
                        ),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: return@composable
                        val seekMs = entry.arguments?.getLong("t") ?: -1L
                        val vm: DetailViewModel = viewModel(
                            key = "detail-$id",
                            factory = DetailViewModel.Factory(container.recordings, id, container.notula),
                        )
                        // Notula 0.2.12: tawarkan Mode proses saat Rapikan/Kenali pembicara dimulai.
                        var offerProcessMode by remember { mutableStateOf(false) }
                        if (offerProcessMode) {
                            AlertDialog(
                                onDismissRequest = { offerProcessMode = false },
                                title = { Text(stringResource(R.string.process_mode_offer_title)) },
                                text = { Text(stringResource(R.string.process_mode_offer_text)) },
                                confirmButton = {
                                    TextButton(onClick = {
                                        offerProcessMode = false
                                        ProcessModeActivity.open(this@MainActivity)
                                    }) { Text(stringResource(R.string.process_mode_offer_open)) }
                                },
                                dismissButton = {
                                    TextButton(onClick = { offerProcessMode = false }) {
                                        Text(stringResource(R.string.process_mode_offer_later))
                                    }
                                },
                            )
                        }
                        DetailScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenDrawer = ::openDrawer,
                            onRecordClick = ::recordClick,
                            whisperState = whisperState,
                            onDownloadWhisper = { container.appScope.launch { activeWhisper.download() } },
                            onRefine = { model ->
                                RefineService.enqueue(this@MainActivity, id, engine = model)
                                offerProcessMode = true
                            },
                            onSendToAi = { navController.navigate("$ROUTE_SEND/$id") },
                            modifier = Modifier.fillMaxSize(),
                            initialSeekMs = seekMs,
                            justRecorded = entry.arguments?.getBoolean("new") ?: false,
                            speakerModelState = speakerState,
                            onDownloadSpeakerModel = { container.appScope.launch { container.speakerModels.download() } },
                            onLabelSpeakers = {
                                SpeakerService.enqueue(this@MainActivity, id)
                                offerProcessMode = true
                            },
                            refineEnabled = refineEnabled,
                            refineModel = refineModel,
                            onRefineModelChange = container.settings::setRefineModel,
                            onContinueTranscript = { ImportService.continueTranscript(this@MainActivity, id) },
                            refineLanguage = tinyLanguage,
                            onRefineRange = { r, model ->
                                RefineService.enqueue(this@MainActivity, id, range = r, engine = model)
                                offerProcessMode = true
                            },
                        )
                    }
                    composable(
                        route = "$ROUTE_SEND/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: return@composable
                        val vm: DetailViewModel = viewModel(
                            key = "send-$id",
                            factory = DetailViewModel.Factory(container.recordings, id, container.notula),
                        )
                        SendToAiScreen(
                            viewModel = vm,
                            prefs = aiPrefs,
                            notula = container.notula,
                            onBack = { navController.popBackStack() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    composable(ROUTE_SETTINGS) {
                        val recPhase by RecordingController.state.collectAsState()
                        val jobs by ImportController.progress.collectAsState()
                        SettingsScreen(
                            runningJobs = jobs.size,
                            onStopAllJobs = { Jobs.cancelAll(this@MainActivity) },
                            onSendLog = {
                                val i = ProcessLog.shareIntent(this@MainActivity)
                                if (i != null) startActivity(i)
                                else Toast.makeText(this@MainActivity, R.string.settings_send_log_failed, Toast.LENGTH_SHORT).show()
                            },
                            theme = themeMode,
                            onThemeChange = container.settings::setTheme,
                            models = listOfNotNull(
                                ModelEntry(
                                    title = stringResource(R.string.settings_model_live),
                                    approxSize = "±340 MB",
                                    state = modelState,
                                    onDownload = { container.appScope.launch { container.modelStore.download() } },
                                    onDelete = {
                                        container.appScope.launch {
                                            container.modelStore.dir.deleteRecursively()
                                            container.modelStore.refresh()
                                        }
                                    },
                                ),
                                ModelEntry(
                                    title = stringResource(R.string.settings_model_whisper),
                                    approxSize = "±820 MB",
                                    state = mediumState,
                                    onDownload = { container.appScope.launch { container.whisperMedium.download() } },
                                    onDelete = {
                                        container.appScope.launch {
                                            container.whisperMedium.modelFile.parentFile?.deleteRecursively()
                                            container.whisperMedium.refresh()
                                        }
                                    },
                                ).takeIf { refineEnabled || mediumState != ModelState.Missing },
                                ModelEntry(
                                    title = stringResource(R.string.settings_model_whisper_turbo),
                                    approxSize = "±870 MB",
                                    state = turboState,
                                    onDownload = { container.appScope.launch { container.whisperTurbo.download() } },
                                    onDelete = {
                                        container.appScope.launch {
                                            container.whisperTurbo.modelFile.parentFile?.deleteRecursively()
                                            container.whisperTurbo.refresh()
                                        }
                                    },
                                ).takeIf { refineEnabled || turboState != ModelState.Missing },
                                ModelEntry(
                                    title = stringResource(R.string.settings_model_speakers),
                                    approxSize = "±35 MB",
                                    state = speakerState,
                                    onDownload = { container.appScope.launch { container.speakerModels.download() } },
                                    onDelete = {
                                        container.appScope.launch {
                                            container.speakerModels.dir.deleteRecursively()
                                            container.speakerModels.refresh()
                                        }
                                    },
                                ),
                            ),
                            canDeleteModels = recPhase.phase == Phase.IDLE && jobs.isEmpty(),
                            consentReminder = consentReminder,
                            onConsentReminderChange = container.settings::setConsentReminder,
                            onOpenAbout = { navController.navigate(ROUTE_ABOUT) { launchSingleTop = true } },
                            onOpenAppPermissions = { openAppPermissions() },
                            onBack = { navController.popBackStack() },
                            modifier = Modifier.fillMaxSize(),
                            refineEnabled = refineEnabled,
                            onRefineEnabledChange = container.settings::setRefineEnabled,
                            refineModel = refineModel,
                            onRefineModelChange = container.settings::setRefineModel,
                            liveEngine = liveEngine,
                            onLiveEngineChange = { id ->
                                container.settings.setLiveEngine(id)
                                // Sherpa tambahan: modelnya diunduh saat dipilih,
                                // bukan disiapkan di muka untuk semua pengguna.
                                if (id == "sherpa" && !container.modelStore.isInstalled()) {
                                    container.appScope.launch { container.modelStore.download() }
                                }
                            },
                            tinyLanguage = tinyLanguage,
                            onTinyLanguageChange = { id ->
                                container.settings.setTinyLanguage(id)
                                // Model bahasa baru diunduh dari server saat bahasa
                                // itu dipilih, bukan semua bahasa di depan. Gagal
                                // unduh tidak fatal: rekaman pertama mencoba lagi.
                                if (tinyDownloading == null) {
                                    tinyDownloading = id
                                    container.appScope.launch {
                                        runCatching { container.downloadTinySelection(id) }
                                            .onFailure {
                                                ProcessLog.log(
                                                    "tinyasr", "unduh model $id gagal: ${it.message}",
                                                )
                                            }
                                        tinyInstalled = container.tinyInstalledIds()
                                        tinyDownloading = null
                                    }
                                }
                            },
                            tinyInstalled = tinyInstalled,
                            tinyDownloading = tinyDownloading,
                            onOpenGlossary = { navController.navigate(ROUTE_GLOSSARY) { launchSingleTop = true } },
                            onOpenVoiceProfiles = { navController.navigate(ROUTE_PROFILES) { launchSingleTop = true } },
                            onOpenTrash = { navController.navigate(ROUTE_TRASH) { launchSingleTop = true } },
                        )
                    }
                    composable(ROUTE_SEARCH) {
                        SearchScreen(
                            repo = container.notula,
                            onBack = { navController.popBackStack() },
                            onOpenHit = { recId, ms -> navController.navigate("$ROUTE_DETAIL/$recId?t=$ms") },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    composable(ROUTE_GLOSSARY) {
                        GlossaryScreen(repo = container.notula, onBack = { navController.popBackStack() }, modifier = Modifier.fillMaxSize())
                    }
                    composable(ROUTE_PROFILES) {
                        VoiceProfilesScreen(repo = container.notula, onBack = { navController.popBackStack() }, modifier = Modifier.fillMaxSize())
                    }
                    // Notula 0.3.4: Sampah.
                    composable(ROUTE_TRASH) {
                        TrashScreen(repo = container.recordings, onBack = { navController.popBackStack() }, modifier = Modifier.fillMaxSize())
                    }
                    composable(ROUTE_ABOUT) {
                        AboutScreen(onBack = { navController.popBackStack() }, modifier = Modifier.fillMaxSize())
                    }
                    composable(ROUTE_RECORD) {
                        RecordScreen(
                            // Selesai merekam: buka rekaman itu dengan pilihan Rapikan dan alat lain, bukan daftar.
                            onFinished = { id ->
                                if (id == null || id == discardedId) navController.popBackStack(ROUTE_HOME, inclusive = false)
                                else navController.navigate("$ROUTE_DETAIL/$id?new=true") { popUpTo(ROUTE_HOME) }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                }

                // Notula 0.3.4: setelah Berhenti merekam. Rekaman sudah tersimpan; menutup dialog sama dengan Simpan.
                val keepPrompt by RecordingController.keepPrompt.collectAsState()
                keepPrompt?.let { id ->
                    AlertDialog(
                        onDismissRequest = { RecordingController.clearKeepPrompt() },
                        title = { Text(stringResource(R.string.keep_title)) },
                        text = { Text(stringResource(R.string.keep_body)) },
                        confirmButton = {
                            TextButton(onClick = { RecordingController.clearKeepPrompt() }) { Text(stringResource(R.string.keep_save)) }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                RecordingController.clearKeepPrompt()
                                // Bila layar rekam masih menyelesaikan berkas, layar itu yang kembali ke Beranda.
                                discardedId = id
                                if (currentDetailId == id) navController.popBackStack(ROUTE_HOME, inclusive = false)
                                container.appScope.launch { container.recordings.trash(id) }
                                Toast.makeText(this@MainActivity, R.string.keep_discarded, Toast.LENGTH_LONG).show()
                            }) { Text(stringResource(R.string.keep_discard), color = MaterialTheme.colorScheme.error) }
                        },
                    )
                }

                val askStarter by container.starterModels.ask.collectAsState()
                if (askStarter) {
                    val metered = remember { container.onMeteredNetwork() }
                    AlertDialog(
                        // Tidak tertutup oleh ketukan di luar: ini harus dijawab.
                        onDismissRequest = {},
                        title = { Text(stringResource(R.string.starter_ask_title)) },
                        text = {
                            Text(
                                stringResource(R.string.starter_ask_body, container.starterModels.totalBytes / 1_000_000) +
                                    "\n\n" + stringResource(if (metered) R.string.starter_ask_metered else R.string.starter_ask_wifi),
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = { container.appScope.launch { container.starterModels.start() } }) {
                                Text(stringResource(R.string.starter_ask_yes))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { container.starterModels.later() }) { Text(stringResource(R.string.battery_later)) }
                        },
                    )
                }

                if (askBattery) {
                    AlertDialog(
                        onDismissRequest = { askBattery = false },
                        title = { Text(stringResource(R.string.battery_title)) },
                        text = { Text(stringResource(R.string.battery_body)) },
                        confirmButton = {
                            TextButton(onClick = {
                                askBattery = false
                                BackgroundRun.requestExemption(this@MainActivity)
                            }) { Text(stringResource(R.string.battery_allow)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { askBattery = false }) { Text(stringResource(R.string.battery_later)) }
                        },
                    )
                }

                if (askConsent) {
                    AlertDialog(
                        onDismissRequest = { askConsent = false },
                        title = { Text(stringResource(R.string.consent_title)) },
                        text = { Text(stringResource(R.string.consent_body)) },
                        confirmButton = {
                            TextButton(onClick = { askConsent = false; startAndOpen(skipConsent = true) }) {
                                Text(stringResource(R.string.consent_start))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { askConsent = false }) { Text(stringResource(R.string.settings_cancel)) }
                        },
                    )
                }
            }
        }
    }

    private fun openAppPermissions() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", packageName, null)),
        )
    }

    private fun hasMic() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }

    private companion object {
        const val ROUTE_HOME = "home"
        const val ROUTE_RECORD = "record"
        const val ROUTE_DETAIL = "detail"
        const val ROUTE_SEND = "send"
        const val ROUTE_ABOUT = "about"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_SEARCH = "search"
        const val ROUTE_GLOSSARY = "glossary"
        const val ROUTE_PROFILES = "profiles"
        const val ROUTE_JOBS = "jobs"
        const val ROUTE_TRASH = "trash"
    }
}
