package id.gerry.gbook.ui.library

import id.gerry.gbook.Book
import id.gerry.gbook.chapterProgress
import id.gerry.gbook.progressStatusLabel
import id.gerry.gbook.ratingReadout

/**
 * Pure formatting rules for the Book Details sheet.
 *
 * These live outside the composable for one reason: the sheet's failure mode is silent. A label
 * broken into "Catego / ry" still looks like a label, so nothing catches it until a reader notices
 * their metadata is unreadable. Keeping the rules here lets the JVM tests assert that no field is
 * ever shortened and that the sheet's spacing keeps up with the system font scale.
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
 *
 * The labels are deliberately single words. The sheet stacks each label above its value and gives
 * both the full width of the sheet, so a label can only ever wrap between words, and a label with
 * no spaces can never wrap at all. That is the property the v1.1.7 tests pin.
 */
internal fun bookDetailItems(book: Book): List<DetailItem> = listOfNotNull(
    DetailItem("Category", normaliseDetailText(book.category.label).ifBlank { "Reading" }),
    DetailItem("Format", normaliseDetailText(book.format).ifBlank { "Unknown" }),
    DetailItem("Progress", progressStatusLabel(book)),
    ratingReadout(book.rating)?.let { DetailItem("Rating", it) },
    DetailItem(
        "Chapters",
        if (book.chapters.isEmpty()) {
            "No table of contents"
        } else {
            chapterProgress(book).count.toString()
        }
    )
)

/**
 * The spacing of the details sheet at one font scale.
 *
 * One spec drives the composable and the JVM tests, so a change to the spacing cannot quietly
 * break the clearance guarantee. All values are in dp.
 */
internal data class DetailLayoutSpec(
    val labelGapDp: Float,
    val itemGapDp: Float,
    val footerClearanceDp: Float
)

/**
 * Spacing for [fontScale].
 *
 * A fixed gap that reads as separation at 1x closes up into one block at 1.5x, because the text
 * grew and the gap did not. Scaling the gap keeps the grouping obvious, and the ceiling stops a
 * 2x system setting from turning the sheet into four islands. The footer clearance grows too: it
 * is the room between the last value and the fixed Close button, and it has to keep up with the
 * height of a value that now wraps onto more lines.
 */
internal fun detailLayout(fontScale: Float): DetailLayoutSpec {
    val scale = fontScale.coerceIn(1f, MaxDetailFontScale)
    return DetailLayoutSpec(
        labelGapDp = 4f,
        itemGapDp = 20f * scale,
        footerClearanceDp = 28f * scale
    )
}

/** Upper bound on how far the sheet's spacing follows the system font scale. */
internal const val MaxDetailFontScale = 2f
