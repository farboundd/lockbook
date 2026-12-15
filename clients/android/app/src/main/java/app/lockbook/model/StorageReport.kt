package app.lockbook.model

import app.lockbook.R
import net.lockbook.File
import net.lockbook.UsageEntry
import kotlin.math.abs

internal enum class StorageKind(
    val label: Int,
    val icon: Int,
) {
    Notes(R.string.storage_notes, R.drawable.ic_outline_edit_24),
    Drawings(R.string.storage_drawings, R.drawable.ic_outline_draw_24),
    Images(R.string.storage_images, R.drawable.ic_outline_image_24),
    Pdf(R.string.storage_pdf, R.drawable.ic_outline_picture_as_pdf_24),
    Text(R.string.storage_text, R.drawable.ic_md_code_24),
    Other(R.string.storage_other, R.drawable.ic_outline_insert_drive_file_24),
    Folders(R.string.storage_links, R.drawable.ic_baseline_folder_24),
}

private val images = "avif bmp dds exr ff gif hdr ico jpeg jpg png pnm qoi tga tiff webp cr2 heic heif".split(' ').toSet()
private val textFiles =
    "txt c h cpp hpp cs css go html java js json jsx kt lua py rb rs sh sql swift toml ts tsx xml yaml yml zig csv log".split(' ').toSet()

private fun kind(file: File?): StorageKind {
    if (file?.type != File.FileType.Document) return StorageKind.Folders
    return when (file.name.substringAfterLast('.').lowercase()) {
        "md" -> StorageKind.Notes
        "draw", "svg" -> StorageKind.Drawings
        "pdf" -> StorageKind.Pdf
        in images -> StorageKind.Images
        in textFiles -> StorageKind.Text
        else -> StorageKind.Other
    }
}

internal data class StorageSize(
    val synced: Long = 0,
    val local: Long = 0,
    val count: Int = 0,
) {
    val delta get() = local - synced

    operator fun plus(other: StorageSize) = StorageSize(synced + other.synced, local + other.local, count + other.count)
}

internal data class StorageRow(
    val file: File?,
    val kind: StorageKind,
    val size: StorageSize,
)

internal class StorageReport(
    val root: String,
    files: List<File>,
    entries: Array<UsageEntry>,
) {
    private val index = files.associateBy { it.id }
    private val totals = mutableMapOf<String, StorageSize>()
    private val byParent = files.filterNot { it.isRoot }.groupBy { it.parent }
    val types: List<StorageRow>
    val largest: List<StorageRow>
    val changes: List<StorageRow>

    init {
        val groups = mutableMapOf<StorageKind, StorageSize>()
        val changed = mutableListOf<StorageRow>()
        var deleted = StorageSize()
        for (entry in entries) {
            val size = StorageSize(entry.synced, entry.local, 1)
            val file = index[entry.id]
            val kind = kind(file)
            if (file == null && entry.local == 0L) {
                deleted += size
            } else {
                groups[kind] = (groups[kind] ?: StorageSize()) + size
                if (file != null && size.delta != 0L) changed.add(StorageRow(file, kind, size))
            }
            // Only roll up billed entries. Shared documents owned by others may also be in the tree.
            var at = file
            val visited = mutableSetOf<String>()
            while (at != null && at.id != root && visited.add(at.id)) {
                totals[at.id] = (totals[at.id] ?: StorageSize()) + size
                at = index[at.parent]
            }
            totals[root] = (totals[root] ?: StorageSize()) + size
        }
        if (deleted.count > 0) changed.add(StorageRow(null, StorageKind.Other, deleted))
        changes = changed.sortedByDescending { abs(it.size.delta) }
        types = groups.map { StorageRow(null, it.key, it.value) }.filter { it.size.local > 0 }.sortedByDescending { it.size.local }
        largest =
            files
                .asSequence()
                .filter { it.type != File.FileType.Folder }
                .mapNotNull { row(it.id) }
                .filter { it.size.local > 0 }
                .sortedByDescending { it.size.local }
                .take(12)
                .toList()
    }

    fun row(id: String): StorageRow? {
        val file = index[id] ?: return null
        return StorageRow(file, kind(file), totals[id] ?: return null)
    }

    fun children(id: String) =
        byParent[id]
            .orEmpty()
            .mapNotNull { row(it.id) }
            .filter { it.size.local > 0 || it.size.synced > 0 }
            .sortedWith(compareByDescending<StorageRow> { it.size.local }.thenBy { it.file?.name })

    fun path(id: String): String {
        val visited = mutableSetOf<String>()
        return generateSequence(index[id]) { index[it.parent] }
            .takeWhile { !it.isRoot && visited.add(it.id) }
            .toList()
            .asReversed()
            .joinToString("/", "/") { it.name }
    }
}
