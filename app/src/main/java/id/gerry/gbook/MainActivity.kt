package id.gerry.gbook

import android.Manifest
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.ComponentCallbacks2
import android.content.Intent
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import id.gerry.gbook.ui.library.LibraryScreen
import id.gerry.gbook.ui.library.LibraryTopBar
import id.gerry.gbook.ui.library.RatingBar
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.InlineImageLoader
import id.gerry.gbook.ui.HapticStyle
import id.gerry.gbook.ui.rememberHapticAction
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.reader.ReaderBridge
import id.gerry.gbook.ui.reader.ReaderPlaybackService
import id.gerry.gbook.ui.reader.ReaderScreen
import id.gerry.gbook.ui.share.shareProgress
import id.gerry.gbook.ui.stats.StatsScreen
import id.gerry.gbook.ui.theme.GBookBackdropSurface
import id.gerry.gbook.ui.theme.GBookColors
import id.gerry.gbook.ui.theme.GBookDialog
import id.gerry.gbook.ui.theme.GBookTheme
import id.gerry.gbook.ui.theme.GBookMotion
import id.gerry.gbook.ui.theme.rememberReduceMotion
import id.gerry.gbook.BookCategory
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Root activity. After splash it lands on the Library (chunk 2); tapping a book opens the
 * Reader (chunk 3) which owns reading progress + TTS. This activity is the single source of
 * truth for the system UI (status/nav bars) and for physical volume-key overrides while the
 * reader is showing.
 */
class MainActivity : ComponentActivity() {

    // Which book is open in the reader (null = Library).
    private var openBookId: String? = null
    private val requestedReaderBookId = mutableStateOf<String?>(null)

    /** True while the user is in the reader AND chrome is hidden -> immersive. */
    private var immersive = false

    private val insetsController get() = WindowInsetsControllerCompat(window, window.decorView)

    val overlayVisible: Boolean get() = !immersive

    /** System bars live entirely under the activity's control, never composed here. */
    fun applySystemUi(overlayVisible: Boolean) {
        immersive = !overlayVisible
        if (overlayVisible) {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    fun restoreSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        insetsController.show(WindowInsetsCompat.Type.systemBars())
        immersive = false
    }

    // Haptics are intentionally owned by the actionable composables that need them. A global
    // touch hook would also vibrate for passive reader taps, scroll gestures, and cancelled
    // touches, making the interface feel noisy and less responsive.

    // ---- physical volume overrides while the reader is foreground --------------------
    // V0.4.3: volume keys are reader navigation keys only when the Reading page is explicitly
    // fullscreen/immersive (chrome hidden). In that state every volume up/down event is consumed
    // so Android never changes device volume: DOWN moves to the next sentence, UP moves to the
    // previous sentence. Outside fullscreen the keys fall through to the normal system volume UI.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val volumeKey = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
        val readerActiveAndFullscreen = openBookId != null && immersive
        if (readerActiveAndFullscreen && volumeKey) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val ctrl = ReaderBridge.controller
                if (code == KeyEvent.KEYCODE_VOLUME_DOWN) ctrl?.nextSentence() else ctrl?.prevSentence()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    fun restoreVolumeConsumed() { }

    /** Select the fastest display mode that preserves the current resolution. */
    private fun preferHighestRefreshRate() {
        val display = window.decorView.display ?: return
        val current = display.mode
        val fastest = display.supportedModes
            .asSequence()
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: return
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = fastest.modeId
            preferredRefreshRate = fastest.refreshRate
        }
    }

    override fun onResume() {
        super.onResume()
        preferHighestRefreshRate()
    }

    /**
     * Releases the cached cover and illustration bitmaps when the system is short on memory.
     *
     * The covers are the app's largest memory consumer — a shelf of full-resolution covers is
     * tens of megabytes — and the cache is only a cache: every bitmap can be re-decoded from the
     * book file. When Android tells us memory is tight, the right move is to hand it back and
     * pay the small re-decode cost later, rather than let the process be killed.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            CoverImageLoader.clear()
            InlineImageLoader.clear()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4101)
        }
        // A newly created app task always starts at Library. Do not restore the reader from an
        // old playback-service cursor, a retained intent extra, or Android activity state after
        // the task was closed/swiped away. Explicit reader intents are handled only by
        // [onNewIntent] while this MainActivity instance is already alive.
        openBookId = null
        requestedReaderBookId.value = null
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        // v0.7.5: both system bars are fully transparent so whatever is directly beneath them —
        // the app's gradient backdrop, or the reader's top bar — shows through unchanged. Painting
        // a solid colour here was what made the status bar look like a mismatched strip above the
        // header: the backdrop has a violet bloom at the top, so no single flat colour can match it.
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Stop Android from painting its own contrast scrim over the transparent nav bar.
            window.isNavigationBarContrastEnforced = false
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent {
            GBookTheme {
                val density = LocalDensity.current
                // Keep G-Book's UI stable even when Android's system font size is very large.
                // Reader body size is still controlled by the in-app slider.
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1f)) {
                    AppHost(
                        activity = this,
                        onSetOpenBook = { id -> openBookId = id },
                        getOpenBookId = { openBookId },
                        requestedReaderBookId = requestedReaderBookId.value,
                        onReaderRequestConsumed = { requestedReaderBookId.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedBookFrom(intent)?.let { bookId ->
            openBookId = bookId
            requestedReaderBookId.value = bookId
        }
    }

    private fun requestedBookFrom(intent: Intent?): String? =
        intent?.getStringExtra(ReaderPlaybackService.EXTRA_BOOK_ID)
}

@Composable
private fun AppHost(
    activity: MainActivity,
    onSetOpenBook: (String?) -> Unit,
    getOpenBookId: () -> String?,
    requestedReaderBookId: String?,
    onReaderRequestConsumed: () -> Unit
) {
    val store = remember { GBookStore(activity.applicationContext) }
    var books by remember { mutableStateOf(store.books()) }
    // A background metadata migration can finish after the first snapshot was taken. Reload once
    // when it commits so the Library never keeps showing a placeholder author.
    val libraryRevision by store.libraryRevision.collectAsState()
    LaunchedEffect(libraryRevision) {
        if (libraryRevision > 0L) books = store.books()
    }
    var listView by remember { mutableStateOf(store.viewIsList()) }
    var recentSort by remember { mutableStateOf(store.sortIsRecent()) }
    var importBusy by remember { mutableStateOf(false) }
    // Backup and restore hold a progress indicator instead of freezing the screen: both stream
    // through SAF and run off the main thread, so large libraries stay responsive.
    var archiveBusy by remember { mutableStateOf(false) }
    var archiveProgress by remember { mutableStateOf(0 to 0) }
    val archiveScope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    // Book pending a review dialog for progress sharing (Feature 5).
    var reviewShareTarget by remember { mutableStateOf<Book?>(null) }
    // House-level destination (Library | Stats). Reader is pushed full-screen and never a tab.
    var houseTab by remember { mutableStateOf(Tab.Library) }

    // open book id drives which screen shows
    var openId by remember { mutableStateOf(getOpenBookId.invoke()) }
    LaunchedEffect(requestedReaderBookId, books) {
        if (requestedReaderBookId != null && books.any { it.id == requestedReaderBookId }) {
            activity.restoreSystemUi()
            store.saveLastReadBook(requestedReaderBookId)
            onSetOpenBook(requestedReaderBookId)
            openId = requestedReaderBookId
            onReaderRequestConsumed()
        }
    }
    val openBook = books.firstOrNull { it.id == openId }

    fun persist(next: List<Book>) { books = next; store.saveBooks(next) }

    fun updateBook(id: String, block: (Book) -> Book) {
        persist(books.map { if (it.id == id) block(it) else it })
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            // Capture the URI and ask the user which category the new book belongs to.
            pendingImportUri = uri
        }
        importBusy = false
    }

    // Category picker shown after a file is picked for import. The user chooses which
    // library tab the new book lives in, then the actual import runs on a background
    // thread and the book appears in the selected tab.
    pendingImportUri?.let { uri ->
        ImportCategoryDialog(
            onDismiss = { pendingImportUri = null },
            onSelect = { category ->
                pendingImportUri = null
                importBusy = true
                Thread {
                    // A malformed EPUB used to throw inside this thread, which left importBusy
                    // stuck on forever and made the Import button silently dead until restart.
                    // Everything is funnelled through runCatching so the flag always clears.
                    val outcome = runCatching {
                        store.importBookFrom(uri, category) { updated ->
                            // Cover download callback — post to main thread.
                            activity.runOnUiThread {
                                books = books.map { if (it.id == updated.id) updated else it }
                                store.saveBooks(books)
                            }
                        }
                    }
                    // Post the result back to the main thread for safe Compose state updates.
                    activity.runOnUiThread {
                        val imported = outcome.getOrNull()
                        if (imported != null) {
                            books = (books + imported).distinctBy { it.id }
                            store.saveBooks(books)
                            Toast.makeText(activity, "Added \"${imported.title}\"", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(
                                activity,
                                "That file could not be imported. G-Book reads EPUB files only.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        importBusy = false
                    }
                }.start()
            }
        )
    }

    // Review dialog (Feature 5): when sharing a Finished book, let the user write
    // a short review that gets baked into the share graphic.
    reviewShareTarget?.let { target ->
        ReviewDialog(
            book = target,
            onDismiss = { reviewShareTarget = null },
            onShare = { review, rating ->
                reviewShareTarget = null
                // Persist the rating whether or not the reader wrote a review, then share the
                // updated record so the preview and the exported PNG show the same stars.
                val updated = target.copy(
                    review = review?.takeIf { it.isNotBlank() }?.trim() ?: target.review,
                    rating = rating
                )
                persist(books.map { if (it.id == target.id) updated else it })
                shareProgress(activity, updated, review)
            }
        )
    }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        archiveBusy = true
        archiveScope.launch(Dispatchers.IO) {
            val saved = runCatching {
                activity.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                    store.exportFullBackup(output) { done, total ->
                        mainHandler.post { archiveProgress = done to total }
                    }
                } ?: error("Could not open the selected file.")
            }.isSuccess
            mainHandler.post {
                archiveBusy = false
                Toast.makeText(
                    activity,
                    if (saved) "Full backup saved." else "Backup could not be saved.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        archiveBusy = true
        archiveScope.launch(Dispatchers.IO) {
            val result = runCatching {
                // `use` closes both the SAF stream and the ZipInputStream wrapping it, even when
                // the archive is rejected halfway through.
                activity.contentResolver.openInputStream(uri)?.use { input ->
                    store.restoreFullBackup(input) { done, total ->
                        mainHandler.post { archiveProgress = done to total }
                    }
                } ?: error("Could not open the selected file. Check that it is a readable ZIP.")
            }
            mainHandler.post {
                archiveBusy = false
                result.onSuccess { summary ->
                    // Reload every surface that holds a snapshot: the Library list, the two view
                    // preferences restored from the archive, and the image caches keyed by the old
                    // absolute paths. Stats reads the same books list and session count.
                    books = store.books()
                    listView = store.viewIsList()
                    recentSort = store.sortIsRecent()
                    CoverImageLoader.clear()
                    InlineImageLoader.clear()
                    val message = when {
                        summary.books == 0 -> "No books were found in this backup."
                        summary.duplicates > 0 ->
                            "Restored ${summary.books} books and ${summary.files} files. Replaced ${summary.duplicates} existing entries."
                        else -> "Restored ${summary.books} books and ${summary.files} files."
                    }
                    Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
                }.onFailure { failure ->
                    val detail = failure.message?.takeIf { it.isNotBlank() }
                        ?: "The selected file could not be read."
                    Toast.makeText(activity, "Restore failed. $detail", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ----- READER / HOUSE ---------------------------------------------------------------
    // Animate only destination identity. Opening a book is a soft cross-dissolve: the reading
    // page grows slightly out of the tapped cover while the library recedes behind it, so there
    // is no blank frame while the book's text is still being parsed. Progress updates do not
    // restart this destination animation. Android's "Remove animations" setting makes it instant.
    val reduceMotion = rememberReduceMotion()
    AnimatedContent(
        targetState = openBook?.id,
        transitionSpec = {
            when {
                reduceMotion -> EnterTransition.None togetherWith ExitTransition.None
                // The reader must own the very first frame: fading it in let the app's dark
                // background show through before LoadingPage's paper appeared, which read as a
                // black flash. The loading screen already has its own short entrance animation,
                // so the destination itself comes in instantly while the library recedes behind.
                targetState != null ->
                    EnterTransition.None togetherWith GBookMotion.libraryRecedeOut()
                else ->
                    GBookMotion.libraryReturnIn() togetherWith GBookMotion.readerCloseOut()
            }
        },
        label = "readerDestination"
    ) { visibleBookId ->
        val visibleBook = books.firstOrNull { it.id == visibleBookId }
        if (visibleBook != null) {
            ReaderScreen(
                sourceBook = visibleBook,
                store = store,
                onProgressChange = { updated -> updateBook(updated.id) { updated } },
                onSystemUi = { overlayVisible ->
                    if (overlayVisible) activity.restoreSystemUi() else activity.applySystemUi(false)
                },
                onExitRequest = { updated ->
                    updateBook(updated.id) { updated }
                    // ReaderScreen's DisposableEffect already clears the bridge with an identity
                    // check; clearing it here too could wipe a newly opened reader's controller.
                    activity.restoreSystemUi()
                    onSetOpenBook(null)
                    openId = null
                    activity.restoreVolumeConsumed()
                }
            )
        } else {
            val query = searchQuery.trim()
            val orderedAll = if (recentSort) books.sortedByDescending { it.lastReadAt }
            else books.sortedBy { it.title.lowercase() }
            val ordered = if (query.isEmpty()) orderedAll else orderedAll.filter {
                it.title.contains(query, ignoreCase = true) || it.author.contains(query, ignoreCase = true)
            }

            Box(Modifier.fillMaxSize()) {
                GBookBackdropSurface()
                Column(Modifier.fillMaxSize()) {
                    HouseBrandRow()
                    AnimatedContent(
                        targetState = houseTab,
                        transitionSpec = {
                            val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                            GBookMotion.horizontalIn(direction) togetherWith
                                GBookMotion.horizontalOut(-direction)
                        },
                        label = "housePage"
                    ) { visibleTab ->
                        when (visibleTab) {
                            Tab.Library -> {
                                Column(Modifier.fillMaxSize()) {
                                    LibraryTopBar(
                                        query = searchQuery,
                                        searchOpen = searchOpen,
                                        onSearchOpenChange = { searchOpen = it },
                                        onQueryChange = { searchQuery = it },
                                        listView = listView,
                                        recentSort = recentSort,
                                        onToggleView = { listView = !listView; store.saveView(listView) },
                                        onSelectRecent = { recentSort = true; store.saveSort(true) },
                                        onSelectTitle = { recentSort = false; store.saveSort(false) }
                                    )
                                    LibraryScreen(
                                        books = ordered,
                                        listView = listView,
                                        onImport = {
                                            if (!importBusy) {
                                                importBusy = true
                                                importLauncher.launch(
                                                    arrayOf(
                                                        "application/epub+zip",
                                                        // Some providers report an EPUB as
                                                        // octet-stream; the extension check in
                                                        // GBookStore is the final EPUB-only filter.
                                                        "application/octet-stream"
                                                    )
                                                )
                                            }
                                        },
                                        onOpen = { book ->
                                            activity.restoreSystemUi()
                                            store.saveLastReadBook(book.id)
                                            onSetOpenBook(book.id)
                                            openId = book.id
                                        },
                                        onMoveCategory = { book, targetCategory ->
                                            updateBook(book.id) {
                                                // Auto-status linking: moving to Finished marks the
                                                // book as finished; moving away unmarks it.
                                                val nowFinished = targetCategory == BookCategory.Finished
                                                it.copy(
                                                    category = targetCategory,
                                                    finished = nowFinished,
                                                    lastReadAt = if (nowFinished) it.lastReadAt else System.currentTimeMillis()
                                                )
                                            }
                                        },
                                        onRemove = { book ->
                                            store.remove(book)
                                            persist(books.filterNot { it.id == book.id })
                                        },
                                        onShare = { book ->
                                            if (bookIsComplete(book)) {
                                                // Finished books: show the review dialog before sharing.
                                                reviewShareTarget = book
                                            } else {
                                                shareProgress(activity, book)
                                            }
                                        }
                                    )
                                }
                            }
                            Tab.Stats -> StatsScreen(
                                books = books,
                                store = store,
                                archiveBusy = archiveBusy,
                                archiveProgress = archiveProgress,
                                onBackup = { backupLauncher.launch("gbook-backup-${LocalDate.now()}.zip") },
                                onRestore = {
                                    restoreLauncher.launch(
                                        arrayOf("application/zip", "application/octet-stream", "*/*")
                                    )
                                }
                            )
                            Tab.Reader -> Unit
                        }
                    }
                }
                HouseTabBar(
                    current = houseTab,
                    lastReadBook = books.firstOrNull { store.lastReadBookId()?.let { id -> it.id == id } == true },
                    onSelect = { houseTab = it },
                    onOpenLastRead = { book ->
                        activity.restoreSystemUi()
                        store.saveLastReadBook(book.id)
                        onSetOpenBook(book.id)
                        openId = book.id
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

/** Home glyph / library glyph for the house tab bar (hand-drawn to avoid the extended icon set). */
private val LibraryGlyph: ImageVector by lazy {
    ImageVector.Builder(name = "HouseLibrary", defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f).apply {
        // tiny open book
        path(fill = SolidColor(Color.Black)) {
            moveTo(2f, 5f)
            lineTo(4.5f, 3.4f); quadTo(6.2f, 2.6f, 9f, 4.2f); lineTo(9f, 19f);
            quadTo(6.2f, 17.4f, 4.5f, 17.8f); lineTo(2f, 19f); close()
            moveTo(13f, 4.2f); quadTo(15.8f, 2.6f, 19.5f, 3.4f); lineTo(22f, 5f); lineTo(22f, 19f);
            lineTo(19.5f, 17.8f); quadTo(17.8f, 17.4f, 15f, 19f); lineTo(15f, 4.2f); close()
            // book spine
            moveTo(11f, 4.5f); lineTo(13f, 4.5f); lineTo(13f, 19f); lineTo(11f, 19f); close()
        }
    }.build()
}

/** Stats glyph (three short bars) for the house tab bar. */
private val StatsGlyph: ImageVector by lazy {
    ImageVector.Builder(name = "StatsBars", defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(5f, 20f); lineTo(5f, 14f); lineTo(8f, 14f); lineTo(8f, 20f); close()
            moveTo(10f, 20f); lineTo(10f, 9f); lineTo(13f, 9f); lineTo(13f, 20f); close()
            moveTo(15f, 20f); lineTo(15f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); close()
        }
    }.build()
}

/** Play/keep-reading glyph (rounded play button) for the central Read tab. */
private val ReadGlyph: ImageVector by lazy {
    ImageVector.Builder(name = "HouseRead", defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f).apply {
        // rounded-square play button: squircle outline + center triangle.
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 2f)
            quadTo(21f, 2f, 22f, 12f)
            quadTo(23f, 22f, 12f, 22f)
            quadTo(2f, 22f, 2f, 12f)
            quadTo(2f, 2f, 12f, 2f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(10f, 8f)
            lineTo(10f, 16f)
            lineTo(16.5f, 12f)
            close()
        }
    }.build()
}

/**
 * Bottom house bar: Library (left) · Read (center) · Stats (right). The Read tab is a jump
 * action — it re-opens the last book the user was reading (see [onOpenLastRead]) rather than
 * acting as a persistent destination.
 *
 * v0.7.5: floating capsule instead of a full-bleed strip. The bar is inset from every screen
 * edge, sits on a raised gradient surface with a violet-tinted shadow, and gives the active tab
 * its own accent pill so the current location is obvious at a glance (colour alone would be too
 * subtle for a low-vision reader). Labels stay visible at all times rather than collapsing to
 * icons when unselected.
 */
@Composable
private fun HouseTabBar(
    current: Tab,
    lastReadBook: Book?,
    onSelect: (Tab) -> Unit,
    onOpenLastRead: (Book) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val capsule = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Clear the gesture/navigation bar, then float above the screen edge.
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 20.dp,
                    shape = capsule,
                    clip = false,
                    ambientColor = Color.Black,
                    spotColor = accent.copy(alpha = 0.30f)
                )
                .clip(capsule)
                // Deepest tier: the floating capsule matches the brand strip at the top while
                // the content area behind it stays one shade brighter.
                .background(GBookColors.ChromeBlack)
                .border(1.dp, GBookColors.Accent.copy(alpha = 0.16f), capsule)
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HouseItem("Library", LibraryGlyph, current == Tab.Library) { onSelect(Tab.Library) }
            // Center “Read” action: no tab highlight, just re-opens the last book when present.
            HouseItem(
                label = "Read",
                glyph = ReadGlyph,
                active = false,
                primary = true,
                enabled = lastReadBook != null,
                contentDescription = lastReadBook?.let { "Continue ${it.title}" } ?: "Read"
            ) {
                lastReadBook?.let(onOpenLastRead)
            }
            HouseItem("Stats", StatsGlyph, current == Tab.Stats) { onSelect(Tab.Stats) }
        }
    }
}

/** One tappable tab: a glyph over a label, highlighted in the accent when selected. */
@Composable
private fun HouseItem(
    label: String,
    glyph: ImageVector,
    active: Boolean,
    enabled: Boolean = true,
    primary: Boolean = false,
    contentDescription: String? = null,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = Color(0xFF8A7D90)
    // Tab switches get the firmer "toggle" click; the primary Read action gets a medium knock.
    val hapticClick = rememberHapticAction(
        if (primary) HapticStyle.Medium else HapticStyle.Toggle,
        onClick
    )
    val pillColor by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = GBookMotion.quick(),
        label = "navPill"
    )
    val contentColor = when {
        !enabled -> muted.copy(alpha = 0.45f)
        active || primary -> accent
        else -> muted
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(pillColor)
            .clickable(enabled = enabled, onClick = hapticClick)
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .then(
                    if (primary) {
                        Modifier.background(accent.copy(alpha = if (enabled) 0.16f else 0.07f), CircleShape)
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = glyph,
                contentDescription = contentDescription ?: label,
                tint = contentColor,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            // A longer label wraps instead of being cut to "Librar...".
            maxLines = 2,
            color = contentColor
        )
    }
}

/**
 * Centered G-Book brand strip shown at the top of the Library and Stats pages only. The
 * Reader returns from [AppHost] before this row is ever reached, so reading stays uncluttered.
 */
@Composable
private fun HouseBrandRow() {
    Row(
        Modifier
            .fillMaxWidth()
            // Keep the brand clear of the status bar: this is the topmost element under
            // edge-to-edge insets, so it needs top system-bar padding or the logo gets clipped.
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The logo tile already draws the "G", so the wordmark begins with the hyphen and the two
        // must sit flush — the previous 8dp spacer made the bar read as "[G] -Book", two separate
        // elements rather than one word. Verified at 1:1: at zero gap the hyphen's own left side
        // bearing is exactly enough, and any negative offset starts to overlap the tile border.
        Box(
            Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(7.dp))
        ) {
            Image(
                painter = painterResource(id.gerry.gbook.R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(26.dp)
            )
        }
        Text(
            "-Book",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = GBookColors.Accent,
            // The brand lockup must stay whole. Clip rather than ellipsize so a large system
            // font can never turn "-Book" into "-B...".
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}

/**
 * Dialog shown after a file is picked for import. The user chooses which
 * library category the new book belongs to before parsing begins.
 * Defaults to [BookCategory.CurrentlyReading] ("Reading"), the most common destination.
 */
@Composable
private fun ImportCategoryDialog(
    onDismiss: () -> Unit,
    onSelect: (BookCategory) -> Unit
) {
    var selected by remember { mutableStateOf(BookCategory.CurrentlyReading) }
    GBookDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Where should this book go?",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column {
                BookCategory.entries.forEach { category ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected == category)
                                    MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .clickable(onClick = rememberHapticAction(HapticStyle.Toggle) {
                                selected = category
                            })
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (category) {
                                BookCategory.CurrentlyReading -> ReadGlyph
                                BookCategory.WantToRead -> LibraryGlyph
                                BookCategory.Finished -> StatsGlyph
                            },
                            contentDescription = null,
                            tint = if (selected == category)
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            category.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected == category) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 2,
                            softWrap = true
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = rememberHapticAction(HapticStyle.Medium) { onSelect(selected) }) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = rememberLightHapticAction(onDismiss)) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Dialog for rating and reviewing a finished book before sharing it.
 *
 * The star row sits directly above the review box so the two pieces of the review are entered in
 * one place. Both the rating and the review text are baked into the share graphic and saved on the
 * book, so the next share starts from the same values.
 */
@Composable
private fun ReviewDialog(
    book: Book,
    onDismiss: () -> Unit,
    onShare: (String?, Float?) -> Unit
) {
    var reviewText by remember { mutableStateOf(book.review.orEmpty()) }
    var rating by remember { mutableStateOf(book.rating) }
    GBookDialog(
        onDismissRequest = onDismiss,
        // Dialog type is deliberately NOT the page-heading scale. AlertDialog's title uses
        // `titleLarge`, which v0.7.5 raised to 26sp for page headings. Inside a phone-width dialog
        // that wrapped "Share your review" onto two lines and made the whole sheet look like a
        // splash screen. These are the app's standard body sizes instead: a dialog is a form, not
        // a heading, and it should read at the same weight as the rest of the UI.
        title = {
            Text(
                "Rate and review",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column {
                Text(
                    "How was \"${book.title}\"? Tap or drag across the stars for half-star steps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                RatingBar(rating = rating, onChange = { rating = it })
                Spacer(Modifier.height(12.dp))
                TextField(
                    value = reviewText,
                    onValueChange = { reviewText = it },
                    placeholder = {
                        Text(
                            "Write your review",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6
                )
            }
        },
        // Three actions do not fit on one line at the enlarged v0.7.5 type scale: AlertDialog's
        // button row would clip "Skip review" to "Skip Revie" because the two dismiss buttons
        // were laid out end-to-end beside Share. Stacking them in a full-width column gives each
        // label the whole dialog width, so nothing can truncate regardless of font scale.
        confirmButton = {
            Column(Modifier.fillMaxWidth()) {
                Button(
                    onClick = rememberHapticAction(HapticStyle.Medium) {
                        onShare(reviewText.takeIf { it.isNotBlank() }, rating)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Share", maxLines = 1)
                }
                TextButton(
                    onClick = rememberLightHapticAction { onShare(null, rating) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Skip review", maxLines = 1)
                }
                TextButton(
                    onClick = rememberLightHapticAction(onDismiss),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel", maxLines = 1)
                }
            }
        },
        dismissButton = null
    )
}
