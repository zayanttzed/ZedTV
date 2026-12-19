package com.zedtv.phone.feature

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zedtv.design.components.ZedStatusPill
import com.zedtv.design.theme.ZedColors
import com.zedtv.design.theme.ZedTvTheme
import com.zedtv.network.ConnectionState

enum class PhoneTab(val label: String, val icon: ImageVector) {
  REMOTE("Remote", Icons.Default.SettingsRemote),
  INPUT("Input", Icons.Default.Keyboard),
  MEDIA("Media", Icons.Default.Cast),
  FILES("Files", Icons.Default.Folder),
  DEVICES("Devices", Icons.Default.Devices)
}

@Composable
fun ZedPhoneRoot(vm: PhoneRemoteViewModel = viewModel()) {
  ZedTvTheme {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val connectionState by vm.connectionState.collectAsStateWithLifecycle()
    val latencyMs by vm.latencyMs.collectAsStateWithLifecycle()
    val playback by vm.playbackSnapshot.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val rtcStats by vm.rtcStats.collectAsStateWithLifecycle()
    val discovered by vm.discoveredTvs.collectAsStateWithLifecycle()
    val isScanning by vm.isScanning.collectAsStateWithLifecycle()
    val discoveryError by vm.discoveryError.collectAsStateWithLifecycle()
    val savedTvs by vm.savedTvs.collectAsStateWithLifecycle()
    val history by vm.transferHistory.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(PhoneTab.REMOTE) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
      val msg = state.snackbarMessage ?: return@LaunchedEffect
      snackbarHostState.showSnackbar(msg)
      vm.clearSnackbar()
    }

    if (currentTab != PhoneTab.REMOTE) {
      BackHandler { currentTab = PhoneTab.REMOTE }
    }

    val statusLabel = when (val cs = connectionState) {
      is ConnectionState.Connected -> "${cs.tvName.take(16)}${latencyMs?.let { " · ${it}ms" }.orEmpty()}"
      is ConnectionState.Connecting -> "Connecting..."
      is ConnectionState.Reconnecting -> "Reconnecting #${cs.attempt}"
      is ConnectionState.Error -> "Auth error"
      ConnectionState.Disconnected -> "Not paired"
    }
    val statusColor = when (connectionState) {
      is ConnectionState.Connected -> ZedColors.Lime
      is ConnectionState.Connecting, is ConnectionState.Reconnecting -> ZedColors.Warning
      is ConnectionState.Error -> ZedColors.Danger
      ConnectionState.Disconnected -> ZedColors.TextMuted
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ZedColors.Background)) {
      val useRail = maxWidth >= 680.dp
      Scaffold(
        containerColor = ZedColors.Background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
          if (!useRail) {
            NavigationBar(
              containerColor = ZedColors.Surface,
              windowInsets = WindowInsets.navigationBars
            ) {
              PhoneTab.entries.forEach { tab ->
                NavigationBarItem(
                  selected = currentTab == tab,
                  onClick = { currentTab = tab },
                  icon = { Icon(tab.icon, contentDescription = tab.label) },
                  label = { Text(tab.label) },
                  colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = ZedColors.OnLime,
                    selectedTextColor = ZedColors.Lime,
                    indicatorColor = ZedColors.Lime,
                    unselectedIconColor = ZedColors.TextSecondary,
                    unselectedTextColor = ZedColors.TextSecondary
                  )
                )
              }
            }
          }
        }
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (useRail) {
            NavigationRail(containerColor = ZedColors.Surface) {
              PhoneTab.entries.forEach { tab ->
                NavigationRailItem(
                  selected = currentTab == tab,
                  onClick = { currentTab = tab },
                  icon = { Icon(tab.icon, contentDescription = tab.label) },
                  label = { Text(tab.label) },
                  colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = ZedColors.OnLime,
                    selectedTextColor = ZedColors.Lime,
                    indicatorColor = ZedColors.Lime,
                    unselectedIconColor = ZedColors.TextSecondary,
                    unselectedTextColor = ZedColors.TextSecondary
                  )
                )
              }
            }
          }

          Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            // Minimalist top brand + live TV status header
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ZedTV", style = MaterialTheme.typography.titleLarge, color = ZedColors.TextPrimary)
                Spacer(Modifier.width(6.dp))
                Text("Remote", style = MaterialTheme.typography.titleLarge, color = ZedColors.Lime)
              }
              ZedStatusPill(label = statusLabel, dotColor = statusColor)
            }

            Box(
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 680.dp)
            ) {
              when (currentTab) {
                PhoneTab.REMOTE -> PhoneRemoteScreen(
                  playback = playback,
                  hapticsEnabled = settings.hapticFeedback,
                  onSendKey = vm::sendKey,
                  onTouchMove = vm::sendTouchMove,
                  onTouchClick = vm::sendTouchClick,
                  onTouchScroll = vm::sendTouchScroll
                )
                PhoneTab.INPUT -> PhoneInputScreen(
                  textDraft = state.textDraft,
                  keypadDraft = state.keypadDraft,
                  onDraftChange = vm::updateTextDraft,
                  onSendText = { vm.sendText(it, append = true) },
                  onCommitDraft = vm::commitDraftToTv,
                  onSendSpecial = vm::sendSpecialKey,
                  onSyncClipboard = vm::syncClipboardToTv,
                  onKeypadDigit = vm::sendKeypadDigit
                )
                PhoneTab.MEDIA -> PhoneMediaScreen(
                  state = state,
                  playback = playback,
                  rtcStats = rtcStats,
                  shareAudio = settings.screenShareAudio,
                  onUploadAndShow = { uris -> vm.uploadUris(uris, openAsMedia = true) },
                  onPhotoControl = vm::photoControl,
                  onSendKey = vm::sendKey,
                  onSeekTo = vm::seekTo,
                  onVolumeSet = vm::setVolume,
                  onShareResolution = vm::setShareResolution,
                  onShareAudioToggle = vm::setScreenShareAudio,
                  onStartScreenShare = vm::startScreenShare,
                  onStopScreenShare = vm::stopScreenShare
                )
                PhoneTab.FILES -> PhoneFilesScreen(
                  state = state,
                  history = history,
                  onFilterChange = vm::setFileFilter,
                  onUploadFiles = { uris -> vm.uploadUris(uris, openAsMedia = false) },
                  onPlayRemoteFile = vm::playRemoteFileOnTv,
                  onDownloadFile = vm::downloadRemoteFile,
                  onCancelTransfer = vm::cancelTransfer,
                  onDeleteFile = vm::deleteRemoteFile,
                  onRefresh = vm::refreshFiles,
                  onClearHistory = vm::clearTransferHistory
                )
                PhoneTab.DEVICES -> PhoneDevicesScreen(
                  state = state,
                  connectionState = connectionState,
                  latencyMs = latencyMs,
                  discoveredTvs = discovered,
                  savedTvs = savedTvs,
                  sessions = sessions,
                  settings = settings,
                  isScanning = isScanning,
                  discoveryError = discoveryError,
                  onStartScan = vm::startDiscovery,
                  onStopScan = vm::stopDiscovery,
                  onProbe = vm::probeTv,
                  onPairWithPin = vm::pairWithPin,
                  onScanQr = vm::handleScannedQr,
                  onConnectSaved = vm::connectToSavedTv,
                  onDisconnect = vm::disconnectTv,
                  onRemoveSaved = vm::removeSavedTv,
                  onToggleAutoReconnect = vm::toggleTvAutoReconnect,
                  onKickSession = vm::disconnectRemoteSession,
                  onUpdateHaptics = vm::setHapticFeedback,
                  onUpdateClipboard = vm::setClipboardSyncAllowed,
                  onUpdateGlobalReconnect = vm::setAutoReconnectDefault,
                  onUpdatePhoneName = vm::updatePhoneName
                )
              }
            }
          }
        }
      }
    }
  }
}
