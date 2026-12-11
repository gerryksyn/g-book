package id.gerry.gbook

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Round-trip tests for the single-file backup format.
 *
 * The old progress CSV could not survive a new phone: it carried no EPUBs, no covers, no settings
 * and no stats. These tests build a small library on disk, write one archive, restore it into a
 * different directory and check that every part of the reader state comes back. They also cover
 * the two things that made the old restore dangerous: duplicate books and memory spikes.
 */
class BackupArchiveTest {

    /** Stand-in for the repository so the test can observe the library state after restore. */
    private class InMemoryLibrary(initial: List<Book> = emptyList()) : LibraryState {
        private var stored = initial
        override fun books(): List<Book> = stored
        override fun replaceBooks(books: List<Book>) { stored = books }
        fun snapshot(): List<Book> = stored
    }

    private fun tempDir(): File =
        java.nio.file.Files.createTempDirectory("gbook-backup-test").toFile().also {
            it.deleteOnExit()
        }

    private fun fixture(root: File): Pair<Book, Map<String, ArchivedSetting>> {
        val epub = File(root, "book1.epub").apply { writeBytes(ByteArray(4096) { it.toByte() }) }
        val text = File(root, "book1.txt").apply { writeText("Paragraph one.\n\nParagraph two.") }
        val cover = File(root, "book1-cover.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val image = File(root, "book1-img-0.jpg").apply { writeBytes(byteArrayOf(5, 6, 7)) }
        val chapters = listOf(
            Chapter("Opening", 0, 49, navigationId = "ch1"),
            Chapter("Later", 50, 99, navigationId = "ch2")
        )
        val book = Book(
            id = "book1",
            title = "The Reading Test",
            author = "A. Writer",
            format = "EPUB",
            textPath = text.absolutePath,
            coverPath = cover.absolutePath,
            currentParagraph = 72,
            currentSentence = 6,
            paragraphScrollOffset = 318,
            paragraphCount = 100,
            finished = true,
            listeningMs = 123_456L,
            lastReadAt = 1_700_000_000_000L,
            chapters = chapters,
            currentChapterId = "ch2",
            category = BookCategory.Finished,
            images = listOf(BookImage(image.absolutePath, paragraphIndex = 3, width = 40, height = 60)),
            review = "A quiet, generous book.",
            savedQuote = "The light kept arriving.",
            paragraphStyles = "B1Q2B1",
            inlineSpans = ";0-6-i;7-12-b"
        )
        val settings = mapOf(
            "reader_text_size" to ArchivedSetting(ArchivedSetting.FLOAT, "26.5"),
            "reader_line_spacing" to ArchivedSetting(ArchivedSetting.FLOAT, "1.75"),
            "reader_serif" to ArchivedSetting(ArchivedSetting.BOOLEAN, "true"),
            "tts_voice" to ArchivedSetting(ArchivedSetting.STRING, "en-GB-language"),
            "tts_rate" to ArchivedSetting(ArchivedSetting.FLOAT, "1.25"),
            "library_sort" to ArchivedSetting(ArchivedSetting.STRING, "atoz"),
            "library_view" to ArchivedSetting(ArchivedSetting.STRING, "list"),
            "reading_days" to ArchivedSetting(ArchivedSetting.STRING_SET, "[\"2026-12-09\",\"2026-12-10\"]"),
            "listen_2026-12-10" to ArchivedSetting(ArchivedSetting.LONG, "90000"),
            "session_count" to ArchivedSetting(ArchivedSetting.INT, "4")
        )
        return book to settings
    }

    @Test
    fun aFullArchiveRestoresBooksFilesProgressStatsAndEverySetting() {
        val sourceDir = tempDir()
        val targetDir = tempDir()
        val (book, settings) = fixture(sourceDir)
        val files = archivedFilesFor(listOf(book)) { File(sourceDir, "${it.id}.epub").absolutePath }

        // EPUB, text, cover and the inline plate all travel in the one archive.
        assertEquals(4, files.size)
        assertTrue(files.all { it.size > 0 })

        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Pair<Int, Int>>()
        writeBackup(
            output = output,
            manifest = BackupManifest(
                books = listOf(book),
                settings = settings,
                files = files,
                sessions = 4
            ),
            openSource = { File(it).inputStream().buffered() },
            onProgress = { done, total -> progress += done to total }
        )
        assertEquals(listOf(1, 2, 3, 4), progress.map { it.first })
        assertTrue(progress.all { it.second == 4 })

        val written = mutableListOf<String>()
        val manifest = readBackup(
            input = ByteArrayInputStream(output.toByteArray()),
            onFile = { file, stream ->
                val target = File(targetDir, file.path.substringAfterLast('/'))
                target.outputStream().buffered().use { stream.copyTo(it, bufferSize = 64 * 1024) }
                written += target.name
            }
        )

        assertEquals(4, written.size)
        assertEquals(4, manifest.sessions)
        assertEquals(settings, manifest.settings)
        assertEquals("gbook-full-backup", manifest.format)
        assertEquals(BACKUP_FORMAT_VERSION, manifest.version)

        File(sourceDir, "book1.epub").readBytes().let {
            assertTrue("EPUB did not survive the round trip", it.contentEquals(File(targetDir, "book1.epub").readBytes()))
        }
        File(sourceDir, "book1-img-0.jpg").readBytes().let {
            assertTrue(it.contentEquals(File(targetDir, "book1-img-0.jpg").readBytes()))
        }

        val restored = restoredBooks(manifest.books, targetDir).single()
        assertEquals(100, restored.progressPercent)
        assertEquals(72, restored.currentParagraph)
        assertEquals(6, restored.currentSentence)
        assertEquals(318, restored.paragraphScrollOffset)
        assertEquals(BookCategory.Finished, restored.category)
        assertTrue(restored.finished)
        assertEquals(123_456L, restored.listeningMs)
        assertEquals(1_700_000_000_000L, restored.lastReadAt)
        assertEquals("ch2", restored.currentChapterId)
        assertEquals("A quiet, generous book.", restored.review)
        assertEquals("The light kept arriving.", restored.savedQuote)
        assertEquals(File(targetDir, "book1.txt").absolutePath, restored.textPath)
        assertEquals(File(targetDir, "book1-cover.jpg").absolutePath, restored.coverPath)
        assertEquals(File(targetDir, "book1-img-0.jpg").absolutePath, restored.images.single().path)

        // Block quote styles and inline emphasis survive the archive exactly as stored, and decode
        // back into the same paragraph roles and character ranges.
        assertEquals("B1Q2B1", restored.paragraphStyles)
        assertEquals(";0-6-i;7-12-b", restored.inlineSpans)
        val semantics = restored.semantics()
        assertEquals(ParagraphStyle.BODY, semantics.styleAt(0))
        assertEquals(ParagraphStyle.BLOCKQUOTE, semantics.styleAt(1))
        assertEquals(ParagraphStyle.BLOCKQUOTE, semantics.styleAt(2))
        assertEquals(InlineEmphasis.ITALIC, semantics.spansAt(1).single().emphasis)
        assertEquals(InlineSpan(7, 12, InlineEmphasis.BOLD), semantics.spansAt(2).single())
    }

    @Test
    fun restoreReplacesABookByIdInsteadOfDuplicatingIt() {
        val dir = tempDir()
        val (book, _) = fixture(dir)
        val local = book.copy(title = "Old title", review = null)
        val incoming = restoredBooks(listOf(book, book.copy(title = "Second copy")), dir)

        // One id means one book, whichever copy arrives last.
        assertEquals(1, incoming.size)
        assertEquals("Second copy", incoming.single().title)

        val merged = linkedMapOf<String, Book>()
        (listOf(local) + incoming).forEach { merged[it.id] = it }
        assertEquals(1, merged.size)
        assertEquals("Second copy", merged.getValue("book1").title)
    }

    @Test
    fun aForeignOrIncompatibleFileIsRejected() {
        val foreign = ByteArrayOutputStream()
        writeBackup(foreign, BackupManifest(format = "other-app"), { null })
        val failure = runCatching {
            readBackup(ByteArrayInputStream(foreign.toByteArray()), { _, _ -> })
        }
        assertTrue(failure.isFailure)

        val oldVersion = ByteArrayOutputStream()
        writeBackup(oldVersion, BackupManifest(version = 99), { null })
        assertTrue(
            runCatching { readBackup(ByteArrayInputStream(oldVersion.toByteArray()), { _, _ -> }) }.isFailure
        )
    }

    @Test
    fun booksWithoutFilesStillRoundTrip() {
        val book = Book(
            id = "empty", title = "No files", author = "", format = "EPUB",
            textPath = "/missing/text.txt", coverPath = null
        )
        val output = ByteArrayOutputStream()
        writeBackup(output, BackupManifest(books = listOf(book)), { null })

        val manifest = readBackup(ByteArrayInputStream(output.toByteArray()), { _, _ ->
            error("There should be no file entries")
        })
        assertEquals(1, manifest.books.size)
        assertEquals("No files", manifest.books.single().title)
        assertFalse(manifest.files.isNotEmpty())
    }

    @Test
    fun aBackupRestoredIntoAnotherDirectoryIsVisibleImmediately() {
        val sourceDir = tempDir()
        val targetDir = tempDir()
        val (base, settings) = fixture(sourceDir)
        val book = base.copy(rating = 4.5f)
        val files = archivedFilesFor(listOf(book)) { epubPathIn(sourceDir, it.id) }
        assertTrue("archive paths were not relative", files.all {
            it.path.startsWith("files/") && !it.path.contains("..") && !it.path.startsWith("/")
        })

        val output = ByteArrayOutputStream()
        writeBackup(output, BackupManifest(
            books = listOf(book), settings = settings, files = files, sessions = 4
        ), { File(it).inputStream().buffered() })

        val state = InMemoryLibrary()
        val summary = restoreLibraryFrom(ByteArrayInputStream(output.toByteArray()), targetDir, state)
        assertEquals(1, summary.books)
        assertEquals(4, summary.files)
        assertEquals(settings, summary.settings)
        assertEquals(4, summary.sessions)

        // The library state is published before restoreFullBackup returns: no app restart and no
        // extra refresh is needed for the books to appear.
        val restored = state.snapshot().single()
        assertEquals(4.5f, restored.rating ?: -1f, 0f)
        assertEquals(epubPathIn(targetDir, book.id), epubPathIn(targetDir, restored.id))
        assertTrue("EPUB was not remapped", File(epubPathIn(targetDir, restored.id)).isFile)
        assertTrue("text was not remapped", File(restored.textPath).isFile)
        assertTrue("cover was not remapped", File(requireNotNull(restored.coverPath)).isFile)
        restored.images.forEach { image ->
            assertTrue("inline image was not remapped", File(image.path).isFile)
        }
        listOf(restored.textPath, restored.coverPath, restored.images.single().path).forEach { path ->
            assertTrue("$path did not point into the target directory", path.startsWith(targetDir.absolutePath))
            assertFalse("$path still pointed at the source directory", path.startsWith(sourceDir.absolutePath))
        }
    }

    @Test
    fun restoreReplacesAStaleLocalCopyWithoutDuplicatingIt() {
        val sourceDir = tempDir()
        val targetDir = tempDir()
        val (book, _) = fixture(sourceDir)
        val files = archivedFilesFor(listOf(book)) { epubPathIn(sourceDir, it.id) }
        val output = ByteArrayOutputStream()
        writeBackup(output, BackupManifest(books = listOf(book), files = files), {
            File(it).inputStream().buffered()
        })

        val stale = book.copy(title = "Old title", rating = 1f)
        val state = InMemoryLibrary(listOf(stale))
        val summary = restoreLibraryFrom(ByteArrayInputStream(output.toByteArray()), targetDir, state)
        assertEquals(1, summary.duplicates)
        assertEquals(1, state.snapshot().size)
        assertEquals("The Reading Test", state.snapshot().single().title)
        assertEquals(null, state.snapshot().single().rating)
    }

    @Test
    fun aManifestThatIsNotTheFirstEntryIsStillRead() {
        val sourceDir = tempDir()
        val targetDir = tempDir()
        val (book, _) = fixture(sourceDir)
        val files = archivedFilesFor(listOf(book)) { epubPathIn(sourceDir, it.id) }
        val payload = ByteArrayOutputStream()
        ZipOutputStream(payload).use { zip ->
            files.take(1).forEach { file ->
                zip.putNextEntry(ZipEntry(file.path))
                File(file.source).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            zip.write(Gson().toJson(BackupManifest(books = listOf(book), files = files)).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            files.drop(1).forEach { file ->
                zip.putNextEntry(ZipEntry(file.path))
                File(file.source).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }

        val state = InMemoryLibrary()
        val summary = restoreLibraryFrom(ByteArrayInputStream(payload.toByteArray()), targetDir, state)
        assertEquals(1, summary.books)
        assertEquals(4, summary.files)
        files.forEach { assertTrue(File(targetDir, File(it.path).name).isFile) }
    }

    @Test
    fun invalidAndEmptyArchivesReportAspecificReason() {
        val garbage = runCatching {
            readBackup(ByteArrayInputStream("this is not a zip".toByteArray(Charsets.UTF_8)), { _, _ -> })
        }
        assertTrue("garbage was accepted", garbage.isFailure)
        assertTrue(garbage.exceptionOrNull()?.message?.contains("not a valid", ignoreCase = true) == true)

        val empty = ByteArrayOutputStream()
        writeBackup(empty, BackupManifest(books = emptyList()), { null })
        val noBooks = runCatching {
            readBackup(ByteArrayInputStream(empty.toByteArray()), { _, _ -> })
        }
        assertTrue("an empty library was accepted", noBooks.isFailure)
        assertTrue(noBooks.exceptionOrNull()?.message?.contains("no books", ignoreCase = true) == true)

        val noManifest = ByteArrayOutputStream()
        ZipOutputStream(noManifest).use { zip ->
            zip.putNextEntry(ZipEntry("notes.txt"))
            zip.write("not a manifest".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val missing = runCatching {
            readBackup(ByteArrayInputStream(noManifest.toByteArray()), { _, _ -> })
        }
        assertTrue("an archive without a manifest was accepted", missing.isFailure)
        assertTrue(missing.exceptionOrNull()?.message?.contains("manifest.json is missing") == true)

        val truncated = ByteArrayOutputStream()
        ZipOutputStream(truncated).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            val manifest = BackupManifest(
                books = listOf(Book("t", "Test", "", "EPUB", "/missing.txt", null)),
                files = listOf(ArchivedFile("files/t.txt", "/missing.txt", 3L))
            )
            zip.write(Gson().toJson(manifest).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val incomplete = runCatching {
            readBackup(ByteArrayInputStream(truncated.toByteArray()), { _, _ -> })
        }
        assertTrue("an archive missing a declared file was accepted", incomplete.isFailure)
        assertTrue(incomplete.exceptionOrNull()?.message?.contains("incomplete", ignoreCase = true) == true)
    }

    @Test
    fun unsafeEntryNamesAreRejectedBeforeWriting() {
        val failure = runCatching { archiveFileName("files/../../Android/data/secret") }
        if (failure.isSuccess) fail("a traversal entry was accepted")
        assertTrue(failure.exceptionOrNull()?.message?.contains("unsafe file name") == true)
    }
}
