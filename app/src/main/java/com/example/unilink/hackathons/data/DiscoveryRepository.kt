package com.example.unilink.hackathons.data

import android.content.Context
import com.example.unilink.hackathons.domain.EventListing
import com.example.unilink.hackathons.domain.EventSource
import com.example.unilink.hackathons.domain.parseListings
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Date
import java.util.concurrent.TimeUnit

internal class DiscoveryRepository(context: Context) {
    private val app = context.applicationContext

    private companion object {
        const val MAX_BYTES = 1024L * 1024
        const val INDIA = "https://raw.githubusercontent.com/CrackerHacker451/UniLink_v2/hackathon-feed/app/src/main/assets/hackathons.json"
        const val CLUB = "https://hackathons.hackclub.com/api/events/upcoming/"
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(10, TimeUnit.SECONDS).build()
    }

    // Only public, credential-free event metadata is cached. Never send search terms or student details.
    private fun file(source: EventSource) = File(app.cacheDir, "events-${source.name}.json")

    suspend fun cached(source: EventSource): List<EventListing> = withContext(Dispatchers.IO) {
        val file = file(source)
        val cached = runCatching {
            require(file.length() in 1..MAX_BYTES)
            parseListings(file.readText(), source)
        }.getOrNull()
        cached ?: if (source == EventSource.INDIA) {
            app.assets.open("hackathons.json").bufferedReader().use { parseListings(it.readText(), source) }
        } else emptyList()
    }

    suspend fun refresh(source: EventSource): List<EventListing> = withContext(Dispatchers.IO) {
        val endpoint = when (source) {
            EventSource.INDIA -> INDIA
            EventSource.CLUB -> CLUB
            EventSource.CAMPUS -> error("Campus events use Firestore")
        }
        val request = Request.Builder().url(endpoint).header("Accept", "application/json").build()
        val json = http.newCall(request).execute().use { response ->
            require(response.isSuccessful)
            val body = requireNotNull(response.body)
            require(body.contentLength() <= MAX_BYTES)
            val stream = body.source()
            require(!stream.request(MAX_BYTES + 1))
            stream.readUtf8()
        }
        val parsed = parseListings(json, source)
        runCatching {
            val temp = File.createTempFile("public-events", ".tmp", app.cacheDir)
            try {
                temp.writeText(json)
                temp.renameTo(file(source))
            } finally {
                temp.delete()
            }
        }
        parsed
    }

    fun observeCampus(result: (List<EventListing>, Boolean) -> Unit): ListenerRegistration =
        FirebaseFirestore.getInstance().collection("campusEvents")
            .whereEqualTo("published", true).whereEqualTo("category", "Hackathon")
            .whereGreaterThan("endsAt", Date()).orderBy("endsAt").limit(150)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (snapshot == null || error != null) {
                    result(emptyList(), true)
                    return@addSnapshotListener
                }
                val events = snapshot.documents.mapNotNull { doc ->
                    runCatching {
                        val status = doc.getString("status")?.lowercase()
                        if (status != null && status !in setOf("live", "upcoming", "published")) return@runCatching null
                        val place = doc.getString("location") ?: "Campus"
                        EventListing(
                            title = requireNotNull(doc.getString("title")).trim(),
                            place = place,
                            start = requireNotNull(doc.getDate("startsAt")).time,
                            end = requireNotNull(doc.getDate("endsAt")).time,
                            source = EventSource.CAMPUS,
                            website = doc.getString("registrationUrl")?.takeIf { it.isNotBlank() },
                            closes = doc.getDate("registrationClosesAt")?.time,
                            online = doc.getBoolean("online") == true || place.equals("online", true),
                            india = doc.getString("countryCode") == "IN",
                            added = doc.getDate("createdAt")?.time,
                            organizer = doc.getString("organizer")?.take(140),
                            summary = doc.getString("description")?.take(480)
                        ).takeIf { it.valid() }
                    }.getOrNull()
                }
                result(events, snapshot.metadata.isFromCache)
            }
}
