package id.gerry.gbook.ui.reader

/** The part of the root coordinate space where text is not covered by reader chrome. */
internal data class SentenceViewport(val top: Float, val bottom: Float)

/** Vertical bounds of one highlighted sentence in root coordinates. */
internal data class SentenceBox(val top: Float, val bottom: Float)

/** One consistent set of numbers for the scroll content padding and the TTS follower. */
internal data class ReaderSafeArea(
    val viewport: SentenceViewport,
    val focusTop: Float,
    val contentTopPx: Float,
    val contentBottomPx: Float
)

/**
 * Derive both the scroll content padding and the follower's safe area from the same measurements.
 *
 * The top padding equals the focus line, so the very first sentence can always reach it at
 * scroll offset zero instead of hiding under the header.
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

/**
 * Scroll delta for a highlighted sentence, in root pixels.
 *
 * The policy itself lives in [comfortZoneDecision] so every branch is tested on the JVM. A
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
