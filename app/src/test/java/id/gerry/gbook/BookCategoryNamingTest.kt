package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the v0.7.5 category naming standard.
 *
 * Two things are being protected here:
 *
 *  1. **One name per category, everywhere.** The Library tabs used to say "Reading" / "To Read"
 *     while the long-press menu said "Currently Reading" / "Want to Read". The same category
 *     having two names is what caused "Currently Rea..." truncation and "Want to R / ead"
 *     wrapping. Now [BookCategory.label] is the single source of truth and [shortLabel] matches
 *     it, so the two cannot drift apart again.
 *
 *  2. **Backward compatibility.** The enum constant *names* are part of the on-disk format — the
 *     books JSON stores `category.name` — so they must not change. The legacy *display* labels
 *     are still accepted by [BookCategory.fromName], because a books JSON written by an older
 *     build may contain them, and a category that failed to resolve would silently move the
 *     book to the wrong tab.
 */
class BookCategoryNamingTest {

    @Test
    fun labelAndShortLabelAreIdenticalSoTheTwoCannotDrift() {
        BookCategory.entries.forEach { category ->
            assertEquals(
                "Category ${category.name} has two different display names",
                category.label,
                category.shortLabel
            )
        }
    }

    @Test
    fun theStandardNamesAreReadingToReadAndFinished() {
        assertEquals("Reading", BookCategory.CurrentlyReading.label)
        assertEquals("To Read", BookCategory.WantToRead.label)
        assertEquals("Finished", BookCategory.Finished.label)
    }

    @Test
    fun theStandardNamesAreShortEnoughNotToWrapOrTruncate() {
        // The tab row fits "Reading · 12" across three tabs on a phone, and the long-press menu
        // prepends "Move to ". These are the longest forms that can appear anywhere.
        BookCategory.entries.forEach { category ->
            val tabLabel = "${category.label} · 999"
            assertTrue(
                "Tab label too long for a phone tab row: '$tabLabel'",
                tabLabel.length <= 14
            )
            val menuLabel = "Move to ${category.label}"
            assertTrue(
                "Menu label too long, would wrap or truncate: '$menuLabel'",
                menuLabel.length <= 16
            )
        }
    }

    @Test
    fun fromNameResolvesTheCurrentLabel() {
        assertEquals(BookCategory.CurrentlyReading, BookCategory.fromName("Reading"))
        assertEquals(BookCategory.WantToRead, BookCategory.fromName("To Read"))
        assertEquals(BookCategory.Finished, BookCategory.fromName("Finished"))
    }

    @Test
    fun fromNameStillResolvesLegacyDisplayLabels() {
        // Books JSON written before v0.7.5 could store the old display labels.
        assertEquals(BookCategory.CurrentlyReading, BookCategory.fromName("Currently Reading"))
        assertEquals(BookCategory.WantToRead, BookCategory.fromName("Want to Read"))
    }

    @Test
    fun fromNameResolvesTheEnumConstantNameWhichIsTheOnDiskFormat() {
        // This is what the books JSON actually stores (b.category.name). Renaming a constant
        // would orphan every saved book, so this test fails loudly if one is ever changed.
        assertEquals(BookCategory.CurrentlyReading, BookCategory.fromName("CurrentlyReading"))
        assertEquals(BookCategory.WantToRead, BookCategory.fromName("WantToRead"))
        assertEquals(BookCategory.Finished, BookCategory.fromName("Finished"))
    }

    @Test
    fun fromNameIsCaseAndWhitespaceTolerant() {
        assertEquals(BookCategory.CurrentlyReading, BookCategory.fromName("  reading "))
        assertEquals(BookCategory.WantToRead, BookCategory.fromName("TO READ"))
    }

    @Test
    fun anUnknownOrMissingCategoryFallsBackToReadingRatherThanFailing() {
        assertEquals(BookCategory.CurrentlyReading, BookCategory.fromName(null))
        assertEquals(BookCategory.CurrentlyReading, BookCategory.fromName(""))
        assertEquals(BookCategory.CurrentlyReading, BookCategory.fromName("Nonsense"))
    }

    @Test
    fun everyCategoryResolvesToItselfRoundTrip() {
        BookCategory.entries.forEach { category ->
            assertEquals(category, BookCategory.fromName(category.name))
            assertEquals(category, BookCategory.fromName(category.label))
            assertNotEquals(null, category.label)
        }
    }
}
