package com.example.unilink.models

import java.net.URI
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil

/**
 * Unified hackathon/event model shared with the newtonslobby.com website.
 * Live records come from Firestore `campusEvents` (`published == true`);
 * curated fallback records come from `assets/hackathons_fallback.json`.
 */
data class CampusEvent(
    val id: String = "",
    val title: String = "",
    val headline: String = "",
    val organizer: String = "",
    val description: String = "",
    val url: String = "",
    val region: String = "global",
    val category: String = "ai",
    val mode: String = "Online / Hybrid",
    val deadline: String = "",
    val prizePool: String = "",
    val techStack: List<String> = emptyList(),
    val tracks: List<String> = emptyList(),
    val regStatus: String = "open",
    val featured: Boolean = false,
    val isLive: Boolean = false
)

object CampusEventLogic {
    private const val DAY_MS = 86_400_000L
    private val DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

    /** Allows only HTTPS URLs with a non-blank host and no embedded credentials. */
    fun safeEventUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            val uri = URI(raw.trim())
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            if (scheme != "https" || uri.host.isNullOrBlank() || uri.rawUserInfo != null) null
            else uri.toASCIIString()
        } catch (_: Exception) {
            null
        }
    }

    /** Parses `YYYY-MM-DD` as UTC end-of-day (23:59:59.999) without requiring API 26 java.time. */
    fun parseDeadlineEndMillis(deadline: String?): Long? {
        val match = deadline?.trim()?.let { DATE_REGEX.matchEntire(it) } ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(year, month - 1, day, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return runCatching { cal.timeInMillis }.getOrNull()
    }

    fun daysUntilDeadline(deadline: String?, nowMs: Long): Int? {
        val endMs = parseDeadlineEndMillis(deadline) ?: return null
        if (endMs < nowMs) return 0
        return ceil((endMs - nowMs).toDouble() / DAY_MS.toDouble()).toInt().coerceAtLeast(1)
    }

    fun isUpcoming(event: CampusEvent, nowMs: Long): Boolean {
        if (event.regStatus.equals("closed", ignoreCase = true)) return false
        val endMs = parseDeadlineEndMillis(event.deadline) ?: return true
        return endMs >= nowMs
    }

    fun normalizeRegion(raw: String?): String = when (raw?.trim()?.lowercase(Locale.ROOT)) {
        "india", "in" -> "india"
        else -> "global"
    }

    fun normalizeCategory(raw: String?): String = when (raw?.trim()?.lowercase(Locale.ROOT)) {
        "algo", "ai", "gov", "cyber", "web3", "space" -> raw.trim().lowercase(Locale.ROOT)
        else -> "ai"
    }

    fun normalizeModeKey(raw: String?): String {
        val v = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return if ("in-person" in v || "in person" in v || "offline" in v || "hybrid" == v) {
            if ("online" in v) "online" else "in-person"
        } else {
            "online"
        }
    }

    /**
     * Merges live Firestore events ahead of curated fallback entries, deduplicating
     * case-insensitively by title, keeping only upcoming/open items, and sorting
     * soonest deadline first.
     */
    fun combine(
        live: List<CampusEvent>,
        fallback: List<CampusEvent>,
        nowMs: Long
    ): List<CampusEvent> {
        val validLive = live.mapNotNull { ev ->
            val cleanTitle = ev.title.trim()
            val safeUrl = safeEventUrl(ev.url) ?: return@mapNotNull null
            if (cleanTitle.isEmpty()) return@mapNotNull null
            ev.copy(
                title = cleanTitle,
                url = safeUrl,
                region = normalizeRegion(ev.region),
                category = normalizeCategory(ev.category),
                isLive = true
            )
        }
        val seenTitles = validLive.map { it.title.lowercase(Locale.ROOT) }.toHashSet()
        val dedupedFallback = fallback.mapNotNull { ev ->
            val cleanTitle = ev.title.trim()
            if (cleanTitle.isEmpty()) return@mapNotNull null
            val key = cleanTitle.lowercase(Locale.ROOT)
            if (key in seenTitles) return@mapNotNull null
            seenTitles.add(key)
            val safeUrl = safeEventUrl(ev.url).orEmpty()
            ev.copy(
                title = cleanTitle,
                url = safeUrl,
                region = normalizeRegion(ev.region),
                category = normalizeCategory(ev.category),
                isLive = false
            )
        }
        return (validLive + dedupedFallback)
            .filter { isUpcoming(it, nowMs) }
            .sortedWith(compareBy<CampusEvent> {
                it.deadline.trim().ifEmpty { "9999-12-31" }
            }.thenBy { it.title.lowercase(Locale.ROOT) })
    }

    fun filter(
        events: List<CampusEvent>,
        query: String,
        region: String = "all",
        category: String = "all",
        mode: String = "all"
    ): List<CampusEvent> {
        val q = query.trim().lowercase(Locale.ROOT)
        val regionKey = region.trim().lowercase(Locale.ROOT)
        val categoryKey = category.trim().lowercase(Locale.ROOT)
        val modeKey = mode.trim().lowercase(Locale.ROOT)

        return events.filter { ev ->
            val matchesRegion = regionKey == "all" || normalizeRegion(ev.region) == regionKey
            val matchesCategory = categoryKey == "all" || normalizeCategory(ev.category) == categoryKey
            val matchesMode = modeKey == "all" || when (modeKey) {
                "online" -> ev.mode.contains("online", ignoreCase = true) || ev.mode.contains("hybrid", ignoreCase = true)
                "in-person" -> ev.mode.contains("in-person", ignoreCase = true) || ev.mode.contains("in person", ignoreCase = true) || ev.mode.contains("offline", ignoreCase = true)
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                ev.title.lowercase(Locale.ROOT).contains(q) ||
                ev.headline.lowercase(Locale.ROOT).contains(q) ||
                ev.organizer.lowercase(Locale.ROOT).contains(q) ||
                ev.description.lowercase(Locale.ROOT).contains(q) ||
                ev.prizePool.lowercase(Locale.ROOT).contains(q) ||
                ev.techStack.any { it.lowercase(Locale.ROOT).contains(q) } ||
                ev.tracks.any { it.lowercase(Locale.ROOT).contains(q) }

            matchesRegion && matchesCategory && matchesMode && matchesQuery
        }
    }

    fun pickSpotlight(events: List<CampusEvent>): CampusEvent? =
        events.firstOrNull { it.featured } ?: events.firstOrNull()
}
