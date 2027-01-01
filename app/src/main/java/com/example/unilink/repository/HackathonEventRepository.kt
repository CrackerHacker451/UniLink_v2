package com.example.unilink.repository

import android.content.Context
import com.example.unilink.models.HackathonEvent
import com.example.unilink.models.HackathonEventLogic
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import org.json.JSONArray

data class HackathonEventFeed(
    val events: List<HackathonEvent>,
    val liveCount: Int,
    val syncError: Boolean = false
)

/**
 * Mirrors newtonslobby.com's `watchEvents` + `getCombinedHackathons`:
 * live published `campusEvents` (bounded to 150 per firestore.rules) merged
 * ahead of the bundled `assets/hackathons_fallback.json` catalog.
 */
class HackathonEventRepository(private val context: Context) {

    private val db = FirebaseFirestore.getInstance()

    fun observeEvents(onUpdate: (HackathonEventFeed) -> Unit): ListenerRegistration {
        val fallback = loadFallback(context)
        val initialNow = System.currentTimeMillis()
        onUpdate(
            HackathonEventFeed(
                events = HackathonEventLogic.combine(emptyList(), fallback, initialNow),
                liveCount = 0,
                syncError = false
            )
        )

        return db.collection("campusEvents")
            .whereEqualTo("published", true)
            .limit(150)
            .addSnapshotListener { snapshot, error ->
                val nowMs = System.currentTimeMillis()
                if (error != null || snapshot == null) {
                    onUpdate(
                        HackathonEventFeed(
                            events = HackathonEventLogic.combine(emptyList(), fallback, nowMs),
                            liveCount = 0,
                            syncError = true
                        )
                    )
                    return@addSnapshotListener
                }
                val live = snapshot.documents.mapNotNull(::fromDocument)
                val combined = HackathonEventLogic.combine(live, fallback, nowMs)
                onUpdate(
                    HackathonEventFeed(
                        events = combined,
                        liveCount = combined.count { it.isLive },
                        syncError = false
                    )
                )
            }
    }

    private fun fromDocument(doc: DocumentSnapshot): HackathonEvent? {
        val title = doc.getString("title")?.trim().orEmpty()
        val rawUrl = doc.getString("url")?.trim().orEmpty()
        val safeUrl = HackathonEventLogic.safeEventUrl(rawUrl) ?: return null
        if (title.isEmpty()) return null
        return HackathonEvent(
            id = doc.id,
            title = title,
            headline = doc.getString("headline")?.trim().orEmpty()
                .ifEmpty { doc.getString("organizer")?.trim().orEmpty() }
                .ifEmpty { "Published Campus Event" },
            organizer = doc.getString("organizer")?.trim().orEmpty().ifEmpty { "Campus Organizer" },
            description = doc.getString("description")?.trim().orEmpty(),
            url = safeUrl,
            region = HackathonEventLogic.normalizeRegion(doc.getString("region")),
            category = HackathonEventLogic.normalizeCategory(doc.getString("category")),
            mode = doc.getString("format")?.trim()?.takeIf { it.isNotEmpty() }
                ?: doc.getString("mode")?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Online / Hybrid",
            deadline = doc.getString("deadline")?.trim().orEmpty(),
            prizePool = doc.getString("prizePool")?.trim().orEmpty().ifEmpty { "Featured Event" },
            techStack = (doc.get("techStack") as? List<*>)?.mapNotNull { it as? String }?.take(12).orEmpty(),
            tracks = (doc.get("tracks") as? List<*>)?.mapNotNull { it as? String }?.take(8).orEmpty(),
            regStatus = doc.getString("regStatus")?.trim().orEmpty().ifEmpty { "open" },
            featured = doc.getBoolean("featured") == true,
            isLive = true
        )
    }

    companion object {
        @Volatile
        private var cachedFallback: List<HackathonEvent>? = null

        private fun loadFallback(context: Context): List<HackathonEvent> {
            cachedFallback?.let { return it }
            return synchronized(this) {
                cachedFallback?.let { return@synchronized it }
                val parsed = runCatching {
                    val json = context.applicationContext.assets
                        .open("hackathons_fallback.json")
                        .bufferedReader()
                        .use { it.readText() }
                    val array = JSONArray(json)
                    buildList {
                        for (i in 0 until array.length()) {
                            val obj = array.optJSONObject(i) ?: continue
                            val title = obj.optString("title").trim()
                            if (title.isEmpty()) continue
                            val stack = buildList {
                                val arr = obj.optJSONArray("techStack")
                                if (arr != null) for (j in 0 until arr.length()) add(arr.optString(j))
                            }
                            val tracks = buildList {
                                val arr = obj.optJSONArray("tracks")
                                if (arr != null) for (j in 0 until arr.length()) add(arr.optString(j))
                            }
                            add(
                                HackathonEvent(
                                    id = obj.optString("id"),
                                    title = title,
                                    headline = obj.optString("headline"),
                                    organizer = obj.optString("organizer"),
                                    description = obj.optString("summary"),
                                    url = obj.optString("portalUrl"),
                                    region = obj.optString("region", "global"),
                                    category = obj.optString("category", "ai"),
                                    mode = obj.optString("mode", "Online / Hybrid"),
                                    deadline = obj.optString("deadline"),
                                    prizePool = obj.optString("prizePool"),
                                    techStack = stack,
                                    tracks = tracks,
                                    regStatus = obj.optString("regStatus", "open"),
                                    featured = obj.optBoolean("featured", false),
                                    isLive = false
                                )
                            )
                        }
                    }
                }.getOrDefault(emptyList())
                cachedFallback = parsed
                parsed
            }
        }
    }
}
