package com.zedtv.protocol

import com.zedtv.common.NetworkValidators
import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

@Serializable
enum class DeviceRole {
  PHONE,
  TV
}

@Serializable
data class DeviceCapabilities(
  val remoteControl: Boolean = true,
  val keyboardInput: Boolean = true,
  val photoGallery: Boolean = true,
  val videoPlayer: Boolean = true,
  val musicPlayer: Boolean = true,
  val fileTransfer: Boolean = true,
  val screenSharing: Boolean = true,
  val systemKeyInjection: Boolean = false,
  val cecPowerControl: Boolean = false,
  val androidTvRemoteBridge: Boolean = false
)

@Serializable
data class DeviceInfo(
  val deviceId: String,
  val name: String,
  val role: DeviceRole,
  val model: String = "",
  val osVersion: String = "",
  val appVersion: String = "1.0.0",
  val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
  val host: String = "",
  val port: Int = ProtocolConstants.DEFAULT_PORT,
  val fingerprint: String = "",
  val capabilities: DeviceCapabilities = DeviceCapabilities()
)

@Serializable
data class QrPairingPayload(
  val host: String,
  val port: Int = ProtocolConstants.DEFAULT_PORT,
  val pin: String,
  val tvId: String,
  val tvName: String,
  val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION
) {
  fun toPairingUri(): String {
    val encodedName = URLEncoder.encode(tvName, Charsets.UTF_8.name())
    val encodedId = URLEncoder.encode(tvId, Charsets.UTF_8.name())
    val encodedPin = URLEncoder.encode(pin, Charsets.UTF_8.name())
    val encodedHost = URLEncoder.encode(host, Charsets.UTF_8.name())
    return "${ProtocolConstants.QR_SCHEME}://${ProtocolConstants.QR_HOST}" +
      "?h=$encodedHost&p=$port&pin=$encodedPin&id=$encodedId&n=$encodedName&v=$protocolVersion"
  }

  companion object {
    fun parse(raw: String): QrPairingPayload? {
      val trimmed = raw.trim()
      if (trimmed.isBlank()) return null

      // Try JSON payload first
      if (trimmed.startsWith("{")) {
        return runCatching {
          val parsed = ZedProtocolJson.decodeFromString(serializer(), trimmed)
          if (NetworkValidators.isValidHost(parsed.host) &&
            NetworkValidators.isValidPort(parsed.port) &&
            NetworkValidators.isValidPin(parsed.pin) &&
            parsed.tvId.isNotBlank()
          ) parsed else null
        }.getOrNull()
      }

      // Parse zedtv://pair?... URI
      return runCatching {
        val uri = URI(trimmed)
        if (uri.scheme != ProtocolConstants.QR_SCHEME || uri.host != ProtocolConstants.QR_HOST) {
          return null
        }
        val params = (uri.rawQuery ?: return null).split('&').mapNotNull { pair ->
          val idx = pair.indexOf('=')
          if (idx <= 0) null else {
            val k = URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8.name())
            val v = URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8.name())
            k to v
          }
        }.toMap()
        val host = params["h"] ?: return null
        val port = params["p"]?.toIntOrNull() ?: ProtocolConstants.DEFAULT_PORT
        val pin = params["pin"] ?: return null
        val tvId = params["id"] ?: return null
        val tvName = params["n"] ?: "ZedTV Receiver"
        val version = params["v"]?.toIntOrNull() ?: ProtocolConstants.PROTOCOL_VERSION
        if (!NetworkValidators.isValidHost(host) ||
          !NetworkValidators.isValidPort(port) ||
          !NetworkValidators.isValidPin(pin) ||
          tvId.isBlank()
        ) return null
        QrPairingPayload(
          host = host,
          port = port,
          pin = pin,
          tvId = tvId,
          tvName = tvName,
          protocolVersion = version
        )
      }.getOrNull()
    }
  }
}

@Serializable
data class PairingRequest(
  val deviceId: String,
  val deviceName: String,
  val model: String = "",
  val pin: String,
  val clientPublicFingerprint: String = "",
  val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION
)

@Serializable
data class PairingResponse(
  val accepted: Boolean,
  val authToken: String? = null,
  val tvId: String = "",
  val tvName: String = "",
  val fingerprint: String = "",
  val errorMessage: String? = null,
  val capabilities: DeviceCapabilities = DeviceCapabilities()
)

@Serializable
data class AuthChallengeRequest(
  val deviceId: String,
  val deviceName: String = ""
)

@Serializable
data class AuthChallengeResponse(
  val nonce: String,
  val expiresAtEpochMs: Long,
  val tvId: String
)

@Serializable
data class AuthVerifyRequest(
  val deviceId: String,
  val nonce: String,
  val proofHmac: String
)

@Serializable
data class AuthVerifyResponse(
  val authenticated: Boolean,
  val sessionId: String? = null,
  val errorMessage: String? = null
)

@Serializable
data class HealthResponse(
  val status: String = "ok",
  val tvId: String,
  val tvName: String,
  val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
  val connectedClients: Int = 0,
  val pairingActive: Boolean = false,
  val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class RemoteFileEntry(
  val id: String,
  val name: String,
  val relativePath: String,
  val category: String,
  val mimeType: String,
  val sizeBytes: Long,
  val modifiedAtMs: Long,
  val downloadUrl: String = ""
)

@Serializable
data class StorageSummary(
  val totalBytes: Long,
  val availableBytes: Long,
  val usedByZedTvBytes: Long,
  val fileCount: Int
)

@Serializable
data class FileListResponse(
  val files: List<RemoteFileEntry>,
  val storage: StorageSummary
)

@Serializable
data class FileDeleteRequest(
  val relativePath: String
)

@Serializable
data class FileUploadResponse(
  val success: Boolean,
  val file: RemoteFileEntry? = null,
  val errorMessage: String? = null
)
