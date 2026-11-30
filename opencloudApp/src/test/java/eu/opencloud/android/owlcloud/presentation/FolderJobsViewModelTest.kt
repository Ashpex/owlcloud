// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud.presentation

import androidx.lifecycle.SavedStateHandle
import eu.opencloud.android.owlcloud.domain.FolderDestination
import eu.opencloud.android.owlcloud.domain.FolderJobRepository
import eu.opencloud.android.owlcloud.domain.FolderJobSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FolderJobsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val destination = FolderDestination("alice", "/Photos/", "space")
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun `partial upload failure retains only failed and pending selections`() = runTest(dispatcher) {
        val repository = FakeRepository().apply { failTree = "second" }
        val saved = SavedStateHandle()
        val model = FolderJobsViewModel(repository, saved, destination)
        val collection = launch { model.uiState.collect() }
        model.selectTree("first")
        model.selectTree("second")
        model.selectTree("third")
        model.uploadSelected()
        advanceUntilIdle()
        assertEquals(listOf("first"), repository.added)
        assertEquals(listOf("second", "third"), model.uiState.value.selectedTrees)
        assertEquals("Upload failed", model.uiState.value.error)
        assertFalse(model.uiState.value.busy)
        repository.failTree = null
        model.uploadSelected()
        advanceUntilIdle()
        assertEquals(listOf("first", "second", "third"), repository.added)
        assertTrue(model.uiState.value.selectedTrees.isEmpty())
        collection.cancel()
    }

    @Test fun `selection is deduplicated and survives viewmodel recreation`() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val repository = FakeRepository()
        val original = FolderJobsViewModel(repository, saved, destination)
        original.selectTree("folder")
        original.selectTree("folder")
        val recreated = FolderJobsViewModel(repository, saved, destination)
        assertEquals(listOf("folder"), recreated.uiState.value.selectedTrees)
    }

    @Test fun `double submission schedules each selection once`() = runTest(dispatcher) {
        val repository = FakeRepository()
        val model = FolderJobsViewModel(repository, SavedStateHandle(), destination)
        model.selectTree("folder")
        model.uploadSelected()
        model.uploadSelected()
        advanceUntilIdle()
        assertEquals(listOf("folder"), repository.added)
    }

    private class FakeRepository : FolderJobRepository {
        val added = mutableListOf<String>()
        var failTree: String? = null
        override fun observe(account: String) = MutableStateFlow(emptyList<FolderJobSummary>())
        override suspend fun add(destination: FolderDestination, tree: String, sync: Boolean) {
            if (tree == failTree) error("Upload failed")
            added.add(tree)
        }
        override suspend fun remove(id: String, account: String) = Unit
    }
}
