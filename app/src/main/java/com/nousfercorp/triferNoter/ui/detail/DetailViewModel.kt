package com.nousfercorp.triferNoter.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nousfercorp.triferNoter.export.TranscriptParagraph
import com.nousfercorp.triferNoter.data.NotulaRepository
import com.nousfercorp.triferNoter.data.RecordingRepository
import com.nousfercorp.triferNoter.data.db.ActionItem
import com.nousfercorp.triferNoter.data.db.Bookmark
import com.nousfercorp.triferNoter.data.db.FieldNote
import com.nousfercorp.triferNoter.data.db.MeetingNote
import com.nousfercorp.triferNoter.data.db.Recording
import com.nousfercorp.triferNoter.data.db.Segment
import com.nousfercorp.triferNoter.data.db.SpeakerName
import com.nousfercorp.triferNoter.glossary.Glossary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Usulan "simpan ke kamus" setelah pengguna membetulkan satu istilah di transkrip. */
data class GlossarySuggestion(val wrong: String, val right: String)

class DetailViewModel(
    private val repo: RecordingRepository,
    val id: Long,
    private val notula: NotulaRepository,
) : ViewModel() {
    val recording: StateFlow<Recording?> =
        repo.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val segments: StateFlow<List<Segment>> =
        repo.observeSegments(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val bookmarks: StateFlow<List<Bookmark>> =
        repo.observeBookmarks(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Notula 0.2.0
    val note: StateFlow<MeetingNote?> =
        notula.observeNote(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val actions: StateFlow<List<ActionItem>> =
        notula.observeActions(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val fieldNotes: StateFlow<List<FieldNote>> =
        notula.observeFieldNotes(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val speakerNames: StateFlow<List<SpeakerName>> =
        notula.observeSpeakerNames(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _suggestion = MutableStateFlow<GlossarySuggestion?>(null)
    val suggestion: StateFlow<GlossarySuggestion?> = _suggestion.asStateFlow()

    /** Data ekspor lengkap dari repository, termasuk kamus istilah dan nama peserta untuk Paket AI. */
    suspend fun exportData() = notula.meetingData(id)

    fun editParagraph(paragraph: TranscriptParagraph, text: String) {
        val (parts, changed) = paragraph.change(text) ?: return
        viewModelScope.launch { repo.editParagraph(parts, changed) }
        Glossary.guessCorrection(paragraph.merged.text, text)
            ?.let { (wrong, right) -> _suggestion.value = GlossarySuggestion(wrong, right) }
    }

    fun acceptSuggestion(s: GlossarySuggestion) {
        _suggestion.value = null
        viewModelScope.launch { notula.addCorrection(s.wrong, s.right) }
    }

    fun dismissSuggestion() {
        _suggestion.value = null
    }

    fun saveNote(note: MeetingNote, items: List<ActionItem>, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            notula.saveNote(note.copy(recordingId = id), items)
            onDone()
        }
    }

    fun addFieldNote(note: FieldNote) {
        viewModelScope.launch { notula.addFieldNote(note.copy(recordingId = id)) }
    }

    fun deleteFieldNote(note: FieldNote) {
        viewModelScope.launch { notula.deleteFieldNote(note) }
    }

    fun renameSpeaker(speaker: Int, name: String, saveProfile: Boolean) {
        viewModelScope.launch { notula.renameSpeaker(id, speaker, name, saveProfile) }
    }

    /** Nama tampilan pembicara: dari tabel nama, atau "Pembicara N". */
    fun speakerLabel(speaker: Int?, fallback: (Int) -> String): String? {
        if (speaker == null) return null
        return speakerNames.value.firstOrNull { it.speaker == speaker }?.name ?: fallback(speaker + 1)
    }

    fun delete(onDone: () -> Unit) {
        val rec = recording.value ?: return
        viewModelScope.launch {
            repo.trash(rec.id)
            onDone()
        }
    }

    class Factory(
        private val repo: RecordingRepository,
        private val id: Long,
        private val notula: NotulaRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = DetailViewModel(repo, id, notula) as T
    }
}
