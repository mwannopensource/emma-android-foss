package com.wannlabs.emma.camera

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.assistant.ScreenContextHolder
import com.wannlabs.emma.assistant.SharedPayload
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.files.EmmaFilesActivity
import com.wannlabs.emma.ui.components.SecureBrowserDialog
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Full System Camera Replacement ("Olvie Camera"):
 * - Photo capture to MediaStore (Pictures/Emma Camera) or caller's EXTRA_OUTPUT URI
 * - Video recording with audio + pause/resume to MediaStore (Movies/Emma Camera)
 * - Live QR & Barcode scanner (ZXing)
 * - Ask Emma Vision AI mode (snap & send directly to Emma Chat)
 * - Pinch-to-zoom, tap-to-focus, flash/torch, grid, timer, EV exposure, volume shutter, lock-screen secure mode.
 */
class EmmaCameraActivity : ComponentActivity() {

    private var volumeShutterTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val intentKind = CameraHelpers.resolveIntentKind(intent?.action)
        val isSecureLockMode = intentKind == CameraIntentKind.SECURE_LOCKSCREEN ||
            intent?.action == MediaStore.ACTION_IMAGE_CAPTURE_SECURE

        if (isSecureLockMode) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
        }

        val callerOutputUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(MediaStore.EXTRA_OUTPUT, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(MediaStore.EXTRA_OUTPUT)
        }

        val container = EmmaApp.containerOf(this)

        setContent {
            EmmaTheme {
                EmmaCameraScreen(
                    intentKind = intentKind,
                    isSecureLockMode = isSecureLockMode,
                    callerOutputUri = callerOutputUri,
                    volumeShutterNonce = volumeShutterTrigger.intValue,
                    storage = container.storage,
                    onReturnExternalPhoto = { uri, fallbackBitmap ->
                        val res = Intent()
                        if (callerOutputUri == null && fallbackBitmap != null) {
                            res.putExtra("data", fallbackBitmap)
                        } else if (uri != null) {
                            res.data = uri
                        }
                        setResult(Activity.RESULT_OK, res)
                        finish()
                    },
                    onReturnExternalVideo = { uri ->
                        setResult(Activity.RESULT_OK, Intent().setData(uri))
                        finish()
                    },
                    onAskEmmaWithImage = { fileUri, fileName ->
                        ScreenContextHolder.setSharedPayload(
                            SharedPayload(
                                text = "Look at this photo I just took with Olvie Camera:",
                                uri = fileUri,
                                mimeType = "image/jpeg",
                                fileName = fileName
                            )
                        )
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                putExtra(MainActivity.EXTRA_HAS_SHARED_PAYLOAD, true)
                            }
                        )
                        finish()
                    },
                    onOpenEmmaFilesGallery = {
                        if (!isSecureLockMode) {
                            startActivity(
                                Intent(this, EmmaFilesActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    putExtra(EmmaFilesActivity.EXTRA_INITIAL_CATEGORY, "IMAGES")
                                }
                            )
                        }
                    },
                    onClose = {
                        if (intentKind == CameraIntentKind.EXTERNAL_IMAGE_CAPTURE ||
                            intentKind == CameraIntentKind.EXTERNAL_VIDEO_CAPTURE
                        ) {
                            setResult(Activity.RESULT_CANCELED)
                        }
                        finish()
                    }
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volumeShutterTrigger.intValue += 1
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun EmmaCameraScreen(
    intentKind: CameraIntentKind,
    isSecureLockMode: Boolean,
    callerOutputUri: Uri?,
    volumeShutterNonce: Int,
    storage: com.wannlabs.emma.core.SecureStorage,
    onReturnExternalPhoto: (Uri?, Bitmap?) -> Unit,
    onReturnExternalVideo: (Uri) -> Unit,
    onAskEmmaWithImage: (Uri, String) -> Unit,
    onOpenEmmaFilesGallery: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        hasCameraPerm = res[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPerm = res[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    var mode by remember { mutableStateOf(CameraHelpers.initialModeForIntent(intentKind)) }
    var useFrontLens by remember { mutableStateOf(false) }
    var flashSetting by remember { mutableStateOf(CameraFlashSetting.AUTO) }
    var torchEnabled by remember { mutableStateOf(false) }
    var timerOption by remember { mutableStateOf(CameraTimerOption.OFF) }
    var showGrid by remember { mutableStateOf(true) }
    var showExposureSlider by remember { mutableStateOf(false) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var exposureRange by remember { mutableStateOf(-4..4) }

    var minZoom by remember { mutableFloatStateOf(1.0f) }
    var maxZoom by remember { mutableFloatStateOf(4.0f) }
    var currentZoom by remember { mutableFloatStateOf(1.0f) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    var countdownSec by remember { mutableIntStateOf(0) }
    var shutterFlash by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var lastCapturedUri by remember { mutableStateOf<Uri?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // External capture confirmation review state
    var reviewExternalFile by remember { mutableStateOf<File?>(null) }
    var reviewExternalBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Video recording state
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableLongStateOf(0L) }

    // Live QR scan result state
    var scannedQr by remember { mutableStateOf<String?>(null) }
    var qrBrowserUrl by remember { mutableStateOf<String?>(null) }

    // CameraX refs
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecording?.stop() }
            runCatching { analysisExecutor.shutdown() }
        }
    }

    // Clear focus ring after 1.2s
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1200L)
            focusPoint = null
        }
    }

    // Auto-clear status toast pill
    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(2600L)
            statusBanner = null
        }
    }

    // Recording duration clock
    LaunchedEffect(isRecording, isPaused) {
        if (!isRecording) {
            recordSeconds = 0L
            return@LaunchedEffect
        }
        while (isRecording) {
            delay(1000L)
            if (!isPaused) recordSeconds += 1L
        }
    }

    // Rebind CameraX whenever mode, lens, or permissions change
    LaunchedEffect(hasCameraPerm, mode, useFrontLens, previewViewRef) {
        val pv = previewViewRef ?: return@LaunchedEffect
        if (!hasCameraPerm) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                provider.unbindAll()

                val selector = if (useFrontLens && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = pv.surfaceProvider
                }

                val camera = when (mode) {
                    CameraCaptureMode.VIDEO -> {
                        val recorder = Recorder.Builder()
                            .setQualitySelector(QualitySelector.from(Quality.HIGHEST))
                            .build()
                        val vc = VideoCapture.withOutput(recorder)
                        videoCaptureRef = vc
                        imageCaptureRef = null
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, vc)
                    }
                    CameraCaptureMode.QR_SCAN -> {
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        var lastDecodeMs = 0L
                        analysis.setAnalyzer(analysisExecutor) { proxy ->
                            val now = System.currentTimeMillis()
                            if (now - lastDecodeMs >= 260L) {
                                lastDecodeMs = now
                                val plane = proxy.planes.firstOrNull()
                                if (plane != null) {
                                    val buf = plane.buffer
                                    val bytes = ByteArray(buf.remaining())
                                    buf.get(bytes)
                                    val decoded = CameraHelpers.decodeQrFromYPlane(bytes, proxy.width, proxy.height)
                                    if (!decoded.isNullOrBlank()) {
                                        pv.post { scannedQr = decoded }
                                    }
                                }
                            }
                            proxy.close()
                        }
                        imageCaptureRef = null
                        videoCaptureRef = null
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    }
                    else -> {
                        val ic = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .setFlashMode(
                                when (flashSetting) {
                                    CameraFlashSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
                                    CameraFlashSetting.ON -> ImageCapture.FLASH_MODE_ON
                                    CameraFlashSetting.OFF -> ImageCapture.FLASH_MODE_OFF
                                }
                            )
                            .build()
                        imageCaptureRef = ic
                        videoCaptureRef = null
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, ic)
                    }
                }

                cameraRef = camera
                val zs = camera.cameraInfo.zoomState.value
                minZoom = zs?.minZoomRatio ?: 1.0f
                maxZoom = zs?.maxZoomRatio ?: 4.0f
                currentZoom = zs?.zoomRatio ?: 1.0f
                val expState = camera.cameraInfo.exposureState
                if (expState.isExposureCompensationSupported) {
                    exposureRange = expState.exposureCompensationRange.lower..expState.exposureCompensationRange.upper
                    exposureIndex = expState.exposureCompensationIndex
                }
                if (torchEnabled && camera.cameraInfo.hasFlashUnit()) {
                    camera.cameraControl.enableTorch(true)
                }
            }.onFailure { err ->
                statusBanner = "Camera error: ${err.message ?: "unavailable"}"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Sync flash mode live
    LaunchedEffect(flashSetting, imageCaptureRef) {
        imageCaptureRef?.flashMode = when (flashSetting) {
            CameraFlashSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
            CameraFlashSetting.ON -> ImageCapture.FLASH_MODE_ON
            CameraFlashSetting.OFF -> ImageCapture.FLASH_MODE_OFF
        }
    }

    fun executePhotoCapture() {
        val ic = imageCaptureRef ?: return
        if (isCapturing) return
        isCapturing = true
        shutterFlash = true
        scope.launch {
            delay(110L)
            shutterFlash = false
        }

        val executor = ContextCompat.getMainExecutor(context)

        // 1. Ask Emma AI OR external app capture -> capture to temp file first
        if (mode == CameraCaptureMode.ASK_EMMA || intentKind == CameraIntentKind.EXTERNAL_IMAGE_CAPTURE) {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val tempFile = File(dir, CameraHelpers.buildMediaFilename("EMMA_CAP", "jpg"))
            val outOpts = ImageCapture.OutputFileOptions.Builder(tempFile).build()
            ic.takePicture(outOpts, executor, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    if (mode == CameraCaptureMode.ASK_EMMA) {
                        val contentUri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            tempFile
                        )
                        onAskEmmaWithImage(contentUri, tempFile.name)
                    } else {
                        reviewExternalFile = tempFile
                        reviewExternalBitmap = runCatching {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            BitmapFactory.decodeFile(tempFile.absolutePath, opts)
                        }.getOrNull()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    statusBanner = "Capture failed: ${exception.message}"
                }
            })
            return
        }

        // 2. Normal Photo Mode -> save directly into MediaStore (Pictures/Emma Camera)
        val fileName = CameraHelpers.buildMediaFilename("IMG_EMMA", "jpg")
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Olvie Camera")
            }
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ).build()

        ic.takePicture(outputOptions, executor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                isCapturing = false
                lastCapturedUri = output.savedUri
                statusBanner = "Saved to Pictures/Olvie Camera"
            }

            override fun onError(exception: ImageCaptureException) {
                isCapturing = false
                statusBanner = "Could not save photo: ${exception.message}"
            }
        })
    }

    fun toggleVideoRecording() {
        val vc = videoCaptureRef ?: return
        val existing = activeRecording
        if (existing != null) {
            existing.stop()
            activeRecording = null
            isRecording = false
            isPaused = false
            return
        }

        val fileName = CameraHelpers.buildMediaFilename("VID_EMMA", "mp4")
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Olvie Camera")
            }
        }
        val mediaStoreOut = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()

        var pending = vc.output.prepareRecording(context, mediaStoreOut)
        if (hasAudioPerm) {
            pending = pending.withAudioEnabled()
        }
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    isRecording = true
                    isPaused = false
                    recordSeconds = 0L
                }
                is VideoRecordEvent.Pause -> isPaused = true
                is VideoRecordEvent.Resume -> isPaused = false
                is VideoRecordEvent.Finalize -> {
                    isRecording = false
                    isPaused = false
                    activeRecording = null
                    if (!event.hasError()) {
                        val savedUri = event.outputResults.outputUri
                        lastCapturedUri = savedUri
                        if (intentKind == CameraIntentKind.EXTERNAL_VIDEO_CAPTURE) {
                            onReturnExternalVideo(savedUri)
                        } else {
                            statusBanner = "Video saved to Movies/Olvie Camera"
                        }
                    } else {
                        statusBanner = "Video recording stopped (${event.error})"
                    }
                }
            }
        }
    }

    fun triggerShutter() {
        if (!hasCameraPerm) {
            permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            return
        }
        if (mode == CameraCaptureMode.VIDEO) {
            toggleVideoRecording()
            return
        }
        if (mode == CameraCaptureMode.QR_SCAN) return
        if (countdownSec > 0) return

        if (timerOption.seconds > 0) {
            scope.launch {
                for (t in timerOption.seconds downTo 1) {
                    countdownSec = t
                    delay(1000L)
                }
                countdownSec = 0
                executePhotoCapture()
            }
        } else {
            executePhotoCapture()
        }
    }

    // Physical volume shutter button trigger
    LaunchedEffect(volumeShutterNonce) {
        if (volumeShutterNonce > 0 && reviewExternalFile == null) {
            triggerShutter()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (!hasCameraPerm) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.CameraAlt, null, tint = EmmaColors.Amber, modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(14.dp))
                Text("Olvie Camera needs Camera permission", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Allow Camera & Microphone access so Olvie Camera can take full-resolution photos, record HD video, scan QR codes, and answer visual AI questions.",
                    color = EmmaColors.TextSecondary,
                    fontSize = 13.5.sp
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) },
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                ) {
                    Text("Grant Camera Access", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onClose) {
                    Text("Close", color = Color.White)
                }
            }
            return@Box
        }

        // Full-bleed CameraX Preview with pinch-to-zoom & tap-to-focus
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        val cam = cameraRef ?: return@detectTransformGestures
                        val next = (currentZoom * zoomChange).coerceIn(minZoom, maxZoom)
                        currentZoom = next
                        cam.cameraControl.setZoomRatio(next)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pv = previewViewRef ?: return@detectTapGestures
                        val cam = cameraRef ?: return@detectTapGestures
                        focusPoint = offset
                        val pt = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(pt)
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()
                        cam.cameraControl.startFocusAndMetering(action)
                    }
                },
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    previewViewRef = this
                }
            }
        )

        // Rule-of-thirds grid overlay
        if (showGrid && mode != CameraCaptureMode.QR_SCAN) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Color.White.copy(alpha = 0.22f)
                val w = size.width
                val h = size.height
                drawLine(c, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.5f)
                drawLine(c, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1.5f)
                drawLine(c, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.5f)
                drawLine(c, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1.5f)
            }
        }

        // QR Reticle overlay
        if (mode == CameraCaptureMode.QR_SCAN) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(230.dp)
                    .border(2.5.dp, EmmaColors.Teal, RoundedCornerShape(22.dp))
            )
        }

        // Tap-to-focus ring
        focusPoint?.let { pt ->
            val halfPx = with(density) { 32.dp.toPx() }
            Box(
                modifier = Modifier
                    .offset { IntOffset((pt.x - halfPx).roundToInt(), (pt.y - halfPx).roundToInt()) }
                    .size(64.dp)
                    .border(2.dp, EmmaColors.Amber, CircleShape)
            )
        }

        // Shutter blink flash
        if (shutterFlash) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
        }

        // Self-timer big countdown
        if (countdownSec > 0) {
            Box(modifier = Modifier.align(Alignment.Center)) {
                Text(
                    text = countdownSec.toString(),
                    color = EmmaColors.Amber,
                    fontSize = 92.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Top Bar Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.48f))
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, "Close camera", tint = Color.White)
                }

                // Flash / Torch
                IconButton(onClick = {
                    if (mode == CameraCaptureMode.VIDEO || mode == CameraCaptureMode.QR_SCAN) {
                        val nextTorch = !torchEnabled
                        torchEnabled = nextTorch
                        cameraRef?.cameraControl?.enableTorch(nextTorch)
                    } else {
                        flashSetting = when (flashSetting) {
                            CameraFlashSetting.AUTO -> CameraFlashSetting.ON
                            CameraFlashSetting.ON -> CameraFlashSetting.OFF
                            CameraFlashSetting.OFF -> CameraFlashSetting.AUTO
                        }
                    }
                }) {
                    val flashIcon = when {
                        (mode == CameraCaptureMode.VIDEO || mode == CameraCaptureMode.QR_SCAN) && torchEnabled -> Icons.Rounded.FlashOn
                        mode == CameraCaptureMode.VIDEO || mode == CameraCaptureMode.QR_SCAN -> Icons.Rounded.FlashOff
                        flashSetting == CameraFlashSetting.AUTO -> Icons.Rounded.FlashAuto
                        flashSetting == CameraFlashSetting.ON -> Icons.Rounded.FlashOn
                        else -> Icons.Rounded.FlashOff
                    }
                    val tint = if (torchEnabled || flashSetting == CameraFlashSetting.ON) EmmaColors.Amber else Color.White
                    Icon(flashIcon, "Flash", tint = tint)
                }

                // Timer (Photo / Ask Emma)
                if (mode == CameraCaptureMode.PHOTO || mode == CameraCaptureMode.ASK_EMMA) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (timerOption != CameraTimerOption.OFF) EmmaColors.Orange.copy(alpha = 0.25f) else Color.Transparent,
                        onClick = { timerOption = timerOption.next() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Timer,
                                "Timer",
                                tint = if (timerOption != CameraTimerOption.OFF) EmmaColors.Amber else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            if (timerOption != CameraTimerOption.OFF) {
                                Spacer(Modifier.width(3.dp))
                                Text(timerOption.label, color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Grid toggle
                IconButton(onClick = { showGrid = !showGrid }) {
                    Icon(
                        if (showGrid) Icons.Rounded.GridOn else Icons.Rounded.GridOff,
                        "Grid",
                        tint = if (showGrid) EmmaColors.Amber else Color.White
                    )
                }

                // Exposure slider toggle
                IconButton(onClick = { showExposureSlider = !showExposureSlider }) {
                    Icon(
                        Icons.Rounded.Exposure,
                        "Exposure",
                        tint = if (showExposureSlider || exposureIndex != 0) EmmaColors.Amber else Color.White
                    )
                }
            }

            if (isRecording) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFEF4444)))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = (if (isPaused) "PAUSED · " else "REC · ") + CameraHelpers.formatRecordingDuration(recordSeconds),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (showExposureSlider && exposureRange.first < exposureRange.last) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("EV", color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = exposureIndex.toFloat(),
                        onValueChange = { v ->
                            val idx = v.roundToInt().coerceIn(exposureRange.first, exposureRange.last)
                            exposureIndex = idx
                            cameraRef?.cameraControl?.setExposureCompensationIndex(idx)
                        },
                        valueRange = exposureRange.first.toFloat()..exposureRange.last.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = EmmaColors.Amber, activeTrackColor = EmmaColors.Orange),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Floating Status Pill
        statusBanner?.let { msg ->
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 62.dp)
            ) {
                Text(
                    text = msg,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Live QR Scan Result Card
        if (mode == CameraCaptureMode.QR_SCAN && scannedQr != null) {
            val payload = scannedQr!!
            val kind = CameraHelpers.classifyQrPayload(payload)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = EmmaColors.Surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, EmmaColors.Teal),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 156.dp)
                    .fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.QrCodeScanner, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scanned ${kind.name}", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { scannedQr = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, "Dismiss", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(payload, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (kind == QrPayloadKind.URL) {
                            Button(
                                onClick = { qrBrowserUrl = payload },
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Teal, contentColor = EmmaColors.OnAccent),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("QR Scan", payload))
                                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = EmmaColors.TextPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy", color = EmmaColors.TextPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                ScreenContextHolder.setSharedPayload(SharedPayload(text = "I scanned this QR/barcode: $payload"))
                                context.startActivity(
                                    Intent(context, MainActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                        putExtra(MainActivity.EXTRA_HAS_SHARED_PAYLOAD, true)
                                    }
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Olvie", color = EmmaColors.Amber, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Bottom Deck: Zoom Chips + Mode Selector + Gallery / Shutter / Flip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.62f))
                .navigationBarsPadding()
                .padding(top = 8.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Hardware Zoom Stops
            val stops = remember(minZoom, maxZoom) { CameraHelpers.computeZoomStops(minZoom, maxZoom) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stops.forEach { z ->
                    val active = kotlin.math.abs(currentZoom - z) < 0.25f
                    Surface(
                        shape = CircleShape,
                        color = if (active) EmmaColors.Orange else Color.White.copy(alpha = 0.16f),
                        onClick = {
                            currentZoom = z
                            cameraRef?.cameraControl?.setZoomRatio(z)
                        }
                    ) {
                        Text(
                            text = CameraHelpers.formatZoomLabel(z),
                            color = if (active) EmmaColors.OnAccent else Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Mode Tabs (locked to Photo/Video if external caller requested a specific capture)
            val availableModes = when (intentKind) {
                CameraIntentKind.EXTERNAL_IMAGE_CAPTURE -> listOf(CameraCaptureMode.PHOTO)
                CameraIntentKind.EXTERNAL_VIDEO_CAPTURE -> listOf(CameraCaptureMode.VIDEO)
                else -> CameraCaptureMode.entries
            }
            if (availableModes.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableModes.forEach { m ->
                        val sel = mode == m
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (sel) EmmaColors.Orange.copy(alpha = 0.28f) else Color.Transparent,
                            border = if (sel) BorderStroke(1.dp, EmmaColors.Amber) else null,
                            onClick = {
                                if (!isRecording) {
                                    mode = m
                                    scannedQr = null
                                }
                            }
                        ) {
                            Text(
                                text = m.label,
                                color = if (sel) EmmaColors.Amber else Color.White.copy(alpha = 0.78f),
                                fontSize = 12.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            // Main Shutter Row
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Gallery thumbnail (opens Emma Files Images) or Pause during Video
                if (isRecording) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.2f),
                        onClick = {
                            if (isPaused) activeRecording?.resume() else activeRecording?.pause()
                        },
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (isPaused) "Resume" else "Pause",
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.45f)),
                        onClick = onOpenEmmaFilesGallery,
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (lastCapturedUri != null) {
                                AsyncImage(
                                    model = lastCapturedUri,
                                    contentDescription = "Recent capture",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Rounded.Folder, "Olvie Files", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }

                // Center: Shutter / Record / Ask Emma Button
                val ringColor = when {
                    mode == CameraCaptureMode.VIDEO -> Color(0xFFEF4444)
                    mode == CameraCaptureMode.ASK_EMMA -> EmmaColors.Teal
                    else -> Color.White
                }
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, ringColor, CircleShape)
                        .clickable(enabled = mode != CameraCaptureMode.QR_SCAN) { triggerShutter() }
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        mode == CameraCaptureMode.VIDEO && isRecording -> {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFEF4444)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Stop, "Stop recording", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                        mode == CameraCaptureMode.VIDEO -> {
                            Box(
                                modifier = Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFFEF4444)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Videocam, "Record video", tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                        }
                        mode == CameraCaptureMode.ASK_EMMA -> {
                            Box(
                                modifier = Modifier.fillMaxSize().clip(CircleShape).background(EmmaColors.Teal),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, "Snap for Olvie AI", tint = EmmaColors.OnAccent, modifier = Modifier.size(28.dp))
                            }
                        }
                        mode == CameraCaptureMode.QR_SCAN -> {
                            Box(
                                modifier = Modifier.fillMaxSize().clip(CircleShape).background(EmmaColors.SurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, "Scanning QR", tint = EmmaColors.Teal, modifier = Modifier.size(26.dp))
                            }
                        }
                        else -> {
                            Box(modifier = Modifier.fillMaxSize().clip(CircleShape).background(Color.White))
                        }
                    }
                }

                // Right: Flip Camera
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f),
                    onClick = { if (!isRecording) useFrontLens = !useFrontLens },
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Cameraswitch, "Flip camera", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        // External IMAGE_CAPTURE Review Overlay (Confirm / Retake)
        reviewExternalFile?.let { file ->
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                reviewExternalBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Captured photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching { file.delete() }
                            reviewExternalFile = null
                            reviewExternalBitmap = null
                        },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Rounded.Refresh, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retake", color = Color.White)
                    }
                    Button(
                        onClick = {
                            if (callerOutputUri != null) {
                                runCatching {
                                    context.contentResolver.openOutputStream(callerOutputUri)?.use { out ->
                                        file.inputStream().use { input -> input.copyTo(out) }
                                    }
                                }
                                onReturnExternalPhoto(callerOutputUri, null)
                            } else {
                                val thumb = runCatching {
                                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                                    BitmapFactory.decodeFile(file.absolutePath, opts)
                                }.getOrNull()
                                onReturnExternalPhoto(null, thumb)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                    ) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Use Photo", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Open scanned QR URL in Emma Secure Browser
        qrBrowserUrl?.let { target ->
            SecureBrowserDialog(
                title = "Scanned Link",
                initialUrl = target,
                secureBrowserEnabled = storage.isSecureBrowserEnabled(),
                antiFingerprinting = storage.isSecureBrowserAntiFingerprint(),
                blockTrackers = storage.isSecureBrowserBlockTrackers(),
                trustedDomains = storage.getSecureBrowserTrustedDomains(),
                onDismiss = { qrBrowserUrl = null }
            )
        }
    }
}
