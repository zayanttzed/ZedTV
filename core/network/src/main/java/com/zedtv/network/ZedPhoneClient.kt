package com.zedtv.network

import com.zedtv.common.AppResult
import com.zedtv.protocol.AuthChallengeRequest
import com.zedtv.protocol.AuthChallengeResponse
import com.zedtv.protocol.AuthVerifyRequest
import com.zedtv.protocol.AuthVerifyResponse
import com.zedtv.protocol.ConnectedSessionSummary
import com.zedtv.protocol.ControlMessage
import com.zedtv.protocol.CryptoAuth
import com.zedtv.protocol.DeviceInfo
import com.zedtv.protocol.FileDeleteRequest
import com.zedtv.protocol.FileListResponse
import com.zedtv.protocol.FileUploadResponse
import com.zedtv.protocol.HealthResponse
import com.zedtv.protocol.PairingRequest
import com.zedtv.protocol.PairingResponse
import com.zedtv.protocol.PlaybackSnapshot
import com.zedtv.protocol.ProtocolConstants
import com.zedtv.protocol.RtcStatsPayload
import com.zedtv.protocol.ZedProtocolJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import io.ktor.utils.io.writeFully
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicLong

sealed interface ConnectionState {
  data object Disconnected : ConnectionState
  data class Connecting(val host: String, val port: Int, val attempt: Int = 1) : ConnectionState
  data class Connected(
    val tvId: String,
    val tvName: String,
    val host: String,
    val port: Int,
    val sessionId: String,
    val connectedSinceMs: Long = System.currentTimeMillis()
  ) : ConnectionState
  data class Reconnecting(val host: String, val port: Int, val attempt: Int, val reason: String) : ConnectionState
  data class Error(val message: String) : ConnectionState
}

data class ProbeResult(
  val health: HealthResponse,
  val info: DeviceInfo?,
  val rttMs: Long
)

data class TvEndpoint(
  val tvId: String,
  val tvName: String,
  val host: String,
  val port: Int,
  val authToken: String,
  val autoReconnect: Boolean = true
)

class ZedPhoneClient(
  private val clientDeviceIdProvider: () -> String
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val pingSeq = AtomicLong(1L)

  private val httpClient = HttpClient(OkHttp) {
    install(ContentNegotiation) {
      json(ZedProtocolJson)
    }
    install(WebSockets) {
      pingIntervalMillis = 15_000L
    }
    install(HttpTimeout) {
      connectTimeoutMillis = 8_000L
      requestTimeoutMillis = 120_000L
      socketTimeoutMillis = 120_000L
    }
  }

  private var connectionJob: Job? = null
  private var activeSocket: DefaultClientWebSocketSession? = null
  private var activeEndpoint: TvEndpoint? = null

  private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
  val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

  private val _latencyMs = MutableStateFlow<Long?>(null)
  val latencyMs: StateFlow<Long?> = _latencyMs.asStateFlow()

  private val _playbackSnapshot = MutableStateFlow(PlaybackSnapshot())
  val playbackSnapshot: StateFlow<PlaybackSnapshot> = _playbackSnapshot.asStateFlow()

  private val _sessions = MutableStateFlow<List<ConnectedSessionSummary>>(emptyList())
  val sessions: StateFlow<List<ConnectedSessionSummary>> = _sessions.asStateFlow()

  private val _rtcStats = MutableStateFlow(RtcStatsPayload())
  val rtcStats: StateFlow<RtcStatsPayload> = _rtcStats.asStateFlow()

  private val _incomingMessages = MutableSharedFlow<ControlMessage>(extraBufferCapacity = 128)
  val incomingMessages: SharedFlow<ControlMessage> = _incomingMessages.asSharedFlow()

  suspend fun probeTv(host: String, port: Int): AppResult<ProbeResult> = withContext(Dispatchers.IO) {
    runCatching {
      val started = System.currentTimeMillis()
      val health: HealthResponse = httpClient.get("http://$host:$port${ProtocolConstants.PATH_HEALTH}").body()
      val rtt = (System.currentTimeMillis() - started).coerceAtLeast(1L)
      val info: DeviceInfo? = runCatching {
        httpClient.get("http://$host:$port${ProtocolConstants.PATH_INFO}").body<DeviceInfo>()
      }.getOrNull()
      AppResult.Success(ProbeResult(health = health, info = info, rttMs = rtt))
    }.getOrElse { err ->
      AppResult.Failure(err.message ?: "Unable to reach $host:$port", code = "PROBE_FAILED", cause = err)
    }
  }

  suspend fun pairWithTv(
    host: String,
    port: Int,
    pin: String,
    deviceId: String,
    deviceName: String,
    model: String
  ): AppResult<PairingResponse> = withContext(Dispatchers.IO) {
    runCatching {
      val response = httpClient.post("http://$host:$port${ProtocolConstants.PATH_PAIR}") {
        contentType(ContentType.Application.Json)
        setBody(
          PairingRequest(
            deviceId = deviceId,
            deviceName = deviceName,
            model = model,
            pin = pin.trim(),
            clientPublicFingerprint = CryptoAuth.fingerprint(deviceId, deviceName)
          )
        )
      }
      val body = response.body<PairingResponse>()
      if (response.status.isSuccess() && body.accepted && !body.authToken.isNullOrBlank()) {
        AppResult.Success(body)
      } else {
        AppResult.Failure(body.errorMessage ?: "Pairing rejected (${response.status.value})", code = "PAIR_REJECTED")
      }
    }.getOrElse { err ->
      AppResult.Failure(err.message ?: "Pairing request failed", code = "PAIR_ERROR", cause = err)
    }
  }

  fun connect(endpoint: TvEndpoint) {
    disconnect()
    activeEndpoint = endpoint
    connectionJob = scope.launch {
      var attempt = 0
      while (isActive && activeEndpoint?.tvId == endpoint.tvId) {
        attempt++
        _connectionState.value = if (attempt == 1) {
          ConnectionState.Connecting(endpoint.host, endpoint.port, attempt)
        } else {
          ConnectionState.Reconnecting(endpoint.host, endpoint.port, attempt, "Reconnecting...")
        }

        val authResult = performChallengeAuth(endpoint)
        if (authResult is AppResult.Failure) {
          if (authResult.code == "UNAUTHORIZED") {
            _connectionState.value = ConnectionState.Error(authResult.message)
            break
          }
          if (!endpoint.autoReconnect) {
            _connectionState.value = ConnectionState.Error(authResult.message)
            break
          }
          val backoffMs = (1000L * (1L shl (attempt - 1).coerceAtMost(4))).coerceAtMost(15_000L)
          _connectionState.value = ConnectionState.Reconnecting(
            endpoint.host, endpoint.port, attempt, authResult.message
          )
          delay(backoffMs)
          continue
        }

        var disconnectReason = "Connection closed"
        try {
          httpClient.webSocket(
            host = endpoint.host,
            port = endpoint.port,
            path = "${ProtocolConstants.PATH_WS_CONTROL}?token=${URLEncoder.encode(endpoint.authToken, "UTF-8")}",
            request = {
              header(ProtocolConstants.HEADER_AUTH_TOKEN, endpoint.authToken)
              header(ProtocolConstants.HEADER_DEVICE_ID, clientDeviceIdProvider())
            }
          ) {
            activeSocket = this
            attempt = 0
            val heartbeatJob = launch {
              while (isActive) {
                val id = pingSeq.getAndIncrement()
                runCatching {
                  sendMessageInternal(this@webSocket, ControlMessage.Ping(id = id))
                }
                delay(ProtocolConstants.HEARTBEAT_INTERVAL_MS)
              }
            }

            try {
              for (frame in incoming) {
                if (frame is Frame.Text) {
                  val raw = frame.readText()
                  val msg = runCatching {
                    ZedProtocolJson.decodeFromString(ControlMessage.serializer(), raw)
                  }.getOrNull() ?: continue

                  when (msg) {
                    is ControlMessage.Hello -> {
                      _connectionState.value = ConnectionState.Connected(
                        tvId = msg.device.deviceId,
                        tvName = msg.device.name,
                        host = endpoint.host,
                        port = endpoint.port,
                        sessionId = msg.sessionId
                      )
                    }
                    is ControlMessage.Pong -> {
                      val rtt = (System.currentTimeMillis() - msg.sentAtMs).coerceAtLeast(1L)
                      _latencyMs.value = rtt
                    }
                    is ControlMessage.PlaybackState -> {
                      _playbackSnapshot.value = msg.snapshot
                    }
                    is ControlMessage.SessionsUpdate -> {
                      _sessions.value = msg.sessions
                    }
                    is ControlMessage.RtcStats -> {
                      _rtcStats.value = msg.stats
                    }
                    else -> _incomingMessages.tryEmit(msg)
                  }
                }
              }
            } finally {
              heartbeatJob.cancel()
              activeSocket = null
            }
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (e: Exception) {
          disconnectReason = e.message ?: "Network error"
        }

        if (!isActive || !endpoint.autoReconnect) {
          _connectionState.value = ConnectionState.Disconnected
          break
        }
        val backoffMs = (1500L * attempt.coerceAtMost(6)).coerceAtMost(15_000L)
        _connectionState.value = ConnectionState.Reconnecting(endpoint.host, endpoint.port, attempt + 1, disconnectReason)
        delay(backoffMs)
      }
    }
  }

  fun disconnect() {
    val job = connectionJob
    connectionJob = null
    activeEndpoint = null
    val ws = activeSocket
    activeSocket = null
    _latencyMs.value = null
    _connectionState.value = ConnectionState.Disconnected
    job?.cancel()
    if (ws != null) {
      scope.launch { runCatching { ws.close() } }
    }
  }

  suspend fun send(message: ControlMessage): Boolean {
    val ws = activeSocket ?: return false
    return runCatching {
      sendMessageInternal(ws, message)
      true
    }.getOrDefault(false)
  }

  fun sendAsync(message: ControlMessage) {
    scope.launch { send(message) }
  }

  private suspend fun sendMessageInternal(ws: DefaultClientWebSocketSession, message: ControlMessage) {
    val encoded = ZedProtocolJson.encodeToString(ControlMessage.serializer(), message)
    ws.send(Frame.Text(encoded))
  }

  private suspend fun performChallengeAuth(endpoint: TvEndpoint): AppResult<AuthVerifyResponse> {
    return runCatching {
      val devId = clientDeviceIdProvider()
      val challengeRes = httpClient.post("http://${endpoint.host}:${endpoint.port}${ProtocolConstants.PATH_AUTH_CHALLENGE}") {
        contentType(ContentType.Application.Json)
        setBody(AuthChallengeRequest(deviceId = devId))
      }
      if (challengeRes.status == HttpStatusCode.Unauthorized) {
        return AppResult.Failure("Device is no longer trusted by this TV.", code = "UNAUTHORIZED")
      }
      val challenge = challengeRes.body<AuthChallengeResponse>()
      val proof = CryptoAuth.computeAuthProof(endpoint.authToken, challenge.nonce, devId)
      val verifyRes = httpClient.post("http://${endpoint.host}:${endpoint.port}${ProtocolConstants.PATH_AUTH_VERIFY}") {
        contentType(ContentType.Application.Json)
        setBody(AuthVerifyRequest(deviceId = devId, nonce = challenge.nonce, proofHmac = proof))
      }
      val verify = verifyRes.body<AuthVerifyResponse>()
      if (verify.authenticated) {
        AppResult.Success(verify)
      } else {
        AppResult.Failure(verify.errorMessage ?: "Authentication failed", code = "UNAUTHORIZED")
      }
    }.getOrElse { err ->
      AppResult.Failure(err.message ?: "TV unreachable", code = "NETWORK_ERROR", cause = err)
    }
  }

  fun currentEndpoint(): TvEndpoint? = activeEndpoint

  fun buildAuthenticatedFileUrl(relativePath: String, endpoint: TvEndpoint? = activeEndpoint): String? {
    val ep = endpoint ?: return null
    val encPath = URLEncoder.encode(relativePath, Charsets.UTF_8.name())
    val encToken = URLEncoder.encode(ep.authToken, Charsets.UTF_8.name())
    return "http://${ep.host}:${ep.port}${ProtocolConstants.PATH_FILES_DOWNLOAD}?path=$encPath&token=$encToken"
  }

  suspend fun fetchFiles(category: String? = null): AppResult<FileListResponse> = withContext(Dispatchers.IO) {
    val ep = activeEndpoint ?: return@withContext AppResult.Failure("Not connected to a TV", "DISCONNECTED")
    runCatching {
      val response: FileListResponse = httpClient.get("http://${ep.host}:${ep.port}${ProtocolConstants.PATH_FILES}") {
        header(ProtocolConstants.HEADER_AUTH_TOKEN, ep.authToken)
        if (!category.isNullOrBlank()) parameter("category", category)
      }.body()
      AppResult.Success(response)
    }.getOrElse { err ->
      AppResult.Failure(err.message ?: "Failed to load TV files", "FILES_ERROR", err)
    }
  }

  suspend fun uploadStream(
    inputStream: InputStream,
    fileName: String,
    mimeType: String,
    totalBytes: Long,
    onProgress: (Long) -> Unit,
    isCancelled: () -> Boolean
  ): AppResult<FileUploadResponse> = withContext(Dispatchers.IO) {
    val ep = activeEndpoint ?: return@withContext AppResult.Failure("Not connected to a TV", "DISCONNECTED")
    runCatching {
      val encodedName = URLEncoder.encode(fileName, Charsets.UTF_8.name())
      val res = httpClient.post("http://${ep.host}:${ep.port}${ProtocolConstants.PATH_FILES_UPLOAD}") {
        header(ProtocolConstants.HEADER_AUTH_TOKEN, ep.authToken)
        header(ProtocolConstants.HEADER_FILE_NAME, encodedName)
        header(ProtocolConstants.HEADER_MIME_TYPE, mimeType)
        setBody(
          object : OutgoingContent.WriteChannelContent() {
            override val contentType: ContentType = ContentType.Application.OctetStream
            override val contentLength: Long? = if (totalBytes > 0) totalBytes else null
            override suspend fun writeTo(channel: ByteWriteChannel) {
              val buf = ByteArray(64 * 1024)
              var sent = 0L
              var lastEmit = 0L
              inputStream.use { input ->
                while (true) {
                  if (isCancelled()) throw CancellationException("Upload cancelled by user")
                  val read = input.read(buf)
                  if (read <= 0) break
                  channel.writeFully(buf, 0, read)
                  sent += read
                  if (sent - lastEmit >= 32 * 1024 || sent == totalBytes) {
                    onProgress(sent)
                    lastEmit = sent
                  }
                }
              }
              onProgress(sent)
            }
          }
        )
      }
      val parsed = res.body<FileUploadResponse>()
      if (res.status.isSuccess() && parsed.success) {
        AppResult.Success(parsed)
      } else {
        AppResult.Failure(parsed.errorMessage ?: "Upload failed (${res.status.value})", "UPLOAD_FAILED")
      }
    }.getOrElse { err ->
      if (err is CancellationException) {
        AppResult.Failure("Upload cancelled", "CANCELLED")
      } else {
        AppResult.Failure(err.message ?: "Upload failed", "UPLOAD_ERROR", err)
      }
    }
  }

  suspend fun downloadFile(
    relativePath: String,
    outputStream: OutputStream,
    onProgress: (Long) -> Unit,
    isCancelled: () -> Boolean
  ): AppResult<Long> = withContext(Dispatchers.IO) {
    val ep = activeEndpoint ?: return@withContext AppResult.Failure("Not connected to a TV", "DISCONNECTED")
    runCatching {
      val response = httpClient.get("http://${ep.host}:${ep.port}${ProtocolConstants.PATH_FILES_DOWNLOAD}") {
        header(ProtocolConstants.HEADER_AUTH_TOKEN, ep.authToken)
        parameter("path", relativePath)
      }
      if (!response.status.isSuccess()) {
        return@withContext AppResult.Failure("Download failed (${response.status.value})", "DOWNLOAD_FAILED")
      }
      val channel = response.bodyAsChannel()
      var copied = 0L
      channel.toInputStream().use { input ->
        outputStream.use { out ->
          val buf = ByteArray(64 * 1024)
          while (true) {
            if (isCancelled()) throw CancellationException("Download cancelled")
            val read = input.read(buf)
            if (read <= 0) break
            out.write(buf, 0, read)
            copied += read
            onProgress(copied)
          }
        }
      }
      AppResult.Success(copied)
    }.getOrElse { err ->
      if (err is CancellationException) {
        AppResult.Failure("Download cancelled", "CANCELLED")
      } else {
        AppResult.Failure(err.message ?: "Download error", "DOWNLOAD_ERROR", err)
      }
    }
  }

  suspend fun deleteFile(relativePath: String): AppResult<Boolean> = withContext(Dispatchers.IO) {
    val ep = activeEndpoint ?: return@withContext AppResult.Failure("Not connected to a TV", "DISCONNECTED")
    runCatching {
      val res = httpClient.post("http://${ep.host}:${ep.port}${ProtocolConstants.PATH_FILES_DELETE}") {
        header(ProtocolConstants.HEADER_AUTH_TOKEN, ep.authToken)
        contentType(ContentType.Application.Json)
        setBody(FileDeleteRequest(relativePath))
      }
      if (res.status.isSuccess()) AppResult.Success(true)
      else AppResult.Failure("Could not delete file (${res.status.value})", "DELETE_FAILED")
    }.getOrElse { err ->
      AppResult.Failure(err.message ?: "Delete failed", "DELETE_ERROR", err)
    }
  }

  fun close() {
    disconnect()
    httpClient.close()
  }
}
