package com.gylles.keeper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gylles.keeper.R
import com.gylles.keeper.data.Note
import com.gylles.keeper.data.NoteStatus

/** Stateless: everything it shows comes in as [state], everything the user does goes out as a callback. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    state: NotesUiState,
    onAdd: (title: String, content: String) -> Unit,
    onUpdate: (id: Long, title: String, content: String) -> Unit,
    onDelete: (id: Long) -> Unit,
    onRefresh: () -> Unit,
    onMessageShown: (messageId: Long) -> Unit,
    onUndoDelete: (messageId: Long) -> Unit,
) {
    // Which note the editor is open for. Saved across rotation and theme changes, so a draft is not lost.
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }

    val message = state.messages.firstOrNull()
    val text = message?.let { stringResource(it.kind.textRes()) }
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(message?.id) {
        if (message == null || text == null) return@LaunchedEffect
        val hasUndo = message.kind == UiMessage.Kind.NoteDeleted
        val result = snackbar.showSnackbar(
            message = text,
            actionLabel = if (hasUndo) undoLabel else null,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) onUndoDelete(message.id)
        onMessageShown(message.id)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (state.isRefreshing) {
                        val syncing = stringResource(R.string.syncing)
                        CircularProgressIndicator(
                            Modifier.padding(end = 16.dp).padding(8.dp).semantics { contentDescription = syncing },
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.action_sync_now))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editingId = null
                editorOpen = true
            }) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.action_add_note))
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.isLoading -> {
                    val loading = stringResource(R.string.loading_notes)
                    CircularProgressIndicator(
                        Modifier.align(Alignment.Center).semantics { contentDescription = loading },
                    )
                }
                state.notes.isEmpty() -> Text(
                    stringResource(R.string.empty_notes),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(160.dp),
                    // Extra bottom space so the last card's delete button can scroll clear of the FAB.
                    contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 88.dp),
                    verticalItemSpacing = 12.dp,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().testTag("note_grid"),
                ) {
                    items(state.notes, key = { it.id }) { note ->
                        NoteCard(
                            note = note,
                            onClick = {
                                editingId = note.id
                                editorOpen = true
                            },
                            onDelete = { onDelete(note.id) },
                        )
                    }
                }
            }
        }
    }

    if (editorOpen) {
        val existing = editingId?.let { id -> state.notes.firstOrNull { it.id == id } }
        if (editingId != null && existing == null && !state.isLoading) {
            // The note vanished (deleted or removed by a sync) while the editor was open.
            editorOpen = false
        } else {
            NoteEditor(
                isNew = editingId == null,
                initialTitle = existing?.title.orEmpty(),
                initialContent = existing?.content.orEmpty(),
                onSave = { title, content ->
                    val id = editingId
                    if (id == null) onAdd(title, content) else onUpdate(id, title, content)
                    editorOpen = false
                },
                onDismiss = { editorOpen = false },
            )
        }
    }
}

@Composable
private fun UiMessage.Kind.textRes(): Int = when (this) {
    UiMessage.Kind.Offline -> R.string.message_offline
    UiMessage.Kind.ServerError -> R.string.message_server_error
    UiMessage.Kind.NoteDeleted -> R.string.message_deleted
}

@Composable
private fun NoteCard(note: Note, onClick: () -> Unit, onDelete: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        // The text opens the editor; the delete button is a separate target below it.
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(R.string.action_edit_note), onClick = onClick)
                .padding(start = 16.dp, top = 12.dp, end = 16.dp),
        ) {
            if (note.title.isNotBlank()) {
                Text(
                    note.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (note.content.isNotBlank()) {
                Text(
                    note.content,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val label = when (note.status) {
                NoteStatus.Synced -> null
                NoteStatus.Pending -> R.string.status_pending
                NoteStatus.LocalEdit -> R.string.status_local_edit
                NoteStatus.Rejected -> R.string.status_rejected
            }
            Box(Modifier.weight(1f)) {
                if (label != null) {
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = if (note.title.isBlank()) {
                        stringResource(R.string.delete_note_untitled)
                    } else {
                        stringResource(R.string.delete_note, note.title)
                    },
                )
            }
        }
    }
}

@Composable
private fun NoteEditor(
    isNew: Boolean,
    initialTitle: String,
    initialContent: String,
    onSave: (title: String, content: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var content by rememberSaveable { mutableStateOf(initialContent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.editor_new_title else R.string.editor_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("title_field"),
                )
                TextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(stringResource(R.string.field_content)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("content_field"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title, content) },
                enabled = title.isNotBlank() || content.isNotBlank(),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
