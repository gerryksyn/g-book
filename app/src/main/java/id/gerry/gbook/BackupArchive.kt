package id.gerry.gbook

import com.google.gson.Gson
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Streaming, single-file backup format for G-Book.
 *
 * The old format was a CSV of progress fields: no EPUBs, no settings, no stats, no reviews, and
 * no way to restore onto a different device. This archive carries everything, but never holds a
 * whole book in memory. The manifest is the only entry read into a string; every EPUB and extracted
 * file is copied straight from an [InputStream] into the [ZipOutputStream] in 64 KB chunks, and
 * restore copies each entry straight to disk the same way.
 *
 * v1.1.9 fixes the restore failure seen on a real device. Three things were wrong:
 *
 * 1. File entries were rejected unless `manifest.json` happened to be the first ZIP entry.
 * 2. The library was written asynchronously, then SharedPreferences were cleared and rewritten,
 *    which could drop the just-restored `books` key.
 * 3. Every failure wore the same vague message, so a bad archive looked like an empty library.
 *
 * The manifest can now appear anywhere in the stream, files are always written to a safe name
 * under the current filesDir, the library is committed through [LibraryState.replaceBooks] before
 * settings are applied, and every rejection carries a specific [BackupProblem] message.
 */
/** Name of the one entry that is allowed to be read fully into memory. */
internal const val BACKUP_MANIFEST_ENTRY = "manifest.json"

/** Version of the archive format. A version mismatch is rejected rather than guessed at. */
internal const val BACKUP_FORMAT_VERSION = 1

/** A rejected archive, with wording that can be shown to the reader without translation. */
internal class BackupProblem(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * One persisted preference value, tagged with its type.
 *
 * SharedPreferences stores five different value types. Encoding them as tagged strings keeps the
 * manifest readable and lets a restore write each one back with the original type, instead of
 * turning a float into a string and silently changing a reader setting.
 */
internal data class ArchivedSetting(val type: String, val value: String) {
    companion object {
        const val STRING = "s"
        const val BOOLEAN = "b"
        const val INT = "i"
        const val LONG = "l"
        const val FLOAT = "f"
        const val STRING_SET = "set"
    }
}

/** One file in the archive and the device path it came from. */
internal data class ArchivedFile(val path: String, val source: String, val size: Long)

/** Everything needed to rebuild a library, held in the manifest rather than in the file entries. */
internal data class BackupManifest(
    val format: String = "gbook-full-backup",
    val version: Int = BACKUP_FORMAT_VERSION,
    val books: List<Book> = emptyList(),
    val settings: Map<String, ArchivedSetting> = emptyMap(),
    val files: List<ArchivedFile> = emptyList(),
    val sessions: Int = 0
)

/** Outcome of a restore, used for the confirmation message and the settings write. */
internal data class RestoreSummary(
    val books: Int,
    val files: Int,
    val duplicates: Int,
    val settings: Map<String, ArchivedSetting> = emptyMap(),
    val sessions: Int = 0
)

/**
 * The library as seen by the restore pipeline.
 *
 * [GBookStore] implements this with its SharedPreferences-backed repository. A JVM test can
 * implement it with an in-memory list, which is what lets the cross-directory restore test prove
 * that callers see the restored books immediately, not after a restart.
 */
internal interface LibraryState {
    fun books(): List<Book>
    fun replaceBooks(books: List<Book>)
}

/**
 * Clean, relative ZIP entry path for one source file.
 *
 * Only the basename is used: every app file already lives under a unique id or UUID, so a flat
 * `files/` folder cannot collide, and an absolute path from the exporting device can never become
 * an absolute path inside the archive.
 */
internal fun archiveEntryPath(path: String): String {
    val name = File(path).name
    require(name.isNotBlank() && name != "." && name != ".." &&
        !name.contains('/') && !name.contains('\\')) {
        "A file in this library has an unusable name: $path"
    }
    return "files/$name"
}

/** Inverse of [archiveEntryPath], applied to entry names coming from an untrusted archive. */
internal fun archiveFileName(entryPath: String): String {
    val segments = entryPath.split('/')
    val name = segments.last()
    if (name.isBlank() || name == "." || name == ".." || name.contains('\\') ||
        entryPath.startsWith("/") || segments.any { it == ".." }) {
        throw BackupProblem("This backup contains an unsafe file name: $entryPath")
    }
    return name
}

/** Where an imported EPUB lives for a given library directory. Shared by import and restore. */
internal fun epubPathIn(destination: File, bookId: String): String =
    File(destination, "$bookId.epub").absolutePath

/**
 * Files that belong to [books].
 *
 * An EPUB is stored alongside the extracted text, the cover and every cached illustration: a
 * library restored without its covers or inline plates would reopen with holes in the text. Paths
 * are deduplicated by source file, and the archive name is the basename because the app stores
 * each file under a unique id or UUID already.
 */
internal fun archivedFilesFor(books: List<Book>, epubPath: (Book) -> String): List<ArchivedFile> {
    val seen = HashSet<String>()
    val files = mutableListOf<ArchivedFile>()
    fun add(path: String?) {
        if (path.isNullOrBlank()) return
        val file = File(path)
        if (!file.isFile || !seen.add(file.absolutePath)) return
        files += ArchivedFile(archiveEntryPath(file.absolutePath), file.absolutePath, file.length())
    }
    books.forEach { book ->
        add(epubPath(book))
        add(book.textPath)
        add(book.coverPath)
        book.images.forEach { image -> add(image.path) }
    }
    return files
}

/**
 * Rebuilds book file paths against [destination].
 *
 * Restoring over an existing library replaces a book by id rather than appending a second copy.
 * Every path is derived from the destination directory, never from the absolute path written by
 * the exporting device, so a backup from another phone opens correctly. Reviews, quotes and
 * ratings travel with the book record.
 */
internal fun restoredBooks(books: List<Book>, destination: File): List<Book> {
    fun remap(path: String?): String? =
        path?.takeIf { it.isNotBlank() }?.let { File(destination, File(it).name).absolutePath }

    val unique = LinkedHashMap<String, Book>()
    books.forEach { book -> unique[book.id] = book }
    return unique.values.map { book ->
        book.copy(
            textPath = remap(book.textPath) ?: book.textPath,
            coverPath = remap(book.coverPath),
            images = book.images.map { image -> image.copy(path = remap(image.path) ?: image.path) },
            rating = snapRating(book.rating),
            // Gson leaves fields from older archives null. Normalising here keeps the new
            // semantic metadata safe to read without changing the on-disk backup format.
            paragraphStyles = book.paragraphStyles.orEmpty(),
            inlineSpans = book.inlineSpans.orEmpty(),
            listMarkers = book.listMarkers.orEmpty()
        )
    }
}

/** Merge result used by both the store and the JVM restore test. */
internal data class LibraryMerge(val books: List<Book>, val duplicates: Int)

/** Last write wins by id, preserving the incoming copy of a book restored over an older one. */
internal fun mergeRestoredBooks(local: List<Book>, incoming: List<Book>): LibraryMerge {
    val byId = LinkedHashMap<String, Book>()
    (local + incoming).forEach { byId[it.id] = it }
    val merged = byId.values.toList()
    return LibraryMerge(merged, local.size + incoming.size - merged.size)
}

/** Writes a complete archive, streaming every file entry. */
internal fun writeBackup(
    output: OutputStream,
    manifest: BackupManifest,
    openSource: (String) -> InputStream?,
    onProgress: (Int, Int) -> Unit = { _, _ -> }
) {
    val gson = Gson()
    ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
        zip.write(gson.toJson(manifest).toByteArray(Charsets.UTF_8))
        zip.closeEntry()

        manifest.files.forEachIndexed { index, file ->
            val source = openSource(file.source)
                ?: throw BackupProblem("A file in this library is missing: ${file.source}")
            source.use { input ->
                zip.putNextEntry(ZipEntry(file.path))
                input.copyTo(zip, bufferSize = 64 * 1024)
                zip.closeEntry()
            }
            onProgress(index + 1, manifest.files.size)
        }
    }
}

/**
 * Reads an archive, handing each file stream to [onFile] before moving on.
 *
 * The callback must consume the stream within its own scope; the zip is advanced to the next
 * entry as soon as it returns. That is what lets the caller write straight to a file on disk
 * without buffering the entry.
 *
 * `manifest.json` is normally first, but the order is not assumed. A file entry that arrives
 * before the manifest is still written, using its own entry name for the target, and the whole
 * entry list is validated once the manifest arrives. Nothing is silently skipped.
 */
internal fun readBackup(
    input: InputStream,
    onFile: (ArchivedFile, InputStream) -> Unit,
    onProgress: (Int, Int) -> Unit = { _, _ -> }
): BackupManifest {
    val gson = Gson()
    var manifest: BackupManifest? = null
    val seenEntries = HashSet<String>()
    var filesRead = 0
    try {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                if (entry.name == BACKUP_MANIFEST_ENTRY) {
                    manifest = gson.fromJson(zip.bufferedReader(Charsets.UTF_8).readText(), BackupManifest::class.java)
                        ?: throw BackupProblem("The backup manifest is empty.")
                    zip.closeEntry()
                    continue
                }
                seenEntries += entry.name
                val file = manifest?.files?.firstOrNull { it.path == entry.name }
                    ?: ArchivedFile(entry.name, "", entry.size)
                onFile(file, zip)
                filesRead++
                onProgress(filesRead, manifest?.files?.size?.coerceAtLeast(filesRead) ?: filesRead)
                zip.closeEntry()
            }
        }
    } catch (problem: BackupProblem) {
        throw problem
    } catch (error: Exception) {
        throw BackupProblem("This file is not a valid G-Book backup archive.", error)
    }

    val result = manifest ?: throw BackupProblem(
        "This file is not a valid G-Book backup archive. manifest.json is missing."
    )
    if (result.format != "gbook-full-backup") {
        throw BackupProblem("This is not a G-Book backup archive.")
    }
    if (result.version != BACKUP_FORMAT_VERSION) {
        throw BackupProblem("This backup was made by an incompatible version of G-Book.")
    }
    if (result.books.isEmpty()) {
        throw BackupProblem("This backup contains no books.")
    }
    val manifestNames = result.files.map { it.path }.toSet()
    seenEntries.firstOrNull { it !in manifestNames }?.let { unexpected ->
        throw BackupProblem("This backup contains an unexpected file: $unexpected")
    }
    if (filesRead < result.files.size) {
        throw BackupProblem(
            "This backup is incomplete. ${result.files.size - filesRead} file(s) are missing."
        )
    }
    return result
}

/**
 * Restores one archive into [destination] and publishes the result to [state].
 *
 * This is the whole state transition, not just a parser, so the JVM test can call it with a fake
 * state and see exactly what the app will see. [GBookStore] delegates to it and applies the
 * restored settings immediately afterwards.
 */
internal fun restoreLibraryFrom(
    input: InputStream,
    destination: File,
    state: LibraryState,
    onProgress: (Int, Int) -> Unit = { _, _ -> }
): RestoreSummary {
    var files = 0
    val manifest = readBackup(input, onFile = { file, stream ->
        val target = File(destination, archiveFileName(file.path))
        target.outputStream().buffered().use { out -> stream.copyTo(out, bufferSize = 64 * 1024) }
        files++
    }, onProgress = onProgress)

    val incoming = restoredBooks(manifest.books, destination)
    val merge = mergeRestoredBooks(state.books(), incoming)
    state.replaceBooks(merge.books)
    return RestoreSummary(
        books = incoming.size,
        files = files,
        duplicates = merge.duplicates,
        settings = manifest.settings,
        sessions = manifest.sessions
    )
}
