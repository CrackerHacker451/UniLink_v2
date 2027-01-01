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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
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
    val context = LocalContext.current
    val account = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
    val prefs = remember(context) { context.getSharedPreferences("hackathon_shortlist", 0) }
    var saved by remember(account) { mutableStateOf(prefs.getStringSet(account, emptySet()).orEmpty().toSet()) }
    var onlySaved by rememberSaveable { mutableStateOf(false) }
    val active = remember(events, now) { listings(events, now, EventFilter.ALL, "") }
    val savedCount = active.count { it.key in saved }
    val visible = remember(events, filter, query, now, saved, onlySaved) {
        val matches = listings(events, now, filter, query).filter { !onlySaved || it.key in saved }
        // Keep chronological order within each group, except for explicit latest/deadline sorting.
        if (filter == EventFilter.ALL) matches.sortedBy { it.closes != null && it.closes <= now } else matches
    }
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
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleChoice("Explore (${active.size})", !onlySaved, Modifier.weight(1f)) { onlySaved = false }
                    SingleChoice("Saved ($savedCount)", onlySaved, Modifier.weight(1f)) { onlySaved = true }
                }
                DiscoverySearch(query, "Search events, topics or cities") { query = it }
                FilterStrip(EventFilter.values().toList(), filter, { it.label }) { if (filter != it) ProductAnalytics.record(Event.HACKATHON_FILTER); filter = it }
                Text("${visible.size} " + (if (visible.size == 1) "event" else "events") + "   ·   Times in IST" + (if (onlySaved) "   ·   Saved on this device" else ""), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge)
                if (unavailable.isNotEmpty()) Text(
                    "Could not refresh $unavailable. Showing saved listings where available.",
                    Modifier.padding(top = 8.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (visible.isEmpty() && !refreshing) item {
                if (filter != EventFilter.ALL || query.isNotBlank()) {
                    DiscoveryMessage("No matches", "Try another city or view all events.", "Clear filters") {
                        filter = EventFilter.ALL
                        query = ""
                    }
                } else if (onlySaved) {
                    DiscoveryMessage("No saved events", "Tap the bookmark on an event to save it on this device.", "Explore events") {
                        onlySaved = false
                    }
                } else DiscoveryMessage("No current events", "Check again later or browse the event directories.", "Refresh", refresh)
            }
            items(visible, key = { it.key }) { event ->
                EventCard(event, now, event.key in saved, onSave = {
                    saved = if (event.key in saved) saved - event.key else saved + event.key
                    prefs.edit().putStringSet(account, saved).apply()
                }, onLink = { leaving = it }, teams = teams)
            }
            item {
                Column {
                    Text("Event directories", style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { open("https://devfolio.co/hackathons") }) { Text("Devfolio ↗") }
                    TextButton(onClick = { open("https://hackathons.hackclub.com/") }) { Text("Hack Club Hackathons ↗") }
                }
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
private fun SingleChoice(label: String, selected: Boolean, modifier: Modifier, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(selected = selected, onClick = action, modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceVariant,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant) {
        Box(Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
private fun EventCard(
    event: EventListing, now: Long, saved: Boolean, onSave: () -> Unit,
    onLink: (String) -> Unit, teams: (EventListing, Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by rememberSaveable(event.key) { mutableStateOf(false) }
    val zone = remember { TimeZone.getTimeZone("Asia/Kolkata") }
    fun date(ms: Long, pattern: String) = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
        timeZone = zone
    }.format(Date(ms))
    val deadline = event.closes
    val closed = deadline != null && deadline <= now
    val urgent = deadline != null && !closed && deadline - now <= 86_400_000L
    val cutoff = when {
        deadline == null -> "Confirm the deadline with the organizer"
        closed -> "Registration closed"
        urgent -> "Under 24h left · " + date(deadline, "d MMM, HH:mm")
        else -> "Apply by " + date(deadline, "d MMM yyyy, HH:mm")
    }
    Surface(shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(14.dp), color = colors.primaryContainer) {
                    Column(Modifier.widthIn(min = 58.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(date(event.start, "MMM").uppercase(Locale.ENGLISH), style = type.labelMedium, letterSpacing = 1.sp)
                        Text(date(event.start, "dd"), style = type.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text((if (event.start <= now) "Live now" else "Upcoming") + " · " + event.source.label,
                        style = type.labelMedium, color = colors.primary)
                    Text(event.title, style = type.titleLarge, fontWeight = FontWeight.Bold)
                }
                IconToggleButton(checked = saved, onCheckedChange = { onSave() }) {
                    Icon(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        if (saved) "Remove ${event.title} from saved" else "Save ${event.title}",
                        tint = if (saved) colors.primary else colors.onSurfaceVariant)
                }
            }
            Text(listOfNotNull(event.place, event.teamSize?.let { "Team of $it" }).joinToString("  ·  "),
                style = type.bodyMedium, color = colors.onSurfaceVariant)
            Surface(shape = RoundedCornerShape(12.dp), color = when {
                urgent -> colors.tertiaryContainer
                closed || deadline == null -> colors.surfaceVariant
                else -> colors.secondaryContainer
            }) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Schedule, null, Modifier.size(18.dp))
                    Text(cutoff, style = type.labelLarge)
                }
            }
            if (event.source == EventSource.CLUB) Text("High school focus · Check age limits.", style = type.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { expanded = !expanded }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                    contentPadding = PaddingValues(8.dp)) {
                    Text(if (expanded) "Hide guide" else "View guide")
                    Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(20.dp))
                }
                OutlinedButton(onClick = { teams(event, false) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(8.dp)) { Text("Find team") }
            }
            if (expanded) {
                HorizontalDivider()
                Text("Event schedule · IST", style = type.titleMedium)
                Text(date(event.start, "d MMM yyyy, HH:mm") + " – " + date(event.end, "d MMM yyyy, HH:mm"), style = type.bodyMedium)
                event.organizer?.let { Text(it, style = type.titleMedium) }
                event.summary?.let { Text(it, style = type.bodyMedium) }
                if (event.teamSize == null) Text("Check team size with the organizer.", style = type.bodyMedium)
                event.website?.let { url ->
                    OutlinedButton(onClick = { onLink(url) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Organizer website ↗")
                    }
                }
                Text("Preparation guide", style = type.titleMedium)
                val steps = listOf(
                    when {
                        closed -> "If accepted, confirm check-in and submission times."
                        urgent -> "Check age, student status and fees. Submit your application first."
                        else -> "Confirm age, student eligibility, fees and the application deadline."
                    },
                    event.guide ?: if (event.online) "Test screen sharing and record a backup demo."
                        else "Confirm the venue before booking travel. Test your demo offline.",
                    "Check the judging rubric and test submission links while signed out."
                )
                steps.forEachIndexed { index, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("0${index + 1}", style = type.labelLarge, color = colors.primary)
                        Text(step, style = type.bodyMedium)
                    }
                }
                event.checked?.let { Text("Last checked · $it", style = type.bodySmall) }
                Text("Joining a team here does not register you for the event.", style = type.bodySmall)
                Button(onClick = { teams(event, true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Start team")
                }
            }
        }
    }
}
