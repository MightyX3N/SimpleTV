package io.github.mightyx3n.simpletv.core

import kotlinx.serialization.Serializable

/** One channel from an M3U / M3U8 playlist. */
@Serializable
data class Channel(
    val name: String,
    val url: String,
    val tvgId: String = "",
    val logo: String = "",
    val number: Int? = null,
    val country: String = "",
    val group: String = "",
    val userAgent: String = "",
    val referrer: String = "",
    /** Free-TV marks channels that only play inside their own country. */
    val geoBlocked: Boolean = false,
)

data class Playlist(val channels: List<Channel>, val guideUrls: List<String>)

object M3u {
    // Free-TV puts these markers at the end of names: Ⓢ non-HD, Ⓖ geo-blocked, Ⓨ YouTube live.
    private val markers = Regex("[\\u24C8\\u24BC\\u24CE]")
    private val attr = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    fun parse(text: String): Playlist {
        val channels = ArrayList<Channel>()
        val guides = ArrayList<String>()
        var pending: Map<String, String>? = null
        var pendingName = ""
        var ua = ""
        var ref = ""
        text.lineSequence().forEach { raw ->
            val line = raw.trim().trimStart('﻿')
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U") -> {
                    val a = attrs(line)
                    (a["x-tvg-url"] ?: a["url-tvg"])?.let { v ->
                        v.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach(guides::add)
                    }
                }
                line.startsWith("#EXTINF") -> {
                    val comma = lastNameComma(line)
                    pending = attrs(line.substring(0, comma))
                    pendingName = if (comma < line.length) line.substring(comma + 1).trim() else ""
                    ua = ""; ref = ""
                }
                line.startsWith("#EXTVLCOPT:") -> {
                    val opt = line.removePrefix("#EXTVLCOPT:")
                    when {
                        opt.startsWith("http-user-agent=") -> ua = opt.substringAfter('=')
                        opt.startsWith("http-referrer=") -> ref = opt.substringAfter('=')
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    val a = pending ?: emptyMap()
                    val rawName = pendingName.ifEmpty { a["tvg-name"].orEmpty() }.ifEmpty { line }
                    channels += Channel(
                        name = rawName.replace(markers, "").trim(),
                        url = line,
                        tvgId = a["tvg-id"].orEmpty(),
                        logo = a["tvg-logo"].orEmpty(),
                        number = a["tvg-chno"]?.toIntOrNull(),
                        country = a["tvg-country"].orEmpty(),
                        group = a["group-title"].orEmpty(),
                        userAgent = ua,
                        referrer = ref,
                        geoBlocked = rawName.contains('Ⓖ'),
                    )
                    pending = null; pendingName = ""
                }
            }
        }
        return Playlist(channels, guides)
    }

    private fun attrs(s: String): Map<String, String> =
        attr.findAll(s).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    /** The display name follows the first comma that is not inside a quoted attribute (names may contain commas). */
    private fun lastNameComma(line: String): Int {
        var inQuote = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuote = !inQuote
            else if (c == ',' && !inQuote) return i
        }
        return line.length
    }
}
