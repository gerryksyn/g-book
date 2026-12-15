package id.gerry.gbook.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Layout
import android.text.Selection
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.LineBackgroundSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.ActionMode
import android.view.GestureDetector
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.doOnLayout
import id.gerry.gbook.BookImage
import id.gerry.gbook.ImageSampling
import id.gerry.gbook.InlineImageLoader
import id.gerry.gbook.ParagraphStyle
import id.gerry.gbook.InlineEmphasis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * ScrollView that hosts the native reading column.
 *
 * Native selection gives the TextView focus. A ScrollView normally reacts to that by scrolling
 * the focused child into view, which makes the page jump the instant a word is long-pressed.
 * [requestChildFocus] is therefore a no-op and [requestChildRectangleOnScreen] only accepts
 * explicit programmatic scrolls or a real selection drag, so OS edge auto-scroll still works
 * while stray tap/focus jumps never move the page.
 */
internal class ReaderScrollView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : ScrollView(context, attrs) {

    @Volatile
    var allowProgrammaticScroll: Boolean = false

    /** True while a native text selection owns the gesture, enabling OS edge auto-scroll. */
    var selectionActive: () -> Boolean = { false }

    /** Every touch extends the manual-scroll hold so TTS never fights the reader's finger. */
    var onTouchActivity: (() -> Unit)? = null

    var onScrollChangedCallback: (() -> Unit)? = null

    var gestureDetector: GestureDetector? = null

    /**
     * Set when the reader's own double-tap-to-speak fires. The second tap and its remaining
     * events are kept from the TextView so native double-tap word selection does not open the
     * selection toolbar on top of the spoken sentence.
     */
    var swallowTouch: Boolean = false

    override fun requestChildFocus(child: View?, focused: View?) {
        // Deliberately empty: focusing a selectable TextView must never scroll the page.
    }

    override fun requestChildRectangleOnScreen(
        child: View,
        rectangle: Rect,
        immediate: Boolean
    ): Boolean {
        if (!allowProgrammaticScroll && !selectionActive()) return false
        return super.requestChildRectangleOnScreen(child, rectangle, immediate)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
            onTouchActivity?.invoke()
        }
        gestureDetector?.onTouchEvent(ev)
        if (swallowTouch) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                swallowTouch = false
            }
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (t != oldt) onScrollChangedCallback?.invoke()
    }
}

/** Resolved paint properties for the native reading TextViews. */
internal data class NativeReaderStyle(
    val textSizePx: Float,
    val lineSpacingMult: Float,
    val serif: Boolean,
    val fontWeight: Int,
    val centered: Boolean,
    val ink: Int,
    val captionInk: Int,
    val accent: Int,
    val highlightBg: Int,
    val paper: Int,
    val sideMarginPx: Int,
    val insetLeftPx: Int,
    val insetRightPx: Int,
    val sectionGapPx: Int,
    val blockquoteIndentPx: Int,
    val blockquoteBarWidthPx: Float,
    val density: Float
)

/** One built section ready to be attached to a TextView. */
internal data class ReaderContentBundle(
    val contents: List<SectionContent>,
    val offsetMap: ParagraphOffsetMap,
    val blocks: List<ReaderBlock>,
    val spannables: List<SpannableStringBuilder>,
    val style: NativeReaderStyle
)

/** Draws the thin accent rail in the left gutter of a block quote paragraph. */
private class BlockquoteRailSpan(
    private val color: Int,
    private val widthPx: Float,
    private val cornerPx: Float
) : LineBackgroundSpan {
    override fun drawBackground(
        canvas: Canvas,
        paint: Paint,
        left: Int,
        right: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        lineNumber: Int
    ) {
        val previous = paint.color
        paint.color = color
        canvas.drawRoundRect(
            0f,
            top.toFloat(),
            widthPx,
            bottom.toFloat(),
            cornerPx,
            cornerPx,
            paint
        )
        paint.color = previous
    }
}

/**
 * Converts one pure [SectionContent] into the exact Spannable the TextView draws.
 *
 * This runs on [Dispatchers.Default] during chapter opens and style changes, never on the main
 * thread. Only paragraph styles that actually differ from body text allocate spans, so a 35k
 * character prose section stays a handful of span objects plus its inline emphasis.
 */
internal fun buildSectionSpannable(
    content: SectionContent,
    style: NativeReaderStyle
): SpannableStringBuilder {
    val builder = SpannableStringBuilder(content.text)
    val length = builder.length

    content.emphasis.forEach { run ->
        val from = run.start.coerceIn(0, length)
        val to = run.endExclusive.coerceIn(from, length)
        if (to > from) {
            val spanStyle = when (run.emphasis) {
                InlineEmphasis.BOLD -> StyleSpan(Typeface.BOLD)
                InlineEmphasis.ITALIC -> StyleSpan(Typeface.ITALIC)
            }
            builder.setSpan(spanStyle, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = style.textSizePx }
    content.styleRanges.forEach { run ->
        val from = run.start.coerceIn(0, length)
        val to = run.endExclusive.coerceIn(from, length)
        if (to <= from) return@forEach
        when (run.style) {
            ParagraphStyle.CAPTION -> {
                builder.setSpan(
                    RelativeSizeSpan(id.gerry.gbook.IllustrationPalette.CAPTION_SIZE_SCALE),
                    from,
                    to,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                builder.setSpan(
                    ForegroundColorSpan(style.captionInk),
                    from,
                    to,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            ParagraphStyle.SCENE_BREAK -> {
                builder.setSpan(
                    AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                    from,
                    to,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                builder.setSpan(
                    RelativeSizeSpan(0.82f),
                    from,
                    to,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                builder.setSpan(
                    ForegroundColorSpan(style.accent),
                    from,
                    to,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            ParagraphStyle.BLOCKQUOTE -> {
                builder.setSpan(
                    LeadingMarginSpan.Standard(0, style.blockquoteIndentPx),
                    from,
                    to,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                builder.setSpan(
                    BlockquoteRailSpan(
                        style.accent,
                        style.blockquoteBarWidthPx,
                        style.blockquoteBarWidthPx / 2f
                    ),
                    from,
                    to,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            ParagraphStyle.LIST_ITEM -> {
                // Hanging indent: the marker prefix stays on the first line and wrapped lines
                // align under the paragraph text.
                val markerRange = content.markers.firstOrNull {
                    it.start >= from && it.start <= to
                }
                val hanging = markerRange?.let {
                    val marker = content.text.substring(it.start, it.endExclusive)
                    markerPaint.measureText(marker).roundToInt().coerceAtLeast(0)
                } ?: 0
                if (hanging > 0) {
                    builder.setSpan(
                        LeadingMarginSpan.Standard(0, hanging),
                        from,
                        to,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            ParagraphStyle.BODY, ParagraphStyle.HEADING -> Unit
        }
    }
    return builder
}

/** Listener surface the Compose screen wires into the native reading column. */
internal interface NativeReaderListener {
    fun onSingleTap()
    fun onDoubleTap(sectionIndex: Int, charOffset: Int)
    fun onImageClick(image: BookImage)
    fun onSelectionChanged(active: Boolean)
    fun onShareSelection(selection: SectionSelection)
    fun onCopySelection(selection: SectionSelection)
    fun onScrollReport(paragraph: Int, fraction: Float, scrollOffsetPx: Int)
    fun onContentLaidOut()
}

/**
 * Owns the native reading column: the ScrollView, one selectable TextView per section, the
 * illustrations between them, the single reusable TTS highlight span and the native ActionMode.
 *
 * All mutating methods run on the main thread. Heavy text is built outside this class and only
 * attached here.
 */
internal class NativeReaderController(
    context: Context,
    val scrollView: ReaderScrollView,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val container = LinearLayout(appContext).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private val sectionViews = ArrayList<AppCompatTextView>()
    private val imageViews = ArrayList<AppCompatImageView>()
    private val imageJobs = ArrayList<Job>()

    private var contents: List<SectionContent> = emptyList()
    private var offsetMap: ParagraphOffsetMap = ParagraphOffsetMap.EMPTY
    private var style: NativeReaderStyle? = null

    private var activeSpan: BackgroundColorSpan? = null
    private var activeSpanSection = -1
    private var activeSpanStart = -1
    private var activeSpanEnd = -1

    private var actionMode: ActionMode? = null
    private var actionModeSection = -1
    private var lastNotifiedSelection = false

    private var viewportTop = 0f
    private var viewportBottom = 0f
    private var focusTop = 0f
    private var contentTopPx = 0f
    private var contentBottomPx = 0f

    private var userHoldUntil = 0L
    private var pendingTarget: Pair<ReaderAnchorTarget, Boolean>? = null

    private var lastReportedParagraph = -1
    private var lastReportedFraction = -1
    private var lastReportedOffset = -1

    private var disposed = false

    var listener: NativeReaderListener? = null

    private val gestureDetector = GestureDetector(
        appContext,
        object : GestureDetector.SimpleOnGestureListener() {
            private var downX = 0f
            private var downY = 0f

            override fun onDown(e: MotionEvent): Boolean {
                downX = e.x
                downY = e.y
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (disposed) return false
                if (pointOnImage(e.rawX, e.rawY)) return false
                listener?.onSingleTap()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (disposed) return false
                if (pointOnImage(e.rawX, e.rawY)) return false
                val hit = sectionAt(downX, downY) ?: return false
                val (sectionIndex, tv) = hit
                val content = contents.getOrNull(sectionIndex) ?: return false
                val localX = downX + scrollView.scrollX - tv.left
                val localY = downY + scrollView.scrollY - tv.top
                val offset = tv.getOffsetForPosition(localX, localY)
                    .coerceIn(0, content.text.length)
                scrollView.swallowTouch = true
                listener?.onDoubleTap(sectionIndex, offset)
                return true
            }
        }
    )

    init {
        scrollView.gestureDetector = gestureDetector
        scrollView.selectionActive = { hasActiveSelection() }
        scrollView.onTouchActivity = { userHoldUntil = android.os.SystemClock.elapsedRealtime() + 700L }
        scrollView.onScrollChangedCallback = { reportScroll() }
        scrollView.clipToPadding = false
        scrollView.isFillViewport = true
        scrollView.isVerticalScrollBarEnabled = false
        scrollView.addView(container)
    }

    private fun pointOnImage(rawX: Float, rawY: Float): Boolean {
        if (imageViews.isEmpty()) return false
        val rect = Rect()
        for (view in imageViews) {
            if (view.visibility != View.VISIBLE) continue
            if (view.getGlobalVisibleRect(rect) && rect.contains(rawX.toInt(), rawY.toInt())) {
                return true
            }
        }
        return false
    }

    private fun sectionAt(x: Float, y: Float): Pair<Int, AppCompatTextView>? {
        val contentY = y + scrollView.scrollY
        val contentX = x + scrollView.scrollX
        for (i in sectionViews.indices) {
            val tv = sectionViews[i]
            if (contentY >= tv.top && contentY <= tv.bottom && contentX >= tv.left && contentX <= tv.right) {
                return i to tv
            }
        }
        return null
    }

    // ---- selection ------------------------------------------------------------------

    private fun hasSelectionOnAnyView(): Boolean =
        sectionViews.any { it.hasSelection() }

    fun hasActiveSelection(): Boolean = actionMode != null || hasSelectionOnAnyView()

    private fun notifySelectionState() {
        val active = hasActiveSelection()
        if (active != lastNotifiedSelection) {
            lastNotifiedSelection = active
            listener?.onSelectionChanged(active)
        }
    }

    @SuppressLint("AlwaysShowAction") // All three actions stay visible on the floating toolbar.
    private fun selectionCallback(sectionIndex: Int): ActionMode.Callback2 =
        object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                actionMode = mode
                actionModeSection = sectionIndex
                menu.clear()
                menu.add(Menu.NONE, MENU_SHARE, 1, "Share")
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                menu.add(Menu.NONE, MENU_COPY, 2, "Copy")
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                menu.add(Menu.NONE, MENU_SELECT_ALL, 3, "Select all")
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                notifySelectionState()
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                val tv = sectionViews.getOrNull(sectionIndex) ?: return false
                return when (item.itemId) {
                    MENU_SHARE -> {
                        val selection = selectionOf(sectionIndex, tv)
                        dismissSelection()
                        if (selection != null) listener?.onShareSelection(selection)
                        true
                    }
                    MENU_COPY -> {
                        val selection = selectionOf(sectionIndex, tv)
                        dismissSelection()
                        if (selection != null) listener?.onCopySelection(selection)
                        true
                    }
                    MENU_SELECT_ALL -> {
                        val text = tv.text
                        if (text is Spannable) {
                            Selection.selectAll(text)
                            tv.invalidate()
                        }
                        true
                    }
                    else -> false
                }
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                if (actionMode === mode) {
                    actionMode = null
                    actionModeSection = -1
                }
                notifySelectionState()
            }
        }

    private fun selectionOf(sectionIndex: Int, tv: TextView): SectionSelection? {
        val start = minOf(tv.selectionStart, tv.selectionEnd)
        val end = maxOf(tv.selectionStart, tv.selectionEnd)
        if (start < 0 || end <= start) return null
        val length = tv.text?.length ?: 0
        return SectionSelection(sectionIndex, start.coerceIn(0, length), end.coerceIn(0, length))
    }

    /** Returns the current selection if one exists, without dismissing it. */
    fun currentSelection(): SectionSelection? {
        val index = if (actionModeSection >= 0) actionModeSection else {
            sectionViews.indexOfFirst { it.hasSelection() }
        }
        if (index !in sectionViews.indices) return null
        return selectionOf(index, sectionViews[index])
    }

    /**
     * Dismisses the native ActionMode and collapses every selection without calling setText.
     * Called on Share, Copy, chapter change, back navigation and dispose.
     */
    fun dismissSelection() {
        val mode = actionMode
        actionMode = null
        actionModeSection = -1
        if (mode != null) runCatching { mode.finish() }
        for (tv in sectionViews) {
            val text = tv.text
            if (text is Spannable && tv.hasSelection()) {
                runCatching { Selection.removeSelection(text) }
            }
            if (tv.hasFocus()) tv.clearFocus()
        }
        notifySelectionState()
    }

    /** Best-effort programmatic selection used by the top bar Share button. */
    fun selectRange(range: SectionCharRange): Boolean {
        if (disposed || range.isEmpty) return false
        val tv = sectionViews.getOrNull(range.sectionIndex) ?: return false
        val text = tv.text as? Spannable ?: return false
        val start = range.start.coerceIn(0, text.length)
        val end = range.endExclusive.coerceIn(start, text.length)
        if (end <= start) return false
        dismissSelection()
        tv.requestFocus()
        Selection.setSelection(text, start, end)
        val mode = runCatching {
            tv.startActionMode(selectionCallback(range.sectionIndex), ActionMode.TYPE_FLOATING)
        }.getOrNull()
        return mode != null
    }

    // ---- content --------------------------------------------------------------------

    fun updateSafeArea(
        viewportTop: Float,
        viewportBottom: Float,
        focusTop: Float,
        contentTopPx: Float,
        contentBottomPx: Float,
        preservePosition: Boolean
    ) {
        if (disposed) return
        val paddingChanged = this.contentTopPx != contentTopPx || this.contentBottomPx != contentBottomPx
        val anchor = if (preservePosition && paddingChanged) captureCurrentTarget() else null
        this.viewportTop = viewportTop
        this.viewportBottom = viewportBottom
        this.focusTop = focusTop
        this.contentTopPx = contentTopPx
        this.contentBottomPx = contentBottomPx
        applyContainerPadding()
        if (anchor != null) {
            scrollView.doOnLayout { if (!disposed) scrollToTarget(anchor, smooth = false) }
        }
    }

    private fun applyContainerPadding() {
        val current = style ?: return
        container.setPadding(
            current.sideMarginPx + current.insetLeftPx,
            contentTopPx.roundToInt().coerceAtLeast(0),
            current.sideMarginPx + current.insetRightPx,
            contentBottomPx.roundToInt().coerceAtLeast(0)
        )
    }

    /**
     * Replaces the reading column with [bundle].
     *
     * [target] is the position to show once layout completes: the saved resume anchor on first
     * open, or the captured reading position after a font/theme change.
     */
    fun render(bundle: ReaderContentBundle, target: ReaderAnchorTarget?) {
        if (disposed) return
        dismissSelection()
        cancelImageJobs()
        clearActiveSpan()
        scrollView.removeAllViews()
        container.removeAllViews()
        sectionViews.clear()
        imageViews.clear()

        contents = bundle.contents
        offsetMap = bundle.offsetMap
        style = bundle.style
        pendingTarget = null

        val maxImageWidth = (scrollView.resources.displayMetrics.widthPixels -
            container.paddingLeft - container.paddingRight).coerceAtLeast(1)
        val maxImageHeightPx = (460f * bundle.style.density).roundToInt().coerceAtLeast(1)

        bundle.blocks.forEach { block ->
            when (block) {
                is ReaderBlock.Text -> {
                    val index = block.sectionIndex
                    val tv = createSectionView(index, bundle.style, bundle.spannables.getOrNull(index))
                    sectionViews += tv
                    tv.customSelectionActionModeCallback = selectionCallback(index)
                    container.addView(tv)
                }
                is ReaderBlock.Image -> {
                    val iv = createImageView(block.image, maxImageWidth, maxImageHeightPx, bundle.style)
                    imageViews += iv
                    container.addView(iv)
                }
            }
        }

        scrollView.setBackgroundColor(bundle.style.paper)
        applyContainerPadding()
        scrollView.addView(container)

        scrollView.doOnLayout {
            if (disposed) return@doOnLayout
            pendingTarget?.let { (pending, smooth) ->
                pendingTarget = null
                scrollToTarget(pending, smooth)
            }
            target?.let { scrollToTarget(it, smooth = false) }
            reportScroll(force = true)
            listener?.onContentLaidOut()
        }
    }

    private fun createSectionView(
        index: Int,
        style: NativeReaderStyle,
        spannable: CharSequence?
    ): AppCompatTextView {
        val tv = AppCompatTextView(appContext)
        tv.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        tv.setTextIsSelectable(true)
        tv.setText(spannable ?: "", TextView.BufferType.SPANNABLE)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, style.textSizePx)
        tv.setLineSpacing(0f, style.lineSpacingMult)
        tv.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        tv.breakStrategy = LineBreaker.BREAK_STRATEGY_SIMPLE
        tv.includeFontPadding = false
        tv.typeface = readerTypeface(style)
        tv.setTextColor(style.ink)
        tv.gravity = if (style.centered) Gravity.CENTER_HORIZONTAL else Gravity.START
        tv.setPadding(
            0,
            style.sectionGapPx,
            0,
            style.sectionGapPx
        )
        tv.isVerticalScrollBarEnabled = false
        return tv
    }

    private fun readerTypeface(style: NativeReaderStyle): Typeface {
        val family = if (style.serif) Typeface.SERIF else Typeface.SANS_SERIF
        return if (Build.VERSION.SDK_INT >= 28) {
            Typeface.create(family, style.fontWeight, false)
        } else {
            Typeface.create(
                family,
                if (style.fontWeight >= 600) Typeface.BOLD else Typeface.NORMAL
            )
        }
    }

    private fun createImageView(
        image: BookImage,
        maxWidth: Int,
        maxHeightPx: Int,
        style: NativeReaderStyle
    ): AppCompatImageView {
        val view = AppCompatImageView(appContext)
        val (_, height) = ImageSampling.fitWithin(
            image.aspectRatio,
            maxWidth.toFloat(),
            maxHeightPx.toFloat()
        )
        view.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            height.roundToInt().coerceAtLeast(1)
        ).apply {
            val gap = (10f * style.density).roundToInt()
            topMargin = gap
            bottomMargin = gap
        }
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.contentDescription = image.alt.ifBlank { "Illustration" }
        view.setBackgroundColor(Color.TRANSPARENT)
        view.setOnClickListener { listener?.onImageClick(image) }

        val cached = InlineImageLoader.cached(image.path, maxWidth)
        if (cached != null) {
            view.setImageBitmap(cached)
        } else {
            val job = scope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    InlineImageLoader.load(image.path, maxWidth)
                }
                if (!disposed && bitmap != null && view.parent != null) {
                    view.setImageBitmap(bitmap)
                }
            }
            imageJobs += job
        }
        return view
    }

    private fun cancelImageJobs() {
        imageJobs.forEach { it.cancel() }
        imageJobs.clear()
    }

    // ---- TTS highlight and follow ---------------------------------------------------

    private fun clearActiveSpan() {
        val spannable = sectionViews.getOrNull(activeSpanSection)?.text as? Spannable
        val span = activeSpan
        if (spannable != null && span != null) {
            spannable.removeSpan(span)
            sectionViews.getOrNull(activeSpanSection)?.invalidate()
        }
        activeSpanSection = -1
        activeSpanStart = -1
        activeSpanEnd = -1
    }

    /**
     * Applies the active TTS sentence highlight by mutating one reusable BackgroundColorSpan on
     * the existing Spannable. No setText call, no relayout, no allocation per sentence.
     */
    fun setTtsHighlight(range: SectionCharRange?) {
        if (disposed) return
        if (range == null || range.isEmpty) {
            clearActiveSpan()
            return
        }
        if (range.sectionIndex == activeSpanSection &&
            range.start == activeSpanStart &&
            range.endExclusive == activeSpanEnd
        ) return
        val tv = sectionViews.getOrNull(range.sectionIndex) ?: return
        val spannable = tv.text as? Spannable ?: return
        val length = spannable.length
        val start = range.start.coerceIn(0, length)
        val end = range.endExclusive.coerceIn(start, length)
        clearActiveSpan()
        if (end <= start) return
        val span = activeSpan ?: BackgroundColorSpan(style?.highlightBg ?: 0xFF3E3557.toInt())
            .also { activeSpan = it }
        spannable.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        tv.invalidate()
        activeSpanSection = range.sectionIndex
        activeSpanStart = start
        activeSpanEnd = end
    }

    fun isUserHolding(): Boolean =
        android.os.SystemClock.elapsedRealtime() < userHoldUntil

    /** Smoothly scrolls the spoken sentence into the comfort zone without touching the text. */
    fun followTts(range: SectionCharRange, forceFocus: Boolean) {
        if (disposed || range.isEmpty) return
        val tv = sectionViews.getOrNull(range.sectionIndex) ?: return
        val layout = tv.layout ?: return
        val length = tv.text?.length ?: return
        val firstLine = layout.getLineForOffset(range.start.coerceIn(0, length))
        val lastLine = layout.getLineForOffset((range.endExclusive - 1).coerceIn(0, length))
        val textTop = tv.top + tv.totalPaddingTop
        val scrollY = scrollView.scrollY
        val top = viewportTop + textTop + layout.getLineTop(firstLine) - scrollY
        val bottom = viewportTop + textTop + layout.getLineBottom(lastLine) - scrollY
        val delta = sentenceScrollDelta(
            box = SentenceBox(top, bottom),
            viewport = SentenceViewport(viewportTop, viewportBottom),
            focusTop = focusTop,
            force = forceFocus,
            manualHold = isUserHolding()
        )
        if (delta == 0f) return
        val maxScroll = maxScrollY()
        val target = (scrollY + delta.roundToInt()).coerceIn(0, maxScroll)
        if (target == scrollY) return
        scrollView.allowProgrammaticScroll = true
        scrollView.smoothScrollTo(0, target)
        scrollView.allowProgrammaticScroll = false
    }

    // ---- navigation, scroll and progress --------------------------------------------

    private fun maxScrollY(): Int {
        val child = scrollView.getChildAt(0) ?: return 0
        return (child.height - scrollView.height + scrollView.paddingTop + scrollView.paddingBottom)
            .coerceAtLeast(0)
    }

    fun scrollToTarget(target: ReaderAnchorTarget, smooth: Boolean) {
        if (disposed) return
        val tv = sectionViews.getOrNull(target.sectionIndex)
        val layout = tv?.layout
        if (tv == null || layout == null) {
            pendingTarget = target to smooth
            return
        }
        val length = tv.text?.length ?: 0
        val offset = target.charOffset.coerceIn(0, length)
        val line = layout.getLineForOffset(offset)
        val lineTopContent = tv.top + tv.totalPaddingTop + layout.getLineTop(line)
        val focusOffset = (focusTop - viewportTop).coerceAtLeast(0f)
        val raw = lineTopContent - focusOffset + target.extraOffset
        val y = raw.coerceIn(0f, maxScrollY().toFloat()).roundToInt()
        scrollView.allowProgrammaticScroll = true
        if (smooth) scrollView.smoothScrollTo(0, y) else scrollView.scrollTo(0, y)
        scrollView.allowProgrammaticScroll = false
        reportScroll(force = true)
    }

    /** Current reading position from the first visible line of the first visible section. */
    fun currentReadingPosition(): ParagraphPosition? {
        if (contents.isEmpty()) return null
        val y = scrollView.scrollY
        for (i in sectionViews.indices) {
            val tv = sectionViews[i]
            val content = contents.getOrNull(i) ?: continue
            if (tv.bottom <= y) continue
            val layout = tv.layout ?: return ParagraphPosition(content.section.paragraphStart, 0f)
            if (layout.lineCount <= 0) return ParagraphPosition(content.section.paragraphStart, 0f)
            val localY = (y - tv.top - tv.totalPaddingTop).coerceAtLeast(0)
            val line = layout.getLineForVertical(localY).coerceIn(0, layout.lineCount - 1)
            val offset = layout.getLineStart(line).coerceIn(0, content.text.length)
            return paragraphPositionAt(content, offset)
        }
        val last = contents.last()
        return paragraphPositionAt(last, last.text.length)
    }

    /** Captures the exact line currently at the top of the reading area for style rebuilds. */
    fun captureCurrentTarget(): ReaderAnchorTarget? {
        val position = currentReadingPosition() ?: return null
        val target = offsetMap.target(position.paragraph)
        val tv = sectionViews.getOrNull(target.sectionIndex) ?: return null
        val layout = tv.layout ?: return null
        val length = tv.text?.length ?: 0
        val line = layout.getLineForOffset(target.charStart.coerceIn(0, length))
        val lineTopContent = tv.top + tv.totalPaddingTop + layout.getLineTop(line)
        val focusOffset = (focusTop - viewportTop).coerceAtLeast(0f)
        val extra = (scrollView.scrollY - (lineTopContent - focusOffset)).roundToInt()
        return ReaderAnchorTarget(
            sectionIndex = target.sectionIndex,
            charOffset = target.charStart,
            extraOffset = extra,
            paragraph = position.paragraph
        )
    }

    /** Saved paragraph plus its pixel offset below the anchor line, for resume. */
    fun captureSavedPosition(): Pair<Int, Int> {
        val position = currentReadingPosition() ?: return 0 to 0
        val target = offsetMap.target(position.paragraph)
        val tv = sectionViews.getOrNull(target.sectionIndex)
        val layout = tv?.layout
        if (tv == null || layout == null) return position.paragraph to 0
        val length = tv.text?.length ?: 0
        val line = layout.getLineForOffset(target.charStart.coerceIn(0, length))
        val lineTopContent = tv.top + tv.totalPaddingTop + layout.getLineTop(line)
        val focusOffset = (focusTop - viewportTop).coerceAtLeast(0f)
        val offset = (scrollView.scrollY - (lineTopContent - focusOffset))
            .coerceAtLeast(0f)
            .roundToInt()
        return position.paragraph to offset
    }

    private fun reportScroll(force: Boolean = false) {
        if (disposed) return
        val position = currentReadingPosition() ?: return
        val quantizedFraction = (position.fraction * 512f).roundToInt()
        if (!force &&
            position.paragraph == lastReportedParagraph &&
            quantizedFraction == lastReportedFraction
        ) return
        lastReportedParagraph = position.paragraph
        lastReportedFraction = quantizedFraction
        val (_, offset) = captureSavedPosition()
        val offsetBucket = if (offset == lastReportedOffset) offset else offset / 4 * 4
        lastReportedOffset = offset
        listener?.onScrollReport(position.paragraph, position.fraction, offsetBucket)
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        listener = null
        dismissSelection()
        cancelImageJobs()
        clearActiveSpan()
        activeSpan = null
        scrollView.onScrollChangedCallback = null
        scrollView.onTouchActivity = null
        scrollView.gestureDetector = null
        scrollView.selectionActive = { false }
        scrollView.removeAllViews()
        container.removeAllViews()
        sectionViews.clear()
        imageViews.clear()
        contents = emptyList()
        offsetMap = ParagraphOffsetMap.EMPTY
        style = null
        pendingTarget = null
    }

    private companion object {
        const val MENU_SHARE = 1
        const val MENU_COPY = 2
        const val MENU_SELECT_ALL = 3
    }
}
