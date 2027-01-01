package com.example.unilink.fragments

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.unilink.R
import com.example.unilink.activities.CreateTeamActivity
import com.example.unilink.activities.HackathonsHubActivity
import com.example.unilink.activities.ProjectDetailsActivity
import com.example.unilink.activities.TeamSquadsHubActivity
import com.example.unilink.models.*
import com.example.unilink.repository.ProjectRepository
import com.example.unilink.ui.*
import com.example.unilink.utils.CampusLink
import com.example.unilink.utils.ThemeUtils
import com.example.unilink.utils.ProductAnalytics
import com.example.unilink.utils.ProductAnalytics.Event
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.awaitCancellation

class ProjectsFragment : Fragment() {
    private val repository = ProjectRepository()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val scheme = unilinkComposeColorScheme(ThemeUtils.getSelectedTheme(requireContext()))
        return ComposeView(requireContext()).apply {
            id = R.id.projectBoard
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MaterialTheme(colorScheme = scheme) {
                    Surface(modifier = Modifier.fillMaxSize(), color = scheme.background) {
                        Board()
                    }
                }
            }
        }
    }

    @Composable
    private fun Board() {
        val viewer = FirebaseAuth.getInstance().currentUser?.uid ?: return
        var query by rememberSaveable { mutableStateOf(arguments?.getString("search_query").orEmpty()) }
        var filter by rememberSaveable { mutableStateOf(TeamFilter.EXPLORE) }
        var stack by rememberSaveable { mutableStateOf(StackFilter.ALL) }
        var limit by rememberSaveable { mutableLongStateOf(50L) }
        var retry by remember { mutableIntStateOf(0) }
        var loading by remember { mutableStateOf(true) }
        var failed by remember { mutableStateOf(false) }
        var cached by remember { mutableStateOf(false) }
        var more by remember { mutableStateOf(false) }
        val mine = filter == TeamFilter.MINE
        var projects by remember(viewer, mine) { mutableStateOf(emptyList<Project>()) }
        val owner = viewLifecycleOwner
        LaunchedEffect(owner, viewer, mine, limit, retry) {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                loading = true
                failed = false
                val listener = repository.getAllProjects(
                    mine = mine, limit = limit,
                    onPage = { hasMore, fromCache -> more = hasMore; cached = fromCache },
                    onError = { projects = emptyList(); failed = true; loading = false; more = false },
                    onResult = { projects = it; loading = false }
                )
                try { awaitCancellation() } finally { listener.remove() }
            }
        }
        val now = remember(projects) { System.currentTimeMillis() }
        val visible = remember(projects, viewer, filter, stack, query) {
            discoverProjects(projects, viewer, filter, stack, query, now)
        }
        val colors = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(18.dp)
        LazyColumn(
            modifier = Modifier.statusBarsPadding().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Projects", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Button(onClick = { ProductAnalytics.record(Event.CREATE_TEAM_OPEN); startActivity(Intent(requireContext(), CreateTeamActivity::class.java)) },
                        contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Default.Add, null)
                        Text("New team")
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(colors.primary.copy(alpha = .19f), colors.surfaceVariant)), shape)
                    .clickable { ProductAnalytics.record(Event.HACKATHONS_OPEN); startActivity(Intent(requireContext(), HackathonsHubActivity::class.java)) }
                    .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.EmojiEvents, null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text("Hackathons", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("See dates, deadlines and teams", style = MaterialTheme.typography.bodyMedium)
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                }
            }
            item {
                DiscoverySearch(query, "Search skills, teams or events") { query = it }
                FilterStrip(TeamFilter.values().toList(), filter, { it.label }) { if (filter != it) ProductAnalytics.record(Event.PROJECT_FILTER); filter = it }
                FilterStrip(StackFilter.values().toList(), stack, { it.label }) { if (stack != it) ProductAnalytics.record(Event.PROJECT_FILTER); stack = it }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${visible.size} results", Modifier.weight(1f), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { ProductAnalytics.record(Event.SQUADS_OPEN); startActivity(Intent(requireContext(), TeamSquadsHubActivity::class.java)) }) { Text("Squads") }
                    TextButton(onClick = { openWeb() }) { Text("Web  ↗") }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (cached && !failed) Text("Saved results · waiting for updates", color = colors.onSurfaceVariant)
            }
            if (failed) item {
                DiscoveryMessage("Projects unavailable", "Check your connection and campus access.", "Retry") { retry++ }
            } else if (!loading && visible.isEmpty()) item {
                if (query.isNotBlank() || filter != TeamFilter.EXPLORE || stack != StackFilter.ALL) {
                    DiscoveryMessage("No matching teams", "Try another skill or explore all projects.", "Clear filters") {
                        query = ""
                        stack = StackFilter.ALL
                        filter = TeamFilter.EXPLORE
                    }
                } else DiscoveryMessage("No active projects here", "Start one with your classmates.", "Create team") {
                    ProductAnalytics.record(Event.CREATE_TEAM_OPEN)
                    startActivity(Intent(requireContext(), CreateTeamActivity::class.java))
                }
            }
            items(visible, key = { it.projectId }) { project ->
                ProjectCard(project, viewer, now) {
                    ProductAnalytics.record(Event.PROJECT_DETAIL_OPEN)
                    startActivity(Intent(requireContext(), ProjectDetailsActivity::class.java)
                        .putExtra("projectId", project.projectId))
                }
            }
            if (more && !loading) item {
                OutlinedButton(onClick = { limit += 50 }, modifier = Modifier.fillMaxWidth()) { Text("Load more projects") }
            }
        }
    }

    private fun openWeb() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CampusLink.teamsWebUrl())))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun ProjectCard(project: Project, viewer: String, now: Long, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val remaining = (project.effectiveMaxMembers - project.members.size).coerceAtLeast(0)
    val membership = when {
        viewer == project.ownerId -> "Team lead"
        viewer in project.members -> "Joined"
        remaining == 0 -> "Team full"
        remaining == 1 -> "1 open spot"
        else -> "$remaining open spots"
    }
    val skills = project.effectiveSkills.ifEmpty { project.tags.orEmpty() }
    Surface(onClick = open, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(membership, Modifier.weight(1f), color = colors.primary, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge)
                if ((project.boostUntil?.time ?: 0L) > now) Text("Boosted  ·  ", style = MaterialTheme.typography.labelMedium)
                Text("${project.members.size} / ${project.effectiveMaxMembers} members",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            Text(project.displayTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            project.hackathonName?.takeIf { it.isNotBlank() }?.let { Text(it, color = colors.primary) }
            Text(project.description.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 3,
                color = colors.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
            if (skills.isNotEmpty()) Text(skills.take(5).joinToString("   ·   "), style = MaterialTheme.typography.labelLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            val progress = project.progress.coerceIn(0, 100)
            if (progress > 0) LinearProgressIndicator(progress = progress / 100f, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull(project.ownerName, if (project.source == "newtonslobby") "Web" else null)
                    .joinToString(" · "), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Text(if (viewer == project.ownerId) "Manage" else "View project", style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
            }
        }
    }
}
