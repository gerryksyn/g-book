package id.gerry.gbook.ui.reader

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.IBinder
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollSource.Companion.UserInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.gerry.gbook.Book
import id.gerry.gbook.BookCategory
import id.gerry.gbook.BookImage
import id.gerry.gbook.EpubText
import id.gerry.gbook.ImagePlacement
import id.gerry.gbook.ImageSampling
import id.gerry.gbook.ImageTone
import id.gerry.gbook.ImageToneMeter
import id.gerry.gbook.IllustrationPalette
import id.gerry.gbook.InlineEmphasis
import id.gerry.gbook.InlineImageLoader
import id.gerry.gbook.InlineImageTreatment
import id.gerry.gbook.InlineSpan
import id.gerry.gbook.ParagraphStyle
import id.gerry.gbook.semantics
import id.gerry.gbook.readingProgress
import id.gerry.gbook.GBookStore
import id.gerry.gbook.HeadingRole
import id.gerry.gbook.HeadingRoles
import id.gerry.gbook.splitParagraphs
import id.gerry.gbook.ui.reader.model.ReaderSettings
import id.gerry.gbook.ui.reader.model.MAX_SIDE_MARGINS_DP
import id.gerry.gbook.ui.reader.model.MIN_SIDE_MARGINS_DP
import id.gerry.gbook.ui.reader.model.SIDE_MARGIN_STEP_DP
import id.gerry.gbook.ui.HapticStyle
import id.gerry.gbook.ui.rememberHapticAction
import id.gerry.gbook.ui.performHaptic
import id.gerry.gbook.ui.rememberHaptics
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.reader.model.TtsSettings
import id.gerry.gbook.ui.share.AndroidTextMeasurer
import id.gerry.gbook.ui.share.StoryCardKind
import id.gerry.gbook.ui.share.planForBody
import id.gerry.gbook.ui.share.shareQuote
import id.gerry.gbook.ui.theme.GBookColors
import id.gerry.gbook.ui.theme.GBookDialog
import id.gerry.gbook.ui.theme.GBookDialogShape
import id.gerry.gbook.ui.theme.GBookMotion
import id.gerry.gbook.ui.theme.ReaderHighlights
import id.gerry.gbook.ui.theme.readerHeadingAccent
import id.gerry.gbook.ui.theme.readerHighlights
import id.gerry.gbook.ui.theme.rememberReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * One row of the reader's LazyColumn.
 *
 * Illustrations used to live inside their anchor paragraph's row. That kept the item index equal
 * to the paragraph index, but it also meant the row the TTS follower scrolled to started at the
 * TOP of a tall plate. A sentence below that plate could be placed at the focus line only by
 * scrolling an image-sized distance, and a late layout pass could aim the same target at the
 * image instead of the text. Images now get their own rows, so every scroll target is either a
 * text row or an image row and the follower can only ever target a text row.
 */
internal sealed interface ReaderRow {
    val paragraph: Int

    data class Text(override val paragraph: Int) : ReaderRow

    data class Image(
        override val paragraph: Int,
        val image: BookImage,
        /** Keeps repeated uses of the same image file from sharing a Compose key. */
        val ordinal: Int
    ) : ReaderRow
}

/**
 * Immutable mapping between paragraph indexes and the exact LazyColumn item that holds their
 * text. Image rows are real rows here, so an unadjusted paragraph index is never a valid scroll
 * target once an illustration appears earlier in the book.
 */
internal class ReaderRows internal constructor(val items: List<ReaderRow>) {
    private val textItemByParagraph: Map<Int, Int> =
        items.mapIndexedNotNull { index, row ->
            (row as? ReaderRow.Text)?.let { it.paragraph to index }
        }.toMap()

    /** Paragraph numbers that own a text row, in reading order; used by the handle overlay. */
    internal val textParagraphs: Set<Int> get() = textItemByParagraph.keys

    /** Exact text-row index for [paragraph], or null when the paragraph has no text row. */
    fun itemOf(paragraph: Int): Int? = textItemByParagraph[paragraph]

    /** Text-row index for [paragraph], falling back to the nearest real text row. */
    fun itemOfOrClamped(paragraph: Int): Int {
        if (items.isEmpty()) return 0
        itemOf(paragraph)?.let { return it }
        val lastParagraph = textItemByParagraph.keys.maxOrNull() ?: return 0
        val clamped = paragraph.coerceIn(0, lastParagraph)
        return textItemByParagraph[clamped]
            ?: items.indexOfFirst { it is ReaderRow.Text }.coerceAtLeast(0)
    }

    fun paragraphAt(itemIndex: Int): Int? = items.getOrNull(itemIndex)?.paragraph

    fun isImageItem(itemIndex: Int): Boolean = items.getOrNull(itemIndex) is ReaderRow.Image

    fun isTextItem(itemIndex: Int): Boolean = items.getOrNull(itemIndex) is ReaderRow.Text

    /** True when at least one image row separates two text paragraphs. */
    fun hasImageBetween(fromParagraph: Int, toParagraph: Int): Boolean {
        val from = itemOf(fromParagraph) ?: return false
        val to = itemOf(toParagraph) ?: return false
        val first = minOf(from, to) + 1
        val lastExclusive = maxOf(from, to)
        if (lastExclusive <= first) return false
        return (first until lastExclusive).any(::isImageItem)
    }
}

/** Builds the reading list in source order: before images, paragraph text, after images. */
internal fun buildReaderRows(paragraphCount: Int, images: List<BookImage>): ReaderRows {
    if (paragraphCount <= 0) return ReaderRows(emptyList())
    val last = paragraphCount - 1
    val before = HashMap<Int, MutableList<BookImage>>()
    val after = HashMap<Int, MutableList<BookImage>>()
    images.forEach { image ->
        val paragraph = image.paragraphIndex.coerceIn(0, last)
        val bucket = if (image.placement == ImagePlacement.After) after else before
        bucket.getOrPut(paragraph) { ArrayList() } += image
    }
    val rows = ArrayList<ReaderRow>(paragraphCount + images.size)
    for (paragraph in 0..last) {
        before[paragraph].orEmpty().forEachIndexed { ordinal, image ->
            rows += ReaderRow.Image(paragraph, image, ordinal)
        }
        rows += ReaderRow.Text(paragraph)
        after[paragraph].orEmpty().forEachIndexed { ordinal, image ->
            rows += ReaderRow.Image(paragraph, image, ordinal)
        }
    }
    return ReaderRows(rows)
}

/**
 * Reading + listening surface.
 *
 * Layout: the whole book is presented as one continuously scrolling column (LazyColumn) so the
 * visible paragraphs are the only ones composed at a time — a very long book stays flat in memory.
 *
 * Interaction:
 *  - A SINGLE tap toggles the chrome (status bar, navigation bar, top header, bottom player), or
 *    while a quote is active, adjusts the selected sentence range.
 *  - A LONG press selects the whole sentence under the finger. No cursors or drag handles: every
 *    later tap extends, trims or closes the range, and the LazyColumn always scrolls natively.
 *  - A DOUBLE tap starts TTS from that exact sentence; TTS then advances sentence by sentence.
 *    Single, double and long press are discriminated by [detectTapGestures], so one gesture can
 *    never trigger two of them.
 *
 * Font scaling: reading text is drawn at a fixed size that ignores the device's dynamic system
 * font scale (accessibility "font size") so the layout never distorts. We rescale `sp` by the
 * inverse of the local font scale, yielding a constant physical size on every device setting.
 */
/** Everything the reader needs from disk, produced off the main thread in one pass. */
private class ReaderSource(
    val paragraphs: List<String>,
    val semantics: id.gerry.gbook.BookSemantics,
    val sentenceIndex: SentenceIndex,
    /** Editorial Minimal roles derived from the stored text, styles and TOC. */
    val headingRoles: HeadingRoles
)

/**
 * Observable quote selection shared by the reader. One stable holder so a long-press or a
 * sentence tap only invalidates the row highlights, the toolbar summary and the bottom pill,
 * never the whole reader body.
 *
 * [sentences] is the index the selection was made against; a selection from another book (or a
 * stale one after the text changed) is ignored instead of addressing the wrong sentence.
 */
@androidx.compose.runtime.Stable
private class SelectionStore {
    var value by mutableStateOf<SentenceSelection?>(null)
    var sentences: SentenceIndex? = null
    /** Derived off the main thread for long multi-paragraph quotes. */
    var summary by mutableStateOf(QuoteSummary())

    fun current(): SentenceSelection? {
        val sel = value ?: return null
        val index = sentences ?: return null
        return sel.takeIf { it.end < index.size }
    }
}

private data class QuoteSummary(
    val wordCount: Int = 0,
    val fitLabel: String = "",
    val hasSelection: Boolean = false
)

@Composable
@Suppress("ProduceStateDoesNotAssignValue") // Both producers assign inside the lambda; lint cannot see the early return.
internal fun ReaderScreen(
    sourceBook: Book,
    store: GBookStore,
    onProgressChange: (Book) -> Unit,
    onSystemUi: (overlayVisible: Boolean) -> Unit,
    onExitRequest: (updated: Book) -> Unit
) {
    // TTS may have persisted a newer cursor while the activity was stopped. A reopened reader
    // must initialize from that durable row, never from the activity's older in-memory snapshot.
    // Start from the book handed over by the Library so the first frame needs no disk read. The
    // durable cursor is refreshed on IO; a deleted or re-imported id simply keeps the snapshot.
    val book by produceState(initialValue = sourceBook, sourceBook.id) {
        value = withContext(Dispatchers.IO) {
            store.books().firstOrNull { it.id == sourceBook.id } ?: sourceBook
        }
    }
    // Keep the display awake for the complete lifetime of the reading page, including the
    // initial content-loading state. Restore the view's previous setting when leaving Reader.
    val readerView = LocalView.current
    DisposableEffect(readerView) {
        val wasKeepingScreenOn = readerView.keepScreenOn
        readerView.keepScreenOn = true
        onDispose { readerView.keepScreenOn = wasKeepingScreenOn }
    }

    // ---- appearance (read before the loading branch) ---------------------------------
    // The "opening" screen must paint exactly the same paper as the page that follows. Otherwise
    // high-contrast readers see a dark loading screen flash to white the instant text is ready,
    // which reads as a blank frame rather than as a book opening.
    var settings by remember { mutableStateOf(store.readerSettings()) }
    var tts by remember { mutableStateOf(store.ttsSettings()) }
    val paper = if (settings.highContrast) Color(0xFFFFFFFF) else Color(0xFF000000)
    val chromeInsets = rememberChromeSafeInsets()
    val reduceMotion = rememberReduceMotion()

    // ---- source data (parsed on a background thread) -------------------------------
    // The loading page must own the very first frame after a tap. Wait one frame before starting
    // the disk read, so a fast parse cannot finish before the loader has actually been painted.
    var loaderPainted by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(book.id) {
        withFrameNanos { }
        loaderPainted = true
    }
    // Text split, semantic decoding and the whole-book sentence index are all CPU/IO work, so
    // they are produced together on the IO dispatcher. Building the sentence index on Main after
    // the text arrived was a visible opening hitch on long books.
    val source by produceState<ReaderSource?>(
        initialValue = null,
        book.id,
        book.textPath,
        book.paragraphStyles,
        book.inlineSpans,
        book.listMarkers,
        book.chapters,
        loaderPainted
    ) {
        if (!loaderPainted) return@produceState
        value = withContext(Dispatchers.IO) {
            val split = runCatching { splitParagraphs(store.text(book)) }
                .getOrNull().orEmpty().ifEmpty { listOf(" ") }
            val decoded = runCatching { book.semantics() }
                .getOrDefault(id.gerry.gbook.BookSemantics.EMPTY)
            ReaderSource(
                paragraphs = split,
                semantics = decoded,
                sentenceIndex = runCatching { buildSentenceIndex(split, decoded.styles) }
                    .getOrDefault(SentenceIndex(emptyList())),
                // Roles are derived, never stored: an already-imported book picks up the new
                // Editorial Minimal headings on open without re-importing or moving any index.
                headingRoles = runCatching {
                    HeadingRoles.classify(split, decoded.styles, book.chapters)
                }.getOrDefault(HeadingRoles.EMPTY)
            )
        }
    }

    // ---- opening screen: parse phase -------------------------------------------------
    // The book's text is a plain file on internal storage, so splitParagraphs() finishes in
    // single-digit milliseconds — usually before the first frame is even drawn. The loader used
    // to be gated on a timer alone, which meant it could be composed and torn down between two
    // frames and never paint at all.
    //
    // It is now mounted for as long as it is needed and no longer: during this parse phase there
    // is no reader to draw behind it, and once paragraphs exist the loader stays on top of the
    // reader (see the hand-off further down) until the reading page has genuinely laid out.

    if (source == null) {
        LoadingPage(
            book = book,
            paper = paper,
            highContrast = settings.highContrast,
            chromeInsets = chromeInsets,
            fill = ZeroOpeningFill,
            exiting = false
        )
        return
    }
    val bookParagraphs = source!!.paragraphs
    // Semantic metadata is decoded once per book alongside the text. It is a parallel layer over
    // the stored plain text, so TTS offsets, chapter bounds and image anchors are unaffected.
    val semantics = source!!.semantics
    val headingRoles = source!!.headingRoles
    val headingAccent = remember(settings.highContrast) { readerHeadingAccent(settings.highContrast) }
    val quoteAccent = if (settings.highContrast) {
        GBookColors.ReaderQuoteAccentContrast
    } else {
        GBookColors.ReaderQuoteAccent
    }
    val chapterSpan = remember(book.id, bookParagraphs.size) { ChapterSpan.from(book, bookParagraphs.size) }

    // One explicit row per illustration and one per paragraph. Every scroll operation below goes
    // through this mapping, so an image row is never mistaken for the paragraph that follows it.
    val readerRows = remember(book.id, book.images, bookParagraphs.size) {
        buildReaderRows(bookParagraphs.size, book.images)
    }
    var viewerImage by remember(book.id) { mutableStateOf<BookImage?>(null) }

    // ---- reader state ----------------------------------------------------------------
    var chrome by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }

    // Tap-to-select sentences (v1.4.5). A quote is a contiguous range of sentence indexes from
    // the same SentenceIndex the one-sentence-per-line page and TTS use. There are no cursors,
    // handles or character offsets: long-press a sentence to start, then tap sentences to
    // expand, trim or shrink the range while the page keeps scrolling natively.
    val selectionStore = remember(book.id) { SelectionStore() }
    // Changes only when quote mode opens or closes, never when the range is adjusted.
    val quoteMode by remember(book.id) { derivedStateOf { selectionStore.value != null } }

    // The list state is the only owner of the top content padding.
    val listState = rememberLazyListState()
    val haptics = rememberHaptics()

    var voices by remember { mutableStateOf<List<android.speech.tts.Voice?>>(emptyList()) }
    var voicesLoading by remember { mutableStateOf(false) }
    var service by remember { mutableStateOf<ReaderPlaybackService?>(null) }
    val playback by ReaderPlaybackService.state.collectAsState()

    val accent = GBookColors.ReaderAccent
    // Warm off-white on true black: the default page for every reader, no toggle required.
    val ink = if (settings.highContrast) Color(0xFF17171A) else GBookColors.ReaderInk
    val captionInk = remember(settings.highContrast) {
        Color(IllustrationPalette.captionInkArgb(settings.highContrast).toInt())
    }
    val highlights = remember(settings.highContrast) { readerHighlights(settings.highContrast) }
    // Same AMOLED shell as every sheet and dialog in the app, from one token.
    val chromeBg = if (settings.highContrast) Color(0xFFF0EFF2) else GBookColors.SheetSurface

    val context = LocalContext.current
    val appContext = context.applicationContext
    val sentenceIndex = source!!.sentenceIndex
    val scope = rememberCoroutineScope()
    var scrollJob by remember { mutableStateOf<Job?>(null) }
    var readerViewport by remember { mutableStateOf(0f to 0f) }
    // Measured chrome heights. The follower must never treat text under the top bar or behind the
    // floating player as readable space; those are exactly the places where the highlight used to
    // be clipped. The measurements change only when the chrome is shown or hidden, never per frame.
    var topChromeHeightPx by remember(book.id) { mutableStateOf(0f) }
    var bottomChromeHeightPx by remember(book.id) { mutableStateOf(0f) }
    // The selection pill replaces the player bar while a quote is active. Measuring it matters:
    // the follower's safe area stops at the top of the pill so spoken lines are never hidden
    // behind it.
    var selectionBarHeightPx by remember(book.id) { mutableStateOf(0f) }
    val density = LocalDensity.current
    val activeBottomChromePx = if (quoteMode) {
        maxOf(selectionBarHeightPx, bottomChromeHeightPx)
    } else {
        bottomChromeHeightPx
    }
    // The list's content padding and the follower's safe area come from ONE calculation. They used
    // to disagree: the list reserved 46dp at the top while the follower expected roughly 90dp. At
    // the start of a book there is no scrollable content above the first paragraph, so no amount of
    // scrolling could lift it to the focus line. It stayed under the header and looked clipped.
    val readerSafeArea = remember(
        readerViewport,
        topChromeHeightPx,
        activeBottomChromePx,
        quoteMode,
        chromeInsets,
        density
    ) {
        with(density) {
            readerSafeArea(
                viewportTop = readerViewport.first,
                viewportBottom = readerViewport.second,
                topChromePx = topChromeHeightPx,
                bottomChromePx = activeBottomChromePx,
                topFallbackPx = (chromeInsets.top + 80.dp).toPx(),
                bottomFallbackPx = 96.dp.toPx(),
                chromeGapPx = 16.dp.toPx(),
                // The true top anchor: about 7% of the usable viewport, capped at 20dp. The list's
                // top padding uses the same number, so the first sentence can reach it at scroll 0.
                focusInsetPx = minOf(
                    20.dp.toPx(),
                    (readerViewport.second - readerViewport.first).coerceAtLeast(0f) * ComfortZoneTopFraction
                ).coerceAtLeast(12.dp.toPx()),
                contentGapPx = 12.dp.toPx()
            )
        }
    }
    // Side margins are horizontal reading padding on the list itself, so every row (prose,
    // headings, quotes and illustrations) shares one left edge at any text size.
    val readerContentPadding = remember(readerSafeArea, density, settings.sideMarginsDp) {
        with(density) {
            val side = settings.sideMarginsDp.coerceIn(12f, 36f).dp
            androidx.compose.foundation.layout.PaddingValues(
                start = side,
                end = side,
                top = readerSafeArea.contentTopPx.toDp(),
                bottom = readerSafeArea.contentBottomPx.toDp()
            )
        }
    }
    // Chrome changes resize the safe area without changing the spoken sentence. Read the latest
    // value inside a follower without restarting it, so a tap that hides the top bar can no
    // longer start a second scroll against the one already in flight.
    val liveSafeArea = rememberUpdatedState(readerSafeArea)
    var restoredSentenceRevealed by remember(book.id, book.currentSentence) { mutableStateOf(false) }

    // Live layout coordinates of the active sentence. The follower asks this for the sentence's
    // current root bounds instead of trusting a cached number from an earlier frame. That is the
    // difference between "probably still there" and "measured where it is right now".
    val activeSentenceGeometry = remember(book.id) { ActiveSentenceGeometry() }

    DisposableEffect(book.id) {
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val playbackService = (binder as? ReaderPlaybackService.LocalBinder)?.service()
                service = playbackService
                playbackService?.loadBook(book.id, book.currentSentence)
                playbackService?.applyTts(tts.voiceName, tts.rate, tts.pitch)
            }
            override fun onServiceDisconnected(name: ComponentName?) { service = null }
        }
        val intent = ReaderPlaybackService.intent(appContext, ReaderPlaybackService.ACTION_LOAD, book.id)
        appContext.startService(intent)
        appContext.bindService(Intent(appContext, ReaderPlaybackService::class.java), connection, Context.BIND_AUTO_CREATE)
        onDispose {
            runCatching { service?.pause() }
            runCatching { appContext.unbindService(connection) }
            service = null
        }
    }

    // The voice dropdown needs a *temporary* second TextToSpeech instance. Loading it while the
    // reader opens competes with the real playback engine for the system service and made the
    // first Play tap wait. Load it only when the Settings sheet is actually opened.
    var voicesLoaded by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(showSettings, book.id) {
        if (!showSettings || voicesLoaded) return@LaunchedEffect
        voicesLoading = true
        voices = TtsVoiceLoader.load(appContext)
        voicesLoading = false
        voicesLoaded = true
    }

    DisposableEffect(tts) {
        service?.applyTts(tts.voiceName, tts.rate, tts.pitch)
        onDispose { }
    }

    // ---- speech primitives -------------------------------------------------------------
    // All scroll helpers are launched on the UI [scope] so service-side TTS callbacks can keep
    // the highlighted sentence visible without blocking composition.
    // ---- TTS auto-follow -------------------------------------------------------------
    // The page behaves like a page while listening, not like a teleprompter: the highlight walks
    // DOWN the screen as speech advances, and the page only steps when the highlight reaches the
    // bottom area. When it does step, the sentence it moved for is placed near the top of the
    // page, so the eye travels back up to the first lines of the screen instead of chasing the
    // bottom edge. That is the whole of the "highlight sits too low" fix.
    //
    // There is exactly ONE scroll mechanism for playback (the effect further down), plus one
    // independent one for the reader's own hands (the drag/fling observer). The follower reacts
    // only to a NEW spoken sentence, never to the page moving, which is what makes free scrolling
    // possible while TTS is playing.
    //
    //  - `userScrollHoldUntil`: a short window after a touch-driven scroll. The follower waits it
    //    out so it never yanks the page out from under a finger that is still dragging.
    //  - Paused or stopped: the follower does nothing at all, so the reader can scroll anywhere.
    //    Pressing play re-focuses the page on the sentence that is about to be spoken.
    var userScrollHoldUntil by remember { mutableStateOf(0L) }

    // The sentence the page has already been positioned for, so a redraw of the same sentence
    // never re-scrolls. Reset whenever playback stops or resumes.
    var followedSentence by remember(book.id) { mutableStateOf(-1) }

    // Tracks the speaking edge so "play was just pressed" can be told apart from "still speaking".
    var wasSpeaking by remember(book.id) { mutableStateOf(false) }
    // Remembered by the late-layout net so a settled page is corrected at most once per state.
    var lastLateCorrection by remember(book.id) { mutableStateOf("") }

    // Any touch-driven scroll extends the hold. A NestedScrollConnection sees finger drags and
    // flings but NOT our own animateScrollBy/scrollToItem calls, which is exactly the
    // distinction needed — `isScrollInProgress` alone cannot tell them apart and would keep the
    // hold permanently active once auto-follow started scrolling.
    val userScrollHoldMillis = 700L
    val scrollObserver = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == UserInput) {
                    userScrollHoldUntil = SystemClock.elapsedRealtime() + userScrollHoldMillis
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == UserInput && consumed.y != 0f) {
                    userScrollHoldUntil = SystemClock.elapsedRealtime() + userScrollHoldMillis
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                userScrollHoldUntil = SystemClock.elapsedRealtime() + userScrollHoldMillis
                return Velocity.Zero
            }
        }
    }

    /**
     * Jump to a paragraph and put it at the top of the page.
     *
     * Only explicit navigation uses this: a chapter pick, or the initial restore. Playback
     * following is handled by [followSpokenSentence], which keeps the spoken sentence on a focus
     * line rather than pinning paragraphs to the top. Two scroll mechanisms both claiming to know
     * where the highlight belongs is what once made the page scroll on every sentence.
     */
    fun jumpToParagraph(index: Int, smooth: Boolean) {
        if (index < 0) return
        // Images are their own rows now, so the paragraph index is never a valid item index.
        val item = readerRows.itemOf(index) ?: return
        scrollJob?.cancel()
        scrollJob = scope.launch {
            runCatching {
                if (smooth) listState.animateScrollToItem(item)
                else listState.scrollToItem(item)
            }
        }
    }

    /**
     * Places the sentence currently being spoken on the focus line.
     *
     * Called once per new spoken sentence, never while the page is only being dragged. Three cases
     * matter, and they are the three behaviours the reading page promises:
     *
     *  1. The sentence is comfortably on screen and playback was already running: do nothing. The
     *     highlight is allowed to walk down the page, which is what makes it read as a page.
     *  2. The sentence has reached the bottom area: glide it back up to the focus line near the
     *     top, so the reader's eye lands on the first lines of the page instead of at the very
     *     bottom edge.
     *  3. The reader scrolled away, or playback just resumed: bring the paragraph back if it left
     *     the screen at all, then settle the sentence on the focus line.
     *
     * A drag that is still in progress wins. The follower backs off rather than fighting the
     * finger; the next sentence will place the page again.
     */
    suspend fun followSpokenSentence(
        sentence: Int,
        paragraph: Int,
        forceFocus: Boolean
    ) {
        val holdRemaining = userScrollHoldUntil - SystemClock.elapsedRealtime()
        if (holdRemaining > 0) {
            delay(holdRemaining)
            if (SystemClock.elapsedRealtime() < userScrollHoldUntil) return
        }

        val area = liveSafeArea.value
        if (area.viewport.bottom - area.viewport.top <= 0f) return

        // The ONLY valid scroll target is the text row of this paragraph. If the mapping ever
        // resolves to an image row, back off instead of dragging the art under the highlight.
        val item = readerRows.itemOf(paragraph) ?: return
        if (readerRows.isImageItem(item)) return

        // Compose the row only when it is not there yet. A jolt to the focus line before
        // measuring, plus a second animated scroll after it, was the source of the two competing
        // animations after an inline image. Measuring the sentence where it actually is lets one
        // absolute target do the whole move, even when a tall plate is still on screen.
        val onScreen = listState.layoutInfo.visibleItemsInfo.any { it.index == item }
        if (!onScreen) runCatching { listState.scrollToItem(item) }

        var bounds = activeSentenceGeometry.await(sentence)
        if (bounds == null && !onScreen) bounds = activeSentenceGeometry.await(sentence)
        bounds = bounds ?: return

        // One decision, one glide. A hold that arrived while the row was being composed wins here
        // too, so the page never fights a finger that moved during the measurement.
        val userHeld = SystemClock.elapsedRealtime() < userScrollHoldUntil
        val target = sentenceFollowTarget(bounds, area, forceFocus, manualHold = userHeld) ?: return
        runCatching { listState.animateScrollToItem(item, target) }
    }

    fun startSentence(global: Int) {
        service?.speakSentence(global)
            ?: appContext.startService(ReaderPlaybackService.intent(appContext, ReaderPlaybackService.ACTION_PLAY_SENTENCE, book.id, global))
    }

    fun playPause() {
        service?.playPause() ?: startSentence(
            playback.activeSentence.takeIf { playback.bookId == book.id && it >= 0 }
                ?: book.currentSentence.takeIf { it in 0 until sentenceIndex.size }
                ?: 0
        )
    }

    fun skipSentence(delta: Int) {
        val svc = service
        if (svc != null) {
            if (delta > 0) svc.nextSentence() else svc.prevSentence()
            return
        }
        val visibleParagraph = readerRows.paragraphAt(listState.firstVisibleItemIndex) ?: 0
        val base = playback.activeSentence.takeIf { it >= 0 }
            ?: sentenceIndex.firstSentenceOf(visibleParagraph).takeIf { it >= 0 }
            ?: 0
        val target = (base + delta).coerceIn(0, (sentenceIndex.size - 1).coerceAtLeast(0))
        startSentence(target)
    }

    /**
     * Quote mode takes over the screen, so any speech in progress has to yield. Without this the
     * TTS highlight keeps advancing and auto-scrolling behind the highlighted sentences while the
     * reader is choosing a quote.
     */
    fun stopSpeechForQuote() {
        if (!playback.speaking) return
        // Pause (not STOP): the cursor stays exactly where it was, so if the reader changes their
        // mind after sharing they can press play and continue from the same sentence.
        val svc = service
        if (svc != null) {
            svc.pause()
            return
        }
        runCatching {
            appContext.startService(
                ReaderPlaybackService.intent(
                    appContext,
                    ReaderPlaybackService.ACTION_PLAY_PAUSE,
                    book.id,
                    playback.activeSentence.coerceAtLeast(0)
                )
            )
        }
    }

    // ---- Tap-to-select sentences (v1.4.5) ----------------------------------------------
    // One quote assembler feeds the word count, the card-fit label, Copy and Share. Building a
    // long multi-paragraph quote and measuring it with Paint is too expensive to repeat on the
    // main thread for every tap, so a flow computes the toolbar summary on Default.
    fun currentSelectionText(): String {
        val sel = selectionStore.current() ?: return ""
        return sentenceQuote(sel, sentenceIndex)
    }
    LaunchedEffect(book.id, selectionStore, sentenceIndex, book.title, book.author) {
        snapshotFlow { selectionStore.value }
            .distinctUntilChanged()
            .collectLatest { sel ->
                if (sel == null || sel.end >= sentenceIndex.size) {
                    selectionStore.summary = QuoteSummary()
                    return@collectLatest
                }
                val computed = withContext(Dispatchers.Default) {
                    val text = sentenceQuote(sel, sentenceIndex)
                    if (text.isBlank()) {
                        QuoteSummary()
                    } else {
                        QuoteSummary(
                            wordCount = countWords(text),
                            fitLabel = planForBody(
                                kind = StoryCardKind.Quote,
                                text = text,
                                title = book.title,
                                author = book.author,
                                measurer = AndroidTextMeasurer
                            ).statusLabel,
                            hasSelection = true
                        )
                    }
                }
                if (selectionStore.value == sel) selectionStore.summary = computed
            }
    }
    val quoteSummary = selectionStore.summary

    /** Long-press handler: select the whole sentence under the finger and enter quote mode. */
    fun beginSelection(globalSentence: Int) {
        val sentence = sentenceIndex.sentences.getOrNull(globalSentence) ?: return
        // A long-press enters quote mode, so it silences TTS for the same reason Share does:
        // the spoken highlight must not keep advancing and scrolling behind the quote.
        stopSpeechForQuote()
        selectionStore.sentences = sentenceIndex
        selectionStore.value = SentenceSelection(globalSentence, globalSentence)
        selectionStore.summary = QuoteSummary()
        haptics(HapticStyle.Handle)
        // Keep the long-pressed line clear of the pill that is about to appear.
        val item = readerRows.itemOf(sentence.paraIndex) ?: return
        val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == item } ?: return
        val safe = liveSafeArea.value.viewport
        val pillTop = readerViewport.second - selectionBarHeightPx - activeBottomChromePx
        if (visible.offset + visible.size > pillTop && pillTop > safe.top) {
            scope.launch {
                runCatching {
                    listState.animateScrollBy((visible.offset + visible.size - pillTop).coerceAtMost(120f * density.density))
                }
            }
        }
    }

    /**
     * Leaving quote mode. TTS is deliberately NOT resumed: the reader chose to stop listening in
     * order to work on a quote, and restarting audio under their hands after they close the
     * toolbar would be a surprise, not a convenience.
     */
    fun clearSelection() {
        selectionStore.value = null
        selectionStore.summary = QuoteSummary()
    }

    /**
     * Single tap on a sentence while quote mode is active. The range rules live in
     * [SentenceSelectionMath.tap]; a null result (tapping the only selected sentence) exits
     * quote mode cleanly.
     */
    fun onSentenceTap(globalSentence: Int) {
        val current = selectionStore.current() ?: return
        val next = SentenceSelectionMath.tap(current, globalSentence)
        if (next == null) {
            clearSelection()
        } else if (next != current && next.end < sentenceIndex.size) {
            selectionStore.value = next
            haptics(HapticStyle.Light)
        }
    }

    /** Seeds a one-sentence quote from the sentence TTS is paused on, if any. */
    fun seedSelectionFromTts(): Boolean {
        val active = playback.activeSentence.takeIf { playback.bookId == book.id && it >= 0 }
            ?: return false
        if (active !in 0 until sentenceIndex.size) return false
        stopSpeechForQuote()
        selectionStore.sentences = sentenceIndex
        selectionStore.value = SentenceSelection(active, active)
        selectionStore.summary = QuoteSummary()
        haptics(HapticStyle.Handle)
        return true
    }

    fun shareSelectedQuote() {
        val quote = currentSelectionText()
        if (quote.isBlank()) return
        // Keep the last highlight with the book so a full archive can restore it. This is a
        // single string in the books JSON, not a second copy of the source text.
        store.saveQuote(book.id, quote)
        val startSentence = selectionStore.current() ?: return
        val paragraph = sentenceIndex.sentences.getOrNull(startSentence.start)?.paraIndex ?: 0
        scope.launch {
            shareQuote(
                context = context,
                book = book,
                quote = quote,
                // Live paragraph + live count, not the persisted snapshot: the quote card must
                // report the chapter the reader is actually looking at. renderQuoteCards turns
                // these into the same readingProgress() the Stats page and the progress card use,
                // so all four surfaces agree on chapter number, chapter total and percentage.
                paragraph = paragraph,
                paragraphCount = bookParagraphs.size
            )
            haptics(HapticStyle.Medium)
            clearSelection()
        }
    }

    fun copySelectedQuote() {
        val quote = currentSelectionText()
        if (quote.isBlank()) return
        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager
        val copied = runCatching {
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("G-Book quote", quote))
        }.isSuccess && clipboard != null
        if (copied) {
            haptics(HapticStyle.Confirm)
            Toast.makeText(context, "Quote copied", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Could not copy quote", Toast.LENGTH_SHORT).show()
        }
    }

    fun gotoChapter(i: Int) {
        val p = chapterSpan.start(i)
        if (p >= 0) {
            // A quote belongs to the chapter it was made in. Leaving that chapter must not keep
            // highlighting sentences in the new one, so the selection closes with the jump.
            clearSelection()
            val chapterSentence = sentenceIndex.firstSentenceAtOrAfter(p)
            // A paired heading starts on its eyebrow; land there so the chapter opens above the
            // label instead of with the eyebrow scrolled off the top edge.
            jumpToParagraph(headingRoles.runStart(p), smooth = false)
            if (chapterSentence >= 0) {
                service?.seekToSentence(chapterSentence)
                    ?: appContext.startService(
                        ReaderPlaybackService.intent(
                            appContext,
                            ReaderPlaybackService.ACTION_SEEK_SENTENCE,
                            book.id,
                            chapterSentence
                        )
                    )
            }
            val latestBook = store.books().firstOrNull { it.id == book.id } ?: book
            onProgressChange(
                latestBook.copy(
                    currentParagraph = p,
                    currentSentence = chapterSentence.takeIf { it >= 0 }
                        ?: latestBook.currentSentence,
                    paragraphScrollOffset = 0,
                    paragraphCount = bookParagraphs.size,
                    finished = false,
                    lastReadAt = System.currentTimeMillis(),
                    // Read the id from `chapterSpan`, the same map the picker indexes and the same
                    // one readingProgress() builds. This used to re-filter `book.chapters` inline,
                    // which produces a different list whenever front matter is dropped — so index
                    // `i` from the picker pointed at the wrong chapter and a bogus id was stored.
                    currentChapterId = chapterSpan.navigationId(i).takeIf { it.isNotBlank() }
                )
            )
        }
    }

    LaunchedEffect(book.id, sentenceIndex) {
        // The saved paragraph is authoritative. A sentence number can be stale after a TOC
        // reindex or an older import, and following it blindly used to drop a reader back to
        // the cover. Use it only when it actually addresses the saved paragraph.
        val savedParagraph = book.currentParagraph.coerceIn(0, bookParagraphs.lastIndex.coerceAtLeast(0))
        val savedSentence = sentenceIndex.sentences.getOrNull(book.currentSentence)
            ?.takeIf { it.paraIndex == savedParagraph }
        // First compose the sentence's paragraph. Its text-layout callback then performs the
        // small line-level adjustment needed when the sentence sits deep inside a long paragraph.
        val savedOffset = if (savedSentence == null) book.paragraphScrollOffset.coerceAtLeast(0) else 0
        // A saved position on a paired headline restores to the eyebrow above it, so the chapter
        // opens with its full heading stack on screen.
        val restoreParagraph = headingRoles.runStart(savedParagraph)
        val restoreOffset = if (restoreParagraph == savedParagraph) savedOffset else 0
        listState.scrollToItem(readerRows.itemOfOrClamped(restoreParagraph), restoreOffset)
    }

    // Auto-follow: react to a new spoken sentence, never to the page moving.
    //
    // Keying on the sentence (not on its measured bounds) is the important part. Bounds change on
    // every scroll frame, so an effect keyed on them used to fight the reader's finger; keying on
    // the sentence means the page is free while the voice reads the current sentence, and the
    // moment the voice moves on the page glides back to it.
    //
    // The bounds are re-read after the row has laid out, because the previous sentence's numbers
    // are stale the instant the highlight moves.
    //
    // Playback start/stop bookkeeping lives in the same effect so the two can never disagree:
    // stopping clears the "already followed" mark, which is what gives free scrolling while
    // paused, and starting clears it again and asks for a re-focus, which is what puts the page
    // back on the highlight when play is pressed.
    // Deliberately not keyed on readerSafeArea: a chrome tap resizes the safe area but must not
    // restart the follower for a sentence it is already handling.
    LaunchedEffect(playback.activeSentence, playback.speaking, playback.bookId) {
        if (!playback.speaking || playback.bookId != book.id) {
            wasSpeaking = false
            followedSentence = -1
            return@LaunchedEffect
        }
        val sentence = playback.activeSentence
        if (sentence < 0) return@LaunchedEffect
        val area = liveSafeArea.value
        val viewportHeight = area.viewport.bottom - area.viewport.top
        if (viewportHeight <= 0f) return@LaunchedEffect

        // A fresh play press always re-focuses, even when the highlight is already comfortable:
        // the reader asked to listen, so the page should show what is being read. The edge is
        // only consumed here, after the guards, so a not-yet-measured page cannot swallow it.
        val resumed = !wasSpeaking
        wasSpeaking = true
        if (sentence == followedSentence && !resumed) return@LaunchedEffect

        val previousParagraph = sentenceIndex.sentences.getOrNull(followedSentence)?.paraIndex ?: -1
        // Force alignment once when the voice crosses an image row. The flag belongs to THIS
        // utterance: latching it into Compose state let a later layout pass keep yanking the
        // page back to the artwork even after the reader had moved to the highlighted text.
        val imageTransition = followedSentence >= 0 &&
            readerRows.hasImageBetween(previousParagraph, playback.activeParagraph)
        followedSentence = sentence
        val paragraph = playback.activeParagraph.coerceAtLeast(0)
        val forceFocus = resumed || imageTransition

        // A new utterance supersedes any correction still animating for the old one. Otherwise a
        // long image row can keep the previous scroll running and pin the page to the artwork.
        scrollJob?.cancel()
        scrollJob = scope.launch {
            runCatching {
                followSpokenSentence(
                    sentence = sentence,
                    paragraph = paragraph,
                    forceFocus = forceFocus
                )
            }
        }
    }

    // Late-layout safety net.
    //
    // The follow effect above runs once per spoken sentence, which is the right cadence for
    // scrolling. It cannot, by itself, notice a row that changes size after the follower has
    // finished: an illustration finishing its decode reserves the same height it claimed, but a
    // font that has only just finished asking for a reflow, or a measured row that was still
    // settling when the follower's one settle pass ran, can still shift the active sentence. This
    // effect watches the active row's measured size and corrects it once when it changes while TTS
    // is speaking, so the sentence is dragged back on screen instead of drifting off it.
    // It deliberately does not key on scroll position: that changes on every frame of a 120Hz
    // animation and would start a second scroll fighting the one already in flight. A row's size
    // only changes when something real in the layout changed, which is the signal we want.
    // The correction is deduplicated by sentence, row size and focus line. Repeating it on an
    // already settled page is exactly what used to shake the screen until the next sentence.
    val activeTextItem = readerRows.itemOf(playback.activeParagraph) ?: -1
    // layoutInfo changes on every scroll frame. Deriving only the one row size here keeps a
    // 120 Hz scroll from recomposing the whole reader just to rediscover that the size is unchanged.
    val activeRowSize by remember(activeTextItem, listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == activeTextItem }?.size ?: -1
        }
    }
    val focusLineKey = readerSafeArea.focusTop.roundToInt()
    LaunchedEffect(activeRowSize, playback.speaking, playback.bookId, playback.activeSentence, focusLineKey) {
        if (!playback.speaking || playback.bookId != book.id) return@LaunchedEffect
        val sentence = playback.activeSentence
        if (sentence < 0) return@LaunchedEffect
        val area = liveSafeArea.value
        if (area.viewport.bottom - area.viewport.top <= 0f) return@LaunchedEffect

        // Two frames and a fresh size check make sure a row that is still being measured cannot
        // start a correction against a half-finished layout.
        withFrameNanos { }
        if (scrollJob?.isActive == true || listState.isScrollInProgress) return@LaunchedEffect
        withFrameNanos { }
        if (activeTextItem < 0 || readerRows.isImageItem(activeTextItem)) return@LaunchedEffect
        val currentSize = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == activeTextItem }?.size ?: -1
        if (currentSize != activeRowSize) return@LaunchedEffect
        val settled = activeSentenceGeometry.measure(sentence) ?: return@LaunchedEffect
        // A late layout pass only repairs geometry that actually moved. It never re-asserts the
        // image-crossing focus, which used to drag the page back under the reader's finger.
        val userHeld = SystemClock.elapsedRealtime() < userScrollHoldUntil
        val target = sentenceFollowTarget(settled, area, force = false, manualHold = userHeld)
        val key = lateCorrectionKey(sentence, activeRowSize, area.focusTop)
        if (!shouldRunLateCorrection(
                speaking = playback.speaking,
                followActive = scrollJob?.isActive == true,
                scrollInProgress = listState.isScrollInProgress,
                userHeld = userHeld,
                target = target,
                key = key,
                lastKey = lastLateCorrection
            )
        ) return@LaunchedEffect

        // One owner, one absolute target, one correction for this layout state. Repeating the
        // same key is what produced the up-and-down shake after an inline image.
        lastLateCorrection = key
        scrollJob = scope.launch {
            runCatching {
                val offset = sentenceFollowTarget(
                    activeSentenceGeometry.measure(sentence) ?: settled,
                    area,
                    force = false,
                    manualHold = SystemClock.elapsedRealtime() < userScrollHoldUntil
                ) ?: return@launch
                listState.animateScrollToItem(activeTextItem, offset)
            }
        }
    }

    fun exitToLibrary() {
        scrollJob?.cancel()
        service?.pause()
        val firstItem = listState.firstVisibleItemIndex
        val paragraph = readerRows.paragraphAt(firstItem)?.coerceIn(0, bookParagraphs.lastIndex.coerceAtLeast(0))
            ?: 0
        // An image row has no paragraph scroll offset of its own; the row above it is already
        // completely off screen, so zero is the only meaningful saved offset.
        val offset = if (readerRows.isImageItem(firstItem)) 0
        else listState.firstVisibleItemScrollOffset.coerceAtLeast(0)
        val sentence = playback.activeSentence.takeIf {
            playback.bookId == book.id && it >= 0
        }
            ?: sentenceIndex.firstSentenceOf(paragraph).takeIf { it >= 0 }
            ?: book.currentSentence
        // Pausing TTS can persist listening time. Merge the final reading position into that
        // freshest stored book instead of overwriting it with an older Compose snapshot.
        val latestBook = store.books().firstOrNull { it.id == book.id } ?: book
        val finished = latestBook.finished || paragraph >= bookParagraphs.lastIndex
        onExitRequest(
            latestBook.copy(
                currentParagraph = paragraph,
                currentSentence = sentence,
                paragraphScrollOffset = offset,
                paragraphCount = bookParagraphs.size,
                finished = finished,
                // Keep the tab, the flag and the percentage in step: reaching the last
                // paragraph must move the book to Finished, not just light up a badge.
                category = if (finished) BookCategory.Finished else latestBook.category,
                lastReadAt = System.currentTimeMillis()
            )
        )
    }

    // In quote mode Back leaves selection first, the same way X and Cancel do. It must not exit
    // the book and discard the reader's position while they are adjusting a quote.
    BackHandler(onBack = {
        if (selectionStore.value != null) clearSelection() else exitToLibrary()
    })

    val latestPlayPause by rememberUpdatedState { playPause() }
    val latestNext by rememberUpdatedState { skipSentence(+1) }
    val latestPrev by rememberUpdatedState { skipSentence(-1) }
    val bridgeController = object : ReaderBridge.Controller {
        override fun nextSentence() = latestNext()
        override fun prevSentence() = latestPrev()
        override fun playPause() = latestPlayPause()
    }
    DisposableEffect(bridgeController) {
        ReaderBridge.controller = bridgeController
        // Only clear our own registration. A new reader may already have replaced it while this
        // one was being disposed, and clearing that would silently break its volume keys.
        onDispose {
            if (ReaderBridge.controller === bridgeController) ReaderBridge.controller = null
        }
    }

    // Derive lightweight UI values from scroll state, but debounce disk persistence so a fast
    // 120 Hz fling never performs storage work on every paragraph boundary/frame.
    val liveProgressState = remember(book, bookParagraphs.size) {
        derivedStateOf {
            val visibleIndex = listState.firstVisibleItemIndex
            val visibleInfo = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == visibleIndex }
            // How far the visible block has been scrolled through. Character weights turn this
            // into a real intra-chapter percentage instead of a count of TOC entries.
            val blockFraction = if (visibleInfo != null && visibleInfo.size > 0) {
                (listState.firstVisibleItemScrollOffset.toFloat() / visibleInfo.size)
                    .coerceIn(0f, 1f)
            } else {
                0f
            }
            // An eyebrow is the top line of the title beneath it and belongs to that chapter, so
            // the progress model and the top bar attribute it to the headline paragraph.
            readingProgress(
                book = book,
                currentParagraph = headingRoles.chapterParagraph(
                    readerRows.paragraphAt(visibleIndex) ?: 0
                ),
                paragraphCount = bookParagraphs.size,
                finished = book.finished,
                scrollFraction = blockFraction
            )
        }
    }
    // The top bar reads progress through its own derived values so a scroll pixel never
    // recomposes the whole reader body. Only the chapter number (for the Contents sheet) is read
    // here, and it changes only when the reader crosses a chapter boundary.
    val chapterIdx by remember(book.id, liveProgressState) {
        derivedStateOf { liveProgressState.value.chapterIndex }
    }
    // One list, two surfaces: the top bar and the Contents sheet both print these names.
    val chapterLabels = remember(chapterSpan) { chapterSpan.displayLabels() }
    val latestProgressChange by rememberUpdatedState(onProgressChange)
    val latestBookSnapshot by rememberUpdatedState(book)

    LaunchedEffect(book.id, bookParagraphs.size) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collectLatest { (visibleItem, visibleOffset) ->
                delay(250)
                val paragraph = headingRoles.chapterParagraph(readerRows.paragraphAt(visibleItem) ?: 0)
                    .coerceIn(0, bookParagraphs.lastIndex.coerceAtLeast(0))
                val offset = if (readerRows.isImageItem(visibleItem)) 0 else visibleOffset.coerceAtLeast(0)
                val sentence = playback.activeSentence.takeIf {
                    playback.bookId == book.id && it >= 0
                }
                    ?: sentenceIndex.firstSentenceOf(paragraph).takeIf { it >= 0 }
                    ?: latestBookSnapshot.currentSentence
                if (
                    paragraph != latestBookSnapshot.currentParagraph ||
                    offset != latestBookSnapshot.paragraphScrollOffset ||
                    sentence != latestBookSnapshot.currentSentence
                ) {
                    val latestBook = store.books().firstOrNull { it.id == book.id } ?: latestBookSnapshot
                    // Keep the stored chapter id in step with the stored paragraph. It used to be
                    // written only by a chapter jump, so it went stale the moment the reader
                    // scrolled out of that chapter — and since readingProgress() prefers a
                    // matching id, Stats, the progress card and the backup export could all
                    // disagree with the reader about which chapter was current.
                    val liveChapterId = chapterSpan
                        .navigationId(chapterSpan.at(paragraph))
                        .takeIf { it.isNotBlank() }
                    latestProgressChange(
                        latestBook.copy(
                            currentParagraph = paragraph,
                            currentSentence = sentence,
                            paragraphScrollOffset = offset,
                            paragraphCount = bookParagraphs.size,
                            finished = latestBook.finished || paragraph >= bookParagraphs.lastIndex,
                            lastReadAt = System.currentTimeMillis(),
                            currentChapterId = liveChapterId
                        )
                    )
                }
            }
    }

    // AppHost already locks LocalDensity.fontScale to 1f for the whole app. Keep the reader body
    // controlled only by its own slider, never by Android's oversized system font setting.
    val readSize = settings.textSizeSp

    // ---- opening hand-off -------------------------------------------------------------
    // The blank black frame came from ordering: the loader used to fade out on a timer, be
    // removed, and only then did the reader compose and start its own fade-in — leaving a stretch
    // of empty paper in between. Now the loader is drawn ON TOP of the reader and only leaves
    // once the reader is genuinely ready, so the two cross-fade and the paper is never empty.
    //
    // "Ready" means both of these, not just the first:
    //   1. the icon fill has run its course (the animation the reader was promised), and
    //   2. the reading list has laid out real paragraphs. A timer alone cannot know this — on a
    //      long book the list can still be empty when the fill finishes, which is exactly how the
    //      black page appeared.
    var fillStart by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(book.id) { fillStart = true }
    // State is passed down unread. Reading .value here would recompose this whole screen on every
    // animation frame; the icon reads it inside its draw phase instead.
    val fillLevel = animateFloatAsState(
        targetValue = if (fillStart) 1f else 0f,
        animationSpec = tween(
            if (reduceMotion) 0 else OpeningFillMillis,
            easing = FastOutSlowInEasing
        ),
        label = "openingFill"
    )

    var fillDone by remember(book.id) { mutableStateOf(false) }
    var listLaidOut by remember(book.id) { mutableStateOf(false) }
    var loaderMounted by remember(book.id) { mutableStateOf(true) }
    val contentReady = fillDone && listLaidOut

    LaunchedEffect(book.id) {
        delay(if (reduceMotion) OpeningFillStaticMillis else OpeningFillMillis.toLong())
        fillDone = true
    }
    LaunchedEffect(book.id, listState) {
        // First non-zero layout pass means paragraphs are actually on screen. Then one more frame
        // so the restored scroll position has been applied before we uncover it.
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        withFrameNanos { }
        listLaidOut = true
    }

    // The cross-fade is deliberately staggered rather than simultaneous.
    //
    // `contentReady` drives two things on different schedules: the reading page starts fading in
    // immediately, while the loader waits [OpeningRevealLeadMillis] before it even begins to
    // dissolve. That overlap is the whole point — if both ran at once the loader's opaque paper
    // would still be fully covering the page for most of the fade, and the page would only appear
    // in the final few frames, which reads as a cut rather than a transition.
    var revealStarted by remember(book.id) { mutableStateOf(false) }
    var loaderExiting by remember(book.id) { mutableStateOf(false) }

    LaunchedEffect(book.id, contentReady) {
        if (!contentReady) return@LaunchedEffect
        revealStarted = true
        if (!reduceMotion) delay(OpeningRevealLeadMillis.toLong())
        loaderExiting = true
        delay(if (reduceMotion) 0L else OpeningFadeMillis.toLong())
        loaderMounted = false
    }

    // The reading page rises and fades in underneath the dissolving loader.
    val revealAlpha by animateFloatAsState(
        targetValue = if (revealStarted) 1f else 0f,
        animationSpec = tween(
            if (reduceMotion) 0 else OpeningRevealMillis,
            easing = FastOutSlowInEasing
        ),
        label = "openingReveal"
    )
    val revealRise by animateFloatAsState(
        targetValue = if (revealStarted) 0f else 14f,
        animationSpec = tween(
            if (reduceMotion) 0 else OpeningRevealMillis,
            easing = FastOutSlowInEasing
        ),
        label = "openingRevealRise"
    )

    // ---- reading surface -------------------------------------------------------------
    // Single tap on a sentence toggles chrome, or adjusts the quote while quote mode is active.
    // A long-press selects that whole sentence; a double tap starts TTS from it. Each paragraph
    // owns a stable tap detector and consumes nothing else, so the LazyColumn always keeps its
    // native scrolling — including while a quote is highlighted. There is no root pointer
    // capture, no drag state and no handle overlay in this model.
    Box(
        Modifier
            .fillMaxSize()
            .background(paper)
    ) {
        // The viewport is measured on a stable wrapper rather than on the animated LazyColumn:
        // the opening reveal translates the list by a few pixels, and measuring the translated
        // node would update readerViewport (and recompose the whole page) on every reveal frame.
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInRoot()
                    readerViewport = bounds.top to bounds.bottom
                }
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = revealAlpha
                    translationY = revealRise
                }
                .nestedScroll(scrollObserver),
            contentPadding = readerContentPadding
        ) {
            items(
                items = readerRows.items,
                key = { row ->
                    when (row) {
                        is ReaderRow.Text -> "text:${row.paragraph}"
                        is ReaderRow.Image -> "image:${row.paragraph}:${row.ordinal}:${row.image.path}"
                    }
                },
                contentType = { row -> if (row is ReaderRow.Text) "text" else "image" }
            ) { row ->
                when (row) {
                    is ReaderRow.Image -> InlineBookImage(
                        image = row.image,
                        highContrast = settings.highContrast
                    ) { viewerImage = it }
                    is ReaderRow.Text -> {
                        val i = row.paragraph
                        val paraText = bookParagraphs.getOrNull(i).orEmpty()
                        val activePara = if (playback.bookId == book.id) playback.activeParagraph else -1
                        // Intersect the global quote with this paragraph's sentence range. This is
                        // derived per row, so a tap repaints only the paragraphs whose highlight
                        // actually changed and never touches rows outside the viewport.
                        val paragraphSelection by remember(i) {
                            derivedStateOf {
                                selectionStore.value?.let { sel ->
                                    SentenceSelectionMath.paragraphRange(
                                        sel,
                                        sentenceIndex.sentenceRangeOf(i)
                                    )
                                }
                            }
                        }
                        ParagraphItem(
                            text = paraText,
                            index = i,
                            fontSizeSansScale = readSize,
                            fontWeight = settings.fontWeight,
                            lineSpacing = settings.lineSpacing,
                            headingRole = headingRoles.roleAt(i),
                            precededByEyebrow = headingRoles.roleAt(i - 1) == HeadingRole.EYEBROW,
                            headingAccent = headingAccent,
                            ink = ink,
                            captionInk = captionInk,
                            highlights = highlights,
                            // Quote mode owns the highlight. Leaving the TTS range in place would
                            // paint a second colour under the selection and make the visible span
                            // disagree with the text that gets copied.
                            activeSentenceIndex = if (!quoteMode && activePara == i) {
                                playback.activeSentence
                            } else {
                                -1
                            },
                            sentenceIndex = sentenceIndex,
                            paraLower = paragraphLower(i, sentenceIndex),
                            selectionRange = paragraphSelection,
                            style = semantics.styleAt(i),
                            inlineSpans = semantics.spansAt(i),
                            marker = semantics.markerAt(i),
                            quoteAccent = quoteAccent,
                            quoteMode = quoteMode,
                            activeSentenceGeometry = activeSentenceGeometry,
                            needsActiveSentenceMeasure = !restoredSentenceRevealed && playback.bookId == book.id,
                            onActiveSentenceLayout = { top, bottom ->
                                if (!restoredSentenceRevealed && playback.bookId == book.id) {
                                    restoredSentenceRevealed = true
                                    scope.launch {
                                        revealSentence(
                                            listState,
                                            readerSafeArea.viewport,
                                            top,
                                            bottom,
                                            readerSafeArea.focusTop
                                        )
                                    }
                                }
                            },
                            onSingleTap = {
                                chrome = !chrome
                                onSystemUi(chrome)
                            },
                            onSentenceTap = { g -> onSentenceTap(g) },
                            onSentenceLongPress = { g -> beginSelection(g) },
                            onDoubleTapSentence = { g -> clearSelection(); startSentence(g) }
                        )
                    }
                }
            }
        }
        }

        // Chrome fades in place. A vertical slide would push the top bar partly off the top edge
        // while the system bars are changing, which is exactly what cut the title and the Share /
        // Settings buttons in half when fullscreen was toggled.
        //
        // Gated on `contentReady` as well as `chrome`: without it the bar is already visible on
        // the reader's very first composition, so it snaps in at full opacity underneath the
        // opening screen — a hard cut the instant that screen leaves. Waiting for the reveal lets
        // the bar fade in alongside the text, so the whole page arrives as one movement.
        AnimatedVisibility(
            visible = chrome && contentReady,
            enter = if (reduceMotion) EnterTransition.None else GBookMotion.fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else GBookMotion.fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onGloballyPositioned { topChromeHeightPx = it.size.height.toFloat() }
        ) {
            TopBar(
                book = book,
                settings = settings,
                chromeInsets = chromeInsets,
                progressState = liveProgressState,
                chapterLabels = chapterLabels,
                chromeBg = chromeBg,
                onBack = { exitToLibrary() },
                onOpenChapters = { showChapters = true },
                quoteMode = quoteMode,
                onExitQuote = { clearSelection() },
                onShare = {
                    when {
                        // A selection already exists, so share exactly what is highlighted.
                        selectionStore.value != null -> shareSelectedQuote()
                        // Otherwise pick up where TTS is, so the common case is one tap.
                        seedSelectionFromTts() -> {
                            // The seeding helper pauses speech itself, so every entry into quote
                            // mode uses the same exact offsets and the same highlight.
                            Toast.makeText(
                                context,
                                "Tap another sentence to extend the quote, then tap Share.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        else -> Toast.makeText(
                            context,
                            "Long-press any sentence to start a quote.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                onOpenSettings = { showSettings = true }
            )
        }
        AnimatedVisibility(
            visible = chrome && contentReady && !quoteMode,
            enter = if (reduceMotion) EnterTransition.None else GBookMotion.fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else GBookMotion.fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onGloballyPositioned { bottomChromeHeightPx = it.size.height.toFloat() }
        ) {
            PlayerBar(
                speaking = playback.speaking,
                enabled = playback.engineReady,
                accent = accent,
                chromeInsets = chromeInsets,
                onPrev = { skipSentence(-1) },
                onNext = { skipSentence(+1) },
                onPlayPause = { playPause() }
            )
        }

        // Selection toolbar: replaces the player bar while a passage is highlighted.
        AnimatedVisibility(
            visible = quoteMode,
            enter = if (reduceMotion) EnterTransition.None else GBookMotion.fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else GBookMotion.fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onGloballyPositioned { selectionBarHeightPx = it.size.height.toFloat() }
        ) {
            SelectionToolbar(
                accent = accent,
                chromeInsets = chromeInsets,
                selectedWordCount = quoteSummary.wordCount,
                fitLabel = quoteSummary.fitLabel,
                hasSelection = quoteSummary.hasSelection,
                onShare = { shareSelectedQuote() },
                onCopy = { copySelectedQuote() },
                onCancel = { clearSelection() }
            )
        }

        // The opening screen, drawn last so it sits above everything until the page is ready.
        // It is deliberately a sibling of the reading surface rather than an early return: the
        // reader has to be composing and laying out underneath it, otherwise there is nothing to
        // reveal and the paper sits empty — which is the blank black page this replaces.
        if (loaderMounted) {
            LoadingPage(
                book = book,
                paper = paper,
                highContrast = settings.highContrast,
                chromeInsets = chromeInsets,
                fill = if (reduceMotion) FullOpeningFill else fillLevel,
                exiting = loaderExiting
            )
        }
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            tts = tts,
            voices = voices,
            voicesLoading = voicesLoading,
            engineError = playback.engineError,
            onSettings = { next -> settings = next; store.saveReaderSettings(next) },
            onTts = { next -> tts = next; store.saveTtsSettings(next); service?.applyTts(next.voiceName, next.rate, next.pitch) },
            onDismiss = { showSettings = false }
        )
    }

    if (showChapters) {
        ChaptersDialog(
            labels = chapterLabels,
            depths = (0 until chapterSpan.count).map { chapterSpan.depth(it) },
            current = chapterIdx,
            onPick = { i -> gotoChapter(i); showChapters = false },
            onDismiss = { showChapters = false }
        )
    }

    viewerImage?.let { image ->
        ImageViewerDialog(image = image, onDismiss = { viewerImage = null })
    }
}

/**
 * First flat [SentenceIndex] global belonging to [para], else the previous paragraph's head, else 0.
 * Lets us map a scroll position to a playable sentence and keep double-tap within a paragraph coherent.
 */
private fun paragraphLower(
    para: Int,
    index: SentenceIndex
): Int {
    var g = index.firstSentenceOf(para)
    if (g < 0) {
        // Empty paragraph (spacer) -> play from the next sentence at/after this para.
        // Binary search rather than a linear scan: this runs once per visible paragraph on every
        // recomposition, so an O(n) scan over every sentence was costing real frames.
        g = index.firstSentenceAtOrAfter(para)
    }
    if (g < 0) {
        // Paragraphs with no sentences in the flat index at all -> fall back to the last globe.
        g = (index.size - 1).coerceAtLeast(0)
    }
    return g
}

// ---- Opening state -------------------------------------------------------------

/**
 * How long the reading page takes to fade and rise into place.
 *
 * Deliberately longer than the loader's own fade, and it starts first, so the two overlap almost
 * entirely. The page reaches full strength roughly as the loader finishes dissolving, which means
 * the transition *ends* on text rather than on an empty screen — the previous arrangement ended
 * with the last of the loader dissolving and the page snapping in behind it.
 */
private const val OpeningRevealMillis = 560

/**
 * How long the reading page fades in before the loader begins to dissolve. This overlap is what
 * turns a cut into a transition: without it the loader's opaque paper covers the page for the
 * whole fade and the page only appears in the last few frames.
 */
private const val OpeningRevealLeadMillis = 120

/** How long the icon takes to fill from empty to full. */
private const val OpeningFillMillis = 900

/**
 * How long the fully-filled icon is held when the reader has motion turned off. Not zero: with
 * animations disabled the fill is a still frame, and a still frame that appears and vanishes
 * between two frames is indistinguishable from no loading screen at all.
 */
private const val OpeningFillStaticMillis = 350L

/** Duration of the cross-fade between the opening screen and the reading page. */
private const val OpeningFadeMillis = 320

/**
 * The violet the opening icon fills with.
 *
 * Deliberately deeper than the app's accent (#CDB7FF). The accent is a pale lavender; washing
 * the tile with it bleached the G out to near-white and the mark stopped reading as a logo. This
 * deeper tone keeps the G's bright outline legible against a saturated tile, so the result looks
 * like liquid rising in a container rather than a glowing square.
 */
private val OpeningFillViolet = Color(0xFF7B5FD6)
/** Immutable-for-this-process states for the two non-animated opening cases. */
private val ZeroOpeningFill: State<Float> = mutableStateOf(0f)
private val FullOpeningFill: State<Float> = mutableStateOf(1f)

/**
 * The book-opening screen.
 *
 * The visual is the G-Book icon itself, dimmed to a ghost, with the app's purple accent filling it
 * from the bottom up — a battery-style fill over the brand mark. That was chosen over a spinner or
 * a wave because the icon is already the thing the reader just tapped in the launcher, so the
 * opening screen reads as *this app coming up* rather than as an anonymous wait.
 *
 * [fill] is driven from outside (see the hand-off in [ReaderScreen]) rather than animated here.
 * That matters: the screen has to stay put until the reading page is genuinely ready, and a
 * self-contained animation would have no way to know when that is.
 *
 * [exiting] fades the content out while the paper stays exactly as it is — and the paper is
 * pixel-identical to the reading page behind it, so the hand-off has no flash, no gap and no
 * blank frame.
 */
@Composable
private fun LoadingPage(
    book: Book,
    paper: Color,
    highContrast: Boolean,
    chromeInsets: ChromeSafeInsets,
    fill: State<Float>,
    exiting: Boolean
) {
    val fg = if (highContrast) Color(0xFF17171A) else GBookColors.ReaderInk
    val sub = if (highContrast) Color(0xFF4A4A55) else Color(0xFFB8AEBF)
    val accent = if (highContrast) Color(0xFF17171A) else GBookColors.ReaderAccent
    val reduceMotion = rememberReduceMotion()

    // No entrance fade: the first frame after a tap must already show the title and the icon.
    // An alpha ramp starting at zero looked like a blank black screen before the loader appeared.
    // The screen still has a distinct exit animation, which is the part readers actually see.
    val enterAlpha = 1f
    val enterRise = 0f
    // Exit: content fades out and drifts up a touch, as though the page is settling into place.
    val exitAlpha by animateFloatAsState(
        targetValue = if (exiting) 0f else 1f,
        animationSpec = tween(if (reduceMotion) 0 else OpeningFadeMillis, easing = FastOutSlowInEasing),
        label = "openingExitAlpha"
    )
    val exitRise by animateFloatAsState(
        targetValue = if (exiting) -10f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else OpeningFadeMillis, easing = FastOutSlowInEasing),
        label = "openingExitRise"
    )

    // The paper backing is drawn INSIDE the fading layer, not on the root. It used to sit on the
    // root Box, which meant it stayed fully opaque right up to the frame the loader unmounted —
    // so the reading page underneath was hidden for the entire fade and then appeared all at
    // once. That was the "harsh cut". Now the paper dissolves along with the icon and the page
    // rises through it.
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = exitAlpha }
            .background(paper)
            .padding(
                start = 28.dp + chromeInsets.start,
                end = 28.dp + chromeInsets.end,
                top = chromeInsets.top,
                bottom = chromeInsets.bottom
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                // Entrance and exit compose into one alpha/offset, so the hand-off never resets
                // a running animation and therefore never stutters. The root already carries
                // exitAlpha, so this layer only adds the entrance fade.
                alpha = enterAlpha
                translationY = enterRise + exitRise
            }
        ) {
            OpeningIconFill(
                accent = accent,
                progress = fill,
                side = 108.dp
            )
            Spacer(Modifier.height(26.dp))
            Text(
                text = book.title,
                color = fg,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            if (book.author.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = book.author,
                    color = sub,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = "Opening your book…",
                color = sub,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        }
    }
}

/**
 * The G-Book mark filling with the accent colour from the bottom up.
 *
 * Three passes, in order, on one [Canvas]:
 *  1. the icon at low alpha — the "dimmed" state the reader sees first,
 *  2. the same icon at full strength inside a clip that rises with [progress], so the logo
 *     resolves out of the dark instead of simply appearing,
 *  3. a translucent accent wash over that clipped region, which is what makes the filled part
 *     read as *purple liquid* rather than just a brighter logo, plus a bright waterline so the
 *     leading edge has a definite position.
 *
 * The wash uses SrcAtop so it tints only the pixels the icon actually covers — the transparent
 * corners of the rounded tile stay transparent instead of painting a purple square.
 */
@Composable
private fun OpeningIconFill(
    accent: Color,
    progress: State<Float>,
    modifier: Modifier = Modifier,
    side: Dp = 108.dp
) {
    val resources = LocalContext.current.resources
    // Decoded once per process; the logo is small and never changes at runtime.
    val icon by produceState<android.graphics.Bitmap?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.decodeResource(resources, id.gerry.gbook.R.drawable.ic_logo)
            }.getOrNull()
        }
    }

    val bitmap = icon
    if (bitmap == null) {
        // The bitmap decodes asynchronously. Without a placeholder the Canvas did not exist on
        // the first frames, so the whole text block below it jumped down when the icon appeared.
        // Reserve the exact same footprint until the real icon is ready.
        Spacer(Modifier.size(side))
        return
    }
    val image = remember(bitmap) { bitmap.asImageBitmap() }

    // Paint and size objects are remembered; only the animated state is read in the draw lambda.
    // That invalidates the draw node alone: no recomposition, no relayout and no new objects per
    // frame on the 120Hz opening animation.
    val srcSize = remember(bitmap) { IntSize(bitmap.width, bitmap.height) }
    val bloom = remember(accent) { accent.copy(alpha = 0.20f) }
    val edge = remember(accent) { accent.copy(alpha = 0.95f) }

    Canvas(modifier.size(side)) {
        val level = progress.value.coerceIn(0f, 1f)
        val dstSize = IntSize(
            size.width.toInt().coerceAtLeast(1),
            size.height.toInt().coerceAtLeast(1)
        )
        val lineWidth = 1.5.dp.toPx()
        // 1. Dimmed ghost.
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = srcSize,
            dstOffset = IntOffset.Zero,
            dstSize = dstSize,
            alpha = 0.18f
        )

        // 2. The fill itself.
        val waterline = size.height * (1f - level)
        if (level > 0f) {
            clipRect(top = waterline) {
                drawImage(
                    image = image,
                    srcOffset = IntOffset.Zero,
                    srcSize = srcSize,
                    dstOffset = IntOffset.Zero,
                    dstSize = dstSize,
                    alpha = 1f
                )
                // 3. Violet wash, confined to the icon's own pixels. The deeper violet
                // keeps the bright G legible where the pale accent bleached it white.
                drawRect(color = OpeningFillViolet, alpha = 0.45f, blendMode = BlendMode.SrcAtop)
            }
        }

        // Leading edge: a bright line plus a soft bloom, only while the fill moves.
        if (level > 0.004f && level < 0.996f) {
            drawLine(
                color = bloom,
                start = Offset(0f, waterline),
                end = Offset(size.width, waterline),
                strokeWidth = lineWidth * 4f
            )
            drawLine(
                color = edge,
                start = Offset(0f, waterline),
                end = Offset(size.width, waterline),
                strokeWidth = lineWidth,
                cap = StrokeCap.Round
            )
        }
    }
}
// ---- Stable safe-area insets ----------------------------------------------------
/** Safe-area padding for the reader chrome, in Dp. */
private data class ChromeSafeInsets(
    val top: Dp,
    val bottom: Dp,
    val start: Dp,
    val end: Dp
)

private data class ChromeInsetsPx(
    val top: Int,
    val bottom: Int,
    val start: Int,
    val end: Int
)

/**
 * The activity is edge-to-edge and hides the system bars in fullscreen. Compose reports the live
 * status-bar inset as 0 while they are hidden, and the restored value only arrives a frame or two
 * AFTER they reappear. Reading that live value directly draws the top bar under the status bar
 * (and under a display cutout) when chrome is toggled back on — the "title and buttons cut in
 * half" bug.
 *
 * Remembering the largest safe inset seen for this orientation gives one constant padding that is
 * correct in both fullscreen and normal mode, so the chrome never jumps or clips. Cutout insets
 * are folded in for notched screens and landscape reading; the remembered values reset on a
 * rotation so landscape padding cannot leak into portrait.
 */
@Composable
private fun rememberChromeSafeInsets(): ChromeSafeInsets {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val orientation = LocalConfiguration.current.orientation
    // G-Book supports RTL. Take the largest of both sides so the back / share / settings targets
    // stay clear of a landscape navigation bar or a side notch in either reading direction.
    val sidePx = maxOf(
        WindowInsets.systemBars.getLeft(density, layoutDirection),
        WindowInsets.systemBars.getRight(density, layoutDirection),
        WindowInsets.displayCutout.getLeft(density, layoutDirection),
        WindowInsets.displayCutout.getRight(density, layoutDirection)
    )
    val current = ChromeInsetsPx(
        top = maxOf(
            WindowInsets.statusBars.getTop(density),
            WindowInsets.displayCutout.getTop(density)
        ),
        bottom = maxOf(
            WindowInsets.navigationBars.getBottom(density),
            WindowInsets.displayCutout.getBottom(density)
        ),
        start = sidePx,
        end = sidePx
    )
    val stable = remember(orientation) { mutableStateOf(current) }
    LaunchedEffect(current, orientation) {
        val held = stable.value
        stable.value = held.copy(
            top = maxOf(held.top, current.top),
            bottom = maxOf(held.bottom, current.bottom),
            start = maxOf(held.start, current.start),
            end = maxOf(held.end, current.end)
        )
    }
    return with(density) {
        // Even before the first inset dispatch, keep the chrome clear of a typical status bar.
        val minimumTopPx = 24.dp.roundToPx()
        ChromeSafeInsets(
            top = maxOf(stable.value.top, minimumTopPx).toDp(),
            bottom = stable.value.bottom.toDp(),
            start = stable.value.start.toDp(),
            end = stable.value.end.toDp()
        )
    }
}

// ---- TTS follow geometry ---------------------------------------------------------

/** Root-space bounds of the sentence being spoken, tagged with that sentence's flat index. */
internal data class SpokenBounds(
    val sentence: Int,
    val top: Float,
    val bottom: Float,
    /** Root-space top of the whole LazyColumn item, read in the same layout pass as [top]. */
    val itemTop: Float,
    val version: Long = 0L
)

/**
 * Absolute content offset for `LazyListState.animateScrollToItem` that puts a measured sentence
 * at [targetTop]. `sentenceTop` and `itemTop` must be read in the same layout pass; the offset is
 * the distance from the item's start to the sentence, plus the difference between the focus line
 * and where the sentence is meant to end up.
 */
internal fun sentenceScrollOffset(
    sentenceTop: Float,
    itemTop: Float,
    focusTop: Float,
    targetTop: Float
): Int = ((sentenceTop - itemTop) + (focusTop - targetTop)).roundToInt()

/**
 * One absolute scroll target for the active sentence, or null when the page is already correct.
 *
 * Both the follower and the late-layout safety net use this single calculation. That matters on an
 * image crossing: two different formulas mean two different ideas of "correct", so the page can
 * be pulled to one place by the follower and immediately back to another by the safety net. One
 * formula plus an absolute target means every pass aims at the same spot instead of accumulating
 * deltas.
 */
internal fun sentenceFollowTarget(
    box: SpokenBounds,
    area: ReaderSafeArea,
    force: Boolean,
    manualHold: Boolean = false
): Int? {
    val decision = comfortZoneDecision(
        box = SentenceBox(box.top, box.bottom),
        area = comfortZoneArea(area.viewport, area.focusTop),
        force = force,
        manualHold = manualHold
    )
    if (!decision.shouldScroll) return null
    val delta = decision.delta
    return sentenceScrollOffset(
        sentenceTop = box.top,
        itemTop = box.itemTop,
        focusTop = area.focusTop,
        targetTop = box.top - delta
    )
}

/** Identity of one late-layout correction. Repeating it is oscillation, not a new fix. */
internal fun lateCorrectionKey(sentence: Int, rowSize: Int, focusTop: Float): String =
    "$sentence:$rowSize:${focusTop.roundToInt()}"

/**
 * Gate for the late-layout safety net.
 *
 * The safety net is allowed to move the page only when it is the sole owner: playback is active,
 * no follower animation is running, the list is not already scrolling, the reader's finger is not
 * held down, and this exact (sentence, row size, focus line) has not been corrected already. The
 * last rule is the one that stops the shake after an EPUB image: a settled layout can publish the
 * same size several times, and re-running the same correction each time produces visible
 * up-and-down movement until the next sentence.
 */
internal fun shouldRunLateCorrection(
    speaking: Boolean,
    followActive: Boolean,
    scrollInProgress: Boolean,
    userHeld: Boolean,
    target: Int?,
    key: String,
    lastKey: String
): Boolean = speaking && !followActive && !scrollInProgress && !userHeld &&
    target != null && key != lastKey

/**
 * Live layout geometry for the highlighted sentence.
 *
 * A cached top/bottom value is only true for the frame that produced it. Holding the actual
 * [LayoutCoordinates] and [TextLayoutResult] instead lets the follower ask for the sentence's
 * current root bounds at the moment it decides, and again after it scrolls. The shared flow is
 * only a wake-up signal waiting for a sentence that has not laid out yet, never a source of
 * position values and never a frame counter.
 */
private class ActiveSentenceGeometry {
    private var sentence: Int = -1
    private var coordinates: LayoutCoordinates? = null
    private var itemCoordinates: LayoutCoordinates? = null
    private var layout: TextLayoutResult? = null
    private var range: IntRange? = null
    private var textLength: Int = 0
    private var version: Long = 0L
    private val published = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // Fields are updated in place: onGloballyPositioned fires on every scroll frame for the
    // active paragraph, and allocating a measurement object per frame was pure GC churn.
    fun publish(
        sentence: Int,
        coordinates: LayoutCoordinates,
        itemCoordinates: LayoutCoordinates,
        layout: TextLayoutResult,
        range: IntRange,
        textLength: Int
    ) {
        this.sentence = sentence
        this.coordinates = coordinates
        this.itemCoordinates = itemCoordinates
        this.layout = layout
        this.range = range
        this.textLength = textLength
        version += 1L
        published.tryEmit(Unit)
    }

    /** Current rendered bounds, or null when this sentence has no attached layout yet. */
    fun measure(sentence: Int): SpokenBounds? {
        if (this.sentence != sentence) return null
        val coordinates = coordinates ?: return null
        if (!coordinates.isAttached) return null
        val itemCoordinates = itemCoordinates ?: return null
        val layout = layout ?: return null
        val range = range ?: return null
        if (layout.lineCount <= 0) return null
        val firstLine = layout.getLineForOffset(range.first.coerceIn(0, textLength))
        val lastLine = layout.getLineForOffset(range.last.coerceIn(0, textLength))
        // Read both bounds in one pass. The scroll offset subtracts the row top from the sentence
        // top, so those two numbers have to describe the same frame. Reading the row top later
        // made an in-flight image scroll contribute its own displacement to the offset and left
        // the highlight stranded below the artwork.
        val textTop = coordinates.boundsInRoot().top
        val rowTop = itemCoordinates.boundsInRoot().top
        return SpokenBounds(
            sentence = sentence,
            top = textTop + layout.getLineTop(firstLine),
            bottom = textTop + layout.getLineBottom(lastLine),
            itemTop = rowTop,
            version = version
        )
    }

    /** Wait for the first real layout of [sentence], without polling frames. */
    suspend fun await(sentence: Int): SpokenBounds? {
        measure(sentence)?.let { return it }
        return runCatching {
            withTimeout(1_000L) {
                published.first { measure(sentence) != null }
                measure(sentence)
            }
        }.getOrNull()
    }
}

/** The part of the root coordinate space where text is not covered by reader chrome. */
internal data class SentenceViewport(val top: Float, val bottom: Float)

/** Vertical bounds of one highlighted sentence in root coordinates. */
internal data class SentenceBox(val top: Float, val bottom: Float)

/**
 * Whether a step between two spoken paragraphs crosses an inline illustration.
 *
 * An image stored After a paragraph sits between that paragraph's last sentence and the next
 * row's first sentence. An image stored Before a paragraph sits above its first sentence. In both
 * cases the follower must place the new sentence explicitly instead of letting the artwork hold
 * the viewport in place. Sentences inside the same row never cross an image.
 */
internal fun imageFocusRequired(
    previousParagraph: Int,
    activeParagraph: Int,
    images: Map<Int, List<BookImage>>
): Boolean {
    if (activeParagraph < 0 || previousParagraph == activeParagraph) return false
    if (images[activeParagraph].orEmpty().any { it.placement == ImagePlacement.Before }) return true
    if (previousParagraph < 0) return false
    return images[previousParagraph].orEmpty().any { it.placement == ImagePlacement.After }
}

/** One consistent set of numbers for the list padding and the TTS follower. */
internal data class ReaderSafeArea(
    val viewport: SentenceViewport,
    val focusTop: Float,
    val contentTopPx: Float,
    val contentBottomPx: Float
)

/**
 * Derive both the list's content padding and the follower's safe area from the same measurements.
 *
 * Keeping these separate caused the top clipping bug at the start of a book. The list only reserved
 * 46dp above the first paragraph while the follower wanted the first line around 90dp down. At
 * scroll offset zero there is no content above that paragraph, so the follower could not scroll it
 * down any further and the highlight stayed under the header. Here the top padding equals the
 * focus line, so the very first sentence can always reach it.
 */
internal fun readerSafeArea(
    viewportTop: Float,
    viewportBottom: Float,
    topChromePx: Float,
    bottomChromePx: Float,
    topFallbackPx: Float,
    bottomFallbackPx: Float,
    chromeGapPx: Float,
    focusInsetPx: Float,
    contentGapPx: Float
): ReaderSafeArea {
    // During rotation, split-screen changes and the first unmeasured frame, the raw window can
    // be empty, inverted or non-finite. Large text makes the two chrome bars taller than a short
    // landscape window; subtracting them used to produce a viewport of 390..-312, which threw in
    // comfortZoneArea(). Scale the two insets to fit instead, so the usable area is never
    // inverted even before the follower gets a chance to skip the frame.
    val top = if (viewportTop.isFinite()) viewportTop else 0f
    val height = if (viewportBottom.isFinite()) (viewportBottom - top).coerceAtLeast(0f) else 0f
    val gap = if (chromeGapPx.isFinite()) chromeGapPx.coerceAtLeast(0f) else 0f
    val rawTopInset = maxOf(
        if (topChromePx.isFinite()) topChromePx.coerceAtLeast(0f) + gap else 0f,
        if (topFallbackPx.isFinite()) topFallbackPx.coerceAtLeast(0f) else 0f
    )
    val rawBottomInset = maxOf(
        if (bottomChromePx.isFinite()) bottomChromePx.coerceAtLeast(0f) + gap else 0f,
        if (bottomFallbackPx.isFinite()) bottomFallbackPx.coerceAtLeast(0f) else 0f
    )
    val insetTotal = rawTopInset + rawBottomInset
    val scale = if (insetTotal > 0f && (height <= 0f || insetTotal > height)) {
        height / insetTotal
    } else 1f
    val topInset = rawTopInset * scale
    val bottomInset = rawBottomInset * scale
    val safeTop = top + topInset
    // maxOf/safeCoerce avoid a one-ULP inverted range when the scaled insets exactly fill the
    // window. Float rounding must never be the difference between a no-op and a crash.
    val safeBottom = maxOf(safeTop, top + height - bottomInset)
    val focusInset = if (focusInsetPx.isFinite()) focusInsetPx.coerceAtLeast(0f) else 0f
    val focusTop = safeCoerce(safeTop + focusInset, safeTop, safeBottom)
    val contentTop = (topInset + focusInset).coerceAtMost(height)
    val contentBottom = (bottomInset + if (contentGapPx.isFinite()) contentGapPx.coerceAtLeast(0f) else 0f)
        .coerceAtMost(height - contentTop)
    return ReaderSafeArea(
        viewport = SentenceViewport(safeTop, safeBottom),
        focusTop = focusTop,
        contentTopPx = contentTop,
        contentBottomPx = contentBottom
    )
}

/**
 * Scroll delta for a highlighted sentence, in root pixels.
 *
 * The policy itself lives in [comfortZoneDecision] so every branch can be tested on the JVM. A
 * positive result moves the page forward and a negative one moves it back. Zero means the page
 * stays exactly where the reader put it.
 */
internal fun sentenceScrollDelta(
    box: SentenceBox,
    viewport: SentenceViewport,
    focusTop: Float,
    force: Boolean = false,
    manualHold: Boolean = false
): Float = comfortZoneDecision(
    box = box,
    area = comfortZoneArea(viewport, focusTop),
    force = force,
    manualHold = manualHold
).delta

/**
 * Quiet scene divider. The stored paragraph still exists for progress and illustration anchors;
 * this row only draws it. Muted purple on AMOLED black matches the quote accent without turning
 * the break into a bright rule.
 */
@Composable
private fun SceneBreakItem(
    fontSizeSansScale: Float,
    accent: Color,
    onSingleTap: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = (fontSizeSansScale * 1.15f).dp)
            .pointerInput(onSingleTap) {
                detectTapGestures(onTap = { onSingleTap() })
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = EpubText.SCENE_BREAK_TEXT,
            color = accent.copy(alpha = 0.78f),
            fontSize = (fontSizeSansScale * 0.82f).sp,
            letterSpacing = (fontSizeSansScale * 0.22f).sp,
            textAlign = TextAlign.Center
        )
    }
}

// ---- A single paragraph = one scrollable row with double-tap-to-speak -------------
@Composable
private fun ParagraphItem(
    text: String,
    index: Int,
    fontSizeSansScale: Float,
    fontWeight: Float,
    lineSpacing: Float,
    headingRole: HeadingRole,
    precededByEyebrow: Boolean,
    headingAccent: Color,
    ink: Color,
    captionInk: Color,
    highlights: ReaderHighlights,
    activeSentenceIndex: Int,
    sentenceIndex: SentenceIndex,
    paraLower: Int,
    selectionRange: IntRange?,
    style: ParagraphStyle,
    inlineSpans: List<InlineSpan>,
    marker: String,
    quoteAccent: Color,
    quoteMode: Boolean,
    activeSentenceGeometry: ActiveSentenceGeometry,
    onActiveSentenceLayout: (topInRoot: Float, bottomInRoot: Float) -> Unit,
    needsActiveSentenceMeasure: Boolean,
    onSingleTap: () -> Unit,
    onSentenceTap: (Int) -> Unit,
    onSentenceLongPress: (Int) -> Unit,
    onDoubleTapSentence: (Int) -> Unit
) {
    // A scene break is a divider, not a sentence. It keeps its paragraph row so chapter and image
    // anchors stay put, but it has no speech range and no selection geometry.
    if (style == ParagraphStyle.SCENE_BREAK) {
        SceneBreakItem(
            fontSizeSansScale = fontSizeSansScale,
            accent = quoteAccent,
            onSingleTap = onSingleTap
        )
        return
    }
    if (text.isBlank()) {
        // Blank/structural paragraph -> visual gap; single tap still toggles chrome. Illustrations
        // anchored here are their own rows, so this row is always plain text geometry.
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height((fontSizeSansScale * 1.6f).dp)
                    .pointerInput(onSingleTap) {
                        detectTapGestures(onTap = { onSingleTap() })
                    }
            )
        }
        return
    }
    val isCaption = style == ParagraphStyle.CAPTION
    val typeScale = if (isCaption) IllustrationPalette.CAPTION_SIZE_SCALE else 1f
    val paragraphInk = if (isCaption) captionInk else ink
    val bodySize = fontSizeSansScale * typeScale

    // Editorial Minimal typography. Source Serif 4 is the one reading face; every weight below
    // lands on a registered wght step, so no glyph is ever synthetically emboldened. Headline and
    // eyebrow sizes are capped so long titles stay balanced at 30 sp and at the 44 sp maximum.
    val bodyWeight = SourceSerif4Weights.bodyWeight(fontWeight)
    val textWeight = when (headingRole) {
        HeadingRole.EYEBROW -> SourceSerif4Weights.eyebrowWeight(fontWeight)
        HeadingRole.HEADLINE, HeadingRole.SUBHEADING -> SourceSerif4Weights.headingWeight(fontWeight)
        HeadingRole.NONE -> bodyWeight
    }
    val displaySize = when (headingRole) {
        HeadingRole.EYEBROW -> bodySize * 0.75f
        HeadingRole.HEADLINE -> minOf(bodySize * 1.28f, 48f)
        HeadingRole.SUBHEADING -> minOf(bodySize * 1.10f, 38f)
        HeadingRole.NONE -> bodySize
    }
    val displayLineHeight = if (headingRole == HeadingRole.NONE) {
        bodySize * lineSpacing
    } else {
        displaySize * headingLineFactor(lineSpacing)
    }
    val size = displaySize.sp
    val lineHeight = displayLineHeight.sp
    // Headings are drawn in primary ink, never purple, so the purple TTS and tap-to-select
    // highlights stay fully legible over a title. Only the eyebrow label carries the accent.
    val textInk = if (headingRole == HeadingRole.EYEBROW) headingAccent else paragraphInk
    val letterSpacing = if (headingRole == HeadingRole.EYEBROW) (displaySize * 0.12f).sp else 0.sp
    val inlineBoldWeight = if (headingRole == HeadingRole.NONE) {
        SourceSerif4Weights.inlineBoldWeight(fontWeight)
    } else {
        SourceSerif4Weights.inlineBoldWeightFor(textWeight)
    }
    val baseGap = fontSizeSansScale * IllustrationPalette.CAPTION_BOTTOM_SPACE_SCALE
    val topSpace = when (headingRole) {
        HeadingRole.EYEBROW -> fontSizeSansScale * 1.35f
        HeadingRole.HEADLINE -> if (precededByEyebrow) 2f else fontSizeSansScale * 1.15f
        HeadingRole.SUBHEADING -> fontSizeSansScale * 0.95f
        HeadingRole.NONE ->
            if (isCaption) fontSizeSansScale * IllustrationPalette.CAPTION_TOP_SPACE_SCALE else baseGap
    }
    val bottomSpace = when (headingRole) {
        HeadingRole.EYEBROW -> 4f
        HeadingRole.HEADLINE -> 0f
        else -> baseGap
    }
    val headGlobal = remember(sentenceIndex, index) { sentenceIndex.firstSentenceOf(index) }
    val speakFrom = if (headGlobal >= 0) headGlobal else paraLower
    val paragraphSentences = remember(sentenceIndex, index) {
        // Only this paragraph's sentences are needed, so ask the index for their range instead of
        // scanning the whole book's sentence list. The old filter iterated EVERY sentence in the
        // book for every visible paragraph, on every recomposition — with a few thousand sentences
        // that is tens of thousands of comparisons per frame while scrolling.
        //
        // The ranges come straight out of the sentence index. Re-deriving them with `indexOf` here
        // meant a repeated line ("Yes." twice in one paragraph) could resolve to the earlier
        // occurrence and shift the highlight and the quote onto the wrong sentence.
        val range = sentenceIndex.sentenceRangeOf(index)
        if (range.isEmpty()) {
            emptyList()
        } else {
            range.map { globalIndex ->
                val sentence = sentenceIndex.sentences[globalIndex]
                globalIndex to (sentence.start until sentence.endExclusive)
            }
        }
    }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var textCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Root coordinates of this paragraph's LazyColumn row, which is what `animateScrollToItem`
    // measures against. Illustrations are separate rows, so this is the text row's own top and
    // never the top of an image above the highlighted sentence.
    var itemCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val latestSingleTap by rememberUpdatedState(onSingleTap)
    val latestDoubleTap by rememberUpdatedState(onDoubleTapSentence)
    val latestActiveSentenceLayout by rememberUpdatedState(onActiveSentenceLayout)
    val latestNeedsActiveSentenceMeasure by rememberUpdatedState(needsActiveSentenceMeasure)
    val latestSentenceTap by rememberUpdatedState(onSentenceTap)
    val latestSentenceLongPress by rememberUpdatedState(onSentenceLongPress)
    val quoteModeState = rememberUpdatedState(quoteMode)
    val hapticView = LocalView.current

    // One sentence per line. The paragraph keeps its original text everywhere else (TTS ranges,
    // selection, share quotes, progress), and this view holds the display string plus the offset
    // mapping between the two.
    // A list marker is display-only: it shifts the page but never a TTS, selection or quote
    // offset. The hanging indent lives on the Text itself, so wrapped lines align under the
    // words rather than under the bullet.
    val displayPrefix = if (style == ParagraphStyle.LIST_ITEM && marker.isNotBlank()) marker else ""
    val lines = remember(text, paragraphSentences, displayPrefix) {
        SentenceLineLayout.of(text, paragraphSentences.map { it.second }, displayPrefix)
    }
    // Resolve a touch to one global sentence. The reader lays each sentence out on its own line,
    // so the tapped character always identifies exactly one sentence; the fallback covers the
    // inserted line break and the paragraph's leading marker.
    fun globalSentenceAt(position: Offset): Int {
        val characterOffset = lines.originalOffset(textLayout?.getOffsetForPosition(position) ?: 0)
        return paragraphSentences.firstOrNull { characterOffset in it.second }?.first
            ?: paragraphSentences.lastOrNull { it.second.first <= characterOffset }?.first
            ?: headGlobal
    }
    val hangingIndent = if (displayPrefix.isEmpty()) {
        0.sp
    } else {
        (fontSizeSansScale * (displayPrefix.length + 2) * 0.52f).sp
    }
    // Display-space range of the sentence being spoken, so the highlight always starts at the
    // left margin of its own line instead of wherever the sentence happened to begin inline.
    val activeRange = remember(lines, paragraphSentences, activeSentenceIndex) {
        paragraphSentences.firstOrNull { it.first == activeSentenceIndex }
            ?.let { lines.displayRange(it.second.first, it.second.last + 1) }
    }
    // Translate the selected GLOBAL sentence range into this paragraph's display text. There is
    // no remember: a recycled row can be handed a different paragraph, and two array reads per
    // selected sentence are cheaper than one frame with a stale highlight.
    val selectionDisplayRange = resolveSelectionDisplayRange(selectionRange, paragraphSentences, lines)
    // Emphasis is translated from original paragraph offsets into the one-sentence-per-line view.
    // The characters themselves are never changed, so a highlight or quote still lands on the
    // same character the TTS sentence index addresses.
    val displayInline = remember(lines, inlineSpans) {
        inlineSpans.mapNotNull { span ->
            lines.displayRange(span.start, span.endExclusive)?.let { it to span.emphasis }
        }
    }

    fun publishActiveSentenceLayout(
        layout: TextLayoutResult?,
        coordinates: LayoutCoordinates?,
        itemCoords: LayoutCoordinates?
    ) {
        val range = activeRange ?: return
        val result = layout ?: return
        val coords = coordinates ?: return
        val item = itemCoords ?: return
        if (result.lineCount <= 0) return
        activeSentenceGeometry.publish(
            activeSentenceIndex,
            coords,
            item,
            result,
            range,
            lines.length
        )
        // The restored-position reveal still needs one concrete measurement, and only until it
        // has fired once. Skipping the allocation afterwards keeps scroll frames clean.
        if (latestNeedsActiveSentenceMeasure) {
            activeSentenceGeometry.measure(activeSentenceIndex)?.let { measured ->
                latestActiveSentenceLayout(measured.top, measured.bottom)
            }
        }
    }

    // Block quotes keep their own row and their own accent. The accent is painted behind the
    // paragraph rather than placed beside it, which is what makes it reliable: a sibling Box with
    // fillMaxHeight() inside a lazy item measures against an unbounded max height, so fillMaxHeight
    // is a no-op and the empty bar collapses to 0dp. drawBehind has no layout at all, so the bar
    // is exactly the height Compose gave this paragraph, in the same frame, with no extra pass.
    // It is drawn before the start padding, so it sits in the gutter and the text is untouched.
    // Resolved once per density change, not per frame: the bar metrics are constants in dp.
    val quoteDensity = LocalDensity.current
    val quoteBarWidth = with(quoteDensity) { QuoteBar.widthPx(density) }
    val quoteBarCorner = with(quoteDensity) { QuoteBar.cornerRadiusPx(density) }
    Box(
        Modifier
            .fillMaxWidth()
            .then(
                if (style == ParagraphStyle.BLOCKQUOTE) {
                    Modifier.drawBehind {
                        // The draw scope reports the exact size Compose laid this paragraph out
                        // at, so the bar can never disagree with the text beside it. Read through
                        // `this` because a bare `size` here resolves to the Size companion.
                        val barHeight = this.size.height
                        drawRoundRect(
                            color = quoteAccent,
                            topLeft = Offset.Zero,
                            size = Size(quoteBarWidth, barHeight),
                            cornerRadius = CornerRadius(quoteBarCorner)
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (style == ParagraphStyle.BLOCKQUOTE) Modifier.padding(start = QuoteBar.INDENT_DP.dp) else Modifier)
                .onGloballyPositioned { coordinates ->
                    itemCoordinates = coordinates
                    publishActiveSentenceLayout(textLayout, textCoordinates, coordinates)
                }
        ) {
        Box(
            Modifier
                .fillMaxWidth()
                // Paragraph gap scales with the type size. With one sentence per line a paragraph
                // is a block of lines, so a fixed 6dp gap would collapse to nothing at 44sp and
                // read as a hole at 16sp. 0.26 of the type size is the same 6dp the page has
                // always used at the default size. A caption hugs the illustration above it with
                // a much smaller top gap, but keeps the ordinary gap below. Editorial Minimal
                // headings override the gap: generous room above, a tight gap under an eyebrow,
                // and the hairline provides the breathing room below a headline.
                .padding(top = topSpace.dp, bottom = bottomSpace.dp)
                // Keyed on the line layout only: unrelated reader state must not restart every
                // visible paragraph's gesture detector during a fling.
                .pointerInput(lines) {
                    detectTapGestures(
                        onTap = { position ->
                            hapticView.performHaptic(HapticStyle.Light)
                            // In quote mode a tap is a sentence selection operation. Outside it,
                            // the tap toggles the reader chrome as before.
                            if (quoteModeState.value) {
                                latestSentenceTap(globalSentenceAt(position))
                            } else {
                                latestSingleTap()
                            }
                        },
                        onDoubleTap = { position ->
                            hapticView.performHaptic(HapticStyle.Light)
                            latestDoubleTap(globalSentenceAt(position))
                        },
                        onLongPress = { position ->
                            val global = globalSentenceAt(position)
                            if (global >= 0) {
                                hapticView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                latestSentenceLongPress(global)
                            }
                        }
                    )
                }
        ) {
            // TTS highlight first, then the selection overlay on top of it. Both are addressed in
            // the display string, which is the text Compose actually lays out.
            val displayText = remember(
                lines,
                displayInline,
                activeRange,
                selectionDisplayRange,
                highlights,
                inlineBoldWeight
            ) {
                buildParagraphText(
                    paragraph = lines.text,
                    inline = displayInline,
                    activeRange = activeRange,
                    selection = selectionDisplayRange,
                    highlights = highlights,
                    boldWeight = inlineBoldWeight
                )
            }
            Text(
                displayText,
                color = textInk,
                fontSize = size,
                lineHeight = lineHeight,
                fontFamily = SourceSerif4Font.Family,
                fontWeight = FontWeight(textWeight),
                letterSpacing = letterSpacing,
                textAlign = TextAlign.Start,
                style = TextStyle(
                    textIndent = TextIndent(firstLine = 0.sp, restLine = hangingIndent),
                    // Real italic and every used weight are bundled; synthesis would only smear
                    // Source Serif 4's outlines and flatten its true italics.
                    fontSynthesis = SourceSerif4Font.Synthesis
                ),
                onTextLayout = {
                    textLayout = it
                    publishActiveSentenceLayout(it, textCoordinates, itemCoordinates)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        textCoordinates = coordinates
                        publishActiveSentenceLayout(textLayout, coordinates, itemCoordinates)
                    }
            )
        }
        // One subtle left-aligned accent hairline closes a chapter heading before the opening
        // sentence. Eyebrows and subheadings never draw it, so a three-level heading stack still
        // shows exactly one rule below its final block.
        if (headingRole == HeadingRole.HEADLINE) {
            Box(
                Modifier
                    .padding(
                        top = (fontSizeSansScale * 0.5f).dp,
                        bottom = (fontSizeSansScale * 0.7f).dp
                    )
                    .width(30.dp)
                    .height(2.dp)
                    .background(headingAccent, RoundedCornerShape(1.dp))
            )
        }
        }
    }
}

/** Heading line height: calmer than body spacing, loosening a little with the reader's slider. */
private fun headingLineFactor(lineSpacing: Float): Float =
    (1.12f + (lineSpacing.coerceIn(1f, 3f) - 1f) * 0.22f).coerceIn(1.10f, 1.60f)

/** Rounded corners for an illustration's wash, in dp, resolved once for the reader. */
private val InlineImageCorner = IllustrationPalette.ALPHA_BACKDROP_CORNER_DP.dp

/** Padding between a dark-ink illustration and the edge of its wash. */
private val InlineImageWashPadding = IllustrationPalette.ALPHA_BACKDROP_PADDING_DP.dp

/** Brightness softening for harsh all-white plates in dark mode: neutral RGB scale, alpha intact. */
private val WhitePlateSoftening: ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToScale(
            IllustrationPalette.WHITE_PLATE_BRIGHTNESS,
            IllustrationPalette.WHITE_PLATE_BRIGHTNESS,
            IllustrationPalette.WHITE_PLATE_BRIGHTNESS,
            1f
        )
    }
)

/**
 * One illustration in the reading flow.
 *
 * The box is sized once from the illustration's natural aspect ratio ([ImageSampling.fitInline]):
 * a wide banner spans the column at full width and height, a small ornament stops at its own
 * intrinsic size instead of being blown up, and only an extreme portrait plate is bounded by a
 * share of the viewport height, with its width shrinking so nothing is ever cropped. The bitmap is
 * drawn with [ContentScale.Fit] inside that box, decoded off the main thread at the width it will
 * actually occupy, and the space is reserved before it arrives so the page does not jump.
 *
 * Dark mode presentation depends on what the artwork actually looks like ([ImageToneMeter]):
 * opaque plates sit directly on the black page (harsh all-white plates are dimmed slightly),
 * transparent dark-ink artwork gets a small low-glare wash so black lines stay visible, and light
 * ink on transparency gets no box at all. High contrast paper is always drawn faithfully. Tapping
 * opens the full-screen viewer; the tap is consumed here so it never also toggles reader chrome.
 */
@Composable
@Suppress("ProduceStateDoesNotAssignValue") // The cached bitmap is a valid initial value; the loader assigns when needed.
private fun InlineBookImage(
    image: BookImage,
    highContrast: Boolean,
    onOpen: (BookImage) -> Unit
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val targetWidthPx = remember(configuration.screenWidthDp, density) {
        with(density) { configuration.screenWidthDp.dp.toPx() }.toInt().coerceAtLeast(1)
    }
    val bitmap by produceState(
        initialValue = InlineImageLoader.cached(image.path, targetWidthPx),
        image.path,
        targetWidthPx
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { InlineImageLoader.load(image.path, targetWidthPx) }
        }
    }
    val current = bitmap
    // A 24x24 sample grid over the decoded bitmap; remembered per bitmap so scrolling never
    // re-measures the same illustration.
    val tone = remember(current) { if (current == null) ImageTone.UNKNOWN else ImageToneMeter.measure(current) }
    val treatment = IllustrationPalette.treatment(
        highContrast = highContrast,
        hasTransparency = image.hasTransparency,
        tone = tone
    )
    val washed = treatment == InlineImageTreatment.LOW_GLARE_BACKDROP
    val soften = treatment == InlineImageTreatment.SOFTENED_WHITE_PLATE
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        // One bounded calculation, shared with the JVM tests, so a lazy row never collapses to
        // zero height while the bitmap is still decoding.
        val viewportHeightDp = configuration.screenHeightDp.toFloat()
        val heightCap = ImageSampling.inlineHeightCap(viewportHeightDp)
        val washPadding = if (image.hasTransparency) InlineImageWashPadding.value else 0f
        val contentMaxWidth = (maxWidth.value - washPadding * 2f).coerceAtLeast(1f)
        val intrinsicWidthDp = remember(image.width, density) {
            if (image.width > 0) with(density) { image.width.toDp().value } else 0f
        }
        val (widthDp, heightDp) = ImageSampling.fitInline(
            ratio = image.aspectRatio,
            maxWidth = contentMaxWidth,
            maxHeight = heightCap,
            intrinsicWidthDp = intrinsicWidthDp
        )
        val illustration = Modifier
            .width(widthDp.dp)
            .height(heightDp.dp)
        if (current != null) {
            if (washed) {
                Box(
                    modifier = Modifier
                        .width((widthDp + washPadding * 2f).dp)
                        .height((heightDp + washPadding * 2f).dp)
                        .clip(RoundedCornerShape(InlineImageCorner))
                        .background(Color(IllustrationPalette.ALPHA_BACKDROP_ARGB.toInt()))
                        .pointerInput(image.path) {
                            detectTapGestures(onTap = { onOpen(image) })
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = image.alt.ifBlank { "Illustration" },
                        contentScale = ContentScale.Fit,
                        modifier = illustration
                    )
                }
            } else {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = image.alt.ifBlank { "Illustration" },
                    contentScale = ContentScale.Fit,
                    colorFilter = if (soften) WhitePlateSoftening else null,
                    modifier = illustration.pointerInput(image.path) {
                        detectTapGestures(onTap = { onOpen(image) })
                    }
                )
            }
        } else if (washed) {
            Box(
                modifier = Modifier
                    .width((widthDp + washPadding * 2f).dp)
                    .height((heightDp + washPadding * 2f).dp)
                    .clip(RoundedCornerShape(InlineImageCorner))
                    .background(Color(IllustrationPalette.ALPHA_BACKDROP_ARGB.toInt()))
            )
        } else {
            Box(illustration)
        }
    }
}

/**
 * Fullscreen illustration viewer.
 *
 * One `pointerInput` owns every gesture in this dialog. The old stack stacked Telephoto's
 * `zoomable()` on top of `FlickToDismiss` and a tap clickable; on a real phone the first finger
 * was claimed by the outer detector before the second arrived, so the first pinch did nothing and
 * the second one worked. Here a single `awaitEachGesture` loop follows whichever pointers are
 * actually down, so a staggered second finger joins the same gesture 30-200 ms later.
 *
 * The modifier is keyed on the image path only. Scale and pan are `MutableState` values read
 * inside the coroutine, so writing a zoom frame cannot restart the gesture that produced it.
 * All clamping and centroid maths lives in [ImageViewerMath] and runs on primitives, which keeps
 * the loop allocation-free at 120 Hz and lets the first-frame bounds bug be tested on the JVM.
 */
@Composable
@Suppress("ProduceStateDoesNotAssignValue") // The cached bitmap is a valid initial value; the loader assigns when needed.
private fun ImageViewerDialog(image: BookImage, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val targetPx = remember(configuration.screenWidthDp, density) {
        with(density) { configuration.screenWidthDp.dp.toPx() }.toInt().coerceAtLeast(1)
    }
    val bitmap by produceState(
        initialValue = InlineImageLoader.cached(image.path, targetPx),
        image.path,
        targetPx
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { InlineImageLoader.load(image.path, targetPx) }
        }
    }

    // Keyed on image identity alone. A new illustration starts at fit zoom; a zoom frame never
    // disposes and recreates the gesture coroutine.
    val zoomScale = remember(image.path) { mutableFloatStateOf(ImageViewerMath.MIN_SCALE) }
    val panX = remember(image.path) { mutableFloatStateOf(0f) }
    val panY = remember(image.path) { mutableFloatStateOf(0f) }
    val tapState = remember(image.path) { ViewerTapState() }
    val pendingTap = remember(image.path) { mutableStateOf<Job?>(null) }
    // Swipe translation is display-only state. The gesture coroutine reads it live, so writing a
    // dismiss frame can never restart the pinch that owns it.
    val dismissOffsetY = remember(image.path) { mutableFloatStateOf(0f) }
    val dismissAnim = remember(image.path) { Animatable(0f) }
    val dismissSpring = remember(image.path) { mutableStateOf<Job?>(null) }
    val dismissThreshold = remember(density) {
        ImageViewerMath.dismissThresholdPx(density.density)
    }
    val scope = rememberCoroutineScope()
    val liveDismiss = rememberUpdatedState(onDismiss)

    /** Double tap zoom animates scale and pan together around the point that was touched. */
    fun animateZoomTo(
        target: Float,
        focalX: Float,
        focalY: Float,
        pivotX: Float,
        pivotY: Float,
        container: IntSize,
        artwork: IntSize
    ) {
        val before = zoomScale.floatValue
        val after = ImageViewerMath.clampScale(target)
        val fromX = panX.floatValue
        val fromY = panY.floatValue
        pendingTap.value?.cancel()
        pendingTap.value = scope.launch {
            Animatable(0f).animateTo(1f, spring(stiffness = 320f, dampingRatio = 0.86f)) {
                val scale = before + (after - before) * value
                zoomScale.floatValue = scale
                panX.floatValue = ImageViewerMath.clampOffsetX(
                    ImageViewerMath.zoomedOffset(focalX, focalX, pivotX, before, scale, fromX),
                    scale, container, artwork
                )
                panY.floatValue = ImageViewerMath.clampOffsetY(
                    ImageViewerMath.zoomedOffset(focalY, focalY, pivotY, before, scale, fromY),
                    scale, container, artwork
                )
            }
        }
    }

    BackHandler { liveDismiss.value() }

    Dialog(
        onDismissRequest = { liveDismiss.value() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize()) {
            // The scrim lives in its own layer so its opacity follows the swipe without a
            // recomposition on every frame.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF000000))
                    .graphicsLayer {
                        alpha = ImageViewerMath.scrimAlpha(
                            dismissOffsetY.floatValue, dismissThreshold
                        )
                    }
            )
            val current = bitmap
            if (current != null) {
                val painter = remember(current) { BitmapPainter(current.asImageBitmap()) }
                val imageSize = remember(painter) {
                    IntSize(painter.intrinsicSize.width.roundToInt(), painter.intrinsicSize.height.roundToInt())
                }
                val liveImageSize = rememberUpdatedState(imageSize)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .pointerInput(image.path) {
                            awaitEachGesture {
                                // Read live bounds here rather than capturing them in the key.
                                // The dialog can still be zero-sized on its first frame; the
                                // clamping helpers pass that through instead of killing the pinch.
                                val container = size
                                val artwork = liveImageSize.value
                                val pivotX = container.width * 0.5f
                                val pivotY = container.height * 0.5f

                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                val downTime = System.currentTimeMillis()
                                var lastTime = downTime

                                var idA = down.id.value
                                var posA = down.position
                                val startA = down.position
                                var idB = -1L
                                var posB = Offset.Zero
                                var count = 1
                                var countBefore = 1
                                var enteredZoom = false
                                var maxDrag = 0f
                                var previousFocal = down.position
                                var previousDistance = 0f
                                var swiping = false
                                var lastDragY = down.position.y
                                var lastDragTime = downTime
                                var velocityY = 0f

                                while (true) {
                                    val event = awaitPointerEvent()
                                    var anyPressed = false
                                    for (change in event.changes) {
                                        val id = change.id.value
                                        if (change.pressed) {
                                            anyPressed = true
                                            if (id == idA) {
                                                posA = change.position
                                            } else if (id == idB) {
                                                posB = change.position
                                            } else if (idB < 0) {
                                                // A second finger, including one that arrived late.
                                                // Cancel any pending swipe on the same frame so
                                                // the first pinch starts from a centred image.
                                                idB = id
                                                posB = change.position
                                                count = 2
                                                swiping = false
                                                dismissSpring.value?.cancel()
                                                dismissSpring.value = null
                                                dismissOffsetY.floatValue =
                                                    ImageViewerMath.cancelSwipeOnZoom(
                                                        count, dismissOffsetY.floatValue
                                                    )
                                            }
                                            change.consume()
                                        } else if (id == idA) {
                                            if (idB >= 0) {
                                                idA = idB
                                                posA = posB
                                                idB = -1
                                                posB = Offset.Zero
                                                count = 1
                                            } else {
                                                count = 0
                                            }
                                        } else if (id == idB) {
                                            idB = -1
                                            posB = Offset.Zero
                                            count = 1
                                        }
                                    }

                                    val countChanged = count != countBefore
                                    if (count >= 2) {
                                        val focal = ImageViewerMath.centroid(posA, posB)
                                        val distance = ImageViewerMath.distance(posA, posB)
                                        if (!countChanged && previousDistance > 1f && distance > 1f) {
                                            val before = zoomScale.floatValue
                                            val after = ImageViewerMath.clampScale(
                                                before * (distance / previousDistance)
                                            )
                                            zoomScale.floatValue = after
                                            panX.floatValue = ImageViewerMath.clampOffsetX(
                                                ImageViewerMath.zoomedOffset(
                                                    previousFocal.x, focal.x, pivotX,
                                                    before, after, panX.floatValue
                                                ), after, container, artwork
                                            )
                                            panY.floatValue = ImageViewerMath.clampOffsetY(
                                                ImageViewerMath.zoomedOffset(
                                                    previousFocal.y, focal.y, pivotY,
                                                    before, after, panY.floatValue
                                                ), after, container, artwork
                                            )
                                        }
                                        previousFocal = focal
                                        previousDistance = distance
                                    } else if (count == 1) {
                                        val zoomed = zoomScale.floatValue >
                                            ImageViewerMath.MIN_SCALE + 0.01f
                                        if (zoomed || enteredZoom) {
                                            // A zoomed image pans inside its fitted bounds and
                                            // never starts a dismiss swipe.
                                            dismissOffsetY.floatValue = 0f
                                            if (!countChanged) {
                                                val dx = posA.x - previousFocal.x
                                                val dy = posA.y - previousFocal.y
                                                if (dx != 0f || dy != 0f) {
                                                    panX.floatValue = ImageViewerMath.clampOffsetX(
                                                        panX.floatValue + dx, zoomScale.floatValue,
                                                        container, artwork
                                                    )
                                                    panY.floatValue = ImageViewerMath.clampOffsetY(
                                                        panY.floatValue + dy, zoomScale.floatValue,
                                                        container, artwork
                                                    )
                                                }
                                            }
                                        } else {
                                            // At fit scale one finger drags the whole image and
                                            // fades the scrim. The second finger cancels this
                                            // above, on the same frame it touches down.
                                            val dy = posA.y - startA.y
                                            if (ImageViewerMath.isSwipe(kotlin.math.abs(dy))) {
                                                swiping = true
                                            }
                                            if (swiping) {
                                                dismissOffsetY.floatValue = dy
                                                val now = System.currentTimeMillis()
                                                val elapsed = now - lastDragTime
                                                if (elapsed > 0) {
                                                    velocityY =
                                                        (posA.y - lastDragY) * 1000f / elapsed
                                                }
                                                lastDragY = posA.y
                                                lastDragTime = now
                                            }
                                        }
                                        previousFocal = posA
                                        previousDistance = 0f
                                    }
                                    if (count == 1) {
                                        maxDrag = maxOf(
                                            maxDrag,
                                            (posA.x - startA.x) * (posA.x - startA.x) +
                                                (posA.y - startA.y) * (posA.y - startA.y)
                                        )
                                    }
                                    enteredZoom = ImageViewerMath.armZoom(enteredZoom, count)
                                    countBefore = count
                                    if (!anyPressed) break
                                    lastTime = System.currentTimeMillis()
                                }

                                if (swiping) {
                                    // Past the distance threshold or flicked quickly, the image
                                    // leaves with the finger; a short slow drag springs back.
                                    if (ImageViewerMath.shouldDismiss(
                                            dismissOffsetY.floatValue, dismissThreshold, velocityY
                                        )
                                    ) {
                                        liveDismiss.value()
                                    } else {
                                        pendingTap.value?.cancel()
                                        pendingTap.value = null
                                        dismissSpring.value?.cancel()
                                        dismissSpring.value = scope.launch {
                                            dismissAnim.animateTo(
                                                0f,
                                                spring(dampingRatio = 0.8f)
                                            ) { dismissOffsetY.floatValue = value }
                                        }
                                    }
                                } else if (!enteredZoom &&
                                    ImageViewerMath.isTap(sqrt(maxDrag), lastTime - downTime)
                                ) {
                                    val now = System.currentTimeMillis()
                                    val double = now - tapState.lastTime <=
                                        ImageViewerMath.DOUBLE_TAP_TIMEOUT_MS &&
                                        (startA.x - tapState.x) * (startA.x - tapState.x) +
                                            (startA.y - tapState.y) * (startA.y - tapState.y) <=
                                            ImageViewerMath.DOUBLE_TAP_SLOP_PX *
                                            ImageViewerMath.DOUBLE_TAP_SLOP_PX
                                    if (double) {
                                        tapState.lastTime = 0L
                                        val target = if (zoomScale.floatValue >
                                            ImageViewerMath.MIN_SCALE + 0.01f
                                        ) {
                                            ImageViewerMath.MIN_SCALE
                                        } else {
                                            ImageViewerMath.DOUBLE_TAP_SCALE
                                        }
                                        animateZoomTo(
                                            target, startA.x, startA.y, pivotX, pivotY,
                                            container, artwork
                                        )
                                    } else {
                                        tapState.lastTime = now
                                        tapState.x = startA.x
                                        tapState.y = startA.y
                                        pendingTap.value?.cancel()
                                        pendingTap.value = scope.launch {
                                            delay(ImageViewerMath.DOUBLE_TAP_TIMEOUT_MS)
                                            if (tapState.lastTime == now) {
                                                tapState.lastTime = 0L
                                                if (zoomScale.floatValue <=
                                                    ImageViewerMath.MIN_SCALE + 0.01f
                                                ) {
                                                    liveDismiss.value()
                                                } else {
                                                    animateZoomTo(
                                                        ImageViewerMath.MIN_SCALE,
                                                        pivotX, pivotY, pivotX, pivotY,
                                                        container, artwork
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    Image(
                        painter = painter,
                        contentDescription = image.alt.ifBlank { "Illustration" },
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = zoomScale.floatValue
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin.Center
                                translationX = panX.floatValue
                                translationY = panY.floatValue + dismissOffsetY.floatValue
                            }
                    )
                }
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White
                )
            }
            IconButton(
                onClick = { liveDismiss.value() },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close image", tint = Color.White)
            }
        }
    }
}

/** Tap timing and position, kept outside the gesture coroutine so double taps survive a frame. */
private class ViewerTapState {
    var lastTime: Long = 0L
    var x = 0f
    var y = 0f
}

/** Scroll only as far as needed to place the restored sentence inside the readable viewport. */
private suspend fun revealSentence(
    listState: LazyListState,
    viewport: SentenceViewport,
    sentenceTop: Float,
    sentenceBottom: Float,
    focusTop: Float
) {
    val delta = sentenceScrollDelta(
        box = SentenceBox(sentenceTop, sentenceBottom),
        viewport = viewport,
        focusTop = focusTop
    )
    if (delta != 0f) listState.scrollBy(delta)
}

/**
 * Display range of the selected global sentences inside one paragraph.
 *
 * [selection] is in global sentence indexes; [sentences] lists this paragraph's global index and
 * original character range. Only whole sentences are painted, so the highlight always starts at
 * the left edge of a line and ends at the edge of another. Returns null when none of the selected
 * sentences belongs to this paragraph.
 */
internal fun resolveSelectionDisplayRange(
    selection: IntRange?,
    sentences: List<Pair<Int, IntRange>>,
    lines: SentenceLineLayout
): IntRange? {
    if (selection == null || selection.isEmpty()) return null
    var from = Int.MAX_VALUE
    var toExclusive = -1
    for ((global, original) in sentences) {
        if (global !in selection) continue
        val display = lines.displayRange(original.first, original.last + 1) ?: continue
        if (display.first < from) from = display.first
        if (display.last + 1 > toExclusive) toExclusive = display.last + 1
    }
    return if (toExclusive > from) from until toExclusive else null
}

/**
 * Builds one paragraph's styled text.
 *
 * Three independent layers, applied in order so the later one wins:
 *  1. inline emphasis from the source EPUB, as display-space character ranges;
 *  2. the TTS highlight for the sentence currently being spoken;
 *  3. the quote highlight for whole sentences selected by long-press and taps.
 *
 * The two highlight layers come from [ReaderHighlights], resolved once for the paper in use. Their
 * spans merge over the emphasis spans without replacing font style or weight, so a spoken italic
 * word stays italic.
 */
private fun buildParagraphText(
    paragraph: String,
    inline: List<Pair<IntRange, InlineEmphasis>>,
    activeRange: IntRange?,
    selection: IntRange?,
    highlights: ReaderHighlights,
    boldWeight: Int = 700
) = buildAnnotatedString {
    append(paragraph)

    inline.forEach { (range, emphasis) ->
        val from = range.first.coerceIn(0, paragraph.length)
        val to = (range.last + 1).coerceIn(from, paragraph.length)
        if (to > from) {
            addStyle(
                when (emphasis) {
                    InlineEmphasis.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    // Stepped from the paragraph's own weight on Source Serif 4's wght axis, so
                    // <b> and <strong> stay visibly heavier than bold prose and never fall
                    // lighter than a bold headline.
                    InlineEmphasis.BOLD -> SpanStyle(fontWeight = FontWeight(boldWeight))
                },
                from,
                to
            )
        }
    }

    if (activeRange != null && activeRange.first >= 0 && activeRange.last < paragraph.length) {
        // Always paint the whole active sentence so next/previous sentence movement is clean.
        addStyle(
            SpanStyle(color = highlights.activeInk, background = highlights.active),
            activeRange.first,
            activeRange.last + 1
        )
    }

    if (selection != null) {
        val from = selection.first.coerceIn(0, paragraph.length)
        val to = (selection.last + 1).coerceIn(0, paragraph.length)
        if (to > from) {
            addStyle(
                SpanStyle(background = highlights.selection, color = highlights.selectionInk),
                from,
                to
            )
        }
    }
}

// ---- Top header -----------------------------------------------------------------

/**
 * How long a title has to overflow before it starts to glide.
 *
 * The reader opens on a title that is often long, and a bar that starts moving the instant the
 * screen appears reads as a glitch rather than as a hint that there is more text. A beat of
 * stillness also means a short title, which never moves at all, and a long one begin the same way.
 */
private const val MarqueeStartDelay = 1200

/**
 * Glide speed. Slow enough to read the passing words without chasing them, fast enough that the
 * end of a forty character title arrives before the reader looks away.
 */
private val MarqueeVelocity = 30.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopBar(
    book: Book,
    settings: ReaderSettings,
    progressState: State<id.gerry.gbook.ReadingProgress>,
    chapterLabels: List<String>,
    chromeBg: Color,
    chromeInsets: ChromeSafeInsets,
    onBack: () -> Unit,
    onOpenChapters: () -> Unit,
    quoteMode: Boolean,
    onExitQuote: () -> Unit,
    onShare: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fg = if (settings.highContrast) Color(0xFF17171A) else GBookColors.ReaderInk
    val sub = if (settings.highContrast) Color(0xFF4A4A55) else Color(0xFFB8AEBF)
    val accent = GBookColors.ReaderAccent
    // Derived inside the top bar: scrolling recomposes only the two small Texts whose displayed
    // value actually changed, never the reader body or the LazyColumn.
    val progressPct by remember(progressState) {
        derivedStateOf { progressState.value.percent }
    }
    val chapterCount by remember(progressState) {
        derivedStateOf { progressState.value.chapterCount }
    }
    val chapterTitle by remember(progressState, chapterLabels) {
        derivedStateOf {
            val progress = progressState.value
            chapterLabels.getOrElse(progress.chapterIndex) { progress.chapterTitle }
        }
    }

    Surface(color = chromeBg, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                // Stable safe-area padding instead of statusBarsPadding(): the live inset goes to
                // zero while the bars are hidden in fullscreen and only comes back a frame after
                // they reappear, which used to draw this whole row underneath the status bar.
                .padding(
                    start = 6.dp + chromeInsets.start,
                    end = 6.dp + chromeInsets.end,
                    top = chromeInsets.top + 8.dp,
                    bottom = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = rememberHapticAction(HapticStyle.Light, onBack)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to library", tint = fg)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
            ) {
                // One line, always. A long title used to wrap to two lines and get cut off by the
                // bar's height, so the end of a title was simply unreadable. Marquee keeps the bar
                // a fixed height and still lets the whole title through: text that fits sits
                // completely still, and only text wider than the bar glides.
                Text(
                    text = book.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(initialDelayMillis = MarqueeStartDelay, velocity = MarqueeVelocity),
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // The percentage is the reader's fixed anchor: it never scrolls, never
                    // shrinks and is measured before the chapter link, so it cannot be pushed
                    // off the edge by a long chapter name.
                    Text(
                        "$progressPct%",
                        color = accent,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text("  ·  ", color = sub, maxLines = 1, softWrap = false)
                    Text(
                        text = if (chapterCount > 1) chapterTitle else "One sitting",
                        color = accent,
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = TextDecoration.Underline,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .weight(1f)
                            .basicMarquee(initialDelayMillis = MarqueeStartDelay, velocity = MarqueeVelocity)
                            .clickable(onClick = rememberHapticAction(HapticStyle.Light, onOpenChapters))
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // In quote mode this same button becomes the way out. The Share glyph would be a
                // lie once a selection exists — tapping it again would just re-share the same
                // text — so it turns into a close button and the reader always has an obvious
                // escape from quote mode without hunting for the toolbar's Cancel.
                IconButton(
                    onClick = rememberHapticAction(
                        HapticStyle.Medium,
                        if (quoteMode) onExitQuote else onShare
                    )
                ) {
                    if (quoteMode) {
                        Icon(
                            Icons.Filled.Close,
                            "Exit quote mode",
                            tint = accent
                        )
                    } else {
                        Icon(Icons.Filled.Share, "Select and share text", tint = accent)
                    }
                }
                IconButton(onClick = rememberHapticAction(HapticStyle.Light, onOpenSettings)) {
                    Icon(Icons.Filled.Settings, "Reading settings", tint = accent)
                }
            }
        }
    }
}

// ---- Floating bottom controls --------------------------------------------------

/**
 * The raised capsule shared by the player and the selection toolbar.
 *
 * Library and Stats use a floating bottom capsule for their navigation (see `HouseTabBar`). The
 * reader used to end in a full-bleed strip, which read as a different app. Both bottom controls
 * now use the same inset, gradient, hairline and violet-tinted shadow so the bottom of the screen
 * feels the same in every tab. The shape is purely visual; every button keeps its original
 * accessibility label and haptic strength.
 */
@Composable
private fun FloatingBottomCapsule(
    accent: Color,
    chromeInsets: ChromeSafeInsets,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val capsule = RoundedCornerShape(50)
    Box(
        modifier
            .fillMaxWidth()
            .padding(
                start = chromeInsets.start + 22.dp,
                end = chromeInsets.end + 22.dp,
                top = 10.dp,
                bottom = chromeInsets.bottom + 10.dp
            )
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 20.dp,
                    shape = capsule,
                    clip = false,
                    ambientColor = Color.Black,
                    spotColor = accent.copy(alpha = 0.30f)
                )
                .clip(capsule)
                .background(
                    Brush.verticalGradient(
                        listOf(GBookColors.SurfaceHigh, GBookColors.SurfaceLow)
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.08f), capsule)
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** Floating Copy / Share / Cancel controls shown while a passage is highlighted. */
@Composable
private fun SelectionToolbar(
    accent: Color,
    chromeInsets: ChromeSafeInsets,
    selectedWordCount: Int,
    fitLabel: String,
    hasSelection: Boolean,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingBottomCapsule(accent, chromeInsets, modifier) {
        TextButton(onClick = rememberHapticAction(HapticStyle.Light, onCancel)) {
            Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            // statusLabel already reports "N words · Fits on 1 card" with the exact count used
            // by the share cards, so the pill never computes a second, divergent count.
            text = if (hasSelection && fitLabel.isNotBlank()) {
                fitLabel
            } else if (hasSelection) {
                "$selectedWordCount ${if (selectedWordCount == 1) "word" else "words"}"
            } else {
                "Tap a sentence"
            },
            color = accent,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = rememberHapticAction(HapticStyle.Light, onCopy),
            enabled = hasSelection
        ) {
            Text(
                "Copy",
                color = if (hasSelection) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
        TextButton(
            onClick = rememberHapticAction(HapticStyle.Medium, onShare),
            enabled = hasSelection
        ) {
            Text(
                "Share",
                color = if (hasSelection) accent else accent.copy(alpha = 0.4f)
            )
        }
    }
}

/** Floating TTS transport: previous sentence, play or pause, next sentence. */
@Composable
private fun PlayerBar(
    speaking: Boolean,
    enabled: Boolean,
    accent: Color,
    chromeInsets: ChromeSafeInsets,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingBottomCapsule(accent, chromeInsets, modifier) {
        IconButton(onClick = rememberHapticAction(HapticStyle.Light, onPrev), enabled = enabled) {
            Icon(Icons.Filled.SkipPrevious, "Previous sentence", tint = accent, modifier = Modifier.size(30.dp))
        }
        Surface(
            onClick = rememberHapticAction(HapticStyle.Medium, onPlayPause),
            enabled = enabled,
            shape = RoundedCornerShape(50),
            color = accent,
            modifier = Modifier.size(58.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (speaking) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (speaking) "Pause" else "Play",
                    tint = Color(0xFF24153F),
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        IconButton(onClick = rememberHapticAction(HapticStyle.Light, onNext), enabled = enabled) {
            Icon(Icons.Filled.SkipNext, "Next sentence", tint = accent, modifier = Modifier.size(30.dp))
        }
    }
}

// ---- Settings dialog ------------------------------------------------------------
private enum class SettingsTab(val title: String) {
    Page("Page"),
    Tts("TTS")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDialog(
    settings: ReaderSettings,
    tts: TtsSettings,
    voices: List<android.speech.tts.Voice?>,
    voicesLoading: Boolean,
    engineError: String?,
    onSettings: (ReaderSettings) -> Unit,
    onTts: (TtsSettings) -> Unit,
    onDismiss: () -> Unit
) {
    // Every colour here comes from the palette, so the reader's settings sheet, the TTS voice
    // dropdown inside it and the library sheets all sit on the same AMOLED surface.
    val sheetText = Color(0xFFF3EDF7)
    val sheetSubText = Color(0xFFD8CCDE)
    val fieldBg = GBookColors.MenuSurface
    val hapticView = LocalView.current

    // Changes stay local until OK is pressed, so dismissing the dialog never applies a partial
    // edit. Reset restores the app's canonical defaults and leaves them ready for confirmation.
    var pendingSettings by remember(settings) { mutableStateOf(settings) }
    var pendingTts by remember(tts) { mutableStateOf(tts) }
    var textSizeTick by remember { mutableStateOf((pendingSettings.textSizeSp * 4f).toInt()) }
    var fontWeightTick by remember { mutableStateOf((pendingSettings.fontWeight * 4f).toInt()) }
    var spacingTick by remember { mutableStateOf((pendingSettings.lineSpacing * 4f).toInt()) }
    var marginsTick by remember { mutableStateOf(sideMarginTick(pendingSettings.sideMarginsDp)) }
    var speechRateTick by remember { mutableStateOf((pendingTts.rate * 4f).toInt()) }
    var speechPitchTick by remember { mutableStateOf((pendingTts.pitch * 4f).toInt()) }
    var selectedTab by remember { mutableStateOf(SettingsTab.Page) }

    fun tickIfChanged(next: Int, previous: Int, update: (Int) -> Unit) {
        if (next != previous) {
            update(next)
            hapticView.performHaptic(HapticStyle.SliderTick)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = GBookDialogShape,
            color = GBookColors.SheetSurface,
            // No tonal elevation: it is what tinted this sheet grey. The hairline border below
            // draws the edge instead.
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 30.dp)
                .border(1.dp, GBookColors.OverlayOutline, GBookDialogShape)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 22.dp)
            ) {
                Text(
                    "Reading settings",
                    color = sheetText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                TabRow(
                    selectedTabIndex = selectedTab.ordinal,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    divider = {},
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    SettingsTab.entries.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = rememberHapticAction(HapticStyle.Toggle) { selectedTab = tab },
                            text = {
                                Text(
                                    tab.title,
                                    color = if (selectedTab == tab) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        sheetSubText
                                    },
                                    fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        )
                    }
                }
                Crossfade(
                    targetState = selectedTab,
                    animationSpec = GBookMotion.standard(),
                    label = "readerSettingsTab",
                    modifier = Modifier.weight(1f)
                ) { tab ->
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(top = 14.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (tab) {
                            SettingsTab.Page -> {
                                SettingSliderLabel("Text size", "${pendingSettings.textSizeSp.quarterLabel()} sp")
                                Slider(
                                    value = pendingSettings.textSizeSp,
                                    onValueChange = {
                                        tickIfChanged((it * 4f).toInt(), textSizeTick) { next -> textSizeTick = next }
                                        pendingSettings = pendingSettings.withSize(it)
                                    },
                                    valueRange = 16f..44f,
                                    steps = 111
                                )

                                SettingSliderLabel("Bold", pendingSettings.fontWeight.quarterLabel())
                                Slider(
                                    value = pendingSettings.fontWeight,
                                    onValueChange = {
                                        tickIfChanged((it * 4f).toInt(), fontWeightTick) { next -> fontWeightTick = next }
                                        pendingSettings = pendingSettings.withFontWeight(it)
                                    },
                                    valueRange = 0f..1f,
                                    steps = 3
                                )

                                SettingSliderLabel("Line spacing", pendingSettings.lineSpacing.quarterLabel())
                                Slider(
                                    value = pendingSettings.lineSpacing,
                                    onValueChange = {
                                        tickIfChanged((it * 4f).toInt(), spacingTick) { next -> spacingTick = next }
                                        pendingSettings = pendingSettings.withSpacing(it)
                                    },
                                    valueRange = 1f..3f,
                                    steps = 7
                                )

                                SettingSliderLabel("Side margins", "${pendingSettings.sideMarginsDp.roundToInt()} dp")
                                Slider(
                                    value = pendingSettings.sideMarginsDp,
                                    onValueChange = {
                                        tickIfChanged(sideMarginTick(it), marginsTick) { next -> marginsTick = next }
                                        pendingSettings = pendingSettings.withSideMargins(it)
                                    },
                                    valueRange = MIN_SIDE_MARGINS_DP..MAX_SIDE_MARGINS_DP,
                                    steps = 5
                                )

                                SettingSwitchRow(
                                    label = "High contrast paper",
                                    checked = pendingSettings.highContrast,
                                    onCheckedChange = { pendingSettings = pendingSettings.copy(highContrast = it) }
                                )
                            }

                            SettingsTab.Tts -> {
                                if (engineError != null) {
                                    Text(engineError, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                                }
                                SettingSliderLabel("Speech speed", "${pendingTts.rate.quarterLabel()}x")
                                Slider(
                                    value = pendingTts.rate,
                                    onValueChange = {
                                        tickIfChanged((it * 4f).toInt(), speechRateTick) { next -> speechRateTick = next }
                                        pendingTts = pendingTts.withRate(it)
                                    },
                                    valueRange = 0.5f..2f,
                                    steps = 5
                                )

                                SettingSliderLabel("Speech pitch", "${pendingTts.pitch.quarterLabel()}x")
                                Slider(
                                    value = pendingTts.pitch,
                                    onValueChange = {
                                        tickIfChanged((it * 4f).toInt(), speechPitchTick) { next -> speechPitchTick = next }
                                        pendingTts = pendingTts.withPitch(it)
                                    },
                                    valueRange = 0.5f..2f,
                                    steps = 5
                                )

                                val cleanVoices = voices.filterNotNull()
                                if (voicesLoading) {
                                    Text("Loading voices…", color = sheetSubText, fontSize = 13.sp)
                                } else if (cleanVoices.isEmpty()) {
                                    Text(
                                        "Install a TTS engine or voice to choose one.",
                                        color = sheetSubText,
                                        fontSize = 13.sp
                                    )
                                } else {
                                    var expanded by remember { mutableStateOf(false) }
                                    val voiceLabels = remember(cleanVoices) { cleanVoices.conciseDisplayNames() }
                                    val selected = cleanVoices.firstOrNull { it.name == pendingTts.voiceName }
                                    ExposedDropdownMenuBox(
                                        expanded = expanded,
                                        onExpandedChange = rememberLightHapticAction<Boolean> { expanded = !expanded }
                                    ) {
                                        TextField(
                                            value = selected?.let { voiceLabels[it.name] } ?: "System default voice",
                                            onValueChange = {},
                                            readOnly = true,
                                            singleLine = true,
                                            label = { Text("TTS voice", fontSize = 12.sp) },
                                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                            colors = TextFieldDefaults.colors(
                                                focusedContainerColor = fieldBg,
                                                unfocusedContainerColor = fieldBg,
                                                cursorColor = MaterialTheme.colorScheme.primary,
                                                focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                                                unfocusedIndicatorColor = MaterialTheme.colorScheme.outline,
                                                focusedLabelColor = MaterialTheme.colorScheme.primary,
                                                unfocusedLabelColor = sheetSubText
                                            ),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                color = sheetText,
                                                fontSize = 14.sp
                                            ),
                                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                                        )
                                        ExposedDropdownMenu(
                                            expanded = expanded,
                                            onDismissRequest = { expanded = false },
                                            // Same AMOLED step as every other menu in the app,
                                            // instead of Material's tonal grey.
                                            shape = RoundedCornerShape(18.dp),
                                            containerColor = GBookColors.MenuSurface,
                                            tonalElevation = 0.dp,
                                            border = BorderStroke(
                                                1.dp,
                                                GBookColors.OverlayOutline
                                            )
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("System default voice", fontSize = 12.sp) },
                                                onClick = rememberLightHapticAction {
                                                    expanded = false
                                                    pendingTts = pendingTts.copy(voiceName = null)
                                                },
                                                colors = MenuDefaults.itemColors(textColor = sheetText),
                                                trailingIcon = {
                                                    if (pendingTts.voiceName == null) {
                                                        Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                                                    }
                                                }
                                            )
                                            cleanVoices.forEach { voice ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = voiceLabels.getValue(voice.name),
                                                            fontSize = 12.sp,
                                                            maxLines = 2
                                                        )
                                                    },
                                                    onClick = rememberLightHapticAction {
                                                        expanded = false
                                                        pendingTts = pendingTts.copy(voiceName = voice.name)
                                                    },
                                                    colors = MenuDefaults.itemColors(textColor = sheetText),
                                                    trailingIcon = {
                                                        if (voice.name == pendingTts.voiceName) {
                                                            Icon(
                                                                Icons.Filled.Check,
                                                                null,
                                                                tint = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        onClick = rememberLightHapticAction {
                            pendingSettings = ReaderSettings()
                            pendingTts = TtsSettings()
                            textSizeTick = (pendingSettings.textSizeSp * 4f).toInt()
                            fontWeightTick = (pendingSettings.fontWeight * 4f).toInt()
                            spacingTick = (pendingSettings.lineSpacing * 4f).toInt()
                            marginsTick = sideMarginTick(pendingSettings.sideMarginsDp)
                            speechRateTick = (pendingTts.rate * 4f).toInt()
                            speechPitchTick = (pendingTts.pitch * 4f).toInt()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reset", fontSize = 14.sp)
                    }
                    Surface(
                        onClick = rememberLightHapticAction {
                            onSettings(pendingSettings)
                            onTts(pendingTts)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "OK",
                            color = Color(0xFF24153F),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 13.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSliderLabel(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            value,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun Float.quarterLabel(): String =
    String.format(java.util.Locale.US, "%.2f", this).trimEnd('0').trimEnd('.')

/** Discrete tick index (0..6) of a side-margin value on the 4 dp step, for slider haptics. */
private fun sideMarginTick(dp: Float): Int =
    ((dp.coerceIn(MIN_SIDE_MARGINS_DP, MAX_SIDE_MARGINS_DP) - MIN_SIDE_MARGINS_DP) / SIDE_MARGIN_STEP_DP)
        .roundToInt()

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val hapticToggle = rememberHapticAction(HapticStyle.Toggle, onCheckedChange)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { hapticToggle(!checked) }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp)
        )
        Switch(checked = checked, onCheckedChange = hapticToggle)
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.primary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
    )
}

// ---- Chapter picker -------------------------------------------------------------
@Composable
private fun ChaptersDialog(
    labels: List<String>,
    depths: List<Int>,
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val hapticPick = rememberLightHapticAction<Int>(onPick)
    GBookDialog(
        onDismissRequest = onDismiss,
        title = { Text("Contents", fontSize = 18.sp) },
        text = {
            val chapterListState = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceAtLeast(0))
            LazyColumn(Modifier.height(360.dp), state = chapterListState) {
                itemsIndexed(labels) { i, label ->
                    val isCurrent = i == current
                    Row(
                        Modifier.fillMaxWidth().clickable { hapticPick(i) }
                            .padding(
                                top = 12.dp,
                                bottom = 12.dp,
                                start = contentsIndentDp(depths.getOrElse(i) { 0 }).dp,
                                end = 4.dp
                            ),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Titles only, already resolved once by ChapterSpan.displayLabels() so
                        // this row and the top bar can never print different names. A sequential
                        // index cannot be trusted when the source TOC contains front matter, so
                        // the row shows the authored name and nothing else.
                        Text(
                            label,
                            Modifier.weight(1f),
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 13.sp,
                            lineHeight = 17.sp
                        )
                        if (isCurrent) {
                            Icon(
                                Icons.Filled.Check,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = rememberLightHapticAction(onDismiss)) { Text("Close") } }
    )
}

