package id.gerry.gbook

import java.net.URLDecoder

/**
 * Pure, JVM-testable resolution of EPUB resource hrefs inside a ZIP archive.
 *
 * EPUB hrefs are relative to the document that contains them, not to the archive root. Oxford
 * chapter documents, for example, use `../Images/fig09.jpg` from `OEBPS/Text/ch04.xhtml`, while
 * publishers routinely add a query or a fragment, escape a space as `%20`, and disagree with the
 * ZIP about letter case. A plain map lookup silently dropped every one of those illustrations.
 *
 * This object owns the whole decision, so import, migration and tests all resolve an href the
 * same way. It is deliberately free of Android and ZIP dependencies: callers pass entry names as
 * strings and receive the entry name that actually exists.
 */
internal object EpubPaths {

    /** Decodes percent escapes without treating a literal `+` as a space. */
    fun decode(value: String): String = runCatching {
        URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
    }.getOrDefault(value).replace("&amp;", "&")

    /** Href with its fragment and query removed, slashes normalised and escapes decoded. */
    fun cleanHref(href: String): String =
        decode(href.substringBefore('#').substringBefore('?').replace('\\', '/').trim())

    /**
     * Resolves [href] against the directory of [baseEntry] using RFC 3986 dot-segment rules.
     *
     * Archive names are always relative: a leading slash in a publisher href is stripped rather
     * than producing an absolute path that can never match a ZIP entry. Runs of `..` stop at the
     * archive root, so a malformed href cannot escape into an unrelated entry.
     */
    fun resolve(baseEntry: String, href: String): String {
        val target = cleanHref(href)
        if (target.isEmpty()) return ""
        val folder = baseEntry.substringBeforeLast('/', missingDelimiterValue = "")
        val combined = if (target.startsWith("/")) {
            target.trimStart('/')
        } else if (folder.isEmpty()) {
            target
        } else {
            "$folder/$target"
        }
        return normalize(combined)
    }

    /**
     * Resolves a navigation href while keeping its fragment.
     *
     * [resolve] deliberately drops fragments for image lookups, but a TOC entry pointing at
     * `#ch7` inside a one-file chapter is a different section from `#ch6`. Resolving those
     * hrefs with the image helper erased every anchor and made a book with twelve TOC entries
     * look like one chapter. The path portion still goes through [resolve], so dot segments,
     * escaped spaces and leading slashes are handled identically.
     */
    fun resolveNavigation(baseEntry: String, href: String): String {
        val decoded = decode(href.trim())
        val fragment = decoded.substringAfter('#', "")
        val path = resolve(baseEntry, decoded.substringBefore('#'))
        return if (fragment.isEmpty()) path else "$path#$fragment"
    }

    /**
     * Finds the archive entry an href points at.
     *
     * Exact match wins. A case-insensitive match comes next, because a chapter can say `Images`
     * while the ZIP says `images`. When neither resolves, the OPF manifest is consulted: a
     * publisher may declare the real href there and use a shortened or stale one in the document.
     * [manifestHrefs] may contain any manifest item, but image items are what callers pass.
     */
    fun findEntry(
        entryNames: Collection<String>,
        baseEntry: String,
        href: String,
        manifestHrefs: Collection<String> = emptyList(),
        opfEntry: String? = null
    ): String? {
        val target = resolve(baseEntry, href)
        if (target.isEmpty()) return null
        val byNormalized = LinkedHashMap<String, String>()
        entryNames.forEach { name ->
            val normalized = normalize(name)
            if (normalized.isNotEmpty()) byNormalized.putIfAbsent(normalized, name)
        }
        byNormalized[target]?.let { return it }
        byNormalized.firstNotNullOfOrNull { (normalized, name) ->
            name.takeIf { normalized.equals(target, ignoreCase = true) }
        }?.let { return it }

        val opf = opfEntry ?: entryNames.firstOrNull { it.endsWith(".opf", ignoreCase = true) } ?: return null
        val manifestPaths = manifestHrefs.map { resolve(opf, it) }.filter { it.isNotEmpty() }
        manifestPaths.firstOrNull { it.equals(target, ignoreCase = true) }?.let { manifestPath ->
            return byNormalized.firstNotNullOfOrNull { (normalized, name) ->
                name.takeIf { normalized.equals(manifestPath, ignoreCase = true) }
            }
        }
        // Last resort for a stale document href: match a manifest image by its final two path
        // segments. Only a unique match is accepted, so a common filename cannot bind to the
        // wrong plate.
        val suffix = target.split('/').takeLast(2).joinToString("/")
        val suffixMatches = byNormalized.filter { (normalized, _) ->
            normalized.split('/').takeLast(2).joinToString("/").equals(suffix, ignoreCase = true)
        }
        return if (suffixMatches.size == 1) suffixMatches.values.single() else null
    }

    /** Image manifest hrefs from one OPF document, in manifest order. */
    fun manifestImageHrefs(opf: String): List<String> = Regex("<item\\b([^>]*)/?>", RegexOption.IGNORE_CASE)
        .findAll(opf)
        .mapNotNull { match ->
            val attrs = match.groupValues[1]
            val href = attribute(attrs, "href") ?: return@mapNotNull null
            val media = attribute(attrs, "media-type").orEmpty()
            href.takeIf {
                media.startsWith("image/", ignoreCase = true) ||
                    IMAGE_EXTENSIONS.any { ext -> it.endsWith(ext, ignoreCase = true) }
            }
        }
        .toList()

    /** Attribute value from an OPF/XML attribute run, independent of quote style. */
    fun attribute(attrs: String, name: String): String? =
        Regex("\\b${Regex.escape(name)}\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .find(attrs)?.groupValues?.get(1)

    /** RFC 3986 dot-segment collapse. Empty and `.` segments disappear; `..` pops one segment. */
    private fun normalize(path: String): String {
        val segments = ArrayDeque<String>()
        path.split('/').forEach { segment ->
            when {
                segment.isEmpty() || segment == "." -> {}
                segment == ".." -> if (segments.isNotEmpty()) segments.removeLast()
                else -> segments.addLast(segment)
            }
        }
        return segments.joinToString("/")
    }

    private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".bmp")
}
