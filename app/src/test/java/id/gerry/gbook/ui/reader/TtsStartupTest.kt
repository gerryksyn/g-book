package id.gerry.gbook.ui.reader

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM coverage for the TTS startup path: which voice is chosen before the first speak, which
 * engine setters actually run, and how a fast play/stop/seek sequence is serialized.
 */
class TtsStartupTest {

    private val localEn = VoiceInfo("en-US-local", "en", "US")
    private val networkDefault = VoiceInfo("network-default", "en", "US", networkRequired = true)
    private val notInstalled = VoiceInfo("en-GB-cloud", "en", "GB", installed = false)
    private val voices = listOf(networkDefault, notInstalled, localEn, VoiceInfo("id-local", "id"))

    @Test
    fun `an offline installed voice beats a network system default`() {
        assertEquals(localEn, TtsVoicePolicy.preferred(voices, null, networkDefault.name))
    }

    @Test
    fun `an explicitly chosen voice is honored even when it needs the network`() {
        assertEquals(
            networkDefault,
            TtsVoicePolicy.preferred(voices, networkDefault.name, localEn.name)
        )
    }

    @Test
    fun `an unavailable choice and an uninstalled default fall back to an offline voice`() {
        assertEquals(localEn, TtsVoicePolicy.preferred(voices, "removed-voice", notInstalled.name))
    }

    @Test
    fun `no usable voice produces no configuration`() {
        assertNull(TtsVoicePolicy.preferred(emptyList(), null, null))
        assertNull(TtsVoicePolicy.preferred(listOf(notInstalled, networkDefault), null, networkDefault.name))
    }

    @Test
    fun `redundant reconfiguration is skipped and a reset reapplies everything`() {
        val cache = TtsConfigCache()
        assertEquals(
            TtsConfigPlan(setVoice = true, setRate = true, setPitch = true),
            cache.plan("en-US-local", 1f, 1f)
        )
        assertEquals(
            TtsConfigPlan(setVoice = false, setRate = false, setPitch = false),
            cache.plan("en-US-local", 1f, 1f)
        )
        assertEquals(
            TtsConfigPlan(setVoice = false, setRate = true, setPitch = false),
            cache.plan("en-US-local", 1.5f, 1f)
        )
        cache.reset()
        assertTrue(cache.plan("en-US-local", 1.5f, 1f).needsWork)
    }

    @Test
    fun `play enqueues speak behind init with no redundant voice commands`() {
        val pipeline = TtsPipeline.create(clockMillis = { 1_000L })
        pipeline.enqueue(TtsCommandKind.INIT)
        pipeline.markInitStarted()
        pipeline.markInitSucceeded()
        // Settings callbacks with unchanged values are skipped by TtsEngine before this point.
        assertTrue(pipeline.enqueue(TtsCommandKind.SPEAK, text = "Hello", utteranceId = "1:0").accepted)
        assertEquals(TtsCommandKind.INIT, pipeline.next()!!.kind)
        assertEquals(TtsCommandKind.SPEAK, pipeline.next()!!.kind)
        assertNull(pipeline.next())
    }

    @Test
    fun `stop clears a queued utterance and a re-seek is accepted immediately`() {
        val pipeline = TtsPipeline.create(clockMillis = { 2_000L })
        assertTrue(pipeline.enqueue(TtsCommandKind.SPEAK, text = "old", utteranceId = "1:4").accepted)
        assertTrue(pipeline.enqueue(TtsCommandKind.STOP, force = true).accepted)
        assertFalse(pipeline.hasPendingSpeak)
        // The engine drains STOP on the same thread immediately after enqueueing it.
        assertEquals(TtsCommandKind.STOP, pipeline.next()!!.kind)
        assertTrue(pipeline.enqueue(TtsCommandKind.SPEAK, text = "new", utteranceId = "2:9").accepted)
        assertEquals("2:9", pipeline.next()!!.utteranceId)
    }

    @Test
    fun `the first play tap is never swallowed by the tap coalescer`() {
        val pipeline = TtsPipeline.create(clockMillis = { 3_000L })
        assertTrue(pipeline.allowTap("playPause"))
        assertFalse(pipeline.allowTap("playPause"))
        assertEquals(0, TtsPipeline.create().safeIndex(0, 10))
        assertNull(TtsPipeline.create().safeIndex(5, 5))
    }

    @Test
    fun `blank and symbol only sentences never reach the engine`() {
        val pipeline = TtsPipeline.create()
        assertEquals("", TextSentences.forSpeech("   "))
        assertEquals("", TextSentences.forSpeech("• • •"))
        assertTrue(pipeline.chunkUtterance(TextSentences.forSpeech("..."), 4_000).isEmpty())
        assertTrue(pipeline.chunkUtterance("Real words here.", 4_000).isNotEmpty())
    }

    @Test
    fun `rapid next prev and play commands cannot address a missing sentence`() {
        val pipeline = TtsPipeline.create(clockMillis = { 4_000L })
        assertNull(pipeline.safeIndex(-1, 0))
        assertNull(pipeline.safeIndex(0, 0))
        assertEquals(2, pipeline.safeIndex(2, 3))
        assertTrue(pipeline.enqueue(TtsCommandKind.SPEAK, text = "a", utteranceId = "1:2").accepted)
        assertFalse(pipeline.enqueue(TtsCommandKind.SPEAK, text = "a", utteranceId = "1:2").accepted)
        assertTrue(pipeline.enqueue(TtsCommandKind.STOP, force = true).accepted)
        assertFalse(pipeline.hasPendingSpeak)
    }

    @Test
    fun `the speak path flushes the queue without a redundant stop`() {
        // A stop() immediately before speak(QUEUE_FLUSH) makes some engines drain for seconds.
        // This source-level regression keeps the fix in place: stop() belongs only to Pause/Stop
        // and release, never between the Play tap and the first audio frame.
        val workingDir = System.getProperty("user.dir") ?: "."
        var dir = File(workingDir)
        var source: String? = null
        repeat(6) {
            val candidate = File(dir, "app/src/main/java/id/gerry/gbook/ui/reader/TtsEngine.kt")
            if (candidate.isFile) source = candidate.readText()
            dir = dir.parentFile ?: dir
        }
        val text = source ?: error("TtsEngine.kt not found from $workingDir")
        val start = text.indexOf("private fun speakNextChunkLocked")
        val end = text.indexOf("private fun engineFailedLocked", start)
        assertTrue(start >= 0 && end > start)
        val speakPath = text.substring(start, end)
        assertTrue(speakPath.contains("QUEUE_FLUSH"))
        assertFalse(speakPath.contains("stop()"))
        assertEquals(2, Regex("tts\\?\\.stop\\(\\)").findAll(text).count())
    }
}
