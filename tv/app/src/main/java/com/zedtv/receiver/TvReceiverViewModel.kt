package com.zedtv.receiver

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes as Media3MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.zedtv.common.MediaCategory
import com.zedtv.database.ZedTvDatabase
import com.zedtv.database.entities.PlaylistEntity
import com.zedtv.database.entities.TransferRecordEntity
import com.zedtv.database.entities.TrustedPhoneEntity
import com.zedtv.database.preferences.ZedAppSettings
import com.zedtv.database.preferences.ZedPreferences
import com.zedtv.database.repository.ZedRepository
import com.zedtv.network.LocalNetworkUtils
import com.zedtv.network.NsdAdvertiser
import com.zedtv.network.PairedDeviceRecord
import com.zedtv.network.PairingPinState
import com.zedtv.network.ReceiverAuthStore
import com.zedtv.network.ReceiverTransferListener
import com.zedtv.network.WebRtcEngine
import com.zedtv.network.ZedReceiverServer
import com.zedtv.network.ZedReceiverStorage
import com.zedtv.protocol.ConnectedSessionSummary
import com.zedtv.protocol.ControlMessage
import com.zedtv.protocol.KeySpecial
import com.zedtv.protocol.PhotoItem
import com.zedtv.protocol.PlaybackSnapshot
import com.zedtv.protocol.ProtocolConstants
import com.zedtv.protocol.QrPairingPayload
import com.zedtv.protocol.ReceiverMode
import com.zedtv.protocol.RemoteFileEntry
import com.zedtv.protocol.RemoteKey
import com.zedtv.protocol.RtcStatsPayload
import com.zedtv.protocol.StorageSummary
import com.zedtv.protocol.SubtitleTrackRef
import com.zedtv.protocol.TrackItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import java.io.File
import java.util.UUID

data class TvUiState(
  val mode: ReceiverMode = ReceiverMode.DASHBOARD,
  val tvId: String = "",
  val tvName: String = "ZedTV Receiver",
  val lanIp: String = "127.0.0.1",
  val port: Int = ProtocolConstants.DEFAULT_PORT,
  val isServerRunning: Boolean = false,
  val isNsdAdvertising: Boolean = false,
  val serverError: String? = null,
  val pinState: PairingPinState = PairingPinState("000000", 0L, false),
  val pairingUri: String = "",
  val lastCommandLabel: String = "",
  val typedBuffer: String = "",
  val keypadBuffer: String = "",
  val cursorX: Float = 0.5f,
  val cursorY: Float = 0.5f,
  val cursorVisible: Boolean = false,
  val photos: List<PhotoItem> = emptyList(),
  val photoIndex: Int = 0,
  val slideshowActive: Boolean = false,
  val slideshowIntervalSec: Int = 5,
  val photoZoom: Float = 1f,
  val activeVideoTitle: String = "",
  val activeSubtitles: List<SubtitleTrackRef> = emptyList(),
  val activeSubtitleId: String? = null,
  val musicQueue: List<TrackItem> = emptyList(),
  val musicIndex: Int = 0,
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val volumePercent: Int = 50,
  val isMuted: Boolean = false,
  val files: List<RemoteFileEntry> = emptyList(),
  val fileCategoryFilter: MediaCategory? = null,
  val storage: StorageSummary = StorageSummary(0L, 0L, 0L, 0),
  val sessions: List<ConnectedSessionSummary> = emptyList(),
  val rtcStats: RtcStatsPayload = RtcStatsPayload(),
  val statusToast: String? = null
)

class TvReceiverViewModel(app: Application) : AndroidViewModel(app) {
  private val db = ZedTvDatabase.getInstance(app, "zedtv_receiver.db")
  private val repository = ZedRepository(db)
  private val preferences = ZedPreferences(app)
  val storage = ZedReceiverStorage(app)
  private val nsdAdvertiser = NsdAdvertiser(app)
  private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val clipboardManager = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

  val exoPlayer: ExoPlayer = ExoPlayer.Builder(app).build()

  private var server: ZedReceiverServer? = null
  private var webRtcEngine: WebRtcEngine? = null
  private var slideshowJob: Job? = null
  private var cursorHideJob: Job? = null
  private var toastJob: Job? = null
  private var activeRtcSenderId: String? = null

  private val _uiState = MutableStateFlow(TvUiState())
  val uiState: StateFlow<TvUiState> = _uiState.asStateFlow()

  private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
  val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

  val trustedPhones: StateFlow<List<TrustedPhoneEntity>> = repository.trustedPhones
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val transferHistory: StateFlow<List<TransferRecordEntity>> = repository.transfers
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val playlists: StateFlow<List<PlaylistEntity>> = repository.playlists
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val settings: StateFlow<ZedAppSettings> = preferences.settings
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ZedAppSettings())

  init {
    exoPlayer.addListener(object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        _uiState.update { it.copy(isPlaying = isPlaying) }
        broadcastPlaybackSnapshot()
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val idx = exoPlayer.currentMediaItemIndex
        _uiState.update { state ->
          if (state.mode == ReceiverMode.MUSIC && idx in state.musicQueue.indices) {
            state.copy(musicIndex = idx, activeVideoTitle = state.musicQueue[idx].title)
          } else {
            state
          }
        }
        broadcastPlaybackSnapshot()
      }
    })

    viewModelScope.launch {
      val defaultName = "ZedTV ${Build.MODEL.take(18)}"
      val (tvId, tvName) = preferences.ensureDeviceIdentity(defaultName)
      val ip = LocalNetworkUtils.primaryLanIp()
      _uiState.update {
        it.copy(
          tvId = tvId,
          tvName = tvName,
          lanIp = ip,
          volumePercent = currentVolumePercent()
        )
      }
      initServer(tvId, tvName)
      refreshFiles()
      startProgressTicker()
    }
  }

  fun eglBase(): EglBase? = webRtcEngine?.getEglBase()

  private fun initServer(tvId: String, initialName: String) {
    val authStore = object : ReceiverAuthStore {
      override suspend fun findByToken(token: String): PairedDeviceRecord? {
        var found: TrustedPhoneEntity? = null
        val list = trustedPhones.value
        found = list.firstOrNull { it.authToken == token }
        if (found == null) {
          // Query DB directly in case StateFlow hasn't emitted yet
          repository.trustedPhones
          // Fallback scan isn't needed if we keep a direct in-memory cache synced with Room:
          found = tokenCache[token]
        }
        return found?.toRecord()
      }

      override suspend fun findByDeviceId(deviceId: String): PairedDeviceRecord? {
        return repository.getTrustedPhone(deviceId)?.toRecord()
      }

      override suspend fun savePairedDevice(record: PairedDeviceRecord) {
        val entity = TrustedPhoneEntity(
          deviceId = record.deviceId,
          deviceName = record.deviceName,
          model = record.model,
          authToken = record.authToken,
          fingerprint = record.fingerprint,
          blocked = record.blocked
        )
        tokenCache[record.authToken] = entity
        repository.saveTrustedPhone(entity)
        repository.logEvent(record.deviceId, record.deviceName, "PAIRED", "Device paired securely")
        showToast("Paired: ${record.deviceName}")
      }

      override suspend fun touchDevice(deviceId: String) {
        repository.touchPhone(deviceId)
      }
    }

    // Keep token cache synchronized with Room
    viewModelScope.launch {
      repository.trustedPhones.collect { list ->
        tokenCache.clear()
        list.forEach { tokenCache[it.authToken] = it }
      }
    }

    val transferListener = object : ReceiverTransferListener {
      override suspend fun onFileReceived(entry: RemoteFileEntry, peerName: String) {
        repository.recordTransfer(
          TransferRecordEntity(
            id = UUID.randomUUID().toString(),
            direction = "DOWNLOAD",
            fileName = entry.name,
            mimeType = entry.mimeType,
            category = entry.category,
            sizeBytes = entry.sizeBytes,
            bytesTransferred = entry.sizeBytes,
            status = "COMPLETED",
            peerName = peerName,
            completedAtMs = System.currentTimeMillis()
          )
        )
        refreshFiles()
        showToast("Received ${entry.name}")
      }

      override suspend fun onFileDeleted(relativePath: String, peerName: String) {
        refreshFiles()
      }
    }

    val srv = ZedReceiverServer(
      tvId = tvId,
      tvNameProvider = { _uiState.value.tvName },
      tvModel = Build.MODEL,
      osVersion = "Android ${Build.VERSION.RELEASE}",
      storage = storage,
      authStore = authStore,
      transferListener = transferListener,
      requirePinProvider = { settings.value.requirePinOnNewPair }
    )
    server = srv

    val rtc = WebRtcEngine(
      context = getApplication(),
      localDeviceId = tvId,
      onSignal = { msg ->
        val target = activeRtcSenderId
        viewModelScope.launch {
          if (target != null) srv.sendToDevice(target, msg) else srv.broadcast(msg)
        }
      }
    )
    webRtcEngine = rtc

    viewModelScope.launch {
      rtc.remoteVideoTrack.collect { track -> _remoteVideoTrack.value = track }
    }
    viewModelScope.launch {
      rtc.stats.collect { st -> _uiState.update { it.copy(rtcStats = st) } }
    }
    viewModelScope.launch {
      srv.isRunning.collect { running -> _uiState.update { it.copy(isServerRunning = running) } }
    }
    viewModelScope.launch {
      srv.serverError.collect { err -> _uiState.update { it.copy(serverError = err) } }
    }
    viewModelScope.launch {
      srv.pinState.collect { pin -> updatePinUi(pin) }
    }
    viewModelScope.launch {
      srv.connectedSessions.collect { list -> _uiState.update { it.copy(sessions = list) } }
    }
    viewModelScope.launch {
      nsdAdvertiser.isAdvertising.collect { adv -> _uiState.update { it.copy(isNsdAdvertising = adv) } }
    }
    viewModelScope.launch {
      srv.events.collect { event -> handleControlMessage(event.deviceId, event.deviceName, event.message) }
    }

    val port = settings.value.defaultPort.takeIf { it in 1024..65535 } ?: ProtocolConstants.DEFAULT_PORT
    srv.start(port)
    nsdAdvertiser.start(tvId, initialName, port)
  }

  private val tokenCache = java.util.concurrent.ConcurrentHashMap<String, TrustedPhoneEntity>()

  private fun TrustedPhoneEntity.toRecord() = PairedDeviceRecord(
    deviceId = deviceId,
    deviceName = deviceName,
    model = model,
    authToken = authToken,
    fingerprint = fingerprint,
    blocked = blocked
  )

  private fun updatePinUi(pin: PairingPinState) {
    val st = _uiState.value
    val ip = LocalNetworkUtils.primaryLanIp()
    val payload = QrPairingPayload(
      host = ip,
      port = server?.boundPort?.value ?: st.port,
      pin = pin.pin,
      tvId = st.tvId,
      tvName = st.tvName
    )
    _uiState.update {
      it.copy(
        lanIp = ip,
        pinState = pin,
        pairingUri = payload.toPairingUri()
      )
    }
  }

  fun openMode(mode: ReceiverMode) {
    if (mode == ReceiverMode.PAIRING) {
      server?.activatePairingMode()
    } else if (_uiState.value.mode == ReceiverMode.PAIRING && mode != ReceiverMode.PAIRING) {
      server?.deactivatePairingMode()
    }
    if (mode == ReceiverMode.FILES) refreshFiles()
    _uiState.update { it.copy(mode = mode) }
    broadcastPlaybackSnapshot()
  }

  fun regeneratePairingPin() {
    val state = server?.activatePairingMode() ?: return
    updatePinUi(state)
    showToast("New pairing PIN generated")
  }

  fun toggleServer() {
    val srv = server ?: return
    if (srv.isRunning.value) {
      nsdAdvertiser.stop()
      srv.stop()
    } else {
      val port = settings.value.defaultPort
      srv.start(port)
      nsdAdvertiser.start(_uiState.value.tvId, _uiState.value.tvName, port)
    }
  }

  fun updateTvName(newName: String) {
    val clean = newName.trim().take(40).ifBlank { return }
    viewModelScope.launch {
      preferences.setDeviceName(clean)
      _uiState.update { it.copy(tvName = clean) }
      nsdAdvertiser.start(_uiState.value.tvId, clean, _uiState.value.port)
      updatePinUi(_uiState.value.pinState)
    }
  }

  fun setRequirePin(enabled: Boolean) {
    viewModelScope.launch { preferences.setRequirePinOnNewPair(enabled) }
  }

  fun setHideIp(enabled: Boolean) {
    viewModelScope.launch { preferences.setHideIpOnDashboard(enabled) }
  }

  fun setFileFilter(category: MediaCategory?) {
    _uiState.update { it.copy(fileCategoryFilter = category) }
    refreshFiles()
  }

  fun refreshFiles() {
    viewModelScope.launch {
      val entries = storage.listFiles(_uiState.value.fileCategoryFilter)
      val sum = storage.storageSummary()
      _uiState.update { it.copy(files = entries, storage = sum) }
    }
  }

  fun openLocalFile(entry: RemoteFileEntry) {
    val file = storage.resolveSafe(entry.relativePath) ?: return
    val fileUri = Uri.fromFile(file).toString()
    when (entry.category) {
      MediaCategory.IMAGE.name -> {
        val allPhotos = storage.listFiles(MediaCategory.IMAGE).map {
          PhotoItem(
            id = it.id,
            title = it.name,
            url = Uri.fromFile(storage.resolveSafe(it.relativePath) ?: File("")).toString(),
            relativePath = it.relativePath,
            sizeBytes = it.sizeBytes
          )
        }
        val idx = allPhotos.indexOfFirst { it.relativePath == entry.relativePath }.coerceAtLeast(0)
        _uiState.update {
          it.copy(
            mode = ReceiverMode.PHOTOS,
            photos = allPhotos,
            photoIndex = idx,
            photoZoom = 1f
          )
        }
      }
      MediaCategory.VIDEO.name -> {
        playVideo(entry.name, fileUri, emptyList())
      }
      MediaCategory.AUDIO.name -> {
        val allAudio = storage.listFiles(MediaCategory.AUDIO).map {
          TrackItem(
            id = it.id,
            title = it.name.substringBeforeLast('.'),
            artist = "Local Audio",
            url = Uri.fromFile(storage.resolveSafe(it.relativePath) ?: File("")).toString(),
            relativePath = it.relativePath,
            mimeType = it.mimeType
          )
        }
        val idx = allAudio.indexOfFirst { it.relativePath == entry.relativePath }.coerceAtLeast(0)
        playMusicQueue(allAudio, idx)
      }
      else -> showToast("File stored: ${entry.name}")
    }
  }

  fun deleteLocalFile(entry: RemoteFileEntry) {
    if (storage.deleteFile(entry.relativePath)) {
      refreshFiles()
      showToast("Deleted ${entry.name}")
    }
  }

  private fun handleControlMessage(deviceId: String, deviceName: String, msg: ControlMessage) {
    when (msg) {
      is ControlMessage.RemoteKeyCommand -> handleRemoteKey(msg.key)
      is ControlMessage.TouchpadMove -> {
        _uiState.update { state ->
          state.copy(
            cursorX = (state.cursorX + msg.dx * 0.0022f).coerceIn(0.02f, 0.98f),
            cursorY = (state.cursorY + msg.dy * 0.0022f).coerceIn(0.02f, 0.98f),
            cursorVisible = true,
            lastCommandLabel = "Touchpad move"
          )
        }
        scheduleCursorHide()
      }
      is ControlMessage.TouchpadClick -> {
        _uiState.update { it.copy(lastCommandLabel = if (msg.isRightClick) "Touchpad Right-Click" else "Touchpad Click") }
        handleRemoteKey(if (msg.isRightClick) RemoteKey.BACK else RemoteKey.OK)
      }
      is ControlMessage.TouchpadScroll -> {
        _uiState.update { it.copy(lastCommandLabel = if (msg.dy < 0) "Scroll Down" else "Scroll Up") }
      }
      is ControlMessage.TextInput -> {
        _uiState.update { state ->
          val next = if (msg.append) (state.typedBuffer + msg.text).takeLast(120) else msg.text.take(120)
          state.copy(typedBuffer = next, lastCommandLabel = "Text: ${msg.text.take(24)}")
        }
      }
      is ControlMessage.TextSpecialKey -> {
        _uiState.update { state ->
          val next = when (msg.key) {
            KeySpecial.BACKSPACE -> state.typedBuffer.dropLast(1)
            KeySpecial.CLEAR -> ""
            KeySpecial.SPACE -> state.typedBuffer + " "
            KeySpecial.ENTER -> {
              showToast("Submitted: ${state.typedBuffer.take(40)}")
              state.typedBuffer
            }
            else -> state.typedBuffer
          }
          state.copy(typedBuffer = next, lastCommandLabel = "Key: ${msg.key.name}")
        }
      }
      is ControlMessage.ClipboardSync -> {
        val clip = ClipData.newPlainText("ZedTV", msg.text)
        clipboardManager.setPrimaryClip(clip)
        showToast("Clipboard updated from $deviceName")
      }
      is ControlMessage.KeypadDigit -> {
        _uiState.update { state ->
          val next = when (msg.digit.uppercase()) {
            "CLEAR" -> ""
            "BACKSPACE" -> state.keypadBuffer.dropLast(1)
            "ENTER" -> {
              showToast("Channel / PIN: ${state.keypadBuffer}")
              state.keypadBuffer
            }
            else -> (state.keypadBuffer + msg.digit.take(1)).takeLast(12)
          }
          state.copy(keypadBuffer = next, lastCommandLabel = "Keypad: ${msg.digit}")
        }
      }
      is ControlMessage.VolumeSet -> setVolumePercent(msg.percent)
      is ControlMessage.OpenMode -> openMode(msg.mode)
      is ControlMessage.PhotoShow -> {
        val resolvedPhotos = msg.photos.map { p ->
          val local = if (p.relativePath.isNotBlank()) storage.resolveSafe(p.relativePath) else null
          if (local != null && local.exists()) p.copy(url = Uri.fromFile(local).toString()) else p
        }
        _uiState.update {
          it.copy(
            mode = ReceiverMode.PHOTOS,
            photos = resolvedPhotos,
            photoIndex = msg.startIndex.coerceIn(0, (resolvedPhotos.size - 1).coerceAtLeast(0)),
            slideshowActive = msg.slideshow,
            slideshowIntervalSec = msg.intervalSeconds.coerceIn(2, 30),
            photoZoom = 1f
          )
        }
        updateSlideshowJob()
        broadcastPlaybackSnapshot()
      }
      is ControlMessage.PhotoControl -> handlePhotoControl(msg.action, msg.index, msg.scale)
      is ControlMessage.VideoPlay -> {
        val local = if (msg.relativePath.isNotBlank()) storage.resolveSafe(msg.relativePath) else null
        val targetUrl = if (local != null && local.exists()) Uri.fromFile(local).toString() else msg.url
        playVideo(msg.title, targetUrl, msg.subtitles, msg.startPositionMs)
      }
      is ControlMessage.MediaSeek -> {
        exoPlayer.seekTo(msg.positionMs.coerceAtLeast(0L))
        broadcastPlaybackSnapshot()
      }
      is ControlMessage.VideoSubtitleSelect -> {
        _uiState.update { it.copy(activeSubtitleId = msg.subtitleId) }
        val trackSelector = exoPlayer.trackSelectionParameters.buildUpon()
        if (msg.subtitleId == null) {
          trackSelector.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
          trackSelector.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        }
        exoPlayer.trackSelectionParameters = trackSelector.build()
        broadcastPlaybackSnapshot()
      }
      is ControlMessage.MusicPlay -> {
        val resolved = msg.tracks.map { t ->
          val local = if (t.relativePath.isNotBlank()) storage.resolveSafe(t.relativePath) else null
          if (local != null && local.exists()) t.copy(url = Uri.fromFile(local).toString()) else t
        }
        playMusicQueue(resolved, msg.startIndex, msg.shuffle, msg.repeatMode)
      }
      is ControlMessage.MusicQueueAdd -> {
        val local = if (msg.track.relativePath.isNotBlank()) storage.resolveSafe(msg.track.relativePath) else null
        val track = if (local != null && local.exists()) msg.track.copy(url = Uri.fromFile(local).toString()) else msg.track
        _uiState.update { it.copy(musicQueue = it.musicQueue + track) }
        exoPlayer.addMediaItem(track.toMediaItem())
        showToast("Queued: ${track.title}")
        broadcastPlaybackSnapshot()
      }
      is ControlMessage.RtcStartRequest -> {
        activeRtcSenderId = deviceId
        _uiState.update { it.copy(mode = ReceiverMode.SCREEN_SHARE) }
        showToast("Incoming screen share from $deviceName")
      }
      is ControlMessage.RtcOffer -> {
        activeRtcSenderId = deviceId
        _uiState.update { it.copy(mode = ReceiverMode.SCREEN_SHARE) }
        webRtcEngine?.handleRemoteOffer(msg.sdp)
      }
      is ControlMessage.RtcIceCandidate -> {
        webRtcEngine?.addIceCandidate(msg.sdpMid, msg.sdpMLineIndex, msg.candidate)
      }
      is ControlMessage.RtcStop -> {
        stopScreenShare()
        showToast("Screen sharing ended")
      }
      is ControlMessage.FilesUpdated -> refreshFiles()
      else -> Unit
    }
  }

  private fun handleRemoteKey(key: RemoteKey) {
    _uiState.update { it.copy(lastCommandLabel = "Key: ${key.name}") }
    when (key) {
      RemoteKey.VOL_UP -> adjustVolume(1)
      RemoteKey.VOL_DOWN -> adjustVolume(-1)
      RemoteKey.MUTE -> toggleMute()
      RemoteKey.PLAY_PAUSE -> togglePlayPause()
      RemoteKey.PLAY -> exoPlayer.play()
      RemoteKey.PAUSE -> exoPlayer.pause()
      RemoteKey.STOP -> {
        exoPlayer.stop()
        broadcastPlaybackSnapshot()
      }
      RemoteKey.NEXT -> {
        if (_uiState.value.mode == ReceiverMode.PHOTOS) handlePhotoControl("next")
        else if (exoPlayer.hasNextMediaItem()) exoPlayer.seekToNextMediaItem()
      }
      RemoteKey.PREV -> {
        if (_uiState.value.mode == ReceiverMode.PHOTOS) handlePhotoControl("prev")
        else if (exoPlayer.hasPreviousMediaItem()) exoPlayer.seekToPreviousMediaItem()
      }
      RemoteKey.FAST_FORWARD -> exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtLeast(0L))
      RemoteKey.REWIND -> exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
      RemoteKey.HOME -> openMode(ReceiverMode.DASHBOARD)
      RemoteKey.BACK -> {
        if (_uiState.value.mode != ReceiverMode.DASHBOARD) openMode(ReceiverMode.DASHBOARD)
      }
      RemoteKey.SETTINGS -> openMode(ReceiverMode.DIAGNOSTICS)
      RemoteKey.LEFT -> if (_uiState.value.mode == ReceiverMode.PHOTOS) handlePhotoControl("prev")
      RemoteKey.RIGHT -> if (_uiState.value.mode == ReceiverMode.PHOTOS) handlePhotoControl("next")
      RemoteKey.POWER -> showToast("Hardware power/CEC requires TV HDMI-CEC support")
      else -> Unit
    }
  }

  fun handlePhotoControl(action: String, index: Int? = null, scale: Float? = null) {
    _uiState.update { state ->
      val count = state.photos.size
      if (count == 0) return@update state
      when (action) {
        "next" -> state.copy(photoIndex = (state.photoIndex + 1) % count, photoZoom = 1f)
        "prev" -> state.copy(photoIndex = (state.photoIndex - 1 + count) % count, photoZoom = 1f)
        "goto" -> state.copy(photoIndex = (index ?: 0).coerceIn(0, count - 1), photoZoom = 1f)
        "toggle_slideshow" -> state.copy(slideshowActive = !state.slideshowActive)
        "zoom_in" -> state.copy(photoZoom = (state.photoZoom + 0.5f).coerceAtMost(3f))
        "zoom_out" -> state.copy(photoZoom = (state.photoZoom - 0.5f).coerceAtLeast(1f))
        "reset_zoom" -> state.copy(photoZoom = scale ?: 1f)
        else -> state
      }
    }
    updateSlideshowJob()
    broadcastPlaybackSnapshot()
  }

  private fun updateSlideshowJob() {
    slideshowJob?.cancel()
    if (_uiState.value.slideshowActive && _uiState.value.photos.size > 1) {
      slideshowJob = viewModelScope.launch {
        while (isActive && _uiState.value.slideshowActive) {
          delay(_uiState.value.slideshowIntervalSec * 1000L)
          if (_uiState.value.mode == ReceiverMode.PHOTOS && _uiState.value.photos.isNotEmpty()) {
            _uiState.update { st ->
              st.copy(photoIndex = (st.photoIndex + 1) % st.photos.size, photoZoom = 1f)
            }
            broadcastPlaybackSnapshot()
          }
        }
      }
    }
  }

  private fun playVideo(
    title: String,
    url: String,
    subtitles: List<SubtitleTrackRef>,
    startPosMs: Long = 0L
  ) {
    val subConfigs = subtitles.map { sub ->
      val mime = if (sub.url.endsWith(".vtt", true)) Media3MimeTypes.TEXT_VTT else Media3MimeTypes.APPLICATION_SUBRIP
      MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
        .setMimeType(mime)
        .setLanguage("en")
        .setLabel(sub.label)
        .build()
    }
    val item = MediaItem.Builder()
      .setUri(url)
      .setSubtitleConfigurations(subConfigs)
      .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
      .build()
    exoPlayer.setMediaItem(item, startPosMs)
    exoPlayer.prepare()
    exoPlayer.playWhenReady = true
    _uiState.update {
      it.copy(
        mode = ReceiverMode.VIDEO,
        activeVideoTitle = title,
        activeSubtitles = subtitles,
        activeSubtitleId = subtitles.firstOrNull()?.id
      )
    }
    broadcastPlaybackSnapshot()
  }

  private fun playMusicQueue(
    tracks: List<TrackItem>,
    startIndex: Int = 0,
    shuffle: Boolean = false,
    repeatMode: String = "off"
  ) {
    if (tracks.isEmpty()) return
    val idx = startIndex.coerceIn(0, tracks.lastIndex)
    exoPlayer.setMediaItems(tracks.map { it.toMediaItem() }, idx, 0L)
    exoPlayer.shuffleModeEnabled = shuffle
    exoPlayer.repeatMode = when (repeatMode) {
      "one" -> Player.REPEAT_MODE_ONE
      "all" -> Player.REPEAT_MODE_ALL
      else -> Player.REPEAT_MODE_OFF
    }
    exoPlayer.prepare()
    exoPlayer.playWhenReady = true
    _uiState.update {
      it.copy(
        mode = ReceiverMode.MUSIC,
        musicQueue = tracks,
        musicIndex = idx,
        activeVideoTitle = tracks[idx].title
      )
    }
    broadcastPlaybackSnapshot()
  }

  private fun TrackItem.toMediaItem(): MediaItem =
    MediaItem.Builder()
      .setMediaId(id)
      .setUri(url)
      .setMediaMetadata(
        MediaMetadata.Builder()
          .setTitle(title)
          .setArtist(artist)
          .setAlbumTitle(album)
          .build()
      )
      .build()

  fun togglePlayPause() {
    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
  }

  fun seekBy(deltaMs: Long) {
    val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
    exoPlayer.seekTo(target)
  }

  fun seekTo(positionMs: Long) {
    exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
  }

  fun adjustVolume(direction: Int) {
    val flag = AudioManager.FLAG_SHOW_UI
    audioManager.adjustStreamVolume(
      AudioManager.STREAM_MUSIC,
      if (direction >= 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
      flag
    )
    _uiState.update { it.copy(volumePercent = currentVolumePercent(), isMuted = false) }
    broadcastPlaybackSnapshot()
  }

  fun setVolumePercent(percent: Int) {
    val clamped = percent.coerceIn(0, 100)
    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    val target = (max * clamped / 100f).toInt().coerceIn(0, max)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    _uiState.update { it.copy(volumePercent = clamped, isMuted = clamped == 0) }
    broadcastPlaybackSnapshot()
  }

  fun toggleMute() {
    val nextMute = !_uiState.value.isMuted
    audioManager.adjustStreamVolume(
      AudioManager.STREAM_MUSIC,
      if (nextMute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
      0
    )
    _uiState.update { it.copy(isMuted = nextMute) }
    broadcastPlaybackSnapshot()
  }

  fun stopScreenShare() {
    webRtcEngine?.stop()
    activeRtcSenderId = null
    if (_uiState.value.mode == ReceiverMode.SCREEN_SHARE) {
      openMode(ReceiverMode.DASHBOARD)
    }
  }

  fun disconnectSession(sessionId: String) {
    server?.disconnectSession(sessionId)
    showToast("Session disconnected")
  }

  fun togglePhoneBlocked(deviceId: String, blocked: Boolean) {
    viewModelScope.launch {
      repository.setPhoneBlocked(deviceId, blocked)
      if (blocked) server?.disconnectDevice(deviceId, "Blocked by TV")
    }
  }

  fun revokePhone(deviceId: String) {
    viewModelScope.launch {
      server?.disconnectDevice(deviceId, "Pairing revoked")
      repository.removeTrustedPhone(deviceId)
      showToast("Phone revoked")
    }
  }

  fun revokeAllPhones() {
    viewModelScope.launch {
      _uiState.value.sessions.forEach { server?.disconnectSession(it.sessionId, "All devices revoked") }
      repository.clearTrustedPhones()
      tokenCache.clear()
      showToast("All paired phones revoked")
    }
  }

  fun createSamplePlaylist(name: String) {
    val clean = name.trim().take(40).ifBlank { return }
    viewModelScope.launch {
      repository.savePlaylist(PlaylistEntity(id = UUID.randomUUID().toString(), name = clean))
    }
  }

  private fun currentVolumePercent(): Int {
    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    return (cur * 100 / max).coerceIn(0, 100)
  }

  private fun startProgressTicker() {
    viewModelScope.launch {
      while (isActive) {
        if (exoPlayer.playbackState != Player.STATE_IDLE) {
          _uiState.update {
            it.copy(
              positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
              durationMs = exoPlayer.duration.coerceAtLeast(0L)
            )
          }
        }
        delay(800L)
      }
    }
  }

  private fun broadcastPlaybackSnapshot() {
    val srv = server ?: return
    val st = _uiState.value
    val snapshot = PlaybackSnapshot(
      mode = st.mode,
      isPlaying = exoPlayer.isPlaying,
      title = st.activeVideoTitle.ifBlank { st.photos.getOrNull(st.photoIndex)?.title.orEmpty() },
      positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
      durationMs = exoPlayer.duration.coerceAtLeast(0L),
      volumePercent = st.volumePercent,
      isMuted = st.isMuted,
      photoIndex = st.photoIndex,
      photoCount = st.photos.size,
      slideshowActive = st.slideshowActive,
      activeSubtitleId = st.activeSubtitleId,
      queueSize = st.musicQueue.size,
      queueIndex = st.musicIndex
    )
    viewModelScope.launch { srv.broadcastPlayback(snapshot) }
  }

  private fun scheduleCursorHide() {
    cursorHideJob?.cancel()
    cursorHideJob = viewModelScope.launch {
      delay(4000L)
      _uiState.update { it.copy(cursorVisible = false) }
    }
  }

  private fun showToast(text: String) {
    toastJob?.cancel()
    _uiState.update { it.copy(statusToast = text) }
    toastJob = viewModelScope.launch {
      delay(3500L)
      _uiState.update { it.copy(statusToast = null) }
    }
  }

  override fun onCleared() {
    slideshowJob?.cancel()
    nsdAdvertiser.stop()
    server?.stop()
    webRtcEngine?.release()
    exoPlayer.release()
    super.onCleared()
  }
}
