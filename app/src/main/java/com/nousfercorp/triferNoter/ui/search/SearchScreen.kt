package com.nousfercorp.triferNoter.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.data.NotulaRepository
import com.nousfercorp.triferNoter.data.db.SearchHit
import com.nousfercorp.triferNoter.ui.components.SectionTitle
import com.nousfercorp.triferNoter.util.formatClock
import kotlinx.coroutines.delay

/** Notula: cari kata di semua transkrip (konsep 4.5). Hasil per rekaman dengan menit; ketuk untuk melompat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repo: NotulaRepository,
    onBack: () -> Unit,
    onOpenHit: (recordingId: Long, startMs: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            hits = emptyList()
            searched = false
            return@LaunchedEffect
        }
        delay(250)
        hits = repo.search(query)
        searched = true
    }
    val words = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    val groups = hits.groupBy { it.recordingId }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = com.nousfercorp.triferNoter.ui.components.plainTopBarColors(),
                title = { Text(stringResource(R.string.search_title)) },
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
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    placeholder = { Text(stringResource(R.string.home_search_hint)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_cari), contentDescription = null) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (searched) {
                item {
                    Text(
                        if (hits.isEmpty()) stringResource(R.string.search_none)
                        else stringResource(R.string.search_count, hits.size, groups.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            groups.forEach { (recId, list) ->
                item(key = "r$recId") {
                    SectionTitle(list.first().title, Modifier.padding(top = 14.dp))
                }
                items(list, key = { "h${it.segmentId}" }) { h ->
                    androidx.compose.material3.Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenHit(h.recordingId, h.startMs) }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            formatClock(h.startMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(52.dp).padding(top = 2.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(highlight(h.text, words), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    }
                }
            }
        }
    }
}

/** Tebalkan kata yang dicari (awalan kata, tidak peka huruf besar). */
private fun highlight(text: String, words: List<String>): AnnotatedString {
    if (words.isEmpty()) return AnnotatedString(text)
    val re = Regex(words.joinToString("|") { "(?<![\\p{L}\\p{N}])" + Regex.escape(it) + "[\\p{L}\\p{N}]*" }, RegexOption.IGNORE_CASE)
    return buildAnnotatedString {
        var last = 0
        for (m in re.findAll(text)) {
            append(text.substring(last, m.range.first))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.value) }
            last = m.range.last + 1
        }
        append(text.substring(last))
    }
}
