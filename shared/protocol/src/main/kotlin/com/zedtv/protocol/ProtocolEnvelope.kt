package com.zedtv.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class RemoteKey {
  UP,
  DOWN,
  LEFT,
  RIGHT,
  OK,
  BACK,
  HOME,
  MENU,
  VOL_UP,
  VOL_DOWN,
  MUTE,
  PLAY_PAUSE,
  PLAY,
  PAUSE,
  STOP,
  NEXT,
  PREV,
  REWIND,
  FAST_FORWARD,
  CH_UP,
  CH_DOWN,
  POWER,
  SETTINGS,
  SUBTITLES,
  INPUT
}

@Serializable
enum class ReceiverMode {
  DASHBOARD,
  PAIRING,
  PHOTOS,
  VIDEO,
  MUSIC,
  FILES,
  SCREEN_SHARE,
  SESSIONS,
  DIAGNOSTICS
}

@Serializable
enum class KeySpecial {
  BACKSPACE,
  ENTER,
  SPACE,
  CLEAR,
  TAB,
  DELETE,
  ESCAPE
}

@Serializable
data class TrackItem(
  val id: String,
  val title: String,
  val artist: String = "Unknown Artist",
  val album: String = "",
  val url: String,
  val relativePath: String = "",
  val mimeType: String = "audio/mpeg",
  val durationMs: Long = 0L,
  val artworkUrl: String? = null
)

@Serializable
data class PhotoItem(
  val id: String,
  val title: String,
  val url: String,
  val relativePath: String = "",
  val sizeBytes: Long = 0L
)

@Serializable
data class SubtitleTrackRef(
  val id: String,
  val label: String,
  val url: String,
  val mimeType: String = "application/x-subrip"
)

@Serializable
data class PlaybackSnapshot(
  val mode: ReceiverMode = ReceiverMode.DASHBOARD,
  val isPlaying: Boolean = false,
  val title: String = "",
  val subtitle: String = "",
  val mediaUrl: String = "",
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val volumePercent: Int = 50,
  val isMuted: Boolean = false,
  val photoIndex: Int = 0,
  val photoCount: Int = 0,
  val slideshowActive: Boolean = false,
  val activeSubtitleId: String? = null,
  val queueSize: Int = 0,
  val queueIndex: Int = 0,
  val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class ConnectedSessionSummary(
  val sessionId: String,
  val deviceId: String,
  val deviceName: String,
  val connectedAtMs: Long,
  val lastSeenMs: Long,
  val ipAddress: String = "",
  val isScreenSharing: Boolean = false
)

@Serializable
data class RtcStatsPayload(
  val fps: Int = 0,
  val bitrateKbps: Int = 0,
  val width: Int = 0,
  val height: Int = 0,
  val rttMs: Long = 0L,
  val packetLossPercent: Float = 0f,
  val connectionState: String = "idle"
)

@Serializable
sealed interface ControlMessage {
  @Serializable
  @SerialName("hello")
  data class Hello(
    val device: DeviceInfo,
    val sessionId: String
  ) : ControlMessage

  @Serializable
  @SerialName("ping")
  data class Ping(
    val id: Long,
    val sentAtMs: Long = System.currentTimeMillis()
  ) : ControlMessage

  @Serializable
  @SerialName("pong")
  data class Pong(
    val id: Long,
    val sentAtMs: Long,
    val receivedAtMs: Long = System.currentTimeMillis()
  ) : ControlMessage

  @Serializable
  @SerialName("remote_key")
  data class RemoteKeyCommand(
    val key: RemoteKey,
    val longPress: Boolean = false
  ) : ControlMessage

  @Serializable
  @SerialName("touchpad_move")
  data class TouchpadMove(
    val dx: Float,
    val dy: Float
  ) : ControlMessage

  @Serializable
  @SerialName("touchpad_click")
  data class TouchpadClick(
    val isRightClick: Boolean = false
  ) : ControlMessage

  @Serializable
  @SerialName("touchpad_scroll")
  data class TouchpadScroll(
    val dx: Float,
    val dy: Float
  ) : ControlMessage

  @Serializable
  @SerialName("text_input")
  data class TextInput(
    val text: String,
    val append: Boolean = true
  ) : ControlMessage

  @Serializable
  @SerialName("text_special")
  data class TextSpecialKey(
    val key: KeySpecial
  ) : ControlMessage

  @Serializable
  @SerialName("clipboard_sync")
  data class ClipboardSync(
    val text: String
  ) : ControlMessage

  @Serializable
  @SerialName("keypad_digit")
  data class KeypadDigit(
    val digit: String
  ) : ControlMessage

  @Serializable
  @SerialName("volume_set")
  data class VolumeSet(
    val percent: Int
  ) : ControlMessage

  @Serializable
  @SerialName("open_mode")
  data class OpenMode(
    val mode: ReceiverMode
  ) : ControlMessage

  @Serializable
  @SerialName("photo_show")
  data class PhotoShow(
    val photos: List<PhotoItem>,
    val startIndex: Int = 0,
    val slideshow: Boolean = false,
    val intervalSeconds: Int = 5
  ) : ControlMessage

  @Serializable
  @SerialName("photo_control")
  data class PhotoControl(
    val action: String, // next, prev, toggle_slideshow, zoom_in, zoom_out, reset_zoom
    val index: Int? = null,
    val scale: Float? = null
  ) : ControlMessage

  @Serializable
  @SerialName("video_play")
  data class VideoPlay(
    val title: String,
    val url: String,
    val relativePath: String = "",
    val mimeType: String = "video/mp4",
    val startPositionMs: Long = 0L,
    val subtitles: List<SubtitleTrackRef> = emptyList()
  ) : ControlMessage

  @Serializable
  @SerialName("media_seek")
  data class MediaSeek(
    val positionMs: Long
  ) : ControlMessage

  @Serializable
  @SerialName("video_subtitle")
  data class VideoSubtitleSelect(
    val subtitleId: String?
  ) : ControlMessage

  @Serializable
  @SerialName("music_play")
  data class MusicPlay(
    val tracks: List<TrackItem>,
    val startIndex: Int = 0,
    val shuffle: Boolean = false,
    val repeatMode: String = "off" // off, one, all
  ) : ControlMessage

  @Serializable
  @SerialName("music_queue_add")
  data class MusicQueueAdd(
    val track: TrackItem
  ) : ControlMessage

  @Serializable
  @SerialName("playback_state")
  data class PlaybackState(
    val snapshot: PlaybackSnapshot
  ) : ControlMessage

  @Serializable
  @SerialName("files_updated")
  data class FilesUpdated(
    val reason: String = "refresh"
  ) : ControlMessage

  @Serializable
  @SerialName("rtc_start_request")
  data class RtcStartRequest(
    val senderDeviceId: String,
    val senderName: String,
    val withAudio: Boolean = false,
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 30
  ) : ControlMessage

  @Serializable
  @SerialName("rtc_offer")
  data class RtcOffer(
    val sdp: String,
    val senderDeviceId: String
  ) : ControlMessage

  @Serializable
  @SerialName("rtc_answer")
  data class RtcAnswer(
    val sdp: String,
    val receiverDeviceId: String
  ) : ControlMessage

  @Serializable
  @SerialName("rtc_ice")
  data class RtcIceCandidate(
    val sdpMid: String?,
    val sdpMLineIndex: Int,
    val candidate: String,
    val fromDeviceId: String
  ) : ControlMessage

  @Serializable
  @SerialName("rtc_stop")
  data class RtcStop(
    val reason: String = "stopped_by_user"
  ) : ControlMessage

  @Serializable
  @SerialName("rtc_stats")
  data class RtcStats(
    val stats: RtcStatsPayload
  ) : ControlMessage

  @Serializable
  @SerialName("sessions_update")
  data class SessionsUpdate(
    val sessions: List<ConnectedSessionSummary>
  ) : ControlMessage

  @Serializable
  @SerialName("disconnect_client")
  data class DisconnectClient(
    val targetSessionId: String,
    val reason: String = "removed_by_host"
  ) : ControlMessage

  @Serializable
  @SerialName("ack")
  data class Ack(
    val action: String,
    val ok: Boolean,
    val note: String? = null
  ) : ControlMessage

  @Serializable
  @SerialName("error")
  data class ErrorEvent(
    val code: String,
    val message: String
  ) : ControlMessage
}
