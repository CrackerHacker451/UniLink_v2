package com.example.unilink.utils

import android.content.Intent
import android.net.Uri

/** Navigation only. Never accept credentials or grant access from a URL. */
object CampusLink {
    private const val EXTRA = "campus_destination"
    private val teamId = Regex("[A-Za-z0-9_-]{1,128}")

    fun parse(raw: String?): String? {
        if (raw == null || raw.length > 240) return null
        if (raw in setOf("teams", "clubs", "messages", "notifications", "hackathons")) return raw
        return raw.takeIf {
            (it.startsWith("team/") || it.startsWith("chat/") || it.startsWith("live/")) &&
                teamId.matches(it.substringAfter('/'))
        }
    }

    fun destination(intent: Intent): String? {
        val uri = intent.data
        if (uri != null && uri.scheme == "newtonslobby" && uri.host == "campus") {
            if (uri.encodedQuery != null || uri.encodedFragment != null || uri.port != -1 || uri.userInfo != null) return null
            return parse(uri.pathSegments.joinToString("/"))
        }
        return parse(intent.getStringExtra(EXTRA))
            ?: if (intent.getBooleanExtra("openNotifications", false)) "notifications" else null
    }

    fun forward(from: Intent, to: Intent): Intent {
        destination(from)?.let { to.putExtra(EXTRA, it) }
        return to
    }

    fun consume(intent: Intent): String? {
        val route = destination(intent)
        intent.removeExtra(EXTRA)
        intent.removeExtra("openNotifications")
        if (intent.data?.host == "campus") intent.data = null
        return route
    }

    const val WEB_BASE_URL = "https://newtonslobby.com/"

    fun homeWebUrl(): String = WEB_BASE_URL

    fun teamsWebUrl(): String = "${WEB_BASE_URL}#teams"

    fun hackathonsWebUrl(): String = "${WEB_BASE_URL}#hackathons"

    fun chatWebUrl(): String = "${WEB_BASE_URL}#chat"

    fun teamWebUrl(id: String): String {
        require(teamId.matches(id))
        return Uri.parse(WEB_BASE_URL).buildUpon()
            .appendQueryParameter("team", id).fragment("teams").build().toString()
    }

    fun webUrlForRoute(raw: String?): String? {
        val route = parse(raw) ?: return null
        return when {
            route == "teams" -> teamsWebUrl()
            route == "hackathons" -> hackathonsWebUrl()
            route == "messages" -> chatWebUrl()
            route == "clubs" -> homeWebUrl()
            route.startsWith("team/") -> teamWebUrl(route.removePrefix("team/"))
            else -> null
        }
    }
}
