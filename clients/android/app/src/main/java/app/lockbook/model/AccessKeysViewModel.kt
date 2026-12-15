@file:Suppress("ktlint:standard:no-wildcard-imports")

package app.lockbook.model

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lockbook.R
import app.lockbook.util.getString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import net.lockbook.File
import net.lockbook.Lb
import net.lockbook.LbError

internal fun suggestedLabel(
    parent: String,
    name: String,
    unavailable: Set<String>,
): String {
    val limit = 31 - parent.length
    if (limit < 1) return ""
    val base =
        name
            .lowercase()
            .replace(Regex("[^a-z0-9_.@-]+"), "-")
            .trim('-', '.')
            .ifEmpty { "app" }
    val first = base.take(limit)
    if ("$parent+$first" !in unavailable) return first
    for (number in 2..unavailable.size + 2) {
        val suffix = number.toString()
        if (suffix.length > limit) break
        val candidate = base.take(limit - suffix.length) + suffix
        if ("$parent+$candidate" !in unavailable) return candidate
    }
    return ""
}

internal data class ShareTarget(
    val file: File,
    val path: String,
    val ancestors: List<File>,
) {
    fun canShare(username: String): Boolean =
        file.owner == username || direct(username)?.mode == File.ShareMode.Write || inherited(username)?.second == File.ShareMode.Write

    fun direct(username: String) = file.shares.firstOrNull { it.sharedWith == username }

    fun inherited(username: String) =
        ancestors
            .mapNotNull { parent ->
                parent.shares.firstOrNull { it.sharedWith == username }?.let { parent.name to it.mode }
            }.maxByOrNull { it.second == File.ShareMode.Write }
}

internal fun shareTargets(files: List<File>): List<ShareTarget> {
    val byId = files.associateBy { it.id }
    return files
        .filterNot { it.isRoot }
        .map { file ->
            val ancestors = mutableListOf<File>()
            var parent = byId[file.parent]
            while (parent != null && !parent.isRoot && parent !in ancestors) {
                ancestors.add(parent)
                parent = byId[parent.parent]
            }
            ShareTarget(file, (ancestors.asReversed() + file).joinToString("/", "/") { it.name }, ancestors)
        }.sortedBy { it.path.lowercase() }
}

internal enum class KeyPage { List, Create, Details, Add, Created }

internal class AccessKeysViewModel(
    application: Application,
) : AndroidViewModel(application) {
    var page by mutableStateOf(KeyPage.List)
        private set
    var names by mutableStateOf<List<String>>(emptyList())
        private set
    var targets by mutableStateOf<List<ShareTarget>>(emptyList())
        private set
    var selected by mutableStateOf<Set<String>>(emptySet())
    var name by mutableStateOf("")
        private set
    var label by mutableStateOf("")
    var write by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    private var started = false
    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var pendingSync by mutableStateOf<String?>(null)
        private set
    private val unavailable = mutableSetOf<String>()
    private val parent get() = AccountStore.load().username

    private fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: LbError) {
                error = e.msg
            } finally {
                busy = false
            }
        }
    }

    private suspend fun availableTargets(tree: FileMetadataSnapshot): List<ShareTarget> {
        val username = parent
        return withContext(Dispatchers.Default) { shareTargets(tree.files).filter { it.canShare(username) } }
    }

    // Re-entering Access keys after deleting a file in Storage must not offer the stale path.
    suspend fun updateTargets(tree: FileMetadataSnapshot) {
        val updated = availableTargets(tree)
        if (tree === FileMetadataStore.snapshots.value) targets = updated
    }

    private suspend fun refresh() {
        val tree = FileMetadataStore.refreshAndAwait()
        targets = availableTargets(tree)
    }

    // Warm this activity-scoped cache while Settings is open. Do not block navigation
    // or key setup on the server's list of names.
    fun load(shareId: String?) {
        if (started) return
        started = true
        loadError = null
        viewModelScope.launch {
            try {
                val tree = FileMetadataStore.awaitLoaded()
                if (shareId != null && page == KeyPage.List) {
                    val item = tree.idsAndFiles[shareId]
                    if (item == null || item.isRoot || !fileShareAccess(item, tree.idsAndFiles, parent).canWrite) {
                        loadError = getString(R.string.key_unavailable)
                        started = false
                        return@launch
                    }
                    create(item.name, shareId)
                }
                supervisorScope {
                    val accounts = async(Dispatchers.IO) { Lb.listSubAccounts().sorted() }
                    targets = availableTargets(tree)
                    names = accounts.await()
                }
                loaded = true
            } catch (e: LbError) {
                started = false
                loadError = e.msg
            }
        }
    }

    fun create(
        suggestion: String = "",
        id: String? = null,
    ) {
        error = null
        name = ""
        label = if (suggestion.isEmpty()) "" else suggestedLabel(parent, suggestion, names.toSet() + unavailable)
        selected = setOfNotNull(id)
        write = false
        page = KeyPage.Create
    }

    fun details(username: String) {
        error = null
        name = username
        page = KeyPage.Details
    }

    fun list() {
        error = null
        page = KeyPage.List
    }

    fun add(id: String? = null) {
        selected = setOfNotNull(id)
        write = false
        error = null
        page = KeyPage.Add
    }

    fun delete() =
        runAction {
            withContext(Dispatchers.IO) { Lb.deleteSubAccount(name) }
            names = names - name
            unavailable.add(name)
            list()
            refresh()
        }

    fun submit() =
        runAction {
            if (page == KeyPage.Create && name.isEmpty()) {
                try {
                    name = withContext(Dispatchers.IO) { Lb.createSubAccount(label) }
                    names = (names + name).sorted()
                } catch (e: LbError) {
                    if (e.kind != LbError.LbEC.UsernameTaken) throw e
                    unavailable.add("$parent+$label")
                    label = suggestedLabel(parent, label, unavailable + names)
                    error = getString(R.string.key_taken, "$parent+$label")
                    return@runAction
                }
            }
            val remaining = selected.toList()
            for (id in remaining) {
                try {
                    withContext(Dispatchers.IO) { Lb.shareFile(id, name, write) }
                } catch (e: LbError) {
                    if (e.kind != LbError.LbEC.ShareAlreadyExists) {
                        error = getString(R.string.key_partial, name, targets.find { it.file.id == id }?.path ?: id, e.msg)
                        break
                    }
                }
                selected = selected - id
            }
            if (selected.isEmpty()) page = if (page == KeyPage.Create) KeyPage.Created else KeyPage.Details
            if (selected.size < remaining.size) syncChanges()
        }

    fun change(
        id: String,
        mode: File.ShareMode?,
    ) = runAction {
        withContext(Dispatchers.IO) {
            if (mode == null) Lb.unshareFile(id, name) else Lb.shareFile(id, name, mode == File.ShareMode.Write)
        }
        syncChanges()
    }

    fun retrySync() = runAction { syncChanges() }

    private suspend fun syncChanges() {
        try {
            withContext(Dispatchers.IO) { Lb.sync() }
            pendingSync = null
        } catch (e: LbError) {
            pendingSync = getString(R.string.key_pending, e.msg)
        }
        refresh()
    }
}
