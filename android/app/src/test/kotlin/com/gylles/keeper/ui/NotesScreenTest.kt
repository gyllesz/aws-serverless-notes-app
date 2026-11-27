package com.gylles.keeper.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.gylles.keeper.data.Note
import com.gylles.keeper.data.NoteStatus
import com.gylles.keeper.ui.theme.KeeperTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotesScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val added = mutableListOf<Pair<String, String>>()
    private val deleted = mutableListOf<Long>()
    private val updated = mutableListOf<Triple<Long, String, String>>()
    private var refreshed = 0
    private val shown = mutableListOf<Long>()
    private val undone = mutableListOf<Long>()

    private fun note(id: Long, title: String, content: String = "x", status: NoteStatus = NoteStatus.Synced) =
        Note(id, title, content, status)

    @androidx.compose.runtime.Composable
    private fun Screen(state: NotesUiState) {
        KeeperTheme {
            NotesScreen(
                state = state,
                onAdd = { t, c -> added += t to c },
                onUpdate = { id, t, c -> updated += Triple(id, t, c) },
                onDelete = { deleted += it },
                onRefresh = { refreshed++ },
                onMessageShown = { shown += it },
                onUndoDelete = { undone += it },
            )
        }
    }

    private fun show(state: NotesUiState) = compose.setContent { Screen(state) }

    @Test
    fun showsEmptyStateWhenThereAreNoNotes() {
        show(NotesUiState(isLoading = false))

        compose.onNodeWithText("No notes yet").assertIsDisplayed()
    }

    @Test
    fun showsNotesInTheGrid() {
        show(NotesUiState(isLoading = false, notes = listOf(note(1, "Groceries", "Milk and eggs"))))

        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithText("Milk and eggs").assertIsDisplayed()
    }

    @Test
    fun labelsNotesThatHaveNotReachedTheServerOrWereEditedOnlyHere() {
        show(
            NotesUiState(
                isLoading = false,
                notes = listOf(
                    note(1, "P", status = NoteStatus.Pending),
                    note(2, "E", status = NoteStatus.LocalEdit),
                    note(3, "R", status = NoteStatus.Rejected),
                    note(4, "S"),
                ),
            ),
        )

        compose.onNodeWithText("Waiting to sync").assertIsDisplayed()
        compose.onNodeWithText("Edited on this phone only").assertIsDisplayed()
        compose.onNodeWithText("Couldn't sync").assertIsDisplayed()
    }

    @Test
    fun addingANoteSendsTitleAndContent() {
        show(NotesUiState(isLoading = false))

        compose.onNodeWithContentDescription("Add note").performClick()
        compose.onNodeWithTag("title_field").performTextInput("Plan")
        compose.onNodeWithTag("content_field").performTextInput("Ship it")
        compose.onNodeWithText("Save").performClick()

        assertEquals(listOf("Plan" to "Ship it"), added)
    }

    @Test
    fun saveIsDisabledForABlankNewNote() {
        show(NotesUiState(isLoading = false))

        compose.onNodeWithContentDescription("Add note").performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithTag("title_field").performTextInput("x")
        compose.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun cancelClosesTheEditorWithoutSaving() {
        show(NotesUiState(isLoading = false))

        compose.onNodeWithContentDescription("Add note").performClick()
        compose.onNodeWithTag("title_field").performTextInput("Plan")
        compose.onNodeWithText("Cancel").performClick()

        compose.onNodeWithTag("title_field").assertDoesNotExist()
        assertTrue(added.isEmpty())
    }

    @Test
    fun deleteButtonSendsTheNoteId() {
        show(NotesUiState(isLoading = false, notes = listOf(note(7, "Bye"))))

        compose.onNodeWithContentDescription("Delete note Bye").performClick()

        assertEquals(listOf(7L), deleted)
    }

    @Test
    fun tappingANoteOpensTheEditorWithItsTextAndAnEditTitle() {
        show(NotesUiState(isLoading = false, notes = listOf(note(3, "Old", "text"))))

        compose.onNodeWithText("Old").performClick()
        compose.onNodeWithText("Edit note").assertIsDisplayed()
        compose.onNodeWithTag("title_field").performTextReplacement("Old v2")
        compose.onNodeWithText("Save").performClick()

        assertEquals(listOf(Triple(3L, "Old v2", "text")), updated)
    }

    @Test
    fun aDraftSurvivesRecreation() {
        // Stand-in for rotation: save everything rememberSaveable holds, drop the composition, restore into a new one.
        var registry = SaveableStateRegistry(null) { true }
        var alive by mutableStateOf(true)
        compose.setContent {
            if (alive) {
                CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                    Screen(NotesUiState(isLoading = false))
                }
            }
        }

        compose.onNodeWithContentDescription("Add note").performClick()
        compose.onNodeWithTag("title_field").performTextInput("Half written")
        val saved = registry.performSave()
        alive = false
        compose.waitForIdle()
        registry = SaveableStateRegistry(saved) { true }
        alive = true
        compose.waitForIdle()

        compose.onNodeWithText("New note").assertExists()
        compose.onNodeWithText("Half written").assertExists()
    }

    @Test
    fun refreshButtonCallsBack() {
        show(NotesUiState(isLoading = false))

        compose.onNodeWithContentDescription("Sync now").performClick()

        assertEquals(1, refreshed)
    }

    @Test
    fun aQueuedMessageIsShownThenReportedAsShown() {
        show(NotesUiState(isLoading = false, messages = listOf(UiMessage(5, UiMessage.Kind.Offline))))

        compose.onNodeWithText("Can't reach the server. Changes will sync later.").assertIsDisplayed()
        compose.waitUntil(15_000) { shown.isNotEmpty() }

        assertEquals(listOf(5L), shown)
    }

    @Test
    fun theUndoActionOnADeleteMessageCallsBack() {
        show(NotesUiState(isLoading = false, messages = listOf(UiMessage(9, UiMessage.Kind.NoteDeleted, noteId = 1))))

        compose.onNodeWithText("Note deleted").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()

        assertEquals(listOf(9L), undone)
    }
}
