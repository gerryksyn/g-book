package id.gerry.gbook

/**
 * Turns authored TOC hrefs into absolute paragraph indexes for one import.
 *
 * One resolver exists per book parse, so its document-order cursors live exactly as long as the
 * navigation walk that needs them. Each spine document is described once ([EpubTocDocument]) and
 * every entry resolves in three steps:
 *
 *  1. the path names a spine document that has text, otherwise the entry is dropped;
 *  2. an authored anchor that exists in that document wins ([EpubAnchorTargets.lookup]);
 *  3. otherwise the fragment is matched against the document's heading blocks in monotonic order
 *     ([EpubAnchorTargets.fallbackIndex]) and the cursor advances.
 *
 * Anchored entries advance the cursor too, so a fallback match always searches forward from the
 * last paragraph any earlier entry pointed at. That is what keeps a run of unresolved fragments
 * from stacking several chapters on paragraph 0.
 */
internal class EpubTocResolver(documents: Map<String, EpubTocDocument>) {

    /** One spine document as the resolver needs it: where it starts and what it contains. */
    data class EpubTocDocument(
        val startParagraph: Int,
        val paragraphs: List<String>,
        val anchors: Map<String, Int> = emptyMap(),
        val headings: List<Int> = emptyList()
    )

    private val documents = documents.toMap()
    private val cursors = HashMap<String, Int>()

    /** Absolute paragraph index for [href], or null when its spine document has no text. */
    fun resolve(href: String): Int? {
        val decoded = EpubPaths.decode(href)
        val path = decoded.substringBefore('#').removePrefix("./")
        val documentPath = documents.keys.firstOrNull { it == path }
            ?: documents.keys.firstOrNull { it.equals(path, ignoreCase = true) }
            ?: return null
        val document = documents.getValue(documentPath)
        val fragment = decoded.substringAfter('#', "").takeIf { it.isNotBlank() }
            ?: return document.startParagraph
        if (document.paragraphs.isEmpty()) return document.startParagraph
        val lastIndex = document.paragraphs.lastIndex

        EpubAnchorTargets.lookup(document.anchors, fragment)?.let { index ->
            val target = index.coerceIn(0, lastIndex)
            cursors[documentPath] = maxOf(cursors[documentPath] ?: -1, target)
            return document.startParagraph + target
        }

        val after = cursors[documentPath] ?: -1
        val fallback = EpubAnchorTargets.fallbackIndex(
            document.paragraphs,
            document.headings,
            fragment,
            after
        ) ?: return document.startParagraph + after.coerceIn(0, lastIndex)
        val target = fallback.coerceIn(0, lastIndex)
        cursors[documentPath] = maxOf(after, target)
        return document.startParagraph + target
    }

    /** Resolves a whole navigation list, dropping entries whose document is missing. */
    fun resolveAll(points: List<EpubNavigationPoint>): List<Pair<EpubNavigationPoint, Int>> =
        points.mapNotNull { point -> resolve(point.href)?.let { point to it } }

    companion object {
        /**
         * Builds a resolver straight from source documents in spine order. Used by tests and by
         * callers that only hold markup; the importer passes the documents it already extracted
         * so no document is parsed twice.
         */
        fun fromSources(sources: List<Pair<String, String>>): EpubTocResolver {
            val documents = LinkedHashMap<String, EpubTocDocument>(sources.size)
            var start = 0
            sources.forEach { (path, html) ->
                val extracted = extractEpubDocument(html)
                val paragraphs = extracted.document.paragraphs
                if (paragraphs.isNotEmpty()) {
                    documents[path] = EpubTocDocument(
                        startParagraph = start,
                        paragraphs = paragraphs,
                        anchors = EpubAnchorTargets.anchorsOf(extracted.document.anchors),
                        headings = EpubAnchorTargets.headingIndexes(paragraphs, extracted.annotation)
                    )
                    start += paragraphs.size
                }
            }
            return EpubTocResolver(documents)
        }
    }
}
