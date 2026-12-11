package id.gerry.gbook.ui.reader

import id.gerry.gbook.ParagraphStyle

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Thin, engine-agnostic TTS wrapper.
 *
 * Chunk 4 responsibility: report genuine per-utterance completion so the reader can walk the
 * book sentence by sentence. A real [UtteranceProgressListener] is attached at init, so
 * [Listener.onUtteranceDone] fires with the same [utteranceId] passed to [speak] only once the
 * engine has actually finished that utterance (or error/stop). When the engine never delivers
 * progress callbacks for an id (some devices), a timeout keeps the reader from stalling.
 */
internal class TtsEngine(context: Context) {

    interface Listener {
        fun onSpeechStart()
        /** An utterance with [utteranceId] truly finished speaking (engine callback or timeout). */
        fun onUtteranceDone(utteranceId: String)
        fun onError(what: String)
    }

    var listener: Listener? = null

    private val handler = Handler(Looper.getMainLooper())
    private val tts: TextToSpeech? = runCatching { TextToSpeech(context) { status -> onInit(status) } }.getOrNull()
    /** result of init; -1 undecided, 1 success, 0/2 failure */
    private var initState = -1
    private var defaultVoice: Voice? = null
    private var desiredVoiceName: String? = null
    private var desiredRate: Float = 1.0f
    private var desiredPitch: Float = 1.0f
    var ready: Boolean = false
        private set

    private fun onInit(status: Int) {
        initState = status
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            // sane default: english (any), else follow device loc→en
            runCatching { tts?.language = Locale.ENGLISH }
            defaultVoice = runCatching { tts?.defaultVoice }.getOrNull()
            attachProgressListener()
            applyDesiredParams()
        }
    }

    // Fallback guard for engines that never surface UtteranceProgressListener.onDone/onError
    // for a QUEUE_FLUSH'd utterance. If nothing arrives within the cap, we report done anyway so
    // continuous playback never wedges between sentences.
    private val pendingFlushGuard = Runnable {
        val id = lastFlushedId
        if (id != null) {
            finishUtterance(id, guarded = true)
        }
    }
    private var lastFlushedId: String? = null
    private var pendingUtteranceId: String? = null
    /** Set by an explicit [stop] call so the engine's own completion/stop callback for the
     *  interrupted utterance is swallowed (the reader decides whether to continue after a pause). */
    private var suppressCompletion = false

    private fun attachProgressListener() {
        runCatching {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId == lastFlushedId) pendingUtteranceId = utteranceId
                }

                override fun onDone(utteranceId: String?) {
                    val id = utteranceId ?: pendingUtteranceId
                    if (id != null) finishUtterance(id, guarded = false)
                }

                // The single-argument onError is deprecated in favour of onError(id, code), but
                // many engines still deliver only this one, so both are handled.
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onError(utteranceId: String?) {
                    val id = utteranceId ?: pendingUtteranceId
                    if (id != null) finishUtterance(id, guarded = false)
                }
                // onStop is not deprecated on all API levels; some call it instead of onError
                // for a flush/stop. Handle it so a skipped sentence still advances cleanly.
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    val id = utteranceId ?: pendingUtteranceId
                    if (id != null) finishUtterance(id, guarded = false)
                }
            })
        }
    }

    private fun finishUtterance(id: String, guarded: Boolean) {
        // QUEUE_FLUSH can report onStop/onError for the sentence that was just replaced after the
        // new sentence has already started. Never let that stale callback complete (or cancel the
        // timeout for) the new utterance.
        val expected = lastFlushedId
        if (!guarded && expected != null && id != expected) return
        if (suppressCompletion) {
            // Explicit stop() already ran; a natural completion would wrongly auto-advance.
            suppressCompletion = false
            return
        }
        if (expected == null && !guarded) {
            // not our utterance (e.g. an external engine cue); ignore
            return
        }
        pendingUtteranceId = null
        handler.removeCallbacks(pendingFlushGuard)
        lastFlushedId = null
        listener?.onUtteranceDone(id)
    }

    /** Fresh list of selectable engine voices. Computed on demand so the settings dropdown does
     *  not get stuck empty if it opens before TextToSpeech finishes initializing. */
    val availableVoices: List<Voice?>
        get() = if (!ready) emptyList() else runCatching {
            tts?.voices?.sortedWith(compareBy<Voice> { it.locale?.displayName ?: "" }.thenBy { it.name })
        }.getOrNull() ?: emptyList()

    /** Human label for a voice. */
    fun labelOf(v: Voice): String {
        val loc = v.locale
        val lang = loc?.getDisplayName(Locale.ENGLISH) ?: "Unknown"
        val quality = when (v.quality) {
            Voice.QUALITY_HIGH -> " · high"
            Voice.QUALITY_NORMAL -> " · normal"
            Voice.QUALITY_LOW -> " · low"
            Voice.QUALITY_VERY_HIGH -> " · very high"
            else -> ""
        }
        return "$lang — ${v.name.substringAfterLast('-')}$quality"
    }

    fun selectVoice(name: String?) {
        desiredVoiceName = name
        if (ready) applyDesiredParams()
    }

    fun setSpeechParams(rate: Float, pitch: Float) {
        desiredRate = rate
        desiredPitch = pitch
        if (ready) applyDesiredParams()
    }

    private fun applyDesiredParams() {
        if (!ready) return
        val name = desiredVoiceName
        if (name.isNullOrBlank()) {
            defaultVoice?.let { runCatching { tts?.voice = it } }
        } else {
            val voice = availableVoices.firstOrNull { it?.name == name }
            if (voice != null) runCatching { tts?.voice = voice }
        }
        runCatching { tts?.setSpeechRate(desiredRate) }
        runCatching { tts?.setPitch(desiredPitch) }
    }

    /**
     * Speaks [text] as one utterance identified by [utteranceId]. [utteranceId] is echoed back
     * through [Listener.onUtteranceDone] when the engine finishes that utterance, letting the
     * caller chain to the next sentence.
     */
    fun speak(text: String, utteranceId: String) {
        // Speech-only cleanup: ellipses become a pause instead of the spoken word "ellipsis",
        // and unspeakable fragments become empty. The page keeps the original characters.
        val spoken = TextSentences.forSpeech(text)
        if (!ready) {
            // Treat a no-op as an instantaneous completion so the caller can move on.
            suppressCompletion = false
            finishUtterance(utteranceId, guarded = false)
            listener?.onSpeechStart()
            return
        }
        if (spoken.isBlank()) {
            // Nothing left to say: a scene break ("***"), a lone dash, an ellipsis by itself.
            // Register the id and complete it on the next main-loop turn, so a run of unspoken
            // sentences advances through the message queue instead of recursing into itself.
            suppressCompletion = false
            pendingUtteranceId = utteranceId
            lastFlushedId = utteranceId
            handler.removeCallbacks(pendingFlushGuard)
            handler.post { finishUtterance(utteranceId, guarded = false) }
            listener?.onSpeechStart()
            return
        }
        suppressCompletion = false
        // Register before calling TextToSpeech.speak(): some engines synchronously report that the
        // previous QUEUE_FLUSH utterance stopped while this call is in progress.
        pendingUtteranceId = utteranceId
        lastFlushedId = utteranceId
        handler.removeCallbacks(pendingFlushGuard)
        runCatching {
            val res = tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (res != TextToSpeech.SUCCESS) {
                finishUtterance(utteranceId, guarded = false)
            }
        }.onFailure { listener?.onError("TTS could not run.") }
        listener?.onSpeechStart()
        // If the engine never reports completion for this id, release it after a generous cap.
        handler.postDelayed(pendingFlushGuard, UTTERANCE_TIMEOUT_MS)
    }

    /** Stops (flushes) any pending speech.
     *
     * Suppresses the engine's completion callback for the interrupted utterance so an explicit
     * pause does NOT auto-advance to the next sentence. Call [clearStopSuppress] before speaking
     * again. A stalled engine's guard is cancelled here too, so it cannot fire after a pause. */
    fun stop() {
        suppressCompletion = true
        handler.removeCallbacks(pendingFlushGuard)
        lastFlushedId = null
        pendingUtteranceId = null
        runCatching { tts?.stop() }
    }

    fun clearStopSuppress() {
        suppressCompletion = false
    }

    /**
     * The "engine never initialised" watchdog.
     *
     * It is held in a field rather than posted as an inline lambda so [release] can cancel it.
     * An inline lambda posted on [handler] cannot be removed, so it would survive [release] and
     * keep the engine — and through it the playback service — reachable for five seconds after
     * the reader was closed.
     */
    private val initWatchdog = Runnable {
        if (initState == -1 && tts != null && !ready) {
            // init never delivered SUCCESS within 5s -> treat as engine missing
            listener?.onError("No usable text-to-speech engine found.")
        }
    }

    fun release() {
        suppressCompletion = true
        handler.removeCallbacks(pendingFlushGuard)
        handler.removeCallbacks(initWatchdog)
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        // The listener closes over the service; drop it so a released engine cannot retain it.
        listener = null
    }

    init {
        handler.postDelayed(initWatchdog, 5000)
    }

    companion object {
        /** Generous ceiling before we declare a flushed utterance finished on engines that drop callbacks. */
        private const val UTTERANCE_TIMEOUT_MS = 60_000L
    }
}

/**
 * Chunk 4 sentence model. The whole book is walked one sentence at a time, so we flatten it
 * into a single ordered list of [Sentence] entries each tagged with the paragraph it came from.
 * [paraIndex] keeps the existing paragraph-based progress / chapter model; the flat list index is
 * the unit the TTS engine advances over. [text] is exactly what is spoken.
 *
 * [start] and [endExclusive] are the sentence's offsets inside its paragraph. They are carried
 * here so the reading page never has to look the sentence up by text again: `indexOf` on a
 * repeated phrase ("Yes." / "Yes.") could land on the wrong occurrence and shift the highlight.
 */
internal data class Sentence(
    val paraIndex: Int,
    val text: String,
    val start: Int,
    val endExclusive: Int
)

/**
 * Flattens [paragraphs] into one ordered [Sentence] list. First sentence of each paragraph carries
 * [isParagraphStart] so the reading page can render paragraph breaks in the flowing text.
 */
internal data class SentenceIndex(val sentences: List<Sentence>) {
    val size: Int get() = sentences.size

    // Paragraph -> sentence lookups, precomputed.
    //
    // These used to be `sentences.indexOfFirst { it.paraIndex == para }`, which is a linear scan
    // over EVERY sentence in the book. The reading page calls `firstSentenceOf` once per visible
    // paragraph on every recomposition, so a 3000-sentence book was doing ~30,000 comparisons per
    // frame — a real source of dropped frames while scrolling at 120Hz.
    //
    // The index is built once when the book is opened and every lookup is then O(1).
    private val firstSentenceOfPara: Map<Int, Int> = buildParaBounds(first = true)
    private val lastSentenceOfPara: Map<Int, Int> = buildParaBounds(first = false)

    private fun buildParaBounds(first: Boolean): Map<Int, Int> {
        val map = HashMap<Int, Int>(sentences.size)
        sentences.forEachIndexed { i, s ->
            // Keeping the first occurrence on the "first" pass makes them identical to the
            // original indexOfFirst / indexOfLast results.
            if (!first || !map.containsKey(s.paraIndex)) map[s.paraIndex] = i
        }
        return map
    }

    /** First sentence belonging to [para], or -1 if the paragraph has no sentences. */
    fun firstSentenceOf(para: Int): Int = firstSentenceOfPara[para] ?: -1

    /** Last sentence belonging to [para], or -1 if the paragraph has no sentences. */
    fun lastSentenceOf(para: Int): Int = lastSentenceOfPara[para] ?: -1

    /**
     * The flat indices of every sentence belonging to [para], in order.
     *
     * The sentences of a paragraph are a contiguous slice of the flat list, so this returns the
     * slice directly instead of scanning the whole book. Empty when the paragraph has no
     * sentences (a blank spacer paragraph).
     */
    fun sentenceRangeOf(para: Int): IntRange {
        val start = firstSentenceOfPara[para] ?: return IntRange.EMPTY
        val end = lastSentenceOfPara[para] ?: return IntRange.EMPTY
        return start..end
    }

    /** First playable sentence at [para] or the next non-empty paragraph. */
    fun firstSentenceAtOrAfter(para: Int): Int {
        // `sentences` is sorted by paragraph index by construction, so the first sentence whose
        // paragraph is >= para can be found by binary search over the paragraph indices.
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
        // A scene break is a visual divider, not a sentence. Skipping it here means the voice
        // never stalls on punctuation or reads a marker, and the flat index stays identical on
        // the page and in the playback service because both pass the same book semantics.
        if (styles.getOrNull(pi) == ParagraphStyle.SCENE_BREAK) {
            emptyList()
        } else {
            // One tokenizer for the page and the voice, and the offsets travel with the sentence
            // so every consumer addresses the original paragraph directly.
            TextSentences.ranges(para).map { range ->
                Sentence(pi, para.substring(range.first, range.last + 1), range.first, range.last + 1)
            }
        }
    }
)

