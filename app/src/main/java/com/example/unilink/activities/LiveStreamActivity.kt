package com.example.unilink.activities

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.example.unilink.repository.CampusLiveStream
import com.example.unilink.repository.LiveStreamRepository
import com.example.unilink.repository.LiveStreamRepository.Companion.MAX_VIEWERS
import com.example.unilink.ui.LiveStreamScreen
import com.example.unilink.webrtc.StageMedia
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import org.webrtc.*
import java.util.UUID

class LiveStreamActivity : ComponentActivity() {
    private val db = FirebaseFirestore.getInstance()
    private val repo = LiveStreamRepository()
    private val auth = FirebaseAuth.getInstance()
    private val main = Handler(Looper.getMainLooper())
    private val media = mutableStateOf<StageMedia?>(null)
    private val track = mutableStateOf<VideoTrack?>(null)
    private val active = mutableStateOf<CampusLiveStream?>(null)
    private val directory = mutableStateOf<List<CampusLiveStream>>(emptyList())
    private val status = mutableStateOf("Finding campus streams…")
    private val busy = mutableStateOf(false)
    private val hosting = mutableStateOf(false)
    private val muted = mutableStateOf(false)
    private val mirror = mutableStateOf(false)
    private val connectedCount = mutableStateOf(0)
    private var streamListener: ListenerRegistration? = null
    private var sessionListener: ListenerRegistration? = null
    private var directoryListener: ListenerRegistration? = null
    private val peers = mutableMapOf<String, Link>()
    private var generation = 0
    private var request: Pair<String,String>? = null
    private var destroyed = false
    private var startingUid = ""
    private val userId get() = auth.currentUser?.uid.orEmpty()
    private val streamRef get() = active.value?.let { db.collection("live_streams").document(it.streamId) }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val pending = request
        request = null
        if (pending != null && granted() && !isFinishing) startHost(pending.first,pending.second)
        else { busy.value = false; status.value = "Camera and microphone permission is required to broadcast." }
    }
    private fun granted() = listOf(Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO)
        .all { ContextCompat.checkSelfPermission(this,it) == PackageManager.PERMISSION_GRANTED }
    private fun launchHost(title:String,desc:String) {
        if (busy.value || active.value != null || userId.isBlank()) return
        busy.value = true
        if (granted()) startHost(title,desc)
        else { request = title to desc; permission.launch(arrayOf(Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO)) }
    }
    private val clock = object : Runnable {
        override fun run() {
            if (destroyed) return
            directory.value = directory.value.filter { LiveStreamRepository.fresh(it.heartbeat) }
            val stream = active.value
            if (stream != null) {
                if (userId != startingUid) stop("Account changed.")
                else if (!hosting.value && !LiveStreamRepository.fresh(stream.heartbeat)) stop("Host is no longer online.")
            }
            main.postDelayed(this, 5_000)
        }
    }
    private val heartbeat = object : Runnable {
        override fun run() {
            if (!hosting.value || active.value == null) return
            val epoch = generation
            streamRef?.update("heartbeatAt",FieldValue.serverTimestamp(),"viewerCount",connectedCount.value)
                ?.addOnFailureListener { if (epoch == generation) stop("Broadcast connection lost.") }
            main.postDelayed(this,20_000)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (userId.isBlank()) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            LiveStreamScreen(directory.value,active.value,hosting.value,busy.value,status.value,media.value,track.value,
                muted.value,mirror.value,connectedCount.value,
                initialCreate = intent.getBooleanExtra("autoOpenCreate",false),
                onStart = ::launchHost,onJoin = ::join,onExit = { stop("Stream closed.") },
                onBack = { finish() },onMute = { muted.value = !muted.value; media.value?.mute(muted.value) },
                onSwitch = { media.value?.switchCamera { mirror.value = it } })
        }
        directoryListener = repo.observeDirectory({ list ->
            directory.value = list.filter { LiveStreamRepository.fresh(it.heartbeat) }
            if (active.value == null && !busy.value) status.value = "Campus live broadcasts"
        }, { if (active.value == null) status.value = "Could not load live broadcasts." })
        main.post(clock)
        intent.getStringExtra("channelId")?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,128}")) }?.let { id ->
            busy.value = true
            db.collection("live_streams").document(id).get(Source.SERVER).addOnCompleteListener(this) { task ->
                busy.value = false
                val stream = if(task.isSuccessful) task.result?.let { LiveStreamRepository.parse(it) } else null
                if (stream != null) join(stream) else status.value = "Broadcast unavailable."
            }
        }
    }
    private fun startHost(title:String,desc:String) {
        val epoch = ++generation
        startingUid = userId
        val hostUid = startingUid
        hosting.value = true
        status.value = "Starting camera…"
        try {
            val engine = StageMedia(this)
            media.value = engine
            main.postDelayed({ if (epoch == generation && busy.value) stop("Camera or publishing timed out.") },30_000)
            engine.capture { ready ->
                if (epoch != generation) return@capture
                if (!ready) { stop("Camera could not start."); return@capture }
                track.value = engine.video
                mirror.value = true
                status.value = "Publishing broadcast…"
                repo.publishLiveStream(title,desc,false) { ok,id ->
                    if (epoch != generation || destroyed) {
                        if (ok && id != null && userId == hostUid) repo.endLiveStream(id)
                        return@publishLiveStream
                    }
                    if (!ok || id == null) { stop("Could not publish broadcast."); return@publishLiveStream }
                    active.value = CampusLiveStream(streamId=id,title=title,description=desc,hostUid=startingUid,
                        hostName=auth.currentUser?.displayName ?: "Campus host",heartbeat=System.currentTimeMillis())
                    busy.value = false
                    status.value = "Live · waiting for viewers"
                    observeStream()
                    listenHost()
                    main.post(heartbeat)
                }
            }
        } catch (_: Exception) { stop("Could not initialize media.") }
    }
    private fun join(stream:CampusLiveStream) {
        if (busy.value || active.value != null || stream.hostUid == userId || userId.isBlank()) return
        if (!LiveStreamRepository.fresh(stream.heartbeat) || stream.viewerCount >= MAX_VIEWERS) { status.value = "Stream is full or offline."; return }
        val epoch = ++generation
        startingUid = userId
        val viewerUid = startingUid
        hosting.value = false
        busy.value = true
        active.value = stream
        status.value = "Requesting a viewer seat…"
        try {
            media.value = StageMedia(this)
            val doc = checkNotNull(streamRef).collection("sessions").document(startingUid)
            val attempt = UUID.randomUUID().toString()
            val link = Link(doc,attempt,false,epoch)
            peers[startingUid] = link
            observeStream()
            // Start a fresh attempt only if a previous session is closed.
            db.runTransaction { tx ->
                val old = tx.get(doc)
                if (old.exists() && old.getString("state") != "closed") return@runTransaction false
                tx.set(doc,mapOf("viewerUid" to viewerUid,"attempt" to attempt,"state" to "requested","createdAt" to FieldValue.serverTimestamp()))
                true
            }.addOnCompleteListener(this) { task ->
                if (epoch != generation) {
                    if (task.isSuccessful && task.result == true) closeRecord(doc,attempt)
                    return@addOnCompleteListener
                }
                if (!task.isSuccessful || task.result != true) stop("Could not join; an existing session may still be open.")
                else {
                    link.open()
                    main.postDelayed({ if (epoch == generation && !link.connected) stop("Host did not connect. Try again.") },45_000)
                }
            }
        } catch (_: Exception) { stop("Could not join broadcast.") }
    }
    private fun observeStream() {
        val epoch = generation
        streamListener = streamRef?.addSnapshotListener { snap,error ->
            if (epoch != generation) return@addSnapshotListener
            if (error != null) { stop("Broadcast unavailable."); return@addSnapshotListener }
            if (snap == null || snap.metadata.isFromCache) return@addSnapshotListener
            val latest = LiveStreamRepository.parse(snap)
            if (latest == null || latest.hostUid != active.value?.hostUid) stop("Broadcast ended.")
            else active.value = latest
        }
    }
    private fun listenHost() {
        val epoch = generation
        sessionListener = streamRef?.collection("sessions")?.whereEqualTo("state","requested")?.limit(20)
            ?.addSnapshotListener { snap,error ->
                if (epoch != generation) return@addSnapshotListener
                if (error != null) { stop("Viewer signaling unavailable."); return@addSnapshotListener }
                if (snap == null || snap.metadata.isFromCache) return@addSnapshotListener
                for (doc in snap.documents) {
                    val attempt = doc.getString("attempt") ?: continue
                    val previous = peers[doc.id]
                    if (previous?.attempt == attempt) continue
                    if (previous != null) {
                        peers.remove(doc.id)
                        previous.close()
                        updateCount()
                    }
                    if (peers.size >= MAX_VIEWERS) { closeRecord(doc.reference,attempt); continue }
                    val link = Link(doc.reference,attempt,true,epoch)
                    peers[doc.id] = link
                    link.open()
                    main.postDelayed({ if (epoch == generation && !link.connected && peers[doc.id] === link) drop(link) },45_000)
                }
            }
    }
    private fun closeRecord(doc:DocumentReference,attempt:String) {
        db.runTransaction { tx ->
            val snap = tx.get(doc)
            if (snap.getString("attempt") == attempt && snap.getString("state") != "closed")
                tx.update(doc,"state","closed")
            null
        }
    }
    private fun updateCount() {
        connectedCount.value = peers.values.count { it.connected }
        if (hosting.value) streamRef?.update("viewerCount",connectedCount.value)
        if (hosting.value) status.value = if (connectedCount.value == 0) "Live · waiting for viewers" else "Live · ${connectedCount.value} connected"
    }
    private fun drop(link:Link) {
        if (peers[link.doc.id] !== link) return
        if (!hosting.value) { stop("Viewer connection ended."); return }
        peers.remove(link.doc.id)
        link.close()
        closeRecord(link.doc,link.attempt)
        updateCount()
    }
    private inner class Link(val doc:DocumentReference,val attempt:String,val host:Boolean,val epoch:Int) {
        var pc:PeerConnection? = null
        var connected = false
        private var closed = false
        private var localReady = false
        private var remoteReady = false
        private var remotePending = false
        private val incoming = mutableListOf<IceCandidate>()
        private val outgoing = mutableListOf<IceCandidate>()
        private var signal:ListenerRegistration? = null
        private var ice:ListenerRegistration? = null
        private val candidates get() = doc.collection("attempts").document(attempt).collection("candidates")
        private fun valid() = !closed && epoch == generation && peers[doc.id] === this
        private fun ui(block:()->Unit) { main.post { if(valid()) block() } }
        fun open() {
            try {
                val engine = checkNotNull(media.value)
                pc = engine.peer(host,object:PeerConnection.Observer {
                    override fun onIceCandidate(c:IceCandidate) = ui {
                        if (localReady) send(c) else if (outgoing.size < 128) outgoing.add(c)
                    }
                    override fun onTrack(t:RtpTransceiver?) { if (!host) receive(t?.receiver?.track()) }
                    override fun onAddStream(s:MediaStream) { if(!host) { s.videoTracks.firstOrNull()?.let(::receive);s.audioTracks.firstOrNull()?.let(::receive) } }
                    override fun onIceConnectionChange(s:PeerConnection.IceConnectionState?) = ui {
                        when(s) {
                            PeerConnection.IceConnectionState.CONNECTED,PeerConnection.IceConnectionState.COMPLETED -> {
                                connected = true
                                if(host) updateCount() else { busy.value=false;status.value="Watching live" }
                            }
                            PeerConnection.IceConnectionState.DISCONNECTED -> {
                                connected=false
                                if(host) updateCount() else status.value="Reconnecting…"
                                main.postDelayed({ if(valid() && !connected) drop(this@Link) },20_000)
                            }
                            PeerConnection.IceConnectionState.FAILED,PeerConnection.IceConnectionState.CLOSED -> drop(this@Link)
                            else -> Unit
                        }
                    }
                    override fun onIceCandidatesRemoved(p0:Array<out IceCandidate>?) {}
                    override fun onSignalingChange(p0:PeerConnection.SignalingState?) {}
                    override fun onIceConnectionReceivingChange(p0:Boolean) {}
                    override fun onIceGatheringChange(p0:PeerConnection.IceGatheringState?) {}
                    override fun onRemoveStream(p0:MediaStream?) {}
                    override fun onDataChannel(p0:DataChannel?) {}
                    override fun onRenegotiationNeeded() {}
                })
                signal = doc.addSnapshotListener { snap,error -> ui {
                    if(error != null) { drop(this);return@ui }
                    if(snap == null || snap.metadata.isFromCache) return@ui
                    if(snap.getString("attempt") != attempt || snap.getString("state") == "closed") { drop(this);return@ui }
                    if(remoteReady || remotePending) return@ui
                    val field = if(host) "answer" else "offer"
                    val sdp = snap.getString(field) ?: return@ui
                    remotePending=true
                    pc?.setRemoteDescription(sdpObserver(onSet = {
                        remoteReady=true;remotePending=false
                        incoming.forEach { pc?.addIceCandidate(it) };incoming.clear()
                        if(!host) pc?.createAnswer(createObserver(),MediaConstraints())
                    }),SessionDescription(if(host) SessionDescription.Type.ANSWER else SessionDescription.Type.OFFER,sdp))
                }}
                ice = candidates.addSnapshotListener { snap,error -> ui {
                    if(error != null || snap == null) return@ui
                    snap.documentChanges.filter { it.type == DocumentChange.Type.ADDED }.forEach { change ->
                        val d=change.document
                        val expected=if(host) doc.id else active.value?.hostUid
                        if(d.getString("senderUid") != expected) return@forEach
                        val candidate=d.getString("candidate") ?: return@forEach
                        val index=d.getLong("index")?.toInt() ?: return@forEach
                        val c=IceCandidate(d.getString("mid"),index,candidate)
                        if(remoteReady) pc?.addIceCandidate(c) else if(incoming.size<128) incoming.add(c)
                    }
                }}
                if(host) pc?.createOffer(createObserver(),MediaConstraints())
            } catch (_:Exception) { drop(this) }
        }
        private fun receive(t:MediaStreamTrack?) = ui {
            if(t is VideoTrack) track.value=t
            if(t is AudioTrack) t.setEnabled(true)
        }
        private fun sdpObserver(onSet:()->Unit = {},onCreate:(SessionDescription)->Unit = {}):SdpObserver = object:SdpObserver {
            override fun onCreateSuccess(s:SessionDescription) = ui { onCreate(s) }
            override fun onSetSuccess() = ui(onSet)
            override fun onCreateFailure(p0:String?) = ui { drop(this@Link) }
            override fun onSetFailure(p0:String?) = ui { drop(this@Link) }
        }
        private fun createObserver() = sdpObserver(onCreate={ s ->
            pc?.setLocalDescription(sdpObserver(onSet={
                db.runTransaction { tx ->
                    val snapshot=tx.get(doc)
                    if(snapshot.getString("attempt")!=attempt || snapshot.getString("state")!=(if(host)"requested" else "offered")) return@runTransaction false
                    tx.update(doc,mapOf((if(host)"offer" else "answer") to s.description,"state" to (if(host)"offered" else "answered")))
                    true
                }.addOnCompleteListener { result -> ui {
                    if(!result.isSuccessful || result.result!=true) drop(this)
                    else { localReady=true;outgoing.forEach(::send);outgoing.clear() }
                }}
            }),s)
        })
        private fun send(c:IceCandidate) {
            candidates.add(mapOf("senderUid" to startingUid,"mid" to c.sdpMid,"index" to c.sdpMLineIndex,"candidate" to c.sdp))
        }
        fun close() {
            if (closed) return
            closed=true;signal?.remove();ice?.remove()
            if(!host) track.value=null
            pc?.let { media.value?.closePeer(it) };pc=null
        }
    }
    private fun stop(message:String) {
        generation++
        request=null
        main.removeCallbacks(heartbeat)
        val stream=active.value
        val wasHost=hosting.value
        streamListener?.remove();streamListener=null
        sessionListener?.remove();sessionListener=null
        // Release render sinks before destroying their peer tracks.
        track.value=null
        media.value?.close()
        peers.values.forEach { it.close();closeRecord(it.doc,it.attempt) }
        peers.clear()
        if(wasHost && stream!=null) repo.endLiveStream(stream.streamId)
        media.value=null;active.value=null;hosting.value=false;busy.value=false;muted.value=false;connectedCount.value=0
        status.value=message
    }
    override fun onStop() {
        super.onStop()
        if(media.value!=null) stop("Broadcast or viewing stopped in background.")
    }
    override fun onDestroy() {
        destroyed=true;directoryListener?.remove()
        stop("Closed");main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
