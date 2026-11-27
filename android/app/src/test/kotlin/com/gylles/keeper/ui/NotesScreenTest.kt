package com.gylles.keeper.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.gylles.keeper.data.Note
import com.gylles.keeper.ui.theme.KeeperTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val added = mutableListOf<Pair<String, String>>()
    private val deleted = mutableListOf<Long>()
    private val updated = mutableListOf<Triple<Long, String, String>>()

    private fun show(state: NotesUiState) {
        compose.setContent {
            KeeperTheme {
                NotesScreen(
                    state = state,
                    onAdd = { t, c -> added += t to c },
                    onUpdate = { id, t, c -> updated += Triple(id, t, c) },
                    onDelete = { deleted += it },
                    onRefresh = {},
                    onMessageShown = {},
                )
            }
        }
    }

    @Test
    fun showsEmptyStateWhenThereAreNoNotes() {
        show(NotesUiState(isLoading = false))

        compose.onNodeWithText("No notes yet").assertIsDisplayed()
    }

    @Test
    fun showsNotesInTheGrid() {
        show(NotesUiState(isLoading = false, notes = listOf(Note(1, "Groceries", "Milk and eggs", true))))

        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithText("Milk and eggs").assertIsDisplayed()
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
    fun deleteButtonSendsTheNoteId() {
        show(NotesUiState(isLoading = false, notes = listOf(Note(7, "Bye", "x", true))))

        compose.onNodeWithContentDescription("Delete note Bye").performClick()

        assertEquals(listOf(7L), deleted)
    }

    @Test
    fun tappingANoteOpensTheEditorWithItsText() {
        show(NotesUiState(isLoading = false, notes = listOf(Note(3, "Old", "text", true))))

        compose.onNodeWithText("Old").performClick()
        compose.onNodeWithTag("title_field").performTextReplacement("Old v2")
        compose.onNodeWithText("Save").performClick()

        assertEquals(listOf(Triple(3L, "Old v2", "text")), updated)
    }
}
