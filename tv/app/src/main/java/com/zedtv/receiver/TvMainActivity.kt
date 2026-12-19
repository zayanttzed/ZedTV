package com.zedtv.receiver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zedtv.common.Formatters
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedMetricTile
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.components.ZedStatusPill
import com.zedtv.design.theme.ZedColors
import com.zedtv.design.theme.ZedTvTheme
import com.zedtv.protocol.ReceiverMode

class TvMainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      ZedTvTheme {
        val vm: TvReceiverViewModel = viewModel()
        TvReceiverApp(vm)
      }
    }
  }
}

@Composable
private fun TvReceiverApp(vm: TvReceiverViewModel) {
  val state by vm.uiState.collectAsStateWithLifecycle()
  val trustedPhones by vm.trustedPhones.collectAsStateWithLifecycle()
  val settings by vm.settings.collectAsStateWithLifecycle()
  val remoteVideoTrack by vm.remoteVideoTrack.collectAsStateWithLifecycle()

  if (state.mode != ReceiverMode.DASHBOARD) {
    BackHandler { vm.openMode(ReceiverMode.DASHBOARD) }
  }

  Box(modifier = Modifier.fillMaxSize().background(ZedColors.Background)) {
    when (state.mode) {
      ReceiverMode.DASHBOARD -> TvDashboardScreen(
        state = state,
        hideIp = settings.hideIpOnDashboard,
        onOpenMode = vm::openMode
      )
      ReceiverMode.PAIRING -> TvPairingScreen(
        state = state,
        onRegeneratePin = vm::regeneratePairingPin,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
      ReceiverMode.PHOTOS -> TvPhotoGalleryScreen(
        state = state,
        onControl = vm::handlePhotoControl,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
      ReceiverMode.VIDEO -> TvVideoPlayerScreen(
        state = state,
        player = vm.exoPlayer,
        onTogglePlayPause = vm::togglePlayPause,
        onSeekTo = vm::seekTo,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
      ReceiverMode.MUSIC -> TvMusicPlayerScreen(
        state = state,
        onTogglePlayPause = vm::togglePlayPause,
        onSkipNext = { if (vm.exoPlayer.hasNextMediaItem()) vm.exoPlayer.seekToNextMediaItem() },
        onSkipPrev = { if (vm.exoPlayer.hasPreviousMediaItem()) vm.exoPlayer.seekToPreviousMediaItem() },
        onSeekTo = vm::seekTo,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
      ReceiverMode.FILES -> TvFileManagerScreen(
        state = state,
        onFilterChange = vm::setFileFilter,
        onOpenFile = vm::openLocalFile,
        onDeleteFile = vm::deleteLocalFile,
        onRefresh = vm::refreshFiles,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
      ReceiverMode.SCREEN_SHARE -> TvScreenShareReceiverScreen(
        state = state,
        videoTrack = remoteVideoTrack,
        eglBase = vm.eglBase(),
        onStop = vm::stopScreenShare,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
      ReceiverMode.SESSIONS -> TvSessionsScreen(
        state = state,
        trustedPhones = trustedPhones,
        settings = settings,
        onDisconnectSession = vm::disconnectSession,
        onToggleBlocked = vm::togglePhoneBlocked,
        onRevokePhone = vm::revokePhone,
        onRevokeAll = vm::revokeAllPhones,
        onRequirePinChange = vm::setRequirePin,
        onHideIpChange = vm::setHideIp,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
      ReceiverMode.DIAGNOSTICS -> TvDiagnosticsScreen(
        state = state,
        onToggleServer = vm::toggleServer,
        onBack = { vm.openMode(ReceiverMode.DASHBOARD) }
      )
    }

    // Virtual touchpad cursor overlay driven by phone touchpad events
    if (state.cursorVisible) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val px = (constraints.maxWidth * state.cursorX).toInt()
        val py = (constraints.maxHeight * state.cursorY).toInt()
        Box(
          modifier = Modifier
            .offset { IntOffset(px, py) }
            .size(18.dp)
            .clip(CircleShape)
            .background(ZedColors.Lime.copy(alpha = 0.85f))
            .border(2.dp, ZedColors.Background, CircleShape)
        )
      }
    }

    // Transient status toast
    AnimatedVisibility(
      visible = state.statusToast != null,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 24.dp)
    ) {
      Surface(
        shape = CircleShape,
        color = ZedColors.SurfaceHigh,
        border = BorderStroke(1.dp, ZedColors.Lime.copy(alpha = 0.6f))
      ) {
        Text(
          text = state.statusToast.orEmpty(),
          style = MaterialTheme.typography.labelLarge,
          color = ZedColors.TextPrimary,
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
      }
    }
  }
}

@Composable
private fun TvDashboardScreen(
  state: TvUiState,
  hideIp: Boolean,
  onOpenMode: (ReceiverMode) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ZedColors.Background)
      .padding(32.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ZedColors.LimeContainer)
            .border(1.dp, ZedColors.Lime.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
          contentAlignment = Alignment.Center
        ) {
          Icon(Icons.Default.Tv, contentDescription = null, tint = ZedColors.Lime, modifier = Modifier.size(24.dp))
        }
        Column {
          Text(state.tvName, style = MaterialTheme.typography.headlineMedium, color = ZedColors.TextPrimary)
          Text(
            if (hideIp) "ZedTV Receiver · Local LAN Ready" else "${state.lanIp}:${state.port} · mDNS ${if (state.isNsdAdvertising) "Active" else "Standby"}",
            style = MaterialTheme.typography.labelMedium,
            color = ZedColors.TextSecondary
          )
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ZedStatusPill(
          label = if (state.isServerRunning) "ONLINE" else "OFFLINE",
          dotColor = if (state.isServerRunning) ZedColors.Lime else ZedColors.Danger
        )
        ZedStatusPill(
          label = "${state.sessions.size} PHONE${if (state.sessions.size == 1) "" else "S"}",
          dotColor = if (state.sessions.isNotEmpty()) ZedColors.Lime else ZedColors.TextMuted
        )
      }
    }

    Spacer(Modifier.height(22.dp))

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      ZedMetricTile("Last Command", state.lastCommandLabel.ifBlank { "Idle" }, Modifier.weight(1f))
      ZedMetricTile("Keyboard Buffer", state.typedBuffer.ifBlank { "—" }, Modifier.weight(1f))
      ZedMetricTile("Keypad", state.keypadBuffer.ifBlank { "—" }, Modifier.weight(0.7f))
      ZedMetricTile("Stored Files", "${state.storage.fileCount} (${Formatters.bytes(state.storage.usedByZedTvBytes)})", Modifier.weight(1f))
    }

    Spacer(Modifier.height(24.dp))
    ZedSectionLabel("Receiver Hub")
    Spacer(Modifier.height(12.dp))

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.weight(1f)) {
      Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TvHubTile("Pair Phone", "QR code & 6-digit PIN", Icons.Default.QrCode2, accent = true, modifier = Modifier.weight(1f).testTag("tv_tile_pair")) {
          onOpenMode(ReceiverMode.PAIRING)
        }
        TvHubTile("Photos", "Gallery & slideshow", Icons.Default.Image, modifier = Modifier.weight(1f)) {
          onOpenMode(ReceiverMode.PHOTOS)
        }
        TvHubTile("Video", "Media3 player & subtitles", Icons.Default.VideoLibrary, modifier = Modifier.weight(1f)) {
          onOpenMode(ReceiverMode.VIDEO)
        }
        TvHubTile("Music", "Queue & background audio", Icons.Default.MusicNote, modifier = Modifier.weight(1f)) {
          onOpenMode(ReceiverMode.MUSIC)
        }
      }
      Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TvHubTile("Files", "Browse & manage uploads", Icons.Default.Folder, modifier = Modifier.weight(1f)) {
          onOpenMode(ReceiverMode.FILES)
        }
        TvHubTile("Screen Share", "Local WebRTC mirror", Icons.Default.Cast, modifier = Modifier.weight(1f)) {
          onOpenMode(ReceiverMode.SCREEN_SHARE)
        }
        TvHubTile("Sessions", "Manage phones & privacy", Icons.Default.Devices, modifier = Modifier.weight(1f)) {
          onOpenMode(ReceiverMode.SESSIONS)
        }
        TvHubTile("Diagnostics", "LAN, mDNS & limits", Icons.Default.NetworkCheck, modifier = Modifier.weight(1f)) {
          onOpenMode(ReceiverMode.DIAGNOSTICS)
        }
      }
    }
  }
}

@Composable
private fun TvHubTile(
  title: String,
  subtitle: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  accent: Boolean = false,
  onClick: () -> Unit
) {
  var focused by remember { mutableStateOf(false) }
  ZedCard(
    modifier = modifier
      .fillMaxSize()
      .onFocusChanged { focused = it.isFocused }
      .focusable()
      .clickable(onClick = onClick),
    containerColor = when {
      focused -> ZedColors.SurfaceHigh
      accent -> ZedColors.LimeContainer
      else -> ZedColors.Surface
    },
    borderColor = when {
      focused -> ZedColors.Lime
      accent -> ZedColors.Lime.copy(alpha = 0.45f)
      else -> ZedColors.Border
    }
  ) {
    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.SpaceBetween
    ) {
      Icon(
        imageVector = icon,
        contentDescription = title,
        tint = if (focused || accent) ZedColors.Lime else ZedColors.TextPrimary,
        modifier = Modifier.size(28.dp)
      )
      Column {
        Text(title, style = MaterialTheme.typography.titleLarge, color = ZedColors.TextPrimary)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
      }
    }
  }
}
