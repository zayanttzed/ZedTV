package com.zedtv.common

import java.io.File
import java.util.Locale

object FileSanitizer {
  private val unsafeChars = Regex("""[^a-zA-Z0-9._\-() ]""")
  private val whitespace = Regex("""\s+""")

  /**
   * Produces a safe leaf filename stripped of path separators, traversal sequences,
   * control characters, and leading dots.
   */
  fun sanitizeFileName(rawName: String, fallback: String = "file"): String {
    val leaf = rawName
      .replace('\\', '/')
      .substringAfterLast('/')
      .replace('\u0000', '_')
      .trim()
      .replace(unsafeChars, "_")
      .replace(whitespace, " ")
      .trim('.', ' ')
      .replace("..", "_")

    val safe = if (leaf.isBlank()) fallback else leaf
    return if (safe.length > 180) {
      val ext = safe.substringAfterLast('.', missingDelimiterValue = "")
      if (ext.isNotEmpty() && ext.length <= 12) {
        safe.take(180 - ext.length - 1) + "." + ext
      } else {
        safe.take(180)
      }
    } else {
      safe
    }
  }

  /**
   * Validates that resolving [relativeOrName] inside [baseDir] never escapes [baseDir].
   * Returns null if traversal or invalid path is detected.
   */
  fun resolveConfined(baseDir: File, relativeOrName: String): File? {
    val cleanLeaf = sanitizeFileName(relativeOrName, fallback = "")
    if (cleanLeaf.isBlank()) return null
    val baseCanonical = baseDir.canonicalFile
    val candidate = File(baseCanonical, cleanLeaf).canonicalFile
    val basePathWithSep = baseCanonical.path.let {
      if (it.endsWith(File.separator)) it else it + File.separator
    }
    return if (candidate.path.startsWith(basePathWithSep)) candidate else null
  }

  /**
   * Validates an exact child file ID/name inside [baseDir], disallowing subdirectories or traversal.
   */
  fun resolveConfinedRelative(baseDir: File, relativePath: String): File? {
    val normalized = relativePath.replace('\\', '/').trimStart('/')
    if (normalized.isBlank() || normalized.contains('\u0000')) return null
    val segments = normalized.split('/')
    if (segments.any { it.isBlank() || it == "." || it == ".." }) return null
    val baseCanonical = baseDir.canonicalFile
    val candidate = File(baseCanonical, segments.joinToString(File.separator)).canonicalFile
    val basePathWithSep = baseCanonical.path.let {
      if (it.endsWith(File.separator)) it else it + File.separator
    }
    return if (candidate.path.startsWith(basePathWithSep)) candidate else null
  }

  fun uniqueTarget(baseDir: File, rawName: String): File {
    val safeName = sanitizeFileName(rawName)
    val baseCanonical = baseDir.canonicalFile
    baseCanonical.mkdirs()
    var candidate = File(baseCanonical, safeName)
    if (!candidate.exists()) return candidate
    val dot = safeName.lastIndexOf('.')
    val stem = if (dot > 0) safeName.substring(0, dot) else safeName
    val ext = if (dot > 0) safeName.substring(dot) else ""
    var counter = 1
    while (candidate.exists() && counter < 10_000) {
      candidate = File(baseCanonical, "${stem}_${counter}${ext}")
      counter++
    }
    return candidate
  }

  fun extensionOf(name: String): String =
    name.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
}
