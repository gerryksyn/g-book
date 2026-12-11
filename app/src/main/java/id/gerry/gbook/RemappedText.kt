package id.gerry.gbook

/**
 * Book text after a one-time repair, plus the map from every old paragraph index onto the
 * paragraph that took its place.
 *
 * Both library migrations need exactly this: they rewrite a stored text file, and the saved
 * reading position, the chapter boundaries and the illustration anchors all address paragraphs by
 * index. Handing back the map is what lets the caller move those indexes instead of throwing the
 * reader's place away.
 *
 * [paragraphs] is the count before the repair, which is the index space [index] expects. A book
 * with nothing to repair is returned as [unchanged], so an interrupted migration can simply run
 * again.
 */
internal class RemappedText private constructor(
    val text: String,
    private val indexMap: IntArray,
    /** False when the book needed no repair and [text] is the original string. */
    val changed: Boolean,
    /** How many paragraphs were dropped. */
    val removed: Int
) {
    /** Paragraph count before the repair, which is the index space of [index]'s argument. */
    val paragraphs: Int get() = indexMap.size

    /** New index for an old paragraph index, clamped into the surviving range. */
    fun index(old: Int): Int {
        if (indexMap.isEmpty()) return 0
        return indexMap.getOrElse(old) { indexMap.last() }.coerceIn(0, indexMap.last())
    }

    companion object {
        /** The book as it was: every index maps onto itself. */
        fun unchanged(text: String, oldParagraphs: Int): RemappedText =
            RemappedText(text, IntArray(oldParagraphs) { it }, false, 0)

        /**
         * A repaired text, where [kept] are the old paragraph indexes that survived in order.
         *
         * A dropped paragraph points at the paragraph that now sits in its place, which is where
         * the decoration or the duplicated title used to be, so an anchor or a reading position
         * that landed on it still lands on the words the reader was looking at.
         */
        fun keeping(text: String, oldParagraphs: Int, kept: List<Int>, removed: Int): RemappedText {
            if (kept.size == oldParagraphs) {
                return RemappedText(text, IntArray(oldParagraphs) { it }, true, removed)
            }
            val indexMap = IntArray(oldParagraphs)
            var next = 0
            for (index in 0 until oldParagraphs) {
                if (next < kept.size && kept[next] == index) {
                    indexMap[index] = next
                    next++
                } else {
                    indexMap[index] = next.coerceAtMost(kept.lastIndex.coerceAtLeast(0))
                }
            }
            return RemappedText(text, indexMap, true, removed)
        }

        /**
         * A repaired text where a paragraph can also have moved, not just been dropped.
         *
         * The v1.2.8 EPUB pass adds scene breaks and drops footnote asides, so old paragraphs can
         * land several positions later. [newIndex] answers in the new paragraph space; every
         * caller still receives the same index map and the same clamping rules as [keeping].
         */
        fun mapped(
            text: String,
            oldParagraphs: Int,
            newParagraphs: Int,
            newIndex: (Int) -> Int
        ): RemappedText {
            val last = newParagraphs.coerceAtLeast(1) - 1
            val indexMap = IntArray(oldParagraphs) { index ->
                newIndex(index).coerceIn(0, last)
            }
            return RemappedText(text, indexMap, true, 0)
        }
    }
}
