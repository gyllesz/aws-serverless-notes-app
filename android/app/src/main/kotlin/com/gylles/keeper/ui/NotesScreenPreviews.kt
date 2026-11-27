package com.gylles.keeper.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.gylles.keeper.data.Note
import com.gylles.keeper.data.NoteStatus
import com.gylles.keeper.ui.theme.KeeperTheme

private val sample = listOf(
    Note(1, "Groceries", "Milk, eggs, coffee", NoteStatus.Pending),
    Note(2, "Sprint plan", "Write the tests first.", NoteStatus.Synced),
    Note(3, "Reading list", "Kotlin in Action", NoteStatus.LocalEdit),
)

@Composable
private fun PreviewScreen(state: NotesUiState) = KeeperTheme {
    NotesScreen(state, { _, _ -> }, { _, _, _ -> }, {}, {}, {}, {})
}

@Preview(name = "Notes, light", showBackground = true)
@Composable
private fun NotesLightPreview() = PreviewScreen(NotesUiState(notes = sample, isLoading = false))

@Preview(name = "Notes, dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NotesDarkPreview() = PreviewScreen(NotesUiState(notes = sample, isLoading = false))

@Preview(name = "Empty", showBackground = true)
@Composable
private fun EmptyPreview() = PreviewScreen(NotesUiState(isLoading = false))

@Preview(name = "Syncing", showBackground = true)
@Composable
private fun SyncingPreview() = PreviewScreen(NotesUiState(notes = sample, isLoading = false, isRefreshing = true))
