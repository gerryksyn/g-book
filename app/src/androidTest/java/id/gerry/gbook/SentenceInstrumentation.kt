package id.gerry.gbook

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.util.Log
import id.gerry.gbook.ui.reader.TextSentences

/**
 * Runs the abbreviation regression cases on the Android runtime, where ICU sentence boundaries
 * can differ from the desktop JVM. Uses a small custom instrumentation so no extra test runner
 * dependency is needed.
 */
class SentenceInstrumentation : Instrumentation() {

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun start() {
        super.start()
        val failures = ArrayList<String>()

        fun check(name: String, expected: List<String>, paragraph: String) {
            val actual = TextSentences.ranges(paragraph)
                .map { paragraph.substring(it.first, it.last + 1) }
            if (actual != expected) failures += "$name: expected $expected but got $actual"
        }

        check(
            "embedded newline",
            listOf("Mrs.\nMacauley was waiting.", "She held a letter."),
            "Mrs.\nMacauley was waiting. She held a letter."
        )
        check(
            "non-breaking space",
            listOf("Mrs.\u00A0Macauley was waiting.", "She held a letter."),
            "Mrs.\u00A0Macauley was waiting. She held a letter."
        )
        check(
            "HTML entity",
            listOf("Prof.&nbsp;Bakri berkata.", "Semua setuju."),
            "Prof.&nbsp;Bakri berkata. Semua setuju."
        )
        check(
            "inline tag",
            listOf("Mrs.<br>Macauley was waiting.", "She held a letter."),
            "Mrs.<br>Macauley was waiting. She held a letter."
        )
        check(
            "smart quotes",
            listOf("“Mrs. Macauley was waiting.”", "She held a letter."),
            "“Mrs. Macauley was waiting.” She held a letter."
        )
        check(
            "Indonesian honorific",
            listOf("Dr. Siti masuk.", "Dia membawa buku."),
            "Dr. Siti masuk. Dia membawa buku."
        )

        val paragraphWithWhitespace = "Mrs.\nMacauley\u00A0left. She stayed."
        val ranges = TextSentences.ranges(paragraphWithWhitespace)
        if (ranges.size != 2 ||
            paragraphWithWhitespace.substring(ranges[0]) != "Mrs.\nMacauley\u00A0left." ||
            paragraphWithWhitespace.substring(ranges[1]) != "She stayed."
        ) {
            failures += "original offsets: $ranges"
        }

        val paragraphText = "Mrs.\nMacauley was waiting. She held a letter."
        val paragraphs = splitParagraphs(paragraphText)
        if (paragraphs != listOf(paragraphText)) {
            failures += "paragraph splitter: $paragraphs"
        }

        val spoken = TextSentences.forSpeech("Mrs.<br>Macauley&nbsp;left…")
        if (spoken != "Mrs. Macauley left") failures += "speech cleanup: $spoken"

        val result = Bundle()
        if (failures.isEmpty()) {
            Log.i("GBookAndroidTest", "ALL_ABBREVIATION_CHECKS_PASSED")
            result.putString("status", "PASS")
            finish(Activity.RESULT_OK, result)
        } else {
            failures.forEach { Log.e("GBookAndroidTest", it) }
            result.putString("status", "FAIL")
            result.putString("details", failures.joinToString("\n"))
            finish(Activity.RESULT_CANCELED, result)
        }
    }
}
