package com.zedtv.common

object NetworkValidators {
  private val ipv4Regex = Regex(
    """^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$"""
  )
  private val hostnameRegex = Regex(
    """^[a-zA-Z0-9]([a-zA-Z0-9\-]{0,61}[a-zA-Z0-9])?(\.[a-zA-Z0-9]([a-zA-Z0-9\-]{0,61}[a-zA-Z0-9])?)*$"""
  )
  private val pinRegex = Regex("""^\d{6}$""")

  fun isValidHost(host: String): Boolean {
    val trimmed = host.trim().removePrefix("[").removeSuffix("]")
    if (trimmed.isBlank() || trimmed.length > 253) return false
    if (ipv4Regex.matches(trimmed)) return true
    if (trimmed.contains(':') && trimmed.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
      return true
    }
    // Reject invalid numeric dotted quads like 999.999.999.999
    if (trimmed.all { it.isDigit() || it == '.' }) return false
    return hostnameRegex.matches(trimmed)
  }

  fun isValidPort(port: Int): Boolean = port in 1..65535

  fun isValidPort(portText: String): Boolean = portText.toIntOrNull()?.let(::isValidPort) == true

  fun isValidPin(pin: String): Boolean = pinRegex.matches(pin.trim())

  /**
   * Checks whether an IPv4 address belongs to a private LAN or loopback range.
   */
  fun isPrivateLanIpv4(ip: String): Boolean {
    if (!ipv4Regex.matches(ip)) return false
    val parts = ip.split('.').map { it.toInt() }
    val a = parts[0]
    val b = parts[1]
    return a == 10 ||
      a == 127 ||
      (a == 172 && b in 16..31) ||
      (a == 192 && b == 168) ||
      (a == 169 && b == 254)
  }

  fun parseHostPort(input: String, defaultPort: Int): Pair<String, Int>? {
    val clean = input.trim()
      .removePrefix("http://")
      .removePrefix("https://")
      .removePrefix("ws://")
      .removePrefix("wss://")
      .substringBefore('/')
    if (clean.isBlank()) return null

    val host: String
    val port: Int
    if (clean.startsWith('[')) {
      val closeBracket = clean.indexOf(']')
      if (closeBracket <= 1) return null
      host = clean.substring(1, closeBracket)
      val rest = clean.substring(closeBracket + 1)
      port = if (rest.startsWith(':')) rest.substring(1).toIntOrNull() ?: return null else defaultPort
    } else {
      val colon = clean.lastIndexOf(':')
      if (colon > 0 && clean.indexOf(':') == colon) {
        host = clean.substring(0, colon)
        port = clean.substring(colon + 1).toIntOrNull() ?: return null
      } else {
        host = clean
        port = defaultPort
      }
    }
    return if (isValidHost(host) && isValidPort(port)) host to port else null
  }
}
