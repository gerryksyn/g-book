package id.gerry.gbook.ui.reader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import id.gerry.gbook.Book
import id.gerry.gbook.BookCategory
import id.gerry.gbook.ChapterTitles
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.GBookStore
import id.gerry.gbook.MainActivity
import android.widget.RemoteViews
import id.gerry.gbook.R
import id.gerry.gbook.chapterSummary
import id.gerry.gbook.readingProgress
import id.gerry.gbook.semantics
import id.gerry.gbook.splitParagraphs
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Foreground TTS player for the reader. Keeping the TextToSpeech engine in this service lets
 * playback continue while the phone screen is off or the app is backgrounded, while the Compose
 * reader simply observes [state] and sends media-style commands.
 */
class ReaderPlaybackService : Service() {

    private val binder = LocalBinder()
    private lateinit var store: GBookStore
    private lateinit var engine: TtsEngine
    private lateinit var mediaSession: MediaSessionCompat
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    /**
     * One background thread for text reads, cursor writes and cover decodes.
     *
     * Those operations used to run in onStartCommand and once per spoken sentence on Main. A large
     * EPUB or a synchronous preferences commit could stall the UI for seconds. Results are posted
     * back to Main, where the rest of the service state is mutated in a single serialized looper.
     */
    private val background = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "gbook-playback-io").apply { isDaemon = true }
    }

    /** Collapses rapid transport taps before they reach the engine. */
    private val taps = TtsPipeline.create()

    private val audioManager: AudioManager by lazy {
        getSystemService(AudioManager::class.java)
    }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
        ) {
            handler.post { pause() }
        }
    }
    private var focusRequest: AudioFocusRequest? = null
    private var audioFocusHeld = false
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Unplugging a headset must stop speech, not keep reading to a speaker.
            pause()
        }
    }

    private var book: Book? = null
    private var paragraphs: List<String> = emptyList()
    private var sentenceIndex = SentenceIndex(emptyList())
    private var activeSentence = -1
    private var utteranceGeneration = 0L
    private var activeUtteranceId: String? = null
    private var pendingSentenceUntilReady: Int? = null
    private var sessionStartMs = 0L
    /** Discards background persistence results that a newer sentence has already superseded. */
    private var persistToken = 0L

    inner class LocalBinder : Binder() {
        fun service(): ReaderPlaybackService = this@ReaderPlaybackService
    }

    override fun onCreate() {
        super.onCreate()
        store = GBookStore(applicationContext)
        engine = TtsEngine(applicationContext)
        background.execute {
            val saved = runCatching { store.ttsSettings() }.getOrNull()
            handler.post {
                if (saved != null) applyTts(saved.voiceName, saved.rate, saved.pitch)
            }
        }
        engine.listener = object : TtsEngine.Listener {
            override fun onSpeechStart() {
                if (sessionStartMs == 0L) sessionStartMs = System.currentTimeMillis()
                setSpeaking(true)
            }

            override fun onUtteranceDone(utteranceId: String) {
                // Manual previous/next and double-tap use QUEUE_FLUSH. Android can deliver a
                // delayed completion callback for the replaced sentence, so only the latest
                // issued utterance may advance playback.
                if (utteranceId != activeUtteranceId) return
                activeUtteranceId = null
                val next = activeSentence + 1
                if (next in 0 until sentenceIndex.size) speakSentence(next) else stopPlayback(clearSentence = true)
            }

            override fun onError(what: String) {
                Companion.state.value = Companion.state.value.copy(engineError = what, speaking = false)
                stopForeground(STOP_FOREGROUND_DETACH)
            }

            override fun onReadyChanged(ready: Boolean) {
                publishState(Companion.state.value.speaking)
                if (ready) pendingSentenceUntilReady?.let { speakSentence(it) }
            }
        }
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GBook:ReaderPlayback").apply {
                setReferenceCounted(false)
            }
        mediaSession = MediaSessionCompat(applicationContext, "GBookReader").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = playPause()
                override fun onPause() = pause()
                override fun onSkipToNext() = nextSentence()
                override fun onSkipToPrevious() = prevSentence()
            })
            isActive = true
        }
        createNotificationChannel()
        runCatching {
            applicationContext.registerReceiver(
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LOAD -> loadBook(intent.getStringExtra(EXTRA_BOOK_ID), intent.getIntExtra(EXTRA_START_SENTENCE, -1))
            ACTION_PLAY_SENTENCE ->
                loadBook(intent.getStringExtra(EXTRA_BOOK_ID), intent.getIntExtra(EXTRA_START_SENTENCE, -1)) {
                    speakSentence(activeSentence.coerceAtLeast(0))
                }
            ACTION_SEEK_SENTENCE -> {
                val target = intent.getIntExtra(EXTRA_START_SENTENCE, -1)
                loadBook(intent.getStringExtra(EXTRA_BOOK_ID), target) { seekToSentence(target) }
            }
            ACTION_PLAY_PAUSE -> playPause()
            ACTION_NEXT -> nextSentence()
            ACTION_PREV -> prevSentence()
            ACTION_STOP -> stopPlayback(clearSentence = false)
        }
        return START_STICKY
    }

    /**
     * Reads and parses the book on the background thread, then publishes the cursor on Main.
     *
     * A deleted or replaced book is rejected before it can become the active playback source, and
     * an empty/corrupt text file falls back to one blank paragraph instead of an empty index.
     */
    fun loadBook(bookId: String?, startSentence: Int = -1, afterLoad: (() -> Unit)? = null) {
        engine.prefetch()
        background.execute {
            val loaded: Triple<Book, List<String>, SentenceIndex>? = runCatching {
                val all = store.books()
                val next = all.firstOrNull { it.id == bookId } ?: return@runCatching null
                val split = splitParagraphs(store.text(next)).ifEmpty { listOf(" ") }
                Triple(next, split, buildSentenceIndex(split, next.semantics().styles))
            }.getOrNull()
            handler.post {
                if (loaded == null) {
                    if (book?.id == bookId) stopPlayback(clearSentence = true)
                    return@post
                }
                val (nextBook, split, index) = loaded
                book = nextBook
                paragraphs = split
                sentenceIndex = index
                activeSentence = startSentence.takeIf { it in 0 until index.size }
                    ?: nextBook.currentSentence.takeIf { it in 0 until index.size }
                    ?: index.firstSentenceOf(nextBook.currentParagraph.coerceAtLeast(0)).takeIf { it >= 0 }
                    ?: 0
                activeUtteranceId = null
                pendingSentenceUntilReady = null
                publishState(false)
                updateMediaSession(false)
                afterLoad?.invoke()
            }
        }
    }

    fun applyTts(voiceName: String?, rate: Float, pitch: Float) {
        engine.selectVoice(voiceName)
        engine.setSpeechParams(rate.coerceIn(0.5f, 2f), pitch.coerceIn(0.5f, 2f))
    }

    fun playPause() {
        if (!taps.allowTap("playPause")) return
        if (Companion.state.value.speaking) pause() else speakSentence(activeSentence.coerceAtLeast(0))
    }

    fun pause() = stopPlayback(clearSentence = false)

    /**
     * Move the paused playback cursor without speaking. Chapter navigation uses this so the next
     * Play action begins at the selected heading rather than resuming the previous chapter.
     */
    fun seekToSentence(global: Int) {
        val safe = taps.safeIndex(global, sentenceIndex.size) ?: return
        if (Companion.state.value.speaking || activeUtteranceId != null || pendingSentenceUntilReady != null) {
            stopPlayback(clearSentence = false)
        }
        val sentence = sentenceIndex.sentences.getOrNull(safe) ?: return
        val sourceBook = book ?: return
        activeSentence = safe
        activeUtteranceId = null
        pendingSentenceUntilReady = null
        persistActivePosition(sourceBook, sentence)
        publishState(false)
        updateMediaSession(false)
    }

    fun nextSentence() {
        if (taps.allowTap("next")) stepSentence(+1)
    }

    fun prevSentence() {
        if (taps.allowTap("prev")) stepSentence(-1)
    }

    private fun stepSentence(delta: Int) {
        if (sentenceIndex.size <= 0) return
        val base = activeSentence.takeIf { it in 0 until sentenceIndex.size } ?: 0
        speakSentence((base + delta).coerceIn(0, sentenceIndex.size - 1))
    }

    fun speakSentence(global: Int) {
        // Every index comes from an intent or a stale callback; validate before any state write.
        val safe = taps.safeIndex(global, sentenceIndex.size) ?: return
        val sentence = sentenceIndex.sentences[safe]
        val sourceBook = book ?: return
        activeSentence = safe
        persistActivePosition(sourceBook, sentence)
        publishState(engine.ready)
        updateMediaSession(engine.ready)
        if (!engine.ready) {
            pendingSentenceUntilReady = safe
            return
        }
        pendingSentenceUntilReady = null
        requestAudioFocus()
        startForeground(NOTIFICATION_ID, buildNotification(true, cachedCover(sourceBook.coverPath)))
        acquirePlaybackWakeLock()
        activeUtteranceId = "${++utteranceGeneration}:$safe"
        engine.speak(sentence.text, activeUtteranceId!!)
    }

    private fun cachedCover(path: String?): Bitmap? =
        CoverImageLoader.cached(path, NOTIFICATION_COVER_TARGET_PX)

    private fun requestAudioFocus() {
        if (audioFocusHeld) return
        audioFocusHeld = true
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(focusListener)
                    .build()
                focusRequest = request
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    focusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        if (!audioFocusHeld) return
        audioFocusHeld = false
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                focusRequest?.let { @Suppress("DEPRECATION") audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION") audioManager.abandonAudioFocus(focusListener)
            }
        }
        focusRequest = null
    }

    private fun stopPlayback(clearSentence: Boolean) {
        activeUtteranceId = null
        pendingSentenceUntilReady = null
        engine.stop()
        abandonAudioFocus()
        releasePlaybackWakeLock()
        foldListeningTime()
        if (clearSentence) {
            activeSentence = -1
        }
        publishState(false)
        updateMediaSession(false)
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH) else @Suppress("DEPRECATION") stopForeground(false)
        val b = book
        if (clearSentence || b == null) stopSelf()
    }

    private fun setSpeaking(speaking: Boolean) {
        if (speaking) acquirePlaybackWakeLock() else releasePlaybackWakeLock()
        publishState(speaking)
        updateMediaSession(speaking)
    }

    private fun acquirePlaybackWakeLock() {
        val lock = wakeLock ?: return
        if (!lock.isHeld) {
            // Acquired WITH a timeout. The lock is normally released as soon as playback pauses,
            // but an unbounded PARTIAL_WAKE_LOCK that is somehow never released keeps the CPU
            // awake with the screen off and drains the battery. Ten minutes is far longer than any
            // reading session between pauses, so it never fires in normal use.
            runCatching { lock.acquire(WAKE_LOCK_TIMEOUT_MS) }
        }
    }

    private fun releasePlaybackWakeLock() {
        val lock = wakeLock ?: return
        if (lock.isHeld) runCatching { lock.release() }
    }

    private fun publishState(speaking: Boolean) {
        val sentence = sentenceIndex.sentences.getOrNull(activeSentence)
        val sourceBook = book
        val activeParagraph = sentence?.paraIndex ?: sourceBook?.currentParagraph ?: 0
        val progress = sourceBook?.let {
            readingProgress(it, activeParagraph, paragraphs.size, it.finished)
        }
        Companion.state.value = PlaybackUiState(
            bookId = sourceBook?.id,
            bookTitle = sourceBook?.title.orEmpty(),
            coverPath = sourceBook?.coverPath,
            currentChapter = progress?.chapterTitle ?: "Beginning",
            chapterNumber = progress?.chapterNumber ?: 1,
            chapterCount = progress?.chapterCount ?: 1,
            progressPercent = progress?.percent ?: 0,
            progressFraction = progress?.fraction ?: 0f,
            activeSentence = activeSentence,
            activeParagraph = sentence?.paraIndex ?: -1,
            speaking = speaking,
            engineReady = engine.ready,
            engineError = Companion.state.value.engineError
        )
        if (speaking) notifyPlayback()
    }

    /** Records a listening session off Main, then applies the merged book on Main. */
    private fun foldListeningTime() {
        val start = sessionStartMs
        val b = book ?: return
        if (start <= 0L) return
        sessionStartMs = 0L
        val now = System.currentTimeMillis()
        val activePara = sentenceIndex.sentences.getOrNull(activeSentence)?.paraIndex ?: b.currentParagraph
        val atEnd = activePara >= paragraphs.lastIndex
        val candidate = b.copy(
            currentParagraph = activePara.coerceAtLeast(0),
            currentSentence = activeSentence,
            paragraphScrollOffset = if (activePara == b.currentParagraph) b.paragraphScrollOffset else 0,
            finished = atEnd,
            category = if (atEnd) BookCategory.Finished else b.category
        )
        val token = ++persistToken
        background.execute {
            val updated = runCatching {
                val merged = store.recordListeningSession(candidate, now - start, now)
                store.saveBooks(store.books().map { if (it.id == merged.id) merged else it })
                merged
            }.getOrNull()
            handler.post {
                if (token == persistToken && updated != null && book?.id == updated.id) book = updated
            }
        }
    }

    /** Save each sentence jump immediately so process death cannot lose the last spoken row. */
    private fun persistActivePosition(source: Book, sentence: Sentence) {
        val token = ++persistToken
        val index = activeSentence
        val count = paragraphs.size
        background.execute {
            val updated = runCatching {
                store.persistTtsPosition(
                    fallback = source,
                    currentParagraph = sentence.paraIndex,
                    currentSentence = index,
                    paragraphCount = count
                )
            }.getOrNull()
            handler.post {
                if (token == persistToken && updated != null && book?.id == updated.id) book = updated
            }
        }
    }

    private fun updateMediaSession(speaking: Boolean) {
        val state = if (speaking) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(state, activeSentence.toLong().coerceAtLeast(0), 1f)
                .build()
        )
        updateMediaMetadata()
    }

    /**
     * Publishes the book and chapter to the media session.
     *
     * Without this the session carries no metadata at all, and every surface that renders the
     * media session — the system media player, the lock screen, a car or Bluetooth display —
     * falls back to its own placeholder. "Unknown" on the chapter line is exactly that
     * placeholder: the session was silent about the chapter, so there was nothing to show.
     *
     * The subtitle is the compact chapter identifier (see [compactChapterLabel]), so those
     * surfaces show "10" rather than a repeated "Chapter 10 of 24".
     */
    private fun updateMediaMetadata() {
        val source = book ?: return
        val playback = Companion.state.value
        fun publish(cover: Bitmap?) {
            val builder = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, source.title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, source.title)
                .putString(
                    MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE,
                    compactChapterLabel(playback.currentChapter, playback.chapterNumber)
                )
                .putString(
                    MediaMetadataCompat.METADATA_KEY_DISPLAY_DESCRIPTION,
                    chapterSummary(playback.currentChapter, playback.chapterCount)
                )
            if (cover != null) builder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, cover)
            mediaSession.setMetadata(builder.build())
        }
        val cached = cachedCover(source.coverPath)
        if (cached != null) {
            publish(cached)
        } else {
            background.execute {
                val cover = runCatching { loadCoverBitmap(source.coverPath) }.getOrNull()
                handler.post { if (book?.id == source.id) publish(cover) }
            }
        }
    }

    private fun notifyPlayback() {
        val source = book ?: return
        fun publish(cover: Bitmap?) {
            if (Companion.state.value.speaking && book?.id == source.id) {
                (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                    .notify(NOTIFICATION_ID, buildNotification(true, cover))
            }
        }
        val cached = cachedCover(source.coverPath)
        if (cached != null) {
            publish(cached)
        } else {
            background.execute {
                val cover = runCatching { loadCoverBitmap(source.coverPath) }.getOrNull()
                handler.post { publish(cover) }
            }
        }
    }

    private fun buildNotification(speaking: Boolean, cover: Bitmap?): Notification {
        val title = book?.title ?: "G-Book"
        val playback = Companion.state.value
        // The chapter row shows the authored title, never a sequential index: front matter used
        // to make those numbers disagree with the printed book. The count stays on the progress
        // row, alongside the percentage.
        val chapter = compactChapterLabel(
            authored = playback.currentChapter,
            number = playback.chapterNumber
        )
        val progressText = "${chapterSummary(chapter, playback.chapterCount)} · ${playback.progressPercent}%"
        val openReaderIntent = Intent(this, MainActivity::class.java).apply {
            book?.id?.let { putExtra(EXTRA_BOOK_ID, it) }
        }
        val openIntent = PendingIntent.getActivity(
            this, 0, openReaderIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val prev = servicePendingIntent(ACTION_PREV, 1)
        val playPause = servicePendingIntent(ACTION_PLAY_PAUSE, 2)
        val next = servicePendingIntent(ACTION_NEXT, 3)
        val playPauseIcon = if (speaking) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseLabel = if (speaking) "Pause" else "Play"

        // Custom layout instead of the stock media template.
        //
        // The stock template gives the title and the text one line each and ellipsises them, so
        // "The Silent Patient" became "The Silent Patie…" and "Chapter Eighteen" became
        // "Chapter Eighte…". Worse, the percentage used to be appended to the chapter string
        // ("Chapter Eighteen · 42%"), which ate the chapter's line budget before the shade even
        // got to truncate it.
        //
        // The custom layout gives the title and the chapter two lines each with marquee overflow,
        // and moves the percentage to its own row. MediaStyle still supplies the artwork and the
        // transport controls; only the text block is ours.
        val contentView = RemoteViews(packageName, R.layout.notification_gbook_reader).apply {
            setTextViewText(R.id.gbook_notif_title, title)
            setTextViewText(R.id.gbook_notif_chapter, chapter)
            setTextViewText(R.id.gbook_notif_progress, progressText)
            // Marquee only animates on a focused view, so the title is made focusable.
            setBoolean(R.id.gbook_notif_title, "setFocusable", true)
            setBoolean(R.id.gbook_notif_chapter, "setFocusable", true)
        }
        val bigView = contentView

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(chapter)
            .setSubText(progressText)
            .setCustomContentView(contentView)
            .setCustomBigContentView(bigView)
            .setLargeIcon(cover)
            .setContentIntent(openIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(speaking)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous sentence", prev)
            .addAction(playPauseIcon, playPauseLabel, playPause)
            .addAction(android.R.drawable.ic_media_next, "Next sentence", next)
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, ReaderPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun loadCoverBitmap(path: String?): Bitmap? =
        CoverImageLoader.load(path, NOTIFICATION_COVER_TARGET_PX)

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "G-Book playback", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Reader text-to-speech playback controls"
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        runCatching { applicationContext.unregisterReceiver(noisyReceiver) }
        abandonAudioFocus()
        foldListeningTime()
        releasePlaybackWakeLock()
        handler.removeCallbacksAndMessages(null)
        // Engine shutdown is posted to its own thread, never executed here: a dead engine used to
        // block onDestroy on Main while shutdown waited on the binder.
        engine.release()
        background.execute { runCatching { mediaSession.release() } }
        background.shutdown()
        Companion.state.value = PlaybackUiState()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "gbook_reader_playback"
        private const val NOTIFICATION_ID = 4101

        /**
         * Target width for the cover shown as the notification's album art.
         *
         * The notification's large icon is a small square on the shade, so a full-resolution
         * cover was being decoded (megabytes) and then scaled down to something barely larger
         * than a thumbnail. 256 px is ample and costs a fraction of the memory.
         */
        private const val NOTIFICATION_COVER_TARGET_PX = 256

        /** Safety timeout on the playback wake lock, in milliseconds. */
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L

        const val ACTION_LOAD = "id.gerry.gbook.reader.LOAD"
        const val ACTION_PLAY_SENTENCE = "id.gerry.gbook.reader.PLAY_SENTENCE"
        const val ACTION_SEEK_SENTENCE = "id.gerry.gbook.reader.SEEK_SENTENCE"
        const val ACTION_PLAY_PAUSE = "id.gerry.gbook.reader.PLAY_PAUSE"
        const val ACTION_NEXT = "id.gerry.gbook.reader.NEXT"
        const val ACTION_PREV = "id.gerry.gbook.reader.PREV"
        const val ACTION_STOP = "id.gerry.gbook.reader.STOP"
        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_START_SENTENCE = "start_sentence"

        val state: MutableStateFlow<PlaybackUiState> = MutableStateFlow(PlaybackUiState())

        fun intent(context: Context, action: String, bookId: String? = null, startSentence: Int = -1): Intent =
            Intent(context, ReaderPlaybackService::class.java).setAction(action).apply {
                if (bookId != null) putExtra(EXTRA_BOOK_ID, bookId)
                if (startSentence >= 0) putExtra(EXTRA_START_SENTENCE, startSentence)
            }
    }
}

/**
 * Chapter label for the media notification and lock screen: the authored title, unchanged.
 *
 * The old version reduced "Chapter 10" to "10". A sequential index was misleading whenever the
 * source TOC contained front matter, so the notification now shows the same clean title as the
 * reader, Stats and the share cards. The [number] parameter is kept for source compatibility with
 * callers that still have it, but is never used to fabricate a label.
 *
 * Declared top-level (not a service member) so it can be unit-tested without starting a Service.
 */
internal fun compactChapterLabel(authored: String, number: Int): String {
    val cleaned = ChapterTitles.clean(authored)
    return cleaned.ifBlank { "Reading" }
}

data class PlaybackUiState(
    val bookId: String? = null,
    val bookTitle: String = "",
    val coverPath: String? = null,
    val currentChapter: String = "Beginning",
    val chapterNumber: Int = 1,
    val chapterCount: Int = 1,
    val progressPercent: Int = 0,
    val progressFraction: Float = 0f,
    val activeSentence: Int = -1,
    val activeParagraph: Int = -1,
    val speaking: Boolean = false,
    val engineReady: Boolean = false,
    val engineError: String? = null
)
