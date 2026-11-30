// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.AbstractSavedStateViewModelFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import eu.opencloud.android.R
import eu.opencloud.android.owlcloud.domain.FolderDestination
import eu.opencloud.android.owlcloud.domain.FolderJobRepository
import eu.opencloud.android.owlcloud.presentation.FolderJobsViewModel
import eu.opencloud.android.owlcloud.ui.FolderJobsScreen
import eu.opencloud.android.owlcloud.ui.OwlcloudTheme
import eu.opencloud.android.ui.activity.FileActivity
import org.koin.android.ext.android.inject

/** Legacy host retained for account/lock behavior; all screen state is owned by the ViewModel. */
class FolderJobsActivity : FileActivity() {
    private val repository: FolderJobRepository by inject()
    private lateinit var model: FolderJobsViewModel
    private val uploadPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { acceptTree(it, sync = false) }
    }
    private val syncPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { acceptTree(it, sync = true) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val accountName = intent.getStringExtra("folder.account")
        if (accountName.isNullOrBlank()) { finish(); return }
        val destination = FolderDestination(accountName,
            intent.getStringExtra("folder.remote") ?: "/", intent.getStringExtra("folder.space"))
        val factory = object : AbstractSavedStateViewModelFactory(this@FolderJobsActivity, savedInstanceState) {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(key: String, modelClass: Class<T>, handle: SavedStateHandle): T =
                FolderJobsViewModel(repository, handle, destination) as T
        }
        model = ViewModelProvider(this, factory)[FolderJobsViewModel::class.java]
        title = getString(R.string.owlcloud_folder_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val visibleState = model.uiState.flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
        setContentView(ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by visibleState.collectAsState(initial = model.uiState.value)
                OwlcloudTheme {
                    FolderJobsScreen(state,
                        onSelectUpload = { uploadPicker.launch(null) },
                        onSelectSync = { syncPicker.launch(null) },
                        onUpload = model::uploadSelected,
                        onRemoveSelection = model::removeSelection,
                        onRemoveJob = model::removeJob,
                        onDismissError = model::dismissError,
                    )
                }
            }
        })
    }

    private fun acceptTree(uri: Uri, sync: Boolean) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                (if (sync) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            contentResolver.takePersistableUriPermission(uri, flags)
            if (sync) model.pair(uri.toString()) else model.selectTree(uri.toString())
        } catch (failure: SecurityException) {
            model.showError(getString(R.string.owlcloud_folder_permission_error))
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean = false
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }
}
