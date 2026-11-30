// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import eu.opencloud.android.owlcloud.FolderJobs
import eu.opencloud.android.owlcloud.domain.FolderDestination
import eu.opencloud.android.owlcloud.domain.FolderJobRepository
import eu.opencloud.android.owlcloud.domain.FolderJobSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Retains the existing job IDs, preference format and WorkManager unique-work names. */
class AndroidFolderJobRepository(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : FolderJobRepository {
    private val application = context.applicationContext
    private val jobs = FolderJobs(application)
    private val preferences = application.getSharedPreferences("owlcloud.folder.jobs", Context.MODE_PRIVATE)
    private val mutations = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(account: String): Flow<List<FolderJobSummary>> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().map {
        jobs.all().filter { it.account == account }.sortedBy { it.id }.map { job ->
            val status = jobs.status(job.id)
            FolderJobSummary(job.id, FolderDestination(job.account, job.remote, job.space),
                job.tree, job.sync, status, status.startsWith("Running"))
        }
    }.flowOn(ioDispatcher)

    override suspend fun add(destination: FolderDestination, tree: String, sync: Boolean) = withContext(ioDispatcher) {
        mutations.withLock {
            jobs.add(destination.account, destination.space, destination.remote, Uri.parse(tree), sync)
            Unit
        }
    }

    override suspend fun remove(id: String, account: String) = withContext(ioDispatcher) {
        mutations.withLock {
            jobs.get(id)?.takeIf { it.account == account }?.let(jobs::remove)
            Unit
        }
    }
}
