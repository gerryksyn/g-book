package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/**
 * Safety net for upgrading a library that was imported before the EPUB semantics were added.
 * The text is allowed to change, but a saved position, a chapter bound or an illustration anchor
 * must keep pointing at the words the reader was looking at.
 */
class EpubLayoutMigrationTest {

    private fun tempDir(): File =
        Files.createTempDirectory("gbook-layout-test").toFile().also { it.deleteOnExit() }

    @Test
    fun `an inserted scene break moves every later index exactly once`() {
        val oldText = "Intro.\n\nOld note.\n\nTail."
        val fresh = EpubText.annotated(
            "<html><body><p>Intro.</p><hr/><p>Old note.</p><p>Tail.</p></body></html>"
        )

        val rewrite = EpubLayoutMigration.rewrite(oldText, fresh)

        assertTrue(rewrite.changed)
        assertEquals(
            "Intro.\n\n${EpubText.SCENE_BREAK_TEXT}\n\nOld note.\n\nTail.",
            rewrite.text
        )
        assertEquals(3, rewrite.paragraphs)
        assertEquals(0, rewrite.index(0))
        assertEquals(2, rewrite.index(1))
        assertEquals(3, rewrite.index(2))
    }

    @Test
    fun `a removed footnote aside points its saved index at the next prose paragraph`() {
        val oldText = "Country note.\n\nAfter the note."
        val fresh = EpubText.annotated(
            "<html><body><p>After the note.</p>" +
                "<aside epub:type=\"footnote\">Country note.</aside></body></html>"
        )

        val rewrite = EpubLayoutMigration.rewrite(oldText, fresh)

        assertEquals("After the note.", rewrite.text)
        assertEquals(0, rewrite.index(0))
        assertEquals(0, rewrite.index(1))
    }

    @Test
    fun `a book with nothing to repair stays byte for byte identical`() {
        val oldText = "One.\n\nTwo."
        val fresh = EpubText.annotated("<html><body><p>One.</p><p>Two.</p></body></html>")

        val rewrite = EpubLayoutMigration.rewrite(oldText, fresh)

        assertFalse(rewrite.changed)
        assertEquals(oldText, rewrite.text)
        assertEquals(0, rewrite.index(0))
        assertEquals(1, rewrite.index(1))
    }

    @Test
    fun `semantic roles and list markers survive a full zip backup and restore`() {
        val source = tempDir()
        val target = tempDir()
        val epub = File(source, "layout.epub").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val text = File(source, "layout.txt").apply { writeText("One.\n\n${EpubText.SCENE_BREAK_TEXT}\n\nThree.") }
        val cover = File(source, "layout.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val semantics = BookSemantics(
            styles = listOf(
                ParagraphStyle.BODY, ParagraphStyle.SCENE_BREAK,
                ParagraphStyle.LIST_ITEM, ParagraphStyle.LIST_ITEM
            ),
            spans = listOf(
                listOf(InlineSpan(0, 3, InlineEmphasis.ITALIC)),
                emptyList(),
                emptyList(),
                listOf(InlineSpan(1, 5, InlineEmphasis.BOLD))
            ),
            markers = listOf("", "", "•", "12.")
        )
        val book = Book(
            id = "layout",
            title = "Layout",
            author = "A. Writer",
            format = "EPUB",
            textPath = text.absolutePath,
            coverPath = cover.absolutePath,
            currentParagraph = 2,
            currentSentence = 4,
            chapters = listOf(Chapter("Opening", 0, 3, navigationId = "ch1")),
            paragraphCount = 4
        ).withSemantics(semantics)

        val image = File(source, "layout-image.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }
        val bookWithImage = book.copy(
            images = listOf(BookImage(image.absolutePath, paragraphIndex = 2, width = 10, height = 20))
        )
        val files = archivedFilesFor(listOf(bookWithImage)) { epub.absolutePath }
        assertTrue(files.any { it.path.endsWith(image.name) })

        val archive = ByteArrayOutputStream()
        writeBackup(
            archive,
            BackupManifest(books = listOf(bookWithImage), files = files),
            openSource = { File(it).inputStream() }
        )
        val state = object : LibraryState {
            private var stored: List<Book> = emptyList()
            override fun books(): List<Book> = stored
            override fun replaceBooks(books: List<Book>) { stored = books }
        }
        val summary = restoreLibraryFrom(ByteArrayInputStream(archive.toByteArray()), target, state)

        assertEquals(1, summary.books)
        val restored = state.books().single()
        assertEquals(semantics, restored.semantics())
        assertEquals(book.currentParagraph, restored.currentParagraph)
        assertEquals(book.currentSentence, restored.currentSentence)
        assertEquals(book.chapters, restored.chapters)
        assertEquals(2, restored.images.single().paragraphIndex)
        assertTrue(File(restored.textPath).readText().contains(EpubText.SCENE_BREAK_TEXT))
    }
}
