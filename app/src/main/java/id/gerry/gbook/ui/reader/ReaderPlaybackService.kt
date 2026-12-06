package id.gerry.gbook.ui.reader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.GBookStore
import id.gerry.gbook.MainActivity
import android.widget.RemoteViews
import id.gerry.gbook.R
import id.gerry.gbook.readingProgress
import id.gerry.gbook.splitParagraphs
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
     * Polls the TTS engine until it reports ready.
     *
     * The poll is bounded: without a limit, an engine that never becomes ready (a device with no
     * installed voice, a vendor TTS service that hangs) would leave this Runnable re-posting
     * itself every 100 ms for the whole life of the service — a permanent 10 Hz wake-up that
     * drains the battery and keeps the service alive. After [READINESS_PROBE_TIMEOUT_MS] the
     * probe gives up and the engine's own error path takes over.
     */
    private var readinessProbeAttempts = 0
    private val readinessProbe = object : Runnable {
        override fun run() {
            publishState(Companion.state.value.speaking)
            if (!engine.ready) {
                if (readinessProbeAttempts++ < READINESS_PROBE_TIMEOUT_MS / 100) {
                    handler.postDelayed(this, 100)
                }
            } else {
                pendingSentenceUntilReady?.let { speakSentence(it) }
            }
        }
    }

    private var book: Book? = null
    private var paragraphs: List<String> = emptyList()
    private var sentenceIndex = SentenceIndex(emptyList())
    private var activeSentence = -1
    private var activeRangeStart = -1
    private var activeRangeEnd = -1
    private var utteranceGeneration = 0L
    private var activeUtteranceId: String? = null
    private var pendingSentenceUntilReady: Int? = null
    private var sessionStartMs = 0L

    inner class LocalBinder : Binder() {
        fun service(): ReaderPlaybackService = this@ReaderPlaybackService
    }

    override fun onCreate() {
        super.onCreate()
        store = GBookStore(applicationContext)
        engine = TtsEngine(applicationContext)
        val savedTts = store.ttsSettings()
        engine.selectVoice(savedTts.voiceName)
        engine.setSpeechParams(savedTts.rate, savedTts.pitch)
        engine.listener = object : TtsEngine.Listener {
            override fun onSpeechStart() {
                if (sessionStartMs == 0L) sessionStartMs = System.currentTimeMillis()
                setSpeaking(true)
            }

            override fun onRangeStart(utteranceId: String, start: Int, end: Int) {
                if (utteranceId == activeUtteranceId) {
                    activeRangeStart = start
                    activeRangeEnd = end
                    publishState(true)
                }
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
        }
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GBook:ReaderPlayback").apply {
                setReferenceCounted(false)
            }
        mediaSession = MediaSessionCompat(this, "GBookReader").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = playPause()
                override fun onPause() = pause()
                override fun onSkipToNext() = nextSentence()
                override fun onSkipToPrevious() = prevSentence()
            })
            isActive = true
        }
        createNotificationChannel()
        handler.post(readinessProbe)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LOAD -> loadBook(intent.getStringExtra(EXTRA_BOOK_ID), intent.getIntExtra(EXTRA_START_SENTENCE, -1))
            ACTION_PLAY_SENTENCE -> {
                loadBook(intent.getStringExtra(EXTRA_BOOK_ID), intent.getIntExtra(EXTRA_START_SENTENCE, -1))
                speakSentence(activeSentence.coerceAtLeast(0))
            }
            ACTION_SEEK_SENTENCE -> {
                val target = intent.getIntExtra(EXTRA_START_SENTENCE, -1)
                loadBook(intent.getStringExtra(EXTRA_BOOK_ID), target)
                seekToSentence(target)
            }
            ACTION_PLAY_PAUSE -> playPause()
            ACTION_NEXT -> nextSentence()
            ACTION_PREV -> prevSentence()
            ACTION_STOP -> stopPlayback(clearSentence = false)
        }
        return START_STICKY
    }

    fun loadBook(bookId: String?, startSentence: Int = -1) {
        val nextBook = store.books().firstOrNull { it.id == bookId } ?: return
        book = nextBook
        paragraphs = splitParagraphs(store.text(nextBook)).ifEmpty { listOf(" ") }
        sentenceIndex = buildSentenceIndex(paragraphs)
        activeSentence = startSentence.takeIf { it in 0 until sentenceIndex.size }
            ?: nextBook.currentSentence.takeIf { it in 0 until sentenceIndex.size }
            ?: sentenceIndex.firstSentenceOf(nextBook.currentParagraph.coerceAtLeast(0)).takeIf { it >= 0 }
            ?: 0
        activeRangeStart = -1
        activeRangeEnd = -1
        activeUtteranceId = null
        pendingSentenceUntilReady = null
        publishState(false)
        updateMediaSession(false)
    }

    fun applyTts(voiceName: String?, rate: Float, pitch: Float) {
        engine.selectVoice(voiceName)
        engine.setSpeechParams(rate.coerceIn(0.5f, 2f), pitch.coerceIn(0.5f, 2f))
    }

    fun playPause() {
        if (Companion.state.value.speaking) pause() else speakSentence(activeSentence.coerceAtLeast(0))
    }

    fun pause() = stopPlayback(clearSentence = false)

    /**
     * Move the paused playback cursor without speaking. Chapter navigation uses this so the next
     * Play action begins at the selected heading rather than resuming the previous chapter.
     */
    fun seekToSentence(global: Int) {
        if (global !in 0 until sentenceIndex.size) return
        if (Companion.state.value.speaking || activeUtteranceId != null || pendingSentenceUntilReady != null) {
            stopPlayback(clearSentence = false)
        }
        activeSentence = global
        activeRangeStart = -1
        activeRangeEnd = -1
        activeUtteranceId = null
        pendingSentenceUntilReady = null
        persistActivePosition()
        publishState(false)
        updateMediaSession(false)
    }

    fun nextSentence() = stepSentence(+1)

    fun prevSentence() = stepSentence(-1)

    private fun stepSentence(delta: Int) {
        if (sentenceIndex.size <= 0) return
        val base = activeSentence.takeIf { it in 0 until sentenceIndex.size } ?: 0
        speakSentence((base + delta).coerceIn(0, sentenceIndex.size - 1))
    }

    fun speakSentence(global: Int) {
        val sentence = sentenceIndex.sentences.getOrNull(global) ?: return
        activeSentence = global
        activeRangeStart = -1
        activeRangeEnd = -1
        persistActivePosition()
        publishState(engine.ready)
        updateMediaSession(engine.ready)
        if (!engine.ready) {
            pendingSentenceUntilReady = global
            return
        }
        pendingSentenceUntilReady = null
        engine.clearStopSuppress()
        startForeground(NOTIFICATION_ID, buildNotification(true))
        acquirePlaybackWakeLock()
        activeUtteranceId = "${++utteranceGeneration}:$global"
        engine.speak(sentence.text, activeUtteranceId!!)
    }

    private fun stopPlayback(clearSentence: Boolean) {
        activeUtteranceId = null
        pendingSentenceUntilReady = null
        engine.stop()
        releasePlaybackWakeLock()
        foldListeningTime()
        if (clearSentence) {
            activeSentence = -1
            activeRangeStart = -1
            activeRangeEnd = -1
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
            activeSentenceText = sentence?.text,
            activeRangeStart = activeRangeStart,
            activeRangeEnd = activeRangeEnd,
            speaking = speaking,
            engineReady = engine.ready,
            engineError = Companion.state.value.engineError
        )
        if (speaking) notifyPlayback()
    }

    private fun foldListeningTime() {
        val start = sessionStartMs
        val b = book ?: return
        if (start > 0) {
            val now = System.currentTimeMillis()
            val activePara = sentenceIndex.sentences.getOrNull(activeSentence)?.paraIndex ?: b.currentParagraph
            val updated = store.recordListeningSession(
                b.copy(
                    currentParagraph = activePara.coerceAtLeast(0),
                    currentSentence = activeSentence,
                    paragraphScrollOffset = if (activePara == b.currentParagraph) b.paragraphScrollOffset else 0,
                    finished = activePara >= paragraphs.lastIndex
                ),
                now - start,
                now
            )
            store.saveBooks(store.books().map { if (it.id == updated.id) updated else it })
            book = updated
            sessionStartMs = 0L
        }
    }

    /** Save each sentence jump immediately so process death cannot lose the last spoken row. */
    private fun persistActivePosition() {
        val source = book ?: return
        val sentence = sentenceIndex.sentences.getOrNull(activeSentence) ?: return
        book = store.persistTtsPosition(
            fallback = source,
            currentParagraph = sentence.paraIndex,
            currentSentence = activeSentence,
            paragraphCount = paragraphs.size
        )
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
        val cover = loadCoverBitmap(source.coverPath)
        val builder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, source.title)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, source.title)
            .putString(
                MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE,
                compactChapterLabel(playback.currentChapter, playback.chapterNumber)
            )
            .putString(
                MediaMetadataCompat.METADATA_KEY_DISPLAY_DESCRIPTION,
                "Chapter ${playback.chapterNumber} of ${playback.chapterCount}"
            )
        if (cover != null) builder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, cover)
        mediaSession.setMetadata(builder.build())
    }

    private fun notifyPlayback() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, buildNotification(true))
    }

    private fun buildNotification(speaking: Boolean): Notification {
        val title = book?.title ?: "G-Book"
        val playback = Companion.state.value
        // The chapter line shows ONLY the clean identifier — "10", not "Chapter 10" and not
        // "Chapter 10 of 24". The notification already has a title row and a progress row; the
        // middle row is a positional cue, and a bare number is the shortest thing that still
        // tells the reader where they are. The full "Chapter N of M" wording stays in the
        // progress row, where there is room for it.
        //
        // A chapter that has a real authored name keeps the name (minus any "Chapter" prefix),
        // because the number alone would throw away information the publisher provided. Only a
        // title that IS just "Chapter N" collapses to the number.
        val chapter = compactChapterLabel(
            authored = playback.currentChapter,
            number = playback.chapterNumber
        )
        val progressText = "Chapter ${playback.chapterNumber} of ${playback.chapterCount} · ${playback.progressPercent}%"
        val openReaderIntent = Intent(this, MainActivity::class.java).apply {
            book?.id?.let { putExtra(EXTRA_BOOK_ID, it) }
        }
        val openIntent = PendingIntent.getActivity(
            this, 0, openReaderIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val prev = servicePendingIntent(ACTION_PREV, 1)
        val playPause = servicePendingIntent(ACTION_PLAY_PAUSE, 2)
        val next = servicePendingIntent(ACTION_NEXT, 3)
        val cover = loadCoverBitmap(book?.coverPath)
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
            .setProgress(100, playback.progressPercent, false)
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
        handler.removeCallbacks(readinessProbe)
        foldListeningTime()
        releasePlaybackWakeLock()
        engine.release()
        mediaSession.release()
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

        /** How long the engine-readiness poll may run before it gives up. */
        private const val READINESS_PROBE_TIMEOUT_MS = 10_000L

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
 * Reduces an authored chapter title to the shortest useful identifier.
 *
 * The media notification's middle row is a positional cue, so it must stay short:
 *  - "Chapter 10"          -> "10"
 *  - "Chapter 10: The End" -> "10: The End"   (the authored name is worth keeping)
 *  - "Part Two"            -> "Part Two"      (nothing numeric to reduce it to)
 *  - ""                    -> the chapter number
 *
 * "Chapter"/"Ch." prefixes and any trailing punctuation are stripped; the rest of the title
 * is left alone, because it carries information the publisher put there.
 *
 * Declared top-level (not a service member) so it can be unit-tested without starting a Service.
 */
internal fun compactChapterLabel(authored: String, number: Int): String {
    val cleaned = authored.trim()
        .replace(Regex("(?i)^\\s*(chapter|chap|ch)\\.?\\s*"), "")
        .replace(Regex("^\\s*[:#\\-–—]\\s*"), "")
        .trim()
    // A title that was ONLY "Chapter N" now reads as "N"; that is exactly what is wanted.
    if (cleaned.isBlank()) return number.takeIf { it > 0 }?.toString() ?: "Reading"
    return cleaned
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
    val activeSentenceText: String? = null,
    val activeRangeStart: Int = -1,
    val activeRangeEnd: Int = -1,
    val speaking: Boolean = false,
    val engineReady: Boolean = false,
    val engineError: String? = null
)
