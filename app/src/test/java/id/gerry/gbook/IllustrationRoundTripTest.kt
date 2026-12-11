package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/**
 * The migration and persistence side of illustration captions.
 *
 * A caption fix changes the paragraph list, so a saved position, a chapter bound and an image
 * anchor all have to travel through the same [RemappedText] map. The backup test then proves the
 * new role and every extracted plate survive a full .zip restore onto a different directory.
 */
class IllustrationRoundTripTest {

    private fun tempDir(): File =
        Files.createTempDirectory("gbook-illustration-test").toFile().also { it.deleteOnExit() }

    @Test
    fun mergingAFigureNumberRemapsProgressChaptersAndAnchorsThroughOneSharedMap() {
        val oldText = "Chapter\n\n9.\n\nPoster dramatizing the play.\n\nAfter."
        val fresh = EpubText.annotated(
            """
            <html><body>
              <h2>Chapter</h2>
              <figure><img src="fig09.jpg"/>
                <figcaption><span class="fignum">9.</span><span>Poster <em>dramatizing</em> the play.</span></figcaption>
              </figure>
              <p>After.</p>
            </body></html>
            """.trimIndent()
        )
        val rewrite = EpubLayoutMigration.rewrite(oldText, fresh)

        assertTrue(rewrite.changed)
        assertEquals("Chapter\n\n9. Poster dramatizing the play.\n\nAfter.", rewrite.text)
        assertEquals(4, rewrite.paragraphs)
        // Both old paragraphs that became the caption now point at the same new paragraph.
        assertEquals(0, rewrite.index(0))
        assertEquals(1, rewrite.index(1))
        assertEquals(1, rewrite.index(2))
        assertEquals(2, rewrite.index(3))

        // The same mapping is what the store applies to every saved index in one book.
        val oldBook = Book(
            id = "fig",
            title = "Figures",
            author = "A. Writer",
            format = "EPUB",
            textPath = "fig.txt",
            coverPath = null,
            currentParagraph = 2,
            currentSentence = 4,
            paragraphCount = 4,
            chapters = listOf(Chapter("Chapter", 0, 3, navigationId = "ch1")),
            images = listOf(BookImage("fig-img-0.jpg", paragraphIndex = 2, width = 80, height = 60))
        )
        val position = rewrite.index(oldBook.currentParagraph)
        val chapters = oldBook.chapters.map { chapter ->
            chapter.copy(
                startParagraph = rewrite.index(chapter.startParagraph),
                endParagraph = rewrite.index(chapter.endParagraph)
            )
        }
        val images = oldBook.images.map { image ->
            image.copy(paragraphIndex = rewrite.index(image.paragraphIndex))
        }
        val semantics = fresh.semanticsMatching(rewrite.text)

        assertEquals(1, position)
        assertEquals(0, chapters.single().startParagraph)
        assertEquals(2, chapters.single().endParagraph)
        assertEquals(1, images.single().paragraphIndex)
        assertEquals(ParagraphStyle.CAPTION, semantics.styleAt(1))
        assertEquals(InlineEmphasis.ITALIC, semantics.spansAt(1).single().emphasis)
        val captionParagraph = splitParagraphs(rewrite.text)[1]
        val captionSpan = semantics.spansAt(1).single()
        assertEquals(
            "dramatizing",
            captionParagraph.substring(captionSpan.start, captionSpan.endExclusive)
        )
    }

    @Test
    fun aFullBackupRoundTripPreservesCaptionRolesAndExtractedPlates() {
        val source = tempDir()
        val target = tempDir()
        val epub = File(source, "plates.epub").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val text = File(source, "plates.txt").apply { writeText("Body.\n\n9. Poster dramatizing the play.") }
        val cover = File(source, "plates-cover.jpg").apply { writeBytes(byteArrayOf(5, 6, 7)) }
        val opaquePlate = File(source, "plates-capimg-0.jpg").apply { writeBytes(byteArrayOf(8, 9, 10)) }
        val alphaPlate = File(source, "plates-capimg-1.png").apply { writeBytes(byteArrayOf(11, 12, 13, 14)) }

        val semantics = BookSemantics(
            styles = listOf(ParagraphStyle.BODY, ParagraphStyle.CAPTION),
            spans = listOf(emptyList(), listOf(InlineSpan(13, 25, InlineEmphasis.ITALIC)))
        )
        val book = Book(
            id = "plates",
            title = "Plates",
            author = "A. Writer",
            format = "EPUB",
            textPath = text.absolutePath,
            coverPath = cover.absolutePath,
            currentParagraph = 1,
            paragraphCount = 2,
            chapters = listOf(Chapter("Chapter", 0, 1, navigationId = "ch1")),
            images = listOf(
                BookImage(opaquePlate.absolutePath, paragraphIndex = 1, width = 100, height = 70),
                BookImage(alphaPlate.absolutePath, paragraphIndex = 1, width = 90, height = 60)
            )
        ).withSemantics(semantics)
        val settings = mapOf(
            "illustration_caption_version" to ArchivedSetting(ArchivedSetting.INT, "1"),
            "reader_text_size" to ArchivedSetting(ArchivedSetting.FLOAT, "23.0")
        )
        val files = archivedFilesFor(listOf(book)) { epub.absolutePath }
        assertEquals(5, files.size)
        assertTrue(files.any { it.path.endsWith(alphaPlate.name) })

        val archive = ByteArrayOutputStream()
        writeBackup(
            archive,
            BackupManifest(books = listOf(book), settings = settings, files = files),
            openSource = { File(it).inputStream().buffered() }
        )
        val read = readBackup(
            input = ByteArrayInputStream(archive.toByteArray()),
            onFile = { file, stream ->
                File(target, file.path.substringAfterLast('/')).outputStream().buffered().use {
                    stream.copyTo(it, bufferSize = 64 * 1024)
                }
            }
        )
        val restored = restoredBooks(read.books, target).single()

        assertEquals(ParagraphStyle.CAPTION, restored.semantics().styleAt(1))
        assertEquals(semantics.spans, restored.semantics().spans)
        assertEquals(2, restored.images.size)
        assertEquals(File(target, opaquePlate.name).absolutePath, restored.images[0].path)
        assertEquals(File(target, alphaPlate.name).absolutePath, restored.images[1].path)
        assertTrue(restored.images[0].run { !hasTransparency })
        assertTrue(restored.images[1].hasTransparency)
        assertTrue(opaquePlate.readBytes().contentEquals(File(restored.images[0].path).readBytes()))
        assertTrue(alphaPlate.readBytes().contentEquals(File(restored.images[1].path).readBytes()))
        assertEquals(1, read.books.single().currentParagraph)
        assertEquals(
            ArchivedSetting(ArchivedSetting.INT, "1"),
            read.settings["illustration_caption_version"]
        )
    }
}
