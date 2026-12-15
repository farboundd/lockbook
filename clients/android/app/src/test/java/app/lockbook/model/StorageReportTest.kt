package app.lockbook.model

import net.lockbook.File
import net.lockbook.UsageEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageReportTest {
    private fun file(
        id: String,
        parent: String,
        type: File.FileType = File.FileType.Document,
    ) = File().apply {
        this.id = id
        this.name = id
        this.parent = parent
        this.type = type
        this.owner = "adam"
        this.shares = emptyArray()
    }

    private fun entry(
        id: String,
        synced: Long,
        local: Long = synced,
    ) = UsageEntry().apply {
        this.id = id
        this.synced = synced
        this.local = local
    }

    private val root = file("home", "home", File.FileType.Folder)

    @Test
    fun foldersIncludeTheirOwnMetadataAndOnlyBilledDescendants() {
        val files =
            listOf(
                root,
                file("a", "home", File.FileType.Folder),
                file("b", "a", File.FileType.Folder),
                file("readme.md", "b"),
                file("shared.md", "b"),
                file("photo.JPG", "home"),
            )
        val report =
            StorageReport(
                "home",
                files,
                arrayOf(
                    entry("home", 1000),
                    entry("a", 1000),
                    entry("b", 1000),
                    entry("readme.md", 2000, 3000),
                    entry("photo.JPG", 4000),
                ),
            )
        assertEquals(StorageSize(9000, 10000, 5), report.row("home")?.size)
        assertEquals(StorageSize(4000, 5000, 3), report.row("a")?.size)
        assertNull(report.row("shared.md"))
        assertEquals(listOf("a", "photo.JPG"), report.children("home").map { it.file?.name })
        assertEquals("/a/b", report.path("b"))
        assertEquals(
            3000L,
            report.types
                .single { it.kind == StorageKind.Folders }
                .size.local,
        )
        assertEquals(StorageKind.Images, report.largest.first().kind)
        assertEquals(
            1000L,
            report.changes
                .single()
                .size.delta,
        )
    }

    @Test
    fun unsyncedIncludesDeletionsAndMovedFilesWithoutInflatingLocalUsage() {
        val report =
            StorageReport(
                "home",
                listOf(root, file("moved", "home"), file("new", "home")),
                arrayOf(
                    entry("home", 1000),
                    entry("moved", 4000, 0),
                    entry("new", 0, 2000),
                    entry("gone", 5000, 0),
                    entry("gone2", 2000, 0),
                ),
            )
        assertEquals(listOf(-7000L, -4000L, 2000L), report.changes.map { it.size.delta })
        assertEquals(
            2,
            report.changes
                .first()
                .size.count,
        )
        assertEquals(3000L, report.row("home")?.size?.local)
        assertEquals(3000L, report.types.sumOf { it.size.local })
        assertEquals(
            "new",
            report.largest
                .single()
                .file
                ?.id,
        )
    }

    @Test
    fun largestListsTwelveDocumentsInDescendingOrder() {
        val files = (1..15).map { file("$it.pdf", "home") }
        val entries = files.mapIndexed { index, file -> entry(file.id, 1000L + index) }
        val report = StorageReport("home", files + root, entries.toTypedArray())
        assertEquals(12, report.largest.size)
        assertEquals(
            "15.pdf",
            report.largest
                .first()
                .file
                ?.name,
        )
        assertEquals(
            "4.pdf",
            report.largest
                .last()
                .file
                ?.name,
        )
    }

    @Test
    fun inheritedEditorCanShareButViewerCannot() {
        val dir = file("dir", "home", File.FileType.Folder)
        val doc = file("note.md", "dir")
        val index = listOf(root, dir, doc).associateBy { it.id }
        dir.shares =
            arrayOf(
                File.Share().apply {
                    mode = File.ShareMode.Read
                    sharedBy = "adam"
                    sharedWith = "guest"
                },
            )
        val target = shareTargets(index.values.toList()).first { it.file == doc }
        assertEquals(false, target.canShare("guest"))
        assertEquals(false, fileShareAccess(doc, index, "guest").canWrite)
        dir.shares.first().mode = File.ShareMode.Write
        assertEquals(true, target.canShare("guest"))
        assertEquals(true, fileShareAccess(doc, index, "guest").canWrite)
    }
}
