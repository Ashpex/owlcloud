// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.*
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Small durable configuration store; per-file baselines live in a separate file per job. */
class FolderJobs(private val context: Context) {
    private val prefs = context.getSharedPreferences("owlcloud.folder.jobs", Context.MODE_PRIVATE)

    data class Job(val id: String, val account: String, val space: String?, val remote: String,
                   val tree: String, val sync: Boolean) {
        fun json() = JSONObject().put("id", id).put("account", account).put("space", space)
            .put("remote", remote).put("tree", tree).put("sync", sync)
        fun data() = workDataOf("job" to id)
    }

    fun all(): List<Job> = prefs.all.filterKeys { it.startsWith("job.") }.values.map {
        val j = JSONObject(it as String)
        Job(j.getString("id"), j.getString("account"), j.optString("space").takeIf(String::isNotEmpty),
            j.getString("remote"), j.getString("tree"), j.getBoolean("sync"))
    }
    fun get(id: String) = all().find { it.id == id }
    fun status(id: String) = prefs.getString("status.$id", "Queued")!!
    fun status(id: String, value: String) { check(prefs.edit().putString("status.$id", value).commit()) }

    fun add(account: String, space: String?, remote: String, tree: Uri, sync: Boolean): Job {
        // Prevent independent baselines from managing overlapping trees/destinations.
        val normalized = remote.trimEnd('/') + "/"
        if (sync) require(all().filter { it.sync }.none {
            localOverlap(Uri.parse(it.tree), tree) ||
                (it.account == account && it.space == space &&
                    (it.remote.startsWith(normalized) || normalized.startsWith(it.remote)))
        }) { "This folder overlaps an existing sync pair. Stop that pair first." }
        val job = Job(UUID.randomUUID().toString(), account, space, normalized, tree.toString(), sync)
        check(prefs.edit().putString("job.${job.id}", job.json().toString()).commit())
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val manager = WorkManager.getInstance(context)
        if (sync) {
            manager.enqueueUniquePeriodicWork(job.id, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<FolderWorker>(15, TimeUnit.MINUTES)
                    .setInputData(job.data()).setConstraints(constraints).addTag(account).build())
        } else {
            manager.enqueueUniqueWork(job.id, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<FolderWorker>().setInputData(job.data())
                    .setConstraints(constraints).addTag(account).build())
        }
        return job
    }

    fun remove(job: Job) {
        // Remove configuration first so a worker cannot continue to the next file.
        check(prefs.edit().remove("job.${job.id}").remove("status.${job.id}").commit())
        WorkManager.getInstance(context).cancelUniqueWork(job.id)
    }

    private fun localOverlap(a: Uri, b: Uri): Boolean {
        if (a.authority != b.authority) return false
        val x = DocumentsContract.getTreeDocumentId(a).trimEnd('/') + "/"
        val y = DocumentsContract.getTreeDocumentId(b).trimEnd('/') + "/"
        return x.startsWith(y) || y.startsWith(x)
    }
}
