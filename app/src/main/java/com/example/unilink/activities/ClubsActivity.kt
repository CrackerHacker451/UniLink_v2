package com.example.unilink.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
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
        ThemeUtils.applyTheme(this)
        val dark = ThemeUtils.getSelectedTheme(this) != "Light"
        setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme(
                primary = Color(0xFF67E8F9), onPrimary = Color(0xFF073344),
                primaryContainer = Color(0xFF113A4B), onPrimaryContainer = Color(0xFFA5F3FC),
                secondary = Color(0xFFC4B5FD), secondaryContainer = Color(0xFF312650),
                onSecondaryContainer = Color(0xFFE9D5FF), background = Color(0xFF080F1E),
                surface = Color(0xFF101B2C), onSurface = Color(0xFFEAF1FC),
                surfaceVariant = Color(0xFF1B2A40), onSurfaceVariant = Color(0xFFB6C6DB),
                outline = Color(0xFF53647B), outlineVariant = Color(0xFF293A50)
            ) else lightColorScheme(primary = Color(0xFF087B90), secondary = Color(0xFF6552A8),
                background = Color(0xFFF5F7FC), surface = Color.White, surfaceVariant = Color(0xFFE7EEF7))) {
                ClubsHub(intent.getBooleanExtra("adminMode", false)) { finish() }
            }
        }
    }
}

private data class ClubRows(val docs: List<DocumentSnapshot> = emptyList(), val loading: Boolean = true, val error: String? = null, val cached: Boolean = false, val retry: () -> Unit = {})
private data class ClubDoc(val doc: DocumentSnapshot? = null, val loading: Boolean = true, val error: String? = null, val cached: Boolean = false, val retry: () -> Unit = {})
private fun clubError(error: Throwable?): String = when ((error as? FirebaseFirestoreException)?.code) {
    FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Access denied. Check your membership or ask the app administrator to deploy the current Clubs rules."
    FirebaseFirestoreException.Code.FAILED_PRECONDITION -> "This section is not ready. The app administrator should check the Firestore indexes."
    FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> "Connection unavailable. Check your internet and retry."
    FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Your session expired. Sign in again."
    else -> "Could not complete this action. Please try again."
}
private fun DocumentSnapshot?.str(key: String): String = this?.getString(key).orEmpty()
private fun DocumentSnapshot?.label(key: String): String = str(key).replace('_', ' ').replaceFirstChar { it.uppercase() }

@Composable private fun observeRows(query: Query?): ClubRows {
    var attempt by remember(query) { mutableIntStateOf(0) }
    var state by remember(query, attempt) { mutableStateOf(ClubRows(loading = query != null)) }
    DisposableEffect(query, attempt) {
        val listener = query?.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            state = if (error != null) {
                android.util.Log.w("CampusClubs", "Query failed", error)
                ClubRows(loading = false, error = clubError(error))
            } else ClubRows(snapshot?.documents.orEmpty(), false, cached = snapshot?.metadata?.isFromCache == true)
        }
        onDispose { listener?.remove() }
    }
    return state.copy(retry = { attempt++ })
}

@Composable private fun observeDoc(ref: DocumentReference?): ClubDoc {
    var attempt by remember(ref) { mutableIntStateOf(0) }
    var state by remember(ref, attempt) { mutableStateOf(ClubDoc(loading = ref != null)) }
    DisposableEffect(ref, attempt) {
        val listener = ref?.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            state = if (error != null) {
                android.util.Log.w("CampusClubs", "Document failed", error)
                ClubDoc(loading = false, error = clubError(error))
            } else ClubDoc(snapshot, false, cached = snapshot?.metadata?.isFromCache == true)
        }
        onDispose { listener?.remove() }
    }
    return state.copy(retry = { attempt++ })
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
    var tab by rememberSaveable(uid) { mutableStateOf(if (adminMode) "Review" else "Discover") }
    var selected by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    var search by rememberSaveable(uid) { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    val context = LocalContext.current
    var busy by remember(uid) { mutableStateOf(false) }
    var failed by remember(uid) { mutableStateOf(false) }
    val submit: (Task<Void>, String) -> Unit = { task, success ->
        busy = true
        failed = false
        feedback = "Saving…"
        task.addOnCompleteListener {
            busy = false
            failed = !it.isSuccessful
            if (!it.isSuccessful) {
                android.util.Log.w("CampusClubs", "Write failed", it.exception)
                android.widget.Toast.makeText(context, clubError(it.exception), android.widget.Toast.LENGTH_LONG).show()
            }
            feedback = if (it.isSuccessful) success else clubError(it.exception)
        }
    }
    LaunchedEffect(busy) {
        if (busy) {
            kotlinx.coroutines.delay(10000)
            if (busy) feedback = "Waiting for Firebase confirmation. Keep your internet connected; do not submit again."
        }
    }
    val query = remember(tab, uid, platform, selected) {
        if (selected != null) null else when (tab) {
            "Hosted" -> clubs.whereEqualTo("ownerUid", uid).limit(100)
            "Joined", "Reports" -> null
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
    var adminMenu by remember { mutableStateOf(false) }
    BackHandler { if (selected != null) selected = null else onExit() }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Column { Text(if (selected == null) "Campus Clubs" else "Club workspace", fontWeight = FontWeight.Bold); Text("NEWTON'S LOBBY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) } },
                navigationIcon = { IconButton(onClick = { if (selected != null) selected = null else onExit() }) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
                actions = {
                    if (selected == null && platform) {
                        Box {
                            IconButton(onClick = { adminMenu = true }) { Icon(Icons.Default.AdminPanelSettings, "Platform administration") }
                            DropdownMenu(expanded = adminMenu, onDismissRequest = { adminMenu = false }) {
                                listOf("Review", "All clubs", "Reports").forEach { name ->
                                    DropdownMenuItem(text = { Text(name) }, leadingIcon = { Icon(sectionIcon(name), null) },
                                        onClick = { tab = name; search = ""; adminMenu = false })
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
        bottomBar = {
            if (selected == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                listOf("Discover", "Joined", "Hosted").forEach { name ->
                    NavigationBarItem(selected = tab == name, onClick = { tab = name; search = "" },
                        icon = { Icon(sectionIcon(name), null) },
                        label = { Text(if (name == "Hosted") "My clubs" else name) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer))
                }
            }
        },
        floatingActionButton = {
            if (selected == null && tab in listOf("Discover", "Hosted") && !busy) ExtendedFloatingActionButton(
                onClick = { create = true }, icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Host a club") }, containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary)
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (feedback.isNotBlank()) {
                Surface(color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (failed) Icons.Default.ErrorOutline else if (busy) Icons.Default.Schedule else Icons.Default.CheckCircle, contentDescription = null)
                        Text(feedback, modifier = Modifier.weight(1f).padding(10.dp), style = MaterialTheme.typography.bodySmall)
                        if (!busy) IconButton(onClick = { feedback = "" }) { Icon(Icons.Default.Close, contentDescription = "Dismiss") }
                    }
                }
            }
            val selectedId = selected
            if (selectedId != null) {
                ClubWorkspace(clubs.document(selectedId), uid, displayName, platform, writes, db, busy, submit)
            } else {
                if (tab == "Joined") {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item { Text("Your memberships", style = MaterialTheme.typography.headlineSmall); LoadStatus(joinedRows, "You have not joined a club yet.") }
                        items(joinedRows.docs, key = { it.reference.path }) { membership ->
                            val parent = membership.reference.parent.parent
                            val club = observeDoc(parent)
                            if (club.doc?.exists() == true && parent != null) {
                                ClubDirectoryCard(club.doc, membership.label("status") + " · " + membership.label("role")) { selected = parent.id }
                            } else Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(if (club.loading) "Loading membership…" else "Club unavailable")
                                    Text(membership.label("status") + " · " + membership.label("role"))
                                    if (club.error != null) TextButton(onClick = club.retry) { Text("Retry") }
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
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                          Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            ClubHero(if (tab == "Review") "Club approval queue" else if (tab == "Hosted") "Your clubs" else "Find your community",
                                if (tab == "Review") "Review applications before clubs become visible." else "Discover communities, build teams and organize campus events.")
                            OutlinedTextField(search, { search = it }, label = { Text("Search clubs") }, leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, "Clear search") } },
                                singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                            LoadStatus(rows, "No clubs in this section.")
                          }
                        }
                        val filtered = rows.docs.filter {
                            search.isBlank() || listOf("name","campus","category","description").any { field -> it.str(field).contains(search, true) }
                        }.sortedBy { it.str("name").lowercase(Locale.ROOT) }
                        if (filtered.isNotEmpty()) item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (tab == "Review") "Applications" else "Club directory", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.weight(1f)); Text(filtered.size.toString() + " results", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (filtered.isEmpty() && rows.docs.isNotEmpty()) item { ClubState("No matching clubs", "Try another search.", Icons.Default.Search, { search = "" }) }
                        items(filtered, key = { it.id }) { club ->
                            ClubDirectoryCard(club, club.label("status") + " · " + club.label("joinPolicy")) { selected = club.id }
                        }
                        if (rows.docs.size == 100) item { Text("Showing up to 100 clubs. Narrower server-side search is planned.") }
                    }
                }
            }
        }
    }
    if (create) ClubForm(null, false, busy, { create = false }) { values ->
        val task = writes.createClub(clubs.document(), values)
        task.addOnSuccessListener { create = false; tab = "Hosted" }
        submit(task, "Application submitted for platform review.")
    }
}

@Composable private fun LoadStatus(rows: ClubRows, empty: String) {
    when {
        rows.loading -> Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp); Text("Loading…")
        }
        rows.error != null -> ClubState("Couldn't load this section", rows.error, Icons.Default.ErrorOutline, rows.retry)
        rows.cached -> ClubState("Showing cached data", if (rows.docs.isEmpty()) "Connect to the internet to check for new records." else "Changes may not be current.", Icons.Default.CloudOff, rows.retry)
        rows.docs.isEmpty() -> ClubState(empty, "New records will appear here.", Icons.Default.Inbox, null)
    }
}

@Composable private fun ClubState(title: String, message: String, icon: ImageVector, retry: (() -> Unit)?) {
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (retry != null) OutlinedButton(onClick = retry) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Retry") }
        }
    }
}

private fun sectionIcon(name: String): ImageVector = when (name) {
    "Discover" -> Icons.Default.Explore
    "Joined" -> Icons.Default.Groups
    "Hosted" -> Icons.Default.Business
    "Review" -> Icons.Default.FactCheck
    "All clubs" -> Icons.Default.GridView
    "Reports" -> Icons.Default.Flag
    "Announcements" -> Icons.Default.Campaign
    "Events" -> Icons.Default.Event
    "Resources" -> Icons.Default.Folder
    "Discussion" -> Icons.Default.Forum
    "Members" -> Icons.Default.People
    "Finance" -> Icons.Default.AccountBalanceWallet
    "Insights" -> Icons.Default.BarChart
    else -> Icons.Default.Dashboard
}

private fun sectionTint(name: String): Color = when (name) {
    "Announcements", "Finance" -> Color(0xFFB7791F)
    "Events", "Insights" -> Color(0xFF7C63C7)
    "Resources", "Members" -> Color(0xFF159477)
    "Discussion" -> Color(0xFF3583C1)
    else -> Color(0xFF168B9F)
}
private fun sectionDescription(name: String): String = when (name) {
    "Announcements" -> "Official updates"
    "Events" -> "Sessions & attendance"
    "Resources" -> "Notes & materials"
    "Discussion" -> "Member conversations"
    "Members" -> "Requests & roles"
    "Finance" -> "Income & expenses"
    "Insights" -> "Club activity"
    else -> "Open workspace"
}

@Composable private fun ClubNavTile(name: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = sectionTint(name)
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 112.dp), shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(tint.copy(alpha = 0.18f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    Icon(sectionIcon(name), null, Modifier.size(22.dp), tint = tint)
                }
                Spacer(Modifier.weight(1f)); Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            Text(name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Text(sectionDescription(name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable private fun SectionHeading(title: String, subtitle: String, icon: ImageVector) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable private fun StatusPill(label: String, positive: Boolean = false) {
    Surface(shape = RoundedCornerShape(50), color = if (positive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium,
            color = if (positive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    OutlinedCard(modifier, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable private fun ClubHero(title: String, subtitle: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF102C43), Color(0xFF28315D), Color(0xFF382651))))) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * 0.96f, size.height * 0.12f)
            for (n in 1..4) drawCircle(Color(0xFF9DBBFF).copy(alpha = 0.10f), radius = size.width * n / 9f, center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))
        }
        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Groups, null, tint = Color(0xFF67E8F9), modifier = Modifier.size(20.dp))
                Text("CAMPUS COMMUNITY", color = Color(0xFF67E8F9), style = MaterialTheme.typography.labelMedium)
            }
            Text(title, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color(0xFFCED9EE), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun ClubDirectoryCard(club: DocumentSnapshot, status: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(54.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Text(club.str("name").trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull() }.joinToString("").uppercase(Locale.ROOT), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.weight(1f)) {
                    Text(club.str("name"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(club.str("category") + " · " + club.str("campus"), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Default.ChevronRight, contentDescription = "Open club")
            }
            Text(club.str("description"), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(status, club.str("status") == "active")
                Spacer(Modifier.weight(1f))
                Text("View club", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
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
    var panel by rememberSaveable(ref.path) { mutableStateOf("Overview") }
    var memberFilter by remember(ref) { mutableStateOf("All") }
    var memberSearch by remember(ref) { mutableStateOf("") }
    val members = observeRows(remember(ref, manager, memberFilter, panel) {
        if (!manager || panel != "Members") null else if (memberFilter == "All") ref.collection("clubMembers").limit(200)
        else ref.collection("clubMembers").whereEqualTo("status", memberFilter.lowercase(Locale.ROOT)).limit(200)
    })
    val posts = observeRows(remember(ref, content, panel) { if (content && panel in listOf("Events", "Announcements", "Insights")) ref.collection("posts").orderBy("createdAt", Query.Direction.DESCENDING).limit(100) else null })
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
        Column(Modifier.padding(16.dp)) { ClubState("Club unavailable", current.error ?: "This club no longer exists or is not accessible.", Icons.Default.ErrorOutline, current.retry) }; return
    }
    val panels = listOf("Overview") + (if (content) listOf("Announcements", "Events", "Resources", "Discussion") else emptyList()) + (if (manager) listOf("Members", "Finance", "Insights") else emptyList())
    BackHandler(enabled = panel != "Overview" && panel in panels) { panel = "Overview" }
    val sectionScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(panel) { sectionScroll.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        if (panel != "Overview" && panel in panels) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { panel = "Overview" }) { Icon(Icons.Default.ArrowBack, null); Spacer(Modifier.width(6.dp)); Text("Dashboard") }
                Spacer(Modifier.weight(1f)); Text(panel, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = sectionScroll, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                if (panel == "Overview" || panel !in panels) {
                    ClubHero(club.str("name"), club.str("category") + " · " + club.str("campus"))
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(club.label("status"), active)
                        StatusPill(if (owner) "President" else if (platform) "Platform admin" else if (joined) member.label("role") else member.label("status").ifBlank { "Visitor" })
                    }
                    if (current.cached) Text("Cached club details — reconnect to verify changes.", style = MaterialTheme.typography.bodySmall)
                } else Text(club.str("name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            if (panel == "Overview" || panel !in panels) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("About this club", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(club.str("description"))
                            Text("Membership: " + club.label("joinPolicy"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (active && joined) {
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { membershipCard = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                            Icon(Icons.Default.QrCode, null); Spacer(Modifier.width(8.dp)); Text("My membership card")
                        }
                    }
                    listOf("Community" to listOf("Announcements", "Events", "Resources", "Discussion"), "Management" to listOf("Members", "Finance", "Insights")).forEach { (heading, sections) ->
                        val allowed = sections.filter { it in panels }
                        if (allowed.isNotEmpty()) {
                            Text(heading, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                allowed.chunked(2).forEach { pair ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { name -> ClubNavTile(name, false, Modifier.weight(1f)) { panel = name } }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (club.str("status") == "pending") ClubState("Awaiting approval", "Your club must be approved by a platform admin before members can join or staff can publish.", Icons.Default.Schedule, null)
                    if (club.str("status") == "rejected") ClubState("Application rejected", "Edit your application and resubmit it for review.", Icons.Default.Info, null)
                    if (club.str("status") in listOf("suspended", "archived")) ClubState("Club is inactive", "Only a platform administrator can restore this club.", Icons.Default.Lock, null)
                    if (member.str("status") == "pending") ClubState("Membership pending", "A club administrator must approve your request.", Icons.Default.Schedule, null)
                    if (active && joined) Spacer(Modifier.height(4.dp))
                    if ((owner || platform) && club.str("reviewNote").isNotBlank()) Text("Review note: " + club.str("reviewNote"))
                    if (active && !owner && !membership.loading && membership.error == null) {
                        when (member.str("status")) {
                            "", "left" -> Button(enabled = !busy, onClick = {
                                submit(writes.join(memberRef, member?.exists() == true, displayName, club.str("joinPolicy") == "open"), "Membership updated.")
                            }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Icon(Icons.Default.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text(if (club.str("joinPolicy") == "open") "Join club" else "Request membership") }
                            "pending", "active" -> OutlinedButton(enabled = !busy, onClick = {
                                ask("Leave club or withdraw your request? Your role will be lost.") {
                                    submit(writes.update(memberRef, mapOf("status" to "left", "role" to "member")), "Membership withdrawn.")
                                }
                            }) { Text(if (joined) "Leave club" else "Withdraw request") }
                            else -> Text("Membership: " + member.label("status") + ". Contact club staff to request reinstatement.")
                        }
                    }
                    if (membership.error != null) ClubState("Membership unavailable", membership.error, Icons.Default.ErrorOutline, membership.retry)
                    else if (membership.loading) Text("Checking membership…", style = MaterialTheme.typography.bodySmall)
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
                    SectionHeading("Members", "Manage membership requests and club roles", Icons.Default.People)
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                    Text(m.str("displayName").take(1).uppercase(Locale.ROOT), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(m.str("displayName"), fontWeight = FontWeight.Bold, maxLines = 2)
                                    Text(m.label("role"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(m.label("status"), m.str("status") == "active")
                            }
                            if (active && m.id != uid && (platform || owner || (m.str("role") == "member" && m.str("status") != "banned"))) {
                                if (m.str("status") == "pending") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(enabled = !busy, onClick = { ask("Approve this member?") { submit(writes.update(m.reference, mapOf("status" to "active", "role" to "member")), "Member approved.") } }) { Text("Approve") }
                                        OutlinedButton(enabled = !busy, onClick = { ask("Reject this request?") { submit(writes.update(m.reference, mapOf("status" to "rejected", "role" to "member")), "Request rejected.") } }) { Text("Reject") }
                                    }
                                } else OutlinedButton(enabled = !busy, onClick = { memberAction = m }) { Icon(Icons.Default.ManageAccounts, null); Spacer(Modifier.width(6.dp)); Text("Manage member") }
                            }
                        }
                    }
                }
            }
            if (panel == "Insights" && manager) {
                item {
                    SectionHeading("Club insights", "Statistics from loaded records", Icons.Default.BarChart)
                    LoadStatus(insightMembers, "No membership records.")
                    if (posts.error != null) LoadStatus(posts, "")
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricTile("Active members (excl. owner)", if (insightMembers.loading || insightMembers.error != null) "—" else insightMembers.docs.count { it.str("status") == "active" }.toString(), Modifier.weight(1f))
                            MetricTile("Pending requests", if (insightMembers.loading || insightMembers.error != null) "—" else insightMembers.docs.count { it.str("status") == "pending" }.toString(), Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricTile("Announcements", if (posts.loading || posts.error != null || !content) "—" else posts.docs.count { it.str("kind") == "announcement" && it.str("status") == "published" }.toString(), Modifier.weight(1f))
                            MetricTile("Upcoming events", if (posts.loading || posts.error != null || !content) "—" else posts.docs.count { it.str("kind") == "event" && it.str("status") == "published" && it.getTimestamp("startsAt")?.toDate()?.after(Date()) == true }.toString(), Modifier.weight(1f))
                        }
                    }
                    Text("Limits: 200 membership records and 100 posts. Inactive club content may be unavailable.")
                }
            }
            if (panel == "Finance" && manager) {
                val validEntries = ledger.docs.filter { it.getBoolean("voided") != true }
                val income = validEntries.filter { it.str("kind") == "income" }.sumOf { it.getLong("paise") ?: 0L }
                val expense = validEntries.filter { it.str("kind") == "expense" }.sumOf { it.getLong("paise") ?: 0L }
                item {
                    SectionHeading("Club finances", "Private bookkeeping", Icons.Default.AccountBalanceWallet)
                    if (!ledger.loading && ledger.error == null) {
                        ClubHero(rupees(income - expense), "Net recorded balance")
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricTile("Income", rupees(income), Modifier.weight(1f))
                            MetricTile("Expenses", rupees(expense), Modifier.weight(1f))
                        }
                    }
                    Text("Totals cover up to 200 loaded entries. No payments are processed.", style = MaterialTheme.typography.bodySmall)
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
                    SectionHeading("Resources", "Notes, slides, recordings and useful links", Icons.Default.Folder)
                    Text("External links may require separate access.", style = MaterialTheme.typography.bodySmall)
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
                    SectionHeading("Discussion", "Private to active club members", Icons.Default.Forum)
                    if (active && joined) {
                        OutlinedTextField(discussionText, { discussionText = it.take(2000) }, label = { Text("Write a message") }, modifier = Modifier.fillMaxWidth())
                        Button(enabled = !busy && discussionText.isNotBlank(), onClick = {
                            val body = discussionText.trim()
                            val task = ref.collection("discussion").document().set(writes.stamp() + mapOf(
                                "authorUid" to uid, "displayName" to displayName, "body" to body,
                                "hidden" to false, "createdAt" to FieldValue.serverTimestamp()))
                            task.addOnSuccessListener { if (discussionText.trim() == body) discussionText = "" }
                            submit(task, "Message posted.")
                        }) { Text("Send") }
                    }
                    LoadStatus(discussion, "No messages yet.")
                }
                items(discussion.docs, key = { it.id }) { msg ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                    Text(msg.str("displayName").take(1).uppercase(Locale.ROOT), color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.Bold)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(msg.str("displayName"), fontWeight = FontWeight.Bold)
                                    Text(msg.getTimestamp("createdAt")?.toDate()?.let { dateFormat().format(it) } ?: "Sending…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(if (msg.getBoolean("hidden") == true) "Message removed by a moderator." else msg.str("body"), style = MaterialTheme.typography.bodyMedium)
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
                    SectionHeading(panel, if (kind == "event") "Workshops, sessions and meetups" else "Official updates from club staff", sectionIcon(panel))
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.size(54.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                                    if (kind == "event") Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        val date = post.getTimestamp("startsAt")?.toDate()
                                        Text(date?.let { SimpleDateFormat("dd", Locale.getDefault()).format(it) } ?: "–", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                                        Text(date?.let { SimpleDateFormat("MMM", Locale.getDefault()).format(it) } ?: "", style = MaterialTheme.typography.labelSmall)
                                    } else Icon(Icons.Default.Campaign, null)
                                }
                                Text(post.str("title"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            }
                            StatusPill(post.label("status"), post.str("status") == "published")
                            Text(post.str("body"))
                            if (kind == "event") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Schedule, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(post.getTimestamp("startsAt")?.toDate()?.let { dateFormat().format(it) } ?: "", fontWeight = FontWeight.Medium)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Place, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(post.str("venue"))
                                }
                            }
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
    if (financeForm && active && manager) FinanceForm(busy, { financeForm = false }) { values ->
        val task = ref.collection("ledger").document().set(values + writes.stamp() + mapOf(
            "authorUid" to uid, "createdAt" to FieldValue.serverTimestamp(), "voided" to false))
        task.addOnSuccessListener { financeForm = false }
        submit(task, "Ledger entry recorded.")
    }
    if (resourceForm && active && staff) ResourceForm(editingResource, busy, { resourceForm = false; editingResource = null }) { values ->
        val existing = editingResource
        val task = if (existing == null) ref.collection("resources").document().set(values + writes.stamp() + mapOf("authorUid" to uid, "status" to "published", "createdAt" to FieldValue.serverTimestamp()))
            else writes.update(existing.reference, values)
        task.addOnSuccessListener { resourceForm = false; editingResource = null }
        submit(task, if (existing == null) "Resource added." else "Resource updated.")
    }
    if (edit && ((owner && club.str("status") in listOf("pending", "rejected", "active")) || (active && role == "admin"))) ClubForm(club, active, busy, { edit = false }) { values ->
        val data = if (active) values.filterKeys { it in listOf("description", "joinPolicy") } else values + ("status" to "pending")
        val task = writes.update(ref, data)
        task.addOnSuccessListener { edit = false }
        submit(task, "Club settings saved.")
    }
    if (report && active && !owner) TextEntry("Report club", "Reason (10–1000 characters)", 10, 1000, busy, { report = false }) { reason ->
        val task = db.collection("clubReports").document().set(writes.stamp() + mapOf("clubId" to ref.id, "reporterUid" to uid,
            "reason" to reason, "status" to "open", "createdAt" to FieldValue.serverTimestamp()))
        task.addOnSuccessListener { report = false }
        submit(task, "Report submitted privately.")
    }
    if (platform) review?.let { status ->
        TextEntry("Change status to " + status, "Review note (required)", 3, 300, busy, { review = null }) { note ->
            val task = writes.update(ref, mapOf("status" to status, "reviewNote" to note))
            task.addOnSuccessListener { review = null }
            submit(task, "Club moderation updated.")
        }
    }
    if (active && staff) postKind?.let { kind ->
        PostForm(kind, editingPost, busy, { postKind = null; editingPost = null }) { values ->
            val existing = editingPost
            val data = values.filterValues { it != null }.mapValues { it.value!! }
            val task = if (existing == null) writes.post(ref.collection("posts").document(), values) else writes.update(existing.reference, data)
            task.addOnSuccessListener { postKind = null; editingPost = null }
            submit(task, if (existing == null) "Published." else "Content updated.")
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

@Composable private fun ClubForm(existing: DocumentSnapshot?, active: Boolean, busy: Boolean, dismiss: () -> Unit, save: (Map<String, Any>) -> Unit) {
    var name by remember { mutableStateOf(existing.str("name")) }
    var description by remember { mutableStateOf(existing.str("description")) }
    var category by remember { mutableStateOf(existing.str("category")) }
    var campus by remember { mutableStateOf(existing.str("campus")) }
    var open by remember { mutableStateOf(existing.str("joinPolicy") == "open") }
    val valid = name.trim().length in 3..80 && description.trim().length in 10..1200 && category.trim().length in 2..40 && campus.trim().length in 2..100
    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text(if (existing == null) "Host a club" else "Club settings") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(80) }, label = { Text("Club name") }, enabled = !active, singleLine = true)
            OutlinedTextField(category, { category = it.take(40) }, label = { Text("Category") }, enabled = !active, singleLine = true)
            OutlinedTextField(campus, { campus = it.take(100) }, label = { Text("College / campus") }, enabled = !active, singleLine = true)
            OutlinedTextField(description, { description = it.take(1200) }, label = { Text("Description") }, minLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Switch(checked = open, onCheckedChange = { open = it }); Text(if (open) "Anyone can join after club approval" else "Membership requires club approval") }
            Text("New clubs require platform approval. Approved club names and campuses are locked to prevent impersonation.")
        } },
        confirmButton = { Button(enabled = valid && !busy, onClick = { save(mapOf("name" to name.trim(), "description" to description.trim(),
            "category" to category.trim(), "campus" to campus.trim(), "joinPolicy" to if (open) "open" else "approval")) }) { Text(if (busy) "Saving…" else "Save") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Cancel") } })
}

private fun dateFormat() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
private fun parseDate(value: String): Date? = try { dateFormat().parse(value)?.takeIf { dateFormat().format(it) == value } } catch (_: Exception) { null }

@Composable private fun PostForm(kind: String, existing: DocumentSnapshot?, busy: Boolean, dismiss: () -> Unit, save: (Map<String, Any?>) -> Unit) {
    var title by remember { mutableStateOf(existing.str("title")) }
    var body by remember { mutableStateOf(existing.str("body")) }
    var venue by remember { mutableStateOf(existing.str("venue")) }
    var time by remember { mutableStateOf(existing?.getTimestamp("startsAt")?.toDate()?.let { dateFormat().format(it) }.orEmpty()) }
    val date = if (kind == "event") parseDate(time) else null
    val valid = title.trim().length in 3..120 && body.isNotBlank() && (kind != "event" || (venue.isNotBlank() && date != null && date.after(Date())))
    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text(if (existing == null) "New " + kind else "Edit " + kind) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") })
            OutlinedTextField(body, { body = it.take(2000) }, label = { Text("Details") }, minLines = 3)
            if (kind == "event") {
                OutlinedTextField(venue, { venue = it.take(200) }, label = { Text("Venue or meeting link") })
                val context = LocalContext.current
                OutlinedButton(onClick = {
                    val cal = java.util.Calendar.getInstance().apply { parseDate(time)?.let { this.time = it } }
                    android.app.DatePickerDialog(context, { _, year, month, day ->
                        android.app.TimePickerDialog(context, { _, hour, minute ->
                            cal.set(year, month, day, hour, minute, 0)
                            time = dateFormat().format(cal.time)
                        }, cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE), true).show()
                    }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).apply {
                        datePicker.minDate = System.currentTimeMillis()
                    }.show()
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Event, null); Spacer(Modifier.width(8.dp)); Text(time.ifBlank { "Choose date and time" })
                }
                Text("Enter the time in your device's local timezone. Events must be in the future.", style = MaterialTheme.typography.bodySmall)
            }
        } }, confirmButton = { Button(enabled = valid && !busy, onClick = { save(mapOf("kind" to kind, "title" to title.trim(), "body" to body.trim(),
            "venue" to if (kind == "event") venue.trim() else "", "startsAt" to date?.let { Timestamp(it) })) }) { Text(if (busy) "Saving…" else "Save") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Cancel") } })
}

@Composable private fun TextEntry(title: String, label: String, min: Int, max: Int, busy: Boolean, dismiss: () -> Unit, save: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it.take(max) }, label = { Text(label) }, minLines = 3) },
        confirmButton = { Button(enabled = !busy && text.trim().length in min..max, onClick = { save(text.trim()) }) { Text(if (busy) "Saving…" else "Submit") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Cancel") } })
}

@Composable private fun EventRsvp(post: DocumentSnapshot, uid: String, displayName: String, joined: Boolean, staff: Boolean, active: Boolean, busy: Boolean,
    submit: (Task<Void>, String) -> Unit) {
    val ref = remember(post.reference, uid) { post.reference.collection("rsvps").document(uid) }
    val rsvp = observeDoc(if (joined) ref else null)
    var show by remember(post.id) { mutableStateOf(false) }
    val attendees = observeRows(remember(post.reference, staff, show) { if (staff && show) post.reference.collection("rsvps").limit(200) else null })
    val attendance = observeRows(remember(post.reference, staff, show) { if (staff && show) post.reference.collection("attendance").limit(200) else null })
    val ownAttendance = observeDoc(remember(post.reference, uid, joined) { if (joined) post.reference.collection("attendance").document(uid) else null })
    val started = post.getTimestamp("startsAt")?.toDate()?.let { !it.after(Date()) } == true
    val open = post.str("status") == "published" && !started
    if (ownAttendance.doc?.exists() == true) Text("Attendance: " + ownAttendance.doc.label("status"))
    if (joined && rsvp.error != null) ClubState("Registration unavailable", rsvp.error, Icons.Default.ErrorOutline, rsvp.retry)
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
            if (attendance.error != null) ClubState("Attendance unavailable", attendance.error, Icons.Default.ErrorOutline, attendance.retry)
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

@Composable private fun ResourceForm(existing: DocumentSnapshot?, busy: Boolean, dismiss: () -> Unit, save: (Map<String, Any>) -> Unit) {
    var title by remember { mutableStateOf(existing.str("title")) }
    var description by remember { mutableStateOf(existing.str("description")) }
    var url by remember { mutableStateOf(existing.str("url")) }
    val uri = android.net.Uri.parse(url.trim())
    val valid = title.trim().length in 3..120 && uri.scheme == "https" && !uri.host.isNullOrBlank() && !url.trim().any { it.isWhitespace() }
    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text(if (existing == null) "Add resource" else "Edit resource") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") })
            OutlinedTextField(description, { description = it.take(500) }, label = { Text("Description") })
            OutlinedTextField(url, { url = it.take(1500) }, label = { Text("HTTPS link") })
            Text("Only share links you are authorized to distribute. Files remain hosted by the external provider.")
        } }, confirmButton = { Button(enabled = valid && !busy, onClick = { save(mapOf("title" to title.trim(), "description" to description.trim(), "url" to url.trim())) }) { Text(if (busy) "Saving…" else "Save") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Cancel") } })
}

private fun rupees(paise: Long): String = java.text.NumberFormat.getCurrencyInstance(Locale("en", "IN")).format(java.math.BigDecimal.valueOf(paise, 2))

@Composable private fun FinanceForm(busy: Boolean, dismiss: () -> Unit, save: (Map<String, Any>) -> Unit) {
    var kind by remember { mutableStateOf("expense") }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val paise = try { java.math.BigDecimal(amount.trim()).movePointRight(2).longValueExact() } catch (_: Exception) { 0L }
    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text("Record club transaction") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = kind == "income", onClick = { kind = "income" }, label = { Text("Income") })
                FilterChip(selected = kind == "expense", onClick = { kind = "expense" }, label = { Text("Expense") })
            }
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Purpose") })
            OutlinedTextField(amount, { amount = it.take(12) }, label = { Text("Amount (INR)") }, singleLine = true)
            OutlinedTextField(note, { note = it.take(500) }, label = { Text("Reference or note (no bank details)") })
        } }, confirmButton = { Button(enabled = !busy && title.trim().length in 3..120 && paise in 1L..100000000L,
            onClick = { save(mapOf("kind" to kind, "title" to title.trim(), "paise" to paise, "note" to note.trim())) }) { Text(if (busy) "Saving…" else "Record") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Cancel") } })
}

@Composable private fun MembershipCard(clubId: String, clubName: String, uid: String, name: String, role: String, dismiss: () -> Unit) {
    val bitmap = remember(clubId, uid) {
        try {
            val matrix = QRCodeWriter().encode("UNILINK-CLUB-V1|" + clubId + "|" + uid, BarcodeFormat.QR_CODE, 420, 420)
            val pixels = IntArray(420 * 420) { index -> if (matrix[index % 420, index / 420]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
            android.graphics.Bitmap.createBitmap(pixels, 420, 420, android.graphics.Bitmap.Config.ARGB_8888)
        } catch (_: Exception) { null }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Membership card") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ClubHero(clubName, "MEMBERSHIP CARD")
            Text(name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            StatusPill(role.replaceFirstChar { it.uppercase() }, true)
            if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "Club membership QR code", modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)))
            else Text("QR unavailable")
            Text("For staff-assisted check-in. Contains your club and account ID; do not share publicly. Not an official university ID or proof of identity.")
        } }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } })
}
