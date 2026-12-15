package id.gerry.gbook.ui.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.BitmapFactory
import android.os.IBinder
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.gerry.gbook.Book
import id.gerry.gbook.BookCategory
import id.gerry.gbook.BookImage
import id.gerry.gbook.GBookStore
import id.gerry.gbook.readingWeights
import id.gerry.gbook.semantics
import id.gerry.gbook.splitParagraphs
import id.gerry.gbook.IllustrationPalette
import id.gerry.gbook.InlineImageLoader
import id.gerry.gbook.ReadingWeights
import id.gerry.gbook.readingProgress
import id.gerry.gbook.ui.HapticStyle
import id.gerry.gbook.ui.rememberHapticAction
import id.gerry.gbook.ui.rememberHaptics
import id.gerry.gbook.ui.performHaptic
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.reader.model.ReaderSettings
import id.gerry.gbook.ui.reader.model.TtsSettings
import id.gerry.gbook.ui.share.QuoteShareDialog
import id.gerry.gbook.ui.theme.GBookColors
import id.gerry.gbook.ui.theme.GBookDialog
import id.gerry.gbook.ui.theme.GBookDialogShape
import id.gerry.gbook.ui.theme.GBookMotion
import id.gerry.gbook.ui.theme.rememberReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Palette for the three reading papers: AMOLED dark, ink-on-paper light, and warm sepia. */
private data class ReaderPalette(
    val paper: Color,
    val ink: Color,
    val captionInk: Color,
    val accent: Color,
    val highlightBg: Color,
    val chromeBg: Color,
    val lightPaper: Boolean
)

private fun readerPalette(highContrast: Boolean, sepia: Boolean): ReaderPalette = when {
    highContrast -> ReaderPalette(
        paper = Color(0xFFFFFFFF),
        ink = Color(0xFF17171A),
        captionInk = Color(IllustrationPalette.captionInkArgb(true).toInt()),
        accent = GBookColors.ReaderQuoteAccentContrast,
        highlightBg = Color(0xFFE4D9FF),
        chromeBg = Color(0xFFF0EFF2),
        lightPaper = true
    )
    sepia -> ReaderPalette(
        paper = Color(0xFFF4ECD8),
        ink = Color(0xFF3A2E22),
        captionInk = Color(0xFF5C4A36),
        accent = Color(0xFF8A6B45),
        highlightBg = Color(0xFFE6D2A8),
        chromeBg = Color(0xFFEFE4CD),
        lightPaper = true
    )
    else -> ReaderPalette(
        paper = Color(0xFF000000),
        ink = GBookColors.ReaderInk,
        captionInk = Color(IllustrationPalette.captionInkArgb(false).toInt()),
        accent = GBookColors.ReaderQuoteAccent,
        highlightBg = GBookColors.ReaderHighlight,
        chromeBg = GBookColors.SheetSurface,
        lightPaper = false
    )
}

/** Live progress values written from scroll reports; read only by the top bar and Contents. */
@Stable
private class ReaderProgressState(
    initialPercent: Int,
    initialChapter: Int,
    initialParagraph: Int
) {
    var percent by mutableIntStateOf(initialPercent)
    var chapterIndex by mutableIntStateOf(initialChapter)
    var paragraph by mutableIntStateOf(initialParagraph)
}

private data class SavedAnchor(val paragraph: Int, val scrollOffset: Int)

private class TtsFollowState {
    var followedSentence: Int = -1
    var wasSpeaking: Boolean = false
    var job: Job? = null
}

private data class QuoteShareRequest(
    val quote: String,
    val paragraph: Int,
    val paragraphCount: Int
)

/**
 * Reading + listening surface.
 *
 * The reading page is Android's own TextView selection stack hosted in a [ReaderScrollView]:
 * contiguous prose runs are rendered into one selectable Spannable per section, so the OS
 * handles, magnifying glass, word snapping, edge auto-scroll and floating ActionMode toolbar all
 * behave exactly as they do in any native Android text view. Compose owns only the chrome,
 * settings, Contents sheet and dialogs around it.
 */
@Composable
@Suppress("ProduceStateDoesNotAssignValue")
internal fun ReaderScreen(
    sourceBook: Book,
    store: GBookStore,
    onProgressChange: (Book) -> Unit,
    onSystemUi: (overlayVisible: Boolean) -> Unit,
    onExitRequest: (updated: Book) -> Unit
) {
    val book by produceState(initialValue = sourceBook, sourceBook.id) {
        value = withContext(Dispatchers.IO) {
            store.books().firstOrNull { it.id == sourceBook.id } ?: sourceBook
        }
    }
    // Keep the display awake for the complete lifetime of the reading page.
    val readerView = LocalView.current
    DisposableEffect(readerView) {
        val wasKeepingScreenOn = readerView.keepScreenOn
        readerView.keepScreenOn = true
        onDispose { readerView.keepScreenOn = wasKeepingScreenOn }
    }

    var settings by remember { mutableStateOf(store.readerSettings()) }
    var tts by remember { mutableStateOf(store.ttsSettings()) }
    val palette = remember(settings.highContrast, settings.sepia) {
        readerPalette(settings.highContrast, settings.sepia)
    }
    val chromeInsets = rememberChromeSafeInsets()
    val reduceMotion = rememberReduceMotion()

    // ---- source data (parsed on a background thread) -------------------------------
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

    if (paragraphs == null) {
        LoadingPage(
            book = book,
            paper = palette.paper,
            highContrast = palette.lightPaper,
            chromeInsets = chromeInsets,
            fill = ZeroOpeningFill,
            exiting = false
        )
        return
    }
    val bookParagraphs = paragraphs!!
    val semantics = remember(book.id, book.paragraphStyles, book.inlineSpans, book.listMarkers) {
        book.semantics()
    }
    val chapterSpan = remember(book.id, bookParagraphs.size) { ChapterSpan.from(book, bookParagraphs.size) }
    val sentenceIndex = remember(
        book.id, bookParagraphs, book.paragraphStyles, book.inlineSpans, book.listMarkers
    ) {
        buildSentenceIndex(bookParagraphs, semantics.styles)
    }
    val chapterLabels = remember(chapterSpan) { chapterSpan.displayLabels() }

    // ---- reader state ----------------------------------------------------------------
    var chrome by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var viewerImage by remember(book.id) { mutableStateOf<BookImage?>(null) }
    var hasSelection by remember(book.id) { mutableStateOf(false) }
    var quoteRequest by remember(book.id) { mutableStateOf<QuoteShareRequest?>(null) }
    var voices by remember { mutableStateOf<List<android.speech.tts.Voice?>>(emptyList()) }
    var voicesLoading by remember { mutableStateOf(false) }
    var service by remember { mutableStateOf<ReaderPlaybackService?>(null) }
    val playback by ReaderPlaybackService.state.collectAsState()

    val context = LocalContext.current
    val appContext = context.applicationContext
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var controller by remember(book.id) { mutableStateOf<NativeReaderController?>(null) }
    var readerViewport by remember { mutableStateOf(0f to 0f) }
    var topChromeHeightPx by remember(book.id) { mutableStateOf(0f) }
    var bottomChromeHeightPx by remember(book.id) { mutableStateOf(0f) }
    var contentLaidOut by remember(book.id) { mutableStateOf(false) }
    var resumeApplied by remember(book.id) { mutableStateOf(false) }

    // ---- live progress and debounced position persistence ------------------------------
    val initialProgress = remember(book.id, bookParagraphs.size) {
        readingProgress(book, book.currentParagraph, bookParagraphs.size, book.finished)
    }
    val progressState = remember(book.id) {
        ReaderProgressState(
            initialProgress.percent,
            initialProgress.chapterIndex,
            initialProgress.paragraph
        )
    }
    val cachedWeights: ReadingWeights? = remember(book.id, book.charWeights, bookParagraphs.size) {
        book.readingWeights(bookParagraphs.size)
    }
    val anchorFlow = remember(book.id) { MutableSharedFlow<SavedAnchor>(extraBufferCapacity = 1) }

    val followState = remember(book.id) { TtsFollowState() }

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
                focusInsetPx = minOf(
                    20.dp.toPx(),
                    (readerViewport.second - readerViewport.first).coerceAtLeast(0f) * ComfortZoneTopFraction
                ).coerceAtLeast(12.dp.toPx()),
                contentGapPx = 12.dp.toPx()
            )
        }
    }

    val readerStyle = remember(settings, palette, density, chromeInsets) {
        with(density) {
            NativeReaderStyle(
                textSizePx = settings.textSizeSp * density.density,
                lineSpacingMult = settings.lineSpacing,
                serif = settings.serif,
                fontWeight = (400 + settings.fontWeight.coerceIn(0f, 1f) * 300f).roundToInt(),
                centered = settings.centered,
                ink = palette.ink.toArgb(),
                captionInk = palette.captionInk.toArgb(),
                accent = palette.accent.toArgb(),
                highlightBg = palette.highlightBg.toArgb(),
                paper = palette.paper.toArgb(),
                sideMarginPx = settings.sideMarginDp.dp.roundToPx(),
                insetLeftPx = chromeInsets.start.roundToPx(),
                insetRightPx = chromeInsets.end.roundToPx(),
                sectionGapPx = 8.dp.roundToPx(),
                blockquoteIndentPx = QuoteBar.INDENT_DP.dp.roundToPx(),
                blockquoteBarWidthPx = QuoteBar.widthPx(density.density),
                density = density.density
            )
        }
    }

    // Section text and spans are built off the main thread. A normal chapter is one section; a
    // 12-book single XHTML is split at book/TOC boundaries and inline images.
    val contentState by produceState<ReaderContentBundle?>(
        initialValue = null,
        book.id,
        bookParagraphs,
        semantics,
        book.images,
        chapterSpan,
        readerStyle
    ) {
        value = withContext(Dispatchers.Default) {
            val tocStarts = (0 until chapterSpan.count).map { chapterSpan.start(it) }
            val sections = buildReaderSections(
                paragraphs = bookParagraphs,
                styles = semantics.styles,
                images = book.images,
                tocStarts = tocStarts,
                semantics = semantics
            )
            val contents = buildSectionContents(bookParagraphs, semantics, sections)
            val offsetMap = buildParagraphOffsetMap(bookParagraphs.size, contents)
            val blocks = buildReaderBlocks(bookParagraphs.size, book.images, sections)
            val spannables = contents.map { buildSectionSpannable(it, readerStyle) }
            ReaderContentBundle(contents, offsetMap, blocks, spannables, readerStyle)
        }
    }

    // ---- TTS playback service ---------------------------------------------------------
    DisposableEffect(book.id) {
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val playbackService = (binder as? ReaderPlaybackService.LocalBinder)?.service()
                service = playbackService
                playbackService?.loadBook(book.id, book.currentSentence)
                playbackService?.applyTts(tts.voiceName, tts.rate, tts.pitch)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
            }
        }
        val intent = ReaderPlaybackService.intent(appContext, ReaderPlaybackService.ACTION_LOAD, book.id)
        appContext.startService(intent)
        appContext.bindService(
            Intent(appContext, ReaderPlaybackService::class.java),
            connection,
            Context.BIND_AUTO_CREATE
        )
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

    // ---- speech primitives ------------------------------------------------------------
    fun startSentence(global: Int) {
        service?.speakSentence(global)
            ?: appContext.startService(
                ReaderPlaybackService.intent(
                    appContext,
                    ReaderPlaybackService.ACTION_PLAY_SENTENCE,
                    book.id,
                    global
                )
            )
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
        val visibleParagraph = controller?.currentReadingPosition()?.paragraph ?: 0
        val base = playback.activeSentence.takeIf { it >= 0 }
            ?: sentenceIndex.firstSentenceOf(visibleParagraph).takeIf { it >= 0 }
            ?: 0
        val target = (base + delta).coerceIn(0, (sentenceIndex.size - 1).coerceAtLeast(0))
        startSentence(target)
    }

    /** Quote work pauses speech so the highlight never moves under a selection. */
    fun stopSpeechForQuote() {
        if (!playback.speaking) return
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

    fun shareSelection(selection: SectionSelection) {
        val bundle = contentState ?: return
        val content = bundle.contents.getOrNull(selection.sectionIndex) ?: return
        val quote = selectedQuoteText(content, selection)
        if (quote.isBlank()) return
        stopSpeechForQuote()
        store.saveQuote(book.id, quote)
        val paragraph = paragraphIndexAt(content, selection.start)
        quoteRequest = QuoteShareRequest(quote, paragraph, bookParagraphs.size)
        haptics(HapticStyle.Medium)
    }

    fun copySelection(selection: SectionSelection) {
        val bundle = contentState ?: return
        val content = bundle.contents.getOrNull(selection.sectionIndex) ?: return
        val quote = selectedQuoteText(content, selection)
        if (quote.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val copied = runCatching {
            clipboard?.setPrimaryClip(ClipData.newPlainText("G-Book quote", quote))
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
        if (p < 0) return
        controller?.dismissSelection()
        val bundle = contentState
        if (bundle != null) {
            controller?.scrollToTarget(resolveParagraphTarget(bundle.offsetMap, p), smooth = false)
        }
        val chapterSentence = sentenceIndex.firstSentenceAtOrAfter(p)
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
                currentSentence = chapterSentence.takeIf { it >= 0 } ?: latestBook.currentSentence,
                paragraphScrollOffset = 0,
                paragraphCount = bookParagraphs.size,
                finished = false,
                lastReadAt = System.currentTimeMillis(),
                currentChapterId = chapterSpan.navigationId(i).takeIf { it.isNotBlank() }
            )
        )
    }

    fun exitToLibrary() {
        controller?.dismissSelection()
        followState.job?.cancel()
        service?.pause()
        val saved = controller?.captureSavedPosition()
        val paragraph = (saved?.first ?: progressState.paragraph)
            .coerceIn(0, bookParagraphs.lastIndex.coerceAtLeast(0))
        val offset = saved?.second?.coerceAtLeast(0) ?: 0
        val sentence = playback.activeSentence.takeIf {
            playback.bookId == book.id && it >= 0
        }
            ?: sentenceIndex.firstSentenceOf(paragraph).takeIf { it >= 0 }
            ?: book.currentSentence
        val latestBook = store.books().firstOrNull { it.id == book.id } ?: book
        val finished = latestBook.finished || paragraph >= bookParagraphs.lastIndex
        onExitRequest(
            latestBook.copy(
                currentParagraph = paragraph,
                currentSentence = sentence,
                paragraphScrollOffset = offset,
                paragraphCount = bookParagraphs.size,
                finished = finished,
                category = if (finished) BookCategory.Finished else latestBook.category,
                lastReadAt = System.currentTimeMillis()
            )
        )
    }

    LaunchedEffect(book.id, bookParagraphs.size) {
        anchorFlow.collectLatest { anchor ->
            delay(250)
            val paragraph = anchor.paragraph
                .coerceIn(0, bookParagraphs.lastIndex.coerceAtLeast(0))
            val sentence = playback.activeSentence.takeIf {
                playback.bookId == book.id && it >= 0
            }
                ?: sentenceIndex.firstSentenceOf(paragraph).takeIf { it >= 0 }
                ?: book.currentSentence
            val latestBook = store.books().firstOrNull { it.id == book.id } ?: book
            if (
                paragraph != latestBook.currentParagraph ||
                anchor.scrollOffset != latestBook.paragraphScrollOffset ||
                sentence != latestBook.currentSentence
            ) {
                val liveChapterId = chapterSpan
                    .navigationId(chapterSpan.at(paragraph))
                    .takeIf { it.isNotBlank() }
                onProgressChange(
                    latestBook.copy(
                        currentParagraph = paragraph,
                        currentSentence = sentence,
                        paragraphScrollOffset = anchor.scrollOffset,
                        paragraphCount = bookParagraphs.size,
                        finished = latestBook.finished || paragraph >= bookParagraphs.lastIndex,
                        lastReadAt = System.currentTimeMillis(),
                        currentChapterId = liveChapterId
                    )
                )
            }
        }
    }

    // ---- TTS highlight and auto-follow -------------------------------------------------
    LaunchedEffect(playback.activeSentence, playback.speaking, playback.bookId, contentState, controller) {
        val ctrl = controller
        val bundle = contentState
        if (ctrl == null || bundle == null) return@LaunchedEffect
        if (!playback.speaking || playback.bookId != book.id) {
            followState.wasSpeaking = false
            followState.followedSentence = -1
            followState.job?.cancel()
            ctrl.setTtsHighlight(null)
            return@LaunchedEffect
        }
        val sentence = playback.activeSentence
        if (sentence < 0) return@LaunchedEffect
        val range = sentenceIndex.sentences.getOrNull(sentence)
            ?.let { sentenceRangeInSection(bundle.offsetMap, it) }
        ctrl.setTtsHighlight(range)
        val resumed = !followState.wasSpeaking
        followState.wasSpeaking = true
        if (sentence == followState.followedSentence && !resumed) return@LaunchedEffect
        followState.followedSentence = sentence
        if (range == null) return@LaunchedEffect
        followState.job?.cancel()
        followState.job = scope.launch {
            while (ctrl.isUserHolding()) delay(80)
            ctrl.followTts(range, forceFocus = resumed)
        }
    }

    // ---- back, bridge, settings changes ------------------------------------------------
    BackHandler(onBack = {
        val ctrl = controller
        if (ctrl?.hasActiveSelection() == true) ctrl.dismissSelection() else exitToLibrary()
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
        onDispose {
            if (ReaderBridge.controller === bridgeController) ReaderBridge.controller = null
        }
    }

    // ---- opening hand-off ---------------------------------------------------------------
    var fillStart by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(book.id) { fillStart = true }
    val fillLevel = animateFloatAsState(
        targetValue = if (fillStart) 1f else 0f,
        animationSpec = tween(
            if (reduceMotion) 0 else OpeningFillMillis,
            easing = FastOutSlowInEasing
        ),
        label = "openingFill"
    )
    var fillDone by remember(book.id) { mutableStateOf(false) }
    var loaderMounted by remember(book.id) { mutableStateOf(true) }
    val contentReady = fillDone && contentLaidOut

    LaunchedEffect(book.id) {
        delay(if (reduceMotion) OpeningFillStaticMillis else OpeningFillMillis.toLong())
        fillDone = true
    }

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

    // ---- native reading surface --------------------------------------------------------
    Box(Modifier.fillMaxSize().background(palette.paper)) {
        AndroidView(
            factory = { ctx ->
                val scrollView = ReaderScrollView(ctx)
                val ctrl = NativeReaderController(ctx, scrollView, scope)
                controller = ctrl
                scrollView
            },
            update = { _ ->
                val ctrl = controller ?: return@AndroidView
                ctrl.listener = object : NativeReaderListener {
                    override fun onSingleTap() {
                        if (ctrl.hasActiveSelection()) {
                            ctrl.dismissSelection()
                        } else {
                            chrome = !chrome
                            onSystemUi(chrome)
                        }
                    }

                    override fun onDoubleTap(sectionIndex: Int, charOffset: Int) {
                        val bundle = contentState ?: return
                        val content = bundle.contents.getOrNull(sectionIndex) ?: return
                        val sentence = sentenceAtSectionOffset(content, sentenceIndex, charOffset)
                        if (sentence >= 0) {
                            ctrl.dismissSelection()
                            startSentence(sentence)
                        }
                    }

                    override fun onImageClick(image: BookImage) {
                        viewerImage = image
                    }

                    override fun onSelectionChanged(active: Boolean) {
                        hasSelection = active
                    }

                    override fun onShareSelection(selection: SectionSelection) {
                        shareSelection(selection)
                    }

                    override fun onCopySelection(selection: SectionSelection) {
                        copySelection(selection)
                    }

                    override fun onScrollReport(paragraph: Int, fraction: Float, scrollOffsetPx: Int) {
                        val atEnd = bookParagraphs.size > 1 && paragraph >= bookParagraphs.lastIndex
                        val finished = book.finished ||
                            book.category == BookCategory.Finished || atEnd
                        val totalFraction = if (finished) {
                            1f
                        } else {
                            cachedWeights?.fractionAt(paragraph, fraction)
                                ?: readingProgress(
                                    book = book,
                                    currentParagraph = paragraph,
                                    paragraphCount = bookParagraphs.size,
                                    finished = finished,
                                    scrollFraction = fraction
                                ).fraction
                        }
                        val percent = if (finished || totalFraction >= 0.999f) {
                            100
                        } else {
                            (totalFraction * 100f).toInt().coerceIn(0, 99)
                        }
                        val chapter = chapterSpan.at(paragraph)
                        if (percent != progressState.percent) progressState.percent = percent
                        if (chapter != progressState.chapterIndex) progressState.chapterIndex = chapter
                        progressState.paragraph = paragraph
                        anchorFlow.tryEmit(SavedAnchor(paragraph, scrollOffsetPx))
                    }

                    override fun onContentLaidOut() {
                        contentLaidOut = true
                    }
                }
                ctrl.updateSafeArea(
                    viewportTop = readerViewport.first,
                    viewportBottom = readerViewport.second,
                    focusTop = readerSafeArea.focusTop,
                    contentTopPx = readerSafeArea.contentTopPx,
                    contentBottomPx = readerSafeArea.contentBottomPx,
                    preservePosition = resumeApplied
                )
            },
            onRelease = {
                controller?.dispose()
                controller = null
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = revealAlpha
                    translationY = revealRise
                }
                .onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInRoot()
                    readerViewport = bounds.top to bounds.bottom
                }
        )

        // Chrome fades in place once the reading column has laid out.
        AnimatedVisibility(
            visible = chrome && contentReady,
            enter = if (reduceMotion) EnterTransition.None else GBookMotion.fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else GBookMotion.fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onGloballyPositioned { topChromeHeightPx = it.size.height.toFloat() }
        ) {
            ReaderTopBarHost(
                progressState = progressState,
                book = book,
                lightPaper = palette.lightPaper,
                chromeInsets = chromeInsets,
                chapterLabels = chapterLabels,
                chapterCount = chapterSpan.count,
                chromeBg = palette.chromeBg,
                hasSelection = hasSelection,
                onBack = { exitToLibrary() },
                onOpenChapters = { showChapters = true },
                onExitQuote = { controller?.dismissSelection() },
                onShare = {
                    val selection = controller?.currentSelection()
                    if (selection != null) {
                        shareSelection(selection)
                    } else {
                        val active = playback.activeSentence
                            .takeIf { playback.bookId == book.id && it >= 0 }
                        val range = active
                            ?.let { sentenceIndex.sentences.getOrNull(it) }
                            ?.let { sentence ->
                                contentState?.let { sentenceRangeInSection(it.offsetMap, sentence) }
                            }
                        val selected = range != null && controller?.selectRange(range) == true
                        if (!selected) {
                            Toast.makeText(
                                context,
                                "Long-press any word to select and share a quote.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                onOpenSettings = { showSettings = true }
            )
        }
        AnimatedVisibility(
            visible = chrome && contentReady,
            enter = if (reduceMotion) EnterTransition.None else GBookMotion.fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else GBookMotion.fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onGloballyPositioned { bottomChromeHeightPx = it.size.height.toFloat() }
        ) {
            PlayerBar(
                speaking = playback.speaking,
                enabled = playback.engineReady,
                accent = GBookColors.ReaderAccent,
                chromeInsets = chromeInsets,
                onPrev = { skipSentence(-1) },
                onNext = { skipSentence(+1) },
                onPlayPause = { playPause() }
            )
        }

        if (loaderMounted) {
            LoadingPage(
                book = book,
                paper = palette.paper,
                highContrast = palette.lightPaper,
                chromeInsets = chromeInsets,
                fill = if (reduceMotion) FullOpeningFill else fillLevel,
                exiting = loaderExiting
            )
        }
    }

    // Apply new section text/styles when the off-main build finishes. The first build restores the
    // saved (paragraph, sentence, scrollOffset) anchor; later rebuilds keep the current line.
    LaunchedEffect(contentState, controller) {
        val ctrl = controller ?: return@LaunchedEffect
        val bundle = contentState ?: return@LaunchedEffect
        val target = if (!resumeApplied) {
            resolveResumeTarget(
                map = bundle.offsetMap,
                sentenceIndex = sentenceIndex,
                paragraph = book.currentParagraph,
                sentence = book.currentSentence,
                scrollOffset = book.paragraphScrollOffset
            )
        } else {
            ctrl.captureCurrentTarget()
        }
        resumeApplied = true
        contentLaidOut = false
        ctrl.render(bundle, target)
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            tts = tts,
            voices = voices,
            voicesLoading = voicesLoading,
            engineError = playback.engineError,
            onSettings = { next -> settings = next; store.saveReaderSettings(next) },
            onTts = { next ->
                tts = next
                store.saveTtsSettings(next)
                service?.applyTts(next.voiceName, next.rate, next.pitch)
            },
            onDismiss = { showSettings = false }
        )
    }

    if (showChapters) {
        val currentChapter = progressState.chapterIndex
        ChaptersDialog(
            labels = chapterLabels,
            depths = (0 until chapterSpan.count).map { chapterSpan.depth(it) },
            current = currentChapter,
            onPick = { i -> gotoChapter(i); showChapters = false },
            onDismiss = { showChapters = false }
        )
    }

    viewerImage?.let { image ->
        ImageViewerDialog(image = image, onDismiss = { viewerImage = null })
    }

    quoteRequest?.let { request ->
        QuoteShareDialog(
            context = context,
            book = book,
            quote = request.quote,
            paragraph = request.paragraph,
            paragraphCount = request.paragraphCount,
            onDismiss = { quoteRequest = null }
        )
    }
}

/** Reads only the live progress values, so scroll updates never recompose the reading surface. */
@Composable
private fun ReaderTopBarHost(
    progressState: ReaderProgressState,
    book: Book,
    lightPaper: Boolean,
    chromeInsets: ChromeSafeInsets,
    chapterLabels: List<String>,
    chapterCount: Int,
    chromeBg: Color,
    hasSelection: Boolean,
    onBack: () -> Unit,
    onOpenChapters: () -> Unit,
    onExitQuote: () -> Unit,
    onShare: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val percent = progressState.percent
    val chapterIndex = progressState.chapterIndex
    TopBar(
        book = book,
        lightPaper = lightPaper,
        chapterCount = chapterCount,
        chapterTitle = chapterLabels.getOrElse(chapterIndex) { "" },
        progressPct = percent,
        chromeBg = chromeBg,
        chromeInsets = chromeInsets,
        onBack = onBack,
        onOpenChapters = onOpenChapters,
        quoteMode = hasSelection,
        onExitQuote = onExitQuote,
        onShare = onShare,
        onOpenSettings = onOpenSettings
    )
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
    lightPaper: Boolean,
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
    val fg = if (lightPaper) Color(0xFF17171A) else GBookColors.ReaderInk
    val sub = if (lightPaper) Color(0xFF4A4A55) else Color(0xFFB8AEBF)
    val accent = GBookColors.ReaderAccent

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
    var marginTick by remember { mutableStateOf((pendingSettings.sideMarginDp * 2f).toInt()) }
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

                                SettingSliderLabel("Side margin", "${pendingSettings.sideMarginDp.quarterLabel()} dp")
                                Slider(
                                    value = pendingSettings.sideMarginDp,
                                    onValueChange = {
                                        tickIfChanged((it * 2f).toInt(), marginTick) { next -> marginTick = next }
                                        pendingSettings = pendingSettings.withSideMargin(it)
                                    },
                                    valueRange = 8f..48f,
                                    steps = 19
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
                                    label = "Sepia paper",
                                    checked = pendingSettings.sepia && !pendingSettings.highContrast,
                                    onCheckedChange = { on ->
                                        pendingSettings = if (on) {
                                            pendingSettings.copy(sepia = true, highContrast = false)
                                        } else {
                                            pendingSettings.copy(sepia = false)
                                        }
                                    }
                                )
                                SettingSwitchRow(
                                    label = "High contrast paper",
                                    checked = pendingSettings.highContrast,
                                    onCheckedChange = { on ->
                                        pendingSettings = if (on) {
                                            pendingSettings.copy(highContrast = true, sepia = false)
                                        } else {
                                            pendingSettings.copy(highContrast = false)
                                        }
                                    }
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
                .padding(end = 16.dp)
        )
        Switch(checked = checked, onCheckedChange = hapticToggle)
    }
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
