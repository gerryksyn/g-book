package id.gerry.gbook

/**
 * Cold-start snapshot and its state machine.
 *
 * The library JSON, presentation preferences and last-read id are read once on a background
 * thread. Composition starts from [StartupState.Loading] with no disk access, so the first frame
 * is free to draw at the panel's native refresh rate. A corrupt or unreadable state file falls
 * back to an empty library instead of crashing launch.
 */
internal data class StartupSnapshot(
    val books: List<Book> = emptyList(),
    val listView: Boolean = false,
    val recentSort: Boolean = true,
    val lastReadBookId: String? = null
)

internal sealed interface StartupState {
    data object Loading : StartupState
    data class Ready(val snapshot: StartupSnapshot) : StartupState
    data class Failed(val snapshot: StartupSnapshot, val message: String) : StartupState

    val snapshotOrEmpty: StartupSnapshot
        get() = when (this) {
            is Loading -> StartupSnapshot()
            is Ready -> snapshot
            is Failed -> snapshot
        }
}

internal object StartupStateMachine {
    fun load(read: () -> StartupSnapshot): StartupState = try {
        StartupState.Ready(read())
    } catch (t: Throwable) {
        StartupState.Failed(
            StartupSnapshot(),
            t.message?.takeIf { it.isNotBlank() } ?: "Saved state could not be read."
        )
    }

    /** A background migration commit refreshes an already-loaded snapshot without a second read on Main. */
    fun onRevision(current: StartupState, revision: Long, read: () -> StartupSnapshot): StartupState =
        if (revision <= 0L || current is StartupState.Loading) current else load(read)
}
