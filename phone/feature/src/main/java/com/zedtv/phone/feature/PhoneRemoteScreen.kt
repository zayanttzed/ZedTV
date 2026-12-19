package com.zedtv.phone.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.theme.ZedColors
import com.zedtv.protocol.PlaybackSnapshot
import com.zedtv.protocol.RemoteKey

@Composable
fun PhoneRemoteScreen(
  playback: PlaybackSnapshot,
  hapticsEnabled: Boolean,
  onSendKey: (RemoteKey) -> Unit,
  onTouchMove: (Float, Float) -> Unit,
  onTouchClick: (Boolean) -> Unit,
  onTouchScroll: (Float, Float) -> Unit,
  modifier: Modifier = Modifier
) {
  val haptic = LocalHapticFeedback.current
  var touchpadMode by remember { mutableStateOf(false) }

  fun press(key: RemoteKey) {
    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    onSendKey(key)
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    // Top quick bar: Power, Settings, Mode Switch
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      RemoteCircleButton(
        icon = Icons.Default.PowerSettingsNew,
        contentDescription = "Power (CEC dependent)",
        tint = ZedColors.Danger,
        testTag = "remote_power_button",
        onClick = { press(RemoteKey.POWER) }
      )
      SingleChoiceSegmentedButtonRow {
        SegmentedButton(
          selected = !touchpadMode,
          onClick = { touchpadMode = false },
          shape = SegmentedButtonDefaults.itemShape(0, 2),
          label = { Text("D-Pad") }
        )
        SegmentedButton(
          selected = touchpadMode,
          onClick = { touchpadMode = true },
          shape = SegmentedButtonDefaults.itemShape(1, 2),
          label = { Text("Touch") }
        )
      }
      RemoteCircleButton(
        icon = Icons.Default.Settings,
        contentDescription = "TV Diagnostics",
        testTag = "remote_settings_button",
        onClick = { press(RemoteKey.SETTINGS) }
      )
    }

    // D-pad or Touchpad center surface
    if (!touchpadMode) {
      Surface(
        shape = CircleShape,
        color = ZedColors.Surface,
        border = BorderStroke(1.dp, ZedColors.Border),
        modifier = Modifier.size(236.dp)
      ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          IconButton(
            onClick = { press(RemoteKey.UP) },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).size(64.dp).testTag("dpad_up")
          ) {
            Icon(Icons.Default.KeyboardArrowUp, "Up", tint = ZedColors.TextPrimary, modifier = Modifier.size(34.dp))
          }
          IconButton(
            onClick = { press(RemoteKey.DOWN) },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).size(64.dp).testTag("dpad_down")
          ) {
            Icon(Icons.Default.KeyboardArrowDown, "Down", tint = ZedColors.TextPrimary, modifier = Modifier.size(34.dp))
          }
          IconButton(
            onClick = { press(RemoteKey.LEFT) },
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp).size(64.dp).testTag("dpad_left")
          ) {
            Icon(Icons.Default.KeyboardArrowLeft, "Left", tint = ZedColors.TextPrimary, modifier = Modifier.size(34.dp))
          }
          IconButton(
            onClick = { press(RemoteKey.RIGHT) },
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).size(64.dp).testTag("dpad_right")
          ) {
            Icon(Icons.Default.KeyboardArrowRight, "Right", tint = ZedColors.TextPrimary, modifier = Modifier.size(34.dp))
          }
          Surface(
            onClick = { press(RemoteKey.OK) },
            shape = CircleShape,
            color = ZedColors.Lime,
            modifier = Modifier.size(84.dp).testTag("dpad_ok")
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text("OK", style = MaterialTheme.typography.titleLarge, color = ZedColors.OnLime)
            }
          }
        }
      }
    } else {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = ZedColors.Surface,
        border = BorderStroke(1.dp, ZedColors.Lime.copy(alpha = 0.45f)),
        modifier = Modifier
          .fillMaxWidth()
          .height(236.dp)
          .pointerInput(Unit) {
            detectTapGestures(
              onTap = {
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onTouchClick(false)
              },
              onLongPress = {
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onTouchClick(true)
              }
            )
          }
          .pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
              change.consume()
              onTouchMove(dragAmount.x, dragAmount.y)
            }
          }
      ) {
        Column(
          modifier = Modifier.fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center
        ) {
          Icon(Icons.Default.TouchApp, null, tint = ZedColors.Lime, modifier = Modifier.size(34.dp))
          Spacer(Modifier.height(8.dp))
          Text("Drag to move pointer", style = MaterialTheme.typography.titleMedium)
          Text("Tap for OK · Hold for Back", style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
        }
      }
    }

    // Navigation row: Back, Home, Menu
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly
    ) {
      RemoteActionPill("Back", Icons.AutoMirrored.Filled.ArrowBack, Modifier.weight(1f).testTag("remote_back")) {
        press(RemoteKey.BACK)
      }
      Spacer(Modifier.size(10.dp))
      RemoteActionPill("Home", Icons.Default.Home, Modifier.weight(1f).testTag("remote_home")) {
        press(RemoteKey.HOME)
      }
      Spacer(Modifier.size(10.dp))
      RemoteActionPill("Menu", Icons.Default.Menu, Modifier.weight(1f).testTag("remote_menu")) {
        press(RemoteKey.MENU)
      }
    }

    // Volume, Mute, Channel controls
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      ZedCard(modifier = Modifier.weight(1f)) {
        ZedSectionLabel("Volume · ${playback.volumePercent}%")
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          IconButton(onClick = { press(RemoteKey.VOL_DOWN) }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.VolumeDown, "Volume Down")
          }
          IconButton(onClick = { press(RemoteKey.MUTE) }, modifier = Modifier.size(48.dp)) {
            Icon(
              Icons.AutoMirrored.Filled.VolumeOff,
              "Mute",
              tint = if (playback.isMuted) ZedColors.Warning else ZedColors.TextPrimary
            )
          }
          IconButton(onClick = { press(RemoteKey.VOL_UP) }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, "Volume Up")
          }
        }
      }

      ZedCard(modifier = Modifier.weight(0.75f)) {
        ZedSectionLabel("Channel")
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly
        ) {
          Surface(
            onClick = { press(RemoteKey.CH_DOWN) },
            shape = RoundedCornerShape(10.dp),
            color = ZedColors.SurfaceElevated,
            modifier = Modifier.size(48.dp)
          ) {
            Box(contentAlignment = Alignment.Center) { Text("CH-", style = MaterialTheme.typography.labelLarge) }
          }
          Surface(
            onClick = { press(RemoteKey.CH_UP) },
            shape = RoundedCornerShape(10.dp),
            color = ZedColors.SurfaceElevated,
            modifier = Modifier.size(48.dp)
          ) {
            Box(contentAlignment = Alignment.Center) { Text("CH+", style = MaterialTheme.typography.labelLarge) }
          }
        }
      }
    }

    // Playback transport card
    ZedCard(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        ZedSectionLabel("Playback")
        if (playback.title.isNotBlank()) {
          Text(playback.title, style = MaterialTheme.typography.labelMedium, color = ZedColors.Lime, maxLines = 1)
        }
      }
      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
      ) {
        IconButton(onClick = { press(RemoteKey.PREV) }) { Icon(Icons.Default.SkipPrevious, "Previous") }
        IconButton(onClick = { press(RemoteKey.REWIND) }) { Icon(Icons.Default.FastRewind, "Rewind") }
        Surface(
          onClick = { press(RemoteKey.PLAY_PAUSE) },
          shape = CircleShape,
          color = ZedColors.Lime,
          modifier = Modifier.size(56.dp).testTag("remote_play_pause")
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
              contentDescription = "Play or pause",
              tint = ZedColors.OnLime,
              modifier = Modifier.size(28.dp)
            )
          }
        }
        IconButton(onClick = { press(RemoteKey.FAST_FORWARD) }) { Icon(Icons.Default.FastForward, "Fast Forward") }
        IconButton(onClick = { press(RemoteKey.NEXT) }) { Icon(Icons.Default.SkipNext, "Next") }
        IconButton(onClick = { press(RemoteKey.STOP) }) { Icon(Icons.Default.Stop, "Stop") }
      }
    }

    if (touchpadMode) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
          onClick = { onTouchScroll(0f, 100f) },
          shape = RoundedCornerShape(12.dp),
          color = ZedColors.Surface,
          border = BorderStroke(1.dp, ZedColors.Border),
          modifier = Modifier.weight(1f).height(48.dp)
        ) { Box(contentAlignment = Alignment.Center) { Text("Scroll Up") } }
        Surface(
          onClick = { onTouchScroll(0f, -100f) },
          shape = RoundedCornerShape(12.dp),
          color = ZedColors.Surface,
          border = BorderStroke(1.dp, ZedColors.Border),
          modifier = Modifier.weight(1f).height(48.dp)
        ) { Box(contentAlignment = Alignment.Center) { Text("Scroll Down") } }
      }
    }
    Spacer(Modifier.height(8.dp))
  }
}

@Composable
private fun RemoteCircleButton(
  icon: ImageVector,
  contentDescription: String,
  tint: Color = ZedColors.TextPrimary,
  testTag: String,
  onClick: () -> Unit
) {
  Surface(
    onClick = onClick,
    shape = CircleShape,
    color = ZedColors.Surface,
    border = BorderStroke(1.dp, ZedColors.Border),
    modifier = Modifier.size(48.dp).testTag(testTag)
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
    }
  }
}

@Composable
private fun RemoteActionPill(
  label: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  onClick: () -> Unit
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = ZedColors.Surface,
    border = BorderStroke(1.dp, ZedColors.Border),
    modifier = modifier.height(54.dp)
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.clip(RoundedCornerShape(14.dp)).padding(horizontal = 10.dp)
    ) {
      Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
      Text(label, style = MaterialTheme.typography.labelLarge)
    }
  }
}
