package com.gylles.keeper.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gylles.keeper.data.Note
import com.gylles.keeper.data.NoteRepository
import com.gylles.keeper.data.SyncResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class NotesViewModel @Inject constructor(
    private val repository: NoteRepository,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<NotesUiState> = combine(repository.notes, refreshing, message) { notes, isRefreshing, msg ->
        NotesUiState(notes = notes, isLoading = false, isRefreshing = isRefreshing, message = msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotesUiState())

    fun addNote(title: String, content: String) {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch { repository.add(title.trim(), content.trim()) }
    }

    fun updateNote(id: Long, title: String, content: String) {
        viewModelScope.launch { repository.update(id, title.trim(), content.trim()) }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            val result = repository.sync()
            if (result == SyncResult.Retry) message.value = OFFLINE_MESSAGE
            refreshing.value = false
        }
    }

    fun messageShown() = message.update { null }

    companion object {
        const val OFFLINE_MESSAGE = "Can't reach the server. Changes will sync later."
    }
}
