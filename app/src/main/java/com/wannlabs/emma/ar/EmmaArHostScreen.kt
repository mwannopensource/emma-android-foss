package com.wannlabs.emma.ar

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wannlabs.emma.ui.theme.EmmaColors
import java.util.concurrent.Executors

/**
 * Unified Emma AR Platform host UI shared by:
 * - EmmaArActivity (Phone live camera passthrough + Glasses FOV Simulator)
 * - EmmaProjectedGlassesActivity (Real Android XR optical see-through glasses)
 */
@Composable
fun EmmaArHostScreen(
    controller: ArPlatformController,
    isProjectedDisplay: Boolean,
    hardwareTriggerNonce: Int,
    onRecenterPose: () -> Unit,
    onProjectToGlasses: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by controller.state.collectAsState()

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var lensHubOpen by remember { mutableStateOf(false) }
    var lensHubInitialTab by remember { mutableIntStateOf(0) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var dragAccum by remember { mutableFloatStateOf(0f) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPerm = results[Manifest.permission.CAMERA] ?: hasCameraPerm
        hasMicPerm = results[Manifest.permission.RECORD_AUDIO] ?: hasMicPerm
    }

    LaunchedEffect(Unit) {
        val missing = buildList {
            if (!hasCameraPerm) add(Manifest.permission.CAMERA)
            if (!hasMicPerm) add(Manifest.permission.RECORD_AUDIO)
        }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
        }
    }

    LaunchedEffect(hardwareTriggerNonce) {
        if (hardwareTriggerNonce > 0) {
            controller.triggerActiveLensScan()
        }
    }

    LaunchedEffect(state.statusToast) {
        val msg = state.statusToast
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            controller.clearToast()
        }
    }

    // Bind frame provider to the live PreviewView bitmap
    DisposableEffect(previewViewRef) {
        controller.attachFrameProvider {
            val bmp = previewViewRef?.bitmap ?: return@attachFrameProvider null
            ArFrameAnalyzer.encodeBitmapToJpegBytes(bmp)
        }
        onDispose { controller.attachFrameProvider(null) }
    }

    // Bind CameraX live passthrough + real-time energy/QR analyzer
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(hasCameraPerm, previewViewRef, lifecycleOwner, isProjectedDisplay) {
        var providerRef: ProcessCameraProvider? = null
        if (hasCameraPerm && previewViewRef != null) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    providerRef = provider
                    val preview = Preview.Builder().build().also { p ->
                        p.surfaceProvider = previewViewRef?.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { ia ->
                            ia.setAnalyzer(
                                analysisExecutor,
                                ArFrameAnalyzer(
                                    onLocalEnergySample = controller::onLocalScouterEnergy,
                                    onQrDetected = controller::onQrHint
                                )
                            )
                        }
                    provider.unbindAll()
                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(context))
        }
        onDispose {
            runCatching { providerRef?.unbindAll() }
        }
    }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(state.activeLensId) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                    onDragEnd = {
                        if (dragAccum > 120f) controller.cycleLens(-1)
                        else if (dragAccum < -120f) controller.cycleLens(1)
                        dragAccum = 0f
                    }
                )
            }
            .pointerInput(state.activeLensId) {
                detectTapGestures(
                    onDoubleTap = {
                        if (state.activeLensId == ArLensRegistry.LENS_POKEDEX && state.pokedexEntry != null) {
                            controller.catchCurrentPokemon()
                        } else {
                            controller.triggerActiveLensScan()
                        }
                    }
                )
            }
    ) {
        // 1. Live Camera passthrough (hidden on optical see-through XR glasses where #000000 is transparent)
        if (hasCameraPerm) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        alpha = if (isProjectedDisplay) 0.01f else 1f
                    }.also { previewViewRef = it }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PermissionPromptPlate(
                onGrant = {
                    permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                }
            )
        }

        // 2. Optical waveguide tint, Glasses Simulator FOV border & IMU gaze reticle
        ArOpticsFrameOverlay(
            optics = state.optics,
            simulatorMode = state.glassesSimulatorMode,
            headPose = state.headPose,
            accentOverride = parseHexColorOrDefault(state.activeLens.accentHex),
            isProjectedDisplay = isProjectedDisplay
        )

        // 3. Active AR Mini-App ("Lens") HUD layer
        when (state.activeLensId) {
            ArLensRegistry.LENS_SCOUTER -> ArScouterOverlay(state = state)
            ArLensRegistry.LENS_POKEDEX -> ArPokedexOverlay(
                state = state,
                onCatchEntry = controller::catchCurrentPokemon,
                onOpenDexCollection = {
                    lensHubInitialTab = 2
                    lensHubOpen = true
                }
            )
            ArLensRegistry.LENS_EMMA_VISION -> ArEmmaVisionOverlay(
                state = state,
                onQuickPrompt = { prompt -> controller.triggerActiveLensScan(prompt) },
                onToggleContinuous = controller::toggleContinuousHandsFree
            )
            ArLensRegistry.LENS_OCR_TRANSLATE -> ArOcrTranslateOverlay(
                state = state,
                onSelectLanguage = { lang ->
                    controller.setOcrTargetLanguage(lang)
                    controller.triggerActiveLensScan("Translate visible text into $lang.")
                }
            )
            else -> ArCustomLensOverlay(lens = state.activeLens, state = state)
        }

        // 4. Top telemetry bar + live notification & QR chips
        ArTopTelemetryBar(
            state = state,
            onOpenLensHub = {
                lensHubInitialTab = 0
                lensHubOpen = true
            },
            onRecenterPose = onRecenterPose,
            onDismissQr = controller::dismissQrHint,
            onAskQr = { qr ->
                controller.dismissQrHint()
                controller.selectLens(ArLensRegistry.LENS_EMMA_VISION)
                controller.triggerActiveLensScan("Explain what this QR code is and whether it looks safe: $qr")
            },
            onClose = onClose
        )

        // 5. Floating live captions / scanning wave pill
        ArLiveCaptionsPill(
            voicePhase = state.voicePhase,
            captions = state.liveCaptions,
            scanStatus = state.scanStatusText,
            onTapWave = controller::triggerVoiceTurn,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 104.dp, start = 20.dp, end = 20.dp)
        )

        // 6. Bottom Virtual Temple Gesture Bar & Glasses Simulator controls
        ArSimulatorControlDeck(
            state = state,
            onPrevLens = { controller.cycleLens(-1) },
            onNextLens = { controller.cycleLens(1) },
            onScanTap = { controller.triggerActiveLensScan() },
            onVoiceTap = {
                if (!hasMicPerm) {
                    permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                } else {
                    controller.triggerVoiceTurn()
                }
            },
            onOpenLensHub = {
                lensHubInitialTab = 0
                lensHubOpen = true
            },
            onCycleOptics = controller::cycleOptics,
            onToggleSimFrame = controller::toggleGlassesSimulator,
            onToggleSpeak = controller::toggleSpeakReadouts,
            onProjectToGlasses = onProjectToGlasses,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    if (lensHubOpen) {
        ArPlatformLauncherSheet(
            state = state,
            initialTab = lensHubInitialTab,
            onSelectLens = controller::selectLens,
            onInstallStarter = controller::installStarterOrCustomLens,
            onRemoveLens = controller::removeCustomLens,
            onBuildLensWithEmma = controller::generateCustomLensWithEmma,
            onDismiss = { lensHubOpen = false }
        )
    }
}

@Composable
private fun PermissionPromptPlate(onGrant: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EmmaColors.Background)
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Olvie AR Glasses Mode",
            color = EmmaColors.Amber,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Grant Camera and Microphone access to run the Power Scouter, MonsterDex AR, Olvie Vision, and Custom AR Lenses right on your phone.",
            color = EmmaColors.TextSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onGrant,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = EmmaColors.Orange,
                contentColor = EmmaColors.OnAccent
            )
        ) {
            Text("Enable Camera & Mic", fontWeight = FontWeight.Bold)
        }
    }
}
