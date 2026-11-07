package id.gerry.gbook.ui.theme

import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * One lightweight motion language for G-Book.
 *
 * Motion is deliberately short and tween-based. Destination changes only animate alpha and scale,
 * which Compose can render without continuously remeasuring a complex, very long reading page.
 */
internal object GBookMotion {
    const val Quick = 120
    const val Standard = 180
    const val Emphasized = 220
    private const val ReaderOpen = 300
    private const val ReaderClose = 240

    // A soft ease-out: the destination settles into place instead of snapping or rushing in.
    private val ReaderOpenEasing = CubicBezierEasing(0.2f, 0f, 0.2f, 1f)
    private val ReaderCloseEasing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    fun <T> quick(): FiniteAnimationSpec<T> = tween(Quick, easing = FastOutSlowInEasing)
    fun <T> standard(): FiniteAnimationSpec<T> = tween(Standard, easing = FastOutSlowInEasing)
    fun <T> emphasized(): FiniteAnimationSpec<T> = tween(Emphasized, easing = FastOutSlowInEasing)

    fun fadeIn(): EnterTransition = fadeIn(standard())
    fun fadeOut(): ExitTransition = fadeOut(quick())

    fun horizontalIn(direction: Int): EnterTransition =
        slideInHorizontally(emphasized()) { direction * it / 12 } + fadeIn()

    fun horizontalOut(direction: Int): ExitTransition =
        slideOutHorizontally(standard()) { direction * it / 14 } + fadeOut()

    /**
     * Opening a book is a gentle cross-dissolve: the page grows slightly out of the cover that was
     * tapped while the library recedes underneath. The initial scale (0.88) starts smaller than
     * before so the cover-expanding effect is more pronounced — the reader appears to grow from
     * the tapped cover thumbnail. Nothing travels a full screen height, so there is no blank
     * frame and no hard cut while the book text is still being parsed in the background.
     */
    fun readerOpenIn(): EnterTransition =
        fadeIn(tween(ReaderOpen, easing = ReaderOpenEasing)) +
            scaleIn(tween(ReaderOpen, easing = ReaderOpenEasing), initialScale = 0.88f)

    /** The library settles back and dims instead of vanishing under an abrupt cut. */
    fun libraryRecedeOut(): ExitTransition =
        fadeOut(tween(ReaderOpen - 80, easing = ReaderCloseEasing)) +
            scaleOut(tween(ReaderOpen, easing = ReaderOpenEasing), targetScale = 0.96f)

    /** Reverse of [libraryRecedeOut] when the reader is closed. */
    fun libraryReturnIn(): EnterTransition =
        fadeIn(tween(ReaderClose, easing = ReaderOpenEasing)) +
            scaleIn(tween(ReaderClose, easing = ReaderOpenEasing), initialScale = 0.96f)

    fun readerCloseOut(): ExitTransition =
        fadeOut(tween(ReaderClose, easing = ReaderCloseEasing)) +
            scaleOut(tween(ReaderClose, easing = ReaderCloseEasing), targetScale = 0.88f)

    fun verticalIn(fromTop: Boolean): EnterTransition =
        slideInVertically(standard()) { if (fromTop) -it / 8 else it / 8 } + fadeIn()

    fun verticalOut(toTop: Boolean): ExitTransition =
        slideOutVertically(quick()) { if (toTop) -it / 10 else it / 10 } + fadeOut()
}

/**
 * Android's "Remove animations" accessibility setting. When it is on, destination changes and
 * chrome toggles become instant rather than animated — motion-sensitive readers should never be
 * forced through a transition, and some low-vision setups enable it by default.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f) == 0f
    }
}
