package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the decisions behind the off-main TTS engine. No Android classes are involved,
 * so the queue, retry and chunking behaviour that caused a real-device ANR is fully testable.
 */
class TtsCommandPipelineTest {
    private var now = 0L
    private val pipeline = TtsPipeline.create(
        config = TtsPipelineConfig(tapWindowMs = 140L, retryCooldownMs = 1_000L),
        clockMillis = { now }
    )

    @Test
    fun initIsQueuedOnceAndCommandsStayInOrder() {
        assertTrue(pipeline.enqueue(TtsCommandKind.INIT).accepted)
        assertFalse("duplicate init must not double-initialize", pipeline.enqueue(TtsCommandKind.INIT).accepted)
        pipeline.enqueue(TtsCommandKind.VOICE, voiceName = "en-US")
        pipeline.enqueue(TtsCommandKind.PARAMS, rate = 1.25f, pitch = 1f)
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "Hello.", utteranceId = "1")

        assertEquals(listOf(
            TtsCommandKind.INIT,
            TtsCommandKind.VOICE,
            TtsCommandKind.PARAMS,
            TtsCommandKind.SPEAK
        ), drainKinds())
    }

    @Test
    fun stopClearsQueuedSpeechAndCoalescesWithAnEarlierStop() {
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "One", utteranceId = "1")
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "Two", utteranceId = "2")
        assertTrue(pipeline.enqueue(TtsCommandKind.STOP).accepted)
        assertFalse("a second stop during the burst adds nothing", pipeline.enqueue(TtsCommandKind.STOP).accepted)

        assertEquals(listOf(TtsCommandKind.STOP), drainKinds())
        assertFalse(pipeline.hasPendingSpeak)
    }

    @Test
    fun rapidVoiceAndRateChangesKeepOnlyTheNewestValues() {
        pipeline.enqueue(TtsCommandKind.VOICE, voiceName = "first")
        pipeline.enqueue(TtsCommandKind.VOICE, voiceName = "last")
        pipeline.enqueue(TtsCommandKind.PARAMS, rate = 1f, pitch = 1f)
        pipeline.enqueue(TtsCommandKind.PARAMS, rate = 1.75f, pitch = 1.5f)

        val commands = drain()
        assertEquals(2, commands.size)
        assertEquals("last", commands[0].voiceName)
        assertEquals(1.75f, commands[1].rate)
        assertEquals(1.5f, commands[1].pitch)
    }

    @Test
    fun duplicateUtteranceIsIgnored() {
        assertTrue(pipeline.enqueue(TtsCommandKind.SPEAK, text = "Hi", utteranceId = "7").accepted)
        assertFalse(pipeline.enqueue(TtsCommandKind.SPEAK, text = "Hi", utteranceId = "7").accepted)
        assertEquals(1, pipeline.pendingCount)
    }

    @Test
    fun tapCoalescerCollapsesBurstsButLetsLaterTapsThrough() {
        assertTrue(pipeline.allowTap("playPause"))
        assertFalse(pipeline.allowTap("playPause"))
        now = 139L
        assertFalse(pipeline.allowTap("playPause"))
        now = 141L
        assertTrue(pipeline.allowTap("playPause"))
    }

    @Test
    fun tapKeysAreIndependent() {
        assertTrue(pipeline.allowTap("next"))
        assertTrue(pipeline.allowTap("prev"))
        assertTrue(pipeline.allowTap("playPause"))
    }

    @Test
    fun firstInitIsAllowedAtClockZero() {
        assertTrue(pipeline.canRetryInit())
        pipeline.markInitStarted()
        assertFalse(pipeline.canRetryInit())
    }

    @Test
    fun initFailureClearsSpeechAndRequiresCooldownBeforeRetry() {
        pipeline.markInitStarted()
        assertEquals(TtsInitState.INITIALIZING, pipeline.initState)
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "Lost", utteranceId = "1")
        pipeline.markInitFailed("engine died")

        assertEquals(TtsInitState.FAILED, pipeline.initState)
        assertEquals("engine died", pipeline.lastError)
        assertFalse(pipeline.hasPendingSpeak)
        assertFalse(pipeline.canRetryInit())

        now = 999L
        assertFalse(pipeline.canRetryInit())
        now = 1_001L
        assertTrue(pipeline.canRetryInit())
    }

    @Test
    fun initTimeoutHasTheSameRecoveryPathAsAFailure() {
        pipeline.markInitStarted()
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "Lost", utteranceId = "1")
        pipeline.markInitTimedOut()

        assertEquals(TtsInitState.TIMED_OUT, pipeline.initState)
        assertFalse(pipeline.hasPendingSpeak)
        now = 1_001L
        assertTrue(pipeline.canRetryInit())
        pipeline.markInitStarted()
        pipeline.markInitSucceeded()
        assertEquals(TtsInitState.READY, pipeline.initState)
        assertEquals(null, pipeline.lastError)
    }

    @Test
    fun engineErrorReopensTheRetryWindowAndDropsStaleSpeech() {
        pipeline.markInitSucceeded()
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "Stale", utteranceId = "1")
        pipeline.markEngineError("DeadObjectException")
        assertFalse(pipeline.hasPendingSpeak)
        assertFalse(pipeline.canRetryInit())
        now = 1_001L
        assertTrue(pipeline.canRetryInit())
    }

    @Test
    fun shutdownClearsEverythingIncludingPendingSpeech() {
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "One", utteranceId = "1")
        pipeline.enqueue(TtsCommandKind.SPEAK, text = "Two", utteranceId = "2")
        pipeline.enqueue(TtsCommandKind.SHUTDOWN)
        assertEquals(1, pipeline.pendingCount)
        assertEquals(TtsCommandKind.SHUTDOWN, pipeline.next()!!.kind)
    }

    @Test
    fun oversizedUtteranceIsSplitAtWordBoundaries() {
        val words = List(200) { "word" }
        val text = words.joinToString(" ")
        val chunks = pipeline.chunkUtterance(text, 40)

        assertTrue(chunks.isNotEmpty())
        assertTrue("no chunk may exceed the engine limit", chunks.all { it.length <= 40 })
        assertEquals(text, chunks.joinToString(" "))
        assertTrue(chunks.size > 1)
    }

    @Test
    fun aSingleWordLongerThanTheLimitIsCutExactly() {
        val word = "x".repeat(101)
        val chunks = pipeline.chunkUtterance(word, 40)
        assertEquals(listOf(40, 40, 21), chunks.map { it.length })
        assertEquals(word, chunks.joinToString(""))
    }

    @Test
    fun blankTextProducesNoChunks() {
        assertTrue(pipeline.chunkUtterance("   ", 40).isEmpty())
        assertTrue(pipeline.chunkUtterance("", 1).isEmpty())
    }

    @Test
    fun chunkIdsEndWithTheCallersIdSoPlaybackAdvancesOnce() {
        assertEquals(
            listOf("7:c0", "7:c1", "7"),
            pipeline.chunkIds("7", 3)
        )
        assertTrue(pipeline.chunkIds("7", 0).isEmpty())
    }

    @Test
    fun outOfBoundsAndDeletedBookGuardsRejectStaleReferences() {
        assertEquals(0, pipeline.safeIndex(0, 3))
        assertEquals(2, pipeline.safeIndex(2, 3))
        assertEquals(null, pipeline.safeIndex(3, 3))
        assertEquals(null, pipeline.safeIndex(-1, 3))
        assertEquals(null, pipeline.safeIndex(0, 0))

        assertTrue(pipeline.bookAvailable("book-1", listOf("book-1", "book-2")))
        assertFalse(pipeline.bookAvailable("deleted", listOf("book-1")))
        assertFalse(pipeline.bookAvailable(null, listOf("book-1")))
    }

    private fun drain(): List<TtsCommand> {
        val result = ArrayList<TtsCommand>()
        while (true) result.add(pipeline.next() ?: break)
        return result
    }

    private fun drainKinds(): List<TtsCommandKind> = drain().map { it.kind }
}
