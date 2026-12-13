package id.tragulus.notula.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import id.tragulus.notula.core.sync.PairingInfo
import id.tragulus.notula.desktop.engine.DeskSync
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.delay

/** Notula 0.3.0: kode QR sebagai gambar (hitam di atas putih, tepi 2 modul). */
object QrCode {
    fun image(text: String, px: Int = 8): BufferedImage {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 2, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
        val img = BufferedImage(m.width * px, m.height * px, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until m.height) for (x in 0 until m.width) {
            val c = if (m.get(x, y)) 0x000000 else 0xFFFFFF
            for (dy in 0 until px) for (dx in 0 until px) img.setRGB(x * px + dx, y * px + dy, c)
        }
        return img
    }

    fun bitmap(text: String): ImageBitmap = image(text).toComposeImageBitmap()
}

/** Bagian "HP" di Pengaturan: daftar HP terpasang dan tombol Pasangkan HP. */
@Composable
fun PhoneSyncSection() {
    var tick by remember { mutableIntStateOf(0) }
    var pairing by remember { mutableStateOf<PairingInfo?>(null) }
    val peers = remember(tick) { DeskSync.book.peers() }
    LaunchedEffect(Unit) { while (true) { delay(3000); tick++ } }
    SectionTitle(tr("HP", "Phone"))
    Text(
        tr(
            "Pasangkan HP sekali lewat kode QR. Sesudahnya rekaman, transkrip, catatan, dan kamus istilah tersinkron otomatis dua arah selama HP dan komputer memakai Wi-Fi yang sama. Tanpa internet; data dienkripsi antara kedua perangkat.",
            "Pair your phone once with a QR code. After that, recordings, transcripts, notes and the glossary sync both ways automatically while the phone and computer share the same Wi-Fi. No internet; data is encrypted between the two devices.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val fmt = remember { SimpleDateFormat("d MMM HH.mm") }
    peers.forEach { p ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (p.lastSync > 0) tr("Sinkron terakhir ${fmt.format(Date(p.lastSync))}", "Last synced ${fmt.format(Date(p.lastSync))}") else tr("Belum pernah sinkron", "Not synced yet"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { DeskSync.unpair(p.id); tick++ }) { Text(tr("Lepas", "Unpair")) }
        }
    }
    OutlinedButton(onClick = { pairing = DeskSync.newPairing() }, shape = PillShape) {
        Text(if (peers.isEmpty()) tr("Pasangkan HP", "Pair phone") else tr("Pasangkan HP lain", "Pair another phone"))
    }
    pairing?.let { info ->
        PairDialog(info, peersBefore = peers.size, onClose = { paired ->
            if (!paired) DeskSync.cancelPairing()
            pairing = null
            tick++
        })
    }
}

@Composable
private fun PairDialog(info: PairingInfo, peersBefore: Int, onClose: (Boolean) -> Unit) {
    val text = remember(info) { info.toText() }
    val qr = remember(text) { QrCode.bitmap(text) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(info) {
        while (true) {
            delay(1000)
            if (DeskSync.book.peers().size > peersBefore && DeskSync.server.pendingKey == null) { onClose(true); break }
        }
    }
    AlertDialog(
        onDismissRequest = { onClose(false) },
        title = { Text(tr("Pasangkan HP", "Pair phone")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tr(
                        "Di HP: buka Notula › Pengaturan › Sinkron dengan komputer › Pindai kode QR, lalu arahkan kamera ke kode ini. HP dan komputer harus memakai Wi-Fi yang sama.",
                        "On the phone: open Notula › Settings › Sync with computer › Scan QR code, then point the camera at this code. The phone and computer must use the same Wi-Fi.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Image(qr, contentDescription = tr("Kode QR pasangan", "Pairing QR code"), modifier = Modifier.size(240.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(6.dp))
                if (info.hosts.isEmpty()) {
                    Text(
                        tr("Komputer ini belum tersambung ke Wi-Fi atau jaringan lokal.", "This computer isn't connected to Wi-Fi or a local network."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        tr("Alamat komputer: ${info.hosts.joinToString(", ")} · port ${info.port}", "Computer address: ${info.hosts.joinToString(", ")} · port ${info.port}"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    tr("Bila kamera tidak bisa dipakai, salin kode ini dan tempel di HP (Tempel kode).", "If the camera can't be used, copy this code and paste it on the phone (Paste code)."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer { Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 3) }
            }
        },
        confirmButton = { TextButton(onClick = { onClose(false) }) { Text(tr("Tutup", "Close")) } },
        dismissButton = {
            TextButton(onClick = {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                copied = true
            }) { Text(if (copied) tr("Tersalin", "Copied") else tr("Salin kode", "Copy code")) }
        },
    )
}
