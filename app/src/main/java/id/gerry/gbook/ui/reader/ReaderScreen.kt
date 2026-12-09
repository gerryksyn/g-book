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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.gerry.gbook.Book
import id.gerry.gbook.BookImage
import id.gerry.gbook.ImagePlacement
import id.gerry.gbook.InlineImageLoader
import id.gerry.gbook.ChapterTitles
import id.gerry.gbook.readingProgress
import id.gerry.gbook.GBookStore
import id.gerry.gbook.splitParagraphs
import id.gerry.gbook.ui.reader.model.ReaderSettings
import id.gerry.gbook.ui.HapticStyle
import id.gerry.gbook.ui.rememberHapticAction
import id.gerry.gbook.ui.performHaptic
import id.gerry.gbook.ui.rememberHaptics
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.reader.model.TtsSettings
import id.gerry.gbook.ui.share.shareQuote
import id.gerry.gbook.ui.theme.GBookColors
import id.gerry.gbook.ui.theme.GBookMotion
import id.gerry.gbook.ui.theme.rememberReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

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
 * Interaction (chunk-2 fixes):
 *  - A SINGLE tap anywhere on the reading view toggles the chrome (system status bar, navigation
 *    bar, top header, bottom TTS player). It is recognised by its own tap detector on the page
 *    background, which never consumes vertical drags, so scrolling is unaffected.
 *  - A DOUBLE tap on any sentence starts TTS from that exact sentence; TTS then advances sentence
 *    by sentence until paused. Single vs double tap are discriminated by [detectTapGestures], so
 *    the two never fire for the same gesture.
 *
 * Font scaling: reading text is drawn at a fixed size that ignores the device's dynamic system
 * font scale (accessibility "font size") so the layout never distorts. We rescale `sp` by the
 * inverse of the local font scale, yielding a constant physical size on every device setting.
 */
@Composable
internal fun ReaderScreen(
    sourceBook: Book,
    store: GBookStore,
    onProgressChange: (Book) -> Unit,
    onSystemUi: (overlayVisible: Boolean) -> Unit,
    onExitRequest: (updated: Book) -> Unit
) {
    // TTS may have persisted a newer cursor while the activity was stopped. A reopened reader
    // must initialize from that durable row, never from the activity's older in-memory snapshot.
    val book = remember(sourceBook.id) {
        store.books().firstOrNull { it.id == sourceBook.id } ?: sourceBook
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
    val paragraphs by produceState<List<String>?>(initialValue = null, book.id, book.textPath, loaderPainted) {
        if (!loaderPainted) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val split = splitParagraphs(store.text(book))
                split.ifEmpty { listOf(" ") }
            }.getOrDefault(listOf(" "))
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

    if (paragraphs == null) {
        LoadingPage(
            book = book,
            paper = paper,
            highContrast = settings.highContrast,
            chromeInsets = chromeInsets,
            fill = 0f,
            exiting = false
        )
        return
    }
    val bookParagraphs = paragraphs!!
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

    // Free-form text selection (v0.7.5). Selection lives in (paragraph, character) space, so a
    // highlight can start in the middle of one paragraph, cross paragraph boundaries and end
    // anywhere in another — it is never snapped to the TTS sentence. The old sentence-index
    // selection model is gone: it restricted the handles to whatever TTS had already spoken.
    var selection by remember(book.id) { mutableStateOf<TextSelection?>(null) }
    // Non-observable map of laid-out paragraphs, used only inside pointer callbacks to translate
    // a touch position into a (paragraph, offset) pair. Keeping it out of Compose state avoids
    // recomposing the whole page on every layout pass.
    val paragraphGeometry = remember(book.id) { ParagraphGeometry() }
    val haptics = rememberHaptics()

    var voices by remember { mutableStateOf<List<android.speech.tts.Voice?>>(emptyList()) }
    var voicesLoading by remember { mutableStateOf(false) }
    var service by remember { mutableStateOf<ReaderPlaybackService?>(null) }
    val playback by ReaderPlaybackService.state.collectAsState()

    val accent = MaterialTheme.colorScheme.primary
    val ink = if (settings.highContrast) Color(0xFF17171A) else Color(0xFFE8E0EC)
    val chromeBg = if (settings.highContrast) Color(0xFFF0EFF2) else Color(0xFF0E0C12)

    val context = LocalContext.current
    val appContext = context.applicationContext
    val sentenceIndex = remember(book.id, bookParagraphs) { buildSentenceIndex(bookParagraphs) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var scrollJob by remember { mutableStateOf<Job?>(null) }
    var readerViewport by remember { mutableStateOf(0f to 0f) }
    // Measured chrome heights. The follower must never treat text under the top bar or behind the
    // floating player as readable space; those are exactly the places where the highlight used to
    // be clipped. The measurements change only when the chrome is shown or hidden, never per frame.
    var topChromeHeightPx by remember(book.id) { mutableStateOf(0f) }
    var bottomChromeHeightPx by remember(book.id) { mutableStateOf(0f) }
    val density = LocalDensity.current
    // The list's content padding and the follower's safe area come from ONE calculation. They used
    // to disagree: the list reserved 46dp at the top while the follower expected roughly 90dp. At
    // the start of a book there is no scrollable content above the first paragraph, so no amount of
    // scrolling could lift it to the focus line. It stayed under the header and looked clipped.
    val readerSafeArea = remember(
        readerViewport,
        topChromeHeightPx,
        bottomChromeHeightPx,
        chromeInsets,
        density
    ) {
        with(density) {
            readerSafeArea(
                viewportTop = readerViewport.first,
                viewportBottom = readerViewport.second,
                topChromePx = topChromeHeightPx,
                bottomChromePx = bottomChromeHeightPx,
                topFallbackPx = (chromeInsets.top + 80.dp).toPx(),
                bottomFallbackPx = 96.dp.toPx(),
                chromeGapPx = 16.dp.toPx(),
                focusInsetPx = 12.dp.toPx(),
                contentGapPx = 12.dp.toPx()
            )
        }
    }
    val readerContentPadding = remember(readerSafeArea, density) {
        with(density) {
            androidx.compose.foundation.layout.PaddingValues(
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

    LaunchedEffect(Unit) {
        voicesLoading = true
        voices = TtsVoiceLoader.load(appContext)
        voicesLoading = false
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
                if (source == NestedScrollSource.Drag) {
                    userScrollHoldUntil = SystemClock.elapsedRealtime() + userScrollHoldMillis
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && consumed.y != 0f) {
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

        val target = sentenceFollowTarget(bounds, area, forceFocus) ?: return
        runCatching { listState.animateScrollToItem(item, target) }

        // One settle pass, never a loop. An image can finish decoding as the animation ends and
        // leave a few pixels of error; a second measurement fixes that. Repeating the pass on a
        // page that is already still is what made the screen shake, so it happens once and only
        // when the layout actually produced a new, measurable error.
        withFrameNanos { }
        withFrameNanos { }
        if (SystemClock.elapsedRealtime() < userScrollHoldUntil) return
        if (listState.isScrollInProgress) return
        val settled = activeSentenceGeometry.measure(sentence) ?: return
        val correction = sentenceFollowTarget(settled, area, forceFocus) ?: return
        runCatching { listState.animateScrollToItem(item, correction) }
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
     * TTS highlight keeps advancing and auto-scrolling behind the selection handles while the
     * reader is trying to place them — the selection literally gets dragged out from under the
     * finger.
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

    // ---- Free-form quote selection (v0.7.5) ------------------------------------------
    val selectionText: String = remember(selection, bookParagraphs) {
        selection?.let { selectedText(it, bookParagraphs) }.orEmpty()
    }

    /** Long-press handler: select the sentence under the finger, then let handles refine it. */
    fun beginSelection(para: Int, charOffset: Int, paragraphSentences: List<IntRange>) {
        // A long-press is also an entry into quote mode, so it has to silence TTS for the same
        // reason the Share button does — otherwise the highlight keeps moving the page.
        stopSpeechForQuote()
        val range = paragraphSentences.firstOrNull { charOffset in it }
            ?: paragraphSentences.minByOrNull {
                kotlin.math.abs(it.first - charOffset)
            }
            ?: (0 until bookParagraphs[para].length.coerceAtLeast(1))
        selection = TextSelection(
            anchor = TextPoint(para, range.first),
            focus = TextPoint(para, range.last + 1)
        )
        haptics(HapticStyle.Handle)
    }

    /** Seeds a selection from the sentence TTS is currently speaking, if any. */
    fun seedSelectionFromTts(): Boolean {
        val active = playback.activeSentence.takeIf { playback.bookId == book.id && it >= 0 }
            ?: return false
        val sentence = sentenceIndex.sentences.getOrNull(active) ?: return false
        val text = bookParagraphs.getOrNull(sentence.paraIndex) ?: return false
        val start = text.indexOf(sentence.text)
        if (start < 0) return false
        selection = TextSelection(
            anchor = TextPoint(sentence.paraIndex, start),
            focus = TextPoint(sentence.paraIndex, start + sentence.text.length)
        )
        haptics(HapticStyle.Handle)
        return true
    }

    /**
     * Leaving quote mode. TTS is deliberately NOT resumed: the reader chose to stop listening in
     * order to work on a quote, and restarting audio under their hands after they close the
     * toolbar would be a surprise, not a convenience.
     */
    fun clearSelection() {
        selection = null
    }

    fun shareSelectedQuote() {
        val quote = selectionText.trim()
        if (quote.isBlank()) return
        val sel = selection ?: return
        val start = sel.start()
        shareQuote(
            context = context,
            book = book,
            quote = quote,
            // Live paragraph + live count, not the persisted snapshot: the quote card must report
            // the chapter the reader is actually looking at. renderQuoteImage turns these into
            // the same readingProgress() the Stats page and the progress card use, so all four
            // surfaces agree on chapter number, chapter total and percentage.
            paragraph = start.para,
            paragraphCount = bookParagraphs.size
        )
        haptics(HapticStyle.Medium)
        clearSelection()
    }

    fun copySelectedQuote() {
        val quote = selectionText.trim()
        if (quote.isBlank()) return
        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("G-Book quote", quote))
        haptics(HapticStyle.Confirm)
        Toast.makeText(context, "Quote copied", Toast.LENGTH_SHORT).show()
    }

    /** Moves one endpoint of the selection to the text position under [root] in root space. */
    fun dragSelectionTo(isStartHandle: Boolean, root: androidx.compose.ui.geometry.Offset) {
        val hit = paragraphGeometry.textPointAt(root) ?: return
        val current = selection ?: return
        val next = if (isStartHandle) current.copy(anchor = hit) else current.copy(focus = hit)
        if (next.start() != current.start() || next.end() != current.end()) {
            selection = next
        }
        // Auto-scroll when the finger reaches the top or bottom edge, so a long passage can be
        // selected in one continuous drag instead of fighting the viewport.
        val edge = 96f
        val delta = when {
            root.y < readerViewport.first + edge -> -28f
            root.y > readerViewport.second - edge -> 28f
            else -> 0f
        }
        if (delta != 0f) scope.launch { runCatching { listState.scrollBy(delta) } }
    }

    fun gotoChapter(i: Int) {
        val p = chapterSpan.start(i)
        if (p >= 0) {
            val chapterSentence = sentenceIndex.firstSentenceAtOrAfter(p)
            jumpToParagraph(p, smooth = false)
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
        val savedSentence = sentenceIndex.sentences.getOrNull(book.currentSentence)
        val savedParagraph = savedSentence?.paraIndex
            ?: book.currentParagraph.coerceIn(0, bookParagraphs.lastIndex.coerceAtLeast(0))
        // First compose the sentence's paragraph. Its text-layout callback then performs the
        // small line-level adjustment needed when the sentence sits deep inside a long paragraph.
        val savedOffset = if (savedSentence == null) book.paragraphScrollOffset.coerceAtLeast(0) else 0
        listState.scrollToItem(readerRows.itemOfOrClamped(savedParagraph), savedOffset)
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
    val activeRowSize = listState.layoutInfo.let { info ->
        info.visibleItemsInfo.firstOrNull { it.index == activeTextItem }?.size ?: -1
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
        val target = sentenceFollowTarget(settled, area, force = false)
        val key = lateCorrectionKey(sentence, activeRowSize, area.focusTop)
        if (!shouldRunLateCorrection(
                speaking = playback.speaking,
                followActive = scrollJob?.isActive == true,
                scrollInProgress = listState.isScrollInProgress,
                userHeld = SystemClock.elapsedRealtime() < userScrollHoldUntil,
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
                    force = false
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
                lastReadAt = System.currentTimeMillis()
            )
        )
    }

    BackHandler(onBack = { exitToLibrary() })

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
    val liveProgress by remember(book, bookParagraphs.size) {
        derivedStateOf {
            readingProgress(
                book = book,
                currentParagraph = readerRows.paragraphAt(listState.firstVisibleItemIndex) ?: 0,
                paragraphCount = bookParagraphs.size,
                finished = book.finished
            )
        }
    }
    val chapterIdx = liveProgress.chapterIndex
    val progressPct = liveProgress.percent
    val latestProgressChange by rememberUpdatedState(onProgressChange)
    val latestBookSnapshot by rememberUpdatedState(book)

    LaunchedEffect(book.id, bookParagraphs.size) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collectLatest { (visibleItem, visibleOffset) ->
                delay(250)
                val paragraph = (readerRows.paragraphAt(visibleItem) ?: 0)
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
    val fillLevel by animateFloatAsState(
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
    // Single tap ANYWHERE toggles chrome; double tap on a sentence starts TTS from it.
    // Both are handled by per-paragraph [detectTapGestures] detectors: Compose gives each a
    // single gesture, so a tap is never both a toggle and a speak. Drags are not consumed by
    // these tap detectors, so the LazyColumn scrolls normally.
    Box(Modifier.fillMaxSize().background(paper)) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = revealAlpha
                    translationY = revealRise
                }
                .nestedScroll(scrollObserver)
                .onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInRoot()
                    readerViewport = bounds.top to bounds.bottom
                },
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
                    is ReaderRow.Image -> InlineBookImage(row.image, ink) { viewerImage = it }
                    is ReaderRow.Text -> {
                        val i = row.paragraph
                        val paraText = bookParagraphs.getOrNull(i).orEmpty()
                        val activePara = if (playback.bookId == book.id) playback.activeParagraph else -1
                        val paragraphSelection = selection?.rangeFor(i, paraText.length)
                        ParagraphItem(
                            text = paraText,
                            index = i,
                            fontSizeSansScale = readSize,
                            fontWeight = settings.fontWeight,
                            lineSpacing = settings.lineSpacing,
                            serif = settings.serif,
                            centered = settings.centered,
                            ink = ink,
                            highlightColor = Color(0xFFCDB7FF),
                            activeSentenceIndex = if (activePara == i) playback.activeSentence else -1,
                            sentenceIndex = sentenceIndex,
                            paraLower = paragraphLower(i, sentenceIndex),
                            selectionRange = paragraphSelection,
                            geometry = paragraphGeometry,
                            activeSentenceGeometry = activeSentenceGeometry,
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
                                if (selection != null) {
                                    // A tap outside the highlight dismisses it, the way a native
                                    // selection behaves — it must not also toggle the chrome.
                                    clearSelection()
                                } else {
                                    chrome = !chrome
                                    onSystemUi(chrome)
                                }
                            },
                            onDoubleTapSentence = { g -> clearSelection(); startSentence(g) },
                            onLongPressAt = { charOffset, sentenceRanges ->
                                beginSelection(i, charOffset, sentenceRanges)
                            }
                        )
                    }
                }
            }
        }

        // Selection handles. They float above the text at the exact ends of the highlight and
        // are the only way the user refines a selection, so they get a generous 56dp touch
        // target even though the knob itself is small.
        selection?.let { sel ->
            // Reading the scroll position here is deliberate: the anchors are computed from live
            // layout geometry, so the handles must be recomputed whenever the page scrolls or
            // they would be left behind at their old pixel positions.
            val scrollTick = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            val startAnchor = remember(sel, scrollTick) { paragraphGeometry.anchorFor(sel.start()) }
            val endAnchor = remember(sel, scrollTick) { paragraphGeometry.anchorFor(sel.end()) }
            if (startAnchor != null) {
                SelectionHandle(
                    anchorX = startAnchor.x,
                    anchorY = startAnchor.bottom,
                    isStart = true,
                    accent = accent,
                    onDragTo = { root -> dragSelectionTo(true, root) }
                )
            }
            if (endAnchor != null) {
                SelectionHandle(
                    anchorX = endAnchor.x,
                    anchorY = endAnchor.bottom,
                    isStart = false,
                    accent = accent,
                    onDragTo = { root -> dragSelectionTo(false, root) }
                )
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
                chapterCount = liveProgress.chapterCount,
                chapterTitle = liveProgress.chapterTitle,
                progressPct = progressPct,
                chromeBg = chromeBg,
                onBack = { exitToLibrary() },
                onOpenChapters = { showChapters = true },
                quoteMode = selection != null,
                onExitQuote = { clearSelection() },
                onShare = {
                    when {
                        // A selection already exists — share exactly what is highlighted.
                        selection != null -> shareSelectedQuote()
                        // Otherwise pick up where TTS is, so the common case is one tap.
                        seedSelectionFromTts() -> {
                            // Entering quote mode takes the screen over, so speech yields first.
                            // Otherwise the highlight keeps advancing and auto-scrolling while the
                            // reader is placing the handles, and the selection is dragged out from
                            // under their finger.
                            stopSpeechForQuote()
                            Toast.makeText(
                                context,
                                "Drag the handles to adjust, then tap Share.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        else -> Toast.makeText(
                            context,
                            "Long-press any word to start a selection.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                onOpenSettings = { showSettings = true }
            )
        }
        AnimatedVisibility(
            visible = chrome && contentReady && selection == null,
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
            visible = selection != null,
            enter = if (reduceMotion) EnterTransition.None else GBookMotion.fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else GBookMotion.fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            SelectionToolbar(
                accent = accent,
                chromeInsets = chromeInsets,
                selectedWordCount = selectionText.trim()
                    .split(Regex("\\s+"))
                    .count { it.isNotBlank() },
                hasSelection = selectionText.isNotBlank(),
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
                fill = if (reduceMotion) 1f else fillLevel,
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
            labels = (0 until chapterSpan.count).map { chapterSpan.title(it) },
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
    fill: Float,
    exiting: Boolean
) {
    val fg = if (highContrast) Color(0xFF17171A) else Color(0xFFE8E0EC)
    val sub = if (highContrast) Color(0xFF4A4A55) else Color(0xFFB8AEBF)
    val accent = if (highContrast) Color(0xFF17171A) else Color(0xFFCDB7FF)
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
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (book.author.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = book.author,
                    color = sub,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
    progress: Float,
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
    val level = progress.coerceIn(0f, 1f)

    Canvas(modifier.size(side)) {
        val w = size.width
        val h = size.height
        val srcSize = IntSize(bitmap.width, bitmap.height)
        val dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))

        fun drawIcon(alpha: Float) = drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = srcSize,
            dstOffset = IntOffset.Zero,
            dstSize = dstSize,
            alpha = alpha
        )

        // 1. Dimmed ghost.
        drawIcon(0.18f)

        // 2. The fill itself.
        val waterline = h * (1f - level)
        if (level > 0f) {
            clipRect(top = waterline) {
                drawIcon(1f)
                // 3. Violet wash, confined to the icon's own pixels.
                //
                // The wash colour is a *deep* violet rather than the app's accent. The accent
                // (#CDB7FF) is a pale lavender; washing the tile with it at full strength bleached
                // the G out to near-white and the mark stopped reading as a logo. The deeper
                // #7B5FD6 keeps the G's bright outline legible against a saturated tile, which is
                // what makes the result look like liquid rising in a container instead of a
                // glowing square. Alpha 0.45 was chosen by comparing renders side by side.
                drawRect(color = OpeningFillViolet, alpha = 0.45f, blendMode = BlendMode.SrcAtop)
            }
        }

        // Leading edge: a bright line plus a soft bloom, only while the fill is in motion.
        if (level > 0.004f && level < 0.996f) {
            val lineWidth = 1.5.dp.toPx()
            drawLine(
                color = accent.copy(alpha = 0.20f),
                start = Offset(0f, waterline),
                end = Offset(w, waterline),
                strokeWidth = lineWidth * 4f
            )
            drawLine(
                color = accent.copy(alpha = 0.95f),
                start = Offset(0f, waterline),
                end = Offset(w, waterline),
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
    force: Boolean
): Int? {
    val delta = sentenceScrollDelta(
        box = SentenceBox(box.top, box.bottom),
        viewport = area.viewport,
        focusTop = area.focusTop,
        force = force
    )
    if (kotlin.math.abs(delta) < 2f) return null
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
    private class Measurement(
        val sentence: Int,
        val coordinates: LayoutCoordinates,
        val itemCoordinates: LayoutCoordinates,
        val layout: TextLayoutResult,
        val range: IntRange,
        val textLength: Int,
        val version: Long
    )

    private var latest: Measurement? = null
    private val published = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun publish(
        sentence: Int,
        coordinates: LayoutCoordinates,
        itemCoordinates: LayoutCoordinates,
        layout: TextLayoutResult,
        range: IntRange,
        textLength: Int
    ) {
        latest = Measurement(
            sentence = sentence,
            coordinates = coordinates,
            itemCoordinates = itemCoordinates,
            layout = layout,
            range = range,
            textLength = textLength,
            version = (latest?.version ?: 0L) + 1L
        )
        published.tryEmit(Unit)
    }

    /** Current rendered bounds, or null when this sentence has no attached layout yet. */
    fun measure(sentence: Int): SpokenBounds? {
        val measurement = latest?.takeIf {
            it.sentence == sentence && it.coordinates.isAttached
        } ?: return null
        val layout = measurement.layout
        if (layout.lineCount <= 0) return null
        val firstLine = layout.getLineForOffset(measurement.range.first.coerceIn(0, measurement.textLength))
        val lastLine = layout.getLineForOffset(measurement.range.last.coerceIn(0, measurement.textLength))
        // Read both bounds in one pass. The scroll offset subtracts the row top from the sentence
        // top, so those two numbers have to describe the same frame. Reading the row top later
        // made an in-flight image scroll contribute its own displacement to the offset and left
        // the highlight stranded below the artwork.
        val textTop = measurement.coordinates.boundsInRoot().top
        val rowTop = measurement.itemCoordinates.boundsInRoot().top
        return SpokenBounds(
            sentence = sentence,
            top = textTop + layout.getLineTop(firstLine),
            bottom = textTop + layout.getLineBottom(lastLine),
            itemTop = rowTop,
            version = measurement.version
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
    val topInset = maxOf(topChromePx + chromeGapPx, topFallbackPx)
    val bottomInset = maxOf(bottomChromePx + chromeGapPx, bottomFallbackPx)
    return ReaderSafeArea(
        viewport = SentenceViewport(viewportTop + topInset, viewportBottom - bottomInset),
        focusTop = viewportTop + topInset + focusInsetPx,
        contentTopPx = topInset + focusInsetPx,
        contentBottomPx = bottomInset + contentGapPx
    )
}

/** Once the highlight reaches this share of the readable area, the next sentence resets to top. */
internal const val SentenceResetBottomFraction = 0.76f

/**
 * How far to scroll so a highlighted sentence is placed correctly in the readable viewport.
 *
 * The page reads like a page, not like a teleprompter. A new sentence starts just below the header
 * and the highlight walks down from there. When it passes [SentenceResetBottomFraction] of the
 * readable area, the page steps and the following sentence is brought back to the top focus. The
 * old rule aligned that sentence to the bottom edge instead, which made every reset start in the
 * middle or lower half of the screen.
 *
 *  - a sentence still above the reset line is left alone, so the walk down stays smooth;
 *  - one that passes the line, or crosses the top, is aligned to the top focus;
 *  - one taller than the readable area is aligned to its top, the best possible result;
 *  - [force] is used when playback starts, so the reader is placed on the sentence immediately.
 *
 * The result is passed to [LazyListState.animateScrollBy]: positive scrolls the page forward, so
 * the sentence moves up; negative scrolls it back, so the sentence moves down.
 */
internal fun sentenceScrollDelta(
    box: SentenceBox,
    viewport: SentenceViewport,
    focusTop: Float,
    force: Boolean = false
): Float {
    val viewportHeight = viewport.bottom - viewport.top
    val sentenceHeight = box.bottom - box.top
    if (viewportHeight <= 0f || sentenceHeight <= 0f) return 0f

    val resetLine = viewport.top + viewportHeight * SentenceResetBottomFraction
    val shouldReset = force ||
        sentenceHeight >= viewportHeight ||
        box.top < viewport.top ||
        box.bottom > resetLine
    if (!shouldReset) return 0f

    val desiredTop = if (sentenceHeight >= viewportHeight) {
        viewport.top
    } else {
        focusTop.coerceIn(viewport.top, viewport.bottom - sentenceHeight)
    }
    return box.top - desiredTop
}

// ---- A single paragraph = one scrollable row with double-tap-to-speak -------------
@Composable
private fun ParagraphItem(
    text: String,
    index: Int,
    fontSizeSansScale: Float,
    fontWeight: Float,
    lineSpacing: Float,
    serif: Boolean,
    centered: Boolean,
    ink: Color,
    highlightColor: Color,
    activeSentenceIndex: Int,
    sentenceIndex: SentenceIndex,
    paraLower: Int,
    selectionRange: IntRange?,
    geometry: ParagraphGeometry,
    activeSentenceGeometry: ActiveSentenceGeometry,
    onActiveSentenceLayout: (topInRoot: Float, bottomInRoot: Float) -> Unit,
    onSingleTap: () -> Unit,
    onDoubleTapSentence: (Int) -> Unit,
    onLongPressAt: (charOffset: Int, sentenceRanges: List<IntRange>) -> Unit
) {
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
    val fontFamily = if (serif) FontFamily.Serif else FontFamily.Default
    val lineHeight = (fontSizeSansScale * lineSpacing).sp
    val size = fontSizeSansScale.sp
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
    var textBoundsInRoot by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val latestSingleTap by rememberUpdatedState(onSingleTap)
    val latestDoubleTap by rememberUpdatedState(onDoubleTapSentence)
    val latestActiveSentenceLayout by rememberUpdatedState(onActiveSentenceLayout)
    val latestLongPress by rememberUpdatedState(onLongPressAt)
    val hapticView = LocalView.current
    val sentenceRanges = remember(paragraphSentences) { paragraphSentences.map { it.second } }

    // One sentence per line. The paragraph keeps its original text everywhere else (TTS ranges,
    // selection, share quotes, progress), and this view holds the display string plus the offset
    // mapping between the two.
    val lines = remember(text, paragraphSentences) {
        SentenceLineLayout.of(text, paragraphSentences.map { it.second })
    }
    // Display-space range of the sentence being spoken, so the highlight always starts at the
    // left margin of its own line instead of wherever the sentence happened to begin inline.
    val activeRange = remember(lines, paragraphSentences, activeSentenceIndex) {
        paragraphSentences.firstOrNull { it.first == activeSentenceIndex }
            ?.let { lines.displayRange(it.second.first, it.second.last + 1) }
    }
    val selectionDisplayRange = remember(lines, selectionRange) {
        selectionRange?.let { lines.displayRange(it.first, it.last + 1) }
    }

    // Publish this paragraph into the shared geometry index. Selection handle drags read that
    // index to turn a finger position into a character offset; it is a plain (non-observable)
    // map so updating it never triggers recomposition.
    fun publishGeometry() {
        val layout = textLayout ?: return
        val bounds = textBoundsInRoot ?: return
        if (layout.lineCount <= 0) return
        geometry.put(
            ParagraphGeometry.Entry(
                index = index,
                lines = lines,
                left = bounds.left,
                top = bounds.top,
                width = bounds.width,
                height = bounds.height,
                layout = layout
            )
        )
    }

    DisposableEffect(index) {
        onDispose { geometry.remove(index) }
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
        // The restored-position reveal still needs one concrete measurement. Everything else reads
        // the live coordinates above, so it cannot act on a stale copy.
        activeSentenceGeometry.measure(activeSentenceIndex)?.let { measured ->
            latestActiveSentenceLayout(measured.top, measured.bottom)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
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
                // always used at the default size.
                .padding(vertical = (fontSizeSansScale * 0.26f).dp)
                .pointerInput(speakFrom) {
                    // Stable pointer input avoids restarting every visible paragraph's gesture
                    // detector when unrelated reader state changes during a fling.
                    detectTapGestures(
                        onTap = {
                            hapticView.performHaptic(HapticStyle.Light)
                            latestSingleTap()
                        },
                        onDoubleTap = { position ->
                            hapticView.performHaptic(HapticStyle.Light)
                            // The tap lands on the display text; sentence ranges are addressed in
                            // the original paragraph, so translate before matching.
                            val characterOffset = lines.originalOffset(
                                textLayout?.getOffsetForPosition(position) ?: 0
                            )
                            val tappedSentence = paragraphSentences.firstOrNull { (_, range) ->
                                characterOffset in range
                            }?.first ?: paragraphSentences.lastOrNull { (_, range) ->
                                range.first <= characterOffset
                            }?.first ?: speakFrom
                            latestDoubleTap(tappedSentence)
                        },
                        onLongPress = { position ->
                            // Long-press starts a free-form selection at the touched character.
                            // The gesture detector reports the position inside this paragraph, and
                            // the paragraph already knows its own sentence ranges, so the caller
                            // can seed a sensible highlight without any text-snapping later on.
                            hapticView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            val characterOffset = lines.originalOffset(
                                textLayout?.getOffsetForPosition(position) ?: 0
                            )
                            latestLongPress(characterOffset, sentenceRanges)
                        }
                    )
                }
        ) {
            // TTS highlight first, then the selection overlay on top of it. Both are addressed in
            // the display string, which is the text Compose actually lays out.
            val displayText = remember(lines, activeRange, selectionDisplayRange, highlightColor, ink) {
                buildParagraphText(
                    paragraph = lines.text,
                    activeRange = activeRange,
                    selection = selectionDisplayRange,
                    ink = ink,
                    highlightColor = highlightColor
                )
            }
            Text(
                displayText,
                color = ink,
                fontSize = size,
                lineHeight = lineHeight,
                fontFamily = fontFamily,
                fontWeight = FontWeight((400 + fontWeight.coerceIn(0f, 1f) * 300).toInt()),
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                onTextLayout = {
                    textLayout = it
                    publishGeometry()
                    publishActiveSentenceLayout(it, textCoordinates, itemCoordinates)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        val bounds = coordinates.boundsInRoot()
                        textCoordinates = coordinates
                        textBoundsInRoot = bounds
                        publishGeometry()
                        publishActiveSentenceLayout(textLayout, coordinates, itemCoordinates)
                    }
            )
        }
    }
}

/** Longest an illustration may be drawn inside the reading flow, so a tall plate cannot fill the page. */
private val InlineImageMaxHeight = 460.dp

/**
 * One illustration in the reading flow.
 *
 * The bitmap is decoded off the main thread at the width it will actually be drawn at, and the
 * space is reserved before it arrives so the page does not jump under the reader's eye while an
 * image loads. Tapping opens the full-screen viewer; the tap is consumed here so it never also
 * toggles the reader chrome.
 */
@Composable
private fun InlineBookImage(image: BookImage, ink: Color, onOpen: (BookImage) -> Unit) {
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
    val ratio = image.aspectRatio.let { if (it.isFinite() && it > 0.05f) it else 1.5f }
    // A faint wash keeps white artwork visible on the black page without a hard border.
    val wash = if (ink.luminance() > 0.5f) Color(0x12000000) else Color(0x16FFFFFF)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        val height = (maxWidth / ratio).coerceAtMost(InlineImageMaxHeight)
        val width = if (height >= InlineImageMaxHeight) height * ratio else maxWidth
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = image.alt.ifBlank { "Illustration" },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .width(width)
                    .height(height)
                    .clip(RoundedCornerShape(10.dp))
                    .background(wash)
                    .pointerInput(image.path) {
                        detectTapGestures(onTap = { onOpen(image) })
                    }
            )
        } else {
            Box(
                Modifier
                    .width(width)
                    .height(height)
                    .clip(RoundedCornerShape(10.dp))
                    .background(wash)
            )
        }
    }
}

/** Zoom limits of the fullscreen viewer. */
internal const val ViewerMinZoom = 1f
internal const val ViewerMaxZoom = 5f
internal const val ViewerDoubleTapZoom = 2.5f

/** Above this scale the image is being panned, and swipe-to-dismiss is completely off. */
internal const val ViewerDismissMaxZoom = 1.01f

/** A vertical drag past this distance, or a quick flick, dismisses the viewer at 1x. */
private const val ViewerSwipeDismissPx = 140f

/** Two taps inside this window and distance are a double tap, not two single taps. */
private const val DoubleTapWindowMillis = 300L
private const val DoubleTapSlopPx = 48f

/** Panning fling: below this speed the finger was a nudge, not a throw. */
internal const val FlingMinVelocityPxPerSec = 90f

/** Exponential decay rate for a thrown image. Higher stops sooner. */
internal const val FlingFriction = 4.5f

/** Only a 1x viewer can be dismissed by a vertical drag. */
internal fun viewerAllowsDismiss(scale: Float): Boolean = scale <= ViewerDismissMaxZoom

/**
 * One-finger drag ownership. Above 1x the finger pans the artwork 1:1 in every direction; at 1x
 * it belongs to swipe-to-dismiss and must not move the image. Splitting these two owners is what
 * stops a vertical drag from fighting the dismiss gesture once the picture is zoomed.
 */
internal fun viewerPanDelta(scale: Float, drag: Offset): Offset =
    if (scale > ViewerMinZoom) drag else Offset.Zero

/** Applies a drag with a single owner, then clamps the image to the viewport edges. */
internal fun viewerDragOffset(
    current: Offset,
    scale: Float,
    drag: Offset,
    fitted: Size,
    viewport: Size
): Offset = clampViewerOffset(current + viewerPanDelta(scale, drag), scale, fitted, viewport)

/** Size of an image drawn with ContentScale.Fit inside a viewport, before any zoom. */
internal fun fittedImageSize(
    imageWidth: Int,
    imageHeight: Int,
    containerWidth: Float,
    containerHeight: Float
): Size {
    if (imageWidth <= 0 || imageHeight <= 0 || containerWidth <= 0f || containerHeight <= 0f) {
        return Size.Zero
    }
    val factor = minOf(containerWidth / imageWidth, containerHeight / imageHeight)
    return Size(imageWidth * factor, imageHeight * factor)
}

/**
 * Offset that keeps the image point under [focal] fixed while the scale changes.
 *
 * Both the pinch centroid and a double-tap point go through this one formula:
 * `offset' = (offset - focalRelativeToCenter) * (newScale / oldScale) + focalRelativeToCenter`.
 * The offset is measured from the viewport centre, which is how graphicsLayer places the image.
 * A tap or pinch near a corner therefore stays on that corner instead of drifting to the middle.
 */
internal fun focalZoomOffset(
    currentOffset: Offset,
    currentScale: Float,
    targetScale: Float,
    focal: Offset,
    center: Offset
): Offset {
    val ratio = targetScale / currentScale.coerceAtLeast(0.01f)
    val pivot = focal - center
    return Offset(
        pivot.x - (pivot.x - currentOffset.x) * ratio,
        pivot.y - (pivot.y - currentOffset.y) * ratio
    )
}

/** Zooms around [centroid], returning the clamped scale and its focal-point offset. */
internal fun zoomAboutPoint(
    currentScale: Float,
    currentOffset: Offset,
    zoom: Float,
    centroid: Offset,
    center: Offset,
    targetScale: Float = currentScale * zoom
): Pair<Float, Offset> {
    val next = targetScale.coerceIn(ViewerMinZoom, ViewerMaxZoom)
    return next to focalZoomOffset(currentOffset, currentScale, next, centroid, center)
}

/**
 * Scale implied by an absolute pinch span. Using the state captured when the second finger landed
 * avoids accumulated per-frame error and, more importantly, leaves no value to reset on release.
 */
internal fun pinchScale(startScale: Float, startSpan: Float, currentSpan: Float): Float =
    (startScale * (currentSpan / startSpan.coerceAtLeast(0.01f))).coerceIn(ViewerMinZoom, ViewerMaxZoom)

/** Double tap toggles between 1x and the 2.5x detail view, centred on the tap. */
internal fun doubleTapZoomTarget(currentScale: Float): Float =
    if (currentScale > ViewerMinZoom + 0.05f) ViewerMinZoom else ViewerDoubleTapZoom

/**
 * Lifting the fingers never changes the zoom level. This is deliberately a pure identity so the
 * rule is testable and there is no hidden reset path in the gesture code.
 */
internal fun retainedZoom(scaleAtRelease: Float): Float = scaleAtRelease

/** Fling starts only when the image is zoomed and the finger was moving with intent. */
internal fun shouldStartFling(scale: Float, velocity: Offset): Boolean =
    scale > ViewerMinZoom + 0.01f && velocity.getDistance() >= FlingMinVelocityPxPerSec

/**
 * One frame of exponential-decay fling. Velocity falls by `exp(-friction * dt)` and the distance
 * travelled is the integral of that curve, so a fast flick glides to a stop instead of snapping.
 * Returned as (nextPosition, nextVelocity) so the frame loop can clamp and stop at an edge.
 */
internal fun flingStep(
    position: Offset,
    velocity: Offset,
    dtSeconds: Float,
    friction: Float = FlingFriction
): Pair<Offset, Offset> {
    if (dtSeconds <= 0f || friction <= 0f) return position to velocity
    val decay = exp(-friction * dtSeconds)
    val delta = velocity * ((1f - decay) / friction)
    return (position + delta) to (velocity * decay)
}

/**
 * A short position history used to estimate finger velocity without Android's MotionEvent-based
 * VelocityTracker, which is unavailable in JVM tests. Samples older than the window are dropped.
 */
internal class PanVelocityTracker(
    private val windowMillis: Long = 100L,
    private val maxSamples: Int = 8
) {
    private val times = ArrayDeque<Long>()
    private val points = ArrayDeque<Offset>()

    fun reset(position: Offset, timeMillis: Long) {
        times.clear()
        points.clear()
        add(position, timeMillis)
    }

    fun add(position: Offset, timeMillis: Long) {
        times.addLast(timeMillis)
        points.addLast(position)
        while (times.size > maxSamples || (times.size > 2 && timeMillis - times.first() > windowMillis)) {
            times.removeFirst()
            points.removeFirst()
        }
    }

    /** Pixels per second across the retained window, or zero when there is no usable movement. */
    fun velocity(): Offset {
        if (times.size < 2) return Offset.Zero
        val dt = (times.last() - times.first()).coerceAtLeast(1L)
        return (points.last() - points.first()) * (1_000f / dt)
    }
}

/**
 * Keeps a zoomed image inside the viewport.
 *
 * At 1x the fitted image is no larger than the viewport, so every bound is zero and the image is
 * centred. Above 1x the allowed translation grows by half the overflow on each side, which is
 * exactly the range in which a panned edge can still touch the viewport edge but never cross it.
 */
internal fun clampViewerOffset(
    offset: Offset,
    scale: Float,
    fitted: Size,
    viewport: Size
): Offset {
    if (fitted.width <= 0f || fitted.height <= 0f || viewport.width <= 0f || viewport.height <= 0f) {
        return Offset.Zero
    }
    val maxX = maxOf(0f, (fitted.width * scale - viewport.width) / 2f)
    val maxY = maxOf(0f, (fitted.height * scale - viewport.height) / 2f)
    // Explicit zeroes avoid returning negative zero, which is a different bit pattern in an
    // Offset value class even though it prints the same.
    val x = if (maxX <= 0f) 0f else offset.x.coerceIn(-maxX, maxX)
    val y = if (maxY <= 0f) 0f else offset.y.coerceIn(-maxY, maxY)
    return Offset(x, y)
}

/** Whether a 1x vertical drag is a dismissal rather than a small accidental move. */
internal fun shouldDismissBySwipe(dragY: Float): Boolean = abs(dragY) >= ViewerSwipeDismissPx

/** Fade the artwork down as it is dragged away, without ever making it fully invisible mid-drag. */
internal fun swipeDismissAlpha(dragY: Float, viewportHeight: Float): Float {
    if (viewportHeight <= 0f) return 1f
    return (1f - abs(dragY) / (viewportHeight * 0.75f)).coerceIn(0.25f, 1f)
}

/**
 * Fullscreen illustration viewer with photo-viewer gestures.
 *
 * One `pointerInput(Unit)` detector owns tap, double tap, pan, pinch and swipe-to-dismiss. No
 * second tap detector can fire after a pinch and reset the zoom. Above 1x a single finger pans
 * 1:1 in every direction; above 1.01f dismiss is off entirely. Pinch uses an absolute baseline,
 * so the scale at finger lift is exactly the scale the fingers left behind. Active gestures write
 * the live render states directly on the pointer thread, which keeps them smooth at 120Hz and
 * removes the animation race that caused snap-back. Springs are used only for double tap, reset
 * and dismissal, and always start from those live values. The bitmap itself is owned by
 * [InlineImageLoader]'s bounded cache; this dialog only holds a Compose wrapper and cancels its
 * jobs when it leaves composition.
 */
@Composable
private fun ImageViewerDialog(image: BookImage, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val viewContext = LocalContext.current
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
    val scope = rememberCoroutineScope()
    // Animatable values are only used for spring transitions. The live states below are what the
    // screen actually renders, so a pinch or drag writes straight to them on the pointer thread.
    val dismissAnim = remember(image.path) { Animatable(0f) }
    val alphaAnim = remember(image.path) { Animatable(1f) }
    var liveScale by remember(image.path) { mutableFloatStateOf(ViewerMinZoom) }
    var livePan by remember(image.path) { mutableStateOf(Offset.Zero) }
    var liveDismissY by remember(image.path) { mutableFloatStateOf(0f) }
    var liveAlpha by remember(image.path) { mutableFloatStateOf(1f) }
    var viewport by remember(image.path) { mutableStateOf(Size.Zero) }
    var dismissing by remember(image.path) { mutableStateOf(false) }
    var gestureJob by remember(image.path) { mutableStateOf<Job?>(null) }
    val jobs = remember(image.path) { java.util.concurrent.ConcurrentLinkedQueue<Job>() }
    val current = bitmap
    val fitted = fittedImageSize(
        current?.width ?: 0,
        current?.height ?: 0,
        viewport.width,
        viewport.height
    )
    val liveViewport = rememberUpdatedState(viewport)
    val liveFitted = rememberUpdatedState(fitted)
    val liveOnDismiss = rememberUpdatedState(onDismiss)

    fun launchViewer(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit): Job {
        val job = scope.launch(block = block)
        jobs += job
        job.invokeOnCompletion { jobs.remove(job) }
        return job
    }

    /**
     * Springs scale and offset together along a focal-preserving path. One progress value drives
     * both, so every intermediate frame keeps the focal pixel under the finger and the offset
     * stays inside the image bounds. It starts from the live values the fingers left behind, so
     * nothing can jump back to a stale Animatable value after a pinch.
     */
    fun animateViewerTo(target: Float, focal: Offset): Job {
        val vp = liveViewport.value
        val center = Offset(vp.width / 2f, vp.height / 2f)
        val fromScale = liveScale
        val fromPan = livePan
        val nextScale = target.coerceIn(ViewerMinZoom, ViewerMaxZoom)
        val fittedSize = liveFitted.value
        return launchViewer {
            val progress = Animatable(0f)
            progress.animateTo(
                1f,
                spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)
            ) {
                val fraction = progress.value
                val scaleNow = fromScale + (nextScale - fromScale) * fraction
                liveScale = scaleNow
                livePan = clampViewerOffset(
                    focalZoomOffset(fromPan, fromScale, scaleNow, focal, center),
                    scaleNow,
                    fittedSize,
                    vp
                )
            }
        }
    }

    /** Springs to a zoom target, keeping the point under [at] (the tap, or the centre) anchored. */
    fun animateZoom(target: Float, at: Offset? = null) {
        gestureJob?.cancel()
        val vp = liveViewport.value
        gestureJob = animateViewerTo(target, at ?: Offset(vp.width / 2f, vp.height / 2f))
    }

    /** Springs the swipe offset back after a drag that did not dismiss. */
    fun restoreDismissDrag() {
        val fromDrag = liveDismissY
        val fromAlpha = liveAlpha
        launchViewer {
            dismissAnim.snapTo(fromDrag)
            alphaAnim.snapTo(fromAlpha)
            launch {
                dismissAnim.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)) {
                    liveDismissY = dismissAnim.value
                }
            }
            launch {
                alphaAnim.animateTo(1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)) {
                    liveAlpha = alphaAnim.value
                }
            }
        }
    }

    fun closeViewer(afterSwipe: Boolean = false) {
        if (dismissing) return
        dismissing = true
        gestureJob?.cancel()
        val fromAlpha = liveAlpha
        if (!afterSwipe) {
            // Closing from a zoomed state retracts along the same focal-preserving path, so the
            // artwork never slides out of its own bounds while it shrinks back to fit.
            val vp = liveViewport.value
            animateViewerTo(ViewerMinZoom, Offset(vp.width / 2f, vp.height / 2f))
        }
        launchViewer {
            alphaAnim.snapTo(fromAlpha)
            launch {
                alphaAnim.animateTo(0f, tween(140)) { liveAlpha = alphaAnim.value }
            }
            liveOnDismiss.value()
        }
    }

    // Cancelling the jobs also stops any in-flight spring. The dialog never keeps a Bitmap of its
    // own: asImageBitmap() wraps the cached instance, so there is nothing to recycle here.
    DisposableEffect(Unit) {
        onDispose {
            jobs.forEach { it.cancel() }
            jobs.clear()
            gestureJob?.cancel()
        }
    }
    BackHandler { closeViewer() }

    Dialog(
        onDismissRequest = { closeViewer() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color(0xFF000000))) {
            if (current != null) {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = image.alt.ifBlank { "Illustration" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .onSizeChanged { size ->
                            viewport = Size(size.width.toFloat(), size.height.toFloat())
                        }
                        .graphicsLayer {
                            scaleX = liveScale
                            scaleY = liveScale
                            translationX = livePan.x
                            translationY = livePan.y + liveDismissY
                            alpha = liveAlpha
                        }
                        // ONE detector, keyed on Unit so no scale or offset change can tear it down.
                        // v1.1.2 had a second tap detector that could fire after a pinch and call
                        // animateZoom(1f), which is exactly the reported snap-back. Taps are now
                        // decided in this same state machine, and every active gesture writes the
                        // live render states directly instead of waiting for a coroutine.
                        .pointerInput(Unit) {
                            val touchSlop = android.view.ViewConfiguration
                                .get(viewContext).scaledTouchSlop.toFloat()
                            var tapJob: Job? = null
                            var flingJob: Job? = null
                            var lastTapAt = 0L
                            var lastTapPoint = Offset.Zero
                            val panVelocity = PanVelocityTracker()

                            fun startPanFling(throwVelocity: Offset) {
                                if (!shouldStartFling(liveScale, throwVelocity)) return
                                flingJob?.cancel()
                                val scale = liveScale
                                val fittedSize = liveFitted.value
                                val vp = liveViewport.value
                                var position = livePan
                                flingJob = launchViewer {
                                    var velocity = throwVelocity
                                    var last = withFrameNanos { it }
                                    while (isActive && velocity.getDistance() >= FlingMinVelocityPxPerSec) {
                                        val now = withFrameNanos { it }
                                        val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                                        last = now
                                        val (nextPosition, nextVelocity) = flingStep(position, velocity, dt)
                                        val clamped = clampViewerOffset(nextPosition, scale, fittedSize, vp)
                                        livePan = clamped
                                        if (clamped != nextPosition) break
                                        position = nextPosition
                                        velocity = nextVelocity
                                    }
                                }
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                flingJob?.cancel()
                                val start = down.position
                                panVelocity.reset(start, down.uptimeMillis)
                                var lastCentroid = start
                                var pinchSpan = 0f
                                var pinchStartScale = ViewerMinZoom
                                var pinchStartPan = Offset.Zero
                                var pinching = false
                                var owned = false
                                var panned = false
                                var dismissDragging = false
                                var alive = true

                                while (alive) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) {
                                        alive = false
                                        continue
                                    }

                                    val centroid = if (pressed.size >= 2) {
                                        (pressed[0].position + pressed[1].position) / 2f
                                    } else {
                                        pressed.first().position
                                    }
                                    val span = if (pressed.size >= 2) {
                                        (pressed[0].position - pressed[1].position).getDistance()
                                    } else {
                                        0f
                                    }
                                    if (pressed.size >= 2 || (centroid - start).getDistance() >= touchSlop) {
                                        owned = true
                                    }

                                    when {
                                        pressed.size >= 2 -> {
                                            if (pinchSpan <= 0f) {
                                                // Baseline from the first two-finger frame. All later
                                                // frames are absolute, so no per-frame drift or reset.
                                                pinchSpan = span
                                                pinchStartScale = liveScale
                                                pinchStartPan = livePan
                                            } else {
                                                val vp = liveViewport.value
                                                val center = Offset(vp.width / 2f, vp.height / 2f)
                                                val nextScale = pinchScale(pinchStartScale, pinchSpan, span)
                                                val (_, anchored) = zoomAboutPoint(
                                                    pinchStartScale, pinchStartPan, 1f, centroid, center, nextScale
                                                )
                                                gestureJob?.cancel()
                                                liveScale = nextScale
                                                livePan = clampViewerOffset(anchored, nextScale, liveFitted.value, vp)
                                            }
                                            pinching = true
                                            panned = false
                                            dismissDragging = false
                                            lastCentroid = centroid
                                        }

                                        owned -> {
                                            val point = pressed.first().position
                                            val eventTime = pressed.first().uptimeMillis
                                            // Ignore the first frame after a pinch so the surviving
                                            // finger does not jump from the old two-finger midpoint.
                                            val drag = if (pinching) Offset.Zero else point - lastCentroid
                                            lastCentroid = point
                                            if (pinching) {
                                                pinching = false
                                                pinchSpan = 0f
                                                panVelocity.reset(point, eventTime)
                                            } else if (liveScale > ViewerMinZoom) {
                                                // Zoomed: one finger pans 1:1 in every direction.
                                                dismissDragging = false
                                                panned = true
                                                panVelocity.add(point, eventTime)
                                                val next = viewerDragOffset(
                                                    livePan, liveScale, drag,
                                                    liveFitted.value, liveViewport.value
                                                )
                                                if (next != livePan) {
                                                    gestureJob?.cancel()
                                                    livePan = next
                                                }
                                            } else if (viewerAllowsDismiss(liveScale) && !dismissing) {
                                                dismissDragging = true
                                                val next = liveDismissY + drag.y
                                                gestureJob?.cancel()
                                                liveDismissY = next
                                                liveAlpha = swipeDismissAlpha(next, liveViewport.value.height)
                                            }
                                        }

                                        else -> lastCentroid = centroid
                                    }
                                }

                                // Lifting fingers never changes the zoom level.
                                liveScale = retainedZoom(liveScale)
                                if (dismissDragging) {
                                    if (viewerAllowsDismiss(liveScale) &&
                                        shouldDismissBySwipe(liveDismissY)
                                    ) {
                                        closeViewer(afterSwipe = true)
                                    } else if (liveDismissY != 0f || liveAlpha != 1f) {
                                        restoreDismissDrag()
                                    }
                                }

                                // A thrown image keeps gliding and decays to a stop, clamped to the
                                // image edges. The next touch cancels it in awaitFirstDown above, so
                                // the artwork can always be caught mid-flight.
                                if (panned && !dismissDragging) {
                                    startPanFling(panVelocity.velocity())
                                }

                                if (!owned) {
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastTapAt < DoubleTapWindowMillis &&
                                        (start - lastTapPoint).getDistance() < DoubleTapSlopPx
                                    ) {
                                        tapJob?.cancel()
                                        tapJob = null
                                        lastTapAt = 0L
                                        animateZoom(doubleTapZoomTarget(liveScale), start)
                                    } else {
                                        lastTapAt = now
                                        lastTapPoint = start
                                        tapJob = launchViewer {
                                            delay(DoubleTapWindowMillis)
                                            if (dismissing) return@launchViewer
                                            if (liveScale > ViewerMinZoom + 0.05f) {
                                                animateZoom(ViewerMinZoom)
                                            } else {
                                                closeViewer()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White
                )
            }
            IconButton(
                onClick = { closeViewer() },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close image", tint = Color.White)
            }
        }
    }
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
 * Builds one paragraph's styled text.
 *
 * Two independent layers, applied in order so the later one wins:
 *  1. the TTS highlight for the sentence currently being spoken (unchanged from v0.7.0);
 *  2. the free-form selection highlight, which is an arbitrary character range and may start or
 *     end mid-word, mid-line, or in a different paragraph.
 *
 * The selection colours flip with the paper colour: on the black reading page a translucent
 * purple wash keeps light ink readable, while on the white high-contrast page it uses solid
 * light violet with dark ink so the highlighted words never lose contrast.
 */
private fun buildParagraphText(
    paragraph: String,
    activeRange: IntRange?,
    selection: IntRange?,
    ink: Color,
    highlightColor: Color
) = buildAnnotatedString {
    append(paragraph)

    if (activeRange != null && activeRange.first >= 0 && activeRange.last < paragraph.length) {
        // Always paint the whole active sentence so next/previous sentence movement is clean.
        addStyle(
            SpanStyle(color = Color(0xFF1B1022), background = highlightColor),
            activeRange.first,
            activeRange.last + 1
        )
    }

    if (selection != null) {
        val from = selection.first.coerceIn(0, paragraph.length)
        val to = (selection.last + 1).coerceIn(0, paragraph.length)
        if (to > from) {
            val darkPaper = ink.luminance() < 0.5f
            addStyle(
                SpanStyle(
                    background = if (darkPaper) highlightColor.copy(alpha = 0.45f) else Color(0xFFD9C9FF),
                    color = if (darkPaper) Color(0xFFFFFDFF) else Color(0xFF1B1022)
                ),
                from,
                to
            )
        }
    }
}

// ---- Free-form selection model ---------------------------------------------------

/** A caret position in the book: which paragraph, and which character inside it. */
private data class TextPoint(val para: Int, val offset: Int) : Comparable<TextPoint> {
    override fun compareTo(other: TextPoint): Int =
        if (para != other.para) para.compareTo(other.para) else offset.compareTo(other.offset)
}

/**
 * A free-form text selection.
 *
 * [anchor] is where the gesture started and stays put; [focus] is the end that moves when a
 * handle is dragged. Either may be the earlier one in the book, which is why [start] and [end]
 * exist rather than storing them directly — dragging a handle past the opposite one must keep
 * working instead of collapsing the selection.
 */
private data class TextSelection(val anchor: TextPoint, val focus: TextPoint) {
    fun start(): TextPoint = if (anchor <= focus) anchor else focus
    fun end(): TextPoint = if (anchor <= focus) focus else anchor

    /** The slice of this selection inside [para], or null when the selection misses it. */
    fun rangeFor(para: Int, length: Int): IntRange? {
        val first = start()
        val last = end()
        if (para < first.para || para > last.para) return null
        val from = if (para == first.para) first.offset.coerceIn(0, length) else 0
        val to = if (para == last.para) last.offset.coerceIn(0, length) else length
        if (to <= from) return null
        return from until to
    }
}

/** Extracts the selected passage, joining paragraphs with a newline. */
private fun selectedText(selection: TextSelection, paragraphs: List<String>): String {
    val builder = StringBuilder()
    for (para in selection.start().para..selection.end().para) {
        val text = paragraphs.getOrNull(para) ?: continue
        val range = selection.rangeFor(para, text.length) ?: continue
        if (builder.isNotEmpty()) builder.append('\n')
        builder.append(text.substring(range.first, range.last + 1))
    }
    return builder.toString()
}

/** Root-space position of one end of a selection. */
private data class HandleAnchor(val x: Float, val top: Float, val bottom: Float)

/**
 * Live index of the paragraphs the LazyColumn currently has laid out.
 *
 * Dragging a selection handle means answering "which character is under this finger?" for text
 * that may be several paragraphs away from where the handle started. Compose only lays out
 * visible rows, so this index is rebuilt continuously by each [ParagraphItem] and is read only
 * inside pointer callbacks — never during composition, so it costs nothing per frame.
 */
@androidx.compose.runtime.Stable
private class ParagraphGeometry {
    class Entry(
        val index: Int,
        /** Display text and its mapping back to the original paragraph offsets. */
        val lines: SentenceLineLayout,
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        val layout: TextLayoutResult
    )

    private val entries = HashMap<Int, Entry>()

    fun put(entry: Entry) { entries[entry.index] = entry }

    fun remove(index: Int) { entries.remove(index) }

    /**
     * Maps a root-space point to the nearest character. When the finger is between two rows, or
     * has left the laid-out text entirely, the closest visible paragraph is used so the handle
     * keeps following the drag instead of freezing.
     */
    fun textPointAt(root: androidx.compose.ui.geometry.Offset): TextPoint? {
        if (entries.isEmpty()) return null
        // Prefer the paragraph whose vertical band actually contains the finger. Only when the
        // finger is in the gutter between rows (or has left the text) do we fall back to the
        // vertically closest one, so a handle dragged past the last line keeps moving instead of
        // snapping back to whatever row happens to be tallest.
        val containing = entries.values.filter {
            root.y >= it.top - 2f && root.y <= it.top + it.height + 2f
        }
        val entry = containing.minByOrNull { it.height }
            ?: entries.values.minByOrNull { candidate ->
                val clamped = root.y.coerceIn(candidate.top, candidate.top + candidate.height)
                kotlin.math.abs(root.y - clamped)
            }
            ?: return null
        val x = (root.x - entry.left).coerceIn(0f, entry.width)
        val y = (root.y - entry.top).coerceIn(0f, entry.height)
        val offset = entry.layout
            .getOffsetForPosition(androidx.compose.ui.geometry.Offset(x, y))
            .coerceIn(0, entry.lines.length)
        // Report the offset in the original paragraph, which is the coordinate space every other
        // part of the reader (selection, share quote, persistence) uses.
        return TextPoint(entry.index, entry.lines.originalOffset(offset))
    }

    /** Root-space anchor for one end of the selection, at the baseline band of its line. */
    fun anchorFor(point: TextPoint): HandleAnchor? {
        val entry = entries[point.para] ?: return null
        val offset = entry.lines.displayOffset(point.offset).coerceIn(0, entry.lines.length)
        val line = entry.layout.getLineForOffset(offset)
        val x = entry.left + entry.layout.getHorizontalPosition(offset, usePrimaryDirection = true)
        return HandleAnchor(
            x = x.coerceIn(entry.left, entry.left + entry.width),
            top = entry.top + entry.layout.getLineTop(line),
            bottom = entry.top + entry.layout.getLineBottom(line)
        )
    }
}

/**
 * One draggable selection handle.
 *
 * The visible knob is small but the touch target is 56dp, because a handle that is hard to grab
 * is worse than no handle at all. Drag positions are accumulated as deltas from the point where
 * the drag started: the knob moves under the finger while dragging, so reading its live position
 * each frame would feed back into itself and make the handle jitter or run away.
 */
@Composable
private fun SelectionHandle(
    anchorX: Float,
    anchorY: Float,
    isStart: Boolean,
    accent: Color,
    onDragTo: (androidx.compose.ui.geometry.Offset) -> Unit
) {
    val density = LocalDensity.current
    val haptics = rememberHaptics()
    val touchSize = 56.dp
    val touchPx = with(density) { touchSize.toPx() }
    var boxOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var dragOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var dragTotal by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val topLeft = androidx.compose.ui.geometry.Offset(
        anchorX - touchPx / 2f,
        anchorY - touchPx / 4f
    )

    Box(
        modifier = Modifier
            .offset { androidx.compose.ui.unit.IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
            .size(touchSize)
            .onGloballyPositioned {
                boxOrigin = it.boundsInRoot().topLeft
            }
            .pointerInput(isStart, accent) {
                detectDragGestures(
                    onDragStart = { local ->
                        dragOrigin = boxOrigin + local
                        dragTotal = androidx.compose.ui.geometry.Offset.Zero
                        haptics(HapticStyle.Handle)
                    },
                    onDrag = { change, delta ->
                        change.consume()
                        dragTotal += delta
                        onDragTo(dragOrigin + dragTotal)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(26.dp)
                .background(accent, CircleShape)
                .border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape)
        )
    }
}

// ---- Top header -----------------------------------------------------------------
@Composable
private fun TopBar(
    book: Book,
    settings: ReaderSettings,
    chapterCount: Int,
    chapterTitle: String,
    progressPct: Int,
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
    val fg = if (settings.highContrast) Color(0xFF17171A) else Color(0xFFF3EDF7)
    val sub = if (settings.highContrast) Color(0xFF4A4A55) else Color(0xFFB8AEBF)
    val accent = MaterialTheme.colorScheme.primary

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
                Icon(Icons.Filled.ArrowBack, "Back to library", tint = fg)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
            ) {
                Text(
                    text = book.title,
                    modifier = Modifier.fillMaxWidth(),
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$progressPct%", color = accent, style = MaterialTheme.typography.bodySmall)
                    Text("  ·  ", color = sub)
                    Text(
                        text = if (chapterCount > 1) chapterTitle else "One sitting",
                        color = accent,
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = TextDecoration.Underline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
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
            text = if (hasSelection) {
                "$selectedWordCount word${if (selectedWordCount == 1) "" else "s"}"
            } else {
                "Drag the handles"
            },
            color = accent,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
    val sheetBg = Color(0xFF0E0C12)
    val sheetText = Color(0xFFF3EDF7)
    val sheetSubText = Color(0xFFD8CCDE)
    val fieldBg = Color(0xFF1A1422)
    val hapticView = LocalView.current

    // Changes stay local until OK is pressed, so dismissing the dialog never applies a partial
    // edit. Reset restores the app's canonical defaults and leaves them ready for confirmation.
    var pendingSettings by remember(settings) { mutableStateOf(settings) }
    var pendingTts by remember(tts) { mutableStateOf(tts) }
    var textSizeTick by remember { mutableStateOf((pendingSettings.textSizeSp * 4f).toInt()) }
    var fontWeightTick by remember { mutableStateOf((pendingSettings.fontWeight * 4f).toInt()) }
    var spacingTick by remember { mutableStateOf((pendingSettings.lineSpacing * 4f).toInt()) }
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
            shape = RoundedCornerShape(28.dp),
            color = sheetBg.copy(alpha = 0.98f),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 30.dp)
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

                                SettingSwitchRow(
                                    label = "Serif font",
                                    checked = pendingSettings.serif,
                                    onCheckedChange = { pendingSettings = pendingSettings.copy(serif = it) }
                                )
                                SettingSwitchRow(
                                    label = "Center paragraphs",
                                    checked = pendingSettings.centered,
                                    onCheckedChange = { pendingSettings = pendingSettings.copy(centered = it) }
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
                                            colors = TextFieldDefaults.textFieldColors(
                                                containerColor = fieldBg,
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
                                            modifier = Modifier.menuAnchor().fillMaxWidth()
                                        )
                                        ExposedDropdownMenu(
                                            expanded = expanded,
                                            onDismissRequest = { expanded = false }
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
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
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
                .padding(end = 16.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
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
    AlertDialog(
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
                                start = (4 + depths.getOrElse(i) { 0 }.coerceIn(0, 6) * 18).dp,
                                end = 4.dp
                            ),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Titles only. A sequential index cannot be trusted when the source TOC
                        // contains front matter, so the row shows the authored name and nothing
                        // else. Wrapped lines stay inside this one text column.
                        Text(
                            ChapterTitles.menuTitle(label, i),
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

