// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud

/** A missing side is restored, never interpreted as authorization to delete. */
object SyncDecision {
    enum class Action { UPLOAD, DOWNLOAD, CONFLICT, NONE }

    fun decide(localHash: String?, remoteEtag: String?, oldHash: String?, oldEtag: String?): Action = when {
        localHash == null && remoteEtag == null -> Action.NONE
        localHash == null -> Action.DOWNLOAD
        remoteEtag == null -> Action.UPLOAD
        oldHash == null || oldEtag == null -> Action.CONFLICT
        localHash != oldHash && remoteEtag != oldEtag -> Action.CONFLICT
        localHash != oldHash -> Action.UPLOAD
        remoteEtag != oldEtag -> Action.DOWNLOAD
        else -> Action.NONE
    }

    fun safeName(name: String): String {
        require(name.isNotBlank() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\\' || it.code < 32 }) { "Unsupported file name" }
        return name
    }
}
