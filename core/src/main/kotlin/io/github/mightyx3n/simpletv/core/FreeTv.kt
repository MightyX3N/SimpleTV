package io.github.mightyx3n.simpletv.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The Free-TV/IPTV list on GitHub (https://github.com/Free-TV/IPTV).
 * The repo has no licence file, so SimpleTV never copies the lists: it only loads them from
 * their GitHub links at runtime, the way the project's README tells players to.
 */
object FreeTv {
    const val REPO_PAGE = "https://github.com/Free-TV/IPTV"
    const val CONTENTS_API = "https://api.github.com/repos/Free-TV/IPTV/contents/playlists"
    /** The list's README links every country (lists/<slug>.md); a raw file has no API rate limit. */
    const val README = "https://raw.githubusercontent.com/Free-TV/IPTV/master/README.md"
    private const val RAW = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/"

    data class Country(val slug: String, val name: String) {
        val playlistUrl get() = "${RAW}playlist_$slug.m3u8"
    }

    /** Parses the GitHub contents API answer for the playlists folder. */
    fun parseCountries(json: String): List<Country> =
        Json.parseToJsonElement(json).jsonArray
            .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }
            .mapNotNull { Regex("^playlist_(.+)\\.m3u8$").find(it)?.groupValues?.get(1) }
            .distinct()
            .map { Country(it, displayName(it)) }
            .sortedBy { it.name }

    /** Countries from the README's "lists/<slug>.md" links. Each has playlists/playlist_<slug>.m3u8. */
    fun parseReadme(md: String): List<Country> =
        Regex("\\(lists/([a-z0-9_]+)\\.md\\)").findAll(md).map { it.groupValues[1] }
            .distinct().map { Country(it, displayName(it)) }.sortedBy { it.name }.toList()

    /** README first; the GitHub API listing only as a fallback. */
    fun loadCountries(get: (String) -> String): List<Country> =
        runCatching { parseReadme(get(README)) }.getOrDefault(emptyList()).ifEmpty {
            runCatching { parseCountries(get(CONTENTS_API)) }.getOrDefault(emptyList())
        }

    fun displayName(slug: String) = when (slug) {
        "usa" -> "USA"
        "uk" -> "UK"
        "uae" -> "UAE"
        else -> slug.split('_').joinToString(" ") { w -> if (w == "and") w else w.replaceFirstChar(Char::uppercaseChar) }
    }

    fun countryFor(slug: String) = Country(slug, displayName(slug))

    /** Matches an English country name (as Android's Locale gives it) to a Free-TV slug. */
    fun slugForCountryName(englishName: String): String {
        val slug = englishName.lowercase().replace("&", "and").replace(Regex("[^a-z]+"), "_").trim('_')
        return aliases[slug] ?: slug
    }

    /** Free-TV's file names for countries whose English name differs (checked against the repo's playlists folder). */
    private val aliases = mapOf(
        "united_states" to "usa", "united_kingdom" to "uk", "south_korea" to "korea", "czechia" to "czech_republic",
        "hong_kong_sar_china" to "hong_kong", "macao_sar_china" to "macau", "macao" to "macau",
        "bosnia_and_herzegovina" to "bosnia_and_herzegovina", "north_macedonia" to "north_macedonia",
    )

    /**
     * Each Free-TV country playlist points at ~100 guide files for every country.
     * Only the files for the playlist's own country are loaded, e.g. epg_ripper_DK1.xml.gz for Denmark.
     */
    fun guidesForPlaylist(playlist: Playlist): List<String> {
        val codes = playlist.channels.map { it.country.uppercase() }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        if (codes.isEmpty()) return emptyList()
        val main = codes.first()
        val picked = playlist.guideUrls.filter { url ->
            val file = url.substringAfterLast('/')
            Regex("^epg_ripper_${Regex.escape(main)}\\d+\\.xml(\\.gz)?$").matches(file)
        }
        return picked
    }
}
