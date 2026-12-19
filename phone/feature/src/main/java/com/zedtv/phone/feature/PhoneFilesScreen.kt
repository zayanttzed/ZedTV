package com.zedtv.phone.feature

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zedtv.common.Formatters
import com.zedtv.common.MediaCategory
import com.zedtv.database.entities.TransferRecordEntity
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedEmptyState
import com.zedtv.design.components.ZedPrimaryButton
import com.zedtv.design.components.ZedSecondaryButton
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.theme.ZedColors
import com.zedtv.protocol.RemoteFileEntry

@Composable
fun PhoneFilesScreen(
  state: PhoneUiState,
  history: List<TransferRecordEntity>,
  onFilterChange: (MediaCategory?) -> Unit,
  onUploadFiles: (List<android.net.Uri>) -> Unit,
  onPlayRemoteFile: (RemoteFileEntry) -> Unit,
  onDownloadFile: (RemoteFileEntry, java.io.OutputStream) -> Unit,
  onCancelTransfer: (String) -> Unit,
  onDeleteFile: (RemoteFileEntry) -> Unit,
  onRefresh: () -> Unit,
  onClearHistory: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  var pendingDownload by remember { mutableStateOf<RemoteFileEntry?>(null) }

  val uploadPicker = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenMultipleDocuments()
  ) { uris -> if (uris.isNotEmpty()) onUploadFiles(uris) }

  val createDocLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.CreateDocument("*/*")
  ) { uri ->
    val entry = pendingDownload ?: return@rememberLauncherForActivityResult
    pendingDownload = null
    if (uri != null) {
      context.contentResolver.openOutputStream(uri)?.let { out ->
        onDownloadFile(entry, out)
      }
    }
  }

  LazyColumn(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Spacer(Modifier.height(8.dp))
      ZedCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column {
            ZedSectionLabel("TV Storage")
            Text(
              "${state.storage.fileCount} files · ${Formatters.bytes(state.storage.usedByZedTvBytes)} used",
              style = MaterialTheme.typography.titleMedium
            )
            Text(
              "${Formatters.bytes(state.storage.availableBytes)} free on receiver",
              style = MaterialTheme.typography.labelMedium,
              color = ZedColors.TextSecondary
            )
          }
          IconButton(onClick = onRefresh) {
            Icon(Icons.Default.Refresh, contentDescription = "Refresh files")
          }
        }
        Spacer(Modifier.height(10.dp))
        ZedPrimaryButton(
          text = "Upload Files to TV",
          icon = Icons.Default.UploadFile,
          onClick = { uploadPicker.launch(arrayOf("*/*")) },
          modifier = Modifier.fillMaxWidth().testTag("files_upload_button")
        )
      }
    }

    if (state.activeTransfers.isNotEmpty()) {
      item { ZedSectionLabel("Active Transfers (${state.activeTransfers.size})") }
      items(state.activeTransfers, key = { it.id }) { t ->
        ZedCard(modifier = Modifier.fillMaxWidth()) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(t.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                "${t.direction} · ${Formatters.bytes(t.transferredBytes)} / ${Formatters.bytes(t.totalBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = ZedColors.Lime
              )
            }
            IconButton(onClick = { onCancelTransfer(t.id) }) {
              Icon(Icons.Default.Close, contentDescription = "Cancel transfer", tint = ZedColors.Danger)
            }
          }
          Spacer(Modifier.height(6.dp))
          val progress = if (t.totalBytes > 0) (t.transferredBytes.toFloat() / t.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
          LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
            color = ZedColors.Lime,
            trackColor = ZedColors.SurfaceHigh
          )
        }
      }
    }

    item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
          FilterChip(selected = state.fileFilter == null, onClick = { onFilterChange(null) }, label = { Text("All") })
        }
        items(MediaCategory.entries) { cat ->
          FilterChip(selected = state.fileFilter == cat, onClick = { onFilterChange(cat) }, label = { Text(cat.label) })
        }
      }
    }

    if (state.remoteFiles.isEmpty()) {
      item {
        ZedEmptyState(
          icon = Icons.Default.Folder,
          title = "No files on TV",
          subtitle = "Connect to your TV receiver and upload photos, media, or documents."
        )
      }
    } else {
      items(state.remoteFiles, key = { it.relativePath }) { entry ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = ZedColors.Surface,
          border = BorderStroke(1.dp, ZedColors.Border),
          modifier = Modifier.fillMaxWidth().clickable { onPlayRemoteFile(entry) }
        ) {
          Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = when (entry.category) {
              MediaCategory.IMAGE.name -> Icons.Default.Image
              MediaCategory.VIDEO.name -> Icons.Default.VideoFile
              MediaCategory.AUDIO.name -> Icons.Default.AudioFile
              else -> Icons.Default.Description
            }
            Icon(icon, contentDescription = null, tint = ZedColors.Lime, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text("${entry.category} · ${Formatters.bytes(entry.sizeBytes)}", style = MaterialTheme.typography.labelMedium, color = ZedColors.TextSecondary)
            }
            IconButton(onClick = {
              pendingDownload = entry
              createDocLauncher.launch(entry.name)
            }) {
              Icon(Icons.Default.Download, contentDescription = "Download file")
            }
            IconButton(onClick = { onDeleteFile(entry) }) {
              Icon(Icons.Default.Delete, contentDescription = "Delete file", tint = ZedColors.Danger)
            }
          }
        }
      }
    }

    if (history.isNotEmpty()) {
      item {
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
          ZedSectionLabel("Transfer History (${history.size})")
          ZedSecondaryButton("Clear", onClick = onClearHistory)
        }
      }
      items(history.take(15), key = { it.id }) { rec ->
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = ZedColors.SurfaceElevated,
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text(rec.fileName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                "${rec.direction} · ${rec.status} · ${Formatters.bytes(rec.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = when (rec.status) {
                  "COMPLETED" -> ZedColors.Lime
                  "FAILED" -> ZedColors.Danger
                  else -> ZedColors.TextSecondary
                }
              )
            }
          }
        }
      }
    }

    item { Spacer(Modifier.height(16.dp)) }
  }
}
