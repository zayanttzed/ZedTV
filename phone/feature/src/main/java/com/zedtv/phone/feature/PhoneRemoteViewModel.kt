package com.zedtv.phone.feature

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zedtv.common.AppResult
import com.zedtv.common.MediaCategory
import com.zedtv.common.MimeTypes
import com.zedtv.database.ZedTvDatabase
import com.zedtv.database.entities.SavedTvEntity
import com.zedtv.database.entities.TransferRecordEntity
import com.zedtv.database.preferences.ZedAppSettings
import com.zedtv.database.preferences.ZedPreferences
import com.zedtv.database.repository.ZedRepository
import com.zedtv.network.ConnectionState
import com.zedtv.network.DiscoveredTv
import com.zedtv.network.LocalNetworkUtils
import com.zedtv.network.NsdBrowser
import com.zedtv.network.TvEndpoint
import com.zedtv.network.WebRtcEngine
import com.zedtv.network.ZedPhoneClient
import com.zedtv.protocol.ConnectedSessionSummary
import com.zedtv.protocol.ControlMessage
import com.zedtv.protocol.KeySpecial
import com.zedtv.protocol.PhotoItem
import com.zedtv.protocol.PlaybackSnapshot
import com.zedtv.protocol.ProtocolConstants
import com.zedtv.protocol.QrPairingPayload
import com.zedtv.protocol.RemoteFileEntry
import com.zedtv.protocol.RemoteKey
import com.zedtv.protocol.RtcStatsPayload
import com.zedtv.protocol.StorageSummary
import com.zedtv.protocol.TrackItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class ActiveTransfer(
  val id: String,
  val fileName: String,
  val direction: String,
  val totalBytes: Long,
  val transferredBytes: Long = 0L,
  val status: String = "ACTIVE",
  val cancelFlag: AtomicBoolean = AtomicBoolean(false)
)

data class PhoneUiState(
  val phoneDeviceId: String = "",
  val phoneName: String = "",
  val localIp: String = "",
  val selectedTvId: String? = null,
  val remoteFiles: List<RemoteFileEntry> = emptyList(),
  val fileFilter: MediaCategory? = null,
  val storage: StorageSummary = StorageSummary(0L, 0L, 0L, 0),
  val activeTransfers: List<ActiveTransfer> = emptyList(),
  val isLoadingFiles: Boolean = false,
  val isPairing: Boolean = false,
  val pairingMessage: String? = null,
  val pairingError: String? = null,
  val probeStatus: String? = null,
  val isScreenSharing: Boolean = false,
  val shareResolution: String = "720p",
  val shareError: String? = null,
  val snackbarMessage: String? = null,
  val textDraft: String = "",
  val keypadDraft: String = "",
  val slideshowEnabled: Boolean = false
)

class PhoneRemoteViewModel(app: Application) : AndroidViewModel(app) {
  private val db = ZedTvDatabase.getInstance(app, "zedtv_phone.db")
  private val repository = ZedRepository(db)
  private val preferences = ZedPreferences(app)
  private val nsdBrowser = NsdBrowser(app)
  private val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

  private var phoneIdCached = "phone_init"
  private val client = ZedPhoneClient { phoneIdCached }
  private var webRtcEngine: WebRtcEngine? = null
  private val activeTransferJobs = mutableMapOf<String, Job>()

  private val _uiState = MutableStateFlow(PhoneUiState())
  val uiState: StateFlow<PhoneUiState> = _uiState.asStateFlow()

  val connectionState: StateFlow<ConnectionState> = client.connectionState
  val latencyMs: StateFlow<Long?> = client.latencyMs
  val playbackSnapshot: StateFlow<PlaybackSnapshot> = client.playbackSnapshot
  val sessions: StateFlow<List<ConnectedSessionSummary>> = client.sessions
  val rtcStats: StateFlow<RtcStatsPayload> = client.rtcStats
  val discoveredTvs: StateFlow<List<DiscoveredTv>> = nsdBrowser.devices
  val isScanning: StateFlow<Boolean> = nsdBrowser.isScanning
  val discoveryError: StateFlow<String?> = nsdBrowser.error

  val savedTvs: StateFlow<List<SavedTvEntity>> = repository.savedTvs
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val transferHistory: StateFlow<List<TransferRecordEntity>> = repository.transfers
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val settings: StateFlow<ZedAppSettings> = preferences.settings
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ZedAppSettings())

  init {
    viewModelScope.launch {
      val defaultName = Build.MODEL.ifBlank { "ZedTV Phone" }.take(28)
      val (id, name) = preferences.ensureDeviceIdentity(defaultName)
      phoneIdCached = id
      _uiState.update {
        it.copy(
          phoneDeviceId = id,
          phoneName = name,
          localIp = LocalNetworkUtils.primaryLanIp()
        )
      }
      initWebRtc(id)
      startDiscovery()

      val currentSettings = preferences.settings.first()
      if (currentSettings.autoReconnect) {
        val tvs = repository.savedTvs.first()
        val preferred = tvs.firstOrNull { it.tvId == currentSettings.lastTvId } ?: tvs.firstOrNull()
        if (preferred != null && preferred.autoReconnect) {
          connectToSavedTv(preferred)
        }
      }
    }

    viewModelScope.launch {
      client.incomingMessages.collect { msg ->
        when (msg) {
          is ControlMessage.RtcAnswer -> webRtcEngine?.handleRemoteAnswer(msg.sdp)
          is ControlMessage.RtcIceCandidate -> webRtcEngine?.addIceCandidate(
            msg.sdpMid, msg.sdpMLineIndex, msg.candidate
          )
          is ControlMessage.RtcStop -> stopScreenShare()
          is ControlMessage.FilesUpdated -> refreshFiles()
          else -> Unit
        }
      }
    }

    viewModelScope.launch {
      client.connectionState.collect { st ->
        if (st is ConnectionState.Connected) {
          repository.touchTv(st.tvId, st.host, st.port)
          refreshFiles()
        }
      }
    }
  }

  private fun initWebRtc(deviceId: String) {
    val engine = WebRtcEngine(
      context = getApplication(),
      localDeviceId = deviceId,
      onSignal = { msg -> client.sendAsync(msg) }
    )
    webRtcEngine = engine
    viewModelScope.launch {
      engine.isActive.collect { active ->
        _uiState.update { it.copy(isScreenSharing = active) }
      }
    }
    viewModelScope.launch {
      engine.error.collect { err ->
        if (err != null) _uiState.update { it.copy(shareError = err) }
      }
    }
  }

  fun startDiscovery() {
    nsdBrowser.startDiscovery()
  }

  fun stopDiscovery() {
    nsdBrowser.stopDiscovery()
  }

  fun probeTv(host: String, port: Int) {
    viewModelScope.launch {
      _uiState.update { it.copy(probeStatus = "Probing $host:$port...") }
      when (val res = client.probeTv(host, port)) {
        is AppResult.Success -> _uiState.update {
          it.copy(probeStatus = "Reachable: ${res.value.health.tvName} (${res.value.rttMs} ms)")
        }
        is AppResult.Failure -> _uiState.update {
          it.copy(probeStatus = "Unreachable: ${res.message}")
        }
      }
    }
  }

  fun pairWithPin(host: String, port: Int, pin: String) {
    viewModelScope.launch {
      _uiState.update { it.copy(isPairing = true, pairingError = null, pairingMessage = "Pairing...") }
      val st = _uiState.value
      when (val result = client.pairWithTv(
        host = host.trim(),
        port = port,
        pin = pin.trim(),
        deviceId = st.phoneDeviceId,
        deviceName = st.phoneName,
        model = Build.MODEL
      )) {
        is AppResult.Success -> {
          val r = result.value
          val saved = SavedTvEntity(
            tvId = r.tvId,
            name = r.tvName.ifBlank { "ZedTV Receiver" },
            host = host.trim(),
            port = port,
            authToken = r.authToken!!,
            fingerprint = r.fingerprint,
            autoReconnect = true
          )
          repository.saveTv(saved)
          preferences.setLastTvId(saved.tvId)
          _uiState.update {
            it.copy(isPairing = false, pairingMessage = "Paired with ${saved.name}", selectedTvId = saved.tvId)
          }
          connectToSavedTv(saved)
          showMessage("Connected to ${saved.name}")
        }
        is AppResult.Failure -> {
          _uiState.update {
            it.copy(isPairing = false, pairingError = result.message, pairingMessage = null)
          }
        }
      }
    }
  }

  fun handleScannedQr(raw: String): Boolean {
    val payload = QrPairingPayload.parse(raw) ?: return false
    pairWithPin(payload.host, payload.port, payload.pin)
    return true
  }

  fun connectToSavedTv(tv: SavedTvEntity) {
    _uiState.update { it.copy(selectedTvId = tv.tvId) }
    viewModelScope.launch { preferences.setLastTvId(tv.tvId) }
    client.connect(
      TvEndpoint(
        tvId = tv.tvId,
        tvName = tv.name,
        host = tv.host,
        port = tv.port,
        authToken = tv.authToken,
        autoReconnect = tv.autoReconnect
      )
    )
  }

  fun disconnectTv() {
    stopScreenShare()
    client.disconnect()
  }

  fun toggleTvAutoReconnect(tv: SavedTvEntity, enabled: Boolean) {
    viewModelScope.launch { repository.setTvAutoReconnect(tv.tvId, enabled) }
  }

  fun removeSavedTv(tv: SavedTvEntity) {
    viewModelScope.launch {
      if (_uiState.value.selectedTvId == tv.tvId) disconnectTv()
      repository.removeTv(tv.tvId)
      showMessage("Removed ${tv.name}")
    }
  }

  fun clearPairingMessages() {
    _uiState.update { it.copy(pairingError = null, pairingMessage = null, probeStatus = null) }
  }

  // Remote commands
  fun sendKey(key: RemoteKey, longPress: Boolean = false) {
    client.sendAsync(ControlMessage.RemoteKeyCommand(key, longPress))
  }

  fun sendTouchMove(dx: Float, dy: Float) {
    client.sendAsync(ControlMessage.TouchpadMove(dx, dy))
  }

  fun sendTouchClick(rightClick: Boolean = false) {
    client.sendAsync(ControlMessage.TouchpadClick(rightClick))
  }

  fun sendTouchScroll(dx: Float, dy: Float) {
    client.sendAsync(ControlMessage.TouchpadScroll(dx, dy))
  }

  fun setVolume(percent: Int) {
    client.sendAsync(ControlMessage.VolumeSet(percent.coerceIn(0, 100)))
  }

  fun seekTo(positionMs: Long) {
    client.sendAsync(ControlMessage.MediaSeek(positionMs.coerceAtLeast(0L)))
  }

  // Keyboard & Keypad
  fun updateTextDraft(text: String) {
    _uiState.update { it.copy(textDraft = text.take(ProtocolConstants.MAX_TEXT_INPUT_LENGTH)) }
  }

  fun sendText(text: String, append: Boolean = true) {
    if (text.isEmpty()) return
    client.sendAsync(ControlMessage.TextInput(text, append))
  }

  fun sendSpecialKey(key: KeySpecial) {
    client.sendAsync(ControlMessage.TextSpecialKey(key))
    if (key == KeySpecial.BACKSPACE) {
      _uiState.update { it.copy(textDraft = it.textDraft.dropLast(1)) }
    } else if (key == KeySpecial.CLEAR) {
      _uiState.update { it.copy(textDraft = "") }
    } else if (key == KeySpecial.SPACE) {
      _uiState.update { it.copy(textDraft = it.textDraft + " ") }
    }
  }

  fun commitDraftToTv() {
    val draft = _uiState.value.textDraft
    if (draft.isNotEmpty()) {
      client.sendAsync(ControlMessage.TextInput(draft, append = false))
      client.sendAsync(ControlMessage.TextSpecialKey(KeySpecial.ENTER))
      showMessage("Sent text to TV")
    }
  }

  fun syncClipboardToTv() {
    if (!settings.value.allowClipboardSync) {
      showMessage("Clipboard sync is disabled in Privacy settings")
      return
    }
    val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(getApplication())?.toString()
    if (text.isNullOrBlank()) {
      showMessage("Clipboard is empty")
      return
    }
    client.sendAsync(ControlMessage.ClipboardSync(text.take(ProtocolConstants.MAX_TEXT_INPUT_LENGTH)))
    showMessage("Clipboard synced to TV")
  }

  fun sendKeypadDigit(digit: String) {
    client.sendAsync(ControlMessage.KeypadDigit(digit))
    _uiState.update { state ->
      val next = when (digit.uppercase()) {
        "CLEAR" -> ""
        "BACKSPACE" -> state.keypadDraft.dropLast(1)
        "ENTER" -> state.keypadDraft
        else -> (state.keypadDraft + digit.take(1)).takeLast(12)
      }
      state.copy(keypadDraft = next)
    }
  }

  // Photo controls
  fun photoControl(action: String) {
    if (action == "toggle_slideshow") {
      _uiState.update { it.copy(slideshowEnabled = !it.slideshowEnabled) }
    }
    client.sendAsync(ControlMessage.PhotoControl(action))
  }

  // Files & Media Sharing
  fun setFileFilter(category: MediaCategory?) {
    _uiState.update { it.copy(fileFilter = category) }
    refreshFiles()
  }

  fun refreshFiles() {
    if (client.currentEndpoint() == null) return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingFiles = true) }
      when (val res = client.fetchFiles(_uiState.value.fileFilter?.name)) {
        is AppResult.Success -> _uiState.update {
          it.copy(remoteFiles = res.value.files, storage = res.value.storage, isLoadingFiles = false)
        }
        is AppResult.Failure -> _uiState.update {
          it.copy(isLoadingFiles = false, snackbarMessage = res.message)
        }
      }
    }
  }

  fun uploadUris(uris: List<Uri>, openAsMedia: Boolean = false) {
    if (uris.isEmpty()) return
    if (connectionState.value !is ConnectionState.Connected) {
      showMessage("Connect to a TV first")
      return
    }
    val resolver = getApplication<Application>().contentResolver
    viewModelScope.launch {
      val uploadedPhotos = mutableListOf<PhotoItem>()
      val uploadedTracks = mutableListOf<TrackItem>()
      var uploadedVideo: RemoteFileEntry? = null

      for (uri in uris) {
        val (name, size) = queryUriMeta(uri)
        val mime = resolver.getType(uri) ?: MimeTypes.fromFileName(name)
        val cat = MimeTypes.categorize(mime, name)
        val transferId = UUID.randomUUID().toString()
        val active = ActiveTransfer(transferId, name, "UPLOAD", size)
        _uiState.update { it.copy(activeTransfers = it.activeTransfers + active) }
        repository.recordTransfer(
          TransferRecordEntity(
            id = transferId,
            direction = "UPLOAD",
            fileName = name,
            mimeType = mime,
            category = cat.name,
            sizeBytes = size,
            status = "ACTIVE",
            peerName = (connectionState.value as? ConnectionState.Connected)?.tvName ?: "TV"
          )
        )

        val job = launch {
          val stream = resolver.openInputStream(uri)
          if (stream == null) {
            finishActiveTransfer(transferId, "FAILED", 0L, "Could not open selected file")
            return@launch
          }
          val res = client.uploadStream(
            inputStream = stream,
            fileName = name,
            mimeType = mime,
            totalBytes = size,
            onProgress = { bytes ->
              _uiState.update { st ->
                st.copy(activeTransfers = st.activeTransfers.map { t ->
                  if (t.id == transferId) t.copy(transferredBytes = bytes) else t
                })
              }
            },
            isCancelled = { active.cancelFlag.get() }
          )
          when (res) {
            is AppResult.Success -> {
              val entry = res.value.file
              finishActiveTransfer(transferId, "COMPLETED", entry?.sizeBytes ?: size, null)
              if (entry != null) {
                val url = client.buildAuthenticatedFileUrl(entry.relativePath).orEmpty()
                when (cat) {
                  MediaCategory.IMAGE -> uploadedPhotos.add(
                    PhotoItem(entry.id, entry.name, url, entry.relativePath, entry.sizeBytes)
                  )
                  MediaCategory.AUDIO -> uploadedTracks.add(
                    TrackItem(entry.id, entry.name.substringBeforeLast('.'), "Shared Track", "", url, entry.relativePath, entry.mimeType)
                  )
                  MediaCategory.VIDEO -> if (uploadedVideo == null) uploadedVideo = entry
                  else -> Unit
                }
              }
            }
            is AppResult.Failure -> {
              val st = if (res.code == "CANCELLED") "CANCELLED" else "FAILED"
              finishActiveTransfer(transferId, st, 0L, res.message)
              showMessage(res.message)
            }
          }
        }
        activeTransferJobs[transferId] = job
        job.join()
        activeTransferJobs.remove(transferId)
      }

      refreshFiles()
      if (openAsMedia) {
        when {
          uploadedPhotos.isNotEmpty() -> {
            client.sendAsync(ControlMessage.PhotoShow(uploadedPhotos, 0, slideshow = _uiState.value.slideshowEnabled))
            showMessage("Showing ${uploadedPhotos.size} photo(s) on TV")
          }
          uploadedVideo != null -> {
            val v = uploadedVideo!!
            val url = client.buildAuthenticatedFileUrl(v.relativePath).orEmpty()
            client.sendAsync(ControlMessage.VideoPlay(v.name, url, v.relativePath, v.mimeType))
            showMessage("Playing ${v.name} on TV")
          }
          uploadedTracks.isNotEmpty() -> {
            client.sendAsync(ControlMessage.MusicPlay(uploadedTracks, 0))
            showMessage("Playing ${uploadedTracks.size} track(s) on TV")
          }
        }
      }
    }
  }

  fun playRemoteFileOnTv(entry: RemoteFileEntry) {
    val url = client.buildAuthenticatedFileUrl(entry.relativePath) ?: return
    when (entry.category) {
      MediaCategory.IMAGE.name -> {
        val photos = _uiState.value.remoteFiles.filter { it.category == MediaCategory.IMAGE.name }.map {
          PhotoItem(it.id, it.name, client.buildAuthenticatedFileUrl(it.relativePath).orEmpty(), it.relativePath, it.sizeBytes)
        }
        val idx = photos.indexOfFirst { it.relativePath == entry.relativePath }.coerceAtLeast(0)
        client.sendAsync(ControlMessage.PhotoShow(photos, idx, _uiState.value.slideshowEnabled))
      }
      MediaCategory.VIDEO.name -> {
        client.sendAsync(ControlMessage.VideoPlay(entry.name, url, entry.relativePath, entry.mimeType))
      }
      MediaCategory.AUDIO.name -> {
        val tracks = _uiState.value.remoteFiles.filter { it.category == MediaCategory.AUDIO.name }.map {
          TrackItem(it.id, it.name.substringBeforeLast('.'), "TV Library", "", client.buildAuthenticatedFileUrl(it.relativePath).orEmpty(), it.relativePath, it.mimeType)
        }
        val idx = tracks.indexOfFirst { it.relativePath == entry.relativePath }.coerceAtLeast(0)
        client.sendAsync(ControlMessage.MusicPlay(tracks, idx))
      }
      else -> showMessage("Use download to save ${entry.name} to phone")
    }
  }

  fun downloadRemoteFile(entry: RemoteFileEntry, outputStream: OutputStream) {
    val transferId = UUID.randomUUID().toString()
    val active = ActiveTransfer(transferId, entry.name, "DOWNLOAD", entry.sizeBytes)
    _uiState.update { it.copy(activeTransfers = it.activeTransfers + active) }
    val job = viewModelScope.launch {
      repository.recordTransfer(
        TransferRecordEntity(
          id = transferId,
          direction = "DOWNLOAD",
          fileName = entry.name,
          mimeType = entry.mimeType,
          category = entry.category,
          sizeBytes = entry.sizeBytes,
          status = "ACTIVE",
          peerName = (connectionState.value as? ConnectionState.Connected)?.tvName ?: "TV"
        )
      )
      when (val res = client.downloadFile(
        relativePath = entry.relativePath,
        outputStream = outputStream,
        onProgress = { bytes ->
          _uiState.update { st ->
            st.copy(activeTransfers = st.activeTransfers.map { t ->
              if (t.id == transferId) t.copy(transferredBytes = bytes) else t
            })
          }
        },
        isCancelled = { active.cancelFlag.get() }
      )) {
        is AppResult.Success -> {
          finishActiveTransfer(transferId, "COMPLETED", res.value, null)
          showMessage("Downloaded ${entry.name}")
        }
        is AppResult.Failure -> {
          val st = if (res.code == "CANCELLED") "CANCELLED" else "FAILED"
          finishActiveTransfer(transferId, st, 0L, res.message)
          showMessage(res.message)
        }
      }
      activeTransferJobs.remove(transferId)
    }
    activeTransferJobs[transferId] = job
  }

  fun cancelTransfer(transferId: String) {
    _uiState.value.activeTransfers.firstOrNull { it.id == transferId }?.cancelFlag?.set(true)
    activeTransferJobs[transferId]?.cancel()
  }

  fun deleteRemoteFile(entry: RemoteFileEntry) {
    viewModelScope.launch {
      when (val res = client.deleteFile(entry.relativePath)) {
        is AppResult.Success -> {
          refreshFiles()
          showMessage("Deleted ${entry.name}")
        }
        is AppResult.Failure -> showMessage(res.message)
      }
    }
  }

  fun clearTransferHistory() {
    viewModelScope.launch { repository.clearTransfers() }
  }

  private suspend fun finishActiveTransfer(id: String, status: String, bytes: Long, error: String?) {
    _uiState.update { st ->
      st.copy(activeTransfers = st.activeTransfers.filterNot { it.id == id })
    }
    repository.finishTransfer(id, status, bytes, error)
  }

  // Screen sharing
  fun setShareResolution(res: String) {
    _uiState.update { it.copy(shareResolution = res) }
  }

  fun startScreenShare(projectionData: Intent) {
    val ctx = getApplication<Application>()
    val svcIntent = Intent(ctx, ScreenShareForegroundService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      ctx.startForegroundService(svcIntent)
    } else {
      ctx.startService(svcIntent)
    }
    val (w, h) = if (_uiState.value.shareResolution == "1080p") 1920 to 1080 else 1280 to 720
    _uiState.update { it.copy(shareError = null) }
    webRtcEngine?.startScreenShareSender(
      projectionData = projectionData,
      width = w,
      height = h,
      fps = 30,
      withAudio = settings.value.screenShareAudio
    )
  }

  fun stopScreenShare() {
    webRtcEngine?.stop()
    client.sendAsync(ControlMessage.RtcStop("stopped_by_user"))
    val ctx = getApplication<Application>()
    ctx.stopService(Intent(ctx, ScreenShareForegroundService::class.java))
  }

  fun disconnectRemoteSession(sessionId: String) {
    client.sendAsync(ControlMessage.DisconnectClient(sessionId, "Disconnected by controller"))
  }

  // Settings
  fun updatePhoneName(name: String) {
    val clean = name.trim().take(36).ifBlank { return }
    viewModelScope.launch {
      preferences.setDeviceName(clean)
      _uiState.update { it.copy(phoneName = clean) }
    }
  }

  fun setHapticFeedback(enabled: Boolean) {
    viewModelScope.launch { preferences.setHapticFeedback(enabled) }
  }

  fun setClipboardSyncAllowed(enabled: Boolean) {
    viewModelScope.launch { preferences.setAllowClipboardSync(enabled) }
  }

  fun setAutoReconnectDefault(enabled: Boolean) {
    viewModelScope.launch { preferences.setAutoReconnect(enabled) }
  }

  fun setScreenShareAudio(enabled: Boolean) {
    viewModelScope.launch { preferences.setScreenShareAudio(enabled) }
  }

  fun clearSnackbar() {
    _uiState.update { it.copy(snackbarMessage = null) }
  }

  private fun showMessage(msg: String) {
    _uiState.update { it.copy(snackbarMessage = msg) }
  }

  private fun queryUriMeta(uri: Uri): Pair<String, Long> {
    val resolver = getApplication<Application>().contentResolver
    var name = "file_${System.currentTimeMillis()}"
    var size = 0L
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
      if (c.moveToFirst()) {
        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
        if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
        if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
      }
    }
    return name to size
  }

  override fun onCleared() {
    nsdBrowser.stopDiscovery()
    stopScreenShare()
    webRtcEngine?.release()
    client.close()
    super.onCleared()
  }
}
