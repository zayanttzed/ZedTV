package com.zedtv.receiver

import android.graphics.Bitmap
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.zedtv.common.Formatters
import com.zedtv.common.MediaCategory
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedEmptyState
import com.zedtv.design.components.ZedPrimaryButton
import com.zedtv.design.components.ZedSecondaryButton
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.components.ZedStatusPill
import com.zedtv.design.theme.JetBrainsMonoFamily
import com.zedtv.design.theme.ZedColors
import com.zedtv.network.QrCodeGenerator
import com.zedtv.protocol.RemoteFileEntry
import kotlinx.coroutines.delay

@Composable
fun TvPairingScreen(
  state: TvUiState,
  onRegeneratePin: () -> Unit,
  onBack: () -> Unit
) {
  var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var remainingSeconds by remember { mutableStateOf(0L) }

  LaunchedEffect(state.pairingUri) {
    qrBitmap = QrCodeGenerator.generate(state.pairingUri, sizePx = 560)
  }

  LaunchedEffect(state.pinState.expiresAtMs) {
    while (true) {
      remainingSeconds = ((state.pinState.expiresAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
      delay(1000L)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ZedColors.Background)
      .padding(32.dp)
  ) {
    TvScreenHeader(title = "Pair a Phone", subtitle = "Scan QR or enter PIN in ZedTV Remote", onBack = onBack)
    Spacer(Modifier.height(24.dp))
    Row(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(32.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      // QR Container
      Surface(
        modifier = Modifier
          .size(300.dp)
          .aspectRatio(1f),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFFF2F4F7),
        border = BorderStroke(2.dp, ZedColors.Lime)
      ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(18.dp)) {
          val bmp = qrBitmap
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Pairing QR code",
              modifier = Modifier.fillMaxSize()
            )
          } else {
            Text("Generating QR...", color = ZedColors.Background)
          }
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        ZedSectionLabel("One-Time Pairing PIN")
        Text(
          text = state.pinState.pin.chunked(3).joinToString(" "),
          fontFamily = JetBrainsMonoFamily,
          fontSize = 52.sp,
          fontWeight = FontWeight.Bold,
          color = ZedColors.Lime,
          letterSpacing = 6.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          ZedStatusPill(
            label = if (remainingSeconds > 0) "Expires in ${remainingSeconds}s" else "PIN expired",
            dotColor = if (remainingSeconds > 20) ZedColors.Lime else ZedColors.Warning
          )
          ZedStatusPill(
            label = "${state.lanIp}:${state.port}",
            dotColor = ZedColors.Info
          )
        }
        Text(
          text = "1. Open ZedTV Remote on your phone connected to the same Wi-Fi.\n2. Scan this QR code or choose ${state.tvName}.\n3. Enter the 6-digit PIN to complete secure key exchange.",
          style = MaterialTheme.typography.bodyLarge,
          color = ZedColors.TextSecondary
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          ZedPrimaryButton(
            text = "New PIN",
            icon = Icons.Default.Refresh,
            onClick = onRegeneratePin,
            modifier = Modifier.testTag("tv_new_pin_button")
          )
          ZedSecondaryButton(text = "Done", onClick = onBack)
        }
      }
    }
  }
}

@Composable
fun TvPhotoGalleryScreen(
  state: TvUiState,
  onControl: (String) -> Unit,
  onBack: () -> Unit
) {
  val current = state.photos.getOrNull(state.photoIndex)
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black)
  ) {
    if (current != null) {
      AsyncImage(
        model = current.url,
        contentDescription = current.title,
        contentScale = ContentScale.Fit,
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer {
            scaleX = state.photoZoom
            scaleY = state.photoZoom
          }
      )
    } else {
      ZedEmptyState(
        icon = Icons.Default.Image,
        title = "No Photos Loaded",
        subtitle = "Send photos from ZedTV Remote or open an image from Files.",
        modifier = Modifier.align(Alignment.Center)
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(Color.Black.copy(alpha = 0.65f))
        .padding(horizontal = 24.dp, vertical = 14.dp)
        .align(Alignment.TopCenter),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconButton(onClick = onBack) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = ZedColors.TextPrimary)
        }
        Column {
          Text(current?.title ?: "Photo Gallery", style = MaterialTheme.typography.titleMedium, color = ZedColors.TextPrimary)
          if (state.photos.isNotEmpty()) {
            Text(
              "${state.photoIndex + 1} / ${state.photos.size} · Zoom ${String.format("%.1fx", state.photoZoom)}",
              style = MaterialTheme.typography.labelMedium,
              color = ZedColors.TextSecondary
            )
          }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(onClick = { onControl("prev") }) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous", tint = ZedColors.TextPrimary)
        }
        IconButton(onClick = { onControl("toggle_slideshow") }) {
          Icon(
            Icons.Default.Slideshow,
            contentDescription = "Slideshow",
            tint = if (state.slideshowActive) ZedColors.Lime else ZedColors.TextPrimary
          )
        }
        IconButton(onClick = { onControl("zoom_out") }) {
          Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = ZedColors.TextPrimary)
        }
        IconButton(onClick = { onControl("zoom_in") }) {
          Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = ZedColors.TextPrimary)
        }
        IconButton(onClick = { onControl("next") }) {
          Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next", tint = ZedColors.TextPrimary)
        }
      }
    }
  }
}

@Composable
fun TvVideoPlayerScreen(
  state: TvUiState,
  player: ExoPlayer,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onBack: () -> Unit
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black)
  ) {
    AndroidView(
      factory = { ctx ->
        PlayerView(ctx).apply {
          this.player = player
          useController = false
          layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
          )
        }
      },
      modifier = Modifier.fillMaxSize()
    )

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(Color.Black.copy(alpha = 0.65f))
        .padding(horizontal = 24.dp, vertical = 14.dp)
        .align(Alignment.TopCenter),
      verticalAlignment = Alignment.CenterVertically
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = ZedColors.TextPrimary)
      }
      Spacer(Modifier.width(8.dp))
      Text(
        text = state.activeVideoTitle.ifBlank { "Video Player" },
        style = MaterialTheme.typography.titleLarge,
        color = ZedColors.TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )
      ZedStatusPill(
        label = "VOL ${state.volumePercent}%",
        dotColor = if (state.isMuted) ZedColors.Warning else ZedColors.Lime
      )
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .background(Color.Black.copy(alpha = 0.72f))
        .padding(horizontal = 28.dp, vertical = 16.dp)
        .align(Alignment.BottomCenter)
    ) {
      val duration = state.durationMs.coerceAtLeast(1L)
      Slider(
        value = (state.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
        onValueChange = { frac -> onSeekTo((frac * duration).toLong()) },
        colors = SliderDefaults.colors(
          thumbColor = ZedColors.Lime,
          activeTrackColor = ZedColors.Lime,
          inactiveTrackColor = ZedColors.SurfaceHigh
        )
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          "${Formatters.durationMs(state.positionMs)} / ${Formatters.durationMs(state.durationMs)}",
          style = MaterialTheme.typography.labelMedium,
          color = ZedColors.TextSecondary
        )
        ZedPrimaryButton(
          text = if (state.isPlaying) "Pause" else "Play",
          icon = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
          onClick = onTogglePlayPause
        )
        Text(
          if (state.activeSubtitles.isNotEmpty()) "${state.activeSubtitles.size} sub(s)" else "No subtitles",
          style = MaterialTheme.typography.labelMedium,
          color = ZedColors.TextMuted
        )
      }
    }
  }
}

@Composable
fun TvMusicPlayerScreen(
  state: TvUiState,
  onTogglePlayPause: () -> Unit,
  onSkipNext: () -> Unit,
  onSkipPrev: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onBack: () -> Unit
) {
  val current = state.musicQueue.getOrNull(state.musicIndex)
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ZedColors.Background)
      .padding(32.dp)
  ) {
    TvScreenHeader(title = "Music Player", subtitle = "Media3 audio playback & queue", onBack = onBack)
    Spacer(Modifier.height(24.dp))
    Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
      ZedCard(modifier = Modifier.weight(0.48f), containerColor = ZedColors.Surface) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(ZedColors.SurfaceElevated),
          contentAlignment = Alignment.Center
        ) {
          val art = current?.artworkUrl
          if (!art.isNullOrBlank()) {
            AsyncImage(model = art, contentDescription = "Album art", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
          } else {
            Icon(Icons.Default.AudioFile, contentDescription = null, tint = ZedColors.Lime, modifier = Modifier.size(56.dp))
          }
        }
        Spacer(Modifier.height(16.dp))
        Text(current?.title ?: "No track playing", style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(current?.artist ?: "Cast audio from your phone", style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
        Spacer(Modifier.height(12.dp))
        val dur = state.durationMs.coerceAtLeast(1L)
        Slider(
          value = (state.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
          onValueChange = { onSeekTo((it * dur).toLong()) },
          colors = SliderDefaults.colors(thumbColor = ZedColors.Lime, activeTrackColor = ZedColors.Lime)
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(Formatters.durationMs(state.positionMs), style = MaterialTheme.typography.labelMedium, color = ZedColors.TextMuted)
          Text(Formatters.durationMs(state.durationMs), style = MaterialTheme.typography.labelMedium, color = ZedColors.TextMuted)
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onSkipPrev) { Icon(Icons.Default.SkipPrevious, "Previous", tint = ZedColors.TextPrimary) }
          Spacer(Modifier.width(12.dp))
          ZedPrimaryButton(
            text = if (state.isPlaying) "Pause" else "Play",
            icon = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            onClick = onTogglePlayPause
          )
          Spacer(Modifier.width(12.dp))
          IconButton(onClick = onSkipNext) { Icon(Icons.Default.SkipNext, "Next", tint = ZedColors.TextPrimary) }
        }
      }

      ZedCard(modifier = Modifier.weight(0.52f)) {
        ZedSectionLabel("Queue (${state.musicQueue.size})")
        Spacer(Modifier.height(12.dp))
        if (state.musicQueue.isEmpty()) {
          ZedEmptyState(Icons.Default.AudioFile, "Queue empty", "Select audio tracks in ZedTV Remote to play here.")
        } else {
          LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(state.musicQueue) { index, track ->
              val active = index == state.musicIndex
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (active) ZedColors.LimeContainer else ZedColors.SurfaceElevated,
                border = BorderStroke(1.dp, if (active) ZedColors.Lime else ZedColors.Border),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                  Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) ZedColors.Lime else ZedColors.TextMuted,
                    modifier = Modifier.width(26.dp)
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary, maxLines = 1)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun TvFileManagerScreen(
  state: TvUiState,
  onFilterChange: (MediaCategory?) -> Unit,
  onOpenFile: (RemoteFileEntry) -> Unit,
  onDeleteFile: (RemoteFileEntry) -> Unit,
  onRefresh: () -> Unit,
  onBack: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ZedColors.Background)
      .padding(32.dp)
  ) {
    TvScreenHeader(
      title = "File Manager",
      subtitle = "${state.storage.fileCount} files · ${Formatters.bytes(state.storage.usedByZedTvBytes)} used · ${Formatters.bytes(state.storage.availableBytes)} free",
      onBack = onBack,
      trailing = {
        ZedSecondaryButton("Refresh", onClick = onRefresh, icon = Icons.Default.Refresh)
      }
    )
    Spacer(Modifier.height(12.dp))
    val usedRatio = if (state.storage.totalBytes > 0) {
      ((state.storage.totalBytes - state.storage.availableBytes).toFloat() / state.storage.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    LinearProgressIndicator(
      progress = { usedRatio },
      modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
      color = ZedColors.Lime,
      trackColor = ZedColors.SurfaceHigh
    )
    Spacer(Modifier.height(16.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      item {
        FilterChip(
          selected = state.fileCategoryFilter == null,
          onClick = { onFilterChange(null) },
          label = { Text("All") }
        )
      }
      items(MediaCategory.entries) { cat ->
        FilterChip(
          selected = state.fileCategoryFilter == cat,
          onClick = { onFilterChange(cat) },
          label = { Text(cat.label) }
        )
      }
    }
    Spacer(Modifier.height(16.dp))
    if (state.files.isEmpty()) {
      ZedEmptyState(
        icon = Icons.Default.Folder,
        title = "No files in storage",
        subtitle = "Upload photos, videos, music, or documents from ZedTV Remote."
      )
    } else {
      LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        items(state.files, key = { it.relativePath }) { entry ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = ZedColors.Surface,
            border = BorderStroke(1.dp, ZedColors.Border),
            modifier = Modifier.fillMaxWidth().clickable { onOpenFile(entry) }
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              val icon = when (entry.category) {
                MediaCategory.IMAGE.name -> Icons.Default.Image
                MediaCategory.VIDEO.name -> Icons.Default.VideoFile
                MediaCategory.AUDIO.name -> Icons.Default.AudioFile
                else -> Icons.Default.Description
              }
              Icon(icon, contentDescription = null, tint = ZedColors.Lime, modifier = Modifier.size(22.dp))
              Spacer(Modifier.width(14.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${entry.category} · ${Formatters.bytes(entry.sizeBytes)}", style = MaterialTheme.typography.labelMedium, color = ZedColors.TextSecondary)
              }
              IconButton(onClick = { onDeleteFile(entry) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete file", tint = ZedColors.Danger)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun TvScreenHeader(
  title: String,
  subtitle: String,
  onBack: () -> Unit,
  trailing: (@Composable () -> Unit)? = null
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = ZedColors.TextPrimary)
      }
      Column {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = ZedColors.TextPrimary)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
      }
    }
    if (trailing != null) trailing()
  }
}
