package id.gerry.gbook.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ripple
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * v0.7.5 colour system.
 *
 * Two rules drive the whole palette:
 *
 *  1. The *reading page* stays true AMOLED black (#000000) with warm off-white ink (#CFCBC4).
 *     Nothing in this file is allowed to leak into the reader's paper colour — an OLED reader
 *     gets real black there, which saves battery and keeps contrast maximal for the text that
 *     matters — and the ink is deliberately not pure white, which would halo against it.
 *  2. Everything *around* the reading page is a modern dark surface: a charcoal-to-deep-violet
 *     gradient backdrop with layered, slightly lighter surfaces on top. Pure black chrome with
 *     flat black cards reads as "unfinished"; layered surfaces give the UI depth without turning
 *     it grey or washing out the purple accent.
 *
 * The purple accent is unchanged from earlier versions — it is the app's identity colour.
 */
object GBookColors {
    /** The app's signature light-purple accent. */
    val Accent = Color(0xFFCDB7FF)
    val AccentDeep = Color(0xFFB39DDB)
    val AccentGlow = Color(0xFFE7B8FF)

    /** Backdrop gradient stops, top to bottom. */
    val BackdropTop = Color(0xFF0D0B14)
    val BackdropMid = Color(0xFF15111F)
    val BackdropBottom = Color(0xFF09080E)

    /**
     * Three-tier AMOLED chrome for the Library and Stats pages. The top bar and the floating
     * navigation capsule share true black; the content between them is one step brighter so the
     * page reads as layered without turning grey.
     */
    val ChromeBlack = Color(0xFF000000)
    val ContentCharcoal = Color(0xFF14111D)

    /** Layered surface elevation: each step is a little lighter than the one beneath it. */
    val SurfaceLow = Color(0xFF12101A)
    val SurfaceMid = Color(0xFF17141F)
    val SurfaceHigh = Color(0xFF1E1A29)
    val SurfaceHighest = Color(0xFF272234)

    /** Hairlines and dividers. */
    val OutlineSoft = Color(0xFF2A2536)

    /**
     * Overlay chrome: bottom sheets, dialogs, dropdown menus.
     *
     * These sit *above* the page, so they cannot reuse the page surfaces without disappearing into
     * them. [SheetSurface] is the near-black shell every modal uses, one step off true black so the
     * card edge still reads against an AMOLED page, and [MenuSurface] is the small step up that
     * keeps a dropdown legible where it overlaps a sheet. [OverlayOutline] is the only border
     * colour used on a modal: bright enough to draw a crisp edge on black, dark enough to stay
     * quiet next to the accent.
     */
    val SheetSurface = Color(0xFF0E0C12)
    val MenuSurface = Color(0xFF15111C)
    val OverlayOutline = Color(0xFF322B40)

    /** The one surface that must never change: the reading page. */
    val ReaderPaper = Color(0xFF000000)

    /**
     * Reading ink: a warm soft off-white, never pure white.
     *
     * `#FFFFFF` on true black is the highest contrast a screen can draw, and that is the problem.
     * The eye reads the edge of a white glyph on black as a halo, and after a few pages the page
     * itself looks like it is vibrating. `#E4E4E4` keeps a calm off-white without going pure
     * white, and its extra lift over the old warm grey keeps Source Serif 4's finer hairlines
     * crisp on a phone page while still measuring about 15:1 against `#000000`. It is the default
     * for every reader, new or upgrading, with no toggle to find.
     */
    val ReaderInk = Color(0xFFE4E4E4)

    /**
     * The sentence being spoken: a violet wash rather than a lit block.
     *
     * The old highlight painted pale lavender behind dark text, which turned the one sentence the
     * eye is following into the brightest thing on the screen. A deep tint keeps the page dark,
     * marks the sentence clearly against the black around it, and holds about 10:1 against
     * [ReaderHighlightInk].
     */
    val ReaderHighlight = Color(0xFF3E3557)
    val ReaderHighlightInk = Color(0xFFF2EEE7)

    /** A free-form selection sits one step lighter than the spoken-sentence wash. */
    val ReaderSelection = Color(0xFF574A78)
    val ReaderSelectionInk = Color(0xFFF4F0EA)

    /**
     * Reader chrome accent: the app's lavender, dimmed for a black page.
     *
     * Icons and controls sit on near-black surfaces in the reader, where the full-strength accent
     * is a small bright light next to the text. This tone still clears 8:1 on the chrome surface,
     * so it stays legible without pulling the eye off the page.
     */
    val ReaderAccent = Color(0xFFB7A8D6)

    /**
     * Block quote accent: the thin bar in the left gutter of a quotation.
     *
     * It has to read as a deliberate mark on a black page without becoming a lit edge. `#7A6AA6`
     * sits a clear step brighter than [ReaderSelection] and well below [ReaderInk], so it is
     * visible at 3dp wide from arm's length while still feeling quieter than the words it frames.
     * It measures about 4.4:1 against `#000000`, which is enough for a non-text mark.
     */
    val ReaderQuoteAccent = Color(0xFF7A6AA6)

    /**
     * The same bar on white paper.
     *
     * The dark-page violet turns into a pale smudge on `#FFFFFF`, so high contrast uses a deeper
     * violet instead. It holds about 7.4:1 against the paper, which keeps the bar as clear a mark
     * as it is on black.
     */
    val ReaderQuoteAccentContrast = Color(0xFF5B4A8C)
}

/** The two highlight layers the reader paints, resolved for the paper currently in use. */
internal data class ReaderHighlights(
    val active: Color,
    val activeInk: Color,
    val selection: Color,
    val selectionInk: Color
)

/**
 * Highlight colours for the current paper.
 *
 * The high-contrast page is white paper with near-black ink, so the dark wash used on the AMOLED
 * page would read as a hole in the page. It gets a pale violet block with dark ink instead, which
 * is the same relationship the two colours have on black.
 */
internal fun readerHighlights(highContrast: Boolean): ReaderHighlights = if (highContrast) {
    ReaderHighlights(
        active = Color(0xFFE4D9FF),
        activeInk = Color(0xFF1B1022),
        selection = Color(0xFFCDBBF5),
        selectionInk = Color(0xFF1B1022)
    )
} else {
    ReaderHighlights(
        active = GBookColors.ReaderHighlight,
        activeInk = GBookColors.ReaderHighlightInk,
        selection = GBookColors.ReaderSelection,
        selectionInk = GBookColors.ReaderSelectionInk
    )
}

/**
 * Editorial Minimal accent for the eyebrow label and the chapter hairline.
 *
 * On the AMOLED page it is the reader's dimmed lavender, which reads clearly as a label without
 * competing with the off-white headline. On high-contrast white paper the pale lavender washes
 * out, so the deeper violet already used for the quote bar keeps the same visual weight.
 */
internal fun readerHeadingAccent(highContrast: Boolean): Color =
    if (highContrast) GBookColors.ReaderQuoteAccentContrast else GBookColors.ReaderAccent

// Modern dark scheme: layered charcoal/violet surfaces with the original purple accent.
//
// The surfaceContainer* ramp is spelled out on purpose. Left to its defaults, Material 3 derives
// those five tones by blending the accent into `surface`, which is what produced the grey, washed
// out menus and sheets that clashed with the rest of the app: a dropdown or a dialog that never
// named a container colour landed on a tonal-elevation grey. Naming the whole ramp here means
// every stock Material surface (menu, sheet, dialog, text field) starts from the same AMOLED
// charcoal the rest of the UI is built on, and each individual surface only has to opt into a
// border or a sharper step when it needs one.
private val ModernDarkColors = darkColorScheme(
    primary = GBookColors.Accent,
    onPrimary = Color(0xFF24153F),
    primaryContainer = Color(0xFF3A2859),
    onPrimaryContainer = Color(0xFFEBDDFF),
    secondary = GBookColors.Accent,
    onSecondary = Color(0xFF24153F),
    secondaryContainer = Color(0xFF2A1F3F),
    onSecondaryContainer = Color(0xFFEBDDFF),
    tertiary = GBookColors.AccentDeep,
    onTertiary = Color(0xFF24153F),
    background = GBookColors.BackdropTop,
    onBackground = Color(0xFFF3EDF7),
    surface = GBookColors.SurfaceLow,
    onSurface = Color(0xFFF3EDF7),
    surfaceVariant = GBookColors.SurfaceHigh,
    onSurfaceVariant = Color(0xFFD8CCDE),
    surfaceBright = GBookColors.SurfaceHighest,
    surfaceDim = GBookColors.BackdropBottom,
    surfaceContainerLowest = GBookColors.SheetSurface,
    surfaceContainerLow = GBookColors.SurfaceLow,
    surfaceContainer = GBookColors.SurfaceMid,
    surfaceContainerHigh = GBookColors.SurfaceHigh,
    surfaceContainerHighest = GBookColors.SurfaceHighest,
    outline = Color(0xFF8A7D90),
    outlineVariant = GBookColors.OutlineSoft,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

// High-contrast reading scheme used by the reader's contrast toggle: near-black ink on white.
private val InkColors = darkColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF111111),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF111111),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF2A2A2A),
    outline = Color(0xFF444444)
)

// Readability pass. v0.7.5 nudged every step up by roughly 1sp (labels, body and titles) with
// line heights scaled to match, because the previous sizes were tuned for a 2x screen and read
// small on a 3x phone. Line heights grow with the font so nothing clips, and every text container
// that could overflow uses AutoSizeText or an ellipsis rather than a hard clip.
private val LargerTypography = Typography(
    displayLarge = TextStyle(fontSize = 60.sp, lineHeight = 68.sp, fontWeight = FontWeight.Normal),
    displayMedium = TextStyle(fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.Normal),
    displaySmall = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Normal),
    headlineLarge = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Normal),
    headlineMedium = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Normal),
    headlineSmall = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Normal),
    titleLarge = TextStyle(fontSize = 26.sp, lineHeight = 33.sp, fontWeight = FontWeight.Normal),
    titleMedium = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 19.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun GBookTheme(highContrast: Boolean = false, content: @Composable () -> Unit) {
    val colors = if (highContrast) InkColors else ModernDarkColors
    // One GPU-cheap interaction animation for every clickable Material/foundation control.
    // Buttons, rows, cards, menu items, tabs and custom click targets inherit this automatically.
    CompositionLocalProvider(
        LocalIndication provides ripple(
            bounded = true,
            color = colors.primary
        )
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = LargerTypography,
            content = content
        )
    }
}

/**
 * The app's house backdrop: true AMOLED black behind the top bar and the floating navigation.
 *
 * The content area paints [GBookColors.ContentCharcoal] on top of this, giving the Library and
 * Stats pages three distinct tiers without washing the chrome grey. The reading page keeps its
 * own solid [GBookColors.ReaderPaper] so OLED black stays untouched there too.
 */
@Composable
fun GBookBackdropSurface(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(GBookColors.ChromeBlack))
}
