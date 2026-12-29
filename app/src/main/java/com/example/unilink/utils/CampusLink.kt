package com.example.unilink.utils

import android.content.Intent
import android.net.Uri

/** Navigation only. Never accept credentials or grant access from a URL. */
object CampusLink {
    private const val EXTRA = "campus_destination"
    private val teamId = Regex("[A-Za-z0-9_-]{1,128}")

    fun parse(raw: String?): String? {
        if (raw == null || raw.length > 240) return null
        if (raw in setOf("teams", "clubs", "messages", "notifications")) return raw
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

    fun teamWebUrl(id: String): String {
        require(teamId.matches(id))
        return Uri.parse("https://newtonslobby.com/").buildUpon()
            .appendQueryParameter("team", id).fragment("teams").build().toString()
    }
}
