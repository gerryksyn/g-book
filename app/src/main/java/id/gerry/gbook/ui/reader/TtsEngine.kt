package id.gerry.gbook.ui.reader

import id.gerry.gbook.ParagraphStyle

import android.content.Context
import android.os.DeadObjectException
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference

/**
 * Text-to-speech wrapper with every engine call on one private background thread.
 *
 * A real device hang came from calling the TextToSpeech constructor, voice queries and speak()
 * from the Main thread. When the vendor engine was slow or dead, the binder call blocked the UI
 * for seconds and the app was killed as an ANR. TextToSpeech is now created lazily, only on a
 * HandlerThread with a Looper, and all of its binder calls run through [dispatch]. Initialization
 * has a bounded watchdog, failures are recoverable, and oversized utterances are chunked.
 *
 * Binder callbacks never touch Compose or service state directly: they are posted back to the
 * engine thread for bookkeeping and then to Main for the listener.
 */
internal class TtsEngine(context: Context) {

    interface Listener {
        fun onSpeechStart()
        fun onUtteranceDone(utteranceId: String)
        fun onError(what: String)
        fun onReadyChanged(ready: Boolean)
    }

    private val listenerRef = AtomicReference<Listener?>(null)

    @Volatile
    var listener: Listener? = null
        set(value) {
            field = value
            listenerRef.set(value)
        }

    private val appContext = context.applicationContext
    private val thread = HandlerThread("gbook-tts-engine", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val dispatch = SerialDispatch(Executor { runnable -> worker.post(runnable) })
    private val pipeline = TtsPipeline.create()

    /** Volatile so the playback service can read it without touching the engine thread. */
    @Volatile
    var ready: Boolean = false
        private set

    private var tts: TextToSpeech? = null
    private var initInFlight = false
    private var released = false
    private var desiredVoiceName: String? = null
    private var desiredRate = 1f
    private var desiredPitch = 1f
    private var defaultVoice: Voice? = null
    /** Queried once at init; every later voice decision is a pure in-memory lookup. */
    private var cachedVoices: List<Voice>? = null
    private val configCache = TtsConfigCache()
    private var maxInputLength = TtsPipelineConfig().defaultMaxSpeechInputLength

    private var pendingSpeak: Pair<String, String>? = null
    private var suppressCompletion = false
    private var activeUtteranceId: String? = null
    private var currentChunkId: String? = null
    private val remainingChunkIds = ArrayDeque<String>()
    private val remainingChunks = ArrayDeque<String>()

    private val initWatchdog = Runnable { onInitWatchdog() }
    private val utteranceGuard = Runnable { onUtteranceTimeout() }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            worker.post { onUtteranceEvent(utteranceId, failed = false) }
        }

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onError(utteranceId: String?) {
            worker.post { onUtteranceEvent(utteranceId, failed = true) }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            worker.post { onUtteranceEvent(utteranceId, failed = true) }
        }

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            worker.post { onUtteranceEvent(utteranceId, failed = false) }
        }
    }

    /** Starts lazy initialization. Nothing is bound during app startup. */
    fun prefetch() = enqueue(TtsCommandKind.INIT)

    fun selectVoice(name: String?) {
        val next = name?.takeIf { it.isNotBlank() }
        if (desiredVoiceName == next) return
        desiredVoiceName = next
        enqueue(TtsCommandKind.VOICE)
    }

    fun setSpeechParams(rate: Float, pitch: Float) {
        val nextRate = rate.coerceIn(0.5f, 2f)
        val nextPitch = pitch.coerceIn(0.5f, 2f)
        if (desiredRate == nextRate && desiredPitch == nextPitch) return
        desiredRate = nextRate
        desiredPitch = nextPitch
        enqueue(TtsCommandKind.PARAMS)
    }

    /**
     * Speaks [text] as [utteranceId]. Completion of the last internal chunk is reported through
     * [Listener.onUtteranceDone] with the original id, so the caller's sentence cursor is unchanged.
     */
    fun speak(text: String, utteranceId: String) =
        enqueue(TtsCommandKind.SPEAK, text = text, utteranceId = utteranceId)

    fun stop() = enqueue(TtsCommandKind.STOP)

    fun release() = enqueue(TtsCommandKind.SHUTDOWN)

    private fun enqueue(
        kind: TtsCommandKind,
        text: String = "",
        utteranceId: String = "",
        force: Boolean = false
    ) {
        if (released) return
        dispatch.execute {
            if (kind != TtsCommandKind.INIT && pipeline.initState == TtsInitState.IDLE) {
                pipeline.enqueue(TtsCommandKind.INIT)
            }
            pipeline.enqueue(kind, text = text, utteranceId = utteranceId, force = force)
            drainLocked()
        }
    }

    /** Runs queued commands in order, all already on the single engine thread. */
    private fun drainLocked() {
        while (true) {
            val command = pipeline.next() ?: return
            when (command.kind) {
                TtsCommandKind.INIT -> initLocked()
                TtsCommandKind.VOICE, TtsCommandKind.PARAMS -> applyDesiredParamsLocked()
                TtsCommandKind.SPEAK -> speakLocked(command.text, command.utteranceId)
                TtsCommandKind.STOP -> stopLocked()
                TtsCommandKind.SHUTDOWN -> shutdownLocked()
            }
        }
    }

    /** Lazily constructs the engine on this thread. The Looper here is required by TextToSpeech. */
    private fun initLocked() {
        if (tts != null || initInFlight || released) return
        if (!pipeline.canRetryInit()) return
        initInFlight = true
        pipeline.markInitStarted()
        worker.removeCallbacks(initWatchdog)
        worker.postDelayed(initWatchdog, INIT_TIMEOUT_MS)
        try {
            tts = TextToSpeech(appContext) { status ->
                worker.post { onInitResult(status) }
            }
        } catch (e: DeadObjectException) {
            initFailedLocked("Text-to-speech is unavailable.")
        } catch (e: IllegalStateException) {
            initFailedLocked("Text-to-speech is unavailable.")
        } catch (e: SecurityException) {
            initFailedLocked("Text-to-speech was blocked by the system.")
        } catch (e: Exception) {
            initFailedLocked("Text-to-speech could not start.")
        }
    }

    private fun onInitResult(status: Int) {
        initInFlight = false
        worker.removeCallbacks(initWatchdog)
        if (status != TextToSpeech.SUCCESS || tts == null) {
            initFailedLocked("No usable text-to-speech engine found.")
            return
        }
        // Voice, language and rate queries are binder calls. They stay on this thread, never Main,
        // and happen once at init rather than on every speak. Caching the voice list here is what
        // lets the first Play skip a slow voices query before tts.speak().
        runCatching { tts?.language = Locale.ENGLISH }
        defaultVoice = runCatching { tts?.defaultVoice }.getOrNull()
        cachedVoices = runCatching { tts?.voices?.filterNotNull() }.getOrNull()
        maxInputLength = runCatching { TextToSpeech.getMaxSpeechInputLength() }
            .getOrDefault(TtsPipelineConfig().defaultMaxSpeechInputLength)
        runCatching { tts?.setOnUtteranceProgressListener(progressListener) }
        configCache.reset()
        pipeline.markInitSucceeded()
        ready = true
        applyDesiredParamsLocked()
        notifyReady(true)
        pendingSpeak?.let { (text, id) ->
            pendingSpeak = null
            speakLocked(text, id)
        }
        drainLocked()
    }

    private fun onInitWatchdog() {
        if (!initInFlight || ready) return
        initInFlight = false
        initFailedLocked("Text-to-speech took too long to start.")
    }

    private fun initFailedLocked(reason: String) {
        initInFlight = false
        worker.removeCallbacks(initWatchdog)
        worker.removeCallbacks(utteranceGuard)
        ready = false
        pipeline.markInitFailed(reason)
        clearUtteranceLocked()
        runCatching { tts?.shutdown() }
        tts = null
        cachedVoices = null
        defaultVoice = null
        configCache.reset()
        notifyReady(false)
        notifyError(reason)
    }

    private fun applyDesiredParamsLocked() {
        val engine = tts ?: return
        val voices = cachedVoices.orEmpty()
        val infos = voices.map { voice ->
            VoiceInfo(
                name = voice.name,
                language = voice.locale?.language.orEmpty(),
                country = voice.locale?.country.orEmpty(),
                // getVoices() only reports voices the platform can address; network-backed ones
                // are filtered by isOfflineReady through networkRequired.
                networkRequired = voice.isNetworkConnectionRequired,
                installed = true
            )
        }
        val chosen = TtsVoicePolicy.preferred(infos, desiredVoiceName, defaultVoice?.name)
        val chosenName = chosen?.name
        val plan = configCache.plan(chosenName, desiredRate, desiredPitch)
        // The chosen Voice came from the cached list, so no second binder lookup is needed here.
        if (plan.setVoice && chosen != null) {
            val voice = infos.zip(voices).firstOrNull { (info, _) -> info.name == chosen.name }?.second
            if (voice != null) runCatching { engine.voice = voice }
        }
        if (plan.setRate) runCatching { engine.setSpeechRate(desiredRate) }
        if (plan.setPitch) runCatching { engine.setPitch(desiredPitch) }
    }

    private fun speakLocked(text: String, utteranceId: String) {
        if (tts == null || !ready) {
            // Queue the very first utterance; the init watchdog releases it or reports an error.
            if (!initInFlight) initLocked()
            if (tts != null && ready) speakLocked(text, utteranceId) else pendingSpeak = text to utteranceId
            return
        }
        val spoken = TextSentences.forSpeech(text)
        val chunks = pipeline.chunkUtterance(spoken, maxInputLength)
        if (chunks.isEmpty()) {
            // A scene break or punctuation-only sentence completes on the next Main turn, so a run
            // of unspoken sentences cannot recurse into itself.
            suppressCompletion = false
            notifySpeechStart()
            main.post { listener?.onUtteranceDone(utteranceId) }
            return
        }
        suppressCompletion = false
        activeUtteranceId = utteranceId
        remainingChunkIds.clear()
        remainingChunkIds.addAll(pipeline.chunkIds(utteranceId, chunks.size))
        remainingChunks.clear()
        remainingChunks.addAll(chunks)
        speakNextChunkLocked()
    }

    private fun speakNextChunkLocked() {
        val id = remainingChunkIds.removeFirstOrNull()
        val chunk = remainingChunks.removeFirstOrNull()
        if (id == null || chunk == null) return
        currentChunkId = id
        worker.removeCallbacks(utteranceGuard)
        try {
            val result = tts?.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, id)
            if (result != TextToSpeech.SUCCESS) {
                finishActiveUtteranceLocked()
            } else {
                notifySpeechStart()
                worker.postDelayed(utteranceGuard, UTTERANCE_TIMEOUT_MS)
            }
        } catch (e: DeadObjectException) {
            engineFailedLocked("Text-to-speech disconnected.", id)
        } catch (e: IllegalStateException) {
            engineFailedLocked("Text-to-speech is not ready.", id)
        } catch (e: SecurityException) {
            engineFailedLocked("Text-to-speech was blocked by the system.", id)
        } catch (e: Exception) {
            engineFailedLocked("Text-to-speech could not speak this sentence.", id)
        }
    }

    private fun engineFailedLocked(reason: String, failedId: String?) {
        if (failedId == currentChunkId) finishActiveUtteranceLocked()
        runCatching { tts?.shutdown() }
        tts = null
        cachedVoices = null
        defaultVoice = null
        configCache.reset()
        ready = false
        pipeline.markEngineError(reason)
        notifyReady(false)
        notifyError(reason)
    }

    private fun onUtteranceTimeout() {
        if (currentChunkId != null) finishActiveUtteranceLocked()
    }

    private fun onUtteranceEvent(utteranceId: String?, failed: Boolean) {
        if (utteranceId == null || utteranceId != currentChunkId) {
            // A QUEUE_FLUSH completion for the replaced sentence must never advance the new one.
            return
        }
        worker.removeCallbacks(utteranceGuard)
        if (failed) {
            // A stuck engine must not wedge the reader: treat this utterance as done and let the
            // next speak attempt recover through the normal retry window.
            finishActiveUtteranceLocked()
            return
        }
        if (remainingChunkIds.isNotEmpty() && remainingChunks.isNotEmpty()) {
            speakNextChunkLocked()
        } else {
            finishActiveUtteranceLocked()
        }
    }

    private fun finishActiveUtteranceLocked() {
        val id = activeUtteranceId ?: return
        activeUtteranceId = null
        currentChunkId = null
        remainingChunkIds.clear()
        remainingChunks.clear()
        worker.removeCallbacks(utteranceGuard)
        if (suppressCompletion) {
            suppressCompletion = false
            return
        }
        main.post { listener?.onUtteranceDone(id) }
    }

    private fun stopLocked() {
        suppressCompletion = true
        pendingSpeak = null
        worker.removeCallbacks(utteranceGuard)
        activeUtteranceId = null
        currentChunkId = null
        remainingChunkIds.clear()
        remainingChunks.clear()
        runCatching { tts?.stop() }
    }

    private fun clearUtteranceLocked() {
        worker.removeCallbacks(utteranceGuard)
        activeUtteranceId = null
        currentChunkId = null
        remainingChunkIds.clear()
        remainingChunks.clear()
        pendingSpeak = null
    }

    private fun shutdownLocked() {
        released = true
        worker.removeCallbacks(initWatchdog)
        clearUtteranceLocked()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        cachedVoices = null
        defaultVoice = null
        configCache.reset()
        ready = false
        listener = null
        worker.post { thread.quitSafely() }
    }

    private fun notifySpeechStart() {
        main.post { listenerRef.get()?.onSpeechStart() }
    }

    private fun notifyReady(state: Boolean) {
        main.post { listenerRef.get()?.onReadyChanged(state) }
    }

    private fun notifyError(what: String) {
        main.post { listenerRef.get()?.onError(what) }
    }

    companion object {
        /** Bound on engines that drop progress callbacks, so a stalled sentence never wedges playback. */
        private const val UTTERANCE_TIMEOUT_MS = 60_000L
        private const val INIT_TIMEOUT_MS = 5_000L
    }
}

/**
 * Sentence model. The whole book is walked one sentence at a time, so we flatten it into a single
 * ordered list of [Sentence] entries tagged with the paragraph it came from. `paraIndex` keeps the
 * existing paragraph-based progress model; the flat list index is the unit TTS advances over.
 */
internal data class Sentence(
    val paraIndex: Int,
    val text: String,
    val start: Int,
    val endExclusive: Int
)

/**
 * Flattens [paragraphs] into one ordered [Sentence] list. Lookups are precomputed once: the older
 * linear scan ran ~30,000 comparisons per frame on a 3000-sentence book and dropped 120Hz frames.
 */
internal data class SentenceIndex(val sentences: List<Sentence>) {
    val size: Int get() = sentences.size

    private val firstSentenceOfPara: Map<Int, Int> = buildParaBounds(first = true)
    private val lastSentenceOfPara: Map<Int, Int> = buildParaBounds(first = false)

    private fun buildParaBounds(first: Boolean): Map<Int, Int> {
        val map = HashMap<Int, Int>(sentences.size)
        sentences.forEachIndexed { i, s ->
            if (!first || !map.containsKey(s.paraIndex)) map[s.paraIndex] = i
        }
        return map
    }

    fun firstSentenceOf(para: Int): Int = firstSentenceOfPara[para] ?: -1

    fun lastSentenceOf(para: Int): Int = lastSentenceOfPara[para] ?: -1

    fun sentenceRangeOf(para: Int): IntRange {
        val start = firstSentenceOfPara[para] ?: return IntRange.EMPTY
        val end = lastSentenceOfPara[para] ?: return IntRange.EMPTY
        return start..end
    }

    fun firstSentenceAtOrAfter(para: Int): Int {
        var low = 0
        var high = sentences.size - 1
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val midPara = sentences[mid].paraIndex
            if (midPara >= para) {
                answer = mid
                high = mid - 1
            } else {
                low = mid + 1
            }
        }
        return answer
    }
}

internal fun buildSentenceIndex(
    paragraphs: List<String>,
    styles: List<ParagraphStyle> = emptyList()
): SentenceIndex = SentenceIndex(
    paragraphs.flatMapIndexed { pi, para ->
        if (styles.getOrNull(pi) == ParagraphStyle.SCENE_BREAK) {
            emptyList()
        } else {
            TextSentences.ranges(para).map { range ->
                Sentence(pi, para.substring(range.first, range.last + 1), range.first, range.last + 1)
            }
        }
    }
)
