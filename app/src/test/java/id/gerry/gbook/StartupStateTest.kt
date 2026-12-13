package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cold-start state flow tests: no Main-thread reads and no crash on a bad state file. */
class StartupStateTest {
    private val book = Book(
        id = "book-1",
        title = "A Book",
        author = "Someone",
        format = "epub",
        textPath = "/tmp/book.txt",
        coverPath = null
    )

    @Test
    fun loadingStartsWithAnEmptySnapshot() {
        val state = StartupState.Loading
        assertTrue(state.snapshotOrEmpty.books.isEmpty())
        assertEquals(true, state.snapshotOrEmpty.recentSort)
    }

    @Test
    fun aSuccessfulReadPublishesTheWholeSnapshot() {
        val state = StartupStateMachine.load {
            StartupSnapshot(listOf(book), listView = true, recentSort = false, lastReadBookId = "book-1")
        }
        val snapshot = (state as StartupState.Ready).snapshot
        assertEquals(listOf(book), snapshot.books)
        assertEquals(true, snapshot.listView)
        assertEquals(false, snapshot.recentSort)
        assertEquals("book-1", snapshot.lastReadBookId)
    }

    @Test
    fun aCorruptStateFileFallsBackToAnEmptyLibrary() {
        val state = StartupStateMachine.load { error("corrupt JSON") }
        assertTrue(state is StartupState.Failed)
        assertTrue(state.snapshotOrEmpty.books.isEmpty())
        assertEquals("corrupt JSON", (state as StartupState.Failed).message)
    }

    @Test
    fun aMissingStateFileAlsoFallsBackWithoutThrowing() {
        val state = StartupStateMachine.load { throw IllegalStateException("missing") }
        assertTrue(state is StartupState.Failed)
        assertTrue(state.snapshotOrEmpty.books.isEmpty())
    }

    @Test
    fun migrationRevisionRefreshesAnAlreadyLoadedSnapshot() {
        val first = StartupStateMachine.load { StartupSnapshot(listOf(book)) }
        val refreshed = StartupStateMachine.onRevision(first, 1L) {
            StartupSnapshot(listOf(book.copy(title = "Migrated")), listView = true)
        }
        val snapshot = (refreshed as StartupState.Ready).snapshot
        assertEquals("Migrated", snapshot.books.first().title)
        assertEquals(true, snapshot.listView)
    }

    @Test
    fun zeroRevisionDoesNotTriggerAnotherRead() {
        var reads = 0
        val state = StartupState.Loading
        val result = StartupStateMachine.onRevision(state, 0L) {
            reads++
            StartupSnapshot()
        }
        assertEquals(0, reads)
        assertEquals(state, result)
    }
}
