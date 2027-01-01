package com.nousfercorp.triferNoter.ui.glossary

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.NotulaRepository
import com.nousfercorp.triferNoter.data.db.Term
import com.nousfercorp.triferNoter.glossary.Glossary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Notula: Kamus istilah (konsep 4.1). Tambah, ubah, hapus, impor/ekspor teks, terapkan ke rekaman lama. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlossaryScreen(repo: NotulaRepository, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val terms by repo.observeTerms().collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Term?>(null) }
    var toDelete by remember { mutableStateOf<Term?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val n = runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                }
                repo.importTerms(text)
            }.getOrDefault(-1)
            val msg = if (n < 0) context.getString(R.string.glossary_import_failed) else context.getString(R.string.glossary_imported, n)
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                val text = repo.exportTerms()
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } }
            }.isSuccess
            Toast.makeText(context, if (ok) R.string.glossary_exported else R.string.glossary_import_failed, Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = com.nousfercorp.triferNoter.ui.components.plainTopBarColors(),
                title = { Text(stringResource(R.string.glossary_title)) },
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
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.glossary_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { editing = Term(term = "") }, shape = RoundedCornerShape(50)) {
                        Text(stringResource(R.string.glossary_add))
                    }
                    OutlinedButton(onClick = { importer.launch(arrayOf("text/*")) }, shape = RoundedCornerShape(50)) {
                        Text(stringResource(R.string.glossary_import))
                    }
                    OutlinedButton(
                        onClick = { exporter.launch("kamus-notula.txt") },
                        enabled = terms.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                    ) { Text(stringResource(R.string.glossary_export)) }
                }
            }
            if (terms.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.glossary_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            } else {
                items(terms, key = { it.id }) { t ->
                    androidx.compose.material3.Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { editing = t }
                            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.term, style = MaterialTheme.typography.bodyLarge)
                            val v = Glossary.variantsOf(t)
                            Text(
                                if (v.isEmpty()) stringResource(R.string.glossary_no_variants)
                                else stringResource(R.string.glossary_variants, v.joinToString(", ")),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { toDelete = t }) {
                            Icon(
                                painterResource(R.drawable.ic_hapus),
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    }
                }
                item {
                    TextButton(onClick = {
                        scope.launch {
                            val n = repo.applyGlossaryToAll()
                            Toast.makeText(context, context.getString(R.string.glossary_applied, n), Toast.LENGTH_LONG).show()
                        }
                    }) { Text(stringResource(R.string.glossary_apply_all)) }
                }
            }
        }
    }

    editing?.let { t ->
        var term by remember(t.id) { mutableStateOf(t.term) }
        var variants by remember(t.id) { mutableStateOf(Glossary.variantsOf(t).joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (t.id == 0L) R.string.glossary_add else R.string.glossary_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = term, onValueChange = { term = it }, singleLine = true,
                        label = { Text(stringResource(R.string.glossary_term)) }, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = variants, onValueChange = { variants = it }, minLines = 2,
                        label = { Text(stringResource(R.string.glossary_variants_label)) }, modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = term.isNotBlank(), onClick = {
                    val saved = t.copy(term = term, variants = variants)
                    scope.launch { repo.saveTerm(saved) }
                    editing = null
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.glossary_delete_title, t.term)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repo.deleteTerm(t) }
                    toDelete = null
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
