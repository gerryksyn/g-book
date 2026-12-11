package id.gerry.gbook.ui.reader

/**
 * Pure comfort-zone policy for TTS auto-scroll.
 *
 * The spoken sentence is measured from `TextLayoutResult` line bounds and `LazyListState`
 * layout info, then handed to [comfortZoneDecision]. The policy has no Android or Compose
 * dependencies so every case can be tested on the JVM. One call yields one decision: either no
 * movement at all, or a single glide that lands the sentence's first line on the true top anchor.
 */

/** The sentence may walk down to this share of the usable viewport before the page moves. */
internal const val ComfortZoneBottomFraction = 0.70f

/** Default top anchor, as a share of the usable viewport height. */
internal const val ComfortZoneTopFraction = 0.07f

/** Below this distance a correction is motion without meaning, and would read as jitter. */
internal const val ComfortZoneMinimumDeltaPx = 2f

/** Resolved geometry for one decision. */
internal data class ComfortZoneArea(
    val viewport: SentenceViewport,
    /** Where the first line of the active sentence lands after a glide. */
    val anchor: Float,
    /** Where the comfort zone ends, well above the bottom TTS controls. */
    val comfortBottom: Float
) {
    val height: Float get() = viewport.bottom - viewport.top
}

internal fun comfortZoneArea(viewport: SentenceViewport, anchor: Float): ComfortZoneArea =
    ComfortZoneArea(
        viewport = viewport,
        anchor = anchor.coerceIn(viewport.top, viewport.bottom),
        comfortBottom = viewport.top + (viewport.bottom - viewport.top) * ComfortZoneBottomFraction
    )

internal enum class ScrollCause {
    NONE,
    INSIDE_COMFORT_ZONE,
    BELOW_COMFORT_ZONE,
    ABOVE_ANCHOR,
    OVERSIZED,
    FORCED,
    MANUAL_HOLD
}

internal data class ScrollDecision(
    val delta: Float,
    val cause: ScrollCause
) {
    val shouldScroll: Boolean get() = cause != ScrollCause.NONE && cause != ScrollCause.INSIDE_COMFORT_ZONE &&
        cause != ScrollCause.MANUAL_HOLD && kotlin.math.abs(delta) >= ComfortZoneMinimumDeltaPx
}

/**
 * How far to scroll for one active sentence, in root pixels.
 *
 * Positive returns move content up (forward through the book). A sentence inside the comfort
 * zone returns zero, so the reader watches the highlight walk down the page without a single
 * frame of movement. Crossing the 70% line, or sitting above the top anchor after a backward
 * skip, returns one delta that places its first line just below the top bar. A sentence taller
 * than the zone is anchored by its first line too, which cannot oscillate because the anchor is
 * fixed. A touch-driven scroll wins over everything, including a forced focus.
 */
internal fun comfortZoneDecision(
    box: SentenceBox,
    area: ComfortZoneArea,
    force: Boolean = false,
    manualHold: Boolean = false
): ScrollDecision {
    val sentenceHeight = box.bottom - box.top
    if (area.height <= 0f || sentenceHeight <= 0f) return ScrollDecision(0f, ScrollCause.NONE)
    if (manualHold) return ScrollDecision(0f, ScrollCause.MANUAL_HOLD)

    val oversized = sentenceHeight >= area.height
    val desiredTop = if (oversized) area.anchor else area.anchor.coerceIn(
        area.viewport.top,
        area.viewport.bottom - sentenceHeight
    )

    val cause = when {
        force -> ScrollCause.FORCED
        oversized && kotlin.math.abs(box.top - desiredTop) >= ComfortZoneMinimumDeltaPx -> ScrollCause.OVERSIZED
        box.top < area.anchor -> ScrollCause.ABOVE_ANCHOR
        box.bottom > area.comfortBottom -> ScrollCause.BELOW_COMFORT_ZONE
        else -> return ScrollDecision(0f, ScrollCause.INSIDE_COMFORT_ZONE)
    }
    val delta = box.top - desiredTop
    return if (kotlin.math.abs(delta) >= ComfortZoneMinimumDeltaPx) {
        ScrollDecision(delta, cause)
    } else {
        ScrollDecision(0f, ScrollCause.INSIDE_COMFORT_ZONE)
    }
}
