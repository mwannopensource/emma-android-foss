package com.wannlabs.emma.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.wannlabs.emma.ui.theme.EmmaColors

@Composable
fun CodeBlockCard(
    codeBlock: MessageBlock.Code,
    onRunCode: (MessageBlock.Code) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF121218),
        border = BorderStroke(1.dp, EmmaColors.Border)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A1A24))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = null,
                    tint = EmmaColors.Amber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = codeBlock.language.uppercase(),
                    color = EmmaColors.Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = EmmaColors.SurfaceElevated,
                    onClick = {
                        copyToClipboard(context, codeBlock.code)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = EmmaColors.TextSecondary, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (codeBlock.runnable) EmmaColors.Orange else EmmaColors.Teal.copy(alpha = 0.22f),
                    onClick = { onRunCode(codeBlock) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (codeBlock.runnable) Icons.Rounded.PlayArrow else Icons.Rounded.Code,
                            contentDescription = if (codeBlock.runnable) "Run" else "View",
                            tint = if (codeBlock.runnable) EmmaColors.OnAccent else EmmaColors.Teal,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (codeBlock.runnable) "Run & Show" else "View",
                            color = if (codeBlock.runnable) EmmaColors.OnAccent else EmmaColors.Teal,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Code preview (capped height so chat stays smooth)
            Text(
                text = codeBlock.code.lines().take(18).joinToString("\n") +
                    if (codeBlock.code.lines().size > 18) "\n… (${codeBlock.code.lines().size} lines)" else "",
                color = Color(0xFFE7E7EE),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp)
            )
        }
    }
}

@Composable
fun WannlabsAppLinkCard(
    card: MessageBlock.AppCard,
    onOpenInApp: (title: String, url: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.45f)),
        onClick = { onOpenInApp(card.app.name, card.url) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.app.name,
                    color = EmmaColors.Amber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = card.label,
                    color = EmmaColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = card.app.subtitle,
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = EmmaColors.Orange
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Open", color = EmmaColors.OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = EmmaColors.OnAccent, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/**
 * Full-screen interactive Live Code Runner & Previewer dialog powered by Android WebView.
 * Supports HTML/CSS/JS/SVG execution with live console capture and Preview / Code / Console tabs.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CodeRunnerDialog(
    codeBlock: MessageBlock.Code,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(if (codeBlock.runnable) 0 else 1) } // 0=Preview, 1=Code, 2=Console
    var runKey by remember { mutableIntStateOf(0) }
    val consoleLogs = remember { mutableStateListOf<String>() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = EmmaColors.Background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = EmmaColors.Amber)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Olvie Code Runner · ${codeBlock.language.uppercase()}",
                        color = EmmaColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (codeBlock.runnable) {
                        IconButton(onClick = {
                            consoleLogs.clear()
                            runKey++
                        }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Re-run", tint = EmmaColors.Amber)
                        }
                    }
                    IconButton(onClick = { copyToClipboard(context, codeBlock.code) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = EmmaColors.TextSecondary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = EmmaColors.TextPrimary)
                    }
                }

                // Tab bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Surface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (codeBlock.runnable) {
                        TabPill("Preview", selected = activeTab == 0) { activeTab = 0 }
                    }
                    TabPill("Code", selected = activeTab == 1) { activeTab = 1 }
                    if (codeBlock.runnable) {
                        TabPill("Console (${consoleLogs.size})", selected = activeTab == 2) { activeTab = 2 }
                    }
                }

                // Content
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        0 -> {
                            val html = remember(codeBlock, runKey) {
                                ArtifactParser.buildRunnableHtml(codeBlock.language, codeBlock.code)
                            }
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = false
                                        settings.allowFileAccess = false
                                        settings.allowContentAccess = false
                                        settings.builtInZoomControls = true
                                        settings.displayZoomControls = false
                                        settings.loadWithOverviewMode = true
                                        settings.useWideViewPort = true
                                        webChromeClient = WebChromeClient()
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: android.webkit.WebResourceRequest?
                                            ): Boolean = true
                                        }
                                        addJavascriptInterface(
                                            object {
                                                @JavascriptInterface
                                                fun log(level: String, message: String) {
                                                    post { consoleLogs.add("[${level.uppercase()}] $message") }
                                                }
                                            },
                                            "EmmaConsole"
                                        )
                                        // Isolated non-routable origin so previewed code never shares cookies/localStorage with Wannlabs origins
                                        loadDataWithBaseURL("https://preview.emma.invalid/", html, "text/html", "UTF-8", null)
                                    }
                                },
                                update = { wv ->
                                    if (wv.tag != runKey) {
                                        wv.tag = runKey
                                        wv.loadDataWithBaseURL("https://preview.emma.invalid/", html, "text/html", "UTF-8", null)
                                    }
                                }
                            )
                        }
                        1 -> {
                            Text(
                                text = codeBlock.code,
                                color = Color(0xFFEEEEF5),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(14.dp)
                            )
                        }
                        2 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (consoleLogs.isEmpty()) {
                                    Text("No console output yet.", color = EmmaColors.TextSecondary, fontSize = 13.sp)
                                } else {
                                    consoleLogs.forEach { line ->
                                        Text(
                                            text = line,
                                            color = if (line.startsWith("[ERROR]")) EmmaColors.Danger else EmmaColors.Teal,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp
                                        )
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

/**
 * In-app Wannlabs & Secure Browser Viewer:
 * - Wannlabs apps open in Trusted First-Party mode with SSO.
 * - External third-party sites open in Anti-Fingerprinting Secure Browser mode.
 */
@Composable
fun WannlabsAppWebDialog(
    title: String,
    url: String,
    secureBrowserEnabled: Boolean = true,
    antiFingerprinting: Boolean = true,
    blockTrackers: Boolean = true,
    trustedDomains: List<String> = emptyList(),
    onDismiss: () -> Unit
) {
    androidx.compose.runtime.key(title, url) {
        SecureBrowserDialog(
            title = title,
            initialUrl = url,
            secureBrowserEnabled = secureBrowserEnabled,
            antiFingerprinting = antiFingerprinting,
            blockTrackers = blockTrackers,
            trustedDomains = trustedDomains,
            appMode = com.wannlabs.emma.auth.WannlabsWebViewSso.isEligibleSsoTarget(url),
            onDismiss = onDismiss
        )
    }
}

@Composable
fun ImagePreviewDialog(
    imageUrl: String,
    authToken: String?,
    title: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black.copy(alpha = 0.94f)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title.ifBlank { "Picture" },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val req = ImageRequest.Builder(context)
                        .data(imageUrl)
                        .crossfade(true)
                        .apply {
                            if (!authToken.isNullOrBlank() && imageUrl.contains("wannlabs.com")) {
                                addHeader("Authorization", "Bearer $authToken")
                            }
                        }
                        .build()
                    AsyncImage(
                        model = req,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) EmmaColors.Orange else EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
        onClick = onClick
    ) {
        Text(
            text = label,
            color = if (selected) EmmaColors.OnAccent else EmmaColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Olvie Code", text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
