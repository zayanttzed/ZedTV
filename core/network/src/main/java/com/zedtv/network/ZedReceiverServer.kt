package com.zedtv.network

import com.zedtv.common.FileSanitizer
import com.zedtv.common.MediaCategory
import com.zedtv.common.MimeTypes
import com.zedtv.protocol.AuthChallengeRequest
import com.zedtv.protocol.AuthChallengeResponse
import com.zedtv.protocol.AuthVerifyRequest
import com.zedtv.protocol.AuthVerifyResponse
import com.zedtv.protocol.ConnectedSessionSummary
import com.zedtv.protocol.ControlMessage
import com.zedtv.protocol.CryptoAuth
import com.zedtv.protocol.DeviceCapabilities
import com.zedtv.protocol.DeviceInfo
import com.zedtv.protocol.DeviceRole
import com.zedtv.protocol.FileDeleteRequest
import com.zedtv.protocol.FileListResponse
import com.zedtv.protocol.FileUploadResponse
import com.zedtv.protocol.HealthResponse
import com.zedtv.protocol.PairingRequest
import com.zedtv.protocol.PairingResponse
import com.zedtv.protocol.PlaybackSnapshot
import com.zedtv.protocol.ProtocolConstants
import com.zedtv.protocol.RemoteFileEntry
import com.zedtv.protocol.ZedProtocolJson
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.jvm.javaio.copyTo
import io.ktor.utils.io.writeFully
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

data class PairingPinState(
  val pin: String,
  val expiresAtMs: Long,
  val isActive: Boolean
)

data class IncomingControlEvent(
  val sessionId: String,
  val deviceId: String,
  val deviceName: String,
  val message: ControlMessage
)

data class PairedDeviceRecord(
  val deviceId: String,
  val deviceName: String,
  val model: String,
  val authToken: String,
  val fingerprint: String,
  val blocked: Boolean = false
)

interface ReceiverAuthStore {
  suspend fun findByToken(token: String): PairedDeviceRecord?
  suspend fun findByDeviceId(deviceId: String): PairedDeviceRecord?
  suspend fun savePairedDevice(record: PairedDeviceRecord)
  suspend fun touchDevice(deviceId: String)
}

interface ReceiverTransferListener {
  suspend fun onFileReceived(entry: RemoteFileEntry, peerName: String)
  suspend fun onFileDeleted(relativePath: String, peerName: String)
}

class ZedReceiverServer(
  private val tvId: String,
  private val tvNameProvider: () -> String,
  private val tvModel: String,
  private val osVersion: String,
  private val storage: ZedReceiverStorage,
  private val authStore: ReceiverAuthStore,
  private val transferListener: ReceiverTransferListener? = null,
  private val requirePinProvider: () -> Boolean = { true }
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

  private val activeChallenges = ConcurrentHashMap<String, Pair<String, Long>>() // deviceId -> (nonce, expiresAt)
  private val pairingAttempts = ConcurrentHashMap<String, MutableList<Long>>() // remoteIp -> timestamps
  private val sessions = ConcurrentHashMap<String, ActiveClientSession>()

  private val _isRunning = MutableStateFlow(false)
  val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

  private val _boundPort = MutableStateFlow(ProtocolConstants.DEFAULT_PORT)
  val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

  private val _serverError = MutableStateFlow<String?>(null)
  val serverError: StateFlow<String?> = _serverError.asStateFlow()

  private val _pinState = MutableStateFlow(
    PairingPinState(
      pin = CryptoAuth.generatePairingPin(),
      expiresAtMs = System.currentTimeMillis() + ProtocolConstants.PAIRING_CODE_TTL_MS,
      isActive = false
    )
  )
  val pinState: StateFlow<PairingPinState> = _pinState.asStateFlow()

  private val _connectedSessions = MutableStateFlow<List<ConnectedSessionSummary>>(emptyList())
  val connectedSessions: StateFlow<List<ConnectedSessionSummary>> = _connectedSessions.asStateFlow()

  private val _events = MutableSharedFlow<IncomingControlEvent>(extraBufferCapacity = 128)
  val events: SharedFlow<IncomingControlEvent> = _events.asSharedFlow()

  private data class ActiveClientSession(
    val sessionId: String,
    val deviceId: String,
    val deviceName: String,
    val ipAddress: String,
    val connectedAtMs: Long,
    var lastSeenMs: Long,
    var isScreenSharing: Boolean,
    val socket: WebSocketSession
  ) {
    fun toSummary() = ConnectedSessionSummary(
      sessionId = sessionId,
      deviceId = deviceId,
      deviceName = deviceName,
      connectedAtMs = connectedAtMs,
      lastSeenMs = lastSeenMs,
      ipAddress = ipAddress,
      isScreenSharing = isScreenSharing
    )
  }

  fun start(port: Int = ProtocolConstants.DEFAULT_PORT) {
    if (_isRunning.value) return
    _serverError.value = null
    runCatching {
      val server = embeddedServer(CIO, port = port, host = "0.0.0.0") {
        install(ContentNegotiation) {
          json(ZedProtocolJson)
        }
        install(WebSockets) {
          pingPeriod = 15.seconds
          timeout = 30.seconds
          maxFrameSize = 2L * 1024L * 1024L
        }
        install(StatusPages) {
          exception<Throwable> { call, cause ->
            call.respond(
              HttpStatusCode.InternalServerError,
              mapOf("error" to (cause.message ?: "Internal server error"))
            )
          }
        }
        routing {
          get(ProtocolConstants.PATH_HEALTH) {
            call.respond(
              HealthResponse(
                status = "ok",
                tvId = tvId,
                tvName = tvNameProvider(),
                protocolVersion = ProtocolConstants.PROTOCOL_VERSION,
                connectedClients = sessions.size,
                pairingActive = isPinValidNow()
              )
            )
          }

          get(ProtocolConstants.PATH_INFO) {
            val host = LocalNetworkUtils.primaryLanIp()
            call.respond(
              DeviceInfo(
                deviceId = tvId,
                name = tvNameProvider(),
                role = DeviceRole.TV,
                model = tvModel,
                osVersion = osVersion,
                host = host,
                port = _boundPort.value,
                fingerprint = CryptoAuth.fingerprint(tvId, tvNameProvider()),
                capabilities = DeviceCapabilities(
                  remoteControl = true,
                  keyboardInput = true,
                  photoGallery = true,
                  videoPlayer = true,
                  musicPlayer = true,
                  fileTransfer = true,
                  screenSharing = true,
                  systemKeyInjection = false,
                  cecPowerControl = false,
                  androidTvRemoteBridge = false
                )
              )
            )
          }

          post(ProtocolConstants.PATH_PAIR) {
            val remoteIp = call.request.origin.remoteAddress
            if (isRateLimited(remoteIp)) {
              call.respond(
                HttpStatusCode.TooManyRequests,
                PairingResponse(
                  accepted = false,
                  errorMessage = "Too many pairing attempts. Wait 60 seconds."
                )
              )
              return@post
            }
            val request = call.receive<PairingRequest>()
            if (request.deviceId.isBlank() || request.deviceName.isBlank()) {
              call.respond(
                HttpStatusCode.BadRequest,
                PairingResponse(accepted = false, errorMessage = "Invalid device identity.")
              )
              return@post
            }
            val existing = authStore.findByDeviceId(request.deviceId)
            if (existing?.blocked == true) {
              call.respond(
                HttpStatusCode.Forbidden,
                PairingResponse(accepted = false, errorMessage = "This device is blocked by the TV.")
              )
              return@post
            }

            if (requirePinProvider()) {
              val currentPin = _pinState.value
              if (!currentPin.isActive || System.currentTimeMillis() > currentPin.expiresAtMs) {
                call.respond(
                  HttpStatusCode.Forbidden,
                  PairingResponse(
                    accepted = false,
                    errorMessage = "Pairing mode is inactive or PIN expired on TV."
                  )
                )
                return@post
              }
              if (!CryptoAuth.constantTimeEquals(currentPin.pin, request.pin.trim())) {
                recordPairingAttempt(remoteIp)
                call.respond(
                  HttpStatusCode.Unauthorized,
                  PairingResponse(accepted = false, errorMessage = "Incorrect pairing PIN.")
                )
                return@post
              }
            }

            val token = CryptoAuth.generateToken()
            val fingerprint = CryptoAuth.fingerprint(tvId, token)
            authStore.savePairedDevice(
              PairedDeviceRecord(
                deviceId = request.deviceId,
                deviceName = request.deviceName.take(48),
                model = request.model.take(48),
                authToken = token,
                fingerprint = fingerprint,
                blocked = false
              )
            )
            call.respond(
              PairingResponse(
                accepted = true,
                authToken = token,
                tvId = tvId,
                tvName = tvNameProvider(),
                fingerprint = fingerprint,
                capabilities = DeviceCapabilities()
              )
            )
          }

          post(ProtocolConstants.PATH_AUTH_CHALLENGE) {
            val req = call.receive<AuthChallengeRequest>()
            val paired = authStore.findByDeviceId(req.deviceId)
            if (paired == null || paired.blocked) {
              call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Device not paired or blocked"))
              return@post
            }
            val nonce = CryptoAuth.generateNonce()
            val expires = System.currentTimeMillis() + ProtocolConstants.CHALLENGE_TTL_MS
            activeChallenges[req.deviceId] = nonce to expires
            call.respond(
              AuthChallengeResponse(
                nonce = nonce,
                expiresAtEpochMs = expires,
                tvId = tvId
              )
            )
          }

          post(ProtocolConstants.PATH_AUTH_VERIFY) {
            val req = call.receive<AuthVerifyRequest>()
            val paired = authStore.findByDeviceId(req.deviceId)
            if (paired == null || paired.blocked) {
              call.respond(
                HttpStatusCode.Unauthorized,
                AuthVerifyResponse(authenticated = false, errorMessage = "Device not paired or blocked")
              )
              return@post
            }
            val challenge = activeChallenges.remove(req.deviceId)
            if (challenge == null || challenge.first != req.nonce || System.currentTimeMillis() > challenge.second) {
              call.respond(
                HttpStatusCode.Unauthorized,
                AuthVerifyResponse(authenticated = false, errorMessage = "Challenge expired or invalid")
              )
              return@post
            }
            val ok = CryptoAuth.verifyAuthProof(
              sharedToken = paired.authToken,
              nonce = req.nonce,
              deviceId = req.deviceId,
              providedProof = req.proofHmac
            )
            if (!ok) {
              call.respond(
                HttpStatusCode.Unauthorized,
                AuthVerifyResponse(authenticated = false, errorMessage = "Invalid HMAC proof")
              )
              return@post
            }
            authStore.touchDevice(paired.deviceId)
            call.respond(
              AuthVerifyResponse(
                authenticated = true,
                sessionId = CryptoAuth.generateSessionId()
              )
            )
          }

          get(ProtocolConstants.PATH_STORAGE) {
            val auth = authenticateCall(call) ?: return@get
            authStore.touchDevice(auth.deviceId)
            call.respond(storage.storageSummary())
          }

          get(ProtocolConstants.PATH_FILES) {
            val auth = authenticateCall(call) ?: return@get
            val categoryParam = call.request.queryParameters["category"]
            val cat = categoryParam?.let { name ->
              runCatching { MediaCategory.valueOf(name.uppercase()) }.getOrNull()
            }
            val files = storage.listFiles(cat)
            call.respond(
              FileListResponse(
                files = files,
                storage = storage.storageSummary()
              )
            )
          }

          post(ProtocolConstants.PATH_FILES_UPLOAD) {
            val auth = authenticateCall(call) ?: return@post
            val rawNameHeader = call.request.header(ProtocolConstants.HEADER_FILE_NAME)
              ?.let { runCatching { URLDecoder.decode(it, Charsets.UTF_8.name()) }.getOrDefault(it) }
              ?: "upload_${System.currentTimeMillis()}.bin"
            val mimeHeader = call.request.header(ProtocolConstants.HEADER_MIME_TYPE)
              ?: MimeTypes.fromFileName(rawNameHeader)
            val contentLength = call.request.header(HttpHeaders.ContentLength)?.toLongOrNull() ?: 0L
            if (contentLength > ProtocolConstants.MAX_FILE_UPLOAD_BYTES) {
              call.respond(
                HttpStatusCode.PayloadTooLarge,
                FileUploadResponse(success = false, errorMessage = "File exceeds 4 GiB limit")
              )
              return@post
            }
            val (targetFile, category) = storage.allocateTarget(rawNameHeader, mimeHeader)
            val tempFile = File(targetFile.parentFile, ".${targetFile.name}.part")
            var written = 0L
            try {
              val channel = call.receiveChannel()
              tempFile.outputStream().buffered(64 * 1024).use { out ->
                written = channel.copyTo(out)
              }
              if (written > ProtocolConstants.MAX_FILE_UPLOAD_BYTES) {
                tempFile.delete()
                call.respond(
                  HttpStatusCode.PayloadTooLarge,
                  FileUploadResponse(success = false, errorMessage = "Uploaded stream exceeded limit")
                )
                return@post
              }
              if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
              }
              val rel = "${category.folderName}/${targetFile.name}"
              val entry = RemoteFileEntry(
                id = rel,
                name = targetFile.name,
                relativePath = rel,
                category = category.name,
                mimeType = mimeHeader,
                sizeBytes = targetFile.length(),
                modifiedAtMs = targetFile.lastModified()
              )
              transferListener?.onFileReceived(entry, auth.deviceName)
              broadcast(ControlMessage.FilesUpdated(reason = "uploaded:${targetFile.name}"))
              call.respond(FileUploadResponse(success = true, file = entry))
            } catch (e: Exception) {
              tempFile.delete()
              call.respond(
                HttpStatusCode.InternalServerError,
                FileUploadResponse(success = false, errorMessage = e.message ?: "Upload failed")
              )
            }
          }

          get(ProtocolConstants.PATH_FILES_DOWNLOAD) {
            if (authenticateCall(call) == null) return@get
            val relPath = call.request.queryParameters["path"]
            if (relPath.isNullOrBlank()) {
              call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing path parameter"))
              return@get
            }
            val file = storage.resolveSafe(relPath)
            if (file == null || !file.isFile) {
              call.respond(HttpStatusCode.NotFound, mapOf("error" to "File not found"))
              return@get
            }
            respondFileWithRanges(call, file)
          }

          post(ProtocolConstants.PATH_FILES_DELETE) {
            val auth = authenticateCall(call) ?: return@post
            val req = call.receive<FileDeleteRequest>()
            val deleted = storage.deleteFile(req.relativePath)
            if (deleted) {
              transferListener?.onFileDeleted(req.relativePath, auth.deviceName)
              broadcast(ControlMessage.FilesUpdated(reason = "deleted"))
              call.respond(mapOf("deleted" to true))
            } else {
              call.respond(HttpStatusCode.NotFound, mapOf("deleted" to false, "error" to "File not found"))
            }
          }

          webSocket(ProtocolConstants.PATH_WS_CONTROL) {
            val token = call.request.header(ProtocolConstants.HEADER_AUTH_TOKEN)
              ?: call.request.queryParameters["token"]
            val paired = token?.let { authStore.findByToken(it) }
            if (paired == null || paired.blocked) {
              close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
              return@webSocket
            }
            val sessionId = CryptoAuth.generateSessionId()
            val remoteIp = call.request.origin.remoteAddress
            val now = System.currentTimeMillis()
            val session = ActiveClientSession(
              sessionId = sessionId,
              deviceId = paired.deviceId,
              deviceName = paired.deviceName,
              ipAddress = remoteIp,
              connectedAtMs = now,
              lastSeenMs = now,
              isScreenSharing = false,
              socket = this
            )
            sessions[sessionId] = session
            authStore.touchDevice(paired.deviceId)
            publishSessions()

            try {
              val hello = ControlMessage.Hello(
                device = DeviceInfo(
                  deviceId = tvId,
                  name = tvNameProvider(),
                  role = DeviceRole.TV,
                  model = tvModel,
                  osVersion = osVersion,
                  host = LocalNetworkUtils.primaryLanIp(),
                  port = _boundPort.value
                ),
                sessionId = sessionId
              )
              send(Frame.Text(ZedProtocolJson.encodeToString(ControlMessage.serializer(), hello)))
              send(
                Frame.Text(
                  ZedProtocolJson.encodeToString(
                    ControlMessage.serializer(),
                    ControlMessage.SessionsUpdate(sessions.values.map { it.toSummary() })
                  )
                )
              )

              for (frame in incoming) {
                if (frame is Frame.Text) {
                  session.lastSeenMs = System.currentTimeMillis()
                  val text = frame.readText()
                  val msg = runCatching {
                    ZedProtocolJson.decodeFromString(ControlMessage.serializer(), text)
                  }.getOrNull() ?: continue

                  when (msg) {
                    is ControlMessage.Ping -> {
                      val pong = ControlMessage.Pong(id = msg.id, sentAtMs = msg.sentAtMs)
                      send(Frame.Text(ZedProtocolJson.encodeToString(ControlMessage.serializer(), pong)))
                    }
                    is ControlMessage.RtcStartRequest -> {
                      session.isScreenSharing = true
                      publishSessions()
                      _events.tryEmit(IncomingControlEvent(sessionId, paired.deviceId, paired.deviceName, msg))
                    }
                    is ControlMessage.RtcStop -> {
                      session.isScreenSharing = false
                      publishSessions()
                      _events.tryEmit(IncomingControlEvent(sessionId, paired.deviceId, paired.deviceName, msg))
                    }
                    is ControlMessage.DisconnectClient -> {
                      disconnectSession(msg.targetSessionId, msg.reason)
                    }
                    else -> {
                      _events.tryEmit(IncomingControlEvent(sessionId, paired.deviceId, paired.deviceName, msg))
                    }
                  }
                }
              }
            } finally {
              sessions.remove(sessionId)
              publishSessions()
            }
          }
        }
      }
      server.start(wait = false)
      engine = server
      _boundPort.value = port
      _isRunning.value = true
    }.onFailure { err ->
      _serverError.value = err.message ?: "Failed to start receiver server on port $port"
      _isRunning.value = false
    }
  }

  fun stop() {
    val current = engine
    engine = null
    sessions.values.forEach { s ->
      scope.launch {
        runCatching { s.socket.close(CloseReason(CloseReason.Codes.GOING_AWAY, "Server stopping")) }
      }
    }
    sessions.clear()
    publishSessions()
    current?.stop(gracePeriodMillis = 200, timeoutMillis = 1000)
    _isRunning.value = false
  }

  fun activatePairingMode(ttlMs: Long = ProtocolConstants.PAIRING_CODE_TTL_MS): PairingPinState {
    val next = PairingPinState(
      pin = CryptoAuth.generatePairingPin(),
      expiresAtMs = System.currentTimeMillis() + ttlMs,
      isActive = true
    )
    _pinState.value = next
    return next
  }

  fun deactivatePairingMode() {
    _pinState.value = _pinState.value.copy(isActive = false)
  }

  fun isPinValidNow(): Boolean {
    val p = _pinState.value
    return p.isActive && System.currentTimeMillis() <= p.expiresAtMs
  }

  suspend fun broadcast(message: ControlMessage) {
    val json = ZedProtocolJson.encodeToString(ControlMessage.serializer(), message)
    val dead = mutableListOf<String>()
    sessions.forEach { (id, s) ->
      val result = runCatching { s.socket.send(Frame.Text(json)) }
      if (result.isFailure) dead.add(id)
    }
    if (dead.isNotEmpty()) {
      dead.forEach { sessions.remove(it) }
      publishSessions()
    }
  }

  suspend fun sendToDevice(deviceId: String, message: ControlMessage) {
    val json = ZedProtocolJson.encodeToString(ControlMessage.serializer(), message)
    sessions.values.filter { it.deviceId == deviceId }.forEach { s ->
      runCatching { s.socket.send(Frame.Text(json)) }
    }
  }

  suspend fun broadcastPlayback(snapshot: PlaybackSnapshot) {
    broadcast(ControlMessage.PlaybackState(snapshot))
  }

  fun disconnectSession(sessionId: String, reason: String = "Disconnected by TV") {
    val session = sessions.remove(sessionId) ?: return
    publishSessions()
    scope.launch {
      runCatching {
        session.socket.close(CloseReason(CloseReason.Codes.NORMAL, reason))
      }
    }
  }

  fun disconnectDevice(deviceId: String, reason: String = "Device removed") {
    val targets = sessions.values.filter { it.deviceId == deviceId }
    targets.forEach { disconnectSession(it.sessionId, reason) }
  }

  private fun publishSessions() {
    val snapshot = sessions.values.map { it.toSummary() }.sortedByDescending { it.connectedAtMs }
    _connectedSessions.value = snapshot
    scope.launch {
      broadcast(ControlMessage.SessionsUpdate(snapshot))
    }
  }

  private suspend fun authenticateCall(call: ApplicationCall): PairedDeviceRecord? {
    val token = call.request.header(ProtocolConstants.HEADER_AUTH_TOKEN)
      ?: call.request.queryParameters["token"]
    if (token.isNullOrBlank()) {
      call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Authentication required"))
      return null
    }
    val paired = authStore.findByToken(token)
    if (paired == null || paired.blocked) {
      call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Invalid or revoked token"))
      return null
    }
    return paired
  }

  private fun isRateLimited(ip: String): Boolean {
    val now = System.currentTimeMillis()
    val list = pairingAttempts.getOrPut(ip) { mutableListOf() }
    synchronized(list) {
      list.removeAll { now - it > 60_000L }
      return list.size >= ProtocolConstants.MAX_PAIRING_ATTEMPTS_PER_MINUTE
    }
  }

  private fun recordPairingAttempt(ip: String) {
    val now = System.currentTimeMillis()
    val list = pairingAttempts.getOrPut(ip) { mutableListOf() }
    synchronized(list) {
      list.removeAll { now - it > 60_000L }
      list.add(now)
    }
  }

  /**
   * Streams files with full HTTP Range (`bytes=start-end`) support for smooth Media3 seeking.
   */
  private suspend fun respondFileWithRanges(call: ApplicationCall, file: File) {
    val totalLength = file.length()
    val mime = ContentType.parse(MimeTypes.fromFileName(file.name))
    call.response.header(HttpHeaders.AcceptRanges, "bytes")
    call.response.header(
      HttpHeaders.ContentDisposition,
      "inline; filename=\"${FileSanitizer.sanitizeFileName(file.name)}\""
    )
    val rangeHeader = call.request.header(HttpHeaders.Range)
    if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
      val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
      val startStr = spec.substringBefore('-')
      val endStr = spec.substringAfter('-', "")
      val start = startStr.toLongOrNull() ?: 0L
      val end = (if (endStr.isBlank()) totalLength - 1 else endStr.toLongOrNull() ?: (totalLength - 1))
        .coerceAtMost(totalLength - 1)
      if (start !in 0 until totalLength || end < start) {
        call.response.header(HttpHeaders.ContentRange, "bytes */$totalLength")
        call.respondText("Range not satisfiable", status = HttpStatusCode.RequestedRangeNotSatisfiable)
        return
      }
      val sliceLength = end - start + 1
      call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$totalLength")
      call.respond(
        object : OutgoingContent.WriteChannelContent() {
          override val contentType: ContentType = mime
          override val status: HttpStatusCode = HttpStatusCode.PartialContent
          override val contentLength: Long = sliceLength
          override suspend fun writeTo(channel: ByteWriteChannel) {
            withContext(Dispatchers.IO) {
              RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(64 * 1024)
                var remaining = sliceLength
                while (remaining > 0) {
                  val toRead = minOf(buf.size.toLong(), remaining).toInt()
                  val read = raf.read(buf, 0, toRead)
                  if (read <= 0) break
                  channel.writeFully(buf, 0, read)
                  remaining -= read
                }
              }
            }
          }
        }
      )
    } else {
      call.respond(
        object : OutgoingContent.WriteChannelContent() {
          override val contentType: ContentType = mime
          override val status: HttpStatusCode = HttpStatusCode.OK
          override val contentLength: Long = totalLength
          override suspend fun writeTo(channel: ByteWriteChannel) {
            withContext(Dispatchers.IO) {
              file.inputStream().buffered(64 * 1024).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                  val read = input.read(buf)
                  if (read <= 0) break
                  channel.writeFully(buf, 0, read)
                }
              }
            }
          }
        }
      )
    }
  }
}
