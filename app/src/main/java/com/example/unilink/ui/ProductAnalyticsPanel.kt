package com.example.unilink.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.functions.FirebaseFunctions

private data class FeatureMetric(val event: String, val people: Long, val count: Long)
private data class Bucket(val key: String, val people: Long?, val events: Long?, val features: List<FeatureMetric>)
private data class AnalyticsReport(val enabled: Boolean, val daily: List<Bucket>, val weekly: List<Bucket>)
private fun Map<*, *>.buckets(key: String): List<Bucket> = (get(key) as? List<*>).orEmpty().mapNotNull { value ->
    val row = value as? Map<*, *> ?: return@mapNotNull null
    val name = row["key"] as? String ?: return@mapNotNull null
    val features = (row["features"] as? List<*>).orEmpty().mapNotNull { raw ->
        val metric = raw as? Map<*, *> ?: return@mapNotNull null
        val event = metric["event"] as? String ?: return@mapNotNull null
        val people = (metric["people"] as? Number)?.toLong() ?: return@mapNotNull null
        val count = (metric["count"] as? Number)?.toLong() ?: return@mapNotNull null
        FeatureMetric(event, people, count)
    }
    Bucket(name, (row["participants"] as? Number)?.toLong(), (row["events"] as? Number)?.toLong(), features)
}
private fun label(event: String) = when (event) {
    "app_open" -> "Main view opened"
    "home_tab" -> "Home tab"
    "search_tab" -> "Search tab"
    "projects_tab" -> "Projects tab"
    "messages_tab" -> "Messages tab"
    "profile_open" -> "Profile opened"
    "create_post_open" -> "Create post opened"
    "ai_open" -> "AI assistant opened"
    "project_detail_open" -> "Project detail opened"
    "create_team_open" -> "New team opened"
    "hackathons_open" -> "Hackathons opened"
    "hackathon_filter" -> "Hackathon filter selected"
    "hackathon_find_team" -> "Find hackathon team"
    "hackathon_start_team" -> "Start hackathon team"
    "hackathon_link_open" -> "External event link opened"
    "team_publish_success" -> "Team published successfully"
    "project_filter" -> "Project filter selected"
    "squads_open" -> "Squads opened"
    "clubs_open" -> "Campus clubs"
    "leaderboard_open" -> "Leaderboard"
    "live_stage_open" -> "Live stage"
    "arena_open" -> "Campus arena"
    "doubts_open" -> "Doubt board"
    "focus_open" -> "Focus room"
    "vault_open" -> "Notes vault"
    "barter_open" -> "Barter board"
    "speedlink_open" -> "SpeedLink"
    else -> "Other"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProductAnalyticsPanel(refresh: Int, retry: () -> Unit) {
    var report by remember(refresh) { mutableStateOf<AnalyticsReport?>(null) }
    var error by remember(refresh) { mutableStateOf(false) }
    var weekIndex by remember { mutableIntStateOf(0) }
    DisposableEffect(refresh) {
        var active = true
        FirebaseFunctions.getInstance().getHttpsCallable("getProductAnalytics").call(emptyMap<String, String>())
            .addOnCompleteListener { task ->
                if (active) {
                    val data = if (task.isSuccessful) task.result?.data as? Map<*, *> else null
                    report = data?.let { AnalyticsReport(it["enabled"] == true, it.buckets("daily"), it.buckets("weekly")) }
                    error = report == null
                }
            }
        onDispose { active = false }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Product analytics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Android only · IST day and Monday-start week · consenting, verified-adult participants only",
            style = MaterialTheme.typography.bodySmall)
        Text("No personal click history or content. Counts are bounded and under-five groups are withheld.",
            style = MaterialTheme.typography.bodySmall)
        val data = report
        when {
            error -> {
                Text("Analytics unavailable. Check server access or connection.", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = retry) { Text("Retry") }
            }
            data == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> {
                if (!data.enabled) Text("Collection is disabled. Any available figures are historical.", color = MaterialTheme.colorScheme.error)
                val today = data.daily.firstOrNull()
                val week = data.weekly.getOrNull(weekIndex)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Active today (DAU)", today?.people, Modifier.weight(1f))
                    MetricTile(if (weekIndex == 0) "Active this week (WTD)" else "Active last week (WAU)", week?.people, Modifier.weight(1f))
                }
                Text("Last 14 days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Daily active participants / reported interactions. A dash means no reportable group, not zero.", style = MaterialTheme.typography.bodySmall)
                val dailyMax = data.daily.mapNotNull { it.people }.maxOrNull()?.coerceAtLeast(1L) ?: 1L
                data.daily.forEach { bucket ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(bucket.key, style = MaterialTheme.typography.labelMedium)
                            Text("${bucket.people ?: "—"} / ${bucket.events ?: "—"}", style = MaterialTheme.typography.labelMedium)
                        }
                        bucket.people?.let { count ->
                            LinearProgressIndicator(progress = (count.toFloat() / dailyMax).coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = weekIndex == 0, onClick = { weekIndex = 0 }, label = { Text("This week") })
                    FilterChip(selected = weekIndex == 1, onClick = { weekIndex = 1 }, label = { Text("Last week") })
                }
                Text("Feature usage and actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Unique participants and reported interactions, week of ${week?.key ?: "—"}. Not total installed users.", style = MaterialTheme.typography.bodySmall)
                if (week?.features.isNullOrEmpty()) Text("No reportable feature activity yet. No sample data is shown.")
                else week?.features?.sortedByDescending { it.count }?.forEach { feature ->
                    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(label(feature.event), fontWeight = FontWeight.SemiBold)
                            Text("${feature.people} participants · ${feature.count} interactions", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("Team creation signals", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("New-team opens and successful publishes are separate counts, not a matched user funnel. External event links are not registrations.", style = MaterialTheme.typography.bodySmall)
                val opens = week?.features?.find { it.event == "create_team_open" }?.count
                val published = week?.features?.find { it.event == "team_publish_success" }?.count
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("New-team opens", opens, Modifier.weight(1f))
                    MetricTile("Teams published", published, Modifier.weight(1f))
                }
            }
        }
    }
}
@Composable private fun MetricTile(title: String, value: Long?, modifier: Modifier) {
    OutlinedCard(modifier, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(value?.toString() ?: "—", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}
