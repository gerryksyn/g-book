package id.gerry.gbook

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * End-to-end backup coverage for v1.3.0.
 *
 * The older tests proved that a basic archive could be read. These prove the harder claims: new
 * backups carry portable paths, every asset a book points at travels with it, all semantic roles
 * and inline spans survive byte-for-byte, old archives with absolute paths still reopen, and a
 * corrupt archive cannot damage the library already on the device.
 */
class BackupHardeningTest {

    private class InMemoryLibrary(initial: List<Book> = emptyList()) : LibraryState {
        private var stored = initial
        override fun books(): List<Book> = stored
        override fun replaceBooks(books: List<Book>) { stored = books }
        fun snapshot(): List<Book> = stored
    }

    private fun tempDir(): File =
        java.nio.file.Files.createTempDirectory("gbook-backup-hardening").toFile().also {
            it.deleteOnExit()
        }

    private fun assertSameBytes(source: File, restored: File) {
        assertTrue("$restored does not match $source", source.readBytes().contentEquals(restored.readBytes()))
    }

    private fun semanticsFixture(): BookSemantics = BookSemantics(
        styles = listOf(
            ParagraphStyle.BODY,
            ParagraphStyle.HEADING,
            ParagraphStyle.BLOCKQUOTE,
            ParagraphStyle.SCENE_BREAK,
            ParagraphStyle.LIST_ITEM,
            ParagraphStyle.CAPTION
        ),
        spans = listOf(
            listOf(InlineSpan(0, 4, InlineEmphasis.ITALIC)),
            emptyList(),
            listOf(InlineSpan(0, 5, InlineEmphasis.BOLD)),
            emptyList(),
            emptyList(),
            listOf(InlineSpan(3, 8, InlineEmphasis.BOLD))
        ),
        markers = listOf("", "", "", "", "1.", "")
    )

    private fun fixture(source: File): Pair<Book, Map<String, ArchivedSetting>> {
        // A dotted id gives the EPUB an unusual filename while still following the app's rule
        // that an imported EPUB is stored as <id>.epub.
        val epub = File(source, "volume.three.collection.epub")
            .apply { writeBytes(ByteArray(1024) { (it * 3).toByte() }) }
        val text = File(source, "chapter-text.txt").apply {
            writeText(
                listOf(
                    "Body text.",
                    "A heading",
                    "Quoted line.",
                    "• • •",
                    "List item",
                    "9. Plate."
                ).joinToString("\n\n")
            )
        }
        val cover = File(source, "cover.front-end.jpeg").apply { writeBytes(byteArrayOf(9, 8, 7, 6)) }
        val firstPlate = File(source, "plate.09_final-v2.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val secondPlate = File(source, "fig12A-scan.jpg").apply { writeBytes(byteArrayOf(6, 7, 8, 9)) }
        val semantics = semanticsFixture()
        val book = Book(
            id = "volume.three.collection",
            title = "Cross Device Reader",
            author = "A. Writer",
            format = "EPUB",
            textPath = text.absolutePath,
            coverPath = cover.absolutePath,
            currentParagraph = 5,
            currentSentence = 2,
            paragraphScrollOffset = 444,
            paragraphCount = 6,
            finished = false,
            listeningMs = 98_765L,
            lastReadAt = 1_800_000_000_000L,
            chapters = listOf(
                Chapter("Part One", 0, 2, depth = 0, navigationId = "part1"),
                Chapter("Plates", 3, 5, depth = 1, navigationId = "plates")
            ),
            currentChapterId = "plates",
            category = BookCategory.WantToRead,
            images = listOf(
                BookImage(
                    firstPlate.absolutePath,
                    paragraphIndex = 5,
                    placement = ImagePlacement.Before,
                    width = 320,
                    height = 480,
                    alt = "Portrait of the author"
                ),
                BookImage(
                    secondPlate.absolutePath,
                    paragraphIndex = 5,
                    placement = ImagePlacement.After,
                    width = 800,
                    height = 600,
                    alt = "Second plate"
                )
            ),
            review = "A review with punctuation: yes!",
            savedQuote = "The quoted line.",
            rating = 4.5f,
            paragraphStyles = semantics.encodedStyles(),
            inlineSpans = semantics.encodedSpans(),
            listMarkers = semantics.encodedMarkers()
        )
        assertTrue("fixture EPUB was not created", epub.isFile)
        val settings = mapOf(
            "reader_text_size" to ArchivedSetting(ArchivedSetting.FLOAT, "26.5"),
            "reader_serif" to ArchivedSetting(ArchivedSetting.BOOLEAN, "true"),
            "tts_voice" to ArchivedSetting(ArchivedSetting.STRING, "en-GB-language"),
            "session_count" to ArchivedSetting(ArchivedSetting.INT, "4"),
            "listen_2026-12-10" to ArchivedSetting(ArchivedSetting.LONG, "90000"),
            "reading_days" to ArchivedSetting(ArchivedSetting.STRING_SET, "[\"2026-12-10\"]")
        )
        return book to settings
    }

    private fun archive(
        books: List<Book>,
        files: List<ArchivedFile>,
        settings: Map<String, ArchivedSetting> = emptyMap(),
        sessions: Int = 0
    ): ByteArray {
        val output = ByteArrayOutputStream()
        writeBackup(
            output = output,
            manifest = BackupManifest(books = books, settings = settings, files = files, sessions = sessions),
            openSource = { File(it).inputStream().buffered() }
        )
        return output.toByteArray()
    }

    @Test
    fun aCleanSlateRestoreCarriesPortablePathsEveryAssetAndAllSemantics() {
        val source = tempDir()
        val target = tempDir()
        val (original, settings) = fixture(source)
        val files = archivedFilesFor(listOf(original)) { epubPathIn(source, it.id) }

        val archivedNames = files.map { it.path.substringAfterLast('/') }.toSet()
        listOf(
            "volume.three.collection.epub", "chapter-text.txt", "cover.front-end.jpeg",
            "plate.09_final-v2.png", "fig12A-scan.jpg"
        ).forEach { name ->
            assertTrue("$name was left out of the backup", name in archivedNames)
        }

        val portable = portableBooksForBackup(listOf(original)).single()
        assertEquals("chapter-text.txt", portable.textPath)
        assertEquals("cover.front-end.jpeg", portable.coverPath)
        assertEquals(listOf("plate.09_final-v2.png", "fig12A-scan.jpg"), portable.images.map { it.path })
        assertFalse("new backup stored an absolute path", portable.textPath.startsWith("/"))

        val state = InMemoryLibrary()
        val summary = restoreLibraryFrom(
            ByteArrayInputStream(archive(listOf(portable), files, settings, sessions = 4)),
            target,
            state
        )
        assertEquals(1, summary.books)
        assertEquals(5, summary.files)
        assertEquals(0, summary.duplicates)
        assertEquals(settings, summary.settings)
        assertEquals(4, summary.sessions)

        files.forEach { file ->
            assertSameBytes(File(source, File(file.source).name), File(target, File(file.path).name))
        }

        val restored = state.snapshot().single()
        assertEquals(original.id, restored.id)
        assertEquals(original.title, restored.title)
        assertEquals(original.author, restored.author)
        assertEquals(original.format, restored.format)
        assertEquals(original.currentParagraph, restored.currentParagraph)
        assertEquals(original.currentSentence, restored.currentSentence)
        assertEquals(original.paragraphScrollOffset, restored.paragraphScrollOffset)
        assertEquals(original.paragraphCount, restored.paragraphCount)
        assertEquals(original.finished, restored.finished)
        assertEquals(original.listeningMs, restored.listeningMs)
        assertEquals(original.lastReadAt, restored.lastReadAt)
        assertEquals(original.chapters, restored.chapters)
        assertEquals(original.currentChapterId, restored.currentChapterId)
        assertEquals(original.category, restored.category)
        assertEquals(original.review, restored.review)
        assertEquals(original.savedQuote, restored.savedQuote)
        assertEquals(original.rating, restored.rating)

        assertEquals(semanticsFixture(), restored.semantics())
        val semantics = restored.semantics()
        assertEquals(ParagraphStyle.HEADING, semantics.styleAt(1))
        assertEquals(ParagraphStyle.BLOCKQUOTE, semantics.styleAt(2))
        assertEquals(ParagraphStyle.SCENE_BREAK, semantics.styleAt(3))
        assertEquals(ParagraphStyle.LIST_ITEM, semantics.styleAt(4))
        assertEquals(ParagraphStyle.CAPTION, semantics.styleAt(5))
        assertEquals("1.", semantics.markerAt(4))
        assertEquals(InlineSpan(0, 4, InlineEmphasis.ITALIC), semantics.spansAt(0).single())
        assertEquals(InlineSpan(3, 8, InlineEmphasis.BOLD), semantics.spansAt(5).single())

        assertEquals(2, restored.images.size)
        assertEquals(original.images.map { it.paragraphIndex }, restored.images.map { it.paragraphIndex })
        assertEquals(original.images.map { it.placement }, restored.images.map { it.placement })
        assertEquals(original.images.map { it.width to it.height }, restored.images.map { it.width to it.height })
        assertEquals(original.images.map { it.alt }, restored.images.map { it.alt })

        listOf(restored.textPath, restored.coverPath, restored.images.first().path, restored.images.last().path)
            .filterNotNull()
            .forEach { path ->
                assertTrue("$path was not rebased onto the target", path.startsWith(target.absolutePath))
                assertFalse("$path still points at the source", path.startsWith(source.absolutePath))
            }
        assertTrue(File(restored.textPath).isFile)
        assertTrue(File(epubPathIn(target, restored.id)).isFile)
        assertTrue(restored.images.all { File(it.path).isFile })
        assertSameBytes(File(source, "plate.09_final-v2.png"), File(restored.images.first().path))
    }

    @Test
    fun anOlderBackupWithAbsolutePathsAndNoSemanticFieldsStillRestores() {
        val source = tempDir()
        val target = tempDir()
        val (full, _) = fixture(source)
        val legacyRecord = Gson().toJsonTree(full).asJsonObject.apply {
            remove("paragraphStyles")
            remove("inlineSpans")
            remove("listMarkers")
            remove("rating")
        }
        val legacy = Gson().fromJson(legacyRecord, Book::class.java)
        val files = archivedFilesFor(listOf(legacy)) { epubPathIn(source, it.id) }
        assertTrue("legacy record did not keep its absolute path", legacy.textPath.startsWith(source.absolutePath))

        val state = InMemoryLibrary()
        val summary = restoreLibraryFrom(
            ByteArrayInputStream(archive(listOf(legacy), files)),
            target,
            state
        )
        assertEquals(1, summary.books)
        val restored = state.snapshot().single()
        assertEquals(File(target, "chapter-text.txt").absolutePath, restored.textPath)
        assertEquals(File(target, "cover.front-end.jpeg").absolutePath, restored.coverPath)
        assertEquals(
            listOf(File(target, "plate.09_final-v2.png").absolutePath, File(target, "fig12A-scan.jpg").absolutePath),
            restored.images.map { it.path }
        )
        assertTrue(File(restored.textPath).isFile)
        assertTrue(File(epubPathIn(target, restored.id)).isFile)
        assertEquals(BookSemantics(), restored.semantics())
        assertEquals(null, restored.rating)
    }

    @Test
    fun aCorruptArchiveLeavesTheExistingLibraryAndFilesUntouched() {
        val target = tempDir()
        val source = tempDir()
        val (incoming, _) = fixture(source)
        val files = archivedFilesFor(listOf(incoming)) { epubPathIn(source, it.id) }
        val portable = portableBooksForBackup(listOf(incoming)).single()

        // A structurally valid ZIP that stops after the first asset is still a truncated backup:
        // the manifest promises four more files that never arrived.
        val incomplete = ByteArrayOutputStream()
        ZipOutputStream(incomplete).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            zip.write(Gson().toJson(BackupManifest(books = listOf(portable), files = files)).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(files.first().path))
            zip.write(File(files.first().source).readBytes())
            zip.closeEntry()
        }

        val oldText = File(target, "chapter-text.txt").apply { writeText("KEEP THIS TEXT") }
        val oldBook = incoming.copy(id = "installed", title = "Already installed", textPath = oldText.absolutePath)
        val state = InMemoryLibrary(listOf(oldBook))
        val before = state.snapshot()

        listOf(
            incomplete.toByteArray(),
            "definitely not a zip archive".toByteArray(Charsets.UTF_8)
        ).forEachIndexed { index, broken ->
            val result = runCatching {
                restoreLibraryFrom(ByteArrayInputStream(broken), target, state)
            }
            assertTrue("broken archive $index was accepted", result.isFailure)
            assertEquals(before, state.snapshot())
            assertEquals("KEEP THIS TEXT", oldText.readText())
        }
    }

    @Test
    fun aTruncatedFileEntryIsRejectedBeforeAnyFileIsInstalled() {
        val source = tempDir()
        val target = tempDir()
        val (book, _) = fixture(source)
        val files = archivedFilesFor(listOf(book)) { epubPathIn(source, it.id) }
        val payload = ByteArrayOutputStream()
        ZipOutputStream(payload).use { zip ->
            files.forEach { file ->
                zip.putNextEntry(ZipEntry(file.path))
                val bytes = File(file.source).readBytes()
                zip.write(bytes.copyOf(maxOf(1, bytes.size - 2)))
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            zip.write(
                Gson().toJson(
                    BackupManifest(books = listOf(book), files = files)
                ).toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val state = InMemoryLibrary()
        val result = runCatching {
            restoreLibraryFrom(ByteArrayInputStream(payload.toByteArray()), target, state)
        }
        assertTrue("a short file entry was accepted", result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("truncated", ignoreCase = true) == true)
        assertTrue(state.snapshot().isEmpty())
        assertEquals(emptyList<File>(), target.listFiles()?.toList().orEmpty())
    }

    @Test
    fun unsafeAndUnexpectedEntriesCannotEscapeTheBooksDirectory() {
        val source = tempDir()
        val target = tempDir()
        val (book, _) = fixture(source)
        val existing = File(target, "chapter-text.txt").apply { writeText("UNCHANGED") }
        val state = InMemoryLibrary()
        val before = state.snapshot()

        val escaping = ByteArrayOutputStream()
        ZipOutputStream(escaping).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            zip.write(
                Gson().toJson(
                    BackupManifest(
                        books = listOf(book),
                        files = listOf(ArchivedFile("files/../../escape.txt", "", 3L))
                    )
                ).toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("files/../../escape.txt"))
            zip.write("bad".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val slip = runCatching {
            restoreLibraryFrom(ByteArrayInputStream(escaping.toByteArray()), target, state)
        }
        assertTrue("a zip-slip entry was accepted", slip.isFailure)
        assertTrue(slip.exceptionOrNull()?.message?.contains("unsafe file name", ignoreCase = true) == true)
        assertFalse(File(target.parentFile, "escape.txt").exists())

        val declared = archivedFilesFor(listOf(book)) { epubPathIn(source, it.id) }.first()
        val extra = ByteArrayOutputStream()
        ZipOutputStream(extra).use { zip ->
            zip.putNextEntry(ZipEntry(declared.path))
            zip.write(File(declared.source).readBytes())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("files/unexpected.txt"))
            zip.write("not in the manifest".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            zip.write(
                Gson().toJson(BackupManifest(books = listOf(book), files = listOf(declared)))
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }
        val unexpected = runCatching {
            restoreLibraryFrom(ByteArrayInputStream(extra.toByteArray()), target, state)
        }
        assertTrue("an undeclared entry was accepted", unexpected.isFailure)
        assertTrue(unexpected.exceptionOrNull()?.message?.contains("unexpected", ignoreCase = true) == true)
        assertEquals(before, state.snapshot())
        assertEquals("UNCHANGED", existing.readText())
        assertFalse(File(target, "unexpected.txt").exists())
    }
}