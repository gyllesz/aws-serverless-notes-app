package com.gylles.keeper.ui

import app.cash.turbine.test
import com.gylles.keeper.data.Note
import com.gylles.keeper.data.NoteStatus
import com.gylles.keeper.data.SyncResult
import com.gylles.keeper.fakes.FakeNoteRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeNoteRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = NotesViewModel(repo)
    private fun note(id: Long, title: String = "T") = Note(id, title, "C", NoteStatus.Synced)

    @Test
    fun `state starts loading then shows the repository notes`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.uiState.test {
            assertTrue(awaitItem().isLoading)
            repo.state.value = listOf(note(1))
            advanceUntilIdle()
            val loaded = expectMostRecentItem()
            assertFalse(loaded.isLoading)
            assertEquals(listOf("T"), loaded.notes.map { it.title })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `empty repository gives an empty loaded state`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.uiState.test {
            awaitItem()
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertFalse(state.isLoading)
            assertTrue(state.notes.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `addNote trims and forwards to the repository`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.addNote("  T ", " C\n")
        advanceUntilIdle()

        assertEquals(listOf("T" to "C"), repo.added)
    }

    @Test
    fun `addNote ignores a note with blank title and content`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.addNote("  ", "")
        advanceUntilIdle()

        assertTrue(repo.added.isEmpty())
    }

    @Test
    fun `updateNote trims and forwards, and ignores a blanked note`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.updateNote(4, " T2 ", " C2 ")
        vm.updateNote(5, " ", "")
        advanceUntilIdle()

        assertEquals(listOf(Triple(4L, "T2", "C2")), repo.updated)
    }

    @Test
    fun `refresh shows a spinner while syncing and clears it after`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repo.syncGate = gate
        val vm = viewModel()

        vm.uiState.test {
            awaitItem()
            vm.refresh()
            advanceUntilIdle()
            assertTrue(expectMostRecentItem().isRefreshing)

            gate.complete(Unit)
            advanceUntilIdle()
            val done = expectMostRecentItem()
            assertFalse(done.isRefreshing)
            assertTrue(done.messages.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a second refresh while one is running does not start another sync`() = runTest(dispatcher) {
        repo.syncGate = CompletableDeferred()
        val vm = viewModel()

        vm.refresh()
        vm.refresh()
        advanceUntilIdle()

        assertEquals(1, repo.syncCalls)
    }

    @Test
    fun `an offline refresh queues a message that can be dismissed`() = runTest(dispatcher) {
        repo.syncResult = SyncResult.Retry
        val vm = viewModel()

        vm.uiState.test {
            awaitItem()
            vm.refresh()
            advanceUntilIdle()
            val message = expectMostRecentItem().messages.single()
            assertEquals(UiMessage.Kind.Offline, message.kind)

            vm.messageShown(message.id)
            advanceUntilIdle()
            assertTrue(expectMostRecentItem().messages.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a failed sync reports a server problem`() = runTest(dispatcher) {
        repo.syncResult = SyncResult.Failed
        val vm = viewModel()

        vm.uiState.test {
            awaitItem()
            vm.refresh()
            advanceUntilIdle()
            assertEquals(UiMessage.Kind.ServerError, expectMostRecentItem().messages.single().kind)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the same message twice in a row is two separate messages`() = runTest(dispatcher) {
        repo.syncResult = SyncResult.Retry
        val vm = viewModel()
        vm.uiState.test {
            awaitItem()
            vm.refresh()
            advanceUntilIdle()
            val first = expectMostRecentItem().messages.single()
            vm.messageShown(first.id)
            vm.refresh()
            advanceUntilIdle()
            val second = expectMostRecentItem().messages.single()

            assertEquals(first.kind, second.kind)
            assertNotEquals(first.id, second.id)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an unexpected exception during sync clears the spinner and reports a server problem`() = runTest(dispatcher) {
        repo.syncFailure = IllegalStateException("boom")
        val vm = viewModel()
        vm.uiState.test {
            awaitItem()
            vm.refresh()
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertFalse(state.isRefreshing)
            assertEquals(UiMessage.Kind.ServerError, state.messages.single().kind)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `delete hides the note at once and is only committed after the undo window`() = runTest(dispatcher) {
        repo.state.value = listOf(note(1), note(2, "Keep"))
        val vm = viewModel()
        vm.uiState.test {
            awaitItem()
            advanceUntilIdle()
            expectMostRecentItem()

            vm.deleteNote(1)
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertEquals(listOf("Keep"), state.notes.map { it.title })
            assertTrue(repo.deleted.isEmpty())
            val message = state.messages.single()
            assertEquals(UiMessage.Kind.NoteDeleted, message.kind)

            vm.messageShown(message.id)
            advanceUntilIdle()
            assertEquals(listOf(1L), repo.deleted)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `undo brings the note back and nothing is deleted`() = runTest(dispatcher) {
        repo.state.value = listOf(note(1))
        val vm = viewModel()
        vm.uiState.test {
            awaitItem()
            advanceUntilIdle()
            vm.deleteNote(1)
            advanceUntilIdle()
            val message = expectMostRecentItem().messages.single()

            vm.undoDelete(message.id)
            vm.messageShown(message.id)
            advanceUntilIdle()

            val state = expectMostRecentItem()
            assertEquals(listOf("T"), state.notes.map { it.title })
            assertTrue(state.messages.isEmpty())
            assertTrue(repo.deleted.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
