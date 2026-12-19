package com.zedtv.phone.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zedtv.design.components.ZedCard
import com.zedtv.design.components.ZedPrimaryButton
import com.zedtv.design.components.ZedSecondaryButton
import com.zedtv.design.components.ZedSectionLabel
import com.zedtv.design.theme.JetBrainsMonoFamily
import com.zedtv.design.theme.ZedColors
import com.zedtv.protocol.KeySpecial

@Composable
fun PhoneInputScreen(
  textDraft: String,
  keypadDraft: String,
  onDraftChange: (String) -> Unit,
  onSendText: (String) -> Unit,
  onCommitDraft: () -> Unit,
  onSendSpecial: (KeySpecial) -> Unit,
  onSyncClipboard: () -> Unit,
  onKeypadDigit: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  var showKeypad by remember { mutableStateOf(false) }
  var shiftActive by remember { mutableStateOf(false) }
  var symbolsActive by remember { mutableStateOf(false) }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
      SegmentedButton(
        selected = !showKeypad,
        onClick = { showKeypad = false },
        shape = SegmentedButtonDefaults.itemShape(0, 2),
        label = { Text("Keyboard") }
      )
      SegmentedButton(
        selected = showKeypad,
        onClick = { showKeypad = true },
        shape = SegmentedButtonDefaults.itemShape(1, 2),
        label = { Text("Numeric Keypad") }
      )
    }

    if (!showKeypad) {
      ZedCard(modifier = Modifier.fillMaxWidth()) {
        ZedSectionLabel("Direct Text Transmission")
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          value = textDraft,
          onValueChange = onDraftChange,
          placeholder = { Text("Type text to send to TV...") },
          modifier = Modifier.fillMaxWidth().testTag("keyboard_text_input"),
          maxLines = 3
        )
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          ZedSecondaryButton(
            text = "Paste Clip",
            icon = Icons.Default.ContentPaste,
            onClick = onSyncClipboard,
            modifier = Modifier.weight(1f)
          )
          ZedPrimaryButton(
            text = "Send",
            icon = Icons.AutoMirrored.Filled.Send,
            onClick = onCommitDraft,
            enabled = textDraft.isNotEmpty(),
            modifier = Modifier.weight(1f).testTag("keyboard_send_button")
          )
        }
      }

      // Custom full QWERTY / Symbols keyboard
      val rows = if (!symbolsActive) {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
      } else {
        listOf("1234567890", "@#\$%&*()-=", "_+/:;,.?!")
      }
      Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        rows.forEachIndexed { rowIndex, rowChars ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            if (rowIndex == 2 && !symbolsActive) {
              KeyCap(
                label = if (shiftActive) "SHF*" else "SHF",
                active = shiftActive,
                modifier = Modifier.weight(1.3f),
                onClick = { shiftActive = !shiftActive }
              )
            }
            rowChars.forEach { rawChar ->
              val label = if (!symbolsActive && shiftActive) rawChar.uppercaseChar().toString() else rawChar.toString()
              KeyCap(
                label = label,
                modifier = Modifier.weight(1f),
                onClick = {
                  onDraftChange(textDraft + label)
                  onSendText(label)
                  if (shiftActive) shiftActive = false
                }
              )
            }
            if (rowIndex == 2) {
              KeyCap(
                label = "DEL",
                modifier = Modifier.weight(1.3f),
                onClick = { onSendSpecial(KeySpecial.BACKSPACE) }
              )
            }
          }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          KeyCap(
            label = if (symbolsActive) "ABC" else "123",
            active = symbolsActive,
            modifier = Modifier.weight(1.1f),
            onClick = { symbolsActive = !symbolsActive }
          )
          KeyCap(
            label = "SPACE",
            modifier = Modifier.weight(3f),
            onClick = { onSendSpecial(KeySpecial.SPACE) }
          )
          KeyCap(
            label = "CLR",
            modifier = Modifier.weight(1f),
            onClick = { onSendSpecial(KeySpecial.CLEAR) }
          )
          KeyCap(
            label = "ENT",
            accent = true,
            modifier = Modifier.weight(1.2f),
            onClick = { onSendSpecial(KeySpecial.ENTER) }
          )
        }
      }
    } else {
      ZedCard(modifier = Modifier.fillMaxWidth()) {
        ZedSectionLabel("Entered Digits")
        Spacer(Modifier.height(6.dp))
        Text(
          text = keypadDraft.ifBlank { "—" },
          fontFamily = JetBrainsMonoFamily,
          fontSize = 36.sp,
          fontWeight = FontWeight.Bold,
          color = ZedColors.Lime,
          letterSpacing = 4.sp
        )
      }
      val pad = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("CLEAR", "0", "BACKSPACE")
      )
      Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        pad.forEach { row ->
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { key ->
              Surface(
                onClick = { onKeypadDigit(key) },
                shape = RoundedCornerShape(14.dp),
                color = ZedColors.Surface,
                border = BorderStroke(1.dp, ZedColors.Border),
                modifier = Modifier.weight(1f).height(64.dp).testTag("keypad_$key")
              ) {
                Box(contentAlignment = Alignment.Center) {
                  when (key) {
                    "BACKSPACE" -> androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.Backspace, "Backspace")
                    "CLEAR" -> Text("CLR", style = MaterialTheme.typography.labelLarge, color = ZedColors.Warning)
                    else -> Text(key, fontFamily = JetBrainsMonoFamily, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                  }
                }
              }
            }
          }
        }
        ZedPrimaryButton(
          text = "Enter / Submit",
          onClick = { onKeypadDigit("ENTER") },
          modifier = Modifier.fillMaxWidth().testTag("keypad_enter")
        )
      }
    }
  }
}

@Composable
private fun KeyCap(
  label: String,
  modifier: Modifier = Modifier,
  active: Boolean = false,
  accent: Boolean = false,
  onClick: () -> Unit
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(8.dp),
    color = when {
      accent -> ZedColors.Lime
      active -> ZedColors.LimeContainer
      else -> ZedColors.SurfaceElevated
    },
    border = BorderStroke(
      1.dp,
      when {
        accent -> ZedColors.Lime
        active -> ZedColors.Lime.copy(alpha = 0.6f)
        else -> ZedColors.Border
      }
    ),
    modifier = modifier.height(48.dp)
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (accent) ZedColors.OnLime else ZedColors.TextPrimary,
        maxLines = 1
      )
    }
  }
}
