package com.nousfercorp.triferNoter.ui.settings

import android.content.Context
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.ui.components.AppProgress
import com.nousfercorp.triferNoter.asr.ModelState
import com.nousfercorp.triferNoter.recording.BackgroundRun
import com.nousfercorp.triferNoter.settings.ThemeMode
import com.nousfercorp.triferNoter.ui.theme.TriferTheme
import com.nousfercorp.triferNoter.update.UpdateSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Satu model suara yang bisa dipasang atau dihapus dari layar Pengaturan. */
class ModelEntry(
    val title: String,
    val approxSize: String,
    val state: ModelState,
    val onDownload: () -> Unit,
    val onDelete: () -> Unit,
)

/**
 * Berkas baru di Notula: layar Pengaturan (dibuka dari "Saya" di navigasi bawah).
 * Berisi tema, model suara, ruang simpan, privasi, serta tautan ke Tentang dan lisensi.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    theme: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    models: List<ModelEntry>,
    canDeleteModels: Boolean,
    consentReminder: Boolean,
    onConsentReminderChange: (Boolean) -> Unit,
    onOpenAbout: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenGlossary: () -> Unit = {},
    onOpenVoiceProfiles: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    refineModel: String = "medium",
    onRefineModelChange: (String) -> Unit = {},
    liveEngine: String = "sherpa",
    onLiveEngineChange: (String) -> Unit = {},
    tinyLanguage: String = "id",
    onTinyLanguageChange: (String) -> Unit = {},
    /** Kode bahasa TinyASR yang paketnya sudah terunduh; sisanya diunduh saat dipilih. */
    tinyInstalled: Set<String> = emptySet(),
    /** Pilihan bahasa yang modelnya sedang diunduh, bila ada. */
    tinyDownloading: String? = null,
    runningJobs: Int = 0,
    onStopAllJobs: () -> Unit = {},
    onSendLog: () -> Unit = {},
) {
    val context = LocalContext.current
    val version = remember { versionName(context) }
    var pendingDelete by remember { mutableStateOf<ModelEntry?>(null) }
    // Hitung ulang ruang simpan setiap kali status model berubah (unduh atau hapus).
    val storageKey = models.joinToString { it.state::class.simpleName.orEmpty() }
    var storage by remember { mutableStateOf<StorageInfo?>(null) }
    LaunchedEffect(storageKey) { storage = withContext(Dispatchers.IO) { readStorage(context) } }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = com.nousfercorp.triferNoter.ui.components.plainTopBarColors(),
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_kembali), contentDescription = stringResource(R.string.detail_back))
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                SettingsGroup(stringResource(R.string.settings_section_display)) {
                    Column {
                        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        val options = listOf(
                            ThemeMode.SYSTEM to R.string.settings_theme_system,
                            ThemeMode.LIGHT to R.string.settings_theme_light,
                            ThemeMode.DARK to R.string.settings_theme_dark,
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            options.forEachIndexed { i, (mode, label) ->
                                SegmentedButton(
                                    selected = theme == mode,
                                    onClick = { onThemeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                                    icon = {},
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = MaterialTheme.colorScheme.onBackground,
                                        activeContentColor = MaterialTheme.colorScheme.background,
                                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                ) { Text(stringResource(label), maxLines = 1) }
                            }
                        }
                    }
                    // Notula 0.2.16: bahasa antarmuka (Indonesia/Inggris).
                    Column {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val activity = context as? android.app.Activity
                        var lang by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.nousfercorp.triferNoter.util.AppLanguage.current(context)) }
                        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        val langs = listOf(
                            "system" to R.string.settings_language_system,
                            "id" to R.string.settings_language_id,
                            "en" to R.string.settings_language_en,
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            langs.forEachIndexed { i, (tag, label) ->
                                SegmentedButton(
                                    selected = lang == tag,
                                    onClick = {
                                        lang = tag
                                        activity?.let { com.nousfercorp.triferNoter.util.AppLanguage.set(it, tag) }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(index = i, count = langs.size),
                                    icon = {},
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = MaterialTheme.colorScheme.onBackground,
                                        activeContentColor = MaterialTheme.colorScheme.background,
                                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                ) { Text(stringResource(label), maxLines = 1) }
                            }
                        }
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_tools)) {
                    LinkRow(
                        title = stringResource(R.string.glossary_title),
                        subtitle = stringResource(R.string.settings_glossary_sub),
                        onClick = onOpenGlossary,
                    )
                    LinkRow(
                        title = stringResource(R.string.profiles_title),
                        subtitle = stringResource(R.string.settings_profiles_sub),
                        onClick = onOpenVoiceProfiles,
                    )
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_models)) {
                    // Prototipe TinyASR: pilih mesin transkrip live. Model TinyASR (±32 MB)
                    // diunduh otomatis saat rekaman pertama dengan mesin itu.
                    Column {
                        Text("Mesin transkrip live (prototipe)", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "TinyASR: model diunduh saat bahasa terpilih pertama dipakai. Sherpa: bawaan sekarang.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        val engines = listOf("sherpa" to "Sherpa", "tinyasr" to "TinyASR")
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            engines.forEachIndexed { i, (id, label) ->
                                SegmentedButton(
                                    selected = liveEngine == id,
                                    onClick = { onLiveEngineChange(id) },
                                    shape = SegmentedButtonDefaults.itemShape(index = i, count = engines.size),
                                    icon = {},
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = MaterialTheme.colorScheme.onBackground,
                                        activeContentColor = MaterialTheme.colorScheme.background,
                                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                ) { Text(label, maxLines = 1) }
                            }
                        }
                    }
                    if (liveEngine == "tinyasr") {
                        Spacer(Modifier.height(12.dp))
                        Text("Bahasa TinyASR", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Otomatis: bahasa dideteksi dari ucapan pertama (Indonesia/Inggris). " +
                                "Model bahasa baru diunduh dari server saat bahasa itu dipilih " +
                                "(Indonesia/Melayu ±34 MB satu paket, Inggris ±36 MB, " +
                                "Otomatis menambah pendeteksi ±4 MB), sesudahnya offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        val languages = listOf(
                            "auto" to "Otomatis",
                            "id" to "Indonesia",
                            "ms" to "Melayu",
                            "en" to "Inggris",
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            languages.forEachIndexed { i, (id, label) ->
                                SegmentedButton(
                                    selected = tinyLanguage == id,
                                    onClick = { onTinyLanguageChange(id) },
                                    shape = SegmentedButtonDefaults.itemShape(index = i, count = languages.size),
                                    icon = {},
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = MaterialTheme.colorScheme.onBackground,
                                        activeContentColor = MaterialTheme.colorScheme.background,
                                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                ) { Text(label, maxLines = 1) }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when {
                                tinyDownloading != null -> "Mengunduh model bahasa terpilih…"
                                tinyLanguage == "auto" ->
                                    if ("id" in tinyInstalled && "en" in tinyInstalled)
                                        "Paket Indonesia dan Inggris sudah terunduh."
                                    else "Paket yang belum ada diunduh saat Otomatis dipilih/dipakai."
                                tinyLanguage in tinyInstalled -> "Model bahasa ini sudah terunduh."
                                else -> "Model bahasa ini belum terunduh; diunduh saat dipilih/dipakai."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // Notula 0.2.1: pilih model Rapikan. Memilih tidak langsung mengunduh; unduh lewat tombol di bawah.
                    Column {
                        Text(stringResource(R.string.settings_refine_model), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.settings_refine_model_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        val choices = listOf(
                            "medium" to R.string.settings_refine_medium,
                            "turbo" to R.string.settings_refine_turbo,
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            choices.forEachIndexed { i, (id, label) ->
                                SegmentedButton(
                                    selected = refineModel == id,
                                    onClick = { onRefineModelChange(id) },
                                    shape = SegmentedButtonDefaults.itemShape(index = i, count = choices.size),
                                    icon = {},
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = MaterialTheme.colorScheme.onBackground,
                                        activeContentColor = MaterialTheme.colorScheme.background,
                                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                ) { Text(stringResource(label), maxLines = 1) }
                            }
                        }
                    }
                    models.forEach { m ->
                        ModelRow(m, canDelete = canDeleteModels, onAskDelete = { pendingDelete = m })
                    }
                    if (!canDeleteModels) {
                        Text(
                            stringResource(R.string.settings_models_busy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.sync_section)) {
                    com.nousfercorp.triferNoter.sync.PhoneSyncSettings()
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_storage)) {
                    StorageBlock(storage)
                    LinkRow(
                        title = stringResource(R.string.trash_title),
                        subtitle = stringResource(R.string.settings_trash_sub),
                        onClick = onOpenTrash,
                    )
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_privacy)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onConsentReminderChange(!consentReminder) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_consent), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.settings_consent_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = consentReminder, onCheckedChange = onConsentReminderChange)
                    }
                    Text(
                        stringResource(R.string.settings_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinkRow(
                        title = stringResource(R.string.settings_app_permissions),
                        subtitle = stringResource(R.string.settings_app_permissions_sub),
                        onClick = onOpenAppPermissions,
                    )
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_background)) {
                    BackgroundRunRow()
                    LinkRow(
                        title = stringResource(R.string.settings_battery_oem),
                        subtitle = stringResource(R.string.settings_battery_oem_sub),
                        onClick = onOpenAppPermissions,
                    )
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_jobs)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_stop_jobs), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (runningJobs > 0) stringResource(R.string.settings_stop_jobs_sub_running, runningJobs)
                                else stringResource(R.string.settings_stop_jobs_sub_idle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = onStopAllJobs, enabled = runningJobs > 0) {
                            Text(stringResource(R.string.settings_stop_jobs_button))
                        }
                    }
                    // Notula 0.2.12: log proses untuk dikirim bila proses berhenti sendiri.
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_send_log), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.settings_send_log_sub),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = onSendLog) {
                            Text(stringResource(R.string.settings_send_log_button))
                        }
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_update)) {
                    UpdateSection(version)
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_about)) {
                    LinkRow(
                        title = stringResource(R.string.settings_about),
                        subtitle = stringResource(R.string.settings_about_sub, version),
                        onClick = onOpenAbout,
                    )
                }
            }
        }
    }

    pendingDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.settings_delete_model_title, m.title)) },
            text = { Text(stringResource(R.string.settings_delete_model_body)) },
            confirmButton = {
                TextButton(onClick = { m.onDelete(); pendingDelete = null }) {
                    Text(stringResource(R.string.settings_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
    }
}

/** Cek Pembaruan. Keadaannya ada di [UpdateSession], jadi unduhan tetap jalan saat bagian ini tidak tampil. */
@Composable
private fun UpdateSection(currentVersion: String) {
    val context = LocalContext.current
    val state by UpdateSession.state.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.settings_update), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.settings_update_sub, currentVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (val s = state) {
                UpdateSession.State.Checking, is UpdateSession.State.Downloading -> Unit
                is UpdateSession.State.Available -> OutlinedButton(onClick = { UpdateSession.downloadAndInstall(context, s.release) }) {
                    Text(stringResource(R.string.settings_update_install))
                }
                else -> OutlinedButton(onClick = { UpdateSession.check(context, currentVersion) }) {
                    Text(stringResource(R.string.settings_update_check))
                }
            }
        }
        when (val s = state) {
            UpdateSession.State.Idle -> Unit
            UpdateSession.State.Checking -> Text(
                stringResource(R.string.settings_update_checking),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            is UpdateSession.State.Message -> Text(
                if (s.arg == null) stringResource(s.textRes) else stringResource(s.textRes, s.arg),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            is UpdateSession.State.Available -> Text(
                s.message?.let { m -> if (m.arg == null) stringResource(m.textRes) else stringResource(m.textRes, m.arg) }
                    ?: stringResource(R.string.settings_update_available, s.release.version),
                style = MaterialTheme.typography.bodySmall,
                color = TriferTheme.extra.recording,
            )
            is UpdateSession.State.Downloading -> {
                val fraction = s.fraction
                if (fraction == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.settings_update_downloading_unknown),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    AppProgress(fraction)
                    Text(
                        stringResource(R.string.settings_update_downloading, (fraction * 100).toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Satu bagian Pengaturan: judul kecil dan satu kartu berisi pilihan-pilihannya. */
@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

@Composable
private fun ModelRow(m: ModelEntry, canDelete: Boolean, onAskDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(m.title, style = MaterialTheme.typography.bodyLarge)
            val status = when (val s = m.state) {
                ModelState.Ready -> stringResource(R.string.settings_model_installed)
                ModelState.Missing -> stringResource(R.string.settings_model_missing)
                is ModelState.Downloading -> stringResource(R.string.settings_model_downloading, (s.fraction * 100).toInt())
                is ModelState.Failed -> stringResource(R.string.settings_model_failed)
            }
            Text(
                "${m.approxSize} · $status",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (m.state) {
            ModelState.Ready -> OutlinedButton(onClick = onAskDelete, enabled = canDelete) {
                Text(stringResource(R.string.settings_delete))
            }
            ModelState.Missing, is ModelState.Failed -> OutlinedButton(onClick = m.onDownload) {
                Text(stringResource(R.string.settings_download))
            }
            is ModelState.Downloading -> Unit
        }
    }
}

/** Status pengecualian penghemat baterai; diperiksa ulang tiap detik supaya berubah setelah kembali dari Setelan. */
@Composable
private fun BackgroundRunRow() {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf(BackgroundRun.isExempt(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            exempt = BackgroundRun.isExempt(context)
            kotlinx.coroutines.delay(1_000)
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.settings_battery), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (exempt) R.string.settings_battery_on else R.string.settings_battery_off),
                style = MaterialTheme.typography.bodyMedium,
                color = if (exempt) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        if (!exempt) {
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = { BackgroundRun.requestExemption(context) }) {
                Text(stringResource(R.string.settings_battery_button))
            }
        }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private class StorageInfo(val recCount: Int, val recBytes: Long, val modelBytes: Long, val freeBytes: Long)

private fun readStorage(context: Context): StorageInfo {
    val recDir = File(context.filesDir, "recordings")
    val recFiles = recDir.listFiles()?.filter { it.isFile } ?: emptyList()
    val modelBytes = File(context.filesDir, "models").walkTopDown().filter { it.isFile }.sumOf { it.length() }
    val free = runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
    return StorageInfo(recFiles.count { it.extension == "wav" }, recFiles.sumOf { it.length() }, modelBytes, free)
}

@Composable
private fun StorageBlock(info: StorageInfo?) {
    val context = LocalContext.current
    if (info == null) {
        Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val total = (info.recBytes + info.modelBytes + info.freeBytes).coerceAtLeast(1L)
    val recColor = TriferTheme.extra.recording
    val modelColor = MaterialTheme.colorScheme.onBackground
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.outline),
        ) {
            val recW = (info.recBytes.toFloat() / total).coerceAtLeast(if (info.recBytes > 0) 0.01f else 0f)
            val modelW = (info.modelBytes.toFloat() / total).coerceAtLeast(if (info.modelBytes > 0) 0.01f else 0f)
            if (recW > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(recW).background(recColor))
            if (modelW > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(modelW / (1f - recW).coerceAtLeast(0.01f)).background(modelColor))
        }
        StorageRow(recColor, stringResource(R.string.settings_storage_recordings, info.recCount), Formatter.formatShortFileSize(context, info.recBytes))
        StorageRow(modelColor, stringResource(R.string.settings_storage_models), Formatter.formatShortFileSize(context, info.modelBytes))
        StorageRow(MaterialTheme.colorScheme.outline, stringResource(R.string.settings_storage_free), Formatter.formatShortFileSize(context, info.freeBytes))
    }
}

@Composable
private fun StorageRow(color: androidx.compose.ui.graphics.Color, label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun versionName(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
