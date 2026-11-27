package com.gylles.keeper.ui

import app.cash.turbine.test
import com.gylles.keeper.data.Note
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
import org.junit.Assert.assertNull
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

    @Test
    fun `state starts loading then shows the repository notes`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.uiState.test {
            assertTrue(awaitItem().isLoading)
            repo.state.value = listOf(Note(1, "T", "C", isSynced = true))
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
    fun `addNote forwards to the repository`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.addNote("T", "C")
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
    fun `updateNote and deleteNote forward to the repository`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.updateNote(4, "T2", "C2")
        vm.deleteNote(4)
        advanceUntilIdle()

        assertEquals(listOf(Triple(4L, "T2", "C2")), repo.updated)
        assertEquals(listOf(4L), repo.deleted)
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
            assertNull(done.message)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `failed refresh reports an offline message that can be dismissed`() = runTest(dispatcher) {
        repo.syncResult = SyncResult.Retry
        val vm = viewModel()

        vm.uiState.test {
            awaitItem()
            vm.refresh()
            advanceUntilIdle()
            assertEquals("Can't reach the server. Changes will sync later.", expectMostRecentItem().message)

            vm.messageShown()
            advanceUntilIdle()
            assertNull(expectMostRecentItem().message)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
