package com.example.unilink.utils

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import java.util.UUID

/** No automatic Firebase Analytics, free text, item IDs or cached event queue. */
object ProductAnalytics {
    enum class Event(val code: String) {
        APP_OPEN("app_open"), HOME_TAB("home_tab"), SEARCH_TAB("search_tab"),
        PROJECTS_TAB("projects_tab"), MESSAGES_TAB("messages_tab"), PROFILE_OPEN("profile_open"),
        CREATE_POST_OPEN("create_post_open"), AI_OPEN("ai_open"), PROJECT_DETAIL_OPEN("project_detail_open"),
        CREATE_TEAM_OPEN("create_team_open"), HACKATHONS_OPEN("hackathons_open"), HACKATHON_FILTER("hackathon_filter"),
        HACKATHON_FIND_TEAM("hackathon_find_team"), HACKATHON_START_TEAM("hackathon_start_team"),
        HACKATHON_LINK_OPEN("hackathon_link_open"), TEAM_PUBLISH_SUCCESS("team_publish_success"),
        PROJECT_FILTER("project_filter"), SQUADS_OPEN("squads_open"),
        CLUBS_OPEN("clubs_open"), LEADERBOARD_OPEN("leaderboard_open"), LIVE_STAGE_OPEN("live_stage_open"),
        ARENA_OPEN("arena_open"), DOUBTS_OPEN("doubts_open"), FOCUS_OPEN("focus_open"),
        VAULT_OPEN("vault_open"), BARTER_OPEN("barter_open"), SPEEDLINK_OPEN("speedlink_open")
    }
    data class Preference(val available: Boolean, val optedIn: Boolean, val preferenceOn: Boolean, val locallyPaused: Boolean)
    private var activeUid: String? = null
    private var generation = 0L
    private fun currentUid() = FirebaseAuth.getInstance().currentUser?.uid
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("optional_product_measurement", Context.MODE_PRIVATE)
    private fun paused(context: Context, uid: String) = prefs(context).getBoolean("paused_" + uid, false)

    fun refresh(context: Context, done: (Preference?) -> Unit = {}) = preference(context, null, done)
    // Opening the app never contacts the analytics endpoint for a fresh/non-consenting installation.
    fun refreshOnOpen(context: Context, done: (Preference?) -> Unit) {
        val uid = currentUid() ?: run { activeUid = null; done(null); return }
        if (!prefs(context).getBoolean("enabled_" + uid, false) || paused(context, uid)) {
            activeUid = null; done(null); return
        }
        refresh(context, done)
    }
    fun setPreference(context: Context, optedIn: Boolean, done: (Preference?) -> Unit) = preference(context, optedIn, done)

    private fun preference(context: Context, optedIn: Boolean?, done: (Preference?) -> Unit) {
        val app = context.applicationContext
        val uid = currentUid() ?: run { activeUid = null; done(null); return }
        val nonce = ++generation
        activeUid = null
        // Stop immediately on this device, even if the server-side withdrawal needs a retry.
        if (optedIn == false) prefs(app).edit().putBoolean("paused_" + uid, true).putBoolean("enabled_" + uid, false).apply()
        val payload = if (optedIn == null) emptyMap<String, Boolean>() else mapOf("optedIn" to optedIn)
        FirebaseFunctions.getInstance().getHttpsCallable("productAnalyticsPreference").call(payload)
            .addOnCompleteListener { task ->
                if (nonce != generation || currentUid() != uid) { done(null); return@addOnCompleteListener }
                val data = if (task.isSuccessful) task.result?.data as? Map<*, *> else null
                if (data == null) { done(null); return@addOnCompleteListener }
                val on = data["optedIn"] == true
                if (optedIn == true && on) prefs(app).edit().remove("paused_" + uid).apply()
                val blocked = paused(app, uid)
                prefs(app).edit().putBoolean("enabled_" + uid, on && !blocked).apply()
                if (on && !blocked) activeUid = uid
                done(Preference(data["available"] == true, on && !blocked, data["preferenceOn"] == true, blocked))
            }
    }

    fun record(event: Event) {
        val uid = currentUid() ?: return
        if (activeUid != uid) return
        FirebaseFunctions.getInstance().getHttpsCallable("recordProductEvent")
            .call(mapOf("event" to event.code, "id" to UUID.randomUUID().toString()))
            .addOnSuccessListener { result ->
                if (activeUid == uid && (result.data as? Map<*, *>)?.get("enabled") == false) activeUid = null
            }
        // Fail closed without retrying offline or affecting the requested feature.
    }
}
