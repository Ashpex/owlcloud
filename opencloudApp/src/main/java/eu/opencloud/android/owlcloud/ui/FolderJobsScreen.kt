// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.opencloud.android.R
import eu.opencloud.android.owlcloud.presentation.FolderJobsUiState

/** Stateless content. Selected folders, work state and errors come from the ViewModel. */
@Composable
fun FolderJobsScreen(
    state: FolderJobsUiState,
    onSelectUpload: () -> Unit,
    onSelectSync: () -> Unit,
    onUpload: () -> Unit,
    onRemoveSelection: (String) -> Unit,
    onRemoveJob: (String) -> Unit,
    onDismissError: () -> Unit,
) {
    var confirmPair by rememberSaveable { mutableStateOf(false) }
    var stopJob by rememberSaveable { mutableStateOf<String?>(null) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                contentPadding = PaddingValues(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "destination") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.owlcloud_workspace_title), style = MaterialTheme.typography.headlineSmall)
                        Text(state.destination.account, style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.owlcloud_destination, state.destination.remote),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                state.error?.let { error ->
                    item(key = "error") {
                        Surface(color = MaterialTheme.colorScheme.errorContainer) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(error, color = MaterialTheme.colorScheme.onErrorContainer)
                                TextButton(onClick = onDismissError) { Text(stringResource(android.R.string.ok)) }
                            }
                        }
                    }
                }
                item(key = "upload") {
                    Section(stringResource(R.string.owlcloud_folder_upload)) {
                        Text(stringResource(R.string.owlcloud_folder_explanation), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = onSelectUpload, enabled = !state.busy, shape = MaterialTheme.shapes.small) {
                            Text(stringResource(R.string.owlcloud_add_folder))
                        }
                        state.selectedTrees.forEach { tree ->
                            TextButton(onClick = { onRemoveSelection(tree) }, enabled = !state.busy) {
                                Text(stringResource(R.string.owlcloud_remove_selection, folderLabel(tree)))
                            }
                        }
                        if (state.selectedTrees.isNotEmpty()) Button(
                            onClick = onUpload, enabled = !state.busy, shape = MaterialTheme.shapes.small,
                        ) { Text(stringResource(R.string.owlcloud_upload_selected, state.selectedTrees.size)) }
                    }
                }
                item(key = "sync") {
                    Section(stringResource(R.string.owlcloud_two_way)) {
                        Text(stringResource(R.string.owlcloud_sync_summary), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = { confirmPair = true }, enabled = !state.busy, shape = MaterialTheme.shapes.small) {
                            Text(stringResource(R.string.owlcloud_pair_folder))
                        }
                    }
                }
                item(key = "activity") {
                    Text(stringResource(R.string.owlcloud_activity_title), style = MaterialTheme.typography.titleLarge)
                    if (state.jobs.isEmpty()) Text(stringResource(R.string.owlcloud_no_jobs), Modifier.padding(top = 12.dp))
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                items(state.jobs, key = { it.id }) { job ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(if (job.sync) R.string.owlcloud_two_way else R.string.owlcloud_folder_upload),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(job.destination.remote, style = MaterialTheme.typography.titleMedium)
                        Text(folderLabel(job.tree), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(job.status, style = MaterialTheme.typography.bodyMedium)
                        if (job.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton(onClick = { stopJob = job.id }, enabled = !state.busy) {
                            Text(stringResource(R.string.owlcloud_stop_job))
                        }
                        Divider()
                    }
                }
            }
        }
    }
    if (confirmPair) AlertDialog(
        onDismissRequest = { confirmPair = false },
        title = { Text(stringResource(R.string.owlcloud_two_way)) },
        text = { Text(stringResource(R.string.owlcloud_sync_explanation)) },
        confirmButton = { TextButton(onClick = { confirmPair = false; onSelectSync() }) {
            Text(stringResource(R.string.owlcloud_select_folder))
        } },
        dismissButton = { TextButton(onClick = { confirmPair = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
    stopJob?.let { id -> AlertDialog(
        onDismissRequest = { stopJob = null },
        text = { Text(stringResource(R.string.owlcloud_stop_explanation)) },
        confirmButton = { TextButton(onClick = { stopJob = null; onRemoveJob(id) }) {
            Text(stringResource(R.string.owlcloud_stop_job))
        } },
        dismissButton = { TextButton(onClick = { stopJob = null }) { Text(stringResource(android.R.string.cancel)) } },
    ) }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraSmall) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

private fun folderLabel(tree: String): String =
    Uri.parse(tree).lastPathSegment?.substringAfterLast(':')?.trimEnd('/')?.substringAfterLast('/')
        ?.takeIf { it.isNotBlank() } ?: tree
