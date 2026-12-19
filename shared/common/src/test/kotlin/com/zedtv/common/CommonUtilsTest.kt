package com.zedtv.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CommonUtilsTest {
  @Test
  fun sanitizerBlocksPathTraversal() {
    val sanitized = FileSanitizer.sanitizeFileName("../../etc/passwd")
    assertEquals("passwd", sanitized)
    assertFalse(sanitized.contains(".."))
    assertFalse(sanitized.contains("/"))
    assertFalse(sanitized.contains("\\"))
  }

  @Test
  fun resolveConfinedRelativeRejectsEscape() {
    val tempDir = Files.createTempDirectory("zedtv_test").toFile()
    try {
      assertNull(FileSanitizer.resolveConfinedRelative(tempDir, "../outside.txt"))
      assertNull(FileSanitizer.resolveConfinedRelative(tempDir, "photos/../../secret.txt"))
      assertNull(FileSanitizer.resolveConfinedRelative(tempDir, ""))
      val safe = FileSanitizer.resolveConfinedRelative(tempDir, "photos/holiday.jpg")
      assertNotNull(safe)
      assertTrue(safe!!.canonicalPath.startsWith(tempDir.canonicalPath + File.separator))
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun mimeCategorizationMatchesTypes() {
    assertEquals(MediaCategory.IMAGE, MimeTypes.categorize(null, "photo.JPG"))
    assertEquals(MediaCategory.VIDEO, MimeTypes.categorize("video/mp4", "clip.mp4"))
    assertEquals(MediaCategory.AUDIO, MimeTypes.categorize(null, "song.flac"))
    assertEquals(MediaCategory.SUBTITLE, MimeTypes.categorize(null, "movie.srt"))
    assertEquals(MediaCategory.DOCUMENT, MimeTypes.categorize("application/pdf", "notes.pdf"))
    assertEquals(MediaCategory.ARCHIVE, MimeTypes.categorize(null, "backup.zip"))
    assertTrue(MimeTypes.isSubtitle("subs.vtt"))
  }

  @Test
  fun formattersProduceReadableStrings() {
    assertEquals("512 B", Formatters.bytes(512))
    assertEquals("1.0 KB", Formatters.bytes(1024))
    assertEquals("1.5 MB", Formatters.bytes((1.5 * 1024 * 1024).toLong()))
    assertEquals("02:05", Formatters.durationMs(125_000))
    assertEquals("1:01:01", Formatters.durationMs(3_661_000))
    assertEquals("24 ms", Formatters.latencyMs(24))
    assertEquals("—", Formatters.latencyMs(null))
    assertEquals("2.5 Mbps", Formatters.bitrateKbps(2500))
    assertEquals(50, Formatters.percent(50, 100))
  }

  @Test
  fun networkValidatorsWorkCorrectly() {
    assertTrue(NetworkValidators.isValidHost("192.168.1.42"))
    assertTrue(NetworkValidators.isValidHost("living-room.local"))
    assertFalse(NetworkValidators.isValidHost(""))
    assertFalse(NetworkValidators.isValidHost("999.999.999.999"))
    assertTrue(NetworkValidators.isValidPort(8765))
    assertFalse(NetworkValidators.isValidPort(0))
    assertFalse(NetworkValidators.isValidPort(70000))
    assertTrue(NetworkValidators.isValidPin("482910"))
    assertFalse(NetworkValidators.isValidPin("12ab"))
    assertTrue(NetworkValidators.isPrivateLanIpv4("192.168.0.10"))
    assertTrue(NetworkValidators.isPrivateLanIpv4("10.0.0.5"))
    assertFalse(NetworkValidators.isPrivateLanIpv4("8.8.8.8"))
    assertEquals("192.168.1.5" to 9000, NetworkValidators.parseHostPort("http://192.168.1.5:9000/ws", 8765))
  }
}
