package com.zedtv.protocol

import kotlinx.serialization.json.Json

object ProtocolConstants {
  const val PROTOCOL_VERSION = 1
  const val DEFAULT_PORT = 8765
  const val NSD_SERVICE_TYPE = "_zedtv._tcp."
  const val NSD_SERVICE_NAME_PREFIX = "ZedTV-"
  const val QR_SCHEME = "zedtv"
  const val QR_HOST = "pair"

  const val HEADER_AUTH_TOKEN = "X-ZedTV-Token"
  const val HEADER_DEVICE_ID = "X-ZedTV-Device-Id"
  const val HEADER_FILE_NAME = "X-ZedTV-File-Name"
  const val HEADER_MIME_TYPE = "X-ZedTV-Mime-Type"
  const val HEADER_FILE_SHA256 = "X-ZedTV-Sha256"
  const val HEADER_CATEGORY = "X-ZedTV-Category"

  const val PATH_HEALTH = "/api/v1/health"
  const val PATH_INFO = "/api/v1/info"
  const val PATH_PAIR = "/api/v1/pair"
  const val PATH_AUTH_CHALLENGE = "/api/v1/auth/challenge"
  const val PATH_AUTH_VERIFY = "/api/v1/auth/verify"
  const val PATH_FILES = "/api/v1/files"
  const val PATH_FILES_UPLOAD = "/api/v1/files/upload"
  const val PATH_FILES_DOWNLOAD = "/api/v1/files/download"
  const val PATH_FILES_DELETE = "/api/v1/files/delete"
  const val PATH_STORAGE = "/api/v1/storage"
  const val PATH_WS_CONTROL = "/ws/v1/control"

  const val HEARTBEAT_INTERVAL_MS = 10_000L
  const val HEARTBEAT_TIMEOUT_MS = 30_000L
  const val MAX_FILE_UPLOAD_BYTES = 4L * 1024L * 1024L * 1024L // 4 GiB
  const val MAX_PAIRING_ATTEMPTS_PER_MINUTE = 6
  const val PAIRING_CODE_TTL_MS = 180_000L
  const val CHALLENGE_TTL_MS = 30_000L
  const val MAX_TEXT_INPUT_LENGTH = 2_000
}

val ZedProtocolJson: Json = Json {
  ignoreUnknownKeys = true
  encodeDefaults = true
  isLenient = false
  classDiscriminator = "type"
}
