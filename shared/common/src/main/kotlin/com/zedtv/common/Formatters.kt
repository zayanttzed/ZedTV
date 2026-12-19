package com.zedtv.common

import java.util.Locale

object Formatters {
  fun bytes(bytes: Long): String {
    if (bytes < 0) return "0 B"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
  }

  fun speedBytesPerSec(bps: Long): String = "${bytes(bps.coerceAtLeast(0))}/s"

  fun durationMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
  }

  fun latencyMs(ms: Long?): String = when {
    ms == null || ms < 0 -> "—"
    else -> "${ms} ms"
  }

  fun bitrateKbps(kbps: Int?): String = when {
    kbps == null || kbps <= 0 -> "—"
    kbps >= 1000 -> String.format(Locale.US, "%.1f Mbps", kbps / 1000.0)
    else -> "$kbps kbps"
  }

  fun percent(current: Long, total: Long): Int {
    if (total <= 0) return 0
    return ((current.coerceIn(0, total) * 100L) / total).toInt().coerceIn(0, 100)
  }
}
