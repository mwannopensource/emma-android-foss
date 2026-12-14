package com.wannlabs.emma.browser

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.util.Locale

/**
 * Distraction-free Reading Mode overlay with customizable theme (Dark/AMOLED/Sepia/Paper),
 * typography (size + Serif/Sans/Mono), tap-to-highlight integration, and built-in Read Aloud TTS.
 */
@Composable
fun BrowserReaderView(
    article: ReaderArticle,
    fontSizeSp: Int,
    theme: ReaderTheme,
    fontFamily: ReaderFontFamily,
    savedHighlightsForPage: List<BrowserHighlightItem>,
    onChangeFontSize: (Int) -> Unit,
    onChangeTheme: (ReaderTheme) -> Unit,
    onChangeFontFamily: (ReaderFontFamily) -> Unit,
    onHighlightParagraph: (text: String, colorHex: String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showAppearanceBar by remember { mutableStateOf(false) }
    var highlightTapActive by remember { mutableStateOf(false) }
    var activeHighlightColor by remember { mutableStateOf(HighlightColors.ALL.first()) }
    var speaking by remember { mutableStateOf(false) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                ttsEngine?.stop()
                ttsEngine?.shutdown()
            }
            ttsEngine = null
        }
    }

    fun toggleReadAloud() {
        if (speaking) {
            runCatching { ttsEngine?.stop() }
            speaking = false
            return
        }
        val fullText = buildString {
            append(article.title).append(". ")
            article.blocks.forEach { append(it.text).append(". ") }
        }.take(3800)
        val existing = ttsEngine
        if (existing != null) {
            speaking = true
            existing.speak(fullText, TextToSpeech.QUEUE_FLUSH, null, "olvie_reader")
        } else {
            var created: TextToSpeech? = null
            created = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    runCatching { created?.language = Locale.US }
                    speaking = true
                    created?.speak(fullText, TextToSpeech.QUEUE_FLUSH, null, "olvie_reader")
                }
            }
            ttsEngine = created
        }
    }

    val bgColor = when (theme) {
        ReaderTheme.DARK -> Color(0xFF121318)
        ReaderTheme.AMOLED -> Color(0xFF000000)
        ReaderTheme.SEPIA -> Color(0xFFF6EFE2)
        ReaderTheme.LIGHT -> Color(0xFFFAFAFA)
    }
    val barColor = when (theme) {
        ReaderTheme.DARK -> Color(0xFF1A1B22)
        ReaderTheme.AMOLED -> Color(0xFF0B0B0E)
        ReaderTheme.SEPIA -> Color(0xFFEDE2CE)
        ReaderTheme.LIGHT -> Color(0xFFEEEEEE)
    }
    val textColor = when (theme) {
        ReaderTheme.DARK, ReaderTheme.AMOLED -> Color(0xFFECE8E1)
        ReaderTheme.SEPIA -> Color(0xFF3A2E21)
        ReaderTheme.LIGHT -> Color(0xFF1A1A1A)
    }
    val mutedColor = when (theme) {
        ReaderTheme.DARK, ReaderTheme.AMOLED -> Color(0xFF9C968E)
        ReaderTheme.SEPIA -> Color(0xFF75624D)
        ReaderTheme.LIGHT -> Color(0xFF616161)
    }
    val composeFont = when (fontFamily) {
        ReaderFontFamily.SERIF -> FontFamily.Serif
        ReaderFontFamily.SANS -> FontFamily.SansSerif
        ReaderFontFamily.MONO -> FontFamily.Monospace
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // Reader Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(barColor)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    text = "Reading Mode",
                    color = textColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${article.siteName.ifBlank { "Article" }} · ${article.readTimeMinutes} min read",
                    color = mutedColor,
                    fontSize = 11.sp
                )
            }
            IconButton(
                onClick = { highlightTapActive = !highlightTapActive },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Rounded.BorderColor,
                    contentDescription = "Highlight paragraphs",
                    tint = if (highlightTapActive) EmmaColors.Amber else mutedColor,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = { toggleReadAloud() },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    if (speaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (speaking) "Stop reading aloud" else "Read aloud",
                    tint = if (speaking) EmmaColors.Orange else mutedColor,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = { showAppearanceBar = !showAppearanceBar },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Rounded.FormatSize,
                    contentDescription = "Appearance",
                    tint = if (showAppearanceBar) EmmaColors.Teal else mutedColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = {
                    val plain = buildString {
                        appendLine(article.title)
                        appendLine()
                        article.blocks.forEach { appendLine(it.text); appendLine() }
                    }
                    clipboard.setText(AnnotatedString(plain.trim()))
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, "Copy article", tint = mutedColor, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Close, "Exit Reading Mode", tint = textColor, modifier = Modifier.size(20.dp))
            }
        }

        // Optional Highlight Color Picker Bar inside Reader Mode
        if (highlightTapActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Amber.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Tap any paragraph to highlight:",
                    color = textColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                HighlightColors.ALL.forEach { preset ->
                    val sel = preset.hex == activeHighlightColor.hex
                    Box(
                        modifier = Modifier
                            .size(if (sel) 24.dp else 19.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(preset.argb))
                            .clickable { activeHighlightColor = preset }
                    )
                }
            }
        }

        // Optional Typography & Theme Panel
        if (showAppearanceBar) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(barColor)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReaderTheme.entries.forEach { t ->
                        val sel = t == theme
                        Surface(
                            onClick = { onChangeTheme(t) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) EmmaColors.Orange.copy(alpha = 0.22f) else bgColor,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else mutedColor.copy(alpha = 0.3f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = t.label,
                                color = textColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReaderFontFamily.entries.forEach { ff ->
                        val sel = ff == fontFamily
                        Surface(
                            onClick = { onChangeFontFamily(ff) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) EmmaColors.Teal.copy(alpha = 0.2f) else bgColor,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Teal else mutedColor.copy(alpha = 0.3f))
                        ) {
                            Text(
                                text = ff.label,
                                color = textColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = { onChangeFontSize((fontSizeSp - 2).coerceAtLeast(13)) },
                        shape = RoundedCornerShape(8.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, mutedColor.copy(alpha = 0.35f))
                    ) {
                        Text("A−", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                    Text("${fontSizeSp}sp", color = mutedColor, fontSize = 11.5.sp)
                    Surface(
                        onClick = { onChangeFontSize((fontSizeSp + 2).coerceAtMost(30)) },
                        shape = RoundedCornerShape(8.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, mutedColor.copy(alpha = 0.35f))
                    ) {
                        Text("A+", color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
            }
            HorizontalDivider(color = mutedColor.copy(alpha = 0.2f))
        }

        // Article Content
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = article.title,
                    color = textColor,
                    fontSize = (fontSizeSp + 7).sp,
                    lineHeight = (fontSizeSp + 13).sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = composeFont
                )
                if (article.byline.isNotBlank() || article.siteName.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = listOf(article.byline, article.siteName, "${article.readTimeMinutes} min read")
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        color = mutedColor,
                        fontSize = 12.5.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = mutedColor.copy(alpha = 0.2f))
            }

            itemsIndexed(article.blocks, key = { idx, _ -> idx }) { _, block ->
                val matchingHl = remember(savedHighlightsForPage, block.text) {
                    savedHighlightsForPage.firstOrNull { hl ->
                        block.text.contains(hl.text, ignoreCase = true) ||
                            hl.text.contains(block.text.take(80), ignoreCase = true)
                    }
                }
                val hlBg = matchingHl?.let {
                    runCatching { Color(android.graphics.Color.parseColor(it.colorHex)).copy(alpha = 0.24f) }.getOrNull()
                }
                val blockMod = Modifier
                    .fillMaxWidth()
                    .then(
                        if (hlBg != null) {
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(hlBg)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        } else {
                            Modifier
                        }
                    )
                    .then(
                        if (highlightTapActive) {
                            Modifier.clickable {
                                onHighlightParagraph(block.text, activeHighlightColor.hex)
                            }
                        } else {
                            Modifier
                        }
                    )

                when (block.tag) {
                    "h1", "h2" -> Text(
                        text = block.text,
                        color = textColor,
                        fontSize = (fontSizeSp + 4).sp,
                        lineHeight = (fontSizeSp + 10).sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = composeFont,
                        modifier = blockMod.padding(top = 6.dp)
                    )
                    "h3" -> Text(
                        text = block.text,
                        color = textColor,
                        fontSize = (fontSizeSp + 2).sp,
                        lineHeight = (fontSizeSp + 8).sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = composeFont,
                        modifier = blockMod.padding(top = 4.dp)
                    )
                    "blockquote" -> Row(modifier = blockMod) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(48.dp)
                                .background(EmmaColors.Orange)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = block.text,
                            color = mutedColor,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.55f).sp,
                            fontStyle = FontStyle.Italic,
                            fontFamily = composeFont
                        )
                    }
                    "pre" -> Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = barColor,
                        modifier = blockMod
                    ) {
                        Text(
                            text = block.text,
                            color = textColor,
                            fontSize = (fontSizeSp - 3).coerceAtLeast(11).sp,
                            lineHeight = (fontSizeSp * 1.3f).sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    "li" -> Text(
                        text = "•  ${block.text}",
                        color = textColor,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.55f).sp,
                        fontFamily = composeFont,
                        modifier = blockMod.padding(start = 6.dp)
                    )
                    else -> Text(
                        text = block.text,
                        color = textColor,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.62f).sp,
                        fontFamily = composeFont,
                        modifier = blockMod
                    )
                }
            }
        }
    }
}
