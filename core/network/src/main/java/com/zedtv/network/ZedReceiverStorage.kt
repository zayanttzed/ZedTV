package com.zedtv.network

import android.content.Context
import android.os.StatFs
import com.zedtv.common.FileSanitizer
import com.zedtv.common.MediaCategory
import com.zedtv.common.MimeTypes
import com.zedtv.protocol.RemoteFileEntry
import com.zedtv.protocol.StorageSummary
import java.io.File
import java.security.MessageDigest

class ZedReceiverStorage(context: Context) {
  val rootDir: File = File(context.filesDir, "zedtv_shared").apply { mkdirs() }

  init {
    MediaCategory.entries.forEach { File(rootDir, it.folderName).mkdirs() }
  }

  fun categoryDir(category: MediaCategory): File =
    File(rootDir, category.folderName).apply { mkdirs() }

  fun allocateTarget(rawFileName: String, mimeType: String?): Pair<File, MediaCategory> {
    val category = MimeTypes.categorize(mimeType, rawFileName)
    val dir = categoryDir(category)
    return FileSanitizer.uniqueTarget(dir, rawFileName) to category
  }

  fun resolveSafe(relativePath: String): File? =
    FileSanitizer.resolveConfinedRelative(rootDir, relativePath)

  fun listFiles(categoryFilter: MediaCategory? = null): List<RemoteFileEntry> {
    val dirs = if (categoryFilter != null) listOf(categoryDir(categoryFilter)) else {
      MediaCategory.entries.map { categoryDir(it) }
    }
    val entries = mutableListOf<RemoteFileEntry>()
    for (dir in dirs) {
      val files = dir.listFiles() ?: continue
      for (file in files) {
        if (!file.isFile || file.name.endsWith(".part")) continue
        val rel = "${dir.name}/${file.name}"
        val mime = MimeTypes.fromFileName(file.name)
        val cat = MimeTypes.categorize(mime, file.name)
        entries.add(
          RemoteFileEntry(
            id = rel,
            name = file.name,
            relativePath = rel,
            category = cat.name,
            mimeType = mime,
            sizeBytes = file.length(),
            modifiedAtMs = file.lastModified(),
            downloadUrl = ""
          )
        )
      }
    }
    return entries.sortedByDescending { it.modifiedAtMs }
  }

  fun storageSummary(): StorageSummary {
    val stat = runCatching { StatFs(rootDir.absolutePath) }.getOrNull()
    val total = stat?.totalBytes ?: 0L
    val available = stat?.availableBytes ?: 0L
    val all = listFiles()
    return StorageSummary(
      totalBytes = total,
      availableBytes = available,
      usedByZedTvBytes = all.sumOf { it.sizeBytes },
      fileCount = all.size
    )
  }

  fun deleteFile(relativePath: String): Boolean {
    val target = resolveSafe(relativePath) ?: return false
    return target.isFile && target.delete()
  }

  fun sha256Of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered(64 * 1024).use { input ->
      val buf = ByteArray(64 * 1024)
      while (true) {
        val read = input.read(buf)
        if (read <= 0) break
        digest.update(buf, 0, read)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }
}
