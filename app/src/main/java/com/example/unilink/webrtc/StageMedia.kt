package com.example.unilink.webrtc

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.webrtc.*

/** One capture pipeline, independent unidirectional peer connections per viewer. Main-thread owned. */
class StageMedia(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val egl = EglBase.create()
    private val factory: PeerConnectionFactory
    private var camera: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var audioSource: AudioSource? = null
    var video: VideoTrack? = null
        private set
    private var audio: AudioTrack? = null
    private val peers = mutableSetOf<PeerConnection>()
    private val renderers = mutableMapOf<SurfaceViewRenderer, VideoTrack>()
    private var closed = false
    init {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext)).createPeerConnectionFactory()
    }
    fun capture(onReady: (Boolean) -> Unit) {
        try {
            val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) Camera2Enumerator(context) else Camera1Enumerator(false)
            val names = enumerator.deviceNames.sortedByDescending { enumerator.isFrontFacing(it) }
            val capturer = names.firstNotNullOfOrNull { enumerator.createCapturer(it, null) } ?: error("No camera")
            camera = capturer
            val source = factory.createVideoSource(false)
            videoSource = source
            val texture = SurfaceTextureHelper.create("StageCapture", egl.eglBaseContext)
            helper = texture
            val delegate = source.capturerObserver
            capturer.initialize(texture, context, object : CapturerObserver {
                override fun onCapturerStarted(success: Boolean) {
                    delegate.onCapturerStarted(success)
                    main.post { if (!closed) onReady(success && video != null && audio != null) }
                }
                override fun onCapturerStopped() = delegate.onCapturerStopped()
                override fun onFrameCaptured(frame: VideoFrame) = delegate.onFrameCaptured(frame)
            })
            video = factory.createVideoTrack("stage-video", source)
            val a = factory.createAudioSource(MediaConstraints())
            audioSource = a
            audio = factory.createAudioTrack("stage-audio", a)
            // Deliberately conservative pilot: independent encoders use host uplink.
            capturer.startCapture(640, 480, 24)
        } catch (_: Exception) { onReady(false) }
    }
    fun peer(host: Boolean, observer: PeerConnection.Observer): PeerConnection {
        check(!closed)
        val config = PeerConnection.RTCConfiguration(listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        ))
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        val pc = factory.createPeerConnection(config, observer) ?: error("Peer unavailable")
        peers.add(pc)
        try {
        if (host) {
            val direction = RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_ONLY, listOf("stage"))
            val sender = pc.addTransceiver(checkNotNull(video), direction)?.sender ?: error("Video sender unavailable")
            pc.addTransceiver(checkNotNull(audio), direction) ?: error("Audio sender unavailable")
            runCatching {
                val parameters = sender.parameters
                parameters.encodings.firstOrNull()?.maxBitrateBps = 650_000
                sender.parameters = parameters
            }
        }
        return pc
        } catch (e: Exception) {
            closePeer(pc)
            throw e
        }
    }
    fun attach(view: SurfaceViewRenderer, track: VideoTrack, mirror: Boolean) {
        if (closed) return
        view.init(egl.eglBaseContext, null)
        view.setMirror(mirror)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        renderers[view] = track
        track.addSink(view)
    }
    fun detach(view: SurfaceViewRenderer) {
        val track = renderers.remove(view) ?: return
        runCatching { track.removeSink(view) }
        runCatching { view.release() }
    }
    fun mute(muted: Boolean) { audio?.setEnabled(!muted) }
    fun switchCamera(onDone: (Boolean) -> Unit) {
        camera?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) { main.post { if (!closed) onDone(isFrontCamera) } }
            override fun onCameraSwitchError(errorDescription: String?) {}
        })
    }
    fun closePeer(pc: PeerConnection) {
        if (!peers.remove(pc)) return
        runCatching { pc.close() }; runCatching { pc.dispose() }
    }
    fun close() {
        if (closed) return
        closed = true
        renderers.keys.toList().forEach(::detach)
        peers.toList().forEach(::closePeer)
        runCatching { camera?.stopCapture() }; runCatching { camera?.dispose() }
        runCatching { video?.dispose() }; runCatching { audio?.dispose() }
        runCatching { videoSource?.dispose() }; runCatching { audioSource?.dispose() }
        runCatching { helper?.dispose() }; runCatching { factory.dispose() }; runCatching { egl.release() }
    }
}
