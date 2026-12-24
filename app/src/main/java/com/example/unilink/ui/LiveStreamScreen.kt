package com.example.unilink.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.unilink.repository.CampusLiveStream
import com.example.unilink.repository.LiveStreamRepository
import com.example.unilink.repository.StreamChatMessage
import com.example.unilink.webrtc.StageMedia
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun LiveStreamScreen(
    streams:List<CampusLiveStream>,active:CampusLiveStream?,host:Boolean,busy:Boolean,status:String,
    media:StageMedia?,track:VideoTrack?,muted:Boolean,mirror:Boolean,connected:Int,
    initialCreate:Boolean=false,onStart:(String,String)->Unit,onJoin:(CampusLiveStream)->Unit,
    onExit:()->Unit,onBack:()->Unit,onMute:()->Unit,onSwitch:()->Unit
) {
    val bg=Color(0xFF101923);val card=Color(0xFF1D2B38);val mint=Color(0xFF75E0CB)
    val colors=darkColorScheme(primary=mint,onPrimary=Color(0xFF10251F),background=bg,surface=card,onSurface=Color.White)
    var create by remember { mutableStateOf(initialCreate) }
    var title by remember { mutableStateOf("") };var description by remember { mutableStateOf("") }
    val repo=remember { LiveStreamRepository() }
    val context=LocalContext.current
    val sid=active?.streamId.orEmpty()
    var messages by remember(sid) { mutableStateOf<List<StreamChatMessage>>(emptyList()) }
    var input by remember(sid) { mutableStateOf("") }
    var sending by remember(sid) { mutableStateOf(false) }
    var chatError by remember(sid) { mutableStateOf("") }
    var reaction by remember(sid) { mutableStateOf("") }
    var reactionAt by remember(sid) { mutableStateOf(0L) }
    LaunchedEffect(reactionAt) {
        if (reactionAt > 0) { kotlinx.coroutines.delay(1500); reaction = "" }
    }
    DisposableEffect(sid) {
        val listener=repo.observeStreamChat(sid) { messages=it }
        val reactions=repo.observeStreamReactions(sid) { reaction=it.emoji;reactionAt=System.currentTimeMillis() }
        onDispose { listener?.remove();reactions?.remove() }
    }
    BackHandler { if(active!=null || busy) onExit() else onBack() }
    MaterialTheme(colorScheme=colors) {
        Column(Modifier.fillMaxSize().background(bg).systemBarsPadding().imePadding().padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={if(active!=null||busy)onExit() else onBack()}) { Text("Back") }
                Text("Campus Live Stage",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                if(active==null&&!busy) Button(onClick={create=true}) { Text("Go live") }
            }
            Text(status,color=mint,style=MaterialTheme.typography.bodyMedium)
            if(active==null) {
                if(busy) { LinearProgressIndicator(Modifier.fillMaxWidth());TextButton(onClick=onExit){Text("Cancel")} }
                Text("Live on campus",style=MaterialTheme.typography.headlineSmall)
                Text("Small-group pilot · up to 3 viewers per host. Sign-in required.",color=Color(0xFFB3C7D4))
                if(streams.isEmpty()) Text("No active broadcasts. Start a session when you are ready.")
                LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    items(streams,key={it.streamId}) { stream ->
                        Card(colors=CardDefaults.cardColors(containerColor=card),shape=RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Text("LIVE  ·  ${stream.viewerCount}/3 viewers",color=mint,style=MaterialTheme.typography.labelMedium)
                                Text(stream.title,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
                                Text(stream.hostName,color=Color(0xFFB3C7D4))
                                if(stream.description.isNotBlank())Text(stream.description)
                                Button(onClick={onJoin(stream)},enabled=!busy && stream.viewerCount<3,modifier=Modifier.fillMaxWidth()) { Text(if(stream.viewerCount>=3)"Full" else "Watch live") }
                            }
                        }
                    }
                }
            } else {
                Text(active.title,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge)
                Box(Modifier.fillMaxWidth().aspectRatio(4f/3f).background(Color.Black,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center) {
                    if(media!=null&&track!=null) StageVideo(media,track,mirror)
                    else Text("Waiting for broadcast video…",color=Color.White)
                    if (reaction.isNotBlank()) Text(reaction,modifier=Modifier.align(Alignment.TopEnd).padding(12.dp),style=MaterialTheme.typography.headlineMedium)
                }
                Text(if(host)"Host · $connected/3 connected viewers" else "${active.hostName} · ${active.viewerCount}/3 viewers",color=Color(0xFFB3C7D4))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(host) {
                        OutlinedButton(onClick=onMute){Text(if(muted)"Unmute" else "Mute")}
                        OutlinedButton(onClick=onSwitch){Text("Flip camera")}
                    }
                    Button(onClick=onExit,colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFC43C4B),contentColor=Color.White)){Text(if(host)"End live" else "Leave")}
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("Live chat",fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                    TextButton(onClick={repo.sendStreamReaction(sid,"❤️")},enabled=!busy){Text("❤️")}
                    TextButton(onClick={
                        val clipboard=context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Newton's Lobby live stage","newtonslobby://campus/live/$sid"))
                        android.widget.Toast.makeText(context,"App invitation copied",android.widget.Toast.LENGTH_SHORT).show()
                    }){Text("Copy invite")}
                }
                LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    items(messages,key={it.id}) { message -> Text("${message.senderName}: ${message.messageText}") }
                }
                if(chatError.isNotEmpty())Text(chatError,color=Color(0xFFFFB5B5))
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(input,{input=it.take(500)},modifier=Modifier.weight(1f),singleLine=true,label={Text("Message")})
                    Button(onClick={
                        sending=true;chatError=""
                        repo.sendStreamChatMessage(sid,input){ok->sending=false;if(ok)input="" else chatError="Message not sent. Retry."}
                    },enabled=input.isNotBlank()&&!sending&&!busy){Text("Send")}
                }
            }
        }
        if(create) AlertDialog(onDismissRequest={create=false},title={Text("Start broadcast")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Visible to signed-in campus users. Up to three viewers. Camera and microphone stop when you leave the app. Private rooms and recording are not supported.")
                OutlinedTextField(title,{title=it.take(80)},label={Text("Title")})
                OutlinedTextField(description,{description=it.take(500)},label={Text("Description")})
            }
        },confirmButton={Button(onClick={create=false;onStart(title.trim(),description.trim())},enabled=title.isNotBlank()&&!busy){Text("Start live")}},
            dismissButton={TextButton(onClick={create=false}){Text("Cancel")}})
    }
}
@Composable private fun StageVideo(media:StageMedia,track:VideoTrack,mirror:Boolean) {
    val context=LocalContext.current
    val view=remember(media,track){SurfaceViewRenderer(context)}
    DisposableEffect(media,track,view) {
        media.attach(view,track,mirror)
        onDispose { media.detach(view) }
    }
    key(view) { AndroidView(factory={view},update={it.setMirror(mirror)},modifier=Modifier.fillMaxSize()) }
}
