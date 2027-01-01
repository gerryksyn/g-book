package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Legacy single-file EPUB table of contents and `#fragment` anchor resolution.
 *
 * Every fixture is synthetic markup invented for this test: a title page followed by roman
 * chapters using the anchor shapes converters leave behind (`<a name>`, empty `<a id>`, `id` on a
 * heading or wrapper, `<hgroup id>`, `xml:id`). No real book text or identifier is used.
 */
class LegacyEpubTocAnchorsTest {

    private val romans = listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

    /** Title page plus ten roman chapters, each with a different legacy anchor shape. */
    private fun legacyBook(): String = buildString {
        append("<html><body>")
        append("<div id=\"titlepage\"><h1>The Lantern Atlas</h1><p>A synthetic fixture.</p></div>")
        append("<p>This edition exists only for testing.</p>")
        romans.forEachIndexed { index, numeral ->
            val n = index + 1
            when (index % 5) {
                0 -> append("<h2><a id=\"ch$n\"></a>$numeral</h2>")
                1 -> append("<h2><a name=\"ch$n\"></a>$numeral</h2>")
                2 -> append("<h2 id=\"ch$n\">$numeral</h2>")
                3 -> append("<div id=\"ch$n\"><h2>$numeral</h2></div>")
                else -> append("<hgroup id=\"ch$n\"><h2>$numeral</h2><p>Part $numeral</p></hgroup>")
            }
            append("<p>Opening paragraph of chapter $n.</p>")
            append("<p>Closing paragraph of chapter $n.</p>")
        }
        append("</body></html>")
    }

    private fun ncx(entries: List<Pair<String, String>>): List<EpubNavigationPoint> {
        val points = entries.mapIndexed { index, (label, href) ->
            "<navPoint id=\"n$index\"><navLabel><text>$label</text></navLabel>" +
                "<content src=\"$href\"/></navPoint>"
        }.joinToString("")
        return EpubNavigationParser.parseNcx(
            "<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\"><navMap>$points</navMap></ncx>"
        )
    }

    private fun chaptersFrom(
        points: List<EpubNavigationPoint>,
        resolver: EpubTocResolver,
        paragraphCount: Int
    ): List<Chapter> {
        val resolved = resolver.resolveAll(points).map { (point, target) ->
            Chapter(point.title, target, target, point.depth, point.navigationId)
        }
        return resolved.mapIndexed { index, chapter ->
            val next = resolved.drop(index + 1)
                .firstOrNull { it.startParagraph > chapter.startParagraph }
                ?.startParagraph
                ?: paragraphCount
            chapter.copy(endParagraph = (next - 1).coerceAtLeast(chapter.startParagraph))
        }
    }

    private fun labels(chapters: List<Chapter>, paragraphCount: Int): List<String> =
        ChapterCatalog.build(chapters, paragraphCount).labels

    // ---- anchor shapes -----------------------------------------------------------------

    @Test
    fun emptyMarkersNamedAnchorsWrappersAndXmlIdsCarryForwardToTheirParagraph() {
        val html = """
            <html><body>
              <div id="wrap"><h2 id="head">Opening Title</h2><p>Body under the wrapped heading.</p></div>
              <section id="sec"><p>Second paragraph inside a section.</p></section>
              <p><span id="empty"></span>Third paragraph after an empty span marker.</p>
              <p>Fourth paragraph with a named anchor after its text.<a name="after"></a></p>
              <hgroup id="hg"><h2>V</h2><p>Subtitle inside the hgroup.</p></hgroup>
              <p>Fifth paragraph.</p><a id="between"></a><p>Sixth paragraph after a bare marker.</p>
              <p xml:id="xid">Seventh paragraph with a namespaced id.</p>
            </body></html>
        """.trimIndent()
        val paragraphs = extractEpubDocument(html).document.paragraphs
        val anchors = EpubAnchorTargets.anchors(html)

        assertEquals("Opening Title", paragraphs[0])
        assertEquals(0, anchors["wrap"])
        assertEquals(0, anchors["head"])
        assertEquals(2, anchors["sec"])
        assertEquals(3, anchors["empty"])
        assertEquals(4, anchors["after"])
        assertEquals(5, anchors["hg"])
        assertEquals(8, anchors["between"])
        assertEquals(9, anchors["xid"])
        // Every anchor names the paragraph the reader can actually see.
        assertEquals("Third paragraph after an empty span marker.", paragraphs[anchors.getValue("empty")])
        assertEquals("Fourth paragraph with a named anchor after its text.", paragraphs[anchors.getValue("after")])
        assertEquals("Sixth paragraph after a bare marker.", paragraphs[anchors.getValue("between")])
        assertEquals("Seventh paragraph with a namespaced id.", paragraphs[anchors.getValue("xid")])
    }

    @Test
    fun fragmentsAreUrlDecodedAndMatchedCaseInsensitively() {
        val html = """
            <html><body>
              <h2 id="Chapter 1">I</h2>
              <p>First chapter body.</p>
              <h2 id="café">II</h2>
              <p>Second chapter body.</p>
            </body></html>
        """.trimIndent()
        val anchors = EpubAnchorTargets.anchors(html)

        assertEquals(0, EpubAnchorTargets.lookup(anchors, "chapter%201"))
        assertEquals(0, EpubAnchorTargets.lookup(anchors, "CHAPTER 1"))
        assertEquals(0, EpubAnchorTargets.lookup(anchors, "#chapter 1"))
        assertEquals(2, EpubAnchorTargets.lookup(anchors, "caf%C3%A9"))
        assertEquals(2, EpubAnchorTargets.lookup(anchors, "CAFÉ"))
        assertNull(EpubAnchorTargets.lookup(anchors, "missing"))
        assertNull(EpubAnchorTargets.lookup(anchors, "   "))
    }

    @Test
    fun anchorsInsideImagesAndFootnotesFollowTheExtractedParagraphSpace() {
        val html = """
            <html><body>
              <p>Before the plate.</p>
              <div id="plate"><img src="images/plate.png" alt="A plate"/><p>Caption after the plate.</p></div>
              <p>Prose with an anchor <a id="fnref" href="#chapter2">link</a> inside.</p>
              <aside id="note1" epub:type="footnote"><p>Note text removed from reading.</p></aside>
              <p>Last paragraph.</p>
            </body></html>
        """.trimIndent()
        val paragraphs = extractEpubDocument(html).document.paragraphs
        val anchors = EpubAnchorTargets.anchors(html)

        assertEquals(listOf("Before the plate.", "Caption after the plate.", "Prose with an anchor link inside.", "Last paragraph."), paragraphs)
        // The wrapper owns the first paragraph inside it, after the illustration marker.
        assertEquals(1, anchors["plate"])
        assertEquals(2, anchors["fnref"])
        // The removed footnote aside does not create a paragraph or an anchor.
        assertNull(anchors["note1"])
    }

    // ---- fallback and monotonic order ---------------------------------------------------

    @Test
    fun unresolvedFragmentsWalkForwardThroughHeadingsInsteadOfStackingOnParagraphZero() {
        val html = """
            <html><body>
              <p>Front matter paragraph.</p>
              <h2>I</h2><p>Chapter one body.</p>
              <h2>II</h2><p>Chapter two body.</p>
              <h2>III</h2><p>Chapter three body.</p>
              <h2>IV</h2><p>Chapter four body.</p>
            </body></html>
        """.trimIndent()
        val paragraphs = extractEpubDocument(html).document.paragraphs
        val resolver = EpubTocResolver.fromSources(listOf("body.xhtml" to html))

        // Broken converter fragments with no anchors anywhere in the file.
        val targets = listOf("x1", "x2", "x3", "x4").map { resolver.resolve("body.xhtml#$it") }
        assertEquals(listOf(1, 3, 5, 7), targets)
        assertEquals(listOf("I", "II", "III", "IV"), targets.map { paragraphs[it!!] })
        assertFalse(targets.any { it == 0 })
    }

    @Test
    fun fallbackMatchesHeadingsByRomanArabicAndChapterLabel() {
        val html = """
            <html><body>
              <p>Front matter.</p>
              <h2>I</h2><p>One.</p>
              <h2>II</h2><p>Two.</p>
              <h2>III</h2><p>Three.</p>
              <h2>IV</h2><p>Four.</p>
            </body></html>
        """.trimIndent()
        val paragraphs = extractEpubDocument(html).document.paragraphs
        val resolver = { EpubTocResolver.fromSources(listOf("body.xhtml" to html)) }

        assertEquals("III", paragraphs[resolver().resolve("body.xhtml#ch3")!!])
        assertEquals("IV", paragraphs[resolver().resolve("body.xhtml#chapter_04")!!])
        assertEquals("II", paragraphs[resolver().resolve("body.xhtml#Chapter%20II")!!])
        assertEquals("I", paragraphs[resolver().resolve("body.xhtml#section-1")!!])
    }

    @Test
    fun fallbackNeverReturnsParagraphZeroEvenWhenTheFragmentIsGarbage() {
        val html = """
            <html><body>
              <p>First paragraph is plain prose.</p>
              <p>Second paragraph is plain prose too.</p>
              <p>Third paragraph closes the document.</p>
            </body></html>
        """.trimIndent()
        val resolver = EpubTocResolver.fromSources(listOf("body.xhtml" to html))

        val first = resolver.resolve("body.xhtml#_Toc0001")
        val second = resolver.resolve("body.xhtml#_Toc0002")
        assertNotNull(first)
        assertNotNull(second)
        assertEquals(1, first)
        assertEquals(2, second)
    }

    @Test
    fun headingFallbackIsScopedToTheTargetDocumentAndAddsItsStart() {
        val resolver = EpubTocResolver.fromSources(
            listOf(
                "front.xhtml" to "<html><body><h1>Front</h1><p>Front prose.</p></body></html>",
                "main.xhtml" to "<html><body><h2>I</h2><p>One.</p><h2>II</h2><p>Two.</p></body></html>"
            )
        )
        // front.xhtml has two paragraphs, so main.xhtml starts at paragraph 2.
        assertEquals(2, resolver.resolve("main.xhtml#chapter-1"))
        assertEquals(4, resolver.resolve("main.xhtml#chapter-2"))
        // A missing fragment in the first document lands on its own heading, never on main.xhtml.
        assertEquals(0, resolver.resolve("front.xhtml#missing"))
    }

    // ---- legacy multi-chapter single-file TOC -------------------------------------------

    @Test
    fun legacySingleFileTocResolvesEveryRomanChapterToItsVisibleHeading() {
        val html = legacyBook()
        val extracted = extractEpubDocument(html)
        val paragraphs = extracted.document.paragraphs
        val resolver = EpubTocResolver.fromSources(listOf("body.xhtml" to html))
        val entries = listOf("Title Page" to "body.xhtml#titlepage") +
            romans.mapIndexed { index, numeral -> numeral to "body.xhtml#ch${index + 1}" }
        val points = ncx(entries)

        val resolved = resolver.resolveAll(points)
        assertEquals(11, resolved.size)
        val chapterStarts = resolved.map { it.second }
        assertEquals(chapterStarts.distinct().size, chapterStarts.size)
        assertEquals(chapterStarts.sorted(), chapterStarts)
        resolved.drop(1).forEachIndexed { index, (_, target) ->
            assertEquals(romans[index], paragraphs[target])
        }

        val chapters = chaptersFrom(points, resolver, paragraphs.size)
        val catalogue = ChapterCatalog.build(chapters, paragraphs.size)
        assertEquals(romans, catalogue.labels)
        assertEquals(romans, catalogue.labels.filter { ChapterTitles.isRomanNavLabel(it) })
        // Each roman chapter owns its own body paragraphs, none is an empty stub.
        catalogue.starts.forEachIndexed { index, start ->
            if (index < catalogue.starts.lastIndex) {
                assertTrue("chapter ${romans[index]} must span paragraphs", catalogue.starts[index + 1] > start)
            }
        }
    }

    @Test
    fun tocOmittingChapterOneGetsItReconciledFromTheBody() {
        val html = legacyBook()
        val extracted = extractEpubDocument(html)
        val paragraphs = extracted.document.paragraphs
        val headings = EpubAnchorTargets.headingIndexes(paragraphs, extracted.annotation)
        val resolver = EpubTocResolver.fromSources(listOf("body.xhtml" to html))
        // The NCX skips I: title page, then II..X.
        val entries = listOf("Title Page" to "body.xhtml#titlepage") +
            romans.drop(1).mapIndexed { index, numeral -> numeral to "body.xhtml#ch${index + 2}" }
        val points = ncx(entries)
        val resolved = chaptersFrom(points, resolver, paragraphs.size)
        assertFalse(resolved.any { ChapterTitles.romanValueOrNull(it.title) == 1 })

        val reconciled = EpubTocReconciliation.reconcile(resolved, paragraphs, headings)
        val one = reconciled.first { ChapterTitles.romanValueOrNull(it.title) == 1 }
        assertEquals("I", paragraphs[one.startParagraph])
        val oneHeadingIndex = paragraphs.indexOf("I")
        assertEquals(oneHeadingIndex, one.startParagraph)
        assertTrue(reconciled.indexOf(one) < reconciled.indexOfFirst { ChapterTitles.romanValueOrNull(it.title) == 2 })

        val catalogue = ChapterCatalog.build(reconciled, paragraphs.size)
        assertEquals(romans, catalogue.labels)
    }

    @Test
    fun reconciliationDoesNotInventChapterOneWithoutAnUnmistakableHeading() {
        val paragraphs = listOf("Title Page", "Front matter prose.", "II", "Chapter two body.", "III", "Chapter three body.")
        val chapters = listOf(
            Chapter("II", 2, 3, 0, "0/1"),
            Chapter("III", 4, 5, 0, "0/2")
        )
        val headings = setOf(2, 4)
        val unchanged = EpubTocReconciliation.reconcile(chapters, paragraphs, headings)
        assertEquals(chapters, unchanged)

        // A paragraph that merely contains "I" in prose is not a chapter heading.
        val prose = listOf("Title Page", "I went to the market.", "II", "Body.", "III", "Body.")
        assertEquals(chapters, EpubTocReconciliation.reconcile(chapters, prose, setOf(2, 4)))

        // "Chapter I" is accepted, and the paragraph text becomes the label.
        val labelled = listOf("Title Page", "Chapter I", "II", "Body.", "III", "Body.")
        val fixed = EpubTocReconciliation.reconcile(chapters, labelled, setOf(1, 2, 4))
        assertEquals(3, fixed.size)
        assertEquals("Chapter I", fixed.first().title)
        assertEquals(1, fixed.first().startParagraph)
        assertEquals(ChapterCatalog.build(fixed, labelled.size).labels, listOf("Chapter 1", "II", "III"))
    }

    // ---- dedup safety -------------------------------------------------------------------

    @Test
    fun catalogNeverDropsChapterOneWhenABookTitleEntryComesFirst() {
        val chapters = listOf(
            Chapter("I Am a Book", 0, 0, 0, "0"),
            Chapter("I", 3, 5, 0, "1"),
            Chapter("II", 6, 8, 0, "2"),
            Chapter("III", 9, 11, 0, "3")
        )
        val catalogue = ChapterCatalog.build(chapters, 12)
        assertEquals(listOf("I Am a Book", "I", "II", "III"), catalogue.labels)
        assertEquals(listOf(0, 3, 6, 9), catalogue.starts.toList())
    }

    @Test
    fun catalogKeepsBareRomanLabelSeparateFromATitleThatStartsWithIt() {
        val chapters = listOf(
            Chapter("II", 3, 5, 0, "1"),
            Chapter("II: The Storm", 3, 5, 0, "1b"),
            Chapter("III", 6, 8, 0, "2")
        )
        val catalogue = ChapterCatalog.build(chapters, 9)
        // "II: The Storm" is not a bare roman label, so the earlier bare "II" is kept distinct
        // rather than merged into a title it only shares a prefix with.
        assertEquals(listOf("II", "II: The Storm", "III"), catalogue.labels)
    }

    // ---- automatic upgrade --------------------------------------------------------------

    @Test
    fun reindexingAnExistingBookAddsTheReconciledChapterWithoutTouchingProgressOrReviews() {
        val html = legacyBook()
        val extracted = extractEpubDocument(html)
        val paragraphs = extracted.document.paragraphs
        val headings = EpubAnchorTargets.headingIndexes(paragraphs, extracted.annotation)
        val resolver = EpubTocResolver.fromSources(listOf("body.xhtml" to html))
        val entries = listOf("Title Page" to "body.xhtml#titlepage") +
            romans.drop(1).mapIndexed { index, numeral -> numeral to "body.xhtml#ch${index + 2}" }
        val freshChapters = EpubTocReconciliation.reconcile(
            chaptersFrom(ncx(entries), resolver, paragraphs.size),
            paragraphs,
            headings
        )
        assertEquals(romans, ChapterCatalog.build(freshChapters, paragraphs.size).labels)

        val oldText = paragraphs.joinToString("\n\n")
        val stored = Book(
            id = "legacy-1",
            title = "The Lantern Atlas",
            author = "Fixture Author",
            format = "EPUB",
            textPath = "/books/legacy-1.txt",
            coverPath = null,
            currentParagraph = 7,
            currentSentence = 3,
            paragraphScrollOffset = 120,
            paragraphCount = paragraphs.size,
            finished = true,
            listeningMs = 42_000L,
            chapters = listOf(Chapter("II", 6, 8, 0, "0/1")),
            currentChapterId = "0/1",
            category = BookCategory.Finished,
            review = "A synthetic review written for the upgrade test.",
            savedQuote = "A synthetic saved quote.",
            rating = 4.5f
        )

        val upgraded = EpubNavigationMigration.reindex(stored, freshChapters, extracted.annotation, oldText)

        assertEquals(romans, ChapterCatalog.build(upgraded.chapters, upgraded.paragraphCount).labels)
        assertEquals(stored.currentParagraph, upgraded.currentParagraph)
        assertEquals(stored.currentSentence, upgraded.currentSentence)
        assertEquals(stored.paragraphScrollOffset, upgraded.paragraphScrollOffset)
        assertEquals(stored.finished, upgraded.finished)
        assertEquals(stored.listeningMs, upgraded.listeningMs)
        assertEquals(stored.category, upgraded.category)
        assertEquals(stored.review, upgraded.review)
        assertEquals(stored.savedQuote, upgraded.savedQuote)
        assertEquals(stored.rating, upgraded.rating)
        assertEquals(stored.images, upgraded.images)
        assertNotNull(upgraded.currentChapterId)
        assertTrue(upgraded.chapters.any { it.navigationId == upgraded.currentChapterId })
        assertTrue(upgraded.charWeights.isNotBlank())
    }
}
