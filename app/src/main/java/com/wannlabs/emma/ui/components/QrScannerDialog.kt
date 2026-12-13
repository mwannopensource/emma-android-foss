package com.wannlabs.emma.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.wannlabs.emma.api.ParsedPairingQr
import com.wannlabs.emma.api.RemotePairingQrParser
import com.wannlabs.emma.ui.theme.EmmaColors
import java.util.EnumMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScannerDialog(
    onScanned: (ParsedPairingQr) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var invalidQrHint by remember { mutableStateOf<String?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var activeCamera by remember { mutableStateOf<Camera?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (hasCameraPermission) {
                val handled = remember { AtomicBoolean(false) }
                val mainHandler = remember { Handler(Looper.getMainLooper()) }
                val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
                var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }

                DisposableEffect(Unit) {
                    onDispose {
                        runCatching { cameraProviderRef?.unbindAll() }
                        analyzerExecutor.shutdown()
                    }
                }

                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        }
                        val providerFuture = ProcessCameraProvider.getInstance(ctx)
                        providerFuture.addListener(
                            {
                                runCatching {
                                    val provider = providerFuture.get()
                                    cameraProviderRef = provider

                                    val preview = Preview.Builder().build().apply {
                                        surfaceProvider = previewView.surfaceProvider
                                    }
                                    val resolutionSelector = ResolutionSelector.Builder()
                                        .setResolutionStrategy(
                                            ResolutionStrategy(
                                                Size(1280, 720),
                                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                            )
                                        )
                                        .build()
                                    val analysis = ImageAnalysis.Builder()
                                        .setResolutionSelector(resolutionSelector)
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()

                                    analysis.setAnalyzer(
                                        analyzerExecutor,
                                        QrCodeFrameAnalyzer { rawQr ->
                                            if (handled.get()) return@QrCodeFrameAnalyzer
                                            val parsed = RemotePairingQrParser.parse(rawQr)
                                            if (parsed != null) {
                                                if (handled.compareAndSet(false, true)) {
                                                    mainHandler.post {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onScanned(parsed)
                                                    }
                                                }
                                            } else {
                                                mainHandler.post {
                                                    invalidQrHint = "Not an Olvie Desktop QR code"
                                                }
                                            }
                                        }
                                    )

                                    provider.unbindAll()
                                    val camera = provider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        analysis
                                    )
                                    activeCamera = camera
                                    hasFlash = camera.cameraInfo.hasFlashUnit()
                                }.onFailure { err ->
                                    cameraError = err.message ?: "Could not start camera."
                                }
                            },
                            ContextCompat.getMainExecutor(ctx)
                        )
                        previewView
                    }
                )

                ScannerViewfinderOverlay()
            } else {
                CameraPermissionFallback(
                    onGrant = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Top action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close QR scanner",
                            tint = EmmaColors.TextPrimary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = EmmaColors.Amber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Scan Desktop QR",
                            color = EmmaColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (hasCameraPermission && hasFlash) {
                    Surface(
                        shape = CircleShape,
                        color = if (torchEnabled) EmmaColors.Orange else Color.Black.copy(alpha = 0.58f),
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle)
                    ) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                activeCamera?.cameraControl?.enableTorch(next)
                            }
                        ) {
                            Icon(
                                if (torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                contentDescription = "Toggle flashlight",
                                tint = if (torchEnabled) EmmaColors.OnAccent else EmmaColors.TextPrimary
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }

            // Bottom instructions / status feedback
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 28.dp)
                    .align(Alignment.BottomCenter),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val statusMsg = cameraError ?: invalidQrHint
                if (!statusMsg.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = EmmaColors.Danger.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = statusMsg,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle)
                ) {
                    Text(
                        text = "On your computer, open Olvie Desktop → Settings → Phone & Remote and aim at the QR code.",
                        color = EmmaColors.TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ScannerViewfinderOverlay() {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        val boxSide = (size.minDimension * 0.68f).coerceIn(220.dp.toPx(), 300.dp.toPx())
        val left = (size.width - boxSide) / 2f
        val top = (size.height - boxSide) / 2f - 24.dp.toPx()
        val cornerRadius = 24.dp.toPx()

        drawRect(color = Color.Black.copy(alpha = 0.56f))
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = ComposeSize(boxSide, boxSide),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            blendMode = BlendMode.Clear
        )

        val strokeWidth = 4.dp.toPx()
        val arm = 30.dp.toPx()
        val accent = EmmaColors.Amber
        val rect = Rect(left, top, left + boxSide, top + boxSide)

        // Subtle frame outline
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset(rect.left, rect.top),
            size = ComposeSize(boxSide, boxSide),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = 1.dp.toPx())
        )

        // Four corner brackets
        val corners = listOf(
            Pair(Offset(rect.left, rect.top + arm), Offset(rect.left, rect.top + cornerRadius * 0.5f)),
            Pair(Offset(rect.left + cornerRadius * 0.5f, rect.top), Offset(rect.left + arm, rect.top)),
            Pair(Offset(rect.right - arm, rect.top), Offset(rect.right - cornerRadius * 0.5f, rect.top)),
            Pair(Offset(rect.right, rect.top + cornerRadius * 0.5f), Offset(rect.right, rect.top + arm)),
            Pair(Offset(rect.left, rect.bottom - arm), Offset(rect.left, rect.bottom - cornerRadius * 0.5f)),
            Pair(Offset(rect.left + cornerRadius * 0.5f, rect.bottom), Offset(rect.left + arm, rect.bottom)),
            Pair(Offset(rect.right - arm, rect.bottom), Offset(rect.right - cornerRadius * 0.5f, rect.bottom)),
            Pair(Offset(rect.right, rect.bottom - cornerRadius * 0.5f), Offset(rect.right, rect.bottom - arm))
        )
        for ((start, end) in corners) {
            drawLine(
                color = accent,
                start = start,
                end = end,
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun CameraPermissionFallback(
    onGrant: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.padding(24.dp),
        shape = RoundedCornerShape(20.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = EmmaColors.Amber,
                modifier = Modifier.size(36.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Camera Access Needed",
                color = EmmaColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Allow Olvie to use your camera to scan the pairing QR code on Olvie Desktop.",
                color = EmmaColors.TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onGrant,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmmaColors.Orange,
                    contentColor = EmmaColors.OnAccent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Allow Camera", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private class QrCodeFrameAnalyzer(
    private val onCodeDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val reader = QRCodeReader()
    private val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
        put(DecodeHintType.TRY_HARDER, true)
    }
    private var lastAnalyzedAtMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastAnalyzedAtMs < 130L) return
            lastAnalyzedAtMs = now

            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0) return

            val yPlane = image.planes.firstOrNull() ?: return
            val yBytes = extractCompactLuminance(yPlane, width, height)
            val source = PlanarYUVLuminanceSource(yBytes, width, height, 0, 0, width, height, false)

            val decoded = decodeWithBinarizer(BinaryBitmap(HybridBinarizer(source)))
                ?: decodeWithBinarizer(BinaryBitmap(GlobalHistogramBinarizer(source)))

            if (!decoded.isNullOrBlank()) {
                onCodeDetected(decoded)
            }
        } finally {
            image.close()
        }
    }

    private fun decodeWithBinarizer(bitmap: BinaryBitmap): String? {
        return try {
            reader.decode(bitmap, hints).text
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }

    private fun extractCompactLuminance(
        plane: ImageProxy.PlaneProxy,
        width: Int,
        height: Int
    ): ByteArray {
        val buffer = plane.buffer.duplicate().apply { rewind() }
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val out = ByteArray(width * height)

        if (rowStride == width && pixelStride == 1 && buffer.remaining() >= out.size) {
            buffer.get(out)
            return out
        }

        val rowBuf = ByteArray(rowStride)
        for (row in 0 until height) {
            val toRead = minOf(rowStride, buffer.remaining())
            if (toRead <= 0) break
            buffer.get(rowBuf, 0, toRead)
            val dstOffset = row * width
            if (pixelStride == 1) {
                System.arraycopy(rowBuf, 0, out, dstOffset, minOf(width, toRead))
            } else {
                for (col in 0 until width) {
                    val srcIdx = col * pixelStride
                    if (srcIdx < toRead) {
                        out[dstOffset + col] = rowBuf[srcIdx]
                    }
                }
            }
        }
        return out
    }
}
