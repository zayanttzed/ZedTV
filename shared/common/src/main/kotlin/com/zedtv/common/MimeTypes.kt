package com.zedtv.common

import java.util.Locale

enum class MediaCategory(val label: String, val folderName: String) {
  IMAGE("Photos", "photos"),
  VIDEO("Videos", "videos"),
  AUDIO("Music", "music"),
  SUBTITLE("Subtitles", "subtitles"),
  DOCUMENT("Documents", "documents"),
  ARCHIVE("Archives", "archives"),
  OTHER("Files", "files")
}

object MimeTypes {
  private val extensionToMime = mapOf(
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "png" to "image/png",
    "webp" to "image/webp",
    "gif" to "image/gif",
    "bmp" to "image/bmp",
    "heic" to "image/heic",
    "heif" to "image/heif",
    "mp4" to "video/mp4",
    "m4v" to "video/mp4",
    "mkv" to "video/x-matroska",
    "webm" to "video/webm",
    "mov" to "video/quicktime",
    "avi" to "video/x-msvideo",
    "mp3" to "audio/mpeg",
    "aac" to "audio/aac",
    "m4a" to "audio/mp4",
    "flac" to "audio/flac",
    "wav" to "audio/wav",
    "ogg" to "audio/ogg",
    "opus" to "audio/opus",
    "srt" to "application/x-subrip",
    "vtt" to "text/vtt",
    "ass" to "text/x-ssa",
    "ssa" to "text/x-ssa",
    "pdf" to "application/pdf",
    "txt" to "text/plain",
    "md" to "text/markdown",
    "json" to "application/json",
    "csv" to "text/csv",
    "xml" to "application/xml",
    "zip" to "application/zip",
    "tar" to "application/x-tar",
    "gz" to "application/gzip",
    "7z" to "application/x-7z-compressed",
    "apk" to "application/vnd.android.package-archive"
  )

  fun fromFileName(name: String): String {
    val ext = FileSanitizer.extensionOf(name)
    return extensionToMime[ext] ?: "application/octet-stream"
  }

  fun categorize(mimeType: String?, fileName: String = ""): MediaCategory {
    val effectiveMime = (mimeType?.takeIf { it.isNotBlank() } ?: fromFileName(fileName))
      .lowercase(Locale.ROOT)
    val ext = FileSanitizer.extensionOf(fileName)
    return when {
      effectiveMime.startsWith("image/") -> MediaCategory.IMAGE
      effectiveMime.startsWith("video/") -> MediaCategory.VIDEO
      effectiveMime.startsWith("audio/") -> MediaCategory.AUDIO
      ext in setOf("srt", "vtt", "ass", "ssa") || effectiveMime == "text/vtt" || effectiveMime == "application/x-subrip" ->
        MediaCategory.SUBTITLE
      effectiveMime == "application/pdf" || effectiveMime.startsWith("text/") || ext in setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "json", "xml") ->
        MediaCategory.DOCUMENT
      ext in setOf("zip", "tar", "gz", "7z", "rar") || effectiveMime.contains("zip") || effectiveMime.contains("compressed") ->
        MediaCategory.ARCHIVE
      else -> MediaCategory.OTHER
    }
  }

  fun isSubtitle(fileName: String): Boolean =
    FileSanitizer.extensionOf(fileName) in setOf("srt", "vtt", "ass", "ssa")
}
