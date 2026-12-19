package com.zedtv.phone.feature

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.zedtv.common.Formatters
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedMetricTile
import com.zedtv.design.components.ZedPrimaryButton
import com.zedtv.design.components.ZedSecondaryButton
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.components.ZedStatusPill
import com.zedtv.design.theme.ZedColors
import com.zedtv.protocol.PlaybackSnapshot
import com.zedtv.protocol.RemoteKey
import com.zedtv.protocol.RtcStatsPayload

@Composable
fun PhoneMediaScreen(
  state: PhoneUiState,
  playback: PlaybackSnapshot,
  rtcStats: RtcStatsPayload,
  shareAudio: Boolean,
  onUploadAndShow: (List<android.net.Uri>) -> Unit,
  onPhotoControl: (String) -> Unit,
  onSendKey: (RemoteKey) -> Unit,
  onSeekTo: (Long) -> Unit,
  onVolumeSet: (Int) -> Unit,
  onShareResolution: (String) -> Unit,
  onShareAudioToggle: (Boolean) -> Unit,
  onStartScreenShare: (android.content.Intent) -> Unit,
  onStopScreenShare: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current

  // Zero-permission Android Photo Picker for images & videos
  val photoPicker = rememberLauncherForActivityResult(
    ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
  ) { uris -> if (uris.isNotEmpty()) onUploadAndShow(uris) }

  val videoPicker = rememberLauncherForActivityResult(
    ActivityResultContracts.PickVisualMedia()
  ) { uri -> if (uri != null) onUploadAndShow(listOf(uri)) }

  val audioPicker = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenMultipleDocuments()
  ) { uris -> if (uris.isNotEmpty()) onUploadAndShow(uris) }

  val projectionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
  ) { result ->
    if (result.resultCode == Activity.RESULT_OK && result.data != null) {
      onStartScreenShare(result.data!!)
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // Screen Sharing (WebRTC + MediaProjection)
    ZedCard(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        ZedSectionLabel("Screen Sharing (WebRTC)")
        ZedStatusPill(
          label = if (state.isScreenSharing) rtcStats.connectionState.uppercase() else "IDLE",
          dotColor = if (state.isScreenSharing) ZedColors.Lime else ZedColors.TextMuted
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
          selected = state.shareResolution == "720p",
          onClick = { onShareResolution("720p") },
          label = { Text("720p 30fps") }
        )
        FilterChip(
          selected = state.shareResolution == "1080p",
          onClick = { onShareResolution("1080p") },
          label = { Text("1080p 30fps") }
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text("Include microphone/audio stream", style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
        Switch(
          checked = shareAudio,
          onCheckedChange = onShareAudioToggle,
          colors = SwitchDefaults.colors(checkedTrackColor = ZedColors.Lime, checkedThumbColor = ZedColors.OnLime)
        )
      }
      if (state.isScreenSharing) {
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ZedMetricTile("FPS", "${rtcStats.fps}", Modifier.weight(1f), accent = true)
          ZedMetricTile("Bitrate", Formatters.bitrateKbps(rtcStats.bitrateKbps), Modifier.weight(1f))
          ZedMetricTile("RTT", Formatters.latencyMs(rtcStats.rttMs), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        ZedSecondaryButton(
          text = "Stop Sharing",
          icon = Icons.Default.Stop,
          onClick = onStopScreenShare,
          contentColor = ZedColors.Danger,
          modifier = Modifier.fillMaxWidth().testTag("screen_share_stop")
        )
      } else {
        Spacer(Modifier.height(6.dp))
        ZedPrimaryButton(
          text = "Start Screen Share",
          icon = Icons.Default.Cast,
          onClick = {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mgr.createScreenCaptureIntent())
          },
          modifier = Modifier.fillMaxWidth().testTag("screen_share_start")
        )
      }
      state.shareError?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium, color = ZedColors.Danger)
      }
    }

    // Photo Sharing
    ZedCard(modifier = Modifier.fillMaxWidth()) {
      ZedSectionLabel("Photos & Slideshow")
      Spacer(Modifier.height(10.dp))
      ZedPrimaryButton(
        text = "Select & Show Photos",
        icon = Icons.Default.Image,
        onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        modifier = Modifier.fillMaxWidth().testTag("media_pick_photos")
      )
      Spacer(Modifier.height(10.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = { onPhotoControl("prev") }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Previous photo") }
        IconButton(onClick = { onPhotoControl("toggle_slideshow") }) {
          Icon(
            Icons.Default.Slideshow,
            "Toggle slideshow",
            tint = if (playback.slideshowActive || state.slideshowEnabled) ZedColors.Lime else ZedColors.TextPrimary
          )
        }
        IconButton(onClick = { onPhotoControl("zoom_out") }) { Icon(Icons.Default.ZoomOut, "Zoom out") }
        IconButton(onClick = { onPhotoControl("zoom_in") }) { Icon(Icons.Default.ZoomIn, "Zoom in") }
        IconButton(onClick = { onPhotoControl("next") }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Next photo") }
      }
    }

    // Video & Music Casting
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      ZedCard(modifier = Modifier.weight(1f)) {
        ZedSectionLabel("Video")
        Spacer(Modifier.height(8.dp))
        Text("Media3 playback with seeking & subtitles.", style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
        Spacer(Modifier.height(12.dp))
        ZedSecondaryButton(
          text = "Pick Video",
          icon = Icons.Default.VideoLibrary,
          onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
          modifier = Modifier.fillMaxWidth().testTag("media_pick_video")
        )
      }
      ZedCard(modifier = Modifier.weight(1f)) {
        ZedSectionLabel("Music")
        Spacer(Modifier.height(8.dp))
        Text("Queue audio tracks with background service.", style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
        Spacer(Modifier.height(12.dp))
        ZedSecondaryButton(
          text = "Pick Audio",
          icon = Icons.Default.LibraryMusic,
          onClick = { audioPicker.launch(arrayOf("audio/*")) },
          modifier = Modifier.fillMaxWidth().testTag("media_pick_audio")
        )
      }
    }

    // Live TV Playback Scrubber & Volume
    ZedCard(modifier = Modifier.fillMaxWidth()) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        ZedSectionLabel("Now on TV")
        Text(
          "${Formatters.durationMs(playback.positionMs)} / ${Formatters.durationMs(playback.durationMs)}",
          style = MaterialTheme.typography.labelMedium,
          color = ZedColors.TextSecondary
        )
      }
      Spacer(Modifier.height(4.dp))
      Text(playback.title.ifBlank { "Idle" }, style = MaterialTheme.typography.titleMedium)
      val dur = playback.durationMs.coerceAtLeast(1L)
      Slider(
        value = (playback.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
        onValueChange = { onSeekTo((it * dur).toLong()) },
        colors = SliderDefaults.colors(thumbColor = ZedColors.Lime, activeTrackColor = ZedColors.Lime)
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text("Vol", style = MaterialTheme.typography.labelMedium, color = ZedColors.TextSecondary)
        Slider(
          value = playback.volumePercent / 100f,
          onValueChange = { onVolumeSet((it * 100).toInt()) },
          modifier = Modifier.weight(1f),
          colors = SliderDefaults.colors(thumbColor = ZedColors.TextPrimary, activeTrackColor = ZedColors.Lime)
        )
        IconButton(onClick = { onSendKey(RemoteKey.PLAY_PAUSE) }) {
          Icon(
            if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = "Play/Pause",
            tint = ZedColors.Lime
          )
        }
      }
    }
    Spacer(Modifier.height(8.dp))
  }
}
