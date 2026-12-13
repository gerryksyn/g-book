package id.gerry.gbook.ui.reader

/**
 * Pure Kotlin control logic for the TTS engine.
 *
 * Nothing here touches Android. The engine runs every command through one background thread and
 * delegates the decisions (coalescing, retry windows, chunking, bounds checks) to this class, so
 * the behaviour that used to hang a real device can be exercised by JVM unit tests.
 */
internal enum class TtsCommandKind { INIT, VOICE, PARAMS, SPEAK, STOP, SHUTDOWN }

internal data class TtsCommand(
    val kind: TtsCommandKind,
    val sequence: Long,
    val text: String = "",
    val utteranceId: String = "",
    val voiceName: String? = null,
    val rate: Float = 1f,
    val pitch: Float = 1f
)

internal enum class TtsInitState { IDLE, INITIALIZING, READY, FAILED, TIMED_OUT }

internal data class TtsPipelineConfig(
    /** Repeated control taps closer than this are collapsed into the first command. */
    val tapWindowMs: Long = 140L,
    /** After an init failure or engine death, wait before trying again. */
    val retryCooldownMs: Long = 1_000L,
    /** Used until the engine reports its real limit. */
    val defaultMaxSpeechInputLength: Int = 4_000
)

internal data class TtsEnqueueResult(
    val accepted: Boolean,
    val command: TtsCommand? = null,
    val reason: String = ""
)

internal class TtsPipeline private constructor(
    private val config: TtsPipelineConfig,
    private val clockMillis: () -> Long
) {
    private val pending = ArrayDeque<TtsCommand>()
    private var nextSequence = 0L
    private val lastTapAt = HashMap<String, Long>()
    private var lastFailureAt = Long.MIN_VALUE

    var initState: TtsInitState = TtsInitState.IDLE
        private set
    var lastError: String? = null
        private set

    val pendingCount: Int get() = pending.size
    val hasPendingSpeak: Boolean get() = pending.any { it.kind == TtsCommandKind.SPEAK }

    /** Enqueues one engine command. Call only from the serial engine thread. */
    @Synchronized
    fun enqueue(
        kind: TtsCommandKind,
        text: String = "",
        utteranceId: String = "",
        voiceName: String? = null,
        rate: Float = 1f,
        pitch: Float = 1f,
        force: Boolean = false
    ): TtsEnqueueResult {
        if (kind == TtsCommandKind.SHUTDOWN) {
            pending.clear()
            pending.add(command(kind, text, utteranceId, voiceName, rate, pitch))
            return TtsEnqueueResult(true, pending.last())
        }
        if (kind == TtsCommandKind.INIT && !force &&
            (initState == TtsInitState.INITIALIZING || initState == TtsInitState.READY)
        ) {
            return TtsEnqueueResult(false, reason = "init already in progress or ready")
        }
        if (kind == TtsCommandKind.INIT && pending.any { it.kind == TtsCommandKind.INIT }) {
            return TtsEnqueueResult(false, reason = "init already queued")
        }
        when (kind) {
            TtsCommandKind.STOP -> {
                if (!force && pending.any { it.kind == TtsCommandKind.STOP }) {
                    return TtsEnqueueResult(false, reason = "stop already queued")
                }
                pending.removeAll { it.kind == TtsCommandKind.SPEAK }
            }
            TtsCommandKind.SPEAK -> {
                if (pending.any { it.kind == TtsCommandKind.STOP || it.kind == TtsCommandKind.SHUTDOWN }) {
                    return TtsEnqueueResult(false, reason = "stop supersedes speech")
                }
                if (pending.any { it.utteranceId == utteranceId && it.kind == TtsCommandKind.SPEAK }) {
                    return TtsEnqueueResult(false, reason = "duplicate utterance")
                }
            }
            TtsCommandKind.VOICE, TtsCommandKind.PARAMS -> {
                // Coalesce repeated settings changes: keep the newest values in place.
                val index = pending.indexOfFirst { it.kind == kind }
                if (index >= 0) {
                    if (!force) {
                        pending[index] = command(kind, text, utteranceId, voiceName, rate, pitch)
                        return TtsEnqueueResult(true, pending[index])
                    }
                    pending.removeAt(index)
                }
            }
            else -> Unit
        }
        val created = command(kind, text, utteranceId, voiceName, rate, pitch)
        pending.add(created)
        return TtsEnqueueResult(true, created)
    }

    /** Short-window tap coalescer. The first tap in a window wins; the rest are ignored. */
    @Synchronized
    fun allowTap(key: String): Boolean {
        val now = clockMillis()
        val previous = lastTapAt[key]
        if (previous != null && now - previous < config.tapWindowMs) return false
        lastTapAt[key] = now
        return true
    }

    @Synchronized
    fun next(): TtsCommand? = pending.removeFirstOrNull()

    @Synchronized
    fun clearSpeech() {
        pending.removeAll { it.kind == TtsCommandKind.SPEAK }
    }

    @Synchronized
    fun markInitStarted() {
        initState = TtsInitState.INITIALIZING
        lastError = null
    }

    @Synchronized
    fun markInitSucceeded() {
        initState = TtsInitState.READY
        lastError = null
    }

    @Synchronized
    fun markInitFailed(reason: String) {
        initState = TtsInitState.FAILED
        lastError = reason
        lastFailureAt = clockMillis()
        clearSpeech()
    }

    @Synchronized
    fun markInitTimedOut() {
        initState = TtsInitState.TIMED_OUT
        lastError = "No usable text-to-speech engine found."
        lastFailureAt = clockMillis()
        clearSpeech()
    }

    @Synchronized
    fun markEngineError(reason: String) {
        initState = TtsInitState.FAILED
        lastError = reason
        lastFailureAt = clockMillis()
        clearSpeech()
    }

    @Synchronized
    fun canRetryInit(): Boolean {
        if (initState == TtsInitState.INITIALIZING || initState == TtsInitState.READY) return false
        // Guard the sentinel: subtracting Long.MIN_VALUE overflows into a negative duration and
        // would block the very first initialization on a clock that starts near zero.
        if (lastFailureAt == Long.MIN_VALUE) return true
        return clockMillis() - lastFailureAt >= config.retryCooldownMs
    }

    /**
     * Splits an utterance so no chunk exceeds the engine's limit. Splits land on whitespace where
     * possible; a single word longer than the limit is cut at exact character boundaries, never
     * silently dropped or sent whole.
     */
    fun chunkUtterance(text: String, maxLength: Int): List<String> {
        val limit = maxLength.coerceAtLeast(1)
        if (text.isBlank()) return emptyList()
        val chunks = ArrayList<String>()
        val current = StringBuilder()
        text.split(Regex("\\s+")).forEach { word ->
            if (word.isEmpty()) return@forEach
            if (word.length > limit) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString())
                    current.setLength(0)
                }
                var start = 0
                while (start < word.length) {
                    val end = minOf(start + limit, word.length)
                    chunks.add(word.substring(start, end))
                    start = end
                }
            } else if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= limit) {
                current.append(' ').append(word)
            } else {
                chunks.add(current.toString())
                current.setLength(0)
                current.append(word)
            }
        }
        if (current.isNotEmpty()) chunks.add(current.toString())
        return chunks
    }

    /** Chunk ids for one utterance. The final chunk keeps the caller's id so playback advances. */
    fun chunkIds(utteranceId: String, count: Int): List<String> =
        (0 until count.coerceAtLeast(0)).map { index ->
            if (index == count - 1) utteranceId else "$utteranceId:c$index"
        }

    /** Bounds guard shared by TTS seeking and the reader's sentence highlighting. */
    fun safeIndex(index: Int, size: Int): Int? = index.takeIf { it in 0 until size }

    /** Guards against a book removed or replaced while playback was paused on it. */
    fun bookAvailable(bookId: String?, availableIds: Collection<String>): Boolean =
        !bookId.isNullOrBlank() && availableIds.contains(bookId)

    private fun command(
        kind: TtsCommandKind,
        text: String,
        utteranceId: String,
        voiceName: String?,
        rate: Float,
        pitch: Float
    ) = TtsCommand(
        kind = kind,
        sequence = ++nextSequence,
        text = text,
        utteranceId = utteranceId,
        voiceName = voiceName,
        rate = rate,
        pitch = pitch
    )

    companion object {
        fun create(
            config: TtsPipelineConfig = TtsPipelineConfig(),
            clockMillis: () -> Long = { System.currentTimeMillis() }
        ): TtsPipeline = TtsPipeline(config, clockMillis)
    }
}
