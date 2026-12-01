package com.example.unilink.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.android.gms.tasks.Task
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ClubsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                ClubsHub(intent.getBooleanExtra("adminMode", false)) { finish() }
            }
        }
    }
}

private data class ClubRows(val docs: List<DocumentSnapshot> = emptyList(), val loading: Boolean = true, val error: String? = null)
private data class ClubDoc(val doc: DocumentSnapshot? = null, val loading: Boolean = true, val error: String? = null)
private fun DocumentSnapshot?.str(key: String): String = this?.getString(key).orEmpty()
private fun DocumentSnapshot?.label(key: String): String = str(key).replace('_', ' ').replaceFirstChar { it.uppercase() }

@Composable private fun observeRows(query: Query?): ClubRows {
    var state by remember(query) { mutableStateOf(ClubRows(loading = query != null)) }
    DisposableEffect(query) {
        val listener = query?.addSnapshotListener { snapshot, error ->
            state = if (error != null) ClubRows(loading = false, error = error.localizedMessage ?: "Could not load data")
            else ClubRows(snapshot?.documents.orEmpty(), false)
        }
        onDispose { listener?.remove() }
    }
    return state
}

@Composable private fun observeDoc(ref: DocumentReference?): ClubDoc {
    var state by remember(ref) { mutableStateOf(ClubDoc(loading = ref != null)) }
    DisposableEffect(ref) {
        val listener = ref?.addSnapshotListener { snapshot, error ->
            state = if (error != null) ClubDoc(loading = false, error = error.localizedMessage ?: "Could not load data")
            else ClubDoc(snapshot, false)
        }
        onDispose { listener?.remove() }
    }
    return state
}

private class ClubWrites(private val uid: String) {
    fun stamp(): Map<String, Any> = mapOf("updatedAt" to FieldValue.serverTimestamp(), "updatedBy" to uid)
    fun createClub(ref: DocumentReference, values: Map<String, Any>): Task<Void> =
        ref.set(values + stamp() + mapOf("ownerUid" to uid, "status" to "pending",
            "reviewNote" to "", "createdAt" to FieldValue.serverTimestamp()))
    fun update(ref: DocumentReference, values: Map<String, Any>): Task<Void> = ref.update(values + stamp())
    fun join(ref: DocumentReference, exists: Boolean, name: String, open: Boolean): Task<Void> {
        val values = mapOf("displayName" to name, "role" to "member", "status" to if (open) "active" else "pending")
        return if (exists) update(ref, values) else ref.set(values + stamp() +
            mapOf("uid" to uid, "createdAt" to FieldValue.serverTimestamp()))
    }
    fun post(ref: DocumentReference, values: Map<String, Any?>): Task<Void> =
        ref.set(values + stamp() + mapOf("authorUid" to uid, "status" to "published", "createdAt" to FieldValue.serverTimestamp()))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ClubsHub(adminMode: Boolean, onExit: () -> Unit) {
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    val current = user
    if (current == null) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sign in to access campus clubs.")
            Button(onClick = onExit) { Text("Back") }
        }
        return
    }
    val uid = current.uid
    val profile = observeDoc(remember(uid) { db.collection("users").document(uid) })
    var verifiedAdmin by remember(uid) { mutableStateOf(false) }
    LaunchedEffect(uid) {
        current.getIdToken(false).addOnSuccessListener {
            verifiedAdmin = it.claims["email_verified"] == true &&
                it.claims["email"] in listOf("laltesh@unilink.app", "admin@nl-lobby.app")
        }
    }
    val platform = verifiedAdmin || profile.doc?.getBoolean("isAdmin") == true
    val displayName = profile.doc.str("name").ifBlank { current.displayName.orEmpty().ifBlank { "Campus member" } }.take(100)
    val writes = remember(uid) { ClubWrites(uid) }
    val clubs = remember { db.collection("clubs") }
    var tab by remember(uid) { mutableStateOf(if (adminMode) "Review" else "Discover") }
    var selected by remember(uid) { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val submit: (Task<Void>, String) -> Unit = { task, success ->
        busy = true
        feedback = ""
        task.addOnCompleteListener {
            busy = false
            feedback = if (it.isSuccessful) success else "Action failed: " + (it.exception?.localizedMessage ?: "Try again.")
        }
    }
    val query = remember(tab, uid, platform, selected) {
        if (selected != null) null else when (tab) {
            "Hosted" -> clubs.whereEqualTo("ownerUid", uid).limit(100)
            "Joined" -> null
            "Review" -> if (platform) clubs.whereEqualTo("status", "pending").limit(100) else null
            "All clubs" -> if (platform) clubs.limit(100) else null
            else -> clubs.whereEqualTo("status", "active").limit(100)
        }
    }
    val rows = observeRows(query)
    val joinedRows = observeRows(remember(uid, tab, selected) {
        if (tab == "Joined" && selected == null) db.collectionGroup("clubMembers").whereEqualTo("uid", uid).limit(100) else null
    })
    val reports = observeRows(remember(platform, tab, selected) {
        if (platform && tab == "Reports" && selected == null) db.collection("clubReports").whereEqualTo("status", "open").limit(100) else null
    })
    BackHandler { if (selected != null) selected = null else onExit() }
    Scaffold(
        modifier = Modifier.fillMaxSize().systemBarsPadding(),
        topBar = {
            TopAppBar(title = { Text(if (selected == null) "Campus Clubs" else "Club workspace") },
                navigationIcon = { TextButton(onClick = { if (selected != null) selected = null else onExit() }) { Text("Back") } })
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (feedback.isNotBlank()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(feedback, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { feedback = "" }) { Text("Dismiss") }
                }
            }
            val selectedId = selected
            if (selectedId != null) {
                ClubWorkspace(clubs.document(selectedId), uid, displayName, platform, writes, db, busy, submit)
            } else {
                val tabs = listOf("Discover", "Joined", "Hosted") + if (platform) listOf("Review", "All clubs", "Reports") else emptyList()
                ScrollableTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0), edgePadding = 12.dp) {
                    tabs.forEach { name -> Tab(selected = tab == name, onClick = { tab = name; search = "" }, text = { Text(name) }) }
                }
                if (tab == "Joined") {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item { Text("Your memberships", style = MaterialTheme.typography.headlineSmall); LoadStatus(joinedRows, "You have not joined a club yet.") }
                        items(joinedRows.docs, key = { it.reference.path }) { membership ->
                            val parent = membership.reference.parent.parent
                            val club = observeDoc(parent)
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(club.doc.str("name").ifBlank { "Club unavailable" }, style = MaterialTheme.typography.titleLarge)
                                    Text(membership.label("status") + " · " + membership.label("role"))
                                    if (parent != null && club.doc?.exists() == true) {
                                        TextButton(onClick = { selected = parent.id }) { Text("Open club") }
                                    }
                                }
                            }
                        }
                    }
                } else if (tab == "Reports" && platform) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item { LoadStatus(reports, "No open reports.") }
                        items(reports.docs, key = { it.id }) { report ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Club report", fontWeight = FontWeight.Bold)
                                    Text(report.str("reason"))
                                    Text("Club: " + report.str("clubId"), style = MaterialTheme.typography.bodySmall)
                                    Text("Reporter: " + report.str("reporterUid"), style = MaterialTheme.typography.bodySmall)
                                    Button(enabled = !busy, onClick = { selected = report.str("clubId") }) { Text("Open club") }
                                    OutlinedButton(enabled = !busy, onClick = { submit(writes.update(report.reference, mapOf("status" to "resolved")), "Report resolved") }) { Text("Resolve report") }
                                }
                            }
                        }
                    }
                } else if (tab in listOf("Review", "All clubs") && !platform) {
                    Text("Platform admin access required.", Modifier.padding(20.dp))
                    TextButton(onClick = { tab = "Discover" }) { Text("Discover clubs") }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Text(if (tab == "Review") "Club approval queue" else if (tab == "Hosted") "Your club applications" else "Find your community",
                                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text("Discover student communities, host a club and organize campus events.")
                            if (tab == "Discover" || tab == "Hosted") {
                                Button(onClick = { create = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Apply to host a club") }
                            }
                            OutlinedTextField(search, { search = it }, label = { Text("Search name, campus or category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            LoadStatus(rows, "No clubs in this section.")
                        }
                        val filtered = rows.docs.filter {
                            search.isBlank() || listOf("name","campus","category","description").any { field -> it.str(field).contains(search, true) }
                        }.sortedBy { it.str("name").lowercase(Locale.ROOT) }
                        if (filtered.isEmpty() && rows.docs.isNotEmpty()) item { Text("No matching clubs.") }
                        items(filtered, key = { it.id }) { club ->
                            Card(onClick = { selected = club.id }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(club.str("name"), style = MaterialTheme.typography.titleLarge)
                                    Text(club.str("category") + " · " + club.str("campus"))
                                    Text(club.str("description"), maxLines = 3)
                                    Text(club.label("status") + " · " + club.label("joinPolicy"), color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        if (rows.docs.size == 100) item { Text("Showing up to 100 clubs. Narrower server-side search is planned.") }
                    }
                }
            }
        }
    }
    if (create) ClubForm(null, false, { create = false }) { values ->
        create = false
        submit(writes.createClub(clubs.document(), values), "Application submitted for platform review.")
        tab = "Hosted"
    }
}

@Composable private fun LoadStatus(rows: ClubRows, empty: String) {
    if (rows.loading) CircularProgressIndicator(Modifier.size(28.dp))
    else if (rows.error != null) Text(rows.error, color = MaterialTheme.colorScheme.error)
    else if (rows.docs.isEmpty()) Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun ClubWorkspace(ref: DocumentReference, uid: String, displayName: String, platform: Boolean,
    writes: ClubWrites, db: FirebaseFirestore, busy: Boolean, submit: (Task<Void>, String) -> Unit) {
    val current = observeDoc(ref)
    val club = current.doc
    val memberRef = remember(ref, uid) { ref.collection("clubMembers").document(uid) }
    val membership = observeDoc(memberRef)
    val member = membership.doc
    val owner = club.str("ownerUid") == uid
    val active = club.str("status") == "active"
    val role = if (member.str("status") == "active") member.str("role") else ""
    val manager = platform || owner || role == "admin"
    val staff = manager || role == "moderator"
    val joined = owner || role.isNotBlank()
    val content = platform || (active && joined)
    var memberFilter by remember(ref) { mutableStateOf("All") }
    var memberSearch by remember(ref) { mutableStateOf("") }
    val members = observeRows(remember(ref, manager, memberFilter) {
        if (!manager) null else if (memberFilter == "All") ref.collection("clubMembers").limit(200)
        else ref.collection("clubMembers").whereEqualTo("status", memberFilter.lowercase(Locale.ROOT)).limit(200)
    })
    val posts = observeRows(remember(ref, content) { if (content) ref.collection("posts").orderBy("createdAt", Query.Direction.DESCENDING).limit(100) else null })
    var panel by remember(ref) { mutableStateOf("Overview") }
    val discussion = observeRows(remember(ref, content, panel) {
        if (content && panel == "Discussion") ref.collection("discussion").orderBy("createdAt", Query.Direction.DESCENDING).limit(100) else null
    })
    val resources = observeRows(remember(ref, content, panel) {
        if (content && panel == "Resources") ref.collection("resources").orderBy("createdAt", Query.Direction.DESCENDING).limit(100) else null
    })
    val ledger = observeRows(remember(ref, manager, panel) {
        if (manager && panel == "Finance") ref.collection("ledger").orderBy("createdAt", Query.Direction.DESCENDING).limit(200) else null
    })
    val insightMembers = observeRows(remember(ref, manager, panel) {
        if (manager && panel == "Insights") ref.collection("clubMembers").limit(200) else null
    })
    var financeForm by remember(ref) { mutableStateOf(false) }
    var membershipCard by remember(ref) { mutableStateOf(false) }
    var resourceForm by remember(ref) { mutableStateOf(false) }
    var editingResource by remember(ref) { mutableStateOf<DocumentSnapshot?>(null) }
    var upcomingOnly by remember(ref) { mutableStateOf(true) }
    var discussionText by remember(ref) { mutableStateOf("") }
    var edit by remember(ref) { mutableStateOf(false) }
    var report by remember(ref) { mutableStateOf(false) }
    var postKind by remember(ref) { mutableStateOf<String?>(null) }
    var editingPost by remember(ref) { mutableStateOf<DocumentSnapshot?>(null) }
    var review by remember(ref) { mutableStateOf<String?>(null) }
    var confirm by remember(ref) { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var memberAction by remember(ref) { mutableStateOf<DocumentSnapshot?>(null) }
    val ask: (String, () -> Unit) -> Unit = { text, action -> confirm = text to action }
    if (current.loading) { CircularProgressIndicator(Modifier.padding(24.dp)); return }
    if (current.error != null || club == null || !club.exists()) {
        Text(current.error ?: "Club unavailable.", Modifier.padding(20.dp)); return
    }
    val panels = listOf("Overview") + (if (content) listOf("Announcements", "Events", "Resources", "Discussion") else emptyList()) + (if (manager) listOf("Members", "Finance", "Insights") else emptyList())
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = panels.indexOf(panel).coerceAtLeast(0), edgePadding = 8.dp) {
            panels.forEach { name -> Tab(selected = name == panel, onClick = { panel = name }, text = { Text(name) }) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(club.str("name"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(club.str("category") + " · " + club.str("campus"))
                Text(club.label("status") + " · " + if (owner) "Owner" else if (platform) "Platform admin" else if (joined) member.label("role") else member.label("status").ifBlank { "Visitor" },
                    color = MaterialTheme.colorScheme.primary)
            }
            if (panel == "Overview" || panel !in panels) {
                item {
                    Text(club.str("description"))
                    Text("Membership: " + club.label("joinPolicy"))
                    if (active && joined) OutlinedButton(onClick = { membershipCard = true }) { Text("Digital membership card") }
                    if ((owner || platform) && club.str("reviewNote").isNotBlank()) Text("Review note: " + club.str("reviewNote"))
                    if (active && !owner && !membership.loading && membership.error == null) {
                        when (member.str("status")) {
                            "", "left" -> Button(enabled = !busy, onClick = {
                                submit(writes.join(memberRef, member?.exists() == true, displayName, club.str("joinPolicy") == "open"), "Membership updated.")
                            }) { Text(if (club.str("joinPolicy") == "open") "Join club" else "Request membership") }
                            "pending", "active" -> OutlinedButton(enabled = !busy, onClick = {
                                ask("Leave club or withdraw your request? Your role will be lost.") {
                                    submit(writes.update(memberRef, mapOf("status" to "left", "role" to "member")), "Membership withdrawn.")
                                }
                            }) { Text(if (joined) "Leave club" else "Withdraw request") }
                            else -> Text("Membership: " + member.label("status") + ". Contact club staff to request reinstatement.")
                        }
                    }
                    if (membership.error != null) Text(membership.error, color = MaterialTheme.colorScheme.error)
                    if (active && !owner) TextButton(onClick = { report = true }, enabled = !busy) { Text("Report club") }
                    if ((owner && club.str("status") in listOf("pending","rejected","active")) || (active && role == "admin")) {
                        OutlinedButton(onClick = { edit = true }, enabled = !busy) { Text(if (club.str("status") == "rejected") "Edit and resubmit" else "Edit club settings") }
                    }
                    if (owner && active) OutlinedButton(enabled = !busy, onClick = {
                        ask("Archive this club? Only a platform admin can restore it.") {
                            submit(writes.update(ref, mapOf("status" to "archived")), "Club archived.")
                        }
                    }) { Text("Archive club") }
                    if (platform) {
                        Text("Platform moderation", style = MaterialTheme.typography.titleMedium)
                        val statuses = when (club.str("status")) {
                            "pending" -> listOf("active", "rejected")
                            "active" -> listOf("suspended", "archived")
                            "suspended", "archived" -> listOf("active")
                            else -> emptyList()
                        }
                        statuses.forEach { status ->
                            Button(enabled = !busy, onClick = { review = status }) {
                                Text(when (status) { "active" -> if (club.str("status") == "pending") "Approve club" else "Restore club"; "rejected" -> "Reject application"; "suspended" -> "Suspend club"; else -> "Archive club" })
                            }
                        }
                    }
                }
            }
            if (panel == "Members" && manager) {
                item {
                    Text("Membership management", style = MaterialTheme.typography.titleLarge)
                    Text("Owner: " + club.str("ownerUid"), style = MaterialTheme.typography.bodySmall)
                    Text("Loaded records: " + members.docs.size + " · Owner is managed separately")
                    OutlinedTextField(memberSearch, { memberSearch = it }, label = { Text("Find member by name or ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("All", "Pending", "Active", "Banned", "Removed", "Rejected", "Left")) { state ->
                            FilterChip(selected = memberFilter == state, onClick = { memberFilter = state }, label = { Text(state) })
                        }
                    }
                    LoadStatus(members, "No member applications yet.")
                }
                items(members.docs.filter { it.str("displayName").contains(memberSearch, true) || it.id.contains(memberSearch, true) }.sortedBy { if (it.str("status") == "pending") 0 else 1 }, key = { it.id }) { m ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(m.str("displayName"), fontWeight = FontWeight.Bold)
                            Text(m.label("role") + " · " + m.label("status"))
                            Text(m.id, style = MaterialTheme.typography.bodySmall)
                            if (active && m.id != uid && (platform || owner || (m.str("role") == "member" && m.str("status") != "banned"))) {
                                OutlinedButton(enabled = !busy, onClick = { memberAction = m }) { Text("Manage member") }
                            }
                        }
                    }
                }
            }
            if (panel == "Insights" && manager) {
                item {
                    Text("Club insights", style = MaterialTheme.typography.titleLarge)
                    Text("Statistics from loaded records, not lifetime analytics.")
                    LoadStatus(insightMembers, "No membership records.")
                    Text("Active members (excluding owner): " + insightMembers.docs.count { it.str("status") == "active" })
                    Text("Pending applications: " + insightMembers.docs.count { it.str("status") == "pending" })
                    Text("Published announcements: " + posts.docs.count { it.str("kind") == "announcement" && it.str("status") == "published" })
                    Text("Upcoming events: " + posts.docs.count { it.str("kind") == "event" && it.str("status") == "published" && it.getTimestamp("startsAt")?.toDate()?.after(Date()) == true })
                    Text("Limits: 200 membership records and 100 posts. Inactive club content may be unavailable.")
                }
            }
            if (panel == "Finance" && manager) {
                val validEntries = ledger.docs.filter { it.getBoolean("voided") != true }
                val income = validEntries.filter { it.str("kind") == "income" }.sumOf { it.getLong("paise") ?: 0L }
                val expense = validEntries.filter { it.str("kind") == "expense" }.sumOf { it.getLong("paise") ?: 0L }
                item {
                    Text("Club budget ledger", style = MaterialTheme.typography.titleLarge)
                    Text("Income " + rupees(income) + "  ·  Expenses " + rupees(expense))
                    Text("Net recorded: " + rupees(income - expense), fontWeight = FontWeight.Bold)
                    Text("Totals cover up to 200 loaded entries. No payments are processed.")
                    if (active) Button(enabled = !busy, onClick = { financeForm = true }) { Text("Record transaction") }
                    LoadStatus(ledger, "No ledger entries.")
                }
                items(ledger.docs, key = { it.id }) { entry ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(entry.str("title"), fontWeight = FontWeight.Bold)
                            Text(entry.label("kind") + " · " + rupees(entry.getLong("paise") ?: 0L))
                            Text(entry.str("note"))
                            if (entry.getBoolean("voided") == true) Text("Voided")
                            else if (active) TextButton(enabled = !busy, onClick = {
                                ask("Void this entry? It will remain in the record.") {
                                    submit(writes.update(entry.reference, mapOf("voided" to true)), "Entry voided.")
                                }
                            }) { Text("Void entry") }
                        }
                    }
                }
            }
            if (panel == "Resources" && content) {
                item {
                    Text("Club resource library", style = MaterialTheme.typography.titleLarge)
                    Text("Study notes, slides, recordings and useful links. External links may require separate access.")
                    if (active && staff) Button(enabled = !busy, onClick = { editingResource = null; resourceForm = true }) { Text("Add resource") }
                    LoadStatus(resources.copy(docs = resources.docs.filter { it.str("status") == "published" }), "No resources yet.")
                }
                items(resources.docs.filter { it.str("status") == "published" }, key = { it.id }) { resource ->
                    val context = LocalContext.current
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(resource.str("title"), style = MaterialTheme.typography.titleLarge)
                            Text(resource.str("description"))
                            val link = resource.str("url")
                            Text(link, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = {
                                val uri = android.net.Uri.parse(link)
                                if (uri.scheme == "https" && !uri.host.isNullOrBlank()) {
                                    try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) }
                                    catch (_: android.content.ActivityNotFoundException) { android.widget.Toast.makeText(context, "No browser available", android.widget.Toast.LENGTH_SHORT).show() }
                                }
                            }) { Text("Open external link") }
                            if (active && staff && (manager || resource.str("authorUid") == uid)) {
                                TextButton(enabled = !busy, onClick = { editingResource = resource; resourceForm = true }) { Text("Edit resource") }
                                TextButton(enabled = !busy, onClick = {
                                    ask("Archive this resource?") { submit(writes.update(resource.reference, mapOf("status" to "archived")), "Resource archived.") }
                                }) { Text("Archive resource") }
                            }
                        }
                    }
                }
            }
            if (panel == "Discussion" && content) {
                item {
                    Text("Members-only discussion", style = MaterialTheme.typography.titleLarge)
                    if (active && joined) {
                        OutlinedTextField(discussionText, { discussionText = it.take(2000) }, label = { Text("Write a message") }, modifier = Modifier.fillMaxWidth())
                        Button(enabled = !busy && discussionText.isNotBlank(), onClick = {
                            val body = discussionText.trim()
                            discussionText = ""
                            submit(ref.collection("discussion").document().set(writes.stamp() + mapOf(
                                "authorUid" to uid, "displayName" to displayName, "body" to body,
                                "hidden" to false, "createdAt" to FieldValue.serverTimestamp())), "Message posted.")
                        }) { Text("Send") }
                    }
                    LoadStatus(discussion, "No messages yet.")
                }
                items(discussion.docs, key = { it.id }) { msg ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(msg.str("displayName"), fontWeight = FontWeight.Bold)
                            Text(if (msg.getBoolean("hidden") == true) "Message removed by a moderator." else msg.str("body"))
                            if (active && staff && msg.getBoolean("hidden") != true) {
                                TextButton(enabled = !busy, onClick = {
                                    ask("Remove this message from the club discussion?") {
                                        submit(writes.update(msg.reference, mapOf("hidden" to true, "body" to "")), "Message removed.")
                                    }
                                }) { Text("Remove message") }
                            }
                        }
                    }
                }
            }
            if (panel in listOf("Announcements", "Events") && content) {
                val kind = if (panel == "Events") "event" else "announcement"
                val matching = posts.docs.filter { it.str("kind") == kind }
                val visiblePosts = if (kind == "event" && upcomingOnly) matching.filter {
                    it.str("status") == "published" && it.getTimestamp("startsAt")?.toDate()?.after(Date()) == true
                }.sortedBy { it.getTimestamp("startsAt")?.seconds ?: Long.MAX_VALUE } else matching
                item {
                    if (kind == "event") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = upcomingOnly, onClick = { upcomingOnly = true }, label = { Text("Upcoming") })
                        FilterChip(selected = !upcomingOnly, onClick = { upcomingOnly = false }, label = { Text("All events") })
                    }
                    if (active && staff) Button(enabled = !busy, onClick = { editingPost = null; postKind = kind }) { Text(if (kind == "event") "Create event" else "Publish announcement") }
                    LoadStatus(posts.copy(docs = visiblePosts), "No " + panel.lowercase() + " yet.")
                }
                items(visiblePosts, key = { it.id }) { post ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(post.str("title"), style = MaterialTheme.typography.titleLarge)
                            Text(post.str("body"))
                            if (kind == "event") {
                                Text(post.getTimestamp("startsAt")?.toDate()?.let { dateFormat().format(it) } ?: "", fontWeight = FontWeight.Medium)
                                Text("Venue: " + post.str("venue"))
                            }
                            Text(post.label("status"), color = MaterialTheme.colorScheme.primary)
                            if (kind == "event") EventRsvp(post, uid, displayName, active && joined, staff, active, busy, submit)
                            if (active && staff && post.str("status") == "published" && (manager || post.str("authorUid") == uid)) {
                                OutlinedButton(enabled = !busy, onClick = { editingPost = post; postKind = kind }) { Text("Edit") }
                                TextButton(enabled = !busy, onClick = {
                                    ask("Cancel this " + kind + "?") { submit(writes.update(post.reference, mapOf("status" to "cancelled")), "Content cancelled.") }
                                }) { Text("Cancel " + kind) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (membershipCard && active && joined) MembershipCard(ref.id, club.str("name"), uid, displayName, if (owner) "Owner" else role) { membershipCard = false }
    if (financeForm) FinanceForm({ financeForm = false }) { values ->
        financeForm = false
        submit(ref.collection("ledger").document().set(values + writes.stamp() + mapOf(
            "authorUid" to uid, "createdAt" to FieldValue.serverTimestamp(), "voided" to false)), "Ledger entry recorded.")
    }
    if (resourceForm) ResourceForm(editingResource, { resourceForm = false; editingResource = null }) { values ->
        val existing = editingResource
        resourceForm = false; editingResource = null
        if (existing == null) submit(ref.collection("resources").document().set(values + writes.stamp() + mapOf("authorUid" to uid, "status" to "published", "createdAt" to FieldValue.serverTimestamp())), "Resource added.")
        else submit(writes.update(existing.reference, values), "Resource updated.")
    }
    if (edit) ClubForm(club, active, { edit = false }) { values ->
        edit = false
        val data = if (active) values.filterKeys { it in listOf("description", "joinPolicy") } else values + ("status" to "pending")
        submit(writes.update(ref, data), "Club settings saved.")
    }
    if (report) TextEntry("Report club", "Reason (10–1000 characters)", 10, 1000, { report = false }) { reason ->
        report = false
        submit(db.collection("clubReports").document().set(writes.stamp() + mapOf("clubId" to ref.id, "reporterUid" to uid,
            "reason" to reason, "status" to "open", "createdAt" to FieldValue.serverTimestamp())), "Report submitted privately.")
    }
    review?.let { status ->
        TextEntry("Change status to " + status, "Review note (required)", 3, 300, { review = null }) { note ->
            review = null
            submit(writes.update(ref, mapOf("status" to status, "reviewNote" to note)), "Club moderation updated.")
        }
    }
    postKind?.let { kind ->
        PostForm(kind, editingPost, { postKind = null; editingPost = null }) { values ->
            val existing = editingPost
            postKind = null; editingPost = null
            val data = values.filterValues { it != null }.mapValues { it.value!! }
            if (existing == null) submit(writes.post(ref.collection("posts").document(), values), "Published.")
            else submit(writes.update(existing.reference, data), "Content updated.")
        }
    }
    memberAction?.let { m ->
        val state = m.str("status")
        val options = mutableListOf<Triple<String, String, String>>()
        if (state == "pending") options.addAll(listOf(Triple("Approve", "active","member"), Triple("Reject","rejected","member")))
        if (state == "active") {
            options.add(Triple("Remove","removed","member"))
            options.add(Triple("Ban","banned","member"))
            if (owner || platform) listOf("member","moderator","admin").filter { it != m.str("role") }.forEach {
                options.add(Triple("Set role: " + it, "active", it))
            }
        }
        if (state in listOf("rejected","removed","banned")) options.add(Triple("Reinstate","active","member"))
        AlertDialog(onDismissRequest = { memberAction = null }, title = { Text("Manage " + m.str("displayName")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                if (options.isEmpty()) Text("No actions for this membership status.")
                options.forEach { (label, status, roleName) ->
                    TextButton(enabled = !busy, onClick = {
                        memberAction = null
                        ask(label + " — " + m.str("displayName") + "?") {
                            submit(writes.update(m.reference, mapOf("status" to status, "role" to roleName)), "Member updated.")
                        }
                    }) { Text(label) }
                }
            } }, confirmButton = { TextButton(onClick = { memberAction = null }) { Text("Close") } })
    }
    confirm?.let { (message, action) ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Confirm action") }, text = { Text(message) },
            confirmButton = { Button(onClick = { confirm = null; action() }, enabled = !busy) { Text("Confirm") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } })
    }
}

@Composable private fun ClubForm(existing: DocumentSnapshot?, active: Boolean, dismiss: () -> Unit, save: (Map<String, Any>) -> Unit) {
    var name by remember { mutableStateOf(existing.str("name")) }
    var description by remember { mutableStateOf(existing.str("description")) }
    var category by remember { mutableStateOf(existing.str("category")) }
    var campus by remember { mutableStateOf(existing.str("campus")) }
    var open by remember { mutableStateOf(existing.str("joinPolicy") == "open") }
    val valid = name.trim().length in 3..80 && description.trim().length in 10..1200 && category.trim().length in 2..40 && campus.trim().length in 2..100
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (existing == null) "Host a club" else "Club settings") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(80) }, label = { Text("Club name") }, enabled = !active, singleLine = true)
            OutlinedTextField(category, { category = it.take(40) }, label = { Text("Category") }, enabled = !active, singleLine = true)
            OutlinedTextField(campus, { campus = it.take(100) }, label = { Text("College / campus") }, enabled = !active, singleLine = true)
            OutlinedTextField(description, { description = it.take(1200) }, label = { Text("Description") }, minLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Switch(checked = open, onCheckedChange = { open = it }); Text(if (open) "Anyone can join after club approval" else "Membership requires club approval") }
            Text("New clubs require platform approval. Approved club names and campuses are locked to prevent impersonation.")
        } },
        confirmButton = { Button(enabled = valid, onClick = { save(mapOf("name" to name.trim(), "description" to description.trim(),
            "category" to category.trim(), "campus" to campus.trim(), "joinPolicy" to if (open) "open" else "approval")) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

private fun dateFormat() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
private fun parseDate(value: String): Date? = try { dateFormat().parse(value)?.takeIf { dateFormat().format(it) == value } } catch (_: Exception) { null }

@Composable private fun PostForm(kind: String, existing: DocumentSnapshot?, dismiss: () -> Unit, save: (Map<String, Any?>) -> Unit) {
    var title by remember { mutableStateOf(existing.str("title")) }
    var body by remember { mutableStateOf(existing.str("body")) }
    var venue by remember { mutableStateOf(existing.str("venue")) }
    var time by remember { mutableStateOf(existing?.getTimestamp("startsAt")?.toDate()?.let { dateFormat().format(it) }.orEmpty()) }
    val date = if (kind == "event") parseDate(time) else null
    val valid = title.trim().length in 3..120 && body.isNotBlank() && (kind != "event" || (venue.isNotBlank() && date != null && date.after(Date())))
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (existing == null) "New " + kind else "Edit " + kind) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") })
            OutlinedTextField(body, { body = it.take(2000) }, label = { Text("Details") }, minLines = 3)
            if (kind == "event") {
                OutlinedTextField(venue, { venue = it.take(200) }, label = { Text("Venue or meeting link") })
                OutlinedTextField(time, { time = it.take(16) }, label = { Text("YYYY-MM-DD HH:mm") }, singleLine = true)
                Text("Enter the time in your device's local timezone. Events must be in the future.", style = MaterialTheme.typography.bodySmall)
            }
        } }, confirmButton = { Button(enabled = valid, onClick = { save(mapOf("kind" to kind, "title" to title.trim(), "body" to body.trim(),
            "venue" to if (kind == "event") venue.trim() else "", "startsAt" to date?.let { Timestamp(it) })) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable private fun TextEntry(title: String, label: String, min: Int, max: Int, dismiss: () -> Unit, save: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it.take(max) }, label = { Text(label) }, minLines = 3) },
        confirmButton = { Button(enabled = text.trim().length in min..max, onClick = { save(text.trim()) }) { Text("Submit") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable private fun EventRsvp(post: DocumentSnapshot, uid: String, displayName: String, joined: Boolean, staff: Boolean, active: Boolean, busy: Boolean,
    submit: (Task<Void>, String) -> Unit) {
    val ref = remember(post.reference, uid) { post.reference.collection("rsvps").document(uid) }
    val rsvp = observeDoc(ref)
    var show by remember(post.id) { mutableStateOf(false) }
    val attendees = observeRows(remember(post.reference, staff, show) { if (staff && show) post.reference.collection("rsvps").limit(200) else null })
    val attendance = observeRows(remember(post.reference, staff, show) { if (staff && show) post.reference.collection("attendance").limit(200) else null })
    val ownAttendance = observeDoc(remember(post.reference, uid, joined) { if (joined) post.reference.collection("attendance").document(uid) else null })
    val started = post.getTimestamp("startsAt")?.toDate()?.let { !it.after(Date()) } == true
    val open = post.str("status") == "published" && !started
    if (ownAttendance.doc?.exists() == true) Text("Attendance: " + ownAttendance.doc.label("status"))
    if (joined && open && !rsvp.loading && rsvp.error == null) {
        val going = rsvp.doc?.exists() == true
        OutlinedButton(enabled = !busy, onClick = {
            val task = if (going) ref.delete() else ref.set(mapOf("uid" to uid, "displayName" to displayName, "createdAt" to FieldValue.serverTimestamp()))
            submit(task, if (going) "RSVP cancelled." else "RSVP confirmed.")
        }) { Text(if (going) "Cancel RSVP" else "RSVP · I'm going") }
    }
    val clubId = post.reference.parent.parent?.id.orEmpty()
    var scanUid by remember(post.id) { mutableStateOf<String?>(null) }
    var scanError by remember(post.id) { mutableStateOf("") }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents
        if (raw != null) {
            val parts = raw.split('|')
            if (parts.size == 3 && parts[0] == "UNILINK-CLUB-V1" && parts[1] == clubId &&
                parts[2].length in 1..128 && parts[2].none { it == '/' || it == '|' } && parts[2] !in listOf(".", "..")) {
                scanUid = parts[2]; scanError = ""
            } else scanError = "Not a valid membership card for this club."
        }
    }
    val scanned = observeDoc(remember(post.reference, scanUid) { scanUid?.let { post.reference.collection("rsvps").document(it) } })
    if (staff && active && started && post.str("status") == "published") {
        OutlinedButton(enabled = !busy, onClick = {
            scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Scan club membership card").setBeepEnabled(false))
        }) { Text("Scan member QR") }
        if (scanError.isNotBlank()) Text(scanError, color = MaterialTheme.colorScheme.error)
        scanUid?.let { attendeeUid ->
            AlertDialog(onDismissRequest = { scanUid = null }, title = { Text("Confirm check-in") },
                text = { Text(if (scanned.loading) "Checking RSVP…" else if (scanned.doc?.exists() == true)
                    "Registered attendee: " + scanned.doc.str("displayName") + ". Confirm identity in person; QR codes can be copied."
                    else "No accessible RSVP for this member.") },
                confirmButton = { Button(enabled = !busy && scanned.doc?.exists() == true, onClick = {
                    scanUid = null
                    submit(post.reference.collection("attendance").document(attendeeUid).set(mapOf(
                        "uid" to attendeeUid, "status" to "present", "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp())), "Check-in recorded.")
                }) { Text("Mark present") } }, dismissButton = { TextButton(onClick = { scanUid = null }) { Text("Cancel") } })
        }
    }
    if (staff) {
        TextButton(onClick = { show = !show }) { Text(if (show) "Hide attendee list" else "View RSVPs") }
        if (show) {
            LoadStatus(attendees, "No RSVPs yet.")
            Text("Registered (loaded): " + attendees.docs.size)
            Text("Present (loaded): " + attendance.docs.count { it.str("status") == "present" })
            attendees.docs.forEach { attendee ->
                val recorded = attendance.docs.firstOrNull { it.id == attendee.id }
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(attendee.str("displayName") + " · " + recorded.label("status").ifBlank { "Not marked" })
                    if (active && started && post.str("status") == "published") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("present", "absent").forEach { status ->
                                TextButton(enabled = !busy && recorded.str("status") != status, onClick = {
                                    submit(post.reference.collection("attendance").document(attendee.id).set(mapOf(
                                        "uid" to attendee.id, "status" to status, "updatedBy" to uid, "updatedAt" to FieldValue.serverTimestamp())), "Attendance saved.")
                                }) { Text(status.replaceFirstChar { it.uppercase() }) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun ResourceForm(existing: DocumentSnapshot?, dismiss: () -> Unit, save: (Map<String, Any>) -> Unit) {
    var title by remember { mutableStateOf(existing.str("title")) }
    var description by remember { mutableStateOf(existing.str("description")) }
    var url by remember { mutableStateOf(existing.str("url")) }
    val uri = android.net.Uri.parse(url.trim())
    val valid = title.trim().length in 3..120 && uri.scheme == "https" && !uri.host.isNullOrBlank() && !url.trim().any { it.isWhitespace() }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (existing == null) "Add resource" else "Edit resource") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") })
            OutlinedTextField(description, { description = it.take(500) }, label = { Text("Description") })
            OutlinedTextField(url, { url = it.take(1500) }, label = { Text("HTTPS link") })
            Text("Only share links you are authorized to distribute. Files remain hosted by the external provider.")
        } }, confirmButton = { Button(enabled = valid, onClick = { save(mapOf("title" to title.trim(), "description" to description.trim(), "url" to url.trim())) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

private fun rupees(paise: Long): String = java.text.NumberFormat.getCurrencyInstance(Locale("en", "IN")).format(java.math.BigDecimal.valueOf(paise, 2))

@Composable private fun FinanceForm(dismiss: () -> Unit, save: (Map<String, Any>) -> Unit) {
    var kind by remember { mutableStateOf("expense") }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val paise = try { java.math.BigDecimal(amount.trim()).movePointRight(2).longValueExact() } catch (_: Exception) { 0L }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Record club transaction") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = kind == "income", onClick = { kind = "income" }, label = { Text("Income") })
                FilterChip(selected = kind == "expense", onClick = { kind = "expense" }, label = { Text("Expense") })
            }
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Purpose") })
            OutlinedTextField(amount, { amount = it.take(12) }, label = { Text("Amount (INR)") }, singleLine = true)
            OutlinedTextField(note, { note = it.take(500) }, label = { Text("Reference or note (no bank details)") })
        } }, confirmButton = { Button(enabled = title.trim().length in 3..120 && paise in 1L..100000000L,
            onClick = { save(mapOf("kind" to kind, "title" to title.trim(), "paise" to paise, "note" to note.trim())) }) { Text("Record") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable private fun MembershipCard(clubId: String, clubName: String, uid: String, name: String, role: String, dismiss: () -> Unit) {
    val bitmap = remember(clubId, uid) {
        try {
            val matrix = QRCodeWriter().encode("UNILINK-CLUB-V1|" + clubId + "|" + uid, BarcodeFormat.QR_CODE, 420, 420)
            val pixels = IntArray(420 * 420) { index -> if ((matrix as com.google.zxing.common.BitMatrix).get(index % 420, index / 420)) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
            android.graphics.Bitmap.createBitmap(pixels, 420, 420, android.graphics.Bitmap.Config.ARGB_8888)
        } catch (_: Exception) { null }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Membership card") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(clubName, style = MaterialTheme.typography.titleLarge)
            Text(name, fontWeight = FontWeight.Bold)
            Text(role.replaceFirstChar { it.uppercase() })
            if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "Club membership QR code", modifier = Modifier.fillMaxWidth().aspectRatio(1f))
            else Text("QR unavailable")
            Text("For staff-assisted check-in. Contains your club and account ID; do not share publicly. Not an official university ID or proof of identity.")
        } }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } })
}
