package com.example.unilink.ui

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.TimeUnit

// Standard Native App Design Palette
val AppSlateDark = Color(0xFF0B132B)
val AppSlateBg = Color(0xFF0F172A)
val AppCyanAccent = Color(0xFF38BDF8)
val AppPinkAccent = Color(0xFFEC4899)
val AppGoldAccent = Color(0xFFF59E0B)
val AppGlassCardBg = Color(0x331E293B)
val AppGlassBorder = Color(0x4D38BDF8)

// Compatibility Aliases
val AuraVioletDark = AppSlateDark
val AuraDeepObsidian = AppSlateBg
val AuraCyanNeon = AppCyanAccent
val AuraPinkNeon = AppPinkAccent
val AuraGoldNeon = AppGoldAccent
val AuraGlassCardBg = AppGlassCardBg
val AuraGlassBorder = AppGlassBorder

val ArenaDeepSpace = AppSlateBg
val ArenaVioletDark = AppSlateDark
val ArenaNeonCyan = AppCyanAccent
val ArenaNeonPink = AppPinkAccent
val ArenaNeonGold = AppGoldAccent
val ArenaNeonPurple = Color(0xFFA855F7)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusArenaScreen(
    onNavigateBack: () -> Unit = {},
    onOpenRandomMatch: () -> Unit = {},
    onOpenCampusRadar: () -> Unit = {},
    onOpenAudioRoom: () -> Unit = {},
    onOpenDareDrop: () -> Unit = {},
    onOpenBarterBlock: () -> Unit = {},
) {
    val context = LocalContext.current

    var showPostTradeDialog by remember { mutableStateOf(false) }
    var showPollDialog by remember { mutableStateOf(false) }

    var dareCompleted by remember { mutableStateOf(false) }
    var dareCompletedCount by remember { mutableIntStateOf(142) }

    val tradesList = remember {
        mutableStateListOf(
            "🔄 Java & DSA Notes ➔ ☕ Energy Drink / Coffee",
            "👟 Gym Straps ➔ 🎧 AirPods Case",
            "📐 Casio Scientific Calculator ➔ 🍕 Pizza Slice",
            "📚 Physics Formula Sheet ➔ ⚡ Power Bank"
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppSlateBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Campus Battle Arena ⚔️",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "INTERACTIVE MAP • 1v1 DUELS • ZONE DROPS",
                            color = AppCyanAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = CircleShape,
                        color = Color(0x3338BDF8),
                        border = androidx.compose.foundation.BorderStroke(1.dp, AppCyanAccent)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF10B981))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "MAP LIVE",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 120.dp, top = 8.dp)
            ) {
                // Interactive Campus Battle Map Header
                item {
                    CampusBattleMapView(
                        onOpenRandomMatch = onOpenRandomMatch,
                        onOpenCampusRadar = onOpenCampusRadar,
                        onOpenDareDrop = onOpenDareDrop,
                        onOpenBarterBlock = onOpenBarterBlock,
                        onOpenAudioRoom = onOpenAudioRoom
                    )
                }

                // Arena Quick Shortcuts Grid
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onOpenRandomMatch() },
                            color = Color(0x33EC4899),
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, AppPinkAccent)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("⚔️ 1v1 Skill Duel", color = AppPinkAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Battle for UniCoins", color = Color.White.copy(0.8f), fontSize = 11.sp)
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onOpenCampusRadar() },
                            color = Color(0x3338BDF8),
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, AppCyanAccent)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("📡 Discovery Radar", color = AppCyanAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Scan Nearby Builders", color = Color.White.copy(0.8f), fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Zone 1: The 11:59 Zone
                item {
                    Zone1MidnightMicCard(onOpenAudioRoom = onOpenAudioRoom)
                }

                // Zone 2: DareDrop Arena
                item {
                    Zone2DareDropCard(
                        dareCompleted = dareCompleted,
                        completedCount = dareCompletedCount,
                        onOpenDareDrop = onOpenDareDrop
                    )
                }

                // Zone 3: Barter Block
                item {
                    Zone3BarterBlockCard(
                        trades = tradesList,
                        onOpenBarterBlock = onOpenBarterBlock,
                        onPostTrade = { showPostTradeDialog = true }
                    )
                }

                // Zone 4: Roast & Toast
                item {
                    Zone4RoastAndToastCard(
                        onPlayPoll = { showPollDialog = true }
                    )
                }
            }
        }
    }

    if (showPostTradeDialog) {
        var offeringText by remember { mutableStateOf("") }
        var wantingText by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showPostTradeDialog = false },
            containerColor = Color(0xFF1E293B),
            title = {
                Text("🔄 Post a Barter Trade", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Trade goods or services with campus peers (Cashless):", color = Color.White.copy(0.7f), fontSize = 12.sp)
                    OutlinedTextField(
                        value = offeringText,
                        onValueChange = { offeringText = it },
                        label = { Text("Offering (e.g. Java Notes)") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = AppCyanAccent,
                            unfocusedBorderColor = Color.White.copy(0.3f)
                        )
                    )
                    OutlinedTextField(
                        value = wantingText,
                        onValueChange = { wantingText = it },
                        label = { Text("Looking for (e.g. Coffee / Headphones)") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = AppCyanAccent,
                            unfocusedBorderColor = Color.White.copy(0.3f)
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (offeringText.isNotEmpty() && wantingText.isNotEmpty()) {
                            tradesList.add(0, "🔄 $offeringText ➔ $wantingText")
                            showPostTradeDialog = false
                            Toast.makeText(context, "Trade posted to live Barter Block! +10 UniCoins 🏆", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppCyanAccent)
                ) {
                    Text("Post Live Trade", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPostTradeDialog = false }) {
                    Text("Cancel", color = Color.White.copy(0.7f))
                }
            }
        )
    }

    if (showPollDialog) {
        var selectedOption by remember { mutableStateOf<Int?>(null) }

        AlertDialog(
            onDismissRequest = { showPollDialog = false },
            containerColor = Color(0xFF1E293B),
            title = {
                Text("🔥 Roast & Toast Poll", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Who is most likely to build a startup before graduation? 🚀", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

                    val options = listOf("A. Aryan Sharma (CS)", "B. Sneha Reddy (AI)", "C. You!", "D. Lalit (Android)")
                    val percentages = listOf("42%", "28%", "20%", "10%")

                    options.forEachIndexed { idx, opt ->
                        val isSelected = (selectedOption == idx)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedOption = idx },
                            color = if (isSelected) AppGoldAccent else Color(0x33FFFFFF),
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, if (isSelected) AppGoldAccent else Color(0x33FFFFFF))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt, color = if (isSelected) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                if (selectedOption != null) {
                                    Text(percentages[idx], color = if (isSelected) Color.Black else AppCyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (selectedOption != null) {
                            showPollDialog = false
                            Toast.makeText(context, "Vote Submitted! +5 UniCoins earned 🏆", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Select an option to vote!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppGoldAccent)
                ) {
                    Text("Submit Vote", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPollDialog = false }) {
                    Text("Cancel", color = Color.White.copy(0.7f))
                }
            }
        )
    }
}

@Composable
fun CampusBattleMapView(
    onOpenRandomMatch: () -> Unit,
    onOpenCampusRadar: () -> Unit,
    onOpenDareDrop: () -> Unit,
    onOpenBarterBlock: () -> Unit,
    onOpenAudioRoom: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "RadarPulse")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "Pulse"
    )

    AuraGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .border(1.2.dp, AppCyanAccent, RoundedCornerShape(20.dp))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Cybernetic Grid Background Canvas
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val gridStep = 40.dp.toPx()

                var x = 0f
                while (x < w) {
                    drawLine(
                        color = AppCyanAccent.copy(alpha = 0.12f),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1f
                    )
                    x += gridStep
                }

                var y = 0f
                while (y < h) {
                    drawLine(
                        color = AppCyanAccent.copy(alpha = 0.12f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f
                    )
                    y += gridStep
                }

                val centerX = w * 0.5f
                val centerY = h * 0.5f
                val maxR = minOf(w, h) * 0.45f

                drawCircle(
                    color = AppCyanAccent.copy(alpha = 0.15f),
                    radius = maxR * 0.33f,
                    center = Offset(centerX, centerY),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f)
                )
                drawCircle(
                    color = AppCyanAccent.copy(alpha = 0.15f),
                    radius = maxR * 0.66f,
                    center = Offset(centerX, centerY),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f)
                )
                drawCircle(
                    color = AppCyanAccent.copy(alpha = 0.2f),
                    radius = maxR,
                    center = Offset(centerX, centerY),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f)
                )

                val rippleR = maxR * pulseProgress
                val alpha = (1f - pulseProgress).coerceIn(0f, 1f) * 0.5f
                drawCircle(
                    color = AppCyanAccent.copy(alpha = alpha),
                    radius = rippleR,
                    center = Offset(centerX, centerY),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(2f)
                )
            }

            // Top HUD Overlay
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x990F172A),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AppCyanAccent)
                ) {
                    Text(
                        text = "🗺️ CAMPUS BATTLE MAP • SECTOR 7",
                        color = AppCyanAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x990F172A),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AppGoldAccent)
                ) {
                    Text(
                        text = "⚔️ 12 DUELS ACTIVE",
                        color = AppGoldAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Interactive Zone Pins Overlay
            // Node 1: ⚔️ Skill Battle (Center)
            BattleZonePin(
                modifier = Modifier.align(Alignment.Center),
                iconText = "⚔️",
                labelText = "Skill Battle",
                color = AppPinkAccent,
                onClick = onOpenRandomMatch
            )

            // Node 2: 📡 Discovery Radar (Top-Left)
            BattleZonePin(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.dp, top = 48.dp),
                iconText = "📡",
                labelText = "Radar",
                color = AppCyanAccent,
                onClick = onOpenCampusRadar
            )

            // Node 3: 🎯 DareDrop XP (Top-Right)
            BattleZonePin(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 24.dp, top = 48.dp),
                iconText = "🎯",
                labelText = "DareDrop",
                color = AppGoldAccent,
                onClick = onOpenDareDrop
            )

            // Node 4: 🔄 Barter Market (Bottom-Left)
            BattleZonePin(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 28.dp, bottom = 14.dp),
                iconText = "🔄",
                labelText = "Barter",
                color = Color(0xFF10B981),
                onClick = onOpenBarterBlock
            )

            // Node 5: 🎙️ Audio Stage (Bottom-Right)
            BattleZonePin(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 28.dp, bottom = 14.dp),
                iconText = "🎙️",
                labelText = "11:59 Mic",
                color = Color(0xFFA855F7),
                onClick = onOpenAudioRoom
            )
        }
    }
}

@Composable
fun BattleZonePin(
    modifier: Modifier = Modifier,
    iconText: String,
    labelText: String,
    color: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = color.copy(alpha = 0.25f),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, color),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(iconText, fontSize = 16.sp)
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = Color(0xCC0F172A)
        ) {
            Text(
                text = labelText,
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
fun Zone1MidnightMicCard(
    onOpenAudioRoom: () -> Unit
) {
    val context = LocalContext.current
    var isNotified by remember { mutableStateOf(false) }
    var forceDemoUnlocked by remember { mutableStateOf(false) }

    var timeRemainingMillis by remember { mutableStateOf(calculateMillisToMidnight()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            timeRemainingMillis = calculateMillisToMidnight()
        }
    }

    val isUnlocked = forceDemoUnlocked || timeRemainingMillis <= 0L

    val hours = TimeUnit.MILLISECONDS.toHours(timeRemainingMillis) % 24
    val minutes = TimeUnit.MILLISECONDS.toMinutes(timeRemainingMillis) % 60
    val seconds = TimeUnit.MILLISECONDS.toSeconds(timeRemainingMillis) % 60
    val timerString = String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)

    val infiniteTransition = rememberInfiniteTransition(label = "Pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    AuraGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.2.dp,
                if (isUnlocked) AppPinkAccent else AppGlassBorder,
                RoundedCornerShape(20.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x33A855F7)
                ) {
                    Text(
                        text = "🎙️ THE 11:59 ZONE",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (forceDemoUnlocked) Color(0x3310B981) else Color(0x33FFFFFF),
                        modifier = Modifier.clickable {
                            forceDemoUnlocked = !forceDemoUnlocked
                        }
                    ) {
                        Text(
                            text = if (forceDemoUnlocked) "LIVE" else "DEMO UNLOCK",
                            color = if (forceDemoUnlocked) Color(0xFF10B981) else Color.White.copy(0.7f),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    IconButton(
                        onClick = {
                            isNotified = !isNotified
                            Toast.makeText(
                                context,
                                if (isNotified) "Reminder set for 11:59 PM Midnight Broadcast! 🔔" else "Reminder cancelled",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Icon(
                            imageVector = if (isNotified) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                            contentDescription = "Notify Me",
                            tint = if (isNotified) AppGoldAccent else Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (!isUnlocked) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked",
                    tint = AppCyanAccent,
                    modifier = Modifier.size(36.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "The Main Audio Mic unlocks in",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )

                Text(
                    text = timerString,
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = {
                        forceDemoUnlocked = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x3338BDF8)),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.2.dp, AppCyanAccent)
                ) {
                    Text("Unlock Live Stage Demo", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                AudioEqualizerAnimation()

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "MIDNIGHT BROADCAST IS LIVE 🎙️",
                    color = Color(0xFF10B981),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "128 Students on Audio Stage",
                    color = Color.White.copy(0.7f),
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onOpenAudioRoom,
                    modifier = Modifier.scale(pulseScale),
                    colors = ButtonDefaults.buttonColors(containerColor = AppPinkAccent),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Join Live Audio Stage", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun calculateMillisToMidnight(): Long {
    val calendar = java.util.Calendar.getInstance()
    val now = calendar.timeInMillis
    calendar.set(java.util.Calendar.HOUR_OF_DAY, 23)
    calendar.set(java.util.Calendar.MINUTE, 59)
    calendar.set(java.util.Calendar.SECOND, 0)
    calendar.set(java.util.Calendar.MILLISECOND, 0)
    var target = calendar.timeInMillis
    if (now > target) target += 86400000L
    return (target - now).coerceAtLeast(0L)
}

@Composable
fun AudioEqualizerAnimation() {
    val infiniteTransition = rememberInfiniteTransition(label = "Eq")
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(36.dp)
    ) {
        repeat(7) { index ->
            val heightFraction by infiniteTransition.animateFloat(
                initialValue = 0.2f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(400 + index * 120, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "BarHeight"
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight(heightFraction)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        Brush.verticalGradient(listOf(AppPinkAccent, AppCyanAccent))
                    )
            )
        }
    }
}

@Composable
fun Zone2DareDropCard(
    dareCompleted: Boolean,
    completedCount: Int,
    onOpenDareDrop: () -> Unit
) {
    AuraGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenDareDrop() }
            .border(
                1.2.dp,
                if (dareCompleted) Color(0xFF10B981) else AppGlassBorder,
                RoundedCornerShape(20.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🎯 DareDrop Arena",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (dareCompleted) Color(0x3310B981) else Color(0x33EC4899)
                ) {
                    Text(
                        text = if (dareCompleted) "DONE ✅" else "TODAY's DROP",
                        color = if (dareCompleted) Color(0xFF10B981) else AppPinkAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x1AFFFFFF))
                    .padding(12.dp)
            ) {
                Text(
                    text = "Today's Campus Challenge:",
                    color = AppPinkAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "\"Take a high-five selfie with a campus professor or library cat! 📸\"",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Reward: +25 UniCoins + Star Badge 🌟",
                    color = AppGoldAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$completedCount completed",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 10.sp
                )
            }

            LinearProgressIndicator(
                progress = { (completedCount.toFloat() / 200f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (dareCompleted) Color(0xFF10B981) else AppPinkAccent,
                trackColor = Color(0x33FFFFFF)
            )

            Button(
                onClick = onOpenDareDrop,
                colors = ButtonDefaults.buttonColors(containerColor = if (dareCompleted) Color(0xFF10B981) else AppPinkAccent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                Icon(if (dareCompleted) Icons.Default.CheckCircle else Icons.Default.CameraAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (dareCompleted) "Completed (+25 XP)" else "Open Dare Arena 🎯", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun Zone3BarterBlockCard(
    trades: List<String>,
    onOpenBarterBlock: () -> Unit = {},
    onPostTrade: () -> Unit
) {
    var currentTradeIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(trades.size) {
        while (true) {
            delay(3000L)
            if (trades.isNotEmpty()) {
                currentTradeIndex = (currentTradeIndex + 1) % trades.size
            }
        }
    }

    AuraGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenBarterBlock() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = AppCyanAccent, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "🔄 Barter Block Market",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0x3310B981)
                ) {
                    Text(
                        text = "LIVE (${trades.size})",
                        color = Color(0xFF10B981),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x1A000000))
                    .padding(12.dp)
            ) {
                Text(
                    text = "Live Peer Trade Offer:",
                    color = AppCyanAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (trades.isNotEmpty()) trades[currentTradeIndex % trades.size] else "No active trades",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onPostTrade,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0x3338BDF8)),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.2.dp, AppCyanAccent),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Post Barter Trade", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun Zone4RoastAndToastCard(
    onPlayPoll: () -> Unit
) {
    AuraGlassCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "🔥 Roast & Toast Polls",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = AppPinkAccent
                    ) {
                        Text(
                            text = "2 Picked You!",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Text(
                text = "Who is most likely to build a startup before graduation? 🚀",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )

            Button(
                onClick = onPlayPoll,
                colors = ButtonDefaults.buttonColors(containerColor = AppGoldAccent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play Live Poll", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun AuraGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable (() -> Unit)
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = AppGlassCardBg,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        border = androidx.compose.foundation.BorderStroke(1.2.dp, AppGlassBorder)
    ) {
        content()
    }
}
