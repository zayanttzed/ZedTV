package com.zedtv.network

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import com.zedtv.protocol.ControlMessage
import com.zedtv.protocol.RtcStatsPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/**
 * Local-LAN WebRTC screen sharing engine backed by io.getstream:stream-webrtc-android.
 * Operates peer-to-peer on the local network with zero mandatory cloud STUN/TURN servers.
 */
class WebRtcEngine(
  private val context: Context,
  private val localDeviceId: String,
  private val onSignal: (ControlMessage) -> Unit
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var eglBase: EglBase? = null
  private var factory: PeerConnectionFactory? = null
  private var peerConnection: PeerConnection? = null
  private var videoCapturer: VideoCapturer? = null
  private var surfaceTextureHelper: SurfaceTextureHelper? = null
  private var videoSource: VideoSource? = null
  private var audioSource: AudioSource? = null
  private var localVideoTrack: VideoTrack? = null
  private var localAudioTrack: AudioTrack? = null
  private var statsJob: Job? = null

  private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
  val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

  private val _stats = MutableStateFlow(RtcStatsPayload())
  val stats: StateFlow<RtcStatsPayload> = _stats.asStateFlow()

  private val _isActive = MutableStateFlow(false)
  val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

  private val _error = MutableStateFlow<String?>(null)
  val error: StateFlow<String?> = _error.asStateFlow()

  private var prevBytesSent = 0L
  private var prevBytesReceived = 0L
  private var prevStatsTs = 0L

  fun getEglBase(): EglBase {
    return eglBase ?: EglBase.create().also { eglBase = it }
  }

  private fun ensureFactory(): PeerConnectionFactory {
    factory?.let { return it }
    val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
      .setEnableInternalTracer(false)
      .createInitializationOptions()
    PeerConnectionFactory.initialize(initOptions)
    val eglCtx = getEglBase().eglBaseContext
    return PeerConnectionFactory.builder()
      .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglCtx, true, true))
      .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglCtx))
      .createPeerConnectionFactory()
      .also { factory = it }
  }

  private fun createPeerConnection(isSender: Boolean): PeerConnection? {
    val f = ensureFactory()
    // Empty ICE server list prioritizes direct host candidates on local Wi-Fi/Ethernet LAN.
    val rtcConfig = PeerConnection.RTCConfiguration(emptyList()).apply {
      sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
      continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
    }
    return f.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
      override fun onIceCandidate(candidate: IceCandidate) {
        onSignal(
          ControlMessage.RtcIceCandidate(
            sdpMid = candidate.sdpMid,
            sdpMLineIndex = candidate.sdpMLineIndex,
            candidate = candidate.sdp,
            fromDeviceId = localDeviceId
          )
        )
      }

      override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
        _stats.value = _stats.value.copy(connectionState = newState.name.lowercase())
        if (newState == PeerConnection.PeerConnectionState.CONNECTED) {
          startStatsPolling(isSender)
        } else if (newState == PeerConnection.PeerConnectionState.FAILED ||
          newState == PeerConnection.PeerConnectionState.CLOSED
        ) {
          statsJob?.cancel()
        }
      }

      override fun onTrack(transceiver: org.webrtc.RtpTransceiver?) {
        val track = transceiver?.receiver?.track()
        if (track is VideoTrack) {
          track.setEnabled(true)
          _remoteVideoTrack.value = track
        }
      }

      override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
      override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = Unit
      override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
      override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
      override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
      override fun onAddStream(stream: MediaStream?) = Unit
      override fun onRemoveStream(stream: MediaStream?) = Unit
      override fun onDataChannel(channel: DataChannel?) = Unit
      override fun onRenegotiationNeeded() = Unit
      override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) = Unit
    })
  }

  /**
   * Starts capturing the phone screen using an explicit user-approved MediaProjection intent.
   */
  fun startScreenShareSender(
    projectionData: Intent,
    width: Int = 1280,
    height: Int = 720,
    fps: Int = 30,
    withAudio: Boolean = false
  ) {
    stop()
    _error.value = null
    runCatching {
      val f = ensureFactory()
      val pc = createPeerConnection(isSender = true)
        ?: error("Unable to create WebRTC PeerConnection")
      peerConnection = pc

      val capturer = ScreenCapturerAndroid(
        projectionData,
        object : MediaProjection.Callback() {
          override fun onStop() {
            stop()
            onSignal(ControlMessage.RtcStop("projection_revoked"))
          }
        }
      )
      videoCapturer = capturer
      surfaceTextureHelper = SurfaceTextureHelper.create("ZedScreenCapture", getEglBase().eglBaseContext)
      val vSource = f.createVideoSource(true)
      videoSource = vSource
      capturer.initialize(surfaceTextureHelper, context.applicationContext, vSource.capturerObserver)
      capturer.startCapture(width, height, fps)

      val vTrack = f.createVideoTrack("zed_screen_video", vSource).apply { setEnabled(true) }
      localVideoTrack = vTrack
      pc.addTrack(vTrack, listOf("zed_screen_stream"))

      if (withAudio) {
        val aSource = f.createAudioSource(MediaConstraints())
        audioSource = aSource
        val aTrack = f.createAudioTrack("zed_screen_audio", aSource).apply { setEnabled(true) }
        localAudioTrack = aTrack
        pc.addTrack(aTrack, listOf("zed_screen_stream"))
      }

      onSignal(
        ControlMessage.RtcStartRequest(
          senderDeviceId = localDeviceId,
          senderName = android.os.Build.MODEL,
          withAudio = withAudio,
          width = width,
          height = height,
          fps = fps
        )
      )

      val constraints = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
      }
      pc.createOffer(object : SimpleSdpObserver() {
        override fun onCreateSuccess(sdp: SessionDescription) {
          pc.setLocalDescription(SimpleSdpObserver(), sdp)
          onSignal(ControlMessage.RtcOffer(sdp = sdp.description, senderDeviceId = localDeviceId))
        }
        override fun onCreateFailure(error: String?) {
          _error.value = error ?: "Failed to create WebRTC offer"
        }
      }, constraints)

      _isActive.value = true
      _stats.value = _stats.value.copy(width = width, height = height, fps = fps, connectionState = "connecting")
    }.onFailure { err ->
      _error.value = err.message ?: "Unable to start screen sharing"
      stop()
    }
  }

  /**
   * Receiver side: handles incoming SDP offer from a phone and sends back an SDP answer.
   */
  fun handleRemoteOffer(offerSdp: String) {
    stop()
    _error.value = null
    runCatching {
      val pc = createPeerConnection(isSender = false)
        ?: error("Unable to initialize receiver PeerConnection")
      peerConnection = pc
      pc.setRemoteDescription(
        SimpleSdpObserver(),
        SessionDescription(SessionDescription.Type.OFFER, offerSdp)
      )
      val constraints = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
      }
      pc.createAnswer(object : SimpleSdpObserver() {
        override fun onCreateSuccess(sdp: SessionDescription) {
          pc.setLocalDescription(SimpleSdpObserver(), sdp)
          onSignal(ControlMessage.RtcAnswer(sdp = sdp.description, receiverDeviceId = localDeviceId))
        }
        override fun onCreateFailure(error: String?) {
          _error.value = error ?: "Failed to create WebRTC answer"
        }
      }, constraints)
      _isActive.value = true
      _stats.value = _stats.value.copy(connectionState = "connecting")
    }.onFailure { err ->
      _error.value = err.message ?: "WebRTC receiver failed"
    }
  }

  fun handleRemoteAnswer(answerSdp: String) {
    peerConnection?.setRemoteDescription(
      SimpleSdpObserver(),
      SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
    )
  }

  fun addIceCandidate(sdpMid: String?, sdpMLineIndex: Int, candidate: String) {
    peerConnection?.addIceCandidate(IceCandidate(sdpMid, sdpMLineIndex, candidate))
  }

  private fun startStatsPolling(isSender: Boolean) {
    statsJob?.cancel()
    statsJob = scope.launch {
      while (isActive) {
        val pc = peerConnection ?: break
        pc.getStats { report ->
          val now = System.currentTimeMillis()
          var fps = _stats.value.fps
          var width = _stats.value.width
          var height = _stats.value.height
          var bytes = 0L
          var rttMs = _stats.value.rttMs
          var lossPct = 0f

          report.statsMap.values.forEach { stat ->
            when (stat.type) {
              if (isSender) "outbound-rtp" else "inbound-rtp" -> {
                val kind = stat.members["kind"] as? String ?: stat.members["mediaType"] as? String
                if (kind == "video") {
                  (stat.members["framesPerSecond"] as? Number)?.let { fps = it.toInt() }
                  (stat.members["frameWidth"] as? Number)?.let { width = it.toInt() }
                  (stat.members["frameHeight"] as? Number)?.let { height = it.toInt() }
                  val key = if (isSender) "bytesSent" else "bytesReceived"
                  (stat.members[key] as? Number)?.let { bytes = it.toLong() }
                  val lost = (stat.members["packetsLost"] as? Number)?.toFloat() ?: 0f
                  val total = (stat.members[if (isSender) "packetsSent" else "packetsReceived"] as? Number)?.toFloat() ?: 1f
                  if (total > 0) lossPct = (lost / total * 100f).coerceIn(0f, 100f)
                }
              }
              "candidate-pair" -> {
                val state = stat.members["state"] as? String
                if (state == "succeeded") {
                  (stat.members["currentRoundTripTime"] as? Number)?.let {
                    rttMs = (it.toDouble() * 1000.0).toLong()
                  }
                }
              }
            }
          }

          val dtSec = if (prevStatsTs > 0) ((now - prevStatsTs) / 1000.0).coerceAtLeast(0.5) else 1.0
          val prev = if (isSender) prevBytesSent else prevBytesReceived
          val kbps = if (prev > 0 && bytes >= prev) {
            (((bytes - prev) * 8.0) / 1000.0 / dtSec).toInt()
          } else 0
          if (isSender) prevBytesSent = bytes else prevBytesReceived = bytes
          prevStatsTs = now

          val updated = RtcStatsPayload(
            fps = fps,
            bitrateKbps = kbps,
            width = width,
            height = height,
            rttMs = rttMs,
            packetLossPercent = lossPct,
            connectionState = "connected"
          )
          _stats.value = updated
          if (isSender) {
            onSignal(ControlMessage.RtcStats(updated))
          }
        }
        delay(1500L)
      }
    }
  }

  fun stop() {
    statsJob?.cancel()
    statsJob = null
    runCatching { videoCapturer?.stopCapture() }
    runCatching { videoCapturer?.dispose() }
    videoCapturer = null
    runCatching { surfaceTextureHelper?.dispose() }
    surfaceTextureHelper = null
    runCatching { localVideoTrack?.dispose() }
    localVideoTrack = null
    runCatching { localAudioTrack?.dispose() }
    localAudioTrack = null
    runCatching { videoSource?.dispose() }
    videoSource = null
    runCatching { audioSource?.dispose() }
    audioSource = null
    runCatching { peerConnection?.close() }
    runCatching { peerConnection?.dispose() }
    peerConnection = null
    _remoteVideoTrack.value = null
    _isActive.value = false
    prevBytesSent = 0L
    prevBytesReceived = 0L
    prevStatsTs = 0L
    _stats.value = RtcStatsPayload(connectionState = "idle")
  }

  fun release() {
    stop()
    runCatching { factory?.dispose() }
    factory = null
    runCatching { eglBase?.release() }
    eglBase = null
  }

  private open class SimpleSdpObserver : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription) = Unit
    override fun onSetSuccess() = Unit
    override fun onCreateFailure(error: String?) = Unit
    override fun onSetFailure(error: String?) = Unit
  }
}
