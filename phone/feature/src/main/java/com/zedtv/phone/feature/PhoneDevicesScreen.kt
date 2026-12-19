package com.zedtv.phone.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.zedtv.common.Formatters
import com.zedtv.common.NetworkValidators
import com.zedtv.database.entities.SavedTvEntity
import com.zedtv.database.preferences.ZedAppSettings
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedEmptyState
import com.zedtv.design.components.ZedMetricTile
import com.zedtv.design.components.ZedPrimaryButton
import com.zedtv.design.components.ZedSecondaryButton
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.components.ZedStatusPill
import com.zedtv.design.theme.ZedColors
import com.zedtv.network.ConnectionState
import com.zedtv.network.DiscoveredTv
import com.zedtv.protocol.ConnectedSessionSummary
import com.zedtv.protocol.ProtocolConstants

@Composable
fun PhoneDevicesScreen(
  state: PhoneUiState,
  connectionState: ConnectionState,
  latencyMs: Long?,
  discoveredTvs: List<DiscoveredTv>,
  savedTvs: List<SavedTvEntity>,
  sessions: List<ConnectedSessionSummary>,
  settings: ZedAppSettings,
  isScanning: Boolean,
  discoveryError: String?,
  onStartScan: () -> Unit,
  onStopScan: () -> Unit,
  onProbe: (String, Int) -> Unit,
  onPairWithPin: (String, Int, String) -> Unit,
  onScanQr: (String) -> Boolean,
  onConnectSaved: (SavedTvEntity) -> Unit,
  onDisconnect: () -> Unit,
  onRemoveSaved: (SavedTvEntity) -> Unit,
  onToggleAutoReconnect: (SavedTvEntity, Boolean) -> Unit,
  onKickSession: (String) -> Unit,
  onUpdateHaptics: (Boolean) -> Unit,
  onUpdateClipboard: (Boolean) -> Unit,
  onUpdateGlobalReconnect: (Boolean) -> Unit,
  onUpdatePhoneName: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  var showManualDialog by remember { mutableStateOf(false) }
  var showQrScanner by remember { mutableStateOf(false) }
  var manualHost by remember { mutableStateOf("") }
  var manualPort by remember { mutableStateOf(ProtocolConstants.DEFAULT_PORT.toString()) }
  var manualPin by remember { mutableStateOf("") }
  var nameDraft by remember(state.phoneName) { mutableStateOf(state.phoneName) }

  if (showQrScanner) {
    QrScannerDialog(
      onQrDecoded = onScanQr,
      onDismiss = { showQrScanner = false }
    )
  }

  if (showManualDialog) {
    AlertDialog(
      onDismissRequest = { showManualDialog = false },
      containerColor = ZedColors.Surface,
      title = { Text("Manual Pair & Connect") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = manualHost,
            onValueChange = { manualHost = it },
            label = { Text("TV IP Address (e.g. 192.168.1.42)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("manual_ip_input")
          )
          OutlinedTextField(
            value = manualPort,
            onValueChange = { manualPort = it },
            label = { Text("Port") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = manualPin,
            onValueChange = { manualPin = it.filter(Char::isDigit).take(6) },
            label = { Text("6-Digit TV Pairing PIN") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("manual_pin_input")
          )
          state.probeStatus?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = ZedColors.Info)
          }
          state.pairingError?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = ZedColors.Danger)
          }
        }
      },
      dismissButton = {
        TextButton(onClick = {
          val port = manualPort.toIntOrNull() ?: ProtocolConstants.DEFAULT_PORT
          if (NetworkValidators.isValidHost(manualHost)) onProbe(manualHost.trim(), port)
        }) { Text("Test IP") }
      },
      confirmButton = {
        ZedPrimaryButton(
          text = if (state.isPairing) "Pairing..." else "Pair TV",
          enabled = !state.isPairing && NetworkValidators.isValidHost(manualHost) && NetworkValidators.isValidPin(manualPin),
          onClick = {
            val port = manualPort.toIntOrNull() ?: ProtocolConstants.DEFAULT_PORT
            onPairWithPin(manualHost, port, manualPin)
            showManualDialog = false
          },
          modifier = Modifier.testTag("manual_pair_confirm")
        )
      }
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Spacer(Modifier.height(8.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ZedPrimaryButton(
          text = "Scan QR",
          icon = Icons.Default.QrCodeScanner,
          onClick = { showQrScanner = true },
          modifier = Modifier.weight(1f).testTag("devices_scan_qr")
        )
        ZedSecondaryButton(
          text = "Manual IP",
          icon = Icons.Default.AddLink,
          onClick = { showManualDialog = true },
          modifier = Modifier.weight(1f).testTag("devices_manual_ip")
        )
      }
    }

    // Active connection diagnostics
    item {
      ZedCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          ZedSectionLabel("Connection Diagnostics")
          if (connectionState is ConnectionState.Connected) {
            ZedSecondaryButton("Disconnect", onClick = onDisconnect, contentColor = ZedColors.Danger)
          }
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ZedMetricTile("Phone IP", state.localIp.ifBlank { "—" }, Modifier.weight(1f))
          ZedMetricTile("RTT", Formatters.latencyMs(latencyMs), Modifier.weight(0.8f), accent = connectionState is ConnectionState.Connected)
          ZedMetricTile("Protocol", "v${ProtocolConstants.PROTOCOL_VERSION}", Modifier.weight(0.7f))
        }
      }
    }

    // mDNS Discovery
    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        ZedSectionLabel("Nearby TVs (_zedtv._tcp.)")
        TextButton(onClick = { if (isScanning) onStopScan() else onStartScan() }) {
          Icon(Icons.Default.Radar, null, tint = if (isScanning) ZedColors.Lime else ZedColors.TextSecondary)
          Spacer(Modifier.width(4.dp))
          Text(if (isScanning) "Scanning..." else "Scan")
        }
      }
      discoveryError?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = ZedColors.Warning)
      }
    }

    if (discoveredTvs.isEmpty()) {
      item {
        ZedEmptyState(
          icon = Icons.Default.Tv,
          title = "No TVs discovered yet",
          subtitle = "Open ZedTV Receiver on your Android TV on the same Wi-Fi, or pair via QR / Manual IP."
        )
      }
    } else {
      items(discoveredTvs, key = { it.serviceName }) { tv ->
        ZedCard(
          modifier = Modifier.fillMaxWidth(),
          onClick = {
            manualHost = tv.host
            manualPort = tv.port.toString()
            showManualDialog = true
          }
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Tv, null, tint = ZedColors.Lime)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(tv.tvName, style = MaterialTheme.typography.titleMedium)
              Text("${tv.host}:${tv.port}", style = MaterialTheme.typography.labelMedium, color = ZedColors.TextSecondary)
            }
            ZedStatusPill("PAIR", ZedColors.Lime)
          }
        }
      }
    }

    // Saved TVs
    item { ZedSectionLabel("Saved TVs (${savedTvs.size})") }
    items(savedTvs, key = { it.tvId }) { tv ->
      val active = (connectionState as? ConnectionState.Connected)?.tvId == tv.tvId
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) ZedColors.LimeContainer else ZedColors.Surface,
        border = BorderStroke(1.dp, if (active) ZedColors.Lime else ZedColors.Border),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(tv.name, style = MaterialTheme.typography.titleMedium)
              Text("${tv.host}:${tv.port} · FP ${tv.fingerprint}", style = MaterialTheme.typography.labelSmall, color = ZedColors.TextSecondary)
            }
            if (!active) {
              ZedSecondaryButton("Connect", onClick = { onConnectSaved(tv) })
            } else {
              ZedStatusPill("ACTIVE", ZedColors.Lime)
            }
            IconButton(onClick = { onRemoveSaved(tv) }) {
              Icon(Icons.Default.Delete, "Forget TV", tint = ZedColors.Danger)
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Auto-reconnect", style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
            Switch(
              checked = tv.autoReconnect,
              onCheckedChange = { onToggleAutoReconnect(tv, it) },
              colors = SwitchDefaults.colors(checkedTrackColor = ZedColors.Lime, checkedThumbColor = ZedColors.OnLime)
            )
          }
        }
      }
    }

    if (sessions.isNotEmpty()) {
      item { ZedSectionLabel("Active TV Sessions (${sessions.size})") }
      items(sessions, key = { it.sessionId }) { session ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = ZedColors.SurfaceElevated,
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(session.deviceName, style = MaterialTheme.typography.titleMedium)
              Text(session.ipAddress, style = MaterialTheme.typography.labelSmall, color = ZedColors.TextMuted)
            }
            IconButton(onClick = { onKickSession(session.sessionId) }) {
              Icon(Icons.Default.Close, "Disconnect controller", tint = ZedColors.Danger)
            }
          }
        }
      }
    }

    // Privacy & Settings
    item {
      ZedCard(modifier = Modifier.fillMaxWidth()) {
        ZedSectionLabel("Identity & Privacy")
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = nameDraft,
            onValueChange = { nameDraft = it },
            label = { Text("Phone Display Name") },
            singleLine = true,
            modifier = Modifier.weight(1f)
          )
          ZedSecondaryButton("Save", onClick = { onUpdatePhoneName(nameDraft) })
        }
        Spacer(Modifier.height(8.dp))
        SettingSwitch("Haptic remote feedback", settings.hapticFeedback, onUpdateHaptics)
        SettingSwitch("Allow clipboard sync", settings.allowClipboardSync, onUpdateClipboard)
        SettingSwitch("Auto-reconnect on launch", settings.autoReconnect, onUpdateGlobalReconnect)
      }
      Spacer(Modifier.height(16.dp))
    }
  }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Switch(
      checked = checked,
      onCheckedChange = onChange,
      colors = SwitchDefaults.colors(checkedTrackColor = ZedColors.Lime, checkedThumbColor = ZedColors.OnLime)
    )
  }
}
