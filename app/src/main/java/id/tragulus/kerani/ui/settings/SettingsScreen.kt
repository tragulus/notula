package id.tragulus.kerani.ui.settings

import id.tragulus.kerani.util.AppLanguage
import id.tragulus.kerani.sync.PhoneSyncSettings
import android.content.Context
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tragulus.kerani.R
import id.tragulus.kerani.ui.components.AppProgress
import id.tragulus.kerani.ui.components.SegOptions
import id.tragulus.kerani.ui.components.SmallOutlineButton
import id.tragulus.kerani.asr.ModelState
import id.tragulus.kerani.recording.BackgroundRun
import id.tragulus.kerani.settings.ThemeMode
import id.tragulus.kerani.ui.theme.KeraniTheme
import id.tragulus.kerani.update.UpdateSession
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
 * Layar Pengaturan varian C "Kartu lembut": judul besar, delapan kelompok kartu
 * putih membulat yang bisa dilipat. Urutannya: Transkripsi (terbuka), Kamus dan
 * suara, Model dan ruang simpan, Tampilan, sinkron komputer, Latar dan proses,
 * Privasi, Tentang dan pembaruan. Beberapa kelompok menampilkan ringkasan saat tertutup.
 */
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
    refineEnabled: Boolean = false,
    onRefineEnabledChange: (Boolean) -> Unit = {},
    refineModel: String = "medium",
    onRefineModelChange: (String) -> Unit = {},
    liveEngine: String = "tinyasr",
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
    // Status pengecualian penghemat baterai; diperiksa ulang tiap detik supaya berubah setelah kembali dari Setelan.
    var batteryExempt by remember { mutableStateOf(BackgroundRun.isExempt(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            batteryExempt = BackgroundRun.isExempt(context)
            kotlinx.coroutines.delay(1_000)
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding().padding(bottom = 6.dp),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(painterResource(R.drawable.ic_kembali), contentDescription = stringResource(R.string.detail_back))
                }
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp)) {
                    Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
                    Text(
                        stringResource(R.string.settings_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsGroup(
                    stringResource(R.string.settings_section_transcription),
                    initiallyExpanded = true,
                    summary = if (liveEngine != "tinyasr") null else stringResource(
                        when (tinyLanguage) {
                            "auto" -> R.string.settings_tiny_auto
                            "ms" -> R.string.settings_lang_ms
                            "en" -> R.string.settings_lang_en
                            else -> R.string.settings_lang_id
                        },
                    ),
                ) {
                    if (liveEngine == "tinyasr") {
                        SetRow {
                            Text(stringResource(R.string.settings_tiny_language), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            // Satu daftar bahasa; memilih paket yang belum ada mengunduhnya saat itu juga.
                            LanguageRow(
                                name = stringResource(R.string.settings_tiny_auto),
                                status = stringResource(
                                    when {
                                        tinyDownloading == "auto" -> R.string.settings_lang_downloading
                                        "id" in tinyInstalled && "en" in tinyInstalled -> R.string.settings_lang_auto_ready
                                        else -> R.string.settings_lang_auto_sub
                                    },
                                ),
                                // Baris Otomatis tidak punya tombol Unduh.
                                installed = true,
                                selected = tinyLanguage == "auto",
                                onClick = { onTinyLanguageChange("auto") },
                            )
                            val languages = listOf(
                                Triple("id", R.string.settings_lang_id, "34 MB"),
                                Triple("ms", R.string.settings_lang_ms, "34 MB"),
                                Triple("en", R.string.settings_lang_en, "36 MB"),
                            )
                            languages.forEach { (id, labelRes, size) ->
                                GroupDivider()
                                LanguageRow(
                                    name = stringResource(labelRes),
                                    status = when {
                                        tinyDownloading == id -> stringResource(R.string.settings_lang_downloading)
                                        id == "ms" && "ms" in tinyInstalled -> stringResource(R.string.settings_lang_same_package)
                                        id in tinyInstalled -> stringResource(R.string.settings_lang_downloaded, size)
                                        else -> stringResource(R.string.settings_lang_not_downloaded, size)
                                    },
                                    installed = id in tinyInstalled,
                                    selected = tinyLanguage == id,
                                    onClick = { onTinyLanguageChange(id) },
                                )
                            }
                        }
                        GroupDivider()
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onRefineEnabledChange(!refineEnabled) }
                            .padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_refine_toggle), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.settings_refine_toggle_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = refineEnabled,
                            onCheckedChange = onRefineEnabledChange,
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = MaterialTheme.colorScheme.onBackground,
                                checkedThumbColor = MaterialTheme.colorScheme.background,
                                checkedBorderColor = MaterialTheme.colorScheme.onBackground,
                                uncheckedTrackColor = MaterialTheme.colorScheme.outlineVariant,
                                uncheckedThumbColor = MaterialTheme.colorScheme.surface,
                                uncheckedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                    if (refineEnabled) {
                        // Model Rapikan: memilih tidak langsung mengunduh; unduh lewat Model dan ruang simpan.
                        SetRow {
                            Text(stringResource(R.string.settings_refine_model), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(11.dp))
                            SegOptions(
                                options = listOf(
                                    "tinyasr" to stringResource(R.string.settings_refine_tinyasr),
                                    "medium" to stringResource(R.string.settings_refine_medium),
                                    "turbo" to stringResource(R.string.settings_refine_turbo),
                                ),
                                selected = refineModel,
                                onSelect = onRefineModelChange,
                            )
                            Text(
                                stringResource(
                                    when (refineModel) {
                                        "tinyasr" -> R.string.settings_refine_tinyasr_sub
                                        "turbo" -> R.string.settings_refine_turbo_sub
                                        else -> R.string.settings_refine_medium_sub
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                    GroupDivider()
                    // Mesin transkrip live: TinyASR bawaan; Sherpa tambahan opsional.
                    SetRow {
                        Text(stringResource(R.string.settings_live_engine), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.settings_live_engine_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                        Spacer(Modifier.height(11.dp))
                        SegOptions(
                            options = listOf(
                                "tinyasr" to stringResource(R.string.settings_live_engine_tinyasr),
                                "sherpa" to stringResource(R.string.settings_live_engine_sherpa),
                            ),
                            selected = liveEngine,
                            onSelect = onLiveEngineChange,
                        )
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
                    GroupDivider()
                    LinkRow(
                        title = stringResource(R.string.profiles_title),
                        subtitle = stringResource(R.string.settings_profiles_sub),
                        onClick = onOpenVoiceProfiles,
                    )
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_models)) {
                    SetRow { StorageBlock(storage) }
                    GroupDivider()
                    models.forEachIndexed { i, m ->
                        if (i > 0) GroupDivider()
                        ModelRow(m, canDelete = canDeleteModels, onAskDelete = { pendingDelete = m })
                    }
                    if (!canDeleteModels) {
                        Text(
                            stringResource(R.string.settings_models_busy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    }
                    GroupDivider()
                    LinkRow(
                        title = stringResource(R.string.trash_title),
                        subtitle = stringResource(R.string.settings_trash_sub),
                        onClick = onOpenTrash,
                    )
                }
            }
            item {
                SettingsGroup(
                    stringResource(R.string.settings_section_display),
                    summary = stringResource(
                        when (theme) {
                            ThemeMode.SYSTEM -> R.string.settings_theme_system
                            ThemeMode.LIGHT -> R.string.settings_theme_light
                            ThemeMode.DARK -> R.string.settings_theme_dark
                        },
                    ),
                ) {
                    SetRow {
                        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(11.dp))
                        SegOptions(
                            options = listOf(
                                ThemeMode.SYSTEM.name to stringResource(R.string.settings_theme_system),
                                ThemeMode.LIGHT.name to stringResource(R.string.settings_theme_light),
                                ThemeMode.DARK.name to stringResource(R.string.settings_theme_dark),
                            ),
                            selected = theme.name,
                            onSelect = { onThemeChange(ThemeMode.valueOf(it)) },
                        )
                    }
                    GroupDivider()
                    // Bahasa antarmuka (Indonesia/Inggris).
                    SetRow {
                        val activity = LocalContext.current as? android.app.Activity
                        var lang by remember {
                            mutableStateOf(AppLanguage.current(context))
                        }
                        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(11.dp))
                        SegOptions(
                            options = listOf(
                                "system" to stringResource(R.string.settings_language_system),
                                "id" to stringResource(R.string.settings_language_id),
                                "en" to stringResource(R.string.settings_language_en),
                            ),
                            selected = lang,
                            onSelect = { tag ->
                                lang = tag
                                activity?.let { AppLanguage.set(it, tag) }
                            },
                        )
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.sync_section)) {
                    SetRow { PhoneSyncSettings() }
                }
            }
            item {
                SettingsGroup(
                    stringResource(R.string.settings_section_background),
                    summary = when {
                        !batteryExempt -> stringResource(R.string.settings_summary_battery_off)
                        runningJobs > 0 -> stringResource(R.string.settings_summary_jobs, runningJobs)
                        else -> null
                    },
                    summaryIsWarning = !batteryExempt,
                ) {
                    BackgroundRunRow(batteryExempt)
                    GroupDivider()
                    LinkRow(
                        title = stringResource(R.string.settings_battery_oem),
                        subtitle = stringResource(R.string.settings_battery_oem_sub),
                        onClick = onOpenAppPermissions,
                    )
                    GroupDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_stop_jobs), style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (runningJobs > 0) stringResource(R.string.settings_stop_jobs_sub_running, runningJobs)
                                else stringResource(R.string.settings_stop_jobs_sub_idle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SmallOutlineButton(
                            text = stringResource(R.string.settings_stop_jobs_button),
                            onClick = onStopAllJobs,
                            enabled = runningJobs > 0,
                        )
                    }
                    GroupDivider()
                    // Log proses untuk dikirim bila proses berhenti sendiri.
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_send_log), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.settings_send_log_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SmallOutlineButton(
                            text = stringResource(R.string.settings_send_log_button),
                            onClick = onSendLog,
                        )
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.settings_section_privacy)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onConsentReminderChange(!consentReminder) }
                            .padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_consent), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.settings_consent_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = consentReminder,
                            onCheckedChange = onConsentReminderChange,
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = MaterialTheme.colorScheme.onBackground,
                                checkedThumbColor = MaterialTheme.colorScheme.background,
                                checkedBorderColor = MaterialTheme.colorScheme.onBackground,
                                uncheckedTrackColor = MaterialTheme.colorScheme.outlineVariant,
                                uncheckedThumbColor = MaterialTheme.colorScheme.surface,
                                uncheckedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                    Text(
                        stringResource(R.string.settings_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    GroupDivider()
                    LinkRow(
                        title = stringResource(R.string.settings_app_permissions),
                        subtitle = stringResource(R.string.settings_app_permissions_sub),
                        onClick = onOpenAppPermissions,
                    )
                }
            }
            item {
                SettingsGroup(
                    stringResource(R.string.settings_section_about),
                    summary = stringResource(R.string.about_version, version),
                ) {
                    SetRow { UpdateSection(version) }
                    GroupDivider()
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

/**
 * Satu kelompok Pengaturan varian C: kartu putih membulat 24 berbayang halus,
 * kepala kelompok diketuk untuk melipat/membuka isinya.
 */
@Composable
private fun SettingsGroup(
    title: String,
    initiallyExpanded: Boolean = false,
    /** Ringkasan di bawah judul, hanya saat kelompok tertutup. */
    summary: String? = null,
    summaryIsWarning: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    val chevRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chev")
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.5.sp))
                    if (!expanded && summary != null) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (summaryIsWarning) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ChevronIcon(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevRotation),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(bottom = 12.dp), content = content)
            }
        }
    }
}

/** Baris isi kelompok dengan jarak vertikal mockup (13 dp). */
@Composable
private fun SetRow(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 13.dp), content = content)
}

/** Garis rambut antarbaris di dalam kartu kelompok. */
@Composable
private fun GroupDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** Chevron kecil penanda kelompok bisa dilipat (digambar, tidak ada ikonnya di drawable). */
@Composable
private fun ChevronIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = 2.dp.toPx()
        drawLine(color, Offset(size.width * 0.28f, size.height * 0.38f), Offset(size.width * 0.5f, size.height * 0.62f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.5f, size.height * 0.62f), Offset(size.width * 0.72f, size.height * 0.38f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

/** Tanda centang bahasa manual yang sedang dipilih. */
@Composable
private fun CheckIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = 2.2.dp.toPx()
        drawLine(color, Offset(size.width * 0.18f, size.height * 0.55f), Offset(size.width * 0.42f, size.height * 0.78f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.42f, size.height * 0.78f), Offset(size.width * 0.84f, size.height * 0.24f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

/** Satu baris daftar bahasa TinyASR: nama, status unduhan, centang bila dipilih, tombol Unduh bila belum. */
@Composable
private fun LanguageRow(
    name: String,
    status: String,
    installed: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            selected -> CheckIcon(MaterialTheme.colorScheme.onSurface)
            !installed -> SmallOutlineButton(text = stringResource(R.string.settings_download), onClick = onClick)
        }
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
                Text(stringResource(R.string.settings_update), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.settings_update_sub, currentVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (val s = state) {
                UpdateSession.State.Checking, is UpdateSession.State.Downloading -> Unit
                is UpdateSession.State.Available -> SmallOutlineButton(
                    text = stringResource(R.string.settings_update_install),
                    onClick = { UpdateSession.downloadAndInstall(context, s.release) },
                )
                else -> SmallOutlineButton(
                    text = stringResource(R.string.settings_update_check),
                    onClick = { UpdateSession.check(context, currentVersion) },
                )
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
                color = KeraniTheme.extra.recording,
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

@Composable
private fun ModelRow(m: ModelEntry, canDelete: Boolean, onAskDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(m.title, style = MaterialTheme.typography.titleMedium)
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
            ModelState.Ready -> SmallOutlineButton(
                text = stringResource(R.string.settings_delete),
                onClick = onAskDelete,
                enabled = canDelete,
            )
            ModelState.Missing, is ModelState.Failed -> SmallOutlineButton(
                text = stringResource(R.string.settings_download),
                onClick = m.onDownload,
            )
            is ModelState.Downloading -> Unit
        }
    }
}

/** Izin jalan di latar, dengan tombol untuk memintanya bila belum ada. */
@Composable
private fun BackgroundRunRow(exempt: Boolean) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.settings_battery), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (exempt) R.string.settings_battery_on else R.string.settings_battery_off),
                style = MaterialTheme.typography.bodySmall,
                color = if (exempt) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        if (!exempt) {
            Spacer(Modifier.width(12.dp))
            SmallOutlineButton(
                text = stringResource(R.string.settings_battery_button),
                onClick = { BackgroundRun.requestExemption(context) },
            )
        }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.outline)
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
    val recColor = MaterialTheme.colorScheme.onBackground
    val modelColor = MaterialTheme.colorScheme.outline
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val recW = (info.recBytes.toFloat() / total).coerceAtLeast(if (info.recBytes > 0) 0.01f else 0f)
            val modelW = (info.modelBytes.toFloat() / total).coerceAtLeast(if (info.modelBytes > 0) 0.01f else 0f)
            if (recW > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(recW).background(recColor))
            if (modelW > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(modelW / (1f - recW).coerceAtLeast(0.01f)).background(modelColor))
        }
        Spacer(Modifier.height(6.dp))
        StorageRow(recColor, stringResource(R.string.settings_storage_recordings, info.recCount), Formatter.formatShortFileSize(context, info.recBytes))
        StorageRow(modelColor, stringResource(R.string.settings_storage_models), Formatter.formatShortFileSize(context, info.modelBytes))
        StorageRow(MaterialTheme.colorScheme.outlineVariant, stringResource(R.string.settings_storage_free), Formatter.formatShortFileSize(context, info.freeBytes))
    }
}

@Composable
private fun StorageRow(color: Color, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun versionName(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
