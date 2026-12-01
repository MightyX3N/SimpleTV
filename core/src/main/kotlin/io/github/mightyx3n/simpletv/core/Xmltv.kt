package io.github.mightyx3n.simpletv.core

import org.xmlpull.v1.XmlPullParser
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class Programme(
    val channelId: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String,
)

/**
 * Streaming XMLTV reader. Guide files are often 50-200 MB, so it never holds the file in memory:
 * each programme is handed to [onProgramme] as soon as it is read, and only channels in [wanted]
 * inside the [fromMs]..[toMs] window are kept.
 */
object Xmltv {
    private val withZone = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")

    fun parseTime(s: String): Long? {
        val t = s.trim()
        return try {
            when {
                t.length >= 20 -> OffsetDateTime.parse(t.substring(0, 20), withZone).toInstant().toEpochMilli()
                t.length >= 14 -> OffsetDateTime.parse(t.substring(0, 14) + " +0000", withZone).toInstant().toEpochMilli()
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Returns the number of programmes kept. */
    fun read(
        parser: XmlPullParser,
        wanted: Set<String>,
        fromMs: Long,
        toMs: Long,
        onProgramme: (Programme) -> Unit,
    ): Int {
        var kept = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "programme") {
                val ch = parser.getAttributeValue(null, "channel").orEmpty()
                val start = parser.getAttributeValue(null, "start")?.let(::parseTime)
                val stop = parser.getAttributeValue(null, "stop")?.let(::parseTime)
                var title = ""
                var desc = ""
                var depth = 1
                while (depth > 0) {
                    event = parser.next()
                    if (event == XmlPullParser.START_TAG) {
                        depth++
                        when (parser.name) {
                            "title" -> if (title.isEmpty()) { title = parser.nextText().trim(); depth-- }
                            "desc" -> if (desc.isEmpty()) { desc = parser.nextText().trim(); depth-- }
                        }
                    } else if (event == XmlPullParser.END_TAG) {
                        depth--
                    } else if (event == XmlPullParser.END_DOCUMENT) {
                        break
                    }
                }
                if (ch in wanted && start != null && stop != null && stop > fromMs && start < toMs) {
                    onProgramme(Programme(ch, start, stop, title, desc))
                    kept++
                }
            }
            event = parser.next()
        }
        return kept
    }

    fun nowUtc(): Long = OffsetDateTime.now(ZoneOffset.UTC).toInstant().toEpochMilli()
}
