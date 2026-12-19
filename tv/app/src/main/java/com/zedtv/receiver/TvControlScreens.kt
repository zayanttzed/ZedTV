package com.zedtv.receiver

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zedtv.common.Formatters
import com.zedtv.database.entities.TrustedPhoneEntity
import com.zedtv.database.preferences.ZedAppSettings
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedEmptyState
import com.zedtv.design.components.ZedMetricTile
import com.zedtv.design.components.ZedSecondaryButton
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.components.ZedStatusPill
import com.zedtv.design.theme.ZedColors
import com.zedtv.network.LocalNetworkUtils
import com.zedtv.protocol.ProtocolConstants
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun TvScreenShareReceiverScreen(
  state: TvUiState,
  videoTrack: VideoTrack?,
  eglBase: EglBase?,
  onStop: () -> Unit,
  onBack: () -> Unit
) {
  val context = LocalContext.current
  val renderer = remember {
    SurfaceViewRenderer(context).apply {
      setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
      setEnableHardwareScaler(true)
    }
  }

  DisposableEffect(eglBase) {
    if (eglBase != null) {
      runCatching { renderer.init(eglBase.eglBaseContext, null) }
    }
    onDispose {
      runCatching {
        videoTrack?.removeSink(renderer)
        renderer.release()
      }
    }
  }

  DisposableEffect(videoTrack) {
    videoTrack?.addSink(renderer)
    onDispose { videoTrack?.removeSink(renderer) }
  }

  Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
    if (videoTrack != null) {
      AndroidView(factory = { renderer }, modifier = Modifier.fillMaxSize())
    } else {
      ZedEmptyState(
        icon = Icons.Default.Cast,
        title = "Waiting for screen share",
        subtitle = "Start Screen Share on ZedTV Remote to mirror over local WebRTC.",
        modifier = Modifier.align(Alignment.Center)
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(Color.Black.copy(alpha = 0.7f))
        .padding(horizontal = 24.dp, vertical = 14.dp)
        .align(Alignment.TopCenter),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ZedStatusPill(
          label = state.rtcStats.connectionState.uppercase(),
          dotColor = if (state.rtcStats.connectionState == "connected") ZedColors.Lime else ZedColors.Warning
        )
        Text(
          "${state.rtcStats.width}×${state.rtcStats.height} · ${state.rtcStats.fps} fps · ${Formatters.bitrateKbps(state.rtcStats.bitrateKbps)} · RTT ${Formatters.latencyMs(state.rtcStats.rttMs)}",
          style = MaterialTheme.typography.labelMedium,
          color = ZedColors.TextPrimary
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ZedSecondaryButton("Stop Share", onClick = onStop, icon = Icons.Default.Stop, contentColor = ZedColors.Danger)
        ZedSecondaryButton("Back", onClick = onBack)
      }
    }
  }
}

@Composable
fun TvSessionsScreen(
  state: TvUiState,
  trustedPhones: List<TrustedPhoneEntity>,
  settings: ZedAppSettings,
  onDisconnectSession: (String) -> Unit,
  onToggleBlocked: (String, Boolean) -> Unit,
  onRevokePhone: (String) -> Unit,
  onRevokeAll: () -> Unit,
  onRequirePinChange: (Boolean) -> Unit,
  onHideIpChange: (Boolean) -> Unit,
  onBack: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ZedColors.Background)
      .padding(32.dp)
  ) {
    TvScreenHeader(
      title = "Sessions & Privacy",
      subtitle = "${state.sessions.size} connected · ${trustedPhones.size} paired phones",
      onBack = onBack,
      trailing = {
        if (trustedPhones.isNotEmpty()) {
          ZedSecondaryButton("Revoke All", onClick = onRevokeAll, icon = Icons.Default.Delete, contentColor = ZedColors.Danger)
        }
      }
    )
    Spacer(Modifier.height(20.dp))
    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
      ZedCard(modifier = Modifier.weight(1f)) {
        ZedSectionLabel("Active Connections (${state.sessions.size})")
        Spacer(Modifier.height(10.dp))
        if (state.sessions.isEmpty()) {
          ZedEmptyState(Icons.Default.Devices, "No active sessions", "Phones connected over WebSocket appear here.")
        } else {
          LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.sessions, key = { it.sessionId }) { session ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = ZedColors.SurfaceElevated,
                border = BorderStroke(1.dp, ZedColors.Border),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(session.deviceName, style = MaterialTheme.typography.titleMedium)
                    Text(
                      "${if (settings.hideIpOnDashboard) "LAN device" else session.ipAddress}${if (session.isScreenSharing) " · Sharing screen" else ""}",
                      style = MaterialTheme.typography.labelMedium,
                      color = ZedColors.TextSecondary
                    )
                  }
                  IconButton(onClick = { onDisconnectSession(session.sessionId) }) {
                    Icon(Icons.Default.Close, contentDescription = "Disconnect session", tint = ZedColors.Danger)
                  }
                }
              }
            }
          }
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ZedCard(modifier = Modifier.weight(1f)) {
          ZedSectionLabel("Paired Devices (${trustedPhones.size})")
          Spacer(Modifier.height(10.dp))
          LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(trustedPhones, key = { it.deviceId }) { phone ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = ZedColors.SurfaceElevated,
                border = BorderStroke(1.dp, if (phone.blocked) ZedColors.Danger.copy(alpha = 0.5f) else ZedColors.Border),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(phone.deviceName, style = MaterialTheme.typography.titleMedium)
                    Text("FP ${phone.fingerprint}", style = MaterialTheme.typography.labelSmall, color = ZedColors.TextMuted)
                  }
                  IconButton(onClick = { onToggleBlocked(phone.deviceId, !phone.blocked) }) {
                    Icon(
                      if (phone.blocked) Icons.Default.CheckCircle else Icons.Default.Block,
                      contentDescription = if (phone.blocked) "Unblock" else "Block",
                      tint = if (phone.blocked) ZedColors.Lime else ZedColors.Warning
                    )
                  }
                  IconButton(onClick = { onRevokePhone(phone.deviceId) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Revoke", tint = ZedColors.Danger)
                  }
                }
              }
            }
          }
        }

        ZedCard {
          ZedSectionLabel("Privacy Controls")
          Spacer(Modifier.height(8.dp))
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Require 6-digit PIN for new pairs", style = MaterialTheme.typography.bodyMedium)
            Switch(
              checked = settings.requirePinOnNewPair,
              onCheckedChange = onRequirePinChange,
              colors = SwitchDefaults.colors(checkedTrackColor = ZedColors.Lime, checkedThumbColor = ZedColors.OnLime)
            )
          }
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Hide IP address on dashboard", style = MaterialTheme.typography.bodyMedium)
            Switch(
              checked = settings.hideIpOnDashboard,
              onCheckedChange = onHideIpChange,
              colors = SwitchDefaults.colors(checkedTrackColor = ZedColors.Lime, checkedThumbColor = ZedColors.OnLime)
            )
          }
        }
      }
    }
  }
}

@Composable
fun TvDiagnosticsScreen(
  state: TvUiState,
  onToggleServer: () -> Unit,
  onBack: () -> Unit
) {
  val interfaces = remember { LocalNetworkUtils.getLocalIpv4Addresses() }
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ZedColors.Background)
      .padding(32.dp)
  ) {
    TvScreenHeader(
      title = "Network Diagnostics",
      subtitle = "Receiver server, mDNS, and platform capabilities",
      onBack = onBack,
      trailing = {
        ZedSecondaryButton(if (state.isServerRunning) "Stop Server" else "Start Server", onClick = onToggleServer)
      }
    )
    Spacer(Modifier.height(20.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      ZedMetricTile("HTTP/WS Server", if (state.isServerRunning) "RUNNING" else "STOPPED", Modifier.weight(1f), accent = state.isServerRunning)
      ZedMetricTile("mDNS (_zedtv._tcp.)", if (state.isNsdAdvertising) "ACTIVE" else "OFF", Modifier.weight(1f), accent = state.isNsdAdvertising)
      ZedMetricTile("Port", state.port.toString(), Modifier.weight(1f))
      ZedMetricTile("Protocol", "v${ProtocolConstants.PROTOCOL_VERSION}", Modifier.weight(1f))
    }
    Spacer(Modifier.height(16.dp))
    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      ZedCard(modifier = Modifier.weight(1f)) {
        ZedSectionLabel("Network Interfaces")
        Spacer(Modifier.height(10.dp))
        interfaces.forEach { ni ->
          Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(ni.interfaceName, style = MaterialTheme.typography.titleMedium)
            Text(
              "${ni.ipAddress}${if (ni.isPrivateLan) " (LAN)" else ""}",
              style = MaterialTheme.typography.labelMedium,
              color = if (ni.isPrivateLan) ZedColors.Lime else ZedColors.TextSecondary
            )
          }
        }
        state.serverError?.let {
          Spacer(Modifier.height(12.dp))
          Text("Error: $it", color = ZedColors.Danger, style = MaterialTheme.typography.bodyMedium)
        }
      }
      ZedCard(modifier = Modifier.weight(1f)) {
        ZedSectionLabel("Platform Capability Transparency")
        Spacer(Modifier.height(10.dp))
        CapabilityRow("In-app Remote, Media, Files & WebRTC", "Supported")
        CapabilityRow("Media3 Range Streaming + Subtitles", "Supported")
        CapabilityRow("System-wide Key Injection (other apps)", "Requires TV system/ADB")
        CapabilityRow("Hardware TV Power / HDMI-CEC", "Device firmware dependent")
        CapabilityRow("DRM-protected screen capture", "Blocked by OS FLAG_SECURE")
      }
    }
  }
}

@Composable
private fun CapabilityRow(label: String, status: String) {
  Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextPrimary, modifier = Modifier.weight(1f))
    Spacer(Modifier.width(12.dp))
    Text(status, style = MaterialTheme.typography.labelSmall, color = ZedColors.TextSecondary)
  }
}
