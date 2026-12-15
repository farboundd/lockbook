package app.lockbook.model

import net.lockbook.File

internal fun accessPickerEntries(
    targets: List<ShareTarget>,
    username: String,
): List<FolderChoice> {
    val available = targets.filter { it.direct(username) == null }
    val parents = available.mapTo(mutableSetOf()) { it.file.parent }
    return available.map {
        FolderChoice(it.file, it.path, it.ancestors.size, it.file.id in parents)
    }
}

/** Create includes Home. The access picker starts with its shareable children instead. */
internal fun visiblePickerEntries(
    entries: List<FolderChoice>,
    expanded: Set<String>,
    query: String,
): List<FolderChoice> {
    val search = query.trim()
    if (search.isNotEmpty()) {
        return entries.filter { it.file.name.contains(search, true) || it.path.contains(search, true) }
    }
    val ids = entries.mapTo(hashSetOf()) { it.file.id }
    val children = entries.groupBy { if (it.file.isRoot || it.file.parent !in ids) null else it.file.parent }
    val order = compareBy<FolderChoice>({ it.file.type != File.FileType.Folder }, { it.file.name.lowercase() })
    val visible = mutableListOf<FolderChoice>()

    fun appendChildren(
        parentId: String?,
        depth: Int,
    ) {
        for (entry in children[parentId].orEmpty().sortedWith(order)) {
            val open = entry.file.id in expanded
            visible.add(entry.copy(isExpanded = open, depth = depth))
            if (open && entry.hasChildren) appendChildren(entry.file.id, depth + 1)
        }
    }
    appendChildren(null, 0)
    return visible
}
