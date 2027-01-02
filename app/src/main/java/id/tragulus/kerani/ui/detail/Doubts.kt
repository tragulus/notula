package id.tragulus.kerani.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import id.tragulus.kerani.R
import id.tragulus.kerani.ui.theme.KeraniTheme

/** Garis titik-titik di bawah huruf [start, end); kata yang terpotong baris mendapat garis di tiap baris. */
fun DrawScope.dottedUnderline(layout: TextLayoutResult, start: Int, end: Int, color: Color) {
    if (end > layout.layoutInput.text.length || start >= end) return
    val dot = 2.dp.toPx()
    for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
        val a = maxOf(start, layout.getLineStart(line))
        val b = minOf(end, layout.getLineEnd(line, visibleEnd = true))
        if (a >= b) continue
        val y = layout.getLineBaseline(line) + 4.5.dp.toPx()
        drawLine(
            color,
            Offset(layout.getBoundingBox(a).left + dot / 2, y),
            Offset(layout.getBoundingBox(b - 1).right, y),
            strokeWidth = dot,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.01f, dot * 2)),
        )
    }
}

/** "Perlu dicek 3 dari 12" dengan tombol lompat, menempel di bawah tab seperti kolom Cari. [active] -1: belum mulai. */
@Composable
fun DoubtBar(count: Int, active: Int, onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = KeraniTheme.extra.doubtContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onNext),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (active < 0) stringResource(R.string.doubt_count, count) else stringResource(R.string.doubt_position, active + 1, count),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onPrev, modifier = Modifier.size(40.dp)) {
                Icon(painterResource(R.drawable.ic_atas), stringResource(R.string.doubt_prev), Modifier.size(20.dp))
            }
            IconButton(onClick = onNext, modifier = Modifier.size(40.dp)) {
                Icon(painterResource(R.drawable.ic_bawah), stringResource(R.string.doubt_next), Modifier.size(20.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                Icon(painterResource(R.drawable.ic_tutup), stringResource(R.string.doubt_close), Modifier.size(18.dp))
            }
        }
    }
}

/** Lembar "Mesin kurang yakin": dengarkan, nyatakan sudah benar, atau betulkan [heard]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoubtSheet(
    heard: String,
    canListen: Boolean,
    onListen: () -> Unit,
    onCorrect: () -> Unit,
    onSave: (text: String, remember: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(heard) { mutableStateOf(heard) }
    var keep by remember(heard) { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding().navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.doubt_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.doubt_body, heard),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.doubt_field)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth().clickable { keep = !keep }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = keep, onCheckedChange = { keep = it })
                Text(stringResource(R.string.doubt_remember), style = MaterialTheme.typography.bodyMedium)
            }
            if (canListen) {
                TextButton(onClick = onListen) {
                    Icon(painterResource(R.drawable.ic_putar), contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                    Text(stringResource(R.string.doubt_listen))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onCorrect, shape = RoundedCornerShape(50), modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.doubt_correct))
                }
                Button(
                    onClick = { onSave(text, keep) },
                    enabled = text.isNotBlank() && text.trim() != heard,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.action_save)) }
            }
        }
    }
}
