package com.example.unilink.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.unilink.activities.ClubsActivity
import com.example.unilink.repository.AdminRepository
import com.example.unilink.repository.AdminConsoleRepository
import com.example.unilink.utils.AdminAccess
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import kotlinx.coroutines.delay

private fun DocumentSnapshot?.value(key: String) = this?.getString(key).orEmpty()
private data class AdminRows(val docs: List<DocumentSnapshot> = emptyList(), val loading: Boolean = true, val error: Boolean = false)
private data class AdminConfirmation(val title: String, val description: String, val action: () -> Unit)

@Composable private fun adminRows(query: Query?, refresh: Int): AdminRows {
    var state by remember(query, refresh) { mutableStateOf(AdminRows(loading = query != null)) }
    DisposableEffect(query, refresh) {
        val registration = query?.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            state = when {
                error != null -> AdminRows(loading = false, error = true)
                snapshot?.metadata?.isFromCache == true -> AdminRows(loading = false, error = true)
                else -> AdminRows(snapshot?.documents.orEmpty(), false)
            }
        }
        onDispose { registration?.remove() }
    }
    return state
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AdminDashboardScreen(onNavigateBack: () -> Unit = {}) {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    val repo = remember { AdminRepository() }
    val console = remember { AdminConsoleRepository() }
    var access by remember { mutableStateOf<AdminAccess.Result?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var uid by remember { mutableStateOf(auth.currentUser?.uid) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { current ->
            if (uid != current.currentUser?.uid) { access = null; uid = current.currentUser?.uid }
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    LaunchedEffect(uid, retry) {
        access = null
        while (true) {
            AdminAccess.check { result -> access = result }
            delay(60000)
        }
    }
    val dark = ThemeUtils.getSelectedTheme(context) != "Light"
    MaterialTheme(colorScheme = if (dark) darkColorScheme(
        primary = Color(0xFF67E8F9), onPrimary = Color(0xFF073344), primaryContainer = Color(0xFF163746),
        onPrimaryContainer = Color(0xFFA5F3FC), background = Color(0xFF080F1E), surface = Color(0xFF101B2C),
        surfaceVariant = Color(0xFF1D2C40), onSurface = Color(0xFFEAF1FC), onSurfaceVariant = Color(0xFFB7C6D9)
    ) else lightColorScheme(primary = Color(0xFF08788C), background = Color(0xFFF4F7FC))) {
        if (access != AdminAccess.Result.ALLOWED) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Shield, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(18.dp))
                    Text("Administration", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    when (access) {
                        null -> CircularProgressIndicator()
                        AdminAccess.Result.DENIED -> Text("This account does not have administrator access.")
                        else -> Text("Could not verify permissions. Connect to the internet and retry.")
                    }
                    if (access != null) OutlinedButton(onClick = { retry++ }) { Text("Check access again") }
                    TextButton(onClick = onNavigateBack) { Text("Back to settings") }
                }
            }
        } else key(uid) {
            AdminWorkspace(db, repo, console, uid.orEmpty(), onNavigateBack)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun AdminWorkspace(db: FirebaseFirestore, repo: AdminRepository, console: AdminConsoleRepository,
    uid: String, back: () -> Unit) {
    val context = LocalContext.current
    var section by rememberSaveable { mutableStateOf("Overview") }
    var refresh by remember { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    var userFilter by rememberSaveable { mutableStateOf("All") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<AdminConfirmation?>(null) }
    var selected by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var reward by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var vip by remember { mutableStateOf<DocumentSnapshot?>(null) }
    val run: (String, ((Boolean) -> Unit) -> Unit) -> Unit = { label, action ->
        if (!busy) {
            busy = true; failed = false; feedback = "Saving…"
            action { success ->
                busy = false; failed = !success
                feedback = if (success) label else "Action failed. Check permissions, limits and connectivity."
                if (success) refresh++
            }
        }
    }
    val ask: (String, String, () -> Unit) -> Unit = { title, desc, action ->
        confirmation = AdminConfirmation(title, desc, action)
    }
    val users = adminRows(remember(section) { if (section == "Users") db.collection("users").limit(100) else null }, refresh)
    val posts = adminRows(remember(section) { if (section == "Moderation") db.collection("posts").orderBy("timestamp", Query.Direction.DESCENDING).limit(100) else null }, refresh)
    val logs = adminRows(remember(section) { if (section == "Logs") db.collection("admin_audit_logs").orderBy("timestamp", Query.Direction.DESCENDING).limit(50) else null }, refresh)
    val config = adminRows(remember(section) { if (section == "Settings") db.collection("app_config").limit(50) else null }, refresh)
    var counts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(section, refresh) {
        if (section == "Overview") {
            counts = emptyMap()
            listOf("Accounts" to "users", "Posts" to "posts", "Clubs" to "clubs", "Doubts" to "doubts", "Streams" to "live_streams", "Open club reports" to "clubReports").forEach { (label, collection) ->
                val query: Query = if (collection == "clubReports") db.collection(collection).whereEqualTo("status", "open") else db.collection(collection)
                query.count().get(AggregateSource.SERVER).addOnCompleteListener { task ->
                    counts = counts + (label to if (task.isSuccessful) task.result.count.toString() else "Unavailable")
                }
            }
        }
    }
    androidx.activity.compose.BackHandler(enabled = section != "Overview") { section = "Overview" }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopAppBar(title = { Column { Text("Control center", fontWeight = FontWeight.Bold); Text("NEWTON'S LOBBY · ADMIN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) } },
            navigationIcon = { IconButton(onClick = { if (section != "Overview") section = "Overview" else back() }) { Icon(Icons.Default.ArrowBack, "Back") } },
            actions = { IconButton(enabled = !busy, onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Refresh") } }) },
        bottomBar = { NavigationBar(tonalElevation = 0.dp) {
            listOf("Overview" to Icons.Default.Dashboard, "Users" to Icons.Default.People, "Moderation" to Icons.Default.Shield, "Settings" to Icons.Default.Settings).forEach { (label, icon) ->
                NavigationBarItem(selected = section == label, onClick = { section = label; search = "" }, icon = { Icon(icon, null) }, label = { Text(label) })
            }
        } }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (feedback.isNotBlank()) Surface(color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(feedback, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    if (!busy) IconButton(onClick = { feedback = "" }) { Icon(Icons.Default.Close, "Dismiss") }
                }
            }
            key(section) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (section) {
                        "Overview" -> {
                            item {
                                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF153B50), Color(0xFF352A58))), RoundedCornerShape(24.dp)).padding(22.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Default.AdminPanelSettings, null, tint = Color(0xFF67E8F9), modifier = Modifier.size(32.dp))
                                    Text("Campus operations", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                    Text("Manage users, campus content and releases from one place.", color = Color(0xFFCFDAEC))
                                }
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    listOf("Accounts", "Posts", "Clubs", "Doubts", "Streams", "Open club reports").chunked(2).forEach { pair ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            pair.forEach { name -> OutlinedCard(Modifier.weight(1f), shape = RoundedCornerShape(18.dp)) {
                                                Column(Modifier.padding(16.dp)) {
                                                    Text(name, style = MaterialTheme.typography.labelMedium)
                                                    Text(counts[name] ?: "…", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                                }
                                            } }
                                        }
                                    }
                                }
                            }
                            item { AdminLink("Campus clubs", "Review applications, access control and reports", Icons.Default.Groups) {
                                context.startActivity(Intent(context, ClubsActivity::class.java).putExtra("adminMode", true))
                            } }
                            item { AdminLink("Audit history", "Latest 50 recorded admin actions", Icons.Default.History) { section = "Logs" } }
                            item { AdminLink("App settings", "Maintenance, announcements and releases", Icons.Default.Settings) { section = "Settings" } }
                        }
                        "Users" -> {
                            item {
                                Text("Account management", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text("Showing up to 100 accounts. Search within loaded results.", style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(search, { search = it }, label = { Text("Name, email or UID") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("All", "Admins", "VIP", "Flagged").forEach { f -> FilterChip(selected = userFilter == f, onClick = { userFilter = f }, label = { Text(f) }) }
                                }
                                AdminLoad(users) { refresh++ }
                            }
                            val filtered = users.docs.filter { d ->
                                (search.isBlank() || (listOf(d.id, d.value("name"), d.value("username"), d.value("email")).any { it.contains(search, true) })) &&
                                when (userFilter) { "Admins" -> d.getBoolean("isAdmin") == true; "VIP" -> d.getBoolean("isVip") == true; "Flagged" -> d.getBoolean("isBanned") == true; else -> true }
                            }
                            if (!users.loading && !users.error && filtered.isEmpty()) item { Text("No matching accounts.") }
                            items(filtered, key = { it.id }) { user ->
                                OutlinedCard(onClick = { selected = user }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Icon(Icons.Default.Person, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                                        Column(Modifier.weight(1f)) {
                                            Text(user.value("name").ifBlank { "Student" }, fontWeight = FontWeight.Bold)
                                            Text(user.value("email"), style = MaterialTheme.typography.bodySmall)
                                            Text(listOfNotNull(if (user.getBoolean("isAdmin") == true) "Admin" else null, if (user.getBoolean("isVip") == true) "VIP" else null, if (user.getBoolean("isBanned") == true) "Flagged" else null, (user.getLong("uniCoins") ?: 0L).toString() + " coins").joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                                        }
                                        Icon(Icons.Default.ChevronRight, "Manage account")
                                    }
                                }
                            }
                        }
                        "Moderation" -> {
                            item {
                                Text("Content moderation", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                OutlinedTextField(search, { search = it }, label = { Text("Search recent posts") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                AdminLoad(posts) { refresh++ }
                            }
                            items(posts.docs.filter { it.value("content").contains(search, true) || it.value("authorName").contains(search, true) }, key = { it.id }) { post ->
                                OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(post.value("authorName").ifBlank { "Unknown author" }, fontWeight = FontWeight.Bold)
                                        Text(post.value("content").ifBlank { "Media or empty post" })
                                        Text(post.id, style = MaterialTheme.typography.labelSmall)
                                        OutlinedButton(enabled = !busy, onClick = {
                                            ask("Delete post?", "This removes the post document permanently. Related comments or uploaded media may remain.") { run("Post deleted.") { repo.deletePost(post.id, it) } }
                                        }) { Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Delete post") }
                                    }
                                }
                            }
                            item { AdminLink("Club moderation", "Review clubs and student reports", Icons.Default.Flag) {
                                context.startActivity(Intent(context, ClubsActivity::class.java).putExtra("adminMode", true))
                            } }
                        }
                        "Logs" -> {
                            item { Text("Audit history", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); AdminLoad(logs) { refresh++ } }
                            items(logs.docs, key = { it.id }) { log ->
                                OutlinedCard(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(log.value("actionType").replace('_', ' '), fontWeight = FontWeight.Bold)
                                        Text(log.value("details"))
                                        Text(log.value("adminName") + " · " + (log.getTimestamp("timestamp")?.toDate()?.toString() ?: "Pending"), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            item { Text("Client-recorded logs are best effort, not a complete security audit.", style = MaterialTheme.typography.bodySmall) }
                        }
                        "Settings" -> {
                            item { Text("System settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); AdminLoad(config) { refresh++ } }
                            if (!config.loading && !config.error) {
                                val settings = config.docs.firstOrNull { it.id == "system_settings" }
                                val release = config.docs.firstOrNull { it.id == "update_info" }
                                item { MaintenanceEditor(settings, busy) { enabled, message ->
                                    ask("Save maintenance notice?", "This stores configuration. Existing app versions may not enforce maintenance mode.") {
                                        run("Maintenance settings saved.") { repo.toggleMaintenanceMode(enabled, message, it) }
                                    }
                                } }
                                item { ReleaseEditor(release, busy) { version, title, message, url, force ->
                                    ask("Publish release settings?", "Version code: $version. Mandatory update: $force. Verify the download link before publishing.") {
                                        run("Release settings saved.") { console.release(version, title, message, url, force, it) }
                                    }
                                } }
                                item { BroadcastEditor(busy) { title, message ->
                                    ask("Send to all accounts?", "Queues an announcement for up to 400 accounts. Does not alter app update settings. Push delivery is not guaranteed.") {
                                        run("Announcement queued in inboxes.") { console.broadcast(title, message, it) }
                                    }
                                } }
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { user ->
        val isAdmin = user.getBoolean("isAdmin") == true
        val flagged = user.getBoolean("isBanned") == true
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(user.value("name").ifBlank { "Account" }) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(user.value("email")); Text("UID: " + user.id, style = MaterialTheme.typography.bodySmall)
                Button(enabled = !busy, onClick = { selected = null; reward = user }, modifier = Modifier.fillMaxWidth()) { Text("Grant UniCoins") }
                OutlinedButton(enabled = !busy, onClick = { selected = null; vip = user }, modifier = Modifier.fillMaxWidth()) { Text("Grant VIP") }
                if (user.id != uid) {
                    OutlinedButton(enabled = !busy, onClick = {
                        selected = null
                        ask(if (isAdmin) "Revoke admin role?" else "Grant admin role?", "Changes this account's stored administrator role. Verified reserved email access is separate.") {
                            run("Administrator role updated.") { repo.toggleAdminStatus(user.id, !isAdmin, it) }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (isAdmin) "Revoke admin role" else "Grant admin role") }
                    OutlinedButton(enabled = !busy, onClick = {
                        selected = null
                        ask(if (flagged) "Clear account flag?" else "Flag account?", "Records the moderation flag. It does not disable Firebase sign-in or enforce an app-wide ban.") {
                            run("Account flag updated.") { repo.toggleBanUser(user.id, !flagged, it) }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (flagged) "Clear flag" else "Flag account") }
                }
            } }, confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } })
    }
    reward?.let { user ->
        var amount by remember(user.id) { mutableStateOf("") }
        val number = amount.toIntOrNull()
        AlertDialog(onDismissRequest = { if (!busy) reward = null }, title = { Text("Grant UniCoins") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recipient: " + user.value("name"))
                Text("Current balance: " + (user.getLong("uniCoins") ?: 0L) + " · Maximum balance 5,000")
                OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(4) }, label = { Text("Amount") }, singleLine = true)
            } }, confirmButton = { Button(enabled = !busy && number != null && number in 1..5000 && (user.getLong("uniCoins") ?: 0L) + number <= 5000, onClick = {
                val n = number ?: return@Button
                run("Coins granted.") { done -> repo.grantCoinsToUser(user.id, n) { ok -> if (ok) reward = null; done(ok) } }
            }) { Text("Grant") } }, dismissButton = { TextButton(enabled = !busy, onClick = { reward = null }) { Text("Cancel") } })
    }
    vip?.let { user ->
        var level by remember(user.id) { mutableIntStateOf(1) }
        AlertDialog(onDismissRequest = { if (!busy) vip = null }, title = { Text("Grant VIP access") },
            text = { Column { Text(user.value("name")); Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { (1..5).forEach { n -> FilterChip(selected = level == n, onClick = { level = n }, label = { Text(n.toString()) }) } } } },
            confirmButton = { Button(enabled = !busy, onClick = { run("VIP granted.") { done -> repo.grantVipAndBadges(user.id, level, "Royal VIP") { ok -> if (ok) vip = null; done(ok) } } }) { Text("Grant VIP") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { vip = null }) { Text("Cancel") } })
    }
    confirmation?.let { c -> AlertDialog(onDismissRequest = { confirmation = null }, title = { Text(c.title) }, text = { Text(c.description) },
        confirmButton = { Button(enabled = !busy, onClick = { confirmation = null; c.action() }) { Text("Confirm") } },
        dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } }) }
}

@Composable private fun AdminLink(title: String, description: String, icon: ImageVector, action: () -> Unit) {
    OutlinedCard(onClick = action, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold); Text(description, style = MaterialTheme.typography.bodySmall) }
            Icon(Icons.Default.ChevronRight, null)
        }
    }
}

@Composable private fun AdminLoad(rows: AdminRows, retry: () -> Unit) {
    when {
        rows.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        rows.error -> Column { Text("Live data unavailable. Check connection or permissions.", color = MaterialTheme.colorScheme.error); TextButton(onClick = retry) { Text("Retry") } }
        rows.docs.isEmpty() -> Text("No records found.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable private fun MaintenanceEditor(doc: DocumentSnapshot?, busy: Boolean, save: (Boolean, String) -> Unit) {
    var enabled by remember(doc?.getBoolean("isMaintenanceMode")) { mutableStateOf(doc?.getBoolean("isMaintenanceMode") == true) }
    var message by remember(doc?.value("maintenanceMessage")) { mutableStateOf(doc.value("maintenanceMessage")) }
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Maintenance notice", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) { Text(if (enabled) "Maintenance configured" else "Normal operation", Modifier.weight(1f)); Switch(enabled = !busy, checked = enabled, onCheckedChange = { enabled = it }) }
            OutlinedTextField(message, { message = it.take(500) }, label = { Text("Notice") }, modifier = Modifier.fillMaxWidth())
            Text("Configuration only; does not enforce a server-side lock.", style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy && (!enabled || message.isNotBlank()), onClick = { save(enabled, message.trim()) }, modifier = Modifier.fillMaxWidth()) { Text("Save notice") }
        }
    }
}
@Composable private fun ReleaseEditor(doc: DocumentSnapshot?, busy: Boolean, save: (Int, String, String, String, Boolean) -> Unit) {
    var version by remember(doc?.getLong("minVersionCode")) { mutableStateOf(doc?.getLong("minVersionCode")?.toString().orEmpty()) }
    var title by remember(doc?.value("updateTitle")) { mutableStateOf(doc.value("updateTitle")) }
    var message by remember(doc?.value("updateMessage")) { mutableStateOf(doc.value("updateMessage")) }
    var url by remember(doc?.value("updateUrl")) { mutableStateOf(doc.value("updateUrl")) }
    var force by remember(doc?.getBoolean("isForceUpdate")) { mutableStateOf(doc?.getBoolean("isForceUpdate") == true) }
    val number = version.toIntOrNull()
    val uri = android.net.Uri.parse(url.trim())
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("App release", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Enter the actual APK versionCode, not a timestamp.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(version, { version = it.filter(Char::isDigit).take(10) }, label = { Text("Minimum version code") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Update title") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(message, { message = it.take(1000) }, label = { Text("Release message") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it.take(1500) }, label = { Text("HTTPS download URL") }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Mandatory update", Modifier.weight(1f)); Switch(checked = force, onCheckedChange = { force = it }, enabled = !busy) }
            Button(enabled = !busy && number != null && number > 0 && title.isNotBlank() && message.isNotBlank() && uri.scheme == "https" && !uri.host.isNullOrBlank(), onClick = { number?.let { save(it, title.trim(), message.trim(), url.trim(), force) } }, modifier = Modifier.fillMaxWidth()) { Text("Publish release") }
        }
    }
}
@Composable private fun BroadcastEditor(busy: Boolean, send: (String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Campus announcement", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(message, { message = it.take(1000) }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            Text("All accounts · Maximum 400 · Inbox delivery first", style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy && title.isNotBlank() && message.isNotBlank(), onClick = { send(title.trim(), message.trim()) }, modifier = Modifier.fillMaxWidth()) { Text("Review and send") }
        }
    }
}
