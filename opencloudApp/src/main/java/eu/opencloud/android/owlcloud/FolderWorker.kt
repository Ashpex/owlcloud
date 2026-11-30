// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import eu.opencloud.android.data.executeRemoteOperation
import eu.opencloud.android.domain.files.FileRepository
import eu.opencloud.android.domain.files.model.OCFile
import eu.opencloud.android.domain.files.usecases.GetWebDavUrlForSpaceUseCase
import eu.opencloud.android.lib.common.OpenCloudAccount
import eu.opencloud.android.lib.common.OpenCloudClient
import eu.opencloud.android.lib.common.SingleSessionManager
import eu.opencloud.android.lib.common.http.methods.webdav.MoveMethod
import eu.opencloud.android.lib.resources.files.CreateRemoteFolderOperation
import eu.opencloud.android.lib.resources.files.DownloadRemoteFileOperation
import eu.opencloud.android.lib.resources.files.MoveRemoteFileOperation
import eu.opencloud.android.lib.resources.files.UploadFileFromFileSystemOperation
import eu.opencloud.android.presentation.authentication.AccountUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/** Serializes folder jobs and commits a baseline only after a verified transfer. */
class FolderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val repository: FileRepository by inject()
    private val webdavUrl: GetWebDavUrlForSpaceUseCase by inject()
    private val jobs = FolderJobs(context)
    private lateinit var job: FolderJobs.Job
    private lateinit var client: OpenCloudClient
    private var spaceUrl: String? = null
    private lateinit var state: android.content.SharedPreferences
    private val conflicts = mutableListOf<String>()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        lock.withLock {
            job = jobs.get(inputData.getString("job") ?: return@withLock Result.failure())
                ?: return@withLock Result.success()
            try {
                val account = AccountUtils.getOpenCloudAccountByName(applicationContext, job.account)
                    ?: error("Account removed. Stop this folder job.")
                client = SingleSessionManager.getDefaultSingleton()
                    .getClientFor(OpenCloudAccount(account, applicationContext), applicationContext)
                spaceUrl = webdavUrl(GetWebDavUrlForSpaceUseCase.Params(job.account, job.space))
                state = applicationContext.getSharedPreferences("owlcloud.baseline.${job.id}", Context.MODE_PRIVATE)
                val root = DocumentFile.fromTreeUri(applicationContext, Uri.parse(job.tree))
                    ?: error("Folder access unavailable. Select the folder again.")
                check(root.isDirectory && root.canRead() && (!job.sync || root.canWrite())) {
                    "Folder permission lost. Stop this job and select the folder again."
                }
                jobs.status(job.id, "Running")
                val remoteRoot = repository.readFile(job.remote, job.account, job.space)
                check(remoteRoot.isFolder && !remoteRoot.isVault) { "Select a writable, unencrypted cloud folder." }
                if (job.sync) walk(root, remoteRoot, "", 0) else {
                    val name = SyncDecision.safeName(root.name ?: error("Unnamed folder"))
                    val children = repository.refreshFolder(job.remote, job.account, job.space)
                    val target = children.find { it.fileName == name }
                        ?: createFolder(remoteRoot, name)
                    check(target.isFolder && !target.isVault) { "Destination is not an ordinary folder." }
                    walk(root, target, "$name/", 0)
                }
                checkActive()
                jobs.status(job.id, if (conflicts.isEmpty()) "Completed at ${java.util.Date()}"
                    else "Needs attention (${conflicts.size} conflicts):\n" + conflicts.take(20).joinToString("\n"))
                Result.success()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (jobs.get(job.id) != null) jobs.status(job.id, "Could not finish: ${error.message}")
                if (error is IOException && runAttemptCount < 5) Result.retry() else Result.failure()
            }
        }
    }

    private fun checkActive() {
        if (isStopped || jobs.get(job.id) == null) throw CancellationException("Folder job stopped")
    }

    private fun createFolder(parent: OCFile, name: String): OCFile {
        checkActive()
        val path = parent.remotePath.trimEnd('/') + "/" + SyncDecision.safeName(name) + "/"
        executeRemoteOperation { CreateRemoteFolderOperation(path, false, false, spaceUrl).execute(client) }
        return repository.readFile(path, job.account, job.space)
    }

    private fun walk(local: DocumentFile, remote: OCFile, relative: String, depth: Int) {
        checkActive()
        check(depth < 100) { "Folder nesting exceeds 100 levels" }
        check(local.canRead()) { "Cannot read $relative" }
        val localFiles = local.listFiles().filterNot { it.name?.startsWith(INTERNAL_PREFIX) == true }
        val localMap = localFiles.associateBy { SyncDecision.safeName(it.name ?: error("Unnamed document")) }
        check(localMap.size == localFiles.size) { "Duplicate names in $relative" }
        val remoteMap = repository.refreshFolder(remote.remotePath, job.account, job.space)
            .filterNot { it.fileName.startsWith(INTERNAL_PREFIX) }
            .associateBy { SyncDecision.safeName(it.fileName) }
        val names = if (job.sync) localMap.keys + remoteMap.keys else localMap.keys
        for (name in names.sorted()) {
            checkActive()
            val l = localMap[name]
            val r = remoteMap[name]
            val key = relative + name
            if (r?.isVault == true || (l != null && r != null && l.isDirectory != r.isFolder)) {
                conflicts.add(key); continue
            }
            if (l?.isDirectory == true || r?.isFolder == true) {
                val localDir = l ?: local.createDirectory(name) ?: error("Cannot create $key")
                val remoteDir = r ?: createFolder(remote, name)
                walk(localDir, remoteDir, "$key/", depth + 1)
            } else {
                syncFile(local, l, r, remote.remotePath.trimEnd('/') + "/" + name, key, name)
            }
        }
    }

    private fun hash(document: DocumentFile): String = applicationContext.contentResolver.openInputStream(document.uri)
        ?.use { stream ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } ?: error("Cannot read ${document.name}")

    private fun hash(file: File): String = file.inputStream().use { stream ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            checkActive()
            val count = stream.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun baseline(key: String, digest: String, etag: String) {
        check(etag.isNotBlank()) { "Server returned no ETag for $key" }
        check(state.edit().putString(key, JSONObject().put("hash", digest).put("etag", etag).toString()).commit())
    }

    private fun syncFile(parent: DocumentFile, local: DocumentFile?, remote: OCFile?, path: String, key: String, name: String) {
        val old = state.getString(key, null)?.let(::JSONObject)
        val localHash = local?.let(::hash)
        val etag = remote?.etag?.takeIf { it.isNotBlank() }
        if (remote != null && etag == null) { conflicts.add(key); return }
        val action = SyncDecision.decide(localHash, etag, old?.getString("hash"), old?.getString("etag"))
        if (action == SyncDecision.Action.NONE) return
        // Never overwrite existing files in a one-off folder upload.
        if (!job.sync && remote != null) {
            if (old?.optString("hash") != localHash || old?.optString("etag") != etag) conflicts.add(key)
            return
        }
        jobs.status(job.id, "Running: $key")
        val scratch = File(applicationContext.cacheDir, "owlcloud-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            when (action) {
                SyncDecision.Action.UPLOAD -> {
                    val source = local ?: error("Missing local file")
                    val temp = File(scratch, "upload")
                    applicationContext.contentResolver.openInputStream(source.uri)?.use { input ->
                        temp.outputStream().use { input.copyTo(it) }
                    } ?: error("Cannot read $key")
                    val sentHash = hash(temp)
                    if (sentHash != localHash || hash(source) != sentHash) { conflicts.add(key); return }
                    checkActive()
                    // OpenCloud's DAV PUT does not forward If-None-Match. Publish new files
                    // through a unique temporary name and MOVE with explicit Overwrite: F.
                    val uploadPath = if (remote == null) path.substringBeforeLast('/') + "/" + INTERNAL_PREFIX + UUID.randomUUID() else path
                    val operation = UploadFileFromFileSystemOperation(temp.path, uploadPath,
                        source.type ?: "application/octet-stream", (source.lastModified() / 1000).toString(), etag, spaceUrl)
                    executeRemoteOperation { operation.execute(client) }
                    checkActive()
                    if (remote == null) {
                        val move = object : MoveRemoteFileOperation(uploadPath, path, spaceUrl, false) {
                            override fun addRequestHeaders(moveMethod: MoveMethod) {
                                moveMethod.setRequestHeader("Overwrite", "F")
                            }
                        }
                        executeRemoteOperation { move.execute(client) }
                    }
                    // Use the PUT response ETag, never a later PROPFIND that may describe another writer.
                    if (operation.etag.isNotBlank()) baseline(key, sentHash, operation.etag)
                    else conflicts.add(key)
                }
                SyncDecision.Action.DOWNLOAD, SyncDecision.Action.CONFLICT -> {
                    val operation = DownloadRemoteFileOperation(path, scratch.path, spaceUrl)
                    executeRemoteOperation { operation.execute(client) }
                    val temp = File(scratch.path + path)
                    val receivedHash = hash(temp)
                    if (operation.etag != etag) { conflicts.add(key); return }
                    if (localHash == receivedHash) {
                        baseline(key, receivedHash, etag!!)
                        return
                    }
                    if (action == SyncDecision.Action.CONFLICT) { conflicts.add(key); return }
                    checkActive()
                    // Stage and verify first. Retain the old document as a visible recovery
                    // copy: SAF does not provide portable atomic file replacement.
                    val staged = parent.createFile(remote?.mimeType ?: "application/octet-stream", INTERNAL_PREFIX + UUID.randomUUID())
                        ?: error("Cannot stage $key")
                    applicationContext.contentResolver.openOutputStream(staged.uri, "wt")?.use { output ->
                        temp.inputStream().use { it.copyTo(output) }
                    } ?: error("Cannot write $key")
                    check(hash(staged) == receivedHash) { "Download verification failed: $key" }
                    if ((local != null && hash(local) != localHash) || (local == null && parent.findFile(name) != null)) {
                        conflicts.add(key); return
                    }
                    checkActive()
                    if (local != null) check(local.renameTo(INTERNAL_PREFIX + "backup-" + UUID.randomUUID() + "-" + name)) {
                        "Cannot preserve the previous version of $key"
                    }
                    check(staged.renameTo(name)) { "Cannot publish $key; staged and backup copies were preserved" }
                    check(staged.name == name) { "Provider renamed $key unexpectedly" }
                    baseline(key, receivedHash, etag!!)
                }
                SyncDecision.Action.NONE -> Unit
            }
        } finally {
            scratch.deleteRecursively()
        }
    }

    companion object {
        private val lock = Mutex()
        const val INTERNAL_PREFIX = ".owlcloud-"
    }
}
