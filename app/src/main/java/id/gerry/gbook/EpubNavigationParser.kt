package id.gerry.gbook

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** One entry from an EPUB 2 NCX or EPUB 3 navigation document. */
internal data class EpubNavigationPoint(
    val title: String,
    val href: String,
    val depth: Int,
    /** Stable authored hierarchy path, for example `0/2/1`. */
    val navigationId: String = "",
    /** True when the authored label was an id/number, so the document heading should be tried. */
    val needsHeadingLookup: Boolean = false,
    /** True for authored roman labels (I, II, XII), which must not be rewritten as "Chapter N". */
    val preserveLabel: Boolean = false
)

/** Parses the publication-authored table of contents while preserving its nesting order. */
internal object EpubNavigationParser {

    fun parseNcx(xml: String): List<EpubNavigationPoint> {
        val document = parseXml(xml)
        if (document == null) {
            // Unparseable even after sanitizing: read the navPoints straight out of the markup.
            return parseRegexFallback(xml, ncx = true)
        }
        val navMap = document.documentElement.descendants()
            .firstOrNull { it.localTagName().equals("navMap", ignoreCase = true) }
            ?: return parseRegexFallback(xml, ncx = true)
        return buildList {
            navMap.childElements("navPoint").forEachIndexed { index, point ->
                parseNavPoint(point, 0, index.toString(), this)
            }
        }
    }

    fun parseNavDocument(xhtml: String): List<EpubNavigationPoint> {
        val document = parseXml(xhtml)
        if (document == null) {
            // Unparseable even after sanitizing: read the anchors straight out of the markup.
            return parseRegexFallback(xhtml, ncx = false)
        }
        val navs = document.documentElement.descendants()
            .filter { it.localTagName().equals("nav", ignoreCase = true) }
            .toList()
        // Prefer the nav that is explicitly the table of contents. If none declares
        // epub:type="toc" or role="doc-toc", fall back to the FIRST nav that actually contains a
        // list of links — many EPUB 3 files use a bare <nav> with no type attribute at all, and
        // requiring the attribute made those books come back with an empty table of contents
        // (which is what surfaced as every chapter being called "Unknown").
        // A landmarks nav sometimes carries a stray role="doc-toc". Trust the explicit
        // epub:type first: landmarks and page lists are navigation aids, not the chapter list.
        val toc = navs.firstOrNull(::isTocNav)
            ?: navs.firstOrNull { nav ->
                !isNonTocNav(nav) && nav.descendants().any { it.localTagName().equals("a", true) }
            }

        // Only the selected TOC is used. Falling back to every nav made page-list anchors appear
        // as chapters in books whose TOC itself was unparseable.
        val candidates = if (toc != null) listOf(toc) else navs.filterNot(::isNonTocNav)
        for (candidate in candidates) {
            val points = parseNavElement(candidate)
            if (points.isNotEmpty()) return points
        }
        return parseRegexFallback(xhtml, ncx = false)
    }

    private fun navTypes(nav: Element): Set<String> = nav.attributeByLocalName("type")
        .orEmpty()
        .split(Regex("\\s+"))
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()

    /** Navigation aids that must never be mistaken for the authored table of contents. */
    private fun isNonTocNav(nav: Element): Boolean = navTypes(nav).any { it in NON_TOC_TYPES }

    private fun isTocNav(nav: Element): Boolean {
        val types = navTypes(nav)
        if (types.any { it in NON_TOC_TYPES }) return false
        if ("toc" in types) return true
        // An older converter may put role="doc-toc" on a nav with no epub:type at all.
        return types.isEmpty() && nav.getAttribute("role").equals("doc-toc", ignoreCase = true)
    }

    /** One label/anchor pair, with roman numerals kept exactly as the publisher wrote them. */
    private fun point(
        label: String, href: String, depth: Int, navigationId: String, index: Int
    ): EpubNavigationPoint {
        val roman = ChapterTitles.isRomanNavLabel(label)
        return EpubNavigationPoint(
            title = if (roman) ChapterTitles.clean(label) else ChapterTitles.normalize(label, index),
            href = href,
            depth = depth,
            navigationId = navigationId,
            needsHeadingLookup = !roman && ChapterTitles.isPlaceholder(label),
            preserveLabel = roman
        )
    }

    private fun parseNavElement(nav: Element): List<EpubNavigationPoint> {
        val rootList = nav.childElements("ol").firstOrNull()
            ?: nav.descendants().firstOrNull { it.localTagName().equals("ol", ignoreCase = true) }
            ?: return emptyList()
        return buildList { parseOrderedList(rootList, 0, "", this) }
    }

    private fun parseNavPoint(
        navPoint: Element,
        depth: Int,
        navigationId: String,
        output: MutableList<EpubNavigationPoint>
    ) {
        val label = navPoint.childElements("navLabel").firstOrNull()
            ?.descendants()
            ?.firstOrNull { it.localTagName().equals("text", ignoreCase = true) }
            ?.textContent
            ?.cleanLabel()
        val href = navPoint.childElements("content").firstOrNull()
            ?.getAttribute("src")
            ?.trim()
        if (!label.isNullOrBlank() && !href.isNullOrBlank()) {
            // A TOC label of "001" or "chapter_04" is an id; a roman label is a real chapter.
            output += point(label, href, depth, navigationId, output.size)
        }
        navPoint.childElements("navPoint").forEachIndexed { index, child ->
            parseNavPoint(child, depth + 1, "$navigationId/$index", output)
        }
    }

    private fun parseOrderedList(
        orderedList: Element,
        depth: Int,
        parentId: String,
        output: MutableList<EpubNavigationPoint>
    ) {
        orderedList.childElements("li").forEachIndexed { index, item ->
            val navigationId = if (parentId.isEmpty()) index.toString() else "$parentId/$index"
            val link = item.children().firstOrNull {
                it.localTagName().equals("a", ignoreCase = true) && it.getAttribute("href").isNotBlank()
            }
            val labelElement = link ?: item.children().firstOrNull {
                it.localTagName().equals("span", ignoreCase = true)
            }
            // The visible text is preferred, but some publishers put the chapter name only in the
            // anchor's title attribute, and some use <img alt="..."> inside the anchor. Falling
            // back through those keeps the chapter name instead of dropping the entry.
            val altText = link?.descendants()
                ?.firstOrNull { it.localTagName().equals("img", ignoreCase = true) }
                ?.getAttribute("alt")
                ?.cleanLabel()
            // An anchor that wraps an image has no text of its own — the alt attribute IS the
            // chapter name. The raw textContent in that case is the markup, not a label.
            val visibleText = labelElement?.textContent
                ?.takeUnless { altText != null && it.contains("<") }
                ?.cleanLabel()
            val label = visibleText?.takeIf { it.isNotBlank() }
                ?: altText?.takeIf { it.isNotBlank() }
                ?: link?.getAttribute("title")?.cleanLabel()?.takeIf { it.isNotBlank() }
                ?: ownText(item).takeIf { it.isNotBlank() }
            // A wrapper node ("Book One", "Part II") often has a span or plain text but no link
            // of its own. Its first child link is a valid target for the header: the header and
            // its first subchapter share a block, but the two labels stay separate entries.
            val href = link?.getAttribute("href")?.trim()
                ?: item.descendants()
                    .firstOrNull {
                        it.localTagName().equals("a", ignoreCase = true) &&
                            it.getAttribute("href").isNotBlank()
                    }
                    ?.getAttribute("href")
                    ?.trim()
            if (!label.isNullOrBlank() && !href.isNullOrBlank()) {
                output += point(label, href, depth, navigationId, output.size)
            }
            item.childElements("ol").forEach { parseOrderedList(it, depth + 1, navigationId, output) }
        }
    }

    /**
     * Parses the navigation document, tolerating the malformed XML that real EPUBs contain.
     *
     * Two failures are handled here, and both used to silently produce an empty table of
     * contents (which is what made every chapter read as "Unknown"):
     *
     *  1. An unbound namespace prefix. `<nav epub:type="toc">` without a matching
     *     `xmlns:epub="..."` declaration is not well-formed XML, and the parser throws on it.
     *  2. A DOCTYPE with an external DTD reference, which the parser also rejects when
     *     external entities are disabled (as they must be, for safety).
     *
     * The document is first parsed as-is. If that fails, the offending constructs are stripped
     * and it is parsed again — so a slightly broken file still yields its real chapter names.
     * If even that fails, [parseRegexFallback] reads the links straight out of the markup.
     */
    private fun parseXml(value: String): org.w3c.dom.Document? =
        parseStrict(value) ?: parseStrict(value.sanitizeMalformedXml())

    /** Parses with namespaces on; returns null if the document is not well-formed. */
    private fun parseStrict(value: String): org.w3c.dom.Document? = runCatching {
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }.newDocumentBuilder().parse(ByteArrayInputStream(value.toByteArray(Charsets.UTF_8)))
    }.getOrNull()

    /**
     * Removes the constructs that make an otherwise-readable navigation document unparseable.
     *
     * - The DOCTYPE declaration, together with any internal subset in square brackets.
     * - Any attribute whose prefix is not bound: `epub:type`, `xlink:href` and friends are
     *   dropped from the markup, keeping the element and its real attributes.
     *
     * Prefixes that ARE declared on the root element (`xmlns:epub=`, `xmlns:xlink=`, …) are
     * left alone — stripping `xlink:href` would throw away a real link target.
     */
    private fun String.sanitizeMalformedXml(): String {
        var out = replace(DOCTYPE_PATTERN, "")
        val declared = DECLARED_PREFIX_PATTERN.findAll(out)
            .map { it.groupValues[1] }
            .map { it.lowercase() }
            .toSet()
        out = UNBOUND_PREFIXED_ATTR.replace(out) { match ->
            val prefix = match.groupValues[1]
            val name = match.groupValues[2]
            val value = match.groupValues[3]
            if (prefix.lowercase() in declared) {
                // The prefix is properly bound; leave the attribute exactly as it was.
                match.value
            } else if (name.equals("type", ignoreCase = true) || name.equals("role", ignoreCase = true)) {
                // Keep the value of epub:type as a plain attribute, so the toc detection still
                // works even though the namespace declaration was missing.
                " ${name.lowercase()}=\"$value\""
            } else {
                ""
            }
        }
        return out
    }

    /**
     * Last-resort extraction for navigation documents that are too broken to parse as XML.
     *
     * Reads `<li><a href="...">label</a>` pairs (EPUB 3) or
     * `<navPoint><navLabel><text>name</text>…<content src="…"/>` (EPUB 2) straight out of the
     * markup. It is deliberately simple — a broken document is better served by approximate
     * chapter names than by none.
     */
    private fun parseRegexFallback(value: String, ncx: Boolean): List<EpubNavigationPoint> {
        val points = mutableListOf<EpubNavigationPoint>()
        if (!ncx) {
            // A broken nav document still has its nav elements. Restrict the last-resort scan to
            // the TOC one: page-list labels are page numbers and must never become chapters.
            val source = tocNavSection(value) ?: value
            ANCHOR_PATTERN.findAll(source).forEachIndexed { index, match ->
                val href = match.groupValues[1].trim()
                val label = match.groupValues[2].cleanLabel()
                if (href.isNotBlank() && label.isNotBlank()) {
                    points += point(label, href, 0, index.toString(), index)
                }
            }
            if (points.isNotEmpty()) return points
        }
        NCX_POINT_PATTERN.findAll(value).forEachIndexed { index, match ->
            val label = match.groupValues[1].cleanLabel()
            val href = match.groupValues[2].trim()
            if (label.isNotBlank() && href.isNotBlank()) {
                points += point(label, href, 0, index.toString(), index)
            }
        }
        return points
    }

    /** Text directly inside an <li>, before any nested list, for linkless wrapper headers. */
    private fun ownText(item: Element): String = buildString {
        var node: Node? = item.firstChild
        while (node != null) {
            if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
                append(node.nodeValue.orEmpty()).append(' ')
            } else if (node is Element && node.localTagName().equals("ol", ignoreCase = true)) {
                break
            }
            node = node.nextSibling
        }
    }.cleanLabel()

    private fun Element.children(): List<Element> = buildList {
        var node: Node? = firstChild
        while (node != null) {
            if (node is Element) add(node)
            node = node.nextSibling
        }
    }

    private fun Element.childElements(name: String): List<Element> =
        children().filter { it.localTagName().equals(name, ignoreCase = true) }

    private fun Element.descendants(): Sequence<Element> = sequence {
        yield(this@descendants)
        children().forEach { yieldAll(it.descendants()) }
    }

    private fun Element.localTagName(): String = localName ?: tagName.substringAfter(':')

    private fun Element.attributeByLocalName(name: String): String? {
        for (index in 0 until attributes.length) {
            val attribute = attributes.item(index)
            if ((attribute.localName ?: attribute.nodeName.substringAfter(':')).equals(name, ignoreCase = true)) {
                return attribute.nodeValue
            }
        }
        return null
    }

    private fun String.cleanLabel(): String = replace(Regex("\\s+"), " ").trim()

    /** Isolates the body of the TOC nav for regex fallback on malformed nav documents. */
    private fun tocNavSection(value: String): String? {
        val candidates = NAV_SECTION_PATTERN.findAll(value).toList()
        fun isToc(attrs: String): Boolean {
            val type = NAV_TYPE_ATTR.find(attrs)?.groupValues?.get(1).orEmpty()
                .lowercase().split(Regex("\\s+")).toSet()
            val role = NAV_ROLE_ATTR.find(attrs)?.groupValues?.get(1).orEmpty().lowercase()
            if (type.any { it in NON_TOC_TYPES }) return false
            return "toc" in type || (type.isEmpty() && role == "doc-toc")
        }
        return candidates.firstOrNull { isToc(it.groupValues[1]) }?.groupValues?.get(2)
    }

    /** Nav types that are indexes into the book, never the book's own chapter hierarchy. */
    private val NON_TOC_TYPES = setOf(
        "landmarks", "pagelist", "page-list", "glossary", "index", "notes", "bodymatter"
    )

    private val DOCTYPE_PATTERN =
        Regex("<!DOCTYPE[^>]*(\\[[^]]*\\])?[^>]*>", RegexOption.IGNORE_CASE)

    /** Matches `prefix:name="value"` where the prefix has no namespace declaration. */
    private val UNBOUND_PREFIXED_ATTR =
        Regex("\\s([A-Za-z][A-Za-z0-9_-]*):([A-Za-z][A-Za-z0-9_-]*)\\s*=\\s*\"([^\"]*)\"")

    /** Matches an `xmlns:prefix="..."` declaration on any element. */
    private val DECLARED_PREFIX_PATTERN =
        Regex("xmlns:([A-Za-z][A-Za-z0-9_-]*)\\s*=", RegexOption.IGNORE_CASE)

    private val NAV_SECTION_PATTERN =
        Regex("<nav\\b([^>]*)>([\\s\\S]*?)</nav>", RegexOption.IGNORE_CASE)

    private val NAV_TYPE_ATTR =
        Regex("\\btype\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)

    private val NAV_ROLE_ATTR =
        Regex("\\brole\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)

    private val ANCHOR_PATTERN =
        Regex("<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)

    private val NCX_POINT_PATTERN = Regex(
        "<navPoint\\b[\\s\\S]*?<text>([\\s\\S]*?)</text>[\\s\\S]*?<content\\b[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']",
        RegexOption.IGNORE_CASE
    )
}
