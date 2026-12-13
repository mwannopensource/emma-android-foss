package com.wannlabs.emma.search

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.PixelCopy
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.wannlabs.emma.accessibility.EmmaAccessibilityService
import com.wannlabs.emma.api.StreamEvent
import com.wannlabs.emma.assistant.AssistantOverlayActivity
import com.wannlabs.emma.assistant.ScreenContextHolder
import com.wannlabs.emma.assistant.ScreenTextBlock
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Full-screen "Olvie Circle to Search & Copy" overlay replacing Google's Circle to Search.
 * Triggered by:
 * - Touch & hold bottom navigation pill / Home button (Default Digital Assistant gesture)
 * - 1-tap "Circle Search" button inside Emma Control Center or Floating Taskbar
 *
 * Draw a circle/box over anything on screen to ask Emma Vision AI, extract/copy text,
 * translate, search the web, or share the exact cropped selection.
 */
class EmmaCircleSearchActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = EmmaApp.containerOf(this)

        setContent {
            EmmaTheme {
                CircleSearchScreen(
                    container = container,
                    onCopyText = { text ->
                        val cm = getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("Olvie Screen Copy", text))
                        Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    },
                    onOpenWebSearch = { q ->
                        runCatching {
                            startActivity(
                                Intent(this, EmmaSearchActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    action = Intent.ACTION_WEB_SEARCH
                                    putExtra(android.app.SearchManager.QUERY, q)
                                }
                            )
                        }
                        finish()
                    },
                    onOpenAssistantVoice = { autoListen ->
                        runCatching {
                            startActivity(
                                Intent(this, AssistantOverlayActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    putExtra(AssistantOverlayActivity.EXTRA_FROM_ASSIST, true)
                                    putExtra(AssistantOverlayActivity.EXTRA_AUTO_LISTEN, autoListen)
                                }
                            )
                        }
                        finish()
                    },
                    onShareBitmap = { bmp ->
                        runCatching {
                            val dir = File(cacheDir, "camera").apply { mkdirs() }
                            val file = File(dir, "emma_circle_${System.currentTimeMillis()}.jpg")
                            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            val uri: Uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "image/jpeg"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(share, "Share cropped selection"))
                        }
                    },
                    onOpenAccessibilitySettings = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    onOpenAssistantSettings = {
                        val launched = runCatching {
                            startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            true
                        }.getOrDefault(false)
                        if (!launched) {
                            runCatching {
                                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    companion object {
        const val EXTRA_FROM_ASSIST = "extra_from_assist"

        /**
         * Captures the current Activity window instantly via PixelCopy (works even without
         * Accessibility Service!) and opens Emma Circle to Search & OCR.
         */
        fun launchFromActivity(activity: Activity) {
            val svc = EmmaAccessibilityService.instance
            if (svc != null) {
                launchFromLiveScreen(activity.applicationContext)
                return
            }
            val decor = activity.window?.decorView
            val w = decor?.width ?: 0
            val h = decor?.height ?: 0
            if (w > 10 && h > 10) {
                val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull()
                if (bmp != null) {
                    runCatching {
                        PixelCopy.request(
                            activity.window,
                            bmp,
                            { result ->
                                if (result == PixelCopy.SUCCESS) {
                                    ScreenContextHolder.attachScreenshot(activity.applicationContext, bmp)
                                }
                                startActivityDirect(activity.applicationContext)
                            },
                            Handler(Looper.getMainLooper())
                        )
                        return
                    }
                }
            }
            startActivityDirect(activity.applicationContext)
        }

        /**
         * Captures the current screen via EmmaAccessibilityService (if enabled) before opening
         * Circle to Search, or opens directly with any existing ScreenContextHolder snapshot.
         */
        fun launchFromLiveScreen(context: Context) {
            val svc = EmmaAccessibilityService.instance
            if (svc != null) {
                runCatching { ScreenContextHolder.updateScreenContext(svc.captureLiveScreenContext()) }
                svc.captureScreenBitmap { bmp ->
                    if (bmp != null) {
                        ScreenContextHolder.attachScreenshot(context, bmp)
                    }
                    startActivityDirect(context)
                }
            } else {
                startActivityDirect(context)
            }
        }

        private fun startActivityDirect(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(context, EmmaCircleSearchActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CircleSearchScreen(
    container: com.wannlabs.emma.core.AppContainer,
    onCopyText: (String) -> Unit,
    onOpenWebSearch: (String) -> Unit,
    onOpenAssistantVoice: (Boolean) -> Unit,
    onShareBitmap: (Bitmap) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAssistantSettings: () -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenCtx by ScreenContextHolder.screenContext.collectAsState()
    val textBlocks by ScreenContextHolder.screenTextBlocks.collectAsState()

    var screenshotBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var mode by remember { mutableStateOf("circle") } // "circle" or "copy"
    val strokePoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    var selectedRect by remember { mutableStateOf<NormalizedRect?>(null) }
    var croppedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedText by remember { mutableStateOf("") }

    var aiLoading by remember { mutableStateOf(false) }
    var aiAnswer by remember { mutableStateOf("") }
    var aiStatus by remember { mutableStateOf("") }

    // Load screenshot bitmap reactively when VoiceInteractionSession delivers it (may arrive ~150ms after onShow)
    LaunchedEffect(screenCtx?.screenshotPath) {
        val path = screenCtx?.screenshotPath ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
        if (loaded != null) screenshotBitmap = loaded
    }

    fun askEmmaOnSelection(promptPrefix: String) {
        if (aiLoading) return
        if (!container.authRepository.isSignedIn()) {
            aiAnswer = "Sign in to Olvie to analyze images and screen selections with Olvie Vision AI."
            return
        }
        aiLoading = true
        aiAnswer = ""
        aiStatus = "Uploading selection to Olvie Vision…"
        scope.launch {
            try {
                val attachments = mutableListOf<String>()
                val targetBmp = croppedBitmap ?: screenshotBitmap
                if (targetBmp != null) {
                    val jpegBytes = withContext(Dispatchers.IO) {
                        val baos = ByteArrayOutputStream()
                        targetBmp.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                        baos.toByteArray()
                    }
                    val up = container.chatClient.uploadAttachment("circle_crop.jpg", "image/jpeg", jpegBytes)
                    up.getOrNull()?.ref?.takeIf { it.isNotBlank() }?.let { attachments.add(it) }
                }

                aiStatus = "Olvie is analyzing…"
                val convId = container.storage.getActiveConversationId()
                    ?: container.chatClient.createConversation().getOrNull()?.id
                if (convId.isNullOrBlank()) {
                    aiAnswer = "Could not connect to Olvie chat right now."
                    aiLoading = false
                    return@launch
                }
                val fullPrompt = buildString {
                    append(promptPrefix)
                    if (selectedText.isNotBlank()) {
                        append("\n\nText detected inside selection:\n")
                        append(selectedText.take(1200))
                    } else if (!screenCtx?.extractedText.isNullOrBlank() && attachments.isEmpty()) {
                        append("\n\nVisible screen text:\n")
                        append(screenCtx?.extractedText.orEmpty().take(1200))
                    }
                }
                container.chatClient.streamMessage(
                    convId = convId,
                    text = fullPrompt,
                    attachments = attachments,
                    model = container.storage.getSelectedModel(),
                    lang = container.storage.getLanguage()
                ) { ev ->
                    when (ev) {
                        is StreamEvent.Delta -> aiAnswer += ev.text
                        is StreamEvent.Step -> aiStatus = ev.text
                        is StreamEvent.Notice -> aiStatus = ev.text
                        is StreamEvent.Error -> aiAnswer = ev.message
                        else -> Unit
                    }
                }
            } catch (t: Throwable) {
                aiAnswer = t.message ?: "Olvie analysis failed."
            } finally {
                aiLoading = false
                aiStatus = ""
            }
        }
    }

    fun finalizeCircle() {
        val rect = CircleSearchHelper.computeSelectionRect(
            points = strokePoints.toList(),
            canvasWidth = canvasSize.width.toFloat(),
            canvasHeight = canvasSize.height.toFloat()
        )
        selectedRect = rect
        if (rect == null) {
            croppedBitmap = null
            selectedText = ""
            return
        }
        val bmp = screenshotBitmap
        if (bmp != null) {
            val bounds = CircleSearchHelper.toPixelCropBounds(rect, bmp.width, bmp.height)
            croppedBitmap = runCatching {
                Bitmap.createBitmap(bmp, bounds[0], bounds[1], bounds[2], bounds[3])
            }.getOrNull()
        }
        val dm = container.let {
            val ctx = screenshotBitmap
            (ctx?.width ?: canvasSize.width) to (ctx?.height ?: canvasSize.height)
        }
        val overlapping = CircleSearchHelper.findTextBlocksInRect(
            blocks = textBlocks,
            rect = rect,
            screenWidth = dm.first.coerceAtLeast(canvasSize.width),
            screenHeight = dm.second.coerceAtLeast(canvasSize.height)
        )
        selectedText = CircleSearchHelper.mergeSelectedTexts(overlapping)
        aiAnswer = ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE0B0C10))
            .onSizeChanged { canvasSize = it }
    ) {
        // 1. Frozen live screenshot backdrop
        screenshotBitmap?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Captured screen",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle dark scrim so glowing Ember selection pops cleanly
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.24f)))
        }

        // 2. Signature Ember/Teal glowing frame around the screen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = 3.dp,
                    brush = Brush.linearGradient(listOf(EmmaColors.Orange, EmmaColors.Amber, EmmaColors.Teal)),
                    shape = androidx.compose.ui.graphics.RectangleShape
                )
        )

        // 3. Interactive Canvas Layer (Circle / Highlight mode)
        if (mode == "circle") {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                strokePoints.clear()
                                strokePoints.add(offset.x to offset.y)
                                selectedRect = null
                                aiAnswer = ""
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                strokePoints.add(change.position.x to change.position.y)
                            },
                            onDragEnd = { finalizeCircle() },
                            onDragCancel = { finalizeCircle() }
                        )
                    }
            ) {
                if (strokePoints.size >= 2) {
                    val path = Path().apply {
                        moveTo(strokePoints[0].first, strokePoints[0].second)
                        for (i in 1 until strokePoints.size) {
                            lineTo(strokePoints[i].first, strokePoints[i].second)
                        }
                    }
                    drawPath(
                        path = path,
                        brush = Brush.linearGradient(listOf(EmmaColors.Orange, EmmaColors.Amber, EmmaColors.Teal)),
                        style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                selectedRect?.let { r ->
                    val l = r.left * size.width
                    val t = r.top * size.height
                    val w = r.width * size.width
                    val h = r.height * size.height
                    drawRoundRect(
                        color = EmmaColors.Amber.copy(alpha = 0.14f),
                        topLeft = Offset(l, t),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(24f, 24f)
                    )
                    drawRoundRect(
                        brush = Brush.linearGradient(listOf(EmmaColors.Orange, EmmaColors.Teal)),
                        topLeft = Offset(l, t),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(24f, 24f),
                        style = Stroke(width = 5f)
                    )
                }
            }
        } else {
            // 4. Copy Text Mode: tappable overlay badges on EVERY detected text block on screen!
            Box(modifier = Modifier.fillMaxSize()) {
                val screenW = (screenshotBitmap?.width ?: canvasSize.width).coerceAtLeast(1).toFloat()
                val screenH = (screenshotBitmap?.height ?: canvasSize.height).coerceAtLeast(1).toFloat()
                textBlocks.forEach { block ->
                    val x = ((block.left / screenW) * canvasSize.width).toInt().coerceIn(0, (canvasSize.width - 40).coerceAtLeast(0))
                    val y = ((block.top / screenH) * canvasSize.height).toInt().coerceIn(0, (canvasSize.height - 40).coerceAtLeast(0))
                    val wDp = with(density) { (((block.right - block.left) / screenW) * canvasSize.width).coerceAtLeast(48f).toDp() }
                    val hDp = with(density) { (((block.bottom - block.top) / screenH) * canvasSize.height).coerceAtLeast(24f).toDp() }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x, y) }
                            .size(width = wDp, height = hDp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(EmmaColors.Amber.copy(alpha = 0.25f))
                            .border(1.dp, EmmaColors.Amber, RoundedCornerShape(6.dp))
                            .clickable {
                                selectedText = block.text
                                onCopyText(block.text)
                            }
                    )
                }
            }
        }

        // 5. Top Floating Mode Bar (Circle | Copy Text | Close)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xE6141210),
                border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.55f))
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        Triple("circle", "Circle", Icons.Rounded.Draw),
                        Triple("copy", "Copy Text", Icons.Rounded.TextFields)
                    ).forEach { (key, label, icon) ->
                        val sel = mode == key
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (sel) EmmaColors.Orange else Color.Transparent,
                            onClick = { mode = key }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(icon, null, tint = if (sel) EmmaColors.OnAccent else EmmaColors.TextPrimary, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(label, color = if (sel) EmmaColors.OnAccent else EmmaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (textBlocks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xE6141210),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.5f)),
                    onClick = {
                        val all = CircleSearchHelper.mergeSelectedTexts(textBlocks)
                        if (all.isNotBlank()) onCopyText(all)
                    }
                ) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ContentCopy, null, tint = EmmaColors.Teal, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy All", color = EmmaColors.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(6.dp))
            }
            Surface(
                shape = CircleShape,
                color = Color(0xE6141210),
                border = BorderStroke(1.dp, EmmaColors.Border),
                onClick = onClose,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextPrimary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // 6. Bottom Interactive Results / Action Sheet + Ask Emma Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (screenshotBitmap == null && textBlocks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xEE181412),
                    border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Enable Full-Screen Capture for Circle & OCR", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Grant Olvie Digital Assistant or Accessibility once so holding down on ANY app captures the screen for Circle to Search & OCR copy.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.5.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenAssistantSettings,
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Default Assistant", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = onOpenAccessibilitySettings,
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Teal, contentColor = EmmaColors.OnAccent),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Screen Capture", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (selectedRect != null || selectedText.isNotBlank() || aiLoading || aiAnswer.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color(0xF5151311),
                    border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .padding(14.dp)
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (selectedText.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = EmmaColors.SurfaceElevated,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = selectedText,
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 12.5.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircleActionPill(Icons.Rounded.AutoAwesome, "Ask Olvie Vision", EmmaColors.Orange) {
                                askEmmaOnSelection("Identify, explain, and give useful details about this circled part of my screen.")
                            }
                            if (selectedText.isNotBlank()) {
                                CircleActionPill(Icons.Rounded.ContentCopy, "Copy Text", EmmaColors.Teal) {
                                    onCopyText(selectedText)
                                }
                                CircleActionPill(Icons.Rounded.Search, "Search Web", Color(0xFF38BDF8)) {
                                    onOpenWebSearch(selectedText.take(180))
                                }
                            }
                            if (croppedBitmap != null || screenshotBitmap != null) {
                                CircleActionPill(Icons.Rounded.TextFields, "OCR Extract Text", EmmaColors.Teal) {
                                    askEmmaOnSelection("Extract and transcribe all exact visible text from this circled image cleanly (plain text only, no commentary) so I can copy it.")
                                }
                            }
                            CircleActionPill(Icons.Rounded.Translate, "Translate", Color(0xFFA78BFA)) {
                                askEmmaOnSelection("Translate the text in this circled selection into clear English (or French if already English).")
                            }
                            croppedBitmap?.let { crop ->
                                CircleActionPill(Icons.Rounded.Share, "Share Crop", EmmaColors.Amber) {
                                    onShareBitmap(crop)
                                }
                            }
                        }

                        if (aiLoading) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = EmmaColors.Amber, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(aiStatus.ifBlank { "Olvie is analyzing…" }, color = EmmaColors.TextSecondary, fontSize = 12.sp)
                            }
                        }

                        if (aiAnswer.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmmaColors.Surface,
                                border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Olvie Vision", color = EmmaColors.Amber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(
                                            "Copy",
                                            color = EmmaColors.Teal,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clickable { onCopyText(aiAnswer) }
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(aiAnswer, color = EmmaColors.TextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Emma Bar (always accessible — matches Google Circle to Search pill!)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xF2181512),
                border = BorderStroke(1.2.dp, EmmaColors.Orange.copy(alpha = 0.65f)),
                onClick = { onOpenAssistantVoice(false) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (mode == "circle") "Circle anything above, or tap to ask Olvie…" else "Tap any highlighted text to copy, or ask Olvie…",
                        color = EmmaColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onOpenAssistantVoice(true) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Mic, "Voice Ask Olvie", tint = EmmaColors.Amber, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CircleActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, color = EmmaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
