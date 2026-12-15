package id.gerry.gbook

/**
 * Single exported book model. Immutable data class persisted as JSON via GBookStore.
 * Faithful to the v0.3.0 monolith (id.gerry.gbook.Book).
 *
 * @property chapters Optional list of chapter titles mapped to paragraph indexes, used for
 *   reader chapter navigation. When non-empty, [currentChapterIndex] can be derived.
 */
/**
 * Library category for organisational grouping. Existing books imported before v0.7.0 are
 * migrated: finished books become [Finished], any book with reading progress becomes
 * [CurrentlyReading], and the rest become [WantToRead].
 *
 * ## Naming
 * The category has exactly ONE display name, [label], used everywhere the app shows a category:
 * the Library tabs, the long-press "move to" menu, the details sheet, the import dialog. The
 * tabs and the menu used to disagree ("Reading" vs "Currently Reading", "To Read" vs
 * "Want to Read"), which meant the same category had two names depending on where you met it.
 *
 * [shortLabel] still exists for the tab row, where "Reading · 3" needs to be short enough to
 * fit three across a phone — but it now differs from [label] only by whitespace/case, never by
 * wording, so the two can never drift apart again.
 *
 * ## Persistence
 * [name] is what gets written to the books JSON (`b.category.name`), and the enum constant
 * names are part of the on-disk format — renaming a constant would orphan every saved book.
 * Only [label] and [shortLabel] are display strings and are safe to change.
 * [fromName] accepts legacy label spellings so older JSON files still resolve.
 */
enum class BookCategory(val label: String, val shortLabel: String) {
    CurrentlyReading("Reading", "Reading"),
    WantToRead("To Read", "To Read"),
    Finished("Finished", "Finished");

    companion object {
        /**
         * Resolves a category from a persisted value.
         *
         * Accepts the enum constant name (the on-disk format), the current label, and the legacy
         * labels used before v0.7.5 ("Currently Reading", "Want to Read"). The legacy spellings
         * are kept deliberately: they may still appear in books JSON written by an older build,
         * and a category that fails to resolve would silently move the book to a different tab.
         */
        fun fromName(name: String?): BookCategory {
            if (name.isNullOrBlank()) return CurrentlyReading
            val key = name.trim()
            entries.firstOrNull { it.name == key }?.let { return it }
            entries.firstOrNull { it.label == key }?.let { return it }
            entries.firstOrNull { it.shortLabel == key }?.let { return it }
            // Legacy display labels from before the names were standardised.
            return when (key.lowercase()) {
                "currently reading", "reading" -> CurrentlyReading
                "want to read", "to read", "wanttoread" -> WantToRead
                "finished", "complete", "completed" -> Finished
                else -> CurrentlyReading
            }
        }
    }
}

/**
 * An illustration embedded in the running text.
 *
 * Images are anchored to a paragraph rather than inserted as their own list row. That keeps the
 * LazyColumn item index equal to the paragraph index, which every other part of the reader
 * depends on: the TTS follower, the restored position, chapter jumps, selection geometry and
 * progress. An image is drawn above or below its anchor paragraph's text, which is exactly where
 * it sits in the book.
 *
 * @property path absolute path of the extracted image file
 * @property paragraphIndex paragraph the image is attached to
 * @property placement whether it is drawn before or after that paragraph
 * @property width intrinsic pixel width, used for the aspect ratio before the bitmap loads
 * @property height intrinsic pixel height
 * @property alt text from the source document, used as a description
 */
data class BookImage(
    val path: String,
    val paragraphIndex: Int,
    val placement: ImagePlacement = ImagePlacement.Before,
    val width: Int = 0,
    val height: Int = 0,
    val alt: String = ""
) {
    /** Width divided by height, or a neutral 3:2 when the size was never recorded. */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height.toFloat() else ImageSampling.FALLBACK_RATIO

    /**
     * True when the stored file carries an alpha channel.
     *
     * [ImageFiles.write] saves every opaque plate as JPEG and every plate with transparency as
     * PNG, so the extension is the persisted alpha flag. Deriving it here keeps old backups and
     * SharedPreferences records compatible: no new field is needed for a wash to be correct.
     */
    val hasTransparency: Boolean
        get() = path.endsWith(".png", ignoreCase = true)
}

/** Where an image sits relative to its anchor paragraph. */
enum class ImagePlacement { Before, After }

/** Lowest selectable rating: one star out of five. */
internal const val MinRating = 0.5f

/** Highest selectable rating. */
internal const val MaxRating = 5f

/** Every rating is a whole or half star; there is no quarter-step state. */
internal const val RatingStep = 0.5f

/**
 * Normalises a rating to a whole or half star between [MinRating] and [MaxRating].
 *
 * Null means unrated. A non-positive value is treated as unrated so an old JSON file that wrote
 * `0` for "no rating" cannot turn into a one-star review. Everything else snaps to the nearest
 * half star and is then clamped, so a corrupt `9.7` becomes five stars rather than breaking the
 * share card.
 */
internal fun snapRating(value: Float?): Float? {
    if (value == null || value.isNaN() || value.isInfinite() || value <= 0f) return null
    val steps = Math.round(value / RatingStep).toFloat()
    return (steps * RatingStep).coerceIn(MinRating, MaxRating)
}

/** Compact score for a share card or details sheet, e.g. `4.5` or `5`. Locale-free by design. */
internal fun ratingScore(value: Float?): String? {
    val rating = snapRating(value) ?: return null
    val whole = rating.toInt()
    val half = ((rating - whole) * 10f).toInt()
    return if (half == 0) "$whole" else "$whole.$half"
}

/** Full readout for the rating control, e.g. `4.5 / 5`. */
internal fun ratingReadout(value: Float?): String? =
    ratingScore(value)?.let { "$it / 5" }

/**
 * Numeric label drawn beside the gold stars on the finished share card, e.g. `4/5` or `4.5/5`.
 *
 * Both the Canvas exporter and the Compose preview use this one formatter, so the score cannot
 * read `4.5` in one and `4.5/5` in the other. It snaps through [ratingScore], so an old or corrupt
 * stored value still produces a valid label.
 */
internal fun ratingCardScore(value: Float?): String? =
    ratingScore(value)?.let { "$it/5" }

/** Only EPUB books can be imported since v1.1.0. The extension check is the real gate. */
internal val SUPPORTED_IMPORT_EXTENSIONS = setOf("epub")

/**
 * True when a picked file name is an EPUB. Kept as a pure function so the import rule can be
 * tested without an Android runtime, and so the picker and the store use the same definition.
 */
internal fun isSupportedImportName(displayName: String?): Boolean =
    displayName?.substringAfterLast('.', "")?.lowercase() in SUPPORTED_IMPORT_EXTENSIONS

/**
 * True when a saved library entry was imported as an EPUB.
 *
 * Books from v1.0.2 and earlier may still carry a PDF, TXT or HTML entry. Those entries are
 * hidden from every surface that reads [GBookStore.books], while the underlying JSON and all
 * EPUB progress are left alone. Accepting the legacy MIME spelling costs nothing and protects
 * entries written by an early build that stored the type instead of the short format name.
 */
internal fun isEpubLibraryBook(book: Book): Boolean {
    val format = book.format.trim()
    return format.equals("EPUB", ignoreCase = true) ||
        format.equals("application/epub+zip", ignoreCase = true)
}

/** Saved entries that G-Book v1.1.0 can open, in their stored order. */
internal fun epubLibraryBooks(books: List<Book>): List<Book> = books.filter(::isEpubLibraryBook)

data class Book(
    val id: String,
    val title: String,
    val author: String,
    val format: String,
    val textPath: String,
    val coverPath: String?,
    val currentParagraph: Int = 0,
    /** Flat sentence index used by TTS; -1 means an older save without sentence precision. */
    val currentSentence: Int = -1,
    /** Pixel offset of [currentParagraph] from the top of the reader viewport. */
    val paragraphScrollOffset: Int = 0,
    val paragraphCount: Int = 1,
    val finished: Boolean = false,
    val listeningMs: Long = 0L,
    val lastReadAt: Long = 0L,
    val chapters: List<Chapter> = emptyList(),
    /** Last explicitly selected authored TOC entry; disambiguates shared parent/child anchors. */
    val currentChapterId: String? = null,
    /** Library tab this book lives in. Defaults to CurrentlyReading for legacy saves. */
    val category: BookCategory = BookCategory.CurrentlyReading,
    /** Illustrations embedded in the text, in reading order. Empty for books without images. */
    val images: List<BookImage> = emptyList(),
    /** Review the reader last wrote for this book, shown on the finished share card. */
    val review: String? = null,
    /** Last highlighted passage the reader shared from this book. */
    val savedQuote: String? = null,
    /** Optional whole- or half-star rating, 0.5 to 5.0. Null means the book is unrated. */
    val rating: Float? = null,
    /** Compact run-length paragraph roles (B body, H heading, Q quote, S scene break, L list, C caption). */
    val paragraphStyles: String = "",
    /** Compact per-paragraph character ranges for italics and bold. */
    val inlineSpans: String = "",
    /** Display-only list markers, one pipe-separated value per stored paragraph. */
    val listMarkers: String = "",
    /**
     * Cached character count per stored paragraph, comma separated.
     *
     * Computed once at import (or by the one-time library pass) from the extracted text, so
     * reading progress never has to read a file or parse the book while the page is scrolling.
     * An empty value means an old record, which falls back to spine-weight interpolation.
     */
    val charWeights: String = ""
) {
    /** 0..1 progress from the application's shared reading-progress calculation. */
    val progress: Float
        get() = readingProgress(this).fraction

    /** Display percentage from the same calculation used by Reader, Stats, Share and playback. */
    val progressPercent: Int
        get() = readingProgress(this).percent
}

/** Reader navigation entry, including its authored depth in the EPUB table of contents. */
data class Chapter(
    val title: String,
    val startParagraph: Int,
    val endParagraph: Int,
    val depth: Int = 0,
    /** Stable hierarchy path from the EPUB navigation document, or a fallback source id. */
    val navigationId: String = ""
) {
    val isSingleParagraph: Boolean get() = endParagraph <= startParagraph
}
