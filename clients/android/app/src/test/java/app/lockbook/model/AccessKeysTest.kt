package app.lockbook.model

import net.lockbook.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccessKeysTest {
    @Test
    fun suggestionsRespectTheFullUsernameLimitAndSkipUsedNames() {
        assertEquals("my-blog", suggestedLabel("adam", "My Blog!", emptySet()))
        assertEquals("app", suggestedLabel("adam", "🎨", emptySet()))
        val parent = "a".repeat(28)
        assertEquals("bl3", suggestedLabel(parent, "blog", setOf("$parent+blo", "$parent+bl2")))
        assertEquals("", suggestedLabel("a".repeat(31), "blog", emptySet()))
    }

    @Test
    fun directAndInheritedAccessAreSeparateAndPathsExcludeTheRoot() {
        val root = file("root", "root")
        val folder = file("blog", "root", File.ShareMode.Write)
        val nested = file("drafts", "blog", File.ShareMode.Read)
        val document = file("post.md", "drafts", File.ShareMode.Read)
        val targets = shareTargets(listOf(document, root, folder, nested))
        assertEquals(listOf("/blog", "/blog/drafts", "/blog/drafts/post.md"), targets.map { it.path })
        assertNull(targets.first().inherited("adam+bot"))
        assertNull(targets.last().direct("someone"))
        assertEquals(File.ShareMode.Read, targets.last().direct("adam+bot")?.mode)
        assertEquals("blog" to File.ShareMode.Write, targets.last().inherited("adam+bot"))
    }

    private fun file(
        name: String,
        parent: String,
        mode: File.ShareMode? = null,
    ) = File().apply {
        this.name = name
        this.id = name
        this.parent = parent
        shares =
            if (mode == null) {
                emptyArray()
            } else {
                arrayOf(
                    File.Share().apply {
                        sharedBy = "adam"
                        sharedWith = "adam+bot"
                        this.mode = mode
                    },
                )
            }
    }
}
