package id.gerry.gbook.ui.library

import id.gerry.gbook.Book
import id.gerry.gbook.chapterProgress

/**
 * Pure formatting rules for the Book Details sheet.
 *
 * These live outside the composable for one reason: the sheet's failure mode is silent. A value
 * that is quietly ellipsized still *looks* like a value, so nothing catches it until a reader
 * notices their book is called "The Keybo…". Keeping the rules here lets the JVM tests assert
 * that no field is ever shortened and that wrapping only ever happens between words.
 */

/** One label/value pair in the details sheet. */
internal data class DetailItem(val label: String, val value: String)

/**
 * Collapses every run of whitespace to a single space and trims the ends.
 *
 * EPUB metadata routinely arrives with newlines and double spaces inside a title or an author
 * list. Left alone, those newlines force a hard line break in the middle of a field, which is
 * how a two-line author name ends up looking like two different people.
 */
internal fun normaliseDetailText(raw: String): String =
    raw.replace(Regex("\\s+"), " ").trim()

/**
 * The rows the details sheet shows, in display order.
 *
 * Every value is normalised and guaranteed non-blank, so the sheet never renders an empty gap
 * where a label sits alone. The chapter count comes from [chapterProgress] rather than the raw
 * table of contents, which is the same count the reader, Stats, the notification and the share
 * cards report.
 */
internal fun bookDetailItems(book: Book): List<DetailItem> = listOf(
    DetailItem("Category", normaliseDetailText(book.category.label).ifBlank { "Reading" }),
    DetailItem("Format", normaliseDetailText(book.format).ifBlank { "Unknown" }),
    DetailItem(
        "Progress",
        if (book.finished) "Finished" else "${book.progressPercent}% complete"
    ),
    DetailItem(
        "Chapters",
        if (book.chapters.isEmpty()) {
            "No table of contents"
        } else {
            chapterProgress(book).count.toString()
        }
    )
)

/** Extra characters a label needs on top of its own width before the value starts. */
private const val LabelGapChars = 3

/**
 * Splits [text] into lines of at most [maxChars] characters, breaking only between words.
 *
 * A word longer than the column is left intact and allowed to overflow its line. That is
 * deliberate: breaking it is exactly the "keybo / ard" artefact this release removes, and an
 * intact word that runs slightly past the column reads far better than a word cut in half.
 */
internal fun wrapAtWordBoundaries(text: String, maxChars: Int): List<String> {
    val limit = maxChars.coerceAtLeast(1)
    val clean = normaliseDetailText(text)
    if (clean.isEmpty()) return listOf("")
    val lines = mutableListOf<String>()
    var current = StringBuilder()
    clean.split(' ').forEach { word ->
        when {
            current.isEmpty() -> current.append(word)
            current.length + 1 + word.length <= limit -> current.append(' ').append(word)
            else -> {
                lines += current.toString()
                current = StringBuilder(word)
            }
        }
    }
    if (current.isNotEmpty()) lines += current.toString()
    return lines
}

/**
 * True when a label and its value cannot share one line without squeezing each other.
 *
 * The details sheet uses this to stack the label above the value instead of shrinking the font or
 * clipping either side. [availableChars] is the row's usable width in characters; the estimate is
 * generous, because a wrong guess here only changes which of two non-truncating layouts is used.
 */
internal fun detailRowStacks(label: String, value: String, availableChars: Int): Boolean {
    if (availableChars <= 0) return true
    val labelChars = label.length + LabelGapChars
    // A label that eats a third of the row leaves the value a column too narrow to read.
    if (labelChars * 3 > availableChars) return true
    val valueChars = (availableChars - labelChars).coerceAtLeast(1)
    return wrapAtWordBoundaries(value, valueChars).size > 2
}
