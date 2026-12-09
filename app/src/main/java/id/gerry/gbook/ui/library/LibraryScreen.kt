@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package id.gerry.gbook.ui.library

import android.graphics.BitmapFactory
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.gerry.gbook.Book
import id.gerry.gbook.BookCategory
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.chapterProgress
import id.gerry.gbook.ui.HapticStyle
import id.gerry.gbook.ui.performHaptic
import id.gerry.gbook.ui.rememberHapticAction
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.theme.GBookColors
import id.gerry.gbook.ui.theme.GBookMotion
import kotlinx.coroutines.launch

/**
 * Library content surface with swipeable category tabs.
 *
 * Three tabs (Reading / To Read / Finished) implemented as a
 * [HorizontalPager]. Swiping between tabs or tapping a tab header scrolls to
 * the corresponding category page. A light haptic fires when a page lands.
 *
 * Each tab reuses the existing [GridBook] / [ListBook] / [Cover] composables,
 * showing only the books whose [Book.category] matches that tab. The
 * long-press / 3-dot menu replaces the old "Mark as finished" toggle with a
 * "Move to category" submenu that moves the book between the three tabs, and
 * moving a book to Finished automatically sets its [Book.finished] flag.
 *
 * The caller ([MainActivity].AppHost) supplies all books and receives
 * category-change callbacks; [LibraryScreen] itself owns no persistence.
 */
@Composable
internal fun LibraryScreen(
    books: List<Book>,
    listView: Boolean,
    onImport: () -> Unit,
    onOpen: (Book) -> Unit,
    onMoveCategory: (Book, BookCategory) -> Unit,
    onRemove: (Book) -> Unit,
    onShare: (Book) -> Unit
) {
    var detailBook by remember { mutableStateOf<Book?>(null) }
    var removeTarget by remember { mutableStateOf<Book?>(null) }

    val categories = remember { BookCategory.entries.toList() }
    val pagerState = rememberPagerState(initialPage = 0) { categories.size }
    val scope = rememberCoroutineScope()
    val hapticView = LocalView.current

    // Exactly one pulse per page change, and none when the screen first appears.
    //
    // v0.7.5 fix: this used to key on `currentPage`, which (a) fired once on first composition —
    // so returning to Library from Stats buzzed a second time on top of the tab's own pulse —
    // and (b) fired again on top of the Tab's click pulse. Watching `settledPage` and comparing
    // against the previous value gives one pulse for a swipe and one for a tap, never two, and
    // keeps the pulse on the click for consistency across all three tabs.
    var lastSettledPage by remember { mutableStateOf(pagerState.settledPage) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != lastSettledPage) {
                lastSettledPage = page
                hapticView.performHaptic(HapticStyle.Toggle)
            }
        }
    }

    // Book details bottom sheet.
    detailBook?.let { target ->
        BookDetailsSheet(book = target, onDismiss = { detailBook = null })
    }

    // Confirm-before-delete dialog.
    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            // Dialog titles use the body scale, not the page-heading scale — see the note on
            // ReviewDialog in MainActivity.
            title = {
                Text(
                    "Remove from library?",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2
                )
            },
            text = {
                Text(
                    "This deletes \"${target.title}\" and its cover from this device. This can't be undone.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = rememberHapticAction(HapticStyle.Warning) {
                    onRemove(target)
                    removeTarget = null
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = rememberLightHapticAction { removeTarget = null }) { Text("Cancel") } }
        )
    }

    // Shared options-menu builder: each book tile gets one of these.
    val options: @Composable (Book, () -> Unit) -> Unit = { book, dismiss ->
        BookOptionsMenu(
            book,
            onDismiss = dismiss,
            onDetails = { detailBook = book },
            onMoveCategory = onMoveCategory,
            onShare = onShare,
            onRemoveClick = { removeTarget = book }
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Tab row synced with the pager. Labels are measured once against the real tab
            // width so a larger font can never be clipped mid-word ("readin...") — they simply
            // pick the biggest size that fits all three, down to a readable floor.
            val tabLabels = remember(books, categories) {
                categories.map { category -> "${category.label} · ${books.count { it.category == category }}" }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val tabFontSize = rememberTabLabelSize(tabLabels, maxWidth, categories.size)
                TabRow(
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    categories.forEachIndexed { index, _ ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            // No haptic here: the settled-page effect above owns the pulse, so a
                            // tap produces exactly one buzz instead of two.
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                            text = {
                                TabLabel(
                                    text = tabLabels[index],
                                    selected = pagerState.currentPage == index,
                                    fontSize = tabFontSize
                                )
                            }
                        )
                    }
                }
            }

            // Swipeable pages.
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val category = categories[page]
                val filtered = remember(books, category) {
                    books.filter { it.category == category }
                }
                CategoryPage(
                    books = filtered,
                    listView = listView,
                    onOpen = onOpen,
                    options = options
                )
            }
        }

        // Persistent import FAB pinned bottom-right, above the house tab bar.
        ExtendedFloatingActionButton(
            onClick = rememberHapticAction(HapticStyle.Medium, onImport),
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text("Import") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 118.dp)
        )
    }
}

// ---- Per-category page -------------------------------------------------------

@Composable
private fun CategoryPage(
    books: List<Book>,
    listView: Boolean,
    onOpen: (Book) -> Unit,
    options: @Composable (Book, () -> Unit) -> Unit
) {
    // Middle tier of the AMOLED hierarchy: the brand strip and tab row above stay true black,
    // while the books themselves sit on a distinct elevated charcoal surface.
    Box(Modifier.fillMaxSize().background(GBookColors.ContentCharcoal)) {
    if (books.isEmpty()) {
        EmptyCategory()
    } else if (listView) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = CategoryContentTopPadding, bottom = 128.dp)
        ) {
            items(books, key = { it.id }, contentType = { "book" }) { book ->
                ListBook(
                    book,
                    onOpen,
                    options,
                    Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = GBookMotion.standard(),
                        fadeOutSpec = null
                    )
                )
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = CategoryContentTopPadding, bottom = 128.dp)
        ) {
            // Uniform tiles, deliberately. An earlier build grew the most recently read book to
            // a "hero" size, which broke the reading order: the eye could not follow a simple
            // left-to-right, top-to-bottom flow, and the second tile in a row started at a
            // different height than the first. Every card is now identical, so position alone
            // communicates order — with "Most recently read" the last-opened book is top-left,
            // the next is top-right, then the second row, and so on.
            items(books, key = { it.id }, contentType = { "book" }) { book ->
                GridBook(
                    book,
                    FIXED_ASPECT,
                    onOpen,
                    options,
                    Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = GBookMotion.standard(),
                        fadeOutSpec = null
                    )
                )
            }
        }
    }
    }
}

// ---- Grid tile ---------------------------------------------------------------

/** Even portrait tiles. Uniform by design: no per-index resizing. */
private const val FIXED_ASPECT = 0.70f

/**
 * Breathing room between the category tab row's indicator line and the first row of books.
 *
 * The TabRow's indicator sits flush against the bottom of the tab row, and the grid began
 * immediately below it, so the underline looked like it was touching the top of the cover art.
 * 14dp gives the indicator a clear band of background to sit in.
 */
private val CategoryContentTopPadding = 14.dp

@Composable
private fun GridBook(
    book: Book,
    aspect: Float,
    onOpen: (Book) -> Unit,
    options: @Composable (Book, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val hapticView = LocalView.current
    val hapticOpen = rememberHapticAction(HapticStyle.Medium) { onOpen(book) }
    val hapticMenu = rememberHapticAction(HapticStyle.Light) { menuOpen = true }
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = hapticOpen,
                onLongClick = {
                    hapticView.performHaptic(HapticStyle.Toggle)
                    menuOpen = true
                }
            )
    ) {
        Cover(book, Modifier.fillMaxSize())
        if (menuOpen) options(book) { menuOpen = false }
        // 3-dots button in the top corner opens the same menu as long-press.
        Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) {
            IconButton(onClick = hapticMenu) { Icon(Icons.Default.MoreVert, null) }
        }
        if (book.finished) {
            Icon(
                Icons.Default.CheckCircle, "Finished", tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(26.dp)
            )
        }
    }
}

// ---- List row ----------------------------------------------------------------

@Composable
private fun ListBook(
    book: Book,
    onOpen: (Book) -> Unit,
    options: @Composable (Book, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val hapticView = LocalView.current
    val hapticOpen = rememberHapticAction(HapticStyle.Medium) { onOpen(book) }
    val hapticMenu = rememberHapticAction(HapticStyle.Light) { menuOpen = true }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = hapticOpen,
                onLongClick = {
                    hapticView.performHaptic(HapticStyle.Toggle)
                    menuOpen = true
                }
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(book, Modifier.width(52.dp).aspectRatio(0.7f).clip(RoundedCornerShape(8.dp)))
            // List rows grow with the text. A fixed one or two lines used to cut long titles and
            // author names mid-word, which is especially unhelpful at G-Book's large type sizes.
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading),
                    fontWeight = FontWeight.Bold
                )
                if (book.author.isNotBlank()) {
                    Text(
                        book.author,
                        style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    if (book.finished) "Finished" else "${book.progressPercent}% complete",
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Box {
                IconButton(onClick = hapticMenu) { Icon(Icons.Default.MoreVert, null) }
                if (menuOpen) options(book) { menuOpen = false }
            }
        }
    }
}

// ---- Responsive book details sheet -------------------------------------------

@Composable
private fun BookDetailsSheet(
    book: Book,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hapticDismiss = rememberLightHapticAction(onDismiss)
    val currentDensity = LocalDensity.current

    // The app normally fixes fontScale globally, but keeping the sheet self-contained prevents a
    // future host/theme change from allowing an oversized system font to break this compact view.
    CompositionLocalProvider(
        LocalDensity provides Density(currentDensity.density, fontScale = 1f)
    ) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .navigationBarsPadding()
            ) {
                val compact = maxWidth < 360.dp
                val titleSize = if (compact) 22.sp else 26.sp
                val coverWidth = if (compact) 72.dp else 88.dp

                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Cover(
                            book,
                            Modifier
                                .width(coverWidth)
                                .aspectRatio(0.70f)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AutoSizeText(
                                text = book.title,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxFontSize = titleSize,
                                minFontSize = 17.sp,
                                maxLines = 3
                            )
                            AutoSizeText(
                                text = book.author.ifBlank { "Unknown author" },
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                maxFontSize = if (compact) 15.sp else 17.sp,
                                minFontSize = 12.sp,
                                maxLines = 2
                            )
                        }
                    }

                    DetailRow("Category", book.category.label)
                    DetailRow("Format", book.format.ifBlank { "Unknown" })
                    DetailRow(
                        "Progress",
                        if (book.finished) "Finished" else "${book.progressPercent}% complete"
                    )
                    DetailRow(
                        "Chapters",
                        // The count the reader, Stats, the notification and the share cards show.
                        // Reading the raw table of contents here counted front matter, so this
                        // sheet could disagree with the picker about the same book.
                        if (book.chapters.isEmpty()) "No table of contents"
                        else chapterProgress(book).count.toString()
                    )

                    TextButton(
                        onClick = hapticDismiss,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Close", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 320.dp
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp),
            verticalAlignment = Alignment.Top
        ) {
            AutoSizeText(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                ),
                maxFontSize = 15.sp,
                minFontSize = 11.sp,
                maxLines = 1,
                modifier = Modifier.width(if (compact) 72.dp else 84.dp)
            )
            AutoSizeText(
                text = value,
                style = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                maxFontSize = 16.sp,
                minFontSize = 11.sp,
                maxLines = 2,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Shrinks text in half-sp increments until every complete word fits inside its measured bounds.
 * Ellipsis is enabled only after the minimum readable size has been tried, avoiding premature
 * truncation on narrow screens while keeping pathological metadata safely bounded.
 *
 * `hasVisualOverflow` is the only public overflow signal Compose 1.5 exposes here. It already
 * includes the "needs one line too many" case (`didExceedMaxLines`) as well as horizontal spill,
 * so a single check covers both a long word and a long title. The loop steps down in half-sp
 * increments until the whole string fits or [minFontSize] is reached; ellipsis is applied only at
 * that floor, where shrinking further would hurt readability more than a short ellipsis would.
 */
@Composable
private fun AutoSizeText(
    text: String,
    style: TextStyle,
    maxFontSize: TextUnit,
    minFontSize: TextUnit,
    maxLines: Int,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier) {
        var resolvedSize by remember(text, maxWidth, maxHeight, maxFontSize, minFontSize, maxLines) {
            mutableStateOf(maxFontSize)
        }
        val atMinimum = resolvedSize.value <= minFontSize.value

        Text(
            text = text,
            style = style.copy(
                fontSize = resolvedSize,
                lineHeight = (resolvedSize.value * 1.22f).sp
            ),
            maxLines = maxLines,
            softWrap = true,
            // Ellipsis only once the smallest readable size has been tried. Before that, the text
            // is clipped *and* the shrink loop below reacts to the line count, so the clipping is
            // transient and is resolved within a frame or two.
            overflow = if (atMinimum) TextOverflow.Ellipsis else TextOverflow.Clip,
            onTextLayout = { result ->
                if (result.hasVisualOverflow && !atMinimum) {
                    resolvedSize = (resolvedSize.value - 0.5f)
                        .coerceAtLeast(minFontSize.value)
                        .sp
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ---- Options menu (shared by long-press + 3-dots) ----------------------------

/**
 * Per-book menu: Details, Share, Move to (each category), Remove.
 *
 * Presented as a bottom sheet rather than a [DropdownMenu]. A dropdown anchors to the tile that
 * was pressed, so long-pressing a book in the top row produced a menu that opened *upward* over
 * the book and the finger holding it — and in the top row it had nowhere to go, so it flipped
 * and covered the very cover the reader was pointing at. A sheet always enters from the same
 * edge, is always reachable one-handed, and never overlaps the press point.
 *
 * The sheet also gets room for a readable header (cover + title), which the dropdown could not
 * afford: previously a long-press gave no confirmation of *which* book the actions applied to.
 *
 * "Move to" replaces the old "Mark as finished" toggle. Moving a book to
 * [BookCategory.Finished] automatically sets its [Book.finished] flag — the caller
 * ([MainActivity]) handles that linking.
 */
@Composable
private fun BookOptionsMenu(
    book: Book,
    onDismiss: () -> Unit,
    onDetails: (Book) -> Unit,
    onMoveCategory: (Book, BookCategory) -> Unit,
    onShare: (Book) -> Unit,
    onRemoveClick: (Book) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val currentDensity = LocalDensity.current

    // Every action must first slide the sheet away, then run — otherwise the sheet vanishes
    // abruptly when the action's own dialog (details, share, confirm-remove) takes over.
    fun runAndDismiss(action: () -> Unit) {
        scope.launch {
            runCatching { sheetState.hide() }
            action()
            onDismiss()
        }
    }

    // As with the details sheet: pin fontScale so an oversized system font cannot break this
    // compact list even if the host theme stops fixing it globally.
    CompositionLocalProvider(
        LocalDensity provides Density(currentDensity.density, fontScale = 1f)
    ) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 0.dp, bottom = 20.dp)
            ) {
                // Header: which book these actions apply to.
                //
                // The title and author are given two lines each and are allowed to shrink, so a
                // long book name shows in full instead of stopping mid-word. The cover is 36dp
                // rather than 40dp: every dp the cover gives up is a dp the text column gets, and
                // the text is the part that was truncating.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(
                        book,
                        Modifier
                            .width(36.dp)
                            .aspectRatio(0.70f)
                            .clip(RoundedCornerShape(6.dp))
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        AutoSizeText(
                            text = book.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            ),
                            maxFontSize = 18.sp,
                            minFontSize = 12.sp,
                            maxLines = 2
                        )
                        AutoSizeText(
                            text = book.author.ifBlank { "Unknown author" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            maxFontSize = 14.sp,
                            minFontSize = 11.sp,
                            // Two lines: a long author name ("Gabriel Garcia Marquez de la
                            // Fuente") was clipped to a single line and cut mid-word. The author
                            // is subordinate to the title, so it shrinks to stay tidy rather than
                            // taking the title's room.
                            maxLines = 2
                        )
                    }
                }

                BookOptionRow(
                    label = "Details",
                    icon = Icons.Default.Info,
                    onClick = { runAndDismiss { onDetails(book) } }
                )
                BookOptionRow(
                    label = "Share reading progress",
                    icon = Icons.Default.Share,
                    onClick = { runAndDismiss { onShare(book) } }
                )
                // Move-to-category: show all three categories, skip the current one.
                //
                // Uses the category's single standard name, the same one the Library tabs show,
                // so the two can never disagree. maxLines = 1 with softWrap = false guarantees a
                // single line regardless of scale.
                BookCategory.entries.forEach { targetCategory ->
                    if (targetCategory != book.category) {
                        BookOptionRow(
                            label = "Move to ${targetCategory.label}",
                            icon = Icons.Default.SwapHoriz,
                            onClick = { runAndDismiss { onMoveCategory(book, targetCategory) } }
                        )
                    }
                }
                BookOptionRow(
                    label = "Remove from library",
                    icon = Icons.Default.Delete,
                    onClick = { runAndDismiss { onRemoveClick(book) } },
                    destructive = true
                )
            }
        }
    }
}

/**
 * One tappable line in the book options sheet. Kept out of [DropdownMenuItem] so the sheet's
 * own spacing, icon tint and destructive colour apply without fighting menu defaults.
 *
 * The label is allowed to wrap to two lines. It used to be `maxLines = 1, softWrap = false`,
 * which guaranteed the truncation the reader reported — "Share reading progress" became
 * "Sharing Reading Pro…". Two lines is enough for every label in this sheet at the enlarged
 * v0.7.5 type scale, and the icon column is a fixed width so the text gets the whole rest of
 * the row.
 */
@Composable
private fun BookOptionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurface
    val haptic = rememberLightHapticAction(onClick)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = haptic)
            .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            null,
            tint = if (destructive) tint else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---- Cover ---------------------------------------------------------------

/**
 * Cover thumbnail; styled title-card fallback when no cover file is present.
 *
 * The bitmap comes from [CoverImageLoader], which downsamples to the size the tile is actually
 * drawn at and keeps a byte-bounded cache. The old code decoded the file at full resolution and
 * held it in a `remember()`, so a shelf of books kept every original cover (megabytes each) alive
 * at once — the largest single memory sink in the app, and a visible stutter as tiles scrolled
 * into view.
 */
@Composable
internal fun Cover(book: Book, modifier: Modifier) {
    // The tile is at most ~220 dp wide; at 3x density that is ~660 px. Sampling to 512 px keeps
    // it crisp on a high-density screen without carrying the original's pixels.
    val density = LocalDensity.current
    val targetPx = remember(density.density, book.coverPath) {
        (220 * density.density).toInt().coerceAtLeast(64)
    }
    val bmp = remember(book.coverPath, targetPx) {
        CoverImageLoader.load(book.coverPath, targetPx)
    }
    if (bmp != null) {
        Image(bmp.asImageBitmap(), book.title, modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(Color(0xFF241A2E)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                Icon(Icons.Default.AutoStories, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(6.dp))
                Text(book.title, maxLines = 4, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---- Tab label (single-line, consistent size) --------------------------------

/**
 * Tab label that never wraps or truncates. The size is chosen by [rememberTabLabelSize], which
 * measures the real tab width and picks the largest size that fits all three labels
 * ("Reading · 1", "To Read · 2", "Finished · 1").
 *
 * Every surface that shows a category now uses the same single name ([BookCategory.label]) —
 * the tabs, the long-press "move to" menu, the details sheet and the import dialog — so the
 * label can never be clipped in one place and abbreviated in another.
 *
 * overflow = Visible ensures text is never cut off with an ellipsis.
 */
@Composable
private fun TabLabel(
    text: String,
    selected: Boolean,
    fontSize: TextUnit
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontSize = fontSize,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Clip
    )
}

/**
 * Picks the largest font size at which every category label still fits its tab.
 *
 * `Tab` reserves ~16dp of horizontal padding on each side, so the usable text width is the tab
 * width minus that. Measuring with [rememberTextMeasurer] up front (instead of letting the text
 * overflow and be clipped) is what stops the labels from showing "readin..." or breaking a word
 * across two lines.
 */
@Composable
private fun rememberTabLabelSize(
    labels: List<String>,
    availableWidth: Dp,
    tabCount: Int
): TextUnit {
    val measurer = rememberTextMeasurer()
    val baseStyle = MaterialTheme.typography.labelMedium
    val density = LocalDensity.current
    return remember(labels, availableWidth, tabCount, baseStyle, density) {
        // `Tab` reserves ~16dp of padding on each side, plus a little slack for the indicator.
        val perTab = (availableWidth / tabCount.coerceAtLeast(1)) - 34.dp
        val perTabPx = with(density) { perTab.toPx() }
        if (perTabPx <= 0f) {
            11.sp
        } else {
            var chosen = 11f
            var candidate = 15f
            while (candidate >= 11f) {
                val widest = labels.maxOfOrNull { label ->
                    measurer.measure(
                        text = AnnotatedString(label),
                        style = baseStyle.copy(fontSize = candidate.sp, fontWeight = FontWeight.Bold),
                        softWrap = false,
                        maxLines = 1
                    ).size.width
                } ?: 0
                if (widest <= perTabPx) {
                    chosen = candidate
                    break
                }
                candidate -= 0.5f
            }
            chosen.sp
        }
    }
}

// ---- Empty states -----------------------------------------------------------

@Composable
private fun EmptyLibrary() {
    Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.AutoStories, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(84.dp))
        Spacer(Modifier.height(24.dp))
        Text("Your library is empty", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Tap + below to add an EPUB book", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EmptyCategory() {
    Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.AutoStories, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text("Nothing here yet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            "Move books here from another tab or import a new EPUB",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
