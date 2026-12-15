package app.lockbook.model

import net.lockbook.File
import org.junit.Assert.assertEquals
import org.junit.Test

class FilePickerTest {
    private fun file(
        id: String,
        parent: String,
        folder: Boolean = true,
    ) = File().apply {
        this.id = id
        this.name = id
        this.parent = parent
        type = if (folder) File.FileType.Folder else File.FileType.Document
        shares = emptyArray()
    }

    private val home = file("home", "home")
    private val notes = file("notes", "home")
    private val archive = file("archive", "notes")
    private val post = file("post.md", "archive", false)
    private val photo = file("A.jpg", "home", false)
    private val targets = shareTargets(listOf(home, notes, archive, post, photo))

    @Test
    fun creationKeepsHomeAndOnlyExpandsSelectedBranches() {
        val folders =
            listOf(
                FolderChoice(home, "/", 0, true),
                FolderChoice(notes, "/notes", 1, true),
                FolderChoice(archive, "/notes/archive", 2, false),
            )
        assertEquals(listOf(home), visiblePickerEntries(folders, emptySet(), "").map { it.file })
        assertEquals(listOf(home, notes), visiblePickerEntries(folders, setOf(home.id), "").map { it.file })
        assertEquals(listOf(archive), visiblePickerEntries(folders, emptySet(), "ARCHIVE").map { it.file })
    }

    @Test
    fun keyPickerStartsBelowHomeAndSearchesCollapsedFilesByNameOrPath() {
        val entries = accessPickerEntries(targets, "adam+work")
        val top = visiblePickerEntries(entries, emptySet(), "")
        assertEquals(listOf(notes, photo), top.map { it.file })
        assertEquals(listOf(0, 0), top.map { it.depth })
        val open = visiblePickerEntries(entries, setOf(notes.id, archive.id), "")
        assertEquals(listOf(notes, archive, post, photo), open.map { it.file })
        assertEquals(listOf(0, 1, 2, 0), open.map { it.depth })
        assertEquals(listOf(post), visiblePickerEntries(entries, emptySet(), "POST").map { it.file })
        assertEquals(listOf(archive, post), visiblePickerEntries(entries, emptySet(), "archive").map { it.file })
    }

    @Test
    fun alreadySharedFolderIsExcludedWithoutHidingItsChildren() {
        notes.shares = arrayOf(File.Share().apply { sharedWith = "adam+work" })
        val entries = accessPickerEntries(targets, "adam+work")
        assertEquals(listOf(archive, photo), visiblePickerEntries(entries, emptySet(), "").map { it.file })
    }
}
