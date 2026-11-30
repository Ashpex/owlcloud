// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud.domain

import kotlinx.coroutines.flow.Flow

data class FolderDestination(val account: String, val remote: String, val space: String?)
data class FolderJobSummary(
    val id: String,
    val destination: FolderDestination,
    val tree: String,
    val sync: Boolean,
    val status: String,
    val running: Boolean,
)

/** UI-facing contract. Implementations own persistence, scheduling and dispatcher selection. */
interface FolderJobRepository {
    fun observe(account: String): Flow<List<FolderJobSummary>>
    suspend fun add(destination: FolderDestination, tree: String, sync: Boolean)
    suspend fun remove(id: String, account: String)
}
