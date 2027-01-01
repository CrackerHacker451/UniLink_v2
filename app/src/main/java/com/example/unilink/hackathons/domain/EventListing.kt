package com.example.unilink.hackathons.domain

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal enum class EventSource(val label: String) {
    CAMPUS("Campus"), INDIA("Devfolio"), CLUB("Hack Club Hackathons")
}

internal data class EventListing(
    val title: String,
    val place: String,
    val start: Long,
    val end: Long,
    val source: EventSource,
    val website: String? = null,
    val closes: Long? = null,
    val online: Boolean = false,
    val india: Boolean = false,
    val added: Long? = null,
    val organizer: String? = null,
    val teamSize: String? = null,
    val summary: String? = null,
    val guide: String? = null,
    val checked: String? = null
) {
    val key get() = title.trim().lowercase(Locale.ROOT) + "|" + start

    fun valid(): Boolean = title.isNotBlank() && title.length <= 140 && place.length <= 180 &&
        (title + place).none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' } &&
        start > 0 && end > start && (closes == null || closes in 1..end) &&
        (if (website == null) source == EventSource.CAMPUS else safeEventLink(website, source))
}

internal fun safeEventLink(value: String, source: EventSource): Boolean {
    if (value.length !in 12..1024 || !value.startsWith("https://") || '\\' in value) return false
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    val host = uri.host?.lowercase(Locale.ROOT) ?: return false
    return uri.rawAuthority == uri.host && host.matches(Regex("[a-z0-9.-]+[.][a-z]{2,}")) &&
        !host.endsWith(".local") && !host.endsWith(".localhost") &&
        (source != EventSource.INDIA || host.endsWith(".devfolio.co"))
}

internal enum class EventFilter(val label: String) {
    ALL("All"), UPCOMING("Upcoming"), LIVE("Live now"), DEADLINES("Apply soon"),
    INDIA("India"), ONLINE("Online"), CAMPUS("Campus"), LATEST("Latest added")
}

internal fun listings(events: List<EventListing>, now: Long, filter: EventFilter, query: String): List<EventListing> {
    val needle = query.trim()
    val active = events.filter { it.end > now && it.valid() }.distinctBy { it.key }.filter {
        when (filter) {
            EventFilter.ALL -> true
            EventFilter.UPCOMING -> it.start > now
            EventFilter.LIVE -> it.start <= now
            EventFilter.DEADLINES -> it.closes != null && it.closes > now
            EventFilter.INDIA -> it.india
            EventFilter.ONLINE -> it.online
            EventFilter.CAMPUS -> it.source == EventSource.CAMPUS
            EventFilter.LATEST -> it.added != null && it.added <= now
        } && listOfNotNull(it.title, it.place, it.source.label, it.organizer, it.summary).any { field -> field.contains(needle, ignoreCase = true) }
    }
    return when (filter) {
        EventFilter.LATEST -> active.sortedByDescending { it.added }
        EventFilter.DEADLINES -> active.sortedBy { it.closes }
        else -> active.sortedWith(compareBy<EventListing> { it.start > now }
            .thenBy { if (it.start <= now) it.end else it.start }.thenBy { it.title })
    }
}

private fun JsonObject.string(key: String) = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
    ?.asString?.trim()?.takeIf { it.isNotBlank() }
private fun JsonObject.detail(key: String) = string(key)?.takeIf { value ->
    value.length <= 480 && value.none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
}
private fun JsonObject.flag(key: String) = get(key)?.let { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean && it.asBoolean } == true

// API 24 supports SimpleDateFormat. Use separate, strict UTC parsers per feed.
internal fun parseListings(json: String, source: EventSource, added: Long? = null): List<EventListing> {
    val dates = listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").map {
        SimpleDateFormat(it, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }
    }
    fun instant(value: String): Long {
        val format = dates[if (value.length == 24) 1 else 0]
        val date = requireNotNull(format.parse(value))
        require(format.format(date) == value)
        return date.time
    }
    val array = JsonParser.parseString(json).asJsonArray
    require(array.size() <= 1000)
    val result = array.mapNotNull { row ->
        runCatching {
            val data = row.asJsonObject
            val india = source == EventSource.INDIA || data.string("countryCode") == "IN"
            val virtual = data.flag("virtual")
            val hybrid = data.flag("hybrid")
            val place = listOfNotNull(data.string("city"), data.string("state"),
                if (india) "India" else data.string("country")).distinct().joinToString(", ")
            EventListing(
                title = requireNotNull(data.string("name")),
                place = when {
                    hybrid -> "Hybrid · $place"
                    virtual -> "Online"
                    else -> place.ifBlank { "Check venue" }
                },
                start = instant(requireNotNull(data.string("start"))),
                end = instant(requireNotNull(data.string("end"))),
                source = source,
                website = requireNotNull(data.string("website")),
                closes = data.string("closes")?.let(::instant),
                online = virtual || hybrid,
                india = india,
                added = data.string("createdAt")?.let(::instant) ?: added,
                organizer = data.detail("organizer"),
                teamSize = data.detail("teamSize"),
                summary = data.detail("summary") ?: data.detail("description"),
                guide = data.detail("guide"),
                checked = data.detail("checked")
            ).takeIf { it.valid() }
        }.getOrNull()
    }
    require(array.size() == 0 || result.isNotEmpty())
    return result
}
