package id.gerry.gbook.ui.reader

import id.gerry.gbook.Book
import id.gerry.gbook.BookImage
import id.gerry.gbook.BookSemantics
import id.gerry.gbook.Chapter
import id.gerry.gbook.ImagePlacement
import id.gerry.gbook.InlineEmphasis
import id.gerry.gbook.InlineSpan
import id.gerry.gbook.ParagraphStyle
import id.gerry.gbook.readingWeights
import id.gerry.gbook.ui.share.MetricTextMeasurer
import id.gerry.gbook.ui.share.StoryCardKind
import id.gerry.gbook.ui.share.planForBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for the native reader surface model.
 *
 * Every fixture here is synthetic prose. These tests pin the rules that the AppCompatTextView
 * surface relies on: section chunking, bidirectional paragraph offsets, TOC and resume anchors,
 * TTS sentence ranges, weighted progress, quote extraction and adaptive share-card planning.
 */
class ReaderSectionsTest {

    private fun bodySemantics(count: Int, styles: List<ParagraphStyle> = List(count) { ParagraphStyle.BODY }) =
        BookSemantics(styles = styles, spans = emptyList(), markers = List(count) { "" })

    private fun build(
        paragraphs: List<String>,
        semantics: BookSemantics,
        images: List<BookImage> = emptyList(),
        tocStarts: Collection<Int> = emptyList(),
        softLimit: Int = SECTION_SOFT_CHAR_LIMIT
    ): Pair<List<SectionContent>, ParagraphOffsetMap> {
        val sections = buildReaderSections(
            paragraphs = paragraphs,
            styles = semantics.styles,
            images = images,
            tocStarts = tocStarts,
            semantics = semantics,
            softLimit = softLimit
        )
        val contents = buildSectionContents(paragraphs, semantics, sections)
        return contents to buildParagraphOffsetMap(paragraphs.size, contents)
    }

    @Test
    fun normalChapterStaysOneSectionAndMapsEveryParagraphExactly() {
        val paragraphs = listOf("First paragraph.", "Second paragraph here.", "Third.")
        val (contents, map) = build(paragraphs, bodySemantics(paragraphs.size))
        val content = contents.single()

        assertEquals("First paragraph.\n\nSecond paragraph here.\n\nThird.", content.text)
        paragraphs.forEachIndexed { index, paragraph ->
            val target = map.target(index)
            assertEquals(0, target.sectionIndex)
            assertEquals(paragraph, content.text.substring(target.charStart, target.charEnd))
            assertEquals(index, paragraphIndexAt(content, target.charStart))
        }
    }

    @Test
    fun inlineImagesSplitSectionsAndAppearAsTheirOwnBlocks() {
        val paragraphs = listOf("One.", "Two.", "Three.", "Four.")
        val images = listOf(
            BookImage("before-two", paragraphIndex = 2, placement = ImagePlacement.Before),
            BookImage("after-four", paragraphIndex = 3, placement = ImagePlacement.After)
        )
        val (contents, map) = build(paragraphs, bodySemantics(4), images = images)

        assertEquals(2, contents.size)
        assertEquals(0 to 2, contents[0].section.paragraphStart to contents[0].section.paragraphEndExclusive)
        assertEquals(2 to 4, contents[1].section.paragraphStart to contents[1].section.paragraphEndExclusive)
        assertEquals(0, map.target(1).sectionIndex)
        assertEquals(1, map.target(2).sectionIndex)

        val blocks = buildReaderBlocks(4, images, contents.map { it.section })
        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is ReaderBlock.Text)
        assertTrue(blocks[1] is ReaderBlock.Image)
        assertEquals("before-two", (blocks[1] as ReaderBlock.Image).image.path)
        assertTrue(blocks[2] is ReaderBlock.Text)
        assertTrue(blocks[3] is ReaderBlock.Image)
        assertEquals("after-four", (blocks[3] as ReaderBlock.Image).image.path)
    }

    @Test
    fun ultraLongChapterSplitsAtMajorHeadingsWithoutDroppingTextOrEmphasis() {
        val headings = listOf("I", "V", "X")
        val paragraphs = ArrayList<String>()
        val styles = ArrayList<ParagraphStyle>()
        val spans = ArrayList<List<InlineSpan>>()
        val markers = ArrayList<String>()
        headings.forEachIndexed { bookIndex, heading ->
            paragraphs += heading
            styles += ParagraphStyle.HEADING
            spans += emptyList<InlineSpan>()
            markers += ""
            repeat(20) { i ->
                paragraphs += "Book ${bookIndex + 1} paragraph $i. " + "word ".repeat(120).trim() + " end."
                styles += ParagraphStyle.BODY
                spans += if (i == 5) listOf(InlineSpan(0, 4, InlineEmphasis.BOLD)) else emptyList()
                markers += ""
            }
        }
        val semantics = BookSemantics(styles, spans, markers)
        val tocStarts = listOf(0, 21, 42)
        val (contents, map) = build(paragraphs, semantics, tocStarts = tocStarts, softLimit = 3_000)

        assertEquals(3, contents.size)
        assertEquals(headings, contents.map { paragraphs[it.section.paragraphStart] })
        contents.forEachIndexed { index, content ->
            assertEquals(index, content.section.index)
            assertEquals(tocStarts[index], content.section.paragraphStart)
            assertFalse("no paragraph may be split across sections", content.text.contains("\n\n\n"))
        }
        // Every paragraph still appears exactly once, in order.
        val rebuilt = contents.joinToString("") { it.text.replace("\n\n", "") }
        assertEquals(paragraphs.joinToString(""), rebuilt)
        // Emphasis spans were remapped with the section text.
        val emphasized = contents.flatMap { content ->
            content.emphasis.map { content.text.substring(it.start, it.endExclusive) }
        }
        assertEquals(listOf("Book", "Book", "Book"), emphasized)
        // Heading paragraphs own the exact heading text.
        headings.forEachIndexed { index, heading ->
            val target = map.target(tocStarts[index])
            assertEquals(heading, contents[target.sectionIndex].text.substring(target.charStart, target.charEnd))
        }
    }

    @Test
    fun tocAndFragmentAnchorsResolveToTheExactParagraphStart() {
        val paragraphs = listOf("I", "Opening words of book one. More.", "V", "Opening words of book two.")
        val styles = listOf(ParagraphStyle.HEADING, ParagraphStyle.BODY, ParagraphStyle.HEADING, ParagraphStyle.BODY)
        val semantics = bodySemantics(4, styles)
        val (contents, map) = build(paragraphs, semantics, tocStarts = listOf(0, 2), softLimit = 20)

        val anchor = resolveParagraphTarget(map, 2)
        assertEquals(1, anchor.sectionIndex)
        assertEquals(0, anchor.extraOffset)
        assertTrue(contents[anchor.sectionIndex].text.startsWith("V", anchor.charOffset))
        assertEquals(ParagraphStyle.HEADING, contents[1].styleRanges.first { it.start == anchor.charOffset }.style)

        // Out-of-range paragraph indexes clamp to the last paragraph instead of throwing.
        assertEquals(1, resolveParagraphTarget(map, 99).sectionIndex)
    }

    @Test
    fun resumeTargetUsesSentenceOffsetOnlyWhenItBelongsToTheSavedParagraph() {
        val paragraphs = listOf("I", "First sentence here. Second sentence follows.", "V", "Last.")
        val styles = listOf(ParagraphStyle.HEADING, ParagraphStyle.BODY, ParagraphStyle.HEADING, ParagraphStyle.BODY)
        val semantics = bodySemantics(4, styles)
        val (contents, map) = build(paragraphs, semantics, tocStarts = listOf(0, 2), softLimit = 20)
        val sentenceIndex = buildSentenceIndex(paragraphs, styles)
        val target = map.target(1)
        val second = sentenceIndex.sentences.first { it.paraIndex == 1 && it.text.startsWith("Second") }

        val resume = resolveResumeTarget(map, sentenceIndex, paragraph = 1, sentence = secondIndex(sentenceIndex, second), scrollOffset = 140)
        assertEquals(target.sectionIndex, resume.sectionIndex)
        assertEquals(target.charStart + second.start, resume.charOffset)
        assertEquals(0, resume.extraOffset)
        assertEquals(
            "Second sentence follows.",
            contents[resume.sectionIndex].text.substring(resume.charOffset, resume.charOffset + second.text.length)
        )

        // A sentence from another paragraph is ignored: resume at the paragraph start with the pixel offset.
        val mismatched = resolveResumeTarget(map, sentenceIndex, paragraph = 1, sentence = 0, scrollOffset = 140)
        assertEquals(target.charStart, mismatched.charOffset)
        assertEquals(140, mismatched.extraOffset)
    }

    private fun secondIndex(index: SentenceIndex, sentence: Sentence): Int =
        index.sentences.indexOf(sentence)

    @Test
    fun ttsSentenceRangesPointAtTheExactSectionSubstring() {
        val paragraphs = listOf("I", "Alpha beta. Gamma delta! Epsilon?", "V", "Final words.")
        val styles = listOf(ParagraphStyle.HEADING, ParagraphStyle.BODY, ParagraphStyle.HEADING, ParagraphStyle.BODY)
        val semantics = bodySemantics(4, styles)
        val (contents, map) = build(paragraphs, semantics, tocStarts = listOf(0, 2), softLimit = 20)
        val index = buildSentenceIndex(paragraphs, styles)

        assertTrue(index.size >= 4)
        index.sentences.forEach { sentence ->
            val range = sentenceRangeInSection(map, sentence)
            assertNotNull(range)
            val content = contents[range!!.sectionIndex]
            assertEquals(sentence.text, content.text.substring(range.start, range.endExclusive))
        }
    }

    @Test
    fun weightedProgressRunsSmoothlyFromZeroToOne() {
        val weights = Book(
            id = "synthetic",
            title = "Synthetic",
            author = "Tester",
            format = "EPUB",
            textPath = "unused",
            coverPath = null,
            paragraphCount = 3,
            charWeights = "100,200,300",
            chapters = listOf(Chapter("Body", 0, 2))
        ).readingWeights(3)!!

        val samples = listOf(
            ParagraphPosition(0, 0f),
            ParagraphPosition(0, 1f),
            ParagraphPosition(1, 0f),
            ParagraphPosition(1, 0.5f),
            ParagraphPosition(2, 0f),
            ParagraphPosition(2, 1f)
        ).map { weightedProgressAt(weights, it) }

        assertEquals(0f, samples.first(), 0.0001f)
        assertEquals(1f, samples.last(), 0.0001f)
        assertTrue(samples.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(100f / 600f, samples[1], 0.0001f)
        assertEquals(300f / 600f, samples[4], 0.0001f)
    }

    @Test
    fun selectedQuoteDropsListMarkersAndNormalizesLineBreaks() {
        val paragraphs = listOf("Intro line.", "First item wraps here.", "Last paragraph.")
        val semantics = BookSemantics(
            styles = listOf(ParagraphStyle.BODY, ParagraphStyle.LIST_ITEM, ParagraphStyle.BODY),
            spans = listOf(
                emptyList(),
                listOf(InlineSpan(11, 16, InlineEmphasis.ITALIC)),
                emptyList()
            ),
            markers = listOf("", "•", "")
        )
        val (contents, _) = build(paragraphs, semantics)
        val content = contents.single()
        val itemStart = content.paragraphStarts[1]
        val itemEnd = content.paragraphEnds[1]
        // Select from just before the display marker to the end of the list item.
        val selection = SectionSelection(0, itemStart - LIST_MARKER_GAP.length - 1, itemEnd)
        assertEquals("First item wraps here.", selectedQuoteText(content, selection))
        assertEquals("First item wraps here.", extractSelectionText(content, itemStart, itemEnd))
        // Emphasis offsets address the paragraph text, not the display marker.
        val emphasis = content.emphasis.single()
        assertEquals("wraps", content.text.substring(emphasis.start, emphasis.endExclusive))

        assertEquals(
            "First line continues here.\n\nSecond paragraph.",
            normalizeSelectedQuote("  First line\ncontinues here.\n\nSecond paragraph.  ")
        )
        assertEquals(
            "First line continues here.\n\nSecond paragraph.",
            normalizeSelectedQuote("First line\r\ncontinues here.\r\n\r\nSecond paragraph.")
        )
        assertEquals(4, countQuoteWords("one two   three\nfour"))
    }

    @Test
    fun doubleTapSentenceSnapsInsideTheTappedParagraph() {
        val paragraphs = listOf("Intro.", "Alpha beta. Gamma delta.", "Tail.")
        val semantics = bodySemantics(3)
        val (contents, _) = build(paragraphs, semantics)
        val content = contents.single()
        val index = buildSentenceIndex(paragraphs, semantics.styles)
        val secondStart = content.paragraphStarts[1] + paragraphs[1].indexOf("Gamma")
        val tapped = sentenceAtSectionOffset(content, index, secondStart + 2)
        assertEquals("Gamma delta.", index.sentences[tapped].text)
        // Tapping a paragraph break or marker snaps to a sentence in the nearest paragraph.
        val between = sentenceAtSectionOffset(content, index, content.paragraphEnds[0])
        assertEquals(0, index.sentences[between].paraIndex)
    }

    @Test
    fun selectedQuoteSharePlanAdaptsFromOneCardToNumberedSlides() {
        val measurer = MetricTextMeasurer
        val short = planForBody(StoryCardKind.Quote, "A single quiet sentence.", measurer = measurer)
        assertEquals(1, short.slideCount)
        assertTrue(short.fitsOneCard)
        assertEquals("4 words · Fits on 1 card", short.statusLabel)

        val longQuote = (1..400).joinToString(" ") { "word$it" }
        val long = planForBody(StoryCardKind.Quote, longQuote, measurer = measurer)
        assertTrue(long.slideCount > 1)
        assertTrue(long.isPaginated)
        assertEquals("400 words · ${long.slideCount} cards", long.statusLabel)
        val wordsOnSlides = long.slides.sumOf { slide ->
            slide.blocks.sumOf { block -> block.lines.joinToString(" ").split(" ").count { it.isNotBlank() } }
        }
        assertEquals(400, wordsOnSlides)
    }
}
