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
 * restore copies each entry straight to disk the same way. That is what keeps a large library from
 * spiking RAM or tripping OOM on a phone.
 *
 * Nothing here knows about Android SAF or SharedPreferences. The activity supplies the streams and
 * the store supplies the settings map, so the format can be round-tripped in a JVM test.
 */

/** Name of the one entry that is allowed to be read fully into memory. */
internal const val BACKUP_MANIFEST_ENTRY = "manifest.json"

/** Version of the archive format. A version mismatch is rejected rather than guessed at. */
internal const val BACKUP_FORMAT_VERSION = 1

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

/** Outcome of a restore, used for the confirmation message. */
data class RestoreSummary(val books: Int, val files: Int, val duplicates: Int)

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
        files += ArchivedFile("files/${file.name}", file.absolutePath, file.length())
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
 * Restoring over an existing library replaces a book by id rather than appending a second copy:
 * the same book appearing twice in the tabs was one of the failures of the old progress-only
 * restore. Saved review and quote text travel with the book record.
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
            images = book.images.map { image -> image.copy(path = remap(image.path) ?: image.path) }
        )
    }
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
                ?: error("A file in this library is missing: ${file.source}")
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
 */
internal fun readBackup(
    input: InputStream,
    onFile: (ArchivedFile, InputStream) -> Unit,
    onProgress: (Int, Int) -> Unit = { _, _ -> }
): BackupManifest {
    val gson = Gson()
    var manifest: BackupManifest? = null
    var filesRead = 0
    ZipInputStream(input).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == BACKUP_MANIFEST_ENTRY) {
                manifest = gson.fromJson(zip.bufferedReader().readText(), BackupManifest::class.java)
            } else {
                val current = manifest ?: error("The archive manifest must be the first entry.")
                val file = current.files.firstOrNull { it.path == entry.name }
                    ?: error("Unexpected file in archive: ${entry.name}")
                onFile(file, zip)
                filesRead++
                onProgress(filesRead, current.files.size)
            }
            zip.closeEntry()
        }
    }
    val result = manifest ?: error("This is not a G-Book backup archive.")
    require(result.format == "gbook-full-backup") { "This is not a G-Book backup archive." }
    require(result.version == BACKUP_FORMAT_VERSION) { "This backup was made by an incompatible version." }
    return result
}
