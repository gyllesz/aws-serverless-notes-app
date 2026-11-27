package com.gylles.keeper.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gylles.keeper.data.Note
import com.gylles.keeper.data.NoteRepository
import com.gylles.keeper.data.SyncResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One-off thing to tell the user. Each message has its own [id], so the same text twice in a row
 * is still two messages (a plain StateFlow of a String would swallow the second one).
 */
data class UiMessage(val id: Long, val kind: Kind, val noteId: Long? = null) {
    enum class Kind { Offline, ServerError, NoteDeleted }
}

data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val messages: List<UiMessage> = emptyList(),
)

@HiltViewModel
class NotesViewModel @Inject constructor(
    private val repository: NoteRepository,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val messages = MutableStateFlow<List<UiMessage>>(emptyList())

    /** Notes the user deleted that are still inside the undo window: hidden, not yet deleted for real. */
    private val hidden = MutableStateFlow<Set<Long>>(emptySet())
    private var nextMessageId = 1L

    val uiState: StateFlow<NotesUiState> =
        combine(repository.notes, refreshing, messages, hidden) { notes, isRefreshing, msgs, hiddenIds ->
            NotesUiState(
                notes = notes.filter { it.id !in hiddenIds },
                isLoading = false,
                isRefreshing = isRefreshing,
                messages = msgs,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotesUiState())

    fun addNote(title: String, content: String) {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch { repository.add(title.trim(), content.trim()) }
    }

    fun updateNote(id: Long, title: String, content: String) {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch { repository.update(id, title.trim(), content.trim()) }
    }

    /** Hides the note and offers undo. The real delete happens when the message is dismissed without undo. */
    fun deleteNote(id: Long) {
        hidden.update { it + id }
        post(UiMessage.Kind.NoteDeleted, id)
    }

    fun undoDelete(messageId: Long) {
        messages.value.firstOrNull { it.id == messageId }?.noteId?.let { noteId -> hidden.update { it - noteId } }
    }

    fun refresh() {
        // Claim the flag before launching so a fast double tap cannot start two syncs.
        if (!refreshing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                when (repository.sync()) {
                    SyncResult.Success -> Unit
                    SyncResult.Retry -> post(UiMessage.Kind.Offline)
                    SyncResult.Failed -> post(UiMessage.Kind.ServerError)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                post(UiMessage.Kind.ServerError)
            } finally {
                refreshing.value = false
            }
        }
    }

    fun messageShown(messageId: Long) {
        val message = messages.value.firstOrNull { it.id == messageId } ?: return
        messages.update { list -> list.filterNot { it.id == messageId } }
        val noteId = message.noteId
        if (message.kind == UiMessage.Kind.NoteDeleted && noteId != null && noteId in hidden.value) {
            viewModelScope.launch {
                repository.delete(noteId)
                hidden.update { it - noteId }
            }
        }
    }

    private fun post(kind: UiMessage.Kind, noteId: Long? = null) {
        messages.update { it + UiMessage(nextMessageId++, kind, noteId) }
    }
}
