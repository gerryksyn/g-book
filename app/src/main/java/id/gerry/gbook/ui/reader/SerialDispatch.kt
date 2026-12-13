package id.gerry.gbook.ui.reader

import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * A thin, JVM-testable instrument around a single executor.
 *
 * The TTS engine hands every binder call to one of these. The delegate is a Handler on a private
 * HandlerThread in production, so TextToSpeech has a Looper and never sees the Main thread. The
 * counters exist so a unit test can prove the contract instead of trusting a comment: after a
 * burst of commands from several threads the observed concurrency must be 1, and the executing
 * thread must never be the caller's thread.
 */
internal data class DispatchStats(
    val peakConcurrency: Int,
    val threadNames: Set<String>,
    val executed: Int
)

internal class SerialDispatch(private val delegate: Executor) {
    private val active = AtomicInteger(0)
    private val peak = AtomicInteger(0)
    private val executed = AtomicLong(0)
    private val threads = Collections.synchronizedSet(LinkedHashSet<String>())

    fun execute(action: () -> Unit) {
        delegate.execute {
            val running = active.incrementAndGet()
            peak.updateAndGet { current -> maxOf(current, running) }
            threads.add(Thread.currentThread().name)
            try {
                action()
            } finally {
                active.decrementAndGet()
                executed.incrementAndGet()
            }
        }
    }

    fun stats(): DispatchStats = DispatchStats(peak.get(), threads.toSet(), executed.get().toInt())
}
