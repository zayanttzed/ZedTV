package com.zedtv.phone.feature

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.zedtv.design.components.ZedPrimaryButton
import com.zedtv.design.components.ZedSecondaryButton
import com.zedtv.design.theme.ZedColors
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScannerDialog(
  onQrDecoded: (String) -> Boolean,
  onDismiss: () -> Unit
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var hasPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    )
  }
  var manualUri by remember { mutableStateOf("") }
  var decodeError by remember { mutableStateOf<String?>(null) }
  val handled = remember { AtomicBoolean(false) }

  val permissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasPermission = granted
  }

  LaunchedEffect(Unit) {
    if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
  }

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = ZedColors.Surface,
      border = BorderStroke(1.dp, ZedColors.Border),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text("Scan TV QR Code", style = MaterialTheme.typography.titleLarge)
          IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, contentDescription = "Close scanner")
          }
        }

        if (hasPermission) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .aspectRatio(1f)
              .clip(RoundedCornerShape(14.dp))
              .background(ZedColors.Background)
              .border(2.dp, ZedColors.Lime.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
          ) {
            val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
            DisposableEffect(Unit) {
              onDispose { analyzerExecutor.shutdown() }
            }
            AndroidView(
              factory = { ctx ->
                val previewView = PreviewView(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                  val provider = cameraProviderFuture.get()
                  val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                  }
                  val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                  analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                    decodeQrFromProxy(imageProxy)?.let { raw ->
                      if (handled.compareAndSet(false, true)) {
                        previewView.post {
                          if (onQrDecoded(raw)) {
                            onDismiss()
                          } else {
                            handled.set(false)
                            decodeError = "QR code is not a valid ZedTV pairing code."
                          }
                        }
                      }
                    }
                    imageProxy.close()
                  }
                  runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                      lifecycleOwner,
                      CameraSelector.DEFAULT_BACK_CAMERA,
                      preview,
                      analysis
                    )
                  }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
              },
              modifier = Modifier.fillMaxSize()
            )
          }
        } else {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = ZedColors.SurfaceElevated,
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(Icons.Default.QrCodeScanner, null, tint = ZedColors.TextSecondary)
              Text("Camera permission is required to scan QR codes.", style = MaterialTheme.typography.bodyMedium, color = ZedColors.TextSecondary)
              ZedSecondaryButton("Grant Camera", onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) })
            }
          }
        }

        decodeError?.let {
          Text(it, style = MaterialTheme.typography.bodyMedium, color = ZedColors.Danger)
        }

        OutlinedTextField(
          value = manualUri,
          onValueChange = { manualUri = it; decodeError = null },
          label = { Text("Or paste zedtv://pair?... URI") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          ZedSecondaryButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f))
          ZedPrimaryButton(
            text = "Pair URI",
            onClick = {
              if (onQrDecoded(manualUri)) onDismiss()
              else decodeError = "Invalid pairing URI format."
            },
            enabled = manualUri.isNotBlank(),
            modifier = Modifier.weight(1f)
          )
        }
        Spacer(Modifier.height(2.dp))
      }
    }
  }
}

private fun decodeQrFromProxy(image: ImageProxy): String? {
  val plane = image.planes.firstOrNull() ?: return null
  val buffer = plane.buffer
  val bytes = ByteArray(buffer.remaining())
  buffer.get(bytes)
  val source = PlanarYUVLuminanceSource(
    bytes,
    image.width,
    image.height,
    0,
    0,
    image.width,
    image.height,
    false
  )
  val bitmap = BinaryBitmap(HybridBinarizer(source))
  val reader = MultiFormatReader().apply {
    setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
  }
  return runCatching { reader.decodeWithState(bitmap).text }.getOrNull()
}
