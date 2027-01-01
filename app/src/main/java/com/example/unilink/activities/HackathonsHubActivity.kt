package com.example.unilink.activities

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.unilink.hackathons.data.DiscoveryRepository
import com.example.unilink.hackathons.domain.*
import com.example.unilink.ui.*
import com.example.unilink.utils.ThemeUtils
import com.example.unilink.utils.ProductAnalytics
import com.example.unilink.utils.ProductAnalytics.Event
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class HackathonsHubActivity : AppCompatActivity() {
    private val repository by lazy { DiscoveryRepository(this) }
    private val rows = mutableStateMapOf<EventSource, List<EventListing>>()
    private val stale = mutableStateMapOf<EventSource, Boolean>()
    private var now by mutableLongStateOf(System.currentTimeMillis())
    private var refreshing by mutableStateOf(false)
    private var fetch: Job? = null
    private var campus: com.google.firebase.firestore.ListenerRegistration? = null
    private var lastFetch = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        val scheme = unilinkComposeColorScheme(ThemeUtils.getSelectedTheme(this))
        setContent {
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize(), color = scheme.background) {
                    EventBoard(
                        events = EventSource.values().flatMap { rows[it].orEmpty() },
                        now = now, refreshing = refreshing,
                        unavailable = stale.filterValues { it }.keys.joinToString { it.label },
                        onBack = { finish() }, refresh = { reload() }, open = ::open,
                        teams = { event, create ->
                            ProductAnalytics.record(if (create) Event.HACKATHON_START_TEAM else Event.HACKATHON_FIND_TEAM)
                            if (create) ProductAnalytics.record(Event.CREATE_TEAM_OPEN)
                            val screen = if (create) CreateTeamActivity::class.java else TeamSquadsHubActivity::class.java
                            startActivity(Intent(this, screen).putExtra("hackathonName", event.title))
                        }
                    )
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    while (true) {
                        now = System.currentTimeMillis()
                        if (lastFetch == 0L || now - lastFetch !in 0L until 1_800_000L) reload()
                        else if (campus == null) subscribe()
                        delay(30_000L)
                    }
                } finally {
                    campus?.remove()
                    campus = null
                }
            }
        }
    }

    private fun subscribe() {
        campus?.remove()
        campus = repository.observeCampus { list, offline ->
            rows[EventSource.CAMPUS] = list
            stale[EventSource.CAMPUS] = offline
        }
    }

    private fun reload() {
        if (fetch?.isActive == true) return
        lastFetch = System.currentTimeMillis()
        now = lastFetch
        subscribe()
        refreshing = true
        fetch = lifecycleScope.launch {
            try {
                kotlinx.coroutines.coroutineScope {
                    for (source in listOf(EventSource.INDIA, EventSource.CLUB)) launch {
                        try {
                            if (source !in rows) rows[source] = repository.cached(source)
                            rows[source] = repository.refresh(source)
                            stale[source] = false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            stale[source] = true
                        }
                    }
                }
            } finally {
                refreshing = false
            }
        }
    }

    private fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
            ProductAnalytics.record(Event.HACKATHON_LINK_OPEN)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun EventBoard(
    events: List<EventListing>, now: Long, refreshing: Boolean, unavailable: String,
    onBack: () -> Unit, refresh: () -> Unit, open: (String) -> Unit,
    teams: (EventListing, Boolean) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(EventFilter.ALL) }
    var leaving by remember { mutableStateOf<String?>(null) }
    val visible = remember(events, filter, query, now) { listings(events, now, filter, query) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.safeDrawingPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Hackathons", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
            IconButton(onClick = refresh, enabled = !refreshing) { Icon(Icons.Default.Refresh, "Refresh events") }
        }
        if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DiscoverySearch(query, "Search events, topics or cities") { query = it }
                FilterStrip(EventFilter.values().toList(), filter, { it.label }) { if (filter != it) ProductAnalytics.record(Event.HACKATHON_FILTER); filter = it }
                Text("${visible.size} events   ·   Times in IST", color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge)
                if (unavailable.isNotEmpty()) Text(
                    "Could not refresh $unavailable. Showing saved listings where available.",
                    Modifier.padding(top = 8.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { open("https://devfolio.co/hackathons") }) { Text("Devfolio") }
                    TextButton(onClick = { open("https://hackathons.hackclub.com/") }) { Text("Hack Club Hackathons") }
                }
            }
            if (visible.isEmpty() && !refreshing) item {
                if (filter != EventFilter.ALL || query.isNotBlank()) {
                    DiscoveryMessage("No matches", "Try another city or view all events.", "Clear filters") {
                        filter = EventFilter.ALL
                        query = ""
                    }
                } else DiscoveryMessage("No current events", "Check again later or browse the event directories.", "Refresh", refresh)
            }
            items(visible, key = { it.key }) { event ->
                EventCard(event, now, onLink = { leaving = it }, teams = teams)
            }
        }
    }
    leaving?.let { url ->
        AlertDialog(
            onDismissRequest = { leaving = null }, title = { Text("Open event website?") },
            text = { Text("You’re leaving the app for ${URI(url).host}. Check eligibility, dates and fees with the organizer before applying.") },
            confirmButton = { TextButton(onClick = { leaving = null; open(url) }) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { leaving = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EventCard(event: EventListing, now: Long, onLink: (String) -> Unit, teams: (EventListing, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val formatter = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH).apply {
        timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    } }
    val live = event.start <= now
    Surface(shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text((if (live) "LIVE NOW" else "UPCOMING") + "   /   " + event.source.label,
                style = MaterialTheme.typography.labelMedium, color = colors.primary, fontWeight = FontWeight.Bold)
            Text(event.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(event.place, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Text("${formatter.format(Date(event.start))} – ${formatter.format(Date(event.end))}",
                style = MaterialTheme.typography.bodyMedium)
            val deadline = event.closes
            val deadlineText = when {
                deadline == null -> "Check eligibility and deadlines with the organizer"
                deadline <= now -> "Registration closed"
                else -> "Apply by ${formatter.format(Date(deadline))}"
            }
            Text(deadlineText, color = if (deadline != null && deadline > now) colors.primary else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge)
            if (event.source == EventSource.CLUB) Text(
                "Hack Club focuses on high school events. Check age limits.",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            var expanded by rememberSaveable(event.key) { mutableStateOf(false) }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Hide guide" else "Details and preparation guide")
            }
            if (expanded) {
                event.organizer?.let { Text(it, fontWeight = FontWeight.Bold) }
                event.summary?.let { Text(it) }
                Text("Team size · " + (event.teamSize ?: "Check organizer rules"))
                event.checked?.let { Text("Last checked · $it", style = MaterialTheme.typography.bodySmall) }
                Text("Your next steps", fontWeight = FontWeight.Bold)
                Text(when {
                    deadline != null && deadline <= now -> "Registration has closed. If accepted, check your confirmation and submission time."
                    deadline != null && deadline - now <= 86_400_000L -> "Less than a day left. Check age, student status and fees, then submit the application before polishing your demo."
                    else -> "Confirm the deadline, age limits, fees and team rules. Joining a team here does not register you."
                })
                Text(event.guide ?: if (event.online)
                    "Check the meeting link and timezone. Test screen sharing and record a backup demo."
                    else "Confirm venue and travel after acceptance. Test your demo without Wi-Fi.")
                Text("Before submitting, check the judging rubric and test your project link in a signed-out browser.")
            }
            event.website?.let { url ->
                TextButton(onClick = { onLink(url) }, contentPadding = PaddingValues(0.dp)) {
                    Text("Organizer website  ↗")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { teams(event, false) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(8.dp)) { Text("Find team") }
                Button(onClick = { teams(event, true) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(8.dp)) { Text("Start team") }
            }
        }
    }
}
