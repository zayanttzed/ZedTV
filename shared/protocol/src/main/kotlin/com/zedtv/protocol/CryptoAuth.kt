package com.zedtv.protocol

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object CryptoAuth {
  private val random = SecureRandom()
  private const val HMAC_SHA256 = "HmacSHA256"

  fun generateDeviceId(): String = generateHex(12)

  fun generateToken(): String = generateHex(32)

  fun generateNonce(): String = generateHex(24)

  fun generateSessionId(): String = generateHex(10)

  fun generatePairingPin(): String {
    val value = random.nextInt(900_000) + 100_000
    return value.toString()
  }

  fun generateHex(byteLength: Int): String {
    val bytes = ByteArray(byteLength)
    random.nextBytes(bytes)
    return bytes.toHex()
  }

  fun hmacSha256Hex(secret: String, message: String): String {
    val mac = Mac.getInstance(HMAC_SHA256)
    val keySpec = SecretKeySpec(secret.toByteArray(Charsets.UTF_8), HMAC_SHA256)
    mac.init(keySpec)
    return mac.doFinal(message.toByteArray(Charsets.UTF_8)).toHex()
  }

  fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256")
    return digest.digest(bytes).toHex()
  }

  fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

  /**
   * Constant-time string comparison to avoid timing side channels during token/HMAC checks.
   */
  fun constantTimeEquals(a: String, b: String): Boolean {
    return MessageDigest.isEqual(
      a.toByteArray(Charsets.UTF_8),
      b.toByteArray(Charsets.UTF_8)
    )
  }

  /**
   * Verifies challenge-response proof: HMAC-SHA256(sharedToken, "$nonce:$deviceId").
   */
  fun computeAuthProof(sharedToken: String, nonce: String, deviceId: String): String {
    return hmacSha256Hex(sharedToken, "$nonce:$deviceId")
  }

  fun verifyAuthProof(
    sharedToken: String,
    nonce: String,
    deviceId: String,
    providedProof: String
  ): Boolean {
    if (sharedToken.isBlank() || nonce.isBlank() || providedProof.isBlank()) return false
    val expected = computeAuthProof(sharedToken, nonce, deviceId)
    return constantTimeEquals(expected, providedProof)
  }

  /**
   * Computes a short human-readable security fingerprint so users can verify TV identity.
   */
  fun fingerprint(deviceId: String, tokenOrSecret: String): String {
    val hash = sha256Hex("$deviceId:$tokenOrSecret").uppercase()
    return hash.take(12).chunked(4).joinToString("-")
  }

  private fun ByteArray.toHex(): String = buildString(size * 2) {
    for (b in this@toHex) {
      val v = b.toInt() and 0xFF
      append(HEX_CHARS[v ushr 4])
      append(HEX_CHARS[v and 0x0F])
    }
  }

  private const val HEX_CHARS = "0123456789abcdef"
}
