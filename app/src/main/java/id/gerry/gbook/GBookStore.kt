package id.gerry.gbook

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.zip.ZipFile

/**
 * Persistence + import layer for G-Book. Holds the library as JSON in SharedPreferences and the
 * parsed files under [filesDir]/books.
 *
 * Requirement 1 (cover art): import attempts to extract the embedded EPUB cover image. When there
 * is none locally, [importBookFrom] falls back to the internet
 * (Google Books by title + author) and reports the saved cover path through [onCoverDownloaded],
 * which the caller invokes on the main thread.
 */
class GBookStore(private val context: Context) : LibraryState {

    private val prefs = context.getSharedPreferences("gbook", Context.MODE_PRIVATE)
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Bumped when a background migration changes the library so the UI reloads its snapshot. */
    val libraryRevision = MutableStateFlow(0L)

    // Books imported before v0.9.1 stored paragraph indexes from a regex that split after
    // abbreviations. Later releases added two text cleanups on top of that remap. The text files
    // themselves are unchanged by the first, so indexes are remapped once instead of forcing a
    // re-import that would lose reading progress. The work touches every paragraph of every book,
    // so it must never run on the thread that is drawing the launch screen.
    init {
        // Even the migration *checks* read six preferences. On first launch that is real disk I/O,
        // so it is queued with the other store work instead of sitting in the cold-start frame.
        STARTUP_EXECUTOR.execute {
            runCatching { startLibraryMigrations() }
        }
    }

    /**
     * One background read of everything the first Library frame needs.
     *
     * Called once from the Activity's startup coroutine. The Activity composes from an empty
     * snapshot while this runs, so JSON parsing and preference reads cannot delay the icon.
     */
    internal fun startupSnapshot(): StartupSnapshot = StartupSnapshot(
        books = books(),
        listView = viewIsList(),
        recentSort = sortIsRecent(),
        lastReadBookId = lastReadBookId()
    )

    // ---- presentation prefs -----------------------------------------------------------

    fun viewIsList(): Boolean = prefs.getString("library_view", "grid") == "list"
    fun saveView(list: Boolean) = prefs.edit().putString("library_view", if (list) "list" else "grid").apply()

    fun sortIsRecent(): Boolean = prefs.getString("library_sort", "recent") != "atoz"
    fun saveSort(recent: Boolean) = prefs.edit().putString("library_sort", if (recent) "recent" else "atoz").apply()

    // ---- reader + speech preferences --------------------------------------------------

    fun readerSettings(): id.gerry.gbook.ui.reader.model.ReaderSettings =
        id.gerry.gbook.ui.reader.model.ReaderSettings(
            textSizeSp = prefs.getFloat("reader_text_size", 23f).nearestQuarter().coerceIn(16f, 44f),
            fontWeight = prefs.getFloat("reader_font_weight", 0f).nearestQuarter().coerceIn(0f, 1f),
            lineSpacing = prefs.getFloat("reader_line_spacing", 1.5f).nearestQuarter().coerceIn(1f, 3f),
            serif = prefs.getBoolean("reader_serif", false),
            centered = prefs.getBoolean("reader_centered", false),
            highContrast = prefs.getBoolean("reader_high_contrast", false)
        )

    fun saveReaderSettings(settings: id.gerry.gbook.ui.reader.model.ReaderSettings) {
        prefs.edit()
            .putFloat("reader_text_size", settings.textSizeSp.nearestQuarter().coerceIn(16f, 44f))
            .putFloat("reader_font_weight", settings.fontWeight.nearestQuarter().coerceIn(0f, 1f))
            .putFloat("reader_line_spacing", settings.lineSpacing.nearestQuarter().coerceIn(1f, 3f))
            .putBoolean("reader_serif", settings.serif)
            .putBoolean("reader_centered", settings.centered)
            .putBoolean("reader_high_contrast", settings.highContrast)
            .apply()
    }

    fun ttsSettings(): id.gerry.gbook.ui.reader.model.TtsSettings =
        id.gerry.gbook.ui.reader.model.TtsSettings(
            rate = prefs.getFloat("tts_rate", 1.0f).nearestQuarter().coerceIn(0.5f, 2.0f),
            pitch = prefs.getFloat("tts_pitch", 1.0f).nearestQuarter().coerceIn(0.5f, 2.0f),
            voiceName = prefs.getString("tts_voice", null)?.takeIf { it.isNotBlank() }
        )

    fun saveTtsSettings(settings: id.gerry.gbook.ui.reader.model.TtsSettings) {
        prefs.edit()
            .putFloat("tts_rate", settings.rate.nearestQuarter().coerceIn(0.5f, 2.0f))
            .putFloat("tts_pitch", settings.pitch.nearestQuarter().coerceIn(0.5f, 2.0f))
            .putString("tts_voice", settings.voiceName.orEmpty())
            .apply()
    }

    // ---- last-read book (for the "Read" bottom-nav tab) ------------------------------

    /** Id of the last book the user opened in the reader, or null. */
    fun lastReadBookId(): String? =
        prefs.getString("last_read_book", null)?.takeIf { it.isNotBlank() }

    fun saveLastReadBook(id: String) =
        prefs.edit().putString("last_read_book", id).apply()

    fun clearLastReadBook() =
        prefs.edit().remove("last_read_book").apply()

    // ---- books CRUD -------------------------------------------------------------------

    /**
     * EPUB-only view of the library. Legacy PDF, TXT and HTML entries stay in the saved JSON so
     * nothing is destroyed on upgrade, but no screen or playback surface can open them. Filtering
     * here, at the single read boundary, also keeps a stale "last read" id from opening a PDF.
     */
    override fun books(): List<Book> = synchronized(BOOKS_LOCK) { epubLibraryBooks(readBooksLocked()) }

    /**
     * Starts the one-time migrations on a background thread.
     *
     * The constructor is called from the main activity and the playback service, so no parser
     * work can happen here. A process-wide guard prevents duplicate migration threads from both
     * writing the library. Any failure is logged and the version flag is left unset, so the next
     * launch can try again without the user losing access to the app.
     */
    private fun startLibraryMigrations() {
        val paragraphPending = prefs.getInt(PARAGRAPH_PARSER_VERSION, 0) < PARAGRAPH_PARSER_VERSION_CURRENT
        val placeholderPending = prefs.getInt(PLACEHOLDER_TEXT_VERSION, 0) < PLACEHOLDER_TEXT_VERSION_CURRENT
        val cleanupPending = prefs.getInt(TEXT_CLEANUP_VERSION, 0) < TEXT_CLEANUP_VERSION_CURRENT
        val semanticsPending = prefs.getInt(SEMANTIC_STYLE_VERSION, 0) < SEMANTIC_STYLE_VERSION_CURRENT
        val layoutPending = prefs.getInt(EPUB_LAYOUT_VERSION, 0) < EPUB_LAYOUT_VERSION_CURRENT
        val illustrationPending =
            prefs.getInt(ILLUSTRATION_CAPTION_VERSION, 0) < ILLUSTRATION_CAPTION_VERSION_CURRENT
        val navigationPending =
            prefs.getInt(EPUB_NAVIGATION_VERSION, 0) < EPUB_NAVIGATION_VERSION_CURRENT
        if (!paragraphPending && !placeholderPending && !cleanupPending && !semanticsPending &&
            !layoutPending && !illustrationPending && !navigationPending
        ) {
            return
        }
        if (!LIBRARY_MIGRATION_STARTED.compareAndSet(false, true)) return
        Thread {
            try {
                // Order matters: the text cleanups work in the current paragraph index space, so
                // the splitter remap has to land first, and the placeholder pass before the
                // character cleanup because both rewrite the same file.
                if (paragraphPending) migrateParagraphParser()
                if (placeholderPending) migratePlaceholderText()
                if (cleanupPending) migrateTextCleanup()
                if (semanticsPending) migrateSemanticStyles()
                if (layoutPending) migrateEpubLayout()
                if (illustrationPending) migrateIllustrationCaptions()
                // Navigation last: the earlier passes may have rewritten the text, and this
                // pass only reads it. It reindexes TOC entries and fills character weights.
                if (navigationPending) migrateEpubNavigation()
            } catch (t: Throwable) {
                Log.w(TAG, "Library migration failed", t)
            } finally {
                LIBRARY_MIGRATION_STARTED.set(false)
            }
        }.apply {
            name = "gbook-library-migration"
            isDaemon = true
        }.start()
    }

    /**
     * One-time remap from the old paragraph splitter to the shared sentence-aware one.
     *
     * Sentence splits are never persisted: the reader and TTS service both call
     * [splitParagraphs] and [buildSentenceIndex] from the stored text on every open. The saved
     * paragraph count, chapter boundaries and last paragraph are the only stale values, so this
     * migration keeps the source file and progress while moving their indexes onto the new list.
     */
    private fun migrateParagraphParser() {
        if (prefs.getInt(PARAGRAPH_PARSER_VERSION, 0) >= PARAGRAPH_PARSER_VERSION_CURRENT) return
        val startedAt = System.currentTimeMillis()
        val stored = synchronized(BOOKS_LOCK) { readBooksLocked() }
        val migrated = stored.map { book ->
            runCatching { migrateBookParagraphParser(book) }.getOrDefault(book)
        }
        Log.i(TAG, "Paragraph parser migration computed ${migrated.size} book(s) in ${System.currentTimeMillis() - startedAt}ms")
        val committed = synchronized(BOOKS_LOCK) {
            val latest = readBooksLocked()
            // A progress write landed while parsing. Leave the version unset and let the next
            // launch retry rather than overwrite the newer state.
            if (latest != stored) {
                Log.i(TAG, "Paragraph parser migration skipped: library changed during parse")
                false
            } else {
                writeBooksLocked(migrated, synchronous = true, markParserVersion = true)
            }
        }
        if (committed) {
            libraryRevision.value++
            Log.i(TAG, "Paragraph parser migration complete for ${migrated.size} book(s)")
        } else {
            Log.i(TAG, "Paragraph parser migration deferred to the next launch")
        }
    }

    private fun migrateBookParagraphParser(book: Book): Book {
        val rawText = runCatching { File(book.textPath).readText() }.getOrNull() ?: return book
        val oldRanges = legacyParagraphRanges(rawText)
        val newRanges = paragraphRanges(rawText)
        val paragraphCount = newRanges.size.coerceAtLeast(1)

        if (oldRanges == newRanges) {
            return if (book.paragraphCount == paragraphCount) {
                book
            } else {
                book.copy(paragraphCount = paragraphCount)
            }
        }

        val oldParagraph = book.currentParagraph.coerceIn(0, oldRanges.lastIndex.coerceAtLeast(0))
        val newParagraph = mapParagraphIndex(oldParagraph, oldRanges, newRanges)
        val positionMoved = newParagraph != oldParagraph
        val chapters = book.chapters.map { chapter ->
            val start = mapParagraphIndex(chapter.startParagraph, oldRanges, newRanges)
            val end = mapParagraphIndex(chapter.endParagraph, oldRanges, newRanges)
            chapter.copy(startParagraph = start, endParagraph = end.coerceAtLeast(start))
        }
        return book.copy(
            currentParagraph = newParagraph,
            // The old sentence number belongs to a paragraph that may no longer exist in the
            // same form. Starting that paragraph again is safer than speaking the wrong text.
            currentSentence = if (positionMoved) -1 else book.currentSentence,
            paragraphScrollOffset = if (positionMoved) 0 else book.paragraphScrollOffset,
            paragraphCount = paragraphCount,
            chapters = chapters
        )
    }

    /**
     * Removes converter placeholder paragraphs ("Unknown") from books imported before the
     * extractor learned to skip them.
     *
     * Runs after [migrateParagraphParser] because it works in the current paragraph index space.
     * The text file is rewritten and every stored index is pushed through the same map, so the
     * reading position, the chapter boundaries and the illustration anchors keep pointing at the
     * words they pointed at before.
     */
    private fun migratePlaceholderText() = migrateLibraryText(
        versionKey = PLACEHOLDER_TEXT_VERSION,
        versionCurrent = PLACEHOLDER_TEXT_VERSION_CURRENT,
        label = "Placeholder cleanup"
    ) { rawText, _ ->
        PlaceholderParagraphs.clean(rawText).takeIf { it.changed }
    }

    /**
     * Removes object replacement characters and doubled section headings from books imported
     * before v1.2.5, which are the two shapes the Jsoup extractor no longer produces.
     *
     * A section starts where a chapter starts, plus the beginning of the book, so a repeated line
     * of dialogue in the middle of a chapter is never touched.
     */
    private fun migrateTextCleanup() = migrateLibraryText(
        versionKey = TEXT_CLEANUP_VERSION,
        versionCurrent = TEXT_CLEANUP_VERSION_CURRENT,
        label = "Text cleanup"
    ) { rawText, book ->
        val sectionStarts = book.chapters.mapTo(HashSet()) { it.startParagraph }.apply { add(0) }
        TextCleanup.clean(rawText, sectionStarts).takeIf { it.changed }
    }

    /**
     * Adds block quotes and inline emphasis to books already in the library.
     *
     * This pass never edits the stored text: it reads the saved .epub, extracts semantics in the
     * same order as import, and matches them onto the paragraphs on disk. Reading position,
     * chapter bounds, illustration anchors and sentence indexes therefore cannot move. A dedicated
     * version flag commits with the books in one preference write.
     */
    private fun migrateSemanticStyles() {
        if (prefs.getInt(SEMANTIC_STYLE_VERSION, 0) >= SEMANTIC_STYLE_VERSION_CURRENT) return
        val startedAt = System.currentTimeMillis()
        val stored = synchronized(BOOKS_LOCK) { readBooksLocked() }
        val migrated = stored.map { book ->
            runCatching { migrateBookSemantics(book) }.getOrDefault(book)
        }
        val committed = synchronized(BOOKS_LOCK) {
            val latest = readBooksLocked()
            if (latest != stored) {
                Log.i(TAG, "Semantic style migration skipped: library changed during parse")
                false
            } else {
                writeBooksLocked(migrated, synchronous = true, markSemanticVersion = true)
            }
        }
        if (committed) {
            libraryRevision.value++
            Log.i(TAG, "Semantic style migration complete in ${System.currentTimeMillis() - startedAt}ms")
        } else {
            Log.i(TAG, "Semantic style migration deferred to the next launch")
        }
    }

    private fun migrateBookSemantics(book: Book): Book {
        if (book.paragraphStyles.isNotBlank() || !isEpubLibraryBook(book)) return book
        val source = File(epubPath(book))
        if (!source.isFile) return book
        val text = runCatching { File(book.textPath).readText() }.getOrNull() ?: return book
        val fresh = runCatching { parseEpubSemantics(source) }.getOrNull() ?: return book
        return book.withSemantics(fresh.semanticsMatching(text))
    }

    /** Re-extracts semantics from an EPUB without rewriting images, covers or chapter data. */
    private fun parseEpubSemantics(file: File): AnnotatedText {
        ZipFile(file).use { zip ->
            val entries = zip.entries().toList()
            val opfEntry = entries.firstOrNull { it.name.endsWith(".opf", true) }
            val documents = if (opfEntry != null) {
                val opf = zip.getInputStream(opfEntry).use { it.bufferedReader().readText() }
                resolveSpineDocuments(entries, opfEntry, opf)
            } else {
                entries.filter(::isReadableEpubDocument)
            }
            val annotations = documents.mapNotNull { entry ->
                val html = runCatching {
                    zip.getInputStream(entry).use { it.bufferedReader().readText() }
                }.getOrNull() ?: return@mapNotNull null
                extractEpubDocument(html).annotation.takeIf { it.text.isNotEmpty() }
            }
            return AnnotatedText.EMPTY.joined(annotations)
        }
    }

    /**
     * One-time EPUB layout pass for books already on disk.
     *
     * The current extractor emits scene breaks, list items and cleaned footnotes, and preserves
     * intentional line breaks. Existing books still hold the old text, so this pass re-reads their
     * saved .epub and moves every saved index through [EpubLayoutMigration] before the new text is
     * committed. Its own version flag is written in the same preference edit as the books.
     */
    private fun migrateEpubLayout() {
        if (prefs.getInt(EPUB_LAYOUT_VERSION, 0) >= EPUB_LAYOUT_VERSION_CURRENT) return
        val startedAt = System.currentTimeMillis()
        val stored = synchronized(BOOKS_LOCK) { readBooksLocked() }
        val migrated = stored.map { book ->
            runCatching { migrateBookEpubLayout(book) }.getOrDefault(book)
        }
        val committed = synchronized(BOOKS_LOCK) {
            val latest = readBooksLocked()
            if (latest != stored) {
                Log.i(TAG, "EPUB layout migration skipped: library changed during parse")
                false
            } else {
                writeBooksLocked(migrated, synchronous = true, markLayoutVersion = true)
            }
        }
        if (committed) {
            libraryRevision.value++
            Log.i(TAG, "EPUB layout migration complete in ${System.currentTimeMillis() - startedAt}ms")
        } else {
            Log.i(TAG, "EPUB layout migration deferred to the next launch")
        }
    }

    private fun migrateBookEpubLayout(book: Book): Book {
        if (!isEpubLibraryBook(book)) return book
        val source = File(epubPath(book))
        if (!source.isFile) return book
        val textFile = File(book.textPath)
        val oldText = runCatching { textFile.readText() }.getOrNull() ?: return book
        val fresh = runCatching { parseEpubSemantics(source) }.getOrNull() ?: return book

        val rewrite = EpubLayoutMigration.rewrite(oldText, fresh)
        val semantics = fresh.semanticsMatching(rewrite.text)
        val updated = book.withSemantics(semantics)
        if (rewrite.text == oldText) return updated
        if (runCatching { textFile.writeText(rewrite.text) }.isFailure) return book
        return remapBookIndexes(updated, rewrite)
    }

    /**
     * One-time illustration and caption pass for books already on disk.
     *
     * Earlier imports recorded captions but could miss their plates: a relative href with a query
     * or different letter case, an SVG `<image href>`, or an inline use of the cover file all left
     * the caption alone on the page. This pass re-reads the stored EPUB with the hardened resolver,
     * writes any newly found plate under a separate filename so existing files are never
     * overwritten, and aligns the new CAPTION roles through [EpubLayoutMigration]. The version
     * flag is committed with the books in one edit, so an interrupted run simply repeats.
     */
    private fun migrateIllustrationCaptions() {
        if (prefs.getInt(ILLUSTRATION_CAPTION_VERSION, 0) >= ILLUSTRATION_CAPTION_VERSION_CURRENT) return
        val startedAt = System.currentTimeMillis()
        val stored = synchronized(BOOKS_LOCK) { readBooksLocked() }
        var rescued = 0
        val migrated = stored.map { book ->
            runCatching {
                val updated = migrateBookIllustrationCaptions(book)
                if (updated != book) rescued++
                updated
            }.getOrDefault(book)
        }
        val committed = synchronized(BOOKS_LOCK) {
            val latest = readBooksLocked()
            if (latest != stored) {
                Log.i(TAG, "Illustration migration skipped: library changed during parse")
                false
            } else {
                writeBooksLocked(migrated, synchronous = true, markIllustrationVersion = true)
            }
        }
        if (committed) {
            libraryRevision.value++
            Log.i(
                TAG,
                "Illustration migration complete for $rescued book(s) in " +
                    "${System.currentTimeMillis() - startedAt}ms"
            )
        } else {
            Log.i(TAG, "Illustration migration deferred to the next launch")
        }
    }

    private fun migrateBookIllustrationCaptions(book: Book): Book {
        if (!isEpubLibraryBook(book)) return book
        val source = File(epubPath(book))
        if (!source.isFile) return book
        val oldText = runCatching { File(book.textPath).readText() }.getOrNull() ?: return book
        val fresh = runCatching {
            parseEpub(source, book.id, imageTag = "capimg", extractCoverArt = false)
        }.getOrNull() ?: return book
        if (fresh.annotation.text.isBlank()) return book

        val rewrite = EpubLayoutMigration.rewrite(oldText, fresh.annotation)
        val semantics = fresh.annotation.semanticsMatching(rewrite.text)
        // The fresh extraction already addresses the repaired text, so old image anchors must not
        // be carried through the remap; position and chapter bounds still must be.
        val base = if (rewrite.changed) remapBookIndexes(book.copy(images = emptyList()), rewrite) else book
        return base
            .copy(images = clampImageAnchors(fresh.images, rewrite.text))
            .withSemantics(semantics)
    }

    /**
     * One-time navigation pass for books already on disk.
     *
     * Older imports lost every `#fragment` target and turned roman chapter labels into
     * "Chapter N", so a twelve-book TOC collapsed into one entry. This pass re-reads the saved
     * EPUB with the universal parser, reindexes its navigation targets onto the paragraph space
     * already on disk, and caches character weights. It never rewrites text, never extracts
     * images and never touches reading position, bookmarks, rating, review, category or the
     * finished flag. Its version flag is committed with the books in the same preference write.
     */
    private fun migrateEpubNavigation() {
        if (prefs.getInt(EPUB_NAVIGATION_VERSION, 0) >= EPUB_NAVIGATION_VERSION_CURRENT) return
        val startedAt = System.currentTimeMillis()
        val stored = synchronized(BOOKS_LOCK) { readBooksLocked() }
        var reindexed = 0
        val migrated = stored.map { book ->
            runCatching {
                val updated = migrateBookNavigation(book)
                if (updated != book) reindexed++
                updated
            }.getOrDefault(book)
        }
        val committed = synchronized(BOOKS_LOCK) {
            val latest = readBooksLocked()
            if (latest != stored) {
                Log.i(TAG, "Navigation migration skipped: library changed during parse")
                false
            } else {
                writeBooksLocked(migrated, synchronous = true, markNavigationVersion = true)
            }
        }
        if (committed) {
            libraryRevision.value++
            Log.i(
                TAG,
                "Navigation migration reindexed $reindexed book(s) in " +
                    "${System.currentTimeMillis() - startedAt}ms"
            )
        } else {
            Log.i(TAG, "Navigation migration deferred to the next launch")
        }
    }

    private fun migrateBookNavigation(book: Book): Book {
        if (!isEpubLibraryBook(book)) return book
        val source = File(epubPath(book))
        if (!source.isFile) return book
        val oldText = runCatching { File(book.textPath).readText() }.getOrNull() ?: return book
        val fresh = runCatching {
            parseEpub(
                source,
                book.id,
                imageTag = "capimg",
                extractCoverArt = false,
                navigationOnly = true
            )
        }.getOrNull() ?: return book
        if (fresh.chapters.isEmpty()) return book

        // The text on disk is authoritative. If an earlier migration changed its paragraph
        // space, map the freshly resolved chapter targets back onto that space before saving.
        val rewrite = EpubLayoutMigration.rewrite(oldText, fresh.annotation)
        val storedCount = splitParagraphs(oldText).size.coerceAtLeast(1)
        val chapters = if (!rewrite.changed) {
            fresh.chapters.map { chapter ->
                chapter.copy(
                    endParagraph = chapter.endParagraph.coerceIn(chapter.startParagraph, storedCount - 1),
                    startParagraph = chapter.startParagraph.coerceIn(0, storedCount - 1)
                )
            }
        } else {
            val freshCount = splitParagraphs(rewrite.text).size.coerceAtLeast(1)
            val inverse = IntArray(freshCount) { -1 }
            for (old in 0 until rewrite.paragraphs) {
                val target = rewrite.index(old)
                if (target in inverse.indices && inverse[target] < 0) inverse[target] = old
            }
            fresh.chapters.map { chapter ->
                val start = inverse.getOrElse(chapter.startParagraph) { storedCount - 1 }
                    .coerceIn(0, storedCount - 1)
                val end = inverse.getOrElse(chapter.endParagraph) { storedCount - 1 }
                    .coerceIn(start, storedCount - 1)
                chapter.copy(startParagraph = start, endParagraph = end)
            }
        }
        if (chapters == book.chapters && book.charWeights.isNotBlank()) return book

        // An explicit section selection is kept when its authored id still exists; otherwise
        // the reader falls back to the resolved chapter at the saved paragraph.
        val currentChapterId = book.currentChapterId?.takeIf { id ->
            chapters.any { it.navigationId == id }
        }
        return book.copy(
            chapters = chapters,
            paragraphCount = storedCount,
            charWeights = ReadingWeights.encode(ReadingWeights.fromText(oldText)),
            currentChapterId = currentChapterId
        )
    }

    /**
     * Rewrites every book's stored text with [transform], one book at a time.
     *
     * The version flag is written only after every book has been visited, and a book whose
     * transform returns null is left exactly as it was, so an interrupted run simply repeats on
     * the next launch. One book is committed at a time rather than holding the whole library in
     * memory as rewritten copies.
     */
    private fun migrateLibraryText(
        versionKey: String,
        versionCurrent: Int,
        label: String,
        transform: (String, Book) -> RemappedText?
    ) {
        if (prefs.getInt(versionKey, 0) >= versionCurrent) return
        val startedAt = System.currentTimeMillis()
        val stored = synchronized(BOOKS_LOCK) { readBooksLocked() }
        var rewritten = 0
        stored.forEach { book ->
            val updated = runCatching { migrateBookText(book, transform) }.getOrDefault(book)
            if (updated == book) return@forEach
            val committed = synchronized(BOOKS_LOCK) {
                writeBooksLocked(
                    readBooksLocked().map { if (it.id == book.id) updated else it },
                    synchronous = true
                )
            }
            if (committed) {
                rewritten++
            } else {
                Log.w(TAG, "$label not saved for ${book.id}")
            }
        }
        Log.i(TAG, "$label rewrote $rewritten book(s) in ${System.currentTimeMillis() - startedAt}ms")
        prefs.edit().putInt(versionKey, versionCurrent).apply()
        if (rewritten > 0) libraryRevision.value++
    }

    /**
     * Rewrites one book's stored text and moves its indexes onto the paragraphs that remain.
     *
     * The text file is written first and the new indexes are only reported when that write
     * landed, so a failure leaves the book exactly as it was rather than pointing at paragraphs
     * that no longer exist.
     */
    private fun migrateBookText(book: Book, transform: (String, Book) -> RemappedText?): Book {
        val file = File(book.textPath)
        val rawText = runCatching { file.readText() }.getOrNull() ?: return book
        val rewrite = transform(rawText, book) ?: return book
        if (runCatching { file.writeText(rewrite.text) }.isFailure) return book
        return remapBookIndexes(book, rewrite)
    }

    /**
     * Moves every saved index onto the paragraphs that survived a text rewrite.
     *
     * One implementation serves all three rewrites, so a future change to how an illustration or
     * a sentence position is carried forward cannot be made in one migration and missed in another.
     */
    private fun remapBookIndexes(book: Book, rewrite: RemappedText): Book {
        val paragraphCount = paragraphRanges(rewrite.text).size.coerceAtLeast(1)
        val newParagraph = rewrite.index(book.currentParagraph.coerceAtLeast(0))
        val positionMoved = newParagraph != book.currentParagraph
        val chapters = book.chapters.map { chapter ->
            val start = rewrite.index(chapter.startParagraph)
            val end = rewrite.index(chapter.endParagraph).coerceAtLeast(start)
            chapter.copy(startParagraph = start, endParagraph = end)
        }
        // An illustration anchored past the last paragraph sat at the end of the book; keep it
        // there instead of letting the clamp pull it above the final paragraph.
        val images = book.images.map { image ->
            if (image.paragraphIndex >= rewrite.paragraphs) {
                image.copy(paragraphIndex = paragraphCount - 1, placement = ImagePlacement.After)
            } else {
                image.copy(paragraphIndex = rewrite.index(image.paragraphIndex))
            }
        }
        return book.copy(
            currentParagraph = newParagraph,
            // The old sentence number belongs to text that is no longer at that index. Starting
            // the paragraph again is safer than speaking the wrong sentence.
            currentSentence = if (positionMoved) -1 else book.currentSentence,
            paragraphScrollOffset = if (positionMoved) 0 else book.paragraphScrollOffset,
            paragraphCount = paragraphCount,
            chapters = chapters,
            images = images
        )
    }

    private fun readBooksLocked(): List<Book> = runCatching {
        val data = JSONArray(prefs.getString("books", "[]"))
        (0 until data.length()).map { i ->
            val o = data.getJSONObject(i)
            val finished = o.optBoolean("finished")
            val currentParagraph = o.optInt("currentParagraph")
            val listeningMs = o.optLong("listeningMs")
            val rawCategory = o.optString("category").takeIf { it.isNotBlank() }
            // Migration: books saved before v0.7.0 have no category field. Derive one from
            // their existing state so the library tabs are populated correctly on first load.
            val category = rawCategory?.let(BookCategory::fromName)
                ?: when {
                    finished -> BookCategory.Finished
                    currentParagraph > 0 || listeningMs > 0 -> BookCategory.CurrentlyReading
                    else -> BookCategory.WantToRead
                }
            Book(
                id = o.getString("id"),
                title = o.getString("title"),
                author = o.optString("author"),
                format = o.optString("format", "Book"),
                textPath = o.getString("textPath"),
                coverPath = o.optString("coverPath").takeIf { it.isNotBlank() && File(it).exists() },
                currentParagraph = currentParagraph,
                currentSentence = o.optInt("currentSentence", -1),
                paragraphScrollOffset = o.optInt("paragraphScrollOffset", 0).coerceAtLeast(0),
                paragraphCount = o.optInt("paragraphCount", 1),
                finished = finished,
                listeningMs = listeningMs,
                lastReadAt = o.optLong("lastReadAt"),
                chapters = parseChapters(o.optJSONArray("chapters")),
                currentChapterId = o.optString("currentChapterId").takeIf { it.isNotBlank() },
                category = category,
                images = parseImages(o.optJSONArray("images")),
                review = o.optString("review").takeIf { it.isNotBlank() },
                savedQuote = o.optString("savedQuote").takeIf { it.isNotBlank() },
                rating = snapRating(o.optString("rating").toFloatOrNull()),
                paragraphStyles = o.optString("paragraphStyles"),
                inlineSpans = o.optString("inlineSpans"),
                listMarkers = o.optString("listMarkers"),
                charWeights = o.optString("charWeights")
            )
        }
    }.getOrDefault(emptyList())

    private fun parseChapters(arr: JSONArray?): List<Chapter> =
        if (arr == null) emptyList()
        else (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Chapter(
                o.optString("title", "Chapter ${i + 1}"),
                o.optInt("startParagraph"),
                o.optInt("endParagraph"),
                o.optInt("depth", 0).coerceAtLeast(0),
                o.optString("navigationId")
            )
        }

    private fun parseImages(arr: JSONArray?): List<BookImage> =
        if (arr == null) emptyList()
        else (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val path = o.optString("path")
            // A deleted image file is not a reason to show a broken row.
            if (path.isBlank() || !File(path).exists()) return@mapNotNull null
            BookImage(
                path = path,
                paragraphIndex = o.optInt("paragraphIndex").coerceAtLeast(0),
                placement = if (o.optString("placement") == ImagePlacement.After.name) {
                    ImagePlacement.After
                } else {
                    ImagePlacement.Before
                },
                width = o.optInt("width"),
                height = o.optInt("height"),
                alt = o.optString("alt")
            )
        }

    fun saveBooks(books: List<Book>) = synchronized(BOOKS_LOCK) {
        writeBooksLocked(books, synchronous = false)
    }

    /**
     * Atomically merge and durably commit an exact TTS cursor. Unlike ordinary UI persistence,
     * this is synchronous because the process may be killed immediately after a sentence starts.
     */
    fun persistTtsPosition(
        fallback: Book,
        currentParagraph: Int,
        currentSentence: Int,
        paragraphCount: Int,
        savedAt: Long = System.currentTimeMillis()
    ): Book = synchronized(BOOKS_LOCK) {
        val allBooks = readBooksLocked()
        val latest = allBooks.firstOrNull { it.id == fallback.id } ?: fallback
        val updated = latest.copy(
            currentParagraph = currentParagraph.coerceAtLeast(0),
            currentSentence = currentSentence,
            paragraphScrollOffset = if (latest.currentParagraph == currentParagraph) {
                latest.paragraphScrollOffset
            } else 0,
            paragraphCount = paragraphCount.coerceAtLeast(1),
            finished = false,
            lastReadAt = savedAt
        )
        val merged = if (allBooks.any { it.id == updated.id }) {
            allBooks.map { if (it.id == updated.id) updated else it }
        } else {
            allBooks + updated
        }
        check(writeBooksLocked(merged, synchronous = true)) {
            "Unable to persist TTS reading position"
        }
        updated
    }

    /**
     * Writes the library. A migration flag set here is committed in the same editor, and therefore
     * in the same preferences file write.
     *
     * That matters for the one-time remap: if the books were written but the version flag was not,
     * the next launch would remap positions that had already been remapped, and a saved position
     * could drift a second time. One file write makes the migration all or nothing.
     */
    private fun writeBooksLocked(
        books: List<Book>,
        synchronous: Boolean,
        markParserVersion: Boolean = false,
        markSemanticVersion: Boolean = false,
        markLayoutVersion: Boolean = false,
        markIllustrationVersion: Boolean = false,
        markNavigationVersion: Boolean = false
    ): Boolean {
        val array = JSONArray()
        books.forEach { b ->
            array.put(JSONObject().apply {
                put("id", b.id); put("title", b.title); put("author", b.author); put("format", b.format)
                put("textPath", b.textPath); put("coverPath", b.coverPath ?: "")
                put("currentParagraph", b.currentParagraph)
                put("currentSentence", b.currentSentence)
                put("paragraphScrollOffset", b.paragraphScrollOffset.coerceAtLeast(0))
                put("paragraphCount", b.paragraphCount)
                put("finished", b.finished); put("listeningMs", b.listeningMs); put("lastReadAt", b.lastReadAt)
                put("currentChapterId", b.currentChapterId.orEmpty())
                put("category", b.category.name)
                put("review", b.review.orEmpty())
                put("savedQuote", b.savedQuote.orEmpty())
                put("paragraphStyles", b.paragraphStyles.orEmpty())
                put("inlineSpans", b.inlineSpans.orEmpty())
                put("listMarkers", b.listMarkers.orEmpty())
                put("charWeights", b.charWeights.orEmpty())
                // An unrated book omits the key entirely, so clearing a rating cannot leave a
                // stale value behind in an older JSON file.
                snapRating(b.rating)?.let { put("rating", it) }
                if (b.images.isNotEmpty()) {
                    put("images", JSONArray().apply {
                        b.images.forEach { image ->
                            put(JSONObject().apply {
                                put("path", image.path)
                                put("paragraphIndex", image.paragraphIndex)
                                put("placement", image.placement.name)
                                put("width", image.width)
                                put("height", image.height)
                                put("alt", image.alt)
                            })
                        }
                    })
                }
                put("chapters", JSONArray().apply {
                    b.chapters.forEach { c ->
                        put(JSONObject().apply {
                            put("title", c.title)
                            put("startParagraph", c.startParagraph)
                            put("endParagraph", c.endParagraph)
                            put("depth", c.depth)
                            put("navigationId", c.navigationId)
                        })
                    }
                })
            })
        }
        val editor = prefs.edit().putString("books", array.toString())
        if (markParserVersion) {
            editor.putInt(PARAGRAPH_PARSER_VERSION, PARAGRAPH_PARSER_VERSION_CURRENT)
        }
        if (markSemanticVersion) {
            editor.putInt(SEMANTIC_STYLE_VERSION, SEMANTIC_STYLE_VERSION_CURRENT)
        }
        if (markLayoutVersion) {
            editor.putInt(EPUB_LAYOUT_VERSION, EPUB_LAYOUT_VERSION_CURRENT)
        }
        if (markIllustrationVersion) {
            editor.putInt(ILLUSTRATION_CAPTION_VERSION, ILLUSTRATION_CAPTION_VERSION_CURRENT)
        }
        if (markNavigationVersion) {
            editor.putInt(EPUB_NAVIGATION_VERSION, EPUB_NAVIGATION_VERSION_CURRENT)
        }
        return if (synchronous) editor.commit() else {
            editor.apply()
            true
        }
    }

    // ---- full archive backup --------------------------------------------------------

    /** EPUB source file for an imported book. Kept here so the archive and the importer agree. */
    fun epubPath(book: Book): String = epubPathIn(booksDir, book.id)

    /** Persists the last highlighted passage with its book, ready for the next full backup. */
    fun saveQuote(bookId: String, quote: String) {
        saveBooks(books().map { if (it.id == bookId) it.copy(savedQuote = quote.trim()) else it })
        libraryRevision.value++
    }

    /**
     * Every saved preference except `books`, which the manifest carries as typed book records.
     * Unknown future keys survive a backup automatically because this walks the whole file.
     */
    private fun preferenceSnapshot(): Map<String, ArchivedSetting> =
        prefs.all.filterKeys { it != "books" }.mapValues { (_, value) ->
            when (value) {
                is String -> ArchivedSetting(ArchivedSetting.STRING, value)
                is Boolean -> ArchivedSetting(ArchivedSetting.BOOLEAN, value.toString())
                is Int -> ArchivedSetting(ArchivedSetting.INT, value.toString())
                is Long -> ArchivedSetting(ArchivedSetting.LONG, value.toString())
                is Float -> ArchivedSetting(ArchivedSetting.FLOAT, value.toString())
                is Set<*> -> ArchivedSetting(
                    ArchivedSetting.STRING_SET,
                    org.json.JSONArray(value.map { it.toString() }).toString()
                )
                else -> ArchivedSetting(ArchivedSetting.STRING, value.toString())
            }
        }

    /**
     * Writes the archived preferences over the current ones.
     *
     * v1.1.8 called `clear()` here. That cleared the `books` key moments after restore had written
     * it, which is the most likely reason a real device came back with an empty library. Clearing
     * is not needed: the snapshot already contains every key that existed at backup time, and
     * overwriting those keys leaves unrelated local state alone.
     */
    private fun applyPreferences(settings: Map<String, ArchivedSetting>) {
        val editor = prefs.edit()
        settings.forEach { (key, setting) ->
            when (setting.type) {
                ArchivedSetting.STRING -> editor.putString(key, setting.value)
                ArchivedSetting.BOOLEAN -> editor.putBoolean(key, setting.value.toBoolean())
                ArchivedSetting.INT -> editor.putInt(key, setting.value.toIntOrNull() ?: 0)
                ArchivedSetting.LONG -> editor.putLong(key, setting.value.toLongOrNull() ?: 0L)
                ArchivedSetting.FLOAT -> editor.putFloat(key, setting.value.toFloatOrNull() ?: 0f)
                ArchivedSetting.STRING_SET -> {
                    val array = org.json.JSONArray(setting.value)
                    editor.putStringSet(key, (0 until array.length()).map { array.getString(it) }.toSet())
                }
            }
        }
        editor.apply()
    }

    /**
     * Durable commit used by restore. The ordinary UI path can use `apply()` because it has time
     * to flush, but a restore must not lose the library if the process is killed straight after
     * the confirmation toast.
     */
    override fun replaceBooks(books: List<Book>) = synchronized(BOOKS_LOCK) {
        check(writeBooksLocked(books, synchronous = true)) {
            "Unable to save the restored library"
        }
        Unit
    }

    /** Streams the whole library, every setting and the stats totals into one archive. */
    fun exportFullBackup(output: java.io.OutputStream, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val snapshot = books()
        val manifest = BackupManifest(
            books = portableBooksForBackup(snapshot),
            settings = preferenceSnapshot(),
            files = archivedFilesFor(snapshot, ::epubPath),
            sessions = sessionCount()
        )
        writeBackup(
            output = output,
            manifest = manifest,
            openSource = { path -> runCatching { File(path).inputStream().buffered() }.getOrNull() },
            onProgress = onProgress
        )
    }

    /**
     * Replaces the library from an archive and returns the exact counts for the confirmation.
     *
     * The shared [restoreLibraryFrom] writes every file into this app's own books directory,
     * remaps every path, merges by id and commits the library durably. Settings are applied
     * afterwards and the revision is bumped so an already-open Library or Stats screen reloads
     * without a restart.
     */
    internal fun restoreFullBackup(
        input: java.io.InputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): RestoreSummary {
        val summary = restoreLibraryFrom(input, booksDir, this, onProgress)
        applyPreferences(summary.settings)
        libraryRevision.value++
        return summary
    }

    fun text(book: Book): String =
        runCatching { File(book.textPath).readText() }.getOrDefault("This book's text could not be loaded.")

    /** Deletes a book's backing files. */
    fun remove(book: Book) {
        runCatching { File(book.textPath).delete() }
        book.coverPath?.let { runCatching { File(it).delete() } }
        book.images.forEach { image -> runCatching { File(image.path).delete() } }
    }

    fun recordListening(startedAt: Long, endedAt: Long) {
        if (startedAt <= 0 || endedAt <= startedAt) return
        val zone = ZoneId.systemDefault()
        var cursor = startedAt
        val days = prefs.getStringSet("reading_days", emptySet()).orEmpty().toMutableSet()
        val editor = prefs.edit()
        while (cursor < endedAt) {
            val date = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
            val nextMidnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val segmentEnd = minOf(endedAt, nextMidnight)
            val key = "listen_$date"
            editor.putLong(key, prefs.getLong(key, 0) + (segmentEnd - cursor))
            days.add(date.toString())
            cursor = segmentEnd
        }
        editor.putStringSet("reading_days", days).apply()
    }

    fun dayMillis(date: LocalDate): Long = prefs.getLong("listen_${date}", 0)
    fun readingDays(): Set<String> = prefs.getStringSet("reading_days", emptySet()).orEmpty()

    // ---- stats (chunk 4) ---------------------------------------------------------------

    /** TTS listening time recorded so far today, in milliseconds. */
    fun todayListeningMillis(): Long = dayMillis(LocalDate.now())

    /** Number of distinct days the user listened in the calendar month containing [month]. */
    fun readingDaysInMonth(month: LocalDate): Int =
        readingDays().count { it.startsWith(month.toString().take(7)) }

    /** Calendar dates ("yyyy-MM-dd") in the month of [month] on which the user listened. */
    fun readingDayDatesInMonth(month: LocalDate): List<String> =
        readingDays().filter { it.startsWith(month.toString().take(7)) }.sorted()

    /**
     * Records [deltaMs] of TTS listening for [book] ending at [nowMillis], splitting it across
     * midnight into per-day buckets exactly like [recordListening] (which updates the "Today"
     * and "Monthly view" aggregates), then returns a copy of the book whose own independent
     * [listeningMs] total is bumped and [lastReadAt] refreshed. The caller persists the result.
     */
    fun recordListeningSession(book: Book, deltaMs: Long, nowMillis: Long): Book {
        if (deltaMs <= 0) return book
        recordListening((nowMillis - deltaMs).coerceAtLeast(0), nowMillis)
        // One engine session is one count, independent of how many day buckets it crossed.
        prefs.edit().putInt(SESSION_COUNT, prefs.getInt(SESSION_COUNT, 0) + 1).apply()
        return book.copy(listeningMs = book.listeningMs + deltaMs, lastReadAt = nowMillis)
    }

    /** Number of TTS listening sessions recorded across the life of the library. */
    fun sessionCount(): Int = prefs.getInt(SESSION_COUNT, 0)

    // ---- import -----------------------------------------------------------------------

    /**
     * Imports a picked file and returns the new [Book]. When the file carried no local cover, an
     * internet fetch is started; on success [onCoverDownloaded] fires on the main thread.
     */
    fun importBookFrom(uri: Uri, category: BookCategory = BookCategory.CurrentlyReading, onCoverDownloaded: (Book) -> Unit = {}): Book? {
        val id = UUID.randomUUID().toString()
        val displayName = queryName(context, uri)
        // EPUB only. A mislabeled picker result is rejected before any file is copied.
        if (!isSupportedImportName(displayName)) return null
        val ext = "epub"

        val source = File(booksDir, "$id.$ext")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                source.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
        } catch (_: Exception) {
            return null
        }

        // A corrupt EPUB (bad zip, missing OPF) throws deep inside the parser. Returning null here
        // lets the caller show a clear message and reset its busy flag instead of dying on a
        // background thread.
        val parsed: ParsedBook = runCatching {
            parseEpub(source, id)
        }.getOrElse {
            runCatching { source.delete() }
            return null
        }

        // Final guard: no object replacement character may reach the stored text, whatever path
        // produced it. The reader and TTS both read this file directly.
        val text = normalizeText(parsed.rawText)
            .let(EpubText::stripObjectReplacement)
            .trim()
            .ifBlank { "G-Book could not extract readable text from this file." }
        val paragraphCount = splitParagraphs(text).size.coerceAtLeast(1)
        // Addresses the exact characters written to the text file. No TTS range or image anchor
        // is recalculated here; the semantics are a parallel layer only.
        val semantics = (parsed as? ParsedEbook)?.annotation?.semanticsMatching(text)
            ?: BookSemantics.EMPTY
        val textFile = File(booksDir, "$id.txt").apply { writeText(text) }

        val book = Book(
            id = id,
            title = parsed.title?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.').replace('_', ' '),
            author = parsed.author.orEmpty(),
            format = ext.uppercase(),
            textPath = textFile.absolutePath,
            coverPath = parsed.coverPath,
            paragraphCount = paragraphCount,
            chapters = parsed.chapters,
            category = category,
            images = parsed.images,
            paragraphStyles = semantics.encodedStyles(),
            inlineSpans = semantics.encodedSpans(),
            // Weights address the exact text written to disk, after normalisation, so the
            // paragraph list the reader splits out is the same one the weights describe.
            charWeights = ReadingWeights.encode(ReadingWeights.fromText(text))
        )

        if (book.coverPath == null) {
            val target = coverFileFor(id)
            fetchCover(book.title, book.author, target) { downloaded ->
                if (downloaded != null) {
                    mainHandler.post { onCoverDownloaded(book.copy(coverPath = downloaded)) }
                }
            }
        }
        return book
    }

    // ---- EPUB -------------------------------------------------------------------------

    private fun parseEpub(
        file: File,
        id: String,
        imageTag: String = "img",
        extractCoverArt: Boolean = true,
        /** Navigation-only reindex: never decode/write plates, never touch the cover. */
        navigationOnly: Boolean = false
    ): ParsedEbook {
        var title: String? = null
        var author: String? = null
        var cover: String? = null
        val html = mutableListOf<String>()
        val chapters = mutableListOf<Chapter>()
        val images = mutableListOf<BookImage>()
        val annotations = mutableListOf<AnnotatedText>()
        val imageCounter = IntArray(1)
        val savedByEntry = HashMap<String, SavedImageFile>()

        ZipFile(file).use { zip ->
            val entries = zip.entries().toList()
            val entriesByName = entries.associateBy { it.name }
            val entryNames = entries.map { it.name }
            var coverEntryName: String? = null
            var opfEntryName: String? = null
            var manifestImageHrefs: List<String> = emptyList()

            /**
             * Turns one XHTML document into paragraphs plus the images that sit between them.
             * Image anchors are recorded first, then Jsoup removes the elements that never hold
             * prose. The markers only exist here: the stored text never contains them.
             */
            fun extract(sourceHtml: String): Triple<EpubDocumentText, List<EpubImageRef>, AnnotatedText> {
                val result = extractEpubDocument(sourceHtml)
                return Triple(result.document, result.refs, result.annotation)
            }

            /** Saves every image of one document, anchored to the paragraph that follows it. */
            fun saveDocumentImages(
                document: EpubDocumentText,
                refs: List<EpubImageRef>,
                documentPath: String,
                paragraphStart: Int
            ) {
                if (navigationOnly || document.images.isEmpty()) return
                document.images.forEach { anchored ->
                    if (images.size >= MAX_INLINE_IMAGES) return@forEach
                    val ref = refs.getOrNull(anchored.refIndex) ?: return@forEach
                    val entryName = EpubPaths.findEntry(
                        entryNames = entryNames,
                        baseEntry = documentPath,
                        href = ref.src,
                        manifestHrefs = manifestImageHrefs,
                        opfEntry = opfEntryName
                    ) ?: return@forEach
                    // The cover artwork is shown on the shelf. Only its own front page is skipped;
                    // an inline use of the same plate in a chapter is a real illustration.
                    val coverDocument = coverEntryName != null &&
                        (documentPath.contains("cover", true) || documentPath.contains("titlepage", true))
                    if (coverDocument && entryName.equals(coverEntryName, ignoreCase = true)) return@forEach

                    val minEdge = if (ref.figure) 24 else ImageFiles.MIN_EDGE
                    val saved = saveEpubImage(
                        zip, entriesByName.getValue(entryName), id, imageCounter, savedByEntry,
                        imageTag, minEdge
                    ) ?: return@forEach
                    // An illustration at the end of a document belongs after its last paragraph,
                    // never above the first paragraph of the following chapter.
                    val atDocumentEnd = anchored.anchor >= document.paragraphs.size
                    val anchor = paragraphStart + anchored.anchor - if (atDocumentEnd) 1 else 0
                    images += BookImage(
                        path = saved.path,
                        paragraphIndex = anchor.coerceAtLeast(0),
                        placement = if (atDocumentEnd) ImagePlacement.After else ImagePlacement.Before,
                        width = saved.width,
                        height = saved.height,
                        alt = ref.alt
                    )
                }
            }

            entries.firstOrNull { it.name.endsWith(".opf", true) }?.let { opfEntry ->
                val opf = zip.getInputStream(opfEntry).use { it.bufferedReader().readText() }
                opfEntryName = opfEntry.name
                manifestImageHrefs = EpubPaths.manifestImageHrefs(opf)
                title = Regex("<dc:title[^>]*>([\\s\\S]*?)</dc:title>", RegexOption.IGNORE_CASE)
                    .find(opf)?.groupValues?.get(1)?.let(EpubText::plainText)
                author = Regex("<dc:creator[^>]*>([\\s\\S]*?)</dc:creator>", RegexOption.IGNORE_CASE)
                    .find(opf)?.groupValues?.get(1)?.let(EpubText::plainText)

                // Resolve the cover the way real EPUBs declare it: the OPF <metadata>
                // carries <meta name="cover" content="<manifest-id>"/> which maps, through
                // <manifest><item id=... href=... media-type=image/.../>, to the image file.
                // The item href is relative to the folder the OPF lives in inside the zip.
                val coverImageEntry = resolveOpfCover(entries, opfEntry, opf)
                coverEntryName = coverImageEntry?.name
                if (coverImageEntry != null && extractCoverArt) {
                    cover = extractCover(zip, coverImageEntry, id)
                }

                // EPUB reading order is defined by the OPF spine. Preserve that order and make
                // one selectable chapter for every readable spine document in this imported
                // book; the reader picker therefore reflects the book itself, not a fixed grid.
                val orderedDocuments = resolveSpineDocuments(entries, opfEntry, opf)
                val documentStarts = mutableMapOf<String, Int>()
                val documentSources = mutableMapOf<String, String>()
                var paragraphStart = 0
                orderedDocuments.forEach { entry ->
                    val sourceHtml = zip.getInputStream(entry).use { it.bufferedReader().readText() }
                    val (document, refs, annotation) = extract(sourceHtml)
                    annotations += annotation
                    if (document.paragraphs.isNotEmpty()) {
                        documentStarts[entry.name] = paragraphStart
                        documentSources[entry.name] = sourceHtml
                        html += document.paragraphs.joinToString("\n\n")
                        saveDocumentImages(document, refs, entry.name, paragraphStart)
                        paragraphStart += document.paragraphs.size
                    } else if (document.images.isNotEmpty()) {
                        // A plate page: no text, but the illustration still belongs to the book.
                        saveDocumentImages(document, refs, entry.name, paragraphStart)
                    }
                }

                val navigation = resolveEpubNavigation(zip, entries, opfEntry, opf)
                chapters += navigation.mapNotNull { point ->
                    val target = resolveNavigationTarget(point.href, documentStarts, documentSources)
                        ?: return@mapNotNull null
                    val chapterIndex = chapters.size
                    // A nav label of "001" or "chapter_04" carries no information. Try the
                    // document's own heading before settling for the generated "Chapter N".
                    val chapterTitle = when {
                        point.preserveLabel -> point.title
                        point.needsHeadingLookup -> {
                            val documentPath = navigationDocumentPath(point.href, documentStarts.keys)
                            val fromDocument = documentPath
                                ?.let { documentSources[it] }
                                ?.let { extractChapterTitle(it, chapterIndex) }
                            fromDocument?.takeIf { it.isNotBlank() } ?: point.title
                        }
                        else -> point.title
                    }
                    Chapter(chapterTitle, target, target, point.depth, point.navigationId)
                }.let { points ->
                    points.mapIndexed { index, chapter ->
                        val nextStart = points.drop(index + 1)
                            .firstOrNull { it.startParagraph > chapter.startParagraph }
                            ?.startParagraph
                            ?: paragraphStart
                        chapter.copy(endParagraph = (nextStart - 1).coerceAtLeast(chapter.startParagraph))
                    }
                }

                // A malformed/missing TOC still gets useful flat spine navigation.
                if (chapters.isEmpty()) {
                    orderedDocuments.forEachIndexed { index, entry ->
                        val start = documentStarts[entry.name] ?: return@forEachIndexed
                        val next = orderedDocuments.drop(index + 1)
                            .firstNotNullOfOrNull { documentStarts[it.name] }
                            ?: paragraphStart
                        chapters += Chapter(
                            title = extractChapterTitle(documentSources[entry.name].orEmpty(), index),
                            startParagraph = start,
                            endParagraph = (next - 1).coerceAtLeast(start),
                            navigationId = "spine:$index"
                        )
                    }
                }
            }

            // Fallback: no OPF or the OPF didn't name a cover — scan for an image whose
            // ZIP path looks like a cover (filename contains "cover"), then any image item
            // whose path mentions cover/front/title.
            if (cover == null && extractCoverArt) {
                val ofDir = opfDir(entries)
                val imageEntry = entries.firstOrNull {
                    !it.isDirectory && COVER_IMAGE_EXTS.any { e -> it.name.endsWith(e, true) } &&
                        (it.name.contains("cover", true) ||
                            (!ofDir.isNullOrEmpty() && ofDir.lowercase() !in it.name.lowercase() &&
                                requiresCoverHeuristic(it.name)))
                }
                if (imageEntry != null) cover = extractCover(zip, imageEntry, id)
            }

            // Malformed EPUB fallback: use archive order only when no readable OPF spine was
            // available. These entries still become real selectable chapters for this book.
            if (html.isEmpty()) {
                var paragraphStart = 0
                entries.filter(::isReadableEpubDocument).forEachIndexed { index, entry ->
                    val sourceHtml = zip.getInputStream(entry).use { it.bufferedReader().readText() }
                    val (document, refs, annotation) = extract(sourceHtml)
                    annotations += annotation
                    if (document.paragraphs.isNotEmpty()) {
                        html += document.paragraphs.joinToString("\n\n")
                        chapters += Chapter(
                            extractChapterTitle(sourceHtml, index),
                            paragraphStart,
                            paragraphStart + document.paragraphs.size - 1,
                            navigationId = "archive:$index"
                        )
                        saveDocumentImages(document, refs, entry.name, paragraphStart)
                        paragraphStart += document.paragraphs.size
                    }
                }
            }
        }

        val text = html.joinToString("\n\n")
        return ParsedEbook(
            rawText = text,
            title = title,
            author = author,
            coverPath = cover,
            chapters = chapters,
            images = clampImageAnchors(images, text),
            annotation = AnnotatedText.EMPTY.joined(annotations.filter { it.text.isNotEmpty() }),
            charWeights = ReadingWeights.encode(ReadingWeights.fromText(text))
        )
    }

    /**
     * Pulls one illustration out of the zip and saves a downsampled copy.
     *
     * The cache is keyed on the zip entry, so a book that shows the same plate twice writes one
     * file and points both anchors at it.
     */
    private fun saveEpubImage(
        zip: ZipFile,
        entry: ZipEntry,
        id: String,
        counter: IntArray,
        cache: MutableMap<String, SavedImageFile>,
        imageTag: String = "img",
        minEdge: Int = ImageFiles.MIN_EDGE
    ): SavedImageFile? {
        cache[entry.name]?.let { return it }
        val bytes = runCatching { zip.getInputStream(entry).use { it.readBytes() } }.getOrNull()
            ?: return null
        val saved = ImageFiles.decodeAndSave(
            bytes,
            File(booksDir, "$id-$imageTag-${counter[0]}"),
            minEdge = minEdge
        ) ?: return null
        counter[0]++
        cache[entry.name] = saved
        return saved
    }

    /** Moves an anchor past the last paragraph onto the end of the book. */
    private fun clampImageAnchors(images: List<BookImage>, text: String): List<BookImage> {
        if (images.isEmpty()) return emptyList()
        val total = splitParagraphs(text).size
        if (total <= 0) return emptyList()
        return images.map { image ->
            if (image.paragraphIndex >= total) {
                image.copy(paragraphIndex = total - 1, placement = ImagePlacement.After)
            } else {
                image
            }
        }
    }

    /** Resolve OPF manifest + spine into the exact readable document order of this EPUB. */
    private fun resolveSpineDocuments(
        entries: List<ZipEntry>,
        opfEntry: ZipEntry,
        opf: String
    ): List<ZipEntry> {
        val opfFolder = opfEntry.name.substringBeforeLast('/', missingDelimiterValue = "").let {
            if (it.isEmpty()) "" else "$it/"
        }
        val entriesByName = entries.associateBy { it.name }
        val manifest = mutableMapOf<String, Pair<String, String>>()
        Regex("<item\\b([^>]*)/?>", RegexOption.IGNORE_CASE).findAll(opf).forEach { match ->
            val attrs = match.groupValues[1]
            val itemId = EpubPaths.attribute(attrs, "id") ?: return@forEach
            val href = EpubPaths.attribute(attrs, "href") ?: return@forEach
            val properties = EpubPaths.attribute(attrs, "properties").orEmpty()
            manifest[itemId] = href to properties
        }
        return Regex("<itemref\\b([^>]*)/?>", RegexOption.IGNORE_CASE)
            .findAll(opf)
            .mapNotNull { match ->
                val itemId = EpubPaths.attribute(match.groupValues[1], "idref") ?: return@mapNotNull null
                val item = manifest[itemId] ?: return@mapNotNull null
                if (item.second.split(Regex("\\s+")).any { it.equals("nav", true) }) return@mapNotNull null
                val path = EpubPaths.resolve(opfFolder, item.first.substringBefore('#'))
                (entriesByName[path] ?: entriesByName[path.removePrefix("./")])
                    ?.takeIf(::isReadableEpubDocument)
            }
            .distinctBy { it.name }
            .toList()
    }

    /** Resolve and parse the EPUB-authored TOC: EPUB 3 nav first, then EPUB 2 NCX. */
    private fun resolveEpubNavigation(
        zip: ZipFile,
        entries: List<ZipEntry>,
        opfEntry: ZipEntry,
        opf: String
    ): List<EpubNavigationPoint> {
        val opfFolder = opfEntry.name.substringBeforeLast('/', missingDelimiterValue = "").let {
            if (it.isEmpty()) "" else "$it/"
        }
        val entriesByName = entries.associateBy { it.name }
        val manifest = mutableMapOf<String, Triple<String, String, String>>()
        Regex("<item\\b([^>]*)/?>", RegexOption.IGNORE_CASE).findAll(opf).forEach { match ->
            val attrs = match.groupValues[1]
            val itemId = EpubPaths.attribute(attrs, "id") ?: return@forEach
            manifest[itemId] = Triple(
                EpubPaths.attribute(attrs, "href").orEmpty(),
                EpubPaths.attribute(attrs, "media-type").orEmpty(),
                EpubPaths.attribute(attrs, "properties").orEmpty()
            )
        }

        fun entryFor(href: String): ZipEntry? {
            val path = EpubPaths.resolve(opfFolder, decodeEpubHref(href).substringBefore('#'))
            return entriesByName[path] ?: entriesByName[path.removePrefix("./")]
        }

        val navItem = manifest.values.firstOrNull { item ->
            item.third.split(Regex("\\s+")).any { it.equals("nav", true) }
        }
        val navEntry = navItem?.first?.let(::entryFor)
            ?: entries.firstOrNull { it.name.endsWith("nav.xhtml", true) }
        fun normalizePoints(points: List<EpubNavigationPoint>, entry: ZipEntry) = points.map { point ->
            point.copy(href = EpubPaths.resolveNavigation(entry.name, point.href))
        }

        val fromNav = navEntry?.let { entry ->
            val points = runCatching {
                zip.getInputStream(entry).bufferedReader().use {
                    EpubNavigationParser.parseNavDocument(it.readText())
                }
            }.getOrDefault(emptyList())
            normalizePoints(points, entry)
        }.orEmpty()

        val ncxId = Regex("<spine\\b([^>]*)>", RegexOption.IGNORE_CASE)
            .find(opf)?.groupValues?.get(1)?.let { EpubPaths.attribute(it, "toc") }
        val ncxEntry = ncxId?.let { manifest[it]?.first }?.let(::entryFor)
            ?: manifest.values.firstOrNull { it.second.equals("application/x-dtbncx+xml", true) }
                ?.first?.let(::entryFor)
            ?: entries.firstOrNull { it.name.endsWith("toc.ncx", true) }
        val fromNcx = ncxEntry?.let { entry ->
            val points = runCatching {
                zip.getInputStream(entry).bufferedReader().use {
                    EpubNavigationParser.parseNcx(it.readText())
                }
            }.getOrDefault(emptyList())
            normalizePoints(points, entry)
        }.orEmpty()

        // Dual-TOC EPUBs are common: converters leave an EPUB 3 nav with only top-level
        // wrappers and an older NCX with the full hierarchy (or the other way around).
        // Parse both, keep the richer tree, and break ties in favour of the EPUB 3 nav.
        fun richness(points: List<EpubNavigationPoint>): Pair<Int, Int> =
            points.size to (points.maxOfOrNull { it.depth }?.plus(1) ?: 0)

        val navRichness = richness(fromNav)
        val ncxRichness = richness(fromNcx)
        val ncxRicher = ncxRichness.first > navRichness.first ||
            (ncxRichness.first == navRichness.first && ncxRichness.second > navRichness.second)
        return when {
            fromNcx.isEmpty() -> fromNav
            fromNav.isEmpty() -> fromNcx
            ncxRicher -> fromNcx
            else -> fromNav
        }
    }

    private fun resolveNavigationTarget(
        href: String,
        documentStarts: Map<String, Int>,
        documentSources: Map<String, String>
    ): Int? {
        val decoded = decodeEpubHref(href)
        val path = decoded.substringBefore('#').removePrefix("./")
        val documentPath = documentStarts.keys.firstOrNull { it == path }
            ?: documentStarts.keys.firstOrNull { it.equals(path, true) }
            ?: return null
        val documentStart = documentStarts.getValue(documentPath)
        val fragment = decoded.substringAfter('#', "").takeIf { it.isNotBlank() } ?: return documentStart
        val source = documentSources[documentPath].orEmpty()
        // Match a real id/name attribute, not a suffix such as data-id. This covers headings,
        // paragraphs, wrapping section/div/article elements, empty <a id="..."/> markers,
        // <a name="..."> and inline <span id="..."/> anchors.
        val anchor = Regex(
            "<[^>]+\\s(?:id|name)\\s*=\\s*[\"']${Regex.escape(fragment)}[\"'][^>]*>",
            RegexOption.IGNORE_CASE
        ).find(source) ?: return documentStart
        // Markers are not paragraphs in the stored text, so measure the prefix without them.
        val prefix = EpubImages.stripMarkers(source.substring(0, anchor.range.first))
        val paragraphsBeforeAnchor = splitParagraphs(normalizeText(EpubText.toText(prefix))).size
        return documentStart + paragraphsBeforeAnchor
    }

    /** Finds which spine document an authored navigation href points at. */
    private fun navigationDocumentPath(href: String, documentPaths: Set<String>): String? {
        val path = decodeEpubHref(href).substringBefore('#').removePrefix("./")
        return documentPaths.firstOrNull { it == path }
            ?: documentPaths.firstOrNull { it.equals(path, ignoreCase = true) }
    }

    private fun decodeEpubHref(href: String): String = EpubPaths.decode(href)

    private fun isReadableEpubDocument(entry: ZipEntry): Boolean =
        !entry.isDirectory && (entry.name.endsWith(".xhtml", true) ||
            entry.name.endsWith(".html", true) || entry.name.endsWith(".htm", true))

    /**
     * Best-effort chapter name for a spine document that has no TOC entry.
     *
     * Publishers put the chapter name in different places, so Jsoup reads them in order of how
     * likely they are to be the real heading: an `<h1>`–`<h3>`, the document `<title>`, then the
     * first `<h4>`–`<h6>`. A `<title>` is often the book name rather than the chapter name, so
     * it is only used when there is no heading at all.
     */
    private fun extractChapterTitle(html: String, index: Int): String {
        // "Chapter 001" is no better than "001". Skip ids and bare numbers; keep the first
        // heading that actually names something.
        EpubText.headingCandidates(html)
            .firstOrNull { !ChapterTitles.isPlaceholder(it) }
            ?.let { return ChapterTitles.normalize(it, index) }
        return "Chapter ${index + 1}"
    }

    /**
     * Returns the ZIP entry holding the EPUB cover image per the OPF manifest, or null.
     * Honors <meta name="cover" content="...id"/> -> <item id> href; otherwise falls back to
     * whichever image manifest item looks like a cover.
     */
    private fun resolveOpfCover(
        entries: List<ZipEntry>,
        opfEntry: ZipEntry,
        opf: String
    ): ZipEntry? {
        val manifestId = Regex("<meta[^>]*name=[\"']cover[\"'][^>]*content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .find(opf)?.groupValues?.get(1)
            ?: Regex("<meta[^>]*content=[\"']([^\"']+)[\"'][^>]*name=[\"']cover[\"']", RegexOption.IGNORE_CASE)
                .find(opf)?.groupValues?.get(1)

        // Directory of the OPF within the zip, used to resolve relative hrefs.
        val opfFolder = opfEntry.name.substringBeforeLast('/', missingDelimiterValue = "").let {
            if (it.isEmpty()) "" else "$it/"
        }
        val byName = entries.associateBy { it.name }

        // Preferred: a manifest <item> whose href targets an image; track (href-lower, zipEntry).
        val imageItems = mutableListOf<Pair<String, ZipEntry>>()
        Regex("<item\\b([^>]*)/?>", RegexOption.IGNORE_CASE).findAll(opf).forEach { m ->
            val attrs = m.groupValues[1]
            val iid = Regex("id=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)
            val href = Regex("href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)
            val media = Regex("media-type=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)
            if (iid == null || href == null) return@forEach
            if (!(media?.startsWith("image/") == true) &&
                COVER_IMAGE_EXTS.none { href.lowercase().endsWith(it) }) return@forEach
            val resolvedPath = EpubPaths.resolve(opfFolder, href)
            val entry = byName[resolvedPath] ?: byName[resolvedPath.removePrefix("./")]
            if (entry == null) return@forEach
            if (manifestId != null && iid.equals(manifestId, ignoreCase = true)) {
                // Exact OPF-declared cover wins immediately.
                return entry
            }
            imageItems += href.lowercase() to entry
        }

        if (imageItems.isEmpty()) return null

        // No exact manifest-declared cover: prefer paths suggesting a cover.
        val hint = Regex("(cover|front|title|jacket)", RegexOption.IGNORE_CASE)
        return imageItems.firstOrNull { hint.containsMatchIn(it.first) }?.second
            ?: imageItems.first().second
    }

    /** Directory of the first OPF entry within the zip, with trailing slash, or null if none. */
    private fun opfDir(entries: List<ZipEntry>): String? =
        entries.firstOrNull { it.name.endsWith(".opf", true) }?.name
            ?.substringBeforeLast('/', missingDelimiterValue = "")
            ?.takeIf { it.isNotEmpty() }

    private fun requiresCoverHeuristic(name: String): Boolean =
        COVER_IMAGE_EXTS.any { name.lowercase().endsWith(it) } &&
            (name.contains("cover", true) || name.contains("front", true) ||
                name.contains("jacket", true) || name.contains("title", true))

    /** Pulls an image entry out of the zip, jpeg-converts it, and returns the saved cover path. */
    private fun extractCover(zip: ZipFile, entry: java.util.zip.ZipEntry, id: String): String? {
        val raw = File(booksDir, "$id-cover.${entry.name.substringAfterLast('.')}")
        return try {
            zip.getInputStream(entry).use { input -> raw.outputStream().use { input.copyTo(it) } }
            val jpeg = jpegConvert(raw)
            if (jpeg != null) { raw.delete(); jpeg.absolutePath }
            else raw.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    // ---- covers -----------------------------------------------------------------------

    private fun coverFileFor(id: String): File = File(booksDir, "$id-cover.jpg")

    /** Decodes any image file and rewrites as a compact JPEG; null when undecodable. */
    private fun jpegConvert(file: File): File? = runCatching {
        val src = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        val out = File(booksDir, "${UUID.randomUUID()}-cover.jpg")
        out.outputStream().use { src.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        src.recycle()
        out
    }.getOrNull()

    /** Google Books cover lookup by title+author. Callback on a background thread. */
    private fun fetchCoverUrl(title: String, author: String, onResult: (String?) -> Unit) {
        val query = "intitle:${title}" + (if (author.isNotBlank()) "+inauthor:$author" else "")
        Thread {
            val url = "https://www.googleapis.com/books/v1/volumes?q=${Uri.encode(query)}&maxResults=1&printType=books"
            val result = runCatching {
                val conn = URL(url).openConnection() as HttpURLConnection
                try {
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    Regex("\"thumbnail\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)
                        ?.replace("\\u0026", "&")
                        ?.replace("http://", "https://")
                        ?.replace("&edge=curl", "")
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            onResult(result)
        }.start()
    }

    /** Fetches + downloads the cover into [target]; reports its absolute path or null. */
    private fun fetchCover(title: String, author: String, target: File, onDone: (String?) -> Unit) {
        fetchCoverUrl(title, author) { thumbUrl ->
            val path = thumbUrl?.let { downloadCover(it, target) }
            onDone(path)
        }
    }

    private fun downloadCover(url: String, target: File): String? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "G-Book/1.0")
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size < 512) return null
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            target.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bmp.recycle()
            if (target.exists() && target.length() > 100) target.absolutePath else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private companion object {
        const val TAG = "GBookStore"
        const val PREFS = "gbook"
        /** Bumped when persisted paragraph indexes need remapping onto a new splitter. */
        const val SESSION_COUNT = "session_count"
        const val PARAGRAPH_PARSER_VERSION = "paragraph_parser_version"
        const val PARAGRAPH_PARSER_VERSION_CURRENT = 2
        /** Bumped when a library imported before the placeholder filter needs its text cleaned. */
        const val PLACEHOLDER_TEXT_VERSION = "placeholder_text_version"
        const val PLACEHOLDER_TEXT_VERSION_CURRENT = 1
        /** Bumped when a library imported before the Jsoup extractor needs its text repaired. */
        const val TEXT_CLEANUP_VERSION = "text_cleanup_version"
        const val TEXT_CLEANUP_VERSION_CURRENT = 1
        /** Bumped when stored EPUBs need a one-time pass for block quotes and inline emphasis. */
        const val SEMANTIC_STYLE_VERSION = "semantic_style_version"
        const val SEMANTIC_STYLE_VERSION_CURRENT = 1
        /** Bumped when stored EPUBs need the scene-break, list and footnote text pass. */
        const val EPUB_LAYOUT_VERSION = "epub_layout_version"
        const val EPUB_LAYOUT_VERSION_CURRENT = 1
        /** Bumped when stored EPUBs need illustrations and CAPTION roles repaired in place. */
        const val ILLUSTRATION_CAPTION_VERSION = "illustration_caption_version"
        const val ILLUSTRATION_CAPTION_VERSION_CURRENT = 1
        /** Bumped when stored EPUBs need a universal TOC reindex and character weights. */
        const val EPUB_NAVIGATION_VERSION = "epub_navigation_version"
        const val EPUB_NAVIGATION_VERSION_CURRENT = 1
        /** Guards the one background migration across every store instance in this process. */
        val LIBRARY_MIGRATION_STARTED = AtomicBoolean(false)
        /** Single daemon thread for preference checks and library snapshots, never the UI thread. */
        val STARTUP_EXECUTOR = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "gbook-store-startup").apply { isDaemon = true }
        }
        /** Coordinates whole-library reads/writes made by the activity and playback service. */
        val BOOKS_LOCK = Any()
        /** Bound on inline illustrations per book, so a plate-heavy import cannot run away. */
        const val MAX_INLINE_IMAGES = 150
        val COVER_IMAGE_EXTS = listOf(".jpg", ".jpeg", ".png", ".webp")
    }
}

/** Normalizes persisted slider values to the strict half-step contract used by the UI. */
private fun Float.nearestQuarter(): Float = kotlin.math.round(this * 4f) / 4f
