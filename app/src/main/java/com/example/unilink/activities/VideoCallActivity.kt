package com.example.unilink.activities

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import coil.load
import coil.transform.CircleCropTransformation
import com.example.unilink.R
import com.example.unilink.utils.CallSession
import com.example.unilink.utils.ThemeUtils
import com.example.unilink.databinding.ActivityVideoCallBinding
import com.example.unilink.webrtc.WebRtcClient
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import org.webrtc.*
import java.util.Locale

class VideoCallActivity : AppCompatActivity() {
    private lateinit var binding: ActivityVideoCallBinding
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val handler = Handler(Looper.getMainLooper())
    private var rtc: WebRtcClient? = null
    private var callListener: ListenerRegistration? = null
    private var iceListener: ListenerRegistration? = null
    private var remoteTrack: VideoTrack? = null
    private var channelId = ""
    private var partnerId = ""
    private var uid = ""
    private var isOffer = false
    private var random = false
    private var closing = false
    private var remoteSdpSet = false
    private var remoteSdpPending = false
    private var localPublished = false
    private var connectedAt = 0L
    private var connected = false
    private var audioConfigured = false
    private var previousMode = AudioManager.MODE_NORMAL
    private var previousSpeaker = false
    private var speaker = true
    private var cameraOn = true
    private var remoteCameraOn = true
    private var renderersInitialized = false
    private val outgoing = ArrayList<IceCandidate>()
    private val incoming = ArrayList<IceCandidate>()
    private val terminal = setOf("ended_by_user", "skipped", "declined", "ended", "failed", "missed")
    private val callRef get() = db.collection("calls").document(channelId)
    private val audio get() = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val tick = object : Runnable {
        override fun run() {
            if (closing || connectedAt == 0L) return
            val seconds = (SystemClock.elapsedRealtime() - connectedAt) / 1000
            binding.tvDuration.text = String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
            handler.postDelayed(this, 1000)
        }
    }
    private val timeout = Runnable {
        if (!closing && !connected) {
            if (isOffer && !random && !remoteSdpSet && !remoteSdpPending) finishCall("missed", "No answer")
            else finishCall("failed", "Connection timed out. Try calling again.")
        }
    }

    private fun ui(action: () -> Unit) = runOnUiThread {
        if (!closing && !isFinishing && !isDestroyed) action()
    }
    private fun status(text: String, color: Int = 0xFFB5C8D7.toInt()) {
        binding.tvCallStatus.text = text
        binding.tvCallStatus.setTextColor(color)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityVideoCallBinding.inflate(layoutInflater)
        setContentView(binding.root)
        channelId = intent.getStringExtra("channelId").orEmpty()
        partnerId = intent.getStringExtra("partnerId").orEmpty()
        uid = auth.currentUser?.uid.orEmpty()
        isOffer = intent.getBooleanExtra("isOffer", false)
        // An inbox document must never select the random-match path by its ID.
        random = intent.getBooleanExtra("isRandomMatch", false)
        if (uid.isBlank() || partnerId.isBlank() || partnerId == uid || channelId.isBlank() ||
            channelId.length > 180 || channelId.contains('/')) {
            Toast.makeText(this, "Invalid or expired call", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        if (!StudentSession.allows(auth.currentUser) ||
            (ThemeUtils.isAppLockEnabled(this) && !ThemeUtils.isBiometricSessionPassed())) {
            startActivity(Intent(this, SplashActivity::class.java).putExtra("openNotifications", true))
            closing = true
            finish()
            return
        }
        com.example.unilink.utils.NotificationHelper.cancelCallNotification(this, channelId)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.topBar.updateLayoutParams<android.view.ViewGroup.MarginLayoutParams> { topMargin = bars.top + dp(12) }
            binding.controlsDock.updateLayoutParams<android.view.ViewGroup.MarginLayoutParams> { bottomMargin = bars.bottom + dp(12) }
            insets
        }
        binding.tvPartnerName.text = intent.getStringExtra("partnerName") ?: "Campus peer"
        binding.tvCallTypeBadge.text = if (random) "SPEEDLINK" else "VIDEO CALL"
        binding.btnSkipPeer.visibility = if (random) View.VISIBLE else View.GONE
        status(if (isOffer) "Calling…" else "Connecting…")
        com.example.unilink.repository.UserRepository().getUserById(partnerId) { user ->
            ui {
                user?.name?.takeIf { it.isNotBlank() }?.let { binding.tvPartnerName.text = it }
                user?.profileImageUrl?.let { binding.ivPartnerAvatar.load(it) { transformations(CircleCropTransformation()) } }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { finishCall("ended_by_user") }
        })
        setupControls()
        controlsEnabled(false)
        if (random) {
            val queue = db.collection("matchQueue")
            queue.document(uid).get(com.google.firebase.firestore.Source.SERVER).addOnCompleteListener(this) { task ->
                ui {
                    val ticket = if (task.isSuccessful) task.result else null
                    val joinedAt = ticket?.getTimestamp("joinedAt")?.toDate()?.time
                    if (ticket == null || ticket.getString("peer") != partnerId || ticket.getString("callId") != channelId ||
                        joinedAt == null || CallSession.remaining(joinedAt, System.currentTimeMillis()) == 0L) {
                        finishCall(null, "This match expired. Please retry.")
                    } else requestMedia()
                }
            }
        } else if (isOffer) requestMedia()
        else {
            // A stale notification must not start the camera or microphone.
            callRef.get(com.google.firebase.firestore.Source.SERVER).addOnCompleteListener(this) { task ->
                ui {
                    val doc = if (task.isSuccessful) task.result else null
                    val created = doc?.getTimestamp("createdAt")?.toDate()?.time
                    val expired = CallSession.remaining(created, System.currentTimeMillis()) == 0L
                    if (doc == null || !doc.exists() || doc.getString("status") != "active" ||
                        doc.getString("callerId") != partnerId || doc.getString("calleeId") != uid ||
                        doc.get("offer") == null || doc.get("answer") != null || expired) {
                        finishCall(null, "This call is no longer available.")
                    } else requestMedia()
                }
            }
        }
    }

    private fun requestMedia() {
        if (checkPermissions()) initRtc()
        else ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO), 101)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun controlsEnabled(enabled: Boolean) {
        binding.btnMute.isEnabled = enabled
        binding.btnCamera.isEnabled = enabled
        binding.btnSwitchCamera.isEnabled = enabled
        binding.btnSpeaker.isEnabled = enabled
    }
    private fun setupControls() {
        binding.btnEndCall.setOnClickListener { finishCall("ended_by_user") }
        binding.btnMute.setOnClickListener {
            val client = rtc ?: return@setOnClickListener
            client.toggleAudio()
            val muted = client.isAudioMuted()
            binding.btnMute.setImageResource(if (muted) R.drawable.ic_call_mic_off else R.drawable.ic_call_mic)
            binding.btnMute.contentDescription = if (muted) "Unmute microphone" else "Mute microphone"
            tint(binding.btnMute, muted)
        }
        binding.btnCamera.setOnClickListener {
            val client = rtc ?: return@setOnClickListener
            if (!client.setCameraEnabled(!cameraOn)) {
                Toast.makeText(this, "Camera unavailable", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            cameraOn = !cameraOn
            binding.localVideoView.visibility = if (cameraOn) View.VISIBLE else View.INVISIBLE
            binding.tvCameraOff.visibility = if (cameraOn) View.GONE else View.VISIBLE
            binding.btnCamera.setImageResource(if (cameraOn) R.drawable.ic_call_video else R.drawable.ic_call_video_off)
            binding.btnCamera.contentDescription = if (cameraOn) "Turn camera off" else "Turn camera on"
            binding.btnSwitchCamera.isEnabled = cameraOn
            tint(binding.btnCamera, !cameraOn)
            if (localPublished) callRef.update(if (isOffer) "callerCamera" else "calleeCamera", cameraOn)
        }
        binding.btnSwitchCamera.setOnClickListener {
            rtc?.switchCamera { front -> ui { binding.localVideoView.setMirror(front) } }
        }
        binding.btnSpeaker.setOnClickListener {
            try {
                speaker = !speaker
                audio.isSpeakerphoneOn = speaker
                speaker = audio.isSpeakerphoneOn
                binding.btnSpeaker.contentDescription = if (speaker) "Switch to earpiece" else "Switch to speaker"
                tint(binding.btnSpeaker, speaker)
            } catch (_: Exception) { Toast.makeText(this, "Audio route unavailable", Toast.LENGTH_SHORT).show() }
        }
        binding.btnSkipPeer.setOnClickListener {
            if (!random || closing) return@setOnClickListener
            val next = Intent(this, RandomMatchActivity::class.java).putExtra("skipPartnerId", partnerId)
            finishCall("skipped")
            startActivity(next)
        }
    }
    private fun tint(button: com.google.android.material.floatingactionbutton.FloatingActionButton, active: Boolean) {
        button.backgroundTintList = ColorStateList.valueOf(if (active) 0xFF315E68.toInt() else 0xFF263849.toInt())
    }

    private val observer = object : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) = ui {
            if (localPublished) sendCandidate(candidate) else if (outgoing.size < 256) outgoing.add(candidate)
        }
        override fun onTrack(transceiver: RtpTransceiver?) { attachTrack(transceiver?.receiver?.track()) }
        override fun onAddStream(stream: MediaStream) {
            stream.audioTracks.firstOrNull()?.let(::attachTrack)
            stream.videoTracks.firstOrNull()?.let(::attachTrack)
        }
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = ui {
            when (state) {
                PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> {
                    connected = true
                    handler.removeCallbacks(timeout)
                    status("Connected", 0xFF75E0CB.toInt())
                    if (connectedAt == 0L) {
                        connectedAt = SystemClock.elapsedRealtime()
                        binding.tvDuration.visibility = View.VISIBLE
                        handler.post(tick)
                    }
                }
                PeerConnection.IceConnectionState.DISCONNECTED -> {
                    connected = false
                    status("Reconnecting…", 0xFFFFC66D.toInt())
                    handler.removeCallbacks(timeout)
                    handler.postDelayed(timeout, 20_000)
                }
                PeerConnection.IceConnectionState.FAILED, PeerConnection.IceConnectionState.CLOSED ->
                    finishCall("failed", "Connection lost. Try calling again.")
                PeerConnection.IceConnectionState.CHECKING -> status("Connecting…")
                else -> Unit
            }
        }
        override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
        override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
        override fun onIceConnectionReceivingChange(p0: Boolean) {}
        override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
        override fun onRemoveStream(p0: MediaStream?) {}
        override fun onDataChannel(p0: DataChannel?) {}
        override fun onRenegotiationNeeded() {}
    }

    private fun attachTrack(track: MediaStreamTrack?) = ui {
        when (track) {
            is AudioTrack -> { track.setEnabled(true); track.setVolume(1.0) }
            is VideoTrack -> {
                remoteTrack?.removeSink(binding.remoteVideoView)
                remoteTrack = track
                track.setEnabled(true)
                track.addSink(binding.remoteVideoView)
                renderRemote()
            }
        }
    }
    private fun renderRemote() {
        val visible = remoteTrack != null && remoteCameraOn
        binding.remoteVideoView.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        binding.tvRemotePlaceholder.visibility = if (visible) View.GONE else View.VISIBLE
        binding.tvRemotePlaceholder.text = if (!remoteCameraOn) "Peer camera is off" else "Waiting for video"
    }

    private fun initRtc() {
        if (closing || rtc != null) return
        try {
            previousMode = audio.mode
            previousSpeaker = audio.isSpeakerphoneOn
            audioConfigured = true
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            audio.isSpeakerphoneOn = true
            speaker = audio.isSpeakerphoneOn
            tint(binding.btnSpeaker, speaker)
            val client = WebRtcClient(this, observer)
            rtc = client
            client.createPeerConnection(listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80").setUsername("openrelayproject").setPassword("openrelayproject").createIceServer(),
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443").setUsername("openrelayproject").setPassword("openrelayproject").createIceServer()
            ))
            val egl = client.getEglContext()
            binding.remoteVideoView.init(egl, null)
            renderersInitialized = true
            binding.remoteVideoView.setEnableHardwareScaler(true)
            binding.localVideoView.setZOrderMediaOverlay(true)
            binding.localVideoView.init(egl, null)
            binding.localVideoView.setMirror(true)
            client.startLocalVideo(binding.localVideoView)
            if (!client.hasLocalMedia()) {
                finishCall("failed", "Camera or microphone could not start.")
                return
            }
            controlsEnabled(true)
            listen()
            handler.postDelayed(timeout, CallSession.WINDOW_MS)
            if (isOffer) client.createOffer(createObserver())
        } catch (e: Exception) {
            Log.w("VideoCall", "Media initialization failed", e)
            finishCall("failed", "Camera or microphone could not start.")
        }
    }

    private fun createObserver(): SdpObserver = object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) = ui {
            rtc?.setLocalDescription(sdp, object : SdpObserver {
                override fun onCreateSuccess(p0: SessionDescription?) {}
                override fun onCreateFailure(p0: String?) {}
                override fun onSetSuccess() = ui { publishSdp(sdp) }
                override fun onSetFailure(p0: String?) = ui { finishCall("failed", "Call setup failed.") }
            })
        }
        override fun onSetSuccess() {}
        override fun onCreateFailure(p0: String?) = ui { finishCall("failed", "Call setup failed.") }
        override fun onSetFailure(p0: String?) = ui { finishCall("failed", "Call setup failed.") }
    }

    private fun publishSdp(sdp: SessionDescription) {
        val payload = mapOf("type" to sdp.type.canonicalForm(), "description" to sdp.description)
        // Never revive a call that has already ended; unique direct-call IDs prevent stale SDP.
        db.runTransaction { tx ->
            val doc = tx.get(callRef)
            if (doc.getString("status") in terminal) return@runTransaction false
            if (isOffer) {
                if (doc.exists()) return@runTransaction false
                tx.set(callRef, mapOf("offer" to payload, "callerId" to uid, "calleeId" to partnerId,
                    "callerCamera" to cameraOn, "status" to "active", "createdAt" to FieldValue.serverTimestamp()))
            } else {
                if (!doc.exists() || doc.getString("status") != "active" ||
                    doc.getString("callerId") != partnerId || doc.getString("calleeId") != uid) return@runTransaction false
                if (doc.get("answer") != null || doc.get("offer") == null ||
                    CallSession.remaining(doc.getTimestamp("createdAt")?.toDate()?.time, System.currentTimeMillis()) == 0L)
                    return@runTransaction false
                tx.update(callRef, mapOf("answer" to payload, "calleeCamera" to cameraOn))
            }
            true
        }.addOnSuccessListener { accepted -> ui {
            if (!accepted) { finishCall(null, "This call is no longer available."); return@ui }
            localPublished = true
            callRef.update(if (isOffer) "callerCamera" else "calleeCamera", cameraOn)
            outgoing.forEach(::sendCandidate)
            outgoing.clear()
            if (isOffer && !random) {
                com.example.unilink.repository.NotificationRepository().sendNotification(
                    receiverUid = partnerId, type = "video_call", title = "Incoming video call",
                    message = "A campus peer is calling", targetId = channelId)
            }
        }}.addOnFailureListener { ui { finishCall("failed", "Could not connect to signaling server.") } }
    }

    private fun listen() {
        callListener = callRef.addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { doc, error -> ui {
            if (error != null) { finishCall("failed", "Signaling unavailable."); return@ui }
            if (doc == null || !doc.exists()) return@ui
            val expectedCaller = if (isOffer) uid else partnerId
            val expectedCallee = if (isOffer) partnerId else uid
            if (doc.getString("callerId") != expectedCaller || doc.getString("calleeId") != expectedCallee) {
                finishCall(null, "Invalid call participants."); return@ui
            }
            if (doc.getString("status") in terminal) {
                val reason = when (doc.getString("status")) {
                    "declined" -> "Call declined"
                    "failed" -> "Call failed"
                    "missed" -> "No answer"
                    else -> "Call ended"
                }
                finishCall(null, reason); return@ui
            }
            if (iceListener == null && !doc.metadata.hasPendingWrites()) listenForCandidates()
            remoteCameraOn = doc.getBoolean(if (isOffer) "calleeCamera" else "callerCamera") ?: true
            renderRemote()
            if (remoteSdpSet || remoteSdpPending) return@ui
            val key = if (isOffer) "answer" else "offer"
            val description = (doc.get(key) as? Map<*, *>)?.get("description") as? String ?: return@ui
            remoteSdpPending = true
            val type = if (isOffer) SessionDescription.Type.ANSWER else SessionDescription.Type.OFFER
            rtc?.setRemoteDescription(SessionDescription(type, description), object : SdpObserver {
                override fun onCreateSuccess(p0: SessionDescription?) {}
                override fun onCreateFailure(p0: String?) {}
                override fun onSetSuccess() = ui {
                    remoteSdpSet = true
                    remoteSdpPending = false
                    incoming.forEach { rtc?.addIceCandidate(it) }
                    incoming.clear()
                    if (!isOffer) rtc?.createAnswer(createObserver())
                }
                override fun onSetFailure(p0: String?) = ui { finishCall("failed", "Could not negotiate call.") }
            })
        }}
    }

    private fun listenForCandidates() {
        iceListener = callRef.collection("candidates").addSnapshotListener { snap, error -> ui {
            if (error != null || snap == null) { finishCall("failed", "Could not receive connection details."); return@ui }
            snap.documentChanges.filter { it.type == DocumentChange.Type.ADDED }.forEach { change ->
                val data = change.document
                if (data.getString("senderId") != partnerId) return@forEach
                val sdp = data.getString("candidate") ?: return@forEach
                val index = data.getLong("sdpMLineIndex")?.toInt() ?: return@forEach
                val candidate = IceCandidate(data.getString("sdpMid"), index, sdp)
                if (remoteSdpSet) rtc?.addIceCandidate(candidate) else if (incoming.size < 256) incoming.add(candidate)
            }
        }}
    }

    private fun sendCandidate(candidate: IceCandidate) {
        callRef.collection("candidates").add(mapOf("senderId" to uid, "sdpMid" to candidate.sdpMid,
            "sdpMLineIndex" to candidate.sdpMLineIndex, "candidate" to candidate.sdp))
    }

    private fun finishCall(newStatus: String?, message: String? = null) {
        if (closing) return
        closing = true
        handler.removeCallbacksAndMessages(null)
        if (newStatus != null && channelId.isNotBlank() && uid.isNotBlank() && partnerId.isNotBlank()) {
            db.runTransaction { tx ->
                val doc = tx.get(callRef)
                val caller = if (isOffer) uid else partnerId
                val callee = if (isOffer) partnerId else uid
                if (doc.exists() && doc.getString("callerId") == caller && doc.getString("calleeId") == callee &&
                    doc.getString("status") !in terminal) {
                    tx.update(callRef, mapOf("status" to newStatus, "endedAt" to FieldValue.serverTimestamp()))
                } else if (!doc.exists() && isOffer) {
                    // Tombstone prevents an in-flight offer write from creating a ghost call.
                    tx.set(callRef, mapOf("callerId" to caller, "calleeId" to callee,
                        "status" to newStatus, "endedAt" to FieldValue.serverTimestamp()))
                }
                null
            }
        }
        if (random && auth.currentUser?.uid == uid) {
            val ticket = db.collection("matchQueue").document(uid)
            db.runTransaction { tx ->
                if (tx.get(ticket).getString("callId") == channelId) tx.delete(ticket)
                true
            }
        }
        if (message != null) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun checkPermissions() = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        .all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            if (checkPermissions()) initRtc()
            else finishCall("declined", "Camera and microphone permissions are required.")
        }
    }

    override fun onStop() {
        super.onStop()
        // No background recording without a foreground call service.
        if (!isChangingConfigurations && !closing && rtc != null) finishCall("ended_by_user")
    }

    override fun onDestroy() {
        closing = true
        handler.removeCallbacksAndMessages(null)
        callListener?.remove()
        iceListener?.remove()
        if (renderersInitialized) {
            runCatching { remoteTrack?.removeSink(binding.remoteVideoView) }
            runCatching { rtc?.detachLocalSink(binding.localVideoView) }
            runCatching { binding.localVideoView.release() }
            runCatching { binding.remoteVideoView.release() }
        }
        runCatching { rtc?.close() }
        rtc = null
        if (audioConfigured) {
            runCatching { audio.isSpeakerphoneOn = previousSpeaker }
            runCatching { audio.mode = previousMode }
        }
        super.onDestroy()
    }
}
