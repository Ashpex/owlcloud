// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.opencloud.android.owlcloud.domain.FolderDestination
import eu.opencloud.android.owlcloud.domain.FolderJobRepository
import eu.opencloud.android.owlcloud.domain.FolderJobSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FolderJobsUiState(
    val destination: FolderDestination,
    val selectedTrees: List<String> = emptyList(),
    val jobs: List<FolderJobSummary> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
)

/** All screen actions update state; the Activity only owns Android permission/picker calls. */
class FolderJobsViewModel(
    private val repository: FolderJobRepository,
    private val savedState: SavedStateHandle,
    private val destination: FolderDestination,
) : ViewModel() {
    private val selected = savedState.getStateFlow("selected", arrayListOf<String>())
    private val busy = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    val uiState: StateFlow<FolderJobsUiState> = combine(
        selected, repository.observe(destination.account).catch { failure ->
            if (failure is CancellationException) throw failure
            error.value = failure.message ?: "Cannot load folder jobs"
            emit(emptyList())
        }, busy, error,
    ) { trees, jobs, working, failure ->
        FolderJobsUiState(destination, trees.toList(), jobs, working, failure)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolderJobsUiState(destination, selected.value))

    fun selectTree(tree: String) {
        if (!busy.value && tree !in selected.value) savedState["selected"] = ArrayList(selected.value + tree)
    }

    fun removeSelection(tree: String) {
        if (!busy.value) savedState["selected"] = ArrayList(selected.value - tree)
    }

    fun uploadSelected() = mutate {
        // Remove each successful item immediately: a later failure must not requeue it on retry.
        selected.value.toList().forEach { tree ->
            repository.add(destination, tree, false)
            savedState["selected"] = ArrayList(selected.value - tree)
        }
    }

    fun pair(tree: String) = mutate { repository.add(destination, tree, true) }
    fun removeJob(id: String) = mutate { repository.remove(id, destination.account) }
    fun showError(message: String) { error.value = message }
    fun dismissError() { error.value = null }

    private fun mutate(operation: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        error.value = null
        viewModelScope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error.value = failure.message ?: "The folder operation could not be completed"
            } finally {
                busy.value = false
            }
        }
    }
}
