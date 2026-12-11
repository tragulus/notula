package com.nousfercorp.triferNoter.ui.field

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.db.FieldKind
import com.nousfercorp.triferNoter.data.db.FieldNote
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/** Tiga aksi mode lapangan untuk satu rekaman: foto, lokasi, catatan singkat. */
class FieldActions(val takePhoto: () -> Unit, val addLocation: () -> Unit, val addNote: () -> Unit)

/**
 * Notula mode lapangan (konsep 4.4). Waktu ditangkap saat tombol ditekan sehingga foto/lokasi/catatan menempel pada
 * menit rekaman yang sedang berjalan (atau posisi pemutar di layar detail).
 */
@Composable
fun rememberFieldActions(
    recordingId: () -> Long,
    currentTimeMs: () -> Long,
    onAdd: (FieldNote) -> Unit,
): FieldActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPhoto by remember { mutableStateOf<File?>(null) }
    var pendingTime by remember { mutableLongStateOf(0L) }
    var pendingRec by remember { mutableLongStateOf(0L) }
    var noteOpen by remember { mutableStateOf(false) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingPhoto
        if (ok && f != null && f.exists() && f.length() > 0) {
            onAdd(FieldNote(recordingId = pendingRec, timeMs = pendingTime, kind = FieldKind.FOTO.name, photoPath = f.absolutePath))
            Toast.makeText(context, R.string.field_photo_added, Toast.LENGTH_SHORT).show()
        } else {
            f?.delete()
        }
        pendingPhoto = null
    }

    fun fetchLocation(rec: Long, time: Long) {
        Toast.makeText(context, R.string.field_location_searching, Toast.LENGTH_SHORT).show()
        scope.launch {
            val loc = currentLocation(context)
            if (loc == null) {
                Toast.makeText(context, R.string.field_location_failed, Toast.LENGTH_LONG).show()
            } else {
                onAdd(
                    FieldNote(
                        recordingId = rec, timeMs = time, kind = FieldKind.LOKASI.name,
                        latitude = loc.latitude, longitude = loc.longitude,
                        text = if (loc.hasAccuracy()) "±${loc.accuracy.toInt()} m" else "",
                    ),
                )
                Toast.makeText(context, R.string.field_location_added, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) fetchLocation(pendingRec, pendingTime)
        else Toast.makeText(context, R.string.field_location_denied, Toast.LENGTH_LONG).show()
    }

    if (noteOpen) {
        var draft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { noteOpen = false },
            title = { Text(stringResource(R.string.field_note_title)) },
            text = {
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it }, minLines = 3,
                    placeholder = { Text(stringResource(R.string.field_note_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(enabled = draft.isNotBlank(), onClick = {
                    onAdd(FieldNote(recordingId = pendingRec, timeMs = pendingTime, kind = FieldKind.CATATAN.name, text = draft.trim()))
                    noteOpen = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { noteOpen = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    return run {
        FieldActions(
            takePhoto = {
                pendingRec = recordingId()
                pendingTime = currentTimeMs()
                if (pendingRec > 0) {
                    val dir = File(context.filesDir, "field/$pendingRec").apply { mkdirs() }
                    val file = File(dir, "foto_${System.currentTimeMillis()}.jpg")
                    pendingPhoto = file
                    val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                    runCatching { camera.launch(uri) }.onFailure {
                        pendingPhoto = null
                        Toast.makeText(context, R.string.field_no_camera, Toast.LENGTH_LONG).show()
                    }
                }
            },
            addLocation = {
                pendingRec = recordingId()
                pendingTime = currentTimeMs()
                if (pendingRec > 0) {
                    if (hasLocationPermission(context)) fetchLocation(pendingRec, pendingTime)
                    else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            },
            addNote = {
                pendingRec = recordingId()
                pendingTime = currentTimeMs()
                if (pendingRec > 0) noteOpen = true
            },
        )
    }
}

private fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Lokasi saat ini (maks. 20 dtk), atau lokasi terakhir yang diketahui bila tidak ada sinyal baru. */
@SuppressLint("MissingPermission")
suspend fun currentLocation(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    val lm = context.getSystemService(LocationManager::class.java) ?: return null
    val candidates = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
    }.filter { p -> runCatching { lm.isProviderEnabled(p) }.getOrDefault(false) }
    val fresh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && candidates.isNotEmpty()) {
        withTimeoutOrNull(20_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                val executor = Executors.newSingleThreadExecutor()
                runCatching {
                    lm.getCurrentLocation(candidates.first(), signal, executor) { loc ->
                        executor.shutdown()
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure {
                    executor.shutdown()
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    } else {
        null
    }
    if (fresh != null) return fresh
    return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
        .maxByOrNull { it.time }
}
